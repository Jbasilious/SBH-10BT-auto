package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowToast;

/**
 * The mic buttons: the phone's default assistant (Gemini, which lives inside the Google app on
 * Samsung) through Activity.showAssist, or a chosen app. Never the Google app's old voice entries
 * (they open its feed) and never Android's "choose an app" list.
 */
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

    @After
    public void tearDown() {
        AssistActivity.showAssistForTest = null;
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

    /** Runs the invisible assist screen as Android would: it gets focus, asks, then the assistant takes focus. */
    private ActivityController<AssistActivity> runAssist(boolean assistantShown) {
        AssistActivity.showAssistForTest = a -> assistantShown;
        ActivityController<AssistActivity> c = Robolectric.buildActivity(AssistActivity.class).setup();
        c.get().onWindowFocusChanged(true);
        shadowOf(Looper.getMainLooper()).idle();
        return c;
    }

    @Test
    public void automaticOpensThePhonesDefaultAssistant() {
        handles(GOOGLE, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        handles(BIXBY, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        Voice.assistant(app);
        Intent i = started();
        assertEquals(AssistActivity.class.getName(), i.getComponent().getClassName());
        assertNull("nothing else, no chooser", started());
    }

    @Test
    public void theAssistScreenStaysUntilTheAssistantCloses() {
        ActivityController<AssistActivity> c = runAssist(true);
        assertFalse("stays while the assistant is open", c.get().isFinishing());
        assertNull("no app opened", started());
        assertTrue(AppLog.recent(20).contains("default assistant opened"));
        c.get().onWindowFocusChanged(false); // the assistant's window takes focus
        c.get().onWindowFocusChanged(true);  // and gives it back when closed
        assertTrue(c.get().isFinishing());
    }

    @Test
    public void withoutADefaultAssistantGeminiAppIsOpened() {
        handles(GEMINI, "Main", Intent.ACTION_MAIN, true);
        ActivityController<AssistActivity> c = runAssist(false);
        assertEquals(GEMINI, started().getComponent().getPackageName());
        assertTrue(c.get().isFinishing());
    }

    @Test
    public void withoutADefaultAssistantOrAppsTheUserIsTold() {
        handles(GOOGLE, "Voice", Intent.ACTION_VOICE_COMMAND, false); // feed only: not used
        runAssist(false);
        assertNull(started());
        assertTrue(ShadowToast.getTextOfLatestToast().contains("Digital assistant app"));
    }

    @Test
    public void aChosenAppIsOpenedDirectly() {
        handles(BIXBY, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        Actions.prefs(app).edit().putString("assistant_app", BIXBY).apply();
        Voice.assistant(app);
        Intent i = started();
        assertEquals(BIXBY, i.getComponent().getPackageName());
        assertEquals(Intent.ACTION_VOICE_COMMAND, i.getAction());
    }

    @Test
    public void theGoogleAppIsNeverListedAndChoosingItMeansAutomatic() {
        handles(GOOGLE, "Voice", Intent.ACTION_VOICE_COMMAND, false);
        handles(GOOGLE, "Assist", Intent.ACTION_ASSIST, false);
        assertTrue(Voice.assistantApps(app).isEmpty());
        Actions.prefs(app).edit().putString("assistant_app", GOOGLE).apply();
        Voice.assistant(app);
        assertEquals(AssistActivity.class.getName(), started().getComponent().getClassName());
    }

    @Test
    public void aChosenAppThatCantOpenSaysSo() {
        Actions.prefs(app).edit().putString("assistant_app", "com.example.gone").apply();
        String r = Voice.assistant(app);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("no voice assistant found", r);
        assertTrue(ShadowToast.getTextOfLatestToast().contains("Pick another"));
    }
}
