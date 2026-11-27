package com.sakib.blackbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/** Minimal pinch-zoom / pan / double-tap / swipe image view. */
class ZoomView extends ImageView {
    interface Swipe { void onSwipe(int dir); }

    Swipe swipe;
    private final Matrix m = new Matrix();
    private final float[] v = new float[9];
    private float base = 1f;
    private int bw, bh;
    private final ScaleGestureDetector sd;
    private final GestureDetector gd;

    ZoomView(Context c) {
        super(c);
        setScaleType(ScaleType.MATRIX);
        sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float cur = scale();
                float f = d.getScaleFactor();
                if (cur * f < base) f = base / cur;
                if (cur * f > base * 8) f = base * 8 / cur;
                m.postScale(f, f, d.getFocusX(), d.getFocusY());
                apply();
                return true;
            }
        });
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (scale() > base * 1.02f) {
                    m.postTranslate(-dx, -dy);
                    apply();
                }
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (scale() <= base * 1.02f && Math.abs(vx) > Math.abs(vy)
                        && Math.abs(vx) > 900 && swipe != null) swipe.onSwipe(vx < 0 ? 1 : -1);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (scale() > base * 1.02f) {
                    fit();
                } else {
                    m.postScale(2.5f, 2.5f, e.getX(), e.getY());
                    apply();
                }
                return true;
            }
        });
    }

    void setBmp(Bitmap b) {
        bw = b.getWidth();
        bh = b.getHeight();
        setImageBitmap(b);
        fit();
    }

    private float scale() {
        m.getValues(v);
        return v[Matrix.MSCALE_X];
    }

    private void fit() {
        if (bw == 0 || getWidth() == 0) return;
        base = Math.min((float) getWidth() / bw, (float) getHeight() / bh);
        m.reset();
        m.postScale(base, base);
        m.postTranslate((getWidth() - bw * base) / 2f, (getHeight() - bh * base) / 2f);
        setImageMatrix(m);
    }

    private void apply() {
        m.getValues(v);
        float s = v[Matrix.MSCALE_X], tx = v[Matrix.MTRANS_X], ty = v[Matrix.MTRANS_Y];
        float w = bw * s, h = bh * s;
        float nx = w <= getWidth() ? (getWidth() - w) / 2f
                : Math.min(0f, Math.max(getWidth() - w, tx));
        float ny = h <= getHeight() ? (getHeight() - h) / 2f
                : Math.min(0f, Math.max(getHeight() - h, ty));
        m.postTranslate(nx - tx, ny - ty);
        setImageMatrix(m);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        fit();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        sd.onTouchEvent(e);
        if (!sd.isInProgress()) gd.onTouchEvent(e);
        return true;
    }
}
