package tv.sofa.app.core;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Comparación de nombres: «ES: La 1 FHD» y «La 1 HD» son el mismo canal. */
public final class Text {
    private static final Set<String> QUALITY = new HashSet<>(Arrays.asList(
            "sd", "hd", "fhd", "uhd", "qhd", "4k", "8k", "hevc", "h264", "h265", "x264", "x265",
            "720p", "1080p", "1080i", "1080", "720", "2160p", "50fps", "60fps", "raw", "backup"));

    private Text() {}

    /** Minúsculas y sin acentos. */
    public static String norm(String s) {
        boolean ascii = true;
        for (int i = 0; i < s.length() && ascii; i++) ascii = s.charAt(i) < 128;
        if (!ascii) {
            String d = Normalizer.normalize(s, Normalizer.Form.NFD);
            StringBuilder b = new StringBuilder(d.length());
            for (int i = 0; i < d.length(); i++) {
                char c = d.charAt(i);
                if (Character.getType(c) != Character.NON_SPACING_MARK) b.append(c);
            }
            s = b.toString();
        }
        return s.toLowerCase(Locale.ROOT).trim();
    }

    /** Clave de canal: sin prefijo de país, sin calidad y sin signos. */
    public static String key(String name) {
        String s = norm(name);
        for (int i = 2; i <= 4 && i < s.length(); i++) {   // «es:», «esp |»
            char c = s.charAt(i);
            if (c == ' ') continue;
            if ((c == ':' || c == '|') && Character.isLetter(s.charAt(0)) && Character.isLetter(s.charAt(1))) {
                s = s.substring(i + 1);
            }
            if (!Character.isLetter(c)) break;
        }
        StringBuilder out = new StringBuilder(s.length());
        StringBuilder word = new StringBuilder();
        for (int i = 0; i <= s.length(); i++) {
            char c = i < s.length() ? s.charAt(i) : ' ';
            if (Character.isLetterOrDigit(c)) {
                word.append(c);
            } else {
                if (word.length() > 0 && !QUALITY.contains(word.toString())) out.append(word);
                word.setLength(0);
                if (c == '+') out.append('+');
            }
        }
        return out.length() > 0 ? out.toString() : norm(name);
    }
}
