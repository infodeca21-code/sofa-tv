package tv.sofa.app.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** Archivos de configuración WireGuard descargados de Surfshark. */
public final class WgConf {
    private static final Pattern KEY = Pattern.compile("(?im)^\\s*PrivateKey\\s*=\\s*[A-Za-z0-9+/]{43}=\\s*$");
    private static final Pattern PEER = Pattern.compile("(?im)^\\s*Endpoint\\s*=\\s*\\S+:\\d+\\s*$");

    private WgConf() {}

    /** null si es válido; si no, qué le falta. */
    public static String problem(String conf) {
        if (!conf.contains("[Interface]") || !PEER.matcher(conf).find()) return "no es un archivo WireGuard";
        if (!KEY.matcher(conf).find()) return "le falta la clave privada: crea primero la clave en Surfshark y vuelve a descargarlo";
        return null;
    }

    /** Limita el túnel a esta app: el resto de la tele sigue con su conexión normal. */
    public static String onlyFor(String conf, String packageName) {
        String clean = conf.replace("\r", "").replaceAll("(?im)^\\s*(Included|Excluded)Applications\\s*=.*\\n?", "");
        return clean.replaceFirst("(?m)^\\s*\\[Interface\\]\\s*$", "[Interface]\nIncludedApplications = " + packageName);
    }

    /** «es-mad.prod.surfshark.com.conf» pasa a «España · MAD». */
    public static String label(String file) {
        String s = file.replaceFirst("(?i)\\.conf$", "");
        int dot = s.indexOf('.');
        String host = dot > 0 ? s.substring(0, dot) : s;
        if (host.matches("(?i)[a-z]{2}-[a-z]{2,4}([-_].*)?")) {
            String cc = host.substring(0, 2).toUpperCase(Locale.ROOT);
            if (cc.equals("UK")) cc = "GB";
            String country = new Locale("", cc).getDisplayCountry(new Locale("es"));
            if (!country.isEmpty() && !country.equals(cc)) return country + " · " + host.substring(3).toUpperCase(Locale.ROOT);
        }
        return s;
    }
}
