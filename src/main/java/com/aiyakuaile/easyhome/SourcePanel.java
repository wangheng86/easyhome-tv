package com.aiyakuaile.easyhome;

import android.animation.ValueAnimator;
import android.graphics.*;
import androidx.core.graphics.PathParser;
import com.aiyakuaile.easyhome.Scenery.Source;
import java.util.EnumMap;

import static com.aiyakuaile.easyhome.Board.*;
import static com.aiyakuaile.easyhome.Home.*;

final class SourcePanel {
    private static final Source[] SOURCES_LIST = Source.values();
    private static final int ROW = 94, HEIGHT = 222 + ROW * SOURCES_LIST.length;
    private static final int TOP = (1080 - HEIGHT) / 2;
    private static final int INK = 0xff15202d;
    private final Board board;
    private final Home home;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader surface = new LinearGradient(570, TOP, 1350, TOP + HEIGHT,
        0xd5222b37, 0xc310151c, Shader.TileMode.CLAMP);
    private final EnumMap<Source, Path> symbols = new EnumMap<>(Source.class);
    private ValueAnimator motion;
    private float opacity, dy, scale, info;
    private boolean hint;

    SourcePanel(Board board) {
        this.board = board;
        home = board.h;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        symbols.put(Source.AIR, PathParser.createPathFromPathData(
            "M1 31L14 8L27 31Z M21 20L26 13L36 31H27 M10 15L14 18L18 15 M28 3a3 3 0 1 1 0 6a3 3 0 1 1 0 -6"));
        symbols.put(Source.CITY, PathParser.createPathFromPathData(
            "M2 33H35 M4 33V14H13 M13 33V5H24V33 M24 19H33V33 M18 10H19 M18 16H19 M18 22H19"));
        symbols.put(Source.SEA, PathParser.createPathFromPathData(
            "M1 10Q5 14 10 10T19 10T28 10T37 10 M1 19Q5 23 10 19T19 19T28 19T37 19 M1 28Q5 32 10 28T19 28T28 28T37 28"));
        symbols.put(Source.EARTH, PathParser.createPathFromPathData(
            "M19 3a16 16 0 1 1 0 32a16 16 0 1 1 0 -32 M19 3C8 10 8 28 19 35C30 28 30 10 19 3 M4 14H34 M4 24H34"));
        symbols.put(Source.MAC, PathParser.createPathFromPathData(
            "M5 5H33Q36 5 36 8V26Q36 29 33 29H5Q2 29 2 26V8Q2 5 5 5Z M19 29V34 M12 34H26 M3 24L13 14L21 22L27 17L35 25"));
    }

    boolean active() {
        return home.mode == SOURCES || opacity > 0;
    }

    void reset() {
        if (motion != null) motion.cancel();
        opacity = home.mode == SOURCES ? 1f : 0f;
        scale = 1f;
        dy = info = 0;
    }

    void transition(boolean opening, float previousAlpha, boolean previousHint) {
        if (motion != null) motion.cancel();
        if (opening && opacity == 0f) {
            dy = 36f;
            scale = .97f;
            info = previousAlpha;
            hint = previousHint;
        } else if (!opening) {
            hint = true;
        }
        float start = opacity, y = dy, size = scale, header = info;
        float target = opening ? 1f : 0f;
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(Math.max(1, Math.round((opening ? 420 : 320) * Math.abs(target - start))));
        motion.setInterpolator(opening ? NAV : REVEAL);
        motion.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue();
            opacity = start + (target - start) * t;
            dy = y + ((opening ? 0f : 24f) - y) * t;
            scale = size + ((opening ? 1f : .98f) - size) * t;
            info = header + ((opening ? 0f : 1f) - header) * t;
            if (!opening && t >= 1f) board.showSkyInfo();
            board.invalidate();
        });
        motion.start();
    }

    void draw(Canvas c) {
        if (info > 0f) board.drawSkyInfo(c, info, hint);
        if (opacity <= 0f) return;
        c.drawColor(Math.round(51 * opacity) << 24);
        int save = c.save();
        c.translate(0, dy);
        c.scale(scale, scale, 960, 540);
        if (opacity < 1f)
            c.saveLayerAlpha(564, TOP-4, 1356, TOP+HEIGHT+4, Math.round(255 * opacity));
        board.paint(WHITE);
        board.p.setShader(surface);
        c.drawRoundRect(570, TOP, 1350, TOP+HEIGHT, 38, 38, board.p);
        stroke.setStrokeWidth(1.5f);
        stroke.setColor(0x36ffffff);
        c.drawRoundRect(570, TOP, 1350, TOP+HEIGHT, 38, 38, stroke);
        board.text(c, "背景视频来源", 624, TOP+80, 40, WHITE, 490, true);
        String status = home.sources.isEmpty() ? "纯黑背景" : "已启用 " + home.sources.size() + " 项";
        board.text(c, status, 1172, TOP+78, 24, SOFT, 150, false);
        int y = TOP+122;
        for (int i = 0; i < SOURCES_LIST.length; i++, y += ROW) {
            Source source = SOURCES_LIST[i];
            boolean selected = i == home.sourceRow, on = home.sources.contains(source);
            int primary = selected ? INK : WHITE;
            int secondary = selected ? 0xff47586b : SOFT;
            if (selected) board.box(c, 604, y, 712, 84, 19, 0xffedf2f7);
            stroke.setColor(selected ? INK : ACCENT);
            stroke.setStrokeWidth(2.6f);
            c.save();
            c.translate(636, y+23);
            c.drawPath(symbols.get(source), stroke);
            c.restore();
            board.text(c, source.title, 702, y+53, 30, primary, 360, selected);
            board.text(c, source.provider, 1104, y+50, 23, secondary, 100, false);
            int track = selected ? (on ? 0xff2e465d : 0xffb3bec9) : (on ? ACCENT : 0xff53606e);
            board.box(c, 1214, y+24, 68, 36, 18, track);
            board.paint(!selected && on ? INK : WHITE);
            c.drawCircle(on ? 1264 : 1232, y+42, 13, board.p);
        }
        board.box(c, 624, y+12, 672, 1.5f, 0, 0x30ffffff);
        board.text(c, "确定键切换，自动保存", 624, y+63, 23, SOFT, 360, false);
        board.text(c, "全部关闭后显示纯黑背景", 1042, y+63, 23, SOFT, 266, false);
        c.restoreToCount(save);
    }
}
