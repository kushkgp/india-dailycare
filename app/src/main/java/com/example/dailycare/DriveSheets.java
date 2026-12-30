package com.example.dailycare;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** The few Google Drive and Sheets calls the app needs. Only used off the main thread. */
final class DriveSheets {

    static final String FILE_NAME = "Daily Care data";
    static final String[] TABS = {"Readings", "Tablets", "Doses", "Checkups", "Settings", "Meta", "Progress"};

    private static final String DRIVE = "https://www.googleapis.com/drive/v3/";
    private static final String SHEETS = "https://sheets.googleapis.com/v4/spreadsheets/";
    private static final String SHEET_TYPE = "application/vnd.google-apps.spreadsheet";
    static final String FOLDER_TYPE = "application/vnd.google-apps.folder";

    static final class Response {
        final int code;
        final String body;
        Response(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    /** Sends one request. Tests replace this with an in-memory Drive. */
    interface Transport {
        Response send(String method, String url, String token, String body) throws IOException;
    }

    /** Google refused a request. */
    static final class ApiException extends IOException {
        final int code;
        ApiException(int code, String body) {
            super(body);
            this.code = code;
        }
    }

    private final Transport transport;
    private final String token;

    DriveSheets(Transport transport, String token) {
        this.transport = transport;
        this.token = token;
    }

    private JSONObject request(String method, String url, JSONObject body) throws IOException, JSONException {
        Response r = transport.send(method, url, token, body == null ? null : body.toString());
        if (r.code < 200 || r.code >= 300) throw new ApiException(r.code, r.body);
        return new JSONObject(r.body);
    }

    private static String encode(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    /** Email of the signed-in account. */
    String email() throws IOException, JSONException {
        return request("GET", DRIVE + "about?fields=user(emailAddress)", null)
                .getJSONObject("user").optString("emailAddress");
    }

    /** {name, mimeType, trashed, parents} of a file or folder. */
    JSONObject details(String id) throws IOException, JSONException {
        return request("GET", DRIVE + "files/" + encode(id) + "?fields=name,mimeType,trashed,parents", null);
    }

    /** Id of the data sheet in this folder, or null. */
    String find(String folderId) throws IOException, JSONException {
        String query = "'" + folderId.replace("'", "") + "' in parents and name='" + FILE_NAME
                + "' and mimeType='" + SHEET_TYPE + "' and trashed=false";
        JSONArray files = request("GET", DRIVE + "files?orderBy=modifiedTime%20desc&fields=files(id)&q="
                + encode(query), null).getJSONArray("files");
        return files.length() == 0 ? null : files.getJSONObject(0).getString("id");
    }

    String create(String folderId) throws IOException, JSONException {
        JSONObject file = new JSONObject().put("name", FILE_NAME).put("mimeType", SHEET_TYPE)
                .put("parents", new JSONArray().put(folderId));
        return request("POST", DRIVE + "files?fields=id", file).getString("id");
    }

    private Map<String, Integer> sheetIds(String fileId) throws IOException, JSONException {
        JSONArray sheets = request("GET", SHEETS + encode(fileId) + "?fields=sheets.properties(sheetId,title)",
                null).getJSONArray("sheets");
        Map<String, Integer> ids = new HashMap<>();
        for (int i = 0; i < sheets.length(); i++) {
            JSONObject p = sheets.getJSONObject(i).getJSONObject("properties");
            ids.put(p.getString("title"), p.optInt("sheetId"));
        }
        return ids;
    }

    /** Every known tab as rows of cells. A missing tab is returned empty. */
    JSONObject read(String fileId) throws IOException, JSONException {
        Map<String, Integer> present = sheetIds(fileId);
        StringBuilder url = new StringBuilder(SHEETS).append(encode(fileId))
                .append("/values:batchGet?valueRenderOption=UNFORMATTED_VALUE");
        JSONObject tabs = new JSONObject();
        java.util.List<String> asked = new java.util.ArrayList<>();
        for (String name : TABS) {
            tabs.put(name, new JSONArray());
            if (present.containsKey(name)) {
                url.append("&ranges=").append(encode(name));
                asked.add(name);
            }
        }
        if (asked.isEmpty()) return tabs;
        JSONArray ranges = request("GET", url.toString(), null).getJSONArray("valueRanges");
        for (int i = 0; i < asked.size(); i++) {
            JSONArray rows = ranges.getJSONObject(i).optJSONArray("values");
            if (rows == null || rows.length() == 0) continue;
            // Sheets leaves out empty cells at the end of a row, so fill them back in.
            int width = rows.getJSONArray(0).length();
            for (int r = 1; r < rows.length(); r++) {
                JSONArray row = rows.getJSONArray(r);
                while (row.length() < width) row.put("");
            }
            tabs.put(asked.get(i), rows);
        }
        return tabs;
    }

    /**
     * Replaces the contents of every tab given. It is a single request, which Google applies
     * completely or not at all, so a lost connection cannot leave a half-written sheet.
     * Text is stored as text, so nothing typed in the app can run as a formula.
     */
    void write(String fileId, JSONObject tabs) throws IOException, JSONException {
        Map<String, Integer> ids = sheetIds(fileId);
        JSONArray requests = new JSONArray();
        int next = 1001;
        Integer newProgress = null;
        for (Iterator<String> names = tabs.keys(); names.hasNext(); ) {
            String name = names.next();
            JSONArray rows = tabs.getJSONArray(name);
            int width = rows.length() == 0 ? 1 : Math.max(1, rows.getJSONArray(0).length());
            JSONObject grid = new JSONObject().put("rowCount", Math.max(rows.length(), 100))
                    .put("columnCount", name.equals("Progress") ? Math.max(width, 18) : width);
            Integer id = ids.get(name);
            if (id == null) {
                while (ids.containsValue(next)) next++;
                id = next++;
                ids.put(name, id);
                if (name.equals("Progress")) newProgress = id;
                requests.put(new JSONObject().put("addSheet", new JSONObject().put("properties",
                        new JSONObject().put("sheetId", (int) id).put("title", name)
                                .put("gridProperties", grid))));
            } else {
                requests.put(new JSONObject().put("updateSheetProperties", new JSONObject()
                        .put("properties", new JSONObject().put("sheetId", (int) id).put("gridProperties", grid))
                        .put("fields", "gridProperties(rowCount,columnCount)")));
            }
            JSONArray data = new JSONArray();
            for (int r = 0; r < rows.length(); r++) {
                JSONArray row = rows.getJSONArray(r);
                JSONArray values = new JSONArray();
                for (int c = 0; c < row.length(); c++) {
                    values.put(new JSONObject().put("userEnteredValue", cell(row.get(c))));
                }
                data.put(new JSONObject().put("values", values));
            }
            // Naming only the sheet clears every cell that the rows do not cover.
            requests.put(new JSONObject().put("updateCells", new JSONObject()
                    .put("range", new JSONObject().put("sheetId", (int) id))
                    .put("rows", data)
                    .put("fields", "userEnteredValue")));
        }
        if (newProgress != null) {
            requests.put(progressChart(newProgress, "Blood pressure (daily average)", 1, new int[] {1, 2}));
            requests.put(progressChart(newProgress, "Sugar (daily average, all times)", 19, new int[] {3}));
        }
        // A new spreadsheet starts with one empty tab that is not needed.
        if (ids.containsKey("Sheet1") && !tabs.has("Sheet1")) {
            requests.put(new JSONObject().put("deleteSheet",
                    new JSONObject().put("sheetId", (int) ids.get("Sheet1"))));
        }
        request("POST", SHEETS + encode(fileId) + ":batchUpdate", new JSONObject().put("requests", requests));
    }

    private static JSONObject chartColumn(int sheet, int column) throws JSONException {
        JSONObject range = new JSONObject().put("sheetId", sheet).put("startRowIndex", 0)
                .put("startColumnIndex", column).put("endColumnIndex", column + 1);
        return new JSONObject().put("sourceRange", new JSONObject().put("sources", new JSONArray().put(range)));
    }

    private static JSONObject progressChart(int sheet, String title, int row, int[] columns) throws JSONException {
        JSONArray series = new JSONArray();
        for (int column : columns) series.put(new JSONObject().put("series", chartColumn(sheet, column))
                .put("targetAxis", "LEFT_AXIS"));
        JSONObject basic = new JSONObject().put("chartType", "LINE").put("legendPosition", "BOTTOM_LEGEND")
                .put("headerCount", 1).put("domains", new JSONArray().put(new JSONObject()
                        .put("domain", chartColumn(sheet, 0)))).put("series", series);
        JSONObject anchor = new JSONObject().put("sheetId", sheet).put("rowIndex", row).put("columnIndex", 7);
        JSONObject position = new JSONObject().put("overlayPosition", new JSONObject().put("anchorCell", anchor)
                .put("widthPixels", 600).put("heightPixels", 320));
        return new JSONObject().put("addChart", new JSONObject().put("chart", new JSONObject()
                .put("spec", new JSONObject().put("title", title).put("basicChart", basic))
                .put("position", position)));
    }

    private static JSONObject cell(Object value) throws JSONException {
        if (value instanceof Boolean) return new JSONObject().put("boolValue", value);
        if (value instanceof Number) return new JSONObject().put("numberValue", value);
        return new JSONObject().put("stringValue", String.valueOf(value));
    }

    /** The real network. Only ever called with the Google addresses above. */
    static Response https(String method, String url, String token, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(60_000);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        try {
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code < 400 ? connection.getInputStream() : connection.getErrorStream();
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            if (stream != null) {
                try (InputStream in = stream) {
                    byte[] buffer = new byte[8192];
                    int n;
                    while ((n = in.read(buffer)) > 0) result.write(buffer, 0, n);
                }
            }
            return new Response(code, new String(result.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }
}
