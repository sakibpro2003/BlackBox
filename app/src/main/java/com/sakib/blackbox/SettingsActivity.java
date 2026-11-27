package com.sakib.blackbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

public class SettingsActivity extends Activity {
    private LinearLayout list;

    private static final String[] LOCK_L = {"Instantly", "30 seconds", "1 minute", "5 minutes", "Never"};
    private static final int[] LOCK_V = {0, 30000, 60000, 300000, -1};
    private static final String[] TRASH_L = {"7 days", "30 days", "90 days", "Keep forever"};
    private static final int[] TRASH_V = {7, 30, 90, 0};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        sv.setBackgroundColor(U.BG);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!MainActivity.fresh(this)) { finish(); return; }
        build();
    }

    @Override
    protected void onPause() {
        MainActivity.leftAt = System.currentTimeMillis();
        super.onPause();
    }

    private ComponentName calc() {
        return new ComponentName(getPackageName(), "com.sakib.blackbox.CalcAlias");
    }

    private ComponentName main() {
        return new ComponentName(getPackageName(), "com.sakib.blackbox.LauncherAlias");
    }

    private void build() {
        list.removeAllViews();
        TextView h = U.tv(this, "Settings", 28, U.FG);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(U.dp(this, 20), U.dp(this, 24), U.dp(this, 20), U.dp(this, 12));
        list.addView(h);

        section("Security");
        row(R.drawable.ic_lock, "Vault auto-lock", pick(LOCK_L, LOCK_V, Prefs.autoLock(this)), () ->
                choose("Vault auto-lock", LOCK_L, i -> Prefs.autoLock(this, LOCK_V[i])));
        row(R.drawable.ic_key, "Change PIN", "Your own PIN, used with or instead of the fingerprint", () ->
                PinDialog.verify(this, "Current PIN", () ->
                        PinDialog.setup(this, () -> U.toast(this, "PIN changed"), () -> { }), () -> { }));
        row(R.drawable.ic_shield, "App lock", "Lock other apps with fingerprint or PIN", () ->
                startActivity(new Intent(this, AppLockActivity.class)));

        section("Vault");
        row(R.drawable.ic_trash, "Keep deleted files in Trash", pick(TRASH_L, TRASH_V, Prefs.trashDays(this)), () ->
                choose("Keep deleted files", TRASH_L, i -> Prefs.trashDays(this, TRASH_V[i])));
        row(R.drawable.ic_info, "\"Hidden\" message after sharing", Prefs.toast(this) ? "On" : "Off", () -> {
            Prefs.toast(this, !Prefs.toast(this));
            build();
        });
        final boolean disguised = getPackageManager().getComponentEnabledSetting(calc())
                == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        row(R.drawable.ic_view, "Disguise as Calculator", disguised ? "On (icon and name changed)" : "Off", () -> {
            PackageManager pm = getPackageManager();
            pm.setComponentEnabledSetting(disguised ? main() : calc(),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(disguised ? calc() : main(),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            U.toast(this, "Launcher icon will update in a moment");
            build();
        });
        row(R.drawable.ic_folder, "All files access", Vault.hasAccess() ? "Granted" : "Not granted \u2013 tap to grant", () -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        });
        row(R.drawable.ic_restore, "Restore everything", "Move every hidden file back to your phone (use before uninstalling)", () ->
                new AlertDialog.Builder(this)
                        .setMessage("Move all hidden files back to the Gallery / Downloads?")
                        .setPositiveButton("Restore all", (d, w) -> restoreAll())
                        .setNegativeButton("Cancel", null).show());

        section("About");
        row(R.drawable.ic_info, "About BlackBox", "Version 1.0", () ->
                startActivity(new Intent(this, AboutActivity.class)));
        View pad = new View(this);
        list.addView(pad, new LinearLayout.LayoutParams(-1, U.dp(this, 24)));
    }

    private void restoreAll() {
        new Thread(() -> {
            List<File> fs = Vault.allFiles();
            int n = 0;
            for (File f : fs) if (Vault.restore(this, f)) n++;
            final int done = n;
            runOnUiThread(() -> U.toast(this, "Restored " + done + " files"));
        }).start();
    }

    private String pick(String[] labels, int[] vals, int cur) {
        for (int i = 0; i < vals.length; i++) if (vals[i] == cur) return labels[i];
        return "";
    }

    private interface IntCb { void run(int i); }

    private void choose(String t, String[] labels, IntCb cb) {
        new AlertDialog.Builder(this).setTitle(t).setItems(labels, (d, i) -> {
            cb.run(i);
            build();
        }).show();
    }

    private void section(String s) {
        TextView t = U.tv(this, s.toUpperCase(), 11, U.DIM);
        t.setLetterSpacing(0.12f);
        t.setPadding(U.dp(this, 24), U.dp(this, 18), U.dp(this, 24), U.dp(this, 6));
        list.addView(t);
    }

    private void row(int icon, String title, String sub, Runnable click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(U.dp(this, 14), U.dp(this, 14), U.dp(this, 14), U.dp(this, 14));
        r.setBackground(U.ripple(this, U.CARD, 18));

        FrameLayout ib = new FrameLayout(this);
        ib.setBackground(U.round(this, 0xFF222226, 14));
        ib.addView(U.ic(this, icon, U.ACC), new FrameLayout.LayoutParams(U.dp(this, 20), U.dp(this, 20), Gravity.CENTER));
        r.addView(ib, new LinearLayout.LayoutParams(U.dp(this, 40), U.dp(this, 40)));

        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(U.dp(this, 14), 0, 0, 0);
        t.addView(U.tv(this, title, 16, U.FG));
        TextView s = U.tv(this, sub, 13, U.DIM);
        s.setPadding(0, U.dp(this, 2), 0, 0);
        t.addView(s);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

        r.setOnClickListener((View v) -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(U.dp(this, 16), U.dp(this, 4), U.dp(this, 16), U.dp(this, 4));
        list.addView(r, lp);
    }
}
