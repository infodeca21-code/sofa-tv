package tv.sofa.app;

import tv.sofa.app.core.Text;

/** Iconos sencillos (emoji) para secciones y categorías, por palabra clave. */
final class Labels {
    private Labels() {}

    static String groupIcon(String name) {
        String n = Text.norm(name);
        if (n.equals("todas")) return "\uD83C\uDFAC";                                 // 🎬 Todas
        if (n.equals("mi biblioteca") || has(n, "jellyfin")) return "\uD83D\uDCDA";   // 📚 Mi biblioteca
        // --- Géneros (buckets) ---
        if (has(n, "terror", "horror")) return "\uD83D\uDC7B";                        // 👻
        if (has(n, "comedia", "comedy")) return "\uD83D\uDE02";                       // 😂
        if (has(n, "drama")) return "\uD83C\uDFAD";                                   // 🎭
        if (has(n, "suspense", "thriller", "intriga", "misterio")) return "\uD83D\uDD2A"; // 🔪
        if (has(n, "psicolog")) return "\uD83E\uDDE0";                                // 🧠
        if (has(n, "accion", "action")) return "\uD83D\uDCA5";                        // 💥
        if (has(n, "aventura", "adventure")) return "\uD83E\uDDED";                    // 🧭
        if (has(n, "ciencia", "sci-fi", "scifi")) return "\uD83D\uDE80";              // 🚀
        if (has(n, "fantasia", "fantasy")) return "\uD83D\uDC09";                     // 🐉
        if (has(n, "romance", "romantic")) return "\u2764\uFE0F";                     // ❤️
        if (has(n, "crimen", "crime", "policiac", "mafia")) return "\uD83D\uDD75\uFE0F"; // 🕵️
        if (has(n, "belico", "guerra", "war")) return "\uD83C\uDF96\uFE0F";           // 🎖️
        if (has(n, "western", "oeste")) return "\uD83E\uDD20";                        // 🤠
        if (has(n, "musical", "musica", "music", "radio")) return "\uD83C\uDFB5";     // 🎵
        // --- Categorías / secciones ---
        if (has(n, "deporte", "sport", "dazn", "futbol", "liga", "champion", "nba", "f1", "motogp", "tenis", "golf")) return "\u26BD";
        if (has(n, "infantil", "kids", "nino", "nina", "familia", "disney", "cartoon", "junior")) return "\uD83E\uDDF8"; // 🧸
        if (has(n, "animacion", "anime", "manga", "animation")) return "\uD83C\uDF38"; // 🌸
        if (has(n, "documental", "docu", "history", "natgeo", "discovery")) return "\uD83C\uDF93"; // 🎓
        if (has(n, "canal", "canales", "channel")) return "\uD83D\uDCE1";                       // 📡 Canales
        if (has(n, "serie", "series", "tv show", "novela", "telenovela")) return "\uD83D\uDCFA"; // 📺
        if (has(n, "pelicula", "cine", "movie", "film", "4k", "top", "marvel", "netflix", "prime", "hbo", "disney")) return "\uD83C\uDFAC"; // 🎬
        if (has(n, "noticia", "news")) return "\uD83D\uDCF0";
        if (has(n, "adult", "xxx", "+18", "porn", "erotic")) return "\uD83D\uDD1E";
        if (has(n, "otras", "otros")) return "\uD83D\uDDC2\uFE0F";                     // 🗂️ Otras
        return "\uD83C\uDFAC";   // por defecto, claqueta (no carpeta)
    }

    private static boolean has(String n, String... keys) {
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }
}
