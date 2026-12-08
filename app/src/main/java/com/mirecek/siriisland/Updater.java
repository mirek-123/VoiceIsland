package com.mirecek.siriisland;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Updates from the GitHub releases: finds the newest release, downloads its APK, checks it is Voice Island
 * signed with this app's key and newer, and installs it.
 *
 * <p>Installing needs no Shizuku: the system installer (PackageInstaller session) asks the user to confirm.
 * Stock Android asks only the first time (Voice Island then is the installer of record), but HyperOS's
 * installer asks every time. With Shizuku ready, {@code pm install} installs silently instead. Everything
 * here except {@link #notifyUser} runs on a worker thread.
 */
final class Updater {
    private Updater() {}

    private static final String CHANNEL = "updates";
    static final int NOTIFY_ID = 4101;
    private static final int TIMEOUT_MS = 20_000;

    interface Progress { void onProgress(long done, long total); }

    /** The newest release with an APK, or null when there is none. */
    static UpdateFeed.Release fetch() throws IOException {
        HttpURLConnection h = open(BuildConfig.UPDATE_FEED, "application/vnd.github+json");
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return UpdateFeed.parse(out.toString(StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IOException("Unexpected answer from GitHub", e);
        } finally {
            h.disconnect();
        }
    }

    static String installedVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code r} is newer than this app. */
    static boolean offers(Context c, UpdateFeed.Release r) {
        return r != null && UpdateFeed.isNewer(r.version, installedVersion(c));
    }

    /** Downloads the release APK into the app's external files (readable by the Shizuku shell too). */
    static File download(Context c, UpdateFeed.Release r, Progress progress) throws IOException {
        File dir = c.getExternalFilesDir(null);
        if (dir == null) throw new IOException("Storage is not available");
        File part = new File(dir, "update.apk.part");
        File apk = new File(dir, "update.apk");
        HttpURLConnection h = open(r.apkUrl, "application/octet-stream");
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            long total = r.apkSize > 0 ? r.apkSize : h.getContentLengthLong();
            long done = 0;
            byte[] buf = new byte[64 * 1024];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                done += n;
                if (progress != null) progress.onProgress(done, total);
            }
            if (r.apkSize > 0 && done != r.apkSize) throw new IOException("Download incomplete");
        } finally {
            h.disconnect();
        }
        if (apk.exists() && !apk.delete()) throw new IOException("Cannot replace the old download");
        if (!part.renameTo(apk)) throw new IOException("Cannot save the download");
        return apk;
    }

    /** Throws unless {@code apk} is Voice Island, newer than this app and signed with the same key. */
    static void verify(Context c, File apk) throws IOException {
        PackageManager pm = c.getPackageManager();
        PackageInfo update = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (update == null || !c.getPackageName().equals(update.packageName)) {
            throw new IOException("The download is not Voice Island");
        }
        PackageInfo self;
        try {
            self = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
        if (update.getLongVersionCode() <= self.getLongVersionCode()) {
            throw new IOException("The download is not newer than this version");
        }
        if (update.signingInfo == null || !Arrays.equals(signers(update), signers(self))) {
            throw new IOException("The download is signed with a different key");
        }
    }

    private static Signature[] signers(PackageInfo p) {
        return p.signingInfo.hasMultipleSigners() ? p.signingInfo.getApkContentsSigners()
                : p.signingInfo.getSigningCertificateHistory();
    }

    /**
     * Installs {@code apk} as {@code version}. Silent when Voice Island installed itself before, or through
     * Shizuku; otherwise the system asks the user ({@link UpdateReceiver}). On success this process ends.
     */
    static void install(Context c, File apk, String version) throws IOException {
        Prefs.get(c).edit().putString(Prefs.UPDATE_INSTALLING, version).commit();
        if (BuildConfig.UPDATE_SHIZUKU && installWithShizuku(c, apk)) return;
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(apk.length());
        p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(p);
        try (PackageInstaller.Session s = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent status = new Intent(c, UpdateReceiver.class).setAction(UpdateReceiver.ACTION_STATUS)
                    .putExtra(UpdateReceiver.EXTRA_VERSION, version);
            s.commit(PendingIntent.getBroadcast(c, id, status,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    /** {@code pm install} as the shell user; false (no harm done) when Shizuku is not ready or it failed. */
    private static boolean installWithShizuku(Context c, File apk) {
        if (ShizukuSetup.state() != ShizukuSetup.State.READY) return false;
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<IShellService> shell = new AtomicReference<>();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (!ShellClient.request(c, s -> { shell.set(s); ready.countDown(); })) ready.countDown();
        });
        try {
            if (!ready.await(5, TimeUnit.SECONDS) || shell.get() == null) return false;
            // system_server cannot open files in the app's external folder, so the shell copies it out first.
            String tmp = "/data/local/tmp/voiceisland-update.apk";
            String result = shell.get().exec("cp '" + apk.getPath() + "' " + tmp + " && pm install -r -i "
                    + c.getPackageName() + " " + tmp + "; e=$?; rm -f " + tmp + "; exit $e");
            if (result.startsWith("exit=0")) return true;
            ErrorLog.note(c, "update.shizuku", result);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (android.os.RemoteException e) {
            // The shell service went away: Shizuku stopped, or the install already replaced this app.
            ErrorLog.note(c, "update.shizuku", e);
            return false;
        }
    }

    /** After this app was replaced: says which version is now running if it updated itself, and tidies up. */
    static void afterUpdate(Context c) {
        String version = Prefs.get(c).getString(Prefs.UPDATE_INSTALLING, null);
        if (version == null) return;
        Prefs.get(c).edit().remove(Prefs.UPDATE_INSTALLING).apply();
        File dir = c.getExternalFilesDir(null);
        if (dir != null) new File(dir, "update.apk").delete();
        notifyUser(c, "Voice Island updated to " + installedVersion(c), "Tap to open Voice Island.",
                PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
    }

    /** Posts the single update notification (nothing shows if notifications are off). */
    static void notifyUser(Context c, String title, String text, PendingIntent tap) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Updates", NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(NOTIFY_ID, new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_wave)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build());
    }

    /** A connection that answered 200; any other answer throws. */
    private static HttpURLConnection open(String url, String accept) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(TIMEOUT_MS);
        h.setReadTimeout(TIMEOUT_MS);
        h.setRequestProperty("User-Agent", "VoiceIsland");
        h.setRequestProperty("Accept", accept);
        int code = h.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK) {
            h.disconnect();
            throw new IOException("Server answered " + code);
        }
        return h;
    }
}
