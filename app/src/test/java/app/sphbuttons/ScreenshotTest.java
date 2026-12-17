package app.sphbuttons;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 37, qualifiers = "w411dp-h891dp-night-xxhdpi")
public class ScreenshotTest {
    @Test
    public void mainScreen() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Shots.full(a, "main", 1080);
    }
}
