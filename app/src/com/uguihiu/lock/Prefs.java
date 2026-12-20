package com.uguihiu.lock;

import android.content.Context;
import android.content.SharedPreferences;

/** Small SharedPreferences wrapper: enabled flag, daily window, whitelist toggles, previous home package. */
public final class Prefs {
    private static final String FILE = "lock_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_START = "start_minute";
    private static final String KEY_END = "end_minute";
    private static final String KEY_PREV_HOME = "previous_home";
    private static final String KEY_HARD_ENGAGED = "hard_lock_engaged";

    private Prefs() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return p(c).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context c, boolean enabled) {
        p(c).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int getStartMinute(Context c) {
        return p(c).getInt(KEY_START, 22 * 60);
    }

    public static int getEndMinute(Context c) {
        return p(c).getInt(KEY_END, 7 * 60);
    }

    public static void setWindow(Context c, int startMinute, int endMinute) {
        p(c).edit().putInt(KEY_START, startMinute).putInt(KEY_END, endMinute).apply();
    }

    public static boolean isAllowed(Context c, AppType type) {
        return p(c).getBoolean("allow_" + type.key, true);
    }

    public static void setAllowed(Context c, AppType type, boolean allowed) {
        p(c).edit().putBoolean("allow_" + type.key, allowed).apply();
        AllowedApps.invalidateCache();
    }

    public static String getPreviousHome(Context c) {
        return p(c).getString(KEY_PREV_HOME, null);
    }

    public static void setPreviousHome(Context c, String packageName) {
        p(c).edit().putString(KEY_PREV_HOME, packageName).apply();
    }

    /** Persisted flag so hard-lock restrictions can be cleared even after a reboot or process death. */
    public static boolean isHardLockEngaged(Context c) {
        return p(c).getBoolean(KEY_HARD_ENGAGED, false);
    }

    public static void setHardLockEngaged(Context c, boolean engaged) {
        p(c).edit().putBoolean(KEY_HARD_ENGAGED, engaged).apply();
    }
}
