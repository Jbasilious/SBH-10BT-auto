package app.sphbuttons;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Looper;
import android.os.Process;
import android.service.notification.StatusBarNotification;

import org.robolectric.shadows.ShadowPackageManager;

/** Sample apps, music, navigation and messages for car-screen tests and screenshots. */
final class TestData {
    private TestData() {}

    static final String MAPS = "com.google.android.apps.maps";
    static final String SPOTIFY = "com.spotify.music";
    static final String YTM = "com.google.android.apps.youtube.music";
    static final String WHATSAPP = "com.whatsapp";
    static final String SMS = "com.samsung.android.messaging";
    static final String REPLY_ACTION = "test.REPLY";

    static void apps(Application app) throws Exception {
        ShadowPackageManager spm = shadowOf(app.getPackageManager());
        app(spm, MAPS, "Maps");
        app(spm, SPOTIFY, "Spotify");
        app(spm, YTM, "YouTube Music");
        app(spm, WHATSAPP, "WhatsApp");
        app(spm, SMS, "Messages");
        for (String p : new String[]{SPOTIFY, YTM}) {
            ComponentName svc = new ComponentName(p, p + ".MediaService");
            spm.addServiceIfNotPresent(svc);
            spm.addIntentFilterForService(svc, new IntentFilter("android.media.browse.MediaBrowserService"));
        }
    }

    private static void app(ShadowPackageManager spm, String pkg, String label) throws Exception {
        PackageInfo pi = new PackageInfo();
        pi.packageName = pkg;
        pi.applicationInfo = new ApplicationInfo();
        pi.applicationInfo.packageName = pkg;
        pi.applicationInfo.nonLocalizedLabel = label;
        pi.applicationInfo.flags = ApplicationInfo.FLAG_INSTALLED;
        spm.installPackage(pi);
        ComponentName cn = new ComponentName(pkg, pkg + ".Main");
        spm.addActivityIfNotPresent(cn);
        IntentFilter f = new IntentFilter(Intent.ACTION_MAIN);
        f.addCategory(Intent.CATEGORY_LAUNCHER);
        spm.addIntentFilterForActivity(cn, f);
    }

    static Bitmap art() {
        Bitmap b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 300, 300, 0xFFFF7A59, 0xFF6A3DE8, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 300, 300, p);
        Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        circle.setColor(0x55FFFFFF);
        c.drawCircle(150, 150, 90, circle);
        return b;
    }

    static MediaController music(Application app, boolean playing) {
        MediaSession ms = new MediaSession(app, "test");
        MediaController mc = new MediaController(app, ms.getSessionToken());
        shadowOf(mc).setPackageName(SPOTIFY);
        shadowOf(mc).setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Midnight Drive")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "The Night Lanes")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Open Road")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 214_000)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art())
                .build());
        shadowOf(mc).setPlaybackState(new PlaybackState.Builder()
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 83_000, 0f).build());
        MediaSessionManager msm = app.getSystemService(MediaSessionManager.class);
        shadowOf(msm).clearControllers();
        shadowOf(msm).addController(mc);
        MediaBridge.attach(app);
        shadowOf(Looper.getMainLooper()).idle();
        return mc;
    }

    static void navigation() {
        NavWatcher.title = "300 m";
        NavWatcher.text = "Turn right onto Harbor Blvd";
        NavWatcher.subText = "12 min · 6.2 km · Arrive 6:42 PM";
        NavWatcher.turnIcon = null;
    }

    /** A message notification with a reply action, as a chat app posts it. */
    static StatusBarNotification message(Application app, String pkg, String from, String text, int id) {
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("c", "c", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent replyPi = PendingIntent.getBroadcast(app, id, new Intent(REPLY_ACTION).putExtra("from", from),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action.Builder rb = new Notification.Action.Builder(
                Icon.createWithResource(app, android.R.drawable.ic_menu_send), "Reply", replyPi)
                .addRemoteInput(new RemoteInput.Builder("reply_text").setLabel("Reply").build());
        if (android.os.Build.VERSION.SDK_INT >= 28) rb.setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY);
        Notification.Action reply = rb.build();
        Notification n = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle(from)
                .setContentText(text)
                .addAction(reply)
                .build();
        return new StatusBarNotification(pkg, pkg, id, null, Process.myUid(), 0, 0, n,
                Process.myUserHandle(), System.currentTimeMillis());
    }

    static void messages(Application app) {
        Conversations.clear();
        Messages.onPosted(app, message(app, SMS, "Dana", "Running 10 min late, save me a seat", 3));
        Messages.onPosted(app, message(app, WHATSAPP, "Sam", "Did you grab the tickets?", 2));
        Messages.onPosted(app, message(app, WHATSAPP, "Alex", "On my way, see you at 7", 1));
    }
}
