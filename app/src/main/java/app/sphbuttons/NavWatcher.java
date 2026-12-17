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
        // Android 16 "live updates" carry a short status chip text, e.g. "300 m".
        String chip = cs(n.extras.getCharSequence("android.shortCriticalText"));
        if (t.isEmpty() && !chip.isEmpty()) t = chip;
        Bitmap icon = largeIcon(c, n);
        if (t.isEmpty() && x.isEmpty()) {
            // Some navigation apps draw their notification with a custom layout and leave the
            // standard fields empty: read the texts (and the arrow) out of that layout instead.
            java.util.List<String> texts = new java.util.ArrayList<>();
            Bitmap[] arrow = {null};
            readLayout(c, n, texts, arrow);
            if (texts.isEmpty()) {
                logOnce(sbn.getPackageName(), "Navigation notification from " + sbn.getPackageName() + " has no readable text");
                return;
            }
            t = texts.get(0);
            x = texts.size() > 1 ? texts.get(1) : "";
            if (icon == null) icon = arrow[0];
        }
        boolean newStreet = !x.equals(text) || !sbn.getPackageName().equals(app) || title.isEmpty() && text.isEmpty();
        title = t;
        text = x;
        subText = cs(n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
        turnIcon = icon;
        app = sbn.getPackageName();
        key = sbn.getKey();
        if (newStreet) AppLog.add("Navigation (" + app + "): " + t + (x.isEmpty() ? "" : " | " + x));
        AppLog.notifyWatchers();
    }

    private static String lastLogged = "";

    private static void logOnce(String what, String line) {
        if (what.equals(lastLogged)) return;
        lastLogged = what;
        AppLog.add(line);
    }

    /** Collects the texts and the first picture of a notification's custom layout. */
    static void readLayout(Context c, Notification n, java.util.List<String> texts, Bitmap[] picture) {
        @SuppressWarnings("deprecation")
        android.widget.RemoteViews rv = n.bigContentView != null ? n.bigContentView : n.contentView;
        if (rv == null) return;
        try {
            android.widget.FrameLayout parent = new android.widget.FrameLayout(c);
            android.view.View v = rv.apply(c, parent);
            collect(v, texts, picture);
        } catch (RuntimeException e) {
            logOnce("layout-error", "Couldn't read the navigation notification's layout: " + e.getMessage());
        }
    }

    private static void collect(android.view.View v, java.util.List<String> texts, Bitmap[] picture) {
        if (v.getVisibility() != android.view.View.VISIBLE) return;
        if (v instanceof android.widget.TextView) {
            String t = cs(((android.widget.TextView) v).getText());
            if (!t.isEmpty() && !texts.contains(t)) texts.add(t);
        } else if (v instanceof android.widget.ImageView && picture[0] == null) {
            android.graphics.drawable.Drawable d = ((android.widget.ImageView) v).getDrawable();
            if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                Bitmap b = Bitmap.createBitmap(d.getIntrinsicWidth(), d.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(b);
                d.setBounds(0, 0, b.getWidth(), b.getHeight());
                d.draw(canvas);
                picture[0] = b;
            }
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), texts, picture);
        }
    }

    public static void onRemoved(StatusBarNotification sbn) {
        if (!sbn.getKey().equals(key)) return;
        clear();
    }

    public static void clear() {
        if (!title.isEmpty() || !text.isEmpty()) AppLog.add("Navigation ended");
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
