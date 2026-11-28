package com.example.nightclock;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int TIME_COLOR = 0xFFB0B0B0;
    private static final int TEXT_COLOR = 0xFF808080;
    private static final int HINT_COLOR = 0xFF606060;

    private TextView timeView, dateView, trackView, artistView, hintView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault());

    private MediaSessionManager sessionManager;
    private final List<MediaController> controllers = new ArrayList<>();
    private boolean mediaConnected = false;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            timeView.setText(timeFmt.format(now));
            String d = dateFmt.format(now);
            if (!d.isEmpty()) {
                d = d.substring(0, 1).toUpperCase(Locale.getDefault()) + d.substring(1);
            }
            dateView.setText(d);
            handler.postDelayed(this, 1000);
        }
    };

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            refreshTrack();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            refreshTrack();
        }

        @Override
        public void onSessionDestroyed() {
            refreshTrack();
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            list -> updateSessions(list);

    private TextView text(int sp, int color, int maxLines) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(maxLines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep the screen on, but as dark as possible
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.05f;
        getWindow().setAttributes(lp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(48, 48, 48, 48);

        timeView = text(140, TIME_COLOR, 1);
        dateView = text(32, TEXT_COLOR, 1);
        trackView = text(36, TEXT_COLOR, 2);
        artistView = text(26, TEXT_COLOR, 1);
        hintView = text(18, HINT_COLOR, 3);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 90));

        hintView.setVisibility(View.GONE);
        hintView.setPadding(0, 40, 0, 0);
        hintView.setOnClickListener(v -> openListenerSettings());

        root.addView(timeView);
        root.addView(dateView);
        root.addView(spacer);
        root.addView(trackView);
        root.addView(artistView);
        root.addView(hintView);

        // Tap anywhere (except the hint) to close
        root.setOnClickListener(v -> finish());
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
        connectMedia();
        hideSystemUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        disconnectMedia();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---- Media ----

    private boolean listenerEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void showHint(boolean show) {
        if (show) {
            hintView.setText("No access to music info. Tap here and allow notification access "
                    + "for Night Clock (the clock itself works without it).");
        }
        hintView.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void openListenerSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (Exception e) {
            hintView.setText("Notification access screen is not available on this device. "
                    + "It must be enabled via ADB.");
        }
    }

    private void connectMedia() {
        if (!listenerEnabled()) {
            updateSessions(null);
            showHint(true);
            return;
        }
        try {
            sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(this, NotifListener.class);
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, cn);
            mediaConnected = true;
            updateSessions(sessionManager.getActiveSessions(cn));
            showHint(false);
        } catch (SecurityException | NullPointerException e) {
            showHint(true);
        }
    }

    private void disconnectMedia() {
        if (mediaConnected && sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Exception ignored) {
            }
        }
        mediaConnected = false;
        for (MediaController c : controllers) {
            try {
                c.unregisterCallback(controllerCallback);
            } catch (Exception ignored) {
            }
        }
        controllers.clear();
    }

    private void updateSessions(List<MediaController> list) {
        for (MediaController c : controllers) {
            try {
                c.unregisterCallback(controllerCallback);
            } catch (Exception ignored) {
            }
        }
        controllers.clear();
        if (list != null) {
            for (MediaController c : list) {
                c.registerCallback(controllerCallback);
                controllers.add(c);
            }
        }
        refreshTrack();
    }

    private void refreshTrack() {
        MediaController pick = null;
        boolean playing = false;
        for (MediaController c : controllers) {
            PlaybackState st = c.getPlaybackState();
            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                pick = c;
                playing = true;
                break;
            }
        }
        if (pick == null && !controllers.isEmpty()) {
            pick = controllers.get(0);
        }
        if (pick == null) {
            trackView.setText("");
            artistView.setText("");
            return;
        }

        MediaMetadata md = pick.getMetadata();
        String title = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null && md != null) {
            artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        }

        trackView.setText(title == null ? "" : title);
        artistView.setText(artist == null ? "" : artist);

        float alpha = playing ? 1f : 0.5f; // paused tracks are dimmer
        trackView.setAlpha(alpha);
        artistView.setAlpha(alpha);
    }
}
