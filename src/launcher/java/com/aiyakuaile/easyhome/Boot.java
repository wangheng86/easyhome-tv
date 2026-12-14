package com.aiyakuaile.easyhome;

import android.content.*;
import android.util.Log;

// Android starts the selected HOME. A boot into HDMI needs history only.
public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (!Home.isDefaultHome(context)) return;
        context.startForegroundService(new Intent(context, History.class));
        Log.i(History.TAG, "History start requested by " + action);
    }
}
