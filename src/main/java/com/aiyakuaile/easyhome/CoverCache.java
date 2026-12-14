package com.aiyakuaile.easyhome;

import java.io.*;
import java.util.Arrays;
import java.util.Comparator;

// This directory belongs exclusively to the UI process. Never trim preferences,
// bundled video assets, or other caches managed by Android.
final class CoverCache {
    static final int LIMIT = 2 * 1024 * 1024;
    static final int MAX_FILE = 256 * 1024;
    static final long RESERVE = 512L * 1024 * 1024;
    static final long TTL = 24 * 60 * 60 * 1000L;
    private static final int COUNT = 10;

    static synchronized void clean(File dir) {
        if (dir.isDirectory()) trim(dir, dir.getUsableSpace(), 0, System.currentTimeMillis());
    }

    // Reserve room for the temporary file before writing. A failed deletion
    // must not allow a new write above either budget.
    static boolean trim(File dir, long free, int incoming, long now) {
        File[] entries = dir.listFiles();
        if (entries == null) return false;
        boolean low = free < RESERVE + incoming;
        Arrays.sort(entries, Comparator.comparingLong(File::lastModified).reversed());
        int count = incoming > 0 ? 1 : 0;
        long bytes = incoming;
        boolean ok = true;
        for (File file : entries) {
            long length = file.length();
            long age = now - file.lastModified();
            if (low || file.getName().equals("pending") || age < 0 || age >= TTL
                    || length == 0 || length > MAX_FILE || bytes + length > LIMIT || count >= COUNT) {
                if (!file.isFile() || !file.delete()) ok = false;
            } else {
                count++;
                bytes += length;
            }
        }
        return ok && !low;
    }

    static synchronized void put(File file, byte[] jpg) {
        File dir = file.getParentFile();
        if (dir == null || jpg.length == 0 || jpg.length > MAX_FILE) return;
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) return;
        if (!trim(dir, dir.getUsableSpace(), jpg.length, System.currentTimeMillis())) return;
        File tmp = new File(dir, "pending");
        try {
            try (FileOutputStream stream = new FileOutputStream(tmp)) {
                stream.write(jpg);
            }
            if (!tmp.renameTo(file)) tmp.delete();
        } catch (IOException ignored) {
            tmp.delete();
        }
    }
}
