package com.hypermation.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.ClipData;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Color;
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
        void onLayoutEdited(String json);
        void onWallpaper();
        void onAddApp();
        void onUninstall(String componentName);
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

    private static final class CellTag {
        int x, y;
        final JSONObject item;
        CellTag(int x, int y, JSONObject item) { this.x = x; this.y = y; this.item = item; }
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
                CellTag xy = (CellTag) v.getTag();
                v.layout(xy.x * cw, xy.y * ch, (xy.x + 1) * cw, (xy.y + 1) * ch);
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
    private final LinearLayout editBar;
    private final TextView removeTarget;
    private JSONObject homeModel;
    private boolean editMode;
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

        editBar = new LinearLayout(c);
        editBar.setOrientation(HORIZONTAL);
        editBar.setGravity(Gravity.CENTER_VERTICAL);
        editBar.setPadding(dp(10), dp(7), dp(10), dp(7));
        editBar.setBackground(new GlassDrawable(dp(20), 0x552F7BFF, true, dp(1)));
        TextView editLabel = new TextView(c);
        editLabel.setText("EDIT HOME  ·  Drag icons to rearrange");
        editLabel.setTextColor(Color.WHITE);
        editLabel.setTextSize(12);
        editLabel.setTypeface(Typeface.DEFAULT_BOLD);
        editBar.addView(editLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView addApp = editAction("Add App");
        addApp.setOnClickListener(v -> host.onAddApp());
        editBar.addView(addApp);
        TextView wallpaper = editAction("Wallpaper");
        wallpaper.setOnClickListener(v -> host.onWallpaper());
        editBar.addView(wallpaper);
        TextView uninstall = editAction("Uninstall");
        uninstall.setTextColor(0xFFFF8A80);
        uninstall.setOnDragListener((v, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED)
                return event.getLocalState() instanceof IconCell;
            if (event.getAction() == android.view.DragEvent.ACTION_DROP) {
                View source = (View) event.getLocalState();
                if (source.getTag() instanceof CellTag) {
                    CellTag tag = (CellTag) source.getTag();
                    host.onUninstall(tag.item.optString("c"));
                    return true;
                }
            }
            return true;
        });
        editBar.addView(uninstall);
        removeTarget = editAction("Remove");
        removeTarget.setTextColor(0xFFFFB4AB);
        removeTarget.setOnDragListener((v, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED)
                return event.getLocalState() instanceof IconCell;
            if (event.getAction() == android.view.DragEvent.ACTION_DROP) {
                View source = (View) event.getLocalState();
                if (source.getTag() instanceof CellTag && source.getParent() instanceof ViewGroup) {
                    ((ViewGroup) source.getParent()).removeView(source);
                    removeEmptyPages();
                    persistEditedHome();
                    return true;
                }
            }
            return true;
        });
        editBar.addView(removeTarget);
        TextView done = editAction("Done");
        done.setOnClickListener(v -> setEditMode(false));
        editBar.addView(done);
        editBar.setVisibility(GONE);
        LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(-1, -2);
        ebp.setMargins(dp(12), dp(4), dp(12), dp(2));
        addView(editBar, ebp);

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

    private TextView editAction(String label) {
        TextView t = new TextView(getContext());
        t.setText(label);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(9), dp(8), dp(9), dp(8));
        return t;
    }

    private void setEditMode(boolean on) {
        editMode = on;
        editBar.setVisibility(on ? VISIBLE : GONE);
        if (on) {
            editBar.setAlpha(0f);
            editBar.animate().alpha(1f).setDuration(160).start();
        }
        for (int p = 0; p < pages.getChildCount(); p++) {
            ViewGroup page = (ViewGroup) pages.getChildAt(p);
            for (int i = 0; i < page.getChildCount(); i++) {
                View v = page.getChildAt(i);
                v.animate().scaleX(on ? 0.96f : 1f).scaleY(on ? 0.96f : 1f).setDuration(130).start();
            }
        }
    }

    private void persistEditedHome() {
        if (homeModel == null) return;
        try {
            JSONArray newPages = new JSONArray();
            for (int p = 0; p < pages.getChildCount(); p++) {
                ViewGroup page = (ViewGroup) pages.getChildAt(p);
                JSONArray items = new JSONArray();
                for (int i = 0; i < page.getChildCount(); i++) {
                    View v = page.getChildAt(i);
                    if (v.getTag() instanceof CellTag) {
                        CellTag tag = (CellTag) v.getTag();
                        tag.item.put("x", tag.x);
                        tag.item.put("y", tag.y);
                        items.put(tag.item);
                    }
                }
                if (items.length() > 0) newPages.put(items);
            }
            homeModel.put("pages", newPages);
            JSONArray newDock = new JSONArray();
            for (int i = 0; i < dock.getChildCount(); i++) {
                View v = dock.getChildAt(i);
                if (v.getTag() instanceof CellTag) newDock.put(((CellTag) v.getTag()).item);
            }
            homeModel.put("dock", newDock);
            dock.setVisibility(dock.getChildCount() > 0 ? VISIBLE : GONE);
            pageCount = pages.getChildCount();
            updateDots();
            host.onLayoutEdited(homeModel.toString());
        } catch (Exception ignored) { }
    }

    /** Dock background: Liquid Glass or the plain translucent pill. */
    void applyDockLook() {
        if (!cfg.dockBackground) {
            dock.setBackground(null);
        } else {
            int alpha = Math.max(10, Math.min(255, Math.round(0x80 * cfg.dockOpacity / 100f)));
            int tint = cfg.dockTint == 1 ? 0xFFFFFFFF : (cfg.dockTint == 2 ? 0xFF4D8DFF : 0xFFFFFFFF);
            tint = (tint & 0x00FFFFFF) | (alpha << 24);
            if (cfg.glass) {
                dock.setBackground(new GlassDrawable(dp(cfg.dockCornerDp), tint, cfg.texture, dp(1.2f)));
            } else {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(tint);
                bg.setCornerRadius(dp(cfg.dockCornerDp));
                dock.setBackground(bg);
            }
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

    private Page createPage() {
        Page page = new Page(getContext());
        page.setClickable(true);
        page.setOnLongClickListener(v -> { if (!editMode) setEditMode(true); return true; });
        page.setOnDragListener((v, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED)
                return event.getLocalState() instanceof IconCell;
            if (event.getAction() == android.view.DragEvent.ACTION_DROP) {
                IconCell source = (IconCell) event.getLocalState();
                if (!(source.getTag() instanceof CellTag)) return false;
                int tx = Math.max(0, Math.min(cols - 1, (int) (event.getX() / Math.max(1, v.getWidth() / (float) cols))));
                int ty = Math.max(0, Math.min(rows - 1, (int) (event.getY() / Math.max(1, v.getHeight() / (float) rows))));
                CellTag sourceTag = (CellTag) source.getTag();
                View target = null;
                for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) {
                    View candidate = ((ViewGroup) v).getChildAt(k);
                    if (candidate != source && candidate.getTag() instanceof CellTag) {
                        CellTag ct = (CellTag) candidate.getTag();
                        if (ct.x == tx && ct.y == ty) { target = candidate; break; }
                    }
                }
                int oldX = sourceTag.x, oldY = sourceTag.y;
                ViewGroup targetPage = (ViewGroup) v;
                if (target != null) {
                    CellTag targetTag = (CellTag) target.getTag();
                    if (source.getParent() instanceof Page) {
                        targetTag.x = oldX; targetTag.y = oldY;
                    } else {
                        int[] free = findFreeSlot(targetPage, target);
                        if (free[0] >= 0) {
                            targetTag.x = free[0]; targetTag.y = free[1];
                        } else {
                            // A full page has no spare cell for the displaced icon.
                            // Move it to a fresh page instead of overlapping another app.
                            Page overflow = createPage();
                            pages.addView(overflow, new LinearLayout.LayoutParams(pageWidth(), -1));
                            targetPage.removeView(target);
                            overflow.addView(target);
                            targetTag.x = 0; targetTag.y = 0;
                        }
                    }
                }
                if (source.getParent() != targetPage) {
                    if (source.getParent() instanceof ViewGroup)
                        ((ViewGroup) source.getParent()).removeView(source);
                    targetPage.addView(source);
                }
                sourceTag.x = tx; sourceTag.y = ty;
                source.requestLayout();
                targetPage.requestLayout();
                removeEmptyPages();
                persistEditedHome();
                return true;
            }
            return true;
        });
        return page;
    }

    private int[] findFreeSlot(ViewGroup page, View excluded) {
        boolean[][] used = new boolean[rows][cols];
        for (int i = 0; i < page.getChildCount(); i++) {
            View child = page.getChildAt(i);
            if (child == excluded || !(child.getTag() instanceof CellTag)) continue;
            CellTag tag = (CellTag) child.getTag();
            if (tag.x >= 0 && tag.x < cols && tag.y >= 0 && tag.y < rows) used[tag.y][tag.x] = true;
        }
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++)
            if (!used[y][x]) return new int[]{x, y};
        return new int[]{-1, -1};
    }

    private void removeEmptyPages() {
        for (int i = pages.getChildCount() - 1; i >= 0; i--) {
            if (((ViewGroup) pages.getChildAt(i)).getChildCount() == 0)
                pages.removeViewAt(i);
        }
        if (pages.getChildCount() == 0)
            pages.addView(createPage(), new LinearLayout.LayoutParams(pageWidth(), -1));
        pageCount = pages.getChildCount();
        updateDots();
    }

    /** (Re)builds pages + dock. map: component name -> installed app. Items that are gone are skipped. */
    void bind(String json, Map<String, MainActivity.AppItem> map) {
        pages.removeAllViews();
        dock.removeAllViews();
        pageCount = 0;
        try {
            JSONObject o = new JSONObject(json);
            homeModel = o;
            cols = Math.max(3, Math.min(8, o.optInt("cols", 4)));
            rows = Math.max(3, Math.min(10, o.optInt("rows", 5)));
            JSONArray pg = o.optJSONArray("pages");
            if (pg != null) {
                for (int i = 0; i < pg.length(); i++) {
                    Page page = createPage();
                    JSONArray items = pg.getJSONArray(i);
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject it = items.getJSONObject(j);
                        IconCell cell = makeCell(it, map, false);
                        if (cell == null) continue;
                        int x = Math.max(0, Math.min(cols - 1, it.optInt("x")));
                        int y = Math.max(0, Math.min(rows - 1, it.optInt("y")));
                        cell.setTag(new CellTag(x, y, it));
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
                    JSONObject dockItem = dk.getJSONObject(i);
                    IconCell cell = makeCell(dockItem, map, true);
                    if (cell != null) {
                        cell.setTag(new CellTag(dock.getChildCount(), 0, dockItem));
                        dock.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (pageCount == 0) {
            pages.addView(createPage(), new LinearLayout.LayoutParams(pageWidth(), -1));
            pageCount = 1;
        }
        dock.setVisibility(dock.getChildCount() > 0 ? VISIBLE : GONE);
        dock.setOnLongClickListener(v -> { if (!editMode) setEditMode(true); return true; });
        dock.setOnDragListener((v, event) -> {
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED)
                return event.getLocalState() instanceof IconCell
                        && ((View) event.getLocalState()).getTag() instanceof CellTag;
            if (event.getAction() == android.view.DragEvent.ACTION_DROP) {
                IconCell source = (IconCell) event.getLocalState();
                if (!(source.getTag() instanceof CellTag)) return false;
                int count = dock.getChildCount();
                int slot = Math.max(0, Math.min(count,
                        (int) (event.getX() / Math.max(1f, dock.getWidth() / (float) (count + 1)))));
                if (source.getParent() instanceof ViewGroup) ((ViewGroup) source.getParent()).removeView(source);
                int insert = Math.min(slot, dock.getChildCount());
                dock.addView(source, insert, new LinearLayout.LayoutParams(0, -2, 1f));
                for (int i = 0; i < dock.getChildCount(); i++) {
                    View child = dock.getChildAt(i);
                    if (child.getTag() instanceof CellTag) {
                        CellTag tag = (CellTag) child.getTag();
                        tag.x = i; tag.y = 0;
                    }
                }
                removeEmptyPages();
                persistEditedHome();
                return true;
            }
            return true;
        });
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
                if (!editMode) {
                    // Normal long-press opens the app action menu. Enter Edit Mode by
                    // holding an empty part of the home screen, then long-press to drag.
                    host.onMenu(a);
                } else {
                    ClipData data = ClipData.newPlainText("hypermation-home-app", a.cn.flattenToString());
                    if (Build.VERSION.SDK_INT >= 24)
                        v.startDragAndDrop(data, new View.DragShadowBuilder(v), v, 0);
                    else
                        v.startDrag(data, new View.DragShadowBuilder(v), v, 0);
                }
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
            cell.setOnLongClickListener(v -> {
                if (cfg.haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (!editMode) {
                    setEditMode(true);
                } else {
                    ClipData data = ClipData.newPlainText("hypermation-home-folder", name);
                    if (Build.VERSION.SDK_INT >= 24)
                        v.startDragAndDrop(data, new View.DragShadowBuilder(v), v, 0);
                    else
                        v.startDrag(data, new View.DragShadowBuilder(v), v, 0);
                }
                return true;
            });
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
