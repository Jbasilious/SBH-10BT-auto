package app.sphbuttons;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Starts listening for the stereo after the phone restarts or updates this app,
 * and when the phone's Bluetooth connects to the stereo.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (a == null) return;
        boolean auto = Actions.prefs(c).getBoolean("start_on_boot", true);
        try {
            switch (a) {
                case Intent.ACTION_BOOT_COMPLETED:
                case Intent.ACTION_MY_PACKAGE_REPLACED:
                    if (auto) CrpService.start(c);
                    break;
                case BluetoothDevice.ACTION_ACL_CONNECTED: {
                    BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (!auto || CrpService.running || !CrpService.looksLikeStereo(c, d)) return;
                    Intent i = new Intent(c, CrpService.class);
                    i.setAction(CrpService.ACTION_STEREO_SEEN);
                    i.putExtra(CrpService.EXTRA_ADDRESS, d.getAddress());
                    c.startForegroundService(i);
                    break;
                }
            }
        } catch (RuntimeException e) {
            // Android may refuse to start a background service here; it then starts when the app is opened.
            AppLog.init(c);
            AppLog.add("Could not start automatically (" + a + "): " + e.getMessage());
        }
    }
}
