package com.lucidnights.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        try {
            Sched.restoreAfterBoot(c);
        } catch (Exception ignored) { }
    }
}
