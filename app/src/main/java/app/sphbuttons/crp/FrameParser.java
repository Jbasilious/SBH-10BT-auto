package app.sphbuttons.crp;

import java.io.ByteArrayOutputStream;

/** Turns a stream of bytes from the stereo into frames. Bad frames are reported and skipped. */
public final class FrameParser {
    public interface Callback {
        void onFrame(Frame frame);

        void onBadFrame(String reason, byte[] raw);
    }

    private enum Phase { WAIT_DLE, WAIT_STX, BODY }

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
                if (b == Frame.STX) {
                    phase = Phase.BODY;
                    body.reset();
                    escaped = false;
                } else {
                    fail("expected STX after DLE");
                }
                return;
            case BODY:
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
                    callback.onBadFrame("frame restarted before ETX", raw.toByteArray());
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
            callback.onBadFrame("frame too short", r);
            return;
        }
        int id = b[0] & 0xFF;
        int type = b[1] & 0xFF;
        byte[] data = new byte[b.length - 3];
        System.arraycopy(b, 2, data, 0, data.length);
        int sum = b[b.length - 1] & 0xFF;
        int expected = Frame.checksum(id, type, data);
        if (sum != expected) {
            callback.onBadFrame(String.format("checksum %02X, expected %02X", sum, expected), r);
            return;
        }
        callback.onFrame(new Frame(id, type, data));
    }

    private void fail(String reason) {
        byte[] r = raw.toByteArray();
        reset();
        callback.onBadFrame(reason, r);
    }

    private void reset() {
        phase = Phase.WAIT_DLE;
        escaped = false;
        body.reset();
        raw.reset();
    }
}
