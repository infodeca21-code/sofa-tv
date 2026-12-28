package tv.sofa.app.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Una lista ya ordenada por tipo de contenido y categoría. */
public final class Catalog {
    public enum Part { LIVE, SPORTS, MOVIES, SERIES, ADULT }

    public final List<Item> raw;
    private final Map<Part, Map<String, List<Item>>> parts = new EnumMap<>(Part.class);
    private final Map<String, Item> byName = new HashMap<>(), byKey = new HashMap<>(), byTvg = new HashMap<>();

    /** @param adultOverrides categorías que el usuario ha marcado (true) o desmarcado (false) a mano */
    public Catalog(List<Item> raw, Map<String, Boolean> adultOverrides) {
        this(raw, adultOverrides, java.util.Collections.<String, Boolean>emptyMap());
    }

    /** @param sportsOverrides categorías que el usuario fuerza a Deportes (true) o saca de ahí (false) */
    public Catalog(List<Item> raw, Map<String, Boolean> adultOverrides, Map<String, Boolean> sportsOverrides) {
        this.raw = raw;
        for (Part p : Part.values()) parts.put(p, new LinkedHashMap<String, List<Item>>());
        Map<String, Boolean> adultGroups = new HashMap<>();
        Map<String, Item> shows = new HashMap<>();
        for (Item i : raw) {
            Boolean adult = adultGroups.get(i.group);
            if (adult == null) {
                Boolean manual = adultOverrides.get(i.group);
                adultGroups.put(i.group, adult = manual != null ? manual : AdultFilter.group(i.group));
            }
            boolean cleared = Boolean.FALSE.equals(adultOverrides.get(i.group));
            i.adult = adult || (!cleared && AdultFilter.name(i.name));

            Item shown = i;
            if (i.kind == Item.Kind.SERIES && (i.url.startsWith("series:") || i.url.startsWith("jf:"))) {
                // Serie ya montada (API de Xtream o Jellyfin): va directa, sin reagrupar episodios.
            } else if (i.kind == Item.Kind.SERIES) {
                String show = M3uParser.showName(i.name);
                if (show == null) show = i.name;
                String id = i.group + "\n" + i.adult + "\n" + Text.norm(show);
                Item s = shows.get(id);
                if (s != null) { s.episodes.add(i); continue; }
                shown = new Item(show, i.logo, i.group, "", "", Item.Kind.SERIES);
                shown.adult = i.adult;
                shown.episodes = new ArrayList<>();
                shown.episodes.add(i);
                shows.put(id, shown);
            }
            Part p;
            if (shown.adult) {
                p = Part.ADULT;
            } else if (shown.kind == Item.Kind.LIVE) {
                Boolean sport = sportsOverrides.get(shown.group);
                p = (sport != null ? sport : SportsFilter.matches(shown.group) || SportsFilter.matches(shown.name))
                        ? Part.SPORTS : Part.LIVE;
            } else {
                p = shown.kind == Item.Kind.MOVIE ? Part.MOVIES : Part.SERIES;
            }
            Map<String, List<Item>> groups = parts.get(p);
            List<Item> list = groups.get(shown.group);
            if (list == null) groups.put(shown.group, list = new ArrayList<>());
            list.add(shown);
            index(byName, shown.kind + Text.norm(shown.name), shown);
            index(byKey, shown.kind + Text.key(shown.name), shown);
            if (shown.kind == Item.Kind.LIVE && !shown.tvgId.isEmpty()) index(byTvg, Text.norm(shown.tvgId), shown);
        }
    }

    private static void index(Map<String, Item> map, String key, Item item) {
        if (!map.containsKey(key)) map.put(key, item);
    }

    public Map<String, List<Item>> part(Part p) { return Collections.unmodifiableMap(parts.get(p)); }

    /** El mismo contenido en esta lista: nombre exacto, luego nombre sin calidad, luego identificador. */
    public Item find(String name, String tvgId, Item.Kind kind) {
        Item i = byName.get(kind + Text.norm(name));
        if (i == null) i = byKey.get(kind + Text.key(name));
        if (i == null && kind == Item.Kind.LIVE && !tvgId.isEmpty()) i = byTvg.get(Text.norm(tvgId));
        return i;
    }

    /** Busca todas las palabras, en cualquier orden. Nunca devuelve contenido para adultos. */
    public List<Item> search(String query, int max) {
        String[] words = Text.norm(query).split("\\s+");
        List<Item> out = new ArrayList<>();
        if (words[0].isEmpty()) return out;
        for (Part p : new Part[]{Part.LIVE, Part.SPORTS, Part.MOVIES, Part.SERIES}) {
            for (List<Item> list : parts.get(p).values()) {
                next:
                for (Item i : list) {
                    String n = Text.norm(i.name);
                    for (String w : words) if (!n.contains(w)) continue next;
                    out.add(i);
                    if (out.size() >= max) return out;
                }
            }
        }
        return out;
    }
}
