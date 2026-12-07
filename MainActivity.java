package com.hypermation.launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/** Hyper Launcher: copied original home screen (or a plain app grid) + the Zoom Animation. */
public class MainActivity extends Activity {

    static final class AppItem {
        String label;
        ComponentName cn;
        Drawable icon;
        int color;
    }

    private final ArrayList<AppItem> apps = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private AnimConfig cfg;
    private FrameLayout root;
    private FrameLayout content;
    private FrameLayout drawer;
    private GridView grid;
    private HomeView home;
    private TextView settingsBtn;
    private SettingsPanel panel;
    private ZoomView zoom;
    private AppAdapter adapter;

    private boolean zooming, pendingClose, held, swallow, pulling, dragging, tracking;
    private boolean drawerOpen = true, autoTried;
    private float downX, downY, offset, dragBase, density;
    private int slop, topInset, bottomInset, leftInset, rightInset;
    private final RectF lastRect = new RectF();
    private ImageView hiddenIcon;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            ui.removeCallbacks(reload);
            ui.postDelayed(reload, 500);
        }
    };
    private final Runnable reload = this::loadApps;

    static boolean gestureMode(Context c) {
        try {
            return Settings.Secure.getInt(c.getContentResolver(), "navigation_mode", 0) == 2;
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ setup

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(this).getScaledTouchSlop();
        cfg = new AnimConfig(this);

        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams wl = w.getAttributes();
            wl.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(wl);
        }
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        applyWindow();

        root = new FrameLayout(this);

        // Settings button (revealed by pulling the screen down)
        settingsBtn = new TextView(this);
        settingsBtn.setText("\u2699  Settings");
        settingsBtn.setTextSize(15);
        settingsBtn.setTypeface(Typeface.DEFAULT_BOLD);
        settingsBtn.setTextColor(Color.WHITE);
        settingsBtn.setGravity(Gravity.CENTER);
        settingsBtn.setPadding(dp(26), dp(12), dp(26), dp(12));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xE62F7BFF);
        pill.setCornerRadius(dp(30));
        settingsBtn.setBackground(pill);
        settingsBtn.setAlpha(0f);
        settingsBtn.setVisibility(View.INVISIBLE);
        settingsBtn.setOnClickListener(v -> openSettings());
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        blp.topMargin = dp(40);
        root.addView(settingsBtn, blp);

        content = new FrameLayout(this);

        // Copied home screen (pages + dock)
        home = new HomeView(this, cfg, new HomeView.Host() {
            @Override public void onOpen(AppItem it, ImageView iv) { launch(it, iv); }
            @Override public void onMenu(AppItem it) { showAppMenu(it); }
        });
        content.addView(home, new FrameLayout.LayoutParams(-1, -1));

        // App drawer / plain grid
        drawer = new FrameLayout(this);
        grid = new GridView(this);
        grid.setNumColumns(cfg.columns);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(14));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < apps.size() && v instanceof HomeView.IconCell) {
                launch(apps.get(pos), ((HomeView.IconCell) v).icon);
            }
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < apps.size()) {
                if (cfg.haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showAppMenu(apps.get(pos));
            }
            return true;
        });
        drawer.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        content.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            topInset = ins.getSystemWindowInsetTop();
            leftInset = ins.getSystemWindowInsetLeft();
            rightInset = ins.getSystemWindowInsetRight();
            int bt = ins.getSystemWindowInsetBottom();
            bottomInset = (cfg.gestureNav && gestureMode(this)) ? Math.max(bt, dp(18)) : bt;
            applyInsets();
            return ins;
        });
        setContentView(root);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(pkgReceiver, f);

        applyMode();
        loadApps();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        ui.removeCallbacksAndMessages(null);
    }

    @Override protected void onResume() {
        super.onResume();
        if (zoom != null) {
            if (pendingClose) playClose();
            else if (!zooming) finishZoom();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (held) setHold(false);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (Intent.ACTION_MAIN.equals(i.getAction())) { // Home button / home gesture
            if (panelVisible()) hideSettings();
            if (held) setHold(false);
            if (zoom == null && !pendingClose) {
                if (copyMode() && drawerOpen) setDrawer(false);
                else if (copyMode()) home.toFirstPage();
                else grid.smoothScrollToPosition(0);
            }
        }
    }

    @Override public void onBackPressed() {
        if (panelVisible()) hideSettings();
        else if (copyMode() && drawerOpen) setDrawer(false);
        else if (held) setHold(false);
    }

    // ------------------------------------------------- window / layout / mode

    /** Gesture bar support: transparent bar, no grey scrim behind the gesture pill. */
    private void applyWindow() {
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(!cfg.gestureNav);
        }
    }

    private void applyInsets() {
        int gx = dp(8);
        grid.setPadding(leftInset + gx, topInset + dp(16), rightInset + gx, bottomInset + dp(16));
        home.setInsets(leftInset, topInset + dp(8), rightInset, bottomInset + dp(6));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) settingsBtn.getLayoutParams();
        lp.topMargin = topInset + dp(14);
        settingsBtn.setLayoutParams(lp);
        if (panel != null) panel.setPadding(0, topInset, 0, bottomInset);
    }

    private boolean copyMode() {
        return cfg.useCopy && cfg.home != null;
    }

    private int screenH() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    /** Copy mode: home pages + dock, apps in a swipe-up drawer. Otherwise the plain grid is home. */
    private void applyMode() {
        boolean cm = copyMode();
        home.setVisibility(cm ? View.VISIBLE : View.GONE);
        drawer.animate().cancel();
        drawer.setBackgroundColor(cm ? 0xF2070B14 : 0);
        drawerOpen = !cm;
        drawer.setTranslationY(cm ? screenH() : 0f);
        drawer.setVisibility(cm ? View.INVISIBLE : View.VISIBLE);
    }

    /** Called by the settings screen when layout-related options change. */
    private void applyLayout() {
        applyWindow();
        grid.setNumColumns(cfg.columns);
        adapter.notifyDataSetChanged();
        applyMode();
        rebuildHome();
        root.requestApplyInsets();
        applyInsets();
    }

    private void setDrawer(final boolean open) {
        if (!copyMode()) return;
        drawerOpen = open;
        if (open) drawer.setVisibility(View.VISIBLE);
        drawer.animate().translationY(open ? 0f : screenH()).setDuration(260)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .withEndAction(() -> {
                    if (!drawerOpen) {
                        drawer.setVisibility(View.INVISIBLE);
                        grid.setSelection(0);
                    }
                }).start();
    }

    // ------------------------------------------------------------ app loading

    private void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(q, 0);
            ArrayList<AppItem> out = new ArrayList<>();
            for (ResolveInfo ri : ris) {
                if (getPackageName().equals(ri.activityInfo.packageName)) continue;
                AppItem a = new AppItem();
                a.label = String.valueOf(ri.loadLabel(pm));
                a.cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
                a.icon = ri.loadIcon(pm);
                a.color = avgColor(a.icon);
                out.add(a);
            }
            Collections.sort(out, (x, y) -> x.label.compareToIgnoreCase(y.label));
            runOnUiThread(() -> {
                apps.clear();
                apps.addAll(out);
                adapter.notifyDataSetChanged();
                rebuildHome();
                maybeAutoCopy();
            });
        }, "hyper-load").start();
    }

    private static int avgColor(Drawable d) {
        try {
            Drawable.ConstantState cs = d.getConstantState();
            Drawable x = cs != null ? cs.newDrawable().mutate() : d;
            Bitmap bm = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bm);
            x.setBounds(0, 0, 10, 10);
            x.draw(cv);
            long r = 0, g = 0, b = 0, n = 0;
            for (int yy = 0; yy < 10; yy++) {
                for (int xx = 0; xx < 10; xx++) {
                    int px = bm.getPixel(xx, yy);
                    if (Color.alpha(px) > 200) {
                        r += Color.red(px);
                        g += Color.green(px);
                        b += Color.blue(px);
                        n++;
                    }
                }
            }
            bm.recycle();
            if (n == 0) return 0xFF2F7BFF;
            return Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
        } catch (Throwable t) {
            return 0xFF2F7BFF;
        }
    }

    // ------------------------------------------- copy the original launcher

    private void rebuildHome() {
        if (!copyMode()) return;
        HashMap<String, AppItem> map = new HashMap<>();
        for (AppItem a : apps) map.put(a.cn.flattenToString(), a);
        home.bind(cfg.home, map);
    }

    private boolean isDefaultHome() {
        ResolveInfo ri = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    /** Picks Hyper Launcher > Hyper copies the original launcher > done. Runs once. */
    private void maybeAutoCopy() {
        if (autoTried || cfg.home != null || apps.isEmpty() || !isDefaultHome()) return;
        autoTried = true;
        List<ResolveInfo> c = OriginalCopier.candidates(this);
        if (c.isEmpty()) return;
        ResolveInfo ri = c.get(0);
        copyFrom(ri.activityInfo.packageName, String.valueOf(ri.loadLabel(getPackageManager())));
    }

    private void copyFrom(final String pkg, final String label) {
        Toast.makeText(this, "Copying " + label + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final OriginalCopier.Result r = OriginalCopier.copy(this, pkg);
            runOnUiThread(() -> {
                cfg.home = r.json;
                cfg.homeFrom = label;
                cfg.useCopy = true;
                cfg.save();
                applyMode();
                rebuildHome();
                if (panel != null) panel.refresh();
                Toast.makeText(this, r.exact
                                ? "Copied " + label + " home screen"
                                : label + " locks its layout - copied dock + all apps",
                        Toast.LENGTH_LONG).show();
            });
        }, "hyper-copy").start();
    }

    // ---------------------------------------------------------------- grid UI

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View cv, ViewGroup parent) {
            HomeView.IconCell cell = cv instanceof HomeView.IconCell
                    ? (HomeView.IconCell) cv : new HomeView.IconCell(MainActivity.this, cfg, false);
            AppItem it = apps.get(pos);
            cell.bind(it.icon, it.label);
            boolean hidden = (zooming || zoom != null) && cell.icon == hiddenIcon;
            cell.icon.setAlpha(hidden ? 0f : 1f);
            return cell;
        }
    }

    private void showAppMenu(final AppItem it) {
        final String pkg = it.cn.getPackageName();
        new AlertDialog.Builder(this)
                .setTitle(it.label)
                .setItems(new String[]{"App info", "Uninstall"}, (dlg, which) -> {
                    try {
                        if (which == 0) {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + pkg)));
                        } else {
                            startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
                        }
                    } catch (Exception e) {
                        Toast.makeText(this, "Not available", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    // ------------------------------------------------------- Zoom: open/close

    /** Where the zoom starts: the icon, the screen center, or just above the bottom. */
    private RectF originRect(RectF icon) {
        if (cfg.origin == 0) return icon;
        float cx = root.getWidth() / 2f;
        float cy = cfg.origin == 1 ? root.getHeight() / 2f : root.getHeight() - bottomInset - dp(56);
        float hw = icon.width() / 2f;
        float hh = icon.height() / 2f;
        return new RectF(cx - hw, cy - hh, cx + hw, cy + hh);
    }

    private void launch(AppItem item, ImageView iv) {
        if (zooming || zoom != null) return;
        final Intent in = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(item.cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

        if (!cfg.enabled) {
            try { startActivity(in); } catch (Exception e) { toastFail(); }
            return;
        }

        if (cfg.haptics) iv.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        View cell = (View) iv.getParent();
        cell.animate().cancel();
        cell.setScaleX(1f);
        cell.setScaleY(1f);
        int[] a = new int[2];
        int[] r = new int[2];
        iv.getLocationInWindow(a);
        root.getLocationInWindow(r);
        float l = a[0] - r[0];
        float t = a[1] - r[1];
        lastRect.set(l, t, l + iv.getWidth(), t + iv.getHeight());
        hiddenIcon = cfg.origin == 0 ? iv : null;
        if (hiddenIcon != null) iv.setAlpha(0f);

        zoom = new ZoomView(this);
        root.addView(zoom, new FrameLayout.LayoutParams(-1, -1));
        zoom.prepare(item.icon, item.color, originRect(lastRect), cfg, content);
        zooming = true;
        boostRefresh(true);

        float launchAt = cfg.parallel ? 0f : (cfg.responsive ? 0.75f : 1f);
        zoom.play(true, cfg, launchAt, () -> startApp(in), () -> {
            zooming = false;
            boostRefresh(false);
        });
    }

    private void startApp(Intent in) {
        try {
            ActivityOptions o = ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, 0);
            startActivity(in, o.toBundle());
            pendingClose = true;
        } catch (Exception e) {
            toastFail();
            pendingClose = true; // nothing opened: shrink straight back
            ui.post(() -> { if (zoom != null && pendingClose) playClose(); });
        }
    }

    private void playClose() {
        if (zoom == null) return;
        pendingClose = false;
        zooming = true;
        boostRefresh(true);
        zoom.play(false, cfg, -1f, null, this::finishZoom);
    }

    private void finishZoom() {
        if (zoom != null) {
            zoom.release();
            root.removeView(zoom);
            zoom = null;
        }
        if (hiddenIcon != null) hiddenIcon.setAlpha(1f);
        hiddenIcon = null;
        content.setScaleX(1f);
        content.setScaleY(1f);
        content.setAlpha(1f);
        zooming = false;
        pendingClose = false;
        boostRefresh(false);
    }

    private void preview(View anchor) {
        if (zooming || zoom != null) return;
        int[] a = new int[2];
        int[] r = new int[2];
        anchor.getLocationInWindow(a);
        root.getLocationInWindow(r);
        float cx = a[0] - r[0] + anchor.getWidth() / 2f;
        float cy = a[1] - r[1] + anchor.getHeight() / 2f;
        float s = dp(28);
        RectF rect = originRect(new RectF(cx - s, cy - s, cx + s, cy + s));
        Drawable ic;
        try { ic = getPackageManager().getApplicationIcon(getPackageName()); }
        catch (Exception e) { ic = new ColorDrawable(0xFF2F7BFF); }

        final ZoomView z = new ZoomView(this);
        root.addView(z, new FrameLayout.LayoutParams(-1, -1));
        z.prepare(ic, 0xFF1B3FA8, rect, cfg, null);
        zooming = true;
        boostRefresh(true);
        z.play(true, cfg, -1f, null, () -> ui.postDelayed(() ->
                z.play(false, cfg, -1f, null, () -> {
                    z.release();
                    root.removeView(z);
                    zooming = false;
                    boostRefresh(false);
                }), 250));
    }

    private void boostRefresh(boolean on) {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            float want = (on && cfg.smoother && cfg.level >= 2) ? 120f : 0f;
            if (lp.preferredRefreshRate != want) {
                lp.preferredRefreshRate = want;
                getWindow().setAttributes(lp);
            }
        } catch (Throwable ignored) { }
    }

    private void toastFail() {
        Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------- touch: pull down = Settings, swipe up = apps

    private float heldPx() { return dp(110); }

    private boolean panelVisible() {
        return panel != null && panel.getVisibility() == View.VISIBLE;
    }

    private void cancelChildren(MotionEvent ev) {
        MotionEvent c = MotionEvent.obtain(ev);
        c.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(c);
        c.recycle();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (panelVisible() || zooming || zoom != null) return super.dispatchTouchEvent(ev);
        final boolean cm = copyMode();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                pulling = false;
                dragging = false;
                swallow = false;
                if (held && ev.getY() > heldPx() + topInset) {
                    setHold(false);
                    swallow = true;
                    return true;
                }
                tracking = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (swallow) return true;
                if (!pulling && !dragging && tracking && !held) {
                    float dy = ev.getY() - downY;
                    float dx = ev.getX() - downX;
                    boolean vertical = Math.abs(dy) > Math.abs(dx) * 1.4f;
                    if (vertical && cm && cfg.swipeUp && !drawerOpen && dy < -slop * 2) {
                        dragging = true;
                        dragBase = screenH();
                        cancelChildren(ev);
                        drawer.animate().cancel();
                        drawer.setVisibility(View.VISIBLE);
                    } else if (vertical && cm && drawerOpen && dy > slop * 2
                            && !grid.canScrollVertically(-1)) {
                        dragging = true;
                        dragBase = 0f;
                        cancelChildren(ev);
                        drawer.animate().cancel();
                    } else if (vertical && dy > slop * 2 && !(cm && drawerOpen)
                            && (cm || !grid.canScrollVertically(-1))) {
                        pulling = true;
                        cancelChildren(ev);
                        settingsBtn.setVisibility(View.VISIBLE);
                    }
                }
                if (dragging) {
                    float h = screenH();
                    drawer.setTranslationY(Math.max(0f, Math.min(h, dragBase + (ev.getY() - downY))));
                    return true;
                }
                if (pulling) {
                    offset = Math.max(0f, Math.min((ev.getY() - downY) * 0.55f, dp(170)));
                    content.setTranslationY(offset);
                    settingsBtn.setAlpha(Math.min(1f, offset / dp(60)));
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                if (swallow) { swallow = false; return true; }
                if (dragging) {
                    dragging = false;
                    float tr = drawer.getTranslationY();
                    float h = screenH();
                    setDrawer(drawerOpen ? tr <= h * 0.25f : tr <= h * 0.75f);
                    return true;
                }
                if (pulling) {
                    pulling = false;
                    setHold(offset > dp(70));
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private void setHold(final boolean on) {
        held = on;
        if (on) settingsBtn.setVisibility(View.VISIBLE);
        content.animate().translationY(on ? heldPx() : 0f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .setUpdateListener(a -> settingsBtn.setAlpha(
                        Math.min(1f, content.getTranslationY() / dp(60))))
                .withEndAction(() -> {
                    if (!held) settingsBtn.setVisibility(View.INVISIBLE);
                })
                .start();
    }

    // ----------------------------------------------------------- settings UI

    private void openSettings() {
        if (panel == null) {
            panel = new SettingsPanel(this, cfg, new SettingsPanel.Host() {
                @Override public void onBack() { hideSettings(); }
                @Override public void onPreview(View anchor) { preview(anchor); }
                @Override public void onSwitchLauncher() { openHomeChooser(); }
                @Override public void onCopy(String pkg, String label) { copyFrom(pkg, label); }
                @Override public void onLayoutChanged() { applyLayout(); }
            });
            panel.setPadding(0, topInset, 0, bottomInset);
            panel.setVisibility(View.GONE);
            root.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        }
        setHold(false);
        panel.refresh();
        panel.setVisibility(View.VISIBLE);
        panel.setTranslationY(root.getHeight());
        panel.animate().translationY(0f).setDuration(280)
                .setInterpolator(new DecelerateInterpolator(1.6f)).setUpdateListener(null).start();
    }

    private void openHomeChooser() {
        String[] actions = {Settings.ACTION_HOME_SETTINGS,
                Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS};
        for (String a : actions) {
            try {
                startActivity(new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception ignored) { }
        }
        Toast.makeText(this, "Open Settings > Apps > Default apps > Home app", Toast.LENGTH_LONG).show();
    }

    private void hideSettings() {
        if (!panelVisible()) return;
        panel.animate().translationY(root.getHeight()).setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> panel.setVisibility(View.GONE)).start();
    }

    private int dp(float v) {
        return (int) (v * density + 0.5f);
    }
}
