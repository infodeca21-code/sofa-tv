package tv.sofa.app;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import tv.sofa.app.core.Catalog;
import tv.sofa.app.core.Genres;
import tv.sofa.app.core.Item;
import tv.sofa.app.core.Slot;

/** Pantalla principal: VPN arriba, secciones a la izquierda, categorías y contenido. */
public final class HomeActivity extends Activity {
    private App app;
    private TextView vpnBtn, listTag, status;
    private Button settingsBtn;
    private RecyclerView sectionsView, groupsView, gridView;
    static boolean needsRebuild = false;   // lo pone Ajustes al conectar/quitar Jellyfin
    private final List<Catalog.Part> SECTIONS = new ArrayList<>();
    private final List<String> SECTION_LABELS = new ArrayList<>();
    private List<String> groupNames = new ArrayList<>();
    private Catalog.Part section;
    private boolean adultUnlocked;
    private boolean posterGrid;
    private Map<String, List<Item>> currentGroups;
    private static final int VPN_REQUEST = 1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get(this);
        buildUi();
        app.vpn.setListener((active, connecting) -> {
            refreshVpnButton(active, connecting);
            if (!connecting) chooseListForVpn(active);
        });
        watchVpn();
        Updater.check(this);   // avisa si hay una versión nueva en GitHub
    }

    /** Navegación con el mando entre las tres columnas, para que izquierda/derecha no se salgan. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        try {
        if (e.getAction() == KeyEvent.ACTION_DOWN && sectionsView != null) {
            int k = e.getKeyCode();
            View f = getCurrentFocus();
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (in(gridView, f)) {
                    Integer col = gridColumn(f);
                    if (col == null || col == 0) { focus(groupsView); return true; }
                } else if (in(groupsView, f)) {
                    focus(sectionsView); return true;
                } else if (in(sectionsView, f)) {
                    return true;   // borde izquierdo: no salir de la app
                }
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (in(sectionsView, f)) { focus(groupsView); return true; }
                else if (in(groupsView, f) && gridView.getAdapter() != null && gridView.getAdapter().getItemCount() > 0) {
                    focus(gridView); return true;
                } else if (in(gridView, f) && gridView.getAdapter() != null) {
                    int pos = adapterPos(gridView, f), count = gridView.getAdapter().getItemCount();
                    if (pos != RecyclerView.NO_POSITION && (pos + 1 >= count || (pos + 1) % 4 == 0)) return true;   // borde derecho: no salir
                }
            } else if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                RecyclerView pane = in(gridView, f) ? gridView : in(groupsView, f) ? groupsView : in(sectionsView, f) ? sectionsView : null;
                if (pane != null) {
                    // Estando en una columna, arriba/abajo SIEMPRE se gestionan aquí: nunca se sale.
                    if (pane.getAdapter() == null || pane.getAdapter().getItemCount() == 0) return true;
                    int span = pane == gridView ? 4 : 1;
                    int count = pane.getAdapter().getItemCount();
                    int pos = adapterPos(pane, f);
                    if (pos == RecyclerView.NO_POSITION) { focus(pane); return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_UP) {
                        int t = pos - span;
                        if (t < 0) { if (vpnBtn != null) vpnBtn.requestFocus(); }
                        else moveFocus(pane, t);
                    } else {
                        int t = pos + span;
                        if (t < count) moveFocus(pane, t);
                    }
                    return true;
                }
            }
        }
        } catch (Throwable t) { if (app != null) app.logError("nav", t); return true; }
        return super.dispatchKeyEvent(e);
    }

    private static boolean in(View container, View focused) {
        for (View v = focused; v != null; ) {
            if (v == container) return true;
            android.view.ViewParent par = v.getParent();
            v = par instanceof View ? (View) par : null;
        }
        return false;
    }

    private void focus(RecyclerView rv) {
        if (rv == null || rv.getAdapter() == null || rv.getAdapter().getItemCount() == 0) return;
        View child = rv.getFocusedChild();
        if (child != null) { child.requestFocus(); return; }
        if (rv.getChildCount() > 0) rv.getChildAt(0).requestFocus();
        else rv.requestFocus();
    }

    /** Mueve el foco a una posición, con scroll, aunque aún no esté dibujada (evita que se salga). */
    private void moveFocus(RecyclerView rv, int to) {
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(to);
        if (vh != null) { vh.itemView.requestFocus(); return; }
        rv.scrollToPosition(to);   // fuerza el dibujado del destino
        rv.post(() -> {
            try {
                RecyclerView.ViewHolder v2 = rv.findViewHolderForAdapterPosition(to);
                if (v2 != null) v2.itemView.requestFocus();
            } catch (Throwable t) { if (app != null) app.logError("moveFocus", t); }
        });
    }

    private int adapterPos(RecyclerView rv, View focused) {
        for (View v = focused; v != null; ) {
            android.view.ViewParent par = v.getParent();
            if (par == rv) return rv.getChildAdapterPosition(v);
            v = par instanceof View ? (View) par : null;
        }
        return RecyclerView.NO_POSITION;
    }

    private Integer gridColumn(View focused) {
        for (View v = focused; v != null; ) {
            android.view.ViewParent par = v.getParent();
            if (par == gridView) {
                int pos = gridView.getChildAdapterPosition(v);
                if (pos == RecyclerView.NO_POSITION) return null;
                return pos % 4;   // 4 columnas
            }
            v = par instanceof View ? (View) par : null;
        }
        return null;
    }

    private ConnectivityManager.NetworkCallback vpnCallback;

    /** Detecta cuando una VPN externa (Surfshark) se activa o cae, y cambia de lista solo. */
    private void watchVpn() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkRequest req = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_VPN).build();
            vpnCallback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) { onVpnChange(); }
                @Override public void onLost(Network n) { onVpnChange(); }
            };
            cm.registerNetworkCallback(req, vpnCallback);
        } catch (Exception ignored) {}
    }

    private void onVpnChange() {
        runOnUiThread(() -> {
            boolean vpn = app.vpn.anyVpnActive();
            refreshVpnButton(vpn, false);
            chooseListForVpn(vpn);
        });
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (vpnCallback != null) {
            try { ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(vpnCallback); }
            catch (Exception ignored) {}
        }
    }

    @Override public void onBackPressed() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Salir")
                .setMessage("¿Desea salir de Sofá TV?")
                .setPositiveButton("Sí", (d, w) -> finish())
                .setNegativeButton("No", null)
                .show();
    }

    @Override protected void onResume() {
        super.onResume();
        boolean vpn = app.vpn.anyVpnActive();
        refreshVpnButton(vpn, false);
        Slot want = Slot.choose(app.store.mode(), vpn, app.store.hasList(Slot.NORMAL), app.store.hasList(Slot.VPN));
        if (app.repo.current() == null || app.repo.currentSlot() != want) { chooseListForVpn(vpn); return; }
        if (needsRebuild && app.repo.current() != null) { needsRebuild = false; reloadSections(); return; }
        // Si la lista correcta ya está cargada, no reconstruimos: así conserva dónde estabas.
        // Excepción: si acabas de ver algo y la fila «Continuar viendo» aún no está, la añadimos.
        boolean hasCont = SECTION_LABELS.contains("Continuar viendo");
        boolean wantCont = !app.store.recents().isEmpty();
        if (hasCont != wantCont && app.repo.current() != null) reloadSections();
    }

    // ---------- Interfaz ----------
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0E131C);

        // Barra superior
        LinearLayout top = new LinearLayout(this);
        top.setPadding(40, 24, 40, 16);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = new TextView(this);
        logo.setText("Sofá TV"); logo.setTextColor(0xFFFFB545); logo.setTextSize(24);
        logo.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams grow = new LinearLayout.LayoutParams(0, -2, 1f);
        logo.append("  v" + BuildConfig.VERSION_NAME);
        listTag = new TextView(this); listTag.setTextColor(0xFFAAB4C5); listTag.setTextSize(15);
        listTag.setPadding(24, 0, 0, 0);
        vpnBtn = chip("VPN");
        vpnBtn.setOnClickListener(v -> toggleVpn());
        settingsBtn = new Button(this);
        settingsBtn.setText("☰ Ajustes"); settingsBtn.setAllCaps(false);
        settingsBtn.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        top.addView(logo); top.addView(listTag, grow); top.addView(vpnBtn);
        TextView gap = new TextView(this); gap.setWidth(20); top.addView(gap);
        top.addView(settingsBtn);
        root.addView(top);

        // Cuerpo en tres columnas
        LinearLayout body = new LinearLayout(this);
        body.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        sectionsView = column(body, 270, 0xFF080B12);
        groupsView = column(body, 380, 0xFF13203A);
        gridView = new RecyclerView(this);
        gridView.setLayoutManager(new GridLayoutManager(this, 4));
        gridView.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
        gridView.setPadding(20, 20, 20, 20);
        body.addView(gridView);
        root.addView(body);

        status = new TextView(this);
        status.setTextColor(0xFFAAB4C5); status.setTextSize(16);
        status.setPadding(40, 0, 40, 20); status.setVisibility(View.GONE);
        root.addView(status);
        setContentView(root);

        sectionsView.setLayoutManager(new LinearLayoutManager(this));
        groupsView.setLayoutManager(new LinearLayoutManager(this));
    }

    private RecyclerView column(LinearLayout parent, int width, int bg) {
        RecyclerView rv = new RecyclerView(this);
        rv.setBackgroundColor(bg);
        rv.setLayoutParams(new LinearLayout.LayoutParams(width, -1));
        parent.addView(rv);
        return rv;
    }

    private TextView chip(String text) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextColor(0xFFEEF1F6); t.setTextSize(16);
        t.setPadding(28, 14, 28, 14);
        t.setBackgroundColor(0xFF1B2231);
        t.setFocusable(true); t.setFocusableInTouchMode(true);
        t.setOnFocusChangeListener((v, has) -> v.setBackgroundColor(has ? 0xFFFFB545 : 0xFF1B2231));
        return t;
    }

    // ---------- VPN ----------
    private void toggleVpn() {
        if (app.store.engine() == Store.Engine.SURFSHARK_APP) {
            SurfsharkApp.open(this);
            Toast.makeText(this, "Conecta en Surfshark y vuelve aquí", Toast.LENGTH_LONG).show();
            return;
        }
        if (app.vpn.isOurVpnUp()) { app.vpn.disconnect(); return; }
        List<String> countries = app.store.vpnCountries();
        if (countries.isEmpty()) {
            Toast.makeText(this, "Añade un país de Surfshark en Ajustes", Toast.LENGTH_LONG).show();
            return;
        }
        Intent prep = app.vpn.prepare();
        if (prep != null) { startActivityForResult(prep, VPN_REQUEST); return; }
        String country = app.store.currentCountry();
        if (country.isEmpty() || !countries.contains(country)) country = countries.get(0);
        app.vpn.connect(country);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == VPN_REQUEST && res == RESULT_OK) toggleVpn();
    }

    private void refreshVpnButton(boolean active, boolean connecting) {
        vpnBtn.setText(connecting ? "VPN…" : active ? "VPN ●" : "VPN ○");
        vpnBtn.setTextColor(active ? 0xFF7FD6A4 : 0xFFEEF1F6);
    }

    /** Elige y carga la lista según la VPN; la lista «con VPN» nunca se usa sin VPN en modo automático. */
    private void chooseListForVpn(boolean vpnActive) {
        Slot slot = Slot.choose(app.store.mode(), vpnActive,
                app.store.hasList(Slot.NORMAL), app.store.hasList(Slot.VPN));
        if (slot == null) { showStatus(getString(R.string.no_lists)); return; }
        if (slot == app.repo.currentSlot() && app.repo.current() != null) { reloadSections(); return; }
        showStatus(getString(R.string.loading));
        app.repo.load(slot, false, (cat, err) -> {
            if (cat == null) { showStatus(err); return; }
            listTag.setText(slot == Slot.VPN ? "Lista con VPN" : "Lista principal");
            reloadSections();
        });
    }

    // ---------- Contenido ----------
    private void reloadSections() {
        Catalog c = app.repo.current();
        if (c == null) return;
        status.setVisibility(View.GONE);
        SECTIONS.clear(); SECTION_LABELS.clear();
        if (!app.store.recents().isEmpty()) { SECTIONS.add(null); SECTION_LABELS.add("Continuar viendo"); }
        addSection(c, Catalog.Part.LIVE, getString(R.string.live));
        addSection(c, Catalog.Part.SPORTS, getString(R.string.sports));
        addSection(c, Catalog.Part.MOVIES, getString(R.string.movies));
        addSection(c, Catalog.Part.SERIES, getString(R.string.series));
        SECTIONS.add(null); SECTION_LABELS.add(getString(R.string.favorites));
        SECTIONS.add(null); SECTION_LABELS.add(getString(R.string.search));
        if (!c.part(Catalog.Part.ADULT).isEmpty()) { SECTIONS.add(Catalog.Part.ADULT); SECTION_LABELS.add(getString(R.string.adult)); }

        List<String> display = new ArrayList<>();
        for (String l : SECTION_LABELS) display.add(sectionIcon(l) + "  " + l);
        Rail rail = new Rail(display, false, this::onSection);
        sectionsView.setAdapter(rail);
        int start = 0;
        for (int i = 0; i < SECTIONS.size(); i++) if (SECTIONS.get(i) != null) { start = i; break; }
        rail.setSelected(start);
        onSection(start);
    }

    private String sectionIcon(String label) {
        if (label.equals("Continuar viendo")) return "\u25B6";
        if (label.equals(getString(R.string.live))) return "\uD83D\uDCFA";
        if (label.equals(getString(R.string.sports))) return "\u26BD";
        if (label.equals(getString(R.string.movies))) return "\uD83C\uDFAC";
        if (label.equals(getString(R.string.series))) return "\uD83C\uDF9E";
        if (label.equals(getString(R.string.favorites))) return "\u2B50";
        if (label.equals(getString(R.string.search))) return "\uD83D\uDD0D";
        if (label.equals(getString(R.string.adult))) return "\uD83D\uDD1E";
        return "\uD83D\uDCC1";
    }

    private void addSection(Catalog c, Catalog.Part part, String label) {
        if (!c.part(part).isEmpty()) { SECTIONS.add(part); SECTION_LABELS.add(label); }
    }

    private void onSection(int index) {
        String label = SECTION_LABELS.get(index);
        if (label.equals(getString(R.string.search))) { startActivity(new Intent(this, SearchActivity.class)); return; }
        if (label.equals("Continuar viendo")) { showRecents(); return; }
        if (label.equals(getString(R.string.favorites))) { showFavorites(); return; }
        Catalog.Part part = SECTIONS.get(index);
        if (part == Catalog.Part.ADULT && !adultUnlocked) {
            PinDialog.unlock(this, app.store, () -> { adultUnlocked = true; openPart(part); });
            return;
        }
        openPart(part);
    }

    private void openPart(Catalog.Part part) {
        section = part;
        posterGrid = part == Catalog.Part.MOVIES || part == Catalog.Part.SERIES;
        Map<String, List<Item>> raw = app.repo.current().part(part);
        currentGroups = posterGrid ? Genres.group(raw) : raw;
        groupNames = new ArrayList<>(currentGroups.keySet());
        List<String> display = new ArrayList<>();
        for (String g : groupNames) display.add(Labels.groupIcon(g) + "  " + g);
        Rail rail = new Rail(display, true, this::showGroup);
        groupsView.setAdapter(rail);
        if (!groupNames.isEmpty()) { rail.setSelected(0); showGroup(0); }
        else gridView.setAdapter(null);
        if (sectionsView.hasFocus()) focus(groupsView);   // al elegir sección, salta a las categorías
    }

    private void showGroup(int index) {
        try {
            final List<Item> items = currentGroups == null ? null : currentGroups.get(groupNames.get(index));
            final boolean poster = posterGrid;
            gridView.post(() -> {
                try { gridView.setAdapter(items == null ? null : new Cards(items, this::play, poster).onLong(this::addToFavorites)); }
                catch (Throwable t) { app.logError("showGroup", t); }
            });
        } catch (Throwable t) { app.logError("showGroup", t); }
    }

    private void addToFavorites(Item it) {
        if (it.url.isEmpty() && it.episodes == null) return;
        final tv.sofa.app.core.Favorites favs = app.store.favorites();
        final List<String> names = new ArrayList<>();
        for (tv.sofa.app.core.Favorites.Folder f : favs.folders) names.add(f.name);
        names.add("+ Nueva carpeta");
        new android.app.AlertDialog.Builder(this).setTitle("Guardar «" + it.name + "» en")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == names.size() - 1) { newFolderAndAdd(favs, it); return; }
                    favs.add(favs.folder(names.get(w)), it); app.store.saveFavorites(favs);
                    Toast.makeText(this, "Guardado en " + names.get(w), Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void newFolderAndAdd(tv.sofa.app.core.Favorites favs, Item it) {
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setHint("Nombre de la carpeta");
        new android.app.AlertDialog.Builder(this).setTitle("Nueva carpeta").setView(in)
                .setPositiveButton("Crear", (d, w) -> {
                    String name = in.getText().toString().trim();
                    if (name.isEmpty()) return;
                    favs.add(favs.folder(name), it); app.store.saveFavorites(favs);
                    Toast.makeText(this, "Guardado en " + name, Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Cancelar", null).show();
    }

    private void showRecents() {
        section = null; posterGrid = false;
        groupsView.setAdapter(null);
        java.util.List<Item> rec = app.store.recents();
        if (rec.isEmpty()) { showStatus("Aún no has visto nada."); return; }
        status.setVisibility(View.GONE);
        gridView.setAdapter(new Cards(rec, this::play, true)
                .progress(it -> app.store.getPercent(it.url))
                .onLong(this::addToFavorites));
    }

    private void showFavorites() {
        section = null;
        tv.sofa.app.core.Favorites favs = app.store.favorites();
        posterGrid = false;
        groupNames = new ArrayList<>();
        for (tv.sofa.app.core.Favorites.Folder f : favs.folders) groupNames.add(f.name);
        if (groupNames.isEmpty()) { groupsView.setAdapter(null); gridView.setAdapter(null); showStatus("Aún no has guardado favoritos. Mantén pulsado OK sobre un canal para añadirlo."); return; }
        status.setVisibility(View.GONE);
        final List<tv.sofa.app.core.Favorites.Folder> folders = favs.folders;
        List<String> display = new ArrayList<>();
        for (String g : groupNames) display.add("\u2B50  " + g);
        Rail rail = new Rail(display, true, i -> showFavFolder(folders.get(i)));
        groupsView.setAdapter(rail);
        rail.setSelected(0); showFavFolder(folders.get(0));
    }

    /** Resuelve cada favorito contra la lista en uso para poder reproducirlo. */
    private void showFavFolder(tv.sofa.app.core.Favorites.Folder folder) {
        Catalog c = app.repo.current();
        List<Item> items = new ArrayList<>();
        for (tv.sofa.app.core.Favorites.Fav f : folder.favs) {
            Item it = c == null ? null : c.find(f.name, f.tvgId, f.kind);
            items.add(it != null ? it : new Item(f.name + "  (no está en esta lista)", f.logo, "", "", f.tvgId, f.kind));
        }
        gridView.setAdapter(new Cards(items, this::play).onLong(it -> confirmRemoveFav(folder, it)));
    }

    /** Mantener pulsado OK sobre un favorito: preguntar si se quita. */
    private void confirmRemoveFav(tv.sofa.app.core.Favorites.Folder folder, Item it) {
        final String shown = it.name.replace("  (no está en esta lista)", "");
        new android.app.AlertDialog.Builder(this).setTitle("Favoritos")
                .setMessage("¿Quitar «" + shown + "» de " + folder.name + "?")
                .setPositiveButton("Quitar", (d, w) -> {
                    tv.sofa.app.core.Favorites favs = app.store.favorites();
                    tv.sofa.app.core.Favorites.Folder f = null;
                    for (tv.sofa.app.core.Favorites.Folder x : favs.folders)
                        if (x.name.equalsIgnoreCase(folder.name)) { f = x; break; }
                    if (f != null) {
                        final String target = tv.sofa.app.core.Text.norm(shown);
                        f.favs.removeIf(fav -> fav.kind == it.kind && tv.sofa.app.core.Text.norm(fav.name).equals(target));
                        if (f.favs.isEmpty()) favs.folders.remove(f);
                        app.store.saveFavorites(favs);
                    }
                    Toast.makeText(this, "Quitado de favoritos", Toast.LENGTH_SHORT).show();
                    showFavorites();
                }).setNegativeButton("Cancelar", null).show();
    }

    private void play(Item it) {
        if (it.url.isEmpty() && it.episodes == null) {
            Toast.makeText(this, "Este contenido no está en la lista activa", Toast.LENGTH_SHORT).show();
            return;
        }
        app.store.addRecent(it);
        if (it.kind == Item.Kind.MOVIE || it.kind == Item.Kind.SERIES) {
            startActivity(new Intent(this, DetailActivity.class)
                    .putExtra(DetailActivity.URL, it.url).putExtra(DetailActivity.TITLE, it.name)
                    .putExtra(DetailActivity.LOGO, it.logo).putExtra(DetailActivity.KIND, it.kind.name()));
            return;
        }
        startActivity(new Intent(this, PlayerActivity.class)
                .putExtra(PlayerActivity.URL, it.url).putExtra(PlayerActivity.TITLE, it.name));
    }

    private void showStatus(String msg) {
        status.setText(msg); status.setVisibility(View.VISIBLE);
        sectionsView.setAdapter(null); groupsView.setAdapter(null); gridView.setAdapter(null);
    }
}
