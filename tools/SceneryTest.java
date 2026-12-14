package com.aiyakuaile.easyhome;

import java.util.*;
import com.aiyakuaile.easyhome.Scenery.Source;

public final class SceneryTest {
    public static void main(String[] args) {
        EnumSet<Source> all = EnumSet.allOf(Source.class);
        List<Scenery> films = Scenery.shuffle(all, null);
        if (films.size() != 156) throw new AssertionError("Unexpected catalog size");
        Set<String> urls = new HashSet<>();
        if (Scenery.shuffle(EnumSet.of(Source.MAC), null).size() != 42) throw new AssertionError();
        for (Scenery film : films) {
            if (!film.url.startsWith("https://") || !urls.add(film.url)) throw new AssertionError();
        }
        for (int mask = 0; mask < (1 << all.size()); mask++) {
            EnumSet<Source> enabled = EnumSet.noneOf(Source.class);
            for (Source source : all)
                if ((mask & (1 << source.ordinal())) != 0) enabled.add(source);
            List<Scenery> expected = new ArrayList<>(films);
            expected.removeIf(f -> !enabled.contains(f.source));
            Scenery previous = null;
            for (int i = 0; i < 50; i++) {
                List<Scenery> order = Scenery.shuffle(enabled, previous);
                if (order.size() != expected.size() || !order.containsAll(expected)
                    || (order.size() > 1 && order.get(0) == previous)) throw new AssertionError();
                if (!order.isEmpty()) previous = order.get(0);
            }
        }
        System.out.println("OK " + urls.size() + " films");
    }
}
