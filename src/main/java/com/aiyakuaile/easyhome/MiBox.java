package com.aiyakuaile.easyhome;

import android.content.*;
import android.media.tv.TvContract;
import android.net.Uri;
import com.aiyakuaile.link.*;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

final class MiBox {
    static final String APP="com.mitv.tvhome";
    private static final String INPUT="com.sony.dtv.tvinput.external/.ExternalTvInputService/HW5";
    private static SharedPreferences cache(Context c) {
        return c.getSharedPreferences("box_timeline",0);
    }
    static boolean paired(Context c) { return Setup.prefs(c).contains("key"); }

    private static String request(Context c,String command) throws Exception {
        SharedPreferences cfg=Setup.prefs(c);
        String ip=cfg.getString("ip",""), key=cfg.getString("key","");
        if (ip.isEmpty() || key.isEmpty()) throw new IOException("unpaired");
        try (Socket s=new Socket()) {
            s.connect(new InetSocketAddress(ip,Wire.PORT),1300);
            s.setTcpNoDelay(true);
            s.setSoTimeout(3000);
            byte[] nonce=Wire.random(64);
            OutputStream out=s.getOutputStream();
            out.write(nonce,0,32);
            DataInputStream in=new DataInputStream(s.getInputStream());
            in.readFully(nonce,32,32);
            Wire.send(out,key,nonce,false,command);
            return Wire.read(in,key,nonce,true);
        }
    }

    static boolean pull(Context c) throws Exception {
        String data=request(c,"list");
        JSONArray rows=new JSONArray(data);
        if (rows.length()>10) throw new IOException("invalid count");
        if (data.equals(cache(c).getString("items","[]"))) return false;
        cache(c).edit().putString("items",data).apply();
        return true;
    }

    static void remove(Context c,History.Item item) {
        cache(c).edit().putLong(item.key,item.time).apply();
    }

    static List<History.Item> combine(Context c,List<History.Item> local) {
        if (!paired(c)) return local;
        List<History.Item> result=new ArrayList<>(local);
        SharedPreferences p=cache(c);
        try {
            JSONArray rows=new JSONArray(p.getString("items","[]"));
            Set<String> seen=new HashSet<>();
            for (int i=0;i<rows.length();i++) {
                JSONObject r=rows.getJSONObject(i);
                String id=r.optString("id"), ci=r.optString("ci");
                if (!id.matches("[0-9]{1,20}") || !ci.matches("[0-9]{1,20}") || !seen.add(id)) continue;
                History.Item item=new History.Item();
                item.app=APP;
                item.key=APP+":"+id;
                item.time=r.optLong("time",0);
                if (item.time<=p.getLong(item.key,0)) continue;
                item.title=r.optString("title","");
                if (item.title.isEmpty() || item.title.length()>160) continue;
                item.target=id+":"+ci;
                item.part="第 "+ci+" 集";
                if (ci.matches("(19|20)[0-9]{6}([0-9]{2})?")) {
                    try {
                        item.part=java.time.LocalDate.parse(ci.substring(0,8),
                                java.time.format.DateTimeFormatter.BASIC_ISO_DATE)+" 期";
                    } catch (java.time.format.DateTimeParseException ignored) {}
                }
                if (!Setup.prefs(c).getString("token","").isEmpty()) item.art="tmdb:"+item.title;
                result.add(item);
            }
        } catch (JSONException ignored) {}
        result.sort((a,b)->Long.compare(b.time,a.time));
        return new ArrayList<>(result.subList(0,Math.min(10,result.size())));
    }

    static Intent input() {
        Uri u=TvContract.buildChannelUriForPassthroughInput(INPUT);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(u,TvContract.Channels.CONTENT_ITEM_TYPE)
                .setPackage("com.sony.dtv.tvx");
    }
    static String play(Context c,History.Item item) {
        try {
            String result=request(c,"play:"+item.target);
            if ("ok".equals(result)) return null;
            if ("unbound".equals(result)) return "请在盒子上重新启用轻桌面伴侣无障碍服务";
            return "节目记录已更新，请重新选择";
        } catch(Exception e) { return "无法连接小米盒子，请检查电源和网络"; }
    }
}
