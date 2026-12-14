package com.aiyakuaile.easyhome;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import java.util.*;
import org.json.*;

public final class History extends Service {
    static final String BILI = "com.xiaodianshi.tv.yst", YOU = "com.cibn.tv", QQ = "com.ktcp.tvvideo",
                        TV = "com.aiyakuaile.tvlive";
    static final String[] APPS = {BILI, YOU, QQ};
    static final String UPDATE = "com.aiyakuaile.easyhome.UPDATE";
    static final String TAG = "EasyHome";
    static final class Item {
        String app = "", key = "", title = "", part = "", art = "", target = "";
        long time, pos, duration;
        int progress() {
            return duration <= 0 ? -1 : (int) Math.min(100, 100d * pos / duration);
        }
        JSONObject json() throws JSONException {
            return new JSONObject()
                .put("a", app)
                .put("k", key)
                .put("t", title)
                .put("e", part)
                .put("p", art)
                .put("u", target)
                .put("at", time)
                .put("ms", pos)
                .put("d", duration);
        }
        Item() {}
        Item(JSONObject j) {
            app = j.optString("a");
            key = j.optString("k");
            title = j.optString("t");
            part = j.optString("e");
            art = j.optString("p");
            target = j.optString("u");
            time = j.optLong("at");
            pos = j.optLong("ms");
            duration = j.optLong("d");
        }
        String coverId() {
            try {
                Uri data = Intent.parseUri(target, Intent.URI_INTENT_SCHEME).getData();
                if (data != null && data.isHierarchical() && "tenvideo2".equals(data.getScheme())
                    && "1".equals(data.getQueryParameter("action"))) {
                    String cover = data.getQueryParameter("cover_id");
                    if (id(cover))
                        return cover;
                }
            } catch (java.net.URISyntaxException ignored) {
            }
            return "";
        }

        Intent open() throws Exception {
            if (QQ.equals(app)) {
                String cover = coverId();
                if (cover.isEmpty())
                    throw new IllegalArgumentException();
                // A cover link selects the programme. The player route takes time in
                // milliseconds. Without a real offset defer episode selection to Tencent.
                boolean timed = pos > 0 && pos < duration;
                Uri route = Uri.parse("tenvideo2://?action=" + (timed ? "7" : "1")
                    + "&cover_id=" + Uri.encode(cover) + (timed ? "&time=" + pos : "") + "&stay_flag=0");
                return new Intent("com.tencent.qqlivetv.open", route).setPackage(QQ);
            }
            Uri u = Uri.parse(target);
            if (BILI.equals(app) && "yst".equals(u.getScheme()) && BILI.equals(u.getHost()))
                return new Intent().setData(u).setClassName(BILI, BILI + ".ui.transition.TransitionActivity");
            if (YOU.equals(app) && "cibntv_yingshi".equals(u.getScheme())
                && "yingshi_detail".equals(u.getHost()))
                return new Intent(Intent.ACTION_VIEW, u).setPackage(YOU);
            throw new IllegalArgumentException();
        }
    }

    static synchronized String records(Context c) {
        return c.getSharedPreferences("history", 0).getString("items", "[]");
    }

    static synchronized void remove(Context c, String key) {
        for (Item item : load(c))
            if (item.key.equals(key)) {
                merge(c, Collections.singletonList(item), true);
                return;
            }
    }

    private static List<Item> load(Context c) {
        return parse(records(c));
    }

    static List<Item> parse(String json) {
        List<Item> all = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) all.add(new Item(a.getJSONObject(i)));
        } catch (JSONException ignored) {
        }
        return all;
    }

    static synchronized void merge(Context c, List<Item> incoming, boolean remove) {
        SharedPreferences store = c.getSharedPreferences("history", 0);
        List<Item> all = load(c);
        try {
            JSONObject hidden = new JSONObject(store.getString("hidden", "{}"));
            for (Item next : incoming) {
                if (next.time <= hidden.optLong(next.key, 0))
                    continue;
                Item prev = null;
                for (Item i : all)
                    if (i.key.equals(next.key))
                        prev = i;
                if (prev != null && prev.time > next.time && !remove)
                    continue;
                // Watch Next often republishes a cover with a newer engagement time
                // but no duration/position. It must not erase a local progress event.
                if (prev != null && QQ.equals(next.app) && !remove && next.duration <= 0 && next.pos == 0
                    && prev.duration > 0 && prev.pos > 0 && !prev.coverId().isEmpty()
                    && prev.coverId().equals(next.coverId())
                    && (next.part.isEmpty() || prev.part.isEmpty() || next.part.equals(prev.part))) {
                    next.pos = prev.pos;
                    next.duration = prev.duration;
                }
                all.remove(prev);
                if (remove || next.progress() >= 100) {
                    hidden.put(next.key, next.time);
                } else {
                    hidden.remove(next.key);
                    all.add(next);
                }
            }
            all.sort((a, b) -> Long.compare(b.time, a.time));
            JSONArray data = new JSONArray();
            for (int i = 0; i < Math.min(10, all.size()); i++) data.put(all.get(i).json());
            store.edit().putString("items", data.toString()).putString("hidden", hidden.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    static String value(Bundle b, String... keys) {
        for (String k : keys) {
            Object o = b.get(k);
            if (o instanceof String || o instanceof Number) {
                String v = o.toString().trim();
                if (!v.isEmpty() && !v.equals("null") && v.length() <= 2048)
                    return v;
            }
        }
        return "";
    }
    static long number(String s) {
        try {
            return Long.parseLong(s);
        } catch (Exception e) {
            return 0;
        }
    }
    static boolean id(String s) {
        return s != null && s.matches("[a-zA-Z0-9_=-]{1,100}");
    }
    static Item decode(Intent intent) {
        Bundle b = intent.getExtras();
        if (b == null)
            return null;
        Item i = new Item();
        i.time = System.currentTimeMillis();
        i.title = value(b, "videoName");
        i.part = value(b, "episodeName");
        i.duration = number(value(b, "duration"));
        i.pos = number(value(b, "currentPosition"));
        if (i.title.isEmpty() || i.title.length() > 180 || i.pos < 0 || i.duration < 0)
            return null;
        if (i.part.equals(i.title) || i.part.length() > 150)
            i.part = "";
        String v = value(b, "videoId"), ep = value(b, "episodeId");
        if ("com.tv.ali.history.add".equals(intent.getAction())) {
            i.app = YOU;
            i.art = value(b, "videoHImgUrl", "videoHorImgUrl", "videoImgUrl");
            Uri raw = Uri.parse(value(b, "uri"));
            String show = value(b, "showStrId", "showId", "programId");
            if (raw.isHierarchical() && "yingshi_detail".equals(raw.getHost())
                && id(raw.getQueryParameter("id")))
                show = raw.getQueryParameter("id");
            if (!id(show))
                return null;
            i.key = YOU + show;
            i.target = "cibntv_yingshi://yingshi_detail/?from=dhistory&id=" + Uri.encode(show)
                + "&from_out=dhistory";
        } else {
            i.app = BILI;
            i.art = value(b, "horizontalImgUrl", "videoImgUrl");
            if (!v.matches("[0-9]{1,18}") || !ep.matches("[0-9]{1,18}"))
                return null;
            i.key = BILI + v;
            i.target = "yst://" + BILI + "?type=3&from=sony&resource=sonytab&isBangumi=1&out=1&seasonId=" + v
                + "&epId=" + ep + "&progress=" + i.pos / 1000;
        }
        return i;
    }

    static void watchNext(Context ctx) {
        List<Item> fromTv = new ArrayList<>();
        int bili = 0, you = 0, timed = 0;
        String[] fields = {"package_name", "watch_next_type", "intent_uri", "title", "episode_title",
            "poster_art_uri", "last_engagement_time_utc_millis", "last_playback_position_millis",
            "duration_millis", "series_id"};
        try (Cursor c = ctx.getContentResolver().query(
                 TvContract.WatchNextPrograms.CONTENT_URI, fields, null, null, null)) {
            if (c == null)
                return;
            while (c.moveToNext()) {
                if (BILI.equals(c.getString(0))) bili++;
                if (YOU.equals(c.getString(0))) you++;
                if (!QQ.equals(c.getString(0))
                    || c.getInt(1) != TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                    continue;
                Item i = new Item();
                i.app = QQ;
                i.target = c.getString(2);
                i.title = c.getString(3);
                if (i.target == null || i.title == null)
                    continue;
                i.part = c.isNull(4) ? "" : c.getString(4);
                i.art = c.isNull(5) ? "" : c.getString(5);
                i.time = c.getLong(6);
                i.pos = c.getLong(7);
                i.duration = c.getLong(8);
                if (i.pos > 0 && i.duration > 0) timed++;
                i.key = QQ + (c.isNull(9) || c.getString(9).isEmpty() ? i.title : c.getString(9));
                try {
                    if (i.open().resolveActivity(ctx.getPackageManager()) != null)
                        fromTv.add(i);
                } catch (Exception ignored) {
                }
            }
            Log.i(TAG, "WatchNext " + fromTv.size() + " timed=" + timed + " bili=" + bili + " you=" + you);
            merge(ctx, fromTv, false);
        } catch (RuntimeException e) {
            Log.w(TAG, "WatchNext " + e.getClass().getSimpleName());
        }
    }

    // A public Watch Next link identifies the card. Only equality of opaque programme
    // IDs is needed to follow subsequent events. Never store raw IDs or user keys.
    private static String pendingCard;
    private static long pendingSince;
    static synchronized void pending(String key) {
        pendingCard = key;
        pendingSince = SystemClock.elapsedRealtime();
    }

    private static String fingerprint(String value) {
        if (value.isEmpty())
            return "";
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(
                value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static synchronized boolean updateTencent(Context ctx, Bundle b) {
        if (b == null)
            return false;
        long pos = number(value(b, "currentPosition")), total = number(value(b, "duration"));
        String token = fingerprint(value(b, "videoId", "cid"));
        boolean local = b.getBoolean("isFromLocal", false);

        if (!local || token.isEmpty() || total <= 0 || pos < 0 || pos > total
            || !(b.get("currentPosition") instanceof Number))
            return false;
        // A previous episode can flush when the next activity starts. Never use
        // such an immediate callback to create a new binding.
        long elapsed = SystemClock.elapsedRealtime() - pendingSince;
        List<Item> cards = load(ctx);
        SharedPreferences bindings = ctx.getSharedPreferences("qq_bindings", MODE_PRIVATE);
        Item known = null, requested = null;
        for (Item card : cards) {
            if (!QQ.equals(card.app))
                continue;
            if (token.equals(bindings.getString(card.key, "")))
                known = card;
            if (card.key.equals(pendingCard) && elapsed >= 1800 && elapsed < 45000)
                requested = card;
        }
        if (known != null && requested != null && !known.key.equals(requested.key))
            return false;
        if (known == null && bindings.getAll().containsValue(token))
            return false;
        if (known == null && requested != null && !bindings.contains(requested.key)) {
            bindings.edit().putString(requested.key, token).apply();
            known = requested;
            Log.i(TAG, "QQ linked");
        }
        if (known == null)
            return false;
        if (known.key.equals(pendingCard))
            pending(null);
        known.time = System.currentTimeMillis();
        known.pos = pos;
        known.duration = total;
        merge(ctx, Collections.singletonList(known), false);
        Log.i(TAG, "Tencent progress updated");
        return true;
    }

    private void onTencent(Context ctx, Bundle b) {
        if (updateTencent(ctx, b))
            sendBroadcast(new Intent(UPDATE).setPackage(getPackageName()));
    }

    final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            try {
                if ("com.tv.history.secure.add".equals(intent.getAction())) {
                    onTencent(ctx, intent.getExtras());
                    return;
                }
                Item i = decode(intent);
                if (i == null)
                    return;
                merge(ctx, Collections.singletonList(i), false);
                Log.i(TAG, "history " + i.app + " progress=" + i.progress());
                sendBroadcast(new Intent(UPDATE).setPackage(getPackageName()));
            } catch (RuntimeException ignored) {
            }
        }
    };
    public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class)
            .createNotificationChannel(
                new NotificationChannel("history", "继续观看", NotificationManager.IMPORTANCE_LOW));
        startForeground(1,
            new Notification.Builder(this, "history")
                .setSmallIcon(android.R.drawable.ic_menu_recent_history)
                .setContentTitle("轻桌面 · 接收观看记录")
                .build());
        IntentFilter f = new IntentFilter("com.dangbei.history.add");
        f.addAction("com.tv.ali.history.add");
        f.addAction("com.tv.history.secure.add");
        registerReceiver(receiver, f);
    }
    public void onDestroy() {
        unregisterReceiver(receiver);
        super.onDestroy();
    }
    public IBinder onBind(Intent intent) {
        return null;
    }
}
