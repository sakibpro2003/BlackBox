package com.sakib.blackbox;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/** Watches which app comes to the front and puts the BlackBox lock screen over locked apps. */
public class AppLockService extends AccessibilityService {
    private static final HashSet<String> unlocked = new HashSet<>();
    private static final HashMap<String, Long> left = new HashMap<>();

    static void unlock(String pkg) {
        unlocked.add(pkg);
        left.remove(pkg);
    }

    private final HashSet<String> ignore = new HashSet<>();
    private String last = "";
    private long lastShow;

    private final BroadcastReceiver off = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            unlocked.clear();
            left.clear();
            last = "";
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        ignore.clear();
        ignore.add("com.android.systemui");
        ignore.add("android");
        try {
            InputMethodManager im = getSystemService(InputMethodManager.class);
            for (InputMethodInfo i : im.getEnabledInputMethodList()) ignore.add(i.getPackageName());
        } catch (Exception ignored) {
        }
        registerReceiver(off, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence cs = e.getPackageName();
        if (cs == null) return;
        String pkg = cs.toString();
        if (pkg.equals(getPackageName()) || ignore.contains(pkg)) return;

        Set<String> locked = Prefs.locked(this);
        long now = System.currentTimeMillis();
        if (!pkg.equals(last)) {
            if (locked.contains(last)) left.put(last, now);
            last = pkg;
        }
        if (!locked.contains(pkg)) return;
        if (!needLock(pkg, now)) return;
        if (LockActivity.showing || now - lastShow < 800) return;
        lastShow = now;
        startActivity(new Intent(this, LockActivity.class)
                .putExtra("pkg", pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    private boolean needLock(String pkg, long now) {
        if (!unlocked.contains(pkg)) return true;
        Long l = left.get(pkg);
        if (l == null) return false;
        long t = Prefs.appTimeout(this, pkg);
        if (t < 0) t = Prefs.globalTimeout(this);
        left.remove(pkg);
        if (now - l >= t) {
            unlocked.remove(pkg);
            return true;
        }
        return false;
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(off); } catch (Exception ignored) { }
        super.onDestroy();
    }
}
