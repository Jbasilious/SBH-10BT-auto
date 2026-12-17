package app.sphbuttons;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * With notification access, Android lets this app see which music app is playing
 * and read new message notifications. Nothing leaves the phone except what is sent to the stereo.
 */
public class PhoneListener extends NotificationListenerService {
    private static volatile PhoneListener instance;

    @Override
    public void onListenerConnected() {
        AppLog.init(this);
        instance = this;
        MediaBridge.attach(this);
        rescan();
    }

    @Override
    public void onListenerDisconnected() {
        instance = null;
        MediaBridge.detach();
    }

    /**
     * Looks at the notifications already showing, so navigation that started before this app was
     * listening (or before the car screen opened) shows up straight away, not at its next update.
     */
    public static void rescan() {
        PhoneListener l = instance;
        if (l == null) return;
        try {
            StatusBarNotification[] all = l.getActiveNotifications();
            if (all == null) return;
            boolean found = false;
            for (StatusBarNotification sbn : all) found |= NavWatcher.onPosted(l, sbn);
            if (!found) NavWatcher.clearIfGone(all);
        } catch (RuntimeException e) {
            AppLog.add("Couldn't read current notifications: " + e.getMessage());
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        NavWatcher.onPosted(this, sbn);
        Messages.onPosted(this, sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        NavWatcher.onRemoved(sbn);
    }
}
