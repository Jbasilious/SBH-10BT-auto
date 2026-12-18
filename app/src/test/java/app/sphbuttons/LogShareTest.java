package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The log can be shared as a real file, with a header, never empty. */
@RunWith(RobolectricTestRunner.class)
public class LogShareTest {
    @Test
    public void sharesTheLogAsAnAttachment() throws Exception {
        TestReset.all();
        AppLog.init(RuntimeEnvironment.getApplication());
        AppLog.add("Navigation notification from com.waze (category null): title=\"Waze\"");
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.shareLog();
        Intent chooser = shadowOf(a).getNextStartedActivity();
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        Uri uri = send.getParcelableExtra(Intent.EXTRA_STREAM);
        assertNotNull("sent as a file", uri);
        assertTrue((send.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        File f = new File(new File(a.getCacheDir(), "logs"), "sph-buttons-log.txt");
        String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertTrue(text, text.startsWith("SPH Buttons "));
        assertTrue(text, text.contains("Navigation notification from com.waze"));
    }

    @Test
    public void neverEmptyEvenWithoutALogFile() {
        TestReset.all();
        AppLog.init(RuntimeEnvironment.getApplication());
        AppLog.file().delete();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        String text = a.logText();
        assertTrue(text, text.startsWith("SPH Buttons ") && text.length() > 40);
    }
}
