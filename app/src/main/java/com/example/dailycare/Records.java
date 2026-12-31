package com.example.dailycare;

import android.content.Context;

import com.example.dailycare.core.Plan;
import com.example.dailycare.core.Progress;
import com.example.dailycare.core.Rules;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One person's records, for the progress screens. They come either from this phone or from a
 * family member's sheet, which is read into memory and never mixed into this phone's database.
 */
final class Records {
    interface Doses {
        int get(long medId, long day, int minute);
    }

    final List<Db.Medicine> medicines;
    final Doses doses;
    final Rules.Targets targets;
    /** {last done as an epoch day or -1, months between}. */
    final Map<Progress.Check, long[]> checkups = new EnumMap<>(Progress.Check.class);
    /** When the sheet was last saved, or 0 for this phone's own records. */
    final long saved;
    private final List<Db.Reading> all;

    private Records(List<Db.Reading> all, List<Db.Medicine> medicines, Doses doses, Rules.Targets targets,
                    long saved) {
        this.all = all;
        this.medicines = medicines;
        this.doses = doses;
        this.targets = targets;
        this.saved = saved;
    }

    /** Newest first. Pass null as kind for every kind. */
    List<Db.Reading> readings(String kind, long sinceMs, int limit) {
        List<Db.Reading> out = new ArrayList<>();
        for (Db.Reading r : all) {
            if (out.size() >= limit) break;
            if (r.ts >= sinceMs && (kind == null || kind.equals(r.kind))) out.add(r);
        }
        return out;
    }

    private static Doses lookup(Map<String, Integer> taken) {
        return (med, day, minute) -> {
            Integer value = taken.get(med + ":" + day + ":" + minute);
            return value == null ? -1 : value;
        };
    }

    static Records mine(Context c, Rules.Targets targets) {
        Db db = Db.get(c);
        List<Db.Medicine> medicines = db.medicines();
        Map<String, Integer> taken = new HashMap<>();
        for (Db.Medicine m : medicines) {
            for (Db.Dose d : db.doses(m.id)) taken.put(m.id + ":" + d.day + ":" + d.minute, d.taken ? 1 : 0);
        }
        Records records = new Records(db.readings(null, 0, 100_000), medicines, lookup(taken), targets, 0);
        for (Progress.Check check : Progress.Check.values()) {
            records.checkups.put(check, new long[] {Checkups.last(c, check), Checkups.months(c, check)});
        }
        return records;
    }

    /** Reads the tabs of a Daily Care sheet. Throws if it is something else. */
    static Records from(JSONObject tabs) throws JSONException {
        JSONArray rows = tabs.getJSONArray("Readings");
        if (rows.length() == 0 || !"Type".equals(rows.getJSONArray(0).optString(1))) {
            throw new JSONException("Not a Daily Care sheet");
        }
        List<Db.Reading> readings = new ArrayList<>();
        for (int i = 1; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            Db.Reading r = new Db.Reading();
            r.kind = row.getString(1);
            r.v1 = row.getInt(2);
            r.v2 = row.getInt(3);
            r.v3 = row.getInt(4);
            // Stress notes are private thoughts, so they are not shown to anyone else.
            r.label = Db.STRESS.equals(r.kind) ? "" : row.getString(5);
            r.id = row.getLong(6);
            r.ts = row.getLong(7);
            readings.add(r);
        }
        Collections.sort(readings, (a, b) -> Long.compare(b.ts, a.ts));

        List<Db.Medicine> medicines = new ArrayList<>();
        rows = tabs.getJSONArray("Tablets");
        for (int i = 1; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            Db.Medicine m = new Db.Medicine();
            m.name = row.getString(0);
            m.times = Plan.parseTimes(row.getString(1));
            m.perDose = row.getDouble(2);
            m.stock = row.getDouble(3);
            m.id = row.getLong(4);
            m.added = row.getLong(5);
            if (m.times != null) medicines.add(m);
        }

        Map<String, Integer> taken = new HashMap<>();
        rows = tabs.getJSONArray("Doses");
        for (int i = 1; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            taken.put(row.getLong(4) + ":" + row.getLong(5) + ":" + row.getInt(6), row.getInt(7));
        }

        Rules.Targets t = new Rules.Targets();
        rows = tabs.getJSONArray("Settings");
        for (int i = 1; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            switch (row.getString(0)) {
                case "sys": t.sysBelow = row.getInt(1); break;
                case "dia": t.diaBelow = row.getInt(1); break;
                case "fmin": t.fastingMin = row.getInt(1); break;
                case "fmax": t.fastingMax = row.getInt(1); break;
                case "after": t.afterMealBelow = row.getInt(1); break;
                default:
            }
        }

        long saved = 0;
        JSONArray meta = tabs.getJSONArray("Meta");
        for (int i = 0; i < meta.length(); i++) {
            JSONArray row = meta.getJSONArray(i);
            if ("saved".equals(row.optString(0))) saved = row.getLong(1);
        }

        Records records = new Records(readings, medicines, lookup(taken), t, saved);

        rows = tabs.getJSONArray("Checkups");
        for (int i = 1; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            for (Progress.Check check : Progress.Check.values()) {
                if (check.name().equals(row.getString(3))) {
                    records.checkups.put(check, new long[] {row.getLong(4), row.getLong(2)});
                }
            }
        }
        return records;
    }
}
