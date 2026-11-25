package com.anand.notes;

import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Everything the screen (assets/www) can ask Android to do. Methods taking a `cb` answer later
 * through MainActivity.callback(cb, json); the rest answer immediately or return nothing.
 * Only pages from the app's own assets can call these (MainActivity never loads other pages).
 */
final class Bridge {
    private final MainActivity a;

    Bridge(MainActivity a) {
        this.a = a;
    }

    private static JSONObject parse(String json) {
        try {
            return json == null || json.isEmpty() ? new JSONObject() : new JSONObject(json);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    // ------------------------------------------------------------------ app & account

    @JavascriptInterface
    public String info() {
        boolean night = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return Events.obj(
                "appName", BuildConfig.APP_NAME,
                "versionName", BuildConfig.VERSION_NAME,
                "versionCode", BuildConfig.VERSION_CODE,
                "package", a.getPackageName(),
                "sha1", MainActivity.signingSha1(a),
                "repo", BuildConfig.REPO,
                "supabaseUrl", Config.url(),
                "supabaseKey", Config.key(),
                "googleClientId", Config.webClientId(),
                "night", night,
                "online", a.isOnline(),
                "lockEnabled", Lock.enabled(a),
                "lockAfter", Lock.after(a),
                "lockMethod", Lock.method(a),
                "lockBio", Lock.biometric(a),
                "hideRecents", Lock.hideRecents(a),
                "locked", a.isLocked(),
                "guestActive", Auth.isGuest(a)).toString();
    }

    @JavascriptInterface
    public String session() {
        JSONObject u = Auth.user(a);
        return u == null ? "" : u.toString();
    }

    @JavascriptInterface
    public void signIn(String cb) {
        a.runOnUiThread(() -> Auth.signIn(a, a.mainExec, new Auth.Done() {
            @Override
            public void ok(JSONObject user) {
                MediaSync.schedule(a);
                a.callback(cb, Events.obj("user", user));
            }

            @Override
            public void fail(String code, String message) {
                a.callback(cb, "cancelled".equals(code) ? Events.obj("cancelled", true) : Events.error(message, code));
            }
        }));
    }

    @JavascriptInterface
    public void signOut(String cb) {
        String uid = Auth.uid(a);
        a.runOnUiThread(() -> {
            Auth.signOut(a, a.mainExec);
            a.io.execute(() -> {
                if (uid != null) {
                    MediaSync.forget(a, uid);
                    Media.deleteAll(a, uid);
                }
                Reminders.set(a, new JSONArray());
                a.callback(cb, Events.obj("ok", true));
            });
        });
    }

    // ------------------------------------------------------------------ guest mode

    @JavascriptInterface
    public void guestStart(String cb) {
        a.io.execute(() -> a.callback(cb, Events.obj("user", Auth.startGuest(a))));
    }

    /** Back to the sign-in screen; the guest's notes stay on this phone for next time. */
    @JavascriptInterface
    public void leaveGuest(String cb) {
        a.io.execute(() -> {
            Auth.leaveGuest(a);
            Reminders.set(a, new JSONArray());
            a.callback(cb, Events.obj("ok", true));
        });
    }

    /** Deletes the guest's files and identity from this phone. */
    @JavascriptInterface
    public void deleteGuest(String cb) {
        a.io.execute(() -> {
            if (Auth.hasGuestId(a)) Media.deleteAll(a, Auth.guestId(a));
            Auth.resetGuest(a);
            if (Auth.googleUser(a) == null) Reminders.set(a, new JSONArray());
            a.callback(cb, Events.obj("ok", true));
        });
    }

    /** After Google sign-in: moves the guest's files into the account (then they upload). */
    @JavascriptInterface
    public void adoptGuest(String cb, String json) {
        JSONObject mimes = parse(json).optJSONObject("media");
        a.io.execute(() -> {
            JSONObject me = Auth.googleUser(a);
            if (me == null || !Auth.hasGuestId(a)) {
                a.callback(cb, Events.error("Sign in with Google first.", "auth"));
                return;
            }
            int moved = Media.adopt(a, Auth.guestId(a), me.optString("id"), mimes);
            Auth.resetGuest(a);
            MediaSync.schedule(a);
            a.callback(cb, Events.obj("ok", true, "files", moved));
        });
    }

    @JavascriptInterface
    public void token(String cb, String force) {
        a.io.execute(() -> {
            try {
                String t = Auth.token(a, "true".equals(force));
                a.callback(cb, Events.obj("token", t, "expiresAt", Auth.expiresAtMillis(a)));
            } catch (Auth.AuthException e) {
                a.callback(cb, Events.error(e.getMessage(), e.code));
            }
        });
    }

    @JavascriptInterface
    public void deleteAccount(String cb) {
        a.io.execute(() -> {
            String uid = Auth.uid(a);
            try {
                if (uid == null) throw new Auth.AuthException("auth", "Not signed in.");
                String t = Auth.token(a, false);
                MediaSync.deleteAllCloud(a, uid, t);
                Http.Response r = Http.json("POST", Config.url() + "/rest/v1/rpc/delete_my_account", Config.headers(t), new JSONObject());
                if (!r.ok()) throw new java.io.IOException(r.message());
                MediaSync.forget(a, uid);
                Media.deleteAll(a, uid);
                Reminders.set(a, new JSONArray());
                a.runOnUiThread(() -> Auth.signOut(a, a.mainExec));
                a.callback(cb, Events.obj("ok", true));
            } catch (Auth.AuthException e) {
                a.callback(cb, Events.error(e.getMessage(), e.code));
            } catch (Exception e) {
                a.callback(cb, Events.error("Couldn't delete everything: " + e.getMessage() + ". Check your connection and try again.", "network"));
            }
        });
    }

    // ------------------------------------------------------------------ images and files

    @JavascriptInterface
    public void pickImages(String cb) {
        a.pickImages(cb);
    }

    @JavascriptInterface
    public void pickFiles(String cb) {
        a.pickFiles(cb);
    }

    @JavascriptInterface
    public void mediaEnsure(String json) {
        try {
            MediaSync.ensure(a, new JSONArray(json));
        } catch (JSONException ignored) {
            // bad input from the page: nothing to do
        }
    }

    @JavascriptInterface
    public void mediaDelete(String json) {
        String uid = Auth.uid(a);
        if (uid == null) return;
        JSONObject o = parse(json);
        JSONArray ids = o.optJSONArray("ids");
        if (ids == null) return;
        List<String> list = new ArrayList<>();
        for (int i = 0; i < ids.length(); i++) list.add(ids.optString(i));
        boolean cloud = o.optBoolean("cloud", false);
        a.io.execute(() -> MediaSync.queueDelete(a, uid, list, cloud));
    }

    @JavascriptInterface
    public void mediaCleanup(String cb, String json) {
        JSONArray used = parse(json).optJSONArray("used");
        Set<String> set = new HashSet<>();
        if (used != null) for (int i = 0; i < used.length(); i++) set.add(used.optString(i));
        a.io.execute(() -> {
            try {
                a.callback(cb, MediaSync.cleanup(a, set));
            } catch (Auth.AuthException e) {
                a.callback(cb, Events.error(e.getMessage(), e.code));
            } catch (Exception e) {
                a.callback(cb, Events.error(e.getMessage(), "network"));
            }
        });
    }

    @JavascriptInterface
    public void openFile(String cb, String json) {
        a.openFile(cb, parse(json));
    }

    @JavascriptInterface
    public void shareNote(String cb, String json) {
        a.share(cb, parse(json));
    }

    @JavascriptInterface
    public void printNote(String cb, String json) {
        JSONObject o = parse(json);
        a.runOnUiThread(() -> {
            try {
                Printer.print(a, o.optString("title", "Note"), o.optString("html", ""));
                a.callback(cb, Events.obj("ok", true));
            } catch (Exception e) {
                a.callback(cb, Events.error("Printing isn't available on this phone.", "print"));
            }
        });
    }

    @JavascriptInterface
    public void exportBackup(String cb, String json) {
        a.exportBackup(cb, json);
    }

    @JavascriptInterface
    public void importBackup(String cb) {
        a.importBackup(cb);
    }

    @JavascriptInterface
    public void storage(String cb) {
        a.io.execute(() -> {
            String uid = Auth.uid(a);
            long[] u = Media.usage(a, uid);
            a.callback(cb, Events.obj("localBytes", u[0], "localFiles", u[1],
                    "pending", uid == null ? 0 : MediaSync.pendingUploads(a, uid)));
        });
    }

    @JavascriptInterface
    public void clearCache(String cb) {
        a.io.execute(() -> a.callback(cb, Events.obj("freed", MediaSync.clearLocal(a, Auth.uid(a)))));
    }

    // ------------------------------------------------------------------ reminders

    @JavascriptInterface
    public void setReminders(String json) {
        try {
            JSONArray list = new JSONArray(json);
            a.io.execute(() -> Reminders.set(a, list));
        } catch (JSONException ignored) {
            // bad input from the page
        }
    }

    @JavascriptInterface
    public void notifications(String cb) {
        a.requestNotifications(cb);
    }

    @JavascriptInterface
    public String alarmInfo() {
        NotificationManager nm = a.getSystemService(NotificationManager.class);
        return Events.obj("exact", Reminders.canExact(a), "notifications", nm == null || nm.areNotificationsEnabled()).toString();
    }

    @JavascriptInterface
    public void openAlarmSettings() {
        a.runOnUiThread(a::openAlarmSettings);
    }

    // ------------------------------------------------------------------ lock

    @JavascriptInterface
    public String lockInfo() {
        return Events.obj("available", Lock.available(a), "enabled", Lock.enabled(a), "method", Lock.method(a),
                "bio", Lock.biometric(a), "hasPin", Pin.has(a), "wait", Pin.waitSeconds(a)).toString();
    }

    @JavascriptInterface
    public void setPin(String cb, String pin) {
        a.io.execute(() -> {
            if (!Pin.valid(pin)) {
                a.callback(cb, Events.error("The PIN must be 4 digits.", "pin"));
                return;
            }
            Pin.set(a, pin);
            a.callback(cb, Events.obj("ok", true));
        });
    }

    @JavascriptInterface
    public void verifyPin(String cb, String pin) {
        a.io.execute(() -> {
            JSONObject r = Pin.check(a, pin);
            if (r.optBoolean("ok")) a.markUnlocked();
            a.callback(cb, r);
        });
    }

    /** "Forgot PIN": prove it's the owner with the phone's screen lock ("device") or the Google account ("google"). */
    @JavascriptInterface
    public void verifyOwner(String cb, String mode) {
        if ("google".equals(mode)) {
            a.runOnUiThread(() -> Auth.verifyGoogle(a, a.mainExec, new Auth.Done() {
                @Override
                public void ok(JSONObject user) {
                    a.markUnlocked();
                    a.callback(cb, Events.obj("ok", true));
                }

                @Override
                public void fail(String code, String message) {
                    a.callback(cb, Events.error(message.isEmpty() ? "Not confirmed" : message, code));
                }
            }));
        } else {
            a.unlock(cb, "Confirm it's you");
        }
    }

    @JavascriptInterface
    public void unlock(String cb, String reason) {
        a.unlock(cb, reason);
    }

    @JavascriptInterface
    public void setLock(String json) {
        JSONObject o = parse(json);
        Lock.save(a, o.optBoolean("enabled", false), o.optLong("after", 0), o.optBoolean("hideRecents", false),
                o.optString("method", "device"), o.optBoolean("bio", false));
        a.runOnUiThread(a::applySecure);
    }

    // ------------------------------------------------------------------ small things

    @JavascriptInterface
    public void checkUpdate(String cb) {
        a.io.execute(() -> {
            String repo = BuildConfig.REPO;
            if (repo == null || !repo.contains("/")) {
                a.callback(cb, Events.error("Updates aren't set up for this build.", "update"));
                return;
            }
            String base = "https://github.com/" + repo + "/releases/latest/download/";
            try {
                Http.Response r = Http.get(base + "version.json", null);
                if (!r.ok()) throw new java.io.IOException("HTTP " + r.code);
                JSONObject v = new JSONObject(r.body);
                a.callback(cb, Events.obj("versionCode", v.optInt("versionCode"), "versionName", v.optString("versionName"),
                        "url", base + v.optString("apk", "app.apk")));
            } catch (Exception e) {
                a.callback(cb, Events.error("Couldn't check for updates. (Updates need a public GitHub repository.)", "update"));
            }
        });
    }

    @JavascriptInterface
    public void setTheme(String json) {
        JSONObject o = parse(json);
        a.runOnUiThread(() -> a.applyTheme(o.optBoolean("dark", true), o.optString("bg", "#0C0911")));
    }

    @JavascriptInterface
    public void ready() {
        a.runOnUiThread(a::onWebReady);
    }

    @JavascriptInterface
    public void exit() {
        a.runOnUiThread(() -> a.moveTaskToBack(true));
    }

    @JavascriptInterface
    public void haptic() {
        a.runOnUiThread(a::haptic);
    }

    @JavascriptInterface
    public void openUrl(String url) {
        a.runOnUiThread(() -> a.openExternal(url));
    }

    @JavascriptInterface
    public void copyText(String text) {
        a.runOnUiThread(() -> {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(BuildConfig.APP_NAME, text));
        });
    }
}
