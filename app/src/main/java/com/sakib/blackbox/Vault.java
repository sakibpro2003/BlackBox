package com.sakib.blackbox;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class Vault {
    // Hidden folder on shared storage: dot-name + .nomedia => invisible to Gallery and file pickers
    static final File ROOT = new File(Environment.getExternalStorageDirectory(), ".BlackBox");
    static final File TRASH = new File(ROOT, ".trash");

    private static final Set<String> IMG = new HashSet<>(Arrays.asList(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"));
    private static final Set<String> VID = new HashSet<>(Arrays.asList(
            "mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v", "ts", "flv", "wmv"));

    static boolean hasAccess() { return Environment.isExternalStorageManager(); }

    static void init() {
        ROOT.mkdirs();
        TRASH.mkdirs();
        try {
            new File(ROOT, ".nomedia").createNewFile();
            new File(TRASH, ".nomedia").createNewFile();
        } catch (IOException ignored) {
        }
    }

    static String ext(String n) {
        int d = n.lastIndexOf('.');
        return d < 0 ? "" : n.substring(d + 1).toLowerCase(Locale.ROOT);
    }

    /** 1 = image, 2 = video, 0 = other */
    static int type(String n) {
        String e = ext(n);
        if (IMG.contains(e)) return 1;
        if (VID.contains(e)) return 2;
        return 0;
    }

    static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String b = dot > 0 ? name.substring(0, dot) : name;
        String e = dot > 0 ? name.substring(dot) : "";
        int i = 1;
        while (f.exists()) f = new File(dir, b + "_" + (i++) + e);
        return f;
    }

    static void copy(InputStream in, File dst) throws IOException {
        try (OutputStream o = new FileOutputStream(dst)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
        } finally {
            in.close();
        }
    }

    /** Same-volume move is an instant rename; otherwise copy + delete. */
    static boolean move(File s, File d) {
        if (s.renameTo(d)) return true;
        try {
            copy(new FileInputStream(s), d);
            d.setLastModified(s.lastModified());
            s.delete();
            return true;
        } catch (Exception e) {
            d.delete();
            return false;
        }
    }

    static void scan(Context c, String... paths) {
        MediaScannerConnection.scanFile(c, paths, null, null);
    }

    // ---------- import (share target) ----------

    static boolean importUri(Context c, Uri u) {
        try {
            init();
            String path = pathOf(c, u);
            if (path != null) {
                File src = new File(path);
                if (src.isFile() && !path.startsWith(ROOT.getPath())) {
                    File dst = unique(ROOT, src.getName());
                    String dir = src.getParent();
                    if (move(src, dst)) {
                        Prefs.orig(c, dst.getName(), dir);
                        scan(c, path); // removes the stale Gallery entry
                        return true;
                    }
                }
            }
            // Fallback: the sharing app gave no real path (WhatsApp, Telegram, Google Photos...). Copy the stream.
            String name = displayName(c, u);
            if (name == null || name.isEmpty()) name = "file_" + System.currentTimeMillis();
            File dst = unique(ROOT, name.replace('/', '_'));
            InputStream in = c.getContentResolver().openInputStream(u);
            if (in == null) return false;
            try {
                copy(in, dst);
            } catch (Exception e) {
                dst.delete();
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String displayName(Context c, Uri u) {
        try (Cursor cur = c.getContentResolver().query(u,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String dataCol(Context c, Uri u) {
        try (Cursor cur = c.getContentResolver().query(u, new String[]{"_data"}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Best effort: real path of a shared item in normal shared storage, else null. */
    static String pathOf(Context c, Uri u) {
        String scheme = u.getScheme();
        String p = null;
        if ("file".equals(scheme)) {
            p = u.getPath();
        } else if ("content".equals(scheme)) {
            String auth = u.getAuthority();
            try {
                if ("com.android.externalstorage.documents".equals(auth)) {
                    String id = DocumentsContract.getDocumentId(u);
                    if (id.startsWith("primary:"))
                        p = Environment.getExternalStorageDirectory() + "/" + id.substring(8);
                } else if ("com.android.providers.media.documents".equals(auth)) {
                    String[] parts = DocumentsContract.getDocumentId(u).split(":");
                    Uri base;
                    if (parts[0].equals("image")) base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    else if (parts[0].equals("video")) base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                    else if (parts[0].equals("audio")) base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    else base = MediaStore.Files.getContentUri("external");
                    p = dataCol(c, ContentUris.withAppendedId(base, Long.parseLong(parts[1])));
                } else if ("com.android.providers.downloads.documents".equals(auth)) {
                    String id = DocumentsContract.getDocumentId(u);
                    if (id.startsWith("raw:")) p = id.substring(4);
                    else if (id.matches("\\d+"))
                        p = dataCol(c, ContentUris.withAppendedId(
                                Uri.parse("content://downloads/public_downloads"), Long.parseLong(id)));
                } else {
                    p = dataCol(c, u); // Samsung Gallery / media provider
                }
            } catch (Exception ignored) {
            }
        }
        if (p != null && p.startsWith(Environment.getExternalStorageDirectory().getPath())) return p;
        return null;
    }

    // ---------- restore ----------

    static boolean restore(Context c, File f) {
        File dir = null;
        String o = Prefs.orig(c, f.getName());
        if (o != null) {
            File d = new File(o);
            if (d.isDirectory() || d.mkdirs()) dir = d;
        }
        if (dir == null) {
            if (type(f.getName()) == 0)
                dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS), "BlackBox");
            else
                dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DCIM), "Restored");
            dir.mkdirs();
        }
        File dst = unique(dir, f.getName());
        if (move(f, dst)) {
            Prefs.forget(c, f.getName());
            scan(c, dst.getPath());
            return true;
        }
        return false;
    }

    static void walkFiles(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) walkFiles(f, out);
            else if (!f.getName().startsWith(".")) out.add(f);
        }
    }

    static List<File> allFiles() {
        ArrayList<File> l = new ArrayList<>();
        walkFiles(ROOT, l);
        return l;
    }

    /** Every visible file in the vault (all folders, trash excluded). */
    static void visibleFiles(List<File> out) { walkVisible(ROOT, out); }

    private static void walkVisible(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) walkVisible(f, out);
            else out.add(f);
        }
    }

    static void deleteRec(File f) {
        if (f.isDirectory()) {
            File[] c = f.listFiles();
            if (c != null) for (File x : c) deleteRec(x);
        }
        f.delete();
    }

    private static void deleteEmptyDirs(File d) {
        File[] c = d.listFiles();
        if (c != null) for (File x : c) if (x.isDirectory()) deleteEmptyDirs(x);
        d.delete(); // only succeeds when empty
    }

    /** Restore every file in a folder to where it came from; leftovers stay put. */
    static void restoreDir(Context c, File d) {
        ArrayList<File> l = new ArrayList<>();
        walkFiles(d, l);
        for (File f : l) restore(c, f);
        deleteEmptyDirs(d);
    }

    static void walkDirs(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                out.add(f);
                walkDirs(f, out);
            }
        }
    }
}
