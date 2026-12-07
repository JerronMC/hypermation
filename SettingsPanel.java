package com.hypermation.launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;

/** Settings screen (built in code: no XML, no extra resources). */
final class SettingsPanel extends FrameLayout {
    interface Host {
        void onBack();
        void onPreview(View anchor);
        void onSwitchLauncher();
        void onCopy(String pkg, String label);
        void onLayoutChanged();
        void onLookChanged();
        void onAddWidget();
        void onReplaySetup();
    }

    private static final int ACCENT = 0xFF2F7BFF;
    private static final int CARD = 0xFF151C2B;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int SUB = 0xFFAAB4C8;

    private final AnimConfig cfg;
    private final Host host;
    private final float d;
    private ScrollView sv;
    private LinearLayout list;
    private CurveGraph graph;

    SettingsPanel(Context c, AnimConfig cfg, Host host) {
        super(c);
        this.cfg = cfg;
        this.host = host;
        this.d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(cfg.glass ? 0xB8070B14 : 0xFA070B14);
        setClickable(true);
        build();
    }

    void refresh() {
        build();
    }

    private int dp(float v) {
        return (int) (v * d + 0.5f);
    }

    private void layoutChanged() {
        cfg.save();
        host.onLayoutChanged();
    }

    private void build() {
        final int keep = sv != null ? sv.getScrollY() : 0;
        setBackgroundColor(cfg.glass ? 0xB8070B14 : 0xFA070B14);
        removeAllViews();
        sv = new ScrollView(getContext());
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(8), dp(16), dp(32));
        sv.addView(list, new ViewGroup.LayoutParams(-1, -2));
        addView(sv, new FrameLayout.LayoutParams(-1, -1));

        // header
        LinearLayout head = new LinearLayout(getContext());
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("\u2039", 34, TEXT, true);
        back.setPadding(dp(8), 0, dp(16), dp(4));
        back.setOnClickListener(v -> host.onBack());
        head.addView(back);
        head.addView(text("Hypermation", 24, TEXT, true));
        list.addView(head);
        TextView sub = text("V5 \u2022 RS motion, Liquid Glass, custom home editing, search and widgets", 13, SUB, false);
        sub.setPadding(dp(8), 0, 0, dp(6));
        list.addView(sub);
        addJumpBar();

        // ---- animation on/off
        label("App animation");
        LinearLayout main = card();
        switchRow(main, "App Animation Open/Close", "Icon grows to the center, then shrinks back",
                cfg.enabled, v -> { cfg.enabled = v; cfg.save(); });
        list.addView(main);

        // ---- open like
        label("Open like");
        LinearLayout styles = card();
        chipRow(styles, AnimConfig.STYLES, cfg.style, 5, i -> { cfg.applyPreset(i); build(); });
        TextView hint0 = text("Loads that style's timing, corners and smoothing. Tune anything below.",
                12, SUB, false);
        hint0.setPadding(0, dp(8), 0, 0);
        styles.addView(hint0);
        list.addView(styles);

        label("Open from");
        LinearLayout origin = card();
        chipRow(origin, AnimConfig.ORIGINS, cfg.origin, 3, i -> { cfg.origin = i; cfg.save(); });
        list.addView(origin);

        // ---- shape + smoothing
        label("Shape and smoothing");
        LinearLayout shape = card();
        seekRow(shape, "Start corner (small)", 0, 60, cfg.cornerStartDp, " dp", v -> cfg.cornerStartDp = v, null);
        seekRow(shape, "End corner (full screen)", 15, 150, cfg.cornerDp, " dp", v -> cfg.cornerDp = v, null);
        seekRow(shape, "Smooth size", 0, 100, cfg.sizeSmooth, "%", v -> cfg.sizeSmooth = v, null);
        seekRow(shape, "Smooth position", 0, 100, cfg.posSmooth, "%", v -> cfg.posSmooth = v, null);
        list.addView(shape);

        // ---- timing
        label("Timing");
        LinearLayout timing = card();
        graph = new CurveGraph(getContext(), cfg);
        timing.addView(graph, new LinearLayout.LayoutParams(-1, -2));
        seekRow(timing, "Duration", 100, 3000, cfg.duration, " ms", v -> cfg.duration = v, null);
        seekRow(timing, "Response", 0, 100, cfg.response, "%", v -> cfg.response = v, null);
        seekRow(timing, "Smoothness", 0, 100, cfg.smoothness, "%", v -> cfg.smoothness = v, null);
        seekRow(timing, "Close speed", 25, 300, cfg.closeSpeed, "%", v -> cfg.closeSpeed = v, null);
        list.addView(timing);

        label("RS animation engine");
        LinearLayout rs = card();
        seekRow(rs, "App launch phase", 0, 100, cfg.rsLaunchAt, "%", v -> cfg.rsLaunchAt = v, null);
        switchRow(rs, "Automatic launch color correction", "Balances the icon-derived animation color for a clearer surface",
                cfg.autoColor, v -> { cfg.autoColor = v; cfg.save(); });
        rs.addView(text("RS stages: Started → App Open → Almost → Done. With Parallel Animation on, 0% launches immediately and 100% waits for the animation to finish. With it off, the app launches after the animation.",
                12, SUB, false));
        list.addView(rs);

        // ---- behavior
        label("Behavior");
        LinearLayout toggles = card();
        switchRow(toggles, "Parallel Animation", "When on, use the RS launch phase during the animation; when off, launch after it finishes",
                cfg.parallel, v -> { cfg.parallel = v; cfg.save(); });
        switchRow(toggles, "Smoother", "Softer motion and higher refresh rate",
                cfg.smoother, v -> { cfg.smoother = v; cfg.save(); });
        switchRow(toggles, "Responsive", "Touch feedback and quicker launch",
                cfg.responsive, v -> { cfg.responsive = v; cfg.save(); });
        switchRow(toggles, "Instant open while animating", "Tap another app mid-animation and it opens right away",
                cfg.instantTap, v -> { cfg.instantTap = v; cfg.save(); });
        switchRow(toggles, "Haptics", "Light vibration on open and long press",
                cfg.haptics, v -> { cfg.haptics = v; cfg.save(); });
        list.addView(toggles);

        // ---- performance
        label("Performance");
        LinearLayout perf = card();
        chipRow(perf, AnimConfig.LEVELS, cfg.level, 4, i -> { cfg.level = i; cfg.save(); });
        TextView hint = text("Low = lightest on battery \u2022 Ultra = most effects", 12, SUB, false);
        hint.setPadding(0, dp(8), 0, 0);
        perf.addView(hint);
        list.addView(perf);

        // ---- layout
        label("Layout");
        LinearLayout lay = card();
        seekRow(lay, "Columns (drawer)", 3, 8, cfg.columns, "", v -> cfg.columns = v, this::layoutChanged);
        seekRow(lay, "Icon size", 32, 110, cfg.iconDp, " dp", v -> cfg.iconDp = v, this::layoutChanged);
        switchRow(lay, "App names", "Show labels under icons",
                cfg.labels, v -> { cfg.labels = v; layoutChanged(); });
        list.addView(lay);

        label("Home screen and dock");
        LinearLayout dock = card();
        switchRow(dock, "Dock background", "Show or hide the translucent bottom dock surface",
                cfg.dockBackground, v -> { cfg.dockBackground = v; cfg.save(); host.onLookChanged(); });
        seekRow(dock, "Dock corner radius", 15, 150, cfg.dockCornerDp, " dp",
                v -> cfg.dockCornerDp = v, () -> host.onLookChanged());
        seekRow(dock, "Dock background opacity", 10, 100, cfg.dockOpacity, "%",
                v -> cfg.dockOpacity = v, () -> host.onLookChanged());
        chipRow(dock, new String[]{"Glass", "Bright", "Blue"}, cfg.dockTint, 3, i -> {
            cfg.dockTint = i; cfg.save(); host.onLookChanged();
        });
        dock.addView(text("Hold an empty area of the home screen to enter Edit Mode. Hold an app once to enter Edit Mode, then hold and drag it to reposition. Drag it to Remove to remove it from the home layout without uninstalling it.",
                12, SUB, false));
        list.addView(dock);

        // ---- V3: look
        label("Liquid Glass");
        LinearLayout gl = card();
        switchRow(gl, "Liquid Glass", "Frosted dock, buttons and panels with a light-catching edge",
                cfg.glass, v -> { cfg.glass = v; cfg.save(); host.onLookChanged(); });
        switchRow(gl, "Advanced texture", "Fine grain on glass surfaces",
                cfg.texture, v -> { cfg.texture = v; cfg.save(); host.onLookChanged(); });
        seekRow(gl, "Background blur", 0, 200, cfg.glassBlur, "", v -> cfg.glassBlur = v,
                () -> host.onLookChanged());
        switchRow(gl, "Glass icons", "Glass plate behind every icon",
                cfg.glassIcons, v -> { cfg.glassIcons = v; layoutChanged(); });
        switchRow(gl, "Glass lens", "Dock bends light at its edges (Android 13+)",
                cfg.lens, v -> { cfg.lens = v; cfg.save(); host.onLookChanged(); });
        switchRow(gl, "Settings button", "Always show the gear on the home screen",
                cfg.gear, v -> { cfg.gear = v; cfg.save(); host.onLookChanged(); });
        list.addView(gl);

        label("Smoothness");
        LinearLayout fp = card();
        switchRow(fp, "120 fps", "Always use the highest refresh rate this screen supports",
                cfg.fps120, v -> { cfg.fps120 = v; cfg.save(); host.onLookChanged(); });
        switchRow(fp, "iOS volume bar", "Slim glass volume pill while you are on the home screen",
                cfg.iosVolume, v -> { cfg.iosVolume = v; cfg.save(); });
        list.addView(fp);

        label("Volume bar");
        LinearLayout vb = card();
        chipRow(vb, new String[]{"Left", "Right"}, cfg.volSide, 2, i -> { cfg.volSide = i; cfg.save(); });
        seekRow(vb, "Size", 60, 200, cfg.volSize, "%", v -> cfg.volSize = v, null);
        vb.addView(text("Drag inside the bar to change volume. Tap the three dots for Volume, "
                + "Notification and Clock, and slide the bottom bar to set a timer.", 12, SUB, false));
        list.addView(vb);

        label("Dynamic Island");
        LinearLayout is = card();
        TextView en = button("1.  Turn on the Hypermation service (Accessibility)", ACCENT);
        en.setOnClickListener(v -> openIntent(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        is.addView(en, rowParams(4));
        TextView na = button("2.  Allow Notification access (music + alerts)", 0xFF232C3F);
        na.setOnClickListener(v -> openIntent(new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")));
        is.addView(na, rowParams(8));
        TextView restricted = button("Fix “App was denied access”", 0xFF232C3F);
        restricted.setOnClickListener(v -> new AlertDialog.Builder(getContext())
                .setTitle("Allow Hypermation's restricted settings")
                .setMessage("Some Android versions block Accessibility or notification access for apps installed outside an app store. Android requires you to approve this manually:\n\n1. Open Hypermation App info below.\n2. Open the menu (⋮) and choose Allow restricted settings, if Android shows that option.\n3. Return to Settings → Accessibility → Downloaded apps and enable Hypermation.\n4. For notifications, also enable Hypermation in Notification access.\n\nThis launcher cannot grant these protected permissions itself.")
                .setNegativeButton("Close", null)
                .setPositiveButton("Open App info", (d, w) -> openIntent(new android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + getContext().getPackageName()))))
                .show());
        is.addView(restricted, rowParams(8));
        switchRow(is, "Dynamic Island", "Around the front camera, over every app",
                cfg.islandOn, v -> { cfg.islandOn = v; cfg.save(); host.onLookChanged(); });
        switchRow(is, "Always visible", "Off = only shows when something happens",
                cfg.islandAlways, v -> { cfg.islandAlways = v; cfg.save(); host.onLookChanged(); });
        seekRow(is, "Move down / up", -20, 80, cfg.islandY, " dp", v -> cfg.islandY = v, () -> host.onLookChanged());
        seekRow(is, "Camera width", 60, 220, cfg.islandW, " dp", v -> cfg.islandW = v, () -> host.onLookChanged());
        seekRow(is, "Camera height", 20, 60, cfg.islandH, " dp", v -> cfg.islandH = v, () -> host.onLookChanged());
        seekRow(is, "Expanded size", 70, 150, cfg.islandScale, "%", v -> cfg.islandScale = v, () -> host.onLookChanged());
        String[] fn = {"Music", "Timer", "Clock", "Flashlight", "Face lock / unlock", "Battery", "Notifications"};
        int[] fb = {AnimConfig.F_MUSIC, AnimConfig.F_TIMER, AnimConfig.F_CLOCK, AnimConfig.F_TORCH,
                AnimConfig.F_LOCK, AnimConfig.F_BATT, AnimConfig.F_NOTIF};
        for (int i = 0; i < fn.length; i++) {
            final int bit = fb[i];
            switchRow(is, fn[i], "Show in the island", (cfg.islandFeat & bit) != 0, v -> {
                cfg.islandFeat = v ? (cfg.islandFeat | bit) : (cfg.islandFeat & ~bit);
                cfg.save();
                host.onLookChanged();
            });
        }
        is.addView(text("Tap the island to open it, swipe it sideways to change page. The lock page shows "
                + "your lock state; Android does not let apps read the real face scan.", 12, SUB, false));
        list.addView(is);

        label("Floating orb");
        LinearLayout fb2 = card();
        switchRow(fb2, "Floating orb", "Drag it anywhere. Tap for the action ring (needs the service above)",
                cfg.ballOn, v -> { cfg.ballOn = v; cfg.save(); host.onLookChanged(); });
        chipRow(fb2, new String[]{"Small", "Medium", "Large"}, cfg.ballSize, 3, i -> {
            cfg.ballSize = i; cfg.save(); host.onLookChanged(); });
        fb2.addView(text("Ring: Home, Back, Recents, Control center, Alerts, Screenshot, Freeze 0.2s, "
                + "Record, Lock, Apps.", 12, SUB, false));
        list.addView(fb2);

        label("Widgets");
        LinearLayout wd = card();
        TextView add = button("+  Add widget", ACCENT);
        add.setOnClickListener(v -> host.onAddWidget());
        wd.addView(add, rowParams(4));
        seekRow(wd, "Widget width", 120, 360, cfg.widgetWidthDp, " dp", v -> cfg.widgetWidthDp = v,
                () -> host.onLookChanged());
        seekRow(wd, "Widget height", 90, 280, cfg.widgetHeightDp, " dp", v -> cfg.widgetHeightDp = v,
                () -> host.onLookChanged());
        wd.addView(text("Long press a widget to move it left/right or remove it. Width and height are adjustable above. Widget content, fonts and internal colors are controlled by each widget provider; Hypermation hosts and sizes them using Android's widget system.",
                12, SUB, false));
        list.addView(wd);

        label("Wallpaper depth");
        LinearLayout dp3 = card();
        switchRow(dp3, "3D depth", "Dock and icons float apart when you tilt the phone; wallpaper shifts with pages",
                cfg.depth, v -> { cfg.depth = v; cfg.save(); });
        seekRow(dp3, "Depth strength", 0, 100, cfg.depthStrength, "%", v -> cfg.depthStrength = v, null);
        TextView wp = button("Change wallpaper", 0xFF232C3F);
        wp.setOnClickListener(v -> openIntent(new android.content.Intent(android.content.Intent.ACTION_SET_WALLPAPER)));
        dp3.addView(wp, rowParams(8));
        TextView ls = button("Lock screen settings", 0xFF232C3F);
        ls.setOnClickListener(v -> openIntent(new android.content.Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)));
        dp3.addView(ls, rowParams(8));
        dp3.addView(text("Android keeps the lock screen and notification shade inside the system, so a launcher "
                + "can only open their settings.", 12, SUB, false));
        list.addView(dp3);

        label("App drawer and app actions");
        LinearLayout search = card();
        search.addView(text("The drawer search filters installed app names and package names. If no installed app matches, the search suggestion opens the matching Google Play results. Long-press an app for Open, Customize icon, App info and Uninstall. Custom icons are chosen from your own image files.",
                13, SUB, false));
        list.addView(search);

        // ---- gestures
        label("Gesture bar");
        LinearLayout gest = card();
        boolean gm = MainActivity.gestureMode(getContext());
        switchRow(gest, "Gesture bar support",
                gm ? "Gesture navigation detected - edge to edge, no bar scrim"
                        : "Edge to edge, no bar scrim (3-button nav detected)",
                cfg.gestureNav, v -> { cfg.gestureNav = v; layoutChanged(); });
        switchRow(gest, "Swipe up for all apps", "Needs the copied home screen",
                cfg.swipeUp, v -> { cfg.swipeUp = v; cfg.save(); });
        TextView gh = text("HyperOS / MIUI blocks the system's full-screen gestures for third-party "
                + "launchers (the 'Attention' pop-up). That is a system rule an app cannot bypass. "
                + "Use Buttons navigation, or swipe up inside Hypermation for all apps.", 12, SUB, false);
        gh.setPadding(0, dp(8), 0, 0);
        gest.addView(gh);
        TextView nav = button("Open system settings", 0xFF232C3F);
        nav.setOnClickListener(v -> openIntent(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)));
        gest.addView(nav, rowParams(8));
        list.addView(gest);

        // ---- original launcher
        label("Original launcher");
        LinearLayout orig = card();
        TextView status = text(cfg.home == null ? "Not copied yet"
                : "Copied from " + cfg.homeFrom, 14, ACCENT, true);
        status.setPadding(0, dp(4), 0, dp(6));
        orig.addView(status);
        switchRow(orig, "Use copied layout", "Off = plain app grid as home",
                cfg.useCopy, v -> { cfg.useCopy = v; layoutChanged(); });
        PackageManager pm = getContext().getPackageManager();
        List<ResolveInfo> cands = OriginalCopier.candidates(getContext());
        if (cands.isEmpty()) {
            orig.addView(text("No other launcher found on this phone", 12, SUB, false));
        }
        for (int i = 0; i < cands.size() && i < 4; i++) {
            final String pkg = cands.get(i).activityInfo.packageName;
            final String name = String.valueOf(cands.get(i).loadLabel(pm));
            TextView b = button((cfg.home == null ? "Copy " : "Copy again: ") + name, 0xFF232C3F);
            b.setOnClickListener(v -> host.onCopy(pkg, name));
            orig.addView(b, rowParams(8));
        }
        TextView note = text("Widgets can't be copied. Some launchers lock their layout; then "
                + "Hyper copies the dock and all apps instead.", 12, SUB, false);
        note.setPadding(0, dp(8), 0, 0);
        orig.addView(note);
        list.addView(orig);

        // ---- buttons
        TextView test = button("Test Zoom Animation", ACCENT);
        test.setOnClickListener(v -> host.onPreview(v));
        list.addView(test, rowParams(4));

        TextView sw = button("Switch back to normal launcher", 0xFF232C3F);
        sw.setOnClickListener(v -> host.onSwitchLauncher());
        list.addView(sw, rowParams(10));

        TextView again = button("Show intro and setup again", 0xFF232C3F);
        again.setOnClickListener(v -> host.onReplaySetup());
        list.addView(again, rowParams(10));

        TextView reset = button("Reset to default", 0xFF232C3F);
        reset.setOnClickListener(v -> { cfg.reset(); layoutChanged(); build(); });
        list.addView(reset, rowParams(10));

        sv.post(() -> sv.scrollTo(0, keep));
    }

    private void openIntent(android.content.Intent i) {
        try { getContext().startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { android.widget.Toast.makeText(getContext(), "Not available", android.widget.Toast.LENGTH_SHORT).show(); }
    }

    /** Sticky-looking row of big chips that jump to a section. */
    private void addJumpBar() {
        final String[] names = {"Animation", "Timing", "RS", "Home", "Glass", "Drawer", "Volume", "Island", "Orb", "Widgets", "Layout", "Gestures", "Launcher"};
        final String[] keys = {"APP ANIMATION", "TIMING", "RS ANIMATION ENGINE", "HOME SCREEN AND DOCK", "LIQUID GLASS", "APP DRAWER AND APP ACTIONS", "VOLUME BAR", "DYNAMIC ISLAND", "FLOATING ORB", "WIDGETS", "LAYOUT", "GESTURE BAR", "ORIGINAL LAUNCHER"};
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(getContext());
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(getContext());
        for (int i = 0; i < names.length; i++) {
            final String key = keys[i];
            TextView c = text(names[i], 14, TEXT, true);
            c.setPadding(dp(16), dp(10), dp(16), dp(10));
            c.setBackground(new GlassDrawable(dp(20), 0x33FFFFFF, false, dp(1)));
            c.setOnClickListener(v -> {
                for (int k = 0; k < list.getChildCount(); k++) {
                    View ch = list.getChildAt(k);
                    if (ch instanceof TextView && key.equals(String.valueOf(((TextView) ch).getText()))) {
                        sv.smoothScrollTo(0, ch.getTop());
                        return;
                    }
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            row.addView(c, lp);
        }
        hs.addView(row);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.bottomMargin = dp(8);
        list.addView(hs, hp);
    }

    private LinearLayout.LayoutParams rowParams(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private void label(String s) {
        TextView t = text(s.toUpperCase(), 12, SUB, true);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(6), dp(8), 0, dp(6));
        list.addView(t);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView button(String s, int bg) {
        TextView t = text(s, 15, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setBackground(round(bg, 16));
        return t;
    }

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(getContext());
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(10), dp(16), dp(12));
        l.setBackground(cfg.glass ? new GlassDrawable(dp(20), 0x26FFFFFF, cfg.texture, dp(1))
                : round(CARD, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    private interface BoolCb { void on(boolean v); }

    private void switchRow(LinearLayout parent, String title, String sub, boolean on, BoolCb cb) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(title, 17, TEXT, false));
        col.addView(text(sub, 13, SUB, false));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        final Switch sw = new Switch(getContext());
        sw.setChecked(on);
        sw.setThumbTintList(ColorStateList.valueOf(on ? ACCENT : 0xFFB0B8C8));
        sw.setTrackTintList(ColorStateList.valueOf(on ? 0x992F7BFF : 0x55FFFFFF));
        sw.setOnCheckedChangeListener((b, v) -> {
            sw.setThumbTintList(ColorStateList.valueOf(v ? ACCENT : 0xFFB0B8C8));
            sw.setTrackTintList(ColorStateList.valueOf(v ? 0x992F7BFF : 0x55FFFFFF));
            cb.on(v);
        });
        row.addView(sw);
        parent.addView(row);
    }

    private void seekRow(LinearLayout parent, String title, final int min, int max, int cur,
                         final String unit, final IntConsumer set, final Runnable after) {
        LinearLayout head = new LinearLayout(getContext());
        head.setPadding(0, dp(8), 0, 0);
        TextView name = text(title, 17, TEXT, false);
        final TextView val = text(cur + unit, 14, ACCENT, true);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(val);
        parent.addView(head);

        SeekBar sb = new SeekBar(getContext());
        sb.setMax(max - min);
        sb.setProgress(cur - min);
        sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText((p + min) + unit);
                set.accept(p + min);
                if (graph != null) graph.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                cfg.save();
                if (after != null) after.run();
            }
        });
        parent.addView(sb);
    }

    /** Chips wrap into rows of perRow. */
    private void chipRow(LinearLayout parent, String[] names, int sel, int perRow, final IntConsumer set) {
        final TextView[] chips = new TextView[names.length];
        LinearLayout row = null;
        for (int i = 0; i < names.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(getContext());
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
                rp.topMargin = i == 0 ? dp(6) : dp(6);
                parent.addView(row, rp);
            }
            final int idx = i;
            TextView c = text(names[i], 12, TEXT, true);
            c.setGravity(Gravity.CENTER);
            c.setSingleLine(true);
            c.setPadding(dp(2), dp(10), dp(2), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.rightMargin = (i % perRow == perRow - 1) ? 0 : dp(6);
            c.setOnClickListener(v -> {
                for (int j = 0; j < chips.length; j++) paintChip(chips[j], j == idx);
                set.accept(idx);
            });
            chips[i] = c;
            paintChip(c, i == sel);
            row.addView(c, lp);
        }
    }

    private void paintChip(TextView c, boolean on) {
        c.setBackground(round(on ? ACCENT : 0xFF232C3F, 12));
        c.setTextColor(on ? Color.WHITE : 0xFFB0B8C8);
    }
}
