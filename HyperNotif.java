package com.hypermation.launcher;

import android.app.Notification;
import android.content.pm.PackageManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Lets the Dynamic Island see music sessions and pop notifications. Needs Notification access. */
public class HyperNotif extends NotificationListenerService {
    @Override public void onListenerConnected() {
        super.onListenerConnected();
        HyperService.refresh();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        HyperService s = HyperService.inst;
        if (s == null || s.island == null || sbn == null) return;
        if ((s.cfg().islandFeat & AnimConfig.F_NOTIF) == 0) return;
        if (getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_GROUP_SUMMARY)) != 0) return;
        if (n.extras == null) return;
        CharSequence ti = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence tx = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (ti == null && tx == null) return;
        String app = sbn.getPackageName();
        try {
            PackageManager pm = getPackageManager();
            app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(sbn.getPackageName(), 0)));
        } catch (Exception ignored) { }
        s.island.notif(app + (ti != null ? "  \u2022  " + ti : ""), tx != null ? tx.toString() : "");
    }
}
