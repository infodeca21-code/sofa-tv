package tv.sofa.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Abre la app oficial de Surfshark (donde se usa el código de activación del dispositivo). */
final class SurfsharkApp {
    static final String PKG = "com.surfshark.vpnclient.android";

    private SurfsharkApp() {}

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(PKG, 0); return true; }
        catch (Exception e) { return false; }
    }

    /** Abre Surfshark; si no está, abre su ficha en la tienda. */
    static void open(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG);
        if (i == null) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + PKG));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try { c.startActivity(i); } catch (Exception ignored) {}
    }
}
