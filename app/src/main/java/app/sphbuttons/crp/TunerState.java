package app.sphbuttons.crp;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * The stereo's radio tuner: frequency, band, station name and radio text, signal level. The stereo
 * sends these while its source is the radio (Smart Sync's DeviceRadioInfo, DeviceAudioInfo and
 * TunerStatus handlers). Tuning is done with the stereo's own keys (device control commands).
 */
public final class TunerState {
    public volatile long frequency = -1;   // kHz
    public volatile long minFrequency, maxFrequency;
    public volatile int unit = -1;         // 0 kHz, 1 MHz (1 decimal), 2 MHz (2 decimals)
    public volatile int band = -1;
    public volatile int pi;                // RDS programme identification
    public volatile String station = "";   // RDS programme service name
    public volatile String pty = "";       // RDS programme type
    public volatile String artist = "", title = "";
    public volatile int signal = -1, maxSignal = -1;
    public volatile boolean presetKeys;    // the stereo has preset keys 1-6 (device spec byte 8 bit 0)

    /**
     * Device control commands (CarDeviceControlCommand) Smart Sync uses for the radio: band = BAND_ESC,
     * preset up/down = CROSS_UP/DOWN, tune up/down one step = CROSS_RIGHT/LEFT, seek = SEEK_UP.
     */
    public static final int BAND = 0, PRESET_UP = 2, PRESET_DOWN = 3, MANUAL_UP = 4, MANUAL_DOWN = 5,
            VOLUME_UP = 6, VOLUME_DOWN = 7, MUTE = 14, ATT = 16, SEEK_UP = 128;

    /** Preset key n (1-6). */
    public static int presetKey(int n) {
        return 63 + n;
    }

    public boolean known() {
        return frequency >= 0;
    }

    /** "98.1 MHz", "1020 kHz". */
    public String frequencyText() {
        if (frequency < 0) return "";
        if (unit == 1 || unit == 2) {
            int decimals = unit == 2 ? 2 : 1;
            double mhz = frequency / 1000.0;
            return String.format(java.util.Locale.US, "%." + decimals + "f MHz", mhz);
        }
        return frequency + " kHz";
    }

    public static String bandName(int code) {
        switch (code) {
            case 1: return "FM1";
            case 2: return "FM2";
            case 3: return "FM3";
            case 9: return "AM1";
            case 10: return "AM2";
            case 11: return "AM";
            case 12: return "MW";
            case 13: return "LW";
            case 14: return "SW1";
            case 15: return "SW2";
            default: return "";
        }
    }

    void parseSpec(byte[] d) {
        if (d.length > 8) presetKeys = (d[8] & 1) == 1;
    }

    /** Handles radio packets from the stereo. Returns true if handled. */
    boolean handle(Frame f) {
        byte[] d = f.data;
        if (f.id == 0x31 && f.type == 0x00 && f.d0() == 0x20) {          // DEVICE_RADIO_INFO_NOTIFICATION
            if (d.length < 19) return true;
            minFrequency = u32(d, 1);
            maxFrequency = u32(d, 5);
            frequency = u32(d, 9);
            unit = d[13] & 0xFF;
            int newBand = d[14] & 0xFF;
            int newPi = ((d[15] & 0xFF) << 8) | (d[16] & 0xFF);
            if (newBand != band || newPi != pi) {
                // another station: its name and text arrive separately
                station = "";
                pty = "";
                artist = "";
                title = "";
            }
            band = newBand;
            pi = newPi;
            return true;
        }
        if (f.id == 0x31 && f.type == 0x00 && f.d0() == 0x00) {          // DEVICE_AUDIO_INFO_NOTIFICATION
            if (d.length < 4 || (d[1] & 0xFF) != CrpSession.SOURCE_RADIO) return false;
            String text = text(d, 3);
            switch (d[2] & 0xFF) {
                case 0: station = text; break;
                case 1: pty = text; break;
                case 2: artist = text; break;
                case 3: title = text; break;
                default: break;
            }
            return true;
        }
        if (f.id == 0x11 && f.type == 0x01 && f.d0() == 0x00) {          // TUNER_STATUS_NOTIFICATION
            if (d.length >= 3 && (d[1] & 0xFF) == CrpSession.SOURCE_RADIO) {
                signal = (d[2] >> 4) & 0x0F;
                maxSignal = d[2] & 0x0F;
            }
            return true;
        }
        return false;
    }

    static long u32(byte[] d, int at) {
        return ((long) (d[at] & 0xFF) << 24) | ((d[at + 1] & 0xFF) << 16) | ((d[at + 2] & 0xFF) << 8) | (d[at + 3] & 0xFF);
    }

    /** Text with a charset byte first (0 UTF-8, 1 ASCII, 2 Latin-1, 3 UTF-16BE), ended by a zero. */
    static String text(byte[] d, int at) {
        if (at >= d.length) return "";
        int cs = d[at] & 0xFF;
        int start = at + 1;
        int end = start;
        if (cs == 3) {
            while (end + 1 < d.length && !(d[end] == 0 && d[end + 1] == 0)) end += 2;
        } else {
            while (end < d.length && d[end] != 0) end++;
        }
        Charset c = cs == 1 ? StandardCharsets.US_ASCII : cs == 2 || cs == 5 || cs == 6 ? StandardCharsets.ISO_8859_1
                : cs == 3 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8;
        return new String(d, start, Math.max(0, end - start), c).trim();
    }
}
