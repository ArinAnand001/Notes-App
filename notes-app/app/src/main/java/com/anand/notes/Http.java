package com.anand.notes;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Minimal HTTPS client (the platform's HttpURLConnection, no extra libraries). */
final class Http {
    static final class Response {
        final int code;
        final String body;

        Response(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }

        boolean ok() {
            return code >= 200 && code < 300;
        }

        JSONObject json() {
            try {
                return new JSONObject(body);
            } catch (JSONException e) {
                return new JSONObject();
            }
        }

        /** The most useful error text a Supabase service returned. */
        String message() {
            JSONObject j = json();
            for (String k : new String[]{"error_description", "msg", "message", "error"}) {
                String v = j.optString(k, "");
                if (!v.isEmpty()) return v;
            }
            return "HTTP " + code;
        }
    }

    private Http() {}

    private static HttpURLConnection open(String method, String url, Map<String, String> headers, int readTimeoutMs)
            throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(readTimeoutMs);
        c.setUseCaches(false);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "Notes-Android/" + BuildConfig.VERSION_NAME);
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        return c;
    }

    static Response send(String method, String url, Map<String, String> headers, String contentType, byte[] body)
            throws IOException {
        HttpURLConnection c = open(method, url, headers, 30000);
        try {
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", contentType);
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body);
                }
            }
            int code = c.getResponseCode();
            return new Response(code, readAll(code >= 400 ? c.getErrorStream() : c.getInputStream()));
        } finally {
            c.disconnect();
        }
    }

    static Response json(String method, String url, Map<String, String> headers, JSONObject body) throws IOException {
        return send(method, url, headers, "application/json", body == null ? null : body.toString().getBytes(StandardCharsets.UTF_8));
    }

    static Response get(String url, Map<String, String> headers) throws IOException {
        return send("GET", url, headers, null, null);
    }

    /** Streams a file up without loading it into memory. */
    static Response upload(String url, Map<String, String> headers, File file, String mime) throws IOException {
        HttpURLConnection c = open("POST", url, headers, 120000);
        try {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
            c.setRequestProperty("x-upsert", "true");
            c.setRequestProperty("cache-control", "max-age=3600");
            c.setFixedLengthStreamingMode(file.length());
            try (InputStream in = new FileInputStream(file); OutputStream o = c.getOutputStream()) {
                copy(in, o);
            }
            int code = c.getResponseCode();
            return new Response(code, readAll(code >= 400 ? c.getErrorStream() : c.getInputStream()));
        } finally {
            c.disconnect();
        }
    }

    /** Downloads to `dest` (via a temporary file, so a broken download never leaves half a file). */
    static Response download(String url, Map<String, String> headers, File dest, long maxBytes) throws IOException {
        HttpURLConnection c = open("GET", url, headers, 120000);
        c.setRequestProperty("Accept", "*/*");
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return new Response(code, readAll(c.getErrorStream()));
            File tmp = new File(dest.getPath() + ".part");
            File dir = dest.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't create " + dir);
            long total = 0;
            try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) throw new IOException("File is too large");
                    o.write(buf, 0, n);
                }
            } catch (IOException e) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                throw e;
            }
            if (!tmp.renameTo(dest)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                throw new IOException("Couldn't save the download");
            }
            return new Response(code, "");
        } finally {
            c.disconnect();
        }
    }

    static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            copy(s, b);
            return b.toString("UTF-8");
        }
    }

    static long copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            total += n;
        }
        return total;
    }
}
