package app.sphbuttons;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Renders the car screen with sample data, so its look can be checked without a phone. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 37)

public class CarScreenshotTest {
    private Application app;

    @Before
    public void setUp() throws Exception {
        TestReset.all();
        app = RuntimeEnvironment.getApplication();
        AppLog.init(app);
        MediaBridge.reset();
        CarBar.reset();
        TestData.apps(app);
        Actions.prefs(app).edit().putString("home_address", "12 Elm St").apply();
    }

    private CarActivity open(String panel) {
        ActivityController<CarActivity> c = Robolectric.buildActivity(CarActivity.class).setup();
        CarActivity a = c.get();
        a.show(panel);
        shadowOf(Looper.getMainLooper()).idle();
        return a;
    }

    private void shoot(String name, String panel, int w, int h) throws Exception {
        CarActivity a = open(panel);
        Shots.screen(a, name, w, h);
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    public void portraitFull() throws Exception {
        TestData.music(app, true);
        TestData.navigation();
        TestData.messages(app);
        shoot("car_home_port", CarActivity.HOME, 1080, 2340);
        shoot("car_media_port", CarActivity.MEDIA, 1080, 2340);
        shoot("car_messages_port", CarActivity.MESSAGES, 1080, 2340);
        shoot("car_phone_port", CarActivity.PHONE, 1080, 2340);
        shoot("car_apps_port", CarActivity.APPS, 1080, 2340);
        CarActivity a = open(CarActivity.MESSAGES);
        a.confirmReply(Conversations.recent().get(0), "Great, I'll grab us coffee on the way");
        shadowOf(Looper.getMainLooper()).idle();
        Shots.screen(a, "car_reply_port", 1080, 2340);
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    public void landscapeFull() throws Exception {
        TestData.music(app, true);
        TestData.navigation();
        TestData.messages(app);
        shoot("car_home_land", CarActivity.HOME, 2340, 1080);
        shoot("car_media_land", CarActivity.MEDIA, 2340, 1080);
        shoot("car_messages_land", CarActivity.MESSAGES, 2340, 1080);
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    public void knobHighlight() throws Exception {
        TestData.music(app, true);
        TestData.navigation();
        TestData.messages(app);
        CarActivity a = Robolectric.buildActivity(CarActivity.class).setup().visible().get();
        shadowOf(Looper.getMainLooper()).idle();
        Shots.screen(a, "car_knob_port", 1080, 2340); // lay out once at full size
        for (int i = 0; i < 30; i++) {
            a.rotary("KNOB_RIGHT");
            if (a.rotaryFocus() != null && "Pause".contentEquals(String.valueOf(a.rotaryFocus().getContentDescription()))) break;
        }
        shadowOf(Looper.getMainLooper()).idle();
        Shots.screen(a, "car_knob_port", 1080, 2340);
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    public void carBar() throws Exception {
        TestData.music(app, true);
        TestData.messages(app);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        CarActivity.visible = false;
        CarMode.start(app, false, "test");
        shadowOf(Looper.getMainLooper()).idle();
        android.view.View bar = CarBar.view();
        bar.measure(android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
        bar.layout(0, 0, bar.getMeasuredWidth(), bar.getMeasuredHeight());
        Shots.save(bar, "car_bar", bar.getMeasuredWidth(), bar.getMeasuredHeight());
        CarMode.active = false;
        CarBar.reset();
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    public void portraitEmpty() throws Exception {
        NavWatcher.clear();
        Conversations.clear();
        shoot("car_home_empty_port", CarActivity.HOME, 1080, 2340);
    }
}
