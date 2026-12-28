package com.example.dailycare;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;

import com.example.dailycare.core.DriveLink;
import com.example.dailycare.core.Plan;
import com.example.dailycare.core.Progress;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a copy of the records in the user's Google Sheet. The phone's database stays the working
 * copy, so the app works offline; changes are sent when there is a connection.
 */
final class Drive {
    private Drive() {}

    static final int JOB_ID = 1;

    static SharedPreferences config(Context c) {
        return c.getSharedPreferences("drive", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return config(c).getBoolean("enabled", false);
    }

    /** Identifies this install, so another phone cannot overwrite the sheet by accident. */
    static synchronized String writer(Context c) {
        String id = config(c).getString("writer", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            config(c).edit().putString("writer", id).commit();
        }
        return id;
    }

    /** Call after any change to the records. The system runs the save when a network is available. */
    static void changed(Context c) {
        if (!enabled(c)) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(3_000)
                .setPersisted(true)
                .build();
        c.getSystemService(JobScheduler.class).schedule(job);
    }

    static void disconnect(Context c) {
        config(c).edit().putBoolean("enabled", false).remove("error").remove("saved").apply();
        c.getSystemService(JobScheduler.class).cancel(JOB_ID);
    }

    /** One request to the script. Must not run on the main thread. */
    static JSONObject call(Context c, String action, JSONObject request) throws IOException, JSONException {
        SharedPreferences p = config(c);
        request.put("action", action)
                .put("key", p.getString("key", ""))
                .put("folder", p.getString("folder", ""))
                .put("writer", writer(c));
        String answer = DriveLink.post(p.getString("url", ""), request.toString());
        // A sign-in page instead of JSON means the script is not open to the app.
        if (!answer.trim().startsWith("{")) return new JSONObject().put("ok", false).put("error", "not_public");
        return new JSONObject(answer);
    }

    static String explain(String error) {
        switch (error) {
            case "wrong_key": return "The key does not match the one in your script.";
            case "key_not_set": return "Paste your key into the script, then deploy a new version.";
            case "folder_not_found": return "The script cannot open that folder.";
            case "not_public": return "Deploy the script with access set to Anyone.";
            case "other_phone": return "The sheet was last saved by another phone or an earlier install.";
            case "no_data": return "There are no records in that folder.";
            default: return "Google Drive reported a problem (" + error + ").";
        }
    }

    /** Saves everything. Returns null on success, otherwise a message. Not for the main thread. */
    static synchronized String save(Context c, boolean force) {
        String problem;
        try {
            long version = System.currentTimeMillis();
            JSONObject answer = call(c, "save", new JSONObject()
                    .put("version", version).put("force", force).put("tabs", snapshot(c)));
            problem = answer.optBoolean("ok") ? null : explain(answer.optString("error"));
        } catch (IOException e) {
            problem = "No connection to Google Drive. It will try again.";
        } catch (JSONException e) {
            problem = "Google Drive sent an answer the app could not read.";
        }
        SharedPreferences.Editor edit = config(c).edit();
        if (problem == null) edit.remove("error").putLong("saved", System.currentTimeMillis());
        else edit.putString("error", problem);
        edit.apply();
        return problem;
    }

    // ---------- Records to sheet tabs and back ----------

    private static JSONArray row(Object... cells) {
        JSONArray row = new JSONArray();
        for (Object cell : cells) row.put(cell);
        return row;
    }

    static JSONObject snapshot(Context c) throws JSONException {
        SimpleDateFormat when = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        Db db = Db.get(c);

        JSONArray readings = new JSONArray().put(row("When", "Type",
                "Value 1 (top BP, sugar, minutes, stress)", "Value 2 (bottom BP)", "Value 3 (pulse)",
                "Note or tag", "Id", "Time ms"));
        for (Db.Reading r : db.readings(null, 0, 100_000)) {
            readings.put(row(when.format(new Date(r.ts)), r.kind, r.v1, r.v2, r.v3,
                    r.label == null ? "" : r.label, r.id, r.ts));
        }

        JSONArray tablets = new JSONArray().put(row("Name", "Times", "Per dose", "In hand", "Id", "Added ms"));
        JSONArray doses = new JSONArray().put(row("Date", "Time", "Tablet", "Status", "Tablet id", "Day",
                "Minute", "Taken"));
        for (Db.Medicine m : db.medicines()) {
            StringBuilder times = new StringBuilder();
            for (int t : m.times) times.append(times.length() > 0 ? "," : "").append(Plan.formatTime(t));
            tablets.put(row(m.name, times.toString(), m.perDose, m.stock, m.id, m.added));
            for (Db.Dose d : db.doses(m.id)) {
                doses.put(row(LocalDate.ofEpochDay(d.day).toString(), Plan.formatTime(d.minute), m.name,
                        d.taken ? "Taken" : "Skipped", m.id, d.day, d.minute, d.taken ? 1 : 0));
            }
        }

        JSONArray checkups = new JSONArray().put(row("Check-up", "Last done", "Every (months)", "Key", "Day"));
        for (Progress.Check check : Progress.Check.values()) {
            long last = Checkups.last(c, check);
            checkups.put(row(check.label, last < 0 ? "" : LocalDate.ofEpochDay(last).toString(),
                    Checkups.months(c, check), check.name(), last));
        }

        JSONArray settings = new JSONArray().put(row("Name", "Value"));
        for (Map.Entry<String, ?> e : new java.util.TreeMap<>(Reminders.prefs(c).getAll()).entrySet()) {
            if (isSetting(e.getKey())) settings.put(row(e.getKey(), e.getValue()));
        }

        return new JSONObject().put("Readings", readings).put("Tablets", tablets).put("Doses", doses)
                .put("Checkups", checkups).put("Settings", settings);
    }

    private static boolean isSetting(String key) {
        return isTarget(key) || key.startsWith("on_") || key.startsWith("time_");
    }

    private static boolean isTarget(String key) {
        return key.equals("sys") || key.equals("dia") || key.equals("fmin") || key.equals("fmax")
                || key.equals("after");
    }

    /**
     * Replaces the phone's records with those in the sheet. Everything happens in one transaction,
     * so a damaged sheet leaves the phone as it was.
     */
    static void restore(Context c, JSONObject tabs) throws JSONException {
        for (Db.Medicine m : Db.get(c).medicines()) Reminders.cancelMedicine(c, m.id);
        SharedPreferences.Editor prefs = Reminders.prefs(c).edit();
        SQLiteDatabase db = Db.get(c).getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("reading", null, null);
            db.delete("medicine", null, null);
            db.delete("dose", null, null);

            JSONArray rows = tabs.getJSONArray("Readings");
            for (int i = 1; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                ContentValues v = new ContentValues();
                v.put("kind", r.getString(1));
                v.put("v1", r.getInt(2));
                v.put("v2", r.getInt(3));
                v.put("v3", r.getInt(4));
                v.put("label", r.getString(5));
                v.put("id", r.getLong(6));
                v.put("ts", r.getLong(7));
                db.insertOrThrow("reading", null, v);
            }
            rows = tabs.getJSONArray("Tablets");
            for (int i = 1; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                if (Plan.parseTimes(r.getString(1)) == null) throw new JSONException("Bad tablet times");
                ContentValues v = new ContentValues();
                v.put("name", r.getString(0));
                v.put("times", r.getString(1));
                v.put("per_dose", r.getDouble(2));
                v.put("stock", r.getDouble(3));
                v.put("id", r.getLong(4));
                v.put("added", r.getLong(5));
                db.insertOrThrow("medicine", null, v);
            }
            rows = tabs.getJSONArray("Doses");
            for (int i = 1; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                ContentValues v = new ContentValues();
                v.put("med_id", r.getLong(4));
                v.put("day", r.getLong(5));
                v.put("minute", r.getInt(6));
                v.put("taken", r.getInt(7));
                db.insertOrThrow("dose", null, v);
            }
            rows = tabs.getJSONArray("Checkups");
            for (int i = 1; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                prefs.putInt("check_months_" + r.getString(3), r.getInt(2));
                if (r.getLong(4) >= 0) prefs.putLong("check_last_" + r.getString(3), r.getLong(4));
                else prefs.remove("check_last_" + r.getString(3));
            }
            for (String key : Reminders.prefs(c).getAll().keySet()) if (isSetting(key)) prefs.remove(key);
            rows = tabs.getJSONArray("Settings");
            for (int i = 1; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                String key = r.getString(0);
                if (!isSetting(key)) continue;
                if (key.startsWith("on_")) prefs.putBoolean(key, r.getBoolean(1));
                else prefs.putInt(key, r.getInt(1));
                if (key.startsWith("time_")) {
                    for (Reminders.Daily d : Reminders.Daily.values()) {
                        if (key.equals("time_" + d.name())) prefs.remove("due_" + d.code);
                    }
                }
            }
            db.setTransactionSuccessful();
            prefs.commit();
        } finally {
            db.endTransaction();
            Reminders.scheduleAll(c);
        }
    }
}
