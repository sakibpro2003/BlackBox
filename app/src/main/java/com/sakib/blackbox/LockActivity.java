package com.sakib.blackbox;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Black lock screen shown over a locked app until biometrics succeed. */
public class LockActivity extends Activity {
    static volatile boolean showing;

    private String pkg = "";
    private boolean busy;
    private TextView name;
    private ImageView icon;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        showing = true;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(U.BG);
        icon = new ImageView(this);
        U.clip(icon, 18);
        root.addView(icon, new LinearLayout.LayoutParams(U.dp(this, 72), U.dp(this, 72)));
        name = U.tv(this, "", 20, U.FG);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, U.dp(this, 16), 0, U.dp(this, 4));
        root.addView(name);
        TextView sub = U.tv(this, "Locked by BlackBox", 13, U.DIM);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 0, 0, U.dp(this, 28));
        root.addView(sub);
        TextView btn = U.btn(this, "Unlock");
        btn.setBackground(U.round(this, U.FG, 28));
        btn.setTextColor(U.BG);
        btn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btn.setPadding(U.dp(this, 40), U.dp(this, 12), U.dp(this, 40), U.dp(this, 12));
        btn.setOnClickListener(v -> prompt());
        root.addView(btn);
        setContentView(root);
        load(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        load(i);
    }

    private void load(Intent i) {
        String p = i.getStringExtra("pkg");
        pkg = p == null ? "" : p;
        try {
            PackageManager pm = getPackageManager();
            name.setText(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
            Drawable d = pm.getApplicationIcon(pkg);
            icon.setImageDrawable(d);
        } catch (Exception e) {
            name.setText("Locked app");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!busy) prompt();
    }

    private void prompt() {
        if (busy) return;
        busy = true;
        Auth.prompt(this, "Unlock " + name.getText(), () -> {
            busy = false;
            AppLockService.unlock(pkg);
            finish();
        }, () -> busy = false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!busy && !isFinishing()) finish(); // user left the lock screen
    }

    @Override
    public void onBackPressed() {
        home();
    }

    private void home() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    @Override
    protected void onDestroy() {
        showing = false;
        super.onDestroy();
    }
}
