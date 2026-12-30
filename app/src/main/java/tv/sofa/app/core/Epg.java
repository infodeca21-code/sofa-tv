package tv.sofa.app.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Guía de TV (EPG) de Xtream: parsea get_short_epg y calcula el programa de ahora y el siguiente. */
public final class Epg {

    public static final class Prog {
        public final String title;
        public final long start, stop;   // segundos (epoch)
        public Prog(String title, long start, long stop) { this.title = title; this.start = start; this.stop = stop; }
    }

    private Epg() {}

    public static List<Prog> parseShort(String json) {
        List<Prog> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).optJSONArray("epg_listings");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String title = decode(o.optString("title"));
                if (title.isEmpty()) title = "(sin título)";
                out.add(new Prog(title, asLong(o.optString("start_timestamp")), asLong(o.optString("stop_timestamp"))));
            }
        } catch (Exception ignored) {}
        Collections.sort(out, (x, y) -> Long.compare(x.start, y.start));
        return out;
    }

    /** Programa que se emite en el instante `now` (epoch segundos). */
    public static Prog nowAt(List<Prog> list, long now) {
        Prog cur = null;
        for (Prog p : list) if (p.start <= now && (p.stop <= 0 || now < p.stop)) cur = p;
        if (cur == null) for (Prog p : list) if (p.start <= now) cur = p;   // el último que ya empezó
        return cur;
    }

    /** Primer programa que empieza después de `now`. */
    public static Prog nextAt(List<Prog> list, long now) {
        for (Prog p : list) if (p.start > now) return p;
        return null;
    }

    /** % transcurrido del programa (0-100). */
    public static int percent(Prog p, long now) {
        if (p == null || p.stop <= p.start) return 0;
        if (now <= p.start) return 0;
        if (now >= p.stop) return 100;
        return (int) ((now - p.start) * 100 / (p.stop - p.start));
    }

    private static long asLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; }
    }

    // --- Base64 estándar a texto UTF-8 (los títulos de Xtream vienen en base64) ---
    private static final String AL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    static String decode(String b64) {
        if (b64 == null) return "";
        b64 = b64.trim();
        if (b64.isEmpty()) return "";
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            int val = 0, bits = 0;
            for (int i = 0; i < b64.length(); i++) {
                char ch = b64.charAt(i);
                if (ch == '=') break;
                int idx = AL.indexOf(ch);
                if (idx < 0) continue;   // ignora saltos de línea u otros caracteres
                val = (val << 6) | idx; bits += 6;
                if (bits >= 8) { bits -= 8; out.write((val >> bits) & 0xFF); }
            }
            return new String(out.toByteArray(), "UTF-8").trim();
        } catch (Exception e) {
            return b64;
        }
    }
}
