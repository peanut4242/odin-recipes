package com.lucidnights.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    private static final String[] PROMPTS = {
        "Reality check! Look at your hands. Are you dreaming?",
        "Pause. Where are you? How did you get here? Is this a dream?",
        "Pinch your nose and try to breathe in. Really question it.",
        "Look away and back at some text. Did it change?",
        "Stop and notice: is anything odd right now?"
    };

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if ("WBTB".equals(a)) {
            show(c, 2, "Time to wake up (WBTB) 🌙",
                "Stay up 10-20 min: write any dream, then do MILD as you go back to sleep.");
        } else if ("REMINDER".equals(a)) {
            show(c, 1, "Lucid Nights", PROMPTS[(int) (Math.random() * PROMPTS.length)]);
            Sched.scheduleNext(c, true);
        }
    }

    private void show(Context c, int id, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("ld", "Lucid Nights", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, "ld")
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build();
        nm.notify(id, n);
    }
}
