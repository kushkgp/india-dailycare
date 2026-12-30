package com.example.dailycare;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.dailycare.core.FamilyLink;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Sharing records with family. The person sharing gives one Google account view-only access to
 * their sheet. The person viewing picks that sheet once, and the app keeps a copy to show.
 */
final class Family {
    private Family() {}

    static final class Member {
        final String id;
        final String name;
        /** The Google account on this phone that was given access. */
        final String account;

        Member(String id, String name, String account) {
            this.id = id;
            this.name = name;
            this.account = account;
        }
    }

    /** One person who can see this phone's records. */
    static final class Viewer {
        final String permissionId;
        final String email;

        Viewer(String permissionId, String email) {
            this.permissionId = permissionId;
            this.email = email;
        }
    }

    static SharedPreferences store(Context c) {
        return c.getSharedPreferences("family", Context.MODE_PRIVATE);
    }

    // ---------- People whose records are shown on this phone ----------

    static List<Member> members(Context c) {
        List<Member> out = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(store(c).getString("members", "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject m = list.getJSONObject(i);
                out.add(new Member(m.getString("id"), m.getString("name"), m.getString("account")));
            }
        } catch (JSONException e) {
            // Written only by saveMembers, so this does not happen.
        }
        return out;
    }

    private static void saveMembers(Context c, List<Member> members) throws JSONException {
        JSONArray list = new JSONArray();
        for (Member m : members) {
            list.put(new JSONObject().put("id", m.id).put("name", m.name).put("account", m.account));
        }
        store(c).edit().putString("members", list.toString()).commit();
    }

    private static File cache(Context c, String id) {
        return new File(c.getFilesDir(), "family-" + id + ".json");
    }

    /** The copy from the last successful update, or null. */
    static JSONObject cached(Context c, String id) {
        try {
            return new JSONObject(new String(Files.readAllBytes(cache(c, id).toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private static void keep(Context c, String id, JSONObject tabs) throws IOException {
        File temporary = new File(c.getFilesDir(), "family-" + id + ".tmp");
        Files.write(temporary.toPath(), tabs.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(temporary.toPath(), cache(c, id).toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Adds someone once their sheet has been picked. The token comes from that sign-in. */
    static void add(Context c, FamilyLink.Invite invite, String name, String token)
            throws IOException, JSONException {
        DriveSheets drive = new DriveSheets(Drive.transport, token);
        String account = drive.email();
        JSONObject tabs = drive.read(invite.fileId);
        Records.from(tabs);
        keep(c, invite.fileId, tabs);
        List<Member> members = members(c);
        members.removeIf(m -> m.id.equals(invite.fileId));
        members.add(new Member(invite.fileId, name, account));
        saveMembers(c, members);
    }

    static void remove(Context c, String id) {
        List<Member> members = members(c);
        members.removeIf(m -> m.id.equals(id));
        try {
            saveMembers(c, members);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        cache(c, id).delete();
    }

    /** The owner has stopped sharing, or deleted the sheet. */
    static final class NoAccess extends IOException {
        NoAccess() {
            super("No access");
        }
    }

    /** Fetches the latest records. Not for the main thread. */
    static JSONObject refresh(Context c, Member m) throws IOException, JSONException {
        String token = Drive.tokens.get(c, m.account);
        try {
            JSONObject tabs;
            try {
                tabs = new DriveSheets(Drive.transport, token).read(m.id);
            } catch (DriveSheets.ApiException e) {
                if (e.code != 401) throw e;
                GoogleAuth.forget(c, token);
                tabs = new DriveSheets(Drive.transport, Drive.tokens.get(c, m.account)).read(m.id);
            }
            Records.from(tabs);
            keep(c, m.id, tabs);
            return tabs;
        } catch (DriveSheets.ApiException e) {
            String body = String.valueOf(e.getMessage());
            boolean refused = e.code == 403 && body.contains("PERMISSION_DENIED")
                    && !body.contains("SERVICE_DISABLED");
            if (e.code != 404 && !refused) throw e;
            // Their records should not stay on this phone once they stop sharing.
            cache(c, m.id).delete();
            throw new NoAccess();
        }
    }

    static String explain(Exception e) {
        if (e instanceof NoAccess) {
            return "You can no longer open these records. Ask them to share again.";
        }
        if (e instanceof GoogleAuth.SignInNeeded) {
            return "Google needs you to sign in again. Add them again with their message.";
        }
        if (e instanceof JSONException) return "That sheet does not hold Daily Care records.";
        if (e instanceof DriveSheets.ApiException) return Drive.explain(e);
        return "No connection to Google Drive.";
    }

    // ---------- Sharing this phone's records ----------

    /** Saves, then lets this email view the sheet. Returns null or a message. Not for the main thread. */
    static String share(Context c, String email) throws IOException, JSONException {
        String problem = Drive.save(c, false);
        if (problem != null) return problem;
        return Drive.withDrive(c, drive -> {
            String id = Drive.sheet(c, drive);
            if (id == null) return "Save your records to Drive first.";
            try {
                drive.share(id, email);
            } catch (DriveSheets.ApiException e) {
                if (e.code != 400 && e.code != 403) throw e;
                return "Google could not share with that address. Check that it is their Google account.";
            }
            Drive.config(c).edit().putBoolean("shared", true).apply();
            return null;
        });
    }

    static List<Viewer> viewers(Context c) throws IOException, JSONException {
        return Drive.withDrive(c, drive -> {
            List<Viewer> out = new ArrayList<>();
            String id = Drive.sheet(c, drive);
            if (id == null) return out;
            JSONArray list = drive.permissions(id);
            for (int i = 0; i < list.length(); i++) {
                JSONObject p = list.getJSONObject(i);
                if ("owner".equals(p.optString("role"))) continue;
                out.add(new Viewer(p.getString("id"), p.optString("emailAddress", "Someone with the link")));
            }
            Drive.config(c).edit().putBoolean("shared", !out.isEmpty()).apply();
            return out;
        });
    }

    static void stopSharing(Context c, String permissionId) throws IOException, JSONException {
        Drive.withDrive(c, drive -> {
            String id = Drive.sheet(c, drive);
            if (id != null) drive.unshare(id, permissionId);
            return null;
        });
    }
}
