package app.sphbuttons;

import android.app.Notification;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.sphbuttons.crp.CrpSession;

/**
 * New messages from any texting or chat app: alert the stereo, and optionally read them aloud
 * through the car speakers the way Smart Sync does (stereo switches to its speech source while reading).
 */
public final class Messages {
    private Messages() {}

    /** Common messaging apps, used in addition to Android's "message" notification category. */
    private static final Set<String> KNOWN = new HashSet<>(Arrays.asList(
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
            "com.facebook.orca", "com.facebook.mlite", "com.google.android.apps.dynamite", "com.viber.voip",
            "jp.naver.line.android", "com.textra", "com.verizon.messaging.vzmsgs"));

    private static final Handler main = new Handler(Looper.getMainLooper());
    /** Recent message keys, to avoid alerting twice when an app updates the same notification. */
    private static final Map<String, Long> seen = new LinkedHashMap<String, Long>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> e) {
            return size() > 200;
        }
    };

    public static volatile String latestFrom = "";
    public static volatile String latestText = "";
    public static volatile String latestApp = "";

    private static TextToSpeech tts;
    private static boolean ttsReady;
    private static String pendingSpeech;

    public static void onPosted(Context c, StatusBarNotification sbn) {
        if (sbn.getPackageName().equals(c.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || sbn.isOngoing()) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        boolean isMessage = Notification.CATEGORY_MESSAGE.equals(n.category)
                || n.extras.containsKey(Notification.EXTRA_MESSAGES)
                || KNOWN.contains(sbn.getPackageName());
        if (!isMessage) return;

        String[] fromText = extract(n);
        String from = fromText[0], text = fromText[1];
        boolean group = "group".equals(fromText[2]);
        if (text.isEmpty()) return;
        Conversations.Conversation conv = Conversations.add(sbn.getPackageName(), appLabel(c, sbn.getPackageName()), from, text, n);
        String key = sbn.getPackageName() + "|" + from + "|" + text;
        long now = System.currentTimeMillis();
        synchronized (seen) {
            Long when = seen.get(key);
            if (when != null && now - when < 10 * 60_000) return;
            seen.put(key, now);
        }
        latestFrom = from;
        latestText = text;
        latestApp = appLabel(c, sbn.getPackageName());
        AppLog.add("New message from " + (from.isEmpty() ? "?" : from) + " (" + latestApp + ")");
        AppLog.notifyWatchers();

        AutoReply.maybe(c, conv, group);
        if (!Hub.connected()) return;
        if (Actions.prefs(c).getBoolean("message_alert", true)) {
            Hub.send("Message alert", s -> {
                if (!s.sendNewMessage()) AppLog.add("Stereo protocol too old for message alerts");
            });
        }
        if (Actions.prefs(c).getBoolean("read_messages", false)) readLatest(c);
    }

    /** Sender and text; for chat apps, the newest message in the conversation. */
    private static String[] extract(Notification n) {
        Bundle x = n.extras;
        String from = cs(x.getCharSequence(Notification.EXTRA_TITLE));
        String text = cs(x.getCharSequence(Notification.EXTRA_TEXT));
        Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            if (last.getCharSequence("sender") == null && last.getParcelable("sender_person") == null) {
                // the newest message is the user's own (e.g. a reply just sent): not a new message
                return new String[]{from, "", ""};
            }
            String t = cs(last.getCharSequence("text"));
            if (!t.isEmpty()) text = t;
            String sender = cs(last.getCharSequence("sender"));
            if (!sender.isEmpty()) from = sender;
        }
        String conv = cs(x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
        boolean group = android.os.Build.VERSION.SDK_INT >= 28 && x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false);
        if (!conv.isEmpty() && !conv.equals(from)) {
            from = from.isEmpty() ? conv : from + " in " + conv;
            group = true;
        }
        return new String[]{from, text, group ? "group" : ""};
    }

    /** Reads one conversation's latest message aloud. */
    public static String read(Context c, Conversations.Conversation conv) {
        if (conv == null) return "no message to read";
        conv.unread = false;
        String speech = (conv.from.isEmpty() ? "Message" : "Message from " + conv.from) + ". " + conv.text;
        main.post(() -> speak(c.getApplicationContext(), speech));
        return "reading message from " + conv.from;
    }

    /** Speaks any short text (used to read back a reply before sending). */
    public static void say(Context c, String speech) {
        main.post(() -> speak(c.getApplicationContext(), speech));
    }

    public static void stopSpeaking() {
        main.post(() -> {
            if (tts != null) tts.stop();
        });
    }

    /** Reads the newest message aloud through the car speakers. */
    public static String readLatest(Context c) {
        if (latestText.isEmpty()) return "no message to read";
        String speech = (latestFrom.isEmpty() ? "New message" : "Message from " + latestFrom) + ". " + latestText;
        main.post(() -> speak(c.getApplicationContext(), speech));
        return "reading message from " + (latestFrom.isEmpty() ? latestApp : latestFrom);
    }

    private static void speak(Context c, String speech) {
        if (tts == null) {
            pendingSpeech = speech;
            tts = new TextToSpeech(c, status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (!ttsReady) {
                    AppLog.add("Text-to-speech is not available on this phone");
                    return;
                }
                tts.setLanguage(Locale.getDefault());
                tts.setAudioAttributes(attributes());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) {}

                    @Override
                    public void onDone(String id) {
                        finishReading(c);
                    }

                    @Override
                    public void onError(String id) {
                        finishReading(c);
                    }
                });
                if (pendingSpeech != null) {
                    String p = pendingSpeech;
                    pendingSpeech = null;
                    startReading(c, p);
                }
            });
            return;
        }
        if (!ttsReady) {
            pendingSpeech = speech;
            return;
        }
        startReading(c, speech);
    }

    private static AudioAttributes attributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
    }

    private static AudioFocusRequest focus;

    /** Like Smart Sync: ask the stereo to switch to its speech source, wait for it, then speak. */
    private static void startReading(Context c, String speech) {
        AudioManager am = c.getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes()).build();
        int granted = am.requestAudioFocus(focus);
        if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            // Newer Android versions can refuse audio from apps in the background; the log shows if that happens.
            AppLog.add("Read-aloud: audio focus " + (granted == AudioManager.AUDIOFOCUS_REQUEST_DELAYED ? "delayed" : "refused") + " by Android");
        }
        boolean viaStereo = Hub.connected() && Actions.prefs(c).getBoolean("reading_source", true);
        if (viaStereo) Hub.send("Reading start", s -> s.sendReading(true));
        long deadline = System.currentTimeMillis() + (viaStereo ? 2500 : 0);
        Runnable go = new Runnable() {
            @Override
            public void run() {
                CrpSession s = Hub.session;
                boolean ready = s == null || s.currentSource() == CrpSession.SOURCE_TTS;
                if (!ready && System.currentTimeMillis() < deadline) {
                    main.postDelayed(this, 100);
                    return;
                }
                tts.speak(speech, TextToSpeech.QUEUE_ADD, null, "msg" + System.currentTimeMillis());
            }
        };
        main.post(go);
    }

    private static void finishReading(Context c) {
        main.post(() -> {
            if (tts != null && tts.isSpeaking()) return;
            if (focus != null) c.getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
            if (Actions.prefs(c).getBoolean("reading_source", true)) Hub.send("Reading finish", s -> s.sendReading(false));
        });
    }

    private static String appLabel(Context c, String pkg) {
        try {
            return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private static String cs(CharSequence s) {
        return s == null ? "" : s.toString().trim();
    }
}
