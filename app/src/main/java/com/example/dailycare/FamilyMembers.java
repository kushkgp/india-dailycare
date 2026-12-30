package com.example.dailycare;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** References to shared sheets. Family records never replace the viewer's own records. */
final class FamilyMembers {
    private final SharedPreferences prefs;

    FamilyMembers(Context context) {
        prefs = context.getSharedPreferences("family_members", Context.MODE_PRIVATE);
    }

    List<JSONObject> list() {
        List<JSONObject> result = new ArrayList<>();
        for (Object value : prefs.getAll().values()) {
            if (!(value instanceof String)) continue;
            try { result.add(new JSONObject((String) value)); } catch (JSONException ignored) { }
        }
        result.sort((a, b) -> a.optString("name").compareToIgnoreCase(b.optString("name")));
        return result;
    }

    void save(String id, String email, String name) throws JSONException {
        JSONObject member = new JSONObject().put("id", id).put("email", email).put("name", name);
        prefs.edit().putString(id, member.toString()).apply();
    }

    void remove(String id) { prefs.edit().remove(id).apply(); }

    static JSONObject read(Context context, JSONObject member) throws java.io.IOException, JSONException {
        String token = GoogleAuth.token(context, member.getString("email"));
        return new DriveSheets(Drive.transport, token).read(member.getString("id"));
    }
}
