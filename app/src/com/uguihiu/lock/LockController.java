package com.uguihiu.lock;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.UserManager;
import android.util.Log;
import android.view.accessibility.AccessibilityManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Single place that decides whether the device is inside a lock window and applies the hard
 * (Device Owner) or standard (accessibility overlay) enforcement.
 */
public final class LockController {
    private static final String TAG = "ShouShiSuo";
    public static final String ACTION_SHOW_LOCK = "com.uguihiu.lock.action.SHOW_LOCK";
    public static final String ACTION_REFRESH = "com.uguihiu.lock.action.REFRESH";

    private static boolean hardLockApplied = false;
    private static boolean hardScreenLaunched = false;
    private static boolean lastSyncLocked = false;

    private LockController() {}

    public static ComponentName adminComponent(Context c) {
        return new ComponentName(c.getPackageName(), LockAdminReceiver.class.getName());
    }

    public static boolean isDeviceOwner(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isDeviceOwnerApp(c.getPackageName());
    }

    public static boolean isLockedNow(Context c) {
        if (!Prefs.isEnabled(c)) return false;
        long now = System.currentTimeMillis();
        return Schedule.inWindow(Schedule.minuteOfDay(now), Prefs.getStartMinute(c), Prefs.getEndMinute(c));
    }

    public static long lockEndMillis(Context c) {
        return Schedule.endEpochMillis(System.currentTimeMillis(), Prefs.getStartMinute(c), Prefs.getEndMinute(c));
    }

    public static boolean isHardLockApplied() {
        return hardLockApplied;
    }

    /** True only while the system confirms real lock task mode (not screen pinning). */
    public static boolean isInLockTask(Activity activity) {
        ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null && am.getLockTaskModeState() == ActivityManager.LOCK_TASK_MODE_LOCKED;
    }

    /** Called every second by the foreground service and at boot. Notifies the overlay only on transitions. */
    public static synchronized void sync(Context c) {
        boolean locked = isLockedNow(c);
        boolean changed = locked != lastSyncLocked;
        lastSyncLocked = locked;
        if (locked && isDeviceOwner(c)) {
            applyHardLock(c);
            if (!hardScreenLaunched) {
                hardScreenLaunched = true;
                startLockScreen(c);
            }
        } else if (!locked) {
            if (hardLockApplied || Prefs.isHardLockEngaged(c)) releaseHardLock(c, null);
            else if (changed) notifyAccessibility(c);
        } else if (changed) {
            AllowedApps.invalidateCache();
            notifyAccessibility(c);
        }
    }

    public static void notifyAccessibility(Context c) {
        c.sendBroadcast(new Intent(ACTION_REFRESH).setPackage(c.getPackageName()));
    }

    public static void startLockScreen(Context c) {
        Intent i = new Intent(c, MainActivity.class)
                .setAction(ACTION_SHOW_LOCK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            c.startActivity(i);
        } catch (Exception e) {
            hardScreenLaunched = false;
            Log.w(TAG, "startLockScreen failed", e);
        }
    }

    public static void markLockScreenShown() {
        hardScreenLaunched = true;
    }

    /** Called when the lock activity is destroyed while still inside the window, so the service relaunches it. */
    public static void markLockScreenGone() {
        hardScreenLaunched = false;
    }

    /**
     * Applies all Device Owner restrictions, the lock task allowlist, and pins our lock screen as HOME.
     * Idempotent per process; a fresh process re-applies.
     */
    public static synchronized void applyHardLock(Context c) {
        if (hardLockApplied || !isDeviceOwner(c)) return;
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null) return;
        ComponentName admin = adminComponent(c);

        // Remember the real launcher component before overriding HOME. When the system has no explicit
        // default launcher yet, resolveActivity returns a resolver/our app, so fall back to querying launchers.
        ComponentName previous = findPreviousLauncher(c);
        if (previous != null) Prefs.setPreviousHome(c, previous.flattenToString());

        for (String restriction : restrictions()) {
            try {
                dpm.addUserRestriction(admin, restriction);
            } catch (Exception e) {
                Log.w(TAG, "addUserRestriction failed: " + restriction, e);
            }
        }
        String[] packages = AllowedApps.allowedPackages(c).toArray(new String[0]);
        try {
            dpm.setLockTaskPackages(admin, packages);
            dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_HOME);
        } catch (Exception e) {
            Log.w(TAG, "lock task setup failed", e);
        }
        try {
            dpm.addPersistentPreferredActivity(admin, homeFilter(),
                    new ComponentName(c.getPackageName(), MainActivity.class.getName()));
        } catch (Exception e) {
            Log.w(TAG, "persistent HOME failed", e);
        }
        hardLockApplied = true;
        Prefs.setHardLockEngaged(c, true);
        notifyAccessibility(c);
    }

    /** Clears every restriction and the HOME override, leaves lock task, and returns to the real launcher. */
    public static synchronized void releaseHardLock(Context c, Activity activity) {
        boolean owner = isDeviceOwner(c);
        DevicePolicyManager dpm = owner ? (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE) : null;
        ComponentName admin = adminComponent(c);
        String previousHome = Prefs.getPreviousHome(c);
        if (owner && dpm != null) {
            for (String restriction : restrictions()) {
                try {
                    dpm.clearUserRestriction(admin, restriction);
                } catch (Exception e) {
                    Log.w(TAG, "clearUserRestriction failed: " + restriction, e);
                }
            }
            try {
                dpm.clearPackagePersistentPreferredActivities(admin, c.getPackageName());
                // Clearing a persistent HOME does not always restore the old launcher; pin it explicitly.
                ComponentName previous = previousHome == null ? null : ComponentName.unflattenFromString(previousHome);
                if (previous != null && !c.getPackageName().equals(previous.getPackageName())) {
                    dpm.addPersistentPreferredActivity(admin, homeFilter(), previous);
                }
            } catch (Exception e) {
                Log.w(TAG, "restore HOME failed", e);
            }
        }
        if (activity != null && isInLockTask(activity)) {
            try {
                activity.stopLockTask();
            } catch (Exception e) {
                Log.w(TAG, "stopLockTask failed", e);
            }
        }
        if (owner && dpm != null) {
            try {
                dpm.setLockTaskPackages(admin, new String[0]);
            } catch (Exception e) {
                Log.w(TAG, "clear lock task packages failed", e);
            }
        }
        hardLockApplied = false;
        hardScreenLaunched = false;
        Prefs.setHardLockEngaged(c, false);
        if (owner) {
            launchHome(c, previousHome, true);
        } else {
            launchHome(c, null, false);
        }
        notifyAccessibility(c);
    }

    private static IntentFilter homeFilter() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_HOME);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        return filter;
    }

    private static ComponentName findPreviousLauncher(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ComponentName resolved = otherLauncher(pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY), c.getPackageName());
        if (resolved != null) return resolved;
        List<ResolveInfo> candidates = pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (candidates != null) {
            for (ResolveInfo ri : candidates) {
                ComponentName candidate = otherLauncher(ri, c.getPackageName());
                if (candidate != null) return candidate;
            }
        }
        return null;
    }

    private static ComponentName otherLauncher(ResolveInfo ri, String selfPackage) {
        if (ri == null || ri.activityInfo == null || ri.activityInfo.packageName == null) return null;
        String pkg = ri.activityInfo.packageName;
        if (selfPackage.equals(pkg) || "android".equals(pkg) || pkg.startsWith("com.android.internal")) return null;
        return new ComponentName(pkg, ri.activityInfo.name);
    }

    /** Called from the settings screen when the user stops the guard while it is not locked. */
    public static synchronized void onDisabled(Context c) {
        lastSyncLocked = false;
        if (hardLockApplied || Prefs.isHardLockEngaged(c)) releaseHardLock(c, null);
        else notifyAccessibility(c);
    }

    /** Automatic unlock at the end of the window (there is no early-unlock path). */
    public static synchronized void exitLock(Context c, Activity activity) {
        if (isDeviceOwner(c)) {
            releaseHardLock(c, activity);
        } else {
            if (activity != null && isInLockTask(activity)) {
                try {
                    activity.stopLockTask();
                } catch (Exception e) {
                    Log.w(TAG, "stopLockTask failed", e);
                }
            }
            notifyAccessibility(c);
            launchHome(c, null, false);
        }
    }

    private static void launchHome(Context c, String previousHome, boolean owner) {
        Intent home = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        String pkg = null;
        if (previousHome != null) {
            ComponentName component = ComponentName.unflattenFromString(previousHome);
            pkg = component != null ? component.getPackageName() : previousHome;
        }
        if (owner && pkg != null) home.setPackage(pkg);
        try {
            c.startActivity(home);
        } catch (Exception e) {
            Log.w(TAG, "launchHome explicit failed, retrying generic", e);
            home.setPackage(null);
            try {
                c.startActivity(home);
            } catch (Exception e2) {
                Log.w(TAG, "launchHome failed", e2);
            }
        }
    }

    private static String[] restrictions() {
        List<String> list = new ArrayList<>();
        list.add(UserManager.DISALLOW_SAFE_BOOT);
        list.add(UserManager.DISALLOW_FACTORY_RESET);
        list.add(UserManager.DISALLOW_ADD_USER);
        list.add(UserManager.DISALLOW_CONFIG_DATE_TIME);
        list.add(UserManager.DISALLOW_APPS_CONTROL);
        //noinspection deprecation
        list.add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
        if (Build.VERSION.SDK_INT >= 29) list.add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY);
        list.add(UserManager.DISALLOW_DEBUGGING_FEATURES);
        return list.toArray(new String[0]);
    }

    public static boolean isAccessibilityEnabled(Context c) {
        AccessibilityManager am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null) return false;
        List<AccessibilityServiceInfo> enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        if (enabled == null) return false;
        for (AccessibilityServiceInfo info : enabled) {
            ResolveInfo ri = info.getResolveInfo();
            if (ri != null && ri.serviceInfo != null
                    && c.getPackageName().equals(ri.serviceInfo.packageName)
                    && BlockAccessibilityService.class.getName().equals(ri.serviceInfo.name)) {
                return true;
            }
        }
        return false;
    }
}
