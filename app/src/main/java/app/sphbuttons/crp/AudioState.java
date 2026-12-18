package app.sphbuttons.crp;

/**
 * The stereo's sound settings (equalizer, fader/balance, subwoofer, bass boost, loudness, sound
 * retriever), as read from Smart Sync's packet handlers. Which settings exist comes from the device
 * spec; whether they can be changed right now comes from the device status ("audio menu" open to
 * the phone) and the audio setting status.
 */
public final class AudioState {
    // ---- what the stereo has (device spec)
    public volatile boolean audioMenu;          // spec byte 12 bit 1
    public volatile boolean hasEq, hasFader, hasBalance, hasSubwoofer;
    public volatile boolean hasBassBoost, hasLoudness, hasSoundRetriever;
    public volatile int presetVariation;        // spec byte 18 bits 1-2: 0 other, 1 Brazil, 2 India

    /** Sound FX (smartphone receivers such as the SPH-10BT): spec byte 13 bit 3. Smart Sync changes the EQ this way. */
    public volatile boolean soundFx;

    // ---- whether the phone may change sound now (device status byte 16 bit 1)
    public volatile boolean enabled;
    /** Sound FX open now (device status byte 17 bit 3, protocol 4). */
    public volatile boolean soundFxEnabled;

    /**
     * The equalizer can be used: the stereo lists it, and either its sound menu or Sound FX is open.
     * Smart Sync's Sound FX path (the SPH-10BT's) checks only the audio setting status, not the menu.
     */
    public boolean eqUsable() {
        return usable() && eqOpen();
    }

    /** Sound can be changed from the phone: the stereo's sound menu or Sound FX (the SPH-10BT's way). */
    public boolean usable() {
        return enabled || soundFxEnabled || soundFx;
    }

    // ---- audio setting status: which settings are open right now (bits as in the spec bytes 14 and 15)
    volatile int statusA, statusB;
    volatile boolean statusKnown;

    public boolean eqOpen() { return hasEq && (!statusKnown || bit((byte) statusA, 0)); }
    public boolean faderOpen() { return hasFader && (!statusKnown || bit((byte) statusA, 1)); }
    public boolean balanceOpen() { return hasBalance && (!statusKnown || bit((byte) statusA, 2)); }
    public boolean subwooferOpen() { return hasSubwoofer && (!statusKnown || bit((byte) statusA, 3)); }
    public boolean bassBoostOpen() { return hasBassBoost && (!statusKnown || bit((byte) statusB, 4)); }
    public boolean loudnessOpen() { return hasLoudness && (!statusKnown || bit((byte) statusB, 5)); }
    public boolean soundRetrieverOpen() { return hasSoundRetriever; }

    // ---- current values; -1 / null when not received yet
    public volatile int eqType = -1;
    public volatile int eqMin = -6, eqMax = 6;
    public volatile int[] eqBands;              // 13 values, signed
    public volatile int fader = Integer.MIN_VALUE, faderMin = -15, faderMax = 15;
    public volatile int balance = Integer.MIN_VALUE, balanceMin = -15, balanceMax = 15;
    public volatile int subwoofer = -1;         // 0 off, 1 on
    public volatile int bassBoost = -1, bassMin = 0, bassMax = 6;
    public volatile int loudness = -1;          // 0 off, 1 low, 2 mid, 3 high
    public volatile int soundRetriever = -1;    // 0 off, 1 mode 1, 2 mode 2

    /** Equalizer codes (AudioSettingEqualizerType). */
    public static final int EQ_SUPER_BASS = 0, EQ_POWERFUL = 1, EQ_NATURAL = 2, EQ_VOCAL = 3, EQ_FLAT = 10,
            EQ_CUSTOM1 = 11, EQ_CUSTOM2 = 12, EQ_VIVID = 15, EQ_DYNAMIC = 16;

    /** The presets this stereo offers, in Smart Sync's order for its region variant. */
    public int[] presets() {
        switch (presetVariation) {
            case 1: return new int[]{5, 6, 7, 18, 8, 17, 9, EQ_CUSTOM1, EQ_FLAT};              // Brazil
            case 2: return new int[]{EQ_SUPER_BASS, EQ_POWERFUL, EQ_DYNAMIC, 4, EQ_VOCAL, EQ_VIVID,
                    EQ_CUSTOM1, EQ_CUSTOM2, EQ_FLAT};                                          // India
            default: return new int[]{EQ_SUPER_BASS, EQ_POWERFUL, EQ_DYNAMIC, EQ_NATURAL, EQ_VOCAL, EQ_VIVID,
                    EQ_CUSTOM1, EQ_CUSTOM2, EQ_FLAT};
        }
    }

    public static String eqName(int code) {
        switch (code) {
            case 0: return "Super bass";
            case 1: return "Powerful";
            case 2: return "Natural";
            case 3: return "Vocal";
            case 4: return "Todoroki";
            case 5: return "Pop rock";
            case 6: return "Electronica";
            case 7: return "Samba";
            case 8: return "Sertanejo";
            case 9: return "Pro";
            case 10: return "Flat";
            case 11: return "Custom 1";
            case 12: return "Custom 2";
            case 13: return "Clear";
            case 14: return "Special";
            case 15: return "Vivid";
            case 16: return "Dynamic";
            case 17: return "Jazz";
            case 18: return "Forró";
            default: return "EQ " + code;
        }
    }

    /** Band centre frequencies of Pioneer's 13-band equalizer (labels only). */
    public static final String[] BANDS = {"50", "80", "125", "200", "315", "500", "800", "1.25k", "2k", "3.15k", "5k", "8k", "12.5k"};

    public static boolean isCustom(int eq) {
        return eq == EQ_CUSTOM1 || eq == EQ_CUSTOM2;
    }

    public boolean anySupported() {
        return hasEq || hasFader || hasBalance || hasSubwoofer || hasBassBoost || hasLoudness || hasSoundRetriever;
    }

    // ---------------------------------------------------------------- parsing

    void parseSpec(byte[] d) {
        if (d.length > 12) audioMenu = bit(d[12], 1);
        if (d.length > 14) {
            hasEq = bit(d[14], 0);
            hasFader = bit(d[14], 1);
            hasBalance = bit(d[14], 2);
            hasSubwoofer = bit(d[14], 3);
        }
        if (d.length > 15) {
            hasBassBoost = bit(d[15], 4);
            hasLoudness = bit(d[15], 5);
        }
        if (d.length > 16) hasSoundRetriever = bit(d[16], 3);
        if (d.length > 13) soundFx = bit(d[13], 3);
        if (d.length > 18) presetVariation = ((d[18] & 0xFF) >> 1) & 0x03;
    }

    /** Device status byte 16 bit 1: the phone may read and change sound settings now. Returns true if that changed. */
    boolean parseStatus(byte[] d) {
        boolean now = audioMenu && d.length > 16 && bit(d[16], 1);
        boolean fx = soundFx && d.length > 17 && bit(d[17], 3);
        boolean changed = now != enabled || fx != soundFxEnabled;
        enabled = now;
        soundFxEnabled = fx;
        return changed;
    }

    /** Handles a sound setting packet from the stereo (35 01 xx replies and notifications). Returns true if handled. */
    boolean handle(Frame f) {
        if (f.id == 0x11 && f.type == 0x02 && (f.d0() == 0x01 || f.d0() == 0xE1)) {
            // AUDIO_SETTING_STATUS: which settings are open to the phone right now
            if (f.data.length >= 3) {
                statusA = f.data[1] & 0xFF;
                statusB = f.data[2] & 0xFF;
                statusKnown = true;
            }
            return true;
        }
        if (f.id != 0x35 || f.type != 0x01) return false;
        int kind = f.d0() & 0xE0;
        if (kind != 0x00 && kind != 0xE0) return false;                  // 0x20: custom EQ notification, not handled
        byte[] d = f.data;
        switch (f.d0() & 0x1F) {
            case 0x00:                                                     // EQUALIZER_SETTING_INFO
                if (d.length < 18) return true;
                eqType = d[1] & 0xFF;
                eqMin = d[3];
                eqMax = d[4];
                int[] b = new int[13];
                for (int i = 0; i < 13; i++) b[i] = d[5 + i];
                eqBands = b;
                return true;
            case 0x01:                                                     // FADER_BALANCE_SETTING_INFO
                if (d.length < 7) return true;
                faderMin = d[1];
                faderMax = d[2];
                balanceMin = d[3];
                balanceMax = d[4];
                fader = d[5];
                balance = d[6];
                return true;
            case 0x02:                                                     // SUBWOOFER_SETTING_INFO
                if (d.length >= 2) subwoofer = d[1] & 0xFF;
                return true;
            case 0x09:                                                     // BASS_BOOSTER_LEVEL_SETTING_INFO
                if (d.length < 5) return true;
                bassMax = d[1] & 0xFF;
                bassMin = d[2] & 0xFF;
                bassBoost = d[4] & 0xFF;
                return true;
            case 0x0A:                                                     // LOUDNESS_SETTING_INFO
                if (d.length >= 2) loudness = d[1] & 0xFF;
                return true;
            case 0x12:                                                     // SOUND_RETRIEVER_SETTING_INFO
                if (d.length >= 2) soundRetriever = d[1] & 0xFF;
                return true;
            default:
                return false;
        }
    }

    private static boolean bit(byte b, int n) {
        return ((b >> n) & 1) == 1;
    }
}
