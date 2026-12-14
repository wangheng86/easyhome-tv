package com.aiyakuaile.easybridge;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

// Keep all preference access and receiver state in the listener process.
public final class Status extends ContentProvider {
    static final Uri URI=Uri.parse("content://com.aiyakuaile.easybridge.status");
    public boolean onCreate() { return true; }
    @Override public Bundle call(String method,String arg,Bundle extras) {
        Context c=getContext();
        boolean allowed=Records.allowed(c);
        if (!allowed) Records.stop(c);
        else if ("open".equals(method)) Records.start(c,"打开伴侣 · 注册监听");
        if ("clear".equals(method)) Records.prefs(c).edit().clear().apply();
        if ("test".equals(method)) Records.event(c,"已申请一次检查");
        SharedPreferences p=Records.prefs(c);
        Bundle data=new Bundle();
        data.putBoolean("allowed",allowed);
        data.putBoolean("network",LinkServer.ready);
        data.putBoolean("bound",Records.connected && Records.listening);
        data.putBoolean("listening",Records.listening);
        for (String k:new String[]{"last","boot","check"}) data.putLong(k,p.getLong(k,0));
        for (String k:new String[]{"shows","state","log"}) data.putString(k,p.getString(k,null));
        return data;
    }
    public Cursor query(Uri u,String[] p,String s,String[] a,String order) { return null; }
    public int delete(Uri u,String s,String[] a) { return 0; }
    public Uri insert(Uri u,ContentValues v) { return null; }
    public int update(Uri u,ContentValues v,String s,String[] a) { return 0; }
    public String getType(Uri u) { return null; }
}
