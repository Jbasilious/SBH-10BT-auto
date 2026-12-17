package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Looper;
import android.view.KeyEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowPackageManager;

import java.time.Duration;

/**
 * Which app the car screen and the stereo's media buttons follow: the chosen music app
 * (Spotify) and never something like Microsoft Teams that also holds a media session.
 */
@RunWith(RobolectricTestRunner.class)
public class MusicFollowTest {
    private static final String TEAMS = "com.microsoft.teams";
    private Application app;
    private MediaSessionManager msm;

    @Before
    public void setUp() throws Exception {
        TestReset.all();
        app = RuntimeEnvironment.getApplication();
        AppLog.init(app);
        TestData.apps(app);
        msm = app.getSystemService(MediaSessionManager.class);
        shadowOf(msm).clearControllers();
    }

    @After
    public void tearDown() {
        MediaBridge.detach();
        shadowOf(Looper.getMainLooper()).idle();
        MediaBridge.reset();
    }

    private MediaController session(String pkg, String title, boolean playing) {
        MediaSession ms = new MediaSession(app, pkg);
        MediaController mc = new MediaController(app, ms.getSessionToken());
        shadowOf(mc).setPackageName(pkg);
        shadowOf(mc).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build());
        shadowOf(mc).setPlaybackState(new PlaybackState.Builder()
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0, 1f).build());
        shadowOf(msm).addController(mc);
        return mc;
    }

    private void attach() {
        MediaBridge.attach(app);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void teamsIsNeverShownWhenSpotifyIsClosed() {
        session(TEAMS, "Call with Jamie", true);
        attach();
        assertNull("nothing followed", MediaBridge.followedApp());
        MediaBridge.Snapshot s = MediaBridge.now();
        assertEquals(TestData.SPOTIFY, s.pkg);
        assertTrue("shown as closed, ready to start", s.closed);
        assertFalse(s.playing);
        assertEquals("", s.title);
    }

    @Test
    public void spotifyIsFollowedEvenWhileAnotherAppPlays() {
        session(TEAMS, "Call with Jamie", true);
        session(TestData.SPOTIFY, "Midnight Drive", false);
        attach();
        assertEquals(TestData.SPOTIFY, MediaBridge.followedApp());
        assertEquals("Midnight Drive", MediaBridge.now().title);
        assertFalse(MediaBridge.now().closed);
    }

    @Test
    public void anyMusicAppModeStillSkipsAppsThatDontOfferMusic() {
        Actions.prefs(app).edit().putString("music_follow", "any").apply();
        session(TEAMS, "Call with Jamie", true);
        session(TestData.YTM, "Lo-fi Beats", false);
        attach();
        assertEquals(TestData.YTM, MediaBridge.followedApp());
    }

    @Test
    public void anyMusicAppModeShowsNothingWhenOnlyTeamsHasASession() {
        Actions.prefs(app).edit().putString("music_follow", "any").apply();
        session(TEAMS, "Call with Jamie", true);
        attach();
        assertNull(MediaBridge.followedApp());
        assertTrue(MediaBridge.now().empty());
    }

    @Test
    public void playStartsTheClosedAppThenPressesPlayOnItsSession() {
        ShadowPackageManager spm = shadowOf(app.getPackageManager());
        ComponentName receiver = new ComponentName(TestData.SPOTIFY, TestData.SPOTIFY + ".MediaButtonReceiver");
        spm.addReceiverIfNotPresent(receiver);
        spm.addIntentFilterForReceiver(receiver, new IntentFilter(Intent.ACTION_MEDIA_BUTTON));
        session(TEAMS, "Call with Jamie", true);
        attach();

        String r = Actions.perform(app, "play_pause");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(r, r.contains(TestData.SPOTIFY));
        Intent down = null;
        for (Intent b : shadowOf(app).getBroadcastIntents()) {
            if (Intent.ACTION_MEDIA_BUTTON.equals(b.getAction())) {
                assertEquals(receiver, b.getComponent());
                if (down == null) down = b;
            }
        }
        assertNotNull("media button sent to Spotify", down);
        KeyEvent k = down.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, k.getKeyCode());

        // Spotify starts and its session appears, paused: it gets a play command
        session(TestData.SPOTIFY, "Midnight Drive", false);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(TestData.SPOTIFY, MediaBridge.followedApp());
        assertTrue(AppLog.recent(200), AppLog.recent(200).contains("Starting playback in " + TestData.SPOTIFY));
    }

    @Test
    public void playOpensTheAppIfItHasNoMediaButtonReceiver() {
        Actions.prefs(app).edit().putString("music_package", TestData.YTM).apply();
        attach();
        while (shadowOf(app).getNextStartedActivity() != null) { }
        Actions.perform(app, "play_pause");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        Intent i = shadowOf(app).getNextStartedActivity();
        assertNotNull("the app was opened", i);
        assertEquals(TestData.YTM, i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage());
    }

    @Test
    public void nextWithNothingFollowedNeverFallsBackToTheSystemMediaKey() {
        session(TEAMS, "Call with Jamie", true);
        attach();
        String r = Actions.perform(app, "next");
        assertFalse("not sent to whatever app had media last (Teams): " + r, r.startsWith("media key"));
    }
}
