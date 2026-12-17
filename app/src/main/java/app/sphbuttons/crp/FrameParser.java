package app.sphbuttons.crp;

import java.io.ByteArrayOutputStream;

/** Turns a stream of bytes from the stereo into frames. Bad frames are reported and skipped. */
public final class FrameParser {
    public interface Callback {
        void onFrame(Frame frame);

        void onBadFrame(String reason, byte[] raw);
    }

    private enum Phase { WAIT_DLE, WAIT_STX, BODY }

    /** Longer than any real packet (Smart Sync reads into 1 KB); a frame that never ends is dropped here. */
    static final int MAX_BODY = 4096;

    private final Callback callback;
    private Phase phase = Phase.WAIT_DLE;
    private boolean escaped;
    private final ByteArrayOutputStream body = new ByteArrayOutputStream();
    private final ByteArrayOutputStream raw = new ByteArrayOutputStream();

    public FrameParser(Callback callback) {
        this.callback = callback;
    }

    public void feed(byte[] buf, int len) {
        for (int i = 0; i < len; i++) feed(buf[i] & 0xFF);
    }

    public void feed(int b) {
        raw.write(b);
        switch (phase) {
            case WAIT_DLE:
                if (b == Frame.DLE) {
                    phase = Phase.WAIT_STX;
                } else {
                    raw.reset(); // noise between frames
                }
                return;
            case WAIT_STX:
                if (b == Frame.DLE) {
                    raw.reset(); // a repeated DLE: the newest one may start the frame
                    raw.write(b);
                    return;
                }
                if (b == Frame.STX) {
                    phase = Phase.BODY;
                    body.reset();
                    escaped = false;
                } else {
                    fail("expected STX after DLE");
                }
                return;
            case BODY:
                if (body.size() > MAX_BODY) {
                    fail("frame longer than " + MAX_BODY + " bytes");
                    if (b == Frame.DLE) feed(b); // it may be the start of the next frame
                    return;
                }
                if (!escaped) {
                    if (b == Frame.DLE) {
                        escaped = true;
                    } else {
                        body.write(b);
                    }
                    return;
                }
                escaped = false;
                if (b == Frame.DLE) {
                    body.write(b); // doubled 0x9F = literal 0x9F
                } else if (b == Frame.ETX) {
                    finish();
                } else if (b == Frame.STX) {
                    // a new frame started before this one ended: drop the old one
                    report("frame restarted before ETX", raw.toByteArray());
                    raw.reset();
                    raw.write(Frame.DLE);
                    raw.write(Frame.STX);
                    body.reset();
                } else {
                    fail("expected ETX or escaped DLE");
                }
        }
    }

    private void finish() {
        byte[] b = body.toByteArray();
        byte[] r = raw.toByteArray();
        reset();
        if (b.length < 4) {
            report("frame too short", r);
            return;
        }
        int id = b[0] & 0xFF;
        int type = b[1] & 0xFF;
        byte[] data = new byte[b.length - 3];
        System.arraycopy(b, 2, data, 0, data.length);
        int sum = b[b.length - 1] & 0xFF;
        int expected = Frame.checksum(id, type, data);
        if (sum != expected) {
            report(String.format("checksum %02X, expected %02X", sum, expected), r);
            return;
        }
        callback.onFrame(new Frame(id, type, data));
    }

    private void fail(String reason) {
        byte[] r = raw.toByteArray();
        reset();
        report(reason, r);
    }

    /** Reports a dropped frame with at most its first 64 bytes, so junk can't flood the log. */
    private void report(String reason, byte[] raw) {
        callback.onBadFrame(reason, raw.length > 64 ? java.util.Arrays.copyOf(raw, 64) : raw);
    }

    private void reset() {
        phase = Phase.WAIT_DLE;
        escaped = false;
        body.reset();
        raw.reset();
    }
}
