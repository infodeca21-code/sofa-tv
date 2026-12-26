package tv.sofa.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

/** Abre la app oficial de Surfshark (donde se conecta la VPN con el código de activación). */
final class SurfsharkApp {
    static final String PKG = "com.surfshark.vpnclient.android";

    private SurfsharkApp() {}

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(PKG, 0); return true; }
        catch (Exception e) { return false; }
    }

    /** Abre Surfshark (normal o leanback de TV). Si no está, abre la tienda o los ajustes de VPN. */
    static void open(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLaunchIntentForPackage(PKG);
        if (i == null) i = pm.getLeanbackLaunchIntentForPackage(PKG);
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(i); return; } catch (Exception ignored) {}
        }
        // No se pudo abrir la app: si está instalada, abre los ajustes de VPN del sistema; si no, la tienda.
        if (installed(c)) {
            try { c.startActivity(new Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
            catch (Exception ignored) {}
            Toast.makeText(c, "Abre Surfshark a mano y conéctate", Toast.LENGTH_LONG).show();
            return;
        }
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + PKG))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(store); } catch (Exception ignored) {
            Toast.makeText(c, "Instala la app de Surfshark desde Google Play", Toast.LENGTH_LONG).show();
        }
    }
}
