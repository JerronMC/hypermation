package com.hypermation.launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Zoom Animation settings screen (built in code: no XML, no extra resources). */
final class SettingsPanel extends FrameLayout {
    interface Host {
        void onBack();
        void onPreview(View anchor);
        void onSwitchLauncher();
    }

    private static final int ACCENT = 0xFF2F7BFF;
    private static final int CARD = 0xFF151C2B;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int SUB = 0xFF8A94A8;

    private final AnimConfig cfg;
    private final Host host;
    private final float d;
    private LinearLayout list;

    SettingsPanel(Context c, AnimConfig cfg, Host host) {
        super(c);
        this.cfg = cfg;
        this.host = host;
        this.d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xFA070B14);
        setClickable(true);
        build();
    }

    private int dp(float v) {
        return (int) (v * d + 0.5f);
    }

    private void build() {
        removeAllViews();
        ScrollView sv = new ScrollView(getContext());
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
        TextView title = text("Zoom Animation", 24, TEXT, true);
        head.addView(back);
        head.addView(title);
        list.addView(head);
        TextView sub = text("App open / close animation", 13, SUB, false);
        sub.setPadding(dp(8), 0, 0, dp(14));
        list.addView(sub);

        LinearLayout main = card();
        switchRow(main, "App Animation Open/Close", "Icon grows to the center, then shrinks back",
                cfg.enabled, v -> { cfg.enabled = v; cfg.save(); });
        list.addView(main);

        LinearLayout timing = card();
        seekRow(timing, "Duration", 150, 900, cfg.duration, " ms", v -> cfg.duration = v);
        seekRow(timing, "Response", 0, 100, cfg.response, "%", v -> cfg.response = v);
        seekRow(timing, "Smoothness", 0, 100, cfg.smoothness, "%", v -> cfg.smoothness = v);
        list.addView(timing);

        LinearLayout toggles = card();
        switchRow(toggles, "Parallel Animation", "Open the app while the animation plays",
                cfg.parallel, v -> { cfg.parallel = v; cfg.save(); });
        switchRow(toggles, "Smoother", "Softer motion and higher refresh rate",
                cfg.smoother, v -> { cfg.smoother = v; cfg.save(); });
        switchRow(toggles, "Responsive", "Touch feedback and quicker launch",
                cfg.responsive, v -> { cfg.responsive = v; cfg.save(); });
        list.addView(toggles);

        LinearLayout styles = card();
        chipRow(styles, "Style", AnimConfig.STYLES, cfg.style, i -> { cfg.style = i; cfg.save(); });
        list.addView(styles);

        LinearLayout perf = card();
        chipRow(perf, "Performance", AnimConfig.LEVELS, cfg.level, i -> { cfg.level = i; cfg.save(); });
        TextView hint = text("Low = lightest on battery \u2022 Ultra = most effects", 12, SUB, false);
        hint.setPadding(0, dp(8), 0, 0);
        perf.addView(hint);
        list.addView(perf);

        TextView test = button("Test Zoom Animation", ACCENT);
        test.setOnClickListener(v -> host.onPreview(v));
        list.addView(test, rowParams(4));

        TextView sw = button("Switch back to normal launcher", 0xFF232C3F);
        sw.setOnClickListener(v -> host.onSwitchLauncher());
        list.addView(sw, rowParams(10));

        TextView reset = button("Reset to default", 0xFF232C3F);
        reset.setOnClickListener(v -> { cfg.reset(); build(); });
        list.addView(reset, rowParams(10));
    }

    private LinearLayout.LayoutParams rowParams(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        return lp;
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
        l.setBackground(round(CARD, 18));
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
        col.addView(text(title, 16, TEXT, false));
        col.addView(text(sub, 12, SUB, false));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(getContext());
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
                         final String unit, final IntConsumer set) {
        LinearLayout head = new LinearLayout(getContext());
        head.setPadding(0, dp(8), 0, 0);
        TextView name = text(title, 16, TEXT, false);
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
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { cfg.save(); }
        });
        parent.addView(sb);
    }

    private void chipRow(LinearLayout parent, String title, String[] names, int sel, final IntConsumer set) {
        TextView t = text(title, 16, TEXT, false);
        t.setPadding(0, dp(6), 0, dp(10));
        parent.addView(t);
        final LinearLayout row = new LinearLayout(getContext());
        final TextView[] chips = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = text(names[i], 12, TEXT, true);
            c.setGravity(Gravity.CENTER);
            c.setSingleLine(true);
            c.setPadding(dp(2), dp(10), dp(2), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.rightMargin = i == names.length - 1 ? 0 : dp(6);
            c.setOnClickListener(v -> {
                for (int j = 0; j < chips.length; j++) paintChip(chips[j], j == idx);
                set.accept(idx);
            });
            chips[i] = c;
            paintChip(c, i == sel);
            row.addView(c, lp);
        }
        parent.addView(row);
    }

    private void paintChip(TextView c, boolean on) {
        c.setBackground(round(on ? ACCENT : 0xFF232C3F, 12));
        c.setTextColor(on ? Color.WHITE : 0xFFB0B8C8);
    }
}
