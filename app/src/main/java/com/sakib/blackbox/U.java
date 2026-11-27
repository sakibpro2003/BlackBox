package com.sakib.blackbox;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

final class U {
    static final int BG = 0xFF000000, FG = 0xFFFFFFFF, DIM = 0xFF8E8E93,
            LINE = 0xFF1C1C1E, SURF = 0xFF0E0E10, CARD = 0xFF151517, ACC = 0xFF4DA3FF, RED = 0xFFFF5A5F;

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static void setup(Activity a, boolean secure) {
        if (secure) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        hz(a);
    }

    /** Ask the system for the highest refresh rate (120Hz on the S20) at the current resolution. */
    static void hz(Activity a) {
        try {
            WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            Display d = a.getDisplay();
            if (d != null) {
                Display.Mode cur = d.getMode();
                Display.Mode best = cur;
                for (Display.Mode m : d.getSupportedModes()) {
                    if (m.getPhysicalWidth() == cur.getPhysicalWidth()
                            && m.getPhysicalHeight() == cur.getPhysicalHeight()
                            && m.getRefreshRate() > best.getRefreshRate()) best = m;
                }
                lp.preferredDisplayModeId = best.getModeId();
                lp.preferredRefreshRate = best.getRefreshRate();
            } else {
                lp.preferredRefreshRate = 120f;
            }
            a.getWindow().setAttributes(lp);
        } catch (Throwable ignored) {
        }
    }

    static TextView tv(Context c, String s, float sp, int col) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(col);
        return t;
    }

    static TextView btn(Context c, String s) {
        TextView t = tv(c, s, 15, FG);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return t;
    }

    static GradientDrawable round(Context c, int color, float rdp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, rdp));
        return g;
    }

    static Drawable ripple(Context c, int color, float rdp) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                round(c, color, rdp), round(c, 0xFFFFFFFF, rdp));
    }

    /** Round the corners of any view (clips its content too). */
    static void clip(View v, float rdp) {
        final float r = dp(v.getContext(), rdp);
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View vw, Outline o) {
                o.setRoundRect(0, 0, vw.getWidth(), vw.getHeight(), r);
            }
        });
    }

    static ImageView ic(Context c, int res, int tint) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setColorFilter(tint);
        return i;
    }

    /** Round icon button (44dp). */
    static FrameLayout iconBtn(Context c, int res) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(ripple(c, CARD, 22));
        f.addView(ic(c, res, FG), new FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER));
        return f;
    }

    static TextView icon(Context c, String s) {
        TextView t = tv(c, s, 18, FG);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ripple(c, CARD, 22));
        return t;
    }

    static LinearLayout.LayoutParams iconLp(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44));
        p.setMargins(dp(c, 8), 0, 0, 0);
        return p;
    }

    static GradientDrawable border(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000);
        g.setStroke(dp(c, 1), 0xFF3A3A3C);
        g.setCornerRadius(dp(c, 24));
        return g;
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }
}
