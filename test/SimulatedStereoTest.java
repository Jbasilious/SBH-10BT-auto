import app.sphbuttons.crp.CrpSession;
import app.sphbuttons.crp.Frame;
import app.sphbuttons.crp.FrameParser;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Runs CrpSession against a simulated SPH stereo over in-memory pipes.
 * The simulated stereo answers each request the way Smart Sync's response handlers expect.
 * Run: java SimulatedStereoTest   (exit code 0 = all checks passed)
 */
public class SimulatedStereoTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    /** A pretend stereo: reads frames from the phone and answers them. */
    static class Stereo implements Runnable {
        final InputStream in;
        final OutputStream out;
        final List<Frame> received = Collections.synchronizedList(new ArrayList<>());
        final int verMajor, verMinor;
        volatile boolean sessionStarted;

        Stereo(InputStream in, OutputStream out, int verMajor, int verMinor) {
            this.in = in;
            this.out = out;
            this.verMajor = verMajor;
            this.verMinor = verMinor;
        }

        synchronized void send(Frame f) throws IOException {
            out.write(f.encode());
            out.flush();
        }

        /** Sends bytes split into small chunks, like a radio link might. */
        synchronized void sendChunked(Frame f) throws IOException {
            byte[] b = f.encode();
            for (int i = 0; i < b.length; i += 3) {
                out.write(b, i, Math.min(3, b.length - i));
                out.flush();
            }
        }

        public void run() {
            FrameParser p = new FrameParser(new FrameParser.Callback() {
                public void onFrame(Frame f) {
                    received.add(f);
                    try { answer(f); } catch (IOException e) { throw new UncheckedIOException(e); }
                }

                public void onBadFrame(String reason, byte[] raw) {
                    System.out.println("stereo got bad frame: " + reason);
                    failures++;
                }
            });
            byte[] buf = new byte[256];
            try {
                int n;
                while ((n = in.read(buf)) != -1) p.feed(buf, n);
            } catch (IOException ignored) { }
        }

        void answer(Frame f) throws IOException {
            int id = f.id, type = f.type, d0 = f.d0();
            if (id == 0x00) {
                // auth / comm control packets: simple OK reply, ID+1, D0 + 0xC0
                if (type == 0x30) return; // AUTH_ERROR, no reply
                if (type == 0x01 && d0 == 0x80) { send(Frame.of(0x01, 0x01, 0xE0, 0x11)); return; } // class SPH
                if (type == 0x02 && d0 == 0x80) {
                    if (verMinor >= 0) send(Frame.of(0x01, 0x02, 0xE0, verMajor, verMinor));
                    else send(Frame.of(0x01, 0x02, 0xE0, verMajor));
                    return;
                }
                send(Frame.of(0x01, type, 0xC0 + d0, 1));
                if (type == 0x20) sessionStarted = true;
                return;
            }
            // spec: accessory id 0x9F01 (tests escaping), 20 chars max, sources radio + BT audio, App + Off
            if (id == 0x02 && type == 0x00 && d0 == 0x80) { send(Frame.of(0x03, 0x00, 0xE0, 0x9F, 0x01, 20, 0x81, 0x12, 0, 0)); return; }
            // status: control level 1, source Bluetooth audio
            if (id == 0x10 && type == 0x00 && d0 == 0x80) { send(Frame.of(0x11, 0x00, 0xE0, 0x01, 0x07, 0x00)); return; }
            if (id == 0x02 && type == 0x01 && d0 == 0x80) {
                byte[] name = "SPH-10BT".getBytes("US-ASCII");
                byte[] p = new byte[2 + name.length + 1];
                p[0] = 0x01; p[1] = 0x00; // destination, charset UTF-8
                System.arraycopy(name, 0, p, 2, name.length);
                send(Frame.of(0x03, 0x01, 0xE0, p));
                return;
            }
            if (id == 0x02 && type == 0x01 && d0 == 0x81) { send(Frame.of(0x03, 0x01, 0xE1, 0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0xFF)); return; }
            if (id == 0x02 && type == 0x01 && d0 == 0x83) { send(Frame.of(0x03, 0x01, 0xE3, 1, 2, 3)); return; }
            if (id == 0x04) { send(Frame.of(0x05, type, 0xC0, 1)); return; }
            if (id == 0x12 && d0 == 0x00) { send(Frame.of(0x13, 0x00, 0xC0, 1)); return; }
        }
    }

    static class Recorder implements CrpSession.Listener {
        final List<String> buttons = new CopyOnWriteArrayList<>();
        final Map<String, String> info = new ConcurrentHashMap<>();
        final List<String> states = new CopyOnWriteArrayList<>();
        final StringBuffer log = new StringBuffer();
        public void onLog(String line) { log.append(line).append('\n'); }
        public void onState(String s) { states.add(s); }
        public void onInfo(String k, String v) { info.put(k, v); }
        public void onButton(String name) { buttons.add(name); }
        public void onAppStart(String text) { buttons.add("APPSTART:" + text); }
        final List<Integer> sources = new CopyOnWriteArrayList<>();
        volatile CrpSession started;
        public void onSourceChanged(int source) { sources.add(source); }
        public void onSessionStarted(CrpSession s) { started = s; }
    }

    static void scenario(int major, int minor) throws Exception {
        System.out.println("--- stereo speaking protocol " + major + (minor >= 0 ? "." + minor : ""));
        PipedOutputStream phoneOut = new PipedOutputStream();
        PipedInputStream stereoIn = new PipedInputStream(phoneOut, 65536);
        PipedOutputStream stereoOut = new PipedOutputStream();
        PipedInputStream phoneIn = new PipedInputStream(stereoOut, 65536);

        Stereo stereo = new Stereo(stereoIn, stereoOut, major, minor);
        Thread st = new Thread(stereo);
        st.setDaemon(true);
        st.start();

        CrpSession.Config cfg = new CrpSession.Config();
        cfg.startDelayMs = 10;
        cfg.keepAliveMs = 200;
        cfg.idleTimeoutMs = 5000;
        Recorder rec = new Recorder();
        CrpSession session = new CrpSession(phoneIn, phoneOut, rec, cfg);
        Future<Throwable> result = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; })
                .submit(() -> { try { session.run(); return null; } catch (Throwable t) { return t; } });

        long deadline = System.currentTimeMillis() + 5000;
        while (!stereo.sessionStarted && System.currentTimeMillis() < deadline) Thread.sleep(10);
        check(stereo.sessionStarted, "handshake reaches START_SESSION");
        Thread.sleep(100);
        check(rec.states.contains("Session started"), "phone reports session started");
        check("SPH-10BT".equals(rec.info.get("Model")), "model name read: " + rec.info.get("Model"));
        check("SPH (0x11)".equals(rec.info.get("Device class")), "device class read");
        check(rec.info.getOrDefault("Device spec", "").startsWith("E0 9F"), "escaped 0x9F byte survives: " + rec.info.get("Device spec"));

        // version notification payload
        Frame verNote = null;
        for (Frame f : stereo.received) if (f.id == 0 && f.type == 2 && f.d0() == 0) verNote = f;
        boolean v3plus = major > 3 || (major == 3 && minor >= 0);
        check(verNote != null && verNote.data.length == (v3plus ? 3 : 2), "version notification shape " + verNote);
        boolean asked41 = false;
        for (Frame f : stereo.received) if (f.id == 0x02 && f.type == 0x01 && f.d0() == 0x83) asked41 = true;
        check(asked41 == (major == 4 && minor == 1), "firmware request only on 4.1");

        // buttons: short NAVI, long MUSIC, APP, AV, knob right x2, media next (sent in 3-byte chunks)
        stereo.sendChunked(Frame.of(0x21, 0x00, 0x01, 2, 0));
        stereo.sendChunked(Frame.of(0x21, 0x00, 0x01, 1, 1));
        stereo.send(Frame.of(0x21, 0x00, 0x01, 7, 0));
        stereo.send(Frame.of(0x21, 0x00, 0x01, 7, 1));
        stereo.send(Frame.of(0x21, 0x00, 0x00, 1, 2));
        stereo.send(Frame.of(0x21, 0x01, 0x00, 3));
        // a corrupted frame must be skipped without losing the next one
        byte[] bad = Frame.of(0x21, 0x00, 0x01, 3, 0).encode();
        bad[bad.length - 3] ^= 0x01;
        synchronized (stereo) { stereo.out.write(bad); stereo.out.flush(); }
        stereo.send(Frame.of(0x21, 0x00, 0x01, 6, 1));
        // a status notification that needs an ack
        stereo.send(Frame.of(0x11, 0x01, 0x12, 0x00));
        Thread.sleep(500);
        List<String> want = Arrays.asList("NAVI", "MUSIC_LONG", "APP", "AV", "KNOB_RIGHT", "KNOB_RIGHT", "MEDIA_NEXT", "VOICE_LONG");
        check(rec.buttons.equals(want), "buttons decoded " + rec.buttons);
        check(rec.log.indexOf("Bad frame (checksum") >= 0, "corrupted frame reported");
        boolean acked = false;
        for (Frame f : stereo.received) if (f.id == 0x10 && f.type == 0x01 && f.d0() == 0xD2) acked = true;
        check(acked, "USB_STATUS_NOTIFICATION acknowledged with 10 01 D2");

        int keepAlives = 0;
        for (Frame f : stereo.received) if (f.id == 0x12 && f.d0() == 0x00) keepAlives++;
        check(keepAlives >= 3, "keep-alive status messages sent (" + keepAlives + ")");

        // stereo state from the handshake
        check("20".equals(rec.info.get("Max text length")), "max text length " + rec.info.get("Max text length"));
        check("Radio, Bluetooth audio, Off, App".equals(rec.info.get("Sources")), "sources " + rec.info.get("Sources"));
        check(session.currentSource() == 7 && rec.sources.equals(Arrays.asList(7)), "starting source Bluetooth audio " + rec.sources);
        check(rec.started == session, "onSessionStarted called");

        // stereo switches to App source
        stereo.send(Frame.of(0x11, 0x00, 0x00, 0x01, 0x0C, 0x00));
        Thread.sleep(150);
        check(session.currentSource() == 12 && rec.sources.equals(Arrays.asList(7, 12)), "source change to App " + rec.sources);

        // now playing, with a long title and non-ASCII text
        stereo.received.clear();
        session.sendNowPlaying("A very long song title that goes past twenty", "Beyoncé", "Album", "");
        session.sendPlaybackTime(245, 61);
        session.setPlayback(CrpSession.PLAYBACK_PLAY, false, 2);
        session.setPlayback(CrpSession.PLAYBACK_PLAY, false, 2); // unchanged: nothing sent
        Thread.sleep(150);
        List<Frame> info = new ArrayList<>();
        Frame time = null;
        int statusSends = 0;
        for (Frame f : new ArrayList<>(stereo.received)) {
            if (f.id == 0x32 && f.type == 0x00 && f.d0() == 0x00) info.add(f);
            if (f.id == 0x32 && f.type == 0x00 && f.d0() == 0x10) time = f;
            if (f.id == 0x12 && f.d0() == 0x00 && f.u(1) == 0x12) statusSends++;
        }
        check(info.size() == 4, "4 now-playing fields sent");
        check(info.size() == 4 && new String(info.get(0).data, 3, info.get(0).data.length - 4, "UTF-8").equals("A very long song tit")
                && info.get(0).u(1) == 12 && info.get(0).u(2) == 0 && info.get(0).u(info.get(0).data.length - 1) == 0,
                "title cut to 20 chars, App source, null-terminated");
        check(info.size() == 4 && new String(info.get(1).data, 3, info.get(1).data.length - 4, "UTF-8").equals("Beyoncé"), "UTF-8 artist");
        check(time != null && Arrays.equals(time.data, new byte[]{0x10, 12, 0, (byte) 245, 0, 61}), "playback time " + time);
        check(statusSends >= 1, "playing state sent in phone status (0x12)");

        // message alert and read-aloud
        stereo.received.clear();
        boolean msg = session.sendNewMessage();
        boolean read = session.sendReading(true);
        Thread.sleep(100);
        boolean v4 = major >= 4;
        boolean sawMsg = false, sawRead = false;
        for (Frame f : new ArrayList<>(stereo.received)) {
            if (f.id == 0x20 && f.type == 0x00 && f.d0() == 0x04) sawMsg = true;
            if (f.id == 0x20 && f.type == 0x00 && f.d0() == 0x03 && f.u(1) == 1) sawRead = true;
        }
        check(msg == v4 && sawMsg == v4, "new-message alert only on protocol 4+");
        check(read == v4 && sawRead == v4, "reading start only on protocol 4+");

        // source switch
        stereo.received.clear();
        session.switchSource(CrpSession.SOURCE_RADIO);
        Thread.sleep(100);
        boolean sawSwitch = false;
        for (Frame f : new ArrayList<>(stereo.received)) if (f.id == 0x20 && f.d0() == 0x01 && f.u(1) == 0) sawSwitch = true;
        check(sawSwitch, "source switch to radio sent");

        // status request from the stereo
        stereo.send(Frame.of(0x13, 0x00, 0x80));
        Thread.sleep(200);
        boolean statusResp = false;
        for (Frame f : stereo.received) if (f.id == 0x12 && f.d0() == 0xE0) statusResp = true;
        check(statusResp, "answers SMART_PHONE_STATUS_REQUEST");

        // stereo asks to disconnect
        stereo.send(Frame.of(0x21, 0xF0, 0x00, 0x00));
        Throwable t = result.get(5, TimeUnit.SECONDS);
        boolean discAck = false;
        for (Frame f : stereo.received) if (f.id == 0x20 && f.type == 0xF0 && f.d0() == 0xC0) discAck = true;
        check(discAck, "disconnect acknowledged");
        check(t == null || t instanceof IOException, "session ends after disconnect (" + t + ")");
    }

    static void refusal() throws Exception {
        System.out.println("--- stereo refuses the session");
        PipedOutputStream phoneOut = new PipedOutputStream();
        PipedInputStream stereoIn = new PipedInputStream(phoneOut, 65536);
        PipedOutputStream stereoOut = new PipedOutputStream();
        PipedInputStream phoneIn = new PipedInputStream(stereoOut, 65536);
        Stereo stereo = new Stereo(stereoIn, stereoOut, 4, 0) {
            @Override void answer(Frame f) throws IOException {
                if (f.id == 0 && f.type == 0x20) { send(Frame.of(0x01, 0x20, 0xC0, 0)); return; } // NG
                super.answer(f);
            }
        };
        Thread st = new Thread(stereo); st.setDaemon(true); st.start();
        CrpSession.Config cfg = new CrpSession.Config();
        cfg.startDelayMs = 10;
        Recorder rec = new Recorder();
        Throwable thrown = null;
        try { new CrpSession(phoneIn, phoneOut, rec, cfg).run(); } catch (Throwable e) { thrown = e; }
        check(thrown instanceof IOException && thrown.getMessage().contains("refused"), "refusal surfaces as error: " + thrown);
        boolean authErr = false;
        for (Frame f : stereo.received) if (f.id == 0 && f.type == 0x30) authErr = Arrays.equals(f.data, new byte[]{0, 0x01, 0x20});
        check(authErr, "AUTH_ERROR sent naming the refused reply");
    }

    static void noAnswer() throws Exception {
        System.out.println("--- stereo never answers");
        PipedOutputStream phoneOut = new PipedOutputStream();
        PipedInputStream drain = new PipedInputStream(phoneOut, 65536);
        Thread d = new Thread(() -> { try { while (drain.read() != -1) { } } catch (IOException ignored) { } });
        d.setDaemon(true); d.start();
        PipedOutputStream stereoOut = new PipedOutputStream();
        PipedInputStream phoneIn = new PipedInputStream(stereoOut, 65536);
        CrpSession.Config cfg = new CrpSession.Config();
        cfg.startDelayMs = 10;
        cfg.responseTimeoutMs = 100;
        Recorder rec = new Recorder();
        Throwable thrown = null;
        try { new CrpSession(phoneIn, phoneOut, rec, cfg).run(); } catch (Throwable e) { thrown = e; }
        check(thrown instanceof IOException && thrown.getMessage().contains("did not answer"), "timeout after 3 tries: " + thrown);
        check(rec.log.toString().split("No reply to").length - 1 == 3, "3 tries logged");
    }

    public static void main(String[] a) throws Exception {
        // known-good encoding from Smart Sync's packet rules: START_INITIAL_AUTH
        check(Frame.hex(Frame.of(0, 0, 0).encode()).equals("9F 02 00 00 00 00 9F 03"), "START_INITIAL_AUTH bytes");
        check(Frame.hex(Frame.of(0x12, 0x00, 0x00, 0x9F).encode()).equals("9F 02 12 00 00 9F 9F 8D 9F 03"), "escaping and checksum");
        scenario(4, 1);
        scenario(4, 0);
        scenario(3, 0);
        scenario(2, -1);
        scenario(5, 0); // unknown version falls back to 4.0
        refusal();
        noAnswer();
        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
