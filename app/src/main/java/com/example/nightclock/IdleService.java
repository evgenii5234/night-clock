package com.example.nightclock;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/**
 * Watches user activity (clicks, scrolls, window changes). When nothing happened for the
 * chosen time, opens the clock, unless an excluded app (navigation etc.) is in front.
 */
public class IdleService extends AccessibilityService {

    private static final long CHECK_MS = 15000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private long lastActivity;
    private String foreground = "";

    private final Runnable checker = new Runnable() {
        @Override
        public void run() {
            check();
            handler.postDelayed(this, CHECK_MS);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE);
        lastActivity = SystemClock.elapsedRealtime();
        handler.removeCallbacks(checker);
        handler.postDelayed(checker, CHECK_MS);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        lastActivity = SystemClock.elapsedRealtime();

        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getPackageName() != null) {
            String p = event.getPackageName().toString();
            if (!p.equals("com.android.systemui")) {
                foreground = p;
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(checker);
        super.onDestroy();
    }

    private void check() {
        if (prefs == null || !prefs.getBoolean(Prefs.IDLE_ENABLED, false)) return;

        long idleMs = prefs.getInt(Prefs.IDLE_MINUTES, 5) * 60000L;
        long now = SystemClock.elapsedRealtime();
        if (now - lastActivity < idleMs) return;

        // Next attempt only after another full idle period
        lastActivity = now;

        if (foreground.isEmpty()) return; // unknown app in front: do nothing, to be safe
        if (foreground.equals(getPackageName())) return; // clock is already shown
        if (Prefs.isExcluded(prefs, foreground)) return;

        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }
}
