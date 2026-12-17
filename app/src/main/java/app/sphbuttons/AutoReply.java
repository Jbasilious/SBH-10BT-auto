package app.sphbuttons;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * Optional "I'm driving" reply: at most once per person per drive, never to group chats,
 * sent through the messaging app's own reply action. The message stays unread.
 */
final class AutoReply {
    private AutoReply() {}

    static final String DEFAULT_TEXT = "I'm driving right now and will reply when I can.";
    private static final Set<String> repliedThisDrive = new HashSet<>();

    /** A new drive (car mode turned on or off): everyone can get one reply again. */
    static synchronized void reset() {
        repliedThisDrive.clear();
    }

    static String text(Context c) {
        String t = Actions.prefs(c).getString("auto_reply_text", "").trim();
        return t.isEmpty() ? DEFAULT_TEXT : t;
    }

    /** Called for each new message; returns true if a reply was sent. */
    static boolean maybe(Context c, Conversations.Conversation conv, boolean group) {
        SharedPreferences p = Actions.prefs(c);
        if (!p.getBoolean("auto_reply", false) || !CarMode.active) return false;
        if (conv == null || group || !conv.canReply()) return false;
        synchronized (AutoReply.class) {
            if (!repliedThisDrive.add(conv.key)) return false;
        }
        boolean ok = Conversations.reply(c, conv, text(c), false);
        AppLog.add(ok ? "Auto-replied to " + conv.from + " (" + conv.appLabel + ")"
                : "Auto-reply to " + conv.from + " failed");
        return ok;
    }
}
