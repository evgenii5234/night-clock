package com.example.nightclock;

import android.content.SharedPreferences;

import java.util.Locale;
import java.util.Set;

final class Prefs {
    static final String NAME = "night_clock";

    static final String IDLE_ENABLED = "idle_enabled";
    static final String IDLE_MINUTES = "idle_minutes";
    static final String EXCLUDED = "excluded_pkgs";

    private Prefs() {
    }

    /** Navigation / camera apps: the clock is never opened over them. */
    static boolean isNavLike(String pkg) {
        if (pkg == null) return false;
        String s = pkg.toLowerCase(Locale.ROOT);
        return s.contains("navi") || s.contains("map") || s.contains("waze")
                || s.contains("osmand") || s.contains("sygic") || s.contains("dublgis")
                || s.contains("camera") || s.contains("reverse") || s.contains("rear");
    }

    static boolean isExcluded(SharedPreferences p, String pkg) {
        if (isNavLike(pkg)) return true;
        Set<String> set = p.getStringSet(EXCLUDED, null);
        return set != null && set.contains(pkg);
    }
}
