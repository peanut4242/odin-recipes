package com.lucidnights.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.RingtoneManager;

public class AlarmReceiver extends BroadcastReceiver {
    private static final String[] PROMPTS = {
        "Look at your hands. Count your fingers. Are you sure you're awake?",
        "Try to push a finger through your palm. Does it feel right?",
        "Read something, look away, read it again. Did it change?",
        "Pinch your nose and try to breathe in. Really question it.",
        "Where are you? How did you get here? Is this a dream?"
    };

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (a == null) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        switch (a) {
            case "REMINDER":
                showReminder(c, nm);
                Sched.scheduleNext(c, true);
                break;
            case "RC_DONE": {
                String k = "rc_" + Sched.nightKey();
                Sched.prefs(c).edit().putInt(k, Sched.prefs(c).getInt(k, 0) + 1).apply();
                nm.cancel(1);
                break;
            }
            case "WBTB":
                Sched.prefs(c).edit().remove("wbtbAt").apply();
                showWbtb(c, nm);
                break;
            case "WBTB_STOP":
                nm.cancel(2);
                break;
            case "WBTB_SNOOZE":
                nm.cancel(2);
                Sched.scheduleWbtb(c, System.currentTimeMillis() + 5 * 60000L);
                break;
        }
    }

    private static void channels(Context c, NotificationManager nm) {
        nm.deleteNotificationChannel("ld");
        NotificationChannel rc = new NotificationChannel("rc", "Reality-check reminders", NotificationManager.IMPORTANCE_HIGH);
        nm.createNotificationChannel(rc);
        NotificationChannel al = new NotificationChannel("wbtb_alarm", "WBTB wake-up alarm", NotificationManager.IMPORTANCE_HIGH);
        al.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        al.enableVibration(true);
        al.setBypassDnd(true);
        nm.createNotificationChannel(al);
    }

    private static PendingIntent open(Context c, String tab, int code) {
        Intent i = new Intent(c, MainActivity.class).putExtra("tab", tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent bc(Context c, String action, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(c, AlarmReceiver.class).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Notification.Action action(Context c, String title, PendingIntent pi) {
        return new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_stat), title, pi).build();
    }

    private void showReminder(Context c, NotificationManager nm) {
        channels(c, nm);
        String text = PROMPTS[(int) (Math.random() * PROMPTS.length)];
        String signs = Sched.prefs(c).getString("signs", "");
        if (!signs.isEmpty() && Math.random() < 0.5) {
            String[] parts = signs.split(",");
            text = "Seen anything like \"" + parts[(int) (Math.random() * parts.length)].trim() + "\" today? Reality check now.";
        }
        Notification n = new Notification.Builder(c, "rc")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Reality check")
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(open(c, "train", 10))
            .addAction(action(c, "Did it", bc(c, "RC_DONE", 11)))
            .addAction(action(c, "Am I dreaming?", open(c, "train", 12)))
            .setAutoCancel(true).setTimeoutAfter(3 * 3600000L).build();
        nm.notify(1, n);
    }

    private void showWbtb(Context c, NotificationManager nm) {
        channels(c, nm);
        String text = "Stay up 10-20 minutes. Write any dream you remember, then do MILD as you drift back to sleep.";
        Notification n = new Notification.Builder(c, "wbtb_alarm")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Wake up: time for lucid practice")
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open(c, "capture", 20))
            .addAction(action(c, "Stop", bc(c, "WBTB_STOP", 21)))
            .addAction(action(c, "Snooze 5 min", bc(c, "WBTB_SNOOZE", 22)))
            .setAutoCancel(true).setTimeoutAfter(10 * 60000L).build();
        n.flags |= Notification.FLAG_INSISTENT;
        nm.notify(2, n);
    }
}
