package app.sphbuttons;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * Voice assistant with a choice of microphone.
 * Phone (default): make sure the Bluetooth voice link to the stereo is closed, so the phone's mic is used.
 * Stereo: open the Bluetooth voice link first (for a mic plugged into the stereo).
 * Google Assistant still makes the final choice; the log records when the stereo voice link opens.
 */
public final class Voice {
    private Voice() {}

    static final String GOOGLE_APP = "com.google.android.googlequicksearchbox";
    static final String GEMINI_APP = "com.google.android.apps.bard";
    private static final Handler main = new Handler(Looper.getMainLooper());

    public static boolean useStereoMic(Context c) {
        return "stereo".equals(Actions.prefs(c).getString("mic", "phone"));
    }

    /** Sets up the chosen microphone before anything listens (assistant, voice reply, voice search). */
    public static void prepareMic(Context c) {
        if (useStereoMic(c)) {
            openStereoMic(c);
        } else {
            closeStereoMic(c);
        }
    }

    /**
     * Opens the voice assistant. Automatic: the phone's default assistant, as holding the side button
     * does (Gemini on current phones, where it lives inside the Google app), through AssistActivity.
     * A chosen app: that app. The Google app's own voice entries are never used: since Gemini replaced
     * Google Assistant they open the Google app's feed (confirmed on the user's Samsung, Android 17).
     */
    public static String assistant(Context c) {
        prepareMic(c);
        String chosen = Actions.prefs(c).getString("assistant_app", "auto");
        if (chosen == null || "auto".equals(chosen) || GOOGLE_APP.equals(chosen)) {
            String mic = useStereoMic(c) ? "stereo mic" : "phone mic";
            return Actions.start(c, new Intent(c, AssistActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
                    "default assistant (" + mic + ")");
        }
        return openAssistantApp(c, false);
    }

    /**
     * Opens an assistant app directly: the one chosen in settings, then Gemini, then any other app
     * that answers the voice command or assist action. Never Android's "choose an app" list, never
     * the Google app. If nothing can be opened, the user is told on screen.
     */
    static String openAssistantApp(Context c, boolean fromAutomatic) {
        String mic = useStereoMic(c) ? "stereo mic" : "phone mic";
        android.content.pm.PackageManager pm = c.getPackageManager();
        String chosen = Actions.prefs(c).getString("assistant_app", "auto");
        java.util.List<Intent> tries = new java.util.ArrayList<>();
        if (chosen != null && !"auto".equals(chosen) && !GOOGLE_APP.equals(chosen)) tries.addAll(intentsFor(c, chosen));
        if (pm.getLaunchIntentForPackage(GEMINI_APP) != null) tries.addAll(intentsFor(c, GEMINI_APP));
        for (String app : assistantApps(c)) if (!app.equals(chosen) && !app.equals(GEMINI_APP)) tries.addAll(intentsFor(c, app));
        for (Intent i : tries) {
            android.content.pm.ResolveInfo ri = pm.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null || ri.activityInfo == null) continue;
            String who = ri.activityInfo.packageName;
            if (GOOGLE_APP.equals(who) || "android".equals(who) || ri.activityInfo.name.contains("Resolver")) continue;
            i.setComponent(new android.content.ComponentName(who, ri.activityInfo.name));
            String r = Actions.start(c, i, "assistant: " + who + " (" + mic + ")");
            if (!r.startsWith("no app")) {
                AppLog.add("Assistant: " + i.getAction() + " -> " + who + "/" + ri.activityInfo.name);
                return r;
            }
        }
        main.post(() -> android.widget.Toast.makeText(c.getApplicationContext(), fromAutomatic
                        ? "No default assistant is set. Choose one in Android Settings > Apps > Default apps > Digital assistant app."
                        : "That assistant couldn't be opened. Pick another in SPH Buttons settings > Voice.",
                android.widget.Toast.LENGTH_LONG).show());
        return "no voice assistant found";
    }

    /** Ways to open a chosen assistant app, best first. */
    static java.util.List<Intent> intentsFor(Context c, String pkg) {
        java.util.List<Intent> out = new java.util.ArrayList<>();
        out.add(new Intent(Intent.ACTION_VOICE_COMMAND).setPackage(pkg));
        out.add(new Intent(Intent.ACTION_ASSIST).setPackage(pkg));
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) out.add(launch);
        return out;
    }

    /** Installed apps that can act as a voice assistant, for the settings list. */
    public static java.util.List<String> assistantApps(Context c) {
        android.content.pm.PackageManager pm = c.getPackageManager();
        java.util.LinkedHashSet<String> pkgs = new java.util.LinkedHashSet<>();
        if (pm.getLaunchIntentForPackage(GEMINI_APP) != null) pkgs.add(GEMINI_APP);
        for (String action : new String[]{Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST}) {
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(new Intent(action), 0)) {
                String p = ri.activityInfo.packageName;
                if (!p.equals(c.getPackageName()) && !p.equals(GOOGLE_APP)) pkgs.add(p);
            }
        }
        return new java.util.ArrayList<>(pkgs);
    }

    /** Releases any Bluetooth voice link this phone holds open, so apps fall back to the phone's mic. */
    @SuppressWarnings("deprecation")
    private static void closeStereoMic(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
        if (am.isBluetoothScoOn()) {
            am.stopBluetoothSco();
            am.setBluetoothScoOn(false);
            AppLog.add("Closed the Bluetooth voice link so the phone mic is used");
        }
    }

    /** Asks the stereo, as a Bluetooth hands-free device, to open its microphone for voice recognition. */
    @SuppressLint("MissingPermission")
    private static void openStereoMic(Context c) {
        BluetoothManager bm = c.getSystemService(BluetoothManager.class);
        BluetoothAdapter a = bm == null ? null : bm.getAdapter();
        if (a == null) return;
        String stereo = Actions.prefs(c).getString("stereo_address", "");
        try {
            a.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    BluetoothHeadset hs = (BluetoothHeadset) proxy;
                    try {
                        List<BluetoothDevice> devices = hs.getConnectedDevices();
                        BluetoothDevice pick = null;
                        for (BluetoothDevice d : devices) {
                            if (d.getAddress().equalsIgnoreCase(stereo)) pick = d;
                        }
                        if (pick == null && !devices.isEmpty()) pick = devices.get(0);
                        if (pick == null) {
                            AppLog.add("Stereo mic: no hands-free device connected");
                            return;
                        }
                        final BluetoothDevice dev = pick;
                        boolean ok = hs.startVoiceRecognition(dev);
                        AppLog.add("Stereo mic: voice link to " + dev.getName() + (ok ? " opened" : " refused"));
                        main.postDelayed(() -> {
                            try {
                                hs.stopVoiceRecognition(dev);
                            } catch (SecurityException ignored) {
                            }
                            a.closeProfileProxy(BluetoothProfile.HEADSET, hs);
                        }, 20_000);
                    } catch (SecurityException e) {
                        AppLog.add("Stereo mic: Bluetooth permission missing");
                    }
                }

                @Override
                public void onServiceDisconnected(int profile) {
                }
            }, BluetoothProfile.HEADSET);
        } catch (SecurityException e) {
            AppLog.add("Stereo mic: Bluetooth permission missing");
        }
    }
}
