package com.hypermation.launcher;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.List;

/** Real Android widgets, shown in a swipeable shelf above the home icons. Long press a widget to remove. */
final class WidgetShelf extends HorizontalScrollView {
    static final int REQ_BIND = 7101, REQ_CONFIG = 7102;
    private final Activity act;
    private final AnimConfig cfg;
    private final AppWidgetManager mgr;
    private final AppWidgetHost host;
    private final LinearLayout row;
    private final float d;
    private int pendingId = -1;
    private final Runnable changed;

    WidgetShelf(Activity a, AnimConfig cfg, Runnable changed) {
        super(a);
        this.act = a;
        this.cfg = cfg;
        this.changed = changed;
        d = a.getResources().getDisplayMetrics().density;
        mgr = AppWidgetManager.getInstance(a);
        host = new AppWidgetHost(a, 4242);
        setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(a);
        addView(row, new LayoutParams(-2, -1));
        setVisibility(GONE);
        reload();
    }

    int heightPx() { return cfg.widgetIds().isEmpty() ? 0 : (int) (150 * d); }

    void start() { try { host.startListening(); } catch (Throwable ignored) { } }
    void stop() { try { host.stopListening(); } catch (Throwable ignored) { } }

    void reload() {
        row.removeAllViews();
        for (final int id : cfg.widgetIds()) {
            AppWidgetProviderInfo info = mgr.getAppWidgetInfo(id);
            if (info == null) continue;
            AppWidgetHostView v = host.createView(act, id, info);
            v.setAppWidget(id, info);
            v.setOnLongClickListener(x -> { remove(id); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    Math.max((int) (160 * d), info.minWidth), (int) (140 * d));
            lp.setMargins((int) (6 * d), (int) (4 * d), (int) (6 * d), (int) (4 * d));
            row.addView(v, lp);
        }
        setVisibility(row.getChildCount() > 0 ? VISIBLE : GONE);
    }

    void remove(int id) {
        try { host.deleteAppWidgetId(id); } catch (Throwable ignored) { }
        cfg.removeWidget(id);
        reload();
        changed.run();
    }

    List<AppWidgetProviderInfo> providers() { return mgr.getInstalledProviders(); }

    void add(AppWidgetProviderInfo info) {
        int id = host.allocateAppWidgetId();
        pendingId = id;
        ComponentName cn = info.provider;
        if (mgr.bindAppWidgetIdIfAllowed(id, cn)) {
            configureOrFinish(id, info);
        } else {
            Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, cn);
            act.startActivityForResult(i, REQ_BIND);
        }
    }

    private void configureOrFinish(int id, AppWidgetProviderInfo info) {
        if (info != null && info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(act, id, 0, REQ_CONFIG, null);
                return;
            } catch (Throwable ignored) { }
        }
        finish(id);
    }

    private void finish(int id) {
        cfg.addWidget(id);
        pendingId = -1;
        reload();
        changed.run();
    }

    void onResult(int req, int res) {
        if (pendingId < 0) return;
        if (res != Activity.RESULT_OK) {
            try { host.deleteAppWidgetId(pendingId); } catch (Throwable ignored) { }
            pendingId = -1;
            return;
        }
        if (req == REQ_BIND) configureOrFinish(pendingId, mgr.getAppWidgetInfo(pendingId));
        else if (req == REQ_CONFIG) finish(pendingId);
    }
}
