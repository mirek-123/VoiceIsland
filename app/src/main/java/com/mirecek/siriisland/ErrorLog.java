package com.mirecek.siriisland;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Log;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A small error log kept in a text file in the app's files folder (the last 64 KB; the oldest entries
 * go first, see {@link ErrorLogText}). It records crashes of the app process (an uncaught-exception
 * handler that then hands over to the system's) and failures the app survives, noted by hand with
 * {@link #note}. The Advanced page shows it. Only the app process writes; the Shizuku shell service
 * runs in Shizuku's process and has its own logcat.
 */
final class ErrorLog {
    private static final String TAG = "SiriIsland";
    private static final String FILE = "error_log.txt";
    /** The same failure is not written again within this time of its last occurrence (a capture that fails every frame): its entry gets a repeat count instead. */
    private static final long REPEAT_MS = 10 * 60_000;
    /** How many different failures are tracked for repeats. */
    private static final int SEEN_MAX = 32;

    /** A failure written to the log, and how often it happened since. */
    private static final class Seen {
        final String base;
        /** The entry as it stands in the file (base with the count written so far). */
        String shown;
        long at;
        int count = 1, written = 1;

        Seen(String base, long at) {
            this.base = base;
            this.shown = base;
            this.at = at;
        }
    }

    private static boolean installed;
    private static String version;
    private static String hyperOs;
    private static final Map<String, Seen> seen = new LinkedHashMap<>();
    /** The text last read from the file, and the file's stamp it was read at. */
    private static String cached = "";
    private static long cachedStamp = -1;

    private ErrorLog() {}

    /** Records this process's uncaught exceptions, then lets the previous handler (the system's) go on. Once per process. */
    static synchronized void install(Context c) {
        if (installed) return;
        installed = true;
        Context app = c.getApplicationContext();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            try {
                write(app, "crash", thread, ErrorLogText.describe(e));
            } catch (Throwable ignored) {
                // The crash itself matters more than its log entry.
            }
            if (previous != null) previous.uncaughtException(thread, e);
        });
    }

    /** A failure the app caught and carries on from. */
    static void note(Context c, String tag, Throwable t) {
        note(c, tag, ErrorLogText.describe(t)); // the trace starts with the exception's own line
    }

    /** A problem worth finding later, with no exception ({@code tag} says where it came from). */
    static synchronized void note(Context c, String tag, String message) {
        Context app = c.getApplicationContext();
        long now = System.currentTimeMillis();
        String key = tag + "\n" + message;
        Seen s = seen.get(key);
        if (s != null && now - s.at < REPEAT_MS) {
            // Counted in memory. The entry in the file is rewritten when the count doubles and when the log is read.
            s.at = now;
            if (Integer.bitCount(++s.count) == 1) flush(app, s);
            return;
        }
        if (s != null) seen.remove(key);
        for (Iterator<Seen> it = seen.values().iterator(); it.hasNext(); ) if (now - it.next().at >= REPEAT_MS) it.remove();
        if (seen.size() >= SEEN_MAX) seen.remove(seen.keySet().iterator().next());
        seen.put(key, new Seen(write(app, tag, Thread.currentThread(), message), now));
    }

    /** Writes the repeat count of {@code s} into its entry in the file, if it changed. */
    private static void flush(Context app, Seen s) {
        if (s.count == s.written) return;
        String now = ErrorLogText.repeated(s.base, s.count);
        store(app, ErrorLogText.replaceLast(load(app), s.shown, now, ErrorLogText.MAX_CHARS));
        s.shown = now;
        s.written = s.count;
    }

    /** The log, oldest entry first; empty when nothing was recorded. */
    static synchronized String read(Context c) {
        for (Seen s : seen.values()) flush(c.getApplicationContext(), s);
        return load(c);
    }

    private static String load(Context c) {
        File f = file(c);
        long stamp = stamp(f);
        if (stamp != cachedStamp) {
            cached = stamp < 0 ? "" : readFile(f);
            cachedStamp = stamp;
        }
        return cached;
    }

    private static long stamp(File f) { return f.isFile() ? f.lastModified() ^ (f.length() << 32) : -1; }

    static synchronized void clear(Context c) {
        file(c).delete();
        cached = "";
        cachedStamp = -1;
        seen.clear();
    }

    /** Device, system and app facts that go on top of a shared log. */
    static String header(Context c) {
        StringBuilder s = new StringBuilder();
        s.append("Voice Island ").append(version(c)).append('\n');
        s.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        s.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(')');
        if (hyperOs == null) hyperOs = systemProperty("ro.mi.os.version.name");
        if (!hyperOs.isEmpty()) s.append(" · HyperOS ").append(hyperOs);
        s.append('\n');
        s.append("Glass: ").append(Prefs.glassMode(c)).append(" · ").append(Prefs.glassKind(c));
        String status = SiriAccessibilityService.glassStatus;
        if (!status.isEmpty()) s.append('\n').append(status);
        return s.toString();
    }

    /** Appends an entry to the log file; returns the entry as written. */
    private static synchronized String write(Context app, String tag, Thread thread, String body) {
        String entry = ErrorLogText.entry(System.currentTimeMillis(), ZoneId.systemDefault(), version(app),
                thread.getName(), tag, body);
        store(app, ErrorLogText.append(load(app), entry, ErrorLogText.MAX_CHARS));
        return entry;
    }

    /** Replaces the log file's content and keeps the read cache in step with it. */
    private static void store(Context app, String log) {
        File f = file(app);
        try {
            Files.write(f.toPath(), log.getBytes(StandardCharsets.UTF_8));
            cached = log;
            cachedStamp = stamp(f);
        } catch (IOException e) {
            Log.w(TAG, "Could not write the error log", e);
        }
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), FILE);
    }

    private static String readFile(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w(TAG, "Could not read the error log", e);
            return "";
        }
    }

    private static String version(Context c) {
        if (version == null) {
            try {
                PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                version = p.versionName + " (" + p.getLongVersionCode() + ")";
            } catch (Exception e) {
                version = "?";
            }
        }
        return version;
    }

    /** A system property, or "" when this build does not let apps read it. */
    private static String systemProperty(String name) {
        try {
            Object v = HiddenApiBypass.invoke(Class.forName("android.os.SystemProperties"), null, "get", name, "");
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "";
        }
    }
}
