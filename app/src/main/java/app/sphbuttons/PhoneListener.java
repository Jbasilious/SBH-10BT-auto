package app.sphbuttons;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * With notification access, Android lets this app see which music app is playing
 * and read new message notifications. Nothing leaves the phone except what is sent to the stereo.
 */
public class PhoneListener extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        AppLog.init(this);
        MediaBridge.attach(this);
    }

    @Override
    public void onListenerDisconnected() {
        MediaBridge.detach();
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
