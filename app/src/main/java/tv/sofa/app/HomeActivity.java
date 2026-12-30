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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tv.sofa.app.core.Catalog;
import tv.sofa.app.core.Genres;
import tv.sofa.app.core.Item;
import tv.sofa.app.core.Slot;

/** Pantalla principal: VPN arriba, secciones a la izquierda, categorías y contenido. */
public final class HomeActivity extends Activity {
    private App app;
    private GenreBank genreBank;
    private TextView vpnBtn, listTag, status, epgPanel;
    private Button settingsBtn;
    private RecyclerView sectionsView, groupsView, gridView;
    // Cabecera de la columna de carpetas: toggle Categorías/Géneros + filtro de año (solo pelis/series)
    private LinearLayout groupsHeader;
    private TextView btnCat, btnGen, btnYear;
    private boolean genreMode = true;        // por defecto, clasificar por GÉNERO
    private int yearFrom, yearTo;            // filtro de año (0,0 = todos); solo aplica en modo Géneros
    private int selectedGroupIndex;          // carpeta seleccionada (para conservarla al refrescar)
    private Rail sectionsRail;               // barra de secciones (horizontal)
    private int lastGridPos = -1;            // posición en la parrilla al abrir algo
    private boolean restoreGrid;             // al volver, devolver el foco a esa posición
    // Continuar viendo en dos bloques
    private List<List<Item>> recBlocks;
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
        genreBank = new GenreBank(this);
        initYearFilter();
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
            boolean arrow = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                    || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            // OK/Enter SIEMPRE pasa a la vista enfocada (para que el clic seleccione sección, modo, etc.).
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER)
                return super.dispatchKeyEvent(e);
            // Foco perdido (tras recargar una lista) + flecha: recupéralo en el contenido; nunca se escapa a VPN.
            if (f == null && arrow) { if (!tryFocus(groupsView) && !tryFocus(gridView)) tryFocus(sectionsView); return true; }
            // Desde VPN/Ajustes, ABAJO baja a la barra de secciones (y desde ahí a las carpetas y la parrilla).
            if ((f == vpnBtn || f == settingsBtn) && k == KeyEvent.KEYCODE_DPAD_DOWN) { focus(sectionsView); return true; }

            // 1) Cabecera de carpetas (toggle Categorías/Géneros + filtro de año).
            if (f != null && (f == btnCat || f == btnGen || f == btnYear)) {
                if (k == KeyEvent.KEYCODE_DPAD_UP) focus(sectionsView);
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (f != btnYear && btnYear != null && btnYear.getVisibility() == View.VISIBLE) btnYear.requestFocus();
                    else enterGroups();
                } else if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (f == btnGen) btnCat.requestFocus(); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (f == btnCat) btnGen.requestFocus();
                    else if (f == btnGen && gridHasItems()) focus(gridView);
                }
                return true;
            }
            // 2) Barra de secciones (horizontal, arriba).
            if (in(sectionsView, f)) {
                int count = sectionsView.getAdapter() == null ? 0 : sectionsView.getAdapter().getItemCount();
                int pos = adapterPos(sectionsView, f);
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (pos > 0) selectSection(pos - 1); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (pos != RecyclerView.NO_POSITION && pos + 1 < count) selectSection(pos + 1); }
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (pos != RecyclerView.NO_POSITION && pos < SECTION_LABELS.size()
                            && !SECTION_LABELS.get(pos).equals(getString(R.string.search))) {
                        if (sectionsRail != null) sectionsRail.setSelected(pos);
                        onSection(pos);
                        View hb = headerTop();
                        if (hb != null) hb.requestFocus(); else enterGroups();
                    }
                } else if (k == KeyEvent.KEYCODE_DPAD_UP) { if (vpnBtn != null) vpnBtn.requestFocus(); }
                return true;
            }
            // 3) Carpetas (columna izquierda). Gestiona TODAS las flechas; nunca escapa.
            if (in(groupsView, f)) {
                int count = groupsView.getAdapter() == null ? 0 : groupsView.getAdapter().getItemCount();
                int pos = adapterPos(groupsView, f);
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (gridHasItems()) focus(gridView);
                    else gridView.post(() -> { if (gridHasItems()) focus(gridView); });
                } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
                    if (pos <= 0) { View hb = headerTop(); if (hb != null) hb.requestFocus(); else focus(sectionsView); }
                    else moveFocus(groupsView, pos - 1);
                } else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (pos != RecyclerView.NO_POSITION && pos + 1 < count) moveFocus(groupsView, pos + 1);
                }
                // IZQUIERDA: tope, no hace nada.
                return true;
            }
            // 4) Rejilla (derecha). Movimiento explícito en las 4 columnas; nunca escapa.
            if (in(gridView, f)) {
                int count = gridView.getAdapter() == null ? 0 : gridView.getAdapter().getItemCount();
                int pos = adapterPos(gridView, f);
                int col = pos == RecyclerView.NO_POSITION ? 0 : pos % 4;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (col == 0 || pos == RecyclerView.NO_POSITION) focus(groupsView);
                    else moveFocus(gridView, pos - 1);
                } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (pos != RecyclerView.NO_POSITION && col < 3 && pos + 1 < count) moveFocus(gridView, pos + 1);
                } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
                    int t = pos - 4;
                    if (t < 0) { View hb = headerTop(); if (hb != null) hb.requestFocus(); else focus(sectionsView); }
                    else moveFocus(gridView, t);
                } else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    int t = pos + 4;
                    if (pos != RecyclerView.NO_POSITION && t < count) moveFocus(gridView, t);
                }
                return true;
            }
            // RED DE SEGURIDAD: cualquier flecha cuyo foco NO esté en la barra superior (VPN/Ajustes)
            // se gestiona aquí y nunca se escapa. Solo VPN/Ajustes usan el foco por defecto.
            if (arrow && f != vpnBtn && f != settingsBtn) {
                if (k == KeyEvent.KEYCODE_DPAD_UP) { if (vpnBtn != null) vpnBtn.requestFocus(); return true; }
                if (!tryFocus(groupsView) && !tryFocus(gridView)) tryFocus(sectionsView);
                return true;
            }
            // Foco en la barra superior (VPN/Ajustes/logo): foco por defecto.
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

    /** Botón de la cabecera al que ir al subir desde la lista de carpetas (o null si no hay cabecera visible). */
    private View headerTop() {
        if (groupsHeader == null || groupsHeader.getVisibility() != View.VISIBLE) return null;
        if (btnYear != null && btnYear.getVisibility() == View.VISIBLE) return btnYear;
        return btnGen;
    }

    private void focus(RecyclerView rv) { tryFocus(rv); }

    /** Entra en la lista de carpetas, reintentando tras el dibujado (evita perder el foco en directo/deportes). */
    private void enterGroups() {
        if (tryFocus(groupsView)) return;
        groupsView.post(() -> {
            if (!tryFocus(groupsView)) groupsView.postDelayed(() -> tryFocus(groupsView), 150);
        });
    }

    /** Intenta enfocar la lista; devuelve true si lo consiguió. */
    private boolean tryFocus(RecyclerView rv) {
        if (rv == null || rv.getAdapter() == null || rv.getAdapter().getItemCount() == 0) return false;
        View child = rv.getFocusedChild();
        if (child != null) { child.requestFocus(); return true; }
        if (rv.getChildCount() > 0) { rv.getChildAt(0).requestFocus(); return true; }
        return rv.requestFocus();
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
        if (hasCont != wantCont && app.repo.current() != null) { reloadSections(); return; }
        // Al volver de un canal/película, devuelve el foco a la parrilla donde estabas (no a VPN).
        if (restoreGrid) { restoreGrid = false; restoreGridFocus(); }
    }

    private void restoreGridFocus() {
        if (gridView == null || lastGridPos < 0) return;
        gridView.post(() -> {
            if (gridView.getAdapter() != null && gridView.getAdapter().getItemCount() > 0) {
                int p = Math.max(0, Math.min(lastGridPos, gridView.getAdapter().getItemCount() - 1));
                moveFocus(gridView, p);
            }
        });
    }

    /** Recuerda dónde estás en la parrilla antes de abrir algo, para volver al mismo sitio. */
    private void rememberGridPos() {
        int p = adapterPos(gridView, getCurrentFocus());
        if (p != RecyclerView.NO_POSITION) { lastGridPos = p; restoreGrid = true; }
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

        // Barra de secciones HORIZONTAL (pestañas) justo bajo la barra superior.
        sectionsView = new RecyclerView(this);
        sectionsView.setBackgroundColor(0xFF0A0F18);
        sectionsView.setPadding(26, 4, 26, 10);
        sectionsView.setClipToPadding(false);
        sectionsView.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        root.addView(sectionsView);

        // Cuerpo: carpetas (izquierda) + rejilla (derecha).
        LinearLayout body = new LinearLayout(this);
        body.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        // Columna central: cabecera (toggle Categorías/Géneros + año) sobre la lista de carpetas.
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setLayoutParams(new LinearLayout.LayoutParams(420, -1));
        mid.setBackgroundColor(0xFF13203A);
        groupsHeader = new LinearLayout(this);
        groupsHeader.setOrientation(LinearLayout.VERTICAL);
        groupsHeader.setPadding(18, 16, 18, 10);
        LinearLayout toggle = new LinearLayout(this);
        toggle.setOrientation(LinearLayout.HORIZONTAL);
        btnCat = modeChip("Categorías"); btnGen = modeChip("Géneros");
        btnCat.setOnClickListener(v -> setGenreMode(false));
        btnGen.setOnClickListener(v -> setGenreMode(true));
        btnCat.setOnFocusChangeListener((v, h) -> styleModeChips());
        btnGen.setOnFocusChangeListener((v, h) -> styleModeChips());
        toggle.addView(btnCat); toggle.addView(btnGen);
        groupsHeader.addView(toggle);
        btnYear = new TextView(this);
        btnYear.setTextSize(14); btnYear.setFocusable(true); btnYear.setClickable(true);
        btnYear.setGravity(Gravity.CENTER); btnYear.setPadding(22, 14, 22, 14);
        btnYear.setOnClickListener(v -> openYearFilter());
        btnYear.setOnFocusChangeListener((v, h) -> styleYearChip());
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(-1, -2); yp.topMargin = 12;
        groupsHeader.addView(btnYear, yp);
        View divider = new View(this);
        divider.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, 2); dp.topMargin = 12;
        groupsHeader.addView(divider, dp);
        mid.addView(groupsHeader);
        groupsView = new RecyclerView(this);
        groupsView.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        mid.addView(groupsView);
        body.addView(mid);
        gridView = new RecyclerView(this);
        gridView.setLayoutManager(new GridLayoutManager(this, 4));
        gridView.setPadding(20, 20, 20, 20);
        // Columna derecha: panel de guía (EPG, solo TV en directo) encima de la rejilla.
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
        epgPanel = new TextView(this);
        epgPanel.setTextColor(0xFFCFE3FF); epgPanel.setTextSize(15);
        epgPanel.setPadding(28, 14, 28, 14);
        epgPanel.setBackgroundColor(0xFF10203A);
        epgPanel.setVisibility(View.GONE);
        right.addView(epgPanel, new LinearLayout.LayoutParams(-1, -2));
        gridView.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        right.addView(gridView);
        body.addView(right);
        root.addView(body);

        status = new TextView(this);
        status.setTextColor(0xFFAAB4C5); status.setTextSize(16);
        status.setPadding(40, 0, 40, 20); status.setVisibility(View.GONE);
        root.addView(status);
        setContentView(root);

        sectionsView.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        groupsView.setLayoutManager(new LinearLayoutManager(this));
        // CLAVE (Android TV): sin animación de cambio, para que notifyItemChanged/notifyDataSetChanged
        // NO sustituya la vista enfocada por una copia y, por tanto, NO se pierda el foco (que se escapaba a VPN).
        sectionsView.setItemAnimator(null);
        groupsView.setItemAnimator(null);
        gridView.setItemAnimator(null);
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
        sectionsRail = new Rail(display, false, true, this::onSection);
        sectionsView.setAdapter(sectionsRail);
        int start = 0;
        for (int i = 0; i < SECTIONS.size(); i++) if (SECTIONS.get(i) != null) { start = i; break; }
        sectionsRail.setSelected(start);
        onSection(start);
        final int s = start;
        sectionsView.post(() -> { try { moveFocus(sectionsView, s); } catch (Throwable ignored) {} });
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

    /** Al moverse por la barra superior: enfoca y CARGA la sección (sin OK), salvo Buscar y +18. */
    private void selectSection(int pos) {
        moveFocus(sectionsView, pos);
        if (sectionsRail != null) sectionsRail.setSelected(pos);
        if (pos < 0 || pos >= SECTION_LABELS.size()) return;
        String label = SECTION_LABELS.get(pos);
        if (label.equals(getString(R.string.search))) return;                 // Buscar: solo con OK
        Catalog.Part part = SECTIONS.get(pos);
        if (part == Catalog.Part.ADULT && !adultUnlocked) return;             // +18: solo con OK (PIN)
        onSection(pos);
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
        if (groupsHeader != null) groupsHeader.setVisibility(posterGrid ? View.VISIBLE : View.GONE);
        rebuildGroups(false);
    }

    private boolean gridHasItems() { return gridView.getAdapter() != null && gridView.getAdapter().getItemCount() > 0; }

    private void rebuildGroups(boolean jump) { rebuildGroups(jump, false); }

    /** (Re)construye la columna de carpetas según el modo (Categorías/Géneros) y el filtro de año. */
    private void rebuildGroups(boolean jump, boolean keepSelection) {
        if (section == null) return;
        final boolean hadGroupsFocus = groupsView != null && groupsView.hasFocus();
        Map<String, List<Item>> raw = app.repo.current().part(section);
        LinkedHashMap<String, List<Item>> groups = new LinkedHashMap<>();
        if (section == Catalog.Part.ADULT) {
            // +18: separar por tipo (Películas / Canales / Series) y dejar también las categorías.
            List<Item> movies = new ArrayList<>(), channels = new ArrayList<>(), series = new ArrayList<>();
            java.util.Set<String> sm = new java.util.HashSet<>(), sc = new java.util.HashSet<>(), ss = new java.util.HashSet<>();
            for (List<Item> l : raw.values()) for (Item it : l) {
                if (it.url == null) continue;
                if (it.kind == Item.Kind.MOVIE) { if (sm.add(it.url)) movies.add(it); }
                else if (it.kind == Item.Kind.SERIES) { if (ss.add(it.url)) series.add(it); }
                else { if (sc.add(it.url)) channels.add(it); }
            }
            if (!movies.isEmpty()) groups.put("Películas", movies);
            if (!series.isEmpty()) groups.put("Series", series);
            if (!channels.isEmpty()) groups.put("Canales", channels);
            groups.putAll(raw);
        } else if (!posterGrid) {
            // Directo/Deportes: «Todas» + categorías del proveedor.
            List<Item> all = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (List<Item> l : raw.values()) for (Item it : l) if (it.url != null && seen.add(it.url)) all.add(it);
            groups.put("Todas", all); groups.putAll(raw);
        } else if (genreMode) {
            updateModeButtons();
            Map<String, List<Item>> byG = Genres.byGenre(raw, genreBank::genreOf);
            List<Item> all = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Map.Entry<String, List<Item>> e : byG.entrySet()) {
                List<Item> yl = Genres.inYears(e.getValue(), yearFrom, yearTo);
                if (!yl.isEmpty()) groups.put(e.getKey(), yl);
            }
            // «Todas» = unión (sin duplicados) de lo filtrado por año
            LinkedHashMap<String, List<Item>> withAll = new LinkedHashMap<>();
            for (List<Item> l : groups.values()) for (Item it : l) if (it.url != null && seen.add(it.url)) all.add(it);
            withAll.put("Todas", all); withAll.putAll(groups); groups = withAll;
        } else {
            updateModeButtons();
            List<Item> all = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (List<Item> l : raw.values()) for (Item it : l) if (it.url != null && seen.add(it.url)) all.add(it);
            groups.put("Todas", all); groups.putAll(raw);
        }
        currentGroups = groups;
        groupNames = new ArrayList<>(groups.keySet());
        List<String> display = new ArrayList<>();
        for (String g : groupNames) {
            int n = groups.get(g) == null ? 0 : groups.get(g).size();
            String icon = g.equals("Todas") ? "🎞️  " : Labels.groupIcon(g) + "  ";
            display.add(icon + g + "  ·  " + n);
        }
        Rail rail = new Rail(display, true, this::showGroup);
        groupsView.setAdapter(rail);
        if (!groupNames.isEmpty()) {
            int sel = keepSelection ? Math.min(Math.max(selectedGroupIndex, 0), groupNames.size() - 1) : 0;
            rail.setSelected(sel); showGroup(sel);
        } else gridView.setAdapter(null);
        if (jump && sectionsView.hasFocus()) focus(groupsView);
        // Si el usuario estaba en las carpetas y se reconstruyó la lista, devuélvele el foco (no se pierde).
        else if (hadGroupsFocus) groupsView.post(() -> focus(groupsView));
    }

    private void startEnrich(final List<Item> items) {
        final Slot slot = app.repo.currentSlot();
        final String listUrl = app.store.listUrl(slot == null ? Slot.NORMAL : slot);
        if (!tv.sofa.app.core.XtreamApi.looksXtream(listUrl)) return;
        genreBank.enrich(listUrl, app.store.user(), app.store.pass(), items, () -> runOnUiThread(() -> {
            // Refresca SOLO al terminar y SOLO si el usuario no está navegando por carpetas/rejilla
            // (reconstruir la lista con el foco dentro lo perdería y la flecha se escaparía a VPN).
            if (!genreBank.running() && posterGrid && genreMode
                    && !groupsView.hasFocus() && !gridView.hasFocus()) rebuildGroups(false, true);
        }));
    }

    // ---- Modo Categorías/Géneros y filtro de año (pastillas con estado claro) ----
    private TextView modeChip(String text) {
        TextView c = new TextView(this);
        c.setText(text); c.setTextSize(15); c.setGravity(Gravity.CENTER);
        c.setFocusable(true); c.setClickable(true);
        c.setPadding(10, 16, 10, 16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.rightMargin = 8;
        c.setLayoutParams(lp);
        return c;
    }

    /** Pastilla redondeada con relleno y borde. */
    private static android.graphics.drawable.GradientDrawable pill(int fill, int stroke, int strokeW) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill); g.setCornerRadius(40f);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    private void updateModeButtons() {
        if (btnCat == null) return;
        styleModeChips();
        btnYear.setVisibility(genreMode ? View.VISIBLE : View.GONE);
        styleYearChip();
        updateYearButton();
    }

    private void styleModeChips() {
        styleChip(btnCat, !genreMode);
        styleChip(btnGen, genreMode);
    }

    private void styleChip(TextView c, boolean active) {
        if (c == null) return;
        boolean foc = c.hasFocus();
        int fill = active ? 0xFFFFB545 : 0x1AFFFFFF;                 // activo: ámbar; inactivo: gris muy tenue
        int stroke = foc ? 0xFFFFFFFF : (active ? 0xFFFFB545 : 0x33FFFFFF);
        c.setBackground(pill(fill, stroke, foc ? 4 : 2));
        c.setTextColor(active ? 0xFF161003 : (foc ? 0xFFFFFFFF : 0xFFC7D0DE));
        c.setTypeface(null, active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void styleYearChip() {
        if (btnYear == null) return;
        boolean foc = btnYear.hasFocus();
        btnYear.setBackground(pill(foc ? 0x332F6BFF : 0x14FFFFFF, foc ? 0xFF6FA0FF : 0x33FFFFFF, foc ? 4 : 2));
        btnYear.setTextColor(foc ? 0xFFFFFFFF : 0xFFC7D0DE);
    }

    private void setGenreMode(boolean genres) {
        if (genreMode == genres && currentGroups != null) return;
        genreMode = genres;
        selectedGroupIndex = 0;
        rebuildGroups(false);
    }

    private void initYearFilter() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int y = cal.get(java.util.Calendar.YEAR);
        int month = cal.get(java.util.Calendar.MONTH) + 1;   // 1..12
        yearTo = y;
        yearFrom = month <= 5 ? y - 1 : y;                    // primeros 5 meses: también el año anterior
    }

    private String yearLabel() {
        if (yearFrom <= 0) return "Año: Todos";
        if (yearFrom == yearTo) return "Año: " + yearTo;
        return "Año: " + yearFrom + "–" + yearTo;
    }

    private void updateYearButton() { if (btnYear != null) btnYear.setText("📅  " + yearLabel()); }

    /** Formatea el rating (texto del proveedor, /10) como «★ 7.2», o null si no es válido. */
    static String fmtRating(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            double v = Double.parseDouble(raw.trim().replace(',', '.'));
            if (v <= 0) return null;
            return "★ " + String.format(java.util.Locale.US, "%.1f", v);
        } catch (Exception e) { return null; }
    }

    private void openYearFilter() {
        java.util.TreeSet<Integer> years = new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        if (section != null) years.addAll(Genres.yearsOf(app.repo.current().part(section).values()));
        final List<String> opts = new ArrayList<>();
        final List<int[]> ranges = new ArrayList<>();
        opts.add("Todos los años"); ranges.add(new int[]{0, 0});
        int cy = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        opts.add("Este año (" + cy + ")"); ranges.add(new int[]{cy, cy});
        opts.add("Rango de años…"); ranges.add(null);
        for (int y : years) { opts.add(String.valueOf(y)); ranges.add(new int[]{y, y}); }
        new android.app.AlertDialog.Builder(this, R.style.SofaDialog)
                .setTitle("Filtrar por año")
                .setItems(opts.toArray(new String[0]), (d, w) -> {
                    int[] r = ranges.get(w);
                    if (r == null) { openRangeDialog(years); return; }
                    yearFrom = r[0]; yearTo = r[1]; selectedGroupIndex = 0; rebuildGroups(false);
                })
                .show();
    }

    private void openRangeDialog(java.util.TreeSet<Integer> years) {
        int max = years.isEmpty() ? java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) : years.first();
        int min = years.isEmpty() ? 1980 : years.last();
        final android.widget.NumberPicker from = new android.widget.NumberPicker(this);
        final android.widget.NumberPicker to = new android.widget.NumberPicker(this);
        from.setMinValue(min); from.setMaxValue(max); from.setValue(yearFrom > 0 ? Math.max(min, Math.min(max, yearFrom)) : min);
        to.setMinValue(min); to.setMaxValue(max); to.setValue(yearTo > 0 ? Math.max(min, Math.min(max, yearTo)) : max);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(40, 20, 40, 20);
        row.setGravity(Gravity.CENTER);
        TextView dash = new TextView(this); dash.setText("  —  "); dash.setTextColor(0xFFEEF1F6); dash.setTextSize(20);
        row.addView(from); row.addView(dash); row.addView(to);
        new android.app.AlertDialog.Builder(this, R.style.SofaDialog)
                .setTitle("Rango de años")
                .setView(row)
                .setPositiveButton("Aplicar", (d, w) -> {
                    yearFrom = Math.min(from.getValue(), to.getValue());
                    yearTo = Math.max(from.getValue(), to.getValue());
                    selectedGroupIndex = 0; rebuildGroups(false);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showGroup(int index) {
        try {
            selectedGroupIndex = index;
            final List<Item> items = currentGroups == null ? null : currentGroups.get(groupNames.get(index));
            // Póster si la sección lo es, o si el grupo (p.ej. +18 «Películas») es mayoritariamente VOD.
            final boolean poster = posterGrid || vodMajority(items);
            final boolean live = (section == Catalog.Part.LIVE) || (!poster && section == Catalog.Part.ADULT);
            if (section != Catalog.Part.LIVE) hideEpg();
            gridView.post(() -> {
                try {
                    if (items == null) { gridView.setAdapter(null); return; }
                    Cards cards = new Cards(items, this::play, poster).onLong(this::addToFavorites);
                    if (section == Catalog.Part.LIVE) cards.onFocus(this::onLiveFocus);
                    if (poster) {
                        cards.rating(it -> fmtRating(genreBank.ratingOf(it)))
                                .quality(it -> tv.sofa.app.core.Quality.of(it.name, it.group))
                                .meta(it -> genreBank.metaOf(it));
                    } else {
                        cards.meta(it -> liveNowText(it));   // programa actual (EPG) en cada canal
                    }
                    gridView.setAdapter(cards);
                    // Pide en 2º plano el género+rating de lo que se ve (si el conjunto no es enorme).
                    if (poster && items.size() <= 1500) startEnrich(items);
                    else if (!poster) startEpgFill(items);
                } catch (Throwable t) { app.logError("showGroup", t); }
            });
        } catch (Throwable t) { app.logError("showGroup", t); }
    }

    // --- Guía de TV (EPG) para el directo ---
    private final java.util.Map<String, java.util.List<tv.sofa.app.core.Epg.Prog>> epgCache = new java.util.HashMap<>();
    private final java.util.Map<String, Long> epgWhen = new java.util.HashMap<>();
    private final android.os.Handler epgHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private String epgFocused;   // canal cuya guía se está mostrando

    /** Al enfocar un canal en directo: muestra ahora/después (con pequeño retardo para no saturar). */
    private void onLiveFocus(Item ch) {
        final String id = tv.sofa.app.core.XtreamApi.streamId(ch.url);
        epgFocused = id;
        epgHandler.removeCallbacksAndMessages(null);
        java.util.List<tv.sofa.app.core.Epg.Prog> cached = epgCache.get(id);
        Long when = epgWhen.get(id);
        if (cached != null && when != null && System.currentTimeMillis() - when < 300000) {
            renderEpg(ch.name, cached);   // caché fresca (<5 min)
        } else {
            epgPanel.setVisibility(View.VISIBLE);
            epgPanel.setText(ch.name + "\nCargando guía…");
            epgHandler.postDelayed(() -> fetchEpg(id, ch.name), 350);
        }
    }

    private void fetchEpg(String streamId, String channelName) {
        final String listUrl = app.store.listUrl(app.repo.currentSlot() == null ? Slot.NORMAL : app.repo.currentSlot());
        if (!tv.sofa.app.core.XtreamApi.looksXtream(listUrl)) { epgPanel.setVisibility(View.GONE); return; }
        new Thread(() -> {
            try {
                String base = tv.sofa.app.core.XtreamApi.base(listUrl);
                String url = tv.sofa.app.core.XtreamApi.shortEpgUrl(base, app.store.user(), app.store.pass(), streamId, 4);
                String json = Http.get(url);
                java.util.List<tv.sofa.app.core.Epg.Prog> list = tv.sofa.app.core.Epg.parseShort(json);
                epgCache.put(streamId, list); epgWhen.put(streamId, System.currentTimeMillis());
                runOnUiThread(() -> { if (streamId.equals(epgFocused)) renderEpg(channelName, list); });
            } catch (Exception e) {
                runOnUiThread(() -> { if (streamId.equals(epgFocused)) { epgPanel.setVisibility(View.VISIBLE); epgPanel.setText(channelName + "\n(sin guía disponible)"); } });
            }
        }).start();
    }

    private void renderEpg(String channelName, java.util.List<tv.sofa.app.core.Epg.Prog> list) {
        long now = System.currentTimeMillis() / 1000;
        tv.sofa.app.core.Epg.Prog cur = tv.sofa.app.core.Epg.nowAt(list, now);
        tv.sofa.app.core.Epg.Prog nxt = tv.sofa.app.core.Epg.nextAt(list, now);
        StringBuilder s = new StringBuilder(channelName);
        if (cur != null) s.append("\nAhora  ").append(hhmm(cur.start)).append("  ").append(cur.title)
                .append("   ").append(tv.sofa.app.core.Epg.percent(cur, now)).append("%");
        if (nxt != null) s.append("\nLuego  ").append(hhmm(nxt.start)).append("  ").append(nxt.title);
        if (cur == null && nxt == null) s.append("\n(sin guía disponible)");
        epgPanel.setText(s.toString());
        epgPanel.setVisibility(View.VISIBLE);
    }

    private static final java.text.SimpleDateFormat HHMM = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
    private static String hhmm(long epochSec) {
        if (epochSec <= 0) return "--:--";
        return HHMM.format(new java.util.Date(epochSec * 1000));
    }

    private void hideEpg() { epgFocused = null; epgHandler.removeCallbacksAndMessages(null); if (epgPanel != null) epgPanel.setVisibility(View.GONE); }

    /** Programa que se emite AHORA en un canal, si ya está en caché; null si aún no se ha pedido. */
    private String liveNowText(Item ch) {
        if (ch == null || ch.url == null) return null;
        String id = tv.sofa.app.core.XtreamApi.streamId(ch.url);
        if (id.isEmpty()) return null;
        java.util.List<tv.sofa.app.core.Epg.Prog> list = epgCache.get(id);
        if (list == null) return null;
        tv.sofa.app.core.Epg.Prog cur = tv.sofa.app.core.Epg.nowAt(list, System.currentTimeMillis() / 1000);
        return cur != null ? cur.title : null;
    }

    private volatile boolean epgFilling;
    private final java.util.Set<String> epgTried = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Rellena en 2º plano la guía «ahora» de los canales visibles (directo/deportes), suave con el servidor. */
    private void startEpgFill(final List<Item> items) {
        if (epgFilling || items == null || items.size() > 400) return;   // «Todas» (enorme) se omite: elige una categoría
        final Slot slot = app.repo.currentSlot();
        final String listUrl = app.store.listUrl(slot == null ? Slot.NORMAL : slot);
        if (!tv.sofa.app.core.XtreamApi.looksXtream(listUrl)) return;
        final List<Item> todo = new ArrayList<>();
        for (Item it : items) {
            if (it.kind != Item.Kind.LIVE || it.url == null) continue;
            String id = tv.sofa.app.core.XtreamApi.streamId(it.url);
            if (id.isEmpty()) continue;
            Long when = epgWhen.get(id);
            boolean fresh = when != null && System.currentTimeMillis() - when < 600000;
            if (!fresh && epgTried.add(id)) todo.add(it);
        }
        if (todo.isEmpty()) return;
        epgFilling = true;
        final String base = tv.sofa.app.core.XtreamApi.base(listUrl), u = app.store.user(), p = app.store.pass();
        new Thread(() -> {
            try {
                int n = 0;
                for (Item it : todo) {
                    String id = tv.sofa.app.core.XtreamApi.streamId(it.url);
                    try {
                        String json = Http.get(tv.sofa.app.core.XtreamApi.shortEpgUrl(base, u, p, id, 4));
                        epgCache.put(id, tv.sofa.app.core.Epg.parseShort(json));
                        epgWhen.put(id, System.currentTimeMillis());
                    } catch (Exception ignored) {}
                    if (++n % 8 == 0) runOnUiThread(this::refreshGridCards);
                    try { Thread.sleep(60); } catch (InterruptedException e) { break; }
                }
            } finally {
                epgFilling = false;
                runOnUiThread(this::refreshGridCards);
            }
        }).start();
    }

    private void refreshGridCards() {
        if (posterGrid) return;   // solo refresca la rejilla de canales
        RecyclerView.Adapter<?> a = gridView.getAdapter();
        if (a == null) return;
        final int pos = gridView.hasFocus() ? adapterPos(gridView, getCurrentFocus()) : RecyclerView.NO_POSITION;
        try { a.notifyDataSetChanged(); } catch (Throwable ignored) {}
        if (pos != RecyclerView.NO_POSITION) gridView.post(() -> moveFocus(gridView, pos));   // conserva el foco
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
        section = null; posterGrid = true; hideEpg();
        if (groupsHeader != null) groupsHeader.setVisibility(View.GONE);
        java.util.List<Item> rec = app.store.recents();
        if (rec.isEmpty()) { groupsView.setAdapter(null); showStatus("Aún no has visto nada."); return; }
        status.setVisibility(View.GONE);
        List<Item> movies = new ArrayList<>(), series = new ArrayList<>();
        for (Item it : rec) { if (it.kind == Item.Kind.SERIES) series.add(it); else movies.add(it); }
        List<String> tabs = new ArrayList<>(); recBlocks = new ArrayList<>();
        if (!movies.isEmpty()) { tabs.add("🎬  Películas  ·  " + movies.size()); recBlocks.add(movies); }
        if (!series.isEmpty()) { tabs.add("🎞️  Series  ·  " + series.size()); recBlocks.add(series); }
        Rail rail = new Rail(tabs, true, this::showRecentBlock);
        groupsView.setAdapter(rail);
        rail.setSelected(0); showRecentBlock(0);
    }

    private void showRecentBlock(int i) {
        if (recBlocks == null || i >= recBlocks.size()) return;
        final List<Item> items = recBlocks.get(i);
        gridView.setAdapter(new Cards(items, this::playRecent, true)
                .progress(it -> app.store.getPercent(it.url))
                .rating(it -> fmtRating(genreBank.ratingOf(it)))
                .meta(it -> genreBank.metaOf(it))
                .onLong(this::removeRecentPrompt));
        if (items.size() <= 1500) startEnrich(items);
    }

    /** Mantener OK en «Continuar viendo»: ofrece quitar ese título de la lista. */
    private void removeRecentPrompt(Item it) {
        new android.app.AlertDialog.Builder(this, R.style.SofaDialog)
                .setTitle(it.name)
                .setItems(new String[]{"Quitar de Continuar viendo", "Añadir a Favoritos", "Cancelar"}, (d, w) -> {
                    if (w == 0) { app.store.removeRecent(it.url); showRecents(); }
                    else if (w == 1) addToFavorites(it);
                })
                .show();
    }

    /** true si la mayoría de los items son VOD (película/serie) → conviene tarjeta póster. */
    private boolean vodMajority(List<Item> items) {
        if (items == null || items.isEmpty()) return false;
        int vod = 0, n = Math.min(items.size(), 40);
        for (int i = 0; i < n; i++) {
            Item.Kind k = items.get(i).kind;
            if (k == Item.Kind.MOVIE || k == Item.Kind.SERIES) vod++;
        }
        return vod * 2 >= n;
    }

    /** En «Continuar viendo»: las pelis se retoman directo; las series abren su ficha para elegir capítulo. */
    private void playRecent(Item it) {
        rememberGridPos();
        if (it.kind == Item.Kind.SERIES) { openDetail(it); return; }
        resumeMovie(it);
    }

    private void openDetail(Item it) {
        app.store.addRecent(it);
        startActivity(new Intent(this, DetailActivity.class)
                .putExtra(DetailActivity.URL, it.url).putExtra(DetailActivity.TITLE, it.name)
                .putExtra(DetailActivity.LOGO, it.logo).putExtra(DetailActivity.KIND, it.kind.name()));
    }

    private void resumeMovie(Item it) {
        if (it.url == null || it.url.isEmpty()) { Toast.makeText(this, "Este contenido no está en la lista activa", Toast.LENGTH_SHORT).show(); return; }
        app.store.addRecent(it);
        if (it.url.startsWith("jf:movie:")) {
            final String id = it.url.substring("jf:movie:".length());
            Toast.makeText(this, "Abriendo…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    final String u = Jellyfin.playbackUrl(app.store.jfHost(), app.store.jfToken(), app.store.jfUserId(), id);
                    runOnUiThread(() -> startActivity(new Intent(this, PlayerActivity.class)
                            .putExtra(PlayerActivity.URL, u).putExtra(PlayerActivity.TITLE, it.name)
                            .putExtra(PlayerActivity.AUTH, Jellyfin.authHeader(app.store.jfToken()))
                            .putExtra(PlayerActivity.POS_KEY, "jf:movie:" + id)
                            .putExtra(PlayerActivity.RESUMABLE, true)));
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this, "No se pudo abrir la película.", Toast.LENGTH_LONG).show());
                }
            }).start();
        } else {
            startActivity(new Intent(this, PlayerActivity.class)
                    .putExtra(PlayerActivity.URL, it.url).putExtra(PlayerActivity.TITLE, it.name)
                    .putExtra(PlayerActivity.POS_KEY, it.url)
                    .putExtra(PlayerActivity.RESUMABLE, true));
        }
    }

    private void showFavorites() {
        section = null; hideEpg();
        if (groupsHeader != null) groupsHeader.setVisibility(View.GONE);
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
        rememberGridPos();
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
