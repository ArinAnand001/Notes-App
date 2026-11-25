package com.anand.notes;

import java.util.HashMap;
import java.util.Map;

/**
 * Cloud settings, written into the app at build time from the GitHub repository variables
 * SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY and GOOGLE_WEB_CLIENT_ID (see README). None of these
 * are secrets: the publishable key only works together with a signed-in user's token, and the
 * database's row-level security decides what that user may see.
 */
final class Config {
    static final String BUCKET = "note-media";
    static final String ORIGIN = "https://appassets.androidplatform.net";

    private Config() {}

    static String url() {
        String u = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    static String key() {
        return BuildConfig.SUPABASE_KEY == null ? "" : BuildConfig.SUPABASE_KEY.trim();
    }

    static String webClientId() {
        return BuildConfig.GOOGLE_WEB_CLIENT_ID == null ? "" : BuildConfig.GOOGLE_WEB_CLIENT_ID.trim();
    }

    static boolean configured() {
        return url().startsWith("https://") && !key().isEmpty() && !webClientId().isEmpty();
    }

    /** Headers for a request made on behalf of the signed-in user. */
    static Map<String, String> headers(String token) {
        Map<String, String> h = new HashMap<>();
        h.put("apikey", key());
        if (token != null) h.put("Authorization", "Bearer " + token);
        return h;
    }

    static String objectUrl(String uid, String id) {
        return url() + "/storage/v1/object/" + BUCKET + "/" + uid + "/" + id;
    }

    static String authenticatedObjectUrl(String uid, String id) {
        return url() + "/storage/v1/object/authenticated/" + BUCKET + "/" + uid + "/" + id;
    }
}
