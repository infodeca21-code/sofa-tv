package tv.sofa.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import com.wireguard.android.backend.Backend;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tv.sofa.app.core.WgConf;

/** Enciende y apaga la VPN de Surfshark dentro de la app, solo para la app. */
public final class VpnManager {
    public interface Listener { void onVpn(boolean active, boolean connecting); }

    private final Context ctx;
    private final Store store;
    private final Backend backend;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SofaTunnel tunnel = new SofaTunnel();
    private volatile boolean up, connecting;
    private Listener listener;

    public VpnManager(Context ctx, Store store) {
        this.ctx = ctx.getApplicationContext();
        this.store = store;
        this.backend = new GoBackend(this.ctx);
    }

    public void setListener(Listener l) { this.listener = l; notifyState(); }

    /** True si hay VPN activa: la nuestra o una externa (p. ej. en el router). */
    public boolean anyVpnActive() {
        if (up) return true;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    public boolean isOurVpnUp() { return up; }

    /** Intent de permiso de VPN la primera vez, o null si ya está concedido. */
    public android.content.Intent prepare() { return GoBackend.VpnService.prepare(ctx); }

    public void connect(String country) {
        connecting = true; notifyState();
        io.execute(() -> {
            try {
                String conf = WgConf.onlyFor(store.vpnConf(country), ctx.getPackageName());
                Config cfg = Config.parse(new BufferedReader(new StringReader(conf)));
                backend.setState(tunnel, Tunnel.State.UP, cfg);
                store.setCurrentCountry(country);
                up = true;
            } catch (Exception e) {
                up = false;
            } finally {
                connecting = false; notifyState();
            }
        });
    }

    public void disconnect() {
        io.execute(() -> {
            try { backend.setState(tunnel, Tunnel.State.DOWN, null); } catch (Exception ignored) {}
            up = false; notifyState();
        });
    }

    private void notifyState() {
        final boolean a = up, c = connecting;
        main.post(() -> { if (listener != null) listener.onVpn(a, c); });
    }

    private final class SofaTunnel implements Tunnel {
        @Override public String getName() { return "sofa"; }
        @Override public void onStateChange(State newState) {
            up = newState == State.UP;
            notifyState();
        }
    }
}
