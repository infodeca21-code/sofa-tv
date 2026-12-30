package tv.sofa.app.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Monta la lista usando la API de Xtream Codes (player_api.php), como hacen 8K/Smarters. */
public final class XtreamApi {
    private XtreamApi() {}

    /** True si la dirección es de un servicio Xtream (get.php con usuario y contraseña). */
    public static boolean looksXtream(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("get.php") && u.contains("username=") && u.contains("password=");
    }

    public static String base(String serviceUrl) {
        URI u = URI.create(serviceUrl);
        return u.getScheme() + "://" + u.getAuthority();
    }

    /** URL de una acción de la API: get_live_categories, get_live_streams, etc. */
    public static String action(String base, String user, String pass, String action) {
        try {
            return base + "/player_api.php?username=" + URLEncoder.encode(user, "UTF-8")
                    + "&password=" + URLEncoder.encode(pass, "UTF-8") + "&action=" + action;
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** URL de la guía corta (ahora/después) de un canal. */
    public static String shortEpgUrl(String base, String user, String pass, String streamId, int limit) {
        try {
            return base + "/player_api.php?username=" + URLEncoder.encode(user, "UTF-8")
                    + "&password=" + URLEncoder.encode(pass, "UTF-8")
                    + "&action=get_short_epg&stream_id=" + streamId + "&limit=" + limit;
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Extrae el stream_id de la URL de un canal en directo (…/live/u/p/ID.ts). */
    public static String streamId(String liveUrl) {
        if (liveUrl == null) return "";
        String file = liveUrl.substring(liveUrl.lastIndexOf('/') + 1);
        int dot = file.indexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    /** id de categoría -> nombre. */
    public static Map<String, String> categories(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.put(o.optString("category_id"), o.optString("category_name", "Sin categoría"));
            }
        } catch (JSONException ignored) {}
        return out;
    }

    public static List<Item> live(String json, Map<String, String> cats, String base, String user, String pass) {
        return streams(json, cats, base, user, pass, Item.Kind.LIVE);
    }

    public static List<Item> movies(String json, Map<String, String> cats, String base, String user, String pass) {
        return streams(json, cats, base, user, pass, Item.Kind.MOVIE);
    }

    private static List<Item> streams(String json, Map<String, String> cats, String base, String user, String pass, Item.Kind kind) {
        List<Item> out = new ArrayList<>();
        try {
            String u = URLEncoder.encode(user, "UTF-8"), p = URLEncoder.encode(pass, "UTF-8");
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String id = o.optString("stream_id");
                if (id.isEmpty()) continue;
                String name = o.optString("name", "Canal " + id);
                String group = cats.get(o.optString("category_id"));
                if (group == null) group = "Sin categoría";
                String logo = o.optString("stream_icon", "");
                String url;
                if (kind == Item.Kind.LIVE) {
                    url = base + "/live/" + u + "/" + p + "/" + id + ".ts";
                } else {
                    String ext = o.optString("container_extension", "mp4");
                    url = base + "/movie/" + u + "/" + p + "/" + id + "." + ext;
                }
                Item it = new Item(name, logo, group, url, o.optString("epg_channel_id", ""), kind);
                out.add(it);
            }
        } catch (JSONException | UnsupportedEncodingException ignored) {}
        return out;
    }

    /** Series: cada una queda como un Item con la url «series:ID» (los episodios se piden al abrirla). */
    public static List<Item> series(String json, Map<String, String> cats) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String id = o.optString("series_id");
                if (id.isEmpty()) continue;
                String group = cats.get(o.optString("category_id"));
                if (group == null) group = "Sin categoría";
                Item it = new Item(o.optString("name", "Serie " + id), o.optString("cover", ""), group,
                        "series:" + id, "", Item.Kind.SERIES);
                it.episodes = new ArrayList<>();   // marca «serie ya montada», se rellena al abrir
                out.add(it);
            }
        } catch (JSONException ignored) {}
        return out;
    }

    /** Episodios de una serie (get_series_info). */
    public static List<Item> episodes(String json, String base, String user, String pass) {
        List<Item> out = new ArrayList<>();
        try {
            String u = URLEncoder.encode(user, "UTF-8"), p = URLEncoder.encode(pass, "UTF-8");
            JSONObject eps = new JSONObject(json).optJSONObject("episodes");
            if (eps == null) return out;
            for (java.util.Iterator<String> it = eps.keys(); it.hasNext(); ) {
                String season = it.next();
                JSONArray arr = eps.optJSONArray(season);
                if (arr == null) continue;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject e = arr.getJSONObject(i);
                    String id = e.optString("id");
                    String ext = e.optString("container_extension", "mp4");
                    String num = e.optString("episode_num");
                    String t = e.optString("title", "Episodio " + num);
                    String name = (num.isEmpty() ? "" : num + ". ") + t;
                    out.add(new Item(name, "", "Temporada " + season, base + "/series/" + u + "/" + p + "/" + id + "." + ext, "", Item.Kind.SERIES));
                }
            }
        } catch (JSONException | UnsupportedEncodingException ignored) {}
        return out;
    }
}
