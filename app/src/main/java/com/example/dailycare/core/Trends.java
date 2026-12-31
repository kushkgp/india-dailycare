package com.example.dailycare.core;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Averages for the week, month and six-month charts. */
public final class Trends {
    private Trends() {}

    public enum Period {
        WEEK("1 week", 7, 1), MONTH("1 month", 30, 1), SIX_MONTHS("6 months", 182, 7);

        public final String label;
        public final int days;
        /** Days averaged into one point. */
        public final int bucket;

        Period(String label, int days, int bucket) {
            this.label = label;
            this.days = days;
            this.bucket = bucket;
        }

        public long firstDay(long lastDay) {
            return lastDay - days + 1;
        }
    }

    public static final class Point {
        /** Where the point sits from left (0, the oldest) to right (1, the latest). */
        public final float at;
        public final int first;
        public final int second;

        Point(float at, int first, int second) {
            this.at = at;
            this.first = first;
            this.second = second;
        }
    }

    /**
     * Averages {day, value, value} rows into points, oldest first. Days or weeks with nothing
     * recorded have no point, and rows outside the period are left out.
     */
    public static List<Point> average(List<long[]> rows, long lastDay, Period period) {
        int buckets = period.days / period.bucket;
        // Keyed by how many buckets back, so the highest key is the oldest.
        TreeMap<Long, long[]> sums = new TreeMap<>();
        for (long[] row : rows) {
            if (row[0] < period.firstDay(lastDay) || row[0] > lastDay) continue;
            long[] sum = sums.computeIfAbsent((lastDay - row[0]) / period.bucket, k -> new long[3]);
            sum[0] += row[1];
            sum[1] += row[2];
            sum[2]++;
        }
        List<Point> out = new ArrayList<>();
        for (long ago : sums.descendingKeySet()) {
            long[] sum = sums.get(ago);
            out.add(new Point(1f - (float) ago / (buckets - 1),
                    Math.round((float) sum[0] / sum[2]), Math.round((float) sum[1] / sum[2])));
        }
        return out;
    }
}
