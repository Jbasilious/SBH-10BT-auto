package app.sphbuttons;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/**
 * Recent conversations from any messaging app, with the app's own reply and mark-as-read
 * actions taken from its notification. Replies are sent through those actions, the way
 * car systems do it, so they go out from the original app (WhatsApp, Messages, ...).
 */
public final class Conversations {
    private Conversations() {}

    public static final class Conversation {
        public final String key;
        public final String pkg;
        public final String appLabel;
        public final String from;
        public final String text;
        public final long time;
        final Notification.Action reply;
        final Notification.Action markRead;
        final PendingIntent open;
        public volatile boolean unread = true;

        Conversation(String key, String pkg, String appLabel, String from, String text, long time,
                     Notification.Action reply, Notification.Action markRead, PendingIntent open) {
            this.key = key;
            this.pkg = pkg;
            this.appLabel = appLabel;
            this.from = from;
            this.text = text;
            this.time = time;
            this.reply = reply;
            this.markRead = markRead;
            this.open = open;
        }

        public boolean canReply() {
            return reply != null;
        }

        public boolean canMarkRead() {
            return markRead != null;
        }
    }

    private static final int KEEP = 20;
    private static final List<Conversation> list = new ArrayList<>();

    /** Newest first. */
    public static synchronized List<Conversation> recent() {
        return new ArrayList<>(list);
    }

    public static synchronized Conversation find(String key) {
        for (Conversation c : list) if (c.key.equals(key)) return c;
        return null;
    }

    public static synchronized int unreadCount() {
        int n = 0;
        for (Conversation c : list) if (c.unread) n++;
        return n;
    }

    public static synchronized void clear() {
        list.clear();
    }

    static Conversation add(String pkg, String appLabel, String from, String text, Notification n) {
        Notification.Action reply = findReply(n);
        Notification.Action read = findMarkRead(n);
        String key = pkg + "|" + from;
        Conversation c = new Conversation(key, pkg, appLabel, from, text, System.currentTimeMillis(),
                reply, read, n.contentIntent);
        synchronized (Conversations.class) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).key.equals(key)) {
                    list.remove(i);
                    break;
                }
            }
            list.add(0, c);
            while (list.size() > KEEP) list.remove(list.size() - 1);
        }
        AppLog.notifyWatchers();
        return c;
    }

    /** The reply action: the app's own, or the one it gives smartwatches (WhatsApp does this). */
    static Notification.Action findReply(Notification n) {
        List<Notification.Action> all = actions(n);
        Notification.Action loose = null;
        for (Notification.Action a : all) {
            RemoteInput[] ri = a.getRemoteInputs();
            if (ri == null || ri.length == 0 || a.actionIntent == null) continue;
            boolean freeForm = false;
            for (RemoteInput r : ri) if (r.getAllowFreeFormInput()) freeForm = true;
            if (!freeForm) continue;
            if (Build.VERSION.SDK_INT >= 28 && a.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return a;
            if (loose == null) loose = a;
        }
        return loose;
    }

    static Notification.Action findMarkRead(Notification n) {
        if (Build.VERSION.SDK_INT < 28) return null; // apps only label mark-as-read actions from Android 9
        for (Notification.Action a : actions(n)) {
            if (a.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ && a.actionIntent != null) return a;
        }
        return null;
    }

    private static List<Notification.Action> actions(Notification n) {
        List<Notification.Action> all = new ArrayList<>();
        if (n.actions != null) for (Notification.Action a : n.actions) if (a != null) all.add(a);
        try {
            for (Notification.Action a : new Notification.WearableExtender(n).getActions()) if (a != null) all.add(a);
        } catch (RuntimeException ignored) {
        }
        return all;
    }

    /** Sends a reply through the messaging app's own reply action. */
    public static boolean reply(Context ctx, Conversation c, String text) {
        return reply(ctx, c, text, true);
    }

    /** markRead=false for automatic replies: the driver hasn't seen the message yet. */
    static boolean reply(Context ctx, Conversation c, String text, boolean markRead) {
        if (c == null || c.reply == null || text == null || text.trim().isEmpty()) return false;
        try {
            Intent fill = new Intent();
            Bundle results = new Bundle();
            for (RemoteInput r : c.reply.getRemoteInputs()) results.putCharSequence(r.getResultKey(), text.trim());
            RemoteInput.addResultsToIntent(c.reply.getRemoteInputs(), fill, results);
            c.reply.actionIntent.send(ctx, 0, fill);
            if (markRead) c.unread = false;
            AppLog.add("Replied to " + c.from + " in " + c.appLabel);
            AppLog.notifyWatchers();
            return true;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            AppLog.add("Reply to " + c.from + " failed: " + e.getMessage());
            return false;
        }
    }

    public static boolean markRead(Context ctx, Conversation c) {
        if (c == null) return false;
        c.unread = false;
        AppLog.notifyWatchers();
        if (c.markRead == null) return true;
        try {
            c.markRead.actionIntent.send(ctx, 0, new Intent());
            return true;
        } catch (PendingIntent.CanceledException e) {
            return false;
        }
    }

    /** The newest background-start mode this Android version offers for opening a conversation. */
    static int openMode() {
        int mode = android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            try {
                mode = android.app.ActivityOptions.class.getField("MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE").getInt(null);
            } catch (ReflectiveOperationException ignored) {
                // older platform: keep the general mode
            }
        }
        return mode;
    }

    /** Opens the conversation in its app. */
    public static boolean open(Context ctx, Conversation c) {
        if (c == null) return false;
        c.unread = false;
        try {
            if (c.open != null) {
                Bundle opts = null;
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    // Android 14+: the sender must allow the other app's screen to open from it.
                    // Android 16+ has a narrower mode that only allows it while the car screen is visible,
                    // which is always the case here; Android 17 asks apps to use it instead of the old one.
                    opts = android.app.ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(openMode()).toBundle();
                }
                c.open.send(ctx, 0, null, null, null, null, opts);
                return true;
            }
        } catch (PendingIntent.CanceledException ignored) {
        }
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(c.pkg);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return true;
    }
}
