package tv.sofa.app.core;

/** Deduce la calidad (4K/FHD/HD/SD/CAM) del nombre del título o de su categoría. */
public final class Quality {
    private Quality() {}

    /** Etiqueta corta de calidad, o null si no se puede deducir. Mira primero el nombre, luego la categoría. */
    public static String of(String name, String group) {
        String q = fromText(Text.norm(name == null ? "" : name));
        if (q == null) q = fromText(Text.norm(group == null ? "" : group));
        return q;
    }

    private static String fromText(String n) {
        if (n.isEmpty()) return null;
        if (contains(n, "2160", "4k", "uhd", "ultra hd", "3840")) return "4K";
        if (contains(n, "1080", "fhd", "full hd", "fullhd", "bluray", "blu-ray", "bdrip")) return "FHD";
        if (contains(n, "720", "hdrip", "web-dl", "webdl", "webrip")) return "HD";
        if (contains(n, "cam", "hdcam", "hdts", "ts-screener", "screener", "camrip")) return "CAM";
        if (contains(n, "480", "360", "sd", "dvdrip")) return "SD";
        // «hd» suelto al final, evitando falsos positivos dentro de palabras
        if (n.matches(".*\\bhd\\b.*")) return "HD";
        return null;
    }

    private static boolean contains(String n, String... keys) {
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }
}
