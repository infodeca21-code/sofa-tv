package tv.sofa.app;

import tv.sofa.app.core.Text;

/** Iconos sencillos (emoji) para secciones y categorías, por palabra clave. */
final class Labels {
    private Labels() {}

    static String groupIcon(String name) {
        String n = Text.norm(name);
        if (has(n, "deporte", "sport", "dazn", "futbol", "liga", "champion", "nba", "f1", "motogp", "tenis", "golf")) return "\u26BD";
        if (has(n, "infantil", "kids", "nino", "familia", "disney", "cartoon", "junior")) return "\uD83E\uDDF8";
        if (has(n, "anime", "manga")) return "\uD83C\uDF38";
        if (has(n, "documental", "docu", "history", "natgeo", "discovery")) return "\uD83C\uDF93";
        if (has(n, "terror", "horror")) return "\uD83D\uDC7B";
        if (has(n, "serie", "series", "tv show", "novela")) return "\uD83D\uDCFA";
        if (has(n, "pelicula", "cine", "movie", "film", "4k", "top")) return "\uD83C\uDFAC";
        if (has(n, "noticia", "news")) return "\uD83D\uDCF0";
        if (has(n, "musica", "music", "radio")) return "\uD83C\uDFB5";
        if (has(n, "adult", "xxx", "+18", "porn", "erotic")) return "\uD83D\uDD1E";
        return "\uD83D\uDCC1";   // carpeta por defecto
    }

    private static boolean has(String n, String... keys) {
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }
}
