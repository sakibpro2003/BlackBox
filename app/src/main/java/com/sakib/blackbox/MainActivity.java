package com.sakib.blackbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaPlayer;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    // ---- lock state (static so it survives rotation / child screens) ----
    static boolean unlocked;
    static long leftAt;

    static boolean fresh(Context c) {
        if (!unlocked) return false;
        int ms = Prefs.autoLock(c);
        return ms < 0 || System.currentTimeMillis() - leftAt <= Math.max(ms, 1500);
    }

    static class Item {
        final File f;
        final String name;
        final boolean dir;
        final int type;
        final long size, time;

        Item(File f) {
            this.f = f;
            name = f.getName();
            dir = f.isDirectory();
            type = dir ? 0 : Vault.type(name);
            size = dir ? 0 : f.length();
            time = f.lastModified();
        }
    }

    private File cur = Vault.ROOT;
    private boolean trash, authBusy, dragging, holding, lpWas;
    private int tab, dragLast, lpPos = -1, previewPos = -1; // tab: 0 folders, 1 photos, 2 videos, 3 others
    private float downX, downY;
    private String query = "";
    private final ArrayList<Item> all = new ArrayList<>(), shown = new ArrayList<>();
    private final LinkedHashSet<String> sel = new LinkedHashSet<>();
    private final ExecutorService ex = Executors.newFixedThreadPool(3);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable previewRun = this::startPreview;
    private LruCache<String, Bitmap> cache;
    private Cell previewCell;

    private FrameLayout root;
    private GridView grid;
    private BaseAdapter adapter;
    private TextView title, gateMsg, gateBtn, empty;
    private View bSearch, bView, bMore, bClose;
    private EditText search;
    private LinearLayout bottom, chips, gate, crumbs;
    private HorizontalScrollView crumbScroll;
    private Runnable gateAction;

    // ------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        cache = new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 1024 / 8)) {
            @Override
            protected int sizeOf(String k, Bitmap v) { return v.getByteCount() / 1024; }
        };
        build();
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!Vault.hasAccess()) {
            showGate("BlackBox needs \"All files access\" to hide files instantly.", "Grant access", this::askAccess);
            return;
        }
        if (!fresh(this)) {
            unlocked = false;
            showGate("Locked", "Unlock", this::unlock);
            unlock();
        } else {
            gate.setVisibility(View.GONE);
            loadList();
        }
    }

    @Override
    protected void onPause() {
        leftAt = System.currentTimeMillis();
        handler.removeCallbacks(previewRun);
        holding = false;
        stopPreview();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ex.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        grid.setNumColumns(cols());
        U.hz(this);
    }

    @Override
    public void onBackPressed() {
        if (!sel.isEmpty()) { sel.clear(); updateSel(); return; }
        if (search.getVisibility() == View.VISIBLE) { toggleSearch(); return; }
        if (trash) { trash = false; loadList(); return; }
        if (tab != 0) { setTab(0); return; }
        if (!cur.equals(Vault.ROOT)) { cur = cur.getParentFile(); loadList(); return; }
        super.onBackPressed();
    }

    // ------------------------------------------------------------ gate / auth

    private void showGate(String msg, String btn, Runnable act) {
        gateMsg.setText(msg);
        gateBtn.setText(btn);
        gateAction = act;
        gate.setVisibility(View.VISIBLE);
    }

    private void askAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    private void unlock() {
        if (authBusy) return;
        authBusy = true;
        Auth.prompt(this, "Unlock BlackBox", () -> {
            authBusy = false;
            unlocked = true;
            leftAt = System.currentTimeMillis();
            gate.setVisibility(View.GONE);
            Vault.init();
            purge();
            loadList();
        }, () -> authBusy = false);
    }

    private void purge() {
        final int days = Prefs.trashDays(this);
        if (days <= 0) return;
        ex.execute(() -> {
            File[] fs = Vault.TRASH.listFiles();
            if (fs == null) return;
            long now = System.currentTimeMillis();
            for (File f : fs) {
                if (f.getName().startsWith(".")) continue;
                long t = Prefs.delTime(this, f.getName(), f.lastModified());
                if (now - t > days * 86400000L) {
                    Vault.deleteRec(f);
                    Prefs.forget(this, f.getName());
                }
            }
        });
    }

    // ------------------------------------------------------------ UI

    private int cols() {
        if (Prefs.view(this) != 0) return 1;
        int c = Prefs.cols(this);
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        return land ? c * 2 : c;
    }

    private int tsz() {
        int c = Prefs.cols(this);
        return c <= 2 ? 560 : (c <= 3 ? 400 : 300);
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(U.BG);
        root.setFitsSystemWindows(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // header
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(U.dp(this, 20), U.dp(this, 8), U.dp(this, 12), U.dp(this, 4));
        title = U.tv(this, "BlackBox", 28, U.FG);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(title, new LinearLayout.LayoutParams(0, U.dp(this, 56), 1f));
        bSearch = U.iconBtn(this, R.drawable.ic_search);
        bSearch.setOnClickListener(v -> toggleSearch());
        android.widget.Switch autoSwitch = new android.widget.Switch(this);
        autoSwitch.setChecked(Prefs.autoPreview(this));
        autoSwitch.setOnCheckedChangeListener((btn, checked) -> {
            Prefs.autoPreview(this, checked);
            adapter.notifyDataSetChanged();
        });
        bView = U.iconBtn(this, R.drawable.ic_view);
        bView.setOnClickListener(v -> viewDialog());
        bMore = U.iconBtn(this, R.drawable.ic_more);
        bMore.setOnClickListener(this::menu);
        bClose = U.iconBtn(this, R.drawable.ic_close);
        bClose.setVisibility(View.GONE);
        bClose.setOnClickListener(v -> { sel.clear(); updateSel(); });
        h.addView(bSearch, U.iconLp(this));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, -2);
        swLp.setMargins(U.dp(this, 4), 0, U.dp(this, 4), 0);
        swLp.gravity = Gravity.CENTER_VERTICAL;
        h.addView(autoSwitch, swLp);
        h.addView(bView, U.iconLp(this));
        h.addView(bMore, U.iconLp(this));
        h.addView(bClose, U.iconLp(this));
        col.addView(h, new LinearLayout.LayoutParams(-1, -2));

        // search
        search = new EditText(this);
        search.setHint("Search");
        search.setHintTextColor(U.DIM);
        search.setTextColor(U.FG);
        search.setSingleLine();
        search.setVisibility(View.GONE);
        search.setPadding(U.dp(this, 20), U.dp(this, 12), U.dp(this, 20), U.dp(this, 12));
        search.setBackground(U.round(this, U.CARD, 26));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { query = e.toString(); applyFilter(); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(U.dp(this, 16), U.dp(this, 6), U.dp(this, 16), U.dp(this, 8));
        col.addView(search, slp);

        // tabs: Folders / Photos / Videos / Others
        chips = new LinearLayout(this);
        chips.setPadding(U.dp(this, 16), U.dp(this, 4), U.dp(this, 16), U.dp(this, 8));
        String[] cl = {"Folders", "Photos", "Videos", "Others"};
        for (int i = 0; i < cl.length; i++) {
            final int k = i;
            TextView t = U.btn(this, cl[i]);
            t.setTextSize(14);
            t.setPadding(U.dp(this, 16), U.dp(this, 8), U.dp(this, 16), U.dp(this, 8));
            t.setOnClickListener(v -> setTab(k));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.setMargins(0, 0, U.dp(this, 8), 0);
            chips.addView(t, cp);
        }
        chipUi();
        col.addView(chips, new LinearLayout.LayoutParams(-1, -2));

        // breadcrumb
        crumbScroll = new HorizontalScrollView(this);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbScroll.setVisibility(View.GONE);
        crumbs = new LinearLayout(this);
        crumbs.setGravity(Gravity.CENTER_VERTICAL);
        crumbs.setPadding(U.dp(this, 12), 0, U.dp(this, 12), U.dp(this, 8));
        crumbScroll.addView(crumbs);
        col.addView(crumbScroll, new LinearLayout.LayoutParams(-1, -2));

        // grid / list
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public int getViewTypeCount() { return 2; }
            public int getItemViewType(int i) { return Prefs.view(MainActivity.this) == 0 ? 0 : 1; }
            public View getView(int i, View v, ViewGroup p) {
                Item it = shown.get(i);
                boolean s = sel.contains(it.f.getPath());
                if (Prefs.view(MainActivity.this) == 0) {
                    Cell c = v instanceof Cell ? (Cell) v : new Cell(MainActivity.this);
                    c.bind(it, s);
                    return c;
                }
                Row r = v instanceof Row ? (Row) v : new Row(MainActivity.this);
                r.bind(it, s, Prefs.view(MainActivity.this) == 2);
                return r;
            }
        };
        grid = new GridView(this);
        grid.setNumColumns(cols());
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(U.dp(this, 8));
        grid.setVerticalSpacing(U.dp(this, 8));
        grid.setPadding(U.dp(this, 12), U.dp(this, 4), U.dp(this, 12), U.dp(this, 12));
        grid.setClipToPadding(false);
        grid.setSelector(new ColorDrawable(0));
        grid.setCacheColorHint(0);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            Item it = shown.get(pos);
            if (!sel.isEmpty()) toggle(it); else open(it);
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            Item it = shown.get(pos);
            lpPos = pos;
            lpWas = sel.contains(it.f.getPath());
            toggle(it);
            dragging = true;
            dragLast = pos;
            return true;
        });
        grid.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            float slop = U.dp(this, 14);
            if (a == MotionEvent.ACTION_DOWN) {
                holding = true;
                downX = e.getX();
                downY = e.getY();
                lpPos = -1;
                handler.removeCallbacks(previewRun);
                int pos = grid.pointToPosition((int) downX, (int) downY);
                previewPos = -1;
                if (pos >= 0 && pos < shown.size() && shown.get(pos).type == 2 && Prefs.view(this) == 0 && !Prefs.autoPreview(this)) {
                    previewPos = pos;
                    handler.postDelayed(previewRun, 3000); // hold 3 s on a video tile = preview
                }
                return false;
            }
            if (a == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > slop) {
                    handler.removeCallbacks(previewRun);
                    if (previewCell != null) stopPreview();
                }
                if (previewCell != null) return true;
                if (dragging) { // long-press then drag = range select
                    int pos = grid.pointToPosition((int) e.getX(), (int) e.getY());
                    if (pos >= 0 && pos != dragLast && pos < shown.size()) {
                        int lo = Math.min(pos, dragLast), hi = Math.max(pos, dragLast);
                        for (int i = lo; i <= hi; i++) sel.add(shown.get(i).f.getPath());
                        dragLast = pos;
                        updateSel();
                    }
                    return true;
                }
                return false;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                holding = false;
                handler.removeCallbacks(previewRun);
                boolean consumed = previewCell != null || dragging;
                stopPreview();
                dragging = false;
                return consumed;
            }
            return false;
        });
        col.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));

        // floating selection bar
        bottom = new LinearLayout(this);
        bottom.setBackground(U.round(this, 0xFF1F1F22, 30));
        bottom.setElevation(U.dp(this, 10));
        bottom.setPadding(U.dp(this, 6), 0, U.dp(this, 6), 0);
        bottom.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(U.dp(this, 14), U.dp(this, 4), U.dp(this, 14), U.dp(this, 12));
        col.addView(bottom, blp);

        // locked / permission gate
        gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.VERTICAL);
        gate.setGravity(Gravity.CENTER);
        gate.setBackgroundColor(U.BG);
        gate.setClickable(true);
        gateMsg = U.tv(this, "", 16, U.DIM);
        gateMsg.setGravity(Gravity.CENTER);
        gateMsg.setPadding(U.dp(this, 32), 0, U.dp(this, 32), U.dp(this, 20));
        gateBtn = U.btn(this, "");
        gateBtn.setBackground(U.round(this, U.FG, 28));
        gateBtn.setTextColor(U.BG);
        gateBtn.setTypeface(Typeface.DEFAULT_BOLD);
        gateBtn.setPadding(U.dp(this, 36), U.dp(this, 12), U.dp(this, 36), U.dp(this, 12));
        gateBtn.setOnClickListener(v -> { if (gateAction != null) gateAction.run(); });
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_fg);
        gate.addView(logo, new LinearLayout.LayoutParams(U.dp(this, 150), U.dp(this, 150)));
        TextView gname = U.tv(this, "BlackBox", 26, U.FG);
        gname.setTypeface(Typeface.DEFAULT_BOLD);
        gname.setPadding(0, 0, 0, U.dp(this, 8));
        gate.addView(gname);
        gate.addView(gateMsg);
        gate.addView(gateBtn);

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        empty = U.tv(this, "", 15, U.DIM);
        empty.setGravity(Gravity.CENTER);
        empty.setVisibility(View.GONE);
        root.addView(empty, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(gate, new FrameLayout.LayoutParams(-1, -1));
    }

    private void chipUi() {
        for (int i = 0; i < chips.getChildCount(); i++) {
            TextView t = (TextView) chips.getChildAt(i);
            t.setBackground(U.round(this, i == tab ? U.FG : U.CARD, 20));
            t.setTextColor(i == tab ? U.BG : U.DIM);
            t.setTypeface(i == tab ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void setTab(int t) {
        tab = t;
        trash = false;
        sel.clear();
        chipUi();
        loadList();
    }

    private void buildCrumbs() {
        crumbs.removeAllViews();
        boolean show = tab == 0 && !trash && !cur.equals(Vault.ROOT);
        crumbScroll.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        ArrayList<File> path = new ArrayList<>();
        for (File f = cur; f != null && !f.equals(Vault.ROOT); f = f.getParentFile()) path.add(0, f);
        addCrumb("BlackBox", Vault.ROOT, false);
        for (File p : path) {
            crumbs.addView(U.ic(this, R.drawable.ic_chevron, U.DIM), new LinearLayout.LayoutParams(U.dp(this, 18), U.dp(this, 18)));
            addCrumb(p.getName(), p, p.equals(cur));
        }
        crumbScroll.post(() -> crumbScroll.fullScroll(View.FOCUS_RIGHT));
    }

    private void addCrumb(String name, final File target, boolean last) {
        TextView t = U.tv(this, name, 14, last ? U.FG : U.DIM);
        t.setTypeface(last ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setPadding(U.dp(this, 10), U.dp(this, 6), U.dp(this, 10), U.dp(this, 6));
        if (!last) {
            t.setBackground(U.ripple(this, 0x00000000, 14));
            t.setOnClickListener(v -> {
                cur = target;
                sel.clear();
                loadList();
            });
        }
        crumbs.addView(t);
    }

    private void toggleSearch() {
        boolean on = search.getVisibility() != View.VISIBLE;
        search.setVisibility(on ? View.VISIBLE : View.GONE);
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (on) {
            search.requestFocus();
            im.showSoftInput(search, 0);
        } else {
            search.setText("");
            im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
    }

    private void menu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Sort");
        if (tab == 0 && !trash) pm.getMenu().add(0, 2, 1, "New folder");
        pm.getMenu().add(0, 3, 2, trash ? "Back to vault" : "Trash");
        pm.getMenu().add(0, 4, 3, "App lock");
        pm.getMenu().add(0, 5, 4, "Settings");
        pm.getMenu().add(0, 6, 5, "Lock now");
        pm.setOnMenuItemClickListener(m -> {
            switch (m.getItemId()) {
                case 1: sortDialog(); break;
                case 2: ask("New folder", "", s -> { new File(cur, s).mkdirs(); loadList(); }); break;
                case 3: trash = !trash; sel.clear(); loadList(); break;
                case 4: startActivity(new Intent(this, AppLockActivity.class)); break;
                case 5: startActivity(new Intent(this, SettingsActivity.class)); break;
                case 6:
                    unlocked = false;
                    sel.clear();
                    showGate("Locked", "Unlock", this::unlock);
                    break;
            }
            return true;
        });
        pm.show();
    }

    private void sortDialog() {
        String[] o = {"Newest first", "Oldest first", "Name", "Largest first"};
        new AlertDialog.Builder(this).setTitle("Sort by").setItems(o, (d, i) -> {
            Prefs.sort(this, i);
            applyFilter();
        }).show();
    }

    // ---- view options: small / medium / large grid, list, details, custom column count ----
    private void viewDialog() {
        final AlertDialog[] dlg = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 20), U.dp(this, 8), U.dp(this, 20), U.dp(this, 8));

        final String[] names = {"Small grid", "Medium grid", "Large grid", "List", "Details"};
        final int[] vm = {0, 0, 0, 1, 2};
        final int[] cs = {5, 3, 2, 0, 0};
        int v = Prefs.view(this), c = Prefs.cols(this);
        int curIdx = v == 1 ? 3 : v == 2 ? 4 : c == 5 ? 0 : c == 3 ? 1 : c == 2 ? 2 : -1;
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView r = U.tv(this, names[i], 16, i == curIdx ? U.ACC : U.FG);
            r.setTypeface(i == curIdx ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            r.setPadding(0, U.dp(this, 12), 0, U.dp(this, 12));
            r.setOnClickListener(x -> {
                Prefs.view(this, vm[k]);
                if (cs[k] > 0) Prefs.cols(this, cs[k]);
                applyViewMode();
                dlg[0].dismiss();
            });
            box.addView(r);
        }
        final TextView cl = U.tv(this, "Columns: " + c, 14, U.DIM);
        cl.setPadding(0, U.dp(this, 16), 0, 0);
        box.addView(cl);
        SeekBar sb = new SeekBar(this);
        sb.setMax(4); // 2..6 columns
        sb.setProgress(Math.max(0, Math.min(4, c - 2)));
        sb.setProgressTintList(ColorStateList.valueOf(U.ACC));
        sb.setThumbTintList(ColorStateList.valueOf(U.ACC));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { cl.setText("Columns: " + (p + 2)); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) {
                Prefs.view(MainActivity.this, 0);
                Prefs.cols(MainActivity.this, s.getProgress() + 2);
                applyViewMode();
            }
        });
        box.addView(sb);
        dlg[0] = new AlertDialog.Builder(this).setTitle("View").setView(box).show();
    }

    private void applyViewMode() {
        grid.setNumColumns(cols());
        grid.setAdapter(adapter);
        updateSel();
    }

    private void ask(String t, String init, Consumer<String> ok) {
        final EditText e = new EditText(this);
        e.setText(init);
        e.setSingleLine();
        e.setTextColor(U.FG);
        new AlertDialog.Builder(this).setTitle(t).setView(e)
                .setPositiveButton("OK", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty() && !s.startsWith(".") && !s.contains("/")) ok.accept(s);
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ------------------------------------------------------------ list

    private void loadList() {
        final File dir = trash ? Vault.TRASH : cur;
        final int t = trash ? 0 : tab;
        chips.setVisibility(trash ? View.GONE : View.VISIBLE);
        buildCrumbs();
        ex.execute(() -> {
            ArrayList<Item> l = new ArrayList<>();
            if (t == 0) {
                File[] fs = dir.listFiles();
                if (fs != null) for (File f : fs) if (!f.getName().startsWith(".")) l.add(new Item(f));
            } else {
                ArrayList<File> fl = new ArrayList<>();
                Vault.visibleFiles(fl);
                for (File f : fl) {
                    Item it = new Item(f);
                    if ((t == 1 && it.type == 1) || (t == 2 && it.type == 2) || (t == 3 && it.type == 0)) l.add(it);
                }
            }
            runOnUiThread(() -> { all.clear(); all.addAll(l); applyFilter(); });
        });
    }

    private void applyFilter() {
        final int s = Prefs.sort(this);
        String q = query.toLowerCase();
        shown.clear();
        for (Item i : all) {
            if (!q.isEmpty() && !i.name.toLowerCase().contains(q)) continue;
            shown.add(i);
        }
        Collections.sort(shown, (a, b) -> {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            switch (s) {
                case 1: return Long.compare(a.time, b.time);
                case 2: return a.name.compareToIgnoreCase(b.name);
                case 3: return Long.compare(b.size, a.size);
                default: return Long.compare(b.time, a.time);
            }
        });
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(trash ? "Trash is empty"
                : !query.isEmpty() ? "No matches"
                : tab == 1 ? "No photos hidden yet"
                : tab == 2 ? "No videos hidden yet"
                : tab == 3 ? "No other files hidden yet"
                : "Nothing hidden yet\nShare files to BlackBox to hide them");
        updateSel();
    }

    // ------------------------------------------------------------ selection + actions

    private void toggle(Item it) {
        String p = it.f.getPath();
        if (!sel.remove(p)) sel.add(p);
        updateSel();
    }

    private void updateSel() {
        boolean any = !sel.isEmpty();
        bClose.setVisibility(any ? View.VISIBLE : View.GONE);
        bSearch.setVisibility(any ? View.GONE : View.VISIBLE);
        bView.setVisibility(any ? View.GONE : View.VISIBLE);
        bMore.setVisibility(any ? View.GONE : View.VISIBLE);
        if (any) title.setText(sel.size() + " selected");
        else if (trash) title.setText("Trash");
        else if (tab == 1) title.setText("Photos");
        else if (tab == 2) title.setText("Videos");
        else if (tab == 3) title.setText("Other files");
        else title.setText(cur.equals(Vault.ROOT) ? "BlackBox" : cur.getName());
        bottom.removeAllViews();
        bottom.setVisibility(any ? View.VISIBLE : View.GONE);
        if (any) {
            boolean hasDir = false;
            for (String p : sel) if (new File(p).isDirectory()) { hasDir = true; break; }
            if (trash) {
                addAct("Put back", R.drawable.ic_history, U.FG);
                addAct("Delete", R.drawable.ic_delete_forever, U.RED);
                addAct("All", R.drawable.ic_select_all, U.FG);
            } else {
                addAct("Restore", R.drawable.ic_restore, U.FG);
                addAct("Move", R.drawable.ic_move, U.FG);
                addAct("Trash", R.drawable.ic_trash, U.FG);
                if (!hasDir) addAct("Share", R.drawable.ic_share, U.FG);
                if (sel.size() == 1) addAct("Rename", R.drawable.ic_edit, U.FG);
                addAct("All", R.drawable.ic_select_all, U.FG);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void addAct(final String label, int icon, int color) {
        LinearLayout t = new LinearLayout(this);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, U.dp(this, 14), 0, U.dp(this, 14));
        t.setBackground(U.ripple(this, 0x00000000, 24));
        t.addView(U.ic(this, icon, color), new LinearLayout.LayoutParams(U.dp(this, 24), U.dp(this, 24)));
        t.setOnClickListener(v -> act(label));
        bottom.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    private ArrayList<File> selFiles() {
        ArrayList<File> l = new ArrayList<>();
        for (String p : sel) l.add(new File(p));
        return l;
    }

    private void act(String a) {
        switch (a) {
            case "All":
                for (Item i : shown) sel.add(i.f.getPath());
                updateSel();
                return;
            case "Share":
                share();
                return;
            case "Move":
                moveDialog();
                return;
            case "Rename": {
                final File f = new File(sel.iterator().next());
                ask("Rename", f.getName(), s -> {
                    File d = new File(f.getParentFile(), s);
                    if (d.exists()) {
                        U.toast(this, "That name already exists");
                    } else if (f.renameTo(d)) {
                        String o = Prefs.orig(this, f.getName());
                        if (o != null) Prefs.orig(this, s, o);
                        sel.clear();
                        loadList();
                    }
                });
                return;
            }
            case "Delete":
                new AlertDialog.Builder(this)
                        .setMessage("Delete " + sel.size() + " item(s) permanently?")
                        .setPositiveButton("Delete", (d, w) -> run("Delete", null))
                        .setNegativeButton("Cancel", null).show();
                return;
            default:
                run(a, null);
        }
    }

    private void run(final String a, final File target) {
        final ArrayList<File> fs = selFiles();
        sel.clear();
        updateSel();
        ex.execute(() -> {
            for (File f : fs) {
                switch (a) {
                    case "Restore":
                        if (f.isDirectory()) Vault.restoreDir(this, f); else Vault.restore(this, f);
                        break;
                    case "Trash": {
                        File d = Vault.unique(Vault.TRASH, f.getName());
                        if (Vault.move(f, d)) Prefs.setDelTime(this, d.getName(), System.currentTimeMillis());
                        break;
                    }
                    case "Put back":
                        Vault.move(f, Vault.unique(Vault.ROOT, f.getName()));
                        break;
                    case "Delete":
                        Vault.deleteRec(f);
                        Prefs.forget(this, f.getName());
                        break;
                    case "Move":
                        if (!f.getParentFile().equals(target)) Vault.move(f, Vault.unique(target, f.getName()));
                        break;
                }
            }
            runOnUiThread(this::loadList);
        });
    }

    private void moveDialog() {
        final ArrayList<File> all = new ArrayList<>(), dirs = new ArrayList<>();
        all.add(Vault.ROOT);
        Vault.walkDirs(Vault.ROOT, all);
        ArrayList<File> picked = selFiles();
        for (File d : all) {
            boolean bad = false; // a folder can't go inside itself
            for (File s : picked)
                if (s.isDirectory() && (d.equals(s) || d.getPath().startsWith(s.getPath() + "/"))) bad = true;
            if (!bad) dirs.add(d);
        }
        String[] names = new String[dirs.size()];
        int cut = Vault.ROOT.getPath().length() + 1;
        for (int i = 0; i < names.length; i++)
            names[i] = dirs.get(i).equals(Vault.ROOT) ? "BlackBox (main)" : dirs.get(i).getPath().substring(cut);
        new AlertDialog.Builder(this).setTitle("Move to").setItems(names,
                (d, i) -> run("Move", dirs.get(i))).show();
    }

    private void share() {
        ArrayList<Uri> us = new ArrayList<>();
        for (File f : selFiles()) us.add(VaultProvider.uriFor(f));
        Intent i = new Intent(us.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        i.setType("*/*");
        if (us.size() == 1) i.putExtra(Intent.EXTRA_STREAM, us.get(0));
        else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
        ClipData cd = ClipData.newRawUri("", us.get(0));
        for (int k = 1; k < us.size(); k++) cd.addItem(new ClipData.Item(us.get(k)));
        i.setClipData(cd);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Share"));
    }

    private void open(Item it) {
        if (it.dir) {
            if (trash) { toggle(it); return; }
            sel.clear();
            cur = it.f;
            search.setText("");
            loadList();
            return;
        }
        if (it.type == 1) {
            ArrayList<String> ps = new ArrayList<>();
            int idx = 0;
            for (Item i : shown) {
                if (!i.dir && i.type == 1) {
                    if (i == it) idx = ps.size();
                    ps.add(i.f.getPath());
                }
            }
            ViewerActivity.LIST = ps;
            startActivity(new Intent(this, ViewerActivity.class).putExtra("i", idx));
            return;
        }
        Intent v = new Intent(Intent.ACTION_VIEW);
        v.setDataAndType(VaultProvider.uriFor(it.f), VaultProvider.mime(it.f));
        v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(v);
        } catch (Exception e) {
            U.toast(this, "No app can open this file");
        }
    }

    // ------------------------------------------------------------ video hold-to-preview

    private void startPreview() {
        if (!holding || previewPos < 0 || previewPos >= shown.size()) return;
        final int pos = previewPos;
        final Item it = shown.get(pos);
        if (it.type != 2) return;
        // the long-press already toggled this tile's selection; undo it so previewing doesn't change the selection
        if (lpPos == pos) {
            String p = it.f.getPath();
            if (lpWas) sel.add(p); else sel.remove(p);
            updateSel();
        }
        grid.post(() -> {
            if (!holding) return;
            View c = grid.getChildAt(pos - grid.getFirstVisiblePosition());
            if (c instanceof Cell) {
                grid.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                previewCell = (Cell) c;
                previewCell.startPreview(it.f);
            }
        });
    }

    private void stopPreview() {
        if (previewCell != null) {
            previewCell.stopPreview();
            previewCell = null;
        }
    }

    // ------------------------------------------------------------ thumbnails

    private Bitmap thumb(Item it, int px) {
        try {
            Size sz = new Size(px, px);
            return it.type == 1 ? ThumbnailUtils.createImageThumbnail(it.f, sz, null)
                    : ThumbnailUtils.createVideoThumbnail(it.f, sz, null);
        } catch (Exception e) {
            return null;
        }
    }

    private void loadThumb(final ImageView iv, final Item it, final int px) {
        final String key = it.f.getPath() + "|" + it.time + "|" + px;
        iv.setTag(key);
        iv.setImageDrawable(null);
        Bitmap b = cache.get(key);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        try {
            ex.execute(() -> {
                final Bitmap t = thumb(it, px);
                if (t != null) {
                    cache.put(key, t);
                    iv.post(() -> { if (key.equals(iv.getTag())) iv.setImageBitmap(t); });
                }
            });
        } catch (Exception ignored) {
        }
    }

    private String sub(Item it, boolean details) {
        String date = DateFormat.format("MMM d, yyyy", it.time).toString();
        if (it.dir) {
            String[] l = it.f.list();
            int n = l == null ? 0 : l.length;
            return n + (n == 1 ? " item" : " items");
        }
        String size = Formatter.formatShortFileSize(this, it.size);
        if (!details) return size + " \u00B7 " + date;
        String type = it.type == 1 ? "Image" : it.type == 2 ? "Video" : Vault.ext(it.name).toUpperCase() + " file";
        return type + " \u00B7 " + size + "\n" + date;
    }

    // ------------------------------------------------------------ grid cell

    private class Cell extends FrameLayout {
        final ImageView iv, mid, badge, chk;
        final TextView lbl;
        TextureView tv;
        MediaPlayer mp;
        Runnable loop;

        Cell(Context c) {
            super(c);
            iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(U.CARD);
            addView(iv, new LayoutParams(-1, -1));
            U.clip(this, 16);
            mid = new ImageView(c);
            LayoutParams mlp = new LayoutParams(U.dp(c, 38), U.dp(c, 38), Gravity.CENTER);
            mlp.bottomMargin = U.dp(c, 14);
            addView(mid, mlp);
            lbl = U.tv(c, "", 11, U.FG);
            lbl.setGravity(Gravity.CENTER);
            lbl.setMaxLines(2);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            lbl.setPadding(U.dp(c, 6), 0, U.dp(c, 6), U.dp(c, 8));
            addView(lbl, new LayoutParams(-1, -2, Gravity.BOTTOM));
            badge = U.ic(c, R.drawable.ic_play, U.FG);
            badge.setBackground(U.round(c, 0x99000000, 12));
            badge.setPadding(U.dp(c, 5), U.dp(c, 5), U.dp(c, 5), U.dp(c, 5));
            LayoutParams blp = new LayoutParams(U.dp(c, 24), U.dp(c, 24), Gravity.BOTTOM | Gravity.START);
            blp.setMargins(U.dp(c, 8), 0, 0, U.dp(c, 8));
            addView(badge, blp);
            chk = U.ic(c, R.drawable.ic_check, U.BG);
            chk.setBackground(U.round(c, U.ACC, 11));
            chk.setPadding(U.dp(c, 4), U.dp(c, 4), U.dp(c, 4), U.dp(c, 4));
            LayoutParams clp = new LayoutParams(U.dp(c, 22), U.dp(c, 22), Gravity.TOP | Gravity.END);
            clp.setMargins(0, U.dp(c, 8), U.dp(c, 8), 0);
            addView(chk, clp);
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, w); // square tiles
        }

        void bind(final Item it, boolean selected) {
            stopPreview();
            boolean media = !it.dir && it.type != 0;
            mid.setVisibility(media ? GONE : VISIBLE);
            if (media) {
                lbl.setVisibility(GONE);
                badge.setVisibility(it.type == 2 ? VISIBLE : GONE);
                loadThumb(iv, it, tsz());
                if (it.type == 2 && Prefs.autoPreview(getContext()) && Prefs.view(MainActivity.this) == 0) {
                    startPreview(it.f);
                }
            } else {
                iv.setTag(null);
                iv.setImageDrawable(null);
                badge.setVisibility(GONE);
                lbl.setText(it.name);
                lbl.setVisibility(VISIBLE);
                mid.setImageResource(it.dir ? R.drawable.ic_folder : R.drawable.ic_file);
                mid.setColorFilter(it.dir ? 0xFF7CB7FF : U.DIM);
            }
            iv.setAlpha(selected ? 0.6f : 1f);
            setScaleX(selected ? 0.9f : 1f);
            setScaleY(selected ? 0.9f : 1f);
            chk.setVisibility(selected ? VISIBLE : GONE);
        }

        void startPreview(final File f) {
            stopPreview();
            final TextureView t = new TextureView(getContext());
            tv = t;
            addView(t, 1, new LayoutParams(-1, -1));
            t.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(SurfaceTexture st, int sw, int sh) {
                    try {
                        final MediaPlayer m = new MediaPlayer();
                        mp = m;
                        m.setDataSource(f.getPath());
                        m.setSurface(new Surface(st));
                        m.setVolume(0f, 0f);
                        m.setOnPreparedListener(pl -> {
                            if (mp != pl) return;
                            final int start = Math.max(0, pl.getDuration() / 8);
                            fitVideo(t, pl.getVideoWidth(), pl.getVideoHeight());
                            pl.seekTo(start);
                            pl.start();
                            loop = new Runnable() { // keep it a short ~5 s looping preview
                                @Override
                                public void run() {
                                    try {
                                        if (mp == pl) {
                                            pl.seekTo(start);
                                            postDelayed(this, 5000);
                                        }
                                    } catch (Exception ignored) {
                                    }
                                }
                            };
                            postDelayed(loop, 5000);
                        });
                        m.setOnErrorListener((pl, what, extra) -> { stopPreview(); return true; });
                        m.prepareAsync();
                    } catch (Exception e) {
                        stopPreview();
                    }
                }

                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int a, int b) { }
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
            });
        }

        private void fitVideo(TextureView t, int vw, int vh) {
            int w = t.getWidth(), h = t.getHeight();
            if (vw == 0 || vh == 0 || w == 0 || h == 0) return;
            float s = Math.max((float) w / vw, (float) h / vh);
            Matrix m = new Matrix();
            m.setScale(s * vw / w, s * vh / h, w / 2f, h / 2f); // center-crop like the thumbnail
            t.setTransform(m);
        }

        void stopPreview() {
            if (loop != null) { removeCallbacks(loop); loop = null; }
            if (mp != null) {
                try { mp.stop(); } catch (Exception ignored) { }
                mp.release();
                mp = null;
            }
            if (tv != null) {
                removeView(tv);
                tv = null;
            }
        }
    }

    // ------------------------------------------------------------ list / details row

    private class Row extends LinearLayout {
        final FrameLayout tf;
        final ImageView iv, ic, chk;
        final TextView name, sub;

        Row(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(U.dp(c, 10), U.dp(c, 10), U.dp(c, 14), U.dp(c, 10));
            tf = new FrameLayout(c);
            iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(0xFF1F1F22);
            tf.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            ic = new ImageView(c);
            tf.addView(ic, new FrameLayout.LayoutParams(U.dp(c, 26), U.dp(c, 26), Gravity.CENTER));
            U.clip(tf, 12);
            addView(tf, new LayoutParams(U.dp(c, 56), U.dp(c, 56)));
            LinearLayout t = new LinearLayout(c);
            t.setOrientation(VERTICAL);
            t.setPadding(U.dp(c, 14), 0, U.dp(c, 8), 0);
            name = U.tv(c, "", 15, U.FG);
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            sub = U.tv(c, "", 12, U.DIM);
            sub.setPadding(0, U.dp(c, 3), 0, 0);
            t.addView(name);
            t.addView(sub);
            addView(t, new LayoutParams(0, -2, 1f));
            chk = U.ic(c, R.drawable.ic_check, U.BG);
            chk.setBackground(U.round(c, U.ACC, 12));
            chk.setPadding(U.dp(c, 5), U.dp(c, 5), U.dp(c, 5), U.dp(c, 5));
            addView(chk, new LayoutParams(U.dp(c, 24), U.dp(c, 24)));
        }

        void bind(Item it, boolean selected, boolean details) {
            int sz = U.dp(getContext(), details ? 76 : 56);
            LayoutParams lp = (LayoutParams) tf.getLayoutParams();
            lp.width = sz;
            lp.height = sz;
            tf.setLayoutParams(lp);
            name.setText(it.name);
            sub.setText(sub(it, details));
            sub.setMaxLines(details ? 3 : 1);
            if (!it.dir && it.type != 0) {
                ic.setVisibility(GONE);
                loadThumb(iv, it, details ? 220 : 160);
            } else {
                iv.setTag(null);
                iv.setImageDrawable(null);
                ic.setVisibility(VISIBLE);
                ic.setImageResource(it.dir ? R.drawable.ic_folder : R.drawable.ic_file);
                ic.setColorFilter(it.dir ? 0xFF7CB7FF : U.DIM);
            }
            setBackground(U.round(getContext(), selected ? 0xFF1B2B40 : U.CARD, 18));
            chk.setVisibility(selected ? VISIBLE : GONE);
        }
    }
}
