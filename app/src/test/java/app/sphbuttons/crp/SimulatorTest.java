package app.sphbuttons.crp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** The PC simulator (tools/stereo_sim.py) against the real protocol code, over a real TCP socket. */
public class SimulatorTest {
    private static File script() {
        for (String p : new String[]{"../tools/stereo_sim.py", "tools/stereo_sim.py"}) {
            File f = new File(p);
            if (f.exists()) return f;
        }
        return null;
    }

    private static boolean python() {
        try {
            return new ProcessBuilder("python3", "--version").start().waitFor(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            return false;
        }
    }

    @Test
    public void simulatorDrivesTheAppsProtocolCode() throws Exception {
        File sim = script();
        assumeTrue("simulator script present", sim != null);
        assumeTrue("python3 available", python());

        List<String> buttons = new CopyOnWriteArrayList<>();
        List<Integer> sources = new CopyOnWriteArrayList<>();
        final CrpSession[] holder = new CrpSession[1];
        try (ServerSocket server = new ServerSocket(0)) {
            Process p = new ProcessBuilder("python3", "-I", sim.getPath(), "127.0.0.1", "--port", String.valueOf(server.getLocalPort()),
                    "--quiet", "--script", "navi; music hold; mail; knob right 2; next; source app; wait 2.5")
                    .redirectErrorStream(true).start();
            StringBuffer out = new StringBuffer();
            Thread reader = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String l;
                    while ((l = r.readLine()) != null) out.append(l).append('\n');
                } catch (Exception ignored) {
                }
            });
            reader.start();

            Socket s = server.accept();
            CrpSession.Config cfg = new CrpSession.Config();
            cfg.startDelayMs = 50;
            CrpSession session = new CrpSession(s.getInputStream(), s.getOutputStream(), new CrpSession.Listener() {
                public void onLog(String line) { }
                public void onState(String state) { }
                public void onInfo(String k, String v) { }
                public void onButton(String name) { buttons.add(name); }
                public void onAppStart(String text) { }
                public void onSourceChanged(int source) { sources.add(source); }
                public void onSessionStarted(CrpSession started) { holder[0] = started; }
            }, cfg);
            Thread run = new Thread(() -> {
                try {
                    session.run();
                } catch (Exception ignored) {
                }
            });
            run.setDaemon(true);
            run.start();

            long until = System.currentTimeMillis() + 10_000;
            while (!sources.contains(CrpSession.SOURCE_APP) && System.currentTimeMillis() < until) Thread.sleep(20);
            assertEquals("buttons from the simulator; simulator said:\n" + out,
                    List.of("NAVI", "MUSIC_LONG", "MAIL", "KNOB_RIGHT", "KNOB_RIGHT", "MEDIA_NEXT"), buttons);

            // now the phone talks to the simulator
            CrpSession live = holder[0];
            live.sendNowPlaying("Midnight Drive", "The Night Lanes", "Open Road", "");
            live.sendNewMessage();
            live.switchSource(CrpSession.SOURCE_RADIO);
            assertTrue("simulator exits", p.waitFor(20, TimeUnit.SECONDS));
            reader.join(2000);
            session.close();
            String said = out.toString();
            assertTrue(said, said.contains("READY: session started"));
            assertTrue(said, said.contains("PHONE: now playing: Midnight Drive - The Night Lanes (Open Road)"));
            assertTrue(said, said.contains("PHONE: new message alert"));
            assertTrue(said, said.contains("PHONE: switch source to Radio"));
            assertTrue(said, !said.contains("bad frame"));
        }
    }
}
