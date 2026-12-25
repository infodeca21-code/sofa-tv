package tv.sofa.app.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Favoritos en carpetas, comunes a las dos listas. */
public final class Favorites {
    public static final class Fav {
        public final String name, tvgId, logo;
        public final Item.Kind kind;
        public final boolean adult;

        Fav(String name, String tvgId, String logo, Item.Kind kind, boolean adult) {
            this.name = name;
            this.tvgId = tvgId;
            this.logo = logo;
            this.kind = kind;
            this.adult = adult;
        }
    }

    public static final class Folder {
        public String name;
        public final List<Fav> favs = new ArrayList<>();

        Folder(String name) { this.name = name; }
    }

    public final List<Folder> folders = new ArrayList<>();

    public Folder folder(String name) {
        for (Folder f : folders) if (f.name.equalsIgnoreCase(name.trim())) return f;
        Folder f = new Folder(name.trim());
        folders.add(f);
        return f;
    }

    public void add(Folder folder, Item i) {
        for (Fav f : folder.favs) if (f.kind == i.kind && Text.norm(f.name).equals(Text.norm(i.name))) return;
        folder.favs.add(new Fav(i.name, i.tvgId, i.logo, i.kind, i.adult));
    }

    public static <T> void move(List<T> list, T what, int delta) {
        int from = list.indexOf(what), to = from + delta;
        if (from >= 0 && to >= 0 && to < list.size()) Collections.swap(list, from, to);
    }

    public String toJson() {
        try {
            JSONArray out = new JSONArray();
            for (Folder f : folders) {
                JSONArray favs = new JSONArray();
                for (Fav v : f.favs) {
                    favs.put(new JSONObject().put("n", v.name).put("t", v.tvgId).put("l", v.logo)
                            .put("k", v.kind.name()).put("a", v.adult));
                }
                out.put(new JSONObject().put("name", f.name).put("favs", favs));
            }
            return out.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Favorites fromJson(String json) {
        Favorites r = new Favorites();
        try {
            JSONArray in = new JSONArray(json);
            for (int i = 0; i < in.length(); i++) {
                JSONObject o = in.getJSONObject(i);
                Folder f = new Folder(o.getString("name"));
                JSONArray favs = o.getJSONArray("favs");
                for (int j = 0; j < favs.length(); j++) {
                    JSONObject v = favs.getJSONObject(j);
                    f.favs.add(new Fav(v.getString("n"), v.optString("t"), v.optString("l"),
                            Item.Kind.valueOf(v.getString("k")), v.optBoolean("a")));
                }
                r.folders.add(f);
            }
        } catch (JSONException | IllegalArgumentException e) {
            // Datos dañados: se conserva lo que se haya podido leer.
        }
        return r;
    }
}
