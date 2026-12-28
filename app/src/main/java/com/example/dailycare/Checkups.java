package com.example.dailycare;

import android.content.Context;

import com.example.dailycare.core.Progress;

import java.util.ArrayList;
import java.util.List;

/** When each check-up was last done, and how often it is wanted. */
final class Checkups {
    private Checkups() {}

    /** Epoch day of the last check, or -1 if none is recorded. */
    static long last(Context c, Progress.Check check) {
        return Reminders.prefs(c).getLong("check_last_" + check.name(), -1);
    }

    static int months(Context c, Progress.Check check) {
        return Reminders.prefs(c).getInt("check_months_" + check.name(), check.months);
    }

    static void setLast(Context c, Progress.Check check, long day) {
        Reminders.prefs(c).edit().putLong("check_last_" + check.name(), day).apply();
        Drive.changed(c);
    }

    static void setMonths(Context c, Progress.Check check, int months) {
        Reminders.prefs(c).edit().putInt("check_months_" + check.name(), months).apply();
        Drive.changed(c);
    }

    /** Names of check-ups worth a reminder today. */
    static List<String> toRemind(Context c, long today) {
        List<String> names = new ArrayList<>();
        for (Progress.Check check : Progress.Check.values()) {
            long last = last(c, check);
            if (last >= 0 && Progress.shouldRemind(Progress.dueDay(last, months(c, check)) - today)) {
                names.add(check.label);
            }
        }
        return names;
    }
}
