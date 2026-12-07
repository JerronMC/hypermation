package com.hypermation.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioManager;
import android.view.KeyEvent;
import android.view.View;

/** iOS style volume pill: slim, vertical, glass, fills from the bottom. */
final class VolumeBar extends View {
    private final AudioManager am;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ic = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pill = new RectF();
    private final Path clip = new Path();
    private final float d;
    private float level;

    VolumeBar(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        bg.setColor(0x55303030);
        fg.setColor(0xF2FFFFFF);
        ic.setColor(0xFF666666);
        setAlpha(0f);
        setVisibility(INVISIBLE);
        setClickable(false);
    }

    /** @return true if the key was handled. */
    boolean onKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN && am != null) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    k == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE
                            : AudioManager.ADJUST_LOWER, 0);
            int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            level = am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max;
            show();
        }
        return true;
    }

    private void show() {
        setVisibility(VISIBLE);
        invalidate();
        animate().cancel();
        animate().alpha(1f).setDuration(120).withEndAction(() ->
                animate().alpha(0f).setStartDelay(1500).setDuration(300)
                        .withEndAction(() -> setVisibility(INVISIBLE)).start()).start();
    }

    @Override protected void onDraw(Canvas c) {
        float w = 40f * d, h = 170f * d;
        float l = 18f * d + getPaddingLeft();
        float t = (getHeight() - h) / 2f;
        pill.set(l, t, l + w, t + h);
        c.drawRoundRect(pill, w / 2f, w / 2f, bg);
        clip.reset();
        clip.addRoundRect(pill, w / 2f, w / 2f, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        c.drawRect(pill.left, pill.bottom - h * level, pill.right, pill.bottom, fg);
        c.restore();
        // speaker glyph
        float cx = pill.centerX(), cy = pill.bottom - 18f * d;
        ic.setStyle(Paint.Style.FILL);
        c.drawRect(cx - 7f * d, cy - 3f * d, cx - 3f * d, cy + 3f * d, ic);
        Path p = new Path();
        p.moveTo(cx - 3f * d, cy - 3f * d);
        p.lineTo(cx + 3f * d, cy - 7f * d);
        p.lineTo(cx + 3f * d, cy + 7f * d);
        p.lineTo(cx - 3f * d, cy + 3f * d);
        p.close();
        c.drawPath(p, ic);
    }
}
