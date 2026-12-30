package com.example.dailycare;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;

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
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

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

    private static final long SETTLE_MS = 2_000;
    private static final Object QUEUE = new Object();
    private static final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private static ScheduledFuture<?> waiting;

    /**
     * Call after any change to the records. The app saves a moment later, once edits have settled.
     * A system job is also queued, which covers being offline or the app being closed first.
     */
    static void changed(Context c) {
        if (!enabled(c)) return;
        Context app = c.getApplicationContext();
        synchronized (QUEUE) {
            config(app).edit().putLong("changes", config(app).getLong("changes", 0) + 1).apply();
            if (waiting != null) waiting.cancel(false);
            waiting = worker.schedule(() -> {
                saveIfPending(app);
            }, SETTLE_MS, TimeUnit.MILLISECONDS);
        }
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(app, SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(10_000)
                .setPersisted(true)
                .build();
        app.getSystemService(JobScheduler.class).schedule(job);
    }

    /** True when something changed since the last successful save. */
    static boolean pending(Context c) {
        return config(c).getLong("changes", 0) != config(c).getLong("savedChanges", 0);
    }

    static synchronized String saveIfPending(Context c) {
        return enabled(c) && pending(c) ? save(c, false) : null;
    }

    /** Saves any waiting changes without the usual pause. */
    static Future<?> flush(Context c) {
        Context app = c.getApplicationContext();
        return worker.submit(() -> {
            saveIfPending(app);
        });
    }

    static void disconnect(Context c) {
        config(c).edit().clear().putString("writer", writer(c)).apply();
        c.getSystemService(JobScheduler.class).cancel(JOB_ID);
    }

    static final String NO_CONNECTION = "No connection to Google Drive. It will try again.";

    /** Where tokens and requests come from. Tests replace both. */
    interface Tokens {
        String get(Context c, String email) throws IOException;
    }

    static DriveSheets.Transport transport = DriveSheets::https;
    static Tokens tokens = GoogleAuth::token;

    /** The folder that was picked. Saving stays off until it has been checked. */
    static void choose(Context c, String folderId, String folderName, String email) {
        disconnect(c);
        config(c).edit().putString("folder", folderId).putString("folderName", folderName)
                .putString("account", email).apply();
    }

    private interface Task<T> {
        T run(DriveSheets drive) throws IOException, JSONException;
    }

    /** Runs a task with a token, and once more with a fresh one if Google rejects the first. */
    private static <T> T withDrive(Context c, Task<T> task) throws IOException, JSONException {
        String email = config(c).getString("account", "");
        String token = tokens.get(c, email);
        try {
            return task.run(new DriveSheets(transport, token));
        } catch (DriveSheets.ApiException e) {
            if (e.code != 401) throw e;
            GoogleAuth.forget(c, token);
            return task.run(new DriveSheets(transport, tokens.get(c, email)));
        }
    }

    /** The data sheet in the chosen folder, or null if there is none yet. */
    private static String sheet(Context c, DriveSheets drive) throws IOException, JSONException {
        String folder = config(c).getString("folder", "");
        String id = config(c).getString("file", null);
        if (id != null) {
            try {
                JSONObject details = drive.details(id);
                JSONArray parents = details.optJSONArray("parents");
                if (!details.optBoolean("trashed") && parents != null && folder.equals(parents.optString(0))) {
                    return id;
                }
            } catch (DriveSheets.ApiException e) {
                if (e.code != 404) throw e;
            }
        }
        id = drive.find(folder);
        config(c).edit().putString("file", id).apply();
        return id;
    }

    private static String owner(JSONObject tabs) throws JSONException {
        JSONArray meta = tabs.getJSONArray("Meta");
        return meta.length() == 0 ? "" : meta.getJSONArray(0).optString(1);
    }

    private static boolean hasRecords(JSONObject tabs) throws JSONException {
        return tabs.getJSONArray("Readings").length() > 1 || tabs.getJSONArray("Tablets").length() > 1
                || tabs.getJSONArray("Doses").length() > 1;
    }

    static final class Remote {
        boolean hasData;
        boolean mine;
    }

    static Remote check(Context c) throws IOException, JSONException {
        return withDrive(c, drive -> {
            Remote remote = new Remote();
            String id = sheet(c, drive);
            if (id != null) {
                JSONObject tabs = drive.read(id);
                remote.hasData = hasRecords(tabs);
                remote.mine = writer(c).equals(owner(tabs));
            }
            return remote;
        });
    }

    /** The tabs of the sheet, or null when there is nothing to restore. */
    static JSONObject load(Context c) throws IOException, JSONException {
        return withDrive(c, drive -> {
            String id = sheet(c, drive);
            if (id == null) return null;
            JSONObject tabs = drive.read(id);
            return hasRecords(tabs) ? tabs : null;
        });
    }

    /** Saves everything. Returns null on success, otherwise a message. Not for the main thread. */
    static synchronized String save(Context c, boolean force) {
        String problem;
        // Changes made while this save is running stay marked as waiting.
        long upTo = config(c).getLong("changes", 0);
        try {
            JSONObject tabs = snapshot(c).put("Meta", new JSONArray()
                    .put(row("writer", writer(c))).put(row("saved", System.currentTimeMillis())));
            problem = withDrive(c, drive -> {
                String id = sheet(c, drive);
                if (id == null) {
                    id = drive.create(config(c).getString("folder", ""));
                    config(c).edit().putString("file", id).apply();
                } else if (!force) {
                    // A new phone or a reinstall must not wipe records without being told to.
                    JSONObject existing = drive.read(id);
                    if (hasRecords(existing) && !writer(c).equals(owner(existing))) {
                        return "The sheet was last saved by another phone or an earlier install.";
                    }
                }
                drive.write(id, tabs);
                return null;
            });
        } catch (IOException | JSONException e) {
            problem = explain(e);
        }
        SharedPreferences.Editor edit = config(c).edit();
        if (problem == null) {
            edit.remove("error").putLong("saved", System.currentTimeMillis()).putLong("savedChanges", upTo);
        }
        else edit.putString("error", problem);
        edit.apply();
        return problem;
    }

    static String explain(Exception e) {
        if (e instanceof GoogleAuth.SignInNeeded) {
            return "Google needs you to sign in again. Tap Change account or folder.";
        }
        if (e instanceof DriveSheets.ApiException) {
            int code = ((DriveSheets.ApiException) e).code;
            String body = String.valueOf(e.getMessage());
            if (body.contains("SERVICE_DISABLED") || body.contains("accessNotConfigured")) {
                return "Turn on the Drive API and the Sheets API in your Google Cloud project.";
            }
            if (code == 404) return "The folder cannot be opened. Choose the folder again.";
            if (code == 401 || code == 403) return "Google refused access. Choose the folder again.";
            return "Google Drive reported a problem (" + code + ").";
        }
        if (e instanceof JSONException) return "The sheet could not be read.";
        return NO_CONNECTION;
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
        List<Db.Reading> records = db.readings(null, 0, 100_000);
        java.util.TreeMap<LocalDate, long[]> daily = new java.util.TreeMap<>();
        for (Db.Reading r : records) {
            readings.put(row(when.format(new Date(r.ts)), r.kind, r.v1, r.v2, r.v3,
                    r.label == null ? "" : r.label, r.id, r.ts));
            LocalDate day = new Date(r.ts).toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            long[] a = daily.computeIfAbsent(day, ignored -> new long[8]);
            if (Db.BP.equals(r.kind)) { a[0] += r.v1; a[1] += r.v2; a[2]++; }
            else if (Db.SUGAR.equals(r.kind)) { a[3] += r.v1; a[4]++; }
            else if (Db.EXERCISE.equals(r.kind)) a[5] += r.v1;
            else if (Db.STRESS.equals(r.kind)) { a[6] += r.v1; a[7]++; }
        }
        JSONArray progress = new JSONArray().put(row("Date", "Top BP (avg)", "Bottom BP (avg)",
                "Sugar mg/dL (avg, all times)", "Exercise (min)", "Stress (avg)"));
        for (Map.Entry<LocalDate, long[]> entry : daily.entrySet()) {
            long[] a = entry.getValue();
            progress.put(row(entry.getKey().toString(), average(a[0], a[2]), average(a[1], a[2]),
                    average(a[3], a[4]), a[5] == 0 ? "" : a[5], average(a[6], a[7])));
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

        return new JSONObject().put("Progress", progress).put("Readings", readings).put("Tablets", tablets).put("Doses", doses)
                .put("Checkups", checkups).put("Settings", settings);
    }

    private static Object average(long sum, long count) {
        return count == 0 ? "" : Math.round(10.0 * sum / count) / 10.0;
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
