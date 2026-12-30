package com.clientcaller.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Every few hours, also when On IT is closed: a new version? \u2013 a notification that downloads and installs it. */
public class UpdateJob extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            try { Updater.checkInBackground(getApplicationContext()); } catch (Exception ignored) { Err.log(ignored); }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }
}
