package com.hypermation.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * The Zoom Animation overlay. One lightweight view, one ValueAnimator,
 * no allocations while animating.
 * p = 0 -> origin rect, p = 1 -> full screen.
 * Size and position follow their own smoothing curves (Smooth size / Smooth position).
 */
final class ZoomView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrim = new Paint();
    private final RectF from = new RectF();
    private final RectF cur = new RectF();
    private Drawable icon;
    private int color = 0xFF2F7BFF;
    private float p, cornerStart, cornerEnd, sizeAmt, posAmt;
    private int level;
    private boolean glass;
    private View depth;
    private ValueAnimator anim;
    private boolean launched;

    ZoomView(Context c) {
        super(c);
        scrim.setColor(Color.BLACK);
        setClickable(false); // taps go through, so you can open another app at any moment
    }

    void prepare(Drawable ic, int col, RectF originRect, AnimConfig cfg, View depthTarget) {
        Drawable.ConstantState cs = ic.getConstantState();
        icon = cs != null ? cs.newDrawable().mutate() : ic;
        color = col;
        from.set(originRect);
        level = cfg.level;
        depth = depthTarget;
        glass = cfg.style == 9;
        sizeAmt = cfg.sizeSmooth / 100f;
        posAmt = cfg.posSmooth / 100f;
        float density = getResources().getDisplayMetrics().density;
        cornerStart = Math.min(cfg.cornerStartDp * density,
                Math.min(from.width(), from.height()) / 2f);
        cornerEnd = cfg.endCorner(density);
        p = 0f;
    }

    /** @param launchAt fraction of the animation when launch runs (0 = now, 1 = end, <0 = never) */
    void play(final boolean open, final AnimConfig cfg, final float launchAt,
              final Runnable launch, final Runnable end) {
        if (anim != null) anim.cancel();
        launched = false;
        if (depth != null && level >= 3) depth.setLayerType(LAYER_TYPE_HARDWARE, null);

        p = open ? 0f : 1f;
        if (launch != null && launchAt == 0f) {
            launched = true;
            launch.run();
        }

        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(cfg.effectiveDuration(open));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(va -> {
            float t = va.getAnimatedFraction();
            float f = cfg.interpolate(t);
            p = open ? f : 1f - f;
            if (!launched && launch != null && launchAt >= 0f && t >= launchAt) {
                launched = true;
                launch.run();
            }
            applyDepth();
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;

            @Override public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override public void onAnimationEnd(Animator animation) {
                if (canceled) return;
                p = open ? 1f : 0f;
                if (!launched && launch != null && launchAt >= 0f) {
                    launched = true;
                    launch.run();
                }
                applyDepth();
                invalidate();
                if (end != null) end.run();
            }
        });
        anim = a;
        a.start();
    }

    float progress() { return clamp(p); }

    boolean hasLaunched() { return launched; }

    /** Turn around from wherever the animation is right now. Never launches the app afterwards. */
    void reverse(final AnimConfig cfg, final Runnable end) {
        if (anim != null) anim.cancel();
        launched = true; // a pending launch is dropped
        final float start = clamp(p);
        if (start <= 0.001f) { p = 0f; invalidate(); if (end != null) end.run(); return; }
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Math.max(80, (int) (cfg.effectiveDuration(false) * (0.35f + 0.65f * start))));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(va -> {
            p = start * (1f - cfg.interpolate(va.getAnimatedFraction()));
            applyDepth();
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;
            @Override public void onAnimationCancel(Animator animation) { canceled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (canceled) return;
                p = 0f;
                applyDepth();
                invalidate();
                if (end != null) end.run();
            }
        });
        anim = a;
        a.start();
    }

    /** Stop everything and give the home screen back its normal look. */
    void release() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (depth != null) {
            depth.setScaleX(1f);
            depth.setScaleY(1f);
            depth.setAlpha(1f);
            depth.setLayerType(LAYER_TYPE_NONE, null);
        }
    }

    private void applyDepth() {
        if (depth == null || level < 3) return;
        float c = clamp(p);
        float s = 1f - 0.05f * c;
        depth.setScaleX(s);
        depth.setScaleY(s);
        depth.setAlpha(1f - 0.3f * c);
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    @Override protected void onDraw(Canvas c) {
        final float w = getWidth();
        final float h = getHeight();
        final float cp = clamp(p);
        final float sp = Math.max(AnimConfig.ease(p, sizeAmt), -0.05f); // size progress
        final float pp = Math.max(AnimConfig.ease(p, posAmt), -0.05f);  // position progress

        final float cw = from.width() + (w - from.width()) * sp;
        final float ch = from.height() + (h - from.height()) * sp;
        final float cx = from.centerX() + (w / 2f - from.centerX()) * pp;
        final float cy = from.centerY() + (h / 2f - from.centerY()) * pp;
        cur.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);
        if (cw <= 0f || ch <= 0f) return;

        // dim the home screen a little while moving (High / Ultra)
        if (level >= 2) {
            int a = (int) (80f * 4f * cp * (1f - cp));
            if (a > 0) {
                scrim.setAlpha(a);
                c.drawRect(0, 0, w, h, scrim);
            }
        }

        float corner;
        if (level == 0) corner = cp >= 1f ? 0f : cornerStart;
        else corner = cornerStart + (cornerEnd - cornerStart) * clamp(sp);
        corner = Math.min(corner, Math.min(cw, ch) / 2f);

        float alpha = glass ? 215f + 40f * clamp((cp - 0.85f) * 6.67f) : 255f;
        fill.setColor(color);
        fill.setAlpha((int) (alpha * clamp(cp * 5f)));
        c.drawRoundRect(cur, corner, corner, fill);

        int ia = level == 0 ? (cp < 0.5f ? 255 : 0) : (int) (255f * (1f - clamp(cp * 1.8f)));
        if (icon != null && ia > 0) {
            float s = from.width() * (1f - cp) + Math.min(w, h) * 0.28f * cp;
            icon.setBounds((int) (cx - s / 2f), (int) (cy - s / 2f),
                    (int) (cx + s / 2f), (int) (cy + s / 2f));
            icon.setAlpha(ia);
            icon.draw(c);
        }
    }
}
