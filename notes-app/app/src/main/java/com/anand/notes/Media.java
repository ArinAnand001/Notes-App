package com.anand.notes;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Images and files on this phone, one folder per account: files/media/<user id>/<media id>.
 * Photos are resized to at most 2048 px and compressed before they are stored or uploaded.
 */
final class Media {
    static final Pattern ID = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    static final long MAX_FILE = 50L * 1024 * 1024;     // Supabase free plan upload limit
    private static final int MAX_SIDE = 2048;
    private static final int JPEG_QUALITY = 82;

    private Media() {}

    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    static File dir(Context c, String uid) {
        File d = new File(new File(c.getFilesDir(), "media"), uid);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static File file(Context c, String uid, String id) {
        if (uid == null || !validId(id)) return null;
        return new File(dir(c, uid), id);
    }

    static boolean has(Context c, String uid, String id) {
        File f = file(c, uid, id);
        return f != null && f.isFile() && f.length() > 0;
    }

    /** Recognises common image types from their first bytes (for serving to the screen). */
    static String sniff(File f) {
        byte[] h = new byte[12];
        try (InputStream in = new FileInputStream(f)) {
            int n = in.read(h);
            if (n >= 3 && (h[0] & 0xff) == 0xFF && (h[1] & 0xff) == 0xD8) return "image/jpeg";
            if (n >= 8 && (h[0] & 0xff) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "image/png";
            if (n >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'E') return "image/webp";
            if (n >= 4 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F') return "image/gif";
            if (n >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F') return "application/pdf";
        } catch (IOException ignored) {
            // fall through
        }
        return "application/octet-stream";
    }

    // ------------------------------------------------------------------ importing

    /** Copies a picked photo into the app, resized and compressed. */
    static JSONObject importImage(Context c, String uid, Uri uri) throws IOException {
        ContentResolver cr = c.getContentResolver();
        String name = displayName(cr, uri, "photo");
        String type = cr.getType(uri);
        String id = UUID.randomUUID().toString();
        File out = file(c, uid, id);

        // Animated GIFs are kept as they are (if not huge).
        if ("image/gif".equals(type)) {
            long size = copy(cr, uri, out, 8L * 1024 * 1024);
            int[] wh = bounds(out);
            return describe(id, "image", name, "image/gif", size, wh[0], wh[1]);
        }

        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new IOException("This image format isn't supported.");
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = cr.openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, d);
        }
        if (bmp == null) throw new IOException("This image couldn't be read.");
        bmp = rotate(bmp, orientation(cr, uri));
        int w = bmp.getWidth(), h = bmp.getHeight();
        float scale = Math.min(1f, (float) MAX_SIDE / Math.max(w, h));
        if (scale < 1f) {
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.round(w * scale), Math.round(h * scale), true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }
        boolean png = bmp.hasAlpha() && ("image/png".equals(type) || "image/webp".equals(type));
        try (OutputStream os = new FileOutputStream(out)) {
            if (!bmp.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, JPEG_QUALITY, os)) {
                throw new IOException("Couldn't save the image.");
            }
        }
        int ow = bmp.getWidth(), oh = bmp.getHeight();
        bmp.recycle();
        String mime = png ? "image/png" : "image/jpeg";
        String finalName = png ? withExt(name, "png") : withExt(name, "jpg");
        return describe(id, "image", finalName, mime, out.length(), ow, oh);
    }

    /** Copies a picked document into the app. */
    static JSONObject importFile(Context c, String uid, Uri uri) throws IOException {
        ContentResolver cr = c.getContentResolver();
        String name = displayName(cr, uri, "file");
        String mime = cr.getType(uri);
        if (mime == null || mime.isEmpty()) {
            String ext = MimeTypeMap.getFileExtensionFromUrl(name);
            mime = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
        }
        if (mime == null) mime = "application/octet-stream";
        String id = UUID.randomUUID().toString();
        File out = file(c, uid, id);
        long size = copy(cr, uri, out, MAX_FILE);
        return describe(id, "file", name, mime, size, 0, 0);
    }

    private static JSONObject describe(String id, String kind, String name, String mime, long size, int w, int h) {
        JSONObject o = Events.obj("id", id, "kind", kind, "name", name, "mime", mime, "size", size);
        if (w > 0 && h > 0) {
            try {
                o.put("w", w);
                o.put("h", h);
            } catch (Exception ignored) {
                // not reachable
            }
        }
        return o;
    }

    private static long copy(ContentResolver cr, Uri uri, File out, long max) throws IOException {
        long total = 0;
        try (InputStream in = cr.openInputStream(uri); OutputStream os = new FileOutputStream(out)) {
            if (in == null) throw new IOException("The file couldn't be opened.");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > max) throw new IOException("Files can be up to " + (max / 1048576) + " MB.");
                os.write(buf, 0, n);
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            throw e;
        }
        return total;
    }

    private static int[] bounds(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        return new int[]{Math.max(0, o.outWidth), Math.max(0, o.outHeight)};
    }

    private static int orientation(ContentResolver cr, Uri uri) {
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) return ExifInterface.ORIENTATION_NORMAL;
            return new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception e) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private static Bitmap rotate(Bitmap b, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: m.postRotate(90); break;
            case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180); break;
            case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: m.postScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: m.postRotate(90); m.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: m.postRotate(270); m.postScale(-1, 1); break;
            default: return b;
        }
        Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (r != b) b.recycle();
        return r;
    }

    static String displayName(ContentResolver cr, Uri uri, String fallback) {
        try (Cursor cur = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                String n = cur.getString(0);
                if (n != null && !n.trim().isEmpty()) return safeName(n);
            }
        } catch (Exception ignored) {
            // some providers don't support the query
        }
        String last = uri.getLastPathSegment();
        return safeName(last == null || last.isEmpty() ? fallback : last);
    }

    static String safeName(String n) {
        String s = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) s = "file";
        return s.length() > 120 ? s.substring(0, 120) : s;
    }

    private static String withExt(String name, String ext) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + "." + ext;
    }

    // ------------------------------------------------------------------ housekeeping

    static long[] usage(Context c, String uid) {
        long bytes = 0, files = 0;
        File[] list = uid == null ? null : dir(c, uid).listFiles();
        if (list != null) for (File f : list) if (f.isFile()) { bytes += f.length(); files++; }
        return new long[]{bytes, files};
    }

    /**
     * Moves a guest's files into a Google account's folder and queues them for upload.
     * `mimes` maps file id → type (from the notes). Returns how many files moved.
     */
    static int adopt(Context c, String guestId, String uid, JSONObject mimes) {
        File[] list = guestId == null ? null : dir(c, guestId).listFiles();
        int n = 0;
        if (list != null) {
            for (File f : list) {
                String id = f.getName();
                if (!validId(id) || !f.isFile()) continue;
                File dest = file(c, uid, id);
                if (dest == null) continue;
                if (!dest.exists() && !f.renameTo(dest)) continue;
                String mime = mimes == null ? null : mimes.optString(id, null);
                MediaSync.queueUpload(c, uid, id, mime == null || mime.isEmpty() ? sniff(dest) : mime);
                n++;
            }
        }
        deleteAll(c, guestId);
        return n;
    }

    static void deleteAll(Context c, String uid) {
        if (uid == null) return;
        File[] list = dir(c, uid).listFiles();
        if (list != null) for (File f : list) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        dir(c, uid).delete();
    }
}
