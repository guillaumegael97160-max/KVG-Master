package com.laboratoirekvg.master;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.Future;

public final class AlertSyncJob extends JobService {
    private int generation;
    private Future<?> running;
    @Override public boolean onStartJob(JobParameters args) {
        final int run=++generation;
        running=AndroidAlerts.IO.submit(()->{
            boolean retry;
            try { retry=!AndroidAlerts.poll(getApplicationContext()); } catch(Exception failure) { retry=true; }
            final boolean again=retry;
            new Handler(Looper.getMainLooper()).post(()->{if(generation==run)jobFinished(args,again);});
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters args) {
        generation++;
        if(running!=null)running.cancel(true);
        return true;
    }
}
