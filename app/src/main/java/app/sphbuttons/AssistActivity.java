package app.sphbuttons;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * An invisible screen that opens the phone's default assistant (Gemini on current phones), exactly
 * as holding the side button does. Android only lets the app on screen ask for the assistant
 * (Activity.showAssist), so the mic buttons open this for a moment, over whatever app is showing.
 * It closes when the assistant closes, or at once if no assistant could be shown.
 */
public class AssistActivity extends Activity {
    /** For tests: replaces Activity.showAssist, which Robolectric can't perform. */
    static volatile java.util.function.Predicate<Activity> showAssistForTest;

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean asked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        // a safety net: never stay on top of the user's app for long
        main.postDelayed(this::finishQuietly, 60_000);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        if (asked) {
            // focus came back: the assistant has closed
            finishQuietly();
            return;
        }
        asked = true;
        java.util.function.Predicate<Activity> hook = showAssistForTest;
        boolean shown;
        try {
            shown = hook != null ? hook.test(this) : showAssist(null);
        } catch (RuntimeException e) {
            shown = false;
        }
        if (shown) {
            AppLog.add("Assistant: the phone's default assistant opened");
            AppLog.lastAction = "voice assistant (" + (Voice.useStereoMic(this) ? "stereo mic" : "phone mic") + ")";
        } else {
            AppLog.add("Assistant: Android has no default assistant to show; trying apps");
            AppLog.lastAction = Voice.openAssistantApp(this, true);
            finishQuietly();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        finishQuietly();
    }

    private void finishQuietly() {
        main.removeCallbacksAndMessages(null);
        if (!isFinishing()) {
            finish();
            overridePendingTransition(0, 0);
        }
    }
}
