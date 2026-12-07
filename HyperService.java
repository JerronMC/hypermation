package com.hypermation.launcher;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ImageView;
import android.widget.Toast;

import java.util.List;

/** Hosts the Dynamic Island and the floating orb over every app, and performs the orb's system actions. */
public class HyperService extends AccessibilityService {
    static HyperService inst;

    IslandView island;
    private FloatBall ball;
    private WindowManager wm;
    private AnimConfig cfg;
    private WindowManager.LayoutParams ilp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private long timerEnd;
    boolean torchOn;
    private String torchId;
    private CameraManager cam;
    private MediaSessionManager msm;
    private MediaController mc;
    private int batt = 100;
    private boolean charging;
    private boolean registered;

    AnimConfig cfg() { return cfg; }

    // ----------------------------------------------------------------- statics

    static void refresh() {
        final HyperService s = inst;
        if (s != null) s.h.post(s::build);
    }

    /** minutes = 0 cancels. */
    static boolean startTimer(int minutes) {
        HyperService s = inst;
        if (s == null) return false;
        s.timerEnd = minutes > 0 ? System.currentTimeMillis() + minutes * 60000L : 0L;
        if (s.island != null) {
            s.island.flashPage(IslandView.P_TIMER, 1800);
            s.island.tick();
        }
        return true;
    }

    long timerLeft() {
        return timerEnd > 0 ? Math.max(0L, timerEnd - System.currentTimeMillis()) : 0L;
    }

    boolean locked() {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        return km != null && km.isKeyguardLocked();
    }

    int battery() { return batt; }
    boolean charging() { return charging; }

    // --------------------------------------------------------------- lifecycle

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        inst = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        initTorch();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        Intent sticky = registerReceiver(rx, f);
        registered = true;
        readBattery(sticky);
        build();
        h.postDelayed(tick, 1000);
    }

    @Override public boolean onUnbind(Intent i) {
        teardown();
        h.removeCallbacksAndMessages(null);
        if (registered) { try { unregisterReceiver(rx); } catch (Throwable ignored) { } registered = false; }
        if (inst == this) inst = null;
        return super.onUnbind(i);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (timerEnd > 0 && System.currentTimeMillis() >= timerEnd) {
                timerEnd = 0;
                try {
                    Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                    if (v != null) v.vibrate(600);
                } catch (Throwable ignored) { }
                if (island != null) island.notif("Timer", "Time's up");
            }
            if (island != null) island.tick();
            h.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) { readBattery(i); return; }
            if (island == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_ON:
                    if (locked()) island.flashPage(IslandView.P_LOCK, 1800);
                    break;
                case Intent.ACTION_USER_PRESENT:
                    island.flashPage(IslandView.P_LOCK, 1500);
                    break;
                case Intent.ACTION_POWER_CONNECTED:
                case Intent.ACTION_POWER_DISCONNECTED:
                    charging = Intent.ACTION_POWER_CONNECTED.equals(a);
                    island.flashPage(IslandView.P_BATT, 2200);
                    break;
                default:
                    break;
            }
        }
    };

    private void readBattery(Intent i) {
        if (i == null) return;
        int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (lv >= 0) batt = Math.round(lv * 100f / Math.max(1, sc));
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
    }

    // ------------------------------------------------------------ build / teardown

    private void teardown() {
        if (island != null) { try { wm.removeView(island); } catch (Throwable ignored) { } island = null; }
        if (ball != null) { ball.detach(); ball = null; }
        if (mc != null) { try { mc.unregisterCallback(mcb); } catch (Throwable ignored) { } mc = null; }
    }

    private void build() {
        teardown();
        cfg = new AnimConfig(this);
        float d = getResources().getDisplayMetrics().density;
        if (cfg.islandOn) {
            island = new IslandView(this, cfg);
            ilp = new WindowManager.LayoutParams(island.windowW(), island.windowH(),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            ilp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            ilp.y = (int) (cfg.islandY * d);
            if (Build.VERSION.SDK_INT >= 28) {
                ilp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            try { wm.addView(island, ilp); } catch (Throwable t) { island = null; }
        }
        if (cfg.ballOn) {
            ball = new FloatBall(this, cfg);
            ball.attach();
        }
        hookMedia();
    }

    void setIslandWindow(int w, int hh) {
        if (island == null || ilp == null) return;
        ilp.width = w;
        ilp.height = hh;
        try { wm.updateViewLayout(island, ilp); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------- media

    private final MediaController.Callback mcb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { pushMusic(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { pushMusic(); }
    };

    private void hookMedia() {
        try {
            msm = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(this, HyperNotif.class);
            msm.removeOnActiveSessionsChangedListener(sessions);
            msm.addOnActiveSessionsChangedListener(sessions, cn);
            pick(msm.getActiveSessions(cn));
        } catch (Throwable ignored) { } // no Notification access yet
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::pick;

    private void pick(List<MediaController> l) {
        if (mc != null) { try { mc.unregisterCallback(mcb); } catch (Throwable ignored) { } }
        mc = null;
        if (l != null) {
            for (MediaController c : l) {
                mc = c;
                PlaybackState s = c.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) break;
            }
        }
        if (mc != null) mc.registerCallback(mcb);
        pushMusic();
    }

    private void pushMusic() {
        if (island == null) return;
        if (mc == null) { island.setMusic("", "", false); return; }
        MediaMetadata m = mc.getMetadata();
        PlaybackState s = mc.getPlaybackState();
        String ti = m != null ? m.getString(MediaMetadata.METADATA_KEY_TITLE) : "";
        String ar = m != null ? m.getString(MediaMetadata.METADATA_KEY_ARTIST) : "";
        island.setMusic(ti, ar, s != null && s.getState() == PlaybackState.STATE_PLAYING);
    }

    void music(int what) {
        if (mc == null) {
            Toast.makeText(this, "Turn on Notification access to control music", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            if (what < 0) mc.getTransportControls().skipToPrevious();
            else if (what > 0) mc.getTransportControls().skipToNext();
            else {
                PlaybackState s = mc.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) mc.getTransportControls().pause();
                else mc.getTransportControls().play();
            }
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------- torch

    private final CameraManager.TorchCallback tc = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (id.equals(torchId)) { torchOn = on; if (island != null) island.tick(); }
        }
    };

    private void initTorch() {
        try {
            cam = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            for (String id : cam.getCameraIdList()) {
                CameraCharacteristics ch = cam.getCameraCharacteristics(id);
                Boolean fl = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer lens = ch.get(CameraCharacteristics.LENS_FACING);
                if (fl != null && fl && lens != null && lens == CameraCharacteristics.LENS_FACING_BACK) {
                    torchId = id;
                    break;
                }
            }
            cam.registerTorchCallback(tc, h);
        } catch (Throwable ignored) { }
    }

    void toggleTorch() {
        if (cam == null || torchId == null) return;
        try { cam.setTorchMode(torchId, !torchOn); } catch (Throwable ignored) { }
    }

    // ----------------------------------------------------------- orb actions

    void act(int id) {
        switch (id) {
            case 0: performGlobalAction(GLOBAL_ACTION_HOME); break;
            case 1: performGlobalAction(GLOBAL_ACTION_BACK); break;
            case 2: performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case 3: performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); break;      // control center
            case 4: performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case 5:
                if (Build.VERSION.SDK_INT >= 28) h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), 350);
                break;
            case 6: h.postDelayed(this::freeze, 250); break;
            case 7: record(); break;
            case 8:
                if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                break;
            default:
                startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME).putExtra("drawer", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    /** Freezes the screen for 0.2 s: shows a still of it (Android 11+) and blocks touches. */
    private void freeze() {
        final ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_XY);
        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        final Runnable show = () -> {
            try { wm.addView(v, lp); } catch (Throwable t) { return; }
            h.postDelayed(() -> { try { wm.removeView(v); } catch (Throwable ignored) { } }, 200);
        };
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                    @Override public void onSuccess(ScreenshotResult r) {
                        try {
                            Bitmap b = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                            if (b != null) v.setImageBitmap(b);
                        } catch (Throwable ignored) { }
                        show.run();
                    }
                    @Override public void onFailure(int code) { show.run(); }
                });
                return;
            } catch (Throwable ignored) { }
        }
        show.run();
    }

    private void record() {
        String[] pk = {"com.miui.screenrecorder", "com.samsung.android.app.smartcapture",
                "com.google.android.apps.screenrecorder"};
        for (String p : pk) {
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
        }
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        Toast.makeText(this, "Tap Screen record in the control center", Toast.LENGTH_LONG).show();
    }
}
