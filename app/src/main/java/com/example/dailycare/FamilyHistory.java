package com.example.dailycare;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Builds a read-only timeline and daily chart values from a shared sheet. */
final class FamilyHistory {
    static final class Event {
        final long time;
        final String text;
        Event(long time, String text) { this.time = time; this.text = text; }
    }

    final List<Event> events = new ArrayList<>();
    private final TreeMap<LocalDate, double[]> days = new TreeMap<>();
    private final ZoneId zone = ZoneId.systemDefault();
    private final LocalDate first;
    private final LocalDate last = LocalDate.now();

    FamilyHistory(JSONObject tabs, int range) {
        first = range == 0 ? last.minusDays(6) : range == 1 ? last.minusMonths(1).plusDays(1)
                : last.minusMonths(6).plusDays(1);
        JSONArray readings = tabs.optJSONArray("Readings");
        if (readings != null) for (int i = 1; i < readings.length(); i++) {
            JSONArray r = readings.optJSONArray(i);
            if (r == null) continue;
            long time = r.optLong(7);
            LocalDate day = Instant.ofEpochMilli(time).atZone(zone).toLocalDate();
            if (!includes(day)) continue;
            String kind = r.optString(1), label = r.optString(5);
            int a = r.optInt(2), b = r.optInt(3), pulse = r.optInt(4);
            double[] d = days.computeIfAbsent(day, ignored -> new double[9]);
            String text;
            if (Db.BP.equals(kind)) {
                text = "BP " + a + "/" + b + " mmHg" + (pulse > 0 ? ", pulse " + pulse : "");
                d[0] += a; d[1] += b; d[2]++;
            } else if (Db.SUGAR.equals(kind)) {
                text = "Sugar " + a + " mg/dL · " + label;
                d[3] += a; d[4]++;
            } else if (Db.EXERCISE.equals(kind)) {
                text = "Exercise " + a + " min · " + label;
                d[5] += a; d[6]++;
            } else if (Db.STRESS.equals(kind)) {
                text = "Stress " + a + "/5" + (label.isEmpty() ? "" : " · " + label);
                d[7] += a; d[8]++;
            } else continue;
            events.add(new Event(time, text));
        }
        JSONArray doses = tabs.optJSONArray("Doses");
        if (doses != null) for (int i = 1; i < doses.length(); i++) {
            JSONArray r = doses.optJSONArray(i);
            if (r == null) continue;
            try {
                LocalDate day = LocalDate.ofEpochDay(r.optLong(5));
                int minute = r.optInt(6);
                if (!includes(day) || minute < 0 || minute >= 1440) continue;
                long time = day.atTime(LocalTime.of(minute / 60, minute % 60)).atZone(zone).toInstant().toEpochMilli();
                events.add(new Event(time, r.optString(2) + " · " + r.optString(3)));
            } catch (RuntimeException ignored) { }
        }
        JSONArray checks = tabs.optJSONArray("Checkups");
        if (checks != null) for (int i = 1; i < checks.length(); i++) {
            JSONArray r = checks.optJSONArray(i);
            if (r == null || r.optLong(4, -1) < 0) continue;
            try {
                LocalDate day = LocalDate.ofEpochDay(r.optLong(4));
                if (includes(day)) events.add(new Event(day.atStartOfDay(zone).toInstant().toEpochMilli(),
                        "Check-up · " + r.optString(0)));
            } catch (RuntimeException ignored) { }
        }
        Collections.sort(events, (a, b) -> Long.compare(b.time, a.time));
    }

    private boolean includes(LocalDate day) { return !day.isBefore(first) && !day.isAfter(last); }

    /** Metric 0 is BP, 1 sugar, 2 exercise, 3 stress. Values are daily averages or totals. */
    List<int[]> series(int metric) {
        List<Integer> firstValues = new ArrayList<>(), secondValues = new ArrayList<>();
        for (Map.Entry<LocalDate, double[]> entry : days.entrySet()) {
            double[] d = entry.getValue();
            if (metric == 0 && d[2] > 0) {
                firstValues.add((int) Math.round(d[0] / d[2]));
                secondValues.add((int) Math.round(d[1] / d[2]));
            } else if (metric == 1 && d[4] > 0) firstValues.add((int) Math.round(d[3] / d[4]));
            else if (metric == 2 && d[6] > 0) firstValues.add((int) d[5]);
            else if (metric == 3 && d[8] > 0) firstValues.add((int) Math.round(d[7] / d[8]));
        }
        List<int[]> result = new ArrayList<>();
        if (!firstValues.isEmpty()) result.add(firstValues.stream().mapToInt(Integer::intValue).toArray());
        if (!secondValues.isEmpty()) result.add(secondValues.stream().mapToInt(Integer::intValue).toArray());
        return result;
    }
}
