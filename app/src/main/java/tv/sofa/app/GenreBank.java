package tv.sofa.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import tv.sofa.app.core.Genres;
import tv.sofa.app.core.Item;
import tv.sofa.app.core.Xtream;

/**
 * Base interna de géneros: stream_id -> género (bucket canónico).
 * Como el proveedor NO da el género en el listado masivo, se pide a get_vod_info /
 * get_series_info (uno por título), se traduce a un género nuestro y se guarda en disco.
 * Trabaja en 2º plano, suave con el servidor, y reanuda (no vuelve a pedir lo ya guardado).
 */
final class GenreBank {
    private final File file;
    private final Map<String, String> map = new ConcurrentHashMap<>();     // id -> género (bucket) o "" si se pidió y no hay
    private final Map<String, String> ratings = new ConcurrentHashMap<>(); // id -> rating (texto, p.ej. "7.2")
    private final Map<String, String> metas = new ConcurrentHashMap<>();   // id -> meta (duración «1h 47m» o «3 temp.»)
    private final Set<String> tried = Collections.synchronizedSet(new HashSet<>()); // por sesión, evita reintentos en bucle
    private volatile boolean running;
    private volatile int done, total;
    private int sinceSave;

    GenreBank(Context ctx) { file = new File(ctx.getFilesDir(), "genres.tsv"); load(); }

    boolean running() { return running; }
    int done() { return done; }
    int total() { return total; }

    /** «01:47:00» → «1h 47m»; «00:42:00» → «42m»; null si no se puede. */
    static String fmtDuration(String hms) {
        if (hms == null || hms.isEmpty()) return null;
        try {
            String[] p = hms.split(":");
            if (p.length < 2) return null;
            int h = Integer.parseInt(p[0].trim()), m = Integer.parseInt(p[1].trim());
            if (h <= 0 && m <= 0) return null;
            return h > 0 ? (m > 0 ? h + "h " + m + "m" : h + "h") : m + "m";
        } catch (Exception e) { return null; }
    }

    /** Clave estable del título (peli o serie IPTV); null para Jellyfin o sin id. */
    static String idOf(Item it) {
        if (it == null || it.url == null) return null;
        String u = it.url;
        if (u.startsWith("jf:")) return null;                 // Jellyfin trae su propio género
        if (u.startsWith("series:")) return "s" + u.substring(7);
        String s = Xtream.streamId(u);                         // peli: .../movie/u/p/{id}.ext
        return s.isEmpty() ? null : "m" + s;
    }

    /** Género (bucket) ya conocido de un item, o null si aún no se ha pedido / no hay. */
    String genreOf(Item it) {
        String id = idOf(it); if (id == null) return null;
        String v = map.get(id); return v == null || v.isEmpty() ? null : v;
    }

    /** Rating (texto) ya conocido de un item, o null. Jellyfin lo trae en bloque al cargar el catálogo. */
    String ratingOf(Item it) {
        if (it != null && it.url != null && it.url.startsWith("jf:")) return Jellyfin.RATINGS.get(it.url);
        String id = idOf(it); return id == null ? null : ratings.get(id);
    }

    /** Meta corta: duración de la peli («1h 47m») o nº de temporadas de la serie («3 temp.»), o null. */
    String metaOf(Item it) {
        if (it != null && it.url != null && it.url.startsWith("jf:")) return Jellyfin.METAS.get(it.url);
        String id = idOf(it); return id == null ? null : metas.get(id);
    }

    private void load() {
        if (!file.exists()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            String ln;
            while ((ln = r.readLine()) != null) {
                String[] f = ln.split("\t", -1);          // id \t género \t rating \t meta
                if (f.length >= 2) {
                    map.put(f[0], f[1]);
                    if (f.length >= 3 && !f[2].isEmpty()) ratings.put(f[0], f[2]);
                    if (f.length >= 4 && !f[3].isEmpty()) metas.put(f[0], f[3]);
                }
            }
        } catch (Exception ignored) {}
    }

    private synchronized void persist() {
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"))) {
            for (Map.Entry<String, String> e : map.entrySet()) {
                String r = ratings.get(e.getKey()), m = metas.get(e.getKey());
                w.write(e.getKey()); w.write('\t'); w.write(e.getValue());
                w.write('\t'); w.write(r == null ? "" : r);
                w.write('\t'); w.write(m == null ? "" : m); w.write('\n');
            }
        } catch (Exception ignored) {}
    }

    /**
     * Pide y guarda el género de los items que aún no lo tienen (los que se ven ahora).
     * Secuencial y con pausa para no saturar. onProgress se llama en 2º plano de vez en cuando.
     */
    void enrich(final String listUrl, final String user, final String pass,
                final List<Item> items, final Runnable onProgress) {
        if (running || listUrl == null || listUrl.isEmpty()) return;
        final List<Item> todo = new ArrayList<>();
        for (Item it : items) {
            String id = idOf(it);
            if (id != null && !map.containsKey(id) && tried.add(id)) todo.add(it);
        }
        if (todo.isEmpty()) return;
        running = true; done = 0; total = todo.size();
        new Thread(() -> {
            try {
                for (Item it : todo) {
                    String id = idOf(it);
                    try {
                        Xtream.Info info;
                        if (it.url.startsWith("series:")) {
                            String url = Xtream.api(listUrl, user, pass, "get_series_info", "series_id", it.url.substring(7));
                            info = Xtream.parseSeriesInfo(Http.get(url), new ArrayList<>());
                        } else {
                            String url = Xtream.api(listUrl, user, pass, "get_vod_info", "vod_id", Xtream.streamId(it.url));
                            info = Xtream.parseVodInfo(Http.get(url));
                        }
                        String bucket = Genres.bucketOf(info.genre);
                        map.put(id, bucket != null ? bucket : "");     // marca como pedido (aunque no haya género)
                        if (info.rating != null && !info.rating.isEmpty()) ratings.put(id, info.rating);
                        String meta = it.url.startsWith("series:")
                                ? (info.seasons > 0 ? info.seasons + (info.seasons == 1 ? " temp." : " temp.") : null)
                                : fmtDuration(info.duration);
                        if (meta != null) metas.put(id, meta);
                    } catch (Exception ignored) {
                        // error de red: no se marca; se reintentará en otra sesión
                    }
                    done++;
                    if (++sinceSave >= 25) { sinceSave = 0; persist(); }
                    if (done % 15 == 0 && onProgress != null) onProgress.run();
                    try { Thread.sleep(70); } catch (InterruptedException e) { break; }
                }
            } finally {
                persist();
                running = false;
                if (onProgress != null) onProgress.run();
            }
        }).start();
    }
}
