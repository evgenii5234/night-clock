package com.example.nightclock;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final int DEFAULT_TIME_COLOR = 0xFFB0B0B0;
    private static final int DEFAULT_TEXT_COLOR = 0xFF808080;
    private static final int HINT_COLOR = 0xFF606060;

    private static final String KEY_FONT = "font";
    private static final String KEY_TIME_COLOR = "color_time";
    private static final String KEY_TEXT_COLOR = "color_text";

    // Fonts built into Android (no files needed). On some firmwares a few of them
    // may look the same as the standard one if that font is missing.
    private static final String[] FONT_NAMES = {
            "Стандартный", "Тонкий", "Лёгкий", "Жирный", "Узкий",
            "С засечками", "Моноширинный", "Рукописный", "Casual"
    };
    private static final String[] FONT_FAMILIES = {
            "sans-serif", "sans-serif-thin", "sans-serif-light", "sans-serif-black",
            "sans-serif-condensed", "serif", "monospace", "cursive", "casual"
    };

    private static final int[] COLORS = {
            0xFF808080, 0xFFB0B0B0, 0xFFFFFFFF, 0xFFFFD9A0, 0xFFFF5252, 0xFFFF9800,
            0xFFFFEB3B, 0xFF66BB6A, 0xFF26C6DA, 0xFF42A5F5, 0xFFAB47BC, 0xFFEC407A
    };

    // File extensions that some players show as part of the title
    private static final Pattern AUDIO_EXT = Pattern.compile(
            "\\.(mp3|flac|wav|wave|m4a|m4b|aac|ogg|oga|opus|wma|ape|alac|aiff|aif|wv|mp2|mpc|dsf|dff|ac3|webm|mp4)$",
            Pattern.CASE_INSENSITIVE);

    private SharedPreferences prefs;
    private TextView timeView, dateView, trackView, artistView, hintView;
    private TextView idleStatusView; // only exists while the settings dialog is open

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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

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
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE);

        // Keep the screen on, but as dark as possible
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.05f;
        getWindow().setAttributes(lp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(48, 48, 48, 48);

        timeView = text(140, DEFAULT_TIME_COLOR, 1);
        dateView = text(32, DEFAULT_TEXT_COLOR, 1);
        trackView = text(36, DEFAULT_TEXT_COLOR, 2);
        artistView = text(26, DEFAULT_TEXT_COLOR, 1);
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

        TextView settingsBtn = text(18, HINT_COLOR, 1);
        settingsBtn.setText("Настройки");
        settingsBtn.setPadding(40, 30, 40, 30);
        settingsBtn.setOnClickListener(v -> openSettings());

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        frame.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(settingsBtn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END));

        // Tap anywhere to close, long press for settings
        frame.setOnClickListener(v -> finish());
        frame.setOnLongClickListener(v -> {
            openSettings();
            return true;
        });

        setContentView(frame);
        applyStyle();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
        connectMedia();
        hideSystemUi();
        updateIdleStatus();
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

    // ---- Style (font + colors) ----

    private int fontIndex() {
        int i = prefs.getInt(KEY_FONT, 0);
        return (i < 0 || i >= FONT_FAMILIES.length) ? 0 : i;
    }

    private void applyStyle() {
        Typeface tf = Typeface.create(FONT_FAMILIES[fontIndex()], Typeface.NORMAL);
        int timeColor = prefs.getInt(KEY_TIME_COLOR, DEFAULT_TIME_COLOR);
        int textColor = prefs.getInt(KEY_TEXT_COLOR, DEFAULT_TEXT_COLOR);

        timeView.setTypeface(tf);
        dateView.setTypeface(tf);
        trackView.setTypeface(tf);
        artistView.setTypeface(tf);

        timeView.setTextColor(timeColor);
        dateView.setTextColor(textColor);
        trackView.setTextColor(textColor);
        artistView.setTextColor(textColor);
    }

    // ---- Settings dialogs ----

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(18), 0, dp(6));
        return t;
    }

    private void markSelected(List<View> swatches, int selected) {
        for (View v : swatches) {
            int color = (Integer) v.getTag();
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(color);
            d.setStroke(color == selected ? dp(3) : dp(1), color == selected ? Color.WHITE : 0xFF555555);
            v.setBackground(d);
        }
    }

    private HorizontalScrollView colorRow(final String key, int def) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(row);

        final List<View> swatches = new ArrayList<>();
        for (final int color : COLORS) {
            View v = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
            lp.setMargins(0, dp(6), dp(12), dp(6));
            v.setLayoutParams(lp);
            v.setTag(color);
            v.setOnClickListener(x -> {
                prefs.edit().putInt(key, color).apply();
                applyStyle();
                markSelected(swatches, color);
            });
            row.addView(v);
            swatches.add(v);
        }
        markSelected(swatches, prefs.getInt(key, def));
        return hs;
    }

    private void showDialogWindow(Dialog dlg, View content) {
        dlg.setContentView(content);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0xFF202020));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.8),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private boolean idleServiceEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_accessibility_services");
        return flat != null && flat.contains(getPackageName());
    }

    private void updateIdleStatus() {
        if (idleStatusView == null) return;
        idleStatusView.setText(idleServiceEnabled()
                ? "Служба автозапуска включена."
                : "Служба автозапуска выключена. Нажмите кнопку ниже и включите Night Clock "
                + "в списке специальных возможностей.");
    }

    private void openSettings() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(14));
        scroll.addView(box);

        // Font
        box.addView(label("Шрифт"));
        RadioGroup group = new RadioGroup(this);
        int[] ids = new int[FONT_NAMES.length];
        for (int i = 0; i < FONT_NAMES.length; i++) {
            RadioButton rb = new RadioButton(this);
            ids[i] = View.generateViewId();
            rb.setId(ids[i]);
            rb.setTag(i);
            rb.setText(FONT_NAMES[i]);
            rb.setTypeface(Typeface.create(FONT_FAMILIES[i], Typeface.NORMAL));
            rb.setTextColor(Color.WHITE);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            group.addView(rb);
        }
        group.check(ids[fontIndex()]);
        group.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null) {
                prefs.edit().putInt(KEY_FONT, (Integer) v.getTag()).apply();
                applyStyle();
            }
        });
        box.addView(group);

        // Colors
        box.addView(label("Цвет времени"));
        box.addView(colorRow(KEY_TIME_COLOR, DEFAULT_TIME_COLOR));
        box.addView(label("Цвет даты и названия трека"));
        box.addView(colorRow(KEY_TEXT_COLOR, DEFAULT_TEXT_COLOR));

        // Autostart after inactivity
        box.addView(label("Автозапуск после бездействия"));

        CheckBox enable = new CheckBox(this);
        enable.setText("Показывать часы после бездействия");
        enable.setTextColor(Color.WHITE);
        enable.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        enable.setChecked(prefs.getBoolean(Prefs.IDLE_ENABLED, false));
        enable.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(Prefs.IDLE_ENABLED, checked).apply();
            updateIdleStatus();
        });
        box.addView(enable);

        HorizontalScrollView minsScroll = new HorizontalScrollView(this);
        RadioGroup mins = new RadioGroup(this);
        mins.setOrientation(LinearLayout.HORIZONTAL);
        int[] options = {1, 2, 5, 10, 15, 30};
        int[] minIds = new int[options.length];
        int curMin = prefs.getInt(Prefs.IDLE_MINUTES, 5);
        int curIdx = 2;
        for (int i = 0; i < options.length; i++) {
            RadioButton rb = new RadioButton(this);
            minIds[i] = View.generateViewId();
            rb.setId(minIds[i]);
            rb.setTag(options[i]);
            rb.setText(options[i] + " мин");
            rb.setTextColor(Color.WHITE);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            mins.addView(rb);
            if (options[i] == curMin) curIdx = i;
        }
        mins.check(minIds[curIdx]);
        mins.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null) {
                prefs.edit().putInt(Prefs.IDLE_MINUTES, (Integer) v.getTag()).apply();
            }
        });
        minsScroll.addView(mins);
        box.addView(minsScroll);

        idleStatusView = new TextView(this);
        idleStatusView.setTextColor(0xFFBBBBBB);
        idleStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        idleStatusView.setPadding(0, dp(8), 0, dp(4));
        box.addView(idleStatusView);
        updateIdleStatus();

        Button accBtn = new Button(this);
        accBtn.setText("Включить службу в настройках");
        accBtn.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Exception e) {
                idleStatusView.setText("Экран специальных возможностей недоступен на этой прошивке. "
                        + "Службу нужно включать через ADB.");
            }
        });
        box.addView(accBtn);

        Button exclBtn = new Button(this);
        exclBtn.setText("Не показывать поверх этих приложений…");
        exclBtn.setOnClickListener(v -> openExclusions());
        box.addView(exclBtn);

        // Buttons
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(20), 0, 0);

        Button reset = new Button(this);
        reset.setText("Сбросить");
        reset.setOnClickListener(v -> {
            prefs.edit().clear().apply();
            applyStyle();
            dlg.dismiss();
            openSettings();
        });

        Button done = new Button(this);
        done.setText("Готово");
        done.setOnClickListener(v -> dlg.dismiss());

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp.setMargins(dp(6), 0, dp(6), 0);
        buttons.addView(reset, bp);
        buttons.addView(done, bp);
        box.addView(buttons);

        dlg.setOnDismissListener(d -> {
            idleStatusView = null;
            hideSystemUi();
        });
        showDialogWindow(dlg, scroll);
    }

    private void openExclusions() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);

        // package -> label (one row per app)
        Map<String, String> apps = new LinkedHashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (!pkg.equals(getPackageName()) && !apps.containsKey(pkg)) {
                apps.put(pkg, String.valueOf(ri.loadLabel(pm)));
            }
        }
        List<Map.Entry<String, String>> entries = new ArrayList<>(apps.entrySet());
        Collections.sort(entries, (a, b) -> a.getValue().compareToIgnoreCase(b.getValue()));

        final Set<String> chosen = new HashSet<>();
        Set<String> saved = prefs.getStringSet(Prefs.EXCLUDED, null);
        if (saved != null) chosen.addAll(saved);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(14));
        scroll.addView(box);

        box.addView(label("Не показывать часы поверх:"));

        TextView note = new TextView(this);
        note.setText("Навигация и камера отмечены автоматически. Отметьте также видео и другие "
                + "приложения, поверх которых часы появляться не должны.");
        note.setTextColor(0xFFBBBBBB);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        box.addView(note);

        for (Map.Entry<String, String> e : entries) {
            final String pkg = e.getKey();
            CheckBox cb = new CheckBox(this);
            cb.setTextColor(Color.WHITE);
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            if (Prefs.isNavLike(pkg)) {
                cb.setText(e.getValue() + " (всегда)");
                cb.setChecked(true);
                cb.setEnabled(false);
            } else {
                cb.setText(e.getValue());
                cb.setChecked(chosen.contains(pkg));
                cb.setOnCheckedChangeListener((b, checked) -> {
                    if (checked) chosen.add(pkg);
                    else chosen.remove(pkg);
                });
            }
            box.addView(cb);
        }

        Button save = new Button(this);
        save.setText("Готово");
        save.setOnClickListener(v -> {
            prefs.edit().putStringSet(Prefs.EXCLUDED, new HashSet<>(chosen)).apply();
            dlg.dismiss();
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(20);
        box.addView(save, sp);

        dlg.setOnDismissListener(d -> hideSystemUi());
        showDialogWindow(dlg, scroll);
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

    /** Removes file extensions like .mp3 / .flac from the end of a name. */
    private static String clean(String s) {
        if (s == null) return "";
        String cur = s.trim();
        String prev;
        do {
            prev = cur;
            cur = AUDIO_EXT.matcher(cur).replaceFirst("").trim();
        } while (!cur.equals(prev));
        return cur;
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
        if (title == null && md != null) {
            title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        }
        String artist = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null && md != null) {
            artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        }

        trackView.setText(clean(title));
        artistView.setText(clean(artist));

        float alpha = playing ? 1f : 0.5f; // paused tracks are dimmer
        trackView.setAlpha(alpha);
        artistView.setAlpha(alpha);
    }
}
