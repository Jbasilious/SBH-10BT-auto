package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import android.speech.RecognizerIntent;
import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)

public class CarFlowTest {
    private Application app;

    @Before
    public void setUp() throws Exception {
        TestReset.all();
        app = RuntimeEnvironment.getApplication();
        AppLog.init(app);
        MediaBridge.reset();
        CarBar.reset();
        CarMode.active = false;
        CarActivity.visible = false;
        Conversations.clear();
        NavWatcher.clear();
        TestData.apps(app);
    }

    @After
    public void tearDown() {
        CarBar.reset();
        CarMode.active = false;
        CarActivity.visible = false;
    }

    private static View byDescription(Activity a, String desc) {
        ArrayList<View> out = new ArrayList<>();
        a.getWindow().getDecorView().findViewsWithText(out, desc, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View v : out) if (v.isShown()) return v;
        return out.isEmpty() ? null : out.get(0);
    }

    @Test
    public void whatsappStyleWatchReplyIsFound() {
        PendingIntent pi = PendingIntent.getBroadcast(app, 9, new Intent("x"), PendingIntent.FLAG_MUTABLE);
        Notification.Action watchReply = new Notification.Action.Builder(
                Icon.createWithResource(app, android.R.drawable.ic_menu_send), "Reply", pi)
                .addRemoteInput(new RemoteInput.Builder("k").build()).build();
        Notification n = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle("Pat").setContentText("Hi")
                .extend(new Notification.WearableExtender().addAction(watchReply))
                .build();
        assertNotNull(Conversations.findReply(n));
    }

    @Test
    public void navigationNotificationShowsOnCarScreen() {
        Bitmap arrow = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        Notification n = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setOngoing(true)
                .setContentTitle("200 m")
                .setContentText("Turn left onto Pine St")
                .setLargeIcon(arrow)
                .build();
        StatusBarNotification sbn = new StatusBarNotification(TestData.MAPS, TestData.MAPS, 5, null,
                Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis());
        NavWatcher.onPosted(app, sbn);
        assertTrue(NavWatcher.active());
        assertEquals("200 m", NavWatcher.title);
        assertEquals("Turn left onto Pine St", NavWatcher.text);
        assertNotNull(NavWatcher.turnIcon);
        // the navigation notification is not mistaken for a message
        assertTrue(Conversations.recent().isEmpty());
        NavWatcher.onRemoved(sbn);
        assertFalse(NavWatcher.active());
    }

    @Test
    public void navigationWithACustomLayoutIsStillRead() {
        // Some navigation apps draw their own notification layout and leave title and text empty.
        android.widget.RemoteViews rv = new android.widget.RemoteViews(app.getPackageName(), android.R.layout.two_line_list_item);
        rv.setTextViewText(android.R.id.text1, "500 ft");
        rv.setTextViewText(android.R.id.text2, "Keep left onto Main St");
        Notification n = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setOngoing(true)
                .setCustomContentView(rv)
                .build();
        StatusBarNotification sbn = new StatusBarNotification(TestData.MAPS, TestData.MAPS, 6, null,
                Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis());
        NavWatcher.onPosted(app, sbn);
        assertTrue(AppLog.recent(50), NavWatcher.active());
        assertEquals("500 ft", NavWatcher.title);
        assertEquals("Keep left onto Main St", NavWatcher.text);
        assertTrue(AppLog.recent(50).contains("Navigation (" + TestData.MAPS + "): 500 ft | Keep left onto Main St"));
    }

    @Test
    public void foregroundNavigationNotNotMarkedOngoingIsRead() {
        // Waze-style: no navigation category, not marked ongoing, but a foreground service.
        Notification n = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setContentTitle("Waze")
                .setContentText("Drive to Work, arrive 8:42")
                .build();
        n.flags |= Notification.FLAG_FOREGROUND_SERVICE;
        StatusBarNotification sbn = new StatusBarNotification("com.waze", "com.waze", 7, null,
                Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis());
        assertTrue(NavWatcher.onPosted(app, sbn));
        assertEquals("Waze", NavWatcher.title);
        assertEquals("Drive to Work, arrive 8:42", NavWatcher.text);
        String log = AppLog.recent(50);
        assertTrue(log, log.contains("Navigation notification from com.waze (category null): text=\"Drive to Work, arrive 8:42\" title=\"Waze\""));

        // the same kind of notification again is not described again
        NavWatcher.onPosted(app, sbn);
        assertEquals(log.split("Navigation notification from").length, AppLog.recent(50).split("Navigation notification from").length);

        // a non-navigation notification from Waze (not ongoing, no service) is ignored
        Notification tip = new Notification.Builder(app, "c").setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setContentTitle("Leave by 8:10").setContentText("Traffic is heavier than usual").build();
        StatusBarNotification tipSbn = new StatusBarNotification("com.waze", "com.waze", 8, null,
                Process.myUid(), 0, 0, tip, Process.myUserHandle(), System.currentTimeMillis());
        assertFalse(NavWatcher.onPosted(app, tipSbn));
        assertEquals("Waze", NavWatcher.title);
        String seen = String.join("\n", NavWatcher.seen);
        assertTrue(seen, seen.contains("com.waze  USED") && seen.contains("text: Drive to Work, arrive 8:42"));
        assertTrue(seen, seen.contains("com.waze  ignored") && seen.contains("title: Leave by 8:10"));

        // navigation that ended while the app wasn't watching is cleared on the next look
        NavWatcher.clearIfGone(new StatusBarNotification[]{tipSbn});
        assertFalse(NavWatcher.active());
    }

    @Test
    public void appsOpenFullScreenFromTheCarScreen() {
        ActivityController<CarActivity> c = Robolectric.buildActivity(CarActivity.class).setup().visible();
        shadowOf(Looper.getMainLooper()).idle();
        while (shadowOf(app).getNextStartedActivity() != null) { }
        Actions.perform(app, "open_nav_app");
        Intent i = shadowOf(app).getNextStartedActivity();
        assertEquals(TestData.MAPS, i.getComponent().getPackageName());
        assertFalse("no split screen", (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT) != 0);
        c.pause().stop().destroy();
    }

    @Test
    public void mapAndMusicSplitStartsFromTheCarScreen() {
        ActivityController<CarActivity> c = Robolectric.buildActivity(CarActivity.class).setup().visible();
        CarActivity a = c.get();
        shadowOf(Looper.getMainLooper()).idle();
        while (shadowOf(app).getNextStartedActivity() != null) { }
        String r = Actions.perform(app, "split_nav_music");
        assertTrue(r, r.contains(TestData.MAPS) && r.contains(TestData.SPOTIFY));
        Intent nav = shadowOf(app).getNextStartedActivity();
        assertEquals(TestData.MAPS, nav.getComponent().getPackageName());
        assertTrue("the map opens beside the car screen", (nav.getFlags() & Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT) != 0);
        assertNull("music waits for the split", shadowOf(app).getNextStartedActivity());

        // Android reports split screen: the music app opens in the car screen's half
        shadowOf(a).setInMultiWindowMode(true);
        a.onMultiWindowModeChanged(true, a.getResources().getConfiguration());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        Intent music = shadowOf(app).getNextStartedActivity();
        assertEquals(TestData.SPOTIFY, music.getComponent().getPackageName());
        assertFalse((music.getFlags() & Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT) != 0);
        assertEquals("Map + music side by side", Actions.label("split_nav_music"));
        c.pause().stop().destroy();
    }

    @Test
    public void musicIsNotOpenedOverTheMapIfAndroidDoesNotSplit() {
        ActivityController<CarActivity> c = Robolectric.buildActivity(CarActivity.class).setup().visible();
        shadowOf(Looper.getMainLooper()).idle();
        while (shadowOf(app).getNextStartedActivity() != null) { }
        Actions.perform(app, "split_nav_music");
        assertEquals(TestData.MAPS, shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(CarActivity.SPLIT_WAIT_MS + 500));
        assertNull("no music app over the map", shadowOf(app).getNextStartedActivity());
        assertTrue(AppLog.recent(20).contains("Android didn't start it"));
        c.pause().stop().destroy();
    }

    @Test
    public void mapAndMusicFromAStereoButtonOpensTheCarScreenFirst() {
        Actions.perform(app, "split_nav_music");
        Intent i = shadowOf(app).getNextStartedActivity();
        assertEquals(CarActivity.class.getName(), i.getComponent().getClassName());
        assertTrue(i.getBooleanExtra(CarActivity.EXTRA_SPLIT, false));
    }

    @Test
    public void carBarIsOffUnlessTurnedOn() {
        ShadowSettings.setCanDrawOverlays(true);
        CarMode.start(app, false, "test");
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(CarBar.showing());
    }

    @Test
    public void carBarShowsOverOtherAppsOnly() {
        ShadowSettings.setCanDrawOverlays(true);
        Actions.prefs(app).edit().putBoolean("car_bar", true).apply();
        CarMode.start(app, false, "test");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("bar shown while another app is in front", CarBar.showing());

        ActivityController<CarActivity> c = Robolectric.buildActivity(CarActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse("bar hidden on the car screen", CarBar.showing());

        c.pause().stop();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("bar back when leaving the car screen", CarBar.showing());

        Actions.prefs(app).edit().putBoolean("car_bar", false).apply();
        CarBar.update(app);
        assertFalse("bar off in settings", CarBar.showing());
    }

    @Test
    public void noBarWithoutOverlayPermission() {
        ShadowSettings.setCanDrawOverlays(false);
        CarMode.start(app, false, "test");
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(CarBar.showing());
    }

    @Test
    public void carModeEndsAMinuteAfterTheStereoLeaves() {
        CarMode.start(app, false, "test");
        CarMode.onStereoDisconnected(app);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));
        assertTrue(CarMode.active);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertFalse(CarMode.active);
    }

    @Test
    public void replyLatestActionOpensReplyOnCarScreen() {
        TestData.messages(app);
        String result = Actions.perform(app, "reply_latest_message");
        assertTrue(result, result.startsWith("replying to"));
        Intent i = shadowOf(app).getNextStartedActivity();
        assertEquals(CarActivity.class.getName(), i.getComponent().getClassName());
        assertEquals(Conversations.recent().get(0).key, i.getStringExtra(CarActivity.EXTRA_REPLY));
    }

    private int replies(String text) {
        int n = 0;
        for (Intent b : shadowOf(app).getBroadcastIntents()) {
            if (!TestData.REPLY_ACTION.equals(b.getAction())) continue;
            Bundle r = RemoteInput.getResultsFromIntent(b);
            if (r != null && text.contentEquals(r.getCharSequence("reply_text"))) n++;
        }
        return n;
    }

    @Test
    public void autoReplyOncePerPersonPerDriveAndNeverToGroups() {
        Actions.prefs(app).edit().putBoolean("auto_reply", true).apply();
        String text = AutoReply.DEFAULT_TEXT;

        // not driving: nothing
        Messages.onPosted(app, TestData.message(app, TestData.WHATSAPP, "Alex", "hi", 11));
        assertEquals(0, replies(text));

        CarMode.start(app, false, "test");
        Messages.onPosted(app, TestData.message(app, TestData.WHATSAPP, "Alex", "are you coming?", 12));
        assertEquals(1, replies(text));
        assertTrue("still unread for the driver", Conversations.find(TestData.WHATSAPP + "|Alex").unread);

        Messages.onPosted(app, TestData.message(app, TestData.WHATSAPP, "Alex", "hello??", 13));
        assertEquals("only once per person per drive", 1, replies(text));

        // a group chat never gets an auto-reply (chat-style notifications with people exist from Android 9)
        if (android.os.Build.VERSION.SDK_INT >= 28) {
        Notification groupMsg = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(new Notification.MessagingStyle(new android.app.Person.Builder().setName("Me").build())
                        .setConversationTitle("Weekend trip")
                        .setGroupConversation(true)
                        .addMessage("Who's driving?", System.currentTimeMillis(), new android.app.Person.Builder().setName("Sam").build()))
                .addAction(TestData.message(app, TestData.WHATSAPP, "x", "x", 14).getNotification().actions[0])
                .build();
        Messages.onPosted(app, new StatusBarNotification(TestData.WHATSAPP, TestData.WHATSAPP, 15, null,
                Process.myUid(), 0, 0, groupMsg, Process.myUserHandle(), System.currentTimeMillis()));
        assertEquals(1, replies(text));
        }

        // a new drive: Alex can get one again
        CarMode.stop(app);
        CarMode.start(app, false, "test");
        Messages.onPosted(app, TestData.message(app, TestData.WHATSAPP, "Alex", "still there?", 16));
        assertEquals(2, replies(text));
    }

    @Test
    public void ownReplyEchoedByTheAppIsNotANewMessage() {
        org.junit.Assume.assumeTrue("chat-style notifications with people exist from Android 9", android.os.Build.VERSION.SDK_INT >= 28);
        Notification echo = new Notification.Builder(app, "c")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(new Notification.MessagingStyle(new android.app.Person.Builder().setName("Me").build())
                        .addMessage("On my way", System.currentTimeMillis() - 1000, new android.app.Person.Builder().setName("Alex").build())
                        .addMessage("Be there in five", System.currentTimeMillis(), (android.app.Person) null))
                .build();
        Messages.onPosted(app, new StatusBarNotification(TestData.WHATSAPP, TestData.WHATSAPP, 21, null,
                Process.myUid(), 0, 0, echo, Process.myUserHandle(), System.currentTimeMillis()));
        assertTrue(Conversations.recent().isEmpty());
    }

    @Test
    public void openingAConversationUsesTheNarrowestBackgroundStartMode() throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            int ifVisible = android.app.ActivityOptions.class.getField("MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE").getInt(null);
            assertEquals(ifVisible, Conversations.openMode());
        } else {
            assertEquals(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED, Conversations.openMode());
        }
    }

    @Test
    public void backAndAppButtonsOpenCarScreenByDefault() {
        assertEquals("car_home", Actions.actionFor(app, "BACK"));
        assertEquals("car_home", Actions.actionFor(app, "APP"));
        Actions.run(app, "BACK");
        Intent i = shadowOf(app).getNextStartedActivity();
        assertEquals(CarActivity.class.getName(), i.getComponent().getClassName());
        assertNull(i.getStringExtra(CarActivity.EXTRA_REPLY));
    }
}
