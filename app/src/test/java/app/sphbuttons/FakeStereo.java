package app.sphbuttons;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.sphbuttons.crp.Frame;
import app.sphbuttons.crp.FrameParser;

/** A pretend SPH-10BT that answers the phone the way Smart Sync's code expects (protocol 4.1). */
class FakeStereo implements Runnable {
    final InputStream in;
    final OutputStream out;
    final List<Frame> received = Collections.synchronizedList(new ArrayList<>());
    volatile boolean sessionStarted;
    volatile int source = 7;

    FakeStereo(InputStream fromPhone, OutputStream toPhone) {
        in = fromPhone;
        out = toPhone;
    }

    synchronized void send(Frame f) throws IOException {
        out.write(f.encode());
        out.flush();
    }

    List<Frame> snapshot() {
        synchronized (received) {
            return new ArrayList<>(received);
        }
    }

    boolean saw(int id, int type, int d0) {
        for (Frame f : snapshot()) if (f.id == id && f.type == type && f.d0() == d0) return true;
        return false;
    }

    public void run() {
        FrameParser p = new FrameParser(new FrameParser.Callback() {
            public void onFrame(Frame f) {
                received.add(f);
                try {
                    answer(f);
                } catch (IOException ignored) {
                }
            }

            public void onBadFrame(String reason, byte[] raw) {
                throw new AssertionError("phone sent a bad frame: " + reason);
            }
        });
        byte[] buf = new byte[256];
        try {
            int n;
            while ((n = in.read(buf)) != -1) p.feed(buf, n);
        } catch (IOException ignored) {
        }
    }

    void answer(Frame f) throws IOException {
        int id = f.id, type = f.type, d0 = f.d0();
        if (id == 0x00) {
            if (type == 0x30) return;
            if (type == 0x01 && d0 == 0x80) { send(Frame.of(0x01, 0x01, 0xE0, 0x11)); return; }
            if (type == 0x02 && d0 == 0x80) { send(Frame.of(0x01, 0x02, 0xE0, 4, 1)); return; }
            send(Frame.of(0x01, type, 0xC0 + d0, 1));
            if (type == 0x20) sessionStarted = true;
            return;
        }
        if (id == 0x02 && type == 0x00 && d0 == 0x80) { send(Frame.of(0x03, 0x00, 0xE0, 0, 1, 24, 0x81, 0x12, 0, 0)); return; }
        if (id == 0x10 && type == 0x00 && d0 == 0x80) { send(Frame.of(0x11, 0x00, 0xE0, 1, source, 0)); return; }
        if (id == 0x02 && type == 0x01 && d0 == 0x80) {
            byte[] name = "SPH-10BT".getBytes("US-ASCII");
            byte[] p = new byte[2 + name.length + 1];
            p[0] = 1;
            p[1] = 0;
            System.arraycopy(name, 0, p, 2, name.length);
            send(Frame.of(0x03, 0x01, 0xE0, p));
            return;
        }
        if (id == 0x02 && type == 0x01) { send(Frame.of(0x03, 0x01, 0xE0 + (d0 - 0x80), 1, 2, 3, 4, 5, 6)); return; }
        if (id == 0x04) { send(Frame.of(0x05, type, 0xC0, 1)); return; }
        if (id == 0x12 && d0 == 0x00) { send(Frame.of(0x13, 0x00, 0xC0, 1)); return; }
        if (id == 0x20 && type == 0x00 && d0 == 0x01) { // source switch
            source = f.u(1);
            send(Frame.of(0x11, 0x00, 0x00, 1, source, 0));
            return;
        }
        if (id == 0x20 && type == 0x00 && d0 == 0x03) { // reading start/finish
            source = f.u(1) == 1 ? 15 : 7;
            send(Frame.of(0x11, 0x00, 0x00, 1, source, 0));
        }
    }

    /** A button press as the stereo sends it. */
    void press(int code, boolean longPress) throws IOException {
        send(Frame.of(0x21, 0x00, 0x01, code, longPress ? 1 : 0));
    }
}
