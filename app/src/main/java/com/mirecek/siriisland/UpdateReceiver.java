package com.mirecek.siriisland;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** The system installer's answer to an update ({@link Updater#install}). */
public final class UpdateReceiver extends BroadcastReceiver {
    static final String ACTION_STATUS = "com.mirecek.siriisland.UPDATE_STATUS";
    static final String EXTRA_VERSION = "version";

    /** The system's install question, waiting for Voice Island to come to the front (Android lets only a visible app open it). */
    private static volatile Intent pending;

    /** The waiting install question, once. */
    static Intent takePending() {
        Intent i = pending;
        pending = null;
        return i;
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (!ACTION_STATUS.equals(intent.getAction())) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String version = intent.getStringExtra(EXTRA_VERSION);
        android.util.Log.i("VoiceIsland", "update " + version + ": install status " + status);
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // First update without Shizuku: the system asks the user (and, the first time, for permission
                // to install apps). Straight away while Voice Island is open; else from a notification, or
                // when Voice Island next comes to the front.
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
                if (confirm == null) return;
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (MainActivity.inFront) {
                    c.startActivity(confirm);
                } else {
                    pending = confirm;
                    Updater.notifyUser(c, "Voice Island " + version + " is ready", "Tap to install the update.",
                            PendingIntent.getActivity(c, 1, confirm, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                }
            }
            case PackageInstaller.STATUS_SUCCESS -> { } // this process is about to be replaced
            default -> {
                Prefs.get(c).edit().remove(Prefs.UPDATE_INSTALLING).apply();
                if (status == PackageInstaller.STATUS_FAILURE_ABORTED) return; // the user said no
                String why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                ErrorLog.note(c, "update.install", "status " + status + ": " + why);
                if (MainActivity.inFront) Toast.makeText(c, "The update could not be installed", Toast.LENGTH_LONG).show();
            }
        }
    }
}
