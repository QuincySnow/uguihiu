package com.uguihiu.lock;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.telecom.TelecomManager;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Resolves the whitelist slots to concrete launchable components and package names. */
public final class AllowedApps {
    public static final String WECHAT_PACKAGE = "com.tencent.mm";

    private static Set<String> cachedPackages;
    private static String cachedKey;

    private AllowedApps() {}

    /** Drops the resolved whitelist; call when the whitelist or install state may have changed. */
    public static synchronized void invalidateCache() {
        cachedPackages = null;
        cachedKey = null;
    }

    public static final class Target {
        public final Intent intent;
        public final String packageName;

        Target(Intent intent, String packageName) {
            this.intent = intent;
            this.packageName = packageName;
        }
    }

    public static Target resolve(Context c, AppType type) {
        PackageManager pm = c.getPackageManager();
        switch (type) {
            case WECHAT: {
                Intent launch = pm.getLaunchIntentForPackage(WECHAT_PACKAGE);
                return launch == null ? null : new Target(launch, WECHAT_PACKAGE);
            }
            case PHONE:
                return resolvePhone(c, pm);
            case CONTACTS:
                return resolveContacts(pm);
            case CAMERA: {
                Target camera = resolveExplicit(pm, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                return camera != null ? camera : resolveExplicit(pm, new Intent(MediaStore.ACTION_IMAGE_CAPTURE));
            }
            default:
                return null;
        }
    }

    private static Target resolvePhone(Context c, PackageManager pm) {
        TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
        String dialer = tm == null ? null : tm.getDefaultDialerPackage();
        if (dialer != null) {
            ResolveInfo ri = pm.resolveActivity(new Intent(Intent.ACTION_DIAL).setPackage(dialer), PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && dialer.equals(ri.activityInfo.packageName)) {
                Intent launch = new Intent(Intent.ACTION_DIAL)
                        .setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
                return new Target(launch, dialer);
            }
        }
        return resolveExplicit(pm, new Intent(Intent.ACTION_DIAL));
    }

    /**
     * Some OEMs (e.g. vivo) merge Phone and Contacts into com.android.contacts, and a bare
     * ACTION_VIEW content URI resolves to IntentResolver/browsers. Request the contacts MIME type
     * and prefer a candidate from a contacts package.
     */
    private static Target resolveContacts(PackageManager pm) {
        Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(ContactsContract.Contacts.CONTENT_URI, ContactsContract.Contacts.CONTENT_TYPE);
        List<ResolveInfo> candidates = pm.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY);
        if (candidates == null) return null;
        Target fallback = null;
        for (ResolveInfo ri : candidates) {
            if (ri == null || ri.activityInfo == null || ri.activityInfo.packageName == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (isResolverPackage(pkg)) continue;
            Target target = new Target(new Intent(view).setComponent(new ComponentName(pkg, ri.activityInfo.name)), pkg);
            if (pkg.contains("contacts")) return target;
            if (fallback == null) fallback = target;
        }
        return fallback;
    }

    /** Picks an exported activity for the intent, skipping the framework resolver/chooser. */
    private static Target resolveExplicit(PackageManager pm, Intent base) {
        List<ResolveInfo> candidates = pm.queryIntentActivities(base, PackageManager.MATCH_DEFAULT_ONLY);
        if (candidates == null) return null;
        for (ResolveInfo ri : candidates) {
            if (ri == null || ri.activityInfo == null || ri.activityInfo.packageName == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (isResolverPackage(pkg)) continue;
            Intent launch = new Intent(base).setComponent(new ComponentName(pkg, ri.activityInfo.name));
            return new Target(launch, pkg);
        }
        return null;
    }

    private static boolean isResolverPackage(String pkg) {
        return "android".equals(pkg)
                || pkg.startsWith("com.android.internal")
                || "com.android.intentresolver".equals(pkg)
                || "com.google.android.intentresolver".equals(pkg);
    }

    /** Our package (for the lock task home) plus every resolved, enabled whitelist package. Cached. */
    public static synchronized Set<String> allowedPackages(Context c) {
        StringBuilder key = new StringBuilder();
        for (AppType type : AppType.values()) key.append(Prefs.isAllowed(c, type) ? '1' : '0');
        String signature = key.toString();
        if (cachedPackages != null && signature.equals(cachedKey)) return cachedPackages;

        Set<String> out = new HashSet<>();
        out.add(c.getPackageName());
        for (AppType type : AppType.values()) {
            if (!Prefs.isAllowed(c, type)) continue;
            Target target = resolve(c, type);
            if (target != null) out.add(target.packageName);
        }
        // Non-launchable system UI that must stay reachable while its whitelisted app is in use:
        // runtime permission dialogs, and telephony/in-call UI when phone is allowed.
        out.add("com.android.permissioncontroller");
        out.add("com.google.android.permissioncontroller");
        if (Prefs.isAllowed(c, AppType.PHONE)) {
            out.add("com.android.phone");
            out.add("com.android.server.telecom");
            out.add("com.android.incallui");
            out.add("com.android.emergency");
        }
        cachedPackages = Collections.unmodifiableSet(out);
        cachedKey = signature;
        return cachedPackages;
    }

    public static boolean launch(Context c, AppType type) {
        Target target = resolve(c, type);
        if (target == null) return false;
        Intent intent = new Intent(target.intent);
        if (!(c instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
