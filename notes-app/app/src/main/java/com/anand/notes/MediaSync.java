package com.anand.notes;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Moves images and files between this phone and the user's private cloud folder
 * (storage bucket "note-media", path <user id>/<media id>).
 * Uploads and deletions wait in a queue that survives restarts and runs again as soon as the
 * phone is online (WorkManager), even if the app is closed. Downloads happen on demand.
 */
final class MediaSync {
    private static final String PREFS = "media_queue";
    private static final ExecutorService downloads = Executors.newFixedThreadPool(2);
    private static final Set<String> inFlight = Collections.synchronizedSet(new HashSet<>());

    private MediaSync() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static synchronized JSONObject queue(Context c) {
        try {
            return new JSONObject(prefs(c).getString("q", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static synchronized void saveQueue(Context c, JSONObject q) {
        prefs(c).edit().putString("q", q.toString()).commit();
    }

    private static synchronized void edit(Context c, String section, String key, Object value) {
        JSONObject q = queue(c);
        try {
            JSONObject s = q.optJSONObject(section);
            if (s == null) {
                s = new JSONObject();
                q.put(section, s);
            }
            if (value == null) s.remove(key);
            else s.put(key, value);
        } catch (JSONException ignored) {
            // keys are plain strings
        }
        saveQueue(c, q);
    }

    /** Queues a new local file for upload. */
    static void queueUpload(Context c, String uid, String id, String mime) {
        if (Auth.isGuestUid(c, uid)) return;          // guests' files stay on this phone
        edit(c, "up", uid + "/" + id, mime == null ? "application/octet-stream" : mime);
        schedule(c);
    }

    /** Queues cloud deletion (and deletes the local copy now). */
    static void queueDelete(Context c, String uid, List<String> ids, boolean cloud) {
        for (String id : ids) {
            if (!Media.validId(id)) continue;
            File f = Media.file(c, uid, id);
            if (f != null) //noinspection ResultOfMethodCallIgnored
                f.delete();
            edit(c, "up", uid + "/" + id, null);
            if (cloud && !Auth.isGuestUid(c, uid)) edit(c, "del", uid + "/" + id, System.currentTimeMillis());
        }
        if (cloud && !Auth.isGuestUid(c, uid)) schedule(c);
    }

    static int pendingUploads(Context c, String uid) {
        JSONObject up = queue(c).optJSONObject("up");
        if (up == null) return 0;
        int n = 0;
        for (Iterator<String> it = up.keys(); it.hasNext(); ) if (it.next().startsWith(uid + "/")) n++;
        return n;
    }

    static boolean isPendingUpload(Context c, String uid, String id) {
        JSONObject up = queue(c).optJSONObject("up");
        return up != null && up.has(uid + "/" + id);
    }

    /** Forgets queued work for an account that signed out on this phone. */
    static void forget(Context c, String uid) {
        JSONObject q = queue(c);
        for (String sec : new String[]{"up", "del"}) {
            JSONObject s = q.optJSONObject(sec);
            if (s == null) continue;
            List<String> drop = new ArrayList<>();
            for (Iterator<String> it = s.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.startsWith(uid + "/")) drop.add(k);
            }
            for (String k : drop) s.remove(k);
        }
        saveQueue(c, q);
    }

    static void schedule(Context c) {
        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(MediaWorker.class)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build();
        WorkManager.getInstance(c.getApplicationContext()).enqueueUniqueWork("media-sync", ExistingWorkPolicy.REPLACE, req);
    }

    /**
     * Uploads and deletes everything queued for the signed-in account.
     * Returns true when the queue is empty, false when it should be retried later.
     */
    static synchronized boolean process(Context c) {
        JSONObject me = Auth.googleUser(c);
        String uid = me == null ? null : me.optString("id", null);
        if (uid == null || !Config.configured()) return true;
        String token;
        try {
            token = Auth.token(c, false);
        } catch (Auth.AuthException e) {
            return !"network".equals(e.code) && !"server".equals(e.code);
        }
        boolean done = true;
        JSONObject q = queue(c);
        JSONObject up = q.optJSONObject("up");
        if (up != null) {
            List<String> keys = new ArrayList<>();
            for (Iterator<String> it = up.keys(); it.hasNext(); ) keys.add(it.next());
            for (String key : keys) {
                if (!key.startsWith(uid + "/")) continue;
                String id = key.substring(uid.length() + 1);
                File f = Media.file(c, uid, id);
                if (f == null || !f.isFile()) {
                    edit(c, "up", key, null);
                    continue;
                }
                try {
                    Http.Response r = Http.upload(Config.objectUrl(uid, id), Config.headers(token), f, up.optString(key));
                    if (tokenRejected(r)) {
                        token = Auth.token(c, true);
                        r = Http.upload(Config.objectUrl(uid, id), Config.headers(token), f, up.optString(key));
                    }
                    if (r.ok() || r.code == 409) {
                        edit(c, "up", key, null);
                        Events.emit("media-uploaded", Events.obj("id", id));
                    } else if (r.code == 413) {
                        edit(c, "up", key, null);          // too large for the plan; keep it on this phone only
                    } else {
                        done = false;
                    }
                } catch (IOException | Auth.AuthException e) {
                    done = false;
                    break;                                    // offline: try again later
                }
            }
        }
        JSONObject del = q.optJSONObject("del");
        if (del != null) {
            List<String> keys = new ArrayList<>();
            for (Iterator<String> it = del.keys(); it.hasNext(); ) keys.add(it.next());
            for (String key : keys) {
                if (!key.startsWith(uid + "/")) continue;
                String id = key.substring(uid.length() + 1);
                try {
                    Http.Response r = Http.send("DELETE", Config.objectUrl(uid, id), Config.headers(token), null, null);
                    if (r.ok() || r.code == 404 || r.code == 400) edit(c, "del", key, null);
                    else done = false;
                } catch (IOException e) {
                    done = false;
                    break;
                }
            }
        }
        return done;
    }

    /** Downloads images that aren't on this phone yet; tells the screen when each one arrives. */
    static void ensure(Context c, JSONArray ids) {
        String uid = Auth.uid(c);
        if (uid == null || ids == null || Auth.isGuestUid(c, uid)) return;
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            if (!Media.validId(id) || Media.has(c, uid, id) || !inFlight.add(uid + "/" + id)) continue;
            downloads.execute(() -> {
                boolean ok = false;
                try {
                    ok = downloadNow(c, uid, id);
                } catch (Exception ignored) {
                    // offline: the screen asks again later
                } finally {
                    inFlight.remove(uid + "/" + id);
                }
                Events.emit("media", Events.obj("id", id, "ok", ok));
            });
        }
    }

    /** Downloads one file (blocking). */
    static boolean downloadNow(Context c, String uid, String id) throws IOException, Auth.AuthException {
        File f = Media.file(c, uid, id);
        if (f == null) return false;
        if (f.isFile() && f.length() > 0) return true;
        String token = Auth.token(c, false);
        Http.Response r = Http.download(Config.authenticatedObjectUrl(uid, id), Config.headers(token), f, Media.MAX_FILE);
        if (tokenRejected(r)) {
            token = Auth.token(c, true);
            r = Http.download(Config.authenticatedObjectUrl(uid, id), Config.headers(token), f, Media.MAX_FILE);
        }
        return r.ok();
    }

    /** Lists the user's cloud files: [{name, size, created_at}]. */
    static JSONArray listCloud(Context c, String uid, String token) throws IOException {
        JSONArray all = new JSONArray();
        for (int offset = 0; ; offset += 1000) {
            JSONObject body = Events.obj("prefix", uid, "limit", 1000, "offset", offset,
                    "sortBy", Events.obj("column", "name", "order", "asc"));
            Http.Response r = Http.json("POST", Config.url() + "/storage/v1/object/list/" + Config.BUCKET, Config.headers(token), body);
            if (!r.ok()) throw new IOException("Couldn't list your cloud files (" + r.message() + ")");
            JSONArray page;
            try {
                page = new JSONArray(r.body);
            } catch (JSONException e) {
                throw new IOException("Unexpected answer from cloud storage");
            }
            for (int i = 0; i < page.length(); i++) all.put(page.optJSONObject(i));
            if (page.length() < 1000) break;
        }
        return all;
    }

    /**
     * Deletes cloud and local files that no note uses any more (older than a day, so files
     * added on another phone moments ago are never touched). Returns {removed, bytes}.
     */
    static JSONObject cleanup(Context c, Set<String> used) throws IOException, Auth.AuthException {
        String uid = Auth.uid(c);
        if (uid == null) throw new Auth.AuthException("auth", "Not signed in.");
        String token = Auth.token(c, false);
        JSONArray list = listCloud(c, uid, token);
        long cutoff = System.currentTimeMillis() - 24L * 3600 * 1000;
        int removed = 0;
        long bytes = 0;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) continue;
            String name = o.optString("name");
            if (!Media.validId(name) || used.contains(name)) continue;
            long created = parseTime(o.optString("created_at", ""));
            if (created > cutoff) continue;
            Http.Response r = Http.send("DELETE", Config.objectUrl(uid, name), Config.headers(token), null, null);
            if (r.ok() || r.code == 404) {
                removed++;
                JSONObject meta = o.optJSONObject("metadata");
                if (meta != null) bytes += meta.optLong("size", 0);
            }
        }
        File[] local = Media.dir(c, uid).listFiles();
        if (local != null) {
            for (File f : local) {
                String name = f.getName();
                if (!Media.validId(name) || used.contains(name) || isPendingUpload(c, uid, name)) continue;
                if (f.lastModified() > cutoff) continue;
                bytes += f.length();
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        return Events.obj("removed", removed, "bytes", bytes);
    }

    /** Deletes every cloud file of the signed-in user (used when deleting the account). */
    static void deleteAllCloud(Context c, String uid, String token) throws IOException {
        JSONArray list = listCloud(c, uid, token);
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            String name = o == null ? "" : o.optString("name");
            if (!Media.validId(name)) continue;
            Http.Response r = Http.send("DELETE", Config.objectUrl(uid, name), Config.headers(token), null, null);
            if (!r.ok() && r.code != 404) throw new IOException("Couldn't delete a file (" + r.message() + ")");
        }
    }

    /** Removes local copies that are safely in the cloud. Returns bytes freed. */
    static long clearLocal(Context c, String uid) {
        long freed = 0;
        File[] list = uid == null ? null : Media.dir(c, uid).listFiles();
        if (list == null) return 0;
        for (File f : list) {
            if (!Media.validId(f.getName()) || isPendingUpload(c, uid, f.getName())) continue;
            long len = f.length();
            if (f.delete()) freed += len;
        }
        return freed;
    }

    /** Storage reports an expired or invalid sign-in as 401, or as 400/403 mentioning the token. */
    private static boolean tokenRejected(Http.Response r) {
        if (r.code == 401) return true;
        if (r.code != 400 && r.code != 403) return false;
        String b = r.body.toLowerCase(java.util.Locale.US);
        return b.contains("jwt") || b.contains("exp") || b.contains("token");
    }

    private static long parseTime(String iso) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(iso.length() >= 19 ? iso.substring(0, 19) : iso);
            return d == null ? 0 : d.getTime();
        } catch (Exception e) {
            return 0;
        }
    }
}
