package com.aiyakuaile.easyhome;

import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;

public final class CoverCacheTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("cover-test").toFile();
        File d = new File(root, "covers");
        check(d.mkdir());
        File history = new File(root, "history");
        check(history.createNewFile());
        for (int i = 0; i < 14; i++)
            CoverCache.put(new File(d, "cover" + i), new byte[100]);
        check(d.list().length == 10);
        File tmp = new File(d, "pending");
        File old = new File(d, "old");
        Files.write(tmp.toPath(), new byte[80]);
        Files.write(old.toPath(), new byte[60]);
        long now = System.currentTimeMillis();
        check(old.setLastModified(now - CoverCache.TTL));
        CoverCache.clean(d);
        check(!tmp.exists() && !old.exists());
        for (int i = 0; i < 12; i++) {
            CoverCache.put(new File(d, "large" + i), new byte[CoverCache.MAX_FILE]);
            check(Arrays.stream(d.listFiles()).mapToLong(File::length).sum() <= CoverCache.LIMIT);
            check(d.list().length <= 10);
        }
        File big = new File(d, "big");
        CoverCache.put(big, new byte[CoverCache.MAX_FILE + 1]);
        check(!big.exists());
        check(!CoverCache.trim(d, CoverCache.RESERVE - 1, 0, System.currentTimeMillis()));
        check(d.list().length == 0 && history.exists());
        check(!CoverCache.trim(d, CoverCache.RESERVE, 128, System.currentTimeMillis()));
        check(d.delete() && history.delete() && root.delete());
        System.out.println("CoverCache OK");
    }
}
