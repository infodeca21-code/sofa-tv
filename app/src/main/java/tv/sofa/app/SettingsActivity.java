package tv.sofa.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import tv.sofa.app.core.Slot;

/** Ajustes: motor de VPN, país, configuración por móvil, PIN y refresco de listas. */
public final class SettingsActivity extends Activity {
    private App app;
    private LinearLayout list;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0E131C);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(60, 40, 60, 40);
        sv.addView(list);
        setContentView(sv);
        render();
    }

    private void render() {
        list.removeAllViews();
        header("Ajustes");

        header2("Listas");
        item("Configurar desde el móvil (QR)", "Añade o cambia las listas y los archivos de VPN", () ->
                startActivity(new Intent(this, SetupActivity.class)));
        item("Actualizar la lista ahora", estado(), () ->
                app.repo.load(app.repo.currentSlot() == null ? Slot.NORMAL : app.repo.currentSlot(), true, (c, e) ->
                        Toast.makeText(this, e == null ? "Lista actualizada" : e, Toast.LENGTH_LONG).show()));

        header2("VPN");
        item("Modo de conexión", app.store.engine() == Store.Engine.INTERNAL
                        ? "VPN interna (archivos de Surfshark en la app)" : "Abrir la app de Surfshark",
                this::chooseEngine);
        item("Cuándo usar la lista con VPN", modoTexto(), this::chooseMode);
        if (app.store.engine() == Store.Engine.INTERNAL) {
            List<String> countries = app.store.vpnCountries();
            item("País de Surfshark", countries.isEmpty() ? "Sin archivos aún" :
                    "Actual: " + (app.store.currentCountry().isEmpty() ? countries.get(0) : app.store.currentCountry()), this::chooseCountry);
        } else {
            item("Abrir Surfshark", SurfsharkApp.installed(this) ? "Conéctate con tu código de activación" : "No instalada: abrir en la tienda",
                    () -> SurfsharkApp.open(this));
        }

        header2("Adultos");
        item(app.store.hasPin() ? "Cambiar el PIN" : "Crear el PIN", "Controla el acceso a la sección Adultos",
                () -> PinDialog.change(this, app.store));
        item("Reclasificar categorías", "Marca o quita categorías como adultos o deportes", this::manageCategories);
    }

    private String estado() {
        Slot s = app.repo.currentSlot();
        return s == null ? "Ninguna lista cargada" : (s == Slot.VPN ? "Lista con VPN" : "Lista principal") + " en uso";
    }

    private String modoTexto() {
        switch (app.store.mode()) {
            case VPN: return "Siempre la lista con VPN";
            case NORMAL: return "Siempre la lista principal";
            default: return "Automático: con VPN usa una lista, sin VPN la otra";
        }
    }

    private void chooseEngine() {
        new AlertDialog.Builder(this).setTitle("Modo de conexión")
                .setItems(new String[]{"VPN interna (WireGuard de Surfshark en la app)", "Abrir la app de Surfshark"}, (d, w) -> {
                    app.store.setEngine(w == 0 ? Store.Engine.INTERNAL : Store.Engine.SURFSHARK_APP);
                    render();
                }).show();
    }

    private void chooseMode() {
        new AlertDialog.Builder(this).setTitle("Cuándo usar la lista con VPN")
                .setItems(new String[]{"Automático", "Siempre la principal", "Siempre la de VPN"}, (d, w) -> {
                    app.store.setMode(w == 0 ? Slot.Mode.AUTO : w == 1 ? Slot.Mode.NORMAL : Slot.Mode.VPN);
                    render();
                }).show();
    }

    private void chooseCountry() {
        final List<String> c = app.store.vpnCountries();
        if (c.isEmpty()) { Toast.makeText(this, "Añade archivos de Surfshark desde el móvil (QR)", Toast.LENGTH_LONG).show(); return; }
        new AlertDialog.Builder(this).setTitle("País de Surfshark")
                .setItems(c.toArray(new String[0]), (d, w) -> { app.store.setCurrentCountry(c.get(w)); render(); }).show();
    }

    private void manageCategories() {
        if (app.repo.current() == null) { Toast.makeText(this, "Carga una lista primero", Toast.LENGTH_SHORT).show(); return; }
        java.util.LinkedHashSet<String> groups = new java.util.LinkedHashSet<>();
        for (tv.sofa.app.core.Item i : app.repo.current().raw) groups.add(i.group);
        final List<String> g = new java.util.ArrayList<>(groups);
        new AlertDialog.Builder(this).setTitle("Elige una categoría")
                .setItems(g.toArray(new String[0]), (d, w) -> categoryActions(g.get(w))).show();
    }

    private void categoryActions(String group) {
        new AlertDialog.Builder(this).setTitle(group)
                .setItems(new String[]{"Marcar como adultos", "Quitar de adultos", "Marcar como deportes", "Quitar de deportes", "Dejar como venía"}, (d, w) -> {
                    switch (w) {
                        case 0: app.store.setOverride("adult", group, true); break;
                        case 1: app.store.setOverride("adult", group, false); break;
                        case 2: app.store.setOverride("sports", group, true); break;
                        case 3: app.store.setOverride("sports", group, false); break;
                        default: app.store.setOverride("adult", group, null); app.store.setOverride("sports", group, null);
                    }
                    app.repo.reclassify((c, e) -> Toast.makeText(this, "Categorías actualizadas", Toast.LENGTH_SHORT).show());
                }).show();
    }

    // ---------- piezas visuales ----------
    private void header(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(0xFFFFB545); v.setTextSize(30);
        v.setPadding(0, 0, 0, 20); list.addView(v);
    }

    private void header2(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(0xFFAAB4C5); v.setTextSize(16);
        v.setPadding(0, 30, 0, 10); list.addView(v);
    }

    private void item(String title, String sub, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(28, 22, 28, 22);
        row.setFocusable(true); row.setFocusableInTouchMode(true);
        row.setBackgroundColor(0xFF1B2231);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = 12; row.setLayoutParams(lp);
        TextView t = new TextView(this); t.setText(title); t.setTextColor(0xFFEEF1F6); t.setTextSize(19);
        TextView s = new TextView(this); s.setText(sub); s.setTextColor(0xFFAAB4C5); s.setTextSize(14);
        row.addView(t); row.addView(s);
        row.setOnFocusChangeListener((v, has) -> { row.setBackgroundColor(has ? 0xFF2A3346 : 0xFF1B2231); t.setTextColor(has ? 0xFFFFB545 : 0xFFEEF1F6); });
        row.setOnClickListener(v -> onClick.run());
        list.addView(row);
    }
}
