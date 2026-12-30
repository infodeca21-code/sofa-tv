package tv.sofa.app.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clasifica pelis/series en rieles: «Mi biblioteca», «Españolas», géneros, años (del título) y «Otras».
 * Un título puede salir en varios rieles (su género + Españolas + su año).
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

    /** Género de una categoría (uno), o «Mi biblioteca» o «Otras». */
    public static String of(String category) {
        String n = Text.norm(category);
        if (n.contains("mi biblioteca") || n.contains("jellyfin")) return MI;
        for (String[] r : RULES) if (Pattern.compile(r[1]).matcher(n).find()) return r[0];
        return OTRAS;
    }

    static boolean isSpanish(String category) {
        return SPANISH.matcher(Text.norm(category)).find();
    }

    /** Año del título (el último 19xx/20xx que aparezca, normalmente el de «(AAAA)»); 0 si no hay. */
    static int yearOf(String name) {
        if (name == null) return 0;
        Matcher m = YEAR.matcher(name);
        int best = 0;
        while (m.find()) { try { best = Integer.parseInt(m.group(1)); } catch (Exception ignored) {} }
        return best;
    }

    public static Map<String, List<Item>> group(Map<String, List<Item>> byCategory) {
        Map<String, List<Item>> acc = new LinkedHashMap<>();
        Map<String, Set<String>> seen = new LinkedHashMap<>();
        for (Map.Entry<String, List<Item>> e : byCategory.entrySet()) {
            String genre = of(e.getKey());
            boolean spanish = isSpanish(e.getKey());
            for (Item it : e.getValue()) {
                if (it.url == null) continue;
                addTo(acc, seen, genre, it);
                if (spanish) addTo(acc, seen, ESP, it);
                int y = yearOf(it.name);
                if (y > 0) addTo(acc, seen, "Año " + y, it);
            }
        }
        // Orden: Mi biblioteca, Españolas, géneros (fijos), años (desc), Otras.
        Map<String, List<Item>> out = new LinkedHashMap<>();
        if (acc.containsKey(MI)) out.put(MI, acc.get(MI));
        if (acc.containsKey(ESP)) out.put(ESP, acc.get(ESP));
        for (String[] r : RULES) if (acc.containsKey(r[0])) out.put(r[0], acc.get(r[0]));
        TreeSet<Integer> years = new TreeSet<>(Collections.reverseOrder());
        for (String k : acc.keySet()) if (k.startsWith("Año ")) try { years.add(Integer.parseInt(k.substring(4))); } catch (Exception ignored) {}
        for (int y : years) out.put("Año " + y, acc.get("Año " + y));
        if (acc.containsKey(OTRAS)) out.put(OTRAS, acc.get(OTRAS));
        return out;
    }

    private static void addTo(Map<String, List<Item>> acc, Map<String, Set<String>> seen, String bucket, Item it) {
        List<Item> list = acc.get(bucket);
        if (list == null) { acc.put(bucket, list = new ArrayList<>()); seen.put(bucket, new java.util.HashSet<>()); }
        if (seen.get(bucket).add(it.url)) list.add(it);
    }
}
