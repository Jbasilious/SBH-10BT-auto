package app.sphbuttons.crp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Throws random, corrupted and hostile data at the protocol code. The connection must never
 * crash or hang, and real packets around the junk must still get through.
 */
public class FuzzTest {
    private static final long SEED = 20261217L;

    private static Frame randomFrame(Random r) {
        int len = 1 + r.nextInt(r.nextInt(10) == 0 ? 600 : 24);
        byte[] d = new byte[len];
        r.nextBytes(d);
        // make DLE/STX/ETX common so escaping is exercised hard
        for (int i = 0; i < len; i++) if (r.nextInt(4) == 0) d[i] = (byte) new int[]{0x9F, 0x02, 0x03}[r.nextInt(3)];
        return new Frame(r.nextInt(256), r.nextInt(256), d);
    }

    private static final class Collector implements FrameParser.Callback {
        final List<Frame> frames = new ArrayList<>();
        int bad;

        public void onFrame(Frame f) {
            frames.add(f);
        }

        public void onBadFrame(String reason, byte[] raw) {
            bad++;
            assertTrue("bad-frame report stays small", raw.length <= 64);
        }
    }

    private static void feedInChunks(FrameParser p, byte[] all, Random r) {
        int i = 0;
        while (i < all.length) {
            int n = Math.min(all.length - i, 1 + r.nextInt(r.nextBoolean() ? 3 : 300));
            byte[] chunk = new byte[n];
            System.arraycopy(all, i, chunk, 0, n);
            p.feed(chunk, n);
            i += n;
        }
    }

    @Test
    public void randomFramesSurviveAnyChunking() {
        Random r = new Random(SEED);
        for (int round = 0; round < 200; round++) {
            List<Frame> sent = new ArrayList<>();
            ByteArrayOutputStream wire = new ByteArrayOutputStream();
            for (int i = 0; i < 20; i++) {
                Frame f = randomFrame(r);
                sent.add(f);
                byte[] e = f.encode();
                wire.write(e, 0, e.length);
            }
            Collector c = new Collector();
            feedInChunks(new FrameParser(c), wire.toByteArray(), r);
            assertEquals("round " + round, sent, c.frames);
            assertEquals(0, c.bad);
        }
    }

    @Test
    public void pureNoiseNeverCrashesAndAnythingDecodedIsConsistent() {
        Random r = new Random(SEED + 1);
        Collector c = new Collector();
        FrameParser p = new FrameParser(c);
        byte[] noise = new byte[2_000_000];
        r.nextBytes(noise);
        for (int i = 0; i < noise.length; i += 2) if (r.nextInt(8) == 0) noise[i] = (byte) 0x9F;
        feedInChunks(p, noise, r);
        // whatever noise happens to decode must re-encode and parse back to itself
        for (Frame f : c.frames) {
            Collector again = new Collector();
            byte[] e = f.encode();
            new FrameParser(again).feed(e, e.length);
            assertEquals(Collections.singletonList(f), again.frames);
        }
        // and the parser still works afterwards
        Frame real = Frame.of(0x21, 0x00, 0x01, 2, 0);
        byte[] e = real.encode();
        Collector after = new Collector();
        FrameParser p2 = new FrameParser(after);
        byte[] junk = {(byte) 0x9F, 0x02, 0x11, 0x22};
        p2.feed(junk, junk.length);
        p2.feed(e, e.length);
        assertEquals(Collections.singletonList(real), after.frames);
    }

    @Test
    public void framesAfterACorruptionAreRecovered() {
        Random r = new Random(SEED + 2);
        int lostTotal = 0, rounds = 500;
        for (int round = 0; round < rounds; round++) {
            List<byte[]> encoded = new ArrayList<>();
            List<Frame> sent = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                Frame f = randomFrame(r);
                sent.add(f);
                encoded.add(f.encode());
            }
            int victim = 2 + r.nextInt(6);
            byte[] v = encoded.get(victim);
            switch (r.nextInt(4)) {
                case 0: v[r.nextInt(v.length)] ^= (byte) (1 + r.nextInt(255)); break; // flip
                case 1: encoded.set(victim, java.util.Arrays.copyOf(v, Math.max(1, v.length - 1 - r.nextInt(v.length)))); break; // cut short
                case 2: v[v.length - 1] = 0x00; break; // lost end marker
                default: v[2 + r.nextInt(Math.max(1, v.length - 4))] = (byte) 0x9F; // stray DLE
            }
            ByteArrayOutputStream wire = new ByteArrayOutputStream();
            for (byte[] e : encoded) wire.write(e, 0, e.length);
            Collector c = new Collector();
            feedInChunks(new FrameParser(c), wire.toByteArray(), r);
            // everything before the corrupted frame, and from two frames after it, must come through
            for (int i = 0; i < victim; i++) assertTrue("round " + round + " frame " + i, c.frames.contains(sent.get(i)));
            for (int i = victim + 2; i < sent.size(); i++) assertTrue("round " + round + " frame " + i, c.frames.contains(sent.get(i)));
            if (!c.frames.contains(sent.get(victim + 1))) lostTotal++;
        }
        // the frame right after a corruption is usually saved too
        assertTrue("lost the following frame in " + lostTotal + " of " + rounds + " rounds", lostTotal < rounds / 4);
    }

    @Test
    public void endlessFrameIsDroppedAndParserRecovers() {
        Collector c = new Collector();
        FrameParser p = new FrameParser(c);
        byte[] start = {(byte) 0x9F, 0x02};
        p.feed(start, 2);
        byte[] filler = new byte[100_000];
        java.util.Arrays.fill(filler, (byte) 0x41);
        p.feed(filler, filler.length);
        assertTrue("oversized frame reported", c.bad >= 1);
        Frame real = Frame.of(0x21, 0x01, 0x00, 3);
        byte[] e = real.encode();
        p.feed(e, e.length);
        assertEquals(Collections.singletonList(real), c.frames);
    }

    @Test
    public void doubledStartMarkerStillParses() {
        Collector c = new Collector();
        FrameParser p = new FrameParser(c);
        Frame real = Frame.of(0x21, 0x00, 0x01, 6, 0);
        byte[] e = real.encode();
        byte[] withExtra = new byte[e.length + 1];
        withExtra[0] = (byte) 0x9F;
        System.arraycopy(e, 0, withExtra, 1, e.length);
        p.feed(withExtra, withExtra.length);
        assertEquals(Collections.singletonList(real), c.frames);
    }

    // ------------------------------------------------------------------ whole session under fire

    /** Minimal stereo: answers the handshake, then lets the test inject anything. */
    private static final class Stereo implements Runnable {
        final InputStream in;
        final OutputStream out;
        volatile boolean started;
        final List<Frame> got = new CopyOnWriteArrayList<>();

        Stereo(InputStream in, OutputStream out) {
            this.in = in;
            this.out = out;
        }

        synchronized void raw(byte[] b) throws IOException {
            out.write(b);
            out.flush();
        }

        void send(Frame f) throws IOException {
            raw(f.encode());
        }

        public void run() {
            FrameParser p = new FrameParser(new FrameParser.Callback() {
                public void onFrame(Frame f) {
                    got.add(f);
                    try {
                        answer(f);
                    } catch (IOException ignored) {
                    }
                }

                public void onBadFrame(String reason, byte[] raw) {
                    throw new AssertionError("the phone sent a bad frame: " + reason);
                }
            });
            byte[] buf = new byte[512];
            try {
                int n;
                while ((n = in.read(buf)) != -1) p.feed(buf, n);
            } catch (IOException ignored) {
            }
        }

        void answer(Frame f) throws IOException {
            if (f.id == 0x00) {
                if (f.type == 0x30) return;
                if (f.type == 0x01 && f.d0() == 0x80) { send(Frame.of(0x01, 0x01, 0xE0, 0x11)); return; }
                if (f.type == 0x02 && f.d0() == 0x80) { send(Frame.of(0x01, 0x02, 0xE0, 4, 1)); return; }
                send(Frame.of(0x01, f.type, 0xC0 + f.d0(), 1));
                if (f.type == 0x20) started = true;
                return;
            }
            if (f.id == 0x02 || f.id == 0x10) { send(Frame.of(f.id + 1, f.type, 0xE0 + (f.d0() - 0x80), 0, 7, 20, 0x81, 0x12)); return; }
            if (f.id == 0x04) { send(Frame.of(0x05, f.type, 0xC0, 1)); return; }
            if (f.id == 0x12 && f.d0() == 0x00) send(Frame.of(0x13, 0x00, 0xC0, 1));
        }
    }

    @Test
    public void sessionSurvivesEveryPacketTypeWithRandomContents() throws Exception {
        Random r = new Random(SEED + 3);
        PipedOutputStream phoneOut = new PipedOutputStream();
        PipedInputStream stereoIn = new PipedInputStream(phoneOut, 1 << 16);
        PipedOutputStream stereoOut = new PipedOutputStream();
        PipedInputStream phoneIn = new PipedInputStream(stereoOut, 1 << 20);
        Stereo stereo = new Stereo(stereoIn, stereoOut);
        Thread st = new Thread(stereo, "stereo");
        st.setDaemon(true);
        st.start();

        List<String> buttons = new CopyOnWriteArrayList<>();
        List<String> logs = new CopyOnWriteArrayList<>();
        CrpSession.Config cfg = new CrpSession.Config();
        cfg.startDelayMs = 5;
        cfg.keepAliveMs = 100;
        cfg.idleTimeoutMs = 20_000;
        CrpSession session = new CrpSession(phoneIn, phoneOut, new CrpSession.Listener() {
            public void onLog(String line) { logs.add(line); }
            public void onState(String s) { }
            public void onInfo(String k, String v) { }
            public void onButton(String name) { buttons.add(name); }
            public void onAppStart(String text) { buttons.add("APP:" + text); }
        }, cfg);
        AtomicReference<Throwable> ended = new AtomicReference<>();
        Thread runner = new Thread(() -> {
            try {
                session.run();
                ended.set(new AssertionError("session ended"));
            } catch (Throwable t) {
                ended.set(t);
            }
        }, "session");
        runner.setDaemon(true);
        runner.start();

        long until = System.currentTimeMillis() + 5000;
        while (!stereo.started && System.currentTimeMillis() < until) Thread.sleep(5);
        assertTrue("handshake", stereo.started);

        List<Integer> keys = new ArrayList<>(PacketNames.incomingKeys());
        Collections.sort(keys);
        int disconnect = PacketNames.key(0x21, 0xF0, 0x00);
        int sent = 0;
        for (int round = 0; round < 25; round++) {
            for (int key : keys) {
                if (key == disconnect) continue; // that one is supposed to end the session
                int len = r.nextInt(40);
                byte[] payload = new byte[len];
                r.nextBytes(payload);
                stereo.send(Frame.of((key >> 16) & 0xFF, (key >> 8) & 0xFF, key & 0xFF, payload));
                sent++;
                if (r.nextInt(10) == 0) {
                    byte[] junk = new byte[1 + r.nextInt(50)];
                    r.nextBytes(junk);
                    stereo.raw(junk);
                }
            }
        }
        // a real button after all that must still arrive
        stereo.send(Frame.of(0x21, 0x00, 0x01, 2, 0));
        until = System.currentTimeMillis() + 5000;
        while (!buttons.contains("NAVI") && System.currentTimeMillis() < until) Thread.sleep(10);
        assertTrue("NAVI after " + sent + " random packets; ended=" + ended.get(), buttons.contains("NAVI"));
        assertEquals("session still running", null, ended.get());
        assertTrue(session.isStarted());
        for (String l : logs) assertTrue(l, !l.startsWith("Error handling"));

        // keep-alives still flowing
        int before = 0;
        for (Frame f : stereo.got) if (f.id == 0x12 && f.d0() == 0x00) before++;
        Thread.sleep(350);
        int after = 0;
        for (Frame f : stereo.got) if (f.id == 0x12 && f.d0() == 0x00) after++;
        assertTrue("keep-alives continue (" + before + " -> " + after + ")", after > before);
        session.close();
    }
}
