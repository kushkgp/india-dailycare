package com.example.dailycare;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import com.example.dailycare.core.Plan;

import java.time.ZoneId;

/** Schedules one alarm per reminder. Each alarm schedules the next one when it fires. */
public final class Reminders {
    private Reminders() {}

    static final String ACTION_FIRE = "com.example.dailycare.FIRE";
    static final String ACTION_TAKEN = "com.example.dailycare.TAKEN";
    static final String CHANNEL = "reminders";
    static final int RECHECK_CODE = 90;
    private static final int MED_BASE = 1000;
    private static final int SLOTS_PER_MEDICINE = 10;

    enum Daily {
        TIP(1, "Today's health message", "", 9 * 60),
        BP_MORNING(2, "Check blood pressure", "Before breakfast, sit 5 minutes, then take two readings.", 7 * 60 + 30),
        BP_EVENING(3, "Check blood pressure", "Take two readings before bed.", 21 * 60),
        SUGAR(4, "Check sugar", "Check on the days your doctor advised.", 7 * 60),
        EXERCISE(5, "Time to move", "A walk counts. Keep glucose with you.", 18 * 60),
        STRESS(6, "Stress check-in", "How was today? Take a minute to breathe.", 20 * 60),
        CHECKUP(7, "Health check-up", "", 10 * 60),
        WEEKLY(8, "Your weekly summary", "See how this week went in Progress.", 19 * 60);

        final int code;
        final String title;
        final String text;
        final int defaultMinute;

        Daily(int code, String title, String text, int defaultMinute) {
            this.code = code;
            this.title = title;
            this.text = text;
            this.defaultMinute = defaultMinute;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c, Daily d) {
        return prefs(c).getBoolean("on_" + d.name(), true);
    }

    static int minute(Context c, Daily d) {
        return prefs(c).getInt("time_" + d.name(), d.defaultMinute);
    }

    static void set(Context c, Daily d, boolean on, int minute) {
        prefs(c).edit().putBoolean("on_" + d.name(), on).putInt("time_" + d.name(), minute)
                .remove("due_" + d.code).apply();
        scheduleDaily(c, d);
        Drive.changed(c);
    }

    static void createChannel(Context c) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Reminders",
                NotificationManager.IMPORTANCE_HIGH);
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static void scheduleAll(Context c) {
        createChannel(c);
        for (Daily d : Daily.values()) scheduleDaily(c, d);
        for (Db.Medicine m : Db.get(c).medicines()) scheduleMedicine(c, m);
    }

    static void scheduleDaily(Context c, Daily d) {
        Intent i = intent(c, "daily", d.code);
        i.putExtra("daily", d.name());
        if (!enabled(c, d)) {
            cancel(c, d.code, i);
            return;
        }
        schedule(c, d.code, i, minute(c, d));
    }

    static void scheduleMedicine(Context c, Db.Medicine m) {
        for (int slot = 0; slot < m.times.size() && slot < SLOTS_PER_MEDICINE; slot++) {
            int code = medCode(m.id, slot);
            Intent i = intent(c, "med", code);
            i.putExtra("med", m.id);
            i.putExtra("minute", (int) m.times.get(slot));
            schedule(c, code, i, m.times.get(slot));
        }
    }

    static void cancelMedicine(Context c, long medId) {
        for (int slot = 0; slot < SLOTS_PER_MEDICINE; slot++) {
            int code = medCode(medId, slot);
            cancel(c, code, intent(c, "med", code));
        }
    }

    static void recheckSugarInFifteenMinutes(Context c) {
        createChannel(c);
        Intent i = intent(c, "recheck", RECHECK_CODE);
        setAlarm(c, System.currentTimeMillis() + 15 * 60 * 1000L, pending(c, RECHECK_CODE, i));
    }

    static boolean canBeExact(Context c) {
        return Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static int medCode(long medId, int slot) {
        return (int) (MED_BASE + medId * SLOTS_PER_MEDICINE + slot);
    }

    private static Intent intent(Context c, String type, int code) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_FIRE);
        i.putExtra("type", type);
        i.putExtra("code", code);
        return i;
    }

    private static PendingIntent pending(Context c, int code, Intent i) {
        return PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(Context c, int code, Intent i, int minuteOfDay) {
        long at = Plan.fireAt(prefs(c).getLong("due_" + code, 0), System.currentTimeMillis(),
                minuteOfDay, ZoneId.systemDefault());
        prefs(c).edit().putLong("due_" + code, at).apply();
        i.putExtra("at", at);
        setAlarm(c, at, pending(c, code, i));
    }

    private static void setAlarm(Context c, long at, PendingIntent p) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (canBeExact(c)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        }
    }

    private static void cancel(Context c, int code, Intent i) {
        c.getSystemService(AlarmManager.class).cancel(pending(c, code, i));
        prefs(c).edit().remove("due_" + code).apply();
    }
}
