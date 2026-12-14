package com.aiyakuaile.easyhome;

/** The macOS 240 Hz assets use five nested HEVC temporal layers. */
final class TemporalLayers {
    static int temporalId(byte[] data, int length) {
        // Mp4Extractor converts length-prefixed NALs to Annex B. Ignore AUD, SEI and parameter sets.
        for (int i = 0; i + 5 <= length; i++) {
            if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1
                    && (data[i + 3] & 0x7e) < 64)
                return (data[i + 4] & 7) - 1;
        }
        return -1;
    }

    static boolean keep(int id, boolean halfRate) {
        return id >= 0 && id <= (halfRate ? 1 : 2);
    }

    static boolean overloaded(int rendered, int dropped) {
        // Ignore small startup bursts. Require at least 5% loss in a four-second window.
        return dropped >= 6 && dropped * 20 >= rendered + dropped;
    }
}
