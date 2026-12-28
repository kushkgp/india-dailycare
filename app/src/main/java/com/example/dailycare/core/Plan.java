package com.example.dailycare.core;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Timing, tablet supply and weekly summaries. */
public final class Plan {
    private Plan() {}

    public static final int EXERCISE_GOAL_MINUTES = 150;
    public static final int REFILL_WARNING_DAYS = 5;
    private static final long LATE_WINDOW_MS = 60 * 60 * 1000L;

    /** First time strictly after now when the clock reads minuteOfDay. */
    public static long nextTrigger(long nowMs, int minuteOfDay, ZoneId zone) {
        ZonedDateTime now = Instant.ofEpochMilli(nowMs).atZone(zone);
        LocalTime time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60);
        LocalDate day = now.toLocalDate();
        ZonedDateTime at = ZonedDateTime.of(day, time, zone);
        if (!at.isAfter(now)) at = ZonedDateTime.of(day.plusDays(1), time, zone);
        return at.toInstant().toEpochMilli();
    }

    /** Keeps a reminder that is due but not yet delivered, so rescheduling does not drop it. */
    public static long fireAt(long storedDueMs, long nowMs, int minuteOfDay, ZoneId zone) {
        if (storedDueMs > 0 && storedDueMs <= nowMs && nowMs - storedDueMs < LATE_WINDOW_MS) return storedDueMs;
        return nextTrigger(nowMs, minuteOfDay, zone);
    }

    public static long epochDay(long ms, ZoneId zone) {
        return Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay();
    }

    public static String formatTime(int minuteOfDay) {
        return String.format(Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    /** Accepts "08:00, 20:30". Returns sorted times without repeats, or null if any part is wrong. */
    public static List<Integer> parseTimes(String text) {
        if (text == null) return null;
        TreeSet<Integer> times = new TreeSet<>();
        for (String part : text.split(",", -1)) {
            String p = part.trim();
            if (!p.matches("\\d{1,2}:\\d{2}")) return null;
            int colon = p.indexOf(':');
            int h = Integer.parseInt(p.substring(0, colon));
            int m = Integer.parseInt(p.substring(colon + 1));
            if (h > 23 || m > 59) return null;
            times.add(h * 60 + m);
        }
        if (times.isEmpty() || times.size() > 6) return null;
        return new ArrayList<>(times);
    }

    /** Full days of tablets left, or -1 when the count is not being tracked. */
    public static int daysLeft(double stock, double perDose, int dosesPerDay) {
        if (stock < 0 || perDose <= 0 || dosesPerDay <= 0) return -1;
        return (int) Math.floor(stock / (perDose * dosesPerDay) + 1e-9);
    }

    public static boolean needsRefill(double stock, double perDose, int dosesPerDay) {
        int days = daysLeft(stock, perDose, dosesPerDay);
        return days >= 0 && days <= REFILL_WARNING_DAYS;
    }

    /** True when stress was rated 4 or 5 on average over at least three check-ins. */
    public static boolean stressStaysHigh(List<Integer> lastWeekRatings) {
        if (lastWeekRatings.size() < 3) return false;
        int sum = 0;
        for (int r : lastWeekRatings) sum += r;
        return sum >= 4 * lastWeekRatings.size();
    }
}
