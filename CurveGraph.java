package com.hypermation.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Live graph of the animation: motion curve (blue) and corner growth (green). */
final class CurveGraph extends View {
    private final AnimConfig cfg;
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint motion = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final float d;

    CurveGraph(Context c, AnimConfig cfg) {
        super(c);
        this.cfg = cfg;
        d = c.getResources().getDisplayMetrics().density;
        grid.setColor(0x33FFFFFF);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(1f * d);
        motion.setColor(0xFF4C8DFF);
        motion.setStyle(Paint.Style.STROKE);
        motion.setStrokeWidth(2.6f * d);
        corner.setColor(0xFF34D399);
        corner.setStyle(Paint.Style.STROKE);
        corner.setStrokeWidth(2.2f * d);
        txt.setColor(0xFFAAB4C8);
        txt.setTextSize(11f * d);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (170 * d));
    }

    private float y(float v) {
        // range -0.15 .. 1.25
        return box.bottom - (v + 0.15f) / 1.4f * box.height();
    }

    @Override protected void onDraw(Canvas c) {
        box.set(10 * d, 12 * d, getWidth() - 10 * d, getHeight() - 26 * d);
        for (int i = 0; i <= 4; i++) {
            float gx = box.left + box.width() * i / 4f;
            c.drawLine(gx, box.top, gx, box.bottom, grid);
        }
        c.drawLine(box.left, y(0f), box.right, y(0f), grid);
        c.drawLine(box.left, y(1f), box.right, y(1f), grid);

        path.reset();
        for (int i = 0; i <= 80; i++) {
            float t = i / 80f;
            float px = box.left + box.width() * t;
            float py = y(cfg.interpolate(t));
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        c.drawPath(path, motion);

        path.reset();
        for (int i = 0; i <= 80; i++) {
            float t = i / 80f;
            float sp = AnimConfig.ease(cfg.interpolate(t), cfg.sizeSmooth / 100f);
            sp = Math.max(0f, Math.min(1f, sp));
            float px = box.left + box.width() * t;
            float py = y(sp);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        c.drawPath(path, corner);

        float base = getHeight() - 8 * d;
        txt.setColor(0xFF4C8DFF);
        c.drawText("Motion", box.left, base, txt);
        txt.setColor(0xFF34D399);
        c.drawText("Corner " + cfg.cornerStartDp + " \u2192 " + cfg.cornerDp + " dp",
                box.left + 70 * d, base, txt);
        txt.setColor(0xFFAAB4C8);
        String ms = cfg.effectiveDuration(true) + " ms";
        c.drawText(ms, box.right - txt.measureText(ms), base, txt);
    }
}
