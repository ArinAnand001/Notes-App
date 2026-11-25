package com.anand.notes;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONObject;

import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The app's own 4-digit PIN. Only a salted PBKDF2 hash is stored, never the PIN. After 5 wrong
 * tries the PIN pad waits 30 seconds, and each further wrong try doubles the wait (up to 30
 * minutes), so a 4-digit PIN can't simply be guessed.
 */
final class Pin {
    private static final String PREFS = "pin";
    private static final int ITERATIONS = 60000;
    private static final int FREE_TRIES = 5;
    private static final long FIRST_WAIT_MS = 30000;
    private static final long MAX_WAIT_MS = 30 * 60000;

    private Pin() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean valid(String pin) {
        return pin != null && pin.matches("^[0-9]{4}$");
    }

    static boolean has(Context c) {
        return prefs(c).getString("hash", null) != null;
    }

    static synchronized void set(Context c, String pin) {
        if (!valid(pin)) throw new IllegalArgumentException("The PIN must be 4 digits.");
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        prefs(c).edit()
                .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
                .putInt("fails", 0)
                .putLong("until", 0)
                .commit();
    }

    static synchronized void clear(Context c) {
        prefs(c).edit().clear().commit();
    }

    /** Seconds until the next try is allowed (0 = now). */
    static synchronized long waitSeconds(Context c) {
        long until = prefs(c).getLong("until", 0);
        long now = System.currentTimeMillis();
        // A clock set backwards shouldn't make the wait endless.
        if (until - now > MAX_WAIT_MS) until = now + MAX_WAIT_MS;
        return until > now ? (until - now + 999) / 1000 : 0;
    }

    /** Checks a PIN. Result: {ok:true} or {ok:false, left: tries before a wait, wait: seconds}. */
    static synchronized JSONObject check(Context c, String pin) {
        long wait = waitSeconds(c);
        if (wait > 0) return Events.obj("ok", false, "wait", wait, "left", 0);
        SharedPreferences p = prefs(c);
        String salt = p.getString("salt", null), stored = p.getString("hash", null);
        if (salt == null || stored == null) return Events.obj("ok", false, "error", "No PIN is set.");
        boolean ok = valid(pin) && MessageDigest.isEqual(
                Base64.decode(stored, Base64.NO_WRAP), hash(pin, Base64.decode(salt, Base64.NO_WRAP)));
        if (ok) {
            p.edit().putInt("fails", 0).putLong("until", 0).commit();
            return Events.obj("ok", true);
        }
        int fails = p.getInt("fails", 0) + 1;
        long waitMs = 0;
        if (fails >= FREE_TRIES) {
            waitMs = Math.min(MAX_WAIT_MS, FIRST_WAIT_MS << Math.min(10, fails - FREE_TRIES));
        }
        p.edit().putInt("fails", fails).putLong("until", waitMs > 0 ? System.currentTimeMillis() + waitMs : 0).commit();
        return Events.obj("ok", false, "left", Math.max(0, FREE_TRIES - fails), "wait", (waitMs + 999) / 1000);
    }

    private static byte[] hash(String pin, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("PIN hashing isn't available", e);
        }
    }
}
