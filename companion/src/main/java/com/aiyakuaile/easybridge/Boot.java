package com.aiyakuaile.easybridge;

import android.content.*;

public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        boolean boot=Intent.ACTION_BOOT_COMPLETED.equals(i.getAction());
        if (!boot && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        if (!Records.allowed(c)) return;
        if (boot) Records.prefs(c).edit().putLong("boot",System.currentTimeMillis()).apply();
        Records.event(c,boot ? "收到开机广播" : "应用已更新");
        Records.start(c,"启动备用监听");
    }
}
