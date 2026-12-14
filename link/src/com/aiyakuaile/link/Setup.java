package com.aiyakuaile.link;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.net.*;
import java.util.Base64;
import org.json.JSONObject;

// Write-only provisioning via an already trusted Android shell. No keys in intents or APKs.
public final class Setup extends ContentProvider {
    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("private_link", Context.MODE_PRIVATE);
    }
    public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (Binder.getCallingUid()!=2000 || !mode.startsWith("w")) throw new SecurityException();
        try {
            ParcelFileDescriptor[] ends=ParcelFileDescriptor.createPipe();
            new Thread(() -> {
                try (DataInputStream in=new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(ends[0]))) {
                    int n=in.readUnsignedShort();
                    if (n<2 || n>4096) return;
                    byte[] data=new byte[n];
                    in.readFully(data);
                    JSONObject cfg=new JSONObject(new String(data,java.nio.charset.StandardCharsets.UTF_8));
                    SharedPreferences.Editor edit=prefs(getContext()).edit();
                    if ("/pair".equals(uri.getPath())) {
                        String ip=cfg.getString("ip"), key=cfg.getString("key");
                        if (!ip.matches("[0-9.]{7,15}") || !InetAddress.getByName(ip).isSiteLocalAddress()
                                || Base64.getDecoder().decode(key).length!=32) return;
                        edit.putString("ip",ip).putString("key",key);
                    } else if ("/art".equals(uri.getPath())) {
                        edit.putString("token",cfg.getString("token"));
                    } else if ("/off".equals(uri.getPath())) {
                        edit.remove("ip").remove("key");
                    } else return;
                    edit.commit();
                } catch (Exception ignored) {}
            },"LocalSetup").start();
            return ends[1];
        } catch (IOException e) { throw new FileNotFoundException(); }
    }
    public Bundle call(String method,String arg,Bundle extras) {
        if (Binder.getCallingUid()!=2000 || !"status".equals(method)) throw new SecurityException();
        Bundle out=new Bundle();
        out.putBoolean("paired",prefs(getContext()).contains("key"));
        out.putBoolean("art",!prefs(getContext()).getString("token","").isEmpty());
        return out;
    }
    public String getType(Uri uri) { return null; }
    public Cursor query(Uri u,String[] p,String s,String[] a,String order) { return null; }
    public int delete(Uri u,String s,String[] a) { return 0; }
    public Uri insert(Uri u,ContentValues v) { return null; }
    public int update(Uri u,ContentValues v,String s,String[] a) { return 0; }
}
