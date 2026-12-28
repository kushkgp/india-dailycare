package com.example.dailycare.core;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

/** Weekly status, tablet tally and check-up dates. */
public final class Progress {
    private Progress() {}

    public static final int MIN_READINGS = 3;

    public enum Status {
        NOT_ENOUGH("Not enough yet"), ON_TRACK("On track"), WATCH("Watch"), DOCTOR("Talk to your doctor");
        public final String label;
        Status(String label) { this.label = label; }
    }

    public enum Check {
        HBA1C("HbA1c (3-month sugar)", 6),
        KIDNEY("Kidney tests (blood and urine)", 12),
        CHOLESTEROL("Cholesterol test", 12),
        EYES("Eye exam", 12),
        FEET("Foot exam by a doctor", 12),
        DENTAL("Dental check", 6);

        public final String label;
        public final int months;

        Check(String label, int months) {
            this.label = label;
            this.months = months;
        }
    }

    /** What was recorded for one dose: 1 taken, 0 skipped, -1 nothing. */
    public interface DoseLookup {
        int get(long day, int minute);
    }

    /** Each reading is {top, bottom}. */
    public static int[] averageBp(List<int[]> readings) {
        if (readings.isEmpty()) return null;
        long sys = 0;
        long dia = 0;
        for (int[] r : readings) {
            sys += r[0];
            dia += r[1];
        }
        return new int[] {Math.round((float) sys / readings.size()), Math.round((float) dia / readings.size())};
    }

    public static int bpInTarget(List<int[]> readings, Rules.Targets t) {
        int count = 0;
        for (int[] r : readings) if (Rules.bp(r[0], r[1], t).level == Rules.Level.NORMAL) count++;
        return count;
    }

    public static Status bpStatus(List<int[]> readings, Rules.Targets t) {
        int low = 0;
        for (int[] r : readings) {
            Rules.Level level = Rules.bp(r[0], r[1], t).level;
            if (level == Rules.Level.URGENT) return Status.DOCTOR;
            if (level == Rules.Level.SEE_DOCTOR) low++;
        }
        if (low >= 2) return Status.DOCTOR;
        if (readings.size() < MIN_READINGS) return Status.NOT_ENOUGH;
        int[] average = averageBp(readings);
        if (average[0] >= 140 || average[1] >= 90) return Status.DOCTOR;
        if (average[0] >= t.sysBelow || average[1] >= t.diaBelow || low > 0) return Status.WATCH;
        return Status.ON_TRACK;
    }

    /** Each reading is {mg/dL, ordinal of its SugarTag}. */
    public static int sugarInTarget(List<int[]> readings, Rules.Targets t) {
        int count = 0;
        for (int[] r : readings) {
            if (Rules.sugar(r[0], Rules.SugarTag.values()[r[1]], t).level == Rules.Level.NORMAL) count++;
        }
        return count;
    }

    public static Status sugarStatus(List<int[]> readings, Rules.Targets t) {
        // One low or very high reading matters, however few readings there are.
        for (int[] r : readings) if (r[0] < 70 || r[0] >= 300) return Status.DOCTOR;
        if (readings.size() < MIN_READINGS) return Status.NOT_ENOUGH;
        int percent = 100 * sugarInTarget(readings, t) / readings.size();
        if (percent >= 70) return Status.ON_TRACK;
        return percent >= 50 ? Status.WATCH : Status.DOCTOR;
    }

    public static Status tabletStatus(int taken, int expected) {
        if (expected == 0) return Status.NOT_ENOUGH;
        int percent = 100 * taken / expected;
        if (percent >= 90) return Status.ON_TRACK;
        return percent >= 50 ? Status.WATCH : Status.DOCTOR;
    }

    public static Status exerciseStatus(int minutes) {
        return minutes >= Plan.EXERCISE_GOAL_MINUTES ? Status.ON_TRACK : Status.WATCH;
    }

    /**
     * {taken, expected} doses of one medicine between two days. A dose counts if something was
     * recorded for it, or if its time passed after the medicine was added.
     */
    public static int[] doses(long addedMs, List<Integer> times, long fromDay, long toDay, long nowMs,
                              ZoneId zone, DoseLookup lookup) {
        int taken = 0;
        int expected = 0;
        for (long day = fromDay; day <= toDay; day++) {
            for (int minute : times) {
                long at = ZonedDateTime.of(LocalDate.ofEpochDay(day),
                        LocalTime.of(minute / 60, minute % 60), zone).toInstant().toEpochMilli();
                int recorded = lookup.get(day, minute);
                if (recorded >= 0 || (at >= addedMs && at <= nowMs)) {
                    expected++;
                    if (recorded == 1) taken++;
                }
            }
        }
        return new int[] {taken, expected};
    }

    public static long dueDay(long lastDay, int months) {
        return LocalDate.ofEpochDay(lastDay).plusMonths(months).toEpochDay();
    }

    /** Remind 30 and 7 days before, on the day, then weekly while overdue. */
    public static boolean shouldRemind(long daysLeft) {
        return daysLeft == 30 || daysLeft == 7 || daysLeft == 0 || (daysLeft < 0 && daysLeft % 7 == 0);
    }
}
