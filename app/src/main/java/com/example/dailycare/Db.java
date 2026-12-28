package com.example.dailycare;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.example.dailycare.core.Plan;

import java.util.ArrayList;
import java.util.List;

/** All data stays in this local database. */
public class Db extends SQLiteOpenHelper {
    public static final String BP = "BP";
    public static final String SUGAR = "SUGAR";
    public static final String EXERCISE = "EXERCISE";
    public static final String STRESS = "STRESS";

    public static final class Reading {
        long id;
        String kind;
        long ts;
        int v1;
        int v2;
        int v3;
        String label;
    }

    public static final class Medicine {
        long id;
        String name;
        List<Integer> times;
        double perDose;
        double stock;
        long added;
    }

    public static final class Dose {
        long day;
        int minute;
        boolean taken;
    }

    private static Db instance;
    private final Context context;

    public static synchronized Db get(Context c) {
        if (instance == null) instance = new Db(c.getApplicationContext());
        return instance;
    }

    private Db(Context c) {
        super(c, "dailycare.db", null, 2);
        context = c;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE reading (id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, "
                + "ts INTEGER NOT NULL, v1 INTEGER, v2 INTEGER, v3 INTEGER, label TEXT)");
        db.execSQL("CREATE TABLE medicine (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, "
                + "times TEXT NOT NULL, per_dose REAL NOT NULL, stock REAL NOT NULL, "
                + "added INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE dose (med_id INTEGER, day INTEGER, minute INTEGER, taken INTEGER, "
                + "PRIMARY KEY (med_id, day, minute))");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE medicine ADD COLUMN added INTEGER NOT NULL DEFAULT 0");
            // Count doses from the upgrade, not from before the app knew the date.
            db.execSQL("UPDATE medicine SET added=" + System.currentTimeMillis());
        }
    }

    public void addReading(String kind, int v1, int v2, int v3, String label) {
        addReading(System.currentTimeMillis(), kind, v1, v2, v3, label);
    }

    void addReading(long ts, String kind, int v1, int v2, int v3, String label) {
        ContentValues v = new ContentValues();
        v.put("kind", kind);
        v.put("ts", ts);
        v.put("v1", v1);
        v.put("v2", v2);
        v.put("v3", v3);
        v.put("label", label);
        getWritableDatabase().insertOrThrow("reading", null, v);
        Drive.changed(context);
    }

    public void deleteReading(long id) {
        getWritableDatabase().delete("reading", "id=?", new String[] {String.valueOf(id)});
        Drive.changed(context);
    }

    /** Newest first. Pass null as kind for every kind. */
    public List<Reading> readings(String kind, long sinceMs, int limit) {
        String where = "ts>=?" + (kind == null ? "" : " AND kind=?");
        String[] args = kind == null
                ? new String[] {String.valueOf(sinceMs)}
                : new String[] {String.valueOf(sinceMs), kind};
        List<Reading> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("reading",
                new String[] {"id", "kind", "ts", "v1", "v2", "v3", "label"},
                where, args, null, null, "ts DESC", String.valueOf(limit))) {
            while (c.moveToNext()) {
                Reading r = new Reading();
                r.id = c.getLong(0);
                r.kind = c.getString(1);
                r.ts = c.getLong(2);
                r.v1 = c.getInt(3);
                r.v2 = c.getInt(4);
                r.v3 = c.getInt(5);
                r.label = c.getString(6);
                out.add(r);
            }
        }
        return out;
    }

    public long addMedicine(String name, String times, double perDose, double stock) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("times", times);
        v.put("per_dose", perDose);
        v.put("stock", stock);
        v.put("added", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("medicine", null, v);
        Drive.changed(context);
        return id;
    }

    public List<Medicine> medicines() {
        List<Medicine> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("medicine",
                new String[] {"id", "name", "times", "per_dose", "stock", "added"},
                null, null, null, null, "name")) {
            while (c.moveToNext()) {
                Medicine m = new Medicine();
                m.id = c.getLong(0);
                m.name = c.getString(1);
                m.times = Plan.parseTimes(c.getString(2));
                m.perDose = c.getDouble(3);
                m.stock = c.getDouble(4);
                m.added = c.getLong(5);
                if (m.times != null) out.add(m);
            }
        }
        return out;
    }

    public Medicine medicine(long id) {
        for (Medicine m : medicines()) if (m.id == id) return m;
        return null;
    }

    public void deleteMedicine(long id) {
        String[] args = {String.valueOf(id)};
        getWritableDatabase().delete("medicine", "id=?", args);
        getWritableDatabase().delete("dose", "med_id=?", args);
        Drive.changed(context);
    }

    public void setStock(long medId, double stock) {
        ContentValues v = new ContentValues();
        v.put("stock", stock);
        getWritableDatabase().update("medicine", v, "id=?", new String[] {String.valueOf(medId)});
        Drive.changed(context);
    }

    /** Returns 1 for taken, 0 for skipped, -1 when nothing is recorded. */
    public int dose(long medId, long day, int minute) {
        try (Cursor c = getReadableDatabase().query("dose", new String[] {"taken"},
                "med_id=? AND day=? AND minute=?",
                new String[] {String.valueOf(medId), String.valueOf(day), String.valueOf(minute)},
                null, null, null)) {
            return c.moveToFirst() ? c.getInt(0) : -1;
        }
    }

    /** Records a dose once and keeps the tablet count in step. */
    public void recordDose(long medId, long day, int minute, boolean taken) {
        Medicine m = medicine(medId);
        if (m == null) return;
        int before = dose(medId, day, minute);
        ContentValues v = new ContentValues();
        v.put("med_id", medId);
        v.put("day", day);
        v.put("minute", minute);
        v.put("taken", taken ? 1 : 0);
        getWritableDatabase().replace("dose", null, v);
        Drive.changed(context);
        if (m.stock >= 0) {
            if (taken && before != 1) setStock(medId, Math.max(0, m.stock - m.perDose));
            if (!taken && before == 1) setStock(medId, m.stock + m.perDose);
        }
    }

    List<Dose> doses(long medId) {
        List<Dose> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("dose", new String[] {"day", "minute", "taken"},
                "med_id=?", new String[] {String.valueOf(medId)}, null, null, "day, minute")) {
            while (c.moveToNext()) {
                Dose d = new Dose();
                d.day = c.getLong(0);
                d.minute = c.getInt(1);
                d.taken = c.getInt(2) == 1;
                out.add(d);
            }
        }
        return out;
    }

    /** {taken, skipped} recorded from the given day onwards. */
    public int[] doseCounts(long fromDay) {
        int[] counts = new int[2];
        try (Cursor c = getReadableDatabase().query("dose", new String[] {"taken"},
                "day>=?", new String[] {String.valueOf(fromDay)}, null, null, null)) {
            while (c.moveToNext()) counts[c.getInt(0) == 1 ? 0 : 1]++;
        }
        return counts;
    }
}
