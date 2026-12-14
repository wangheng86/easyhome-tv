package com.aiyakuaile.easyhome;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import java.util.*;

// Private IPC. The default process is the only owner of both preference files
// and of the pending Tencent card. The UI can disappear between two events.
public final class Timeline extends ContentProvider {
    private static final Uri URI = Uri.parse("content://com.aiyakuaile.easyhome.timeline");
    private static Bundle request(Context c, String op, String key) {
        return c.getContentResolver().call(URI, op, key, null);
    }
    static List<History.Item> resume(Context c) {
        return History.parse(request(c, "resume", null).getString("items", "[]"));
    }
    static List<History.Item> read(Context c) {
        return History.parse(request(c, "read", null).getString("items", "[]"));
    }
    static void pending(Context c, History.Item item) {
        request(c, "pending", item != null && History.QQ.equals(item.app) ? item.key : null);
    }
    static void remove(Context c, History.Item item) {
        request(c, "remove", item.key);
    }
    static void sync(Context c) {
        request(c, "sync", null);
    }
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String key, Bundle extras) {
        Context c = getContext();
        Bundle result = new Bundle();
        switch (method) {
            case "resume":
                History.pending(null);
                // fall through to return the same snapshot in this binder call
            case "read":
                result.putString("items", History.records(c));
                break;
            case "pending":
                History.pending(key);
                break;
            case "remove":
                History.remove(c, key);
                break;
            case "sync":
                History.watchNext(c);
                break;
            default:
                throw new IllegalArgumentException(method);
        }
        return result;
    }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        throw new UnsupportedOperationException();
    }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) {
        throw new UnsupportedOperationException();
    }
}
