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
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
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
    static final String VERSION = "0.4.1";
    /** Kept identical to AndroidManifest.xml's versionCode; also marks a What's New badge as seen. */
    static final int VERSION_CODE = Vrr.VERSION_CODE;
    static final String USER_AGENT = "SmoothOS/" + VERSION;
    private static final int ID = 2;
    private static final long MAX_APK = 200L * 1024 * 1024;
    private static final String SESSION = "updateSession";
    private static final long APPROVAL_WINDOW = 10 * 60 * 1000L;
    private static volatile long waitingUntil;

    static volatile boolean busy, checking;
    static volatile String problem = "", why = "", checked = "";
    static volatile int progress = -1, attempt = 0; // progress -1 idle, else 0..100

    static boolean waiting() {
        return android.os.SystemClock.elapsedRealtime() < waitingUntil;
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

    /** The newest version the last check saw, whether or not it is newer than this app. */
    static String latest() {
        return Link.prefs == null ? "" : Link.prefs.getString("latestVersion", "");
    }

    /** True when the release popup is allowed at launch (default on). */
    static boolean popupOn(Context c) {
        return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("updatePopup", true);
    }

    static void setPopup(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("updatePopup", on).apply();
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
        try {
            final String v = c.getPackageManager().getPackageInfo(Broker.PKG, 0).versionName;
            return v == null || v.isEmpty() ? VERSION : v;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // v0.0.7 audit: never throw from the once-a-second UI refresh; v0.1.2: a restricted package can throw SecurityException too.
            return VERSION;
        }
    }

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

    private static HttpURLConnection follow(String url, int wait, boolean check) throws IOException {
        String at = url;
        for (int hop = 0; hop < Vrr.MAX_REDIRECT_HOPS; ++hop) {
            if (at == null || (check ? !Vrr.isAllowedCheckUrl(at) : downloadUrl(at) == null))
                throw new IOException(check ? "check-url" : "download-url");
            final HttpURLConnection h = open(at);
            h.setConnectTimeout(wait);
            h.setReadTimeout(wait);
            try {
                final int code = h.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    final String to = h.getHeaderField("Location");
                    h.disconnect();
                    if (to == null) throw new IOException("redirect");
                    final String next;
                    if (check) {
                        next = Vrr.checkRedirect(at, to);
                    } else {
                        if (!to.equals(to.trim())) throw new IOException("redirect");
                        try {
                            next = new URL(new URL(at), to).toString();
                        } catch (java.net.MalformedURLException e) {
                            throw new IOException("redirect");
                        }
                        if (downloadUrl(next) == null) throw new IOException("redirect");
                    }
                    if (next == null) throw new IOException("redirect");
                    at = next;
                    continue;
                }
                return h;
            } catch (IOException | RuntimeException e) {
                // v0.0.5 audit: a failed response code read must not leak the connection/socket.
                h.disconnect();
                throw e;
            }
        }
        throw new IOException("redirect-loop");
    }

    /** Only on the user's tap (or the launch popup): reads the latest release. `done` runs on the main thread. */
    static void check(Context c, Runnable done) {
        synchronized (Update.class) {
            if (checking) return;
            checking = true;
        }
        final Context app = c.getApplicationContext();
        try {
            new Thread(() -> {
                why = "";
                // Upstream v0.25: if there is no answer within 5 s, ask once more and keep the reason in diagnostics.
                try {
                    String got = fetch(app, 5000);
                    if (got == null) {
                        android.os.SystemClock.sleep(1000);
                        got = fetch(app, 10000);
                    }
                    final String body = got;
                    app.getMainExecutor().execute(() -> {
                        checking = false;
                        if (body == null) {
                            checked = "offline";
                        } else {
                            checked = newest(app) != null ? "newer" : "same";
                        }
                        if (done != null) done.run();  // v0.1.2 audit: a null callback used to crash the main thread
                    });
                } catch (Throwable e) {
                    // v0.0.9 audit: checking must never stay true forever (the buttons would be dead until a restart).
                    checking = false;
                    why = String.valueOf(e);
                    try {
                        if (done != null) app.getMainExecutor().execute(done);
                    } catch (Throwable ignored) {
                    }
                }
            }, "smoothos-update").start();
        } catch (RuntimeException | Error e) {
            checking = false;
            why = String.valueOf(e);
        }
    }

    private static String fetch(Context c, int wait) {
        HttpURLConnection h = null;
        why = "";  // v0.0.7 audit: a failed first attempt must not leave a stale reason after the retry succeeds
        try {
            h = followCheck(API, wait);
            final int code = h.getResponseCode();
            if (code != 200) {
                why = "HTTP " + code + (code == 403 || code == 404 ? " (GitHub API)" : "");
                return null;
            }
            final String s;
            try (InputStream in = h.getInputStream()) {
                s = new String(Pack.read(in, 1 << 20), StandardCharsets.UTF_8);
            }
            // v0.0.9 audit: the release JSON is read with Vrr's strict parser instead of org.json's lenient one.
            // Raw control characters, non-finite numbers (1e999), trailing text, duplicate keys and lone surrogate
            // escapes are refused whole rather than silently accepted.
            final Vrr.Node root = Vrr.parse(s);
            if (root.kind != 'o') {
                why = "json";
                return null;
            }
            // Only a plain version string in a real string field: "v" alone, "vv1.0", numbers (1e999), null and booleans are refused.
            final Vrr.Node tagNode = root.obj.get("tag_name");
            final String tag = tagNode != null && tagNode.kind == 's' ? News.tagVersion(tagNode.str) : null;
            if (tag == null) {
                why = "tag";
                return null;
            }
            String apk = "", sha = "";
            boolean shaListed = false;
            final String want = "SmoothOS-" + tag + ".apk";
            final Vrr.Node assets = root.obj.get("assets");
            if (assets != null && assets.kind == 'a') for (Vrr.Node a : assets.arr) {
                if (a == null || a.kind != 'o') continue;
                final Vrr.Node nm = a.obj.get("name");
                if (nm == null || nm.kind != 's') continue;
                final String name = nm.str;
                final boolean isSha = name.equals(want + ".sha256") || name.equals("SmoothOS-" + tag + ".sha256");
                final Vrr.Node urlNode = a.obj.get("browser_download_url");
                final String url = urlNode != null && urlNode.kind == 's' ? downloadUrl(urlNode.str) : null;
                if (url == null) {
                    // v0.2.2 audit: a listed checksum asset whose address is not allowed must not quietly turn into
                    // "no checksum": remember that the release promised one.
                    if (isSha) shaListed = true;
                    continue;
                }
                if (name.equals(want)) apk = url;
                if (isSha) {
                    shaListed = true;
                    sha = url;
                }
            }
            if (apk.isEmpty()) {
                why = "no-apk-asset";
                return null;
            }
            // v0.0.5 audit: a JSON null in body is not text; with the strict parser anything but a string is absent.
            final Vrr.Node bodyNode = root.obj.get("body");
            final String notes = bodyNode != null && bodyNode.kind == 's' ? bodyNode.str : "";
            // v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5): remote release notes shown in the update dialog
            // lose escape sequences, control and invisible bidi/zero-width characters before they are stored.
            final String cleanNotes = Vrr.sanitizeReleaseNotes(notes, 4000);
            final Vrr.Node pageNode = root.obj.get("html_url");
            final String page = pageNode != null && pageNode.kind == 's' ? pageNode.str : "";
            prefs(c).edit().putString("latestVersion", tag).putString("latestApkUrl", apk).putString("latestShaUrl", sha)
                    .putBoolean("latestShaListed", shaListed)
                    .putString("latestNotes", cleanNotes)
                    // v0.3.9: html_url must really be this repository's https github.com release page (no fake host,
                    // another repo, query, fragment, credentials or backslash); otherwise the repository URL is used.
                    .putString("latestPage", Vrr.releasePageUrl(page, tag)).apply();
            return "ok";
        } catch (Exception e) {
            why = e.getMessage() == null || e.getMessage().isEmpty() ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + e.getMessage();
            return null;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * A download URL we are willing to fetch: https on GitHub's own hosts only (github.com, api.github.com,
     * objects.githubusercontent.com). Anything else, including another scheme or host, is null.
     * v0.3.9: the rule lives in Vrr.downloadUrl so VrrTest covers it on the JVM (also refuses spaces, controls,
     * backslashes and a trailing-dot host).
     */
    static String downloadUrl(Object raw) {
        return Vrr.downloadUrl(raw);
    }

    private static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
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
        if (url == null || url.isEmpty()) return "";
        HttpURLConnection h = null;
        try {
            h = follow(url, 15000);
            if (h.getResponseCode() != 200) return "";
            try (InputStream in = h.getInputStream()) {
                final String s = new String(Pack.read(in, 4096), StandardCharsets.UTF_8);
                final java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b([0-9a-fA-F]{64})\\b").matcher(s);
                return m.find() ? m.group(1).toLowerCase(java.util.Locale.ROOT) : "";
            }
        } catch (Exception e) {
            return "";
        } finally {
            if (h != null) h.disconnect();
        }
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
            progress = 0;
            attempt = 0;
        }
        problem = "";
        final Context app = c.getApplicationContext();
        final Thread worker = new Thread(() -> {
            final File dir = new File(app.getCacheDir(), "updates");
            final File apk = new File(dir, "SmoothOS-" + v + ".apk");
            final File prev = new File(dir, "SmoothOS-" + v + ".apk.prev");
            final File part = new File(dir, "SmoothOS-" + v + ".apk.part");
            boolean ok = false;
            try {
                // v0.0.7 audit: directory setup and cleanup are inside the guarded block too, so busy is never left true.
                dir.mkdirs();
                cleanup(dir, apk.getName(), prev.getName(), part.getName());
                // v0.0.6 audit: check the stored addresses again before fetching (they came from an allowlisted release,
                // but the download path must not trust a stored value blindly).
                final String url = downloadUrl(prefs(app).getString("latestApkUrl", ""));
                final String shaUrl = downloadUrl(prefs(app).getString("latestShaUrl", ""));
                // v0.2.2 audit: the release listed a .sha256 asset (even if its stored address was unusable). The
                // checksum must then be fetched and checked; it is never silently skipped.
                final boolean shaListed = prefs(app).getBoolean("latestShaListed", false);
                if (url == null) throw new IOException(t("받을 주소가 없습니다.", "No download address."));
                if (shaListed && (shaUrl == null || shaUrl.isEmpty()))
                    throw new IOException(t("체크섬 주소를 읽지 못했습니다.", "Could not read the checksum address."));
                final String wantSha = fetchSha(shaUrl);
                // v0.1.2 audit: when the release publishes a .sha256 asset but fetching it failed, the download used to
                // proceed without any checksum check. Refuse and retry instead of silently skipping verification.
                if (shaListed && wantSha.isEmpty())
                    throw new IOException(t("체크섬을 받지 못했습니다.", "Could not fetch the checksum."));
                if (apk.exists() && (wantSha.isEmpty() ? !shaListed : wantSha.equals(sha256(apk)))) {
                    // A complete earlier download is kept and reused (only without a checksum when the release has none).
                    progress = 100;
                    ok = true;
                } else {
                    IOException last = null;
                    for (int tries = 1; tries <= 3 && !ok; ++tries) {
                        attempt = tries;
                        progress = 0;
                        try {
                            download(url, part, shaUrls(wantSha));
                            if (apk.exists()) Files.move(apk.toPath(), prev.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            Files.move(part.toPath(), apk.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            ok = true;
                        } catch (IOException e) {
                            last = e;
                            problem = e.getMessage() == null ? e.toString() : e.getMessage();
                            part.delete();
                            android.os.SystemClock.sleep(800L * tries);
                        }
                    }
                    if (!ok) throw last == null ? new IOException("download") : last;
                }
                progress = 100;
                hand(app, apk);
            } catch (Exception | Error e) {  // v0.1.3 audit: an Error must not leave busy stuck true (dead update button)
                final String why = e.getMessage() == null || e.getMessage().isEmpty() ? String.valueOf(e) : e.getMessage();
                problem = t("받지 못했습니다. 와이파이를 확인하고 다시 누르세요. 기존 APK는 보존됩니다. (", "Could not download. Check Wi-Fi and try again; the previous APK is kept. (") + why + ")";
                // v0.2.2 audit: a failed or abandoned download leaves no .part or .dl temp file behind.
                try {
                    part.delete();
                    new File(part.getPath() + ".dl").delete();
                } catch (RuntimeException ignored) {
                }
                busy = false;
                progress = -1;
            }
        }, "smoothos-download");
        try {
            worker.start();
        } catch (RuntimeException | Error e) {  // v0.1.2 audit: busy must never stay true (dead update button)
            problem = t("받지 못했습니다. 다시 시도해 주세요. (", "Could not download. Try again. (") + e + ")";
            busy = false;
            progress = -1;
        }
    }

    /** v0.0.4: removes stale .part/.dl temp files and leftovers of other versions; keeps only this version's apk and .prev. */
    private static void cleanup(File dir, String keepApk, String keepPrev, String keepPart) {
        final String[] names = dir.list();
        if (names == null) return;
        for (String name : names) {
            if (name.equals(keepApk) || name.equals(keepPrev) || name.equals(keepPart) || name.equals(keepPart + ".dl")) continue;
            if (name.endsWith(".part") || name.endsWith(".dl") || name.endsWith(".prev") || (name.startsWith("SmoothOS-") && name.endsWith(".apk"))) {
                final File f = new File(dir, name);
                // never follow a symlink out of the cache directory
                try {
                    if (f.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) f.delete();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String shaUrls(String sha) {
        return sha;
    }

    private static void download(String url, File to, String wantSha) throws IOException {
        final File tmp = new File(to.getPath() + ".dl");
        HttpURLConnection h = null;
        try {
            h = follow(url, 15000);
            final int code2 = h.getResponseCode();
            if (code2 != 200) throw new IOException("HTTP " + code2);
            final long size = h.getContentLengthLong();
            if (size > MAX_APK) throw new IOException("too large: " + size);
            long n = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                final byte[] b = new byte[65536];
                int last = -1;
                for (int k; (k = in.read(b)) > 0; n += k) {
                    if (n + k > MAX_APK) throw new IOException("too large");
                    out.write(b, 0, k);
                    if (size > 0) {
                        final int p = (int) Math.min(100, n * 100 / size);
                        if (p != last) {
                            progress = Math.max(0, Math.min(99, p));
                            last = p;
                        }
                    }
                }
            }
            if (size >= 0 && n != size) throw new IOException("short " + n + "/" + size);
            if (wantSha != null && !wantSha.isEmpty()) {
                final String got = sha256(tmp);
                if (!wantSha.equals(got)) throw new IOException("sha256 mismatch");
            }
            Files.move(tmp.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (h != null) h.disconnect();
            if (tmp.exists()) tmp.delete();
        }
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Hands the downloaded APK to PackageInstaller; the system asks the user and takes it only with the same key. */
    private static void hand(Context c, File file) throws IOException {
        final PackageInstaller all = c.getPackageManager().getPackageInstaller();
        final android.content.SharedPreferences sp = prefs(c);
        int id = -1;
        try {
            for (PackageInstaller.SessionInfo x : all.getMySessions()) {
                if (!Broker.PKG.equals(x.getAppPackageName())) continue;
                if (x.isActive()) throw new IOException(t("설치하고 있습니다.", "Installing."));
                sp.edit().remove(SESSION).apply();
                all.abandonSession(x.getSessionId());
            }
            final PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(Broker.PKG);
            id = all.createSession(p);
            try (PackageInstaller.Session s = all.openSession(id)) {
                final long size = file.length();
                long n = 0;
                try (InputStream in = new FileInputStream(file); OutputStream out = s.openWrite("app", 0, size)) {
                    final byte[] b = new byte[65536];
                    for (int k; (k = in.read(b)) > 0; n += k) out.write(b, 0, k);
                    s.fsync(out);
                }
                if (n != size) throw new IOException(n + " / " + size);
                sp.edit().putInt(SESSION, id).apply();
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Result.class).putExtra(SESSION, id),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
            }
            waitingUntil = android.os.SystemClock.elapsedRealtime() + APPROVAL_WINDOW;
            busy = false;
            progress = -1;
        } catch (IOException | RuntimeException e) {
            if (id >= 0) {
                sp.edit().remove(SESSION).apply();
                try {
                    all.abandonSession(id);
                } catch (RuntimeException ignored) {
                }
            }
            problem = t("설치 창을 열지 못했습니다. (", "Could not open the installer. (") + (e.getMessage() == null ? String.valueOf(e) : e.getMessage()) + ")";
            busy = false;
            progress = -1;
        }
    }

    /** What the system says about the new version. After a success this process is replaced. */
    public static class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (c == null || i == null) return;
            final int id = i.getIntExtra(SESSION, -1);
            final android.content.SharedPreferences sp = prefs(c);
            if (id < 0 || id != sp.getInt(SESSION, -1)) return;
            final int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                waitingUntil = android.os.SystemClock.elapsedRealtime() + APPROVAL_WINDOW;
                busy = false;
                final Intent next = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (next == null) {
                    waitingUntil = 0;
                    sp.edit().remove(SESSION).apply();
                    problem = t("설치 창을 열지 못했습니다.", "Could not open the installer.");
                    return;
                }
                try {
                    c.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                } catch (RuntimeException e) {
                    waitingUntil = 0;
                    sp.edit().remove(SESSION).apply();
                    problem = t("설치 창을 열지 못했습니다.", "Could not open the installer.");
                }
                return;
            }
            sp.edit().remove(SESSION).apply();
            waitingUntil = 0;
            busy = false;
            progress = -1;
            if (s != PackageInstaller.STATUS_SUCCESS && s != PackageInstaller.STATUS_FAILURE_ABORTED) {
                final String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                problem = t("설치하지 못했습니다. (", "Could not install. (") + (msg == null ? "" : msg) + ")";
            }
        }
    }
}
