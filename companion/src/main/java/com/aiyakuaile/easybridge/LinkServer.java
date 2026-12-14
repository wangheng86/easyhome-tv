package com.aiyakuaile.easybridge;

import android.content.*;
import android.net.Uri;
import com.aiyakuaile.link.*;
import java.io.*;
import java.net.*;
import org.json.*;

final class LinkServer {
    private static android.app.Application app;
    private static volatile ServerSocket socket;
    private static volatile int generation;
    static volatile boolean ready;
    private static final SharedPreferences.OnSharedPreferenceChangeListener changed=(p,k)->{
        if ("key".equals(k) || "ip".equals(k)) restart();
    };
    static synchronized void start(Context c) {
        if (app!=null && (ready || socket!=null)) return;
        app=(android.app.Application)c.getApplicationContext();
        Setup.prefs(app).registerOnSharedPreferenceChangeListener(changed);
        restart();
    }
    static synchronized void stop() {
        if (app!=null) Setup.prefs(app).unregisterOnSharedPreferenceChangeListener(changed);
        app=null;
        restart();
    }
    private static synchronized void restart() {
        int seq=++generation;
        ready=false;
        if (socket!=null) try { socket.close(); } catch(IOException ignored) {}
        socket=null;
        if (app==null) return;
        Context c=app;
        SharedPreferences p=Setup.prefs(c);
        String ip=p.getString("ip",""), key=p.getString("key","");
        if (ip.isEmpty() || key.isEmpty()) return;
        new Thread(()->serve(c,seq,ip,key),"PairedTV").start();
    }
    private static void serve(Context c,int seq,String ip,String key) {
        try (ServerSocket server=new ServerSocket()) {
            synchronized (LinkServer.class) {
                if (seq!=generation) return;
                server.setReuseAddress(true);
                server.bind(new InetSocketAddress(Wire.PORT),3);
                socket=server;
                ready=true;
            }
            while (seq==generation) {
                try (Socket client=server.accept()) {
                    if (!ip.equals(client.getInetAddress().getHostAddress())) continue;
                    client.setSoTimeout(2500);
                    client.setTcpNoDelay(true);
                    byte[] nonce=Wire.random(64);
                    DataInputStream in=new DataInputStream(client.getInputStream());
                    in.readFully(nonce,0,32);
                    OutputStream out=client.getOutputStream();
                    out.write(nonce,32,32);
                    String cmd=Wire.read(in,key,nonce,false);
                    if (generation!=seq || !Records.allowed(c) || !Records.listening) continue;
                    String reply="missing";
                    JSONArray shows=Records.shows(c);
                    if ("list".equals(cmd)) reply=shows.toString();
                    else if (cmd.startsWith("play:")) {
                        for (int i=0;i<shows.length();i++) {
                            JSONObject row=shows.optJSONObject(i);
                            if (row==null) continue;
                            String id=row.optString("id"), ci=row.optString("ci");
                            if (!Records.valid(id,ci) || !cmd.equals("play:"+id+":"+ci)) continue;
                            if (!Records.connected) { reply="unbound"; break; }
                            String q="?id="+id+"&ci="+ci;
                            c.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("mitv://tvhome/detail"+q))
                                .setPackage(Records.PLAYER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                .putExtra("url","/tv3/lean/v"+q).putExtra("id",id).putExtra("ci",ci));
                            Records.event(c,"电视请求续播");
                            reply="ok";
                            break;
                        }
                    }
                    Wire.send(out,key,nonce,true,reply);
                } catch (Exception ignored) {
                    if (server.isClosed()) break;
                }
            }
        } catch (IOException e) {
            if (seq==generation) Records.event(c,"局域网监听不可用");
        } finally {
            synchronized (LinkServer.class) {
                if (seq==generation) { ready=false; socket=null; }
            }
        }
    }
}
