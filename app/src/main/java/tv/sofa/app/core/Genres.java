package tv.sofa.app.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clasifica pelis/series en rieles por GÉNERO: «Mi biblioteca», «Españolas», géneros y «Otras».
 * El género se deduce del nombre de la categoría del proveedor (o de un género ya conocido, p.ej.
 * el que da get_vod_info). El AÑO ya no genera carpetas: es un filtro aparte (ver inYears/yearsOf).
 */
public final class Genres {
    private static final String[][] RULES = {
            {"Terror", "terror|horror"},
            {"Comedia", "comedia|comedy"},
            {"Drama", "drama"},
            {"Suspense", "suspense|suspenso|thriller|intriga|misterio|mystery"},
            {"Psicológico", "psicologic|psicolog|psycholog"},
            {"Acción", "accion|action"},
            {"Aventura", "aventura|adventure"},
            {"Ciencia ficción", "ciencia ?ficcion|sci-?fi|cienciaficcion"},
            {"Fantasía", "fantasia|fantasy"},
            {"Romance", "romance|romantic|romanti"},
            {"Crimen", "crimen|policiac|policial|mafia|crime"},
            {"Bélico", "belico|guerra|war"},
            {"Animación", "animacion|anime|animation"},
            {"Infantil y familia", "infantil|familia|familias|kids|disney|junior"},
            {"Documental", "documental|docu"},
            {"Western", "western|oeste"},
            {"Musical", "musical"},
    };
    private static final Pattern SPANISH = Pattern.compile("espanol|castellano|espana|spanish");
    private static final Pattern YEAR = Pattern.compile("\\b(19\\d{2}|20\\d{2})\\b");
    private static final String MI = "Mi biblioteca", ESP = "Españolas", OTRAS = "Otras";

    private Genres() {}

    /** Da el género (bucket canónico) de un item si ya se conoce (p.ej. de la base interna), o null. */
    public interface GenreSource { String genreOf(Item it); }

    /** Género de una categoría del proveedor (uno), o «Mi biblioteca» o «Otras». */
    public static String of(String category) {
        String n = Text.norm(category);
        if (n.contains("mi biblioteca") || n.contains("jellyfin")) return MI;
        String b = bucketOf(n);
        return b != null ? b : OTRAS;
    }

    /** Devuelve el género canónico que encaja en el texto (categoría o género de TMDB), o null. */
    public static String bucketOf(String text) {
        if (text == null) return null;
        String n = Text.norm(text);
        for (String[] r : RULES) if (Pattern.compile(r[1]).matcher(n).find()) return r[0];
        return null;
    }

    public static boolean isSpanish(String category) {
        return SPANISH.matcher(Text.norm(category)).find();
    }

    /** Año del título (el último 19xx/20xx que aparezca, normalmente el de «(AAAA)»); 0 si no hay. */
    public static int yearOf(String name) {
        if (name == null) return 0;
        Matcher m = YEAR.matcher(name);
        int best = 0;
        while (m.find()) { try { best = Integer.parseInt(m.group(1)); } catch (Exception ignored) {} }
        return best;
    }

    /**
     * Agrupa por GÉNERO (sin años). Un título puede salir en su género + «Españolas».
     * El género sale del nombre de la categoría; si no hay pista, va a «Otras».
     * Orden: Mi biblioteca, Españolas, géneros (fijos), Otras.
     */
    public static Map<String, List<Item>> byGenre(Map<String, List<Item>> byCategory) {
        return byGenre(byCategory, null);
    }

    /** Igual, pero usando primero el género conocido (src) y, si no, el de la categoría. */
    public static Map<String, List<Item>> byGenre(Map<String, List<Item>> byCategory, GenreSource src) {
        Map<String, List<Item>> acc = new LinkedHashMap<>();
        Map<String, Set<String>> seen = new LinkedHashMap<>();
        for (Map.Entry<String, List<Item>> e : byCategory.entrySet()) {
            String catGenre = of(e.getKey());
            boolean spanish = isSpanish(e.getKey());
            for (Item it : e.getValue()) {
                if (it.url == null) continue;
                String known = src == null ? null : src.genreOf(it);
                String genre = known != null && !known.isEmpty() ? known : catGenre;
                addTo(acc, seen, genre, it);
                if (spanish) addTo(acc, seen, ESP, it);
            }
        }
        Map<String, List<Item>> out = new LinkedHashMap<>();
        if (acc.containsKey(MI)) out.put(MI, acc.get(MI));
        if (acc.containsKey(ESP)) out.put(ESP, acc.get(ESP));
        for (String[] r : RULES) if (acc.containsKey(r[0])) out.put(r[0], acc.get(r[0]));
        if (acc.containsKey(OTRAS)) out.put(OTRAS, acc.get(OTRAS));
        return out;
    }

    /** Filtra una lista por año [from..to] (del título). from<=0 => sin filtro (devuelve la misma lista). */
    public static List<Item> inYears(List<Item> items, int from, int to) {
        if (items == null) return new ArrayList<>();
        if (from <= 0) return items;
        List<Item> out = new ArrayList<>();
        for (Item it : items) { int y = yearOf(it.name); if (y >= from && y <= to) out.add(it); }
        return out;
    }

    /** Conjunto de años presentes (desc) entre todos los items, para el diálogo de filtro. */
    public static TreeSet<Integer> yearsOf(Collection<List<Item>> lists) {
        TreeSet<Integer> years = new TreeSet<>(Collections.reverseOrder());
        if (lists != null) for (List<Item> l : lists) if (l != null) for (Item it : l) {
            int y = yearOf(it.name); if (y > 0) years.add(y);
        }
        return years;
    }

    private static void addTo(Map<String, List<Item>> acc, Map<String, Set<String>> seen, String bucket, Item it) {
        List<Item> list = acc.get(bucket);
        if (list == null) { acc.put(bucket, list = new ArrayList<>()); seen.put(bucket, new java.util.HashSet<>()); }
        if (seen.get(bucket).add(it.url)) list.add(it);
    }
}
