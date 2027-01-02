package dev.warage.smoothos;

import static dev.warage.smoothos.Lang.t;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * SmoothOS updates, only on the user's tap (or on launch when the popup is on): asks GitHub Releases
 * (WaraGe/SmoothOS) for the latest version, downloads SmoothOS-<version>.apk with progress and retries,
 * keeps the previously downloaded APK, checks the published .sha256 when there is one, and hands the
 * file to Android's PackageInstaller (which asks the user and accepts only the same signing key).
 */
public class Update extends JobService {
    static final String REPO = "WaraGe/SmoothOS";
    static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String RELEASES = "https://github.com/" + REPO + "/releases/";
    /** Kept identical to AndroidManifest.xml's versionName (tools/test.sh checks it). */
    static final String VERSION = "1.1.0";
    /** Kept identical to AndroidManifest.xml's versionCode; also marks a What's New badge as seen. */
    static final int VERSION_CODE = Vrr.VERSION_CODE;
    static final String USER_AGENT = "SmoothOS/" + VERSION;
    private static final int ID = 2;
    private static final long MAX_APK = Vrr.MAX_APK_BYTES;  // v0.4.4: one shared bound (UpdateFeed.MAX_APK too)
    private static final String SESSION = InstallSession.KEY;
    private static final long APPROVAL_WINDOW = InstallSession.APPROVAL_WINDOW_MS;
    private static volatile long waitingUntil;

    static volatile boolean busy, checking;
    static volatile String problem = "", why = "", checked = "";
    /**
     * v0.5.4: one immutable read of the download progress — percent (-1 idle, 0..100) and the 1-based try number.
     * Before, the card read two separate volatile ints (progress, attempt) and could show a percent from one try
     * with the try number of the next (for example "99% · 시도 2회" while the retry had not started yet). The worker
     * replaces the whole snapshot with one volatile write and the main thread reads it once.
     */
    static final class Snapshot {
        final int percent, attempt;
        /**
         * v0.5.5: the TalkBack announcement bucket of this progress (10% / 1 MB, {@link UpdateFeed#announceBucket}),
         * -1 before the first try and when idle. The card announces the progress only when this changes, so TalkBack
         * does not read out every percent step.
         */
        final int bucket;
        /**
         * v0.5.6: bytes written to the .part so far (0 when a download starts, -1 when idle) and the declared
         * Content-Length (<= 0 when the server sent none — a chunked response). The card shows the decimal bytes
         * received instead of 0% while the total is unknown.
         */
        final long bytes, total;

        Snapshot(int percent, int attempt, int bucket) {
            this(percent, attempt, bucket, -1L, -1L);
        }

        /** v0.5.6: progress with the received byte count and the declared Content-Length in one immutable write. */
        Snapshot(int percent, int attempt, int bucket, long bytes, long total) {
            this.percent = percent;
            this.attempt = attempt;
            this.bucket = bucket;
            this.bytes = bytes;
            this.total = total;
        }
    }

    private static volatile Snapshot snapshot = new Snapshot(-1, 0, -1);

    /** v0.5.4: the current progress snapshot (never null). */
    static Snapshot snapshot() {
        final Snapshot s = snapshot;
        return s == null ? new Snapshot(-1, 0, -1) : s;
    }

    /**
     * v0.5.4: the only way the worker publishes progress — both fields change together.
     * v0.5.5: keeps the announcement bucket of the current snapshot while a download is active and resets it to -1
     * when the progress goes idle (percent < 0), so the next download announces from its first bucket again.
     * v0.5.6: also keeps the received bytes / declared total while active and drops them when idle.
     */
    private static void setProgress(int percent, int attempt) {
        final Snapshot prev = snapshot();
        if (percent < 0) {
            snapshot = new Snapshot(-1, attempt, -1);
            return;
        }
        snapshot = new Snapshot(percent, attempt, prev.bucket, prev.bytes, prev.total);
    }

    /**
     * v0.5.5: progress and the TalkBack announcement bucket in one immutable write.
     * v0.5.6: going idle clears the bytes / total; the first active publish after idle starts a fresh count
     * (0 bytes, unknown total until the first chunk says otherwise).
     */
    private static void setProgress(int percent, int attempt, int bucket) {
        if (percent < 0) {
            snapshot = new Snapshot(-1, attempt, -1);
            return;
        }
        final Snapshot prev = snapshot();
        final boolean fresh = prev.percent < 0;
        snapshot = new Snapshot(percent, attempt, bucket, fresh ? 0L : prev.bytes, fresh ? 0L : prev.total);
    }

    /** v0.5.6: progress with the received byte count and the declared Content-Length (<= 0 when unknown). */
    private static void setProgress(int percent, int attempt, int bucket, long bytes, long total) {
        snapshot = new Snapshot(percent, attempt, bucket, bytes, total);
    }

    /** v0.5.6: 0..99 percent of a known total, 0 when the total is unknown (a chunked response). Overflow-safe. */
    private static int shownPercent(long done, long total) {
        if (total <= 0L) return 0;
        final long d = Math.max(0L, done);
        final long p = d >= total ? 99L
                : (d <= Long.MAX_VALUE / 100L ? d * 100L / total : (long) ((double) d * 100.0 / (double) total));
        return (int) Math.max(0L, Math.min(99L, p));
    }

    /**
     * v0.5.8 (PadCTS v1.3.18 · PayCal v0.6.2 parity): monotonic start of the current try. Reset when a download
     * starts and again when a retry starts, so a retry pause never counts toward the average-speed ETA.
     */
    private static volatile long tryStartedNanos = 0L;

    /**
     * v0.5.8: milliseconds elapsed in the current download try (monotonic), or -1 when no download is running or
     * the clock went backwards. The remaining-time estimate is shown only for the first try (attempt 1).
     */
    static long tryElapsedMs() {
        final long start = tryStartedNanos;
        if (!busy || start == 0L) return -1L;
        return elapsedMs(start);
    }

    /** v0.6.1 (PayCal v0.6.6 parity): the recent 4 s remaining-time window of the download in flight. */
    private static final UpdateFeed.EtaWindow etaWindow = new UpdateFeed.EtaWindow();

    /**
     * v0.6.1: the remaining-time sentence of the recent 4 s window for the download in flight — the current try's
     * elapsed time is passed in so a stall raises the estimate; "" when idle, cancelling or not yet computable.
     */
    static String etaText(long total) {
        if (!busy || cancelRequested || total <= 0L) return "";
        final long now = tryElapsedMs();
        if (now < 0L) return "";
        return etaWindow.etaText(total, now);
    }
    /** v0.5.3: the worker thread of the download in flight — [다운로드 취소] interrupts it to break a retry pause/read. */
    static volatile Thread downloadWorker;
    /** v0.5.3: set by cancelDownload() before the worker starts so a cancel pressed early is never lost. */
    static volatile boolean cancelRequested;

    /**
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): serialises the check-history read-modify-write of the check
     * worker (recordCheck) and clearCheckHistory — a check finishing right after [기록 비우기] can never write
     * the cleared records back. The download history has its own lock below.
     */
    private static final Object CHECK_HISTORY_LOCK = new Object();
    /** v0.6.0: serialises the download-history read-modify-write (recordDownload) and clearDownloadHistory. */
    private static final Object DOWNLOAD_HISTORY_LOCK = new Object();

    /**
     * v0.6.1 (PayCal v0.6.6 parity): the one-time undo stash of a cleared history — kept in memory just after
     * [기록 비우기] / [기록 지우기] and consumed (one undo only) by the undo call. v0.6.5: the fields and the
     * consume-once lifecycle live in the pure-Java {@link UndoStash} holder, so VrrTest can pin the
     * undoable*HistoryCount / undo*History paths on the JVM.
     */
    private static final UndoStash CHECK_UNDO = new UndoStash();
    private static final UndoStash DOWNLOAD_UNDO = new UndoStash();

    static boolean waiting() {
        return android.os.SystemClock.elapsedRealtime() < waitingUntil;
    }

    /**
     * v0.5.3 (PadCTS v1.3.12 · PadGuard v0.3.5 cross-patch): [다운로드 취소] — remembers the request and interrupts the
     * download worker. The retry pause (Thread.sleep) wakes at once, the body/redirect loops see Thread.isInterrupted()
     * and stop with "interrupted" (never retried), and the card shows the neutral cancellation notice. A press before
     * the worker starts is remembered in cancelRequested and the worker interrupts itself on its first line. Returns
     * true when a download was in flight.
     */
    static boolean cancelDownload() {
        synchronized (Update.class) {
            if (!busy) return false;
            cancelRequested = true;
            final Thread w = downloadWorker;
            if (w != null) w.interrupt();
            return true;
        }
    }

    static void cancelOld(Context c) {
        if (c == null) return;  // v0.1.3 audit: null context/service must not crash LinkProvider.onCreate
        final JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js != null) js.cancel(ID);
        final NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(ID);
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        return false;
    }

    /**
     * The newest version the last check saw, whether or not it is newer than this app.
     * v0.4.9 (PadFont v1.3.7 cross-patch): a stored value that is not a plain numeric version (News.isValidVersion)
     * — a tampered pref, a suffix or an invisible character — reads as "" instead of being shown or put into a URL.
     */
    static String latest() {
        if (Link.prefs == null) return "";
        final String v = Link.prefs.getString("latestVersion", "");
        return News.isValidVersion(v) ? v : "";
    }

    /** True when the release popup is allowed at launch (default on). */
    static boolean popupOn(Context c) {
        return SafePrefs.of(c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE)).getBoolean("updatePopup", true);
    }

    static void setPopup(Context c, boolean on) {
        SafePrefs.of(c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE)).edit().putBoolean("updatePopup", on).apply();
    }

    /** Upstream's engine-list hook: SmoothOS has none of its own (it bundles the built-in SmoothEngine 3). */
    static News news() {
        return null;
    }

    /** The app to tell the user about, or null. */
    static String newest(Context c) {
        final String v = latest();
        return !v.isEmpty() && News.newer(v, installed(c)) ? v : null;
    }

    static String installed(Context c) {
        final String known = installedNameCache;  // v0.6.6 audit: the once-a-second refresh reads it many times over
        if (!known.isEmpty()) return known;
        if (c == null) return VERSION;
        try {
            final String v = c.getPackageManager().getPackageInfo(Broker.PKG, 0).versionName;
            if (!News.isValidVersion(v)) return VERSION;  // v0.4.9: only a plain numeric version is shown
            installedNameCache = v;
            return v;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // v0.0.7 audit: never throw from the once-a-second UI refresh; v0.1.2: a restricted package can throw SecurityException too.
            return VERSION;
        }
    }

    /** v0.6.6 audit: the installed app's versionName read once, dropped together with the installed-state caches. */
    private static volatile String installedNameCache = "";

    static String page(Context c) {
        final String v = newest(c);
        return RELEASES + (v != null && !v.isEmpty() ? "tag/v" + v : "");
    }

    static HttpURLConnection open(String at) throws IOException {
        final HttpURLConnection h = (HttpURLConnection) new URL(at).openConnection();
        h.setRequestProperty("User-Agent", USER_AGENT);
        h.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream");
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        // v0.0.4: never let HttpURLConnection follow a redirect by itself (it could leave GitHub's hosts).
        // Every hop goes through follow() and downloadUrl()'s allowlist.
        h.setInstanceFollowRedirects(false);
        return h;
    }

    /**
     * Follows at most Vrr.MAX_REDIRECT_HOPS requests (the first URL and every hop validated) and returns the final
     * 200/4xx connection.
     * v0.2.2 audit: package-private so Packs.fetch (release asset download, which answers 302) uses the same allowlist.
     * v0.4.1 (cross-patch with PadFont v1.3.0 / PadCTS v1.3.0): the first URL is checked too, a relative Location is
     * resolved against the current URL before the allowlist check, and the release API check has its own rule
     * ({@link #followCheck}: api.github.com under /repos/WaraGe/SmoothOS/ only) instead of the wider download hosts.
     */
    static HttpURLConnection follow(String url, int wait) throws IOException {
        return follow(url, wait, false);
    }

    /** Release API check: every URL (the first one and each redirect hop) must pass Vrr.isAllowedCheckUrl. */
    static HttpURLConnection followCheck(String url, int wait) throws IOException {
        return follow(url, wait, true);
    }

    /** v0.4.2: the two URL rules handed to the pure redirect loop (Redirects.follow), tested on the JVM. */
    private static final Redirects.Rule CHECK_RULE = new Redirects.Rule() {
        @Override public boolean allowed(String url) {
            return Vrr.isAllowedCheckUrl(url);
        }

        @Override public String redirect(String current, String location) {
            return Vrr.checkRedirect(current, location);
        }
    };

    private static final Redirects.Rule DOWNLOAD_RULE = new Redirects.Rule() {
        @Override public boolean allowed(String url) {
            return downloadUrl(url) != null;
        }

        @Override public String redirect(String current, String location) {
            return Vrr.downloadRedirect(current, location);
        }
    };

    private static HttpURLConnection follow(String url, int wait, boolean check) throws IOException {
        // v0.4.2: the loop itself lives in Redirects (pure Java, covered by RedirectTest with a local fake HTTP server).
        return Redirects.follow(url, wait, Vrr.MAX_REDIRECT_HOPS, Update::open, check ? CHECK_RULE : DOWNLOAD_RULE,
                check ? "check-url" : "download-url");
    }

    /** Only on the user's tap (or the launch popup): reads the latest release. `done` runs on the main thread. */
    static void check(Context c, Runnable done) {
        synchronized (Update.class) {
            if (checking) {
                // v0.4.6 audit: a caller that arrives while a check is already running (launch popup + the check
                // button, or a recreated activity) used to be dropped silently — its callback never ran and the
                // launch popup never appeared. Queue it so every caller's `done` runs when this check finishes.
                // v0.4.8: the queue is a bounded array (UpdateCheck.enqueue, max 4): the old chained lambda grew
                // without bound and ran recursively (deep chains could StackOverflowError on the main thread);
                // when full, the oldest waiting callback is dropped so the newest one still runs.
                afterCheck = UpdateCheck.enqueue(afterCheck, done);
                return;
            }
            checking = true;
        }
        final Context app = c.getApplicationContext();
        try {
            new Thread(() -> {
                why = "";
                // v0.4.8: one deadline bounds the whole check (UpdateCheck.TOTAL_MS = 5 s + 1 s pause + 10 s retry).
                // Before, `wait` was a per-hop timeout of the 5-hop redirect loop, so a black-holed network could
                // stretch one check to ~151 s; now every hop's timeout is capped by the time left.
                final long deadline = UpdateCheck.deadline(System.nanoTime());
                // Upstream v0.25: if there is no answer within 5 s, ask once more and keep the reason in diagnostics.
                try {
                    String got = fetch(app, UpdateCheck.FIRST_WAIT_MS, deadline);
                    if (got == null && UpdateCheck.canRetry(UpdateCheck.remainingMs(deadline, System.nanoTime()))) {
                        android.os.SystemClock.sleep(UpdateCheck.RETRY_PAUSE_MS);
                        got = fetch(app, UpdateCheck.RETRY_WAIT_MS, deadline);
                    }
                    final String body = got;
                    // v0.4.5: every finished check is recorded (success or failure, time, cleaned reason) — the update
                    // card shows the last three results even after the process restarts.
                    recordCheck(app, body != null, body != null ? "" : why);
                    app.getMainExecutor().execute(() -> {
                        if (body == null) {
                            checked = "offline";
                        } else {
                            checked = newest(app) != null ? "newer" : "same";
                        }
                        final Runnable[] extra;
                        synchronized (Update.class) {
                            checking = false;  // still true while the result is applied, so a late caller is queued
                            extra = afterCheck;
                            afterCheck = null;
                        }
                        UpdateCheck.runAll(done, extra);
                    });
                } catch (Throwable e) {
                    // v0.0.9 audit: checking must never stay true forever (the buttons would be dead until a restart).
                    // v0.4.5 audit: an unexpected runtime exception is a failed check, not the previous 'newer' state;
                    // record time, last_ok=false and the reason so the history never shows only old successes.
                    why = String.valueOf(e);
                    checked = "offline";
                    final String failed = why;
                    try {
                        recordCheck(app, false, failed);
                    } catch (RuntimeException ignored) {
                    }
                    final Runnable[] extra;
                    synchronized (Update.class) {
                        checking = false;
                        extra = afterCheck;
                        afterCheck = null;
                    }
                    try {
                        if (done != null || extra != null) app.getMainExecutor().execute(() -> UpdateCheck.runAll(done, extra));
                    } catch (Throwable ignored) {
                    }
                }
            }, "smoothos-update").start();
        } catch (RuntimeException | Error e) {
            why = String.valueOf(e);
            checked = "offline";
            final Runnable[] extra;
            synchronized (Update.class) {
                checking = false;
                extra = afterCheck;
                afterCheck = null;
            }
            try {
                recordCheck(app, false, why);
            } catch (RuntimeException ignored) {
            }
            // v0.4.6 audit: the synchronous failure path also runs the caller's callback (it used to leave the
            // caller waiting for a check that had already ended).
            // v0.4.8: the queue is a bounded array run iteratively (UpdateCheck.runAll).
            UpdateCheck.runAll(done, extra);
        }
    }

    /** v0.4.8: queued check callbacks the current check is holding (max UpdateCheck.MAX_QUEUED_CALLBACKS); guarded
     *  by Update.class. Before it was one chained Runnable lambda (unbounded, recursive). */
    private static Runnable[] afterCheck;

    /**
     * v0.4.5 (PayCal v0.4.9 parity): records one finished update check in prefs — time (last_check), last_ok, the
     * cleaned reason (last_error) and the newest three results (check_history). Never throws out of the caller.
     */
    private static void recordCheck(Context c, boolean ok, String error) {
        if (c == null) return;
        try {
            final long now = System.currentTimeMillis();
            final String err = ok ? "" : UpdateHistory.sanitizeError(error);
            // v0.4.8: the stored keys live in UpdateHistory (one place for the card, the clear action and the report).
            // v0.6.0 (PayCal v0.6.5 CHECK_HISTORY_LOCK parity): the read-modify-write of the history array is
            // serialised with clearCheckHistory on CHECK_HISTORY_LOCK, so a worker finishing a check cannot write the
            // cleared records back after [기록 비우기].
            synchronized (CHECK_HISTORY_LOCK) {
                final android.content.SharedPreferences p = prefs(c);
                p.edit().putLong(UpdateHistory.KEY_LAST_CHECK, now).putBoolean(UpdateHistory.KEY_LAST_OK, ok)
                        .putString(UpdateHistory.KEY_LAST_ERROR, err)
                        .putString(UpdateHistory.KEY_HISTORY, UpdateHistory.append(p.getString(UpdateHistory.KEY_HISTORY, ""), ok, now, err))
                        .apply();
            }
        } catch (RuntimeException ignored) {
            // v0.4.5: a preference failure must never turn a successful check into a failed one (or crash the worker)
        }
    }

    /** v0.4.5: the last three update-check results (newest first) from prefs; empty when none or damaged. */
    private static volatile String historyRaw = "\u0000";
    private static volatile java.util.List<UpdateHistory.Record> historyParsed = java.util.Collections.emptyList();

    static java.util.List<UpdateHistory.Record> checkHistory() {
        if (Link.prefs == null) return java.util.Collections.emptyList();
        final String raw = Link.prefs.getString(UpdateHistory.KEY_HISTORY, "");
        if (raw.equals(historyRaw)) return historyParsed;
        // v0.4.5: parsed only when the stored text changed — the once-a-second refresh must not parse JSON every tick
        final java.util.List<UpdateHistory.Record> parsed = UpdateHistory.parse(raw);
        // v0.5.1 audit: publish the parsed list before the raw key, so a reader that sees the new key never gets the
        // previous list for one tick (the old order wrote raw first and could pair the new key with the old list).
        historyParsed = parsed;
        historyRaw = raw;
        return parsed;
    }

    private static String fetch(Context c, int wait, long deadlineNanos) {
        // v0.4.3: the request, the strict JSON selection and the notes cleaning live in the pure Java UpdateFeed
        // (local fake HTTP server round-trip test UpdateFeedTest). Only the preferences are Android's here.
        // v0.4.8: the whole-chain deadline (UpdateCheck.TOTAL_MS) is handed into the redirect loop and body read.
        why = "";
        final UpdateFeed.Release r = UpdateFeed.fetchRelease(API, wait, Vrr.MAX_REDIRECT_HOPS, Update::open, CHECK_RULE, "check-url",
                deadlineNanos, Redirects.SYSTEM_CLOCK);
        why = r.why;
        if (!r.ok()) return null;
        final android.content.SharedPreferences p = prefs(c);
        final String oldTag = p.getString("latestVersion", "");
        final android.content.SharedPreferences.Editor ed = p.edit().putString("latestVersion", r.tag).putString("latestApkUrl", r.apkUrl)
                .putString("latestShaUrl", r.shaUrl).putBoolean("latestShaListed", r.shaListed)
                .putString("latestNotes", r.notes).putLong("latestApkSize", r.apkSize)
                // v0.4.8: the API asset digest ("sha256:<hex>", already validated by UpdateFeed.parseDigest; "" when
                // absent or another algorithm) is stored beside the asset URLs and re-validated before installing.
                .putString("latestApkDigest", r.digestSha256)
                .putString("latestPage", r.page);
        // v0.4.5 pref hygiene: when the latest release is not newer than the installed app, or the tag changed to a
        // different version, the dialog's saved expand states (updateNotesOpen, updateShaOpen) are cleared.
        if (Vrr.resetUpdateToggles(oldTag, r.tag, News.newer(r.tag, installed(c))))
            ed.remove("updateNotesOpen").remove("updateShaOpen");
        ed.apply();
        return "ok";
    }

    /**
     * A download URL we are willing to fetch: https on GitHub's own release hosts only — github.com under this
     * repository's /WaraGe/SmoothOS/releases/download/ path, api.github.com under /repos/WaraGe/SmoothOS/..., or
     * EXACTLY objects.githubusercontent.com / release-assets.githubusercontent.com (v0.4.4: the old
     * *.githubusercontent.com suffix admitted raw / user-images / gist hosts; Update.download and every redirect hop
     * go through this rule via DOWNLOAD_RULE). Anything else, including another scheme or host, is null.
     * v0.3.9: the rule lives in Vrr.downloadUrl so VrrTest covers it on the JVM (also refuses spaces, controls,
     * backslashes and a trailing-dot host).
     */
    static String downloadUrl(Object raw) {
        return Vrr.downloadUrl(raw);
    }

    private static String sha256(File f) {
        // v0.5.8 audit: NOFOLLOW stream and a re-check, so a link swapped in after the caller's stat is refused.
        if (f == null || UpdateFeed.isSymlinkNoFollow(f) || !UpdateFeed.isRegularNoFollow(f)) return "";
        try (InputStream in = java.nio.file.Files.newInputStream(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            if (UpdateFeed.isSymlinkNoFollow(f) || !UpdateFeed.isRegularNoFollow(f)) return "";
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n);
            final StringBuilder s = new StringBuilder();
            for (byte x : md.digest()) s.append(String.format(java.util.Locale.ROOT, "%02x", x));  // v0.0.9: locale digits would break the hash
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String fetchSha(String url) {
        // v0.4.3: the redirect loop and the strict line SHA-256 parser live in pure Java UpdateFeed (UpdateFeedTest).
        return fetchShaResult(url).digest;
    }

    /** v0.4.9: the checksum fetch with its failure reason (HTTP 403/404, checksum, offline, timeout, …). */
    private static UpdateFeed.Sha fetchShaResult(String url) {
        return UpdateFeed.fetchShaResult(url, 15000, Vrr.MAX_REDIRECT_HOPS, Update::open, DOWNLOAD_RULE, "download-url");
    }

    /**
     * v0.4.9: records the last download result (ok, time, sanitized raw reason) — diagnostics state like the install
     * result: [기록 비우기] keeps it and the card, the diagnostic report and the unified report print the same
     * UpdateHistory.downloadResultBlock line. Never throws.
     * v0.5.0: also records the elapsed time (ms) and the try count, clamped to what the card accepts (negative /
     * over MAX_DURATION_MS time and 0..MAX_ATTEMPTS tries); an out-of-range value is stored as unknown (-1 / 0).
     * v0.5.1: also prepends the result to the recent download history (KEY_DOWNLOAD_HISTORY, last 3) so a worsening
     * 403/429 rate limit is visible across attempts; the old single-result keys stay as the newest value and the
     * fallback for a preference written by v0.5.0.
     */
    private static void recordDownload(Context c, boolean ok, String why, long elapsedMs, int attempts) {
        recordDownload(c, ok, why, elapsedMs, attempts, "", "");
    }

    /** v0.5.5: the same with the expected / received SHA-256 of a checksum failure ("" for every other result). */
    private static void recordDownload(Context c, boolean ok, String why, long elapsedMs, int attempts,
            String wantSha, String gotSha) {
        if (c == null) return;
        try {
            final long now = System.currentTimeMillis();
            if (now <= 0L || now > UpdateHistory.MAX_AT_MS) return;
            // v0.5.3: `msg` is the raw reason; UpdateHistory derives both the 120-char card error and the 400-char detail
            final String msg = ok ? "" : why;
            final long ms = elapsedMs >= 0L && elapsedMs <= UpdateHistory.MAX_DURATION_MS ? elapsedMs : -1L;
            final int tries = attempts >= 0 && attempts <= UpdateHistory.MAX_ATTEMPTS ? attempts : 0;
            final android.content.SharedPreferences p = prefs(c);
            synchronized (DOWNLOAD_HISTORY_LOCK) {  // v0.6.0: no read-modify-write of the download history crosses clearDownloadHistory
                final String prev = p.getString(UpdateHistory.KEY_DOWNLOAD_HISTORY, "");
                p.edit().putBoolean(UpdateHistory.KEY_DOWNLOAD_OK, ok).putLong(UpdateHistory.KEY_DOWNLOAD_AT, now)
                        .putString(UpdateHistory.KEY_DOWNLOAD_MSG, UpdateHistory.sanitizeError(msg)).putLong(UpdateHistory.KEY_DOWNLOAD_MS, ms)
                        .putInt(UpdateHistory.KEY_DOWNLOAD_TRY, tries)
                        .putString(UpdateHistory.KEY_DOWNLOAD_HISTORY,
                                UpdateHistory.appendDownload(prev, ok, now, msg, ms, tries, wantSha, gotSha))
                        .apply();
            }
        } catch (RuntimeException ignored) {
            // a preference failure must never turn a finished download into a crash
        }
    }

    /** v0.5.0: milliseconds since a System.nanoTime() start, clamped to 0..MAX_DURATION_MS; -1 when the clock went backwards. */
    private static long elapsedMs(long startNanos) {
        final long d = System.nanoTime() - startNanos;
        if (d < 0L) return -1L;
        final long ms = d / 1_000_000L;
        return ms <= UpdateHistory.MAX_DURATION_MS ? ms : -1L;
    }

    /**
     * v0.5.1: the recent download-result history (up to 3, newest first) from one prefs snapshot: the stored array
     * when it has any valid record, otherwise the v0.5.0 single result keys as a one-record history. Never throws.
     */
    static java.util.List<UpdateHistory.DownloadRecord> downloadHistory() {
        if (Link.prefs == null) return java.util.Collections.emptyList();
        try {
            final java.util.Map<String, ?> all = Link.prefs.getAll();
            return UpdateHistory.downloadHistory(SafePrefs.stringOf(all, UpdateHistory.KEY_DOWNLOAD_HISTORY, ""),
                    SafePrefs.boolOf(all, UpdateHistory.KEY_DOWNLOAD_OK, false),
                    SafePrefs.longOf(all, UpdateHistory.KEY_DOWNLOAD_AT, 0L),
                    SafePrefs.stringOf(all, UpdateHistory.KEY_DOWNLOAD_MSG, ""),
                    SafePrefs.longOf(all, UpdateHistory.KEY_DOWNLOAD_MS, -1L),
                    SafePrefs.intOf(all, UpdateHistory.KEY_DOWNLOAD_TRY, 0));
        } catch (RuntimeException e) {
            return java.util.Collections.emptyList();
        }
    }

    /**
     * v0.4.9: the last download result as one card line ("" when none or damaged). Reads prefs only.
     * v0.4.9 audit: one getAll() snapshot feeds all three keys — the once-a-second card refresh called
     * downloadResultLine from three places and SafePrefs.getX copies the whole settings map on every call.
     * v0.5.1: the newest record of the recent download history (a v0.5.0 single result still reads through it).
     */
    static String downloadResultLine() {
        final java.util.List<UpdateHistory.DownloadRecord> h = downloadHistory();
        if (h.isEmpty()) return "";
        final UpdateHistory.DownloadRecord r = h.get(0);
        return UpdateHistory.downloadResultBlock(r.ok, r.atMs, r.error, r.elapsedMs, r.attempts);
    }

    /** v0.5.1: the recent download history block for the update card and the app card ("" when none). */
    static String downloadHistoryBlock() {
        return UpdateHistory.downloadHistoryBlock(downloadHistory());
    }

    /** v0.5.1: the recent download history block for the unified diagnostic report ("" when none). */
    static String downloadHistoryReportBlock() {
        return UpdateHistory.downloadHistoryReportBlock(downloadHistory());
    }

    /**
     * v0.5.2: the persisted download-history filter chip (All / Success / Failed and the v0.5.9 failure classes) —
     * always All when there is no valid download history (an empty or cleared history resets the choice).
     * v0.5.9 audit: a remembered failure-class filter whose matching records have rotated out of the recent records is
     * reset to 전체 in prefs too, so it cannot silently revive and hide new records later. Never throws.
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): the basic chips 전체·성공·실패 and the restored filter on an
     * empty history are kept as chosen — only a failure-class filter whose records rotated out resets to 전체.
     */
    static int downloadFilter() {
        if (Link.prefs == null) return UpdateHistory.FILTER_ALL;
        try {
            final int f = UpdateHistory.downloadFilterFromStored(Link.prefs.getString(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER, ""));
            final java.util.List<UpdateHistory.DownloadRecord> records = downloadHistory();
            final int eff = UpdateHistory.downloadEffectiveFilter(records, f);
            // v0.6.0: downloadEffectiveFilter already keeps a basic chip and an empty-history filter; only a
            // failure class that rotated out changes here, and then its saved key is cleared so 전체 sticks.
            if (eff != f && !records.isEmpty()) {
                final String v = UpdateHistory.downloadFilterStored(eff);
                if (v.isEmpty()) Link.prefs.edit().remove(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER).apply();
                else Link.prefs.edit().putString(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER, v).apply();
            }
            return eff;
        } catch (RuntimeException e) {
            return UpdateHistory.FILTER_ALL;
        }
    }

    /** v0.5.2: stores the chosen download filter chip; All removes the key so the default leaves no setting behind. */
    static void saveDownloadFilter(int filter) {
        if (Link.prefs == null) return;
        try {
            final String v = UpdateHistory.downloadFilterStored(filter);
            if (v.isEmpty()) Link.prefs.edit().remove(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER).apply();
            else Link.prefs.edit().putString(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER, v).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * v0.5.2: forgets the recent download history (the array and the v0.4.9/v0.5.0 single-result keys) and the saved
     * download filter choice, after the count-confirmed dialog. [기록 비우기] for the check history keeps it (diagnostics
     * state); this is its own button. Serialised with recordDownload on Update.class. Returns the number removed.
     */
    static int clearDownloadHistory(Context c) {
        if (c == null) return 0;
        try {
            final android.content.SharedPreferences p = prefs(c);
            synchronized (DOWNLOAD_HISTORY_LOCK) {
                final int n = downloadHistory().size();
                // v0.6.1: keep the cleared records in memory for one [되돌리기] (the array and the v0.4.9/v0.5.0
                // single-result keys it removes, so a legacy-only history is restored too).
                // v0.6.5: stored in the pure-Java UndoStash holder (one undo only).
                DOWNLOAD_UNDO.stashDownload(p.getString(UpdateHistory.KEY_DOWNLOAD_HISTORY, ""), n,
                        p.contains(UpdateHistory.KEY_DOWNLOAD_AT), p.getBoolean(UpdateHistory.KEY_DOWNLOAD_OK, false),
                        p.getLong(UpdateHistory.KEY_DOWNLOAD_AT, 0L), p.getString(UpdateHistory.KEY_DOWNLOAD_MSG, ""),
                        p.getLong(UpdateHistory.KEY_DOWNLOAD_MS, -1L), p.getInt(UpdateHistory.KEY_DOWNLOAD_TRY, 0));
                p.edit().remove(UpdateHistory.KEY_DOWNLOAD_HISTORY)
                        .remove(UpdateHistory.KEY_DOWNLOAD_OK).remove(UpdateHistory.KEY_DOWNLOAD_AT)
                        .remove(UpdateHistory.KEY_DOWNLOAD_MSG).remove(UpdateHistory.KEY_DOWNLOAD_MS)
                        .remove(UpdateHistory.KEY_DOWNLOAD_TRY)
                        .remove(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER)
                        .apply();
                return n;
            }
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * v0.6.1 (PayCal v0.6.6 parity): restores the download history cleared a moment ago — once only, and never
     * over a record written in the meantime (false then). Serialised with recordDownload on DOWNLOAD_HISTORY_LOCK.
     */
    static boolean undoClearDownloadHistory(Context c) {
        if (c == null) return false;
        synchronized (DOWNLOAD_HISTORY_LOCK) {
            final UndoStash.Download stash = DOWNLOAD_UNDO.takeDownload();
            if (stash == null) return false;
            final String raw = stash.raw;
            final boolean legacy = stash.legacy;
            if (raw == null || (raw.isEmpty() && !legacy)) return false;
            try {
                final android.content.SharedPreferences p = prefs(c);
                // v0.6.4 (canUndoDownload parity): a stored value with no valid record (empty or "[]") never blocks.
                final String stored = SafePrefs.stringOf(p.getAll(), UpdateHistory.KEY_DOWNLOAD_HISTORY, "");
                if (!UpdateHistory.canUndoDownload(raw, legacy, 1, stored)) return false;
                final android.content.SharedPreferences.Editor ed = p.edit();
                if (!raw.isEmpty()) ed.putString(UpdateHistory.KEY_DOWNLOAD_HISTORY, raw);
                if (legacy) ed.putBoolean(UpdateHistory.KEY_DOWNLOAD_OK, stash.ok)
                        .putLong(UpdateHistory.KEY_DOWNLOAD_AT, stash.at)
                        .putString(UpdateHistory.KEY_DOWNLOAD_MSG, stash.msg)
                        .putLong(UpdateHistory.KEY_DOWNLOAD_MS, stash.ms)
                        .putInt(UpdateHistory.KEY_DOWNLOAD_TRY, stash.tries);
                ed.apply();
                return true;
            } catch (RuntimeException ignored) {
                return false;
            }
        }
    }

    /** v0.6.1: how many download records the last [기록 지우기] removed (for the one-time undo dialog); 0 when none. */
    static int clearedDownloadHistoryCount() {
        return DOWNLOAD_UNDO.clearedDownloadCount();
    }

    /**
     * v0.6.4 (PayCal v0.6.9 · PadCTS v1.3.24 parity): the cleared download-record count when the [되돌리기]
     * confirmation may be shown again after recreation — a stash (history array or legacy single result), count > 0
     * and no new download record stored in the meantime ({@link UpdateHistory#canUndoDownload}). Under
     * DOWNLOAD_HISTORY_LOCK. 0 when nothing can be restored. v0.6.5: the rule lives in the UndoStash holder.
     */
    static int undoableDownloadHistoryCount(Context c) {
        if (c == null) return 0;
        synchronized (DOWNLOAD_HISTORY_LOCK) {
            try {
                final android.content.SharedPreferences p = prefs(c);
                return DOWNLOAD_UNDO.undoableDownloadCount(
                        SafePrefs.stringOf(p.getAll(), UpdateHistory.KEY_DOWNLOAD_HISTORY, ""));
            } catch (RuntimeException e) {
                return 0;
            }
        }
    }

    /**
     * v0.5.1: the persisted update-history filter chip (전체 / 성공 / 실패 and the v0.6.1 failure classes) — always
     * 전체 when there is no valid history. Never throws.
     * v0.6.1 (PayCal v0.6.6 · downloadFilter parity): the basic chips and a restored filter on an empty history are
     * kept as chosen; only a failure-class filter whose records rotated out of the recent ten resets to 전체 (the
     * saved key is cleared too, so 전체 sticks).
     */
    static int historyFilter() {
        if (Link.prefs == null) return UpdateHistory.FILTER_ALL;
        try {
            final int f = UpdateHistory.filterFromStored(Link.prefs.getString(UpdateHistory.KEY_HISTORY_FILTER, ""));
            final java.util.List<UpdateHistory.Record> records = checkHistory();
            final int eff = UpdateHistory.effectiveFilter(records, f);
            if (eff != f && !records.isEmpty()) {
                final String v = UpdateHistory.filterStored(eff);
                if (v.isEmpty()) Link.prefs.edit().remove(UpdateHistory.KEY_HISTORY_FILTER).apply();
                else Link.prefs.edit().putString(UpdateHistory.KEY_HISTORY_FILTER, v).apply();
            }
            return eff;
        } catch (RuntimeException e) {
            return UpdateHistory.FILTER_ALL;
        }
    }

    /** v0.5.1: stores the chosen filter chip; All removes the key so the default leaves no setting behind. */
    static void saveHistoryFilter(int filter) {
        if (Link.prefs == null) return;
        try {
            final String v = UpdateHistory.filterStored(filter);
            if (v.isEmpty()) Link.prefs.edit().remove(UpdateHistory.KEY_HISTORY_FILTER).apply();
            else Link.prefs.edit().putString(UpdateHistory.KEY_HISTORY_FILTER, v).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /** v0.4.3: SHA-256 hex (lower case) of a signing certificate's bytes, or "" on any failure. */
    static String sha256Hex(byte[] bytes) {
        if (bytes == null) return "";
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final StringBuilder s = new StringBuilder();
            for (byte x : md.digest(bytes)) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** v0.4.3: short fingerprint of one PackageInfo's APK signer (first 8…last 6 hex), or "" when unreadable. */
    private static String signerFingerprint(android.content.pm.PackageInfo info) {
        if (info == null || info.signingInfo == null) return "";
        android.content.pm.Signature[] signers = info.signingInfo.getApkContentsSigners();
        if (signers == null || signers.length == 0) signers = info.signingInfo.getSigningCertificateHistory();
        if (signers == null || signers.length == 0) return "";
        return Vrr.shortFingerprint(sha256Hex(signers[0].toByteArray()));
    }

    /** v0.4.3 audit: the installed signer is read once — the once-a-second refresh line must not call PackageManager every tick. */
    private static volatile String signerCache;

    /** v0.4.3: short signing-certificate fingerprint of the installed SmoothOS app, or "" when it cannot be read. */
    static String installedSigner(Context c) {
        final String known = signerCache;
        if (known != null && !known.isEmpty()) return known;
        if (c == null) return "";
        try {
            final String fp = signerFingerprint(c.getPackageManager().getPackageInfo(Broker.PKG, PackageManager.GET_SIGNING_CERTIFICATES));
            if (!fp.isEmpty()) signerCache = fp;
            return fp;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }

    /** v0.4.3: short signing-certificate fingerprint of a downloaded APK file on disk, or "" when unreadable. */
    static String apkSigner(Context c, File apk) {
        // v0.5.7 audit: only a regular file is read as an APK — a planted symbolic link is never followed.
        if (c == null || apk == null || UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)) return "";
        return signerFingerprint(archiveSignerInfo(c, apk));
    }

    /**
     * v0.6.2 (PadCTS v1.3.22 · PayCal v0.6.7 · PadFont v1.3.19 parity): the ONE
     * {@code PackageManager.getPackageArchiveInfo(..., GET_SIGNING_CERTIFICATES)} read of the waiting APK that yields
     * the signing certificates, the manifest metadata ({@link PendingMeta}) and the install-compatibility fields
     * ({@link InstallArchive}) together — the card, the update popup and the pre-install check no longer parse the
     * archive more than once per path · size · mtime. Null when the archive cannot be read; never throws.
     */
    private static android.content.pm.PackageInfo archiveSignerInfo(Context c, File apk) {
        if (c == null || apk == null) return null;
        try {
            return c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * v0.6.2: the full SHA-256 certificate fingerprints of one PackageInfo's signers — a multi-signer APK uses
     * {@code getApkContentsSigners()}, a rotated key keeps its lineage in {@code getSigningCertificateHistory()}
     * (same rule as PadCTS's signerDigests / InstallCheck). Null when no signer can be read.
     */
    private static String[] signerDigests(android.content.pm.PackageInfo info) {
        if (info == null || info.signingInfo == null) return null;
        android.content.pm.Signature[] signers = info.signingInfo.hasMultipleSigners()
                ? info.signingInfo.getApkContentsSigners()
                : info.signingInfo.getSigningCertificateHistory();
        if (signers == null || signers.length == 0) signers = info.signingInfo.getApkContentsSigners();
        if (signers == null || signers.length == 0) return null;
        final String[] out = new String[signers.length];
        for (int i = 0; i < signers.length; ++i) out[i] = sha256Hex(signers[i].toByteArray());
        return out;
    }

    /**
     * v0.6.2 (PadCTS v1.3.21 · PadFont v1.3.18 parity): manifest metadata read from the waiting APK archive —
     * versionName, versionCode, minSdk and byte size. Fields the platform could not parse stay 0 / "" (never guessed).
     */
    static final class PendingMeta {
        final int minSdk;
        final long versionCode;
        final String versionName;
        final long sizeBytes;

        PendingMeta(int minSdk, long versionCode, String versionName, long sizeBytes) {
            this.minSdk = Math.max(0, minSdk);
            this.versionCode = Math.max(0L, versionCode);
            final String v = versionName == null ? "" : versionName.trim();
            this.versionName = v.length() > 64 ? v.substring(0, 64) : v;
            this.sizeBytes = Math.max(0L, sizeBytes);
        }
    }

    /**
     * v0.6.2 (PadCTS v1.3.21 · PadFont v1.3.18 PendingMetaCache parity): caches the waiting APK's manifest metadata
     * ({@link PendingMeta}) keyed by path · byte size · last-modified millis so a card re-render, the diagnostics
     * report or the update popup reuse the remembered version · minSdk · size instead of parsing the archive again.
     * A symbolic link, directory or special file is never cached (and clears the remembered entry); a changed file
     * misses at once. {@link #hits} counts reused results, {@link #misses} counts fresh stores.
     */
    static final class PendingMetaCache {
        private String key = "";
        private PendingMeta meta;
        int hits;
        int misses;

        /** True when the remembered metadata still describes this file; an invalid path clears it and returns false. */
        synchronized boolean matches(File file) {
            final String k = pendingFileKey(file);
            if (k.isEmpty()) {
                key = "";
                meta = null;
                return false;
            }
            if (k.equals(key)) {
                hits++;
                return true;
            }
            key = "";
            meta = null;
            return false;
        }

        /** The remembered metadata — null when none matches the current file. */
        synchronized PendingMeta meta() {
            return meta;
        }

        /** Stores freshly read metadata; a null value or an invalid file clears the cache instead. */
        synchronized void store(File file, PendingMeta value) {
            final String k = pendingFileKey(file);
            if (k.isEmpty() || value == null) {
                key = "";
                meta = null;
                return;
            }
            misses++;
            key = k;
            meta = value;
        }

        /** Drops the remembered metadata (no waiting APK, [파일 지우기], a new download or install). */
        synchronized void clear() {
            key = "";
            meta = null;
        }
    }

    /**
     * v0.6.2 (PadCTS v1.3.22 · PadFont v1.3.19 · PayCal v0.6.7 parity): install-compatibility fields read from the
     * waiting APK archive in the same single read — package name, canonical signing-history fingerprints
     * (comma-joined, lower-cased, sorted, de-duplicated) and version code. Fields the platform could not parse stay
     * "" / 0 and never block the install ({@link InstallCheck}).
     */
    static final class InstallArchive {
        final String packageName;
        final String signers;
        final long versionCode;

        InstallArchive(String packageName, String signers, long versionCode) {
            final String p = packageName == null ? "" : packageName.trim();
            this.packageName = p.length() > 255 ? p.substring(0, 255) : p;
            this.signers = signers == null ? "" : signers.trim().toLowerCase(java.util.Locale.ROOT);
            this.versionCode = Math.max(0L, versionCode);
        }
    }

    /**
     * v0.6.2 (PadCTS v1.3.22 · PadFont v1.3.19 · PayCal v0.6.7 parity): caches the waiting APK's install-compatibility
     * fields ({@link InstallArchive}) keyed by path · byte size · last-modified millis so the pre-install check reuses
     * the archive read the card already did instead of calling {@code getPackageArchiveInfo} again.
     */
    static final class InstallArchiveCache {
        private String key = "";
        private InstallArchive value;
        int hits;
        int misses;

        /** True when the remembered install fields still describe this file; an invalid path clears it. */
        synchronized boolean matches(File file) {
            final String k = pendingFileKey(file);
            if (k.isEmpty()) {
                key = "";
                value = null;
                return false;
            }
            if (k.equals(key)) {
                hits++;
                return true;
            }
            key = "";
            value = null;
            return false;
        }

        /** The remembered install fields — null when none matches the current file. */
        synchronized InstallArchive value() {
            return value;
        }

        /** Stores freshly read install fields; a null value or an invalid file clears the cache instead. */
        synchronized void store(File file, InstallArchive v) {
            final String k = pendingFileKey(file);
            if (k.isEmpty() || v == null) {
                key = "";
                value = null;
                return;
            }
            misses++;
            key = k;
            value = v;
        }

        /** Drops the remembered install fields (no waiting APK, [파일 지우기], a new download or install). */
        synchronized void clear() {
            key = "";
            value = null;
        }
    }

    /** v0.6.2: cache key of the waiting APK — path · NOFOLLOW size · mtime; "" for a link, directory, missing or 0-byte file. */
    private static String pendingFileKey(File apk) {
        if (apk == null || UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)) return "";
        final long len = UpdateFeed.regularFileSizeNoFollow(apk);
        final long mtime = UpdateFeed.regularFileMtimeNoFollow(apk);
        if (len <= 0L || len > MAX_APK || mtime <= 0L) return "";
        return apk.getAbsolutePath() + "|" + len + "|" + mtime;
    }

    /** v0.6.2: the shared metadata cache instance of the waiting APK (single archive read with the signer cache). */
    private static final PendingMetaCache pendingMetaCache = new PendingMetaCache();
    /** v0.6.2: the shared install-compatibility cache instance of the waiting APK. */
    private static final InstallArchiveCache pendingInstallCache = new InstallArchiveCache();

    /** v0.6.2: one archive read result shared by the signer, metadata and install-compatibility caches. */
    private static final class PendingArchive {
        final String fingerprint;
        final int signerState;
        final PendingMeta meta;
        final InstallArchive install;

        PendingArchive(String fingerprint, int signerState, PendingMeta meta, InstallArchive install) {
            this.fingerprint = fingerprint == null ? "" : fingerprint;
            this.signerState = signerState;
            this.meta = meta;
            this.install = install;
        }
    }

    /**
     * v0.6.2: ONE archive read that yields the short signer fingerprint, the signer match state, the manifest
     * metadata and the install-compatibility fields together (PadCTS v1.3.22 readPendingArchive parity).
     */
    private static PendingArchive readPendingArchive(Context c, File apk) {
        final android.content.pm.PackageInfo info = archiveSignerInfo(c, apk);
        final String fp = signerFingerprint(info);
        final String installed = installedSigner(c);
        final int state = fp.isEmpty() ? UpdateHistory.SIGNER_NONE
                : installed.isEmpty() ? UpdateHistory.SIGNER_UNKNOWN
                : installed.equals(fp) ? UpdateHistory.SIGNER_MATCH : UpdateHistory.SIGNER_DIFFER;
        int minSdk = 0;
        long code = 0L;
        String versionName = "";
        String packageName = "";
        if (info != null) {
            if (info.applicationInfo != null) minSdk = info.applicationInfo.minSdkVersion;
            code = info.getLongVersionCode();
            versionName = info.versionName == null ? "" : info.versionName.trim();
            packageName = info.packageName == null ? "" : info.packageName;
        }
        final long size = apk == null ? 0L : UpdateFeed.regularFileSizeNoFollow(apk);
        final String[] apkDigests = signerDigests(info);
        final InstallArchive install = new InstallArchive(packageName, InstallCheck.normalizeFingerprints(apkDigests), code);
        return new PendingArchive(fp, state, new PendingMeta(minSdk, code, versionName, size), install);
    }

    /** v0.4.3: the downloaded APK file of this version in the cache directory (same name Update.install downloads). */
    static File downloadedApk(Context c, String version) {
        if (c == null || version == null || News.tagVersion(version) == null) return null;
        return new File(new File(c.getCacheDir(), "updates"), "SmoothOS-" + version + ".apk");
    }

    /**
     * v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): the waiting APK's signing-key fingerprint (first 8…last 6
     * hex) and whether it matches the installed app's signer. SIGNER_NONE when there is no readable key (or the
     * file is a symbolic link), SIGNER_UNKNOWN when the installed signer itself could not be read.
     */
    static final class PendingSigner {
        final String fingerprint;
        final int state;

        PendingSigner(String fingerprint, int state) {
            this.fingerprint = fingerprint == null ? "" : fingerprint;
            this.state = state;
        }
    }

    /** v0.5.9: cache key and value of the last read waiting-APK signer (path · size · mtime), like pendingApkSha. */
    private static volatile String pendingSignerKey = "";
    private static volatile PendingSigner pendingSignerValue = new PendingSigner("", UpdateHistory.SIGNER_NONE);

    /**
     * v0.5.9: reads the waiting APK's signer once per path · size · mtime — the once-a-second card refresh and
     * the success detail must not parse the APK archive again on every tick. Only a regular file read without
     * following links is inspected; a changed/deleted file misses the key at once.
     */
    static PendingSigner pendingApkSignerInfo(Context c, String version) {
        final File apk = downloadedApk(c, version);
        if (apk == null || UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)) {
            pendingMetaCache.clear();
            pendingInstallCache.clear();
            return new PendingSigner("", UpdateHistory.SIGNER_NONE);
        }
        final String key = apk.getAbsolutePath() + "|" + UpdateFeed.regularFileSizeNoFollow(apk) + "|"
                + UpdateFeed.regularFileMtimeNoFollow(apk);
        final PendingSigner cached = pendingSignerValue;
        if (key.equals(pendingSignerKey) && cached != null) {
            // v0.6.3 audit: the metadata and install-compatibility caches can be cleared on their own (e.g. a
            // pendingApkMeta/pendingApkInstallArchive call whose path did not exist), so a signer cache hit must
            // refill them from one archive read instead of leaving the card's metadata line empty for good.
            if (!pendingMetaCache.matches(apk) || pendingMetaCache.meta() == null
                    || !pendingInstallCache.matches(apk) || pendingInstallCache.value() == null) {
                final PendingArchive refill = readPendingArchive(c, apk);
                pendingMetaCache.store(apk, refill.meta);
                pendingInstallCache.store(apk, refill.install);
            }
            return cached;
        }
        final PendingArchive archive = readPendingArchive(c, apk);
        // v0.6.2 (PadCTS v1.3.22 parity): the single archive read also fills the metadata and install-compatibility
        // caches, so the card, the popup and the pre-install check never parse the archive again.
        if (!pendingMetaCache.matches(apk) || pendingMetaCache.meta() == null) pendingMetaCache.store(apk, archive.meta);
        if (!pendingInstallCache.matches(apk) || pendingInstallCache.value() == null) pendingInstallCache.store(apk, archive.install);
        if (archive.fingerprint.isEmpty()) {
            // v0.5.9: an unreadable archive is remembered for this path · size · mtime too (no re-parse every tick);
            // a changed file gets a new key at once.
            final PendingSigner none = new PendingSigner("", UpdateHistory.SIGNER_NONE);
            pendingSignerKey = key;
            pendingSignerValue = none;
            return none;
        }
        final PendingSigner fresh = new PendingSigner(archive.fingerprint, archive.signerState);
        if (archive.signerState != UpdateHistory.SIGNER_UNKNOWN) {
            // an unreadable installed signing key is retried next call instead of pinning 확인 불가 forever
            pendingSignerKey = key;
            pendingSignerValue = fresh;
        }
        return fresh;
    }

    /**
     * v0.6.2 (PadCTS v1.3.21 · PadFont v1.3.18 parity): the waiting APK's manifest metadata (minSdk · versionCode ·
     * versionName · byte size) from {@link PendingMetaCache}, sharing ONE archive read with the signer and install
     * caches. Null when no waiting APK exists or it cannot be read.
     */
    static PendingMeta pendingApkMeta(Context c, String version) {
        final File apk = downloadedApk(c, version);
        if (apk == null || UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)) {
            pendingMetaCache.clear();
            pendingInstallCache.clear();
            return null;
        }
        if (pendingMetaCache.matches(apk) && pendingMetaCache.meta() != null) return pendingMetaCache.meta();
        pendingApkSignerInfo(c, version);
        return pendingMetaCache.matches(apk) ? pendingMetaCache.meta() : null;
    }

    /**
     * v0.6.2 (PadCTS v1.3.22 · PadFont v1.3.19 parity): the waiting APK's install-compatibility fields (package name ·
     * canonical signing history · version code) from {@link InstallArchiveCache}, sharing the same single archive read
     * as the card. Null when no waiting APK exists or it cannot be read.
     */
    static InstallArchive pendingApkInstallArchive(Context c, String version) {
        final File apk = downloadedApk(c, version);
        if (apk == null || UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)) {
            pendingMetaCache.clear();
            pendingInstallCache.clear();
            return null;
        }
        if (pendingInstallCache.matches(apk) && pendingInstallCache.value() != null) return pendingInstallCache.value();
        pendingApkSignerInfo(c, version);
        return pendingInstallCache.value();
    }

    /**
     * v0.6.2 (PadCTS v1.3.22 · PayCal v0.6.7 parity): pre-install compatibility check between the running app and the
     * verified APK — package name, signing history (rotation lineage accepted) and version code. Reuses the archive
     * fields cached by the card's single read ({@link #pendingApkInstallArchive}); unknown archive fields never block
     * and the system installer stays the final authority. Returns {@link InstallCheck#OK} or a blocking reason.
     */
    static String installBlockedReason(Context c, String version) {
        if (c == null) return InstallCheck.OK;
        final InstallArchive install = pendingApkInstallArchive(c, version);
        if (install == null) return InstallCheck.OK;
        return InstallCheck.check(c.getPackageName(), install.packageName, installedSignerFingerprints(c), install.signers,
                installedVersionCode(c), install.versionCode);
    }

    /** v0.6.2 (PadCTS v1.3.22 parity): the installed app's canonical signing-certificate fingerprints, read once. */
    private static volatile String installedSignersCache = "";

    static String installedSignerFingerprints(Context c) {
        final String known = installedSignersCache;
        if (!known.isEmpty()) return known;
        if (c == null) return "";
        try {
            final android.content.pm.PackageInfo info = c.getPackageManager().getPackageInfo(Broker.PKG, PackageManager.GET_SIGNING_CERTIFICATES);
            final String fps = InstallCheck.normalizeFingerprints(signerDigests(info));
            if (!fps.isEmpty()) installedSignersCache = fps;
            return fps;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }

    /** v0.6.2 (PadCTS v1.3.22 parity): the installed app's versionCode (0 when unreadable) for the downgrade check. */
    private static volatile long installedVersionCodeCache = 0L;

    /**
     * v0.6.3 audit: the installed versionCode is remembered once read (it cannot change while this process lives —
     * an update restarts the app), so the once-a-second card refresh does not query PackageManager every tick while a
     * waiting APK shows its same-versionCode notice. An unreadable result (0) is retried on the next call.
     */
    static long installedVersionCode(Context c) {
        final long known = installedVersionCodeCache;
        if (known > 0L) return known;
        if (c == null) return 0L;
        try {
            final long code = c.getPackageManager().getPackageInfo(Broker.PKG, 0).getLongVersionCode();
            if (code > 0L) installedVersionCodeCache = code;
            return code;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return 0L;
        }
    }

    /**
     * v0.6.5: stamp of the installed package state the caches were filled from (versionCode · lastUpdateTime, see
     * {@link InstallCheck#installedStamp}) — empty until the first resume read.
     */
    private static volatile String installedStateStamp = "";

    /**
     * v0.6.5 (설치 상태 캐시 수명주기): drops the installed-state caches (installed signer · signing fingerprints ·
     * versionCode · waiting-APK signer/meta/install caches) when the package's lastUpdateTime or versionCode changed
     * since they were filled. The pure comparison rule is {@link InstallCheck#installedStateStale}; a cold stamp
     * only records the stamp, an unreadable stamp (empty) never drops anything.
     */
    static synchronized void noteInstalledState(long versionCode, long lastUpdateTime) {
        final String stamp = InstallCheck.installedStamp(versionCode, lastUpdateTime);
        if (stamp.isEmpty()) return;
        if (installedStateStamp.isEmpty()) {
            installedStateStamp = stamp;
            return;
        }
        if (!InstallCheck.installedStateStale(installedStateStamp, stamp)) return;
        signerCache = null;
        installedSignersCache = "";
        installedVersionCodeCache = 0L;
        installedNameCache = "";
        pendingSignerKey = "";
        pendingSignerValue = new PendingSigner("", UpdateHistory.SIGNER_NONE);
        pendingMetaCache.clear();
        pendingInstallCache.clear();
        installedStateStamp = stamp;
    }

    /**
     * v0.6.5: reads the installed package's versionCode · lastUpdateTime once and invalidates the installed-state
     * caches if the package changed (called from MainActivity.onResume and the install result receiver, so the
     * once-a-second card refresh still never calls PackageManager).
     */
    static void refreshInstalledState(Context c) {
        if (c == null) return;
        try {
            final android.content.pm.PackageInfo info = c.getPackageManager().getPackageInfo(Broker.PKG, 0);
            noteInstalledState(info.getLongVersionCode(), info.lastUpdateTime);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // unreadable package info leaves the caches and the last stamp as they are
        }
    }

    /** v0.4.3: short fingerprint of the downloaded APK of this version, or "" when it was not downloaded yet. */
    static String pendingApkSigner(Context c, String version) {
        return pendingApkSignerInfo(c, version).fingerprint;
    }

    /** v0.5.9: how the waiting APK's signing key compares with the installed app (UpdateHistory.SIGNER_*). */
    static int pendingApkSignerState(Context c, String version) {
        return pendingApkSignerInfo(c, version).state;
    }

    /** v0.5.7: cache key and value of the last hashed pending APK (the once-a-second refresh must not re-hash it). */
    private static volatile String pendingShaKey = "", pendingShaValue = "";

    /**
     * v0.4.4 (PadCTS v1.3.4 / PayCal v0.4.8 parity): the 64-hex SHA-256 of the downloaded APK of this version in the
     * cache directory, or "" when it is not there or cannot be read. Only a strict 64-hex digest
     * (Vrr.isSha256Hex) is returned, so a missing, failed or damaged value is never shown as a verified hash.
     * v0.5.7 audit: only a regular file read without following links is hashed (a planted link is refused), and the
     * digest is cached by path, size and mtime so the once-a-second card refresh does not re-read the APK.
     */
    static String pendingApkSha(Context c, String version) {
        final File apk = downloadedApk(c, version);
        if (apk == null || UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)) return "";
        final String key = apk.getAbsolutePath() + "|" + UpdateFeed.regularFileSizeNoFollow(apk) + "|"
                + UpdateFeed.regularFileMtimeNoFollow(apk);
        final String cached = pendingShaValue;
        if (key.equals(pendingShaKey) && Vrr.isSha256Hex(cached)) return cached;
        final String sha = sha256(apk);
        if (!Vrr.isSha256Hex(sha)) return "";
        pendingShaKey = key;
        pendingShaValue = sha;
        return sha;
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): the newest release version that has a verified downloaded APK
     * waiting in the cache directory, or "" when none. Derived from the latest checked version and a regular,
     * non-symlink file at the download name — after the update is installed the latest version stays recorded, so
     * the file can still be cleaned from the card.
     */
    static String pendingApkVersion(Context c) {
        // v0.5.7: only a release newer than the installed app waits to be installed (PadCTS pendingState parity);
        // after the update is installed the leftover cache file is cleaned by the next download's cleanup.
        final String v = newest(c);
        if (v == null || v.isEmpty()) return "";
        final File apk = downloadedApk(c, v);
        return apk != null && UpdateFeed.isRegularNoFollow(apk) && !UpdateFeed.isSymlinkNoFollow(apk) ? v : "";
    }

    /** v0.5.7: file name of the waiting APK ("SmoothOS-<version>.apk"), or "" when there is none. */
    static String pendingApkName(Context c) {
        final String v = pendingApkVersion(c);
        return v.isEmpty() ? "" : UpdateFeed.apkName(v);
    }

    /** v0.5.7: byte size of the waiting APK read without following links, 0 when there is none. */
    static long pendingApkSize(Context c) {
        final String v = pendingApkVersion(c);
        return v.isEmpty() ? 0L : UpdateFeed.regularFileSizeNoFollow(downloadedApk(c, v));
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): [파일 지우기] — deletes the waiting update APK and its
     * pending dialog prefs, then removes leftover SmoothOS-* temp / old APK files (`UpdateFeed.cleanup`). Refuses
     * while a download is running (false). A symbolic link is deleted as the link itself (its target is never
     * followed), a real directory or special file is left untouched (false), and a missing entry still clears the
     * prefs and returns true. Never throws.
     * v0.6.6 (candidate 1): once the APK itself is gone, its own companion `.idsig` is removed with it (own-only ·
     * NOFOLLOW, `UpdateStorage.deletePendingIdsig`) so [오래된 파일 정리] is not needed afterwards; another version's
     * `.idsig` stays for the cleanup button.
     */
    static boolean deletePendingApk(Context c) {
        if (c == null) return false;
        // v0.5.7 audit: the busy check and the delete/cleanup run under the same lock Update.install takes when it
        // flips busy — a download starting at the same moment cannot have its fresh .part removed by cleanup.
        synchronized (Update.class) {
            if (busy) return false;
            try {
                final String v = pendingApkVersion(c);  // v0.5.8 audit: the same verified waiting version the card shows
                final File apk = v.isEmpty() ? null : downloadedApk(c, v);
                boolean gone = true;
                if (apk != null) gone = UpdateFeed.deletePendingFile(apk);
                // v0.6.6 (candidate 1): the waiting APK's own companion .idsig goes with the deleted APK (own-only ·
                // NOFOLLOW). When the APK itself is still there, the companion stays with it.
                if (apk != null && !UpdateFeed.entryExists(apk)) UpdateStorage.deletePendingIdsig(apk);
                // v0.5.9 audit: the waiting-file SHA-256, signer, metadata and install-compatibility caches never outlive a delete.
                pendingShaKey = "";
                pendingShaValue = "";
                pendingSignerKey = "";
                pendingSignerValue = new PendingSigner("", UpdateHistory.SIGNER_NONE);
                pendingMetaCache.clear();
                pendingInstallCache.clear();
                try {
                    // pending prefs of the waiting file: the dialog's expand / SHA states do not outlive the file.
                    prefs(c).edit().remove("updateNotesOpen").remove("updateShaOpen").apply();
                } catch (RuntimeException ignored) {
                }
                try {
                    UpdateFeed.cleanup(new File(c.getCacheDir(), "updates"), UpdateFeed.DISK_FS);
                } catch (RuntimeException ignored) {
                }
                if (apk != null && UpdateFeed.entryExists(apk)) gone = false;
                return gone;
            } catch (RuntimeException e) {
                return false;
            }
        }
    }

    /** The latest APK size from the release JSON in bytes (0 when unknown). */
    static long latestApkSize(Context c) {
        return c == null ? 0L : prefs(c).getLong("latestApkSize", 0L);
    }

    /**
     * v0.4.4: downloads the engine DLL of `tag` (e.g. "engine-3") through the shared pure-Java UpdateFeed.fetchEngine —
     * the same Redirects.follow loop and downloadUrl allowlist as the APK download (302 to
     * release-assets.githubusercontent.com allowed, every hop checked, host matched exactly), bounded to Pack.MAX
     * bytes, hashed and compared with frame-interpolation.dll.sha256 when that asset is published (HTTP 404 = none
     * published, any other checksum failure refuses the engine).
     */
    static UpdateFeed.Engine fetchEngine(String tag) {
        final String dll = RELEASES + "download/" + tag + "/frame-interpolation.dll";
        return UpdateFeed.fetchEngine(dll, dll + ".sha256", Pack.MAX, 15000, Vrr.MAX_REDIRECT_HOPS, Update::open, DOWNLOAD_RULE, "download-url");
    }

    /** Downloads (with progress, retries, kept previous APK and sha check) and hands it to the system. */
    static void install(Context c) {
        final String v = newest(c);
        synchronized (Update.class) {
            // v0.0.6 audit: the version also becomes a file name in the cache directory, so it must still be a plain
            // version string (digits and dots only), never a stored value with a path separator.
            if (busy || v == null || News.tagVersion(v) == null) return;
            busy = true;
            waitingUntil = 0;
            setProgress(0, 0, -1);  // v0.5.4: one immutable snapshot; v0.5.5: a fresh announcement bucket
            tryStartedNanos = System.nanoTime();  // v0.5.8: the ETA clock starts with this try
            etaWindow.reset();  // v0.6.1: a fresh download starts with an empty 4 s window
            cancelRequested = false;  // v0.5.3: a fresh download starts uncancelled
        }
        problem = "";
        final Context app = c.getApplicationContext();
        // v0.4.6 hygiene: starting an install ends the dialog's saved expand states and the previous install result.
        // v0.4.9: the previous download result no longer describes this attempt either (it is written when it ends).
        clearDialogToggles(app);
        clearInstallResult(app);
        clearDownloadResult(app);
        final Thread worker = new Thread(() -> {
            final long startedNanos = System.nanoTime();  // v0.5.0: elapsed time of this attempt for the download result line
            final File dir = new File(app.getCacheDir(), "updates");
            final File apk = new File(dir, UpdateFeed.apkName(v));
            UpdateFeed.Prep prep = null;  // v0.5.3: the real try count for the download record even when an exception ends the worker
            // v0.5.5: the expected / received SHA-256 of a final checksum failure, for the failure detail's short line.
            String shaExpected = "", shaActual = "";
            try {
                // v0.5.3: a cancel pressed before the worker started is remembered and stops it on its first line.
                if (cancelRequested) Thread.currentThread().interrupt();
                // v0.0.6 audit: check the stored addresses again before fetching (they came from an allowlisted release,
                // but the download path must not trust a stored value blindly).
                final String url = downloadUrl(prefs(app).getString("latestApkUrl", ""));
                final String shaUrl = downloadUrl(prefs(app).getString("latestShaUrl", ""));
                // v0.2.2 audit: the release listed a .sha256 asset (even if its stored address was unusable). The
                // checksum must then be fetched and checked; it is never silently skipped.
                final boolean shaListed = prefs(app).getBoolean("latestShaListed", false);
                // v0.4.9: failure reasons are short tokens (no-url, checksum, digest-disagree, HTTP 403/404, …) that
                // UpdateHistory.downloadProblem turns into one six-language sentence for the card and the report.
                if (url == null) throw new IOException("no-url");
                if (shaListed && (shaUrl == null || shaUrl.isEmpty())) throw new IOException("checksum");
                final UpdateFeed.Sha shaRes = fetchShaResult(shaUrl);
                final String wantSha = shaRes.digest;
                // v0.1.2 audit: when the release publishes a .sha256 asset but fetching it failed, the download used to
                // proceed without any checksum check. Refuse and retry instead of silently skipping verification.
                if (shaListed && wantSha.isEmpty())
                    throw new IOException(shaRes.why.isEmpty() ? "checksum" : shaRes.why);
                // v0.4.8 (PadFont v1.3.6 · PadGuard v0.3.1 · PadCTS v1.3.8 cross-patch): the API asset digest is a
                // second independent source. The stored value is re-validated (parseDigest — sha256: or 64-hex only,
                // never trusting prefs blindly); when both the .sha256 asset and the digest are known they must
                // agree (a swapped asset cannot pass), and when only the digest is known it becomes the expected
                // checksum instead of downloading unverified.
                final String digestSha = UpdateFeed.parseDigest(prefs(app).getString("latestApkDigest", ""));
                if (!digestSha.isEmpty() && !wantSha.isEmpty() && !digestSha.equals(wantSha.toLowerCase(java.util.Locale.ROOT))) {
                    shaExpected = digestSha;  // v0.5.5: API digest vs the published .sha256 asset
                    shaActual = wantSha.toLowerCase(java.util.Locale.ROOT);
                    throw new IOException("digest-disagree");
                }
                final String expectSha = wantSha.isEmpty() ? digestSha : wantSha;
                final boolean needSha = shaListed || !expectSha.isEmpty();
                // v0.4.6: directory setup, cleanup, cache reuse / corrupt-cache discard, the retry loop, size cap,
                // checksum, .dl/.part cleanup and the .prev backup / restore all live in pure-Java
                // UpdateFeed.prepareApk (pinned by UpdateFeedTest on a fake filesystem and a local fake server).
                prep = UpdateFeed.prepareApk(dir, v, needSha, expectSha, url, MAX_APK, 3, 15000,
                        Vrr.MAX_REDIRECT_HOPS, Update::open, DOWNLOAD_RULE, "download-url", UpdateFeed.DISK_FS,
                        new UpdateFeed.Progress() {
                            @Override public void at(int p, int a) {
                                if (!cancelRequested) {  // v0.5.3: a late progress after [다운로드 취소] never overwrites the card
                                    setProgress(p, a);
                                }
                            }

                            @Override public void atBucket(int p, int a, int bucket) {
                                // v0.5.5: progress together with its TalkBack announcement bucket (10% / 1 MB)
                                if (!cancelRequested) setProgress(p, a, bucket);
                            }

                            @Override public void atBytes(long done, long total, int a, int bucket) {
                                // v0.5.6: bytes received and the declared Content-Length on every 64 KB chunk; a
                                // chunked response has total <= 0 and the card shows the decimal received size.
                                if (!cancelRequested) {
                                    setProgress(shownPercent(done, total), a, bucket, done, total);
                                    // v0.6.1: a sample of this try's 4 s remaining-time window (known total only).
                                    if (total > 0L && done >= 0L) {
                                        final long elapsed = tryElapsedMs();
                                        if (elapsed >= 0L) etaWindow.add(done, elapsed);
                                    }
                                }
                            }
                        },
                        new UpdateFeed.Retry() {
                            @Override public void waiting(int a, String why, long pause) {
                                if (!cancelRequested) {
                                    setProgress(snapshot().percent, a + 1);  // v0.5.0: the next try is under way (a failed try number + 1)
                                    problem = UpdateHistory.reasonText(why);  // v0.4.9: six-language reason during a retry
                                }
                            }

                            @Override public void retrying(int retry, int total, String why, long pause) {
                                if (!cancelRequested) {  // v0.5.3: the retry notice (retry 1/2) instead of the raw reason
                                    tryStartedNanos = System.nanoTime();  // v0.5.8: a retry restarts the ETA clock
                                    etaWindow.reset();  // v0.6.1: a retry starts with an empty 4 s window
                                    setProgress(0, retry + 1, -1, 0L, 0L);  // v0.5.6: a retry starts again from 0 bytes
                                    problem = Lang.f("s_dl_retry_notice", retry, total);
                                }
                            }
                        },
                        Thread::sleep);  // v0.5.3: an interruptible pause — [다운로드 취소] wakes it at once
                setProgress(snapshot().percent, prep.attempts);  // v0.5.0: 0 for a reused cache, 1..tries for a real download (incl. the last try)
                if (!prep.ok) {
                    // v0.4.7 audit: a full cache volume is said honestly instead of a raw ENOSPC message, and the
                    // retry loop already stopped after the first try (UpdateFeed.isSpace).
                    // v0.4.9: every download failure (space, checksum, sha256 mismatch, too large, HTTP 403/404, …)
                    // goes through the same six-language classifier (UpdateHistory.downloadProblem / reasonText).
                    // v0.5.5: a final sha256 mismatch carries both digests for the failure detail's short line.
                    shaExpected = prep.wantSha == null ? "" : prep.wantSha;
                    shaActual = prep.gotSha == null ? "" : prep.gotSha;
                    throw new IOException(prep.why == null || prep.why.isEmpty() ? "download" : prep.why);
                }
                // v0.5.4: a cancel that arrived as the download finished must not open the installer screen.
                if (cancelRequested || Thread.currentThread().isInterrupted()) throw new IOException("interrupted");
                // v0.6.2 (PadCTS v1.3.22 · PayCal v0.6.7 parity): the pre-install compatibility check runs before the
                // installer session opens — package name, signing history and versionCode — so a mismatched or
                // downgraded file is explained on the card instead of failing silently in the system installer.
                final String blocked = installBlockedReason(app, v);
                if (!InstallCheck.OK.equals(blocked)) throw new IOException(InstallCheck.TOKEN_PREFIX + blocked);
                problem = "";  // v0.4.5: a try that succeeds after an earlier failure leaves no stale failure text
                setProgress(100, prep.attempts, 10);  // v0.5.5: 100% is its own full announcement bucket
                // v0.5.5 audit: the success record is written only after hand() ruled out a late cancel — before, a
                // cancel during the installer copy left BOTH a success record and a canceled record for one attempt.
                final long doneMs = elapsedMs(startedNanos);  // the download's own time, not the installer copy
                final int handed = hand(app, apk);
                if (handed == HAND_CANCELED) {
                    // v0.5.4: [다운로드 취소] arrived while the APK was being copied to the installer session — the
                    // session is abandoned, the verified APK stays in the cache and the card says it was canceled.
                    throw new IOException("interrupted");
                }
                recordDownload(app, true, "", doneMs, prep.attempts, "", "");
                if (handed != HAND_OPENED) {
                    // v0.4.7: the .prev backup is never moved back over the APK slot after a failed hand(); the freshly
                    // verified APK stays for a retry (reused without a new download) and only an unusable slot goes.
                    UpdateFeed.dropUnusableApk(UpdateFeed.DISK_FS, apk, new File(dir, UpdateFeed.prevName(v)));
                }
            } catch (Exception | Error e) {  // v0.1.3 audit: an Error must not leave busy stuck true (dead update button)
                final String why = e.getMessage() == null || e.getMessage().isEmpty() ? String.valueOf(e) : e.getMessage();
                // v0.5.3: a user cancel is a neutral notice (not a failure), and the recorded try count is the real one
                // from the download loop — a retry cancelled during its pause must not be counted as tried.
                final boolean canceled = cancelRequested || "interrupted".equals(why);
                if (canceled) problem = Lang.s("s_dl_canceled");
                else problem = UpdateHistory.downloadProblem(why);  // v0.4.9: classified six-language sentence
                recordDownload(app, false, canceled ? "interrupted" : why, elapsedMs(startedNanos),
                        prep != null ? prep.attempts : Math.max(0, snapshot().attempt), shaExpected, shaActual);
                // v0.2.2 audit: a failed or abandoned download leaves no .part or .dl temp file behind.
                // v0.5.2 audit: only a regular file or the link itself is removed (never a directory/special).
                try {
                    final File part = new File(dir, UpdateFeed.partName(v));
                    UpdateFeed.deleteQuiet(part);
                    UpdateFeed.deleteQuiet(new File(part.getPath() + ".dl"));
                } catch (RuntimeException ignored) {
                }
                busy = false;
                setProgress(-1, snapshot().attempt);
            } finally {
                Thread.interrupted();  // v0.5.3: clear the flag [다운로드 취소] set, so it never leaks into the next download
                synchronized (Update.class) {
                    // v0.5.4: only the worker that is still the current one clears the shared cancel state. After
                    // hand() opened the installer busy became false, so a new download may already have started and
                    // had its own early cancel pressed — an old worker must never wipe that request.
                    if (downloadWorker == Thread.currentThread()) {
                        downloadWorker = null;
                        cancelRequested = false;
                    }
                }
            }
        }, "smoothos-download");
        synchronized (Update.class) {
            if (busy) downloadWorker = worker;  // v0.5.3: cancelDownload() can reach it even before start()
        }
        try {
            worker.start();
        } catch (RuntimeException | Error e) {  // v0.1.2 audit: busy must never stay true (dead update button)
            problem = Lang.s("s_dl_failed_plain");  // v0.4.9: six-language sentence (the thread could not start)
            recordDownload(app, false, "download", -1L, 0);
            busy = false;
            setProgress(-1, snapshot().attempt);
            synchronized (Update.class) {
                if (downloadWorker == worker) downloadWorker = null;
                cancelRequested = false;
            }
        }
    }

    // ------------------------------------------------------------------ v0.4.6: install result, check-history management

    /** v0.4.6: clears the update dialog's saved expand states (updateNotesOpen, updateShaOpen) — a stale open state
     * must not carry over from the previous release when an install starts or the popup is marked as seen. */
    static void clearDialogToggles(Context c) {
        if (c == null) return;
        try {
            prefs(c).edit().remove("updateNotesOpen").remove("updateShaOpen").apply();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * v0.4.6: records what Android's PackageInstaller said about our session (success, canceled by the user, refused
     * by device policy, or failed with a reason) so the update card shows it — also after the process was replaced
     * by a successful update. Never throws.
     */
    private static void recordInstall(Context c, int status, String message) {
        if (c == null) return;
        try {
            final long now = System.currentTimeMillis();
            if (now <= 0L || now > UpdateHistory.MAX_AT_MS) return;
            final String msg = status == UpdateHistory.INSTALL_SUCCESS ? "" : UpdateHistory.sanitizeError(message);
            prefs(c).edit().putInt(UpdateHistory.KEY_INSTALL_STATUS, status).putLong(UpdateHistory.KEY_INSTALL_AT, now)
                    .putString(UpdateHistory.KEY_INSTALL_MSG, msg).apply();
        } catch (RuntimeException ignored) {
            // a preference failure must never crash the installer broadcast receiver
        }
    }

    /** v0.4.6: starts a new install attempt — the previous install result no longer describes the card. */
    static void clearInstallResult(Context c) {
        if (c == null) return;
        try {
            // v0.4.8: a new install attempt clears only the previous install result (one retention rule in UpdateHistory).
            prefs(c).edit().remove(UpdateHistory.KEY_INSTALL_STATUS).remove(UpdateHistory.KEY_INSTALL_AT)
                    .remove(UpdateHistory.KEY_INSTALL_MSG).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * v0.4.9: starts a new download attempt — the previous download result no longer describes the card.
     * v0.5.1: only the legacy single-result keys are removed; the recent download history (KEY_DOWNLOAD_HISTORY)
     * stays so the last three attempts, including a worsening 403/429 limit, remain visible and are kept after
     * [기록 비우기] as diagnostics state.
     */
    static void clearDownloadResult(Context c) {
        if (c == null) return;
        try {
            prefs(c).edit().remove(UpdateHistory.KEY_DOWNLOAD_OK).remove(UpdateHistory.KEY_DOWNLOAD_AT)
                    .remove(UpdateHistory.KEY_DOWNLOAD_MSG).remove(UpdateHistory.KEY_DOWNLOAD_MS)
                    .remove(UpdateHistory.KEY_DOWNLOAD_TRY).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /** v0.4.6: the last install result as one card line ("" when there is none or it is damaged). Reads prefs only. */
    static String installResultLine() {
        if (Link.prefs == null) return "";
        try {
            final int st = Link.prefs.getInt(UpdateHistory.KEY_INSTALL_STATUS, Integer.MIN_VALUE);
            if (st == Integer.MIN_VALUE) return "";
            return UpdateHistory.installResultBlock(st, Link.prefs.getLong(UpdateHistory.KEY_INSTALL_AT, 0L),
                    Link.prefs.getString(UpdateHistory.KEY_INSTALL_MSG, ""));
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** v0.4.6: forgets only the update check history (check_history), after the count-confirmed dialog. Returns the
     * number of records removed. The last check time/reason (last_check, last_error) stay as diagnostics state. */
    static int clearCheckHistory(Context c) {
        if (c == null) return 0;
        try {
            final android.content.SharedPreferences p = prefs(c);
            synchronized (CHECK_HISTORY_LOCK) {  // v0.6.0: no read-modify-write of recordCheck crosses this clear
                final String before = p.getString(UpdateHistory.KEY_HISTORY, "");
                final int n = UpdateHistory.parse(before).size();
                // v0.6.1: keep the cleared raw JSON and count in memory for one [되돌리기] (v0.6.5: UndoStash holder).
                CHECK_UNDO.stashCheck(before, n);
                // v0.4.8: one retention rule (UpdateHistory.CLEARED_BY_HISTORY_RESET) — only check_history goes; the last
                // check and the last install result stay as diagnostics state and the report prints them.
                // v0.5.1: the saved filter choice goes too, so the empty history is shown as 전체.
                final android.content.SharedPreferences.Editor ed = p.edit();
                for (String key : UpdateHistory.CLEARED_BY_HISTORY_RESET) if (UpdateHistory.clearedByHistoryReset(key)) ed.remove(key);
                ed.apply();
                historyParsed = java.util.Collections.emptyList();
                historyRaw = "\u0000";
                return n;
            }
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * v0.6.1 (PayCal v0.6.6 parity): restores the check history cleared a moment ago — once only, and never over a
     * record written in the meantime (false then). Serialised with recordCheck on CHECK_HISTORY_LOCK.
     */
    static boolean undoClearCheckHistory(Context c) {
        if (c == null) return false;
        synchronized (CHECK_HISTORY_LOCK) {
            final UndoStash.Check stash = CHECK_UNDO.takeCheck();
            if (stash == null) return false;
            final String raw = stash.raw;
            if (raw == null || raw.isEmpty()) return false;
            try {
                final android.content.SharedPreferences p = prefs(c);
                // v0.6.4 (canUndo parity): a stored value with no valid record (empty or "[]") never blocks.
                final String stored = SafePrefs.stringOf(p.getAll(), UpdateHistory.KEY_HISTORY, "");
                if (!UpdateHistory.canUndo(raw, 1, stored)) return false;
                p.edit().putString(UpdateHistory.KEY_HISTORY, raw).apply();
                historyParsed = java.util.Collections.emptyList();
                historyRaw = "\u0000";
                return true;
            } catch (RuntimeException ignored) {
                return false;
            }
        }
    }

    /** v0.6.1: how many check records the last [기록 비우기] removed (for the one-time undo dialog); 0 when none. */
    static int clearedCheckHistoryCount() {
        return CHECK_UNDO.clearedCheckCount();
    }

    /**
     * v0.6.4 (PayCal v0.6.9 · PadCTS v1.3.24 parity): the cleared check-record count when the [되돌리기] confirmation
     * may be shown again after the screen was recreated — the stash is present, count > 0 and no new check record was
     * stored in the meantime ({@link UpdateHistory#canUndo}). Checked under the same CHECK_HISTORY_LOCK as
     * clearCheckHistory / undoClearCheckHistory. 0 when nothing can be restored.
     * v0.6.5: the rule lives in the pure-Java UndoStash holder (unit tested in VrrTest v065).
     */
    static int undoableCheckHistoryCount(Context c) {
        if (c == null) return 0;
        synchronized (CHECK_HISTORY_LOCK) {
            try {
                final android.content.SharedPreferences p = prefs(c);
                return CHECK_UNDO.undoableCheckCount(
                        SafePrefs.stringOf(p.getAll(), UpdateHistory.KEY_HISTORY, ""));
            } catch (RuntimeException e) {
                return 0;
            }
        }
    }

    /** v0.4.6: the persisted last update check (last_check / last_ok / last_error) for the diagnostics and report. */
    static long lastCheckAt() {
        return Link.prefs == null ? 0L : Link.prefs.getLong(UpdateHistory.KEY_LAST_CHECK, 0L);
    }

    static boolean lastCheckOk() {
        return Link.prefs != null && Link.prefs.getBoolean(UpdateHistory.KEY_LAST_OK, false);
    }

    static String lastCheckError() {
        return Link.prefs == null ? "" : Link.prefs.getString(UpdateHistory.KEY_LAST_ERROR, "");
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return SafePrefs.of(c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE));
    }

    /**
     * Hands the downloaded APK to PackageInstaller; the system asks the user and takes it only with the same key.
     * v0.4.7: the session decisions are pure Java (InstallSession.plan) — stale sessions of an earlier run or from an
     * expired approval window are abandoned one by one (a failing abandonSession no longer stops the install), only
     * an active session inside the approval window blocks as "Installing." (before, any active session blocked
     * every later install forever), and an empty or oversized APK is refused before a session is created.
     * v0.5.4: returns {@link #HAND_OPENED} when the installer dialog was opened, {@link #HAND_CANCELED} when
     * [다운로드 취소] arrived before the session was committed (the session is abandoned and the installer never
     * opens) and {@link #HAND_FAILED} on failure (the caller keeps the cache as it is).
     */
    private static int hand(Context c, File file) {
        final android.content.SharedPreferences sp = prefs(c);
        PackageInstaller all = null;
        int id = -1;
        try {
            all = c.getPackageManager().getPackageInstaller();
            final int storedId = sp.getInt(SESSION, -1);
            final java.util.List<PackageInstaller.SessionInfo> mine = all.getMySessions();
            final InstallSession.Existing[] list = new InstallSession.Existing[mine == null ? 0 : mine.size()];
            for (int i = 0; i < list.length; ++i) {
                final PackageInstaller.SessionInfo x = mine.get(i);
                list[i] = x == null ? null : new InstallSession.Existing(x.getSessionId(), x.getAppPackageName(), x.isActive());
            }
            final InstallSession.Plan plan = InstallSession.plan(Broker.PKG, list, storedId, waiting());
            if (plan.clearStored) sp.edit().remove(SESSION).apply();
            if (plan.busy) throw new IOException(Lang.s("s_install_busy"));  // v0.4.9: six languages
            for (int old : plan.abandon) {
                try {
                    all.abandonSession(old);
                } catch (RuntimeException ignored) {
                    // a session already finished or being abandoned by the system must not stop this install
                }
            }
            final long size = file.length();
            if (!InstallSession.usableApk(size)) throw new IOException(Lang.s("s_apk_empty"));  // v0.4.9: six languages
            // v0.5.8 audit (PadCTS v1.3.18 parity): only a regular file opened without following links is handed to
            // the installer — a symbolic link planted at the cache path after verification is refused, never read.
            if (file == null || UpdateFeed.isSymlinkNoFollow(file) || !UpdateFeed.isRegularNoFollow(file)) throw new IOException("files");
            if (cancelRequested || Thread.currentThread().isInterrupted()) throw new HandCanceled();  // v0.5.4: late cancel never opens the installer
            final PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(Broker.PKG);
            id = all.createSession(p);
            try (PackageInstaller.Session s = all.openSession(id)) {
                long n = 0;
                try (InputStream in = java.nio.file.Files.newInputStream(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS); OutputStream out = s.openWrite("app", 0, size)) {
                    final byte[] b = new byte[65536];
                    for (int k; (k = in.read(b)) > 0; n += k) out.write(b, 0, k);
                    s.fsync(out);
                }
                if (n != size) throw new IOException(n + " / " + size);
                sp.edit().putInt(SESSION, id).apply();
                if (cancelRequested || Thread.currentThread().isInterrupted()) throw new HandCanceled();  // v0.5.4: checked again right before commit
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Result.class).putExtra(SESSION, id),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
            }
            waitingUntil = android.os.SystemClock.elapsedRealtime() + APPROVAL_WINDOW;
            problem = "";  // v0.4.5: the installer opened — clear any earlier download failure text
            busy = false;
            setProgress(-1, snapshot().attempt);
            return HAND_OPENED;
        } catch (HandCanceled canceled) {
            // v0.5.4: a late cancel — drop the uncommitted session quietly (no install failure is recorded) and let
            // the worker report the neutral cancellation notice.
            if (id >= 0) {
                sp.edit().remove(SESSION).apply();
                if (all != null) {
                    try {
                        all.abandonSession(id);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            return HAND_CANCELED;
        } catch (IOException | RuntimeException e) {
            if (id >= 0) {
                sp.edit().remove(SESSION).apply();
                if (all != null) {
                    try {
                        all.abandonSession(id);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            final String detail = UpdateHistory.sanitizeError(e.getMessage() == null ? String.valueOf(e) : e.getMessage());
            final String base = Lang.s("s_installer_open_failed");  // v0.4.9: six languages
            problem = detail.isEmpty() ? base : base + " (" + detail + ")";
            // v0.4.6: an installer that could not be opened is a failed install result too (shown on the update card).
            recordInstall(c, UpdateHistory.INSTALL_FAILURE, problem);
            busy = false;
            setProgress(-1, snapshot().attempt);
            return HAND_FAILED;
        }
    }

    /** v0.5.4: hand() results — the installer opened, it failed, or a late cancel stopped it before the commit. */
    private static final int HAND_FAILED = 0, HAND_OPENED = 1, HAND_CANCELED = -1;

    /** v0.5.4: thrown inside hand() when [다운로드 취소] arrived before the installer session was committed. */
    private static final class HandCanceled extends Exception {
        HandCanceled() {
            super("interrupted", null, false, false);
        }
    }

    /** What the system says about the new version. After a success this process is replaced. */
    public static class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (c == null || i == null) return;
            final int id = i.getIntExtra(SESSION, -1);
            final android.content.SharedPreferences sp = prefs(c);
            final int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            final String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Intent next = null;
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                try {
                    next = i.getParcelableExtra(Intent.EXTRA_INTENT);
                } catch (RuntimeException ignored) {
                }
            }
            // v0.4.7: the boundary rules (session id mismatch / forged broadcast, PENDING_USER_ACTION with or without
            // the installer activity, final status recording) live in pure Java InstallSession.receive.
            final InstallSession.Outcome o = InstallSession.receive(id, sp.getInt(SESSION, -1), s, next != null, msg);
            if (!o.accepted) return;
            if (o.resetBusy) {
                busy = false;
                setProgress(-1, snapshot().attempt);
            }
            if (o.pending) {
                if (o.openNext) {
                    waitingUntil = android.os.SystemClock.elapsedRealtime() + APPROVAL_WINDOW;
                    try {
                        c.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                        return;
                    } catch (RuntimeException e) {
                        // fall through: the installer window could not be opened
                    }
                }
                waitingUntil = 0;
                sp.edit().remove(SESSION).apply();
                problem = Lang.s("s_installer_open_failed");  // v0.4.9: six languages
                recordInstall(c, UpdateHistory.INSTALL_FAILURE, problem);
                return;
            }
            sp.edit().remove(SESSION).apply();
            waitingUntil = 0;
            // v0.6.5: a finished install session may have changed the installed package state — drop the stale caches.
            refreshInstalledState(c);
            // v0.4.6: every final status (installed / canceled / refused / failed reason) is recorded so the update
            // card shows it — also after a successful update replaced this process.
            recordInstall(c, o.recordStatus, o.recordMessage);
            if (o.problem == InstallSession.PROBLEM_CLEAR) problem = "";  // a successful install leaves no stale text
            else if (o.problem == InstallSession.PROBLEM_FAILED) {
                // v0.4.8: EXTRA_STATUS_MESSAGE ("INSTALL_FAILED_*") was pasted raw into the card text (control chars,
                // bidi, unbounded length). Now it is sanitized and classified into six-language sentences
                // (UpdateHistory.installReasonText), and an empty message reads as the plain install-failed kind.
                final String reason = UpdateHistory.installReasonText(msg);
                problem = reason.isEmpty() ? Lang.s("s_install_failed")
                        : Lang.f("s_install_failed_reason", reason);  // v0.4.9: six languages
            }
        }
    }
}
