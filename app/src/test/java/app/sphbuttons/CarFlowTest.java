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
    public void voiceReplyIsSentThroughTheAppsReplyAction() {
        TestData.messages(app);
        Conversations.Conversation alex = Conversations.find(TestData.WHATSAPP + "|Alex");
        assertNotNull(alex);
        assertTrue(alex.canReply());

        CarActivity a = Robolectric.buildActivity(CarActivity.class).setup().get();
        a.startReply(alex);
        Intent listen = shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, listen.getAction());
        assertTrue(listen.getStringExtra(RecognizerIntent.EXTRA_PROMPT).contains("Alex"));

        Intent said = new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,
                new ArrayList<>(Arrays.asList("Be there in five")));
        shadowOf(a).receiveResult(listen, Activity.RESULT_OK, said);
        assertTrue("confirm screen shown", a.confirmShowing());

        // nothing is sent until Send is tapped
        for (Intent b : shadowOf(app).getBroadcastIntents()) assertFalse(TestData.REPLY_ACTION.equals(b.getAction()));

        View send = byDescription(a, "Send");
        assertNotNull(send);
        send.performClick();
        shadowOf(Looper.getMainLooper()).idle();

        Intent sent = null;
        for (Intent b : shadowOf(app).getBroadcastIntents()) if (TestData.REPLY_ACTION.equals(b.getAction())) sent = b;
        assertNotNull("reply broadcast sent to the messaging app", sent);
        assertEquals("Alex", sent.getStringExtra("from"));
        Bundle results = RemoteInput.getResultsFromIntent(sent);
        assertNotNull(results);
        assertEquals("Be there in five", results.getCharSequence("reply_text").toString());
        assertFalse(alex.unread);
        assertFalse(a.confirmShowing());
    }

    @Test
    public void cancelDoesNotSend() {
        TestData.messages(app);
        Conversations.Conversation sam = Conversations.find(TestData.WHATSAPP + "|Sam");
        CarActivity a = Robolectric.buildActivity(CarActivity.class).setup().get();
        a.confirmReply(sam, "Not sending this");
        byDescription(a, "Cancel").performClick();
        for (Intent b : shadowOf(app).getBroadcastIntents()) assertFalse(TestData.REPLY_ACTION.equals(b.getAction()));
        assertFalse(a.confirmShowing());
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
    public void railSwitchesPanels() {
        CarActivity a = Robolectric.buildActivity(CarActivity.class).setup().get();
        assertEquals(CarActivity.HOME, a.panel());
        byDescription(a, "Music").performClick();
        assertEquals(CarActivity.MEDIA, a.panel());
        byDescription(a, "Messages").performClick();
        assertEquals(CarActivity.MESSAGES, a.panel());
        a.onBackPressed();
        assertEquals(CarActivity.HOME, a.panel());
    }

    @Test
    public void carBarShowsOverOtherAppsOnly() {
        ShadowSettings.setCanDrawOverlays(true);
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

    @Test
    public void knobMovesHighlightAndPushSelects() {
        TestData.messages(app);
        CarActivity a = Robolectric.buildActivity(CarActivity.class).setup().visible().get();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull("no highlight until the knob is used", a.rotaryFocus());

        String r = a.rotary("KNOB_RIGHT");
        assertNotNull(r, a.rotaryFocus());
        // turn until the Music rail button is highlighted
        for (int i = 0; i < 40 && !"Music".contentEquals(String.valueOf(a.rotaryFocus().getContentDescription())); i++) {
            a.rotary("KNOB_RIGHT");
        }
        assertEquals("Music", String.valueOf(a.rotaryFocus().getContentDescription()));
        assertNotNull("highlight drawn", a.rotaryFocus().getForeground());

        r = a.rotary("KNOB_PUSH");
        assertEquals("pressed Music", r);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(CarActivity.MEDIA, a.panel());
        assertEquals("highlight stays on the rail", "Music", String.valueOf(a.rotaryFocus().getContentDescription()));

        // turning left goes back; it never runs off either end
        a.rotary("KNOB_LEFT");
        assertEquals("Navigate", String.valueOf(a.rotaryFocus().getContentDescription()));
        for (int i = 0; i < 60; i++) a.rotary("KNOB_LEFT");
        assertNotNull(a.rotaryFocus());

        // touching the screen hides the highlight
        a.dispatchTouchEvent(android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 5, 5, 0));
        assertNull(a.rotaryFocus());
    }

    @Test
    public void knobWorksInsideTheReplyConfirmation() {
        TestData.messages(app);
        CarActivity a = Robolectric.buildActivity(CarActivity.class).setup().visible().get();
        a.confirmReply(Conversations.recent().get(0), "On my way");
        shadowOf(Looper.getMainLooper()).idle();
        a.rotary("KNOB_RIGHT");
        assertEquals("only the confirmation's buttons are reachable", "Send", String.valueOf(a.rotaryFocus().getContentDescription()));
        a.rotary("KNOB_RIGHT");
        a.rotary("KNOB_RIGHT");
        assertEquals("Cancel", String.valueOf(a.rotaryFocus().getContentDescription()));
        a.rotary("KNOB_PUSH");
        assertFalse(a.confirmShowing());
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
