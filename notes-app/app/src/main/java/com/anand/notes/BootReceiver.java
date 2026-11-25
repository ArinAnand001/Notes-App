package com.anand.notes;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Puts reminders back after a restart, an app update or a change to exact-alarm permission. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(a)) {
            Reminders.rescheduleAll(context);
            MediaSync.schedule(context);
        }
    }
}
