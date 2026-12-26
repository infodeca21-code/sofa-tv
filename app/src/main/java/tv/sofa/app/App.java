package tv.sofa.app;

import android.app.Application;

/** Objetos compartidos por toda la app. */
public final class App extends Application {
    public Store store;
    public Repo repo;
    public VpnManager vpn;

    @Override public void onCreate() {
        super.onCreate();
        store = new Store(this);
        repo = new Repo(store);
        vpn = new VpnManager(this, store);
        Agent.value = store.userAgent();
    }

    public static App get(android.content.Context c) { return (App) c.getApplicationContext(); }
}
