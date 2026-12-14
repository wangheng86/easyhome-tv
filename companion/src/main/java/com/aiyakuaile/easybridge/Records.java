package com.aiyakuaile.easybridge;

import android.content.*;
import android.provider.Settings;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

final class Records {
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("monitor", Context.MODE_PRIVATE);
    }

    static String time(long t) {
        return t == 0 ? "暂无" : new SimpleDateFormat("MM/dd  HH:mm:ss", Locale.CHINA).format(new Date(t));
    }

    static boolean allowed(Context c) {
        String list = Settings.Secure.getString(c.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        ComponentName target = new ComponentName(c, Listener.class);
        for (String name : list.split(":")) {
            if (target.equals(ComponentName.unflattenFromString(name))) return true;
        }
        return false;
    }

    static synchronized void event(Context c, String text) {
        SharedPreferences p = prefs(c);
        String[] old = p.getString("log", "").split("\n");
        StringBuilder b = new StringBuilder(time(System.currentTimeMillis())).append("     ").append(text);
        for (int i=0; i<Math.min(19, old.length); i++) {
            if (!old[i].isEmpty()) b.append('\n').append(old[i]);
        }
        p.edit().putString("log", b.toString()).apply();
    }

    static JSONArray shows(Context c) {
        try { return new JSONArray(prefs(c).getString("shows", "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    static final String STATE = "com.mitv.videoplayer.STATE_CHANGED";
    static final String END = "com.mitv.videoplayer.PLAY_VIDEO_END";
    static final String PLAYER = "com.mitv.tvhome";
    static volatile boolean listening;
    static volatile boolean connected;
    static final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (!allowed(c)) { stop(c); return; }
            if (android.os.Build.VERSION.SDK_INT >= 34 && getSentFromPackage() != null
                    && !PLAYER.equals(getSentFromPackage())) return;
            try {
                long now = System.currentTimeMillis();
                if (END.equals(i.getAction())) {
                    if (prefs(c).contains("shows")) mark(c, now, "播放结束");
                    return;
                }
                if (!STATE.equals(i.getAction())) return;
                String state = i.getStringExtra("state");
                if (!"prepared".equals(state) && !"start".equals(state)) return;
                String id = i.getStringExtra("mediaId"), ci = i.getStringExtra("ci");
                String title = i.getStringExtra("mediaName");
                if (!valid(id,ci) || title == null || title.trim().isEmpty() || title.length()>160) return;
                title = title.replaceAll("\\p{Cntrl}", " ").trim();
                JSONArray old = shows(c), next = new JSONArray();
                next.put(new JSONObject().put("id",id).put("ci",ci).put("title",title).put("time",now));
                for (int n=0; n<old.length() && next.length()<10; n++) {
                    JSONObject row=old.optJSONObject(n);
                    if (row!=null && !id.equals(row.optString("id"))) next.put(row);
                }
                prefs(c).edit().putString("shows",next.toString()).apply();
                mark(c,now,"prepared".equals(state) ? "播放就绪" : "开始播放");
            } catch (JSONException | RuntimeException ignored) {
                // A third-party broadcast must never take down the listener.
            }
        }
    };

    static boolean valid(String id, String ci) {
        return id!=null && ci!=null && id.matches("[0-9]{1,20}") && ci.matches("[0-9]{1,20}");
    }

    static void mark(Context c, long now, String state) {
        prefs(c).edit().putLong("last",now).putString("state",state).apply();
    }

    static synchronized void start(Context c, String reason) {
        if (!allowed(c)) { stop(c); return; }
        if (!listening) {
            IntentFilter f = new IntentFilter(STATE);
            f.addAction(END);
            c.getApplicationContext().registerReceiver(receiver,f,Context.RECEIVER_EXPORTED);
            listening=true;
            event(c,reason);
        }
        LinkServer.start(c);
        Health.schedule(c);
    }

    static synchronized void stop(Context c) {
        if (listening) c.getApplicationContext().unregisterReceiver(receiver);
        listening=false;
        LinkServer.stop();
        Health.cancel(c);
    }
}
