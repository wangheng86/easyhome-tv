package com.aiyakuaile.easyhome;

import static com.aiyakuaile.easyhome.History.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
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
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class Home extends Activity {
    static final int SKY = -1, SHELF = 0, APPS_PAGE = 1, LIVE = 2, GRID = 3;
    static final Uri LAST = Uri.parse("content://com.aiyakuaile.tvlive.preview/last");
    static final String[] FILMS = {"95.mp4", "73.mp4", "72.mp4"};
    static final String[] LOCATIONS = {"智利 · 百内国家公园", "香港 · 维多利亚港", "夏威夷 · 科哈拉海岸"};
    final Handler handler = new Handler(Looper.getMainLooper());
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final List<String> packages = new ArrayList<>(), labels = new ArrayList<>();
    final Map<String, Drawable> logos = new HashMap<>(), banners = new HashMap<>();
    List<Item> items = new ArrayList<>();
    FrameLayout root;
    SurfaceView screen;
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
    int mode, focus, first, app, scene, guideTop, grid, stamp;
    final List<Integer> filmOrder = new ArrayList<>();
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
        root = new FrameLayout(this);
        root.setBackgroundColor(0xff081320);
        screen = new SurfaceView(this);
        root.addView(screen);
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
    void loadBrand(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo a = pm.getApplicationInfo(pkg, 0);
            Drawable icon = fit(a.loadIcon(pm), 96, 96), banner = fit(a.loadBanner(pm), 384, 218);
            handler.post(() -> {
                if (isDestroyed()) return;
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
        visible = true;
        if (banners.isEmpty()) {
            catalog.execute(() -> {
                for (String pkg : APPS) loadBrand(pkg);
                loadBrand(TV);
            });
        }
        ready = false;
        registerReceiver(changes, new IntentFilter(UPDATE));
        try {
            getContentResolver().registerContentObserver(LAST, false, observer);
        } catch (SecurityException ignored) {
        }
        handler.postDelayed(tick, 15000);
        board.trimDiskCache();
        refresh(Timeline.resume(this));
        worker.execute(() -> {
            Timeline.sync(getApplicationContext());
            handler.post(() -> {
                if (visible)
                    refresh();
            });
        });
        if (mode == GRID && packages.isEmpty()) gridApps();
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
        visible = false;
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
        items = snapshot;
        for (int i = 0; i < items.size(); i++)
            if (items.get(i).key.equals(key))
                focus = i;
        focus = Math.max(0, Math.min(focus, items.size() - 1));
        first = Math.min(Math.max(0, items.size() - 4), Math.max(focus - 3, Math.min(first, focus)));
        board.fetch();
        board.invalidate();
    }
    void release() {
        if (player != null) {
            player.release();
            player = null;
        }
        ready = false;
    }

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
        player.addListener(new Player.Listener() {
            @Override
            public void onRenderedFirstFrame() {
                ready = true;
                problem = "";
                board.invalidate();
                Log.i(TAG, liveSource ? "preview frame" : "sky frame clip=" + scene);
            }
            @Override
            public void onMediaItemTransition(MediaItem item, int reason) {
                if (!liveSource && player != null) {
                    scene = filmOrder.get(player.getCurrentMediaItemIndex());
                    board.invalidate();
                }
            }
            @Override
            public void onPlayerError(PlaybackException error) {
                problem = liveSource ? "预览暂不可用，按确定进入电视直播" : "航拍暂不可用";
                ready = false;
                Log.w(TAG, error.getErrorCodeName());
                board.invalidate();
            }
        });
    }
    void playFilm() {
        int previous = filmOrder.isEmpty() ? -1 : scene;
        filmOrder.clear();
        for (int i = 0; i < FILMS.length; i++) filmOrder.add(i);
        Collections.shuffle(filmOrder);
        if (filmOrder.size() > 1 && filmOrder.get(0) == previous)
            Collections.swap(filmOrder, 0, ThreadLocalRandom.current().nextInt(1, filmOrder.size()));
        scene = filmOrder.get(0);
        prepare(false, "");
        List<MediaItem> films = new ArrayList<>();
        for (int clip : filmOrder) films.add(MediaItem.fromUri("asset:///" + FILMS[clip]));
        player.setMediaItems(films, 0, 0L);
        Log.i(TAG, "Sky playlist " + filmOrder + " startMs=0");
        player.setRepeatMode(Player.REPEAT_MODE_ALL);
        player.prepare();
        player.play();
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
        if (next == mode)
            return;
        int from = mode;
        mode = next;
        if ((from == SHELF && next == APPS_PAGE) || (from == APPS_PAGE && next == SHELF))
            board.animateTray();
        if (next == APPS_PAGE && app == 3) scanApps();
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
            for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
                for (ResolveInfo info :
                    pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                    String pkg = info.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || ids.contains(pkg)) continue;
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
                grid = Math.min(grid, Math.max(0, packages.size() - 1));
                if (mode == GRID) board.invalidate();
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
        Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (i == null)
            i = getPackageManager().getLaunchIntentForPackage(pkg);
        launch(i);
    }
    void confirm() {
        if (mode == LIVE) {
            stamp++;
            openPackage(TV);
            return;
        }
        if (mode == SKY) {
            page(SHELF);
            return;
        }
        if (mode == GRID) {
            if (grid < packages.size())
                openPackage(packages.get(grid));
            return;
        }
        if (mode == APPS_PAGE) {
            if (app == 3)
                gridApps();
            else if (app == 4)
                launch(new Intent(Settings.ACTION_SETTINGS));
            else
                openPackage(APPS[app]);
        } else if (!items.isEmpty()) {
            try {
                Item card = items.get(focus);
                Intent intent = card.open();
                Timeline.pending(this, card);
                launch(intent);
            } catch (Exception e) {
                toast("暂时无法续播");
            }
        } else
            page(APPS_PAGE);
    }
    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
    final Runnable remove = () -> {
        if (!pressed || mode != SHELF || items.isEmpty())
            return;
        removed = true;
        Timeline.remove(this, items.get(focus));
        refresh();
        toast("已从继续观看移除");
    };
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
            || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                pressed = true;
                removed = false;
                if (mode == SHELF)
                    handler.postDelayed(remove, 750);
            } else if (e.getAction() == KeyEvent.ACTION_UP && pressed) {
                pressed = false;
                handler.removeCallbacks(remove);
                if (!removed && !e.isCanceled())
                    confirm();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && mode == SHELF) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled() && !isDefaultHome(this))
                finish();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && mode != SHELF) {
            if (e.getAction() == KeyEvent.ACTION_UP)
                page(mode == GRID ? APPS_PAGE : SHELF);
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
        switch (mode) {
            case SKY:
                if (down)
                    page(SHELF);
                if ((left || right) && player != null && !liveSource && !filmOrder.isEmpty()) {
                    int count = filmOrder.size();
                    int index = (player.getCurrentMediaItemIndex() + d + count) % count;
                    player.seekTo(index, 0);
                }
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
                    page(LIVE);
                else {
                    focus = Math.max(0, Math.min(items.size() - 1, focus + d));
                    int old = first;
                    first = Math.max(focus - 3, Math.min(first, focus));
                    if (first != old)
                        board.animateRail();
                }
                break;
            case APPS_PAGE:
                if (up)
                    page(SHELF);
                if (left || right)
                    app = Math.max(0, Math.min(4, app + d));
                if (mode == APPS_PAGE && app == 3) scanApps();
                break;
            case GRID:
                grid = Math.max(0, Math.min(packages.size() - 1, grid + d * (up || down ? 5 : 1)));
                break;
        }
        board.invalidate();
        return true;
    }
}
