package com.example.dailycare;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URLDecoder;
import java.util.LinkedHashMap;
import java.util.Map;

/** An in-memory stand-in for one folder and one spreadsheet. */
final class FakeDrive implements DriveSheets.Transport {
    final Map<String, JSONArray> sheets = new LinkedHashMap<>();
    private final Map<String, Integer> ids = new LinkedHashMap<>();
    private boolean created;
    private JSONObject shared;
    /** As Google answers once the owner has stopped sharing. */
    volatile boolean revoked;

    @Override
    public synchronized DriveSheets.Response send(String method, String url, String token, String body) {
        try {
            if (revoked && url.contains("sheets.googleapis.com")) {
                return new DriveSheets.Response(403, "{\"error\":{\"status\":\"PERMISSION_DENIED\"}}");
            }
            if (method.equals("DELETE")) {
                shared = null;
                return new DriveSheets.Response(204, "");
            }
            return new DriveSheets.Response(200, handle(method, URLDecoder.decode(url, "UTF-8"), body).toString());
        } catch (Exception e) {
            return new DriveSheets.Response(400, e.toString());
        }
    }

    /** Rows in a tab, counting the header. */
    synchronized int rows(String tab) {
        JSONArray rows = sheets.get(tab);
        return rows == null ? 0 : rows.length();
    }

    private JSONObject handle(String method, String url, String body) throws JSONException {
        if (url.contains("sheets.googleapis.com")) {
            if (url.endsWith(":batchUpdate")) return update(new JSONObject(body).getJSONArray("requests"));
            if (url.contains("/values:batchGet")) return values(url);
            JSONArray list = new JSONArray();
            for (String name : sheets.keySet()) {
                list.put(new JSONObject().put("properties",
                        new JSONObject().put("title", name).put("sheetId", (int) ids.get(name))));
            }
            return new JSONObject().put("sheets", list);
        }
        if (url.contains("/permissions")) {
            if (method.equals("POST")) {
                shared = new JSONObject(body).put("id", "perm1");
                return shared;
            }
            JSONArray list = new JSONArray().put(new JSONObject().put("id", "me").put("role", "owner"));
            if (shared != null) list.put(shared);
            return new JSONObject().put("permissions", list);
        }
        if (url.contains("/about?")) {
            return new JSONObject().put("user", new JSONObject().put("emailAddress", "son@example.com"));
        }
        if (method.equals("POST")) {
            created = true;
            sheets.put("Sheet1", new JSONArray());
            ids.put("Sheet1", 0);
            return new JSONObject().put("id", "file1");
        }
        if (url.contains("/files/file1?")) {
            return new JSONObject().put("trashed", false).put("parents", new JSONArray().put("folder1"));
        }
        JSONArray files = new JSONArray();
        if (created) files.put(new JSONObject().put("id", "file1"));
        return new JSONObject().put("files", files);
    }

    private JSONObject values(String url) throws JSONException {
        JSONArray ranges = new JSONArray();
        for (String part : url.split("&")) {
            if (!part.startsWith("ranges=")) continue;
            JSONArray rows = new JSONArray();
            for (int r = 0; r < sheets.get(part.substring(7)).length(); r++) {
                JSONArray row = new JSONArray(sheets.get(part.substring(7)).getJSONArray(r).toString());
                // Like Sheets, leave out empty cells at the end of a row.
                while (row.length() > 0 && "".equals(row.get(row.length() - 1))) row.remove(row.length() - 1);
                rows.put(row);
            }
            ranges.put(new JSONObject().put("values", rows));
        }
        return new JSONObject().put("valueRanges", ranges);
    }

    private JSONObject update(JSONArray requests) throws JSONException {
        for (int i = 0; i < requests.length(); i++) {
            JSONObject request = requests.getJSONObject(i);
            if (request.has("addSheet")) {
                JSONObject p = request.getJSONObject("addSheet").getJSONObject("properties");
                sheets.put(p.getString("title"), new JSONArray());
                ids.put(p.getString("title"), p.getInt("sheetId"));
            } else if (request.has("updateCells")) {
                JSONObject cells = request.getJSONObject("updateCells");
                String name = named(cells.getJSONObject("range").getInt("sheetId"));
                JSONArray rows = new JSONArray();
                JSONArray data = cells.getJSONArray("rows");
                for (int r = 0; r < data.length(); r++) {
                    JSONArray values = data.getJSONObject(r).getJSONArray("values");
                    JSONArray row = new JSONArray();
                    for (int c = 0; c < values.length(); c++) {
                        JSONObject v = values.getJSONObject(c).getJSONObject("userEnteredValue");
                        row.put(v.get(v.keys().next()));
                    }
                    rows.put(row);
                }
                sheets.put(name, rows);
            } else if (request.has("deleteSheet")) {
                String name = named(request.getJSONObject("deleteSheet").getInt("sheetId"));
                sheets.remove(name);
                ids.remove(name);
            }
        }
        return new JSONObject();
    }

    private String named(int id) throws JSONException {
        for (Map.Entry<String, Integer> e : ids.entrySet()) if (e.getValue() == id) return e.getKey();
        throw new JSONException("No sheet " + id);
    }
}
