package tv.sofa.app.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lee listas M3U línea a línea, para no agotar la memoria de la tele. */
public final class M3uParser {
    static final Pattern EPISODE = Pattern.compile(
            "^(.*?)[\\s._\\-]*\\b(?:S(\\d{1,2})\\s*E(\\d{1,4})|(\\d{1,2})x(\\d{2,3}))\\b.*$", Pattern.CASE_INSENSITIVE);

    private M3uParser() {}

    public static List<Item> parse(Reader reader) throws IOException {
        BufferedReader in = reader instanceof BufferedReader ? (BufferedReader) reader : new BufferedReader(reader, 1 << 16);
        List<Item> out = new ArrayList<>();
        Map<String, String> groups = new HashMap<>();   // reutiliza los textos repetidos
        String info = null, extGroup = null, line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF")) { info = line; extGroup = null; continue; }
            if (line.startsWith("#EXTGRP:")) { extGroup = line.substring(8).trim(); continue; }
            if (line.startsWith("#") || info == null) continue;

            String name = title(info);
            if (name.isEmpty()) name = attr(info, "tvg-name");
            String group = attr(info, "group-title");
            if (group.isEmpty() && extGroup != null) group = extGroup;
            if (group.isEmpty()) group = "Sin categoría";
            String known = groups.get(group);
            if (known == null) groups.put(group, known = group);
            if (!name.isEmpty()) {
                out.add(new Item(name, attr(info, "tvg-logo"), known, line, attr(info, "tvg-id"), kind(line, name)));
            }
            info = null;
        }
        return out;
    }

    static Item.Kind kind(String url, String name) {
        String u = url.toLowerCase(Locale.ROOT);
        if (u.contains("/series/")) return Item.Kind.SERIES;
        if (u.contains("/movie/")) return Item.Kind.MOVIE;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        if (u.endsWith(".mkv") || u.endsWith(".mp4") || u.endsWith(".avi") || u.endsWith(".m4v")) {
            return EPISODE.matcher(name).matches() ? Item.Kind.SERIES : Item.Kind.MOVIE;
        }
        return Item.Kind.LIVE;
    }

    /** Nombre de la serie, o null si el título no lleva temporada y episodio. */
    static String showName(String title) {
        Matcher m = EPISODE.matcher(title);
        return m.matches() && !m.group(1).trim().isEmpty() ? m.group(1).trim() : null;
    }

    private static String attr(String line, String key) {
        int i = line.indexOf(key + "=\"");
        if (i < 0) return "";
        int from = i + key.length() + 2, to = line.indexOf('"', from);
        return to < 0 ? "" : line.substring(from, to).trim();
    }

    private static String title(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) return line.substring(i + 1).trim();
        }
        return line.substring(line.lastIndexOf(',') + 1).trim();   // comillas mal cerradas
    }
}
