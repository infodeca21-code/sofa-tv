package tv.sofa.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.List;

/** Reproduce un canal, película o episodio, con elección de audio y subtítulos. */
public final class PlayerActivity extends Activity {
    public static final String URL = "url", TITLE = "title";

    private ExoPlayer player;
    private PlayerView view;
    private TextView error;
    private String title;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        title = getIntent().getStringExtra(TITLE);
        view = new PlayerView(this);
        view.setBackgroundColor(0xFF000000);
        view.setUseController(true);
        view.setControllerShowTimeoutMs(3500);
        view.setShowSubtitleButton(true);
        error = new TextView(this);
        error.setTextColor(0xFFEEF1F6); error.setTextSize(20);
        error.setPadding(60, 60, 60, 60); error.setGravity(Gravity.CENTER);
        error.setVisibility(View.GONE);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.addView(view);
        root.addView(error);
        setContentView(root);
        start(getIntent().getStringExtra(URL));
    }

    private void start(String url) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Agent.value).setAllowCrossProtocolRedirects(true);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http)).build();
        Agent.playing = true;
        view.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException e) {
                String extra = "";
                Throwable cause = e.getCause();
                if (cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                    extra = " (error " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) cause).responseCode + ")";
                }
                error.setText("No se puede reproducir «" + title + "»" + extra + ".\nSi usas VPN: prueba a cambiar de país en Surfshark; el proveedor puede bloquear algunas IP de VPN.");
                error.setVisibility(View.VISIBLE);
            }
        });
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)));
        player.setPlayWhenReady(true);
        player.prepare();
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
        new AlertDialog.Builder(this).setTitle("Pistas")
                .setItems(new String[]{"Audio", "Subtítulos"}, (d, w) ->
                        pickTrack(w == 0 ? C.TRACK_TYPE_AUDIO : C.TRACK_TYPE_TEXT)).show();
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
        new AlertDialog.Builder(this)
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

    @Override protected void onStop() {
        super.onStop();
        Agent.playing = false;
        if (player != null) { player.release(); player = null; }
    }
}
