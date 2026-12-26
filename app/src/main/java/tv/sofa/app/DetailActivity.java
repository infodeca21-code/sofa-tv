package tv.sofa.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tv.sofa.app.core.Item;
import tv.sofa.app.core.XtreamApi;
import tv.sofa.app.core.Xtream;

/** Ficha de una película o serie: carátula, sinopsis, reparto, valoración y reproducción. */
public final class DetailActivity extends Activity {
    public static final String URL = "url", TITLE = "title", LOGO = "logo", KIND = "kind";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView meta, plot;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String url = getIntent().getStringExtra(URL);
        String title = getIntent().getStringExtra(TITLE);
        String logo = getIntent().getStringExtra(LOGO);
        Item.Kind kind = Item.Kind.valueOf(getIntent().getStringExtra(KIND));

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
        Button play = new Button(this); play.setAllCaps(false);
        info.addView(t); info.addView(meta); info.addView(plot);

        if (kind == Item.Kind.MOVIE) {
            play.setText("▶  Reproducir");
            play.setOnClickListener(v -> startActivity(new Intent(this, PlayerActivity.class)
                    .putExtra(PlayerActivity.URL, url).putExtra(PlayerActivity.TITLE, title)));
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2); pp.topMargin = 20;
            info.addView(play, pp);
            play.requestFocus();
            loadMovie(url);
        } else {
            plot.setText("Elige un episodio:");
            meta.setText("Serie");
        }
        head.addView(info, grow);
        root.addView(head);

        if (kind == Item.Kind.SERIES) {
            final RecyclerView grid = new RecyclerView(this);
            grid.setLayoutManager(new GridLayoutManager(this, 4));
            grid.setPadding(0, 30, 0, 0);
            root.addView(grid, new LinearLayout.LayoutParams(-1, 900));
            if (url != null && url.startsWith("series:")) loadSeries(url.substring(7), grid);
            else {
                java.util.List<Item> episodes = getEpisodes(title);
                if (episodes != null) grid.setAdapter(new Cards(episodes, this::playEpisode));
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

    private void playEpisode(Item it) {
        startActivity(new Intent(this, PlayerActivity.class)
                .putExtra(PlayerActivity.URL, it.url).putExtra(PlayerActivity.TITLE, it.name));
    }

    /** Pide los episodios de la serie a la API (get_series_info) y rellena ficha + rejilla. */
    private void loadSeries(String seriesId, RecyclerView grid) {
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
                main.post(() -> {
                    show(info);
                    if (eps.isEmpty()) plot.setText(plot.getText() + "\n\n(No se han podido cargar los episodios)");
                    grid.setAdapter(new Cards(eps, this::playEpisode));
                });
            } catch (Exception e) {
                main.post(() -> plot.setText("No se han podido cargar los episodios."));
            }
        });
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
