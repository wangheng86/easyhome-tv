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
    static final int WHITE = 0xffffffff, SOFT = 0xffc7d7e3, ACCENT = 0xffdfe7ef, MUTED = 0xff8da4b6;
    static final String[] names = {"哔哩哔哩", "酷喵", "腾讯视频", "全部应用", "设置"};
    static final int[] colors = {0xffa6446b, 0xff026b97, 0xff17776e};
    private static final int LIVE_GREEN = 0xff4ddbb2;
    private final Drawable tvMark, miMark;

    Board(Home activity) {
        super(activity);
        h = activity;
        tvMark = activity.getDrawable(R.drawable.easytv_mark);
        miMark = activity.getDrawable(R.drawable.xiaomi);
        setWillNotDraw(false);
    }
    void close() {
        images.shutdownNow();
    }
    void fetch() {
        for (Item i : h.items) {
            String url = i.art;
            if (url.startsWith("tmdb:") && !MiBox.APP.equals(i.app)) continue;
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

    void trimDiskCache() {
        images.execute(() -> CoverCache.clean(new File(h.getCacheDir(), "covers")));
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
    @androidx.annotation.WorkerThread
    Bitmap cover(String raw) {
        HttpURLConnection conn = null;
        try {
            File dir = new File(h.getCacheDir(), "covers");
            File file = new File(dir, UUID.nameUUIDFromBytes(raw.getBytes("UTF-8")).toString());
            if (file.isFile() && file.length() <= CoverCache.MAX_FILE
                    && System.currentTimeMillis() - file.lastModified() < CoverCache.TTL) {
                BitmapFactory.Options cached = new BitmapFactory.Options();
                cached.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap saved = thumbnail(BitmapFactory.decodeFile(file.getPath(), cached));
                if (saved != null) return saved;
            }
            if (raw.startsWith("tmdb:")) raw=Tmdb.backdrop(h,raw.substring(5));
            if (raw.isEmpty()) return null;
            URL url = new URL(raw.replaceFirst("^http:", "https:"));
            if (!url.getProtocol().equals("https") || url.getPort() != -1 || url.getUserInfo() != null)
                return null;
            boolean ok = "image.tmdb.org".equals(url.getHost());
            for (String suffix :
                new String[] {".ott.cibntv.net", ".hdslb.com", ".biliimg.com", ".gtimg.cn", ".qpic.cn",
                    ".gtimg.com", ".alicdn.com", ".ykimg.com", ".youku.com", ".bilivideo.com", ".qq.com"})
                if (url.getHost().endsWith(suffix))
                    ok = true;
            if (!ok)
                return null;
            conn = (HttpURLConnection) url.openConnection();
            conn.setUseCaches(false);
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
            if (decoded != null && h.getCacheDir().getUsableSpace() >= CoverCache.RESERVE) {
                ByteArrayOutputStream jpg = new ByteArrayOutputStream();
                if (decoded.compress(Bitmap.CompressFormat.JPEG, 85, jpg))
                    CoverCache.put(file, jpg.toByteArray());
            }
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
    // Center the full chevron and four-character label on the 1920-wide canvas.
    private static final float VERTICAL_HINT_X = 960f - (24 + 4 * 26 - 10) / 2f;
    private final Path chevron = new Path();
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        chevron.moveTo(-10, 5);
        chevron.lineTo(0, -5);
        chevron.lineTo(10, 5);
        chevronPaint.setColor(WHITE);
        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeWidth(3.5f);
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    void directionHint(Canvas c, String label, float x, float baseline, float degrees) {
        boolean trailing = degrees == 90;
        text(c, label, trailing ? x : x + 24, baseline, 26, WHITE, 140, false);
        float arrowX = trailing ? x + p.measureText(label) + 24 : x;
        c.save();
        c.translate(arrowX, baseline - 10);
        c.rotate(degrees);
        c.drawPath(chevron, chevronPaint);
        c.restore();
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
        if (h.mode == SOURCES)
            sources(c);
        else if (h.mode == LIVE)
            live(c);
        else if (h.mode == GRID)
            grid(c);
        else if (h.mode != SKY || leavingShelf)
            home(c);
        else if (!h.problem.isEmpty())
            center(c, h.problem, 960, 545, 30, WHITE);
        else if (h.ready && h.film != null) {
            skyHeader(c);
            if (sourceHint) {
                box(c, 810, 943, 300, 64, 32, 0xa6081320);
                directionHint(c, "视频来源", VERTICAL_HINT_X, 984, 0);
            }
        }
        c.restore();
    }

    // Same left-to-right surface and edge opacity as EasyTV TvPanelStyle.gradient.
    private static Shader panelGradient(float left, float width) {
        return new LinearGradient(left, 0, left + width, 0,
            new int[] {0xc70f141b, 0xc70f141b, 0xa60f141b},
            new float[] {0f, .9f, 1f}, Shader.TileMode.CLAMP);
    }

    private final Shader sourcesPanel = panelGradient(600, 720);
    private final Shader gridPanel = panelGradient(0, 1920);
    private static final int PANEL_ROW = 0x18ffffff, PANEL_SELECTED = 0x487d90a8;

    void sources(Canvas c) {
        Scenery.Source[] entries = Scenery.Source.values();
        int top = (1080 - 232 - entries.length * 96) / 2;
        paint(WHITE);
        p.setShader(sourcesPanel);
        c.drawRoundRect(600, top, 1320, top + 232 + entries.length * 96, 36, 36, p);
        text(c, "背景视频来源", 662, top + 82, 40, WHITE, 550, true);
        int y = top + 124;
        for (int i = 0; i < entries.length; i++, y += 96) {
            boolean on = h.sources.contains(entries[i]);
            boolean selected = i == h.sourceRow;
            box(c, 658, y, 604, 76, 16, selected ? PANEL_SELECTED : PANEL_ROW);
            if (selected) border(c, 658, y, 604, 76);
            text(c, entries[i].title, 690, y + 49, 29, WHITE, 400, selected);
            box(c, 1160, y + 20, 70, 36, 18, on ? ACCENT : 0xff57697b);
            paint(on ? 0xff113538 : WHITE);
            c.drawCircle(1178 + (on ? 34 : 0), y + 38, 13, p);
        }
        text(c, "确定键切换   ·   全部关闭使用静态背景   ·   返回退出", 660, y + 44, 23, SOFT, 610, false);
    }
    boolean leavingShelf, sourceHint;
    final Runnable hideInfo = this::hideSkyInfo;

    void resetMotion() {
        removeCallbacks(hideInfo);
        animate().cancel();
        leavingShelf = false;
        setAlpha(1f);
        setTranslationX(0);
        setTranslationY(0);
    }

    void showSkyInfo() {
        if (leavingShelf || h.mode != SKY || !h.ready || h.fadingOut) return;
        removeCallbacks(hideInfo);
        animate().cancel();
        invalidate();
        animate().alpha(1f).setDuration(400).setInterpolator(NAV).start();
        postDelayed(hideInfo, 4400);
    }

    void hideSkyInfo() {
        removeCallbacks(hideInfo);
        sourceHint = false;
        if (h.mode == SKY && !leavingShelf)
            animate().alpha(0f).setDuration(600).setInterpolator(REVEAL).start();
    }

    void transition(int from, int to) {
        resetMotion();
        leavingShelf = from == SHELF && to == SKY;
        sourceHint = to == SKY;
        if (from == LIVE || to == LIVE) {
            setAlpha(0f);
            setTranslationX(getWidth() * (to == LIVE ? -.065f : .065f));
            animate().alpha(1f).translationX(0).setDuration(300).setInterpolator(NAV).start();
        } else if (leavingShelf) {
            animate().alpha(0f).translationY(28f).setDuration(350).setInterpolator(NAV)
                .withEndAction(() -> {
                    leavingShelf = false;
                    setTranslationY(0);
                    invalidate();
                    if (h.film == null || !h.problem.isEmpty()) setAlpha(1f);
                    else showSkyInfo();
                }).start();
        } else if (to == SKY && h.film != null && h.problem.isEmpty()) {
            setAlpha(0f);
            showSkyInfo();
        } else if (from == SKY && to == SHELF) {
            setAlpha(0f);
            setTranslationY(28f);
            animate().alpha(1f).translationY(0f).setDuration(390).setInterpolator(NAV).start();
        }
    }

    // Only animate the overlay. The SurfaceView remains stationary and keeps decoding.
    float scroll, lift;
    android.animation.ValueAnimator slide, rise;
    void animateRail() {
        if (slide != null)
            slide.cancel();
        slide = android.animation.ValueAnimator.ofFloat(scroll, h.first).setDuration(240);
        slide.setInterpolator(NAV);
        slide.addUpdateListener(v -> {
            scroll = (float) v.getAnimatedValue();
            invalidate();
        });
        slide.start();
    }
    void animateTray() {
        if (rise != null)
            rise.cancel();
        rise = android.animation.ValueAnimator.ofFloat(lift, h.mode == APPS_PAGE ? 1 : 0).setDuration(370);
        rise.setInterpolator(NAV);
        rise.addUpdateListener(v -> {
            lift = (float) v.getAnimatedValue();
            invalidate();
        });
        rise.start();
    }
    void skyHeader(Canvas c) {
        fade(c, 0, 0, 1920, 265, 0x99000000, 0);
        if (h.ready) text(c, h.film.label, 100, 92, 27, WHITE, 850, true);
        text(c, clock(), 1710, 94, 36, WHITE, 155, true);
    }

    void home(Canvas c) {
        boolean apps = h.mode == APPS_PAGE;
        skyHeader(c);
        fade(c, 0, apps ? 235 : 525, 1920, apps ? 845 : 555, 0, 0xf5000000);
        if (rise == null || !rise.isRunning())
            lift = apps ? 1 : 0;
        if (slide == null || !slide.isRunning())
            scroll = h.first;
        int y = 770 - Math.round(261 * lift);
        text(c, "继续观看", 154, y - 32, 32, WHITE, 200, true);
        if (!h.items.isEmpty())
            text(c, (h.focus + 1) + " / " + h.items.size(), 315, y - 32, 22, SOFT, 120, false);
        if (!apps)
            directionHint(c, "沉浸播放", VERTICAL_HINT_X, y - 32, 0);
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
        if (!apps && h.focus == 0)
            directionHint(c, "直播", 43, y + 118, -90);
        if (lift > 0) {
            c.save();
            c.translate(0, 320 * (1 - lift));
            apps(c);
            c.restore();
        } else
            directionHint(c, "常用应用", VERTICAL_HINT_X, 1050, 180);
    }

    // Stable artwork for a title, including offline use.
    private static final int[] DUSK={0xff824363,0xff0f607e,0xffa75136,0xff37635e,0xff544c93,0xff225c57,0xff3f4384};
    private static final int[] HAZE={0xffffb29d,0xffacd6ea,0xffffc278,0xffddcf9f,0xffefb5cd,0xffa5ddc6,0xffaaa4ed};
    private final Path ridge=new Path();
    private void landscape(Canvas c,String title,int x,int y) {
        int seed=title.hashCode(), n=Math.floorMod(seed,DUSK.length);
        c.save();
        c.translate(x,y);
        fade(c,0,0,383,132,DUSK[n],HAZE[n]);
        paint(HAZE[n]);
        c.drawRect(0,131,383,218,p);
        int sx=213+Math.floorMod(seed>>4,116), sy=54+Math.floorMod(seed>>8,29);
        paint(0x20fff8cb);
        c.drawCircle(sx,sy,52,p);
        paint(0xdffff4d3);
        c.drawCircle(sx,sy,23+n,p);
        for (int j=0;j<3;j++) {
            ridge.rewind();
            ridge.moveTo(0,218);
            for (int i=0;i<=24;i++) {
                float height=(float)(Math.sin(i*.27+n+j*2)*18+Math.sin(i*.67+n*3-j)*7);
                ridge.lineTo(i*16,90+j*23+height+((seed>>>i)&7));
            }
            ridge.lineTo(384,218);
            ridge.close();
            paint(j==0?0x60423155:j==1?0x88423457:0xb11c3146);
            c.drawPath(ridge,p);
        }
        c.restore();
    }

    void card(Canvas c, Item item, int x, int y, boolean selected) {
        int brand = Math.max(0, Arrays.asList(APPS).indexOf(item.app));
        if (selected)
            border(c, x, y, 383, 218);
        clip(c, x, y, 383, 218, 16);
        boolean mi=MiBox.APP.equals(item.app);
        c.drawColor(mi?0xff84472f:colors[brand]);
        Bitmap b = art.get(item.art);
        if (b != null) {
            float s = Math.max(383f / b.getWidth(), 218f / b.getHeight());
            float dx = (383 - s * b.getWidth()) / 2, dy = (218 - s * b.getHeight()) / 2;
            paint(WHITE);
            c.drawBitmap(b, null, new RectF(x + dx, y + dy, x + 383 - dx, y + 218 - dy), p);
        } else if (mi) {
            landscape(c,item.title,x,y);
        } else
            icon(c, h.banners.get(item.app), x, y, 383, 216, 0);
        fade(c, x, y + 35, 383, 183, 0, 0xfc030811);
        icon(c, mi ? miMark : h.logos.get(item.app), x + 18, y + 15, 39, 39, mi ? 0 : 8);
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
            box(c, x + 21, y + 199, 340 * percent / 100f, 5, 3, ACCENT);
        }
        text(c, part, x + 20, y + 185, 21, SOFT, percent >= 0 ? 208 : 340, false);
        if (selected) {
            box(c, x + 319, y + 117, 41, 41, 21, WHITE);
            center(c, "▶", x + 340, y + 145, 21, 0xff102338);
        }
        c.restore();
    }
    // Match EasyTV TvPanelStyle.gradient. Replace the home scrim inside the
    // tile so its opacity is applied only once over the video surface.
    private final Paint systemTile = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        systemTile.setShader(panelGradient(0, 254));
        systemTile.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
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
                c.save();
                c.translate(x, y);
                c.drawRoundRect(0, 0, 254, 143, 16, 16, systemTile);
                c.restore();
                if (i == 3)
                    for (int j = 0; j < 4; j++)
                        box(c, x + 100 + j % 2 * 31, y + 44 + j / 2 * 31, 24, 24, 5, ACCENT);
                else {
                    paint(ACCENT);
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
        paint(WHITE);
        p.setShader(gridPanel);
        c.drawRect(0, 0, 1920, 1080, p);
        text(c, "全部应用", 120, 105, 44, WHITE, 600, true);
        if (h.labels.isEmpty()) {
            center(c, "正在加载应用", 960, 540, 30, SOFT);
            return;
        }
        int start = h.grid / 20 * 20;
        text(c, (h.grid + 1) + " / " + h.labels.size(), 1630, 105, 30, SOFT, 230, false);
        for (int i = start; i < Math.min(start + 20, h.labels.size()); i++) {
            int x = 120 + (i % 5) * 340, y = 165 + (i - start) / 5 * 217;
            box(c, x, y, 310, 178, 18, i == h.grid ? PANEL_SELECTED : PANEL_ROW);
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
        // The transparent EasyTV asset has inset artwork. Align its visible left edge with the video.
        tvMark.setBounds(78, 18, 182, 122);
        tvMark.draw(c);
        text(c, "电视直播", 184, 83, 40, WHITE, 400, true);
        directionHint(c, "返回首页", 1500, 83, 90);
        text(c, clock(), 1710, 83, 33, WHITE, 145, true);
        if (!h.ready) {
            box(c, 96, 140, 1136, 639, 20, 0xff102536);
            center(c, h.problem.isEmpty() ? "正在加载直播" : h.problem, 664, 473, 30, SOFT);
        } else {
            box(c, 370, 49, 102, 41, 12, 0x4d061623);
            box(c, 384, 64, 11, 11, 6, LIVE_GREEN);
            text(c, "直播", 406, 78, 22, WHITE, 61, true);
        }
        int cur = h.current();
        String station = h.last.optString("station", "电视直播");
        JSONArray row = h.guide.optJSONArray(cur);
        text(c, row == null ? station : row.optString(2), 96, 869, 42, WHITE, 882, true);
        if (row != null) {
            text(c, station, 1005, 865, 24, ACCENT, 240, false);
            long start = row.optLong(0), end = row.optLong(1);
            text(c, time.format(new Date(start)), 96, 944, 24, SOFT, 95, false);
            text(c, time.format(new Date(end)), 1153, 944, 24, SOFT, 100, false);
            box(c, 186, 929, 944, 7, 4, 0x50ffffff);
            box(c, 186, 929, 944f * (System.currentTimeMillis() - start) / (end - start), 7, 4, ACCENT);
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
            int color = now ? ACCENT : r.optLong(1) <= System.currentTimeMillis() ? MUTED : WHITE;
            if (now)
                box(c, x, y, 545, 76, 15, 0xff174049);
            text(c, time.format(new Date(r.optLong(0))), x + 16, y + 47, 23, color, 85, false);
            box(c, x + 103, y + 33, 10, 10, 5, now ? LIVE_GREEN : MUTED);
            if (j < 7 && ix + 1 < h.guide.length())
                box(c, x + 107, y + 49, 2, 58, 1, 0x44778290);
            text(c, r.optString(2), x + 135, y + 47, 25, color, now ? 301 : 397, now);
            if (now)
                text(c, "直播中", x + 456, y + 47, 21, LIVE_GREEN, 85, false);
        }
        box(c, x, 890, 546, 2, 1, 0x22ffffff);
        text(c, "↑ ↓   浏览节目单       确定   打开电视直播", x, 956, 24, SOFT, 570, false);
    }
}
