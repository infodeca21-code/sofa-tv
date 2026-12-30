package tv.sofa.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import tv.sofa.app.core.Item;

/**
 * Integración con Jellyfin (solo por IP): lista las pelis y series del usuario y da la URL de
 * reproducción directa. Cada usuario configura su propio servidor; no hay nada fijo en el código.
 */
final class Jellyfin {
    static final String GROUP = "Mi biblioteca";
    private static final String AUTH =
            "MediaBrowser Client=\"SofaTV\", Device=\"AndroidTV\", DeviceId=\"sofatv\", Version=\"1.0\"";

    private Jellyfin() {}

    /** Cabecera de autorización de Jellyfin con el token (la que piden las versiones nuevas). */
    static String authHeader(String token) {
        return "MediaBrowser Token=\"" + token + "\", Client=\"SofaTV\", Device=\"AndroidTV\", DeviceId=\"sofatv\", Version=\"1.0\"";
    }

    static String normHost(String host) {
        host = host == null ? "" : host.trim();
        if (host.isEmpty()) return "";
        if (!host.startsWith("http://") && !host.startsWith("https://")) host = "http://" + host;
        while (host.endsWith("/")) host = host.substring(0, host.length() - 1);
        return host;
    }

    /** Autentica por usuario y contraseña. Devuelve {token, userId} o lanza excepción. */
    static String[] authenticate(String host, String user, String pass) throws Exception {
        host = normHost(host);
        HttpURLConnection c = (HttpURLConnection) new URL(host + "/Users/AuthenticateByName").openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        // Jellyfin 10.10+ exige la cabecera «Authorization»; las antiguas usan «X-Emby-Authorization».
        c.setRequestProperty("Authorization", AUTH);
        c.setRequestProperty("X-Emby-Authorization", AUTH);
        String body = new JSONObject().put("Username", user).put("Pw", pass).toString();
        try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes("UTF-8")); }
        int code = c.getResponseCode();
        if (code != 200) {
            String err = readErr(c);
            throw new IllegalStateException("jf_auth_" + code + (err.isEmpty() ? "" : " · " + err));
        }
        JSONObject o = new JSONObject(read(c));
        return new String[]{o.getString("AccessToken"), o.getJSONObject("User").getString("Id")};
    }

    /** Pelis y series del usuario como Items para inyectar en el catálogo. */
    static List<Item> catalog(String host, String token, String userId) throws Exception {
        List<Item> out = new ArrayList<>();
        add(out, normHost(host), token, userId, "Movie", Item.Kind.MOVIE, "jf:movie:");
        add(out, normHost(host), token, userId, "Series", Item.Kind.SERIES, "jf:series:");
        return out;
    }

    private static void add(List<Item> out, String host, String token, String userId,
                            String type, Item.Kind kind, String prefix) throws Exception {
        String u = host + "/Users/" + userId + "/Items?IncludeItemTypes=" + type
                + "&Recursive=true&Fields=ProductionYear,CommunityRating,RunTimeTicks,ChildCount&SortBy=SortName&Limit=5000&api_key=" + token;
        JSONArray a = new JSONObject(get(u, token)).optJSONArray("Items");
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject it = a.getJSONObject(i);
            String id = it.getString("Id");
            int year = it.optInt("ProductionYear", 0);
            String name = it.optString("Name") + (year > 0 ? " (" + year + ")" : "");
            String logo = host + "/Items/" + id + "/Images/Primary?maxHeight=480&api_key=" + token;
            double rating = it.optDouble("CommunityRating", 0);
            if (rating > 0) RATINGS.put(prefix + id, String.valueOf(rating));
            if (kind == Item.Kind.SERIES) {
                int seasons = it.optInt("ChildCount", 0);
                if (seasons > 0) METAS.put(prefix + id, seasons + " temp.");
            } else {
                long ticks = it.optLong("RunTimeTicks", 0);
                int mins = (int) (ticks / 600000000L);   // 1 min = 600.000.000 ticks (100 ns)
                if (mins > 0) METAS.put(prefix + id, mins >= 60 ? (mins / 60) + "h " + (mins % 60) + "m" : mins + "m");
            }
            out.add(new Item(name, logo, GROUP, prefix + id, "", kind));
        }
    }

    /** Valoración (texto, /10) por url de item Jellyfin, poblada al cargar el catálogo. */
    static final java.util.Map<String, String> RATINGS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Meta (duración / nº temporadas) por url de item Jellyfin. */
    static final java.util.Map<String, String> METAS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Episodios de una serie, agrupados por temporada; url = jf:play:&lt;id&gt;. */
    static List<Item> episodes(String host, String token, String userId, String seriesId) throws Exception {
        host = normHost(host);
        String u = host + "/Shows/" + seriesId + "/Episodes?userId=" + userId + "&api_key=" + token;
        JSONArray a = new JSONObject(get(u, token)).optJSONArray("Items");
        List<Item> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject it = a.getJSONObject(i);
            String id = it.getString("Id");
            int season = it.optInt("ParentIndexNumber", 1);
            int ep = it.optInt("IndexNumber", i + 1);
            String name = "T" + season + "E" + ep + "  " + it.optString("Name");
            String logo = host + "/Items/" + id + "/Images/Primary?maxHeight=300&api_key=" + token;
            out.add(new Item(name, logo, "Temporada " + season, "jf:play:" + id, "", Item.Kind.SERIES));
        }
        return out;
    }

    /**
     * Flujo oficial de Jellyfin: pide PlaybackInfo forzando HLS (por segmentos) y devuelve la URL
     * del .m3u8 a reproducir. Así ExoPlayer no hace saltos a archivos gigantes (que dan 416 en MKV)
     * y el servidor adapta el formato si hace falta. Si no hubiera transcodificación, cae a descarga.
     */
    static String playbackUrl(String host, String token, String userId, String itemId) throws Exception {
        host = normHost(host);
        // DirectPlayProfiles vacío: siempre por HLS (evita el 416 de los MKV grandes). Pero la lista
        // amplia de códecs hace que Jellyfin COPIE el vídeo/audio (remux) en vez de recodificar cuando
        // el formato ya es compatible con ExoPlayer/Shield → carga mínima en Jarvis.
        String profile = "{\"UserId\":\"" + userId + "\",\"MaxStreamingBitrate\":120000000,"
                + "\"DeviceProfile\":{\"MaxStreamingBitrate\":120000000,\"DirectPlayProfiles\":[],"
                + "\"TranscodingProfiles\":[{\"Container\":\"ts\",\"Type\":\"Video\","
                + "\"VideoCodec\":\"h264,hevc,mpeg2video,mpeg4,vp9,av1\","
                + "\"AudioCodec\":\"aac,ac3,eac3,mp3,flac,opus,vorbis\","
                + "\"Protocol\":\"hls\",\"Context\":\"Streaming\"}]}}";
        HttpURLConnection c = (HttpURLConnection) new URL(host + "/Items/" + itemId + "/PlaybackInfo?userId=" + userId).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Authorization", authHeader(token));
        try (OutputStream os = c.getOutputStream()) { os.write(profile.getBytes("UTF-8")); }
        if (c.getResponseCode() != 200) throw new IllegalStateException("jf_pb_" + c.getResponseCode() + " " + readErr(c));
        JSONObject o = new JSONObject(read(c));
        JSONArray ms = o.optJSONArray("MediaSources");
        if (ms != null && ms.length() > 0) {
            String turl = ms.getJSONObject(0).optString("TranscodingUrl", "");
            if (!turl.isEmpty()) return host + turl;   // HLS (.m3u8)
        }
        return streamUrl(host, token, itemId);          // reserva: descarga directa
    }

    /** Diagnóstico: pide el archivo con un rango pequeño y devuelve lo que responde el servidor. */
    static String probe(String host, String token, String itemId) {
        HttpURLConnection c = null;
        try {
            String u = streamUrl(host, token, itemId);
            c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(8000);
            c.setRequestProperty("Authorization", authHeader(token));
            c.setRequestProperty("Range", "bytes=0-1");
            int code = c.getResponseCode();
            String out = "HTTP " + code
                    + "\nContent-Length: " + c.getHeaderField("Content-Length")
                    + "\nContent-Range: " + c.getHeaderField("Content-Range")
                    + "\nAccept-Ranges: " + c.getHeaderField("Accept-Ranges")
                    + "\nContent-Type: " + c.getHeaderField("Content-Type");
            if (code != 200 && code != 206) {
                String err = readErr(c);
                if (!err.isEmpty()) out += "\n" + err;
            }
            return out;
        } catch (Exception e) {
            return "Fallo de conexión: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static String streamUrl(String host, String token, String itemId) {
        // Descarga directa del archivo original: manda Content-Length y soporta rangos bien.
        // (El endpoint /Videos/.../stream?static=true va «chunked» y provoca errores 416.)
        return normHost(host) + "/Items/" + itemId + "/Download?api_key=" + token;
    }

    /** Resuelve una url «jf:movie:id» / «jf:play:id» a la URL real de reproducción. */
    static String resolve(String host, String token, String jfUrl) {
        int c = jfUrl.indexOf(':', 3);
        String id = c >= 0 ? jfUrl.substring(c + 1) : jfUrl;
        return streamUrl(host, token, id);
    }

    private static String get(String url, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(20000);
        // Token por cabecera: las versiones nuevas de Jellyfin ya no aceptan api_key por URL.
        String auth = authHeader(token);
        c.setRequestProperty("Authorization", auth);
        c.setRequestProperty("X-Emby-Authorization", auth);
        c.setRequestProperty("X-Emby-Token", token);
        c.setRequestProperty("Accept", "application/json");
        if (c.getResponseCode() != 200) throw new IllegalStateException("jf_" + c.getResponseCode() + " " + readErr(c));
        return read(c);
    }

    private static String readErr(HttpURLConnection c) {
        try (InputStream in = c.getErrorStream()) {
            if (in == null) return "";
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            String s = b.toString("UTF-8").trim().replaceAll("\\s+", " ");
            return s.length() > 160 ? s.substring(0, 160) : s;
        } catch (Exception e) { return ""; }
    }

    private static String read(HttpURLConnection c) throws Exception {
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }
}
