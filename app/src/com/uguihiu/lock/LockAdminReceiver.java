package com.uguihiu.lock;

import android.app.admin.DeviceAdminReceiver;

/** Device Owner receiver. The app only needs the ownership itself, no legacy admin policies. */
public class LockAdminReceiver extends DeviceAdminReceiver {
}
