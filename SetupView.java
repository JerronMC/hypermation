package com.hypermation.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** First-run introduction + setup, shown before the launcher opens. */
final class SetupView extends FrameLayout {
    interface Host {
        void onChooseHome();
        void onAutoCopy();
        void onDone();
    }

    private static final int ACCENT = 0xFF2F7BFF;
    private final AnimConfig cfg;
    private final Host host;
    private final float d;
    private final LinearLayout body;
    private final TextView next;
    private final TextView dots;
    private int page;
    private static final int PAGES = 4;

    SetupView(Context c, AnimConfig cfg, Host host) {
        super(c);
        this.cfg = cfg;
        this.host = host;
        d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xFF070B14);
        setClickable(true);

        body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(28), dp(40), dp(28), dp(160));
        addView(body, new LayoutParams(-1, -1));

        dots = tv("", 14, 0xFF8A94A8, false);
        dots.setGravity(Gravity.CENTER);
        LayoutParams dl = new LayoutParams(-1, -2, Gravity.BOTTOM);
        dl.bottomMargin = dp(110);
        addView(dots, dl);

        next = tv("Next", 17, Color.WHITE, true);
        next.setGravity(Gravity.CENTER);
        next.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(ACCENT);
        g.setCornerRadius(dp(40));
        next.setBackground(g);
        next.setOnClickListener(v -> advance());
        LayoutParams nl = new LayoutParams(-1, -2, Gravity.BOTTOM);
        nl.setMargins(dp(28), 0, dp(28), dp(36));
        addView(next, nl);
        show();
    }

    private int dp(float v) { return (int) (v * d + 0.5f); }

    private TextView tv(String s, float sp, int col, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(col);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView action(String s, final Runnable r) {
        TextView t = tv(s, 16, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(14), dp(20), dp(14));
        t.setBackground(new GlassDrawable(dp(30), 0x33FFFFFF, true, dp(1.2f)));
        t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(18);
        body.addView(t, lp);
        return t;
    }

    private void advance() {
        if (page < PAGES - 1) { page++; show(); }
        else { cfg.setupDone = true; cfg.save(); host.onDone(); }
    }

    private void show() {
        body.removeAllViews();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < PAGES; i++) sb.append(i == page ? "\u25CF  " : "\u25CB  ");
        dots.setText(sb.toString().trim());
        next.setText(page == PAGES - 1 ? "Start Hypermation" : "Next");
        switch (page) {
            case 0:
                head("Hypermation V5", "A redesigned home experience with RS motion, Liquid Glass and fast app search.");
                para("RS animation  •  Liquid Glass  •  Home Edit Mode  •  App search  •  Widgets  •  3D depth");
                break;
            case 1:
                head("Make it your home", "Choose Hypermation as your Home app to use the new pages, dock, drawer and gestures.");
                action("Choose Home app", host::onChooseHome);
                break;
            case 2:
                head("Bring your layout", "Copy supported dock and app positions, then customize them in Home Edit Mode.");
                final TextView[] ref = new TextView[1];
                ref[0] = action(cfg.autoCopy ? "Copy automatically  \u2713" : "Copy automatically", () -> {
                    cfg.autoCopy = true;
                    cfg.save();
                    host.onAutoCopy();
                    ref[0].setText("Copying...  \u2713");
                });
                break;
            default:
                head("Pick your motion", "Choose a starting animation style. Every RS timing and corner setting can be customized later.");
                for (int i = 0; i < 4; i++) {
                    final int idx = i == 0 ? 0 : i == 1 ? 1 : i == 2 ? 5 : 9;
                    action(AnimConfig.STYLES[idx] + (cfg.style == idx ? "  \u2713" : ""), () -> {
                        cfg.applyPreset(idx);
                        show();
                    });
                }
        }
    }

    private void head(String title, String sub) {
        TextView t = tv(title, 34, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        body.addView(t);
        TextView s = tv(sub, 16, 0xFFA9B3C7, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, dp(12), 0, 0);
        body.addView(s);
    }

    private void para(String s) {
        TextView t = tv(s, 14, ACCENT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(28), 0, 0);
        body.addView(t);
    }
}
