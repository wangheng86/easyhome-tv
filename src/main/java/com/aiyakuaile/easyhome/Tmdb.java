package com.aiyakuaile.easyhome;

import android.content.Context;
import android.net.Uri;
import com.aiyakuaile.link.Setup;
import java.io.*;
import java.net.*;
import org.json.*;

final class Tmdb {
    // Resolve only exact, unambiguous series names. No device ID or viewing timestamps.
    static String backdrop(Context c,String title) {
        String token=Setup.prefs(c).getString("token","");
        if (token.isEmpty()) return "";
        HttpURLConnection conn=null;
        try {
            URL url=new URL("https://api.themoviedb.org/3/search/tv?language=zh-CN&query="+Uri.encode(title));
            conn=(HttpURLConnection)url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("Authorization","Bearer "+token);
            if (conn.getResponseCode()!=200) return "";
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()) {
                byte[] buf=new byte[4096];
                int n;
                while ((n=in.read(buf))!=-1) {
                    if (data.size()+n>256*1024) return "";
                    data.write(buf,0,n);
                }
            }
            JSONObject doc=new JSONObject(data.toString("UTF-8"));
            if (doc.optInt("total_pages")>1) return "";
            JSONArray rows=doc.getJSONArray("results");
            String path=null;
            for (int i=0;i<rows.length();i++) {
                JSONObject r=rows.getJSONObject(i);
                if (!title.equals(r.optString("name")) && !title.equals(r.optString("original_name"))) continue;
                if (path!=null) return "";
                path=r.optString("backdrop_path","");
            }
            if (path!=null && path.matches("/[A-Za-z0-9_-]+[.]jpg"))
                return "https://image.tmdb.org/t/p/w780"+path;
        } catch (Exception ignored) {
        } finally { if (conn!=null) conn.disconnect(); }
        return "";
    }
}
