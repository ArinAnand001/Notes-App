package com.anand.notes;

import android.Manifest;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The app's single screen: a WebView showing assets/www/index.html (served from
 * https://appassets.androidplatform.net so it runs in a normal secure web origin), plus the
 * Android features it needs through Bridge.
 */
public class MainActivity extends ComponentActivity implements Events.Sink {
    static final String HOST = "appassets.androidplatform.net";

    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newFixedThreadPool(3);
    Executor mainExec;

    private WebView web;
    private FrameLayout root;
    private boolean webReady;
    private String pendingOpen;

    private ActivityResultLauncher<PickVisualMediaRequest> imagePicker;
    private ActivityResultLauncher<String[]> filePicker;
    private ActivityResultLauncher<String> backupCreator;
    private ActivityResultLauncher<String[]> backupOpener;
    private ActivityResultLauncher<String> notificationPermission;
    private ActivityResultLauncher<Intent> confirmCredential;
    private String imageCb, fileCb, exportCb, importCb, notifyCb, unlockCb;
    private String exportJson;

    private ConnectivityManager.NetworkCallback networkCallback;
    private volatile boolean online = true;
    private boolean locked;
    private long stoppedAt;
    private boolean external;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mainExec = ContextCompat.getMainExecutor(this);
        Events.set(this);
        Reminders.ensureChannel(this);
        registerLaunchers();
        locked = Lock.enabled(this);
        applySecure();

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        applyTheme(night, night ? "#0C0911" : "#FAF7FD");
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(sys.left, sys.top, sys.right, Math.max(sys.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 33) s.setAlgorithmicDarkeningAllowed(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.addJavascriptInterface(new Bridge(this), "NotesNative");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return serve(request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (HOST.equals(u.getHost())) return false;
                openExternal(u.toString());
                return true;
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webReady) emit("back", null);
                else moveTaskToBack(true);
            }
        });

        watchNetwork();
        handleIntent(getIntent());
        web.loadUrl(Config.ORIGIN + "/www/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (stoppedAt > 0 && !external && Lock.enabled(this)
                && SystemClock.elapsedRealtime() - stoppedAt >= Lock.after(this)) {
            locked = true;
            emit("lock", null);
        }
        if (stoppedAt > 0) emit("resume", null);
        external = false;
        stoppedAt = 0;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) stoppedAt = SystemClock.elapsedRealtime();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        boolean night = (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        emit("night", Events.obj("night", night));
    }

    @Override
    protected void onDestroy() {
        Events.clear(this);
        if (networkCallback != null) {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            try {
                if (cm != null) cm.unregisterNetworkCallback(networkCallback);
            } catch (Exception ignored) {
                // already unregistered
            }
        }
        if (web != null) {
            web.removeJavascriptInterface("NotesNative");
            web.destroy();
        }
        io.shutdown();
        super.onDestroy();
    }

    void onWebReady() {
        webReady = true;
        if (pendingOpen != null) {
            emit("open-note", Events.obj("id", pendingOpen));
            pendingOpen = null;
        }
        MediaSync.schedule(this);
    }

    private void handleIntent(Intent i) {
        String id = i == null ? null : i.getStringExtra("note");
        if (!Media.validId(id)) return;
        if (webReady) emit("open-note", Events.obj("id", id));
        else pendingOpen = id;
    }

    /** The next stop/start is our own picker or share screen, so it shouldn't trigger the app lock. */
    void expectExternal() {
        external = true;
    }

    boolean isLocked() {
        return locked;
    }

    void markUnlocked() {
        locked = false;
    }

    boolean isOnline() {
        return online;
    }

    // ------------------------------------------------------------------ talking to the page

    @Override
    public void emit(String name, JSONObject data) {
        String js = "window.Native&&Native._event(" + JSONObject.quote(name) + "," + JSONObject.quote(data == null ? "{}" : data.toString()) + ")";
        main.post(() -> {
            if (web != null) web.evaluateJavascript(js, null);
        });
    }

    void callback(String cb, JSONObject data) {
        if (cb == null) return;
        String js = "window.Native&&Native._cb(" + JSONObject.quote(cb) + "," + JSONObject.quote(data == null ? "{}" : data.toString()) + ")";
        main.post(() -> {
            if (web != null) web.evaluateJavascript(js, null);
        });
    }

    /** Serves the app's own pages (assets/www) and the signed-in user's media files. */
    WebResourceResponse serve(WebResourceRequest req) {
        Uri u = req.getUrl();
        if (!"https".equals(u.getScheme()) || !HOST.equals(u.getHost())) return null;
        String path = u.getPath() == null ? "" : u.getPath();
        try {
            if (path.startsWith("/www/")) {
                String name = path.substring(5);
                if (name.contains("..") || name.isEmpty()) return notFound();
                InputStream in = getAssets().open("www/" + name);
                return response(mimeFor(name), in);
            }
            if (path.startsWith("/media/")) {
                String uid = Auth.uid(this);
                File f = Media.file(this, uid, path.substring(7));
                if (f == null || !f.isFile()) return notFound();
                return response(Media.sniff(f), new FileInputStream(f));
            }
        } catch (IOException e) {
            return notFound();
        }
        return notFound();
    }

    private static WebResourceResponse response(String mime, InputStream in) {
        Map<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-cache");
        h.put("X-Content-Type-Options", "nosniff");
        return new WebResourceResponse(mime, mime.startsWith("text/") || mime.contains("javascript") ? "UTF-8" : null, 200, "OK", h, in);
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", new HashMap<>(), null);
    }

    private static String mimeFor(String name) {
        if (name.endsWith(".html")) return "text/html";
        if (name.endsWith(".js")) return "application/javascript";
        if (name.endsWith(".css")) return "text/css";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    // ------------------------------------------------------------------ look & feel

    void applyTheme(boolean dark, String bg) {
        int color;
        try {
            color = Color.parseColor(bg);
        } catch (Exception e) {
            color = dark ? 0xFF0C0911 : 0xFFFAF7FD;
        }
        getWindow().getDecorView().setBackgroundColor(color);
        if (root != null) root.setBackgroundColor(color);
        if (web != null) web.setBackgroundColor(color);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(!dark);
        bars.setAppearanceLightNavigationBars(!dark);
    }

    void applySecure() {
        if (Lock.hideRecents(this)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    void haptic() {
        if (web != null) web.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
    }

    void openExternal(String url) {
        if (url == null) return;
        Uri u = Uri.parse(url);
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.US);
        if (!scheme.equals("https") && !scheme.equals("http") && !scheme.equals("mailto") && !scheme.equals("tel")) return;
        try {
            expectExternal();
            startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            external = false;
        }
    }

    void openAlarmSettings() {
        Intent i;
        if (Build.VERSION.SDK_INT >= 31) {
            i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()));
        } else {
            i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        }
        try {
            expectExternal();
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            external = false;
        }
    }

    // ------------------------------------------------------------------ network

    private void watchNetwork() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return;
        Network active = cm.getActiveNetwork();
        NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
        online = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                online = true;
                emit("network", Events.obj("online", true));
                MediaSync.schedule(MainActivity.this);
            }

            @Override
            public void onLost(Network network) {
                ConnectivityManager c = getSystemService(ConnectivityManager.class);
                online = c != null && c.getActiveNetwork() != null;
                if (!online) emit("network", Events.obj("online", false));
            }
        };
        try {
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception e) {
            networkCallback = null;
        }
    }

    // ------------------------------------------------------------------ pickers and system screens

    private void registerLaunchers() {
        imagePicker = registerForActivityResult(new ActivityResultContracts.PickMultipleVisualMedia(20), uris -> {
            String cb = imageCb;
            imageCb = null;
            importPicked(cb, uris, true);
        });
        filePicker = registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
            String cb = fileCb;
            fileCb = null;
            importPicked(cb, uris, false);
        });
        backupCreator = registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), uri -> {
            String cb = exportCb, json = exportJson;
            exportCb = null;
            exportJson = null;
            if (uri == null || json == null) {
                callback(cb, Events.obj("cancelled", true));
                return;
            }
            io.execute(() -> {
                try {
                    String uid = Auth.uid(this);
                    if (uid == null) throw new IOException("Not signed in.");
                    int missing = Backup.write(this, uid, json, uri);
                    callback(cb, Events.obj("ok", true, "missing", missing));
                } catch (Exception e) {
                    callback(cb, Events.error("Backup failed: " + e.getMessage(), "backup"));
                }
            });
        });
        backupOpener = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            String cb = importCb;
            importCb = null;
            if (uri == null) {
                callback(cb, Events.obj("cancelled", true));
                return;
            }
            io.execute(() -> {
                try {
                    String uid = Auth.uid(this);
                    if (uid == null) throw new IOException("Not signed in.");
                    JSONObject data = Backup.read(this, uid, uri);
                    callback(cb, Events.obj("data", data));
                } catch (Exception e) {
                    callback(cb, Events.error(e.getMessage(), "backup"));
                }
            });
        });
        notificationPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            String cb = notifyCb;
            notifyCb = null;
            callback(cb, Events.obj("granted", Boolean.TRUE.equals(granted)));
        });
        confirmCredential = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            String cb = unlockCb;
            unlockCb = null;
            if (result.getResultCode() == RESULT_OK) {
                locked = false;
                callback(cb, Events.obj("ok", true));
            } else {
                callback(cb, Events.error("Not unlocked", "cancelled"));
            }
        });
    }

    void pickImages(String cb) {
        runOnUiThread(() -> {
            if (imageCb != null) callback(imageCb, Events.obj("cancelled", true));
            imageCb = cb;
            expectExternal();
            imagePicker.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        });
    }

    void pickFiles(String cb) {
        runOnUiThread(() -> {
            if (fileCb != null) callback(fileCb, Events.obj("cancelled", true));
            fileCb = cb;
            expectExternal();
            filePicker.launch(new String[]{"*/*"});
        });
    }

    private void importPicked(String cb, List<Uri> uris, boolean images) {
        if (uris == null || uris.isEmpty()) {
            callback(cb, Events.obj("cancelled", true));
            return;
        }
        io.execute(() -> {
            String uid = Auth.uid(this);
            if (uid == null) {
                callback(cb, Events.error("Sign in first.", "auth"));
                return;
            }
            JSONArray items = new JSONArray();
            String skipped = null;
            for (Uri u : uris) {
                try {
                    JSONObject m = images ? Media.importImage(this, uid, u) : Media.importFile(this, uid, u);
                    MediaSync.queueUpload(this, uid, m.getString("id"), m.getString("mime"));
                    items.put(m);
                } catch (Exception e) {
                    skipped = e.getMessage();
                }
            }
            callback(cb, Events.obj("items", items, "skipped", skipped));
        });
    }

    void exportBackup(String cb, String json) {
        runOnUiThread(() -> {
            exportCb = cb;
            exportJson = json;
            expectExternal();
            backupCreator.launch("Notes-backup-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".zip");
        });
    }

    void importBackup(String cb) {
        runOnUiThread(() -> {
            importCb = cb;
            expectExternal();
            backupOpener.launch(new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
        });
    }

    void requestNotifications(String cb) {
        runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= 33
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifyCb = cb;
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
            NotificationManager nm = getSystemService(NotificationManager.class);
            callback(cb, Events.obj("granted", nm == null || nm.areNotificationsEnabled()));
        });
    }

    void unlock(String cb, String reason) {
        runOnUiThread(() -> Lock.prompt(this, reason == null || reason.isEmpty() ? "Unlock " + BuildConfig.APP_NAME : reason, mainExec,
                intent -> {
                    unlockCb = cb;
                    expectExternal();
                    confirmCredential.launch(intent);
                },
                (ok, code, message) -> {
                    if (ok) {
                        locked = false;
                        callback(cb, Events.obj("ok", true));
                    } else {
                        callback(cb, Events.error(message.isEmpty() ? "Not unlocked" : message, code));
                    }
                }));
    }

    /** Opens an attached file in another app (downloading it first if needed). */
    void openFile(String cb, JSONObject o) {
        io.execute(() -> {
            try {
                String uid = Auth.uid(this);
                String id = o.optString("id");
                File f = Media.file(this, uid, id);
                if (f == null) throw new IOException("This file isn't available.");
                if (!f.isFile() && !MediaSync.downloadNow(this, uid, id)) throw new IOException("Couldn't download the file.");
                File copy = exportCopy("open", f, o.optString("name", "file"), true);
                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", copy);
                String mime = o.optString("mime", "*/*");
                Intent view = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, mime.isEmpty() ? "*/*" : mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> {
                    try {
                        expectExternal();
                        startActivity(Intent.createChooser(view, "Open with"));
                        callback(cb, Events.obj("ok", true));
                    } catch (ActivityNotFoundException e) {
                        external = false;
                        callback(cb, Events.error("No app on this phone can open this kind of file.", "noapp"));
                    }
                });
            } catch (Exception e) {
                callback(cb, Events.error(e.getMessage(), "file"));
            }
        });
    }

    /** Shares a note's text, with its images and files attached. */
    void share(String cb, JSONObject o) {
        io.execute(() -> {
            try {
                String uid = Auth.uid(this);
                ArrayList<Uri> uris = new ArrayList<>();
                JSONArray media = o.optJSONArray("media");
                boolean allImages = true;
                boolean clear = true;
                if (media != null && uid != null) {
                    for (int i = 0; i < media.length(); i++) {
                        JSONObject m = media.optJSONObject(i);
                        if (m == null) continue;
                        String id = m.optString("id");
                        File f = Media.file(this, uid, id);
                        if (f == null) continue;
                        try {
                            if (!f.isFile() && !MediaSync.downloadNow(this, uid, id)) continue;
                        } catch (Exception e) {
                            continue;
                        }
                        File copy = exportCopy("share", f, m.optString("name", "file"), clear);
                        clear = false;
                        uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", copy));
                        if (!"image".equals(m.optString("kind"))) allImages = false;
                    }
                }
                String title = o.optString("title", "");
                String text = o.optString("text", "");
                Intent send;
                if (uris.isEmpty()) {
                    send = new Intent(Intent.ACTION_SEND).setType("text/plain");
                } else if (uris.size() == 1) {
                    send = new Intent(Intent.ACTION_SEND).setType(allImages ? "image/*" : "*/*").putExtra(Intent.EXTRA_STREAM, uris.get(0));
                } else {
                    send = new Intent(Intent.ACTION_SEND_MULTIPLE).setType(allImages ? "image/*" : "*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                }
                if (!text.isEmpty()) send.putExtra(Intent.EXTRA_TEXT, text);
                if (!title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title);
                if (!uris.isEmpty()) {
                    ClipData clip = ClipData.newRawUri(title, uris.get(0));
                    for (int i = 1; i < uris.size(); i++) clip.addItem(new ClipData.Item(uris.get(i)));
                    send.setClipData(clip);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
                runOnUiThread(() -> {
                    try {
                        expectExternal();
                        startActivity(Intent.createChooser(send, "Share note"));
                        callback(cb, Events.obj("ok", true));
                    } catch (ActivityNotFoundException e) {
                        external = false;
                        callback(cb, Events.error("No app on this phone can share this.", "noapp"));
                    }
                });
            } catch (Exception e) {
                callback(cb, Events.error(e.getMessage(), "share"));
            }
        });
    }

    /** Copies a media file to cache/<folder>/<its real name> so other apps see a proper file name. */
    private File exportCopy(String folder, File src, String name, boolean clear) throws IOException {
        File dir = new File(getCacheDir(), folder);
        if (clear) {
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't prepare the file.");
        String safe = Media.safeName(name);
        File out = new File(dir, safe);
        for (int n = 2; out.exists(); n++) out = new File(dir, n + "-" + safe);
        try (InputStream in = new FileInputStream(src); OutputStream os = new FileOutputStream(out)) {
            Http.copy(in, os);
        }
        return out;
    }

    // ------------------------------------------------------------------ signing certificate

    /** SHA-1 of the certificate this APK is signed with (what Google Cloud asks for). */
    static String signingSha1(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null) return "";
                sigs = pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
                if (sigs != null && sigs.length > 1 && !pi.signingInfo.hasMultipleSigners()) {
                    sigs = new Signature[]{sigs[sigs.length - 1]};
                }
            } else {
                @SuppressWarnings("deprecation")
                PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
                @SuppressWarnings("deprecation")
                Signature[] old = pi.signatures;
                sigs = old;
            }
            if (sigs == null || sigs.length == 0) return "";
            byte[] d = MessageDigest.getInstance("SHA-1").digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < d.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format(Locale.US, "%02X", d[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
