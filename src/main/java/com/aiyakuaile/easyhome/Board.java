package com.aiyakuaile.easyhome;

import static com.aiyakuaile.easyhome.History.*;
import static com.aiyakuaile.easyhome.Home.*;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.View;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONArray;

final class Board extends View {
    final Home h;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private SimpleDateFormat time, day;
    private long clockMinute = -1;
    private String clock;
    private String clock() {
        long now = System.currentTimeMillis();
        if (now / 60000 != clockMinute) {
            clockMinute = now / 60000;
            int minutes = (int) ((now + TimeZone.getDefault().getOffset(now)) / 60000 % 1440);
            clock = two(minutes / 60) + ":" + two(minutes % 60);
        }
        return clock;
    }
    private static String two(long n) {
        return n < 10 ? "0" + n : Long.toString(n);
    }
    final LruCache<String, Bitmap> art = new LruCache<>(12);
    final Set<String> pending = new HashSet<>();
    final ExecutorService images = Executors.newFixedThreadPool(2);
    static final int WHITE = 0xffffffff, SOFT = 0xffc7d7e3, MINT = 0xff78f2de, MUTED = 0xff8da4b6;
    static final String[] names = {"哔哩哔哩", "酷喵", "腾讯视频", "全部应用", "设置"};
    static final int[] colors = {0xffa6446b, 0xff026b97, 0xff17776e};
    Board(Home activity) {
        super(activity);
        h = activity;
        setWillNotDraw(false);
    }
    void close() {
        images.shutdownNow();
    }
    void fetch() {
        for (Item i : h.items) {
            String url = i.art;
            if (url.isEmpty() || art.get(url) != null || !pending.add(url))
                continue;
            images.execute(() -> {
                Bitmap result = cover(url);
                h.handler.post(() -> {
                    pending.remove(url);
                    if (result != null && h.visible) {
                        art.put(url, result);
                        invalidate();
                    }
                });
            });
        }
    }

    // Keep at most one thumbnail per timeline slot. Data survives UI retirement,
    // but no bitmap or GPU context needs to live in the history process.
    private static synchronized void cache(File dir, File file, Bitmap bitmap) {
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        File tmp = new File(dir, "pending");
        try (FileOutputStream stream = new FileOutputStream(tmp)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)) return;
        } catch (IOException ignored) {
            return;
        }
        if (!tmp.renameTo(file)) return;
        File[] files = dir.listFiles();
        if (files == null || files.length <= 10) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < files.length - 10; i++) files[i].delete();
    }

    // Keep each cover at its actual on-screen size. Use the same center crop
    // as the card renderer even for old, oversized entries in the disk cache.
    private static Bitmap thumbnail(Bitmap source) {
        if (source == null || (source.getWidth() <= 384 && source.getHeight() <= 218))
            return source;
        Bitmap thumb = Bitmap.createBitmap(384, 218, Bitmap.Config.RGB_565);
        float scale = Math.max(384f / source.getWidth(), 218f / source.getHeight());
        float dx = (384 - scale * source.getWidth()) / 2;
        float dy = (218 - scale * source.getHeight()) / 2;
        new Canvas(thumb).drawBitmap(source, null, new RectF(dx, dy, 384 - dx, 218 - dy),
            new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        source.recycle();
        return thumb;
    }

    // Only vendor CDNs, never arbitrary broadcast destinations or file URIs.
    Bitmap cover(String raw) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(raw.replaceFirst("^http:", "https:"));
            if (!url.getProtocol().equals("https") || url.getPort() != -1 || url.getUserInfo() != null)
                return null;
            boolean ok = false;
            for (String suffix :
                new String[] {".ott.cibntv.net", ".hdslb.com", ".biliimg.com", ".gtimg.cn", ".qpic.cn",
                    ".gtimg.com", ".alicdn.com", ".ykimg.com", ".youku.com", ".bilivideo.com", ".qq.com"})
                if (url.getHost().endsWith(suffix))
                    ok = true;
            if (!ok)
                return null;
            File dir = new File(h.getCacheDir(), "covers");
            File file = new File(dir, UUID.nameUUIDFromBytes(raw.getBytes("UTF-8")).toString());
            if (file.exists() && System.currentTimeMillis() - file.lastModified() < 86400000L) {
                BitmapFactory.Options cached = new BitmapFactory.Options();
                cached.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap saved = thumbnail(BitmapFactory.decodeFile(file.getPath(), cached));
                if (saved != null) return saved;
            }
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(5000);
            conn.setInstanceFollowRedirects(false);
            if (conn.getResponseCode() != 200)
                return null;
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (data.size() + n > 3000000)
                        return null;
                    data.write(buf, 0, n);
                }
            }
            byte[] bytes = data.toByteArray();
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
            if (opt.outWidth <= 0 || opt.outHeight <= 0)
                return null;
            opt.inJustDecodeBounds = false;
            opt.inSampleSize = 1;
            while (Math.max(opt.outWidth, opt.outHeight) / opt.inSampleSize > 800) opt.inSampleSize *= 2;
            Bitmap decoded = thumbnail(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt));
            if (decoded != null) cache(dir, file, decoded);
            return decoded;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null)
                conn.disconnect();
        }
    }
    void paint(int color) {
        p.setShader(null);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
    }
    void box(Canvas c, float x, float y, float w, float height, float r, int color) {
        paint(color);
        c.drawRoundRect(x, y, x + w, y + height, r, r, p);
    }
    void border(Canvas c, float x, float y, float w, float height) {
        paint(WHITE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        c.drawRoundRect(x - 7, y - 7, x + w + 7, y + height + 7, 22, 22, p);
    }
    void text(Canvas c, String s, float x, float y, int size, int color, float width, boolean bold) {
        if (s == null)
            return;
        paint(color);
        p.setTextSize(size);
        p.setFakeBoldText(bold);
        p.setTextAlign(Paint.Align.LEFT);
        if (p.measureText(s) > width)
            s = s.substring(0, p.breakText(s, true, width - size, null)) + "…";
        c.drawText(s, x, y, p);
    }
    void center(Canvas c, String s, float x, float y, int size, int color) {
        paint(color);
        p.setTextSize(size);
        p.setFakeBoldText(false);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, x, y, p);
    }
    void fade(Canvas c, float x, float y, float w, float height, int a, int b) {
        paint(WHITE);
        p.setShader(new LinearGradient(x, y, x, y + height, a, b, Shader.TileMode.CLAMP));
        c.drawRect(x, y, x + w, y + height, p);
        p.setShader(null);
    }
    void icon(Canvas c, Drawable d, int x, int y, int w, int height, int r) {
        if (d == null)
            return;
        clip(c, x, y, w, height, r);
        d.setBounds(x, y, x + w, y + height);
        d.draw(c);
        c.restore();
    }
    void clip(Canvas c, int x, int y, int w, int height, int r) {
        Path path = new Path();
        path.addRoundRect(x, y, x + w, y + height, r, r, Path.Direction.CW);
        c.save();
        c.clipPath(path);
    }
    @Override
    protected void onDraw(Canvas c) {
        c.save();
        c.scale(getWidth() / 1920f, getHeight() / 1080f);
        if (h.mode == LIVE)
            live(c);
        else if (h.mode == GRID)
            grid(c);
        else if (h.mode != SKY)
            home(c);
        else if (!h.problem.isEmpty())
            center(c, h.problem, 960, 545, 30, WHITE);
        c.restore();
    }
    // Only animate the overlay. The SurfaceView remains stationary and keeps decoding.
    float scroll, lift;
    android.animation.ValueAnimator slide, rise;
    void animateRail() {
        if (slide != null)
            slide.cancel();
        slide = android.animation.ValueAnimator.ofFloat(scroll, h.first).setDuration(175);
        slide.addUpdateListener(v -> {
            scroll = (float) v.getAnimatedValue();
            invalidate();
        });
        slide.start();
    }
    void animateTray() {
        if (rise != null)
            rise.cancel();
        rise = android.animation.ValueAnimator.ofFloat(lift, h.mode == APPS_PAGE ? 1 : 0).setDuration(220);
        rise.addUpdateListener(v -> {
            lift = (float) v.getAnimatedValue();
            invalidate();
        });
        rise.start();
    }
    void home(Canvas c) {
        boolean apps = h.mode == APPS_PAGE;
        fade(c, 0, 0, 1920, 265, 0x99051120, 0);
        fade(c, 0, apps ? 235 : 525, 1920, apps ? 845 : 555, 0, 0xf5020b17);
        if (h.ready) text(c, LOCATIONS[h.scene], 100, 92, 27, WHITE, 850, true);
        text(c, clock(), 1710, 94, 36, WHITE, 155, true);
        if (rise == null || !rise.isRunning())
            lift = apps ? 1 : 0;
        if (slide == null || !slide.isRunning())
            scroll = h.first;
        int y = 770 - Math.round(261 * lift);
        text(c, "继续观看", 154, y - 32, 32, WHITE, 200, true);
        if (!h.items.isEmpty())
            text(c, (h.focus + 1) + " / " + h.items.size(), 315, y - 32, 22, SOFT, 120, false);
        if (!apps)
            text(c, "⌃  沉浸播放", 1615, y - 32, 24, WHITE, 200, false);
        if (h.items.isEmpty()) {
            box(c, 154, y, 1612, 218, 20, 0xa61a2b3b);
            center(c, "在哔哩哔哩、酷喵或腾讯视频观看后，可在这里继续播放", 960, y + 119, 29, WHITE);
            if (!apps)
                border(c, 154, y, 1612, 218);
        } else {
            int layer = c.saveLayer(0, y - 18, 1920, y + 240, null);
            for (int i = Math.max(0, h.first - 1); i < Math.min(h.first + 5, h.items.size()); i++)
                card(c, h.items.get(i), 154 + Math.round((i - scroll) * 410), y, i == h.focus && !apps);
            paint(WHITE);
            p.setShader(new LinearGradient(0, 0, 1920, 0, new int[] {0, WHITE, WHITE, 0},
                new float[] {0, .07f, .93f, 1}, Shader.TileMode.CLAMP));
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            c.drawRect(0, y - 18, 1920, y + 240, p);
            p.setXfermode(null);
            p.setShader(null);
            c.restoreToCount(layer);
        }
        if (!apps && h.focus == 0) {
            center(c, "‹", 44, y + 122, 54, WHITE);
            icon(c, h.banners.get(TV), 64, y + 83, 76, 43, 6);
        }
        if (lift > 0) {
            c.save();
            c.translate(0, 320 * (1 - lift));
            apps(c);
            c.restore();
        } else
            center(c, "﹀  常用应用", 960, 1050, 24, WHITE);
    }

    void card(Canvas c, Item item, int x, int y, boolean selected) {
        int brand = Math.max(0, Arrays.asList(APPS).indexOf(item.app));
        if (selected)
            border(c, x, y, 383, 218);
        clip(c, x, y, 383, 218, 16);
        c.drawColor(colors[brand]);
        Bitmap b = art.get(item.art);
        if (b != null) {
            float s = Math.max(383f / b.getWidth(), 218f / b.getHeight());
            float dx = (383 - s * b.getWidth()) / 2, dy = (218 - s * b.getHeight()) / 2;
            paint(WHITE);
            c.drawBitmap(b, null, new RectF(x + dx, y + dy, x + 383 - dx, y + 218 - dy), p);
        } else
            icon(c, h.banners.get(item.app), x, y, 383, 216, 0);
        fade(c, x, y + 35, 383, 183, 0, 0xfc030811);
        icon(c, h.logos.get(item.app), x + 18, y + 15, 39, 39, 8);
        text(c, item.title, x + 20, y + 148, 28, WHITE, selected ? 278 : 340, true);
        String part = item.part;
        if (part.matches("[0-9]{1,4}"))
            part = "第 " + part + " 集";
        if (part.isEmpty())
            part = names[brand];
        if (QQ.equals(item.app) && item.pos > 0 && item.duration > item.pos) {
            long sec = item.pos / 1000;
            part = "续播 " + (sec >= 3600 ? sec / 3600 + ":" : "")
                + two(sec / 60 % 60) + ":" + two(sec % 60);
        }
        int percent = item.progress();
        if (percent >= 0) {
            text(c, "已看 " + percent + "%", x + 241, y + 185, 20, SOFT, 130, false);
            box(c, x + 21, y + 199, 340, 5, 3, 0x60ffffff);
            box(c, x + 21, y + 199, 340 * percent / 100f, 5, 3, MINT);
        }
        text(c, part, x + 20, y + 185, 21, SOFT, percent >= 0 ? 208 : 340, false);
        if (selected) {
            box(c, x + 319, y + 117, 41, 41, 21, WHITE);
            center(c, "▶", x + 340, y + 145, 21, 0xff102338);
        }
        c.restore();
    }
    void apps(Canvas c) {
        text(c, "常用应用", 272, 801, 32, WHITE, 240, true);
        for (int i = 0; i < 5; i++) {
            int x = 273 + i * 280, y = 832;
            c.save();
            if (i == h.app) {
                c.scale(1.05f, 1.05f, x + 127, y + 71);
                border(c, x, y, 254, 143);
            }
            if (i < 3)
                icon(c, h.banners.get(APPS[i]), x, y, 254, 143, 16);
            else {
                box(c, x, y, 254, 143, 16, 0xffc0cedd);
                if (i == 3)
                    for (int j = 0; j < 4; j++)
                        box(c, x + 100 + j % 2 * 31, y + 44 + j / 2 * 31, 24, 24, 5, 0xff344859);
                else {
                    paint(0xff344859);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(6);
                    c.drawCircle(x + 127, y + 71, 22, p);
                    c.drawCircle(x + 127, y + 71, 7, p);
                    c.save();
                    for (int k = 0; k < 8; k++) {
                        c.rotate(45, x + 127, y + 71);
                        c.drawLine(x + 127, y + 48, x + 127, y + 40, p);
                    }
                    c.restore();
                }
            }
            center(c, names[i], x + 127, 1021, 24, WHITE);
            c.restore();
        }
    }
    void grid(Canvas c) {
        c.drawColor(0xf3091624);
        text(c, "全部应用", 120, 105, 44, WHITE, 600, true);
        if (h.labels.isEmpty()) {
            center(c, "正在加载应用", 960, 540, 30, SOFT);
            return;
        }
        int start = h.grid / 20 * 20;
        text(c, (h.grid + 1) + " / " + h.labels.size(), 1630, 105, 30, SOFT, 230, false);
        for (int i = start; i < Math.min(start + 20, h.labels.size()); i++) {
            int x = 120 + (i % 5) * 340, y = 165 + (i - start) / 5 * 217;
            box(c, x, y, 310, 178, 18, 0xff1a3043);
            if (i == h.grid)
                border(c, x, y, 310, 178);
            icon(c, h.logos.get(h.packages.get(i)), x + 109, y + 19, 92, 92, 15);
            String name = h.labels.get(i);
            center(c, name.length() > 11 ? name.substring(0, 10) + "…" : name, x + 155, y + 151, 25, WHITE);
        }
    }
    // One opaque, full-viewport gradient behind both the guide and the preview.
    private final Shader liveSky =
        new RadialGradient(330, -100, 1770, new int[] {0xff1a394b, 0xff102433, 0xff09131f, 0xff080f19},
            new float[] {0f, .43f, .82f, 1f}, Shader.TileMode.CLAMP);

    void live(Canvas c) {
        if (time == null && h.guide.length() > 0) {
            time = new SimpleDateFormat("HH:mm", Locale.CHINA);
            day = new SimpleDateFormat("M月d日", Locale.CHINA);
        }
        c.save();
        Path aperture = new Path();
        aperture.addRoundRect(96, 140, 1232, 779, 20, 20, Path.Direction.CW);
        c.clipOutPath(aperture);
        paint(WHITE);
        p.setShader(liveSky);
        c.drawRect(0, 0, 1920, 1080, p);
        p.setShader(null);
        c.restore();
        icon(c, h.banners.get(TV), 96, 32, 128, 72, 9);
        text(c, "电视直播", 249, 83, 40, WHITE, 400, true);
        text(c, "返回首页  ›", 1500, 83, 25, SOFT, 185, false);
        text(c, clock(), 1710, 83, 33, WHITE, 145, true);
        if (!h.ready) {
            box(c, 96, 140, 1136, 639, 20, 0xff102536);
            center(c, h.problem.isEmpty() ? "正在加载直播" : h.problem, 664, 473, 30, SOFT);
        } else {
            box(c, 448, 49, 102, 41, 12, 0x4d061623);
            box(c, 462, 64, 11, 11, 6, 0xffff6970);
            text(c, "直播", 484, 78, 22, WHITE, 61, true);
        }
        int cur = h.current();
        String station = h.last.optString("station", "电视直播");
        JSONArray row = h.guide.optJSONArray(cur);
        text(c, row == null ? station : row.optString(2), 96, 869, 42, WHITE, 882, true);
        if (row != null) {
            text(c, station, 1005, 865, 24, MINT, 240, false);
            long start = row.optLong(0), end = row.optLong(1);
            text(c, time.format(new Date(start)), 96, 944, 24, SOFT, 95, false);
            text(c, time.format(new Date(end)), 1153, 944, 24, SOFT, 100, false);
            box(c, 186, 929, 944, 7, 4, 0x50ffffff);
            box(c, 186, 929, 944f * (System.currentTimeMillis() - start) / (end - start), 7, 4, MINT);
            JSONArray next = h.guide.optJSONArray(cur + 1);
            if (next != null)
                text(c, "接下来    " + time.format(new Date(next.optLong(0))) + "    " + next.optString(2),
                    96, 1011, 25, SOFT, 1136, false);
        } else
            text(c, "按确定进入电视直播", 96, 943, 26, SOFT, 900, false);
        int x = 1280;
        text(c, "节目单", x, 180, 34, WHITE, 220, true);
        JSONArray top = h.guide.optJSONArray(h.guideTop);
        if (top != null)
            text(c, day.format(new Date(top.optLong(0))), 1670, 180, 23, SOFT, 167, false);
        else
            text(c, "暂无节目单", x, 280, 27, MUTED, 510, false);
        for (int j = 0; j < 8; j++) {
            int ix = h.guideTop + j, y = 210 + 81 * j;
            JSONArray r = h.guide.optJSONArray(ix);
            if (r == null)
                break;
            boolean now = ix == cur;
            int color = now ? MINT : r.optLong(1) <= System.currentTimeMillis() ? MUTED : WHITE;
            if (now)
                box(c, x, y, 545, 76, 15, 0xff174049);
            text(c, time.format(new Date(r.optLong(0))), x + 16, y + 47, 23, color, 85, false);
            box(c, x + 103, y + 33, 10, 10, 5, now ? MINT : MUTED);
            if (j < 7 && ix + 1 < h.guide.length())
                box(c, x + 107, y + 49, 2, 58, 1, 0x44778290);
            text(c, r.optString(2), x + 135, y + 47, 25, color, now ? 301 : 397, now);
            if (now)
                text(c, "直播中", x + 456, y + 47, 21, MINT, 85, false);
        }
        box(c, x, 890, 546, 2, 1, 0x22ffffff);
        text(c, "↑ ↓   浏览节目单       确定   打开电视直播", x, 956, 24, SOFT, 570, false);
    }
}
