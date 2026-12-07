package com.hypermation.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

/** Liquid Glass: frosted fill, bright top highlight, light-catching edge, fine grain texture. */
final class GlassDrawable extends Drawable {
    private static Bitmap noise;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tex = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rf = new RectF();
    private final float radius, stroke;
    private final int tint;
    private final boolean texture;

    GlassDrawable(float radiusPx, int tintArgb, boolean texture, float strokePx) {
        this.radius = radiusPx;
        this.tint = tintArgb;
        this.texture = texture;
        this.stroke = strokePx;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(strokePx);
        if (texture) {
            if (noise == null) {
                noise = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
                Random r = new Random(7);
                for (int y = 0; y < 64; y++) {
                    for (int x = 0; x < 64; x++) {
                        int v = 120 + r.nextInt(136);
                        noise.setPixel(x, y, (v << 24) | 0xFFFFFF);
                    }
                }
            }
            tex.setShader(new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            tex.setAlpha(22);
        }
    }

    @Override protected void onBoundsChange(Rect b) {
        rf.set(b.left + stroke, b.top + stroke, b.right - stroke, b.bottom - stroke);
        float h = Math.max(1f, b.height());
        fill.setColor(tint);
        hi.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.55f,
                0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0xCCFFFFFF, 0x22FFFFFF, 0x11FFFFFF, 0x88FFFFFF}, null,
                Shader.TileMode.CLAMP));
        clip.reset();
        float r = Math.min(radius, Math.min(rf.width(), rf.height()) / 2f);
        clip.addRoundRect(rf, r, r, Path.Direction.CW);
    }

    @Override public void draw(Canvas c) {
        if (rf.isEmpty()) return;
        float r = Math.min(radius, Math.min(rf.width(), rf.height()) / 2f);
        c.drawRoundRect(rf, r, r, fill);
        c.save();
        c.clipPath(clip);
        c.drawRect(rf, hi);
        if (texture) c.drawRect(rf, tex);
        c.restore();
        c.drawRoundRect(rf, r, r, edge);
    }

    @Override public void setAlpha(int a) { fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
