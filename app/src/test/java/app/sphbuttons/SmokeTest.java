package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.os.Build;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class SmokeTest {
    @Before
    public void resetState() {
        TestReset.all();
    }

    @Test
    public void activityStarts() {
        assertNotNull(Robolectric.buildActivity(MainActivity.class).setup().get());
    }

    /** Tests run on the Android version set in robolectric.properties (or -Drobolectric.enabledSdks). */
    @Test
    public void reportsAndroidVersion() {
        System.out.println("TEST-SDK " + Build.VERSION.SDK_INT + " (" + Build.VERSION.RELEASE + ")");
        String want = System.getProperty("expect.sdk");
        if (want != null && !want.isEmpty()) assertEquals(Integer.parseInt(want), Build.VERSION.SDK_INT);
    }
}
