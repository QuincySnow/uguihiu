package com.uguihiu.lock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Restarts the guard after reboot or app update when the schedule is enabled. */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "ShouShiSuo";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Prefs.isEnabled(context)) return;
        try {
            LockService.start(context);
        } catch (Exception e) {
            Log.w(TAG, "LockService start from boot failed", e);
        }
        if (LockController.isDeviceOwner(context)) {
            // Also clears any hard-lock restrictions left over from before a reboot when the window is over.
            LockController.sync(context);
        }
    }
}
