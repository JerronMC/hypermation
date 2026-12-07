package com.hypermation.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ActivityOptions;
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
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Hyper Launcher: a plain app-grid home screen + the Zoom Animation. */
public class MainActivity extends Activity {

    static final class AppItem {
        String label;
        ComponentName cn;
        Drawable icon;
        int color;
    }

    static final class Holder {
        ImageView icon;
        TextView label;
    }

    private final ArrayList<AppItem> apps = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private AnimConfig cfg;
    private FrameLayout root;
    private FrameLayout content;
    private GridView grid;
    private TextView settingsBtn;
    private SettingsPanel panel;
    private ZoomView zoom;
    private AppAdapter adapter;

    private boolean zooming, pendingClose, held, swallow, pulling, tracking;
    private float downY, offset, density;
    private int slop, topInset, bottomInset;
    private final RectF lastRect = new RectF();
    private View lastIconView;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            ui.removeCallbacks(reload);
            ui.postDelayed(reload, 500);
        }
    };
    private final Runnable reload = this::loadApps;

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
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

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

        // App grid
        content = new FrameLayout(this);
        grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(14));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setPadding(dp(8), dp(16), dp(8), dp(16));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < apps.size()) launch(apps.get(pos), v);
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < apps.size()) showAppMenu(apps.get(pos));
            return true;
        });
        content.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            topInset = ins.getSystemWindowInsetTop();
            bottomInset = ins.getSystemWindowInsetBottom();
            content.setPadding(0, topInset, 0, bottomInset);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) settingsBtn.getLayoutParams();
            lp.topMargin = topInset + dp(14);
            settingsBtn.setLayoutParams(lp);
            if (panel != null) panel.setPadding(0, topInset, 0, bottomInset);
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
        if (Intent.ACTION_MAIN.equals(i.getAction())) { // Home pressed
            if (panelVisible()) hideSettings();
            if (held) setHold(false);
            grid.smoothScrollToPosition(0);
        }
    }

    @Override public void onBackPressed() {
        if (panelVisible()) hideSettings();
        else if (held) setHold(false);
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

    // ---------------------------------------------------------------- grid UI

    private final class Cell extends LinearLayout {
        Cell(Context c) { super(c); }

        @Override public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (cfg != null && cfg.responsive) {
                float s = pressed ? 0.9f : 1f;
                animate().scaleX(s).scaleY(s).setDuration(pressed ? 90 : 140).start();
            }
        }
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View cv, ViewGroup parent) {
            Holder h;
            if (cv == null) {
                Cell cell = new Cell(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(2), dp(4), dp(2), dp(4));
                h = new Holder();
                h.icon = new ImageView(MainActivity.this);
                h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(h.icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
                h.label = new TextView(MainActivity.this);
                h.label.setTextColor(Color.WHITE);
                h.label.setTextSize(11);
                h.label.setSingleLine(true);
                h.label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                h.label.setGravity(Gravity.CENTER);
                h.label.setShadowLayer(4f, 0f, 1f, 0xAA000000);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(5);
                cell.addView(h.label, lp);
                cell.setTag(h);
                cv = cell;
            } else {
                h = (Holder) cv.getTag();
            }
            AppItem it = apps.get(pos);
            h.icon.setImageDrawable(it.icon);
            h.label.setText(it.label);
            boolean hidden = zooming || zoom != null;
            h.icon.setAlpha(hidden && h.icon == lastIconView ? 0f : 1f);
            return cv;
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

    private void launch(AppItem item, View cell) {
        if (zooming || zoom != null) return;
        final Intent in = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(item.cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

        if (!cfg.enabled) {
            try { startActivity(in); } catch (Exception e) { toastFail(); }
            return;
        }

        Holder h = (Holder) cell.getTag();
        cell.animate().cancel();
        cell.setScaleX(1f);
        cell.setScaleY(1f);
        int[] a = new int[2];
        int[] r = new int[2];
        h.icon.getLocationInWindow(a);
        root.getLocationInWindow(r);
        float l = a[0] - r[0];
        float t = a[1] - r[1];
        lastRect.set(l, t, l + h.icon.getWidth(), t + h.icon.getHeight());
        lastIconView = h.icon;
        h.icon.setAlpha(0f);

        zoom = new ZoomView(this);
        root.addView(zoom, new FrameLayout.LayoutParams(-1, -1));
        zoom.prepare(item.icon, item.color, lastRect, cfg, content);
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
        if (lastIconView != null) lastIconView.setAlpha(1f);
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
        RectF rect = new RectF(cx - s, cy - s, cx + s, cy + s);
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

    // ----------------------------------------------- pull down -> Settings

    private float heldPx() { return dp(110); }

    private boolean panelVisible() {
        return panel != null && panel.getVisibility() == View.VISIBLE;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (panelVisible() || zooming || zoom != null) return super.dispatchTouchEvent(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = ev.getY();
                pulling = false;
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
                if (!pulling && tracking && !held) {
                    float dy = ev.getY() - downY;
                    if (dy > slop * 2 && !grid.canScrollVertically(-1)) {
                        pulling = true;
                        MotionEvent c = MotionEvent.obtain(ev);
                        c.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(c);
                        c.recycle();
                        settingsBtn.setVisibility(View.VISIBLE);
                    }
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
            });
            panel.setPadding(0, topInset, 0, bottomInset);
            panel.setVisibility(View.GONE);
            root.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        }
        setHold(false);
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
