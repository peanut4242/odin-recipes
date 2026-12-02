package com.lucidnights.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.Calendar;

final class Sched {
    private Sched() {}

    private static PendingIntent pi(Context c, String action, int code) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Schedules the next random reality-check reminder inside the daily window. */
    static void scheduleNext(Context c, boolean afterFire) {
        SharedPreferences p = c.getSharedPreferences("ld", Context.MODE_PRIVATE);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = pi(c, "REMINDER", 1);
        if (!p.getBoolean("on", false)) { am.cancel(pi); return; }
        int per = Math.max(1, p.getInt("per", 8)), s = p.getInt("start", 9), e = p.getInt("end", 21);
        if (e <= s) e = s + 1;
        long interval = (e - s) * 3600000L / per;
        long now = System.currentTimeMillis();
        long t = now + interval / 2 + (long) (Math.random() * interval);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        int h = cal.get(Calendar.HOUR_OF_DAY);
        if (h < s || h >= e) {
            cal.setTimeInMillis(now);
            if (cal.get(Calendar.HOUR_OF_DAY) >= s) cal.add(Calendar.DAY_OF_YEAR, 1);
            cal.set(Calendar.HOUR_OF_DAY, s);
            cal.set(Calendar.MINUTE, (int) (Math.random() * 40));
            cal.set(Calendar.SECOND, 0);
            t = cal.getTimeInMillis();
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
    }

    static void scheduleWbtb(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent show = PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), pi(c, "WBTB", 2));
    }

    static void cancelWbtb(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, "WBTB", 2));
    }
}
