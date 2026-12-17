package app.sphbuttons;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.notification.StatusBarNotification;

/**
 * Next-turn guidance from the navigation app (Google Maps, Waze or the one chosen),
 * read from its ongoing navigation notification, for the car screen.
 */
public final class NavWatcher {
    private NavWatcher() {}

    public static volatile String title = "";   // usually the distance, e.g. "300 m"
    public static volatile String text = "";    // usually the street or instruction
    public static volatile String subText = ""; // e.g. arrival time
    public static volatile Bitmap turnIcon;     // the maneuver arrow, if the app provides one
    public static volatile String app = "";
    private static volatile String key = "";

    public static boolean active() {
        return !title.isEmpty() || !text.isEmpty();
    }

    static boolean isNavigation(Context c, StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        Notification n = sbn.getNotification();
        if (Build.VERSION.SDK_INT >= 30 && Notification.CATEGORY_NAVIGATION.equals(n.category)) return true;
        if (!sbn.isOngoing()) return false;
        return pkg.equals(Actions.prefs(c).getString("nav_package", Actions.MAPS))
                || pkg.equals(Actions.MAPS) || pkg.equals(Actions.WAZE);
    }

    public static void onPosted(Context c, StatusBarNotification sbn) {
        if (!isNavigation(c, sbn)) return;
        Notification n = sbn.getNotification();
        String t = cs(n.extras.getCharSequence(Notification.EXTRA_TITLE));
        String x = cs(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        if (x.isEmpty()) x = cs(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (t.isEmpty() && x.isEmpty()) return;
        title = t;
        text = x;
        subText = cs(n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
        turnIcon = largeIcon(c, n);
        app = sbn.getPackageName();
        key = sbn.getKey();
        AppLog.notifyWatchers();
    }

    public static void onRemoved(StatusBarNotification sbn) {
        if (!sbn.getKey().equals(key)) return;
        clear();
    }

    public static void clear() {
        title = "";
        text = "";
        subText = "";
        turnIcon = null;
        key = "";
        AppLog.notifyWatchers();
    }

    private static Bitmap largeIcon(Context c, Notification n) {
        try {
            Icon icon = n.getLargeIcon();
            if (icon == null) return null;
            android.graphics.drawable.Drawable d = icon.loadDrawable(c);
            if (d == null) return null;
            int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(b);
            d.setBounds(0, 0, w, h);
            d.draw(canvas);
            return b;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String cs(CharSequence s) {
        return s == null ? "" : s.toString().trim();
    }
}
