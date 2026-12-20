package com.uguihiu.lock;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Standard-mode blocker. While a lock window is active it covers every non-whitelisted foreground
 * window with a full-screen accessibility overlay. It is best-effort: hard mode does not use it.
 */
public class BlockAccessibilityService extends AccessibilityService {
    private static final String TAG = "ShouShiSuo";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private KeyguardManager keyguardManager;
    private PowerManager powerManager;
    private LockUi overlayUi;
    private boolean overlayShown = false;
    private String lastForegroundPackage;
    private boolean tickerScheduled = false;
    private BroadcastReceiver refreshReceiver;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            tickerScheduled = false;
            updateOverlay();
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        keyguardManager = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        refreshReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updateOverlay();
            }
        };
        IntentFilter filter = new IntentFilter(LockController.ACTION_REFRESH);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(refreshReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(refreshReceiver, filter);
        }
        // Enabling accessibility usually happens from Settings, which then becomes covered right away.
        updateOverlay();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String name = pkg.toString();
        if (getPackageName().equals(name)) return; // our lock screen / overlay never changes the foreground target
        lastForegroundPackage = name;
        updateOverlay();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (overlayShown) {
            hideOverlay();
            updateOverlay();
        }
    }

    @Override
    public void onInterrupt() {
        hideOverlay();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        hideOverlay();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        tickerScheduled = false;
        if (refreshReceiver != null) {
            try {
                unregisterReceiver(refreshReceiver);
            } catch (Exception ignored) {
                // already unregistered
            }
            refreshReceiver = null;
        }
        hideOverlay();
        super.onDestroy();
    }

    private void updateOverlay() {
        boolean locked = LockController.isLockedNow(this);
        boolean hard = LockController.isDeviceOwner(this);
        if (hard || !locked) {
            hideOverlay();
            return;
        }
        scheduleTick();

        boolean interactive = powerManager == null || powerManager.isInteractive();
        boolean keyguard = keyguardManager != null && keyguardManager.isKeyguardLocked();
        if (!interactive || keyguard) {
            hideOverlay();
            return;
        }
        boolean allowed = lastForegroundPackage != null
                && AllowedApps.allowedPackages(this).contains(lastForegroundPackage);
        if (allowed) hideOverlay();
        else showOverlay();
    }

    private void scheduleTick() {
        if (tickerScheduled) return;
        tickerScheduled = true;
        handler.postDelayed(tick, 500L);
    }

    private void showOverlay() {
        if (overlayShown) {
            if (overlayUi != null) overlayUi.update(LockController.lockEndMillis(this));
            return;
        }
        if (windowManager == null) return;
        try {
            overlayUi = LockUi.build(this, true);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.START;
            if (Build.VERSION.SDK_INT >= 30) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            } else if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            lp.setTitle("ShouShiSuoLockOverlay");
            windowManager.addView(overlayUi.root, lp);
            overlayShown = true;
            overlayUi.update(LockController.lockEndMillis(this));
        } catch (Exception e) {
            Log.w(TAG, "add overlay failed", e);
            overlayShown = false;
            overlayUi = null;
        }
    }

    private void hideOverlay() {
        if (overlayShown && overlayUi != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(overlayUi.root);
            } catch (Exception e) {
                Log.w(TAG, "remove overlay failed", e);
            }
        }
        overlayShown = false;
        overlayUi = null;
    }
}
