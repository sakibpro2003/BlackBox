package com.sakib.blackbox;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ViewerActivity extends Activity {
    static ArrayList<String> LIST = new ArrayList<>();

    private int idx, token;
    private ZoomView zv;
    private TextView label;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        idx = getIntent().getIntExtra("i", 0);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(U.BG);
        zv = new ZoomView(this);
        zv.swipe = d -> go(d);
        root.addView(zv, new FrameLayout.LayoutParams(-1, -1));
        label = U.tv(this, "", 13, U.FG);
        label.setBackgroundColor(0x99000000);
        label.setPadding(U.dp(this, 14), U.dp(this, 10), U.dp(this, 14), U.dp(this, 10));
        root.addView(label, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        setContentView(root);
        if (LIST.isEmpty()) { finish(); return; }
        show(idx);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!MainActivity.fresh(this)) finish();
    }

    @Override
    protected void onPause() {
        MainActivity.leftAt = System.currentTimeMillis();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ex.shutdownNow();
        super.onDestroy();
    }

    private void go(int d) {
        int n = idx + d;
        if (n < 0 || n >= LIST.size()) return;
        idx = n;
        show(n);
    }

    private void show(int i) {
        final int t = ++token;
        final File f = new File(LIST.get(i));
        label.setText((i + 1) + " / " + LIST.size() + "   " + f.getName());
        ex.execute(() -> {
            final Bitmap bmp = decode(f);
            runOnUiThread(() -> { if (t == token && bmp != null) zv.setBmp(bmp); });
        });
    }

    private Bitmap decode(File f) {
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (dec, info, src) -> {
                int m = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                dec.setTargetSampleSize(Math.max(1, m / 2600));
            });
        } catch (Throwable e) {
            return null;
        }
    }
}
