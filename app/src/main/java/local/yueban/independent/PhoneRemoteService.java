package local.yueban.independent;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/** Keep a paired handset connected while the user watches or plays in a different app. */
public final class PhoneRemoteService extends Service {
    private static final String CHANNEL = "phone_remote";
    // Activity and service lifecycle calls run on the main thread. Never keep
    // a Service or Activity in static state, only its ownership token.
    private static final Object STARTING = new Object();
    private static Object owner;
    private final Object lifetime = new Object();

    static void resumePairedSession(Context context) {
        if (owner != null || !PhoneRemoteHost.pairedSessionEnabled(context)) return;
        try {
            if (context.startForegroundService(new Intent(context, PhoneRemoteService.class)) == null) return;
        } catch (IllegalStateException | SecurityException unavailable) {
            // Retry on the next visible activity without retaining network demand.
            return;
        }
        // Keep the pairing screen's existing connection until onCreate takes over.
        owner = STARTING;
        PhoneRemoteHost.get(context).serviceActive(true);
    }

    static void stopSession(Context context) {
        // The host has already withdrawn its service demand on pause or revoke.
        owner = null;
        context.stopService(new Intent(context, PhoneRemoteService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        // This also covers START_STICKY recreation without an activity request.
        owner = lifetime;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        // An existing instance may receive a fresh request without another onCreate.
        if (owner == STARTING) owner = lifetime;
        if (owner != lifetime) return START_NOT_STICKY;
        try {
            showNotification();
        } catch (SecurityException | IllegalStateException unavailable) {
            return rejectStart(id);
        }
        if (!PhoneRemoteHost.pairedSessionEnabled(this)) return rejectStart(id);
        PhoneRemoteHost.get(this).serviceActive(true);
        return START_STICKY;
    }

    private void showNotification() {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "手机遥控连接", NotificationManager.IMPORTANCE_LOW));
        Intent open = new Intent(this, PhonePairActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent manage = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("悦伴手机遥控已开启")
                .setContentText("点按管理已配对的手机")
                .setOngoing(true)
                .setContentIntent(manage).build();
        startForeground(1, notification);
    }

    private int rejectStart(int id) {
        releaseIfOwner();
        stopSelf(id);
        return START_NOT_STICKY;
    }

    private void releaseIfOwner() {
        // A delayed onDestroy must not cancel a pending or running replacement.
        if (owner != lifetime) return;
        owner = null;
        PhoneRemoteHost.get(this).serviceActive(false);
    }

    @Override public void onDestroy() {
        releaseIfOwner();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
