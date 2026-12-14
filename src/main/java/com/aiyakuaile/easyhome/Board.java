package com.aiyakuaile.easyhome;

import static com.aiyakuaile.easyhome.History.*;
import static com.aiyakuaile.easyhome.Home.*;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONArray;

final class Board extends FrameLayout {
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
    static final String[] names = {"哔哩哔哩", "酷喵", "腾讯视频"};
    static final int[] colors = {0xffa6446b, 0xff026b97, 0xff17776e};
    private static final int LIVE_GREEN = 0xff4ddbb2;
    private final Drawable tvMark, miMark;
    private final PlayingBars bars;
    private final HintLayer hints;

    Board(Home activity) {
        super(activity);
        h = activity;
        sourcePanel = new SourcePanel(this);
        favoritesPage = new PageContent(false);
        catalogPage = new PageContent(true);
        addView(favoritesPage, -1, -1);
        addView(catalogPage, -1, -1);
        hints = new HintLayer();
        addView(hints, -1, -1);
        tvMark = activity.getDrawable(R.drawable.easytv_mark);
        miMark = activity.getDrawable(R.drawable.xiaomi);
        setWillNotDraw(false);
        bars = new PlayingBars(activity);
        addView(bars, new FrameLayout.LayoutParams(44, 36));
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

    // Keep hint-only frames independent of poster and app rendering.
    private final class HintLayer extends View {
        private final Hint immersive = new Hint("沉浸播放", VERTICAL_HINT_X, 738, 0);
        private final Hint live = new Hint("直播", 43, 888, -90);
        private final Hint apps = new Hint("常用应用", VERTICAL_HINT_X, 1050, 180);
        private final Hint all = new Hint("全部应用", VERTICAL_HINT_X, 1049, 180);
        private final Hint back = new Hint("常用应用", VERTICAL_HINT_X, 101, 0);
        private final Hint[] hints = {immersive, live, apps, all, back};
        private int page = -1;
        private long readyAt;

        HintLayer() { super(h); }

        void sync() {
            long now = android.os.SystemClock.uptimeMillis();
            if (page != h.mode) {
                page = h.mode;
                readyAt = now + (gridMoving ? 430 : shelfMotion != null && shelfMotion.isRunning() ? 370 : 290);
            }
            boolean shelf = page == SHELF;
            boolean browsing = h.favorites.editing == null;
            immersive.target(shelf, now, readyAt);
            live.target(shelf && h.focus == 0, now, readyAt);
            apps.target(shelf, now, readyAt);
            all.target(page == APPS_PAGE && browsing, now, readyAt);
            back.target(page == GRID && h.grid < 5 && browsing, now, readyAt);
            if (rise != null && rise.isRunning()) invalidate();
        }

        void reset() {
            page = -1;
            for (Hint hint : hints) {
                hint.show = false;
                hint.amount = hint.from = 0f;
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            long now = android.os.SystemClock.uptimeMillis();
            c.save();
            c.scale(getWidth() / 1920f, getHeight() / 1080f);
            for (Hint hint : hints) hint.draw(c, now);
            c.restore();
        }

        private final class Hint {
            final String label;
            final float x, baseline, angle;
            boolean show;
            long start;
            float amount, from;

            Hint(String label, float x, float baseline, float angle) {
                this.label = label;
                this.x = x;
                this.baseline = baseline;
                this.angle = angle;
            }

            void target(boolean visible, long now, long earliest) {
                if (visible == show) return;
                show = visible;
                from = amount;
                start = show && amount == 0f ? Math.max(now + 140, earliest) : now;
                invalidate();
            }

            void draw(Canvas c, long now) {
                if (now < start && show) {
                    postInvalidateDelayed(start - now);
                    return;
                }
                float goal = show ? 1f : 0f;
                if (amount != goal) {
                    float t = Math.min(1f, (now - start) / (show ? 320f : 130f));
                    amount = from + (goal - from) * NAV.getInterpolation(t);
                    if (t < 1f) postInvalidateOnAnimation();
                    else amount = goal;
                }
                if (amount <= 0f) return;
                float offset = 9f * (1f - amount);
                float y = baseline + (angle == 180 ? -offset : angle == 0 ? offset : 0);
                if (this == immersive || this == live) y -= 284 * lift;
                if (this == all) y += 320 * (1f - lift);
                int layer = c.save();
                if (amount < 1f)
                    c.saveLayerAlpha(x - 18, y - 38, x + 184, y + 14, Math.round(255 * amount));
                directionHint(c, label, x + (angle == -90 ? offset : 0), y, angle);
                c.restoreToCount(layer);
            }
        }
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
        if (tvExit) {
            fade(c, 0, 0, 1920, 265, 0x99000000, 0);
            fade(c, 0, 525 - 208 * lift, 1920, 555 + 208 * lift, 0, Math.round(245 - 97 * lift) << 24);
        } else if (sourcePanel.active())
            sourcePanel.draw(c);
        else if (h.mode == LIVE)
            live(c);
        else if (gridMoving)
            drawGridBackdrop(c, gridProgress);
        else if (h.mode == GRID) {
            drawGridBackdrop(c, 1f);
            grid(c);
        }
        else if (h.mode != SKY || leavingShelf)
            home(c);
        else
            drawSkyInfo(c, 1f, skyHints);
        hints.sync();
        if (h.favorites.editing != null && !h.favorites.moving) editMenu(c);
        c.restore();
    }

    // Same left-to-right surface and edge opacity as EasyTV TvPanelStyle.gradient.
    private static Shader panelGradient(float left, float width) {
        return new LinearGradient(left, 0, left + width, 0,
            new int[] {0xc70f141b, 0xc70f141b, 0xa60f141b},
            new float[] {0f, .9f, 1f}, Shader.TileMode.CLAMP);
    }

    private final SourcePanel sourcePanel;
    private final Shader gridPanel = panelGradient(0, 1920);
    private static final int PANEL_ROW = 0x18ffffff, PANEL_SELECTED = 0x487d90a8;

    // Keep both sets of cards in separate display lists while they crossfade.
    // The gradients stay in screen coordinates and never slide with the cards.
    private final class PageContent extends View {
        final boolean catalog;
        PageContent(boolean catalog) {
            super(h);
            this.catalog = catalog;
            setVisibility(INVISIBLE);
        }
        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(getWidth() / 1920f, getHeight() / 1080f);
            if (catalog) grid(c);
            else {
                headerText(c, 1f, WHITE, WHITE);
                lowerShelf(c);
            }
            c.restore();
        }
    }

    private final PageContent favoritesPage, catalogPage;
    private android.animation.ValueAnimator gridMotion;
    private float gridProgress;
    private boolean gridMoving, tvExit;

    // Reuse the foreground display list. Neither the video nor the screen-space
    // gradients should travel with the posters, header and direction hints.
    void slideContentToTv(long duration, Runnable launch) {
        animate().cancel();
        setTranslationX(0f);
        setAlpha(1f);
        tvExit = true;
        favoritesPage.setTranslationY(0f);
        favoritesPage.setAlpha(1f);
        favoritesPage.setVisibility(VISIBLE);
        favoritesPage.invalidate();
        invalidate();
        float dx = getWidth() * .24f;
        hints.animate().translationX(dx).alpha(0f).setDuration(duration).setInterpolator(REVEAL).start();
        favoritesPage.animate().translationX(dx).alpha(0f).setDuration(duration)
            .setInterpolator(REVEAL).withEndAction(launch).start();
    }

    private void drawGridBackdrop(Canvas c, float progress) {
        if (progress < 1f) {
            // Compensate for the incoming panel's own opacity to avoid a dip in brightness.
            float weight = (1 - progress) / (1 - .76f * progress);
            fade(c, 0, 0, 1920, 265, Math.round(153 * weight) << 24, 0);
            fade(c, 0, 317, 1920, 763, 0, Math.round(148 * weight) << 24);
        }
        paint(WHITE);
        p.setShader(gridPanel);
        p.setAlpha(Math.round(255 * progress));
        c.drawRect(0, 0, 1920, 1080, p);
    }

    private void finishGridMotion() {
        gridMoving = false;
        favoritesPage.setVisibility(INVISIBLE);
        catalogPage.setVisibility(INVISIBLE);
    }

    private void animateGrid(float start, boolean opening) {
        float target = opening ? 1f : 0f;
        gridMoving = true;
        gridProgress = start;
        if (rise != null) rise.cancel();
        lift = 1f;
        favoritesPage.setVisibility(VISIBLE);
        catalogPage.setVisibility(VISIBLE);
        favoritesPage.invalidate();
        catalogPage.invalidate();
        gridMotion = android.animation.ValueAnimator.ofFloat(start, target);
        gridMotion.setDuration(Math.max(1, Math.round(540 * Math.abs(target - start))));
        gridMotion.setInterpolator(REVEAL);
        gridMotion.addUpdateListener(v -> {
            gridProgress = (float) v.getAnimatedValue();
            float t = gridProgress;
            favoritesPage.setTranslationY(-getHeight() * .15f * t);
            catalogPage.setTranslationY(getHeight() * .18f * (1f - t));
            favoritesPage.setAlpha(Math.max(0f, 1f - t / .73f));
            catalogPage.setAlpha(Math.max(0f, (t - .27f) / .73f));
            if (v.getAnimatedFraction() >= 1f) finishGridMotion();
            invalidate();
        });
        gridMotion.start();
    }

    void refreshCatalog() {
        if (gridMoving) {
            favoritesPage.invalidate();
            catalogPage.invalidate();
        }
        invalidate();
    }

    void drawSkyInfo(Canvas c, float opacity, float hint) {
        if (!h.problem.isEmpty()) {
            center(c, h.problem, 960, 545, 30, Color.argb(Math.round(255 * opacity),255,255,255));
        } else if (h.ready && h.film != null) {
            skyHeader(c, opacity, SKY_SCALE);
        }
        if (hint > 0f && (h.ready || !h.problem.isEmpty())) {
            int save = c.save();
            if (opacity * hint < 1f)
                c.saveLayerAlpha(810, 940, 1110, 1000, Math.round(255 * opacity * hint));
            // Center both labels as one group, including the two chevrons.
            directionHint(c, "设置", 834, 984, 0);
            directionHint(c, "继续观看", 968, 984, 180);
            c.restoreToCount(save);
        }
    }

    boolean leavingShelf;
    private float skyHints;
    // One animation drives every unpinned element. Pinned elements only follow page transitions.
    private float timedOpacity = 1f;
    private android.animation.ValueAnimator infoFade;
    private final Runnable hideInfo = () -> fadeTimedInfo(false);

    private void fadeTimedInfo(boolean reveal) {
        float hintsAtStart = skyHints;
        infoFade = android.animation.ValueAnimator.ofFloat(timedOpacity, reveal ? 1f : 0f);
        infoFade.setDuration(reveal ? 400 : 600);
        infoFade.setInterpolator(reveal ? NAV : REVEAL);
        infoFade.addUpdateListener(v -> {
            timedOpacity = (float) v.getAnimatedValue();
            if (!reveal) skyHints = hintsAtStart * (1f - v.getAnimatedFraction());
            invalidate();
        });
        infoFade.start();
    }

    private android.animation.ValueAnimator shelfMotion;
    private static final long SKY_INFO_MS = 10_000L;
    private static final float SKY_SCALE = 1.48f;
    private float shelfVisibility = 1f;
    private float headerOpacity = 1f;

    // A single eased fraction drives the shelf and both text anchors. The scrim stays fixed.
    private void animateShelf(boolean leaving, float start) {
        shelfVisibility = start;
        shelfMotion = android.animation.ValueAnimator.ofFloat(start, leaving ? 0f : 1f);
        final float initialOpacity = headerOpacity;
        final float initialTimed = timedOpacity;
        shelfMotion.setDuration(Math.max(1, Math.round(480 * (leaving ? start : 1f - start))));
        shelfMotion.setInterpolator(NAV);
        shelfMotion.addUpdateListener(v -> {
            shelfVisibility = (float) v.getAnimatedValue();
            // Reveal a previously hidden header early enough to see it shrink.
            headerOpacity = Math.min(1f, initialOpacity + v.getAnimatedFraction() * 2.5f);
            timedOpacity = Math.min(1f, initialTimed + v.getAnimatedFraction() * 2.5f);
            if (leaving && v.getAnimatedFraction() >= 1f && leavingShelf) {
                leavingShelf = false;
                showSkyInfo();
            }
            invalidate();
        });
        shelfMotion.start();
    }

    void resetMotion() {
        if (tvExit) {
            tvExit = false;
            for (View layer : new View[] {favoritesPage, hints}) {
                layer.animate().cancel();
                layer.setTranslationX(0f);
                layer.setAlpha(1f);
            }
            invalidate();
        }
        hints.reset();
        sourcePanel.reset();
        resetPageMotion();
    }

    private void resetPageMotion() {
        if (shelfMotion != null) shelfMotion.cancel();
        shelfVisibility = 1f;
        headerOpacity = timedOpacity = 1f;
        bars.hide();
        if (gridMotion != null) gridMotion.cancel();
        finishGridMotion();
        cancelInfoTimeout();
        animate().cancel();
        leavingShelf = false;
        setAlpha(1f);
        setTranslationX(0);
        setTranslationY(0);
    }

    private void cancelInfoTimeout() {
        removeCallbacks(hideInfo);
        if (infoFade != null) {
            infoFade.cancel();
            infoFade = null;
        }
    }

    void showSkyInfo() {
        if (sourcePanel.active() || leavingShelf || h.mode != SKY || !h.ready || h.fadingOut) return;
        cancelInfoTimeout();
        animate().cancel();
        invalidate();
        boolean revealing = timedOpacity < 1f || getAlpha() < 1f;
        if (timedOpacity < 1f) fadeTimedInfo(true);
        if (getAlpha() < 1f) animate().alpha(1f).setDuration(400).setInterpolator(NAV).start();
        postDelayed(hideInfo, SKY_INFO_MS + (revealing ? 400 : 0));
    }

    void hideSkyInfo() {
        cancelInfoTimeout();
        if (h.mode == SKY && !leavingShelf)
            animate().alpha(0f).setDuration(600).setInterpolator(REVEAL)
                .withEndAction(() -> skyHints = 0f).start();
    }

    void transition(int from, int to) {
        float previousShelf = from == SKY && !leavingShelf ? 0f : shelfVisibility;
        float previousAlpha = getAlpha() * headerOpacity;
        float oldGrid = gridMoving ? gridProgress : from == GRID ? 1f : 0f;
        float oldHint = skyHints, oldTimed = timedOpacity;
        boolean panelChange = (from == SKY && to == SOURCES) || (from == SOURCES && to == SKY);
        if (!panelChange) sourcePanel.reset();
        resetPageMotion();
        if (from == SKY && (to == SHELF || to == SOURCES)) timedOpacity = oldTimed;
        leavingShelf = from == SHELF && to == SKY;
        skyHints = to == SKY ? 1f : 0f;
        if (panelChange) {
            sourcePanel.transition(to == SOURCES, previousAlpha, oldHint);
        } else if ((from == GRID && to == APPS_PAGE) || (from == APPS_PAGE && to == GRID)) {
            animateGrid(oldGrid, to == GRID);
        } else if (from == LIVE || to == LIVE) {
            setAlpha(0f);
            setTranslationX(getWidth() * (to == LIVE ? -.065f : .065f));
            animate().alpha(1f).translationX(0).setDuration(300).setInterpolator(NAV).start();
        } else if (leavingShelf) {
            headerOpacity = previousAlpha;
            animateShelf(true, previousShelf);
        } else if (to == SKY && h.film != null && h.problem.isEmpty()) {
            setAlpha(0f);
            showSkyInfo();
        } else if (from == SKY && to == SHELF) {
            headerOpacity = previousAlpha;
            animateShelf(false, previousShelf);
        }
    }

    // Only animate the overlay. The SurfaceView remains stationary and keeps decoding.
    float scroll, lift;
    android.animation.ValueAnimator slide, rise;
    private int previousFocus = -1;
    private float focusAmount = 1f;
    private android.animation.ValueAnimator zoom;

    void animateFocus(int old) {
        if (zoom != null) zoom.cancel();
        previousFocus = old;
        focusAmount = 0f;
        zoom = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(210);
        zoom.setInterpolator(NAV);
        zoom.addUpdateListener(v -> {
            focusAmount = (float) v.getAnimatedValue();
            invalidate();
        });
        zoom.start();
    }

    void animateRail() {
        if (slide != null)
            slide.cancel();
        long duration = Math.abs(scroll - h.first) > 1f ? 370 : 240;
        slide = android.animation.ValueAnimator.ofFloat(scroll, h.first).setDuration(duration);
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
    void skyHeader(Canvas c, float visibility, float scale) {
        float title = visibility * (h.pinnedSky.contains(SkyElement.TITLE) ? 1f : timedOpacity);
        float clock = visibility * (h.pinnedSky.contains(SkyElement.CLOCK) ? 1f : timedOpacity);
        float shade = Math.max(title, clock);
        if (shade <= 0f) return;
        fade(c, 0, 0, 1920, 265, Math.round(153 * shade) << 24, 0);
        headerText(c, scale, Color.argb(Math.round(255 * title), 255, 255, 255),
            Color.argb(Math.round(255 * clock), 255, 255, 255));
    }

    private void headerText(Canvas c, float scale, int color, int clockColor) {
        if (h.ready && h.film != null) {
            c.save();
            c.scale(scale, scale, 100, 81);
            text(c, h.film.label, 100, 92, 27, color, 850, true);
            c.restore();
        }
        c.save();
        c.scale(scale, scale, 1820, 81);
        paint(clockColor);
        p.setTextSize(36);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(clock(), 1820, 94, p);
        c.restore();
    }

    void home(Canvas c) {
        skyHeader(c, headerOpacity, 1f + (SKY_SCALE - 1f) * (1f - shelfVisibility));
        if (shelfVisibility <= 0f) return;
        if (shelfVisibility >= 1f) {
            lowerShelf(c);
            return;
        }
        int layer = c.saveLayerAlpha(0, 300, 1920, 1080, Math.round(255 * shelfVisibility));
        c.translate(0, 28f * (1f - shelfVisibility));
        lowerShelf(c);
        c.restoreToCount(layer);
    }

    private void lowerShelf(Canvas c) {
        boolean apps = h.mode == APPS_PAGE || h.mode == GRID;

        if (rise == null || !rise.isRunning())
            lift = apps ? 1 : 0;
        if (slide == null || !slide.isRunning())
            scroll = h.first;
        int alpha = Math.round(245 - 97 * lift);
        if (!gridMoving && !tvExit) fade(c, 0, 525 - 208 * lift, 1920, 555 + 208 * lift, 0, alpha << 24);
        int y = 770 - Math.round(284 * lift);
        text(c, "继续观看", 154, y - 32, 32, WHITE, 200, true);
        if (!h.items.isEmpty())
            text(c, (h.focus + 1) + " / " + h.items.size(), 315, y - 32, 22, SOFT, 120, false);
        if (h.items.isEmpty()) {
            box(c, 154, y, 1612, 218, 20, 0xa61a2b3b);
            center(c, "在哔哩哔哩、酷喵或腾讯视频观看后，可在这里继续播放", 960, y + 119, 29, WHITE);
            if (!apps)
                border(c, 154, y, 1612, 218);
        } else {
            int layer = c.saveLayer(0, y - 18, 1920, y + 240, null);
            // The return key can scroll several screens. Draw the current viewport throughout.
            int visibleStart = Math.round(scroll);
            for (int i = Math.max(0, visibleStart - 1); i < Math.min(visibleStart + 5, h.items.size()); i++) {
                int x = 154 + Math.round((i - scroll) * 410);
                float amount = i == h.focus ? focusAmount : i == previousFocus ? 1f - focusAmount : 0f;
                float scale = 1f + .03f * amount * (1f - lift);
                c.save();
                c.scale(scale, scale, x + 191.5f, y + 109);
                card(c, h.items.get(i), x, y, i == h.focus && !apps);
                c.restore();
            }
            c.drawRect(0, y - 18, 1920, y + 240, edges);
            c.restoreToCount(layer);
        }
        if (lift > 0) {
            c.save();
            c.translate(0, 320 * (1 - lift));
            apps(c);
            c.restore();
        }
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
    private float appScroll;
    private android.animation.ValueAnimator appSlide;
    void scrollApps() {
        if (appSlide != null) appSlide.cancel();
        appSlide = android.animation.ValueAnimator.ofFloat(appScroll, h.favorites.first).setDuration(280);
        appSlide.setInterpolator(NAV);
        appSlide.addUpdateListener(v -> {
            appScroll = (float) v.getAnimatedValue();
            invalidate();
        });
        appSlide.start();
    }

    private final Paint edges = new Paint();
    {
        edges.setShader(new LinearGradient(0, 0, 1920, 0, new int[] {0, WHITE, WHITE, 0},
            new float[] {0, .07f, .93f, 1}, Shader.TileMode.CLAMP));
        edges.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    int railLeft() {
        int gaps = Math.min(Favorites.VISIBLE - 1, h.favorites.pins.size());
        return 960 - 127 - Math.round(gaps * railStep() / 2);
    }

    float railStep() {
        return h.favorites.pins.size() + 1 < Favorites.VISIBLE ? 280f : (1612f - 254) / (Favorites.VISIBLE - 1);
    }

    private final Path gear = makeGear();
    private final Paint gearStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        gearStroke.setColor(0xfff3f5f7);
        gearStroke.setStyle(Paint.Style.STROKE);
        gearStroke.setStrokeJoin(Paint.Join.ROUND);
        gearStroke.setStrokeWidth(6.6f);
    }

    private static Path makeGear() {
        Path outline = new Path();
        Matrix turn = new Matrix();
        turn.setRotate(-45);
        outline.moveTo(-10.33f, -24.94f);
        for (int tooth = 0; tooth < 8; tooth++) {
            outline.quadTo(-7.4f, -26, -6.8f, -28.8f);
            outline.lineTo(-5.8f, -33);
            outline.quadTo(-5.3f, -35, -3.2f, -35);
            outline.lineTo(3.2f, -35);
            outline.quadTo(5.3f, -35, 5.8f, -33);
            outline.lineTo(6.8f, -28.8f);
            outline.quadTo(7.4f, -26, 10.33f, -24.94f);
            outline.transform(turn);
        }
        outline.close();
        return outline;
    }

    private void drawSettings(Canvas c, float cx, float cy) {
        c.save();
        c.translate(cx, cy);
        paint(0xdc101318);
        c.drawPath(gear, p);
        c.drawPath(gear, gearStroke);
        c.drawCircle(0, 0, 10.5f, gearStroke);
        c.restore();
    }

    void apps(Canvas c) {
        Favorites f = h.favorites;
        int left = railLeft(), size = f.pins.size() + 1;
        text(c, f.moving ? "移动位置" : "常用应用", left, 775, 32, WHITE, 200, true);
        if (size > Favorites.VISIBLE || f.moving)
            text(c, (f.cursor + 1) + " / " + (f.moving ? size - 1 : size), left + 161, 775, 22, SOFT, 120, false);
        if (f.moving)
            text(c, "左右移动    确定保存    返回取消", 1410, 775, 23, WHITE, 366, false);
        else if (f.cursor < size - 1)
            text(c, "长按确定编辑", 1628, 775, 23, WHITE, 155, false);
        int layer = size > Favorites.VISIBLE ? c.saveLayer(0, 774, 1920, 1020, null) : -1;
        int y = 810;
        for (int i = 0; i < size; i++) {
            int x = left + Math.round((i - appScroll) * railStep());
            if (x < -272 || x > 1938) continue;
            c.save();
            if (i == f.cursor) {
                c.scale(1.03f, 1.03f, x + 127, y + 71.5f);
                border(c, x, y, 254, 143);
            }
            String label = "设置";
            if (i < size - 1) {
                String id = f.pins.get(i);
                label = f.labels.get(id);
                Drawable banner = h.banners.get(id);
                if (banner != null && banner.getIntrinsicWidth() > 1.3f * banner.getIntrinsicHeight())
                    icon(c, banner, x, y, 254, 143, 17);
                else {
                    int n = Math.floorMod(id.hashCode(), DUSK.length);
                    paint(WHITE);
                    p.setShader(new LinearGradient(x,y,x+254,y+143,DUSK[n],HAZE[n],Shader.TileMode.CLAMP));
                    c.drawRoundRect(x,y,x+254,y+143,17,17,p);
                    icon(c, h.logos.get(id), x+87, y+31, 80, 80, 16);
                }
            } else {
                box(c,x,y,254,143,17,0x7a2f3845);
                drawSettings(c, x + 127, y + 71.5f);
            }
            if (i >= f.first && i < f.first + Favorites.VISIBLE)
                center(c, label.length() > 11 ? label.substring(0,10) + "…" : label, x+127, 990, 24, WHITE);
            c.restore();
        }
        if (layer >= 0) {
            c.drawRect(0,774,1920,1020,edges);
            c.restoreToCount(layer);
        }
    }

    void editMenu(Canvas c) {
        Favorites f = h.favorites;
        boolean grid = h.mode == GRID;
        int cx = grid ? 275 + h.grid % 5 * 340 : railLeft() + Math.round((f.cursor - f.first) * railStep()) + 127;
        int x = Math.max(40, Math.min(1484,cx - 198));
        int rows = f.canMove() ? 2 : 1, height = 100 + rows * 78;
        int top = 165 + (h.grid % 20 / 5) * 217;
        int y = !grid ? 731 - height : top < 500 ? top + 208 : top - height - 30;
        c.drawColor(0x6002050a);
        box(c,x,y,396,height,28,0xfa171c25);
        text(c,f.labels.get(f.editing),x+34,y+54,24,SOFT,328,true);
        for (int i = 0; i < rows; i++) {
            boolean active = i == f.choice;
            int row = y + 80 + i * 78;
            if (active) box(c,x+17,row,362,76,16,ACCENT);
            String action = i == 1 ? "移动位置" : f.pins.contains(f.editing) ? "取消固定" : "固定到常用";
            text(c,action,x+48,row+49,29,active ? 0xff121720 : WHITE,300,active);
        }
    }
    private android.animation.ValueAnimator gridZoom;
    private int oldGridFocus = -1;
    private float gridFocusAmount = 1f;

    void animateGridFocus(int old) {
        if (gridZoom != null) gridZoom.cancel();
        oldGridFocus = old;
        gridFocusAmount = 0f;
        gridZoom = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(210);
        gridZoom.setInterpolator(NAV);
        gridZoom.addUpdateListener(v -> {
            gridFocusAmount = (float) v.getAnimatedValue();
            if (gridMoving) catalogPage.invalidate();
            else invalidate();
        });
        gridZoom.start();
    }

    void grid(Canvas c) {
        text(c, "全部应用", 120, 105, 44, WHITE, 600, true);
        if (h.labels.isEmpty()) {
            center(c, "正在加载应用", 960, 540, 30, SOFT);
            return;
        }
        int start = h.grid / 20 * 20;
        text(c, (h.grid + 1) + " / " + h.labels.size(), 1630, 105, 30, SOFT, 230, false);
        for (int i = start; i < Math.min(start + 20, h.labels.size()); i++) {
            int x = 120 + (i % 5) * 340, y = 165 + (i - start) / 5 * 217;
            float zoom = i == h.grid ? gridFocusAmount : i == oldGridFocus ? 1f - gridFocusAmount : 0f;
            c.save();
            c.scale(1f + .03f * zoom, 1f + .03f * zoom, x + 155, y + 89);
            box(c, x, y, 310, 178, 18, i == h.grid ? PANEL_SELECTED : PANEL_ROW);
            if (i == h.grid)
                border(c, x, y, 310, 178);
            icon(c, h.logos.get(h.packages.get(i)), x + 109, y + 19, 92, 92, 15);
            if (h.favorites.pins.contains(h.packages.get(i)))
                text(c, "已固定", x+226, y+34, 20, ACCENT, 78, false);
            String name = h.labels.get(i);
            center(c, name.length() > 11 ? name.substring(0, 10) + "…" : name, x + 155, y + 151, 25, WHITE);
            c.restore();
        }
    }
    // Keep the 1.1 s EasyTV wave in its own display list so the EPG stays static.
    private static final class PlayingBars extends View {
        private static final float[] BASE = {3.8f, 5f, 3.4f}, TRAVEL = {5.2f, 6.8f, 5.3f};
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Home home;

        PlayingBars(Home h) {
            super(h);
            home = h;
            ink.setColor(WHITE);
            setPivotX(22);
            setPivotY(18);
            setAlpha(0f);
        }
        void hide() {
            setAlpha(0f);
        }
        void showAt(float x, float y, float sx, float sy) {
            setScaleX(sx);
            setScaleY(sy);
            setTranslationX(x * sx - 22);
            setTranslationY(y * sy - 18);
            if (getAlpha() == 0f) {
                setAlpha(1f);
                invalidate();
            }
        }
        @Override protected void onDraw(Canvas c) {
            if (getAlpha() == 0f || !home.visible || home.mode != LIVE || !home.ready
                    || home.player == null || !home.player.isPlaying()) return;
            double phase = (android.os.SystemClock.uptimeMillis() % 1100L) / 1100d;
            for (int i = 0; i < 3; i++) {
                double wave = (1 - Math.cos((phase + i * .24) * 2 * Math.PI)) / 2;
                float half = (BASE[i] + TRAVEL[i] * (float) wave) * 1.2f;
                float x = 22 + (i - 1) * 11.52f;
                c.drawRoundRect(x - 3.36f, 18 - half, x + 3.36f, 18 + half, 3.36f, 3.36f, ink);
            }
            postInvalidateOnAnimation();
        }
    }

    private static final int LIVE_SOFT = 0xffc4c9d1, LIVE_MUTED = 0xff8c929c;
    // One opaque, full-viewport gradient behind both the guide and the preview.
    private final Shader liveSky =
        new RadialGradient(330, -100, 1770, new int[] {0xff23262b, 0xff16191e, 0xff0e1014, 0xff090b0e},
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
            box(c, 96, 140, 1136, 639, 20, 0xff16191e);
            center(c, h.problem.isEmpty() ? "正在加载直播" : h.problem, 664, 473, 30, LIVE_SOFT);
        } else {
            box(c, 370, 49, 102, 41, 12, 0x12ffffff);
            box(c, 384, 64, 11, 11, 6, LIVE_GREEN);
            text(c, "直播", 406, 78, 22, WHITE, 61, true);
        }
        int cur = h.current();
        int activeRow = cur - h.guideTop;
        if (cur >= 0 && activeRow >= 0 && activeRow < 8 && h.visible && h.ready
                && h.player != null && h.player.isPlaying()) {
            bars.showAt(1784, 248 + 81 * activeRow, getWidth() / 1920f, getHeight() / 1080f);
        } else {
            bars.hide();
        }
        String station = h.last.optString("station", "电视直播");
        JSONArray row = h.guide.optJSONArray(cur);
        text(c, row == null ? station : row.optString(2), 96, 869, 42, WHITE, 882, true);
        if (row != null) {
            text(c, station, 1005, 865, 24, ACCENT, 240, false);
            long start = row.optLong(0), end = row.optLong(1);
            text(c, time.format(new Date(start)), 96, 944, 24, LIVE_SOFT, 95, false);
            text(c, time.format(new Date(end)), 1153, 944, 24, LIVE_SOFT, 100, false);
            box(c, 186, 929, 944, 7, 4, 0x42ffffff);
            box(c, 186, 929, 944f * (System.currentTimeMillis() - start) / (end - start), 7, 4, ACCENT);
            JSONArray next = h.guide.optJSONArray(cur + 1);
            if (next != null)
                text(c, "接下来    " + time.format(new Date(next.optLong(0))) + "    " + next.optString(2),
                    96, 1011, 25, LIVE_SOFT, 1136, false);
        } else
            text(c, "按确定进入电视直播", 96, 943, 26, LIVE_SOFT, 900, false);
        int x = 1280;
        text(c, "节目单", x, 180, 34, WHITE, 220, true);
        JSONArray top = h.guide.optJSONArray(h.guideTop);
        if (top != null)
            text(c, day.format(new Date(top.optLong(0))), 1670, 180, 23, LIVE_SOFT, 167, false);
        else
            text(c, "暂无节目单", x, 280, 27, LIVE_MUTED, 510, false);
        for (int j = 0; j < 8; j++) {
            int ix = h.guideTop + j, y = 210 + 81 * j;
            JSONArray r = h.guide.optJSONArray(ix);
            if (r == null)
                break;
            boolean now = ix == cur;
            boolean past = r.optLong(1) <= System.currentTimeMillis();
            if (now)
                box(c, x, y, 545, 76, 15, 0x1cffffff);
            text(c, time.format(new Date(r.optLong(0))), x + 16, y + 47, 23, now ? ACCENT : past ? LIVE_MUTED : LIVE_SOFT, 85, false);
            box(c, x + 103, y + 33, 10, 10, 5, now ? LIVE_GREEN : LIVE_MUTED);
            if (j < 7 && ix + 1 < h.guide.length())
                box(c, x + 107, y + 49, 2, 58, 1, 0x24ffffff);
            text(c, r.optString(2), x + 135, y + 47, 25, past ? LIVE_MUTED : WHITE, now ? 334 : 397, now);
        }
        box(c, x, 890, 546, 2, 1, 0x22ffffff);
        text(c, "↑ ↓   浏览节目单       确定   打开电视直播", x, 956, 24, LIVE_SOFT, 570, false);
    }
}
