package tv.sofa.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tv.sofa.app.core.Favorites;
import tv.sofa.app.core.ListUrl;
import tv.sofa.app.core.Slot;

/** Todo lo que la app recuerda entre sesiones. */
public final class Store {
    private final Context ctx;
    private final SharedPreferences p;

    public Store(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.p = this.ctx.getSharedPreferences("sofa", Context.MODE_PRIVATE);
        if (!p.contains("tpl_NORMAL"))
            p.edit().putString("tpl_NORMAL", "https://pro.ffibo.xyz/get.php?username={USER}&password={PASS}&type=m3u_plus&output=ts")
                    .putString("tpl_VPN", "https://apps.ffibo.xyz/get.php?username={USER}&password={PASS}&type=m3u_plus&output=ts")
                    .apply();
    }

    // --- Listas: servidor (plantilla, editable por web) + usuario/contraseña (lo único que toca el usuario) ---
    /** Plantilla del servidor, con {USER} y {PASS}; o una URL directa. */
    public String template(Slot s) { return p.getString("tpl_" + s, ""); }
    public void setTemplate(Slot s, String tpl) { p.edit().putString("tpl_" + s, tpl.trim()).apply(); }

    /** Usuario y contraseña, los mismos para las dos listas. */
    public String user() { return p.getString("user", ""); }
    public String pass() { return p.getString("pass", ""); }
    public void setCreds(String user, String pass) { p.edit().putString("user", user.trim()).putString("pass", pass).apply(); }

    /** Dirección M3U final de la ranura, o vacío si aún faltan datos. */
    public String listUrl(Slot s) { return ListUrl.fromTemplate(template(s), user(), pass()); }
    public boolean hasList(Slot s) { return !listUrl(s).isEmpty(); }

    public File cache(Slot s) { return new File(ctx.getFilesDir(), "list_" + s + ".m3u"); }

    /** Caduca la copia en disco para forzar descarga la próxima vez. */
    public void invalidateCache() { cache(Slot.NORMAL).delete(); cache(Slot.VPN).delete(); }

    // --- Motor de VPN: interna (WireGuard) o abrir la app de Surfshark ---
    public enum Engine { INTERNAL, SURFSHARK_APP }
    public Engine engine() {
        try { return Engine.valueOf(p.getString("engine", "INTERNAL")); }
        catch (IllegalArgumentException e) { return Engine.INTERNAL; }
    }
    public void setEngine(Engine e) { p.edit().putString("engine", e.name()).apply(); }

    // --- Modo de VPN ---
    public Slot.Mode mode() {
        try { return Slot.Mode.valueOf(p.getString("mode", "AUTO")); }
        catch (IllegalArgumentException e) { return Slot.Mode.AUTO; }
    }
    public void setMode(Slot.Mode m) { p.edit().putString("mode", m.name()).apply(); }

    // --- Archivos WireGuard de Surfshark (cifrados) ---
    private File vpnDir() { File d = new File(ctx.getFilesDir(), "vpn"); d.mkdirs(); return d; }

    public List<String> vpnCountries() {
        List<String> out = new ArrayList<>();
        File[] fs = vpnDir().listFiles();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".enc")) out.add(f.getName().substring(0, f.getName().length() - 4));
        java.util.Collections.sort(out);
        return out;
    }

    /** Guarda un archivo .conf cifrado, con nombre legible (clave del mapa). */
    public void putVpn(String label, String confText) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(vpnDir(), safe(label) + ".enc"))) {
            o.write(Crypto.encrypt(confText));
        }
    }

    public String vpnConf(String label) throws Exception {
        File f = new File(vpnDir(), safe(label) + ".enc");
        byte[] b = new byte[(int) f.length()];
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int n = 0, r; while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r; }
        return Crypto.decrypt(b);
    }

    public void deleteVpn(String label) { new File(vpnDir(), safe(label) + ".enc").delete(); }

    public String currentCountry() { return p.getString("country", ""); }
    public void setCurrentCountry(String c) { p.edit().putString("country", c).apply(); }

    private static String safe(String s) { return s.replaceAll("[^A-Za-z0-9 ._·-]", "_"); }

    // --- Último error (diagnóstico) ---
    public String lastCrash() {
        java.io.File f = new java.io.File(ctx.getFilesDir(), "last_crash.txt");
        if (!f.exists()) return "";
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0, r; while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new String(b, 0, n, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    // --- Identificador (User-Agent) ---
    public String userAgent() { return p.getString("ua", Agent.DEFAULT); }
    public void setUserAgent(String ua) { p.edit().putString("ua", ua.trim().isEmpty() ? Agent.DEFAULT : ua.trim()).apply(); }

    // --- Continuar viendo (recientes) ---
    public java.util.List<tv.sofa.app.core.Item> recents() {
        java.util.List<tv.sofa.app.core.Item> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                out.add(new tv.sofa.app.core.Item(o.getString("n"), o.optString("l"), "", o.optString("u"), "",
                        tv.sofa.app.core.Item.Kind.valueOf(o.getString("k"))));
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void addRecent(tv.sofa.app.core.Item it) {
        if (it.url == null || it.url.isEmpty()) return;
        // «Continuar viendo» es solo para pelis y series, no para canales en directo.
        if (it.kind != tv.sofa.app.core.Item.Kind.MOVIE && it.kind != tv.sofa.app.core.Item.Kind.SERIES) return;
        try {
            org.json.JSONArray old = new org.json.JSONArray(p.getString("recents", "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            out.put(new org.json.JSONObject().put("n", it.name).put("u", it.url).put("l", it.logo).put("k", it.kind.name()));
            for (int i = 0; i < old.length() && out.length() < 20; i++) {
                if (!old.getJSONObject(i).optString("u").equals(it.url)) out.put(old.getJSONObject(i));
            }
            p.edit().putString("recents", out.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Quita un título de «Continuar viendo» (por url) y olvida su posición. */
    public void removeRecent(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            org.json.JSONArray old = new org.json.JSONArray(p.getString("recents", "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            for (int i = 0; i < old.length(); i++) {
                if (!old.getJSONObject(i).optString("u").equals(url)) out.put(old.getJSONObject(i));
            }
            p.edit().putString("recents", out.toString()).apply();
        } catch (Exception ignored) {}
        clearPosition(url);
    }

    // --- Posiciones de reproducción (continuar viendo) ---
    /** Posición guardada (ms) de una peli/episodio, o 0 si no hay. */
    public long getPosition(String url) {
        if (url == null || url.isEmpty()) return 0;
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("positions", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (url.equals(o.optString("u"))) return o.optLong("p");
            }
        } catch (Exception ignored) {}
        return 0;
    }

    /** Guarda la posición. Si está casi al final o al principio, la olvida (se considera vista). */
    public void savePosition(String url, long pos, long dur) {
        if (url == null || url.isEmpty()) return;
        try {
            org.json.JSONArray old = new org.json.JSONArray(p.getString("positions", "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            boolean keep = pos > 10000 && (dur <= 0 || pos < dur - 15000);
            if (keep) out.put(new org.json.JSONObject().put("u", url).put("p", pos).put("d", dur));
            for (int i = 0; i < old.length() && out.length() < 80; i++) {
                if (!old.getJSONObject(i).optString("u").equals(url)) out.put(old.getJSONObject(i));
            }
            p.edit().putString("positions", out.toString()).apply();
        } catch (Exception ignored) {}
    }

    public void clearPosition(String url) { savePosition(url, 0, 1); }

    /** % visto (1-99) de una peli/serie empezada, o 0 si no hay progreso o no se sabe la duración. */
    public int getPercent(String url) {
        if (url == null || url.isEmpty()) return 0;
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("positions", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (url.equals(o.optString("u"))) {
                    long pos = o.optLong("p"), dur = o.optLong("d");
                    if (dur <= 0 || pos <= 0) return 0;
                    int pct = (int) (pos * 100 / dur);
                    return Math.max(1, Math.min(99, pct));
                }
            }
        } catch (Exception ignored) {}
        return 0;
    }

    // --- Jellyfin (mi biblioteca) ---
    public String jfHost() { return p.getString("jf_host", ""); }
    public String jfUser() { return p.getString("jf_user", ""); }
    public String jfToken() { return p.getString("jf_token", ""); }
    public String jfUserId() { return p.getString("jf_uid", ""); }
    public boolean jfOn() { return !jfHost().isEmpty() && !jfToken().isEmpty(); }
    public void setJellyfin(String host, String user, String token, String userId) {
        p.edit().putString("jf_host", host).putString("jf_user", user)
                .putString("jf_token", token).putString("jf_uid", userId).apply();
    }
    public void clearJellyfin() {
        p.edit().remove("jf_host").remove("jf_user").remove("jf_token").remove("jf_uid").apply();
    }

    // --- Vistos (marcar como visto) ---
    public boolean isWatched(String url) {
        if (url == null) return false;
        return new java.util.HashSet<>(p.getStringSet("watched", new java.util.HashSet<>())).contains(url);
    }
    public void setWatched(String url, boolean on) {
        if (url == null || url.isEmpty()) return;
        java.util.Set<String> s = new java.util.HashSet<>(p.getStringSet("watched", new java.util.HashSet<>()));
        if (on) s.add(url); else s.remove(url);
        p.edit().putStringSet("watched", s).apply();
        if (on) clearPosition(url);   // al marcar visto, deja de estar «a medias»
    }

    // --- Favoritos ---
    public Favorites favorites() { return Favorites.fromJson(p.getString("favs", "[]")); }
    public void saveFavorites(Favorites f) { p.edit().putString("favs", f.toJson()).apply(); }

    // --- PIN de adultos ---
    public boolean hasPin() { return p.contains("pin"); }
    public String pinHash() { return p.getString("pin", ""); }
    public void setPin(String hash) { p.edit().putString("pin", hash).apply(); }

    // --- Reclasificación manual de categorías ---
    public Map<String, Boolean> overrides(String kind) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(p.getString("ov_" + kind, "{}"));
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); m.put(k, o.getBoolean(k)); }
        } catch (JSONException ignored) {}
        return m;
    }
    public void setOverride(String kind, String group, Boolean value) {
        Map<String, Boolean> m = overrides(kind);
        if (value == null) m.remove(group); else m.put(group, value);
        JSONObject o = new JSONObject();
        try { for (Map.Entry<String, Boolean> e : m.entrySet()) o.put(e.getKey(), e.getValue()); } catch (JSONException ignored) {}
        p.edit().putString("ov_" + kind, o.toString()).apply();
    }
}
