package com.buddyapps.suwatch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Builds and posts the request notification, with Allow / Deny actions. */
public final class Notify {

    public static final String CHANNEL = "requests";
    public static final String CHANNEL_QUIET = "results";

    private Notify() {
    }

    static String label(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return null;
        }
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return null;
        }
    }

    static void createChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "Root requests", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("An app asked for root and Magisk said no");
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_QUIET) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_QUIET, "Grant results", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Whether a grant was applied");
            nm.createNotificationChannel(ch);
        }
    }

    /** A root request with Allow / Deny. */
    public static void post(Context c, int uid, String pkg, String nonce) {
        createChannels(c);
        String shown = label(c, pkg);
        if (shown == null || shown.isEmpty()) {
            shown = (pkg == null || pkg.isEmpty()) ? ("uid " + uid) : pkg;
        }
        String title = "Root request: " + shown;
        String text = "UID " + uid + (pkg == null || pkg.isEmpty() ? "" : " · " + pkg)
                + " — Allow to give it root for good";

        Intent open = new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, uid, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent allow = new Intent(c, DecisionReceiver.class)
                .setAction(DecisionReceiver.ACTION_ALLOW)
                .putExtra("uid", uid)
                .putExtra("nonce", nonce);
        PendingIntent pa = PendingIntent.getBroadcast(c, uid, allow,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent deny = new Intent(c, DecisionReceiver.class)
                .setAction(DecisionReceiver.ACTION_DENY)
                .putExtra("uid", uid)
                .putExtra("nonce", nonce);
        PendingIntent pd = PendingIntent.getBroadcast(c, 100000 + uid, deny,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(c, android.R.drawable.ic_input_add), "Allow", pa).build())
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(c, android.R.drawable.ic_menu_close_clear_cancel), "Deny", pd).build())
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .build();

        c.getSystemService(NotificationManager.class).notify(uid, n);

        Prefs.remember(c, title + " · UID " + uid + " · " + time());
        Prefs.setLast(c, "Asked: " + shown + " (UID " + uid + ") at " + time());
    }

    /** Replaces the request notification while a decision is applied. */
    public static void progress(Context c, int uid, String text) {
        createChannels(c);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("SU Watch")
                .setContentText(text)
                .setOngoing(true)
                .setProgress(0, 0, true)
                .build();
        c.getSystemService(NotificationManager.class).notify(uid, n);
    }

    /** Result of an Allow tap. */
    public static void result(Context c, int uid, String title, String text) {
        createChannels(c);
        Intent open = new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, uid, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL_QUIET)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .build();
        c.getSystemService(NotificationManager.class).notify(uid, n);
        Prefs.setLast(c, title + " — " + text + " · " + time());
    }

    static String time() {
        return new SimpleDateFormat("MMM d, HH:mm:ss", Locale.US).format(new Date());
    }
}
