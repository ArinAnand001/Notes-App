package com.anand.notes;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Backup files: one .zip with notes-backup.json (all notes and labels) plus media/<id> for every
 * image and file. Restoring copies the media into the signed-in account and queues it for upload.
 */
final class Backup {
    static final String JSON_NAME = "notes-backup.json";
    private static final long MAX_JSON = 100L * 1024 * 1024;

    private Backup() {}

    /** Writes the backup. Returns how many media files couldn't be included. */
    static int write(Context c, String uid, String json, Uri dest) throws IOException {
        JSONObject data;
        try {
            data = new JSONObject(json);
        } catch (JSONException e) {
            throw new IOException("The backup data is damaged.");
        }
        Map<String, Boolean> ids = new LinkedHashMap<>();
        JSONArray notes = data.optJSONArray("notes");
        if (notes != null) {
            for (int i = 0; i < notes.length(); i++) {
                JSONObject n = notes.optJSONObject(i);
                JSONObject media = n == null ? null : n.optJSONObject("media");
                if (media == null) continue;
                for (Iterator<String> it = media.keys(); it.hasNext(); ) {
                    String id = it.next();
                    if (Media.validId(id)) ids.put(id, true);
                }
            }
        }
        int missing = 0;
        OutputStream raw = c.getContentResolver().openOutputStream(dest, "w");
        if (raw == null) throw new IOException("Couldn't create the backup file.");
        try (ZipOutputStream zip = new ZipOutputStream(raw)) {
            zip.putNextEntry(new ZipEntry(JSON_NAME));
            zip.write(json.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String id : ids.keySet()) {
                File f = Media.file(c, uid, id);
                if (f == null) continue;
                if (!f.isFile()) {
                    try {
                        MediaSync.downloadNow(c, uid, id);
                    } catch (Exception ignored) {
                        // counted as missing below
                    }
                }
                if (!f.isFile()) {
                    missing++;
                    continue;
                }
                zip.putNextEntry(new ZipEntry("media/" + id));
                try (InputStream in = new FileInputStream(f)) {
                    Http.copy(in, zip);
                }
                zip.closeEntry();
            }
        }
        return missing;
    }

    /** Reads a backup into the signed-in account's media folder. Returns the backup's JSON. */
    static JSONObject read(Context c, String uid, Uri src) throws IOException {
        JSONObject data = null;
        Map<String, String> mimes = new LinkedHashMap<>();
        InputStream raw = c.getContentResolver().openInputStream(src);
        if (raw == null) throw new IOException("Couldn't open the backup file.");
        try (ZipInputStream zip = new ZipInputStream(raw)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (JSON_NAME.equals(name)) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    byte[] buf = new byte[65536];
                    long total = 0;
                    int n;
                    while ((n = zip.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_JSON) throw new IOException("The backup is too large.");
                        b.write(buf, 0, n);
                    }
                    try {
                        data = new JSONObject(b.toString("UTF-8"));
                    } catch (JSONException x) {
                        throw new IOException("That isn't a backup from this app.");
                    }
                    collectMimes(data, mimes);
                } else if (name.startsWith("media/") && Media.validId(name.substring(6))) {
                    String id = name.substring(6);
                    File f = Media.file(c, uid, id);
                    if (f == null || f.isFile()) continue;
                    long total = 0;
                    try (OutputStream o = new FileOutputStream(f)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = zip.read(buf)) > 0) {
                            total += n;
                            if (total > Media.MAX_FILE) throw new IOException("A file in the backup is too large.");
                            o.write(buf, 0, n);
                        }
                    }
                    String mime = mimes.containsKey(id) ? mimes.get(id) : Media.sniff(f);
                    MediaSync.queueUpload(c, uid, id, mime);
                }
                // anything else in the zip is ignored
            }
        }
        if (data == null) throw new IOException("That isn't a backup from this app.");
        return data;
    }

    private static void collectMimes(JSONObject data, Map<String, String> out) {
        JSONArray notes = data.optJSONArray("notes");
        if (notes == null) return;
        for (int i = 0; i < notes.length(); i++) {
            JSONObject n = notes.optJSONObject(i);
            JSONObject media = n == null ? null : n.optJSONObject("media");
            if (media == null) continue;
            for (Iterator<String> it = media.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject m = media.optJSONObject(id);
                if (m != null && Media.validId(id)) out.put(id, m.optString("mime", "application/octet-stream"));
            }
        }
    }
}
