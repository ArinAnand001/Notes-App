package com.anand.notes;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

import java.util.concurrent.Executor;

/**
 * App lock: fingerprint/face, or the phone's PIN, pattern or password, through Android's own
 * system prompt (the app never sees any of it). Android 8–9 use the lock-screen confirmation.
 */
final class Lock {
    interface Result {
        void done(boolean ok, String code, String message);
    }

    interface Launcher {
        void launch(Intent confirm);
    }

    private static final String PREFS = "lock";

    private Lock() {}

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return prefs(c).getBoolean("enabled", false);
    }

    static long after(Context c) {
        return prefs(c).getLong("after", 0);
    }

    static boolean hideRecents(Context c) {
        return prefs(c).getBoolean("hide", false);
    }

    /** "pin" = the app's own 4-digit PIN, "device" = fingerprint/face or the phone's screen lock. */
    static String method(Context c) {
        return prefs(c).getString("method", "device");
    }

    /** With a PIN: may fingerprint/face (or the screen lock) also unlock? */
    static boolean biometric(Context c) {
        return prefs(c).getBoolean("bio", false);
    }

    static void save(Context c, boolean enabled, long after, boolean hide, String method, boolean bio) {
        String m = "pin".equals(method) ? "pin" : "device";
        // A PIN lock without a PIN would lock the user out; fall back to off.
        if (enabled && m.equals("pin") && !Pin.has(c)) enabled = false;
        if (!enabled || !m.equals("pin")) Pin.clear(c);
        prefs(c).edit().putBoolean("enabled", enabled).putLong("after", Math.max(0, after)).putBoolean("hide", hide)
                .putString("method", m).putBoolean("bio", bio && m.equals("pin")).commit();
    }

    static void disable(Context c) {
        Pin.clear(c);
        prefs(c).edit().putBoolean("enabled", false).putString("method", "device").putBoolean("bio", false).commit();
    }

    static boolean available(Context c) {
        KeyguardManager km = c.getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceSecure();
    }

    static void prompt(Context c, String title, Executor main, Launcher legacy, Result result) {
        if (!available(c)) {
            result.done(false, "no-lock", "Set up a screen lock on this phone first.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(c)
                    .setTitle(title)
                    .setSubtitle("Use your fingerprint, face or screen lock");
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else {
                b.setDeviceCredentialAllowed(true);
            }
            b.build().authenticate(new CancellationSignal(), main, new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                    result.done(true, "", "");
                }

                @Override
                public void onAuthenticationError(int code, CharSequence msg) {
                    boolean cancelled = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                            || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED;
                    result.done(false, cancelled ? "cancelled" : "error", msg == null ? "" : msg.toString());
                }
            });
            return;
        }
        KeyguardManager km = c.getSystemService(KeyguardManager.class);
        Intent i = km == null ? null : km.createConfirmDeviceCredentialIntent(title, "Confirm it's you");
        if (i == null) result.done(true, "", "");
        else legacy.launch(i);
    }
}
