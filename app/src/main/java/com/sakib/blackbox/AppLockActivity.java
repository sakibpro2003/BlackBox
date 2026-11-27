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
    private TextView svcRow, battRow, defRow;
    private Set<String> locked;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        locked = Prefs.locked(this);

        ListView lv = new ListView(this);
        lv.setFitsSystemWindows(true);
        lv.setBackgroundColor(U.BG);
        lv.setDivider(null);
        lv.setCacheColorHint(0);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        TextView t = U.tv(this, "App lock", 24, U.FG);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(U.dp(this, 20), U.dp(this, 24), U.dp(this, 20), U.dp(this, 8));
        head.addView(t);
        svcRow = headRow(head, () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        battRow = headRow(head, this::askBattery);
        defRow = headRow(head, () -> new AlertDialog.Builder(this).setTitle("Default re-lock time")
                .setItems(G_L, (d, i) -> { Prefs.globalTimeout(this, G_V[i]); refreshHead(); adapter.notifyDataSetChanged(); })
                .show());
        TextView ess = headRow(head, () -> {
            for (String p : ESSENTIAL) locked.add(p);
            Prefs.locked(this, locked);
            sortApps();
            adapter.notifyDataSetChanged();
            U.toast(this, "Settings and app installer are now locked");
        });
        ess.setText("Lock Settings & app installer\nStops anyone from uninstalling BlackBox or changing permissions");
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
        setContentView(lv);
        loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!MainActivity.fresh(this)) { finish(); return; }
        refreshHead();
    }

    @Override
    protected void onPause() {
        MainActivity.leftAt = System.currentTimeMillis();
        super.onPause();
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
        svcRow.setText(serviceOn(this)
                ? "Step 1: Accessibility service is ON"
                : "Step 1: Turn ON the BlackBox accessibility service (tap here)");
        PowerManager pm = getSystemService(PowerManager.class);
        boolean ok = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        battRow.setText(ok ? "Step 2: Battery is set to unrestricted"
                : "Step 2: Allow unrestricted battery so Samsung doesn't stop it (tap here)");
        defRow.setText("Default re-lock time: " + fmt(Prefs.globalTimeout(this)));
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
                adapter.notifyDataSetChanged();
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
