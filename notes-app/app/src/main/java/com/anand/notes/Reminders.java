package com.anand.notes;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/**
 * Note reminders as alarms on this phone. The screen sends the full list of upcoming reminders
 * whenever notes change (including reminders set on other devices and synced here); alarms
 * that are no longer in the list are cancelled. The list is kept so alarms come back after a
 * restart.
 */
final class Reminders {
    static final String CHANNEL = "reminders";
    static final String ACTION = "com.anand.notes.REMIND";
    private static final String PREFS = "reminders";

    private Reminders() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void ensureChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Note reminders", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Reminders you set on your notes");
        nm.createNotificationChannel(ch);
    }

    /** Replaces the scheduled reminders with `list` ([{id, at, title, text}]). */
    static synchronized void set(Context c, JSONArray list) {
        SharedPreferences p = prefs(c);
        Set<String> old = new HashSet<>(p.getStringSet("ids", new HashSet<>()));
        Set<String> now = new HashSet<>();
        JSONObject byId = new JSONObject();
        long limit = System.currentTimeMillis() - 60000;
        for (int i = 0; i < list.length(); i++) {
            JSONObject r = list.optJSONObject(i);
            if (r == null || !Media.validId(r.optString("id")) || r.optLong("at") < limit) continue;
            now.add(r.optString("id"));
            try {
                byId.put(r.optString("id"), r);
            } catch (JSONException ignored) {
                // id is a plain string
            }
        }
        for (String id : old) if (!now.contains(id)) cancel(c, id);
        for (String id : now) {
            JSONObject r = byId.optJSONObject(id);
            if (r != null) schedule(c, id, r.optLong("at"), r.optString("title"), r.optString("text"));
        }
        p.edit().putStringSet("ids", now).putString("list", byId.toString()).apply();
    }

    /** After a restart or a permission change. */
    static synchronized void rescheduleAll(Context c) {
        try {
            JSONObject byId = new JSONObject(prefs(c).getString("list", "{}"));
            JSONArray arr = new JSONArray();
            for (java.util.Iterator<String> it = byId.keys(); it.hasNext(); ) arr.put(byId.optJSONObject(it.next()));
            set(c, arr);
        } catch (JSONException ignored) {
            // nothing stored
        }
    }

    private static PendingIntent intent(Context c, String id, String title, String text, int flags) {
        Intent i = new Intent(c, ReminderReceiver.class).setAction(ACTION)
                .putExtra("id", id).putExtra("title", title).putExtra("text", text);
        return PendingIntent.getBroadcast(c, id.hashCode(), i, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(Context c, String id, long at, String title, String text) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = intent(c, id, title, text, PendingIntent.FLAG_UPDATE_CURRENT);
        long when = Math.max(at, System.currentTimeMillis() + 1000);
        if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
    }

    private static void cancel(Context c, String id) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = intent(c, id, "", "", PendingIntent.FLAG_NO_CREATE);
        if (am != null && pi != null) {
            am.cancel(pi);
            pi.cancel();
        }
    }

    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = c.getSystemService(AlarmManager.class);
        return am != null && am.canScheduleExactAlarms();
    }

    /** Removes one fired reminder from the stored list. */
    static synchronized void fired(Context c, String id) {
        SharedPreferences p = prefs(c);
        Set<String> ids = new HashSet<>(p.getStringSet("ids", new HashSet<>()));
        ids.remove(id);
        try {
            JSONObject byId = new JSONObject(p.getString("list", "{}"));
            byId.remove(id);
            p.edit().putStringSet("ids", ids).putString("list", byId.toString()).apply();
        } catch (JSONException ignored) {
            p.edit().putStringSet("ids", ids).apply();
        }
    }
}
