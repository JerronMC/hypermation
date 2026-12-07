package com.hypermation.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** Dynamic Island around the front camera: Music, Timer, Clock, Flashlight, Lock status, Battery, Notifications. */
final class IslandView extends View {
    static final int P_MUSIC = 0, P_TIMER = 1, P_CLOCK = 2, P_TORCH = 3, P_LOCK = 4, P_BATT = 5, P_NOTIF = 6;
    private static final int A_PREV = 100, A_PLAY = 101, A_NEXT = 102, A_TORCH = 103,
            A_CANCEL = 104, A_T5 = 105, A_T10 = 106, A_T25 = 107;

    private final HyperService svc;
    private final AnimConfig cfg;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rr = new RectF();
    private final RectF[] btn = new RectF[4];
    private final int[] btnId = new int[4];
    private int nBtn;
    private final ArrayList<Integer> pages = new ArrayList<>();
    private final float u; // density * island size
    private final float d;
    private int page;
    private boolean expanded, touched;
    private float curW, curH, downX, downY;
    private ValueAnimator anim;
    private String title = "", artist = "", nTitle = "", nText = "";
    private boolean playing;
    private int curPage = P_CLOCK;
    private final Runnable autoCollapse = () -> { if (!touched) setExpanded(false); };

    IslandView(HyperService svc, AnimConfig cfg) {
        super(svc);
        this.svc = svc;
        this.cfg = cfg;
        d = svc.getResources().getDisplayMetrics().density;
        u = d * cfg.islandScale / 100f;
        for (int i = 0; i < 4; i++) btn[i] = new RectF();
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(1.2f * d);
        t.setTextAlign(Paint.Align.CENTER);
        applyConfig();
    }

    // ------------------------------------------------------------------ sizes

    private float idleW() { return cfg.islandW * d; }
    private float idleH() { return cfg.islandH * d; }
    private float expW() {
        return Math.min(getResources().getDisplayMetrics().widthPixels - 16 * d, 340 * u);
    }
    private float expH() { return (curPage == P_NOTIF ? 100 : 132) * u + idleH() * 0.3f; }
    private boolean compact() {
        return (playing && (cfg.islandFeat & AnimConfig.F_MUSIC) != 0)
                || (svc.timerLeft() > 0 && (cfg.islandFeat & AnimConfig.F_TIMER) != 0)
                || (svc.torchOn && (cfg.islandFeat & AnimConfig.F_TORCH) != 0);
    }
    float collW() { return idleW() + (compact() ? 116 * u : 0); }
    private boolean showIdle() { return cfg.islandAlways || compact() || expanded; }

    int windowW() { return (int) Math.ceil(expanded ? expW() : collW()) + 2; }
    int windowH() { return (int) Math.ceil(expanded ? expH() : idleH()) + 2; }

    void applyConfig() {
        pages.clear();
        int f = cfg.islandFeat;
        if ((f & AnimConfig.F_MUSIC) != 0) pages.add(P_MUSIC);
        if ((f & AnimConfig.F_TIMER) != 0) pages.add(P_TIMER);
        if ((f & AnimConfig.F_CLOCK) != 0) pages.add(P_CLOCK);
        if ((f & AnimConfig.F_TORCH) != 0) pages.add(P_TORCH);
        if ((f & AnimConfig.F_LOCK) != 0) pages.add(P_LOCK);
        if ((f & AnimConfig.F_BATT) != 0) pages.add(P_BATT);
        if (pages.isEmpty()) pages.add(P_CLOCK);
        page = Math.min(page, pages.size() - 1);
        curPage = pages.get(page);
        curW = collW();
        curH = idleH();
        expanded = false;
        svc.setIslandWindow(windowW(), windowH());
        invalidate();
    }

    // ------------------------------------------------------------------ state

    void setMusic(String ti, String ar, boolean pl) {
        title = ti == null ? "" : ti;
        artist = ar == null ? "" : ar;
        boolean wasCompact = compact();
        playing = pl;
        if (!expanded && wasCompact != compact()) retarget();
        invalidate();
    }

    /** Called once a second by the service. */
    void tick() {
        if (!expanded) retarget();
        invalidate();
    }

    private void retarget() {
        float tw = collW();
        if (Math.abs(tw - curW) < 1f) return;
        animateTo(tw, idleH(), false);
    }

    void notif(String ti, String tx) {
        nTitle = ti;
        nText = tx;
        flashPage(P_NOTIF, 3200);
    }

    /** Pops the island open on a page for ms, then closes it again. */
    void flashPage(int pg, long ms) {
        if (expanded && touched) return;
        if (pg != P_NOTIF && !pages.contains(pg)) return;
        curPage = pg;
        int ix = pages.indexOf(pg);
        if (ix >= 0) page = ix;
        touched = false;
        setExpanded(true);
        ui.removeCallbacks(autoCollapse);
        ui.postDelayed(autoCollapse, ms);
    }

    private void setExpanded(boolean e) {
        if (e == expanded && curW > 0) {
            if (!e) return;
        }
        expanded = e;
        if (e) {
            svc.setIslandWindow(windowW(), windowH());
            animateTo(expW(), expH(), true);
        } else {
            animateTo(collW(), idleH(), false);
        }
    }

    private void animateTo(final float tw, final float th, final boolean opening) {
        if (anim != null) anim.cancel();
        final float w0 = curW, h0 = curH;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(opening ? 420 : 300);
        anim.setInterpolator(opening ? new OvershootInterpolator(1.15f) : new DecelerateInterpolator(1.4f));
        anim.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            curW = w0 + (tw - w0) * f;
            curH = h0 + (th - h0) * f;
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (cancelled) return;
                curW = tw;
                curH = th;
                if (!expanded) svc.setIslandWindow(windowW(), windowH());
                invalidate();
            }
        });
        anim.start();
    }

    // -------------------------------------------------------------------- touch

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                touched = true;
                ui.removeCallbacks(autoCollapse);
                return true;
            case MotionEvent.ACTION_UP:
                float dx = e.getX() - downX;
                if (!expanded) {
                    if (!showIdle()) return true;
                    curPage = pages.get(page);
                    if (playing && pages.contains(P_MUSIC)) { page = pages.indexOf(P_MUSIC); curPage = P_MUSIC; }
                    setExpanded(true);
                } else if (Math.abs(dx) > 50 * u) {
                    page = (page + (dx < 0 ? 1 : pages.size() - 1)) % pages.size();
                    curPage = pages.get(page);
                    animateTo(expW(), expH(), true);
                } else {
                    int hitId = -1;
                    for (int i = 0; i < nBtn; i++) if (btn[i].contains(e.getX(), e.getY())) hitId = btnId[i];
                    if (hitId >= 0) act(hitId);
                    else { touched = false; setExpanded(false); }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return true;
        }
    }

    private void act(int id) {
        switch (id) {
            case A_PREV: svc.music(-1); break;
            case A_PLAY: svc.music(0); break;
            case A_NEXT: svc.music(1); break;
            case A_TORCH: svc.toggleTorch(); break;
            case A_CANCEL: HyperService.startTimer(0); break;
            case A_T5: HyperService.startTimer(5); break;
            case A_T10: HyperService.startTimer(10); break;
            case A_T25: HyperService.startTimer(25); break;
            default: break;
        }
        invalidate();
        ui.postDelayed(this::invalidate, 250);
    }

    // --------------------------------------------------------------------- draw

    @Override protected void onDraw(Canvas c) {
        if (!showIdle() && curH <= idleH() + 1) return;
        float cx = getWidth() / 2f;
        rr.set(cx - curW / 2f, 0f, cx + curW / 2f, curH);
        float r = Math.min(curH / 2f, 30f * u);
        fill.setColor(0xFF000000);
        c.drawRoundRect(rr, r, r, fill);
        edge.setShader(new LinearGradient(rr.left, rr.top, rr.right, rr.bottom,
                new int[]{0x66FFFFFF, 0x10FFFFFF, 0x30FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(rr, r, r, edge);

        float grow = expanded ? Math.max(0f, Math.min(1f, (curH - idleH()) / Math.max(1f, expH() - idleH()))) : 0f;
        if (expanded && grow > 0.55f) {
            drawPage(c, Math.min(1f, (grow - 0.55f) / 0.45f));
        } else if (!expanded) {
            drawCompact(c);
        }
    }

    private void drawCompact(Canvas c) {
        if (!compact()) return;
        float cy = idleH() / 2f;
        if (playing && (cfg.islandFeat & AnimConfig.F_MUSIC) != 0) {
            float ph = (System.currentTimeMillis() % 900) / 900f;
            p.setColor(0xFF34D399);
            for (int i = 0; i < 4; i++) {
                float h = (4f + 7f * Math.abs((float) Math.sin((ph + i * 0.22f) * Math.PI * 2))) * u;
                float x = rr.right - 24f * u + i * 5f * u;
                c.drawRoundRect(x, cy - h / 2f, x + 3f * u, cy + h / 2f, 2f * u, 2f * u, p);
            }
            p.setColor(0xFFFFFFFF);
            c.drawCircle(rr.left + 16f * u, cy, 4f * u, p);
            postInvalidateDelayed(120);
        }
        long left = svc.timerLeft();
        if (left > 0 && (cfg.islandFeat & AnimConfig.F_TIMER) != 0) {
            t.setColor(0xFFFFC857);
            t.setTextSize(11f * u);
            c.drawText(fmt(left), rr.right - 30f * u, cy + 4f * u, t);
        }
        if (svc.torchOn && (cfg.islandFeat & AnimConfig.F_TORCH) != 0) {
            p.setColor(0xFFFFE066);
            c.drawCircle(rr.left + 12f * u, cy, 4f * u, p);
        }
    }

    private static String fmt(long ms) {
        long s = (ms + 999) / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void label(Canvas c, String s, float a) {
        t.setColor(0xFF8A94A8);
        t.setAlpha((int) (255 * a));
        t.setTextSize(10f * u);
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText(s, rr.left + 18f * u, idleH() + 10f * u, t);
        t.setTextAlign(Paint.Align.CENTER);
    }

    private void button(Canvas c, int slot, int id, float x, float y, float w, float h, String text, float a) {
        btn[slot].set(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f);
        btnId[slot] = id;
        nBtn = Math.max(nBtn, slot + 1);
        p.setColor(0x33FFFFFF);
        p.setAlpha((int) (51 * a));
        c.drawRoundRect(btn[slot], h / 2f, h / 2f, p);
        t.setColor(0xFFFFFFFF);
        t.setAlpha((int) (255 * a));
        t.setTextSize(12f * u);
        c.drawText(text, x, y + 4f * u, t);
    }

    private void drawPage(Canvas c, float a) {
        nBtn = 0;
        float cx = rr.centerX();
        float top = idleH() + 10f * u;
        float bot = rr.bottom - 26f * u;
        int al = (int) (255 * a);
        switch (curPage) {
            case P_MUSIC: {
                label(c, "MUSIC", a);
                t.setTextAlign(Paint.Align.LEFT);
                t.setColor(0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(16f * u);
                t.setFakeBoldText(true);
                float maxw = rr.width() - 36f * u;
                String ti = title.isEmpty() ? "Nothing playing" : title;
                c.drawText(TextUtils.ellipsize(ti, new android.text.TextPaint(t), maxw,
                        TextUtils.TruncateAt.END).toString(), rr.left + 18f * u, top + 22f * u, t);
                t.setFakeBoldText(false);
                t.setColor(0xFF9AA5B8);
                t.setAlpha(al);
                t.setTextSize(12f * u);
                c.drawText(TextUtils.ellipsize(artist, new android.text.TextPaint(t), maxw,
                        TextUtils.TruncateAt.END).toString(), rr.left + 18f * u, top + 40f * u, t);
                t.setTextAlign(Paint.Align.CENTER);
                float by = bot - 4f * u;
                transport(c, 0, A_PREV, cx - 64f * u, by, a);
                transport(c, 1, A_PLAY, cx, by, a);
                transport(c, 2, A_NEXT, cx + 64f * u, by, a);
                break;
            }
            case P_TIMER: {
                label(c, "TIMER", a);
                long left = svc.timerLeft();
                t.setColor(left > 0 ? 0xFFFFC857 : 0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(34f * u);
                c.drawText(left > 0 ? fmt(left) : "0:00", cx, top + 40f * u, t);
                if (left > 0) button(c, 0, A_CANCEL, cx, bot, 90f * u, 30f * u, "Cancel", a);
                else {
                    button(c, 0, A_T5, cx - 70f * u, bot, 60f * u, 30f * u, "5 min", a);
                    button(c, 1, A_T10, cx, bot, 60f * u, 30f * u, "10 min", a);
                    button(c, 2, A_T25, cx + 70f * u, bot, 60f * u, 30f * u, "25 min", a);
                }
                break;
            }
            case P_CLOCK: {
                label(c, "CLOCK", a);
                Date now = new Date();
                t.setColor(0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(40f * u);
                c.drawText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now), cx, top + 46f * u, t);
                t.setColor(0xFF9AA5B8);
                t.setAlpha(al);
                t.setTextSize(13f * u);
                c.drawText(new SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(now), cx, bot + 8f * u, t);
                postInvalidateDelayed(1000);
                break;
            }
            case P_TORCH: {
                label(c, "FLASHLIGHT", a);
                float cy = top + 36f * u;
                btn[0].set(cx - 32f * u, cy - 32f * u, cx + 32f * u, cy + 32f * u);
                btnId[0] = A_TORCH;
                nBtn = 1;
                p.setColor(svc.torchOn ? 0xFFFFE066 : 0xFF2A2F3A);
                p.setAlpha(al);
                c.drawCircle(cx, cy, 30f * u, p);
                t.setColor(svc.torchOn ? 0xFF000000 : 0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(13f * u);
                c.drawText(svc.torchOn ? "ON" : "OFF", cx, cy + 5f * u, t);
                break;
            }
            case P_LOCK: {
                label(c, "FACE LOCK", a);
                boolean locked = svc.locked();
                float cy = top + 32f * u;
                p.setColor(locked ? 0xFFFF6B6B : 0xFF34D399);
                p.setAlpha(al);
                c.drawRoundRect(cx - 18f * u, cy - 4f * u, cx + 18f * u, cy + 24f * u, 6f * u, 6f * u, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(4f * u);
                RectF sh = new RectF(cx - 11f * u, cy - 24f * u, cx + 11f * u, cy + 2f * u);
                if (locked) c.drawArc(sh, 180, 180, false, p);
                else c.drawArc(new RectF(sh.left + 16f * u, sh.top, sh.right + 16f * u, sh.bottom), 180, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                t.setColor(0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(13f * u);
                c.drawText(locked ? "Locked" : "Unlocked", cx, bot + 10f * u, t);
                break;
            }
            case P_BATT: {
                label(c, "BATTERY", a);
                t.setColor(0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(36f * u);
                c.drawText(svc.battery() + "%", cx, top + 44f * u, t);
                t.setColor(svc.charging() ? 0xFF34D399 : 0xFF9AA5B8);
                t.setAlpha(al);
                t.setTextSize(13f * u);
                c.drawText(svc.charging() ? "Charging" : "On battery", cx, bot + 8f * u, t);
                break;
            }
            default: { // notification
                label(c, "NOTIFICATION", a);
                t.setTextAlign(Paint.Align.LEFT);
                t.setColor(0xFFFFFFFF);
                t.setAlpha(al);
                t.setTextSize(14f * u);
                t.setFakeBoldText(true);
                float maxw = rr.width() - 36f * u;
                c.drawText(TextUtils.ellipsize(nTitle, new android.text.TextPaint(t), maxw,
                        TextUtils.TruncateAt.END).toString(), rr.left + 18f * u, top + 26f * u, t);
                t.setFakeBoldText(false);
                t.setColor(0xFF9AA5B8);
                t.setAlpha(al);
                t.setTextSize(12f * u);
                c.drawText(TextUtils.ellipsize(nText, new android.text.TextPaint(t), maxw,
                        TextUtils.TruncateAt.END).toString(), rr.left + 18f * u, top + 46f * u, t);
                t.setTextAlign(Paint.Align.CENTER);
            }
        }
        // page dots
        if (curPage != P_NOTIF && pages.size() > 1) {
            for (int i = 0; i < pages.size(); i++) {
                p.setColor(i == page ? 0xFFFFFFFF : 0x55FFFFFF);
                p.setAlpha((int) (p.getAlpha() * a));
                c.drawCircle(cx + (i - (pages.size() - 1) / 2f) * 9f * u, rr.bottom - 9f * u, 2.4f * u, p);
            }
        }
    }

    private void transport(Canvas c, int slot, int id, float x, float y, float a) {
        btn[slot].set(x - 24f * u, y - 20f * u, x + 24f * u, y + 20f * u);
        btnId[slot] = id;
        nBtn = Math.max(nBtn, slot + 1);
        p.setColor(0xFFFFFFFF);
        p.setAlpha((int) (255 * a));
        Path q = new Path();
        float s = 9f * u;
        if (id == A_PLAY) {
            if (playing) {
                c.drawRect(x - s * 0.8f, y - s, x - s * 0.2f, y + s, p);
                c.drawRect(x + s * 0.2f, y - s, x + s * 0.8f, y + s, p);
            } else {
                q.moveTo(x - s * 0.7f, y - s);
                q.lineTo(x + s, y);
                q.lineTo(x - s * 0.7f, y + s);
                q.close();
                c.drawPath(q, p);
            }
        } else {
            float dir = id == A_NEXT ? 1f : -1f;
            for (int k = 0; k < 2; k++) {
                float o = (k - 0.5f) * s * 1.1f * dir;
                q.reset();
                q.moveTo(x + o - dir * s * 0.55f, y - s * 0.8f);
                q.lineTo(x + o + dir * s * 0.55f, y);
                q.lineTo(x + o - dir * s * 0.55f, y + s * 0.8f);
                q.close();
                c.drawPath(q, p);
            }
        }
    }
}
