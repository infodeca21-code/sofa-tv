package tv.sofa.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reagrupa las categorías del proveedor (pelis/series) en géneros limpios y años. */
public final class Genres {
    private static final String[][] RULES = {
            {"Terror", "terror|horror"},
            {"Comedia", "comedia|comedy"},
            {"Acción", "accion|action"},
            {"Aventura", "aventura|adventure"},
            {"Drama", "drama"},
            {"Ciencia ficción", "ciencia ?ficcion|sci-?fi|cienciaficcion"},
            {"Fantasía", "fantasia|fantasy"},
            {"Animación", "animacion|anime|animation"},
            {"Infantil y familia", "infantil|familia|familias|kids|disney|junior"},
            {"Documental", "documental|docu"},
            {"Romance", "romance|romantic|romanti"},
            {"Suspense", "suspense|suspenso|thriller|intriga"},
            {"Crimen", "crimen|policiac|policial|mafia|crime"},
            {"Bélico", "belico|guerra|war"},
            {"Western", "western|oeste"},
            {"Musical", "musical"},
    };
    private static final Pattern YEAR = Pattern.compile("\\b(19\\d{2}|20\\d{2})\\b");

    private Genres() {}

    /** Devuelve el género limpio de una categoría, o «Año XXXX», o «Otras». */
    public static String of(String category) {
        String n = Text.norm(category);
        if (n.contains("mi biblioteca") || n.contains("jellyfin")) return "Mi biblioteca";
        for (String[] r : RULES) if (Pattern.compile(r[1]).matcher(n).find()) return r[0];
        Matcher m = YEAR.matcher(category);
        if (m.find()) return "Año " + m.group(1);
        return "Otras";
    }

    /** Agrupa por género. Ordena: años (desc, 2026 primero), luego géneros fijos, luego «Otras». Sin duplicados. */
    public static Map<String, List<Item>> group(Map<String, List<Item>> byCategory) {
        Map<String, List<Item>> acc = new LinkedHashMap<>();
        Map<String, java.util.Set<String>> seen = new LinkedHashMap<>();
        for (Map.Entry<String, List<Item>> e : byCategory.entrySet()) {
            String g = of(e.getKey());
            List<Item> list = acc.get(g);
            if (list == null) { acc.put(g, list = new ArrayList<>()); seen.put(g, new java.util.HashSet<>()); }
            java.util.Set<String> urls = seen.get(g);
            for (Item it : e.getValue()) if (it.url != null && urls.add(it.url)) list.add(it);
        }
        // Orden final: «Mi biblioteca» primero, luego años (desc, 2026 arriba), luego géneros, luego «Otras».
        Map<String, List<Item>> out = new LinkedHashMap<>();
        if (acc.containsKey("Mi biblioteca")) out.put("Mi biblioteca", acc.get("Mi biblioteca"));
        TreeSet<Integer> years = new TreeSet<>(java.util.Collections.reverseOrder());
        for (String k : acc.keySet()) if (k.startsWith("Año ")) try { years.add(Integer.parseInt(k.substring(4))); } catch (Exception ignored) {}
        for (int y : years) out.put("Año " + y, acc.get("Año " + y));
        for (String[] r : RULES) if (acc.containsKey(r[0])) out.put(r[0], acc.get(r[0]));
        if (acc.containsKey("Otras")) out.put("Otras", acc.get("Otras"));
        return out;
    }
}
