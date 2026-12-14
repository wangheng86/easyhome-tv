package com.aiyakuaile.easyhome;

import static com.aiyakuaile.easyhome.History.*;

import com.aiyakuaile.easyhome.Scenery.Source;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.animation.PathInterpolator;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.extractor.Extractor;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class Home extends Activity {
    static final int SKY = -1, SHELF = 0, APPS_PAGE = 1, LIVE = 2, GRID = 3, SOURCES = 4;
    static final Uri LAST = Uri.parse("content://com.aiyakuaile.tvlive.preview/last");
    final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService boxWorker=Executors.newSingleThreadExecutor();
    private boolean openingBox, movedSinceResume;
    private int boxSession;
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final List<String> packages = new ArrayList<>(), labels = new ArrayList<>();
    final Map<String, Drawable> logos = new HashMap<>(), banners = new HashMap<>();
    List<Item> items = new ArrayList<>();
    FrameLayout root;
    SurfaceView screen;
    View skyShade;
    private static final long TV_EXIT_MS = 680;
    static final PathInterpolator REVEAL = new PathInterpolator(.42f, 0f, .58f, 1f);
    static final PathInterpolator NAV = new PathInterpolator(.22f, .61f, .36f, 1f);
    boolean fadingOut;
    Board board;
    ExoPlayer player;
    DefaultHttpDataSource.Factory http;
    boolean liveSource;
    int catalogGeneration;
    boolean scanning;
    final ExecutorService catalog = Executors.newSingleThreadExecutor();
    JSONObject last = new JSONObject();
    JSONArray guide = new JSONArray();
    String problem = "";
    boolean visible, pressed, removed, ready;
    Favorites favorites;
    int mode, focus, first, scene, guideTop, grid, stamp;
    final EnumSet<Source> sources = EnumSet.noneOf(Source.class);
    List<Scenery> filmOrder = Collections.emptyList();
    Scenery film;
    int settingsRow, failures;
    enum SkyElement {
        TITLE("视频标题", "keepSkyTitle"),
        CLOCK("时钟", "keepSkyClock");

        final String label, key;
        SkyElement(String label, String key) {
            this.label = label;
            this.key = key;
        }
    }
    final EnumSet<SkyElement> pinnedSky = EnumSet.noneOf(SkyElement.class);
    long filmStarted, resumedAt;
    boolean macHalfRate, macUnavailable;
    int lastRendered, lastDropped;
    final Runnable monitorMac = new Runnable() {
        @Override public void run() {
            if (!visible || !ready || liveSource || fadingOut || changingLivePage || player == null
                    || film == null || film.source != Source.MAC) return;
            DecoderCounters counters = player.getVideoDecoderCounters();
            if (counters != null) {
                counters.ensureUpdated();
                int rendered = counters.renderedOutputBufferCount, dropped = counters.droppedBufferCount;
                if (SystemClock.elapsedRealtime() - filmStarted < 40000)
                    Log.d(TAG, "macOS rendered=" + rendered + " dropped=" + dropped
                        + " skipped=" + counters.skippedOutputBufferCount + " pos=" + player.getCurrentPosition());
                if (TemporalLayers.overloaded(rendered - lastRendered, dropped - lastDropped)) {
                    reduceMacRate();
                    return;
                }
                lastRendered = rendered;
                lastDropped = dropped;
            }
            handler.postDelayed(this, 4000);
        }
    };
    boolean changingLivePage, returningFromTv;
    final Runnable stalled = () -> {
        if (visible && !changingLivePage && mode != LIVE && film != null && !liveSource) skipFailed();
    };
    final Runnable retry = () -> {
        if (visible && mode != LIVE && film == Scenery.OFFLINE) stepFilm(1);
    };
    final Runnable tick = new Runnable() {
        public void run() {
            board.invalidate();
            handler.postDelayed(this, 15000);
        }
    };
    final BroadcastReceiver changes = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            refresh();
        }
    };
    final ContentObserver observer = new ContentObserver(handler) {
        public void onChange(boolean self) {
            if (visible && mode == LIVE)
                requestLive(false);
        }
    };

    // Keep the task eligible for normal Android cache eviction. Only the
    // separate history process runs a foreground service.
    @Override
    protected void onStop() {
        super.onStop();
        board.art.evictAll();
        catalogGeneration++;
        scanning = false;
        if (mode != GRID) {
            packages.clear();
            labels.clear();
            banners.keySet().retainAll(Arrays.asList(APPS));
            logos.keySet().retainAll(banners.keySet());
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (!visible && level >= TRIM_MEMORY_BACKGROUND) {
            board.art.evictAll();
            banners.clear();
            logos.clear();
            labels.clear();
            packages.clear();
        }
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        SharedPreferences prefs = getSharedPreferences("scenery", MODE_PRIVATE);
        boolean legacy = prefs.getBoolean("keepSkyInfo", false);
        for (SkyElement element : SkyElement.values()) {
            boolean inherited = legacy && (element == SkyElement.TITLE || element == SkyElement.CLOCK);
            if (prefs.getBoolean(element.key, inherited)) pinnedSky.add(element);
        }
        // City clips used to share the aerial switch. Inherit it until explicitly changed.
        if (!prefs.contains(Source.CITY.name()) && prefs.contains(Source.AIR.name()))
            prefs.edit().putBoolean(Source.CITY.name(), prefs.getBoolean(Source.AIR.name(), true)).apply();
        // Preserve an explicitly disabled background on upgrade.
        if (!prefs.contains(Source.MAC.name()) && !prefs.getBoolean(Source.AIR.name(), true)
                && !prefs.getBoolean(Source.CITY.name(), true) && !prefs.getBoolean(Source.SEA.name(), true))
            prefs.edit().putBoolean(Source.MAC.name(), false).apply();
        for (Source source : Source.values())
            if (prefs.getBoolean(source.name(), source.enabled)) sources.add(source);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        screen = new SurfaceView(this);
        root.addView(screen);
        // Animate a black scrim between the video surface and the controls.
        // SurfaceView alpha is unreliable on older Android TV versions.
        skyShade = new View(this);
        skyShade.setBackgroundColor(Color.BLACK);
        root.addView(skyShade);
        favorites = new Favorites(this);
        board = new Board(this);
        root.addView(board);
        setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        startForegroundService(new Intent(this, History.class));
    }

    private Drawable fit(Drawable original, int width, int height) {
        if (original == null || (original.getIntrinsicWidth() <= width
            && original.getIntrinsicHeight() <= height)) return original;
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Rect old = original.copyBounds();
        try {
            original.setBounds(0, 0, width, height);
            original.draw(new Canvas(image));
            return new android.graphics.drawable.BitmapDrawable(getResources(), image);
        } catch (IllegalArgumentException unsupported) {
            return original;
        } finally {
            original.setBounds(old);
        }
    }
    void loadFavorite(String pkg) {
        if (!banners.containsKey(pkg)) catalog.execute(() -> loadBrand(pkg));
    }
    void loadBrand(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo a = pm.getApplicationInfo(pkg, 0);
            Drawable icon = fit(a.loadIcon(pm), 96, 96), banner = fit(a.loadBanner(pm), 384, 218);
            handler.post(() -> {
                if (isDestroyed() || !visible) return;
                logos.put(pkg, icon);
                banners.put(pkg, banner == null ? icon : banner);
                board.invalidate();
            });
        } catch (Exception ignored) {
        }
    }

    static boolean isDefaultHome(Context context) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo result = context.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return result != null && result.activityInfo != null
            && context.getPackageName().equals(result.activityInfo.packageName);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        favorites.cancel(false);
        if (changingLivePage) {
            changingLivePage = false;
            board.resetMotion();
            if (visible) playFilm();
        }
        if (!visible) {
            mode = SHELF;
            focus = first = 0;
            sizeScreen(false);
        } else
            page(SHELF);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumedAt = SystemClock.elapsedRealtime();
        resetShade();
        visible = true;
        if (returningFromTv) {
            returningFromTv = false;
            board.setTranslationX(board.getWidth() * .09f);
            board.animate().alpha(1f).translationX(0).setDuration(320).setInterpolator(NAV).start();
        }
        Set<String> brands = new LinkedHashSet<>(Arrays.asList(APPS));
        brands.addAll(favorites.pins);
        for (String id : brands) loadFavorite(id);
        ready = false;
        registerReceiver(changes, new IntentFilter(UPDATE));
        try {
            getContentResolver().registerContentObserver(LAST, false, observer);
        } catch (SecurityException ignored) {
        }
        handler.postDelayed(tick, 15000);
        board.trimDiskCache();
        refresh(Timeline.resume(this));
        movedSinceResume=false;
        int session=++boxSession;
        if (MiBox.paired(this)) boxWorker.execute(()->{
            try {
                MiBox.pull(getApplicationContext());
                handler.post(()->{
                    if (!visible || session!=boxSession || pressed) return;
                    refresh();
                    if (!movedSinceResume && mode==SHELF) {
                        focus=first=0;
                        board.invalidate();
                    }
                });
            } catch (Exception e) { Log.i(TAG,"Box offline, using last snapshot"); }
        });
        worker.execute(() -> {
            Timeline.sync(getApplicationContext());
            handler.post(() -> {
                if (visible)
                    refresh();
            });
        });
        if (mode == GRID && packages.isEmpty()) gridApps();
        if (mode == APPS_PAGE) scanApps();
        if (mode == LIVE)
            requestLive(true);
        else
            board.postOnAnimation(() -> handler.post(() -> {
                if (visible && mode != LIVE && player == null)
                    playFilm();
            }));
    }
    @Override
    protected void onPause() {
        favorites.cancel(false);
        visible = false;
        changingLivePage = false;
        board.resetMotion();
        if (returningFromTv) board.setAlpha(0f);
        stamp++;
        pressed = false;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(remove);
        unregisterReceiver(changes);
        getContentResolver().unregisterContentObserver(observer);
        release();
        super.onPause();
    }
    @Override
    protected void onDestroy() {
        boxWorker.shutdownNow();
        worker.shutdownNow();
        catalog.shutdownNow();
        board.close();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    void refresh() {
        refresh(Timeline.read(this));
    }
    void refresh(List<Item> snapshot) {
        String key = focus < items.size() ? items.get(focus).key : "";
        items = MiBox.combine(this,snapshot);
        for (int i = 0; i < items.size(); i++)
            if (items.get(i).key.equals(key))
                focus = i;
        focus = Math.max(0, Math.min(focus, items.size() - 1));
        first = Math.min(Math.max(0, items.size() - 4), Math.max(focus - 3, Math.min(first, focus)));
        board.fetch();
        board.invalidate();
    }
    void cancelFilmTimers() {
        handler.removeCallbacks(stalled);
        handler.removeCallbacks(retry);
        handler.removeCallbacks(monitorMac);
    }
    void resetShade() {
        fadingOut = false;
        skyShade.animate().cancel();
        skyShade.setAlpha(1f);
    }

    void release() {
        fadingOut = false;
        skyShade.animate().cancel();
        cancelFilmTimers();
        if (player != null) {
            player.release();
            player = null;
        }
        ready = false;
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    void prepare(boolean live, String agent) {
        problem = "";
        ready = false;
        liveSource = live;
        if (http == null)
            http = new DefaultHttpDataSource.Factory().setConnectTimeoutMs(6000).setReadTimeoutMs(9000);
        http.setUserAgent(agent.isEmpty() ? null : agent);
        if (player != null) return;
        DefaultLoadControl buffers = new DefaultLoadControl.Builder()
                                         .setBufferDurationsMs(3000, 9000, 550, 1200)
                                         .setTargetBufferBytes(12 << 20)
                                         .build();
        player = new ExoPlayer.Builder(this)
                     .setLoadControl(buffers)
                     .setMediaSourceFactory(
                         new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                     .build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters()
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build());
        player.setVideoSurfaceView(screen);
        ExoPlayer owner = player;
        player.addListener(new Player.Listener() {
            @Override
            public void onRenderedFirstFrame() {
                if (owner != player || liveSource != (mode == LIVE) || fadingOut) return;
                if (ready) return;
                long now = SystemClock.elapsedRealtime();
                ready = true;
                if (!liveSource && film.source == Source.MAC) {
                    lastRendered = lastDropped = 0;
                    handler.postDelayed(monitorMac, 4000);
                }
                if (!changingLivePage) {
                    skyShade.animate().cancel();
                    skyShade.animate().alpha(0f).setDuration(liveSource ? 800 : 1600)
                        .setInterpolator(REVEAL).start();
                    if (mode == SKY) board.showSkyInfo();
                }
                failures = 0;
                problem = "";
                board.invalidate();
                Log.i(TAG, liveSource ? "preview frame" : "sky frame "
                    + (film == Scenery.OFFLINE ? "offline" : film.source) + " " + film.label
                    + " loadMs=" + (now - filmStarted) + " sinceResumeMs=" + (now - resumedAt));
            }
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (owner == player && liveSource && mode == LIVE) board.invalidate();
            }
            @Override
            public void onPlaybackStateChanged(int state) {
                if (owner != player || liveSource || mode == LIVE || !visible || fadingOut || changingLivePage) return;
                handler.removeCallbacks(stalled);
                if (state == Player.STATE_BUFFERING)
                    handler.postDelayed(stalled, 9000);
                else if (state == Player.STATE_ENDED)
                    stepFilm(1);
            }
            @Override
            public void onPlayerError(PlaybackException error) {
                if (owner != player || liveSource != (mode == LIVE) || fadingOut) return;
                Log.w(TAG, error.getErrorCodeName());
                if (!liveSource) {
                    handler.removeCallbacks(stalled);
                    handler.post(() -> {
                        if (player != owner || owner.getPlayerError() == null || !visible || liveSource
                                || changingLivePage || fadingOut) return;
                        if (film.source == Source.MAC && (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED
                                || error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
                            reduceMacRate();
                        else stalled.run();
                    });
                    return;
                }
                problem = "预览暂不可用，按确定进入电视直播";
                ready = false;
                board.invalidate();
            }
        });
    }

    void reduceMacRate() {
        if (!macHalfRate) {
            macHalfRate = true;
            long position = player.getCurrentPosition();
            Log.i(TAG, "macOS switching to 30 fps");
            release();
            loadFilm(film, position);
        } else {
            macUnavailable = true;
            Log.w(TAG, "macOS decoding unavailable, using other enabled sources");
            release();
            playFilm();
        }
    }

    void playFilm() {
        EnumSet<Source> available = sources.clone();
        if (macUnavailable) available.remove(Source.MAC);
        filmOrder = Scenery.shuffle(available, film);
        failures = scene = 0;
        if (filmOrder.isEmpty() && sources.contains(Source.MAC)) startFilm(Scenery.OFFLINE);
        else startFilm(filmOrder.isEmpty() ? null : filmOrder.get(scene));
    }

    void stepFilm(int d) {
        if (filmOrder.isEmpty()) return;
        scene = Math.floorMod(scene + d, filmOrder.size());
        startFilm(filmOrder.get(scene));
    }

    void skipFailed() {
        if (film == Scenery.OFFLINE) {
            release();
            if (mode == SKY) board.resetMotion();
            problem = "背景暂不可用";
            board.invalidate();
            handler.postDelayed(retry, 60000);
        } else if (++failures < 2) {
            stepFilm(1);
        } else {
            failures = 0;
            startFilm(Scenery.OFFLINE);
            handler.postDelayed(retry, 60000);
        }
    }

    void startFilm(Scenery next) {
        cancelFilmTimers();
        // A fast source must not replace the visible frame during the fade.
        // Repeated keys update the destination without restarting the transition.
        if (fadingOut) return;
        if (ready && !liveSource && next != Scenery.OFFLINE) {
            fadingOut = true;
            if (mode == SKY) board.hideSkyInfo();
            skyShade.animate().cancel();
            skyShade.animate().alpha(1f).setDuration(1200).setInterpolator(REVEAL)
                .withEndAction(() -> {
                    if (!fadingOut || !visible || mode == LIVE) return;
                    loadFilm(filmOrder.isEmpty() ? null : filmOrder.get(scene));
                }).start();
            return;
        }
        loadFilm(next);
    }

    void loadFilm(Scenery next) {
        loadFilm(next, 0);
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    void loadFilm(Scenery next, long position) {
        resetShade();
        if (next == null) {
            release();
            film = null;
            problem = "动态背景已关闭，按上键进入设置";
            board.invalidate();
            return;
        }
        filmStarted = SystemClock.elapsedRealtime();
        film = next;
        Log.i(TAG, "Sky start " + (film == Scenery.OFFLINE ? "offline" : film.source) + " " + film.label);
        prepare(false, "");
        player.setRepeatMode(next == Scenery.OFFLINE ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        MediaItem item = MediaItem.fromUri(next.url);
        if (next.source == Source.MAC) {
            boolean half = macHalfRate;
            ProgressiveMediaSource.Factory factory = new ProgressiveMediaSource.Factory(http,
                () -> new Extractor[] { new MacExtractor(half) });
            player.setMediaSource(factory.createMediaSource(item), position);
        } else {
            player.setMediaItem(item);
        }
        player.prepare();
        player.play();
        board.invalidate();
    }

    void toggleSetting() {
        if (settingsRow >= SourcePanel.INFO_ROW) {
            SkyElement element = SkyElement.values()[settingsRow - SourcePanel.INFO_ROW];
            if (!pinnedSky.remove(element)) pinnedSky.add(element);
            getSharedPreferences("scenery", MODE_PRIVATE).edit()
                .putBoolean(element.key, pinnedSky.contains(element)).apply();
            board.invalidate();
            return;
        }
        Source source = Source.values()[settingsRow];
        if (!sources.remove(source)) sources.add(source);
        if (source == Source.MAC) macUnavailable = macHalfRate = false;
        getSharedPreferences("scenery", MODE_PRIVATE).edit()
            .putBoolean(source.name(), sources.contains(source)).apply();
        playFilm();
    }
    void sizeScreen(boolean live) {
        int w = root.getWidth(), h = root.getHeight();
        FrameLayout.LayoutParams lp =
            new FrameLayout.LayoutParams(live ? w * 592 / 1000 : -1, live ? h * 592 / 1000 : -1);
        if (live) {
            lp.leftMargin = w / 20;
            lp.topMargin = h * 13 / 100;
        }
        screen.setLayoutParams(lp);
    }
    void requestLive(boolean opening) {
        int ticket = ++stamp;
        if (opening) {
            resetShade();
            cancelFilmTimers();
            if (player != null) player.pause();
            ready = false;
            last = new JSONObject();
            guide = new JSONArray();
            problem = "正在读取上次频道";
            sizeScreen(true);
        }
        worker.execute(() -> {
            String raw = null;
            try (Cursor c = getContentResolver().query(LAST, null, null, null, null)) {
                if (c != null && c.moveToFirst())
                    raw = c.getString(0);
            } catch (RuntimeException e) {
                Log.w(TAG, "preview " + e.getClass().getSimpleName());
            }
            JSONObject result;
            try {
                result = new JSONObject(raw == null ? "{}" : raw);
            } catch (JSONException e) {
                result = new JSONObject();
            }
            final JSONObject snapshot = result;
            handler.post(() -> {
                if (!visible || mode != LIVE || stamp != ticket)
                    return;
                String src = snapshot.optString("source", "");
                boolean changed = !src.equals(last.optString("source", ""));
                last = snapshot;
                guide = last.optJSONArray("guide");
                if (guide == null)
                    guide = new JSONArray();
                guideTop = clampGuide(current() - 1);
                Log.i(TAG, "preview guide=" + guide.length() + " source=" + !src.isEmpty());
                if (src.isEmpty()) {
                    release();
                    problem = "按确定打开电视直播，播放后即可预览";
                } else if (player == null || !liveSource || changed) {
                    resetShade();
                    prepare(true, snapshot.isNull("agent") ? "" : snapshot.optString("agent"));
                    MediaItem.Builder item = new MediaItem.Builder().setUri(src);
                    if (src.contains(".m3u8"))
                        item.setMimeType(MimeTypes.APPLICATION_M3U8);
                    player.setRepeatMode(Player.REPEAT_MODE_OFF);
                    player.setMediaItem(item.build());
                    player.prepare();
                    player.play();
                }
                board.invalidate();
            });
        });
    }
    int current() {
        long now = System.currentTimeMillis();
        for (int i = 0; i < guide.length(); i++) {
            JSONArray row = guide.optJSONArray(i);
            if (row != null && row.optLong(0) <= now && row.optLong(1) > now)
                return i;
        }
        return -1;
    }
    int clampGuide(int n) {
        return Math.max(0, Math.min(n, guide.length() - 8));
    }
    void page(int next) {
        if (next == mode) return;
        enterPage(next);
    }

    // Keep the paused SurfaceView stationary and fade it under the fixed scrim.
    void slideToTv() {
        Intent target = packageIntent(TV);
        if (target == null) {
            toast("未找到 EasyTV");
            return;
        }
        changingLivePage = true;
        if (player != null) player.pause();
        cancelFilmTimers();
        fadingOut = false;
        skyShade.animate().cancel();
        skyShade.animate().alpha(1f).setDuration(TV_EXIT_MS).setInterpolator(REVEAL).start();
        board.slideContentToTv(TV_EXIT_MS, () -> {
            if (!visible || !changingLivePage) return;
            changingLivePage = false;
            returningFromTv = true;
            release();
            try {
                startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    ActivityOptions.makeCustomAnimation(this, R.anim.live_enter, 0).toBundle());
            } catch (RuntimeException error) {
                returningFromTv = false;
                board.resetMotion();
                playFilm();
                toast("无法打开 EasyTV");
            }
        });
    }

    void enterPage(int next) {
        int from = mode;
        mode = next;
        board.transition(from, next);
        if ((from == SHELF && next == APPS_PAGE) || (from == APPS_PAGE && next == SHELF))
            board.animateTray();
        if (next == APPS_PAGE) scanApps();
        if (next == LIVE)
            requestLive(true);
        if (from == LIVE) {
            stamp++;
            sizeScreen(false);
            playFilm();
        }
        board.invalidate();
    }

    void gridApps() {
        grid = 0;
        page(GRID);
        scanApps();
    }

    void scanApps() {
        if (scanning || !packages.isEmpty()) return;
        scanning = true;
        int generation = ++catalogGeneration;
        catalog.execute(() -> {
            PackageManager pm = getPackageManager();
            List<String> ids = new ArrayList<>(), names = new ArrayList<>();
            Map<String, Drawable> icons = new HashMap<>();
            ComponentName settings = new Intent(Settings.ACTION_SETTINGS).resolveActivity(pm);
            for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
                for (ResolveInfo info :
                    pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                    String pkg = info.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || ids.contains(pkg)
                        || (settings != null && settings.getPackageName().equals(pkg))) continue;
                    ids.add(pkg);
                    names.add(info.loadLabel(pm).toString());
                    icons.put(pkg, fit(info.activityInfo.applicationInfo.loadIcon(pm), 96, 96));
                }
            }
            handler.post(() -> {
                if (generation != catalogGeneration) return;
                scanning = false;
                if (!visible || (mode != GRID && mode != APPS_PAGE)) return;
                packages.clear();
                labels.clear();
                packages.addAll(ids);
                labels.addAll(names);
                logos.putAll(icons);
                if (!ids.isEmpty() && favorites.editing == null) favorites.filterInstalled(ids);
                grid = Math.min(grid, Math.max(0, packages.size() - 1));
                for (int i = 0; i < ids.size(); i++)
                    if (!Arrays.asList(APPS).contains(ids.get(i))) favorites.labels.put(ids.get(i), names.get(i));
                board.refreshCatalog();
            });
        });
    }
    void launch(Intent i) {
        if (i == null || i.resolveActivity(getPackageManager()) == null) {
            Timeline.pending(this, null);
            toast("未找到可用应用");
            return;
        }
        release();
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Timeline.pending(this, null);
            toast("无法打开应用");
            if (mode == LIVE)
                requestLive(true);
            else
                playFilm();
        }
    }
    void openPackage(String pkg) {
        launch(packageIntent(pkg));
    }

    Intent packageIntent(String pkg) {
        Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (i == null)
            i = getPackageManager().getLaunchIntentForPackage(pkg);
        return i;
    }
    void confirm() {
        if (favorites.editing != null) {
            favorites.confirm();
            return;
        }
        if (mode == SOURCES) {
            toggleSetting();
            return;
        }
        if (mode == LIVE) {
            stamp++;
            openPackage(TV);
            return;
        }
        if (mode == SKY) {
            if (pinnedSky.size() == SkyElement.values().length || !problem.isEmpty()) page(SHELF);
            else board.showSkyInfo();
            return;
        }
        if (mode == GRID) {
            if (grid < packages.size())
                openPackage(packages.get(grid));
            return;
        }
        if (mode == APPS_PAGE) {
            String pkg = favorites.selected();
            if (pkg == null)
                launch(new Intent(Settings.ACTION_SETTINGS));
            else
                openPackage(pkg);
        } else if (!items.isEmpty()) {
            try {
                Item card = items.get(focus);
                if (MiBox.APP.equals(card.app)) {
                    openBox(card);
                    return;
                }
                Intent intent = card.open();
                Timeline.pending(this, card);
                launch(intent);
            } catch (Exception e) {
                toast("暂时无法续播");
            }
        } else
            page(APPS_PAGE);
    }
    private void openBox(Item card) {
        if (openingBox) return;
        Intent input=MiBox.input();
        if (input.resolveActivity(getPackageManager())==null) {
            toast("未找到电视输入源");
            return;
        }
        openingBox=true;
        int session=boxSession;
        boxWorker.execute(()->{
            String error=MiBox.play(getApplicationContext(),card);
            handler.post(()->{
                openingBox=false;
                if (!visible || session!=boxSession || mode!=SHELF) return;
                if (error==null) launch(input);
                else toast(error);
            });
        });
    }
    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
    final Runnable remove = () -> {
        if (pressed && (mode == GRID || mode == APPS_PAGE)) {
            removed = true;
            favorites.open();
            return;
        }
        if (!pressed || mode != SHELF || items.isEmpty())
            return;
        removed = true;
        Item item=items.get(focus);
        if (MiBox.APP.equals(item.app)) MiBox.remove(this,item);
        else Timeline.remove(this,item);
        refresh();
        toast("已从继续观看移除");
    };
    private void focusHistory(int index) {
        int oldFocus = focus, oldFirst = first;
        focus = Math.max(0, Math.min(items.size() - 1, index));
        first = Math.max(focus - 3, Math.min(first, focus));
        if (focus != oldFocus) board.animateFocus(oldFocus);
        if (first != oldFirst) board.animateRail();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction()==KeyEvent.ACTION_DOWN) movedSinceResume=true;
        if (changingLivePage && (k == KeyEvent.KEYCODE_BACK ||
                (k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_CENTER)))
            return true;
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
            || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                pressed = true;
                removed = false;
                if (mode == SHELF || ((mode == GRID || mode == APPS_PAGE) && favorites.editing == null))
                    handler.postDelayed(remove, 750);
            } else if (e.getAction() == KeyEvent.ACTION_UP && pressed) {
                pressed = false;
                handler.removeCallbacks(remove);
                if (!removed && !e.isCanceled())
                    confirm();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && favorites.editing != null) {
            if (e.getAction() == KeyEvent.ACTION_UP) favorites.cancel(true);
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() != KeyEvent.ACTION_UP || e.isCanceled()) return true;
            if (mode == SHELF || mode == APPS_PAGE) {
                if (mode == SHELF && focus == 0 && first == 0 && !isDefaultHome(this)) {
                    finish();
                    return true;
                }
                if (mode == APPS_PAGE) favorites.focus(0);
                page(SHELF);
                focusHistory(0);
            } else {
                page(mode == GRID ? APPS_PAGE : mode == SOURCES ? SKY : SHELF);
            }
            return true;
        }
        if (k < KeyEvent.KEYCODE_DPAD_UP || k > KeyEvent.KEYCODE_DPAD_RIGHT)
            return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN)
            return true;
        handler.removeCallbacks(remove);
        pressed = false;
        boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT,
                up = k == KeyEvent.KEYCODE_DPAD_UP, down = k == KeyEvent.KEYCODE_DPAD_DOWN;
        int d = (right || down) ? 1 : -1;
        if (favorites.editing != null) {
            favorites.step(d, left || right);
            return true;
        }
        if ((up || down) && e.getRepeatCount() > 0 && (mode == APPS_PAGE || (mode == GRID && up && grid < 5)))
            return true;
        switch (mode) {
            case SOURCES:
                if (up || down)
                    settingsRow = Math.max(0, Math.min(SourcePanel.LAST_ROW, settingsRow + d));
                break;
            case SKY:
                if (down) page(SHELF);
                else if (up && e.getRepeatCount() == 0) page(SOURCES);
                else if (left || right) stepFilm(d);
                break;
            case LIVE:
                if (right)
                    page(SHELF);
                if (up || down)
                    guideTop = clampGuide(guideTop + d);
                break;
            case SHELF:
                if (up)
                    page(SKY);
                else if (down)
                    page(APPS_PAGE);
                else if (left && focus == 0 && e.getRepeatCount() == 0)
                    slideToTv();
                else focusHistory(focus + d);
                break;
            case APPS_PAGE:
                if (up)
                    page(SHELF);
                else if (down) gridApps();
                else favorites.focus(favorites.cursor + d);
                break;
            case GRID:
                if (up && grid < 5) {
                    page(APPS_PAGE);
                    break;
                }
                int oldGrid = grid;
                grid = Math.max(0, Math.min(packages.size() - 1, grid + d * (up || down ? 5 : 1)));
                if (grid != oldGrid) board.animateGridFocus(oldGrid);
                break;
        }
        board.refreshCatalog();
        return true;
    }
}
