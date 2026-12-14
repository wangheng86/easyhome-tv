package com.aiyakuaile.easybridge;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.content.Intent;

public final class Listener extends AccessibilityService {
    @Override public void onServiceConnected() {
        Records.connected = true;
        Records.start(this, "系统绑定 · 开始监听");
        Records.event(this,"无障碍服务已连接");
    }
    @Override public boolean onUnbind(Intent intent) {
        Records.connected=false;
        Records.event(this,"无障碍服务已断开");
        if (!Records.allowed(this)) Records.stop(this);
        return super.onUnbind(intent);
    }
    public void onAccessibilityEvent(AccessibilityEvent event) {}
    public void onInterrupt() {}
}
