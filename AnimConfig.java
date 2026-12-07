package com.hypermation.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/** All settings + the math that turns them into motion. */
final class AnimConfig {
    static final String[] STYLES = {"HyperOS", "iOS", "OneUI", "Pixel", "Classic",
            "Fluid", "Bounce", "Snappy", "Cinematic", "Glass"};
    static final String[] LEVELS = {"Low", "Mid", "High", "Ultra"};
    static final String[] ORIGINS = {"Icon", "Center", "Bottom"};

    /** "Open like" presets: duration, response, smoothness, corner dp, size smooth, position smooth. */
    private static final int[][] PRESETS = {
            {420, 50, 40, 25, 50, 50}, // HyperOS
            {480, 60, 30, 40, 40, 60}, // iOS
            {380, 45, 50, 26, 60, 40}, // OneUI
            {400, 55, 45, 28, 50, 50}, // Pixel
            {300, 40, 20, 15, 20, 20}, // Classic
            {460, 55, 70, 34, 70, 70}, // Fluid
            {520, 65, 25, 36, 30, 40}, // Bounce
            {260, 70, 30, 20, 40, 40}, // Snappy
            {640, 35, 80, 32, 80, 80}, // Cinematic
            {440, 50, 60, 44, 60, 60}  // Glass
    };

    // animation
    boolean enabled = true;
    int style = 0;
    int duration = 420;      // ms, 150..900
    int response = 50;       // 0..100
    int smoothness = 40;     // 0..100
    int cornerDp = 25;       // 15..150 dp
    int sizeSmooth = 50;     // 0..100
    int posSmooth = 50;      // 0..100
    int closeSpeed = 100;    // 50..150 %
    int origin = 0;          // 0 icon, 1 center, 2 bottom
    int level = 2;           // 0 Low .. 3 Ultra
    boolean parallel = true;
    boolean smoother = true;
    boolean responsive = true;
    boolean haptics = true;

    // layout
    int columns = 4;
    int iconDp = 56;
    boolean labels = true;

    // V5 home editing, dock and RS launch tuning. Existing V4 keys remain unchanged.
    boolean dockBackground = true;
    int dockCornerDp = 44;       // 15..150 dp
    int dockOpacity = 55;        // 10..100 percent
    int dockTint = 0;            // 0 glass, 1 bright, 2 blue
    int rsLaunchAt = 55;         // percent of the open animation before launch
    boolean autoColor = true;
    int widgetWidthDp = 220;
    int widgetHeightDp = 140;

    // V3 look + extras
    boolean glass = true;       // Liquid Glass
    boolean texture = true;     // advanced grain texture
    int glassBlur = 60;         // 0..200 background blur
    boolean fps120 = true;      // always ask for the highest refresh rate
    boolean iosVolume = true;
    boolean depth = true;       // wallpaper 3D depth / tilt
    int depthStrength = 50;     // 0..100
    boolean gear = true;        // always-visible settings button
    boolean setupDone = false;
    boolean autoCopy = true;
    // V4
    static final int F_MUSIC = 1, F_TIMER = 2, F_CLOCK = 4, F_TORCH = 8, F_LOCK = 16, F_BATT = 32, F_NOTIF = 64;
    int cornerStartDp = 15;     // corner when the zoom starts; grows to cornerDp at full screen
    boolean glassIcons = true, lens = true, instantTap = true;
    int volSide = 0;            // 0 left, 1 right
    int volSize = 100;          // 60..200 %
    boolean islandOn = true;
    int islandY = 6, islandW = 104, islandH = 32, islandScale = 100;
    boolean islandAlways = true;
    int islandFeat = 127;
    boolean ballOn = true;
    int ballSize = 1;           // 0 small, 1 medium, 2 large
    int ballX = -1, ballY = -1;
    String widgets = "";        // comma separated appWidgetIds

    // gestures + original launcher copy
    boolean gestureNav = true;
    boolean swipeUp = true;
    boolean useCopy = true;
    String home = null;      // JSON of the copied layout
    String homeFrom = null;  // label of the launcher it was copied from

    private final SharedPreferences sp;
    private final Interpolator[] curves = {
            new PathInterpolator(0.22f, 1f, 0.36f, 1f),      // HyperOS
            null,                                             // iOS (spring)
            new PathInterpolator(0.25f, 0.46f, 0.45f, 0.94f), // OneUI
            new PathInterpolator(0.05f, 0.7f, 0.1f, 1f),      // Pixel
            new DecelerateInterpolator(1.6f),                 // Classic
            new PathInterpolator(0.16f, 1f, 0.3f, 1f),        // Fluid
            null,                                             // Bounce (spring)
            new PathInterpolator(0.4f, 0f, 0.2f, 1f),         // Snappy
            new PathInterpolator(0.7f, 0f, 0.2f, 1f),         // Cinematic
            new PathInterpolator(0.22f, 1f, 0.36f, 1f)        // Glass
    };

    AnimConfig(Context c) {
        sp = c.getSharedPreferences("hyper_anim", Context.MODE_PRIVATE);
        enabled = sp.getBoolean("enabled", enabled);
        style = clamp(sp.getInt("style", style), 0, STYLES.length - 1);
        duration = clamp(sp.getInt("duration", duration), 100, 3000);
        response = sp.getInt("response", response);
        smoothness = sp.getInt("smoothness", smoothness);
        cornerDp = clamp(sp.getInt("cornerDp", cornerDp), 15, 150);
        sizeSmooth = sp.getInt("sizeSmooth", sizeSmooth);
        posSmooth = sp.getInt("posSmooth", posSmooth);
        closeSpeed = clamp(sp.getInt("closeSpeed", closeSpeed), 25, 300);
        origin = clamp(sp.getInt("origin", origin), 0, 2);
        level = clamp(sp.getInt("level", level), 0, 3);
        parallel = sp.getBoolean("parallel", parallel);
        smoother = sp.getBoolean("smoother", smoother);
        responsive = sp.getBoolean("responsive", responsive);
        haptics = sp.getBoolean("haptics", haptics);
        columns = clamp(sp.getInt("columns", columns), 3, 8);
        iconDp = clamp(sp.getInt("iconDp", iconDp), 32, 110);
        labels = sp.getBoolean("labels", labels);
        dockBackground = sp.getBoolean("dockBackground", dockBackground);
        dockCornerDp = clamp(sp.getInt("dockCornerDp", dockCornerDp), 15, 150);
        dockOpacity = clamp(sp.getInt("dockOpacity", dockOpacity), 10, 100);
        dockTint = clamp(sp.getInt("dockTint", dockTint), 0, 2);
        rsLaunchAt = clamp(sp.getInt("rsLaunchAt", rsLaunchAt), 0, 100);
        autoColor = sp.getBoolean("autoColor", autoColor);
        widgetWidthDp = clamp(sp.getInt("widgetWidthDp", widgetWidthDp), 120, 360);
        widgetHeightDp = clamp(sp.getInt("widgetHeightDp", widgetHeightDp), 90, 280);
        gestureNav = sp.getBoolean("gestureNav", gestureNav);
        swipeUp = sp.getBoolean("swipeUp", swipeUp);
        useCopy = sp.getBoolean("useCopy", useCopy);
        glass = sp.getBoolean("glass", glass);
        texture = sp.getBoolean("texture", texture);
        glassBlur = clamp(sp.getInt("glassBlur", glassBlur), 0, 200);
        fps120 = sp.getBoolean("fps120", fps120);
        iosVolume = sp.getBoolean("iosVolume", iosVolume);
        depth = sp.getBoolean("depth", depth);
        depthStrength = clamp(sp.getInt("depthStrength", depthStrength), 0, 100);
        gear = sp.getBoolean("gear", gear);
        setupDone = sp.getBoolean("setupDone", setupDone);
        autoCopy = sp.getBoolean("autoCopy", autoCopy);
        widgets = sp.getString("widgets", widgets);
        cornerStartDp = clamp(sp.getInt("cornerStartDp", cornerStartDp), 0, 60);
        glassIcons = sp.getBoolean("glassIcons", glassIcons);
        lens = sp.getBoolean("lens", lens);
        instantTap = sp.getBoolean("instantTap", instantTap);
        volSide = clamp(sp.getInt("volSide", volSide), 0, 1);
        volSize = clamp(sp.getInt("volSize", volSize), 60, 200);
        islandOn = sp.getBoolean("islandOn", islandOn);
        islandY = clamp(sp.getInt("islandY", islandY), -20, 80);
        islandW = clamp(sp.getInt("islandW", islandW), 60, 220);
        islandH = clamp(sp.getInt("islandH", islandH), 20, 60);
        islandScale = clamp(sp.getInt("islandScale", islandScale), 70, 150);
        islandAlways = sp.getBoolean("islandAlways", islandAlways);
        islandFeat = sp.getInt("islandFeat", islandFeat);
        ballOn = sp.getBoolean("ballOn", ballOn);
        ballSize = clamp(sp.getInt("ballSize", ballSize), 0, 2);
        ballX = sp.getInt("ballX", ballX);
        ballY = sp.getInt("ballY", ballY);
        home = sp.getString("home", null);
        homeFrom = sp.getString("homeFrom", null);
    }

    void save() {
        sp.edit()
                .putBoolean("enabled", enabled).putInt("style", style)
                .putInt("duration", duration).putInt("response", response)
                .putInt("smoothness", smoothness).putInt("cornerDp", cornerDp)
                .putInt("sizeSmooth", sizeSmooth).putInt("posSmooth", posSmooth)
                .putInt("closeSpeed", closeSpeed).putInt("origin", origin).putInt("level", level)
                .putBoolean("parallel", parallel).putBoolean("smoother", smoother)
                .putBoolean("responsive", responsive).putBoolean("haptics", haptics)
                                .putInt("columns", columns).putInt("iconDp", iconDp).putBoolean("labels", labels)
                .putBoolean("dockBackground", dockBackground).putInt("dockCornerDp", dockCornerDp)
                .putInt("dockOpacity", dockOpacity).putInt("dockTint", dockTint)
                .putInt("rsLaunchAt", rsLaunchAt).putBoolean("autoColor", autoColor)
                .putInt("widgetWidthDp", widgetWidthDp).putInt("widgetHeightDp", widgetHeightDp)
                .putBoolean("gestureNav", gestureNav).putBoolean("swipeUp", swipeUp)
                .putBoolean("useCopy", useCopy)
                .putBoolean("glass", glass).putBoolean("texture", texture)
                .putInt("glassBlur", glassBlur).putBoolean("fps120", fps120)
                .putBoolean("iosVolume", iosVolume).putBoolean("depth", depth)
                .putInt("depthStrength", depthStrength).putBoolean("gear", gear)
                .putBoolean("setupDone", setupDone).putBoolean("autoCopy", autoCopy)
                .putString("widgets", widgets)
                .putInt("cornerStartDp", cornerStartDp).putBoolean("glassIcons", glassIcons)
                .putBoolean("lens", lens).putBoolean("instantTap", instantTap)
                .putInt("volSide", volSide).putInt("volSize", volSize)
                .putBoolean("islandOn", islandOn).putInt("islandY", islandY)
                .putInt("islandW", islandW).putInt("islandH", islandH)
                .putInt("islandScale", islandScale).putBoolean("islandAlways", islandAlways)
                .putInt("islandFeat", islandFeat).putBoolean("ballOn", ballOn)
                .putInt("ballSize", ballSize)
                .putString("home", home).putString("homeFrom", homeFrom)
                .apply();
    }

    /** Resets everything except the copied launcher layout. */
    void reset() {
        enabled = true; glass = true; texture = true; glassBlur = 60; fps120 = true; iosVolume = true;
        depth = true; depthStrength = 50; gear = true; closeSpeed = 100; origin = 0; level = 2;
        parallel = true; smoother = true; responsive = true; haptics = true;
        columns = 4; iconDp = 56; labels = true; gestureNav = true; swipeUp = true;
        dockBackground = true; dockCornerDp = 44; dockOpacity = 55; dockTint = 0;
        rsLaunchAt = 55; autoColor = true; widgetWidthDp = 220; widgetHeightDp = 140;
        cornerStartDp = 15; glassIcons = true; lens = true; instantTap = true;
        applyPreset(0);
    }

    /** "Open like ...": loads a style and its tuned values; every value stays editable. */
    void applyPreset(int i) {
        style = clamp(i, 0, STYLES.length - 1);
        int[] p = PRESETS[style];
        duration = p[0]; response = p[1]; smoothness = p[2];
        cornerDp = p[3]; sizeSmooth = p[4]; posSmooth = p[5];
        save();
    }

    /** Ball position is saved on its own so a stale copy of the settings can never overwrite it. */
    void saveBall() {
        sp.edit().putInt("ballX", ballX).putInt("ballY", ballY).apply();
    }

    java.util.List<Integer> widgetIds() {
        java.util.ArrayList<Integer> l = new java.util.ArrayList<>();
        for (String p : widgets.split(",")) {
            try { if (!p.isEmpty()) l.add(Integer.parseInt(p.trim())); } catch (Exception ignored) { }
        }
        return l;
    }

    void addWidget(int id) {
        widgets = widgets.isEmpty() ? String.valueOf(id) : widgets + "," + id;
        save();
    }

    void removeWidget(int id) {
        StringBuilder sb = new StringBuilder();
        for (int w : widgetIds()) if (w != id) sb.append(sb.length() > 0 ? "," : "").append(w);
        widgets = sb.toString();
        save();
    }

    void moveWidget(int id, int delta) {
        java.util.ArrayList<Integer> ids = new java.util.ArrayList<>(widgetIds());
        int at = ids.indexOf(id);
        int to = at + delta;
        if (at < 0 || to < 0 || to >= ids.size()) return;
        java.util.Collections.swap(ids, at, to);
        StringBuilder sb = new StringBuilder();
        for (int value : ids) sb.append(sb.length() > 0 ? "," : "").append(value);
        widgets = sb.toString();
        save();
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    float endCorner(float density) {
        return cornerDp * density;
    }

    int effectiveDuration(boolean open) {
        float d = duration;
        if (smoother) d *= 1.1f;
        if (responsive) d *= 0.92f;
        if (!open) d *= 0.7f * 100f / closeSpeed;
        return Math.max(80, (int) d);
    }

    /** Blends p toward smootherstep(p). Overshoot past 0..1 passes through untouched. */
    static float ease(float p, float amt) {
        float c = p < 0f ? 0f : (p > 1f ? 1f : p);
        float s = c * c * c * (c * (c * 6f - 15f) + 10f);
        return p + (s - c) * amt;
    }

    private static float spring(float t, double decay, double freq) {
        return (float) (1.0 - Math.exp(-decay * t) * Math.cos(freq * t));
    }

    private float curve(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        if (style == 1) return spring(t, 7.5, 9.4);   // iOS: light overshoot
        if (style == 6) return spring(t, 6.5, 11.0);  // Bounce: playful overshoot
        return curves[style].getInterpolation(t);
    }

    /** Raw time (0..1) -> animated progress (0..1, may overshoot slightly). */
    float interpolate(float t) {
        float k = 0.5f + response / 100f;
        float r = 1f - (float) Math.pow(1f - t, k);
        float ss = r * r * r * (r * (r * 6f - 15f) + 10f);
        float amount = (smoothness / 100f) * (smoother ? 0.9f : 0.55f);
        r = r + (ss - r) * amount;
        return curve(r);
    }
}
