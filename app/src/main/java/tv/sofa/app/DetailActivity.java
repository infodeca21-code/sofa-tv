package tv.sofa.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tv.sofa.app.core.Favorites;
import tv.sofa.app.core.Item;
import tv.sofa.app.core.XtreamApi;
import tv.sofa.app.core.Xtream;

/** Ficha de una película o serie: carátula, sinopsis, reparto, valoración y reproducción. */
public final class DetailActivity extends Activity {
    public static final String URL = "url", TITLE = "title", LOGO = "logo", KIND = "kind";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView meta, plot;
    private RecyclerView seasonsView, episodesGrid;
    private String seriesUrl;   // URL/clave estable de la serie (para el % en «Continuar viendo»)
    private String itemTitle, itemLogo, itemUrl;
    private Item.Kind itemKind;

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && seasonsView != null && episodesGrid != null) {
            View f = getCurrentFocus();
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_DPAD_LEFT && in(episodesGrid, f)) { req(seasonsView); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT && in(seasonsView, f)) { req(episodesGrid); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    private static boolean in(View c, View f) {
        for (View v = f; v != null; ) { if (v == c) return true; android.view.ViewParent par = v.getParent(); v = par instanceof View ? (View) par : null; }
        return false;
    }

    private void req(RecyclerView rv) {
        if (rv.getAdapter() == null || rv.getAdapter().getItemCount() == 0) return;
        View c = rv.getFocusedChild();
        if (c != null) c.requestFocus(); else if (rv.getChildCount() > 0) rv.getChildAt(0).requestFocus(); else rv.requestFocus();
    }

    private Integer col3(View f) {
        for (View v = f; v != null; ) { android.view.ViewParent par = v.getParent();
            if (par == episodesGrid) { int pos = episodesGrid.getChildAdapterPosition(v); return pos < 0 ? null : pos % 3; }
            v = par instanceof View ? (View) par : null; }
        return null;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String url = getIntent().getStringExtra(URL);
        seriesUrl = url;
        String title = getIntent().getStringExtra(TITLE);
        String logo = getIntent().getStringExtra(LOGO);
        Item.Kind kind = Item.Kind.valueOf(getIntent().getStringExtra(KIND));
        itemUrl = url; itemTitle = title; itemLogo = logo; itemKind = kind;

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0E131C);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(60, 40, 60, 40);
        sv.addView(root);

        LinearLayout head = new LinearLayout(this);
        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        head.addView(poster, new LinearLayout.LayoutParams(300, 440));
        ImageLoader.into(poster, logo);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(40, 0, 0, 0);
        LinearLayout.LayoutParams grow = new LinearLayout.LayoutParams(0, -2, 1f);
        TextView t = new TextView(this); t.setText(title); t.setTextColor(0xFFEEF1F6); t.setTextSize(30);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        meta = new TextView(this); meta.setTextColor(0xFFFFB545); meta.setTextSize(16); meta.setPadding(0, 10, 0, 10);
        plot = new TextView(this); plot.setTextColor(0xFFC8D0DE); plot.setTextSize(17);
        plot.setText(getString(R.string.loading));
        info.addView(t); info.addView(meta); info.addView(plot);

        // Fila de acciones (pastillas)
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2); ap.topMargin = 26;
        info.addView(actions, ap);

        final boolean jelly = url != null && url.startsWith("jf:");
        if (kind == Item.Kind.MOVIE) {
            TextView play = pill("▶  Reproducir", true);
            if (jelly) {
                final String id = url.substring("jf:movie:".length());
                play.setOnClickListener(v -> launchJellyfin(id, title));
            } else {
                final String streamUrl = url;
                play.setOnClickListener(v -> startActivity(new Intent(this, PlayerActivity.class)
                        .putExtra(PlayerActivity.URL, streamUrl).putExtra(PlayerActivity.TITLE, title)
                        .putExtra(PlayerActivity.RESUMABLE, true).putExtra(PlayerActivity.POS_KEY, streamUrl)));
            }
            actions.addView(play);
            addFavWatch(actions);
            play.requestFocus();
            if (jelly) { meta.setText("Mi biblioteca"); plot.setText(""); }
            else loadMovie(url);
        } else {
            plot.setText("Elige un episodio:");
            meta.setText("Serie");
            addFavWatch(actions);
        }
        head.addView(info, grow);
        root.addView(head);

        if (kind == Item.Kind.SERIES) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(0, 30, 0, 0);
            seasonsView = new RecyclerView(this);
            seasonsView.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));
            seasonsView.setBackgroundColor(0xFF13203A);
            row.addView(seasonsView, new LinearLayout.LayoutParams(320, -1));
            episodesGrid = new RecyclerView(this);
            episodesGrid.setLayoutManager(new GridLayoutManager(this, 3));
            episodesGrid.setPadding(20, 0, 0, 0);
            row.addView(episodesGrid, new LinearLayout.LayoutParams(0, -1, 1f));
            root.addView(row, new LinearLayout.LayoutParams(-1, 900));
            if (url != null && url.startsWith("jf:series:")) loadJellyfinSeries(url.substring("jf:series:".length()));
            else if (url != null && url.startsWith("series:")) loadSeries(url.substring(7));
            else {
                java.util.List<Item> episodes = getEpisodes(title);
                if (episodes != null) setEpisodes(episodes);
            }
        }
        setContentView(sv);
    }

    /** Recupera los episodios ya agrupados por el catálogo para esta serie. */
    private java.util.List<Item> getEpisodes(String title) {
        tv.sofa.app.core.Catalog c = App.get(this).repo.current();
        if (c == null) return null;
        for (tv.sofa.app.core.Catalog.Part p : new tv.sofa.app.core.Catalog.Part[]{
                tv.sofa.app.core.Catalog.Part.SERIES, tv.sofa.app.core.Catalog.Part.ADULT}) {
            for (java.util.List<Item> l : c.part(p).values())
                for (Item i : l) if (i.episodes != null && i.name.equals(title)) return i.episodes;
        }
        return null;
    }

    private java.util.List<Item> currentEpisodes;   // temporada mostrada ahora (para «siguiente capítulo»)

    private void setEpisodes(java.util.List<Item> eps) {
        currentEpisodes = eps;
        episodesGrid.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));
        episodesGrid.setItemAnimator(null);
        episodesGrid.setAdapter(new EpisodeAdapter(eps));
    }

    private static String mmss(long ms) {
        long s = ms / 1000, m = s / 60; s %= 60;
        return String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    private void styleRow(LinearLayout box, boolean focused) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(focused ? 0x33FFB545 : 0xFF13203A);
        g.setCornerRadius(18f);
        g.setStroke(focused ? 3 : 0, 0xFFFFB545);
        box.setBackground(g);
    }

    private final class EpisodeAdapter extends RecyclerView.Adapter<EpisodeVH> {
        private final java.util.List<Item> eps;
        EpisodeAdapter(java.util.List<Item> eps) { this.eps = eps; }

        @Override public EpisodeVH onCreateViewHolder(android.view.ViewGroup parent, int vt) {
            LinearLayout box = new LinearLayout(DetailActivity.this);
            box.setOrientation(LinearLayout.VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.setMargins(0, 6, 0, 6); box.setLayoutParams(lp);
            box.setPadding(30, 22, 30, 18);
            box.setFocusable(true); box.setClickable(true);
            LinearLayout top = new LinearLayout(DetailActivity.this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView name = new TextView(DetailActivity.this);
            name.setTextColor(0xFFEAF0F7); name.setTextSize(17);
            name.setMaxLines(1); name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView time = new TextView(DetailActivity.this);
            time.setTextColor(0xFF7FE3C7); time.setTextSize(15);
            top.addView(time);
            box.addView(top);
            ProgressBar bar = new ProgressBar(DetailActivity.this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF2BD6A6));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, (int) (6));
            bp.topMargin = 12; box.addView(bar, bp);
            return new EpisodeVH(box, name, time, bar);
        }

        @Override public void onBindViewHolder(EpisodeVH h, int pos) {
            final Item it = eps.get(pos);
            h.name.setText(it.name);
            App app = App.get(DetailActivity.this);
            int pct = app.store.getPercent(it.url);
            long p = app.store.getPosition(it.url);
            boolean seen = app.store.isWatched(it.url);
            if (pct > 0) { h.bar.setVisibility(View.VISIBLE); h.bar.setProgress(pct); }
            else h.bar.setVisibility(View.GONE);
            h.time.setText(seen ? "✓ Vista" : (p > 0 ? "▶ " + mmss(p) : ""));
            styleRow((LinearLayout) h.itemView, h.itemView.hasFocus());
            h.itemView.setOnFocusChangeListener((v, f) -> styleRow((LinearLayout) v, f));
            h.itemView.setOnClickListener(v -> playEpisode(it));
        }

        @Override public int getItemCount() { return eps.size(); }
    }

    private static final class EpisodeVH extends RecyclerView.ViewHolder {
        final TextView name, time; final ProgressBar bar;
        EpisodeVH(View v, TextView name, TextView time, ProgressBar bar) { super(v); this.name = name; this.time = time; this.bar = bar; }
    }

    // ---- Pastillas de acción (Favorito / Marcar vista) ----
    private TextView pill(String text, boolean primary) {
        TextView c = new TextView(this);
        c.setText(text); c.setTextSize(16); c.setGravity(Gravity.CENTER);
        c.setFocusable(true); c.setClickable(true);
        c.setPadding(34, 20, 34, 20);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = 14;
        c.setLayoutParams(lp);
        stylePill(c, primary, false);
        c.setOnFocusChangeListener((v, h) -> stylePill(c, primary, h));
        return c;
    }

    private void stylePill(TextView c, boolean primary, boolean focused) {
        int fill = focused ? 0xFFFFB545 : (primary ? 0x33FFB545 : 0x1AFFFFFF);
        int stroke = focused ? 0xFFFFFFFF : (primary ? 0xFFFFB545 : 0x33FFFFFF);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill); g.setCornerRadius(46f); g.setStroke(focused ? 4 : 2, stroke);
        c.setBackground(g);
        c.setTextColor(focused ? 0xFF161003 : 0xFFEAF0F7);
        c.setTypeface(null, primary || focused ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void addFavWatch(LinearLayout row) {
        final App app = App.get(this);
        final TextView bFav = pill(isFav() ? "★  Favorito" : "☆  Favorito", false);
        bFav.setOnClickListener(v -> bFav.setText(toggleFav() ? "★  Favorito" : "☆  Favorito"));
        row.addView(bFav);
        final TextView bSeen = pill(app.store.isWatched(itemUrl) ? "✓  Vista" : "Marcar vista", false);
        bSeen.setOnClickListener(v -> {
            boolean now = !app.store.isWatched(itemUrl);
            app.store.setWatched(itemUrl, now);
            bSeen.setText(now ? "✓  Vista" : "Marcar vista");
        });
        row.addView(bSeen);
    }

    private boolean isFav() {
        for (Favorites.Folder fol : App.get(this).store.favorites().folders)
            for (Favorites.Fav f : fol.favs) if (f.name.equals(itemTitle)) return true;
        return false;
    }

    /** Alterna favorito; devuelve true si queda marcado como favorito. */
    private boolean toggleFav() {
        App app = App.get(this);
        Favorites favs = app.store.favorites();
        boolean removed = false;
        for (Favorites.Folder fol : favs.folders) {
            java.util.Iterator<Favorites.Fav> it = fol.favs.iterator();
            while (it.hasNext()) if (it.next().name.equals(itemTitle)) { it.remove(); removed = true; }
        }
        if (!removed) favs.add(favs.folder("Favoritos"), new Item(itemTitle, itemLogo, "", itemUrl, "", itemKind));
        app.store.saveFavorites(favs);
        return !removed;
    }

    private void playEpisode(Item it) {
        if (it.url != null && it.url.startsWith("jf:")) {
            String[] ids = null, names = null; int idx = -1;
            if (currentEpisodes != null) {
                idx = currentEpisodes.indexOf(it);
                ids = new String[currentEpisodes.size()];
                names = new String[currentEpisodes.size()];
                for (int i = 0; i < currentEpisodes.size(); i++) {
                    String u = currentEpisodes.get(i).url;
                    ids[i] = u.substring(u.indexOf(':', 3) + 1);
                    names[i] = currentEpisodes.get(i).name;
                }
            }
            String epId = it.url.substring(it.url.indexOf(':', 3) + 1);
            launchJellyfin(epId, it.name, "jf:play:" + epId, seriesUrl, ids, names, Math.max(0, idx));
            return;
        }
        Intent in = new Intent(this, PlayerActivity.class)
                .putExtra(PlayerActivity.URL, resolveUrl(it.url)).putExtra(PlayerActivity.TITLE, it.name)
                .putExtra(PlayerActivity.RESUMABLE, true)
                .putExtra(PlayerActivity.SERIES_KEY, seriesUrl);   // % de la serie en «Continuar viendo»
        if (currentEpisodes != null) {
            int idx = currentEpisodes.indexOf(it);
            String[] urls = new String[currentEpisodes.size()];
            String[] names = new String[currentEpisodes.size()];
            for (int i = 0; i < currentEpisodes.size(); i++) {
                urls[i] = resolveUrl(currentEpisodes.get(i).url);
                names[i] = currentEpisodes.get(i).name;
            }
            in.putExtra(PlayerActivity.EP_URLS, urls)
              .putExtra(PlayerActivity.EP_TITLES, names)
              .putExtra(PlayerActivity.EP_INDEX, Math.max(0, idx));
        }
        startActivity(in);
    }

    /** Resuelve una url «jf:...» de Jellyfin a la URL real de reproducción; el resto, tal cual. */
    private String resolveUrl(String u) {
        if (u != null && u.startsWith("jf:")) {
            App app = App.get(this);
            return Jellyfin.resolve(app.store.jfHost(), app.store.jfToken(), u);
        }
        return u;
    }

    private void launchJellyfin(String itemId, String itemTitle) {
        launchJellyfin(itemId, itemTitle, "jf:movie:" + itemId, null, null, null, -1);
    }

    /** Resuelve la URL de reproducción de Jellyfin (HLS) en segundo plano y abre el reproductor. */
    private void launchJellyfin(String itemId, String itemTitle, String posKey, String seriesKey,
                                String[] epIds, String[] epTitles, int epIndex) {
        android.widget.Toast.makeText(this, "Preparando…", android.widget.Toast.LENGTH_SHORT).show();
        App app = App.get(this);
        IO.execute(() -> {
            try {
                String playUrl = Jellyfin.playbackUrl(app.store.jfHost(), app.store.jfToken(), app.store.jfUserId(), itemId);
                String auth = Jellyfin.authHeader(app.store.jfToken());
                main.post(() -> {
                    Intent in = new Intent(this, PlayerActivity.class)
                            .putExtra(PlayerActivity.URL, playUrl).putExtra(PlayerActivity.TITLE, itemTitle)
                            .putExtra(PlayerActivity.RESUMABLE, true).putExtra(PlayerActivity.AUTH, auth)
                            .putExtra(PlayerActivity.POS_KEY, posKey);
                    if (seriesKey != null) in.putExtra(PlayerActivity.SERIES_KEY, seriesKey);
                    if (epIds != null) in.putExtra(PlayerActivity.EP_IDS, epIds)
                            .putExtra(PlayerActivity.EP_TITLES, epTitles)
                            .putExtra(PlayerActivity.EP_INDEX, epIndex);
                    startActivity(in);
                });
            } catch (Exception e) {
                app.logError("jf-pb", e);
                main.post(() -> android.widget.Toast.makeText(this,
                        "No se pudo preparar la reproducción: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show());
            }
        });
    }

    private void loadJellyfinSeries(String seriesId) {
        App app = App.get(this);
        plot.setText(getString(R.string.loading));
        IO.execute(() -> {
            try {
                java.util.List<Item> eps = Jellyfin.episodes(app.store.jfHost(), app.store.jfToken(), app.store.jfUserId(), seriesId);
                main.post(() -> { plot.setText("Elige un episodio:"); showSeasons(eps); });
            } catch (Exception e) {
                main.post(() -> plot.setText("No se han podido cargar los episodios de Jellyfin."));
            }
        });
    }

    /** Pide los episodios de la serie a la API (get_series_info) y rellena ficha + rejilla. */
    private void loadSeries(String seriesId) {
        App app = App.get(this);
        String listUrl = app.store.listUrl(app.repo.currentSlot() == null ? tv.sofa.app.core.Slot.NORMAL : app.repo.currentSlot());
        final String base = XtreamApi.base(listUrl), u = app.store.user(), p = app.store.pass();
        final String api = XtreamApi.action(base, u, p, "get_series_info") + "&series_id=" + seriesId;
        plot.setText(getString(R.string.loading));
        IO.execute(() -> {
            try {
                String json = Http.get(api);
                Xtream.Info info = Xtream.parseSeriesInfo(json, null);
                java.util.List<Item> eps = XtreamApi.episodes(json, base, u, p);
                main.post(() -> { show(info); showSeasons(eps); });
            } catch (Exception e) {
                main.post(() -> plot.setText("No se han podido cargar los episodios."));
            }
        });
    }

    /** Agrupa los episodios por temporada y muestra un selector de temporadas. */
    private void showSeasons(java.util.List<Item> eps) {
        final java.util.LinkedHashMap<String, java.util.List<Item>> bySeason = new java.util.LinkedHashMap<>();
        for (Item e : eps) {
            java.util.List<Item> l = bySeason.get(e.group);
            if (l == null) bySeason.put(e.group, l = new java.util.ArrayList<>());
            l.add(e);
        }
        if (bySeason.isEmpty()) { plot.setText(plot.getText() + "\n\n(Sin episodios disponibles)"); return; }
        final java.util.List<String> seasons = new java.util.ArrayList<>(bySeason.keySet());
        java.util.Collections.sort(seasons, (a, b) -> num(a) - num(b));
        Rail rail = new Rail(seasons, true, i -> setEpisodes(bySeason.get(seasons.get(i))));
        seasonsView.setAdapter(rail);
        rail.setSelected(0);
        setEpisodes(bySeason.get(seasons.get(0)));
    }

    private static int num(String s) {
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (Character.isDigit(s.charAt(i))) d.append(s.charAt(i));
        try { return Integer.parseInt(d.toString()); } catch (Exception e) { return 0; }
    }

    private void loadMovie(String url) {
        App app = App.get(this);
        final String api = Xtream.api(url, app.store.user(), app.store.pass(), "get_vod_info", "vod_id", Xtream.streamId(url));
        IO.execute(() -> {
            try {
                Xtream.Info info = Xtream.parseVodInfo(Http.get(api));
                main.post(() -> show(info));
            } catch (Exception e) {
                main.post(() -> plot.setText("Sin ficha disponible para este contenido."));
            }
        });
    }

    private void show(Xtream.Info info) {
        StringBuilder m = new StringBuilder();
        if (!info.rating.isEmpty()) m.append("★ ").append(info.rating).append("   ");
        if (!info.genre.isEmpty()) m.append(info.genre).append("   ");
        if (!info.releaseDate.isEmpty()) m.append(info.releaseDate);
        meta.setText(m.toString().trim());
        StringBuilder txt = new StringBuilder();
        if (!info.plot.isEmpty()) txt.append(info.plot);
        if (!info.cast.isEmpty()) txt.append("\n\nReparto: ").append(info.cast);
        if (!info.director.isEmpty()) txt.append("\nDirección: ").append(info.director);
        plot.setText(txt.length() == 0 ? "Sin sinopsis." : txt.toString());
    }
}
