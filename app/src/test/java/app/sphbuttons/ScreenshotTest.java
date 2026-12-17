package app.sphbuttons;

import org.junit.Before;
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
    @Before
    public void resetState() {
        TestReset.all();
    }

    @Test
    public void appIcon() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        int size = 432;
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(size * 4 + 60, size, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(out);
        canvas.drawColor(0xFFEDEFF2);
        android.graphics.drawable.AdaptiveIconDrawable icon =
                (android.graphics.drawable.AdaptiveIconDrawable) c.getDrawable(R.mipmap.ic_launcher);
        // as launchers show it: circle, rounded square, and the themed (monochrome) version
        android.graphics.Path[] masks = {new android.graphics.Path(), new android.graphics.Path()};
        masks[0].addCircle(size / 2f, size / 2f, size / 2f, android.graphics.Path.Direction.CW);
        masks[1].addRoundRect(0, 0, size, size, size * 0.28f, size * 0.28f, android.graphics.Path.Direction.CW);
        for (int i = 0; i < 2; i++) {
            canvas.save();
            canvas.translate(i * (size + 20), 0);
            canvas.clipPath(masks[i]);
            // adaptive layers are 108dp with the visible area the middle 72dp
            int pad = size / 4;
            icon.getBackground().setBounds(-pad, -pad, size + pad, size + pad);
            icon.getBackground().draw(canvas);
            icon.getForeground().setBounds(-pad, -pad, size + pad, size + pad);
            icon.getForeground().draw(canvas);
            canvas.restore();
        }
        canvas.save();
        canvas.translate(2 * (size + 20), 0);
        canvas.clipPath(masks[0]);
        canvas.drawColor(0xFFD7E3F7);
        android.graphics.drawable.Drawable mono = c.getDrawable(R.drawable.ic_launcher_monochrome).mutate();
        mono.setTint(0xFF1B3A6B);
        mono.setBounds(-size / 4, -size / 4, size + size / 4, size + size / 4);
        mono.draw(canvas);
        canvas.restore();
        canvas.save();
        canvas.translate(3 * (size + 20) + size / 4f, size / 4f);
        android.graphics.drawable.Drawable stat = c.getDrawable(R.drawable.ic_stat_car).mutate();
        stat.setTint(0xFF202124);
        stat.setBounds(0, 0, size / 2, size / 2);
        stat.draw(canvas);
        canvas.restore();
        Shots.DIR.mkdirs();
        try (java.io.FileOutputStream f = new java.io.FileOutputStream(new java.io.File(Shots.DIR, "app_icon.png"))) {
            out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    @Test
    public void mainScreen() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Shots.full(a, "main", 1080);
    }
}
