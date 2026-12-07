package com.hypermation.launcher;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

/** Floating assistive orb. Drag it anywhere. Tap it and a ring of actions opens around it (also draggable). */
final class FloatBall extends View {
    private static final String[] GLYPH = {"\u2302", "\u2039", "\u25A2", "\u25CE", "\u25BE",
            "\u2702", "\u2744", "\u25CF", "\uD83D\uDD12", "\u229E"};
    private static final String[] LABEL = {"Home", "Back", "Recents", "Control", "Alerts",
            "Shot", "Freeze", "Record", "Lock", "Apps"};

    private final HyperService svc;
    private final AnimConfig cfg;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float d;
    private final int slop;
    private final float r, menuR, itemR, openHalf;
    private boolean open, moved, attached;
    private int cx, cy, hit, pressed = -1;
    private float downX, downY;
    private int startCx, startCy;
    private final Runnable dim = () -> { if (!open) animate().alpha(0.55f).setDuration(300).start(); };

    FloatBall(HyperService svc, AnimConfig cfg) {
        super(svc);
        this.svc = svc;
        this.cfg = cfg;
        wm = (WindowManager) svc.getSystemService(android.content.Context.WINDOW_SERVICE);
        d = svc.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(svc).getScaledTouchSlop();
        r = d * (cfg.ballSize == 0 ? 20 : cfg.ballSize == 1 ? 26 : 33);
        menuR = 108f * d;
        itemR = 27f * d;
        openHalf = menuR + itemR + 16f * d;
        tx.setTextAlign(Paint.Align.CENTER);
        lp = new WindowManager.LayoutParams((int) (2 * r), (int) (2 * r),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        cx = cfg.ballX >= 0 ? cfg.ballX : (int) (sw - r * 0.55f);
        cy = cfg.ballY >= 0 ? cfg.ballY : (int) (sh * 0.45f);
    }

    void attach() {
        place();
        try { wm.addView(this, lp); attached = true; } catch (Throwable ignored) { }
        postDelayed(dim, 2500);
    }

    void detach() {
        removeCallbacks(dim);
        if (attached) { try { wm.removeView(this); } catch (Throwable ignored) { } attached = false; }
    }

    private void place() {
        int size = (int) (open ? 2 * openHalf : 2 * r);
        lp.width = size;
        lp.height = size;
        lp.x = cx - size / 2;
        lp.y = cy - size / 2;
        if (attached) { try { wm.updateViewLayout(this, lp); } catch (Throwable ignored) { } }
    }

    private int count() { return GLYPH.length; }

    private int hitTest(float x, float y) {
        float mx = getWidth() / 2f, my = getHeight() / 2f;
        if (!open) return -2;
        float dc = (float) Math.hypot(x - mx, y - my);
        if (dc <= r) return -2;
        for (int i = 0; i < count(); i++) {
            double a = Math.toRadians(-90.0 + i * 360.0 / count());
            float ix = mx + (float) Math.cos(a) * menuR, iy = my + (float) Math.sin(a) * menuR;
            if (Math.hypot(x - ix, y - iy) <= itemR + 4 * d) return i;
        }
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                startCx = cx;
                startCy = cy;
                moved = false;
                hit = hitTest(e.getX(), e.getY());
                pressed = hit >= 0 ? hit : -1;
                removeCallbacks(dim);
                animate().alpha(1f).setDuration(120).start();
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!moved && Math.hypot(dx, dy) > slop * 1.5f) { moved = true; pressed = -1; }
                if (moved && hit != -1) {
                    int sw = getResources().getDisplayMetrics().widthPixels;
                    int sh = getResources().getDisplayMetrics().heightPixels;
                    cx = (int) Math.max(r * 0.4f, Math.min(sw - r * 0.4f, startCx + dx));
                    cy = (int) Math.max(r, Math.min(sh - r, startCy + dy));
                    place();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                int h = hit;
                boolean cancel = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                pressed = -1;
                if (moved) {
                    if (!open) snap();
                    save();
                } else if (!cancel) {
                    if (h == -2) toggle();
                    else if (h >= 0) { setOpen(false); svc.act(h); }
                    else setOpen(false);
                }
                invalidate();
                if (!open) postDelayed(dim, 2500);
                return true;
            default:
                return true;
        }
    }

    private void toggle() { setOpen(!open); }

    private void setOpen(boolean o) {
        open = o;
        place();
        invalidate();
    }

    private void snap() {
        int sw = getResources().getDisplayMetrics().widthPixels;
        final int from = cx;
        final int to = cx < sw / 2 ? (int) (r * 0.55f) : (int) (sw - r * 0.55f);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(240);
        a.addUpdateListener(v -> {
            cx = (int) (from + (to - from) * (Float) v.getAnimatedValue());
            place();
        });
        a.start();
    }

    private void save() {
        cfg.ballX = cx;
        cfg.ballY = cy;
        cfg.saveBall();
    }

    @Override protected void onDraw(Canvas c) {
        float mx = getWidth() / 2f, my = getHeight() / 2f;
        if (open) {
            p.setShader(new RadialGradient(mx, my, openHalf, new int[]{0x99101624, 0x66101624, 0x00101624},
                    new float[]{0f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(mx, my, openHalf, p);
            p.setShader(null);
            for (int i = 0; i < count(); i++) {
                double a = Math.toRadians(-90.0 + i * 360.0 / count());
                float ix = mx + (float) Math.cos(a) * menuR, iy = my + (float) Math.sin(a) * menuR;
                float rr = i == pressed ? itemR * 1.12f : itemR;
                glassCircle(c, ix, iy, rr, i == pressed);
                tx.setColor(0xFFFFFFFF);
                tx.setTextSize(19f * d);
                c.drawText(GLYPH[i], ix, iy + 7f * d, tx);
                tx.setTextSize(9f * d);
                tx.setColor(0xCCFFFFFF);
                c.drawText(LABEL[i], ix, iy + itemR + 11f * d, tx);
            }
        }
        // the orb
        glassCircle(c, mx, my, r * 0.96f, false);
        p.setShader(new RadialGradient(mx - r * 0.2f, my - r * 0.25f, r * 0.6f,
                new int[]{0xFFB6D2FF, 0xFF4C8DFF, 0xFF7B4DFF}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(mx, my, r * 0.46f, p);
        p.setShader(null);
    }

    private void glassCircle(Canvas c, float x, float y, float rad, boolean on) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(on ? 0x66FFFFFF : 0x3AFFFFFF);
        c.drawCircle(x, y, rad, p);
        p.setShader(new LinearGradient(x, y - rad, x, y, 0x77FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, rad, p);
        p.setShader(new LinearGradient(x - rad, y - rad, x + rad, y + rad,
                new int[]{0xDDFFFFFF, 0x18FFFFFF, 0x18FFFFFF, 0x99FFFFFF}, null, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.4f * d);
        c.drawCircle(x, y, rad - d, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }
}
