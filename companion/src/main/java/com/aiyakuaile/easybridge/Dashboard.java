package com.aiyakuaile.easybridge;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class Dashboard extends Activity {
    private static final int WHITE=0xfff1f6fa, MUTED=0xffa4b7c8, GREEN=0xff9be5c7;
    private FrameLayout root;
    private float scale;
    private TextView status, info, last, recent, logs, sub, settings;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable() {
        public void run() { refresh(); timer.postDelayed(this,2000); }
    };

    private int px(float v) { return Math.round(v*scale); }
    private GradientDrawable box(int color,int r) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(r));
        return g;
    }
    private TextView label(String s,int size,int color,int x,int y,int w,int h) {
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(0,px(size));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(px(w),px(h));
        lp.leftMargin=px(x); lp.topMargin=px(y);
        root.addView(t,lp);
        return t;
    }
    private TextView button(String s,int x,int w,View.OnClickListener action) {
        TextView t=label(s,15,WHITE,x,444,w,44);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setBackground(box(0xff223548,12));
        t.setOnClickListener(action);
        t.setOnFocusChangeListener((v,focus)->{
            t.setBackground(box(focus?WHITE:0xff223548,12));
            t.setTextColor(focus?0xff102137:WHITE);
            float z=focus?1.04f:1f;
            t.animate().scaleX(z).scaleY(z).setDuration(150).start();
        });
        return t;
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        Rect r=getWindowManager().getCurrentWindowMetrics().getBounds();
        scale=Math.min(r.width()/960f,r.height()/540f);
        root=new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff133333,0xff101f30,0xff0a121f}));
        setContentView(root);
        label("轻桌面伴侣",28,WHITE,52,36,380,42).setTypeface(Typeface.DEFAULT_BOLD);
        label("小米盒子    /    联机验证版   0.3",14,MUTED,560,39,348,36).setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        label("",1,WHITE,52,100,406,308).setBackground(box(0x9a1e3844,20));
        label("",1,WHITE,474,100,434,308).setBackground(box(0x991b2b40,20));
        label("监听状态",15,MUTED,78,119,330,24);
        status=label("",25,GREEN,78,152,364,42);
        info=label("",14,WHITE,78,199,364,41);
        label("",1,WHITE,78,250,352,1).setBackgroundColor(0x30ffffff);
        label("最近接收",15,MUTED,78,266,342,24);
        recent=label("",21,WHITE,78,302,350,34);
        recent.setSingleLine();
        recent.setEllipsize(android.text.TextUtils.TruncateAt.END);
        last=label("",14,MUTED,78,351,355,29);
        label("服务记录",16,WHITE,500,118,340,29);
        logs=label("",13,MUTED,500,158,392,165);
        logs.setGravity(Gravity.TOP);
        logs.setLineSpacing(px(7),1);
        label("",1,WHITE,500,332,382,1).setBackgroundColor(0x30ffffff);
        sub=label("",13,MUTED,500,341,390,56);
        sub.setLineSpacing(px(4),1);
        TextView history=button("继续观看",52,158,v->showHistory());
        settings=button("无障碍设置",224,160,v->{
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (ActivityNotFoundException e) { toast("请从系统设置打开无障碍功能"); }
        });
        button("检查调度",398,154,v->check());
        button("全部日志",566,154,v->dialog("服务记录",snapshot("read").getString("log","暂无记录")));
        button("清除记录",734,174,v->new AlertDialog.Builder(this).setTitle("清除伴侣本机记录？")
                .setMessage("仅删除本机伴侣的节目与日志，小米播放器的观看历史不受影响。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,i)->{
                    snapshot("clear"); refresh();
                }).show());
        (Records.allowed(this)?history:settings).requestFocus();
    }
    private void check() {
        if (!Records.allowed(this)) { toast("请先在无障碍设置中启用轻桌面伴侣"); return; }
        int result=Health.jobs(this).schedule(new JobInfo.Builder(Health.TEST,new ComponentName(this,Health.class))
                .setMinimumLatency(16000).setOverrideDeadline(23000).setPersisted(true).build());
        if (result==JobScheduler.RESULT_SUCCESS) {
            snapshot("test");
            toast("检查已排队，实际时间由系统决定");
        } else toast("未能申请检查");
    }
    private void dialog(String title,String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("返回",null).show();
    }
    private void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    private String title(JSONObject row) {
        String ci=row.optString("ci");
        String name=row.optString("title")+"    ";
        if (ci.matches("(19|20)[0-9]{6}([0-9]{2})?")) {
            try {
                java.time.LocalDate date=java.time.LocalDate.parse(ci.substring(0,8),
                        java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
                return name+date+" 期";
            } catch (java.time.format.DateTimeParseException ignored) {}
        }
        return name+"第 "+ci+" 集";
    }
    private void showHistory() {
        JSONArray rows=shows(snapshot("read"));
        if (rows.length()==0) { toast("暂无记录，请先用小米播放器播放节目"); return; }
        String[] items=new String[rows.length()];
        for (int i=0;i<items.length;i++) items[i]=title(rows.optJSONObject(i));
        new AlertDialog.Builder(this).setTitle("继续观看").setItems(items,(d,n)->{
            JSONObject row=rows.optJSONObject(n);
            String id=row.optString("id"), ci=row.optString("ci");
            if (!Records.valid(id,ci)) return;
            String query="?id="+id+"&ci="+ci;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("mitv://tvhome/detail"+query))
                        .setPackage(Records.PLAYER).putExtra("url","/tv3/lean/v"+query)
                        .putExtra("id",id).putExtra("ci",ci));
            } catch (ActivityNotFoundException|SecurityException e) { toast("当前小米播放器无法打开该节目"); }
        }).show();
    }
    private Bundle snapshot(String action) {
        Bundle result=getContentResolver().call(Status.URI,action,null,null);
        return result==null ? Bundle.EMPTY : result;
    }
    private JSONArray shows(Bundle data) {
        try { return new JSONArray(data.getString("shows","[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }
    private void refresh() {
        Bundle p=snapshot("read");
        boolean enabled=p.getBoolean("allowed");
        boolean bound=enabled && p.getBoolean("bound");
        boolean backup=enabled && p.getBoolean("listening") && !bound;
        status.setText(bound?"●  已连接":backup?"●  备用监听":enabled?"●  等待连接":"○  未启用");
        status.setTextColor(bound?GREEN:0xffffcf91);
        settings.setText(enabled?"无障碍设置":"启用监听");
        info.setText(!enabled?"请在无障碍设置中启用轻桌面伴侣":backup?"无障碍已授权，服务未连接，接收可能延迟":
                bound?(p.getBoolean("network")?"已配对  ·  局域网监听中":"仅本机  ·  局域网未连接"):"无障碍已授权，等待系统绑定");
        JSONObject row=shows(p).optJSONObject(0);
        recent.setText(row==null?"等待播放":title(row));
        last.setText(p.getString("state","暂无播放广播")+"     "+Records.time(p.getLong("last",0)));
        String[] lines=p.getString("log","暂无服务记录").split("\n");
        logs.setText(String.join("\n",Arrays.copyOf(lines,Math.min(6,lines.length))));
        sub.setText("开机广播     "+Records.time(p.getLong("boot",0))+"\n系统检查     "+Records.time(p.getLong("check",0))
                +(Health.jobs(this).getPendingJob(Health.PERIODIC)==null?"":"     ·    已排期"));
    }
    @Override public void onResume() {
        super.onResume();
        snapshot("open");
        tick.run();
    }
    @Override public void onPause() { timer.removeCallbacks(tick); super.onPause(); }
}
