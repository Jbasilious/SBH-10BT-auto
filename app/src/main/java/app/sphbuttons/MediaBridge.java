package app.sphbuttons;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.List;

import app.sphbuttons.crp.CrpSession;

/**
 * Follows whichever music or podcast app is playing (Spotify, YouTube Music, podcasts...):
 * sends its song details to the stereo, reports play/pause, and lets the stereo's media
 * buttons control it. Needs notification access, which is how Android lets apps see media sessions.
 */
public final class MediaBridge {
    private MediaBridge() {}

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context app;
    private static MediaSessionManager msm;
    private static MediaController current;
    private static String lastInfoKey = "";
    private static boolean attached;
    private static boolean wasPlaying;
    public static volatile String nowPlaying = "";

    private static final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = list -> main.post(MediaBridge::pickController);

    private static final MediaController.Callback callback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            push(false);
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            push(false);
        }

        @Override
        public void onSessionDestroyed() {
            main.post(MediaBridge::pickController);
        }
    };

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            sendTime(false);
            main.postDelayed(this, 1000);
        }
    };

    static ComponentName listenerName(Context c) {
        return new ComponentName(c, PhoneListener.class);
    }

    public static boolean hasAccess(Context c) {
        String enabled = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(listenerName(c).flattenToString());
    }

    /** Called when the notification listener connects (access granted and service bound). */
    public static void attach(Context c) {
        main.post(() -> {
            app = c.getApplicationContext();
            if (attached) return;
            try {
                msm = app.getSystemService(MediaSessionManager.class);
                msm.addOnActiveSessionsChangedListener(sessionsChanged, listenerName(app), main);
                attached = true;
                pickController();
                main.removeCallbacks(tick);
                main.post(tick);
                AppLog.add("Music apps: watching media sessions");
            } catch (SecurityException e) {
                AppLog.add("Music apps: no notification access yet");
            }
        });
    }

    /** For tests: forget the followed app and session listener. */
    static void reset() {
        current = null;
        attached = false;
        msm = null;
        lastInfoKey = "";
        wasPlaying = false;
        nowPlaying = "";
    }

    public static void detach() {
        main.post(() -> {
            if (msm != null && attached) msm.removeOnActiveSessionsChangedListener(sessionsChanged);
            if (current != null) current.unregisterCallback(callback);
            current = null;
            attached = false;
            main.removeCallbacks(tick);
        });
    }

    /** Prefers the app that is playing; otherwise the most recently active one. */
    private static void pickController() {
        if (msm == null) return;
        List<MediaController> list;
        try {
            list = msm.getActiveSessions(listenerName(app));
        } catch (SecurityException e) {
            return;
        }
        MediaController best = null;
        for (MediaController mc : list) {
            if (mc.getPackageName().equals(app.getPackageName())) continue;
            PlaybackState ps = mc.getPlaybackState();
            if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) {
                best = mc;
                break;
            }
            if (best == null) best = mc;
        }
        if (best != null && current != null && best.getSessionToken().equals(current.getSessionToken())) {
            push(false);
            return;
        }
        if (current != null) current.unregisterCallback(callback);
        current = best;
        if (current != null) {
            current.registerCallback(callback); // always called on the main thread
            AppLog.add("Music app now followed: " + current.getPackageName());
        }
        push(true);
    }

    /** The stereo connected or switched source: send everything again. */
    public static void refresh() {
        main.post(() -> {
            lastInfoKey = "";
            pickController();
        });
    }

    private static void push(boolean force) {
        MediaController mc = current;
        String title = "", artist = "", album = "", genre = "";
        int playback = CrpSession.PLAYBACK_STOP;
        boolean shuffle = false;
        if (mc != null) {
            MediaMetadata md = mc.getMetadata();
            if (md != null) {
                title = str(md.getString(MediaMetadata.METADATA_KEY_TITLE));
                artist = str(md.getString(MediaMetadata.METADATA_KEY_ARTIST));
                if (artist.isEmpty()) artist = str(md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST));
                album = str(md.getString(MediaMetadata.METADATA_KEY_ALBUM));
                genre = str(md.getString(MediaMetadata.METADATA_KEY_GENRE));
            }
            playback = map(mc.getPlaybackState());
        }
        boolean playing = playback == CrpSession.PLAYBACK_PLAY;
        nowPlaying = mc == null ? "" : (title.isEmpty() ? appLabel(mc.getPackageName()) : title + (artist.isEmpty() ? "" : " - " + artist))
                + (playing ? "  (playing)" : "");
        AppLog.notifyWatchers();

        if (playing && !wasPlaying) maybeSwitchSource();
        wasPlaying = playing;

        final int pb = playback;
        final boolean sh = shuffle;
        Hub.send("Play state", s -> s.setPlayback(pb, sh, 2));

        String key = title + "\u0000" + artist + "\u0000" + album + "\u0000" + genre;
        if (!force && key.equals(lastInfoKey)) return;
        final String t = title, a = artist, al = album, g = genre;
        if (!Hub.connected()) return;
        CrpSession s0 = Hub.session;
        if (s0 == null || s0.currentSource() != CrpSession.SOURCE_APP) return;
        lastInfoKey = key;
        Hub.send("Song details", s -> s.sendNowPlaying(t, a, al, g));
        sendTime(true);
    }

    /** Track length and position; every second while playing, or once when forced. */
    private static void sendTime(boolean force) {
        MediaController mc = current;
        CrpSession s0 = Hub.session;
        if (mc == null || s0 == null || !s0.isStarted() || s0.currentSource() != CrpSession.SOURCE_APP) return;
        PlaybackState ps = mc.getPlaybackState();
        MediaMetadata md = mc.getMetadata();
        if (ps == null || md == null) return;
        if (!force && ps.getState() != PlaybackState.STATE_PLAYING) return;
        long dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        long pos = ps.getPosition();
        if (ps.getState() == PlaybackState.STATE_PLAYING && ps.getLastPositionUpdateTime() > 0) {
            pos += (long) ((android.os.SystemClock.elapsedRealtime() - ps.getLastPositionUpdateTime()) * ps.getPlaybackSpeed());
        }
        final int d = (int) Math.max(0, dur / 1000), p = (int) Math.max(0, Math.min(pos, dur > 0 ? dur : pos) / 1000);
        Hub.send("Track time", s -> s.sendPlaybackTime(d, p));
    }

    /** If the stereo is on radio or off when music starts, move it to the phone. */
    private static void maybeSwitchSource() {
        if (app == null) return;
        String target = Actions.prefs(app).getString("auto_source", "bt");
        if ("none".equals(target)) return;
        CrpSession s0 = Hub.session;
        if (s0 == null || !s0.isStarted()) return;
        int src = s0.currentSource();
        if (src == CrpSession.SOURCE_BT_AUDIO || src == CrpSession.SOURCE_APP || src == CrpSession.SOURCE_TTS) return;
        int want = "app".equals(target) ? CrpSession.SOURCE_APP : CrpSession.SOURCE_BT_AUDIO;
        if (!s0.supportedSources().isEmpty() && !s0.supportedSources().contains(want)) return;
        AppLog.add("Music started; switching stereo to " + CrpSession.sourceName(want));
        Hub.send("Source switch", s -> s.switchSource(want));
    }

    /**
     * Sends a stereo media button to the followed app. Returns false if no app is followed
     * (the caller then falls back to a system media key).
     */
    public static boolean control(String button) {
        MediaController mc = current;
        if (mc == null) return false;
        MediaController.TransportControls tc = mc.getTransportControls();
        PlaybackState ps = mc.getPlaybackState();
        boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
        switch (button) {
            case "play_pause":
                if (playing) tc.pause();
                else tc.play();
                return true;
            case "play":
                tc.play();
                return true;
            case "pause":
                tc.pause();
                return true;
            case "next":
                tc.skipToNext();
                return true;
            case "previous":
                tc.skipToPrevious();
                return true;
            case "fast_forward":
                tc.fastForward();
                return true;
            case "rewind":
                tc.rewind();
                return true;
            default:
                return false;
        }
    }


    /** What the car screen shows for the music app being followed. */
    public static final class Snapshot {
        public String pkg = "", appLabel = "", title = "", artist = "", album = "";
        public android.graphics.Bitmap art;
        public boolean playing;
        public long positionMs, durationMs;

        public boolean empty() {
            return pkg.isEmpty();
        }
    }

    public static Snapshot now() {
        Snapshot s = new Snapshot();
        MediaController mc = current;
        if (mc == null) return s;
        s.pkg = mc.getPackageName();
        s.appLabel = app == null ? s.pkg : appLabel(s.pkg);
        MediaMetadata md = mc.getMetadata();
        if (md != null) {
            s.title = str(md.getString(MediaMetadata.METADATA_KEY_TITLE));
            if (s.title.isEmpty()) s.title = str(md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            s.artist = str(md.getString(MediaMetadata.METADATA_KEY_ARTIST));
            if (s.artist.isEmpty()) s.artist = str(md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
            s.album = str(md.getString(MediaMetadata.METADATA_KEY_ALBUM));
            s.art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (s.art == null) s.art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (s.art == null) s.art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            s.durationMs = Math.max(0, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        }
        PlaybackState ps = mc.getPlaybackState();
        if (ps != null) {
            s.playing = ps.getState() == PlaybackState.STATE_PLAYING || ps.getState() == PlaybackState.STATE_BUFFERING;
            long pos = ps.getPosition();
            if (ps.getState() == PlaybackState.STATE_PLAYING && ps.getLastPositionUpdateTime() > 0) {
                pos += (long) ((android.os.SystemClock.elapsedRealtime() - ps.getLastPositionUpdateTime()) * ps.getPlaybackSpeed());
            }
            s.positionMs = Math.max(0, s.durationMs > 0 ? Math.min(pos, s.durationMs) : pos);
        }
        return s;
    }

    /** Installed apps that can play media (they offer a media browser service), plus the chosen music app. */
    public static java.util.List<String> mediaApps(Context c) {
        java.util.LinkedHashSet<String> pkgs = new java.util.LinkedHashSet<>();
        String chosen = Actions.prefs(c).getString("music_package", "com.spotify.music");
        if (c.getPackageManager().getLaunchIntentForPackage(chosen) != null) pkgs.add(chosen);
        for (android.content.pm.ResolveInfo ri : c.getPackageManager().queryIntentServices(
                new android.content.Intent("android.media.browse.MediaBrowserService"), 0)) {
            String pkg = ri.serviceInfo.packageName;
            if (pkg.equals(c.getPackageName())) continue;
            if (c.getPackageManager().getLaunchIntentForPackage(pkg) != null) pkgs.add(pkg);
        }
        return new java.util.ArrayList<>(pkgs);
    }

    public static String followedApp() {
        MediaController mc = current;
        return mc == null ? null : mc.getPackageName();
    }

    private static int map(PlaybackState ps) {
        if (ps == null) return CrpSession.PLAYBACK_STOP;
        switch (ps.getState()) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
                return CrpSession.PLAYBACK_PLAY;
            case PlaybackState.STATE_PAUSED:
                return CrpSession.PLAYBACK_PAUSE;
            case PlaybackState.STATE_FAST_FORWARDING:
                return CrpSession.PLAYBACK_FAST_FORWARD;
            case PlaybackState.STATE_REWINDING:
                return CrpSession.PLAYBACK_REWIND;
            default:
                return CrpSession.PLAYBACK_STOP;
        }
    }

    private static String appLabel(String pkg) {
        try {
            return app.getPackageManager().getApplicationLabel(app.getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private static String str(String s) {
        return s == null ? "" : s.trim();
    }
}
