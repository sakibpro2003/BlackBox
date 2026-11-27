package com.sakib.blackbox;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen black PIN pad: verify an existing PIN, or set a new one (4-8 digits, confirmed twice). */
final class PinDialog extends Dialog {
    private final boolean setup;
    private final Runnable ok, fail;
    private final StringBuilder cur = new StringBuilder();
    private String first;
    private boolean finished;
    private TextView title, dots, msg;

    static void verify(Activity a, String t, Runnable ok, Runnable fail) {
        new PinDialog(a, false, t, ok, fail).show();
    }

    static void setup(Activity a, Runnable ok, Runnable fail) {
        new PinDialog(a, true, "Set a PIN", ok, fail).show();
    }

    private PinDialog(Activity a, boolean setup, String t, Runnable ok, Runnable fail) {
        super(a, R.style.PinTheme);
        this.setup = setup;
        this.ok = ok;
        this.fail = fail;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        WindowManager.LayoutParams ap = a.getWindow().getAttributes();
        lp.preferredDisplayModeId = ap.preferredDisplayModeId;
        lp.preferredRefreshRate = ap.preferredRefreshRate;
        getWindow().setAttributes(lp);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(build(t));
        setCancelable(true);
        setOnCancelListener(d -> { if (!finished) fail.run(); });
    }

    private View build(String t) {
        Context c = getContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(U.BG);

        ImageView lock = U.ic(c, R.drawable.ic_lock, U.FG);
        root.addView(lock, new LinearLayout.LayoutParams(U.dp(c, 30), U.dp(c, 30)));
        title = U.tv(c, t, 22, U.FG);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, U.dp(c, 14), 0, U.dp(c, 6));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        msg = U.tv(c, " ", 13, U.RED);
        msg.setGravity(Gravity.CENTER);
        root.addView(msg, new LinearLayout.LayoutParams(-1, -2));
        dots = U.tv(c, "", 26, U.FG);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, U.dp(c, 10), 0, U.dp(c, 24));
        root.addView(dots, new LinearLayout.LayoutParams(-1, -2));

        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"del", "0", "ok"}};
        for (String[] r : rows) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER);
            for (String k : r) row.addView(key(c, k));
            root.addView(row);
        }
        update();
        return root;
    }

    private View key(Context c, String k) {
        int sz = U.dp(c, 76);
        FrameLayout f = new FrameLayout(c);
        f.setBackground(U.ripple(c, U.CARD, 38));
        if (k.equals("del")) {
            f.addView(U.ic(c, R.drawable.ic_backspace, U.FG),
                    new FrameLayout.LayoutParams(U.dp(c, 26), U.dp(c, 26), Gravity.CENTER));
        } else if (k.equals("ok")) {
            f.addView(U.ic(c, R.drawable.ic_check, U.ACC),
                    new FrameLayout.LayoutParams(U.dp(c, 28), U.dp(c, 28), Gravity.CENTER));
        } else {
            TextView t = U.tv(c, k, 26, U.FG);
            t.setGravity(Gravity.CENTER);
            f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        }
        f.setOnClickListener(v -> {
            if (k.equals("del")) del();
            else if (k.equals("ok")) confirm();
            else digit(k.charAt(0));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
        lp.setMargins(U.dp(c, 10), U.dp(c, 7), U.dp(c, 10), U.dp(c, 7));
        f.setLayoutParams(lp);
        return f;
    }

    private void update() {
        int slots = Math.max(cur.length(), setup ? 4 : Math.max(4, Prefs.pinLen(getContext())));
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < slots; i++) s.append(i < cur.length() ? "\u25CF" : "\u25CB").append(' ');
        dots.setText(s.toString().trim());
    }

    private void digit(char d) {
        if (cur.length() >= 8) return;
        msg.setText(" ");
        cur.append(d);
        update();
        if (!setup) tryVerify(false);
    }

    private void del() {
        if (cur.length() > 0) {
            cur.setLength(cur.length() - 1);
            update();
        }
    }

    private void confirm() {
        if (!setup) { tryVerify(true); return; }
        if (cur.length() < 4) { msg.setText("Use at least 4 digits"); return; }
        if (first == null) {
            first = cur.toString();
            cur.setLength(0);
            title.setText("Confirm PIN");
            update();
        } else if (first.equals(cur.toString())) {
            Prefs.setPin(getContext(), first);
            finished = true;
            dismiss();
            ok.run();
        } else {
            msg.setText("PINs don't match, try again");
            first = null;
            cur.setLength(0);
            title.setText("Set a PIN");
            update();
        }
    }

    private void tryVerify(boolean force) {
        String s = cur.toString();
        if (Prefs.checkPin(getContext(), s)) {
            finished = true;
            dismiss();
            ok.run();
        } else if (force || s.length() >= Prefs.pinLen(getContext())) {
            msg.setText("Wrong PIN");
            cur.setLength(0);
            update();
        }
    }
}
