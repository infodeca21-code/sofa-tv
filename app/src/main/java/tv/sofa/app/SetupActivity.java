package tv.sofa.app;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import tv.sofa.app.core.ListUrl;
import tv.sofa.app.core.SetupServer;
import tv.sofa.app.core.Slot;
import tv.sofa.app.core.WgConf;

/** Pantalla con QR: el usuario configura todo cómodamente desde el móvil. */
public final class SetupActivity extends Activity {
    private SetupServer server;
    private Store store;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = App.get(this).store;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(android.view.Gravity.CENTER);
        root.setPadding(60, 60, 60, 60);
        root.setBackgroundColor(0xFF0E131C);

        TextView title = new TextView(this);
        title.setText("Configurar desde el móvil");
        title.setTextColor(0xFFEEF1F6); title.setTextSize(30);
        title.setGravity(android.view.Gravity.CENTER);

        ImageView qr = new ImageView(this);
        TextView hint = new TextView(this);
        hint.setTextColor(0xFFAAB4C5); hint.setTextSize(18);
        hint.setGravity(android.view.Gravity.CENTER);
        hint.setPadding(0, 40, 0, 0);

        root.addView(title);
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(520, 520);
        qp.topMargin = 40; root.addView(qr, qp);
        root.addView(hint);
        setContentView(root);

        try {
            String page = asset("setup.html");
            server = new SetupServer(page, handler);
            String ip = Net.localIp();
            if (ip == null) {
                hint.setText("Conecta el televisor a la red para poder configurarlo desde el móvil.");
                return;
            }
            String url = "http://" + ip + server.path();
            Bitmap code = Qr.of(url, 520);
            if (code != null) qr.setImageBitmap(code);
            hint.setText("Escanea el código con el móvil (misma WiFi)\n" + url);
        } catch (Exception e) {
            hint.setText("No se ha podido abrir la configuración: " + e.getMessage());
        }
    }

    private final SetupServer.Handler handler = new SetupServer.Handler() {
        @Override public JSONObject state() throws Exception {
            JSONObject o = new JSONObject();
            o.put("user", store.user());
            o.put("hasPass", !store.pass().isEmpty());
            o.put("tpl_normal", store.template(Slot.NORMAL));
            o.put("tpl_vpn", store.template(Slot.VPN));
            o.put("countries", android.text.TextUtils.join(", ", store.vpnCountries()));
            return o;
        }

        @Override public void save(JSONObject d) throws Exception {
            // Servidores (avanzado): solo si vienen rellenos
            String tn = d.optString("tpl_normal", "").trim();
            String tv = d.optString("tpl_vpn", "").trim();
            if (!tn.isEmpty()) { checkTpl(tn); store.setTemplate(Slot.NORMAL, tn); }
            if (!tv.isEmpty()) { checkTpl(tv); store.setTemplate(Slot.VPN, tv); }

            // Usuario y contraseña, los mismos para las dos listas
            String user = d.optString("user", "").trim();
            String pass = d.optString("pass", "");
            if (!user.isEmpty() || !pass.isEmpty()) {
                if (user.isEmpty() || pass.isEmpty())
                    throw new IllegalArgumentException("Pon usuario y contraseña (valen para las dos listas).");
                store.setCreds(user, pass);
            }

            // Archivos de VPN de Surfshark
            JSONArray confs = d.optJSONArray("confs");
            if (confs != null) for (int i = 0; i < confs.length(); i++) {
                JSONObject c = confs.getJSONObject(i);
                String text = c.optString("text", ""), name = c.optString("name", "vpn" + i);
                String problem = WgConf.problem(text);
                if (problem != null) throw new IllegalArgumentException("El archivo «" + name + "» " + problem + ".");
                store.putVpn(WgConf.label(name), text);
            }

            store.invalidateCache();
            runOnUiThread(() -> App.get(SetupActivity.this).repo.load(
                    store.hasList(Slot.NORMAL) ? Slot.NORMAL : Slot.VPN, true, (cat, err) -> {}));
        }

        private void checkTpl(String tpl) {
            if (!ListUrl.isWeb(tpl))
                throw new IllegalArgumentException("El servidor debe empezar por http:// o https://");
        }
    };

    private String asset(String name) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open(name), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) sb.append(l).append('\n');
        }
        return sb.toString();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (server != null) try { server.close(); } catch (Exception ignored) {}
    }
}
