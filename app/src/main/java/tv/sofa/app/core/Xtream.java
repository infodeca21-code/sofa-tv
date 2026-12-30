package tv.sofa.app.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Ficha de películas y series mediante la API de Xtream Codes (player_api.php). */
public final class Xtream {
    public static final class Info {
        public String plot = "", cast = "", genre = "", rating = "", releaseDate = "", director = "", poster = "", duration = "";
        public int seasons = 0;
    }

    public static final class Episode {
        public final String id, title, season;
        public Episode(String id, String title, String season) { this.id = id; this.title = title; this.season = season; }
    }

    private Xtream() {}

    /** El id del flujo es el nombre del archivo sin extensión: …/movie/u/p/12345.mkv → 12345. */
    public static String streamId(String url) {
        if (url == null) return "";
        int q = url.indexOf('?'); if (q >= 0) url = url.substring(0, q);
        int slash = url.lastIndexOf('/');
        String last = slash >= 0 ? url.substring(slash + 1) : url;
        int dot = last.lastIndexOf('.');
        return dot > 0 ? last.substring(0, dot) : last;
    }

    /** True si la URL parece de un servicio Xtream (tiene /movie/ o /series/). */
    public static boolean isXtream(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("/movie/") || u.contains("/series/");
    }

    /** Construye la llamada a player_api.php a partir de cualquier URL del servicio. */
    public static String api(String serviceUrl, String user, String pass, String action, String idKey, String id) {
        try {
            URI u = URI.create(serviceUrl);
            String base = u.getScheme() + "://" + u.getAuthority();
            String url = base + "/player_api.php?username=" + URLEncoder.encode(user, "UTF-8")
                    + "&password=" + URLEncoder.encode(pass, "UTF-8") + "&action=" + action;
            if (idKey != null && id != null) url += "&" + idKey + "=" + URLEncoder.encode(id, "UTF-8");
            return url;
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Info parseVodInfo(String json) {
        Info info = new Info();
        try {
            JSONObject o = new JSONObject(json).optJSONObject("info");
            if (o == null) return info;
            info.plot = first(o, "plot", "description", "overview");
            info.cast = first(o, "cast", "actors");
            info.genre = o.optString("genre", "");
            info.rating = o.optString("rating", "");
            info.releaseDate = first(o, "releasedate", "release_date", "releaseDate");
            info.director = o.optString("director", "");
            info.poster = first(o, "movie_image", "cover_big", "poster_path");
            info.duration = o.optString("duration", "");                 // «01:47:00»
            if (info.duration.isEmpty()) {
                int secs = o.optInt("duration_secs", 0);
                int ert = o.optInt("episode_run_time", 0);               // minutos
                if (secs > 0) info.duration = hms(secs);
                else if (ert > 0) info.duration = hms(ert * 60);
            }
        } catch (JSONException ignored) {}
        return info;
    }

    private static String hms(int totalSecs) {
        int h = totalSecs / 3600, m = (totalSecs % 3600) / 60;
        return String.format(java.util.Locale.US, "%02d:%02d:00", h, m);
    }

    /** Devuelve ficha + episodios de una serie (get_series_info). */
    public static Info parseSeriesInfo(String json, List<Episode> episodesOut) {
        Info info = new Info();
        try {
            JSONObject root = new JSONObject(json);
            JSONObject o = root.optJSONObject("info");
            if (o != null) {
                info.plot = first(o, "plot", "description", "overview");
                info.cast = first(o, "cast", "actors");
                info.genre = o.optString("genre", "");
                info.rating = o.optString("rating", "");
                info.releaseDate = first(o, "releaseDate", "releasedate", "release_date");
                info.director = o.optString("director", "");
                info.poster = first(o, "cover", "cover_big");
            }
            JSONObject eps = root.optJSONObject("episodes");
            if (eps != null) {
                int s = 0;
                for (java.util.Iterator<String> it = eps.keys(); it.hasNext(); ) { String k = it.next(); if (!k.equals("0")) s++; }
                info.seasons = s;
            }
            if (eps != null && episodesOut != null) {
                for (java.util.Iterator<String> it = eps.keys(); it.hasNext(); ) {
                    String season = it.next();
                    JSONArray arr = eps.optJSONArray(season);
                    if (arr == null) continue;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject e = arr.getJSONObject(i);
                        episodesOut.add(new Episode(e.optString("id"),
                                e.optString("title", "Episodio " + e.optString("episode_num")), season));
                    }
                }
            }
        } catch (JSONException ignored) {}
        return info;
    }

    /** URL de reproducción de un episodio de serie. */
    public static String seriesEpisodeUrl(String serviceUrl, String user, String pass, String episodeId, String ext) {
        try {
            URI u = URI.create(serviceUrl);
            return u.getScheme() + "://" + u.getAuthority() + "/series/"
                    + URLEncoder.encode(user, "UTF-8") + "/" + URLEncoder.encode(pass, "UTF-8") + "/"
                    + episodeId + "." + (ext == null || ext.isEmpty() ? "mkv" : ext);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String first(JSONObject o, String... keys) {
        for (String k : keys) { String v = o.optString(k, ""); if (!v.isEmpty() && !"null".equals(v)) return v; }
        return "";
    }
}
