package tv.sofa.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Comprueba si hay una versión más nueva en GitHub y ofrece descargarla e instalarla.
 * Lee la versión del propio repo (build.gradle.kts), así no hace falta tocar el workflow.
 */
final class Updater {
    private static final String VERSION_URL =
            "https://raw.githubusercontent.com/infodeca21-code/sofa-tv/main/app/build.gradle.kts";
    private static final String APK_URL =
            "https://github.com/infodeca21-code/sofa-tv/releases/latest/download/SofaTV.apk";
    private static final Pattern VN = Pattern.compile("versionName\\s*=\\s*\"([^\"]+)\"");

    private static boolean checkedThisRun = false;

    private Updater() {}

    /** Comprueba una vez por arranque, en segundo plano. */
    static void check(Activity act) {
        if (checkedThisRun) return;
        checkedThisRun = true;
        new Thread(() -> {
            try {
                String gradle = get(VERSION_URL);
                Matcher m = VN.matcher(gradle);
                if (!m.find()) return;
                String remote = m.group(1);
                if (isNewer(remote, BuildConfig.VERSION_NAME))
                    act.runOnUiThread(() -> prompt(act, remote));
            } catch (Exception ignored) {}
        }).start();
    }

    /** Comprobación MANUAL (botón de Ajustes): siempre informa del resultado. */
    static void checkNow(Activity act) {
        Toast.makeText(act, "Comprobando actualizaciones…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String gradle = get(VERSION_URL);
                Matcher m = VN.matcher(gradle);
                if (!m.find()) { act.runOnUiThread(() -> Toast.makeText(act, "No se pudo comprobar.", Toast.LENGTH_LONG).show()); return; }
                String remote = m.group(1);
                if (isNewer(remote, BuildConfig.VERSION_NAME)) act.runOnUiThread(() -> prompt(act, remote));
                else act.runOnUiThread(() -> Toast.makeText(act, "Ya tienes la última versión (" + BuildConfig.VERSION_NAME + ").", Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                act.runOnUiThread(() -> Toast.makeText(act, "No se pudo comprobar la actualización.", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    static boolean isNewer(String remote, String local) {
        String[] a = remote.split("\\."), b = local.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? num(a[i]) : 0;
            int y = i < b.length ? num(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.trim().replaceAll("[^0-9].*$", "")); } catch (Exception e) { return 0; }
    }

    private static void prompt(Activity act, String remote) {
        new AlertDialog.Builder(act, R.style.SofaDialog)
                .setTitle("Nueva versión " + remote)
                .setMessage("Hay una versión nueva de Sofá TV disponible. ¿Descargar e instalar ahora?")
                .setPositiveButton("Actualizar", (d, w) -> download(act))
                .setNegativeButton("Ahora no", null)
                .show();
    }

    private static void download(Activity act) {
        Toast.makeText(act, "Descargando actualización…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                File apk = new File(act.getExternalCacheDir(), "SofaTV-update.apk");
                HttpURLConnection c = (HttpURLConnection) new URL(APK_URL).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(15000); c.setReadTimeout(30000);
                if (c.getResponseCode() != 200) throw new IllegalStateException("http " + c.getResponseCode());
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[1 << 16]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                c.disconnect();
                act.runOnUiThread(() -> install(act, apk));
            } catch (Exception e) {
                act.runOnUiThread(() -> Toast.makeText(act, "No se pudo descargar la actualización.", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private static void install(Activity act, File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(act, "No se pudo abrir el instalador.", Toast.LENGTH_LONG).show();
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        if (c.getResponseCode() != 200) throw new IllegalStateException("http " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
