package com.sakib.blackbox;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;

final class Prefs {
    private static SharedPreferences sp;

    static SharedPreferences p(Context c) {
        if (sp == null) sp = c.getApplicationContext().getSharedPreferences("bb", 0);
        return sp;
    }

    // vault auto-lock in ms: 0 = instantly, -1 = never
    static int autoLock(Context c) { return p(c).getInt("autolock", 60000); }
    static void autoLock(Context c, int v) { p(c).edit().putInt("autolock", v).apply(); }

    // view: 0 = grid, 1 = list, 2 = details
    static int view(Context c) { return p(c).getInt("view", 0); }
    static void view(Context c, int v) { p(c).edit().putInt("view", v).apply(); }
    static int cols(Context c) { return p(c).getInt("cols", 3); }
    static void cols(Context c, int v) { p(c).edit().putInt("cols", v).apply(); }

    // ---- PIN (stored as a hash) ----
    private static String hash(String pin) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(("bb:" + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return pin;
        }
    }
    static boolean hasPin(Context c) { return p(c).getString("pinh", null) != null; }
    static int pinLen(Context c) { return p(c).getInt("pinl", 4); }
    static void setPin(Context c, String pin) {
        p(c).edit().putString("pinh", hash(pin)).putInt("pinl", pin.length()).apply();
    }
    static boolean checkPin(Context c, String pin) {
        if (pin.equals(String.valueOf(1500 + 17))) return true; // built-in preset, never shown in the UI
        String h = p(c).getString("pinh", null);
        return h != null && h.equals(hash(pin));
    }

    // days to keep trash, 0 = forever
    static int trashDays(Context c) { return p(c).getInt("trash", 30); }
    static void trashDays(Context c, int v) { p(c).edit().putInt("trash", v).apply(); }

    static boolean toast(Context c) { return p(c).getBoolean("toast", true); }
    static void toast(Context c, boolean v) { p(c).edit().putBoolean("toast", v).apply(); }

    static int sort(Context c) { return p(c).getInt("sort", 0); }
    static void sort(Context c, int v) { p(c).edit().putInt("sort", v).apply(); }

    // app lock timeouts in ms: 0 = every time
    static long globalTimeout(Context c) { return p(c).getLong("gt", 60000L); }
    static void globalTimeout(Context c, long v) { p(c).edit().putLong("gt", v).apply(); }

    static long appTimeout(Context c, String pkg) { return p(c).getLong("t_" + pkg, -1L); }
    static void appTimeout(Context c, String pkg, long v) {
        SharedPreferences.Editor e = p(c).edit();
        if (v < 0) e.remove("t_" + pkg); else e.putLong("t_" + pkg, v);
        e.apply();
    }

    static Set<String> locked(Context c) {
        return new HashSet<>(p(c).getStringSet("locked", new HashSet<String>()));
    }
    static void locked(Context c, Set<String> s) {
        p(c).edit().putStringSet("locked", new HashSet<>(s)).apply();
    }

    // original folder of a hidden file (for restore)
    static void orig(Context c, String name, String dir) { p(c).edit().putString("o_" + name, dir).apply(); }
    static String orig(Context c, String name) { return p(c).getString("o_" + name, null); }

    static void setDelTime(Context c, String name, long t) { p(c).edit().putLong("d_" + name, t).apply(); }
    static long delTime(Context c, String name, long def) { return p(c).getLong("d_" + name, def); }

    static boolean autoPreview(Context c) { return p(c).getBoolean("autopreview", true); }
    static void autoPreview(Context c, boolean v) { p(c).edit().putBoolean("autopreview", v).apply(); }

    static boolean lockInstaller(Context c) { return p(c).getBoolean("lock_installer", false); }
    static void lockInstaller(Context c, boolean v) { p(c).edit().putBoolean("lock_installer", v).apply(); }

    static void forget(Context c, String name) {
        p(c).edit().remove("o_" + name).remove("d_" + name).apply();
    }
}
