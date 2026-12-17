package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class CrashTest {
    @Before
    public void resetState() {
        TestReset.all();
    }

    @Test
    public void crashIsRecordedAndPassedOn() {
        Application app = RuntimeEnvironment.getApplication();
        AppLog.init(app);
        final Throwable[] passedOn = new Throwable[1];
        Thread.UncaughtExceptionHandler original = Thread.getDefaultUncaughtExceptionHandler();
        try {
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> passedOn[0] = e);
            App.installCrashHandler(app);
            App.installCrashHandler(app); // installing twice must not chain twice
            RuntimeException boom = new IllegalStateException("test crash in reader");
            Thread.getDefaultUncaughtExceptionHandler().uncaughtException(new Thread("crp-reader"), boom);

            assertEquals("the system still sees the crash", boom, passedOn[0]);
            assertTrue(AppLog.recent(50).contains("CRASH in thread 'crp-reader'"));
            assertTrue(AppLog.recent(200).contains("test crash in reader"));
            String last = App.takeLastCrash(app);
            assertNotNull(last);
            assertTrue(last.contains("IllegalStateException"));
            assertNull("shown once", App.takeLastCrash(app));
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original);
        }
    }
}
