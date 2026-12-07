package com.hypermation.launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.app.WallpaperManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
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
import android.widget.EditText;
import android.widget.LinearLayout;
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
    private EditText drawerSearch;
    private LinearLayout drawerColumn;
    private TextView playStoreHint;
    private final ArrayList<AppItem> visibleApps = new ArrayList<>();
    private static final int REQ_CUSTOM_ICON = 7103;
    private String pendingIconKey;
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
    private boolean closing;
    private WidgetShelf shelf;
    private VolumeBar volume;
    private TextView gear;
    private SetupView setup;
    private SensorManager sensors;
    private float tiltX, tiltY, scrollFrac;
    private final float[] rotationMatrix = new float[9];
    private final float[] orientation = new float[3];
    private final float[] remappedRotation = new float[9];
    private final SensorEventListener tilt = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            if (!cfg.depth || !copyMode() || zoom != null || panelVisible()) return;
            float targetX, targetY;
            if (e.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, e.values);
                int rotation = getWindowManager().getDefaultDisplay().getRotation();
                int axisX = SensorManager.AXIS_X, axisY = SensorManager.AXIS_Y;
                if (rotation == android.view.Surface.ROTATION_90) {
                    axisX = SensorManager.AXIS_Y; axisY = SensorManager.AXIS_MINUS_X;
                } else if (rotation == android.view.Surface.ROTATION_180) {
                    axisX = SensorManager.AXIS_MINUS_X; axisY = SensorManager.AXIS_MINUS_Y;
                } else if (rotation == android.view.Surface.ROTATION_270) {
                    axisX = SensorManager.AXIS_MINUS_Y; axisY = SensorManager.AXIS_X;
                }
                SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedRotation);
                SensorManager.getOrientation(remappedRotation, orientation);
                targetX = orientation[2];  // roll: left/right tilt
                targetY = orientation[1];  // pitch: forward/back tilt
            } else {
                // Fallback for devices without a rotation-vector sensor.
                targetX = -e.values[0] / 9.8f;
                targetY = (e.values[1] - 4.5f) / 9.8f;
            }
            tiltX += (targetX - tiltX) * 0.12f;
            tiltY += (targetY - tiltY) * 0.12f;
            float k = dp(12) * (cfg.depthStrength / 50f);
            float x = Math.max(-1f, Math.min(1f, -tiltX)) * k;
            float y = Math.max(-1f, Math.min(1f, tiltY)) * k;
            home.setTilt(x, y);
            pushWallpaperOffset(x / Math.max(1f, dp(40)), y / Math.max(1f, dp(40)));
        }
        @Override public void onAccuracyChanged(Sensor s, int a) { }
    };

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
        w.setWindowAnimations(0);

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
            @Override public void onLayoutEdited(String json) { cfg.home = json; cfg.save(); }
            @Override public void onWallpaper() {
                try { startActivity(new Intent(Intent.ACTION_SET_WALLPAPER)); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "Wallpaper settings unavailable", Toast.LENGTH_SHORT).show(); }
            }
            @Override public void onAddApp() { addAppToHomeDialog(); }
            @Override public void onUninstall(String componentName) {
                ComponentName component = ComponentName.unflattenFromString(componentName);
                if (component == null) return;
                try { startActivity(new Intent(Intent.ACTION_DELETE,
                        Uri.parse("package:" + component.getPackageName()))); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "Uninstall is not available", Toast.LENGTH_SHORT).show(); }
            }
        });
        content.addView(home, new FrameLayout.LayoutParams(-1, -1));

        // V5 app drawer: fast local search with a Play Store fallback when nothing is installed.
        drawer = new FrameLayout(this);
        drawerColumn = new LinearLayout(this);
        drawerColumn.setOrientation(LinearLayout.VERTICAL);
        drawerColumn.setPadding(dp(12), dp(10), dp(12), dp(8));
        drawerSearch = new EditText(this);
        drawerSearch.setSingleLine(true);
        drawerSearch.setTextSize(16);
        drawerSearch.setTextColor(Color.WHITE);
        drawerSearch.setHintTextColor(0xFFAAB4C8);
        drawerSearch.setHint("Search apps");
        drawerSearch.setPadding(dp(18), dp(11), dp(18), dp(11));
        drawerSearch.setBackground(new GlassDrawable(dp(24), 0x33FFFFFF, true, dp(1)));
        drawerColumn.addView(drawerSearch, new LinearLayout.LayoutParams(-1, dp(50)));
        playStoreHint = new TextView(this);
        playStoreHint.setTextColor(0xFFFFFFFF);
        playStoreHint.setTextSize(14);
        playStoreHint.setPadding(dp(14), dp(11), dp(14), dp(11));
        playStoreHint.setBackground(new GlassDrawable(dp(18), 0x552F7BFF, true, dp(1)));
        playStoreHint.setVisibility(View.GONE);
        playStoreHint.setOnClickListener(v -> openPlayStoreSearch(drawerSearch.getText().toString()));
        LinearLayout.LayoutParams ph = new LinearLayout.LayoutParams(-1, -2);
        ph.topMargin = dp(8);
        drawerColumn.addView(playStoreHint, ph);
        grid = new GridView(this);
        grid.setNumColumns(cfg.columns);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(14));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setFastScrollEnabled(true);
        grid.setFastScrollAlwaysVisible(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < visibleApps.size() && v instanceof HomeView.IconCell) {
                launch(visibleApps.get(pos), ((HomeView.IconCell) v).icon);
            }
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < visibleApps.size()) {
                if (cfg.haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showAppMenu(visibleApps.get(pos));
            }
            return true;
        });
        drawerColumn.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        drawer.addView(drawerColumn, new FrameLayout.LayoutParams(-1, -1));
        drawerSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        drawerSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { filterApps(s.toString()); }
            @Override public void afterTextChanged(Editable e) { }
        });
        drawerSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH && visibleApps.isEmpty()) {
                openPlayStoreSearch(drawerSearch.getText().toString());
                return true;
            }
            return false;
        });
        content.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        shelf = new WidgetShelf(this, cfg, this::applyInsetsNow);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-1, dp(150), Gravity.TOP);
        content.addView(shelf, content.indexOfChild(drawer), sl);
        home.setScrollListener(f -> { scrollFrac = f; pushWallpaperOffset(0f); });

        volume = new VolumeBar(this, cfg);
        root.addView(volume, new FrameLayout.LayoutParams(-1, -1));

        gear = new TextView(this);
        gear.setText("\u2699");
        gear.setTextSize(22);
        gear.setTextColor(Color.WHITE);
        gear.setGravity(Gravity.CENTER);
        gear.setOnClickListener(v -> openSettings());
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(dp(46), dp(46),
                Gravity.TOP | Gravity.END);
        gl.rightMargin = dp(14);
        gl.topMargin = dp(40);
        root.addView(gear, gl);
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);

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
        applyLook();
        loadApps();

        if (!cfg.setupDone) {
            setup = new SetupView(this, cfg, new SetupView.Host() {
                @Override public void onChooseHome() { openHomeChooser(); }
                @Override public void onAutoCopy() { runAutoCopy(); }
                @Override public void onDone() {
                    root.removeView(setup);
                    setup = null;
                    maybeAutoCopy();
                }
            });
            root.addView(setup, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    private void applyInsetsNow() {
        updateShelf();
        applyInsets();
    }

    private void updateShelf() {
        boolean show = copyMode() && !cfg.widgetIds().isEmpty();
        shelf.setVisibility(show ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) shelf.getLayoutParams();
        lp.topMargin = topInset + dp(8);
        shelf.setLayoutParams(lp);
    }

    private void pushWallpaperOffset(float extra) { pushWallpaperOffset(extra, 0f); }

    private void pushWallpaperOffset(float extraX, float extraY) {
        try {
            WallpaperManager.getInstance(this).setWallpaperOffsets(root.getWindowToken(),
                    Math.max(0f, Math.min(1f, scrollFrac + extraX)),
                    Math.max(0f, Math.min(1f, 0.5f + extraY)));
        } catch (Throwable ignored) { }
    }

    /** Liquid Glass look for everything that is drawn by the launcher itself. */
    private void applyLook() {
        gear.setVisibility(cfg.gear ? View.VISIBLE : View.GONE);
        if (cfg.glass) {
            gear.setBackground(new GlassDrawable(dp(23), 0x44FFFFFF, cfg.texture, dp(1.2f)));
        } else {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(0xCC2F7BFF);
            gear.setBackground(g);
        }
        home.applyDockLook();
        shelf.reload(); // Apply the current V5 widget width/height settings.
        updateShelf();
        applyInsets();
        drawer.setBackgroundColor(copyMode() ? (cfg.glass ? 0x99070B14 : 0xF2070B14) : 0);
        applyBlur();
        boostRefresh(false);
        HyperService.refresh();
    }

    private void applyBlur() {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            boolean on = cfg.glass && (panelVisible() || (copyMode() && drawerOpen));
            getWindow().setBackgroundBlurRadius(on ? (int) (cfg.glassBlur * density / 2f) : 0);
            float br = cfg.glassBlur * density / 7f;
            home.setRenderEffect(on && br >= 1f
                    ? RenderEffect.createBlurEffect(br, br, Shader.TileMode.CLAMP) : null);
        } catch (Throwable ignored) { }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (cfg.iosVolume && volume.onKey(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_CUSTOM_ICON) {
            if (res == RESULT_OK && data != null && data.getData() != null && pendingIconKey != null) {
                Uri picked = data.getData();
                try { getContentResolver().takePersistableUriPermission(picked,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
                getSharedPreferences("hyper_custom_icons", MODE_PRIVATE).edit()
                        .putString(pendingIconKey, picked.toString()).apply();
                loadApps();
            }
            pendingIconKey = null;
        }
        shelf.onResult(req, res);
    }

    @Override protected void onStart() {
        super.onStart();
        shelf.start();
        shelf.reload();
        updateShelf();
    }

    @Override protected void onStop() {
        super.onStop();
        shelf.stop();
    }

    void addWidgetDialog() {
        final List<AppWidgetProviderInfo> ps = shelf.providers();
        final String[] names = new String[ps.size()];
        PackageManager pm = getPackageManager();
        for (int i = 0; i < names.length; i++) names[i] = String.valueOf(ps.get(i).loadLabel(pm));
        new AlertDialog.Builder(this).setTitle("Add widget")
                .setItems(names, (dlg, which) -> shelf.add(ps.get(which))).show();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        ui.removeCallbacksAndMessages(null);
    }

    @Override protected void onResume() {
        super.onResume();
        if (zoom != null && !closing && (pendingClose || !zooming)) playClose();
        else if (zoom == null && hiddenIcon != null) restoreHiddenIcon();
        boostRefresh(false);
        if (cfg.depth && sensors != null) {
            Sensor rotation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            Sensor a = rotation != null ? rotation : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (a != null) sensors.registerListener(tilt, a, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (held) setHold(false);
        if (sensors != null) sensors.unregisterListener(tilt);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("drawer", false)) { // from the floating orb: Apps
            if (panelVisible()) hideSettings();
            if (copyMode()) setDrawer(true);
            return;
        }
        if (Intent.ACTION_MAIN.equals(i.getAction())) { // Home button / home gesture
            if (zoom != null) { // opening or open: turn around, never start the app again
                if (!closing) playClose();
                return;
            }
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
        if (zoom != null && !closing) playClose();
        else if (panelVisible()) hideSettings();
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
        grid.setPadding(gx, dp(16), gx, dp(16));
        if (drawerColumn != null)
            drawerColumn.setPadding(leftInset + dp(12), topInset + dp(10), rightInset + dp(12), bottomInset + dp(8));
        int shelfH = (copyMode() && !cfg.widgetIds().isEmpty()) ? shelf.heightPx() + dp(8) : 0;
        home.setInsets(leftInset, topInset + dp(8) + shelfH, rightInset, bottomInset + dp(6));
        volume.setPadding(leftInset, 0, 0, 0);
        FrameLayout.LayoutParams gl = (FrameLayout.LayoutParams) gear.getLayoutParams();
        gl.topMargin = topInset + dp(10);
        gear.setLayoutParams(gl);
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
        drawer.setBackgroundColor(cm ? (cfg.glass ? 0x99070B14 : 0xF2070B14) : 0);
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
        applyInsetsNow();
        applyLook();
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
        applyBlur();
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
                a.icon = loadAppIcon(a.cn, ri.loadIcon(pm));
                a.color = avgColor(a.icon);
                out.add(a);
            }
            Collections.sort(out, (x, y) -> x.label.compareToIgnoreCase(y.label));
            runOnUiThread(() -> {
                apps.clear();
                apps.addAll(out);
                filterApps(drawerSearch == null ? "" : drawerSearch.getText().toString());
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
        if (!cfg.autoCopy || !cfg.setupDone || cfg.home != null) return;
        runAutoCopy();
    }

    private void runAutoCopy() {
        if (autoTried || apps.isEmpty()) {
            if (apps.isEmpty()) ui.postDelayed(this::runAutoCopy, 800);
            return;
        }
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
                updateShelf();
                Toast.makeText(this, r.exact
                                ? "Copied " + label + " home screen"
                                : label + " locks its layout - copied dock + all apps",
                        Toast.LENGTH_LONG).show();
            });
        }, "hyper-copy").start();
    }

    // ---------------------------------------------------------------- grid UI

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleApps.size(); }
        @Override public Object getItem(int i) { return visibleApps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View cv, ViewGroup parent) {
            HomeView.IconCell cell = cv instanceof HomeView.IconCell
                    ? (HomeView.IconCell) cv : new HomeView.IconCell(MainActivity.this, cfg, false);
            AppItem it = visibleApps.get(pos);
            cell.bind(it.icon, it.label);
            boolean hidden = (zooming || zoom != null) && cell.icon == hiddenIcon;
            cell.icon.setAlpha(hidden ? 0f : 1f);
            return cell;
        }
    }

    private void showAppMenu(final AppItem it) {
        final String pkg = it.cn.getPackageName();
        final boolean hasCustom = getSharedPreferences("hyper_custom_icons", MODE_PRIVATE)
                .contains(it.cn.flattenToString());
        ArrayList<String> choices = new ArrayList<>();
        choices.add("Open " + it.label);
        choices.add("Customize icon");
        choices.add("App info");
        choices.add("Uninstall");
        if (hasCustom) choices.add("Reset custom icon");
        new AlertDialog.Builder(this)
                .setTitle(it.label)
                .setIcon(it.icon)
                .setItems(choices.toArray(new String[0]), (dlg, which) -> {
                    try {
                        if (which == 0) {
                            Intent open = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                    .setComponent(it.cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(open);
                        } else if (which == 1) {
                            pendingIconKey = it.cn.flattenToString();
                            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                            startActivityForResult(pick, REQ_CUSTOM_ICON);
                        } else if (which == 2) {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + pkg)));
                        } else if (which == 3) {
                            startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
                        } else {
                            getSharedPreferences("hyper_custom_icons", MODE_PRIVATE).edit()
                                    .remove(it.cn.flattenToString()).apply();
                            loadApps();
                        }
                    } catch (Exception e) {
                        Toast.makeText(this, "Not available", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private Drawable loadAppIcon(ComponentName component, Drawable fallback) {
        String raw = getSharedPreferences("hyper_custom_icons", MODE_PRIVATE)
                .getString(component.flattenToString(), null);
        if (raw == null) return fallback;
        try (java.io.InputStream in = getContentResolver().openInputStream(Uri.parse(raw))) {
            Drawable d = Drawable.createFromStream(in, null);
            return d != null ? d : fallback;
        } catch (Exception ignored) { return fallback; }
    }

    private void addAppToHomeDialog() {
        if (apps.isEmpty() || cfg.home == null) {
            Toast.makeText(this, "Copy a launcher layout first", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;
        new AlertDialog.Builder(this).setTitle("Add app to Home")
                .setItems(labels, (dialog, which) -> addAppToHome(apps.get(which)))
                .setNegativeButton("Cancel", null).show();
    }

    private void addAppToHome(AppItem app) {
        try {
            org.json.JSONObject model = new org.json.JSONObject(cfg.home);
            org.json.JSONArray pages = model.optJSONArray("pages");
            if (pages == null) pages = new org.json.JSONArray();
            org.json.JSONArray dockItems = model.optJSONArray("dock");
            String key = app.cn.flattenToString();
            if (containsHomeApp(pages, key) || containsHomeApp(dockItems, key)) {
                Toast.makeText(this, "This app is already on Home", Toast.LENGTH_SHORT).show();
                return;
            }
            int cols = Math.max(3, Math.min(8, model.optInt("cols", 4)));
            int rows = Math.max(3, Math.min(10, model.optInt("rows", 5)));
            org.json.JSONArray page = pages.length() > 0 ? pages.optJSONArray(pages.length() - 1) : null;
            if (page == null) { page = new org.json.JSONArray(); pages.put(page); }
            boolean[][] used = new boolean[rows][cols];
            for (int i = 0; i < page.length(); i++) {
                org.json.JSONObject item = page.optJSONObject(i);
                if (item != null) {
                    int x = item.optInt("x", -1), y = item.optInt("y", -1);
                    if (x >= 0 && x < cols && y >= 0 && y < rows) used[y][x] = true;
                }
            }
            int fx = -1, fy = -1;
            for (int y = 0; y < rows && fy < 0; y++) for (int x = 0; x < cols; x++)
                if (!used[y][x]) { fx = x; fy = y; break; }
            if (fy < 0) {
                page = new org.json.JSONArray();
                pages.put(page);
                fx = 0; fy = 0;
            }
            org.json.JSONObject entry = new org.json.JSONObject();
            entry.put("t", "app"); entry.put("c", key); entry.put("x", fx); entry.put("y", fy);
            page.put(entry);
            model.put("pages", pages);
            cfg.home = model.toString();
            cfg.save();
            rebuildHome();
            Toast.makeText(this, "Added " + app.label + " to Home", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't update the home layout", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean containsHomeApp(org.json.JSONArray items, String component) {
        if (items == null) return false;
        for (int i = 0; i < items.length(); i++) {
            Object raw = items.opt(i);
            if (raw instanceof org.json.JSONArray) {
                if (containsHomeApp((org.json.JSONArray) raw, component)) return true;
                continue;
            }
            org.json.JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            if ("app".equals(item.optString("t")) && component.equals(item.optString("c"))) return true;
            if ("folder".equals(item.optString("t"))) {
                org.json.JSONArray children = item.optJSONArray("a");
                if (children != null) for (int j = 0; j < children.length(); j++)
                    if (component.equals(children.optString(j))) return true;
            }
        }
        return false;
    }

    private void filterApps(String query) {
        if (visibleApps == null || adapter == null) return;
        visibleApps.clear();
        String q = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        for (AppItem app : apps) {
            if (q.isEmpty() || app.label.toLowerCase(java.util.Locale.ROOT).contains(q)
                    || app.cn.getPackageName().toLowerCase(java.util.Locale.ROOT).contains(q))
                visibleApps.add(app);
        }
        adapter.notifyDataSetChanged();
        if (playStoreHint != null) {
            boolean offer = !q.isEmpty() && visibleApps.isEmpty();
            playStoreHint.setVisibility(offer ? View.VISIBLE : View.GONE);
            if (offer) playStoreHint.setText("Search Google Play for  “" + query.trim() + "”  →");
        }
    }

    private void openPlayStoreSearch(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q) + "&c=apps")));
        } catch (Exception e) {
            try { startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(q) + "&c=apps"))); }
            catch (Exception ignored) { Toast.makeText(this, "Google Play is not available", Toast.LENGTH_SHORT).show(); }
        }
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
        if (zoom != null) { // tapped another app while one is opening or closing
            boolean opening = zooming && !closing && zoom.progress() < 0.9f;
            if (opening && cfg.instantTap) { // almost nothing visible yet: open the new app right now
                zoom.release();
                root.removeView(zoom);
                zoom = null;
                restoreHiddenIcon();
                zooming = false;
                pendingClose = false;
                closing = false;
                boostRefresh(false);
                try {
                    startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(item.cn)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                            ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle());
                    overridePendingTransition(0, 0);
                } catch (Exception e) { toastFail(); }
                return;
            }
            zoom.release();
            root.removeView(zoom);
            zoom = null;
            restoreHiddenIcon();
            zooming = false;
            pendingClose = false;
            closing = false;
        }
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
        zoom.prepare(item.icon, cfg.autoColor ? correctLaunchColor(item.color) : item.color,
                originRect(lastRect), cfg, content);
        zooming = true;
        boostRefresh(true);

        // RS: Started -> App Open -> Almost -> Done. Keep the app-launch point user tunable.
        float launchAt = cfg.parallel ? cfg.rsLaunchAt / 100f : 1f;
        if (!cfg.responsive && launchAt < 1f) launchAt = Math.min(1f, launchAt + 0.08f);
        zoom.play(true, cfg, launchAt, () -> startApp(in), () -> {
            zooming = false;
            boostRefresh(false);
        });
    }

    private int correctLaunchColor(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        // Normalize muddy/extreme icon averages while keeping the app's own hue.
        hsv[1] = Math.max(0.28f, Math.min(0.88f, hsv[1]));
        hsv[2] = Math.max(0.42f, Math.min(0.90f, hsv[2]));
        return Color.HSVToColor(0xFF, hsv);
    }

    private void restoreHiddenIcon() {
        if (hiddenIcon != null) {
            hiddenIcon.setAlpha(1f);
            hiddenIcon.invalidate();
        }
        hiddenIcon = null;
    }

    private void startApp(Intent in) {
        try {
            ActivityOptions o = ActivityOptions.makeCustomAnimation(this, 0, 0);
            startActivity(in, o.toBundle());
            overridePendingTransition(0, 0);
            pendingClose = true;
        } catch (Exception e) {
            toastFail();
            pendingClose = true; // nothing opened: shrink straight back
            ui.post(() -> { if (zoom != null && pendingClose) playClose(); });
        }
    }

    private void playClose() {
        if (zoom == null || closing) return;
        pendingClose = false;
        closing = true;
        zooming = true;
        boostRefresh(true);
        zoom.reverse(cfg, this::finishZoom);
    }

    private void finishZoom() {
        if (zoom != null) {
            zoom.release();
            root.removeView(zoom);
            zoom = null;
        }
        restoreHiddenIcon();
        content.setScaleX(1f);
        content.setScaleY(1f);
        content.setAlpha(1f);
        zooming = false;
        pendingClose = false;
        closing = false;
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
            float want = (cfg.fps120 || (on && cfg.smoother && cfg.level >= 2)) ? maxRefresh() : 0f;
            if (lp.preferredRefreshRate != want) {
                lp.preferredRefreshRate = want;
                getWindow().setAttributes(lp);
            }
        } catch (Throwable ignored) { }
    }

    private float maxRefresh() {
        float m = 60f;
        try {
            Display disp = getWindowManager().getDefaultDisplay();
            for (Display.Mode md : disp.getSupportedModes()) m = Math.max(m, md.getRefreshRate());
        } catch (Throwable t) {
            m = 120f;
        }
        return m;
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
        if (setup == null && !panelVisible() && volume.handles(ev)) return true;
        if (setup != null || panelVisible() || zooming || zoom != null) return super.dispatchTouchEvent(ev);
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
                @Override public void onLookChanged() { applyLook(); if (panel != null) panel.refresh(); }
                @Override public void onAddWidget() { addWidgetDialog(); }
                @Override public void onReplaySetup() {
                    hideSettings();
                    cfg.setupDone = false;
                    cfg.save();
                    recreate();
                }
            });
            panel.setPadding(0, topInset, 0, bottomInset);
            panel.setVisibility(View.GONE);
            root.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        }
        setHold(false);
        panel.refresh();
        panel.setVisibility(View.VISIBLE);
        applyBlur();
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
                .withEndAction(() -> { panel.setVisibility(View.GONE); applyBlur(); }).start();
    }

    private int dp(float v) {
        return (int) (v * density + 0.5f);
    }
}
