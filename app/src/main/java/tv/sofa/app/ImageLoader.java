package tv.sofa.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Carátulas y logos: caché grande en memoria y descargas en paralelo. Sin dependencias extra. */
final class ImageLoader {
    // Caché = 1/4 de la memoria de la app (tope 64 MB). Antes eran 4 MB fijos: solo cabían
    // 3-4 carátulas, se borraban y redescargaban sin parar (parpadeo y huecos).
    private static final int CACHE_BYTES =
            (int) Math.min(160L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 4);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(CACHE_BYTES) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    // Varias descargas a la vez: las carátulas visibles aparecen mucho antes.
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ImageLoader() {}

    static void into(ImageView v, String url) {
        v.setTag(url);
        if (url == null || url.isEmpty()) { v.setImageDrawable(null); return; }
        Bitmap hit = CACHE.get(url);
        if (hit != null) { v.setImageBitmap(hit); return; }
        v.setImageDrawable(null);
        IO.execute(() -> {
            if (Agent.playing) return;            // no robar la conexión al vídeo
            if (!url.equals(v.getTag())) return;  // la casilla ya se recicló: no malgastar hilo
            Bitmap cached = CACHE.get(url);
            if (cached != null) { MAIN.post(() -> { if (url.equals(v.getTag())) v.setImageBitmap(cached); }); return; }
            Bitmap bmp = fetch(url);
            if (bmp == null) return;
            CACHE.put(url, bmp);
            MAIN.post(() -> { if (url.equals(v.getTag())) v.setImageBitmap(bmp); });
        });
    }

    private static final int TARGET = 360;   // alto/ancho objetivo de la carátula

    private static Bitmap fetch(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Agent.value);
            if (c.getResponseCode() != 200) return null;
            byte[] data;
            try (InputStream in = c.getInputStream()) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                data = b.toByteArray();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= TARGET || o.outHeight / (sample * 2) >= TARGET) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable e) {   // incluye OutOfMemoryError
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
