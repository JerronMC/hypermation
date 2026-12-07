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
 * p = 0 -> app icon position, p = 1 -> full screen.
 */
final class ZoomView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrim = new Paint();
    private final RectF from = new RectF();
    private final RectF cur = new RectF();
    private Drawable icon;
    private int color = 0xFF2F7BFF;
    private float p;
    private float cornerStart;
    private float cornerEnd;
    private int level;
    private View depth;
    private ValueAnimator anim;
    private boolean launched;

    ZoomView(Context c) {
        super(c);
        scrim.setColor(Color.BLACK);
        setClickable(true); // swallow touches while the overlay exists
    }

    void prepare(Drawable ic, int col, RectF iconRect, AnimConfig cfg, View depthTarget) {
        Drawable.ConstantState cs = ic.getConstantState();
        icon = cs != null ? cs.newDrawable().mutate() : ic;
        color = col;
        from.set(iconRect);
        level = cfg.level;
        depth = depthTarget;
        float density = getResources().getDisplayMetrics().density;
        cornerStart = Math.min(from.width(), from.height()) * 0.24f;
        cornerEnd = cfg.endCorner(density);
        p = 0f;
    }

    /**
     * @param launchAt fraction of the animation when launch runs (0 = immediately, 1 = at end, <0 = never)
     */
    void play(final boolean open, final AnimConfig cfg, final float launchAt,
              final Runnable launch, final Runnable end) {
        if (anim != null) anim.cancel();
        launched = false;
        if (depth != null && level >= 3) depth.setLayerType(LAYER_TYPE_HARDWARE, null);

        p = open ? 0f : 1f;
        if (launch != null && launchAt >= 0f && launchAt <= 0f) {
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
        final float rp = Math.max(p, -0.05f);

        cur.left = from.left * (1f - rp);
        cur.top = from.top * (1f - rp);
        cur.right = from.right + (w - from.right) * rp;
        cur.bottom = from.bottom + (h - from.bottom) * rp;
        if (cur.right <= cur.left || cur.bottom <= cur.top) return;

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
        else corner = cornerStart + (cornerEnd - cornerStart) * cp;
        corner = Math.min(corner, Math.min(cur.width(), cur.height()) / 2f);

        fill.setColor(color);
        fill.setAlpha((int) (255f * clamp(cp * 5f)));
        c.drawRoundRect(cur, corner, corner, fill);

        int ia = level == 0 ? (cp < 0.5f ? 255 : 0) : (int) (255f * (1f - clamp(cp * 1.8f)));
        if (icon != null && ia > 0) {
            float s = from.width() * (1f - cp) + Math.min(w, h) * 0.28f * cp;
            float cx = cur.centerX();
            float cy = cur.centerY();
            icon.setBounds((int) (cx - s / 2f), (int) (cy - s / 2f),
                    (int) (cx + s / 2f), (int) (cy + s / 2f));
            icon.setAlpha(ia);
            icon.draw(c);
        }
    }
}
