package com.example.dailycare.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Checks what the user pastes, and talks to their Google script. */
public final class DriveLink {
    private DriveLink() {}

    private static final Pattern FOLDER_LINK = Pattern.compile("/folders/([A-Za-z0-9_-]{10,})");
    private static final Pattern BARE_ID = Pattern.compile("[A-Za-z0-9_-]{15,}");
    private static final Pattern SCRIPT_URL = Pattern.compile(
            "https://script\\.google\\.com/(a/macros/[A-Za-z0-9.-]+|macros)/s/[A-Za-z0-9_-]+/exec");
    private static final String KEY_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";

    /** Takes a folder link or a bare folder id. Returns null if it is neither. */
    public static String folderId(String input) {
        if (input == null) return null;
        String text = input.trim();
        Matcher link = FOLDER_LINK.matcher(text);
        if (text.startsWith("https://drive.google.com/") && link.find()) return link.group(1);
        return BARE_ID.matcher(text).matches() ? text : null;
    }

    /** Records are only ever sent to a Google script address. */
    public static boolean validScriptUrl(String url) {
        return url != null && SCRIPT_URL.matcher(url.trim()).matches();
    }

    public static boolean validKey(String key) {
        return key != null && key.matches("[A-Za-z0-9]{24,64}");
    }

    public static String newKey() {
        SecureRandom random = new SecureRandom();
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < 32; i++) key.append(KEY_CHARS.charAt(random.nextInt(KEY_CHARS.length())));
        return key.toString();
    }

    /** Google answers a POST with a redirect to the result, so follow it by hand. */
    public static String post(String address, String body) throws IOException {
        URL url = new URL(address);
        HttpURLConnection connection = open(url);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
        for (int hop = 0; hop < 5; hop++) {
            int code = connection.getResponseCode();
            if (code < 300 || code >= 400) break;
            URL next = new URL(url, connection.getHeaderField("Location"));
            if ("https".equals(url.getProtocol()) && !"https".equals(next.getProtocol())) {
                throw new IOException("Unsafe redirect");
            }
            connection.disconnect();
            url = next;
            connection = open(url);
        }
        int code = connection.getResponseCode();
        if (code != 200) throw new IOException("Server answered " + code);
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) result.write(buffer, 0, n);
            return new String(result.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(URL url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(60_000);
        return connection;
    }
}
