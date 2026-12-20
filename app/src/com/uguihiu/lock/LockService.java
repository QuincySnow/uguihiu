package com.uguihiu.lock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Foreground scheduler: checks the window every second, enforces it, and keeps the status notification. */
public class LockService extends Service {
    private static final String CHANNEL_ID = "guard";
    private static final int NOTIFICATION_ID = 1001;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean ticking = false;
    private String lastTitle;
    private String lastText;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!Prefs.isEnabled(LockService.this)) {
                stopSelf();
                return;
            }
            LockController.sync(LockService.this);
            updateNotification();
            handler.postDelayed(this, 1000L);
        }
    };

    public static void start(Context c) {
        Intent i = new Intent(c, LockService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, LockService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.isEnabled(this)) {
            LockController.sync(this); // clears stale hard-lock restrictions if the app was force-started
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        if (!ticking) {
            ticking = true;
            handler.removeCallbacks(tick);
            handler.post(tick);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        ticking = false;
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.notif_channel_desc));
        channel.setShowBadge(false);
        channel.enableLights(false);
        channel.enableVibration(false);
        channel.setSound(null, null);
        nm.createNotificationChannel(channel);
    }

    private String title(boolean locked) {
        return getString(locked ? R.string.notif_title_locked : R.string.notif_title_idle);
    }

    private String text(boolean locked) {
        if (locked) {
            return getString(R.string.notif_text_locked, Schedule.formatMinutes(Prefs.getEndMinute(this)));
        }
        return getString(R.string.notif_text_idle,
                Schedule.formatMinutes(Prefs.getStartMinute(this)),
                Schedule.formatMinutes(Prefs.getEndMinute(this)));
    }

    private Notification buildNotification() {
        boolean locked = LockController.isLockedNow(this);
        lastTitle = title(locked);
        lastText = text(locked);
        return builder(lastTitle, lastText);
    }

    private void updateNotification() {
        boolean locked = LockController.isLockedNow(this);
        String title = title(locked);
        String text = text(locked);
        if (title.equals(lastTitle) && text.equals(lastText)) return;
        lastTitle = title;
        lastText = text;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIFICATION_ID, builder(title, text));
    }

    private Notification builder(String title, String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_lock)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }
}
