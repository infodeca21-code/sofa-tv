package tv.sofa.app.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

public final class ListUrl {
    private ListUrl() {}

    /** Dirección M3U a partir de servidor, usuario y contraseña. */
    public static String fromLogin(String server, String user, String pass) {
        String s = server.trim().replaceFirst("(/player_api\\.php.*|/get\\.php.*|/c/?|/+)$", "");
        if (!isWeb(s)) s = "http://" + s;
        try {
            return s + "/get.php?username=" + URLEncoder.encode(user.trim(), "UTF-8")
                    + "&password=" + URLEncoder.encode(pass.trim(), "UTF-8") + "&type=m3u_plus&output=ts";
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }


    /** Rellena una plantilla con marcadores {USER} y {PASS}. Vacío si faltan credenciales. */
    public static String fromTemplate(String tpl, String user, String pass) {
        if (tpl == null || tpl.trim().isEmpty()) return "";
        boolean needs = tpl.contains("{USER}") || tpl.contains("{PASS}");
        if (needs && (user.trim().isEmpty() || pass.isEmpty())) return "";
        try {
            return tpl.trim()
                    .replace("{USER}", URLEncoder.encode(user.trim(), "UTF-8"))
                    .replace("{PASS}", URLEncoder.encode(pass, "UTF-8"));
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isWeb(String s) { return s.matches("(?i)https?://[^\\s/]+.*"); }
}
