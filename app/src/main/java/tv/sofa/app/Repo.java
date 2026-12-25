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

import tv.sofa.app.core.Catalog;
import tv.sofa.app.core.Item;
import tv.sofa.app.core.M3uParser;
import tv.sofa.app.core.Slot;

/** Descarga, guarda y ordena las listas. Mantiene el catálogo de la ranura en uso. */
public final class Repo {
    private static final long TTL_MS = 6 * 60 * 60 * 1000L;   // refresca la lista desde la web cada 6 h

    public interface Callback { void done(Catalog c, String error); }

    private final Store store;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Catalog current;
    private volatile Slot currentSlot;

    public Repo(Store store) { this.store = store; }

    public Catalog current() { return current; }
    public Slot currentSlot() { return currentSlot; }

    /** Carga la ranura: usa la copia en disco si existe y, si no, la descarga. */
    public void load(Slot slot, boolean forceRefresh, Callback cb) {
        io.execute(() -> {
            try {
                File cache = store.cache(slot);
                boolean stale = !cache.exists() || cache.length() == 0
                        || System.currentTimeMillis() - cache.lastModified() > TTL_MS;
                if (forceRefresh || stale) download(store.listUrl(slot), cache);
                List<Item> items;
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(cache), StandardCharsets.UTF_8), 1 << 16)) {
                    items = M3uParser.parse(r);
                }
                Catalog c = new Catalog(items, store.overrides("adult"), store.overrides("sports"));
                current = c; currentSlot = slot;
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

    private void download(String url, File dest) throws Exception {
        if (url.isEmpty()) throw new IllegalStateException("sin_lista");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "VLC/3.0 LibVLC/3.0");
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
        if (m.startsWith("http_")) return "El proveedor respondió con un error (" + m.substring(5) + "). Revisa la dirección o los datos de acceso.";
        return "No se ha podido descargar la lista. Comprueba la conexión.";
    }
}
