package app.sphbuttons;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.sphbuttons.crp.CrpSession;

/** Shared state between the service, the notification listener and the screen. */
public final class Hub {
    private Hub() {}

    /** The live session with the stereo, or null when not connected. */
    public static volatile CrpSession session;

    /** Writes to the stereo happen here, never on the main thread. */
    private static final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "crp-send");
        t.setDaemon(true);
        return t;
    });

    public interface Command {
        void run(CrpSession s) throws Exception;
    }

    /** Runs a command against the stereo if a session is up. Errors are logged, not thrown. */
    public static void send(String what, Command c) {
        sender.execute(() -> {
            CrpSession s = session;
            if (s == null || !s.isStarted()) return;
            try {
                c.run(s);
            } catch (Exception e) {
                AppLog.add(what + " failed: " + e.getMessage());
            }
        });
    }

    public static boolean connected() {
        CrpSession s = session;
        return s != null && s.isStarted();
    }
}
