package com.aiyakuaile.easyhome;

import android.content.SharedPreferences;
import java.util.*;

import static com.aiyakuaile.easyhome.History.*;
import static com.aiyakuaile.easyhome.Home.*;

final class Favorites {
    static final int VISIBLE = 6; // Includes the trailing settings tile.
    final Home home;
    final SharedPreferences prefs;
    final List<String> pins = new ArrayList<>();
    final Map<String,String> labels = new HashMap<>();
    int cursor, first, choice;
    String editing;
    boolean moving;
    private List<String> backup;
    private int origin, oldCursor, oldFirst;

    Favorites(Home h) {
        home = h;
        prefs = h.getSharedPreferences("favorites", 0);
        String order = prefs.getString("order", String.join(",", APPS));
        for (String id : order.split(","))
            if (!id.isEmpty() && !TV.equals(id) && !pins.contains(id)) pins.add(id);
        for (int i = 0; i < APPS.length; i++) labels.put(APPS[i], Board.names[i]);
        for (String id : pins) labels.putIfAbsent(id, prefs.getString(id, id));
    }

    void filterInstalled(List<String> installed) {
        String previous = cursor < pins.size() ? pins.get(cursor) : null;
        if (pins.retainAll(installed))
            focus(pins.contains(previous) ? pins.indexOf(previous) : cursor);
    }

    void save() {
        SharedPreferences.Editor e = prefs.edit().putString("order", String.join(",", pins));
        for (String id : pins) e.putString(id, labels.get(id));
        e.apply();
    }

    String selected() {
        if (home.mode == GRID)
            return home.grid < home.packages.size() ? home.packages.get(home.grid) : null;
        return cursor < pins.size() ? pins.get(cursor) : null;
    }

    void focus(int index) {
        cursor = Math.max(0, Math.min(index, pins.size()));
        int lastStart = Math.max(0, pins.size() + 1 - VISIBLE);
        int offset = Math.max(cursor + 1 - VISIBLE, Math.min(Math.min(first, cursor), lastStart));
        if (offset != first) {
            first = offset;
            home.board.scrollApps();
        }
    }

    void open() {
        String id = selected();
        if (id == null || TV.equals(id)) {
            home.toast(id == null ? "设置保留在末尾" : "电视直播保留独立入口");
            return;
        }
        editing = id;
        choice = 0;
        home.board.invalidate();
    }

    boolean canMove() {
        return pins.size() > 1 && pins.contains(editing);
    }

    void step(int d, boolean horizontal) {
        if (moving && horizontal) {
            int target = Math.max(0, Math.min(pins.size() - 1, cursor + d));
            Collections.swap(pins, cursor, target);
            focus(target);
        } else if (!moving && !horizontal && canMove())
            choice = Math.max(0, Math.min(1, choice + d));
        home.board.invalidate();
    }

    void confirm() {
        if (moving) {
            moving = false;
            backup = null;
        } else if (choice == 1) {
            backup = new ArrayList<>(pins);
            origin = home.mode;
            oldCursor = cursor;
            oldFirst = first;
            moving = true;
            home.page(APPS_PAGE);
            focus(pins.indexOf(editing));
            home.board.invalidate();
            return;
        } else {
            String previous = cursor < pins.size() ? pins.get(cursor) : null;
            if (pins.remove(editing)) {
                focus(pins.contains(previous) ? pins.indexOf(previous) : cursor);
                home.toast("已取消固定");
            } else {
                pins.add(editing);
                home.loadFavorite(editing);
                focus(pins.size() - 1);
                home.toast("已固定到常用");
            }
        }
        save();
        editing = null;
        home.board.invalidate();
    }

    void cancel(boolean restorePage) {
        if (moving) {
            pins.clear();
            pins.addAll(backup);
            backup = null;
            moving = false;
            first = oldFirst;
            cursor = oldCursor;
            home.board.scrollApps();
            if (restorePage) home.page(origin);
        }
        editing = null;
        home.board.invalidate();
    }
}
