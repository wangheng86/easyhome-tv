package com.aiyakuaile.easyhome;

public final class TemporalLayersTest {
    public static void main(String[] args) {
        byte[] sample = {0,0,0,1, 78,1, 22, 0,0,1, 2,1};
        for (int id = 0; id <= 4; id++) {
            sample[11] = (byte)(id + 1);
            if (TemporalLayers.temporalId(sample, 12) != id
                    || TemporalLayers.temporalId(sample, 11) != -1) throw new AssertionError();
        }
        int full = 0, half = 0;
        for (int id : new int[]{0,0,1,2,3,4,4,3,4,4,2,3,4,4,3,4,4}) {
            if (TemporalLayers.keep(id, false)) full++;
            if (TemporalLayers.keep(id, true)) half++;
        }
        if (full != 5 || half != 3 || TemporalLayers.overloaded(230,10)
                || !TemporalLayers.overloaded(228,12) || !TemporalLayers.overloaded(114,6)
                || TemporalLayers.overloaded(0,5)) throw new AssertionError();
        System.out.println("OK temporal layers and drop threshold");
    }
}
