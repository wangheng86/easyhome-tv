package com.aiyakuaile.easybridge;

import android.app.job.*;
import android.content.*;

public final class Health extends JobService {
    static final int PERIODIC=10, TEST=11;
    static JobScheduler jobs(Context c) { return c.getSystemService(JobScheduler.class); }
    static void schedule(Context c) {
        if (jobs(c).getPendingJob(PERIODIC)!=null) return;
        int result=jobs(c).schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,Health.class))
                .setPeriodic(30*60_000L).setPersisted(true).build());
        if (result!=JobScheduler.RESULT_SUCCESS) Records.event(c,"定期检查未获调度");
    }
    static void cancel(Context c) {
        jobs(c).cancel(PERIODIC);
        jobs(c).cancel(TEST);
    }
    @Override public boolean onStartJob(JobParameters p) {
        if (!Records.allowed(this)) {
            Records.stop(this);
            return false;
        }
        Records.prefs(this).edit().putLong("check",System.currentTimeMillis()).apply();
        Records.start(this,"系统任务 · 恢复备用监听");
        return false;
    }
    @Override public boolean onStopJob(JobParameters p) { return false; }
}
