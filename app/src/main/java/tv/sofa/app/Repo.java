package tv.sofa.app;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import java.util.ArrayList;
import java.util.Map;
import tv.sofa.app.core.Catalog;
import tv.sofa.app.core.Item;
import tv.sofa.app.core.M3uParser;
import tv.sofa.app.core.Slot;
import tv.sofa.app.core.XtreamApi;

/** Descarga, guarda y ordena las listas. Mantiene el catálogo de la ranura en uso. */
public final class Repo {
    private static final long TTL_MS = 6 * 60 * 60 * 1000L;   // refresca la lista desde la web cada 6 h

    public interface Callback { void done(Catalog c, String error); }

    private final Store store;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Catalog current;
    private volatile Slot currentSlot;
    private volatile List<Item> baseItems;   // lista IPTV sin Jellyfin, para reinyectar sin redescargar

    public Repo(Store store) { this.store = store; }

    public Catalog current() { return current; }
    public Slot currentSlot() { return currentSlot; }

    /** Carga la ranura: usa la copia en disco si existe y, si no, la descarga. */
    public void load(Slot slot, boolean forceRefresh, Callback cb) {
        io.execute(() -> {
            try {
                String url = store.listUrl(slot);
                if (url.isEmpty()) throw new IllegalStateException("sin_lista");
                List<Item> items = XtreamApi.looksXtream(url) ? fromApi(url) : fromM3u(slot, url, forceRefresh);
                baseItems = new ArrayList<>(items);
                Catalog c = withExtras(items);
                current = c; currentSlot = slot;
                main.post(() -> cb.done(c, null));
            } catch (Exception e) {
                main.post(() -> cb.done(null, friendly(e)));
            }
        });
    }

    /** Añade los ítems de Jellyfin (si está configurado) a la lista IPTV y ordena. */
    private Catalog withExtras(List<Item> baseList) {
        List<Item> items = new ArrayList<>(baseList);
        if (store.jfOn()) {
            try { items.addAll(Jellyfin.catalog(store.jfHost(), store.jfToken(), store.jfUserId())); }
            catch (Exception ignore) {}   // si Jellyfin no responde, seguimos con la lista IPTV
        }
        return new Catalog(items, store.overrides("adult"), store.overrides("sports"));
    }

    /** Reinyecta Jellyfin sobre la lista ya descargada (rápido, sin volver a bajar la IPTV). */
    public void rebuild(Callback cb) {
        final Slot slot = currentSlot;
        if (baseItems == null || slot == null) { load(slot == null ? Slot.NORMAL : slot, false, cb); return; }
        io.execute(() -> {
            try {
                Catalog c = withExtras(baseItems);
                current = c;
                main.post(() -> cb.done(c, null));
            } catch (Exception e) {
                main.post(() -> cb.done(null, friendly(e)));
            }
        });
    }

    /** Vuelve a ordenar sin descargar (tras cambiar categorías a mano). */
    public void reclassify(Callback cb) {
        final Slot slot = currentSlot;
        if (slot == null) { cb.done(null, null); return; }
        load(slot, false, cb);
    }

    /** Monta la lista con la API de Xtream (player_api.php), que es lo que acepta el panel. */
    private List<Item> fromApi(String url) throws Exception {
        String base = XtreamApi.base(url), u = store.user(), p = store.pass();
        List<Item> items = new ArrayList<>();
        Map<String, String> liveCats = XtreamApi.categories(Http.get(XtreamApi.action(base, u, p, "get_live_categories")));
        items.addAll(XtreamApi.live(Http.get(XtreamApi.action(base, u, p, "get_live_streams")), liveCats, base, u, p));
        try {
            Map<String, String> vodCats = XtreamApi.categories(Http.get(XtreamApi.action(base, u, p, "get_vod_categories")));
            items.addAll(XtreamApi.movies(Http.get(XtreamApi.action(base, u, p, "get_vod_streams")), vodCats, base, u, p));
        } catch (Exception ignore) {}
        try {
            Map<String, String> serCats = XtreamApi.categories(Http.get(XtreamApi.action(base, u, p, "get_series_categories")));
            items.addAll(XtreamApi.series(Http.get(XtreamApi.action(base, u, p, "get_series")), serCats));
        } catch (Exception ignore) {}
        return items;
    }

    private List<Item> fromM3u(Slot slot, String url, boolean forceRefresh) throws Exception {
        File cache = store.cache(slot);
        boolean stale = !cache.exists() || cache.length() == 0
                || System.currentTimeMillis() - cache.lastModified() > TTL_MS;
        if (forceRefresh || stale) download(url, cache);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(cache), StandardCharsets.UTF_8), 1 << 16)) {
            return M3uParser.parse(r);
        }
    }

    private void download(String url, File dest) throws Exception {
        if (url.isEmpty()) throw new IllegalStateException("sin_lista");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", Agent.value);
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code != 200) throw new IllegalStateException("http_" + code);
        File tmp = new File(dest.getPath() + ".tmp");
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1 << 16]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest); }
    }

    private static String friendly(Exception e) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (m.equals("sin_lista")) return "Esta lista aún no está configurada.";
        if (m.startsWith("http_")) {
            String[] parts = m.substring(5).split("_", 2);
            String host = parts.length > 1 ? parts[1] : "";
            return "El servidor " + host + " respondió con un error (" + parts[0] + "). Con VPN activa suele ser que esa lista no acepta la VPN; prueba a cambiar de país en Surfshark o usa la otra lista.";
        }
        return "No se ha podido descargar la lista. Comprueba la conexión.";
    }
}
