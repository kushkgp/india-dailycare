package com.example.dailycare;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarms are lost on restart, so set them again. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_TIME_CHANGED.equals(action) || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            // Stored due times belong to the old clock.
            android.content.SharedPreferences p = Reminders.prefs(c);
            android.content.SharedPreferences.Editor e = p.edit();
            for (String key : p.getAll().keySet()) if (key.startsWith("due_")) e.remove(key);
            e.apply();
        }
        Reminders.scheduleAll(c);
    }
}
