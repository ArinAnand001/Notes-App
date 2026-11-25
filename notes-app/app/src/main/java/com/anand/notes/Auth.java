package com.anand.notes;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.CancellationSignal;

import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.GetCredentialInterruptedException;
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Google sign-in with Android's Credential Manager (the system "Sign in with Google" sheet with
 * its account picker), exchanged for a Supabase session. Google is asked only for the user's
 * identity (name, email, photo). The session is kept encrypted (SecureStore) and refreshed
 * automatically; every cloud request carries the user's own access token.
 */
final class Auth {
    interface Done {
        void ok(JSONObject user);

        void fail(String code, String message);
    }

    /** code: "auth" = must sign in again, "network" = offline, "config" = app/cloud not set up. */
    static final class AuthException extends Exception {
        final String code;

        AuthException(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    private static final String KEY = "session";
    private static final ExecutorService net = Executors.newSingleThreadExecutor();
    private static JSONObject session;      // {access_token, refresh_token, expires_at (s), user{id,email,name,photo}}

    private Auth() {}

    // ------------------------------------------------------------------ session

    private static synchronized JSONObject load(Context c) {
        if (session == null) {
            String s = SecureStore.get(c, KEY);
            if (s != null) {
                try {
                    session = new JSONObject(s);
                } catch (JSONException e) {
                    session = null;
                }
            }
        }
        return session;
    }

    private static synchronized void save(Context c, JSONObject s) {
        session = s;
        SecureStore.put(c, KEY, s == null ? null : s.toString());
    }

    /** The Google-signed-in user ({id, email, name, photo}), or null. */
    static JSONObject googleUser(Context c) {
        JSONObject s = load(c);
        return s == null ? null : s.optJSONObject("user");
    }

    /** The current user: the Google account if signed in, otherwise the guest (if in guest mode), or null. */
    static JSONObject user(Context c) {
        JSONObject g = googleUser(c);
        if (g != null) return g;
        return guestActive(c) ? guestUser(c) : null;
    }

    static String uid(Context c) {
        JSONObject u = user(c);
        return u == null ? null : u.optString("id", null);
    }

    // ------------------------------------------------------------------ guest mode
    //
    // A guest has a random id kept on this phone only. Their notes and files never leave the
    // phone and are gone if the app is uninstalled. The guest id survives switching to a Google
    // account, so the guest's notes can be moved into that account (or kept for later).

    private static SharedPreferences guestPrefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("guest", Context.MODE_PRIVATE);
    }

    static synchronized String guestId(Context c) {
        SharedPreferences p = guestPrefs(c);
        String id = p.getString("id", null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            p.edit().putString("id", id).commit();
        }
        return id;
    }

    static boolean hasGuestId(Context c) {
        return guestPrefs(c).getString("id", null) != null;
    }

    static boolean guestActive(Context c) {
        return guestPrefs(c).getBoolean("active", false);
    }

    static boolean isGuest(Context c) {
        return googleUser(c) == null && guestActive(c);
    }

    static boolean isGuestUid(Context c, String uid) {
        return uid != null && uid.equals(guestPrefs(c).getString("id", null));
    }

    static JSONObject guestUser(Context c) {
        return Events.obj("id", guestId(c), "email", "", "name", "Guest", "photo", "", "guest", true);
    }

    static JSONObject startGuest(Context c) {
        guestId(c);
        guestPrefs(c).edit().putBoolean("active", true).commit();
        return guestUser(c);
    }

    static void leaveGuest(Context c) {
        guestPrefs(c).edit().putBoolean("active", false).commit();
    }

    /** Forgets the guest completely (their files must be deleted separately). */
    static void resetGuest(Context c) {
        guestPrefs(c).edit().clear().commit();
    }

    // ------------------------------------------------------------------ sign in

    static void signIn(Activity activity, Executor main, Done done) {
        if (!Config.configured()) {
            done.fail("unconfigured", "This build isn't connected to a cloud project yet.");
            return;
        }
        final String rawNonce = randomNonce();
        GetSignInWithGoogleOption option = new GetSignInWithGoogleOption.Builder(Config.webClientId())
                .setNonce(sha256Hex(rawNonce))
                .build();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build();
        CredentialManager cm = CredentialManager.create(activity);
        cm.getCredentialAsync(activity, request, new CancellationSignal(), main,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        handleCredential(activity.getApplicationContext(), response, rawNonce, done);
                    }

                    @Override
                    public void onError(GetCredentialException e) {
                        String[] r = describe(e);
                        done.fail(r[0], r[1]);
                    }
                });
    }

    private static void handleCredential(Context c, GetCredentialResponse response, String rawNonce, Done done) {
        Credential cred = response.getCredential();
        if (!(cred instanceof CustomCredential)
                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(cred.getType())) {
            done.fail("unknown", "Google returned an unexpected kind of sign-in.");
            return;
        }
        final GoogleIdTokenCredential g;
        try {
            g = GoogleIdTokenCredential.createFrom(cred.getData());
        } catch (Exception e) {
            done.fail("unknown", "Google's sign-in response couldn't be read. Update Google Play services and try again.");
            return;
        }
        final String idToken = g.getIdToken();
        final String googleName = g.getDisplayName();
        final Uri pic = g.getProfilePictureUri();
        final String googlePhoto = pic == null ? null : pic.toString();
        final String googleEmail = g.getId();
        net.execute(() -> {
            try {
                JSONObject body = Events.obj("provider", "google", "id_token", idToken, "nonce", rawNonce);
                Http.Response r = Http.json("POST", Config.url() + "/auth/v1/token?grant_type=id_token", Config.headers(null), body);
                if (!r.ok()) {
                    done.fail("supabase", r.message());
                    return;
                }
                JSONObject s = sessionFrom(r.json(), googleName, googlePhoto, googleEmail);
                save(c, s);
                leaveGuest(c);
                done.ok(s.getJSONObject("user"));
            } catch (IOException e) {
                done.fail("network", "No internet connection.");
            } catch (Exception e) {
                done.fail("unknown", e.getMessage());
            }
        });
    }

    /**
     * Confirms the person holding the phone can pick the signed-in Google account (used when
     * they forget the app PIN). Nothing about the current session changes.
     */
    static void verifyGoogle(Activity activity, Executor main, Done done) {
        JSONObject me = googleUser(activity);
        if (me == null || !Config.configured()) {
            done.fail("unavailable", "This only works when you're signed in with Google.");
            return;
        }
        String expected = me.optString("email", "");
        GetSignInWithGoogleOption option = new GetSignInWithGoogleOption.Builder(Config.webClientId())
                .setNonce(sha256Hex(randomNonce()))
                .build();
        GetCredentialRequest request = new GetCredentialRequest.Builder().addCredentialOption(option).build();
        CredentialManager.create(activity).getCredentialAsync(activity, request, new CancellationSignal(), main,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        Credential cred = response.getCredential();
                        try {
                            GoogleIdTokenCredential g = GoogleIdTokenCredential.createFrom(cred.getData());
                            if (expected.equalsIgnoreCase(g.getId())) done.ok(me);
                            else done.fail("mismatch", "That's a different account. Choose " + expected + ".");
                        } catch (Exception e) {
                            done.fail("unknown", "Google's answer couldn't be read.");
                        }
                    }

                    @Override
                    public void onError(GetCredentialException e) {
                        String[] r = describe(e);
                        done.fail(r[0], r[1]);
                    }
                });
    }

    /** [code, message] for a Credential Manager error. */
    static String[] describe(GetCredentialException e) {
        String m = String.valueOf(e.getMessage());
        if (e instanceof GetCredentialCancellationException || m.contains("[16]")) return new String[]{"cancelled", ""};
        if (e instanceof NoCredentialException) return new String[]{"no-account", "No Google account found on this phone."};
        if (e instanceof GetCredentialProviderConfigurationException)
            return new String[]{"play", "Google Play services is missing or out of date."};
        if (e instanceof GetCredentialInterruptedException) return new String[]{"unknown", "Sign-in was interrupted. Try again."};
        if (m.contains("28444") || m.contains("Developer console") || m.contains("[10]") || m.contains("DEVELOPER_ERROR"))
            return new String[]{"config", "Google sign-in isn't set up for this app (package name or SHA-1)."};
        if (m.contains("7:") || m.toLowerCase().contains("network")) return new String[]{"network", "No internet connection."};
        return new String[]{"unknown", m};
    }

    private static JSONObject sessionFrom(JSONObject r, String name, String photo, String email) throws JSONException {
        JSONObject u = r.getJSONObject("user");
        JSONObject meta = u.optJSONObject("user_metadata");
        if (meta == null) meta = new JSONObject();
        JSONObject user = Events.obj(
                "id", u.getString("id"),
                "email", firstNonEmpty(u.optString("email", ""), email),
                "name", firstNonEmpty(name, meta.optString("full_name", ""), meta.optString("name", "")),
                "photo", firstNonEmpty(photo, meta.optString("avatar_url", ""), meta.optString("picture", "")));
        long expiresAt = r.optLong("expires_at", 0);
        if (expiresAt == 0) expiresAt = System.currentTimeMillis() / 1000 + r.optLong("expires_in", 3600);
        return Events.obj(
                "access_token", r.getString("access_token"),
                "refresh_token", r.getString("refresh_token"),
                "expires_at", expiresAt,
                "user", user);
    }

    private static String firstNonEmpty(String... v) {
        for (String s : v) if (s != null && !s.isEmpty() && !"null".equals(s)) return s;
        return "";
    }

    // ------------------------------------------------------------------ tokens

    /** A valid access token for the signed-in user, refreshed if it is about to expire. */
    static synchronized String token(Context c, boolean force) throws AuthException {
        JSONObject s = load(c);
        if (s == null) throw new AuthException(isGuest(c) ? "guest" : "auth", isGuest(c) ? "Guests don't sync." : "Not signed in.");
        long now = System.currentTimeMillis() / 1000;
        if (!force && s.optLong("expires_at", 0) - 90 > now) return s.optString("access_token");
        try {
            JSONObject body = Events.obj("refresh_token", s.optString("refresh_token"));
            Http.Response r = Http.json("POST", Config.url() + "/auth/v1/token?grant_type=refresh_token", Config.headers(null), body);
            if (r.code == 400 || r.code == 401 || r.code == 403) {
                save(c, null);
                Events.emit("session", Events.obj("expired", true));
                throw new AuthException("auth", "Your sign-in has expired. Sign in again to keep syncing.");
            }
            if (!r.ok()) throw new AuthException("server", "The sign-in service had a problem (" + r.code + ").");
            JSONObject u = s.optJSONObject("user");
            JSONObject fresh = sessionFrom(r.json(),
                    u == null ? "" : u.optString("name"), u == null ? "" : u.optString("photo"), u == null ? "" : u.optString("email"));
            save(c, fresh);
            return fresh.getString("access_token");
        } catch (UnknownHostException | SocketTimeoutException e) {
            throw new AuthException("network", "No internet connection.");
        } catch (IOException e) {
            throw new AuthException("network", "Network problem: " + e.getMessage());
        } catch (JSONException e) {
            throw new AuthException("server", "Unexpected answer from the sign-in service.");
        }
    }

    static long expiresAtMillis(Context c) {
        JSONObject s = load(c);
        return s == null ? 0 : s.optLong("expires_at", 0) * 1000;
    }

    // ------------------------------------------------------------------ sign out

    /** Ends the session here and in the cloud, and lets the account picker show all accounts next time. */
    static void signOut(Context c, Executor main) {
        JSONObject s = load(c);
        if (s != null) {
            String access = s.optString("access_token");
            net.execute(() -> {
                try {
                    Http.json("POST", Config.url() + "/auth/v1/logout?scope=local", Config.headers(access), new JSONObject());
                } catch (Exception ignored) {
                    // offline: the token simply expires
                }
            });
        }
        save(c, null);
        try {
            CredentialManager.create(c).clearCredentialStateAsync(new ClearCredentialStateRequest(), new CancellationSignal(), main,
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override
                        public void onResult(Void result) {
                        }

                        @Override
                        public void onError(ClearCredentialException e) {
                        }
                    });
        } catch (Exception ignored) {
            // Play services missing: nothing to clear
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String randomNonce() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return hex(b);
    }

    static String sha256Hex(String s) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }
}
