package tv.sofa.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.widget.EditText;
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
        item("Usuario y contraseña", creds(), this::enterCreds);
        item("Servidores (avanzado)", "Cambiar las direcciones de los proveedores", this::editServers);
        item("Importar archivo de VPN (.conf)", "Elige un archivo .conf de Surfshark desde este aparato", this::importConf);
        item("Identificador (avanzado)", "Cómo se presenta la app ante el proveedor; cámbialo si da 403/884", this::editAgent);
        item("Actualizar la lista ahora", estado(), () ->
                app.repo.load(app.repo.currentSlot() == null ? Slot.NORMAL : app.repo.currentSlot(), true, (c, e) ->
                        Toast.makeText(this, e == null ? "Lista actualizada" : e, Toast.LENGTH_LONG).show()));

        header2("Aplicación");
        item("Buscar actualización", "Versión actual: " + BuildConfig.VERSION_NAME + " · comprueba si hay una nueva en GitHub",
                () -> Updater.checkNow(this));

        header2("Mi biblioteca (Jellyfin)");
        item(app.store.jfOn() ? "Jellyfin conectado" : "Conectar Jellyfin",
                app.store.jfOn() ? ("Servidor: " + app.store.jfHost() + " · usuario: " + app.store.jfUser())
                                 : "Tus pelis y series descargadas, por IP. Cada usuario pone el suyo.",
                this::enterJellyfin);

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

        header2("Diagnóstico");
        item("Ver último error", "Si la app se cierra sola, aquí sale el motivo", () -> {
            String c = app.store.lastCrash();
            new AlertDialog.Builder(this).setTitle("Último error")
                    .setMessage(c.isEmpty() ? "No hay errores registrados." : c)
                    .setPositiveButton("Cerrar", null).show();
        });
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

    private String creds() {
        String u = app.store.user();
        return u.isEmpty() ? "Sin configurar" : "Usuario: " + u;
    }

    /** Escribir usuario y contraseña a mano (sirve en móvil y en la tele). */
    private void enterCreds() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 0);
        final EditText user = new EditText(this);
        user.setHint("Usuario"); user.setText(app.store.user());
        user.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText pass = new EditText(this);
        pass.setHint("Contraseña");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        box.addView(user); box.addView(pass);
        new AlertDialog.Builder(this).setTitle("Usuario y contraseña")
                .setMessage("Valen para las dos listas (con VPN y sin VPN).")
                .setView(box)
                .setPositiveButton("Guardar", (d, w) -> {
                    String u = user.getText().toString().trim(), p = pass.getText().toString();
                    if (u.isEmpty() || p.isEmpty()) { toast("Pon usuario y contraseña"); return; }
                    app.store.setCreds(u, p);
                    app.store.invalidateCache();
                    app.repo.load(Slot.NORMAL, true, (c, e) -> { toast(e == null ? "Guardado" : e); render(); });
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void enterJellyfin() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 0);
        final EditText host = new EditText(this);
        host.setHint("http://192.168.2.x:8096"); host.setText(app.store.jfHost());
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText user = new EditText(this);
        user.setHint("Usuario de Jellyfin"); user.setText(app.store.jfUser());
        user.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText pass = new EditText(this);
        pass.setHint("Contraseña");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        box.addView(host); box.addView(user); box.addView(pass);
        new AlertDialog.Builder(this).setTitle("Conectar Jellyfin")
                .setMessage("Solo por IP: debes estar en tu red o con la VPN puesta. Cada usuario conecta el suyo.")
                .setView(box)
                .setPositiveButton("Conectar", (d, w) -> {
                    String h = host.getText().toString().trim();
                    String u = user.getText().toString().trim();
                    String p = pass.getText().toString();
                    if (h.isEmpty() || u.isEmpty()) { toast("Pon al menos servidor y usuario"); return; }
                    toast("Conectando a Jellyfin…");
                    new Thread(() -> {
                        try {
                            String[] s = Jellyfin.authenticate(h, u, p);
                            app.store.setJellyfin(Jellyfin.normHost(h), u, s[0], s[1]);
                            int movies = 0, series = 0;
                            try {
                                java.util.List<tv.sofa.app.core.Item> cat = Jellyfin.catalog(Jellyfin.normHost(h), s[0], s[1]);
                                for (tv.sofa.app.core.Item it : cat) {
                                    if (it.kind == tv.sofa.app.core.Item.Kind.MOVIE) movies++;
                                    else if (it.kind == tv.sofa.app.core.Item.Kind.SERIES) series++;
                                }
                            } catch (Exception ex) { app.logError("jellyfin-cat", ex); }
                            final int fm = movies, fs = series;
                            runOnUiThread(() -> { HomeActivity.needsRebuild = true; render(); reloadList();
                                new AlertDialog.Builder(this).setTitle("Jellyfin conectado")
                                        .setMessage("Películas: " + fm + "\nSeries: " + fs
                                                + (fs == 0 ? "\n\nJellyfin no devuelve ninguna serie. Revisa que en Jellyfin tengas una biblioteca de tipo \"Programas de TV\" apuntando a la carpeta de Sonarr, y que esté escaneada." : ""))
                                        .setPositiveButton("OK", null).show(); });
                        } catch (Exception e) {
                            app.logError("jellyfin", e);
                            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                            runOnUiThread(() -> toast("Jellyfin: " + msg));
                        }
                    }).start();
                })
                .setNeutralButton("Quitar", (d, w) -> { app.store.clearJellyfin(); HomeActivity.needsRebuild = true; render(); reloadList(); })
                .setNegativeButton("Cancelar", null).show();
    }

    private void reloadList() {
        app.repo.rebuild((c, e) -> HomeActivity.needsRebuild = true);
    }

    private void editServers() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 0);
        final EditText tn = new EditText(this); tn.setText(app.store.template(Slot.NORMAL));
        final EditText tv = new EditText(this); tv.setText(app.store.template(Slot.VPN));
        tn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        tv.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        TextView l1 = new TextView(this); l1.setText("Servidor sin VPN"); l1.setTextColor(0xFFAAB4C5);
        TextView l2 = new TextView(this); l2.setText("Servidor con VPN"); l2.setTextColor(0xFFAAB4C5);
        box.addView(l1); box.addView(tn); box.addView(l2); box.addView(tv);
        new AlertDialog.Builder(this).setTitle("Servidores")
                .setMessage("Usa {USER} y {PASS} donde van el usuario y la contraseña.")
                .setView(box)
                .setPositiveButton("Guardar", (d, w) -> {
                    app.store.setTemplate(Slot.NORMAL, tn.getText().toString());
                    app.store.setTemplate(Slot.VPN, tv.getText().toString());
                    app.store.invalidateCache(); render(); toast("Servidores guardados");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void editAgent() {
        final EditText in = new EditText(this);
        in.setText(app.store.userAgent());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        new AlertDialog.Builder(this).setTitle("Identificador (User-Agent)")
                .setMessage("Por defecto se presenta como un navegador. Si tu proveedor pide otro, prueba p. ej. IPTVSmartersPlayer/1.0 u okhttp/4.9.3.")
                .setView(in)
                .setPositiveButton("Guardar", (d, w) -> {
                    app.store.setUserAgent(in.getText().toString());
                    Agent.value = app.store.userAgent();
                    app.store.invalidateCache();
                    app.repo.load(app.repo.currentSlot() == null ? Slot.NORMAL : app.repo.currentSlot(), true,
                            (c, e) -> toast(e == null ? "Guardado" : e));
                    render();
                })
                .setNeutralButton("Por defecto", (d, w) -> { app.store.setUserAgent(""); Agent.value = app.store.userAgent(); render(); })
                .setNegativeButton("Cancelar", null).show();
    }

    private void importConf() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, 42); }
        catch (Exception e) { toast("No hay selector de archivos en este aparato"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 42 || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            String text = new String(b.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            String problem = tv.sofa.app.core.WgConf.problem(text);
            if (problem != null) { toast("El archivo " + problem); return; }
            String name = uri.getLastPathSegment();
            if (name != null && name.contains("/")) name = name.substring(name.lastIndexOf('/') + 1);
            app.store.putVpn(tv.sofa.app.core.WgConf.label(name == null ? "vpn" : name), text);
            render(); toast("Archivo de VPN añadido");
        } catch (Exception e) {
            toast("No se ha podido leer el archivo");
        }
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }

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
