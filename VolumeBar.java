package com.hypermation.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

/**
 * iOS style volume pill. Drag inside it to change volume, tap the three dots to open
 * Volume / Notification / Clock, slide the bottom bar to start a timer.
 * Side and size come from the settings.
 */
final class VolumeBar extends View {
    private static final int[] STREAMS = {AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM};
    private static final String[] NAMES = {"Volume", "Notification", "Clock"};
    private static final int NONE = -1, DOTS = 10, TIMER = 11;

    private final AudioManager am;
    private final AnimConfig cfg;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ic = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF[] pills = {new RectF(), new RectF(), new RectF()};
    private final RectF dots = new RectF();
    private final RectF timer = new RectF();
    private final Path clip = new Path();
    private final float d;
    private boolean expanded, drag, movedFlag;
    private int hit = NONE, timerMin;
    private float downX, downY;
    private final Runnable hide = this::fadeOut;

    VolumeBar(Context c, AnimConfig cfg) {
        super(c);
        this.cfg = cfg;
        d = c.getResources().getDisplayMetrics().density;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        bg.setColor(0x66303040);
        fg.setColor(0xF2FFFFFF);
        ic.setColor(0xFF555555);
        tx.setColor(0xFFFFFFFF);
        tx.setTextAlign(Paint.Align.CENTER);
        edge.setColor(0x66FFFFFF);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(1.2f * d);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setAlpha(0f);
        setVisibility(INVISIBLE);
    }

    private float sc() { return cfg.volSize / 100f; }

    private void layout() {
        float s = sc();
        float w = 40f * d * s, h = 170f * d * s, gap = 10f * d * s;
        float edge = 16f * d + getPaddingLeft();
        int n = expanded ? 3 : 1;
        float total = n * w + (n - 1) * gap;
        float left = cfg.volSide == 0 ? edge : getWidth() - 16f * d - total;
        float top = (getHeight() - h) / 2f - (expanded ? 22f * d * s : 0f);
        for (int i = 0; i < 3; i++) {
            if (i < n) pills[i].set(left + i * (w + gap), top, left + i * (w + gap) + w, top + h);
            else pills[i].setEmpty();
        }
        dots.set(pills[0].left, pills[0].bottom - 34f * d * s, pills[0].right, pills[0].bottom);
        if (expanded) timer.set(left, top + h + 12f * d * s, left + total, top + h + 12f * d * s + 38f * d * s);
        else timer.setEmpty();
    }

    // ------------------------------------------------------------ keys + show/hide

    boolean onKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN && am != null) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    k == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE
                            : AudioManager.ADJUST_LOWER, 0);
            show();
        }
        return true;
    }

    private void show() {
        ui.removeCallbacks(hide);
        setVisibility(VISIBLE);
        animate().cancel();
        animate().alpha(1f).setDuration(120).start();
        invalidate();
        ui.postDelayed(hide, expanded ? 3500 : 1600);
    }

    private void fadeOut() {
        if (drag) { ui.postDelayed(hide, 800); return; }
        animate().cancel();
        animate().alpha(0f).setDuration(260).withEndAction(() -> {
            setVisibility(INVISIBLE);
            expanded = false;
        }).start();
    }

    // ------------------------------------------------------------------- touch

    private int hitTest(float x, float y) {
        layout();
        if (expanded && timer.contains(x, y)) return TIMER;
        for (int i = 0; i < 3; i++) {
            if (!pills[i].isEmpty() && pills[i].contains(x, y)) {
                if (i == 0 && !expanded && dots.contains(x, y)) return DOTS;
                if (i == 0 && expanded && dots.contains(x, y)) return DOTS;
                return i;
            }
        }
        return NONE;
    }

    /** Called first by the activity. Returns true when the touch belongs to the bar. */
    boolean handles(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getVisibility() != VISIBLE || getAlpha() < 0.5f) return false;
                hit = hitTest(e.getX(), e.getY());
                if (hit == NONE) return false;
                drag = true;
                movedFlag = false;
                downX = e.getX();
                downY = e.getY();
                ui.removeCallbacks(hide);
                if (hit < 3) setFromY(hit, e.getY());
                if (hit == TIMER) setTimer(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!drag) return false;
                if (Math.abs(e.getY() - downY) + Math.abs(e.getX() - downX) > 8f * d) movedFlag = true;
                if (hit < 3 && hit >= 0) setFromY(hit, e.getY());
                else if (hit == TIMER) setTimer(e.getX());
                else if (hit == DOTS && movedFlag) setFromY(0, e.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!drag) return false;
                drag = false;
                if (hit == DOTS && !movedFlag) {
                    expanded = !expanded;
                    timerMin = 0;
                } else if (hit == TIMER && timerMin > 0 && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    boolean ok = HyperService.startTimer(timerMin);
                    Toast.makeText(getContext(), ok ? "Timer " + timerMin + " min set"
                            : "Turn on the Hypermation Island service to use the timer",
                            Toast.LENGTH_SHORT).show();
                    timerMin = 0;
                }
                invalidate();
                show();
                return true;
            default:
                return drag;
        }
    }

    private void setFromY(int i, float y) {
        layout();
        RectF p = pills[i];
        if (p.isEmpty() || am == null) return;
        float lv = 1f - (y - p.top) / p.height();
        lv = Math.max(0f, Math.min(1f, lv));
        try {
            int max = am.getStreamMaxVolume(STREAMS[i]);
            am.setStreamVolume(STREAMS[i], Math.round(lv * max), 0);
        } catch (Throwable ignored) { } // Do Not Disturb can block notification volume
        invalidate();
    }

    private void setTimer(float x) {
        layout();
        float f = Math.max(0f, Math.min(1f, (x - timer.left) / Math.max(1f, timer.width())));
        timerMin = Math.round(f * 60f);
        invalidate();
    }

    // -------------------------------------------------------------------- draw

    private float level(int i) {
        if (am == null) return 0f;
        int max = Math.max(1, am.getStreamMaxVolume(STREAMS[i]));
        return am.getStreamVolume(STREAMS[i]) / (float) max;
    }

    @Override protected void onDraw(Canvas c) {
        layout();
        float s = sc();
        tx.setTextSize(11f * d * s);
        for (int i = 0; i < 3; i++) {
            RectF p = pills[i];
            if (p.isEmpty()) continue;
            float r = p.width() / 2f;
            c.drawRoundRect(p, r, r, bg);
            // Thin specular edge gives the volume control a clearer glass silhouette.
            c.drawRoundRect(p, r, r, edge);
            clip.reset();
            clip.addRoundRect(p, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawRect(p.left, p.bottom - p.height() * level(i), p.right, p.bottom, fg);
            c.restore();
            if (i == 0) drawDots(c, p);
            else drawGlyph(c, p, i);
            if (expanded) {
                tx.setColor(0xDDFFFFFF);
                c.drawText(NAMES[i], p.centerX(), p.top - 6f * d * s, tx);
            }
        }
        if (expanded && !timer.isEmpty()) {
            float r = timer.height() / 2f;
            c.drawRoundRect(timer, r, r, bg);
            c.drawRoundRect(timer, r, r, edge);
            if (timerMin > 0) {
                clip.reset();
                clip.addRoundRect(timer, r, r, Path.Direction.CW);
                c.save();
                c.clipPath(clip);
                c.drawRect(timer.left, timer.top, timer.left + timer.width() * timerMin / 60f,
                        timer.bottom, fg);
                c.restore();
            }
            tx.setColor(timerMin > 30 ? 0xFF222222 : 0xFFFFFFFF);
            c.drawText(timerMin > 0 ? "Timer  " + timerMin + " min  (release to start)"
                    : "Slide to set a timer", timer.centerX(), timer.centerY() + 4f * d * s, tx);
        }
    }

    private void drawDots(Canvas c, RectF p) {
        float s = sc();
        ic.setColor(0xFF666666);
        for (int k = -1; k <= 1; k++) {
            c.drawCircle(p.centerX() + k * 8f * d * s, p.bottom - 17f * d * s, 2.6f * d * s, ic);
        }
    }

    private void drawGlyph(Canvas c, RectF p, int i) {
        float s = sc();
        ic.setColor(0xFF666666);
        float cx = p.centerX(), cy = p.bottom - 18f * d * s;
        if (i == 1) { // bell
            c.drawCircle(cx, cy - 2f * d * s, 6f * d * s, ic);
            c.drawRect(cx - 7f * d * s, cy, cx + 7f * d * s, cy + 4f * d * s, ic);
        } else { // clock
            ic.setStyle(Paint.Style.STROKE);
            ic.setStrokeWidth(2f * d * s);
            c.drawCircle(cx, cy, 7f * d * s, ic);
            c.drawLine(cx, cy, cx, cy - 4f * d * s, ic);
            c.drawLine(cx, cy, cx + 3f * d * s, cy, ic);
            ic.setStyle(Paint.Style.FILL);
        }
    }
}
