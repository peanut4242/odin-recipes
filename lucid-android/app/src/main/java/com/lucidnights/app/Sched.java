package com.lucidnights.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.Calendar;

final class Sched {
    private Sched() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ld", Context.MODE_PRIVATE);
    }

    private static PendingIntent pi(Context c, String action, int code, int extraFlags) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(c, code, i, extraFlags | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Day key that rolls over at 05:00 so night-time actions belong to the evening before. */
    static String nightKey() {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(System.currentTimeMillis() - 5 * 3600000L);
        return String.format("%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
    }

    /** Schedules the next random reality-check reminder. Without force, keeps an already pending one. */
    static void scheduleNext(Context c, boolean force) {
        SharedPreferences p = prefs(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (!p.getBoolean("on", false)) {
            am.cancel(pi(c, "REMINDER", 1, PendingIntent.FLAG_UPDATE_CURRENT));
            p.edit().remove("nextAt").apply();
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && p.getLong("nextAt", 0) > now
                && pi(c, "REMINDER", 1, PendingIntent.FLAG_NO_CREATE) != null) return;
        int per = Math.max(1, p.getInt("per", 8)), s = p.getInt("start", 9), e = p.getInt("end", 21);
        if (e <= s) e = s + 1;
        long interval = (e - s) * 3600000L / per;
        long t = now + interval / 2 + (long) (Math.random() * interval);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        int h = cal.get(Calendar.HOUR_OF_DAY);
        boolean outside = h < s || (e < 24 && h >= e) || cal.get(Calendar.DAY_OF_YEAR) != daysKey(now);
        if (outside) {
            cal.setTimeInMillis(now);
            if (cal.get(Calendar.HOUR_OF_DAY) >= s) cal.add(Calendar.DAY_OF_YEAR, 1);
            cal.set(Calendar.HOUR_OF_DAY, s);
            cal.set(Calendar.MINUTE, (int) (Math.random() * 40));
            cal.set(Calendar.SECOND, 0);
            t = cal.getTimeInMillis();
        }
        p.edit().putLong("nextAt", t).apply();
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(c, "REMINDER", 1, PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static int daysKey(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c.get(Calendar.DAY_OF_YEAR);
    }

    /** Returns false if the alarm could not be scheduled. */
    static boolean scheduleWbtb(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent target = pi(c, "WBTB", 2, PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            PendingIntent show = PendingIntent.getActivity(c, 3,
                new Intent(c, MainActivity.class).putExtra("tab", "capture"), PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), target);
        } catch (SecurityException ex) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, target);
            } catch (Exception ex2) {
                return false;
            }
        }
        prefs(c).edit().putLong("wbtbAt", at).apply();
        return true;
    }

    static void cancelWbtb(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, "WBTB", 2, PendingIntent.FLAG_UPDATE_CURRENT));
        prefs(c).edit().remove("wbtbAt").apply();
    }

    static void restoreAfterBoot(Context c) {
        scheduleNext(c, true);
        long at = prefs(c).getLong("wbtbAt", 0);
        if (at > System.currentTimeMillis()) scheduleWbtb(c, at);
    }
}
