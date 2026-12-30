package com.example.dailycare.core;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The link and message one family member sends another to share their records. */
public final class FamilyLink {
    private FamilyLink() {}

    public static final String PAGE = "https://kushkgp.github.io/india-dailycare/family.html";
    private static final int NAME_LIMIT = 40;

    public static final class Invite {
        public final String fileId;
        public final String name;

        Invite(String fileId, String name) {
            this.fileId = fileId;
            this.name = name;
        }
    }

    // The details sit after '#' on the web page, so they are not sent to the web server.
    private static final Pattern OURS = Pattern.compile("(?:family\\.html#|dailycare://family\\?)([^\\s\"<>]+)");
    private static final Pattern SHEET =
            Pattern.compile("docs\\.google\\.com/spreadsheets/(?:u/\\d+/)?d/([A-Za-z0-9_-]+)");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{5,200}");

    public static String link(String fileId, String name) {
        return PAGE + "#s=" + fileId + "&n=" + encode(shorten(name));
    }

    public static String message(String name, String email, String fileId) {
        return "I'm sharing my Daily Care health records with you (view only).\n\n"
                + "1. Install the Daily Care app. Ask me if you don't have it.\n"
                + "2. Tap this link on your phone, then \"Open in Daily Care\":\n"
                + link(fileId, name) + "\n"
                + "(Or open the app, tap Family, and paste this whole message.)\n"
                + "3. Choose the Google account " + email + " and select \"Daily Care data\".";
    }

    /** Finds an invitation anywhere in pasted text: our link, or a link to the Google Sheet. */
    public static Invite parse(String text) {
        if (text == null) return null;
        Matcher ours = OURS.matcher(text);
        if (ours.find()) {
            String id = null;
            String name = "";
            for (String pair : ours.group(1).split("&")) {
                if (pair.startsWith("s=")) id = pair.substring(2);
                if (pair.startsWith("n=")) name = shorten(decode(pair.substring(2)));
            }
            return id != null && ID.matcher(id).matches() ? new Invite(id, name) : null;
        }
        Matcher sheet = SHEET.matcher(text);
        if (sheet.find() && ID.matcher(sheet.group(1)).matches()) return new Invite(sheet.group(1), "");
        return null;
    }

    public static boolean isFolderLink(String text) {
        return text != null && text.contains("drive.google.com/drive/") && text.contains("/folders/");
    }

    private static String shorten(String name) {
        String clean = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        return clean.length() > NAME_LIMIT ? clean.substring(0, NAME_LIMIT).trim() : clean;
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
