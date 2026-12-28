package com.example.dailycare;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Sends changes to Google Drive. The system retries it, with growing gaps, if it fails. */
public class SyncJob extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            if (!Drive.enabled(this)) {
                jobFinished(params, false);
                return;
            }
            String problem = Drive.save(this, false);
            // Only a lost connection is worth retrying; other problems need the user.
            jobFinished(params, problem != null && problem.startsWith("No connection"));
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
