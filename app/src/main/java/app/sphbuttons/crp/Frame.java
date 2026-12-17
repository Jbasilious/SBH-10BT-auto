package app.sphbuttons.crp;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * One packet of the stereo's protocol.
 *
 * On the wire: 9F 02 [escaped: ID TYPE DATA... CHECKSUM] 9F 03
 * - Any 0x9F byte inside the brackets is sent twice.
 * - CHECKSUM = ID xor TYPE xor every DATA byte.
 * - DATA[0] ("D0") is a sub-type that, with ID and TYPE, names the packet.
 */
public final class Frame {
    public static final int DLE = 0x9F;
    public static final int STX = 0x02;
    public static final int ETX = 0x03;

    public final int id;
    public final int type;
    public final byte[] data;

    public Frame(int id, int type, byte[] data) {
        if (data == null || data.length < 1) throw new IllegalArgumentException("data must hold at least D0");
        this.id = id & 0xFF;
        this.type = type & 0xFF;
        this.data = data.clone();
    }

    /** Builds a frame whose DATA is D0 followed by the given payload bytes. */
    public static Frame of(int id, int type, int d0, int... payload) {
        byte[] d = new byte[1 + payload.length];
        d[0] = (byte) d0;
        for (int i = 0; i < payload.length; i++) d[i + 1] = (byte) payload[i];
        return new Frame(id, type, d);
    }

    public static Frame of(int id, int type, int d0, byte[] payload) {
        byte[] d = new byte[1 + payload.length];
        d[0] = (byte) d0;
        System.arraycopy(payload, 0, d, 1, payload.length);
        return new Frame(id, type, d);
    }

    public int d0() {
        return data[0] & 0xFF;
    }

    /** Unsigned byte of DATA at index i, or -1 if the packet is shorter. */
    public int u(int i) {
        return i < data.length ? data[i] & 0xFF : -1;
    }

    public int key() {
        return PacketNames.key(id, type, d0());
    }

    public static int checksum(int id, int type, byte[] data) {
        int c = (id ^ type) & 0xFF;
        for (byte b : data) c ^= (b & 0xFF);
        return c;
    }

    public byte[] encode() {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(id);
        body.write(type);
        body.write(data, 0, data.length);
        body.write(checksum(id, type, data));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(DLE);
        out.write(STX);
        for (byte b : body.toByteArray()) {
            int v = b & 0xFF;
            if (v == DLE) out.write(DLE);
            out.write(v);
        }
        out.write(DLE);
        out.write(ETX);
        return out.toByteArray();
    }

    public static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(String.format("%02X", x & 0xFF));
        }
        return sb.toString();
    }

    public String describe(boolean incoming) {
        String name = incoming ? PacketNames.incoming(id, type, d0()) : PacketNames.outgoing(id, type, d0());
        return String.format("%s %02X %02X [%s]", name, id, type, hex(data));
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Frame)) return false;
        Frame f = (Frame) o;
        return f.id == id && f.type == type && Arrays.equals(f.data, data);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * id + type) + Arrays.hashCode(data);
    }

    @Override
    public String toString() {
        return String.format("%02X %02X [%s]", id, type, hex(data));
    }
}
