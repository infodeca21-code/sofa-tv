package tv.sofa.app;

import android.app.Application;

/** Objetos compartidos por toda la app. */
public final class App extends Application {
    public Store store;
    public Repo repo;
    public VpnManager vpn;

    @Override public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "last_crash.txt"));
                o.write(("v" + BuildConfig.VERSION_NAME + "\n" + sw).getBytes("UTF-8"));
                o.close();
            } catch (Exception ignored) {}
            if (prev != null) prev.uncaughtException(t, e);
        });
        store = new Store(this);
        repo = new Repo(store);
        vpn = new VpnManager(this, store);
        Agent.value = store.userAgent();
    }

    public void logError(String where, Throwable e) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "last_crash.txt"));
            o.write(("v" + BuildConfig.VERSION_NAME + " [" + where + "]\n" + sw).getBytes("UTF-8"));
            o.close();
        } catch (Exception ignored) {}
    }

    public static App get(android.content.Context c) { return (App) c.getApplicationContext(); }
}
