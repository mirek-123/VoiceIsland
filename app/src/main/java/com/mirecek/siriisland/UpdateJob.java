package com.mirecek.siriisland;

import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.io.IOException;

/**
 * Once a day, online: looks for a new release. Ask first posts a notification; Automatic downloads and
 * installs it (silently with Shizuku; otherwise the system installer asks, from a notification or the next
 * time Voice Island opens). Waits while Voice Island or the island is on screen, so an update never closes them.
 */
public final class UpdateJob extends JobService {
    private static final int JOB_ID = 2702;
    private static final long PERIOD_MS = 24 * 60 * 60 * 1000L;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(JOB_ID) != null) return;
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, UpdateJob.class))
                .setPeriodic(PERIOD_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        String mode = Prefs.updateMode(this);
        if (Prefs.UPDATE_OFF.equals(mode)) return false;
        Context c = getApplicationContext();
        new Thread(() -> {
            boolean again = false;
            try {
                UpdateFeed.Release r = Updater.fetch();
                Prefs.get(c).edit().putLong(Prefs.UPDATE_LAST_CHECK, System.currentTimeMillis()).apply();
                if (!Updater.offers(c, r)) return;
                if (Prefs.UPDATE_ASK.equals(mode)) {
                    Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_UPDATE, true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    Updater.notifyUser(c, "Voice Island " + r.version + " is available", "Tap to see what\u2019s new and update.",
                            PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                    return;
                }
                if (MainActivity.inFront || SiriAccessibilityService.islandShowing()) {
                    again = true;
                    return;
                }
                File apk = Updater.download(c, r, null);
                Updater.verify(c, apk);
                Updater.install(c, apk, r.version);
            } catch (IOException e) {
                ErrorLog.note(c, "update.auto", e);
            } finally {
                jobFinished(params, again);
            }
        }, "update-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
