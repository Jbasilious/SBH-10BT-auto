package app.sphbuttons;

import static org.junit.Assert.assertNotNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SmokeTest {
    @Test
    public void activityStarts() {
        assertNotNull(Robolectric.buildActivity(MainActivity.class).setup().get());
    }
}
