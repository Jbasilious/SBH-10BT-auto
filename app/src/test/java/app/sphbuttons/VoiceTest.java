package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowToast;

/** The mic buttons open whichever assistant the phone has (Gemini replaced Google Assistant in 2026). */
@RunWith(RobolectricTestRunner.class)
public class VoiceTest {
    private static final String GOOGLE = Voice.GOOGLE_APP;
    private static final String GEMINI = Voice.GEMINI_APP;
    private static final String BIXBY = "com.samsung.android.bixby.agent";
    private Application app;
    private ShadowPackageManager spm;

    @Before
    public void setUp() {
        TestReset.all();
        app = RuntimeEnvironment.getApplication();
        AppLog.init(app);
        spm = shadowOf(app.getPackageManager());
    }

    private void handles(String pkg, String cls, String action, boolean launcher) {
        ComponentName cn = new ComponentName(pkg, pkg + "." + cls);
        spm.addActivityIfNotPresent(cn);
        IntentFilter f = new IntentFilter(action);
        f.addCategory(launcher ? Intent.CATEGORY_LAUNCHER : Intent.CATEGORY_DEFAULT);
        spm.addIntentFilterForActivity(cn, f);
    }

    private Intent started() {
        return shadowOf(app).getNextStartedActivity();
    }

    @Test
    public void usesWhatHandlesTheHeadsetVoiceCommand() throws Exception {
        handles(GOOGLE, "Assist", Intent.ACTION_ASSIST, false);
        handles(BIXBY, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        String r = Voice.assistant(app);
        Intent i = started();
        assertEquals(r, Intent.ACTION_VOICE_COMMAND, i.getAction());
        assertEquals(BIXBY, i.getComponent().getPackageName());
    }

    @Test
    public void fallsBackToTheAssistAction() throws Exception {
        handles("com.example.assistant", "Assist", Intent.ACTION_ASSIST, false);
        Voice.assistant(app);
        Intent i = started();
        assertEquals(Intent.ACTION_ASSIST, i.getAction());
        assertEquals("com.example.assistant", i.getComponent().getPackageName());
    }

    @Test
    public void geminiComesBeforeTheHeadsetVoiceCommand() throws Exception {
        handles(BIXBY, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        handles(GEMINI, "Main", Intent.ACTION_MAIN, true);
        Voice.assistant(app);
        assertEquals(GEMINI, started().getComponent().getPackageName());
    }

    @Test
    public void theGoogleAppIsNeverUsedOrListed() throws Exception {
        // Its voice entries open and do nothing since Gemini replaced Google Assistant.
        handles(GOOGLE, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        handles(GOOGLE, "Assist", Intent.ACTION_ASSIST, false);
        Actions.prefs(app).edit().putString("assistant_app", GOOGLE).apply();
        String r = Voice.assistant(app);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("no voice assistant found", r);
        assertNull(started());
        assertTrue(Voice.assistantApps(app).isEmpty());
    }

    @Test
    public void fallsBackToTheGeminiApp() throws Exception {
        handles(GEMINI, "Main", Intent.ACTION_MAIN, true);
        Voice.assistant(app);
        assertEquals(GEMINI, started().getComponent().getPackageName());
    }

    @Test
    public void aChosenAppComesFirst() throws Exception {
        handles(BIXBY, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        handles(GEMINI, "Main", Intent.ACTION_MAIN, true);
        Actions.prefs(app).edit().putString("assistant_app", GEMINI).apply();
        Voice.assistant(app);
        assertEquals(GEMINI, started().getComponent().getPackageName());
        assertTrue(Voice.assistantApps(app).contains(GEMINI));
        assertTrue(Voice.assistantApps(app).contains(BIXBY));
    }

    @Test
    public void saysSoWhenNothingCanBeOpened() {
        String r = Voice.assistant(app);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("no voice assistant found", r);
        assertNull(started());
        assertTrue(ShadowToast.getTextOfLatestToast().contains("No voice assistant"));
    }
}
