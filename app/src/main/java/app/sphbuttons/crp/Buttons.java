package app.sphbuttons.crp;

/** Names for the button events the stereo sends to the phone. */
public final class Buttons {
    private Buttons() {}

    /** Control command codes, packet 21 00 01: DATA = [01, code, status]. Status 1 = long press. */
    public static String control(int code, int status) {
        boolean longPress = status == 1;
        switch (code) {
            case 0: return longPress ? "BACK_LONG" : "BACK";
            case 1: return longPress ? "MUSIC_LONG" : "MUSIC";
            case 2: return longPress ? "NAVI_LONG" : "NAVI";
            case 3: return longPress ? "PHONE_LONG" : "PHONE";
            case 5: return longPress ? "MAIL_LONG" : "MAIL";
            case 6: return longPress ? "VOICE_LONG" : "VOICE";
            case 7: return longPress ? "AV" : "APP";
            default: return String.format("CONTROL_%d_%d", code, status);
        }
    }

    /** Media command codes, packet 21 01 00: DATA = [00, code]. */
    public static String media(int code) {
        switch (code) {
            case 0: return "MEDIA_PLAY_PAUSE";
            case 1: return "MEDIA_PLAY";
            case 2: return "MEDIA_PAUSE";
            case 3: return "MEDIA_NEXT";
            case 4: return "MEDIA_PREVIOUS";
            case 5: return "MEDIA_FAST_FORWARD";
            case 6: return "MEDIA_REWIND";
            case 7: return "MEDIA_REPEAT";
            case 8: return "MEDIA_SHUFFLE";
            default: return "MEDIA_" + code;
        }
    }

    /** Rotary knob, packet 21 00 00: DATA = [00, action, count]. */
    public static String rotary(int action) {
        switch (action) {
            case 0: return "KNOB_PUSH";
            case 1: return "KNOB_RIGHT";
            case 2: return "KNOB_LEFT";
            default: return "KNOB_" + action;
        }
    }

    /** Every event name the app can map to an action, in display order. */
    public static final String[] ALL = {
            "BACK", "BACK_DOUBLE", "BACK_LONG", "MUSIC", "MUSIC_DOUBLE", "MUSIC_LONG", "NAVI", "NAVI_DOUBLE", "NAVI_LONG",
            "PHONE", "PHONE_DOUBLE", "PHONE_LONG", "MAIL", "MAIL_DOUBLE", "MAIL_LONG", "VOICE", "VOICE_DOUBLE", "VOICE_LONG",
            "APP", "APP_DOUBLE", "AV",
            "KNOB_PUSH", "KNOB_RIGHT", "KNOB_LEFT",
            "MEDIA_PLAY_PAUSE", "MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS",
            "MEDIA_FAST_FORWARD", "MEDIA_REWIND", "APP_REQUEST",
    };
}
