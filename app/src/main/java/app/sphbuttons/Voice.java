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

    public static String assistant(Context c) {
        prepareMic(c);
        Intent g = new Intent(Intent.ACTION_VOICE_COMMAND);
        g.setPackage(GOOGLE_APP);
        String mic = useStereoMic(c) ? "stereo mic" : "phone mic";
        if (g.resolveActivity(c.getPackageManager()) != null) return Actions.start(c, g, "Google Assistant (" + mic + ")");
        Intent assist = new Intent(Intent.ACTION_ASSIST);
        if (assist.resolveActivity(c.getPackageManager()) != null) return Actions.start(c, assist, "default assistant (" + mic + ")");
        return Actions.start(c, new Intent(Intent.ACTION_VOICE_COMMAND), "voice assistant (" + mic + ")");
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
