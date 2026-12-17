package app.sphbuttons;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.sphbuttons.crp.CrpSession;

public class MainActivity extends Activity implements AppLog.Watcher {
    private static final String SMART_SYNC = "jp.pioneer.carsync";

    private TextView state, lastButton, lastAction, nowPlaying, latestMessage, source, info, log, testInfo;
    private Button startStop, bluetoothStep, listenerStep, restrictedStep, overlayStep, batteryStep, smartSyncStep;
    private LinearLayout root, sourceRow;
    private String shownSources = "";
    private int pad;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppLog.init(this);
        pad = dp(12);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad * 4);
        scroll.addView(root);
        setContentView(scroll);

        state = text(18, true);
        lastButton = text(26, true);
        lastAction = text(14, false);
        nowPlaying = text(14, false);
        latestMessage = text(14, false);

        LinearLayout row = row();
        startStop = button(row, "Start", v -> toggleService());
        button(row, "Connect to stereo", v -> pickStereoAndNudge());
        root.addView(row);

        heading("Car screen");
        note("A driving-friendly screen with navigation, music, calls and messages, and a slim bar that stays on top of other apps while you drive.");
        wideButton("Open the car screen", v -> CarActivity.open(this, "home"));
        check("car_auto", true, "Open the car screen when the stereo connects");
        check("car_bar", true, "Show the car bar over other apps (Maps, Spotify...)");
        note("Car bar position:");
        choice("car_bar_side", "right", new String[]{"right", "left"}, new String[]{"Right edge", "Left edge"});
        check("car_over_lock", true, "Show the car screen on top of the lock screen");
        check("read_back", true, "Read my voice replies back before sending");
        check("knob_screen", true, "Use the stereo's knob to move around the car screen while it's open");

        heading("Setup");
        note("Each step only needs doing once.");
        bluetoothStep = wideButton("", v -> askPermissions());
        listenerStep = wideButton("", v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        restrictedStep = wideButton("   Switch greyed out? Tap here, then \u22EE (top right) \u2192 Allow restricted settings, and try again",
                v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        overlayStep = wideButton("", v -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        batteryStep = wideButton("", v -> askBattery());
        smartSyncStep = wideButton("", v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + SMART_SYNC))));

        heading("Stereo");
        source = text(15, true);
        sourceRow = new LinearLayout(this);
        sourceRow.setOrientation(LinearLayout.VERTICAL);
        root.addView(sourceRow);
        info = text(12, false);

        heading("Your apps");
        appField("Navigation app", "nav_package", Actions.MAPS);
        appField("Music app", "music_package", "com.spotify.music");
        appField("Custom app", "custom_package", "");
        field("Home address (for 'Navigate to home address')", "home_address", InputType.TYPE_CLASS_TEXT);
        field("Favorite phone number", "favorite_number", InputType.TYPE_CLASS_PHONE);
        wideButton("Allow direct calls (optional)", v -> requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 2));

        heading("Music");
        note("When a music app starts playing and the stereo is on radio or off:");
        choice("auto_source", "bt", new String[]{"bt", "app", "none"},
                new String[]{"Switch the stereo to Bluetooth audio", "Switch the stereo to its App source (shows song details)", "Don't switch"});

        heading("Voice");
        note("Microphone for Google Assistant:");
        choice("mic", "phone", new String[]{"phone", "stereo"},
                new String[]{"Phone's microphone", "Stereo's microphone (needs a mic plugged into the stereo)"});
        note("Phone calls always use the stereo for both sound and microphone while the phone is connected to it. This is how Bluetooth calling works, so without a stereo mic, take calls on the phone.");

        heading("Messages");
        check("message_alert", true, "Show new messages on the stereo");
        check("read_messages", false, "Read new messages aloud automatically");
        check("reading_source", true, "Switch the stereo to its speech source while reading");
        check("auto_reply", false, "Auto-reply while driving (once per person per drive, never to group chats)");
        field("Auto-reply text (blank for: \u201C" + AutoReply.DEFAULT_TEXT + "\u201D)", "auto_reply_text", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note("Works with texting and chat apps (Messages, WhatsApp, Telegram, Signal, Messenger and others). Long-press the messages button to hear the latest one.");

        heading("Connection");
        check("start_on_boot", true, "Start automatically (after a restart, and when the phone connects to the stereo)");
        check("auto_nudge", true, "Ask the stereo to connect if it doesn't by itself");

        heading("Button actions");
        note("Tap a button to change what it does. Holding a button can do something different from a short press.");
        for (String name : STEREO_BUTTONS) mappingRow(name);
        heading("Knob");
        for (String name : KNOB) mappingRow(name);
        heading("Media buttons");
        note("Sent by the stereo while its source is App.");
        for (String name : MEDIA) mappingRow(name);

        heading("Testing");
        note("For testing at home with the PC stereo simulator (tools/stereo_sim.py). Turn it off when you're done: while it's on, anyone on your Wi-Fi network could press the app's buttons.");
        CheckBox test = new CheckBox(this);
        test.setText("Test stereo over Wi-Fi");
        test.setChecked(CrpService.testServerOn);
        root.addView(test);
        testInfo = text(14, true);
        test.setOnCheckedChangeListener((v, on) -> {
            if (on && !hasBluetoothPermission()) {
                askPermissions();
                v.setChecked(false);
                return;
            }
            Intent i = new Intent(this, CrpService.class);
            i.setAction(CrpService.ACTION_TEST_SERVER);
            i.putExtra(CrpService.EXTRA_ON, on);
            startForegroundService(i);
            CrpService.testServerOn = on;
            onChanged();
        });

        heading("Log");
        row = row();
        button(row, "Save log to Downloads", v -> saveLog());
        button(row, "Share log", v -> shareLog());
        button(row, "Clear", v -> AppLog.clear());
        root.addView(row);
        log = text(11, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);

        askPermissions();
        String crash = App.takeLastCrash(this);
        if (crash != null) {
            String first = crash.split("\n").length > 1 ? crash.split("\n")[1] : crash;
            new AlertDialog.Builder(this)
                    .setTitle("SPH Buttons stopped unexpectedly last time")
                    .setMessage("The details are in the log:\n\n" + first + "\n\nSave the log and send it so it can be fixed.")
                    .setPositiveButton("Save log", (d, w) -> saveLog())
                    .setNegativeButton("Later", null)
                    .show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppLog.watch(this);
        if (!CrpService.running && hasBluetoothPermission() && Actions.prefs(this).getBoolean("start_on_boot", true)) {
            CrpService.start(this);
        }
        onChanged();
    }

    @Override
    protected void onPause() {
        AppLog.unwatch(this);
        super.onPause();
    }

    @Override
    public void onChanged() {
        state.setText(CrpService.running ? AppLog.state : "Not running");
        lastButton.setText("Last button: " + AppLog.lastButton);
        lastAction.setText(AppLog.lastAction);
        String np = MediaBridge.nowPlaying;
        nowPlaying.setText(np.isEmpty() ? "" : "Now playing: " + np);
        latestMessage.setText(Messages.latestText.isEmpty() ? "" : "Latest message: " + Messages.latestFrom + " (" + Messages.latestApp + ")");
        startStop.setText(CrpService.running ? "Stop" : "Start");
        info.setText(AppLog.info.toString().trim());
        log.setText(AppLog.recent(80));

        CrpSession s = Hub.session;
        source.setText(s != null && s.isStarted() && s.currentSource() >= 0
                ? "Source: " + CrpSession.sourceName(s.currentSource()) : "Not connected");
        updateSourceButtons(s);
        updateSetup();
        if (testInfo != null) {
            String ip = wifiAddress();
            testInfo.setText(!CrpService.testServerOn ? ""
                    : "On the PC run:  python stereo_sim.py " + (ip == null ? "<phone's Wi-Fi address>" : ip));
        }
    }

    // ------------------------------------------------------------------ setup checklist

    private void updateSetup() {
        bluetoothStep.setText(mark(hasBluetoothPermission()) + "Nearby devices and notifications permission");
        listenerStep.setText(mark(MediaBridge.hasAccess(this)) + "Notification access (music and message apps)");
        // Apps installed from a file can't get notification access until "restricted settings" are allowed
        restrictedStep.setVisibility(MediaBridge.hasAccess(this) ? View.GONE : View.VISIBLE);
        overlayStep.setText(mark(Settings.canDrawOverlays(this)) + "Allow opening apps from the background");
        PowerManager pm = getSystemService(PowerManager.class);
        batteryStep.setText(mark(pm.isIgnoringBatteryOptimizations(getPackageName())) + "Keep running in the background (no battery limits)");
        boolean ss = installed(SMART_SYNC);
        smartSyncStep.setVisibility(ss ? View.VISIBLE : View.GONE);
        smartSyncStep.setText("\u26A0 Smart Sync is installed. Tap to disable or force stop it, or it may answer the stereo instead of this app.");
    }

    /** The phone's IPv4 address on Wi-Fi, for the simulator to connect to. */
    private String wifiAddress() {
        try {
            android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
            android.net.LinkProperties lp = cm.getLinkProperties(cm.getActiveNetwork());
            if (lp == null) return null;
            for (android.net.LinkAddress a : lp.getLinkAddresses()) {
                if (a.getAddress() instanceof java.net.Inet4Address && !a.getAddress().isLoopbackAddress()) {
                    return a.getAddress().getHostAddress();
                }
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private static String mark(boolean done) {
        return done ? "\u2705  " : "\u25CB  ";
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @SuppressLint("BatteryLife")
    private void askBattery() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm.isIgnoringBatteryOptimizations(getPackageName())) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            return;
        }
        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
    }

    // ------------------------------------------------------------------ stereo source buttons

    private void updateSourceButtons(CrpSession s) {
        List<Integer> list = new ArrayList<>();
        if (s != null && s.isStarted()) {
            for (int code : s.supportedSources()) {
                if (code == 8 || code == 13 || code == 14) continue; // phone, iPod, traffic: not user sources
                list.add(code);
            }
        }
        String key = list.toString();
        if (key.equals(shownSources)) return;
        shownSources = key;
        sourceRow.removeAllViews();
        LinearLayout r = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % 3 == 0) {
                r = row();
                sourceRow.addView(r);
            }
            int code = list.get(i);
            button(r, CrpSession.sourceName(code), v -> Hub.send("Source switch", ss -> ss.switchSource(code)));
        }
    }

    // ------------------------------------------------------------------ actions

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) need.add(Manifest.permission.BLUETOOTH_CONNECT);
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS);
        List<String> missing = new ArrayList<>();
        for (String p : need) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == 1 && hasBluetoothPermission() && !CrpService.running) CrpService.start(this);
        onChanged();
    }

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void toggleService() {
        if (CrpService.running) {
            CrpService.stop(this);
            CrpService.running = false;
        } else {
            if (!hasBluetoothPermission()) {
                Toast.makeText(this, "Allow 'Nearby devices' first", Toast.LENGTH_LONG).show();
                askPermissions();
                return;
            }
            CrpService.start(this);
        }
        root.postDelayed(this::onChanged, 300);
    }

    @SuppressLint("MissingPermission")
    private void pickStereoAndNudge() {
        if (!hasBluetoothPermission()) {
            askPermissions();
            return;
        }
        BluetoothAdapter a = getSystemService(BluetoothManager.class).getAdapter();
        if (a == null || !a.isEnabled()) {
            Toast.makeText(this, "Turn on Bluetooth first", Toast.LENGTH_LONG).show();
            return;
        }
        final List<BluetoothDevice> list = new ArrayList<>(a.getBondedDevices());
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) names[i] = list.get(i).getName() + "  (" + list.get(i).getAddress() + ")";
        new AlertDialog.Builder(this)
                .setTitle("Which device is your stereo?")
                .setItems(names, (d, which) -> {
                    Intent i = new Intent(this, CrpService.class);
                    i.setAction(CrpService.ACTION_NUDGE);
                    i.putExtra(CrpService.EXTRA_ADDRESS, list.get(which).getAddress());
                    startForegroundService(i);
                })
                .show();
    }

    private String readLog() {
        File f = AppLog.file();
        if (f == null || !f.exists()) return "";
        try (InputStream in = new FileInputStream(f)) {
            long skip = Math.max(0, f.length() - 2_000_000);
            in.skip(skip);
            byte[] all = new byte[(int) (f.length() - skip)];
            int n = 0, r;
            while (n < all.length && (r = in.read(all, n, all.length - n)) > 0) n += r;
            return new String(all, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "could not read log: " + e;
        }
    }

    private void saveLog() {
        if (Build.VERSION.SDK_INT < 29) {
            shareLog();
            return;
        }
        String name = "sph-buttons-log-" + System.currentTimeMillis() + ".txt";
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) {
            Toast.makeText(this, "Could not save", Toast.LENGTH_LONG).show();
            return;
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            out.write(readLog().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, "Saved to Downloads as " + name, Toast.LENGTH_LONG).show();
        } catch (IOException e) {
            Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void shareLog() {
        String text = readLog();
        if (text.length() > 400_000) text = text.substring(text.length() - 400_000);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, "SPH Buttons log");
        i.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(i, "Share log"));
    }

    // ------------------------------------------------------------------ settings rows

    static final String[] STEREO_BUTTONS = {
            "NAVI", "NAVI_LONG", "MUSIC", "MUSIC_LONG", "PHONE", "PHONE_LONG", "MAIL", "MAIL_LONG",
            "VOICE", "VOICE_LONG", "BACK", "BACK_LONG", "APP", "AV",
    };
    static final String[] KNOB = {"KNOB_PUSH", "KNOB_RIGHT", "KNOB_LEFT"};
    static final String[] MEDIA = {
            "MEDIA_PLAY_PAUSE", "MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS",
            "MEDIA_FAST_FORWARD", "MEDIA_REWIND", "APP_REQUEST",
    };

    /** Plain-language name for a stereo button event. */
    static String buttonName(String name) {
        switch (name) {
            case "NAVI": return "Navi";
            case "NAVI_LONG": return "Navi (hold)";
            case "MUSIC": return "Music";
            case "MUSIC_LONG": return "Music (hold)";
            case "PHONE": return "Phone";
            case "PHONE_LONG": return "Phone (hold)";
            case "MAIL": return "Messages";
            case "MAIL_LONG": return "Messages (hold)";
            case "VOICE": return "Mic";
            case "VOICE_LONG": return "Mic (hold)";
            case "BACK": return "Back";
            case "BACK_LONG": return "Back (hold)";
            case "APP": return "App";
            case "AV": return "App (hold)";
            case "KNOB_PUSH": return "Push knob";
            case "KNOB_RIGHT": return "Turn knob right";
            case "KNOB_LEFT": return "Turn knob left";
            case "MEDIA_PLAY_PAUSE": return "Play/pause";
            case "MEDIA_PLAY": return "Play";
            case "MEDIA_PAUSE": return "Pause";
            case "MEDIA_NEXT": return "Next track";
            case "MEDIA_PREVIOUS": return "Previous track";
            case "MEDIA_FAST_FORWARD": return "Fast forward";
            case "MEDIA_REWIND": return "Rewind";
            case "APP_REQUEST": return "Stereo asks to open an app";
            default: return name;
        }
    }

    private String mappingText(String name) {
        return buttonName(name) + "  \u2192  " + Actions.label(Actions.actionFor(this, name));
    }

    /** One full-width button per stereo button; tapping it shows the list of actions. */
    private void mappingRow(String name) {
        Button b = wideButton(mappingText(name), null);
        b.setOnClickListener(v -> {
            String current = Actions.actionFor(this, name);
            int sel = 0;
            for (int i = 0; i < Actions.IDS.length; i++) if (Actions.IDS[i].equals(current)) sel = i;
            new AlertDialog.Builder(this)
                    .setTitle(buttonName(name))
                    .setSingleChoiceItems(Actions.LABELS, sel, (d, which) -> {
                        Actions.prefs(this).edit().putString("map_" + name, Actions.IDS[which]).apply();
                        b.setText(mappingText(name));
                        d.dismiss();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void field(String label, String key, int inputType) {
        note(label);
        EditText e = new EditText(this);
        e.setInputType(inputType);
        e.setText(Actions.prefs(this).getString(key, ""));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                Actions.prefs(MainActivity.this).edit().putString(key, s.toString().trim()).apply();
            }
        });
        root.addView(e);
    }

    private void check(String key, boolean def, String label) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setChecked(Actions.prefs(this).getBoolean(key, def));
        c.setOnCheckedChangeListener((v, on) -> Actions.prefs(this).edit().putBoolean(key, on).apply());
        root.addView(c);
    }

    private void choice(String key, String def, String[] values, String[] labels) {
        RadioGroup g = new RadioGroup(this);
        String current = Actions.prefs(this).getString(key, def);
        for (int i = 0; i < values.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(labels[i]);
            final String v = values[i];
            g.addView(rb);
            if (v.equals(current)) rb.setChecked(true);
            rb.setOnCheckedChangeListener((btn, on) -> {
                if (on) Actions.prefs(this).edit().putString(key, v).apply();
            });
        }
        root.addView(g);
    }

    private void appField(String label, String key, String def) {
        SharedPreferences p = Actions.prefs(this);
        Button b = wideButton(label + ":  " + appName(p.getString(key, def)), null);
        b.setOnClickListener(v -> {
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> apps = getPackageManager().queryIntentActivities(q, 0);
            List<String[]> items = new ArrayList<>();
            for (ResolveInfo ri : apps) items.add(new String[]{ri.loadLabel(getPackageManager()).toString(), ri.activityInfo.packageName});
            Collections.sort(items, (x, y) -> x[0].compareToIgnoreCase(y[0]));
            String[] labels = new String[items.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = items.get(i)[0];
            new AlertDialog.Builder(this).setTitle(label).setItems(labels, (d, which) -> {
                p.edit().putString(key, items.get(which)[1]).apply();
                b.setText(label + ":  " + items.get(which)[0]);
            }).setNegativeButton("Cancel", null).show();
        });
    }

    private String appName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "(none)";
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg + " (not installed)";
        }
    }

    // ------------------------------------------------------------------ view helpers

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, pad / 3, 0, pad / 3);
        root.addView(t);
        return t;
    }

    private void heading(String s) {
        TextView t = text(20, true);
        t.setPadding(0, pad * 2, 0, pad / 2);
        t.setText(s);
    }

    private void note(String s) {
        TextView t = text(13, false);
        t.setText(s);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, pad / 4, 0, pad / 4);
        return r;
    }

    private Button button(LinearLayout r, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(b);
        return b;
    }

    private Button wideButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        b.setOnClickListener(l);
        root.addView(b);
        return b;
    }
}
