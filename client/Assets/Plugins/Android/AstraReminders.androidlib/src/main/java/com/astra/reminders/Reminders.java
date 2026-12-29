package com.astra.reminders;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Shows a text at a certain time, even if the game has been closed. The game plans it when the player leaves, and takes everything back when they return. */
public final class Reminders extends BroadcastReceiver {
    private static final String CHANNEL = "town";
    private static final int MOST = 8;

    /** Whether the phone would show anything at all. */
    public static boolean allowed(Context context) {
        return context.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    /**
     * {@code number} is 0 to 7; the same one again replaces the earlier text. The phone saves power by being late, up to an hour. If it is
     * {@code until} by then, {@code later} is shown instead, unless that is empty.
     */
    public static void plan(Context context, int number, long at, String channel, String title, String text, long until, String later) {
        Intent intent = intent(context).putExtra("number", number).putExtra("channel", channel).putExtra("title", title).putExtra("text", text)
                .putExtra("until", until).putExtra("later", later);
        context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, number, intent));
    }

    /** Takes back what is planned, and what is shown. */
    public static void clear(Context context) {
        for (int number = 0; number < MOST; number++) {
            context.getSystemService(AlarmManager.class).cancel(pending(context, number, intent(context)));
        }
        context.getSystemService(NotificationManager.class).cancelAll();
    }

    private static Intent intent(Context context) {
        return new Intent(context, Reminders.class);
    }

    private static PendingIntent pending(Context context, int number, Intent intent) {
        return PendingIntent.getBroadcast(context, number, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        Notification.Builder shown;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, String.valueOf(intent.getStringExtra("channel")), NotificationManager.IMPORTANCE_DEFAULT));
            shown = new Notification.Builder(context, CHANNEL);
        } else {
            shown = new Notification.Builder(context);
        }
        int number = intent.getIntExtra("number", 0);
        Intent game = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if (game != null) {
            shown.setContentIntent(PendingIntent.getActivity(context, number, game, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        String later = intent.getStringExtra("later");
        boolean late = later != null && !later.isEmpty() && System.currentTimeMillis() >= intent.getLongExtra("until", Long.MAX_VALUE);
        String text = late ? later : intent.getStringExtra("text");
        manager.notify(number, shown.setSmallIcon(R.drawable.astra_reminder).setContentTitle(intent.getStringExtra("title")).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build());
    }
}
