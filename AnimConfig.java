package com.hypermation.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/** Zoom Animation settings + the math that turns them into motion. */
final class AnimConfig {
    static final String[] STYLES = {"HyperOS", "iOS", "OneUI", "Pixel", "Classic"};
    static final String[] LEVELS = {"Low", "Mid", "High", "Ultra"};
    private static final float[] END_CORNER_DP = {30f, 40f, 26f, 28f, 0f};

    boolean enabled = true;
    int duration = 420;      // ms, 150..900
    int response = 50;       // 0..100
    boolean parallel = true; // launch app together with the animation
    int smoothness = 40;     // 0..100
    int style = 0;
    boolean smoother = true;
    boolean responsive = true;
    int level = 2;           // 0 Low, 1 Mid, 2 High, 3 Ultra

    private final SharedPreferences sp;
    private final Interpolator[] curves = {
            new PathInterpolator(0.22f, 1f, 0.36f, 1f),     // HyperOS
            null,                                            // iOS (spring, see curve())
            new PathInterpolator(0.25f, 0.46f, 0.45f, 0.94f),// OneUI
            new PathInterpolator(0.05f, 0.7f, 0.1f, 1f),     // Pixel
            new DecelerateInterpolator(1.6f)                 // Classic
    };

    AnimConfig(Context c) {
        sp = c.getSharedPreferences("hyper_anim", Context.MODE_PRIVATE);
        enabled = sp.getBoolean("enabled", enabled);
        duration = sp.getInt("duration", duration);
        response = sp.getInt("response", response);
        parallel = sp.getBoolean("parallel", parallel);
        smoothness = sp.getInt("smoothness", smoothness);
        style = Math.max(0, Math.min(STYLES.length - 1, sp.getInt("style", style)));
        smoother = sp.getBoolean("smoother", smoother);
        responsive = sp.getBoolean("responsive", responsive);
        level = Math.max(0, Math.min(3, sp.getInt("level", level)));
    }

    void save() {
        sp.edit()
                .putBoolean("enabled", enabled)
                .putInt("duration", duration)
                .putInt("response", response)
                .putBoolean("parallel", parallel)
                .putInt("smoothness", smoothness)
                .putInt("style", style)
                .putBoolean("smoother", smoother)
                .putBoolean("responsive", responsive)
                .putInt("level", level)
                .apply();
    }

    void reset() {
        enabled = true; duration = 420; response = 50; parallel = true;
        smoothness = 40; style = 0; smoother = true; responsive = true; level = 2;
        save();
    }

    float endCorner(float density) {
        return END_CORNER_DP[style] * density;
    }

    int effectiveDuration(boolean open) {
        float d = duration;
        if (smoother) d *= 1.1f;
        if (responsive) d *= 0.92f;
        if (!open) d *= 0.85f;
        return Math.max(80, (int) d);
    }

    private float curve(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        if (style == 1) { // iOS-like spring with a light overshoot
            return (float) (1.0 - Math.exp(-7.5 * t) * Math.cos(9.4 * t));
        }
        return curves[style].getInterpolation(t);
    }

    /** Raw time (0..1) -> animated progress (0..1, may overshoot slightly). */
    float interpolate(float t) {
        float k = 0.5f + response / 100f;                    // Response: higher = faster start
        float r = 1f - (float) Math.pow(1f - t, k);
        float ss = r * r * r * (r * (r * 6f - 15f) + 10f);   // smootherstep
        float amount = (smoothness / 100f) * (smoother ? 0.9f : 0.55f); // Smoothness / Smoother
        r = r + (ss - r) * amount;
        return curve(r);
    }
}
