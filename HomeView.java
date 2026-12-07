package com.hypermation.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Map;

/** The copied home screen: swipeable pages + dock + folders. Built from the copier's JSON. */
final class HomeView extends LinearLayout {
    interface Host {
        void onOpen(MainActivity.AppItem it, ImageView iconView);
        void onMenu(MainActivity.AppItem it);
    }

    // ------------------------------------------------------------ icon cell

    /** One icon + label. Used by the home pages, the dock, folders and the app drawer. */
    static final class IconCell extends LinearLayout {
        final ImageView icon;
        final TextView label;
        private final AnimConfig cfg;
        private final boolean dock;
        private final float d;

        IconCell(Context c, AnimConfig cfg, boolean dock) {
            super(c);
            this.cfg = cfg;
            this.dock = dock;
            this.d = c.getResources().getDisplayMetrics().density;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setPadding(dp(2), dp(4), dp(2), dp(4));
            icon = new ImageView(c);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
            label = new TextView(c);
            label.setTextColor(0xFFFFFFFF);
            label.setTextSize(11);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setShadowLayer(4f, 0f, 1f, 0xAA000000);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(5);
            addView(label, lp);
            apply();
        }

        private int dp(float v) {
            return (int) (v * d + 0.5f);
        }

        void bind(Drawable ic, CharSequence text) {
            icon.setImageDrawable(ic);
            label.setText(text);
            apply();
        }

        /** Re-reads icon size + label visibility from the settings. */
        void apply() {
            int s = dp(cfg.iconDp);
            ViewGroup.LayoutParams lp = icon.getLayoutParams();
            if (lp.width != s || lp.height != s) {
                lp.width = s;
                lp.height = s;
                icon.setLayoutParams(lp);
            }
            label.setVisibility(cfg.labels && !dock ? VISIBLE : GONE);
            if (cfg.glass && cfg.glassIcons) {
                int pd = dp(4);
                icon.setPadding(pd, pd, pd, pd);
                icon.setBackground(new GlassDrawable(dp(cfg.iconDp * 0.27f), 0x22FFFFFF, cfg.texture, dp(1)));
            } else {
                icon.setPadding(0, 0, 0, 0);
                icon.setBackground(null);
            }
        }

        @Override public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (cfg != null && cfg.responsive) {
                float s = pressed ? 0.9f : 1f;
                animate().scaleX(s).scaleY(s).setDuration(pressed ? 90 : 140).start();
            }
        }
    }

    // --------------------------------------------------------------- folder icon

    static final class FolderDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final ArrayList<Drawable> kids = new ArrayList<>();

        FolderDrawable(ArrayList<Drawable> icons) {
            bg.setColor(0x55FFFFFF);
            for (int i = 0; i < icons.size() && i < 4; i++) {
                Drawable.ConstantState cs = icons.get(i).getConstantState();
                kids.add(cs != null ? cs.newDrawable().mutate() : icons.get(i));
            }
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            r.set(b);
            float rad = b.width() * 0.26f;
            c.drawRoundRect(r, rad, rad, bg);
            float pad = b.width() * 0.13f;
            float cell = (b.width() - pad * 3f) / 2f;
            for (int i = 0; i < kids.size(); i++) {
                float l = b.left + pad + (i % 2) * (cell + pad);
                float t = b.top + pad + (i / 2) * (cell + pad);
                Drawable k = kids.get(i);
                k.setBounds((int) l, (int) t, (int) (l + cell), (int) (t + cell));
                k.draw(c);
            }
        }

        @Override public void setAlpha(int a) { bg.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { bg.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------ pager + page

    private final class Pager extends HorizontalScrollView {
        private boolean flung;

        Pager(Context c) {
            super(c);
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        @Override public void fling(int vx) {
            int pw = getWidth();
            if (pw == 0) return;
            flung = true;
            float pos = getScrollX() / (float) pw;
            snap(vx > 0 ? (int) Math.ceil(pos) : (int) Math.floor(pos));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) flung = false;
            boolean r = super.onTouchEvent(e);
            if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && !flung) {
                int pw = getWidth();
                if (pw > 0) snap(Math.round(getScrollX() / (float) pw));
            }
            return r;
        }

        void snap(int page) {
            page = Math.max(0, Math.min(pageCount - 1, page));
            smoothScrollTo(page * getWidth(), 0);
        }
    }

    private final class Page extends ViewGroup {
        Page(Context c) { super(c); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            int h = MeasureSpec.getSize(hs);
            setMeasuredDimension(w, h);
            int cw = MeasureSpec.makeMeasureSpec(w / cols, MeasureSpec.EXACTLY);
            int ch = MeasureSpec.makeMeasureSpec(h / rows, MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(cw, ch);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int cw = (r - l) / cols;
            int ch = (b - t) / rows;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int[] xy = (int[]) v.getTag();
                v.layout(xy[0] * cw, xy[1] * ch, (xy[0] + 1) * cw, (xy[1] + 1) * ch);
            }
        }
    }

    // --------------------------------------------------------------------- view

    private final AnimConfig cfg;
    private final Host host;
    private final float d;
    private final Pager pager;
    private final LinearLayout pages;
    private final LinearLayout dock;
    private final TextView dots;
    private int pageCount = 1;
    private int cols = 4;
    private int rows = 5;
    private int lastDot = -1;

    HomeView(Context c, AnimConfig cfg, Host host) {
        super(c);
        this.cfg = cfg;
        this.host = host;
        this.d = c.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);

        pager = new Pager(c);
        pages = new LinearLayout(c);
        pages.setOrientation(HORIZONTAL);
        pager.addView(pages, new FrameLayout.LayoutParams(-2, -1));
        addView(pager, new LinearLayout.LayoutParams(-1, 0, 1f));

        dots = new TextView(c);
        dots.setTextColor(0xCCFFFFFF);
        dots.setTextSize(9);
        dots.setGravity(Gravity.CENTER);
        dots.setTypeface(Typeface.DEFAULT_BOLD);
        addView(dots, new LinearLayout.LayoutParams(-1, -2));

        dock = new LinearLayout(c);
        dock.setOrientation(HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(8), dp(6), dp(8), dp(6));
        applyDockLook();
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.setMargins(dp(12), dp(4), dp(12), dp(4));
        addView(dock, dl);

        pager.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            updateDots();
            if (scrollListener != null) {
                int span = Math.max(1, (pageCount - 1) * pageWidth());
                scrollListener.onScroll(Math.max(0f, Math.min(1f, x / (float) span)));
            }
        });
    }

    private int dp(float v) {
        return (int) (v * d + 0.5f);
    }

    /** Dock background: Liquid Glass or the plain translucent pill. */
    void applyDockLook() {
        if (cfg.glass) {
            dock.setBackground(new GlassDrawable(dp(32), 0x30FFFFFF, cfg.texture, dp(1.2f)));
        } else {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0x40FFFFFF);
            bg.setCornerRadius(dp(30));
            dock.setBackground(bg);
        }
        dock.post(this::applyLens);
    }

    private static final String LENS = "uniform shader content; uniform float2 size;"
            + "half4 main(float2 p) {"
            + "  float2 c = size * 0.5;"
            + "  float2 q = abs(p - c) - (c - float2(c.y, c.y));"
            + "  float dist = length(max(q, float2(0.0, 0.0))) / c.y;"
            + "  float e = smoothstep(0.45, 1.0, dist);"
            + "  float2 s = p + (c - p) * 0.12 * e;"
            + "  half4 col = content.eval(s);"
            + "  col += half4(e * 0.07);"
            + "  return col;"
            + "}";

    /** Glass lens: the dock bends the light at its edges (Android 13+). */
    private void applyLens() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            if (cfg.glass && cfg.lens && dock.getWidth() > 0) {
                android.graphics.RuntimeShader sh = new android.graphics.RuntimeShader(LENS);
                sh.setFloatUniform("size", dock.getWidth(), dock.getHeight());
                dock.setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content"));
            } else {
                dock.setRenderEffect(null);
            }
        } catch (Throwable t) {
            dock.setRenderEffect(null);
        }
    }

    interface ScrollListener { void onScroll(float fraction); }
    private ScrollListener scrollListener;
    void setScrollListener(ScrollListener l) { scrollListener = l; }

    /** Depth: dock moves more than the icon pages, so the layers seem to float apart. */
    void setTilt(float x, float y) {
        dock.setTranslationX(x);
        dock.setTranslationY(y);
        pager.setTranslationX(x * 0.45f);
        pager.setTranslationY(y * 0.45f);
    }

    private int pageWidth() {
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        return w > 0 ? w : getResources().getDisplayMetrics().widthPixels;
    }

    void setInsets(int l, int t, int r, int b) {
        setPadding(l, t, r, b);
        fixPages();
    }

    private void fixPages() {
        int w = pageWidth();
        for (int i = 0; i < pages.getChildCount(); i++) {
            View p = pages.getChildAt(i);
            ViewGroup.LayoutParams lp = p.getLayoutParams();
            if (lp.width != w) {
                lp.width = w;
                p.setLayoutParams(lp);
            }
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        dock.post(this::applyLens);
        fixPages();
    }

    void toFirstPage() {
        pager.smoothScrollTo(0, 0);
    }

    private void updateDots() {
        int pw = Math.max(1, pageWidth());
        int cur = Math.max(0, Math.min(pageCount - 1, Math.round(pager.getScrollX() / (float) pw)));
        if (cur == lastDot) return;
        lastDot = cur;
        if (pageCount < 2) {
            dots.setVisibility(GONE);
            return;
        }
        dots.setVisibility(VISIBLE);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pageCount; i++) sb.append(i == cur ? "\u25CF " : "\u25CB ");
        dots.setText(sb.toString().trim());
    }

    /** (Re)builds pages + dock. map: component name -> installed app. Items that are gone are skipped. */
    void bind(String json, Map<String, MainActivity.AppItem> map) {
        pages.removeAllViews();
        dock.removeAllViews();
        pageCount = 0;
        try {
            JSONObject o = new JSONObject(json);
            cols = Math.max(3, Math.min(8, o.optInt("cols", 4)));
            rows = Math.max(3, Math.min(10, o.optInt("rows", 5)));
            JSONArray pg = o.optJSONArray("pages");
            if (pg != null) {
                for (int i = 0; i < pg.length(); i++) {
                    Page page = new Page(getContext());
                    JSONArray items = pg.getJSONArray(i);
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject it = items.getJSONObject(j);
                        IconCell cell = makeCell(it, map, false);
                        if (cell == null) continue;
                        int x = Math.max(0, Math.min(cols - 1, it.optInt("x")));
                        int y = Math.max(0, Math.min(rows - 1, it.optInt("y")));
                        cell.setTag(new int[]{x, y});
                        page.addView(cell);
                    }
                    if (page.getChildCount() > 0) {
                        pages.addView(page, new LinearLayout.LayoutParams(pageWidth(), -1));
                        pageCount++;
                    }
                }
            }
            JSONArray dk = o.optJSONArray("dock");
            if (dk != null) {
                for (int i = 0; i < dk.length(); i++) {
                    IconCell cell = makeCell(dk.getJSONObject(i), map, true);
                    if (cell != null) dock.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
                }
            }
        } catch (Exception ignored) {
        }
        if (pageCount == 0) {
            pages.addView(new Page(getContext()), new LinearLayout.LayoutParams(pageWidth(), -1));
            pageCount = 1;
        }
        dock.setVisibility(dock.getChildCount() > 0 ? VISIBLE : GONE);
        lastDot = -1;
        updateDots();
    }

    private IconCell makeCell(JSONObject it, Map<String, MainActivity.AppItem> map, boolean inDock) {
        String t = it.optString("t");
        if ("app".equals(t)) {
            final MainActivity.AppItem a = map.get(it.optString("c"));
            if (a == null) return null;
            final IconCell cell = new IconCell(getContext(), cfg, inDock);
            cell.bind(a.icon, a.label);
            cell.setClickable(true);
            cell.setOnClickListener(v -> host.onOpen(a, cell.icon));
            cell.setOnLongClickListener(v -> {
                if (cfg.haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                host.onMenu(a);
                return true;
            });
            return cell;
        }
        if ("folder".equals(t)) {
            final ArrayList<MainActivity.AppItem> kids = new ArrayList<>();
            ArrayList<Drawable> icons = new ArrayList<>();
            JSONArray arr = it.optJSONArray("a");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    MainActivity.AppItem a = map.get(arr.optString(i));
                    if (a != null) {
                        kids.add(a);
                        icons.add(a.icon);
                    }
                }
            }
            if (kids.isEmpty()) return null;
            final String name = it.optString("n", "Folder");
            final IconCell cell = new IconCell(getContext(), cfg, inDock);
            cell.bind(new FolderDrawable(icons), name);
            cell.setClickable(true);
            cell.setOnClickListener(v -> showFolder(name, kids, cell));
            return cell;
        }
        return null;
    }

    private void showFolder(String name, ArrayList<MainActivity.AppItem> kids, final IconCell from) {
        final AlertDialog[] dlg = new AlertDialog[1];
        GridLayout g = new GridLayout(getContext());
        g.setColumnCount(3);
        g.setPadding(dp(8), dp(8), dp(8), dp(8));
        for (final MainActivity.AppItem a : kids) {
            IconCell c = new IconCell(getContext(), cfg, false);
            c.bind(a.icon, a.label);
            c.setClickable(true);
            c.setOnClickListener(v -> {
                dlg[0].dismiss();
                host.onOpen(a, from.icon);
            });
            c.setOnLongClickListener(v -> {
                host.onMenu(a);
                return true;
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(88);
            g.addView(c, lp);
        }
        dlg[0] = new AlertDialog.Builder(getContext()).setTitle(name).setView(g).show();
    }
}
