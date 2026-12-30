package tv.sofa.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.datasource.cronet.CronetDataSource;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import android.content.Context;
import java.io.File;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

import java.util.ArrayList;
import java.util.List;

/** Reproduce un canal, película o episodio, con elección de audio y subtítulos. */
public final class PlayerActivity extends Activity {
    public static final String URL = "url", TITLE = "title", RESUMABLE = "resumable";
    public static final String EP_URLS = "ep_urls", EP_TITLES = "ep_titles", EP_INDEX = "ep_index";
    public static final String EP_IDS = "ep_ids";   // ids de episodios Jellyfin (se resuelven al vuelo)
    public static final String AUTH = "auth";   // cabecera Authorization (Jellyfin)
    public static final String POS_KEY = "pos_key";       // clave estable para guardar/leer la posición
    public static final String SERIES_KEY = "series_key"; // clave de la serie (para el % en «Continuar viendo»)

    private ExoPlayer player;
    private PlayerView view;
    private TextView error;
    private Button nextBtn;
    private String title, url;
    private boolean resumable;        // pelis/series: se guarda posición y se puede continuar
    private long startAtMs;           // dónde arrancar tras preguntar
    private long lastPos;             // última posición conocida (para reintentos)
    private long lastReconnectPos;    // evita bucles si el servidor corta en el mismo punto
    private int retries;

    private String[] epUrls, epTitles, epIds;   // episodios de la temporada (para «siguiente capítulo»)
    private int epIndex = -1;
    private String authHeader;           // cabecera Authorization para Jellyfin (si aplica)
    private String posKey, seriesKey;    // claves estables para la posición / el % de la serie

    private int resizeIdx = 0;
    private static final int[] RESIZE = {
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL };
    private static final String[] RESIZE_NAME = {"Ajustar", "Zoom", "Llenar"};

    // Caché en disco compartida (una sola por proceso). Guarda lo descargado y lo que va por delante,
    // así los streams a tirones se cortan mucho menos y al reconectar no se vuelve a bajar lo mismo.
    private static SimpleCache DISK_CACHE;
    private static synchronized SimpleCache diskCache(Context c) {
        if (DISK_CACHE == null) {
            File dir = new File(c.getCacheDir(), "media");
            DISK_CACHE = new SimpleCache(dir,
                    new LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024),   // 512 MB máx
                    new StandaloneDatabaseProvider(c.getApplicationContext()));
        }
        return DISK_CACHE;
    }

    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable saveTick = new Runnable() {
        @Override public void run() {
            savePos();
            checkNearEnd();
            ticker.postDelayed(this, 5000);
        }
    };

    private boolean hasNext() {
        int len = epIds != null ? epIds.length : (epUrls != null ? epUrls.length : 0);
        return len > 0 && epIndex >= 0 && epIndex + 1 < len;
    }

    /** En los últimos ~90 s (créditos), si hay siguiente capítulo, muestra el botón. */
    private void checkNearEnd() {
        if (player == null || !hasNext()) return;
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        boolean nearEnd = dur > 0 && pos > dur - 90000;
        if (nearEnd && nextBtn.getVisibility() != View.VISIBLE) {
            nextBtn.setVisibility(View.VISIBLE);
            nextBtn.requestFocus();
        } else if (!nearEnd && nextBtn.getVisibility() == View.VISIBLE) {
            nextBtn.setVisibility(View.GONE);
        }
    }

    private void playNext() {
        if (!hasNext() || player == null) return;
        epIndex++;
        if (epTitles != null && epIndex < epTitles.length) title = epTitles[epIndex];
        lastPos = 0; lastReconnectPos = 0; retries = 0; startAtMs = 0;
        nextBtn.setVisibility(View.GONE);
        error.setVisibility(View.GONE);
        if (epIds != null) {
            // Jellyfin: resolver el HLS del siguiente capítulo en segundo plano.
            final String id = epIds[epIndex];
            posKey = "jf:play:" + id;   // clave estable del episodio (la URL HLS cambia cada vez)
            new Thread(() -> {
                try {
                    String u = Jellyfin.playbackUrl(app().store.jfHost(), app().store.jfToken(), app().store.jfUserId(), id);
                    runOnUiThread(() -> swapTo(u));
                } catch (Exception e) {
                    runOnUiThread(() -> { error.setText("No se pudo preparar el siguiente capítulo."); error.setVisibility(View.VISIBLE); });
                }
            }).start();
        } else {
            posKey = epUrls[epIndex];   // IPTV: la propia URL es estable
            swapTo(epUrls[epIndex]);
        }
    }

    private void swapTo(String u) {
        if (player == null) return;
        url = u;
        player.setMediaItem(MediaItem.fromUri(Uri.parse(u)));
        player.seekTo(0);
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void cycleAspect() {
        resizeIdx = (resizeIdx + 1) % RESIZE.length;
        view.setResizeMode(RESIZE[resizeIdx]);
        Toast.makeText(this, "Pantalla: " + RESIZE_NAME[resizeIdx], Toast.LENGTH_SHORT).show();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        title = getIntent().getStringExtra(TITLE);
        url = getIntent().getStringExtra(URL);
        resumable = getIntent().getBooleanExtra(RESUMABLE, false);
        epUrls = getIntent().getStringArrayExtra(EP_URLS);
        epTitles = getIntent().getStringArrayExtra(EP_TITLES);
        epIds = getIntent().getStringArrayExtra(EP_IDS);
        epIndex = getIntent().getIntExtra(EP_INDEX, -1);
        authHeader = getIntent().getStringExtra(AUTH);
        posKey = getIntent().getStringExtra(POS_KEY);
        if (posKey == null || posKey.isEmpty()) posKey = url;   // por defecto, la propia URL
        seriesKey = getIntent().getStringExtra(SERIES_KEY);

        view = new PlayerView(this);
        view.setBackgroundColor(0xFF000000);
        view.setUseController(true);
        view.setControllerShowTimeoutMs(3500);
        view.setShowSubtitleButton(true);
        error = new TextView(this);
        error.setTextColor(0xFFEEF1F6); error.setTextSize(20);
        error.setPadding(60, 60, 60, 60); error.setGravity(Gravity.CENTER);
        error.setVisibility(View.GONE);
        nextBtn = new Button(this);
        nextBtn.setText("Siguiente capítulo ▶");
        nextBtn.setAllCaps(false);
        nextBtn.setTextColor(0xFFFFFFFF);
        nextBtn.setBackgroundColor(0xCC2F6BFF);
        nextBtn.setPadding(40, 20, 40, 20);
        nextBtn.setVisibility(View.GONE);
        nextBtn.setOnClickListener(v -> playNext());
        FrameLayout.LayoutParams nbp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        nbp.gravity = Gravity.BOTTOM | Gravity.END; nbp.setMargins(0, 0, 60, 80);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.addView(view);
        root.addView(error);
        root.addView(nextBtn, nbp);
        setContentView(root);

        long saved = resumable ? app().store.getPosition(posKey) : 0;
        if (saved > 10000) askResume(saved);
        else { startAtMs = 0; start(); }
    }

    private App app() { return (App) getApplication(); }

    /** Motor de red: Cronet si el dispositivo lo trae (Shield/Xiaomi sí), con OkHttp de reserva. */
    private DataSource.Factory buildHttp() {
        OkHttpClient client = new OkHttpClient.Builder()
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        if (authHeader != null && !authHeader.isEmpty()) headers.put("Authorization", authHeader);
        // Jellyfin (local): motor HTTP estándar de media3, que trata bien el archivo y los rangos.
        if (!headers.isEmpty()) {
            return new DefaultHttpDataSource.Factory()
                    .setUserAgent(Agent.value)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15000)
                    .setReadTimeoutMs(30000)
                    .setDefaultRequestProperties(headers);
        }
        OkHttpDataSource.Factory ok = new OkHttpDataSource.Factory(client).setUserAgent(Agent.value);
        try {
            org.chromium.net.CronetEngine engine = new org.chromium.net.CronetEngine.Builder(getApplicationContext())
                    .enableHttp2(true).enableQuic(true).build();
            CronetDataSource.Factory cf = new CronetDataSource.Factory(engine, java.util.concurrent.Executors.newSingleThreadExecutor())
                    .setUserAgent(Agent.value)
                    .setFallbackFactory(ok);   // si Cronet no puede con una petición, usa OkHttp
            if (!headers.isEmpty()) cf.setDefaultRequestProperties(headers);
            return cf;
        } catch (Throwable t) {
            app().logError("cronet", t);       // sin Cronet: solo OkHttp (igual de válido)
            return ok;
        }
    }

    /** Pregunta si continuar donde se dejó o empezar de cero. */
    private void askResume(long saved) {
        startAtMs = saved;
        new AlertDialog.Builder(this, R.style.SofaDialog)
                .setTitle(title == null ? "Continuar" : title)
                .setMessage("¿Quieres continuar donde lo dejaste (" + fmt(saved) + ") o empezar desde el principio?")
                .setCancelable(false)
                .setPositiveButton("Continuar " + fmt(saved), (d, w) -> { startAtMs = saved; start(); })
                .setNegativeButton("Desde el principio", (d, w) -> {
                    startAtMs = 0;
                    app().store.clearPosition(posKey);
                    start();
                })
                .show();
    }

    private void start() {
        // Motor de red robusto como 8K: Cronet (HTTP/2+QUIC) con OkHttp de reserva. Ambos reintentan
        // la conexión, así que cuando el servidor corta el stream (~10 min) se reabre con Range y sigue.
        DataSource.Factory http = buildHttp();
        // Caché de disco solo para pelis/series IPTV. Jellyfin (authHeader) va directo: sus streams
        // suelen ir sin longitud fija (chunked) y la caché falla al abrirlos.
        DataSource.Factory source = http;
        boolean useCache = resumable && (authHeader == null || authHeader.isEmpty());
        if (useCache) {
            try {
                source = new CacheDataSource.Factory()
                        .setCache(diskCache(this))
                        .setUpstreamDataSourceFactory(http)
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
            } catch (Throwable t) { source = http; app().logError("cache", t); }
        }
        // Búfer más holgado: menos microcortes en streams irregulares.
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(30000, 120000, 2500, 5000)
                .build();
        // Más reintentos de carga ante cortes de red antes de rendirse.
        DefaultMediaSourceFactory msf = new DefaultMediaSourceFactory(source)
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(6));
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(msf)
                .setLoadControl(load)
                .build();
        Agent.playing = true;
        view.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException e) { handleError(e); }
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) { retries = 0; error.setVisibility(View.GONE); }
                else if (state == Player.STATE_ENDED) onEnded();
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo a, Player.PositionInfo b, int reason) { savePos(); }
        });
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)));
        if (startAtMs > 0) player.seekTo(startAtMs);
        player.setPlayWhenReady(true);
        player.prepare();
        ticker.postDelayed(saveTick, 5000);
    }

    /**
     * Muchos servidores cortan la conexión a los ~10 min y mandan un «fin» limpio: el reproductor
     * cree que la peli terminó. Si no estamos realmente en el tramo final, reconectamos por el mismo
     * punto sin avisar (solo un breve rebuffer), así la emisión continúa.
     */
    private void onEnded() {
        if (player == null) return;
        boolean jf = authHeader != null && !authHeader.isEmpty();
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        boolean reallyEnded = dur <= 0 || pos >= dur - 20000;
        // La reconexión por «fin falso» es solo para el IPTV (corte del servidor). Jellyfin es local.
        if (!jf && resumable && !reallyEnded && pos > lastReconnectPos + 1000) {
            lastReconnectPos = pos;
            player.seekTo(pos);
            player.prepare();
            player.setPlayWhenReady(true);
            return;
        }
        if (resumable) app().store.clearPosition(posKey);   // fin de verdad: olvidar posición
        if (hasNext()) playNext();                        // serie: encadenar el siguiente capítulo
    }

    /** Ante un corte, reintenta unas cuantas veces retomando por donde iba antes de rendirse. */
    private void handleError(PlaybackException e) {
        boolean jfr = authHeader != null && !authHeader.isEmpty();
        long at = player != null ? Math.max(lastPos, player.getCurrentPosition()) : lastPos;
        if (!jfr && retries < 4) {
            retries++;
            if (retries >= 2) {   // el primer reintento es silencioso para que no parpadee
                error.setText("Se ha cortado la emisión. Reconectando… (" + retries + "/4)");
                error.setVisibility(View.VISIBLE);
            }
            ticker.postDelayed(() -> {
                if (player == null) return;
                if (resumable && at > 0) player.seekTo(at);
                player.prepare();
                player.setPlayWhenReady(true);
            }, 1500);
            return;
        }
        app().logError("play", e);
        // Causa más profunda, para ver el motivo real (código HTTP, cleartext, conexión…).
        Throwable root = e;
        while (root.getCause() != null) root = root.getCause();
        String extra;
        if (root instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
            extra = " (error " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) root).responseCode + ")";
        } else {
            String m = root.getMessage();
            extra = " (" + root.getClass().getSimpleName() + (m != null ? ": " + (m.length() > 90 ? m.substring(0, 90) : m) : "") + ")";
        }
        boolean jf = authHeader != null && !authHeader.isEmpty();
        if (jf) {
            error.setText("No se puede reproducir «" + title + "»" + extra + ".\nComprueba que Jarvis está encendido y accesible, y que el formato del archivo es compatible.");
        } else {
            error.setText("No se puede reproducir «" + title + "»" + extra + ".\nSi usas VPN: prueba a cambiar de país en Surfshark; el proveedor puede bloquear algunas IP de VPN.");
        }
        error.setVisibility(View.VISIBLE);
    }

    private void savePos() {
        if (!resumable || player == null) return;
        long pos = player.getCurrentPosition();
        long dur = player.getDuration();
        if (pos > 0) {
            lastPos = pos;
            long d = dur > 0 ? dur : 0;
            app().store.savePosition(posKey, pos, d);
            if (seriesKey != null && !seriesKey.isEmpty()) app().store.savePosition(seriesKey, pos, d);
        }
    }

    /** Menú de pistas: botón MENÚ del mando → audio y subtítulos. */
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (player == null) return super.onKeyDown(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                player.setPlayWhenReady(!player.getPlayWhenReady());
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_BUTTON_Y:
                chooseTracks();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    private void chooseTracks() {
        new AlertDialog.Builder(this, R.style.SofaDialog).setTitle("Opciones")
                .setItems(new String[]{"Audio", "Subtítulos", "Pantalla: " + RESIZE_NAME[resizeIdx]}, (d, w) -> {
                    if (w == 0) pickTrack(C.TRACK_TYPE_AUDIO);
                    else if (w == 1) pickTrack(C.TRACK_TYPE_TEXT);
                    else cycleAspect();
                }).show();
    }

    private void pickTrack(int trackType) {
        Tracks tracks = player.getCurrentTracks();
        final List<String> labels = new ArrayList<>();
        final List<TrackSelectionOverride> overrides = new ArrayList<>();
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != trackType) continue;
            TrackGroup group = g.getMediaTrackGroup();
            for (int i = 0; i < group.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                String lang = group.getFormat(i).language;
                String lbl = group.getFormat(i).label;
                labels.add(lbl != null ? lbl : (lang != null ? lang : "Pista " + (i + 1)));
                overrides.add(new TrackSelectionOverride(group, i));
            }
        }
        if (trackType == C.TRACK_TYPE_TEXT) { labels.add("Desactivar"); overrides.add(null); }
        if (labels.isEmpty()) { labels.add("No hay pistas"); overrides.add(null); }
        new AlertDialog.Builder(this, R.style.SofaDialog)
                .setTitle(trackType == C.TRACK_TYPE_AUDIO ? "Audio" : "Subtítulos")
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    TrackSelectionOverride ov = overrides.get(w);
                    TrackSelectionParameters.Builder bld = player.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(trackType, ov == null && trackType == C.TRACK_TYPE_TEXT)
                            .clearOverridesOfType(trackType);
                    if (ov != null) bld.addOverride(ov);
                    player.setTrackSelectionParameters(bld.build());
                }).show();
    }

    private static String fmt(long ms) {
        long s = ms / 1000, h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
                     : String.format(java.util.Locale.US, "%d:%02d", m, sec);
    }

    @Override protected void onStop() {
        super.onStop();
        ticker.removeCallbacksAndMessages(null);
        savePos();
        Agent.playing = false;
        if (player != null) { player.release(); player = null; }
    }
}
