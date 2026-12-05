package com.sakib.blackbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

public class AppLockActivity extends Activity {
    static class App {
        String pkg, label;
        Drawable icon;
    }

    private static final String[] T_L = {"Use default", "Every time", "30 seconds", "1 minute", "5 minutes", "15 minutes"};
    private static final long[] T_V = {-1, 0, 30000, 60000, 300000, 900000};
    private static final String[] G_L = {"Every time", "30 seconds", "1 minute", "5 minutes", "15 minutes"};
    private static final long[] G_V = {0, 30000, 60000, 300000, 900000};
    private static final String[] ESSENTIAL = {
            "com.android.settings", "com.google.android.packageinstaller",
            "com.samsung.android.packageinstaller", "com.android.packageinstaller"};

    private final ArrayList<App> apps = new ArrayList<>();
    private BaseAdapter adapter;
    private TextView svcRow, battRow, defRow, ess;
    private Set<String> locked;
    private LinearLayout root, gate;
    private ListView lv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        locked = Prefs.locked(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(U.BG);
        root.setFitsSystemWindows(true);

        // header
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(U.dp(this, 20), U.dp(this, 8), U.dp(this, 12), U.dp(this, 4));
        TextView title = U.tv(this, "App lock", 28, U.FG);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine();
        title.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(title, new LinearLayout.LayoutParams(0, U.dp(this, 56), 1f));
        View bMore = U.iconBtn(this, R.drawable.ic_more);
        bMore.setOnClickListener(this::menu);
        h.addView(bMore, U.iconLp(this));
        root.addView(h, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    private void updateInstallerLock() {
        boolean on = Prefs.lockInstaller(this);
        for (String p : ESSENTIAL) {
            if (on) locked.add(p); else locked.remove(p);
        }
        Prefs.locked(this, locked);
    }

    private void buildList() {
        if (lv != null) {
            lv.setVisibility(View.VISIBLE);
            return;
        }
        updateInstallerLock();

        lv = new ListView(this);
        lv.setBackgroundColor(U.BG);
        lv.setDivider(null);
        lv.setCacheColorHint(0);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        svcRow = headRow(head, () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        battRow = headRow(head, this::askBattery);
        defRow = headRow(head, () -> new AlertDialog.Builder(this).setTitle("Default re-lock time")
                .setItems(G_L, (d, i) -> { Prefs.globalTimeout(this, G_V[i]); refreshHead(); adapter.notifyDataSetChanged(); })
                .show());
        ess = headRow(head, () -> {
            boolean current = Prefs.lockInstaller(this);
            Prefs.lockInstaller(this, !current);
            updateInstallerLock();
            sortApps();
            refreshHead();
            adapter.notifyDataSetChanged();
            U.toast(this, !current ? "App uninstallation protection ON" : "App uninstallation protection OFF");
        });
        refreshHead();

        TextView hint = U.tv(this, "Tap an app to lock or unlock it. Long-press to set its own re-lock time.", 12, U.DIM);
        hint.setPadding(U.dp(this, 20), U.dp(this, 14), U.dp(this, 20), U.dp(this, 8));
        head.addView(hint);
        lv.addHeaderView(head, null, false);

        adapter = new BaseAdapter() {
            public int getCount() { return apps.size(); }
            public Object getItem(int i) { return apps.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup p) { return row(apps.get(i)); }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((p, v, pos, id) -> {
            int i = pos - lv.getHeaderViewsCount();
            if (i < 0 || i >= apps.size()) return;
            App a = apps.get(i);
            if (!locked.remove(a.pkg)) locked.add(a.pkg);
            Prefs.locked(this, locked);
            sortApps();
            adapter.notifyDataSetChanged();
        });
        lv.setOnItemLongClickListener((p, v, pos, id) -> {
            int i = pos - lv.getHeaderViewsCount();
            if (i < 0 || i >= apps.size()) return true;
            final App a = apps.get(i);
            new AlertDialog.Builder(this).setTitle(a.label + " re-lock time")
                    .setItems(T_L, (d, k) -> {
                        Prefs.appTimeout(this, a.pkg, T_V[k]);
                        adapter.notifyDataSetChanged();
                    }).show();
            return true;
        });
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));
        loadApps();
    }

    private void showGate() {
        if (gate != null) {
            gate.setVisibility(View.VISIBLE);
            if (lv != null) lv.setVisibility(View.GONE);
            prompt();
            return;
        }
        gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.VERTICAL);
        gate.setGravity(Gravity.CENTER);
        gate.setBackgroundColor(U.BG);
        TextView gt = U.tv(this, "Locked", 24, U.FG);
        gt.setTypeface(Typeface.DEFAULT_BOLD);
        gt.setPadding(0, 0, 0, U.dp(this, 16));
        gate.addView(gt);
        TextView gbtn = U.btn(this, "Unlock");
        gbtn.setBackground(U.round(this, U.FG, 28));
        gbtn.setTextColor(U.BG);
        gbtn.setTypeface(Typeface.DEFAULT_BOLD);
        gbtn.setPadding(U.dp(this, 36), U.dp(this, 12), U.dp(this, 36), U.dp(this, 12));
        gbtn.setOnClickListener(v -> prompt());
        gate.addView(gbtn);
        root.addView(gate, new LinearLayout.LayoutParams(-1, 0, 1f));
        prompt();
    }

    private void hideGate() {
        if (gate != null) gate.setVisibility(View.GONE);
        buildList();
    }

    private void menu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Hidden files");
        pm.getMenu().add(0, 2, 1, "Settings");
        pm.getMenu().add(0, 3, 2, "Lock now");
        pm.setOnMenuItemClickListener(m -> {
            switch (m.getItemId()) {
                case 1:
                    startActivity(new Intent(this, MainActivity.class));
                    finish();
                    break;
                case 2:
                    startActivity(new Intent(this, SettingsActivity.class));
                    break;
                case 3:
                    MainActivity.unlocked = false;
                    showGate();
                    break;
            }
            return true;
        });
        pm.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!MainActivity.fresh(this)) {
            showGate();
            return;
        }
        MainActivity.leftAt = System.currentTimeMillis();
        hideGate();
        refreshHead();
    }

    @Override
    protected void onPause() {
        MainActivity.leftAt = System.currentTimeMillis();
        super.onPause();
    }

    private void prompt() {
        Auth.prompt(this, "Unlock BlackBox", () -> {
            MainActivity.unlocked = true;
            MainActivity.leftAt = System.currentTimeMillis();
            hideGate();
            refreshHead();
        }, () -> { });
    }

    private TextView headRow(LinearLayout parent, Runnable click) {
        TextView t = U.tv(this, "", 14, U.FG);
        t.setPadding(U.dp(this, 18), U.dp(this, 14), U.dp(this, 18), U.dp(this, 14));
        t.setBackground(U.ripple(this, U.CARD, 18));
        t.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(U.dp(this, 16), U.dp(this, 5), U.dp(this, 16), U.dp(this, 5));
        parent.addView(t, lp);
        return t;
    }

    static boolean serviceOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(c.getPackageName() + "/");
    }

    private void refreshHead() {
        if (svcRow == null) return;
        svcRow.setText(serviceOn(this)
                ? "Step 1: Accessibility service is ON"
                : "Step 1: Turn ON the BlackBox accessibility service (tap here)");
        PowerManager pm = getSystemService(PowerManager.class);
        boolean ok = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        battRow.setText(ok ? "Step 2: Battery is set to unrestricted"
                : "Step 2: Allow unrestricted battery so Samsung doesn't stop it (tap here)");
        defRow.setText("Default re-lock time: " + fmt(Prefs.globalTimeout(this)));
        if (ess != null) {
            boolean on = Prefs.lockInstaller(this);
            ess.setText(on ? "Lock Settings & app installer: ON\nStops anyone from uninstalling apps or changing permissions"
                    : "Lock Settings & app installer: OFF\nTap here to turn on protection against app uninstallation");
        }
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    static String fmt(long ms) {
        if (ms == 0) return "every time";
        if (ms < 60000) return (ms / 1000) + " seconds";
        return (ms / 60000) + " min";
    }

    private void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(q, 0);
            HashMap<String, App> map = new HashMap<>();
            for (ResolveInfo ri : ris) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || map.containsKey(pkg)) continue;
                App a = new App();
                a.pkg = pkg;
                a.label = ri.loadLabel(pm).toString();
                a.icon = ri.loadIcon(pm);
                map.put(pkg, a);
            }
            final ArrayList<App> l = new ArrayList<>(map.values());
            runOnUiThread(() -> {
                apps.clear();
                apps.addAll(l);
                sortApps();
                if (adapter != null) adapter.notifyDataSetChanged();
            });
        }).start();
    }

    private void sortApps() {
        Collections.sort(apps, (a, b) -> {
            boolean la = locked.contains(a.pkg), lb = locked.contains(b.pkg);
            if (la != lb) return la ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
    }

    private View row(App a) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(U.dp(this, 14), U.dp(this, 12), U.dp(this, 16), U.dp(this, 12));
        r.setBackground(U.round(this, U.CARD, 18));
        ImageView ic = new ImageView(this);
        U.clip(ic, 10);
        ic.setImageDrawable(a.icon);
        r.addView(ic, new LinearLayout.LayoutParams(U.dp(this, 40), U.dp(this, 40)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(U.dp(this, 16), 0, 0, 0);
        t.addView(U.tv(this, a.label, 16, U.FG));
        boolean on = locked.contains(a.pkg);
        long tm = Prefs.appTimeout(this, a.pkg);
        String sub = on ? "Locked \u00B7 re-lock: " + (tm < 0 ? fmt(Prefs.globalTimeout(this)) + " (default)" : fmt(tm))
                : "Not locked";
        t.addView(U.tv(this, sub, 12, on ? U.ACC : U.DIM));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (on) r.addView(U.ic(this, R.drawable.ic_lock, U.ACC), new LinearLayout.LayoutParams(U.dp(this, 20), U.dp(this, 20)));
        android.widget.FrameLayout w = new android.widget.FrameLayout(this);
        w.setPadding(U.dp(this, 16), U.dp(this, 4), U.dp(this, 16), U.dp(this, 4));
        w.addView(r);
        return w;
    }
}
