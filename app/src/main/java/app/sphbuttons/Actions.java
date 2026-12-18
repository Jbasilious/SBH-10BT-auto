package app.sphbuttons;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.SystemClock;
import android.view.KeyEvent;

/** What a stereo button can do, and the saved choice for each button. */
public final class Actions {
    private Actions() {}

    public static final String[] IDS = {
            "none", "car_home", "car_media", "car_phone", "car_messages",
            "open_nav_app", "navigate_home", "open_music_app", "open_messages",
            "read_latest_message", "reply_latest_message", "open_dialer", "call_favorite", "voice_assistant",
            "play_pause", "play", "pause", "next", "previous", "fast_forward", "rewind", "go_home", "open_custom_app",
    };
    public static final String[] LABELS = {
            "Do nothing", "Car screen", "Car screen: music", "Car screen: phone", "Car screen: messages",
            "Open navigation app", "Navigate to home address", "Open music app", "Open messages",
            "Read latest message aloud", "Reply to latest message by voice", "Open phone app", "Call favorite number", "Google Assistant",
            "Play / pause", "Play", "Pause", "Next track", "Previous track", "Fast forward", "Rewind", "Go to home screen", "Open custom app",
    };

    static final String MAPS = "com.google.android.apps.maps";
    static final String WAZE = "com.waze";

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    public static String defaultFor(String button) {
        switch (button) {
            case "NAVI": return "open_nav_app";
            case "NAVI_LONG": return "navigate_home";
            case "MUSIC": return "open_music_app";
            case "MUSIC_LONG": return "play_pause";
            case "PHONE": return "open_dialer";
            case "PHONE_LONG": return "call_favorite";
            case "MAIL": return "open_messages";
            case "MAIL_LONG": return "read_latest_message";
            case "VOICE":
            case "VOICE_LONG": return "voice_assistant";
            case "MEDIA_PLAY_PAUSE": return "play_pause";
            case "MEDIA_PLAY": return "play";
            case "MEDIA_PAUSE": return "pause";
            case "MEDIA_NEXT": return "next";
            case "MEDIA_PREVIOUS": return "previous";
            case "MEDIA_FAST_FORWARD": return "fast_forward";
            case "MEDIA_REWIND": return "rewind";
            case "BACK":
            case "APP": return "car_home";
            case "AV": return "car_media";
            default: return "none";
        }
    }

    public static String actionFor(Context c, String button) {
        return prefs(c).getString("map_" + button, defaultFor(button));
    }

    public static String label(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return LABELS[i];
        return id;
    }

    /** Runs the action mapped to this button. Returns a short description for the log. */
    public static String run(Context c, String button) {
        return perform(c, actionFor(c, button));
    }

    /** Runs one action by its id. Returns a short description for the log. */
    public static String perform(Context c, String id) {
        SharedPreferences p = prefs(c);
        try {
            switch (id) {
                case "none":
                    return "no action set";
                case "car_home":
                    CarActivity.open(c, "home");
                    return "car screen";
                case "car_media":
                    CarActivity.open(c, "media");
                    return "car screen: music";
                case "car_phone":
                    CarActivity.open(c, "phone");
                    return "car screen: phone";
                case "car_messages":
                    CarActivity.open(c, "messages");
                    return "car screen: messages";
                case "reply_latest_message": {
                    java.util.List<Conversations.Conversation> list = Conversations.recent();
                    if (list.isEmpty()) return "no message to reply to";
                    CarActivity.openReply(c, list.get(0).key);
                    return "replying to " + list.get(0).from;
                }
                case "open_nav_app":
                    return launch(c, p.getString("nav_package", MAPS));
                case "open_maps": // older setting name
                    return launch(c, MAPS);
                case "open_waze": // older setting name
                    return launch(c, WAZE);
                case "navigate_home":
                    return navigateHome(c, p);
                case "open_music_app":
                    return launch(c, p.getString("music_package", "com.spotify.music"));
                case "open_messages":
                    return openMessages(c);
                case "play_pause":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                case "play":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_PLAY);
                case "pause":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_PAUSE);
                case "next":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_NEXT);
                case "previous":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                case "fast_forward":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);
                case "rewind":
                    return media(c, id, KeyEvent.KEYCODE_MEDIA_REWIND);
                case "read_latest_message":
                    return Messages.readLatest(c);
                case "voice_assistant":
                    return Voice.assistant(c);
                case "open_dialer":
                    return start(c, new Intent(Intent.ACTION_DIAL), "phone app");
                case "call_favorite": {
                    String num = p.getString("favorite_number", "");
                    if (num.isEmpty()) return "set a favorite number first";
                    return call(c, num, "favorite");
                }
                case "go_home": {
                    Intent i = new Intent(Intent.ACTION_MAIN);
                    i.addCategory(Intent.CATEGORY_HOME);
                    return start(c, i, "home screen");
                }
                case "open_custom_app":
                    return launch(c, p.getString("custom_package", ""));
                default:
                    return "unknown action " + id;
            }
        } catch (RuntimeException e) {
            return "failed: " + e.getMessage();
        }
    }

    /** Calls a number directly if allowed, otherwise opens it in the dialer. */
    public static String call(Context c, String number, String who) {
        Uri tel = Uri.parse("tel:" + Uri.encode(number));
        if (c.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            return start(c, new Intent(Intent.ACTION_CALL, tel), "calling " + who);
        }
        return start(c, new Intent(Intent.ACTION_DIAL, tel), "dialing " + who + " (allow calls to call directly)");
    }

    /**
     * Navigates to the home address set in this app; without one, to the navigation app's own saved
     * Home (Waze: favorite=home deep link; Google Maps: its "Home" label).
     */
    private static String navigateHome(Context c, SharedPreferences p) {
        String addr = p.getString("home_address", "");
        if (!addr.isEmpty()) return navigateTo(c, addr);
        String nav = p.getString("nav_package", MAPS);
        if (WAZE.equals(nav)) {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?favorite=home&navigate=yes")).setPackage(WAZE);
            return start(c, i, "navigating home (Waze's saved Home)");
        }
        if (MAPS.equals(nav)) {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=Home")).setPackage(MAPS);
            return start(c, i, "navigating home (Google Maps' saved Home)");
        }
        return "set a home address first (Settings > Your apps)";
    }

    /** The double-press event for a short press, or null for buttons that have none. */
    public static String doubleOf(String button) {
        switch (button) {
            case "NAVI": case "MUSIC": case "PHONE": case "MAIL": case "VOICE": case "BACK": case "APP":
                return button + "_DOUBLE";
            default:
                return null;
        }
    }

    /** Whether a result means the action couldn't run (shown on screen for stereo buttons). */
    public static boolean failed(String result) {
        return result != null && (result.startsWith("set a ") || result.startsWith("no ") || result.contains("not installed")
                || result.contains("couldn't") || result.contains("failed"));
    }

    /** Starts navigation to a place or address in the chosen navigation app. */
    public static String navigateTo(Context c, String addr) {
        SharedPreferences p = prefs(c);
        String nav = p.getString("nav_package", MAPS);
        Intent i;
        if (WAZE.equals(nav)) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?navigate=yes&q=" + Uri.encode(addr)));
        } else if (MAPS.equals(nav)) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(addr)));
        } else {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(addr)));
        }
        i.setPackage(nav);
        return start(c, i, "navigating to " + addr);
    }

    /** The phone's default texting app (Samsung Messages, Google Messages, ...). */
    private static String openMessages(Context c) {
        String pkg = android.provider.Telephony.Sms.getDefaultSmsPackage(c);
        if (pkg != null && c.getPackageManager().getLaunchIntentForPackage(pkg) != null) return launch(c, pkg);
        Intent i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING);
        return start(c, i, "messages");
    }

    static String launch(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "no app chosen";
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return pkg + " is not installed";
        return start(c, i, "opened " + pkg);
    }

    static String start(Context c, Intent i, String what) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return what;
        } catch (ActivityNotFoundException e) {
            return "no app can handle this (" + what + ")";
        }
    }

    /** Controls the music app that is playing; falls back to a system media key. */
    private static String media(Context c, String id, int code) {
        if (MediaBridge.control(id)) {
            String followed = MediaBridge.followedApp();
            return id.replace('_', ' ') + " -> " + (followed != null ? followed : MediaBridge.chosenApp(c) + " (not running)");
        }
        return mediaKey(c, code);
    }

    private static String mediaKey(Context c, int code) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        long t = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
        return "media key " + KeyEvent.keyCodeToString(code);
    }
}
