package dev.warage.smoothos;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;

/**
 * v0.4.3: the pure-Java part of the SmoothOS update feed (no Android imports), so tools/test.sh can hold it on a PC
 * against a local fake HTTP server:
 *  1. {@link #fetchRelease} — the release API request through the shared {@link Redirects} loop, then
 *     {@link #parse} selects the APK and .sha256 assets (browser_download_url), the release page (html_url), the
 *     sanitized notes and the APK size from the strict Vrr JSON tree;
 *  2. {@link #fetchSha} — the .sha256 asset request through the same loop and {@link #parseSha256}, a linear
 *     scan for a whole 64-hex SHA-256 token (never a regex);
 *  3. {@link #notesCollapsible} / {@link #notesSummary} / {@link #notesFull} — the collapsed one-line release-note
 *     summary and the expandable full notes (markdown stripped, controls escaped out, surrogate-safe caps);
 *  4. v0.4.4: {@link #fetchEngine} — the engine DLL download shared with Packs.fetch: the same Redirects.follow
 *     loop (302 to release-assets.githubusercontent.com), a bounded read (never more than maxBytes), the SHA-256
 *     of the received bytes and the published .sha256 asset checked through {@link #fetchShaOrNull}.
 * Update (Android) keeps only the preferences, the connection opener and the download/install handoff.
 */
final class UpdateFeed {
    /** v0.4.3: collapsed release-note summary length on the update dialog. */
    static final int NOTES_SUMMARY_CHARS = Vrr.NOTES_SUMMARY_CHARS;
    /** v0.4.3: safety cap of the expanded release notes (same as the stored latestNotes text). */
    static final int NOTES_FULL_MAX_CHARS = Vrr.NOTES_FULL_MAX_CHARS;
    /** The release JSON body and the checksum text are read with these caps. */
    static final int MAX_JSON = 1 << 20, MAX_SHA = 4096;
    /** v0.4.4: the largest APK / engine file accepted (200 MiB, the same bound Update.MAX_APK enforces on a download). */
    static final long MAX_APK = Vrr.MAX_APK_BYTES;

    /**
     * What one release API answer says. `why` is "" on success, else the same short reason Update used to record
     * ("json", "tag", "no-apk-asset", "HTTP 403 (GitHub API)", "IOException: check-url", "Bad: …").
     */
    static final class Release {
        String tag = "", apkUrl = "", shaUrl = "", notes = "", page = "", why = "";
        boolean shaListed;
        long apkSize;
        /** v0.4.8 (PadFont v1.3.6 · PadGuard v0.3.1 · PadCTS v1.3.8 cross-patch): the SHA-256 hex of the chosen APK
         *  asset's API "digest" field ("sha256:<hex>" or bare 64 hex), lower-cased; "" when absent or another
         *  algorithm (sha512:, md5:, …) was published instead. */
        String digestSha256 = "";

        boolean ok() {
            return why.isEmpty();
        }
    }

    private UpdateFeed() {
    }

    /**
     * v0.4.3: selects the release assets from the strict JSON tree (Vrr.parse). Only the exact asset names of this
     * tag are accepted: "SmoothOS-&lt;tag&gt;.apk" and "SmoothOS-&lt;tag&gt;.apk.sha256" (or "SmoothOS-&lt;tag&gt;.sha256");
     * every browser_download_url must pass Vrr.downloadUrl. A listed checksum whose address is not allowed still
     * marks shaListed (a promise of a checksum is never silently dropped), the release page goes through
     * Vrr.releasePageUrl and the notes through Vrr.sanitizeReleaseNotes.
     */
    static Release parse(String json) {
        final Release r = new Release();
        if (json == null) {
            r.why = "json";
            return r;
        }
        final Vrr.Node root;
        try {
            root = Vrr.parse(json);
        } catch (Vrr.Bad e) {
            r.why = e.getMessage() == null || e.getMessage().isEmpty() ? "Bad" : "Bad: " + e.getMessage();
            return r;
        } catch (RuntimeException e) {
            r.why = e.getClass().getSimpleName();
            return r;
        }
        if (root == null || root.kind != 'o') {
            r.why = "json";
            return r;
        }
        final Vrr.Node tagNode = root.obj.get("tag_name");
        // v0.4.8: the release tag must be the canonical lower-case v<version> ("v0.4.8") — the same rule
        // Vrr.releaseDownloadPath follows for the asset URL — so an uppercase V or a bare 0.4.8 cannot disagree
        // with the tag inside the download URL (PadCTS v1.3.8 cross-patch).
        final String tag = tagNode != null && tagNode.kind == 's' ? News.releaseTag(tagNode.str) : null;
        if (tag == null) {
            r.why = "tag";
            return r;
        }
        r.tag = tag;
        String apk = "", sha = "", digest = "";
        boolean shaListed = false;
        long apkSize = 0;
        final String want = "SmoothOS-" + tag + ".apk";
        final String wantSha = want + ".sha256", altSha = "SmoothOS-" + tag + ".sha256";
        final Vrr.Node assets = root.obj.get("assets");
        if (assets != null && assets.kind == 'a') for (Vrr.Node a : assets.arr) {
            if (a == null || a.kind != 'o') continue;
            final Vrr.Node nm = a.obj.get("name");
            if (nm == null || nm.kind != 's') continue;
            final String name = nm.str;
            final boolean isSha = name.equals(wantSha) || name.equals(altSha);
            final Vrr.Node urlNode = a.obj.get("browser_download_url");
            final String url = urlNode != null && urlNode.kind == 's' ? Vrr.downloadUrl(urlNode.str) : null;
            if (url == null) {
                if (isSha) shaListed = true;
                continue;
            }
            if (name.equals(want)) {
                apk = url;
                apkSize = sizeOf(a);
                // v0.4.8: only the chosen APK asset's own digest is taken (another asset's digest is never adopted);
                // a non-string digest node is ignored like a missing one.
                final Vrr.Node dg = a.obj.get("digest");
                digest = dg != null && dg.kind == 's' ? parseDigest(dg.str) : "";
            }
            if (isSha) {
                shaListed = true;
                sha = url;
            }
        }
        if (apk.isEmpty()) {
            r.why = "no-apk-asset";
            return r;
        }
        r.apkUrl = apk;
        r.shaUrl = sha;
        r.shaListed = shaListed;
        r.apkSize = apkSize;
        r.digestSha256 = digest;
        final Vrr.Node bodyNode = root.obj.get("body");
        final String notes = bodyNode != null && bodyNode.kind == 's' ? bodyNode.str : "";
        r.notes = Vrr.sanitizeReleaseNotes(notes, NOTES_FULL_MAX_CHARS);
        final Vrr.Node pageNode = root.obj.get("html_url");
        final String page = pageNode != null && pageNode.kind == 's' ? pageNode.str : "";
        r.page = Vrr.releasePageUrl(page, tag);
        return r;
    }

    /**
     * v0.4.8 (PadFont v1.3.6 · PadGuard v0.3.1 · PadCTS v1.3.8 cross-patch): the SHA-256 hex digest of GitHub API's
     * asset "digest" field. Only "sha256:<64 hex>" (the algorithm name in any case, optional surrounding blanks) or
     * a bare 64-hex string is accepted and returned lower-cased; any other algorithm ("sha512:", "md5:", …), a
     * wrong length (63/66 hex, a SHA-512 digest) or a non-string value is refused as "" — another algorithm's hex
     * must never be cut down to its first 64 characters and mistaken for a SHA-256.
     */
    static String parseDigest(Object raw) {
        if (!(raw instanceof String)) return "";
        String d = ((String) raw).trim();
        if (d.isEmpty() || d.length() > 128) return "";
        final int colon = d.indexOf(':');
        if (colon >= 0) {
            final String algo = d.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
            if (!algo.equals("sha256")) return "";
            d = d.substring(colon + 1).trim();
        }
        return Vrr.isSha256Hex(d) ? d.toLowerCase(java.util.Locale.ROOT) : "";
    }

    /**
     * The positive decimal `size` of one asset node, or 0 when missing, non-numeric or out of range.
     * v0.4.4 audit: a GitHub JSON size that is 0, negative, over Long.MAX_VALUE or larger than MAX_APK (200 MiB) is
     * refused (0) — a release asset is never bigger than that, and the dialog must not print an absurd size.
     */
    private static long sizeOf(Vrr.Node asset) {
        final Vrr.Node n = asset.obj.get("size");
        if (n == null || n.kind != 'n' || n.num == null || n.num.isEmpty()) return 0L;
        try {
            final long v = Long.parseLong(n.num);
            return v > 0L && v <= MAX_APK ? v : 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /**
     * v0.4.3: the release API request through the shared redirect loop (first URL and every hop validated by
     * `rule`). Mirrors Update.fetch's old Android code: non-200 replies become "HTTP &lt;code&gt;" (with
     * " (GitHub API)" for 403/404), the body is read up to 1 MiB and parsed by {@link #parse}; any exception becomes
     * its simple class name (plus message when there is one).
     */
    static Release fetchRelease(String apiUrl, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused) {
        return fetchRelease(apiUrl, wait, maxHops, open, rule, refused, Redirects.NO_DEADLINE, Redirects.SYSTEM_CLOCK);
    }

    /**
     * v0.4.8: the same release API request under one whole-chain deadline (monotonic nanoTime; NO_DEADLINE = none).
     * The redirect loop, the body read timeout and the body read itself all stop once the budget is spent, so
     * Update.check's 5 s first attempt + 1 s pause + 10 s retry really is bounded (before, each hop could take
     * connect + read on its own and a 5-hop check ran for minutes).
     */
    static Release fetchRelease(String apiUrl, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused,
            long deadlineNanos, Redirects.Clock clock) {
        final Release r = new Release();
        HttpURLConnection h = null;
        try {
            h = Redirects.follow(apiUrl, wait, maxHops, open, rule, refused, deadlineNanos, clock);
            final int code = h.getResponseCode();
            if (code != 200) {
                r.why = "HTTP " + code + (code == 403 || code == 404 ? " (GitHub API)" : "");
                return r;
            }
            final int readWait = Redirects.hopTimeout(wait, deadlineNanos, clock);
            if (readWait <= 0) {
                r.why = "IOException: timeout";  // the budget is spent before the body is read
                return r;
            }
            h.setReadTimeout(readWait);
            final String s;
            try (InputStream in = h.getInputStream()) {
                s = new String(read(in, MAX_JSON, deadlineNanos, clock), StandardCharsets.UTF_8);
            }
            return parse(s);
        } catch (Exception e) {
            final String m = e.getMessage();
            r.why = m == null || m.isEmpty() ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + m;
            return r;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * v0.4.3: the .sha256 asset text through the shared redirect loop. Returns the lower-case 64-hex digest of
     * {@link #parseSha256}, or "" when the URL is empty, the reply is not 200 or anything throws.
     */
    static String fetchSha(String url, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused) {
        return fetchShaResult(url, wait, maxHops, open, rule, refused).digest;
    }

    /**
     * v0.4.9: what one checksum asset request gave back. `digest` is the strict 64-hex digest from
     * {@link #parseSha256} ("" on failure); `why` is "" on success, else the short failure token / reason the
     * download classifier (UpdateHistory.reasonText) turns into a six-language sentence: "no-sha-url", "HTTP 403",
     * "HTTP 404", "checksum" (a 200 reply without a valid digest), "download-url", an exception name with message,
     * or "timeout". Before, fetchSha returned "" for every failure and the caller could not tell a rate limit from
     * a bad checksum file.
     */
    static final class Sha {
        String digest = "", why = "";

        boolean ok() {
            return why.isEmpty() && !digest.isEmpty();
        }
    }

    static Sha fetchShaResult(String url, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused) {
        final Sha r = new Sha();
        if (url == null || url.isEmpty()) {
            r.why = "no-sha-url";
            return r;
        }
        HttpURLConnection h = null;
        try {
            h = Redirects.follow(url, wait, maxHops, open, rule, refused);
            final int code = h.getResponseCode();
            if (code != 200) {
                r.why = "HTTP " + code;
                return r;
            }
            try (InputStream in = h.getInputStream()) {
                // v0.5.7: a 200 checksum reply whose content itself is damaged keeps its cause (65-hex run,
                // two different digests, a digest inside a file name, empty or another bad line) in the token
                // "sha-asset:<cause>" so the failure detail can show why the asset was refused.
                final ShaAsset a = parseSha256Asset(new String(read(in, MAX_SHA), StandardCharsets.UTF_8));
                if (!a.ok()) {
                    r.why = a.cause.isEmpty() ? "checksum" : SHA_ASSET + ":" + a.cause;
                    return r;
                }
                r.digest = a.digest;
                return r;
            }
        } catch (Exception e) {
            final String m = e.getMessage();
            r.why = m == null || m.isEmpty() ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + m;
            return r;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * v0.4.4: what an engine DLL download gives back. `size` and `sha256` describe the bytes that were really
     * received (when they arrived); `shaListed` is true when a published checksum was found and matched; `why` is ""
     * on success, else a short reason ("url", "HTTP 404", "too large: N", "too large", "checksum",
     * "sha256 mismatch", or an exception's class name with its message).
     */
    static final class Engine {
        byte[] dll;
        long size;
        String sha256 = "", why = "";
        boolean shaListed, shaMatched;

        boolean ok() {
            return why.isEmpty() && dll != null;
        }
    }

    /**
     * v0.4.4 (cross-patch with the engine-card size / signature summary): the engine DLL download through the same
     * shared redirect loop as the APK download (first URL and every hop validated by `rule` — so the 302 to
     * release-assets.githubusercontent.com is followed under Vrr.downloadUrl), read with a hard `maxBytes` cap
     * before anything is kept, hashed locally, and compared with the published checksum when `shaUrl` answers with
     * one (through {@link #fetchShaOrNull}: 404 means the release publishes none, any other failure or an unusable
     * digest is refused as "checksum", a different digest as "sha256 mismatch").
     */
    static Engine fetchEngine(String dllUrl, String shaUrl, int maxBytes, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused) {
        final Engine e = new Engine();
        if (dllUrl == null || dllUrl.isEmpty() || maxBytes <= 0) {
            e.why = "url";
            return e;
        }
        HttpURLConnection h = null;
        try {
            h = Redirects.follow(dllUrl, wait, maxHops, open, rule, refused);
            final int code = h.getResponseCode();
            if (code != 200) {
                e.why = "HTTP " + code;
                return e;
            }
            final long declared = h.getContentLengthLong();
            if (declared > maxBytes) {
                e.why = "too large: " + declared;
                return e;
            }
            final byte[] data;
            try (InputStream in = h.getInputStream()) {
                final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                final byte[] b = new byte[65536];
                int k;
                while ((k = in.read(b)) > 0) {
                    if (out.size() + (long) k > maxBytes) {
                        e.why = "too large";
                        return e;
                    }
                    out.write(b, 0, k);
                }
                data = out.toByteArray();
            }
            e.size = data.length;
            e.sha256 = sha256Hex(data);
            if (shaUrl != null && !shaUrl.isEmpty()) {
                final String listed = fetchShaOrNull(shaUrl, wait, maxHops, open, rule, refused);
                if (listed != null) {
                    if (listed.isEmpty()) {
                        e.why = "checksum";
                        return e;
                    }
                    e.shaListed = true;
                    if (!listed.equals(e.sha256)) {
                        e.why = "sha256 mismatch";
                        return e;
                    }
                    e.shaMatched = true;
                }
            }
            e.dll = data;
            return e;
        } catch (Exception ex) {
            final String m = ex.getMessage();
            e.why = m == null || m.isEmpty() ? ex.getClass().getSimpleName() : ex.getClass().getSimpleName() + ": " + m;
            return e;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * v0.4.4: like {@link #fetchSha} but tells "no checksum published" apart from "checksum failed": null when the
     * checksum URL answers HTTP 404 (nothing listed); "" when the reply is another error, unreadable or holds no
     * whole 64-hex token; otherwise the lower-case digest.
     */
    static String fetchShaOrNull(String url, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused) {
        if (url == null || url.isEmpty()) return "";
        HttpURLConnection h = null;
        try {
            h = Redirects.follow(url, wait, maxHops, open, rule, refused);
            final int code = h.getResponseCode();
            if (code == 404) return null;
            if (code != 200) return "";
            try (InputStream in = h.getInputStream()) {
                return parseSha256(new String(read(in, MAX_SHA), StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            return "";
        } finally {
            if (h != null) h.disconnect();
        }
    }

    // ------------------------------------------------------------------ v0.4.5: APK download, retries, .part cleanup

    /**
     * v0.5.2 (PadCTS v1.3.12 · PadRemote v0.1.29 · PadFont v1.3.9 cross-patch): the whole budget of one APK download —
     * up to 3 tries and the pauses between them — 3 minutes. Before, only each request had its own timeout, so a slow
     * drip or a chain of retries could keep a download alive for many minutes.
     */
    static final int DOWNLOAD_TOTAL_MS = 180_000;

    /** v0.5.2: the monotonic deadline of a download that started at `startNanos` (clamped so the addition never wraps). */
    static long downloadDeadline(long startNanos) {
        final long add = DOWNLOAD_TOTAL_MS * 1_000_000L;
        return startNanos > Long.MAX_VALUE - add ? Long.MAX_VALUE : startNanos + add;
    }

    /**
     * v0.5.4 (PadCTS v1.3.14 · PadFont v1.3.11 cross-patch): the wait for a slow server is sliced into 250 ms steps.
     *
     * <p>v0.5.3 could only notice [다운로드 취소] between body chunks: a `read()` (or `getResponseCode()`) blocked on a
     * slow server waited out the whole socket timeout (up to 16 s, or the rest of the 3-minute budget). Shrinking
     * SO_TIMEOUT itself to 250 ms does not work — a socket read timeout is terminal for that stream (the JDK throws
     * SocketTimeoutException again on the next read, and Android's OkHttp-backed HttpURLConnection closes the socket
     * on a read timeout), so a legitimately slow server would be broken. Instead each blocking socket call runs on a
     * short-lived daemon helper, and the download thread waits for its answer in CANCEL_POLL_MS steps: on every step
     * it re-reads Thread.isInterrupted() (set by [다운로드 취소]) and the remaining 3-minute budget
     * (UpdateCheck.expired) and returns "interrupted" or "timeout" at once — the helper's connection is disconnected
     * best-effort and the daemon ends by itself when its read times out. A slow server that is not cancelled is never
     * cut off.
     */
    static final int CANCEL_POLL_MS = 250;

    /**
     * v0.5.5 (PadCTS v1.3.15 parity): TalkBack announcement bucket of a download in flight. With a known total
     * (Content-Length) a new bucket starts every 10% (0..10, 100% = 10); without one the bucket advances once per
     * decimal megabyte (1 MB = 1,000,000 bytes, 0..209, the 200 MB APK cap). done is clamped below at 0; a negative or
     * zero total means unknown. The UI announces only when this number changes, so TalkBack reads at most ~11 times
     * per download with a known size instead of every percent step.
     */
    static final int ANNOUNCE_PERCENT_STEP = 10;
    static final long ANNOUNCE_BYTE_STEP = 1_000_000L;
    static final int ANNOUNCE_MAX_MB = (int) (MAX_APK / ANNOUNCE_BYTE_STEP);  // 209 for the 200 MiB APK bound

    static int announceBucket(long done, long total) {
        final long d = Math.max(0L, done);
        if (total > 0L) {
            // v0.5.6 audit: done * 100 can overflow a long for a huge `done` (Long.MAX_VALUE gave a negative bucket);
            // the ratio falls back to floating point when the multiplication would wrap, and the result stays 0..10.
            final long p = d >= total ? 100L
                    : (d <= Long.MAX_VALUE / 100L ? d * 100L / total : (long) ((double) d * 100.0 / (double) total));
            return (int) Math.max(0L, Math.min(10L, Math.max(0L, p) / ANNOUNCE_PERCENT_STEP));
        }
        final long mb = d / ANNOUNCE_BYTE_STEP;
        return (int) Math.max(0L, Math.min((long) ANNOUNCE_MAX_MB, mb));
    }

    /**
     * v0.5.6: compact decimal download size for the chunked progress line (KB/MB/GB/TB, never binary units):
     * "0 B", "999 B", "621 KB", "1.2 MB", "209.7 MB". Below 1 MB KB is a whole number (rounded; 999,500 B and up
     * promote to "1.0 MB" instead of printing "1000 KB"), MB and above keep one decimal. A negative count (unknown)
     * reads as 0 B so the card never shows a negative size.
     */
    static String progressSize(long bytes) {
        final long b = Math.max(0L, bytes);
        if (b < 1_000L) return b + " B";
        if (b < 1_000_000L) {
            final long kb = Math.round(b / 1000.0);
            if (kb < 1000L) return kb + " KB";
        }
        double v = b / 1_000_000.0;
        final String[] units = {"MB", "GB", "TB"};
        int u = 0;
        while (u < units.length - 1 && Math.round(v * 10.0) >= 10_000L) {
            v /= 1000.0;
            ++u;
        }
        return String.format(java.util.Locale.ROOT, "%.1f %s", v, units[u]);
    }

    /**
     * v0.5.8 (PadCTS v1.3.18 · PayCal v0.6.2 parity): the average-speed remaining time is computed only after
     * at least this long into the current try (a first-second estimate from a tiny sample is noise).
     */
    static final long ETA_MIN_ELAPSED_MS = 1_000L;
    /** v0.5.8: an estimate above one hour is omitted instead of shown as a huge number. */
    static final long ETA_MAX_SECONDS = 3_600L;

    /**
     * v0.5.8: seconds left at the average speed of the current try so far, rounded up; -1 (omit) when the total
     * is unknown (chunked), nothing has been received yet, the download is finished (done >= total), the elapsed
     * time is under {@link #ETA_MIN_ELAPSED_MS} (1 s), or the estimate exceeds {@link #ETA_MAX_SECONDS} (1 hour). A
     * double ratio never overflows on huge byte counts and rejects NaN / infinite results.
     */
    static long etaSeconds(long done, long total, long elapsedMs) {
        if (total <= 0L || done <= 0L || done >= total) return -1L;
        if (elapsedMs < ETA_MIN_ELAPSED_MS) return -1L;
        final double remain = (double) (total - done);
        final double bytesPerMs = (double) done / (double) elapsedMs;
        if (!(bytesPerMs > 0.0) || Double.isNaN(bytesPerMs) || Double.isInfinite(bytesPerMs)) return -1L;
        final double remainMs = remain / bytesPerMs;
        if (Double.isNaN(remainMs) || Double.isInfinite(remainMs) || remainMs <= 0.0) return -1L;
        final double secs = Math.ceil(remainMs / 1000.0);
        if (secs > (double) ETA_MAX_SECONDS) return -1L;
        final long out = (long) secs;
        return out <= 0L ? 1L : out;
    }

    /** v0.5.8: localized remaining-time sentence ("남은 시간 약 3초"), or "" when the estimate is omitted. */
    static String etaText(long done, long total, long elapsedMs) {
        final long secs = etaSeconds(done, total, elapsedMs);
        return secs <= 0L ? "" : Lang.f("s_update_download_eta", String.valueOf(secs));
    }

    // ------------------------------------------------------------------ v0.6.1: recent-window (4 s) remaining time

    /**
     * v0.6.1 (PayCal v0.6.6 · PadFont v1.3.18 · PadCTS v1.3.21 parity): the recent-window length (ms) — 4 s. The
     * v0.5.8 average speed measured the whole try from its start, so one early stall or burst skewed every later
     * estimate; the change of received bytes over the last 4 s removes that skew.
     */
    static final long ETA_WINDOW_MS = 4_000L;
    /** v0.6.1: the most samples the window keeps (progress callbacks arrive at least 150 ms apart). */
    static final int ETA_WINDOW_MAX_SAMPLES = 32;

    /**
     * v0.6.1 (PayCal v0.6.6 · PadFont v1.3.18 parity): remaining time from the samples (elapsed ms, received bytes)
     * of the recent {@link #ETA_WINDOW_MS} (4 s) window. rate = (doneNow - doneOld) / (elapsedNow - elapsedOld) and
     * the span is always at least {@link #ETA_MIN_ELAPSED_MS} (1 s) — when the samples inside the window are closer
     * than 1 s an older sample is pulled in. Over {@link #ETA_MAX_SECONDS} (1 h), a stall (0 bytes over the span),
     * an unknown total or a finished download give -1 (omit). The download worker adds samples and the main thread
     * reads the estimate, so the samples are synchronized. Negative or non-monotonic samples are ignored and at most
     * {@link #ETA_WINDOW_MAX_SAMPLES} are kept.
     */
    static final class EtaWindow {
        private final long[] elapsed = new long[ETA_WINDOW_MAX_SAMPLES];
        private final long[] done = new long[ETA_WINDOW_MAX_SAMPLES];
        private int count;

        /** Drops every sample (a new download, a retry, a restart). */
        synchronized void reset() {
            count = 0;
        }

        /** Adds one progress sample; ignored unless elapsed ms and received bytes never go backwards. */
        synchronized void add(long doneBytes, long elapsedMs) {
            if (doneBytes < 0L || elapsedMs < 0L) return;
            if (count > 0) {
                final int last = count - 1;
                if (elapsedMs < elapsed[last] || doneBytes < done[last]) return;
                if (elapsedMs == elapsed[last] && doneBytes == done[last]) return;
            }
            if (count == ETA_WINDOW_MAX_SAMPLES) {
                System.arraycopy(elapsed, 1, elapsed, 0, count - 1);
                System.arraycopy(done, 1, done, 0, count - 1);
                --count;
            }
            elapsed[count] = elapsedMs;
            done[count] = doneBytes;
            ++count;
        }

        /** How many samples the window holds right now (0..{@link #ETA_WINDOW_MAX_SAMPLES}). */
        synchronized int size() {
            return count;
        }

        /** The recent-window estimate (seconds, rounded up) at the last sample, or -1 when omitted. */
        synchronized long etaSeconds(long total) {
            return etaSeconds(total, count < 1 ? 0L : elapsed[count - 1]);
        }

        /**
         * v0.6.1: the same estimate with the try's current elapsed time ({@code nowElapsedMs}) — time passing while
         * stalled slows the rate and raises the estimate instead of freezing it at the last sample. A time earlier
         * than the last sample is ignored (the last sample's time stands in).
         */
        synchronized long etaSeconds(long total, long nowElapsedMs) {
            if (count < 1 || total <= 0L) return -1L;
            final int last = count - 1;
            final long dNow = done[last];
            final long eNow = Math.max(elapsed[last], nowElapsedMs);
            if (dNow <= 0L || dNow >= total) return -1L;
            int first = last;
            while (first > 0 && eNow - elapsed[first - 1] <= ETA_WINDOW_MS) --first;
            while (first > 0 && eNow - elapsed[first] < ETA_MIN_ELAPSED_MS) --first;
            final long span = eNow - elapsed[first];
            final long bytes = dNow - done[first];
            if (span < ETA_MIN_ELAPSED_MS || bytes <= 0L) return -1L;
            final double rate = (double) bytes / (double) span;
            if (!(rate > 0.0) || Double.isNaN(rate) || Double.isInfinite(rate)) return -1L;
            final double remainMs = (double) (total - dNow) / rate;
            if (Double.isNaN(remainMs) || Double.isInfinite(remainMs) || remainMs <= 0.0) return -1L;
            final double secs = Math.ceil(remainMs / 1000.0);
            if (secs > (double) ETA_MAX_SECONDS) return -1L;
            final long out = (long) secs;
            return out <= 0L ? 1L : out;
        }

        /** The window's remaining-time sentence at the last sample, or "". */
        synchronized String etaText(long total) {
            return etaText(total, count < 1 ? 0L : elapsed[count - 1]);
        }

        /** v0.6.1: the window's sentence with the try's current elapsed time (stall reflected), or "". */
        synchronized String etaText(long total, long nowElapsedMs) {
            final long secs = etaSeconds(total, nowElapsedMs);
            return secs <= 0L ? "" : Lang.f("s_update_download_eta", String.valueOf(secs));
        }
    }

    /** v0.5.4: end-of-body marker handed from the body reader helper to the download thread. */
    private static final Object BODY_END = new Object();

    /** v0.5.4: a failure of the body reader helper, re-thrown on the download thread. */
    private static final class ReadFail {
        final Exception error;

        ReadFail(Exception error) {
            this.error = error;
        }
    }

    /** v0.5.4: best-effort disconnect of a connection a helper thread is still using (never throws). */
    private static void disconnectQuiet(HttpURLConnection h) {
        if (h == null) return;
        try {
            h.disconnect();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * v0.5.4: disconnects a connection a daemon helper is still blocked on, off the download thread — on the JDK a
     * disconnect() while another thread is in read() waits for that read to end, which would defeat the 250 ms cancel.
     */
    private static void closeLater(final HttpURLConnection h) {
        if (h == null) return;
        final Thread t = new Thread(() -> disconnectQuiet(h), "smoothos-dl-close");
        t.setDaemon(true);
        t.start();
    }

    /**
     * v0.5.4: waits for the redirect/header helper in 250 ms steps (see {@link #CANCEL_POLL_MS}). Returns the final
     * connection, or null when the wait ended early because of a cancel or a spent budget (d.why says which).
     */
    private static HttpURLConnection awaitOpen(java.util.concurrent.FutureTask<HttpURLConnection> opening,
            long deadlineNanos, Redirects.Clock c, Download d) throws Exception {
        for (;;) {
            try {
                return opening.get(CANCEL_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException te) {
                if (Thread.currentThread().isInterrupted()) {  // v0.5.4: [다운로드 취소] while the server stays silent
                    d.why = "interrupted";
                    return null;
                }
                if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {  // v0.5.4: the 3-minute budget ran out in the wait
                    d.why = "timeout";
                    return null;
                }
            } catch (InterruptedException ie) {  // v0.5.4: [다운로드 취소] interrupts the step at once
                Thread.currentThread().interrupt();
                d.why = "interrupted";
                return null;
            } catch (java.util.concurrent.ExecutionException ee) {
                final Throwable cause = ee.getCause();
                if (cause instanceof Exception) throw (Exception) cause;
                if (cause instanceof Error) throw (Error) cause;
                throw new IOException(String.valueOf(cause));
            }
        }
    }

    /** v0.5.2: true when `f` itself is a symbolic link (the link is never followed). */
    static boolean isSymlinkNoFollow(File f) {
        try {
            return f != null && java.nio.file.Files.isSymbolicLink(f.toPath());
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** v0.5.2: true when `f` is a regular file without following links. */
    static boolean isRegularNoFollow(File f) {
        try {
            return f != null && java.nio.file.Files.isRegularFile(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** v0.5.3 (PadCTS v1.3.12 · PadGuard v0.3.5 parity): failure token of a downloaded file whose APK structure is wrong. */
    static final String INTEGRITY = "integrity";

    /**
     * v0.5.3: lightweight APK structure check on the finished .part — a regular file opened without following links, at
     * least an end-of-central-directory record (22 bytes), the PK\u0003\u0004 local-file magic and non-empty
     * AndroidManifest.xml and classes.dex entries. The whole check reads one NOFOLLOW stream, so a file swapped for a
     * link between the check and the open cannot pass.
     */
    static boolean isIntactApk(File file) {
        if (file == null || isSymlinkNoFollow(file) || !isRegularNoFollow(file)) return false;
        try {
            final java.nio.file.Path path = file.toPath();
            if (java.nio.file.Files.size(path) < 22L) return false;
            try (InputStream raw = java.nio.file.Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS);
                 java.io.BufferedInputStream in = new java.io.BufferedInputStream(raw)) {
                in.mark(4);
                final byte[] magic = new byte[4];
                int read = 0;
                while (read < 4) {
                    final int k = in.read(magic, read, 4 - read);
                    if (k < 0) return false;
                    read += k;
                }
                in.reset();
                if (magic[0] != 'P' || magic[1] != 'K' || magic[2] != 3 || magic[3] != 4) return false;
                boolean manifest = false, dex = false;
                try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(in)) {
                    java.util.zip.ZipEntry e;
                    while ((!manifest || !dex) && (e = zip.getNextEntry()) != null) {
                        final String name = e.getName();
                        final boolean isManifest = "AndroidManifest.xml".equals(name);
                        final boolean isDex = "classes.dex".equals(name);
                        if (!isManifest && !isDex) continue;
                        if (isManifest) {
                            if (manifest) continue;
                        } else if (dex) {
                            continue;
                        }
                        if (zip.read() < 0) continue;  // an empty entry does not count
                        if (isManifest) manifest = true;
                        else dex = true;
                    }
                }
                return manifest && dex;
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** v0.5.2: true when an entry exists at `f` (the link itself counts, its target is never followed). */
    static boolean entryExists(File f) {
        try {
            return f != null && java.nio.file.Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * v0.5.2 audit (PadCTS v1.3.12 parity): deletes only a regular, non-symlink file or the symbolic link itself —
     * never follows a planted link and never touches a directory or special file.
     */
    static void deleteQuiet(File f) {
        if (f == null) return;
        try {
            final java.nio.file.Path p = f.toPath();
            if (java.nio.file.Files.isSymbolicLink(p)
                    || java.nio.file.Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                java.nio.file.Files.deleteIfExists(p);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /** v0.5.2: the same rule over the Fs seam (deletes a link itself or a regular file, skips directories/specials). */
    static void deleteEntry(Fs fs, File f) {
        if (fs == null || f == null) return;
        try {
            if (fs.isSymlink(f) || fs.isRegularNoFollow(f)) fs.delete(f);
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): byte size of a waiting update APK read without following
     * links — 0 for a missing entry, a symbolic link, a directory or a special file. Used by the pending-file
     * summary and the SHA cache key so a planted link is never hashed or reported.
     */
    static long regularFileSizeNoFollow(File f) {
        try {
            if (f == null) return 0L;
            final java.nio.file.attribute.BasicFileAttributes a = java.nio.file.Files.readAttributes(f.toPath(),
                    java.nio.file.attribute.BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            return a.isRegularFile() ? Math.max(0L, a.size()) : 0L;
        } catch (IOException | RuntimeException e) {
            return 0L;
        }
    }

    /** v0.5.7: last-modified time (ms) of a regular file without following links, 0 otherwise. Cache key part. */
    static long regularFileMtimeNoFollow(File f) {
        try {
            if (f == null) return 0L;
            final java.nio.file.attribute.BasicFileAttributes a = java.nio.file.Files.readAttributes(f.toPath(),
                    java.nio.file.attribute.BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            return a.isRegularFile() ? Math.max(0L, a.lastModifiedTime().toMillis()) : 0L;
        } catch (IOException | RuntimeException e) {
            return 0L;
        }
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): [파일 지우기] — deletes a regular file or the symbolic link
     * itself and returns true when nothing remains at the path. A symbolic link is removed as the link only (its
     * target is never followed), a real directory or special file is left untouched (false), and a missing entry
     * counts as gone (true).
     */
    static boolean deletePendingFile(File f) {
        if (f == null) return false;
        try {
            final java.nio.file.Path p = f.toPath();
            if (java.nio.file.Files.isSymbolicLink(p)
                    || java.nio.file.Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                java.nio.file.Files.deleteIfExists(p);
            }
            return !java.nio.file.Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** v0.4.5: what one APK download (one or several tries) produced for Update.install. */
    static final class Download {
        boolean ok;
        String why = "";
        long bytes;
        int attempts;
        /** v0.5.5: the expected and the received SHA-256 (lower-case 64 hex) of a "sha256 mismatch" try, else "". */
        String wantSha = "", gotSha = "";
    }

    /** v0.4.5: progress of one APK download try: 0..99 percent and the 1-based try number. */
    interface Progress {
        void at(int percent, int attempt);

        /**
         * v0.5.5: the same progress with its TalkBack announcement bucket ({@link #announceBucket(long, long)}).
         * Called only when the bucket changes; the default keeps every older two-argument callback working unchanged.
         */
        default void atBucket(int percent, int attempt, int bucket) {
            at(percent, attempt);
        }

        /**
         * v0.5.6: every 64 KB chunk written, with the bytes written so far and the declared Content-Length
         * (0 or negative when the server sent none — a chunked response), plus the current announcement bucket.
         * Lets the card show the real received size instead of a fake 0% when the total is unknown. The default is
         * a no-op so listeners written before v0.5.6 are unaffected.
         */
        default void atBytes(long done, long total, int attempt, int bucket) {
        }
    }

    /** v0.4.5: called after a failed try right before the pause (try number, reason, pause in ms). */
    interface Retry {
        void waiting(int attempt, String why, long pauseMs);

        /**
         * v0.5.3 (PadCTS v1.3.12 · PadGuard v0.3.5 cross-patch): the same moment with the retry number (1..total) and
         * the total retries (tries - 1), so the card can say "다시 시도 1/2 — 다시 내려받는 중…". The default keeps
         * every older 3-argument callback working unchanged.
         */
        default void retrying(int retry, int total, String why, long pauseMs) {
            waiting(retry, why, pauseMs);
        }
    }

    /** v0.4.5: the pause between download tries (Update passes SystemClock::sleep; tests record the pauses). */
    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    /**
     * v0.4.7: free space on the cache volume (Update passes the device check; the JVM test passes a fake number).
     * A negative answer means "unknown" and never refuses a download.
     */
    interface Space {
        long usable(File dir);
    }

    /** v0.4.7: the real device check: File.getUsableSpace() of the cache directory. */
    static final Space DISK_SPACE = dir -> dir == null ? -1L : dir.getUsableSpace();

    /** v0.4.7: true for a failure reason that means the cache volume is too full ("space" or "space: need/free"). */
    static boolean isSpace(String why) {
        return why != null && (why.equals("space") || why.startsWith("space:"));
    }

    /** v0.4.7: true when an exception (or one of its causes) is the disk reporting a full volume. */
    static boolean noSpace(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            final String m = t.getMessage();
            if (m == null) continue;
            final String lower = m.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("enospc") || lower.contains("no space left")) return true;
        }
        return false;
    }

    /**
     * v0.4.5 (moved out of Update.download so the real code runs against a local fake server): one APK download try
     * through the shared redirect loop. The body is written to `part + ".dl"` and moved over `part` only after it is
     * complete — HTTP 200, not over maxBytes whether declared by Content-Length or streamed chunked without one,
     * the declared length matched when present, and the published SHA-256 matched when wantSha is a digest. The
     * ".dl" temp file is always removed on failure, so no partial file stays behind and `part` keeps its old bytes.
     * v0.4.7: an empty body (0 bytes) is refused as "empty" (a 200 with no content used to be accepted as a valid
     * APK), a declared size larger than the free space of the cache volume is refused before reading as "space:",
     * and a write that fails with ENOSPC (no declared size, or the disk filled up mid-stream) is reported as
     * "space" instead of a raw IOException so the retry loop stops at once and the card can say so.
     */
    static Download downloadApk(String url, File part, long maxBytes, String wantSha, int wait, int maxHops,
            Redirects.Open open, Redirects.Rule rule, String refused, Progress progress) {
        return downloadApk(url, part, maxBytes, wantSha, wait, maxHops, open, rule, refused, progress, DISK_SPACE,
                Redirects.NO_DEADLINE, Redirects.SYSTEM_CLOCK);
    }

    static Download downloadApk(String url, File part, long maxBytes, String wantSha, int wait, int maxHops,
            Redirects.Open open, Redirects.Rule rule, String refused, Progress progress, Space space) {
        return downloadApk(url, part, maxBytes, wantSha, wait, maxHops, open, rule, refused, progress, space,
                Redirects.NO_DEADLINE, Redirects.SYSTEM_CLOCK);
    }

    /**
     * v0.5.2 (PadCTS v1.3.12 · PadRemote v0.1.29 cross-patch): the same try inside one download deadline (monotonic
     * nanoTime; {@link Redirects#NO_DEADLINE} = none). Every hop/read timeout is capped by the time left and a spent
     * budget stops before another connection with "timeout" instead of waiting out another full socket timeout. The
     * `.dl` temp file is opened exclusively (CREATE_NEW) after removing any planted link or stale regular file
     * without following it, so a symlink at that path can never redirect the write; failure cleanup follows the same
     * regular-file/link-only rule (a directory or special file is never touched).
     */
    static Download downloadApk(String url, File part, long maxBytes, String wantSha, int wait, int maxHops,
            Redirects.Open open, Redirects.Rule rule, String refused, Progress progress, Space space,
            long deadlineNanos, Redirects.Clock clock) {
        final Download d = new Download();
        d.attempts = 1;
        if (part == null || maxBytes <= 0L) {
            d.why = "url";
            return d;
        }
        final Redirects.Clock c = clock == null ? Redirects.SYSTEM_CLOCK : clock;
        if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {
            d.why = "timeout";
            return d;
        }
        if (Thread.currentThread().isInterrupted()) {  // v0.5.3: a cancel before the try never opens a connection
            d.why = "interrupted";
            return d;
        }
        final File tmp = new File(part.getPath() + ".dl");
        final java.util.concurrent.atomic.AtomicReference<HttpURLConnection> active =
                new java.util.concurrent.atomic.AtomicReference<>();
        final boolean[] readerStartedRef = {false};
        HttpURLConnection h = null;
        boolean moved = false;
        try {
            // v0.5.2 audit: a planted .dl link must not be followed — remove whatever sits there (the link itself or
            // a stale regular file) without following it; refuse an undeletable entry (directory/special).
            if (entryExists(tmp)) {
                deleteQuiet(tmp);
                if (entryExists(tmp)) throw new IOException("files");
            }
            // v0.5.4: the redirect hops and the status line run on a daemon helper; the download thread waits for
            // them in CANCEL_POLL_MS steps, so a cancel or a spent budget ends the try within 250 ms even when the
            // server never sends its response headers. Every opened connection is remembered so it can be closed.
            final java.util.concurrent.FutureTask<HttpURLConnection> opening = new java.util.concurrent.FutureTask<>(() ->
                    Redirects.follow(url, wait, maxHops, at -> {
                        final HttpURLConnection opened = open.open(at);
                        active.set(opened);
                        return opened;
                    }, rule, refused, deadlineNanos, c));
            final Thread opener = new Thread(opening, "smoothos-dl-open");
            opener.setDaemon(true);
            opener.start();
            h = awaitOpen(opening, deadlineNanos, c, d);
            if (h == null) return d;
            final int code = h.getResponseCode();
            if (code != 200) {
                d.why = "HTTP " + code;
                return d;
            }
            if (Thread.currentThread().isInterrupted()) {  // v0.5.3: cancel pressed while waiting for the response
                d.why = "interrupted";
                return d;
            }
            final long declared = h.getContentLengthLong();
            if (declared > maxBytes) {
                d.why = "too large: " + declared;
                return d;
            }
            if (declared > 0L && space != null) {
                final long usable = space.usable(part.getParentFile());
                if (usable >= 0L && declared > usable) {
                    d.why = "space: " + declared + " > " + usable;
                    return d;
                }
            }
            final int readWait = Redirects.hopTimeout(wait, deadlineNanos, c);
            if (readWait <= 0) {
                d.why = "timeout";  // v0.5.2: the budget is spent before the body is read
                return d;
            }
            h.setReadTimeout(readWait);
            final java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            long n = 0;
            int last = -1;
            int lastBucket = -1;  // v0.5.5: last TalkBack announcement bucket handed to progress.atBucket
            final InputStream in = h.getInputStream();
            final HttpURLConnection conn = h;
            // v0.5.4: the blocking body read runs on a daemon helper that hands 64 KB chunks over a small queue; the
            // download thread polls that queue in CANCEL_POLL_MS steps and is the only one that writes and hashes.
            final java.util.concurrent.ArrayBlockingQueue<Object> chunks = new java.util.concurrent.ArrayBlockingQueue<>(8);
            final java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
            final Thread reader = new Thread(() -> {
                try (InputStream r = in) {
                    final byte[] rb = new byte[65536];
                    int k;
                    while (!done.get() && (k = r.read(rb)) >= 0) {
                        if (k == 0) continue;
                        final byte[] chunk = java.util.Arrays.copyOf(rb, k);
                        while (!done.get()) {
                            try {
                                if (chunks.offer(chunk, CANCEL_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) break;
                            } catch (InterruptedException e) {
                                return;
                            }
                        }
                        if (done.get()) return;
                    }
                    while (!done.get()) {
                        try {
                            if (chunks.offer(BODY_END, CANCEL_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) break;
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                } catch (Exception e) {
                    if (!done.get()) chunks.offer(new ReadFail(e));
                } finally {
                    disconnectQuiet(conn);  // the reader owns this connection's close: it is the thread that used it
                }
            }, "smoothos-dl-read");
            reader.setDaemon(true);
            try (OutputStream out = java.nio.file.Files.newOutputStream(tmp.toPath(),
                    java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE)) {
                if (isSymlinkNoFollow(tmp) || !isRegularNoFollow(tmp)) throw new IOException("files");
                reader.start();
                readerStartedRef[0] = true;
                boolean complete = false;
                try {
                    for (;;) {
                        final Object ev;
                        try {
                            ev = chunks.poll(CANCEL_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
                        } catch (InterruptedException ie) {  // v0.5.4: [다운로드 취소] interrupts the poll at once
                            Thread.currentThread().interrupt();
                            d.why = "interrupted";
                            return d;
                        }
                        if (ev == null) {  // one 250 ms step: re-read the cancel flag and the remaining 3-minute budget
                            if (Thread.currentThread().isInterrupted()) {
                                d.why = "interrupted";
                                return d;
                            }
                            if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {
                                d.why = "timeout";
                                return d;
                            }
                            continue;
                        }
                        if (ev == BODY_END) {
                            complete = true;
                            break;
                        }
                        if (ev instanceof ReadFail) throw ((ReadFail) ev).error;
                        final byte[] chunk = (byte[]) ev;
                        if (Thread.currentThread().isInterrupted()) {  // v0.5.3: [다운로드 취소] stops the body read
                            d.why = "interrupted";
                            return d;
                        }
                        if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {
                            d.why = "timeout";
                            return d;
                        }
                        if (n + (long) chunk.length > maxBytes) {
                            d.why = "too large";
                            return d;
                        }
                        out.write(chunk);
                        md.update(chunk);
                        n += chunk.length;
                        // v0.5.5 (PadCTS v1.3.15 parity): the visible percent still updates every step, and the
                        // TalkBack announcement bucket (10% with a known total, 1 MB without one) is handed over when
                        // it changes, so a screen reader does not read out every percent step.
                        final int p = declared > 0L ? (int) Math.min(100L, n * 100L / declared) : 0;
                        final int bucket = announceBucket(n, declared);
                        final boolean pChanged = declared > 0L && p != last;
                        final boolean bucketChanged = bucket != lastBucket;
                        // v0.5.6: every 64 KB chunk hands over the bytes received and the declared total, so a
                        // chunked (no Content-Length) download can show its real decimal size instead of 0%.
                        if (progress != null) progress.atBytes(n, declared, d.attempts, bucket);
                        if (pChanged || bucketChanged) {
                            if (pChanged) last = p;
                            if (bucketChanged) lastBucket = bucket;
                            if (progress != null) {
                                final int shown = Math.max(0, Math.min(99, p));
                                if (bucketChanged) progress.atBucket(shown, d.attempts, bucket);
                                else progress.at(shown, d.attempts);
                            }
                        }
                    }
                } finally {
                    done.set(true);
                    reader.interrupt();
                    if (!complete) closeLater(conn);  // v0.5.4: let a still-blocked reader go (Android closes at once)
                }
            }
            // v0.5.4: a cancel or a spent budget that ended the wait is reported as such, never as a truncated body
            // or a checksum mismatch.
            if (Thread.currentThread().isInterrupted()) {
                d.why = "interrupted";
                return d;
            }
            if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {
                d.why = "timeout";
                return d;
            }
            if (declared >= 0L && n != declared) {
                d.why = "short " + n + "/" + declared;
                return d;
            }
            if (n <= 0L) {  // v0.4.7: a 200 with an empty body is never a valid APK
                d.why = "empty";
                return d;
            }
            d.bytes = n;
            if (wantSha != null && !wantSha.isEmpty()) {
                final StringBuilder hex = new StringBuilder(64);
                for (byte x : md.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", x));
                if (!wantSha.equals(hex.toString())) {
                    // v0.5.5: carry both digests separately so the failure detail can show a short expected/actual
                    // prefix line while the short reason token stays exactly "sha256 mismatch".
                    d.wantSha = wantSha;
                    d.gotSha = hex.toString();
                    d.why = "sha256 mismatch";
                    return d;
                }
            }
            // v0.5.3 (PadCTS v1.3.12 · PadGuard v0.3.5 parity): only a file with the ZIP magic and non-empty
            // AndroidManifest.xml + classes.dex is committed; a truncated or non-APK body never replaces the APK slot.
            if (!isIntactApk(tmp)) {
                d.why = INTEGRITY;
                return d;
            }
            // v0.5.2: a symlink at `part` is replaced as the link itself by rename(2) — its target is never written.
            java.nio.file.Files.move(tmp.toPath(), part.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            moved = true;
            d.ok = true;
            return d;
        } catch (Exception e) {
            if (noSpace(e)) {  // v0.4.7: a full volume is reported honestly and is not retried
                d.why = "space";
                return d;
            }
            final String m = e.getMessage();
            if ("files".equals(m)) {  // v0.5.2: a planted directory/special at the temp path keeps the short token
                d.why = "files";
                return d;
            }
            // v0.5.4: an interrupt (or the redirect loop's own interrupt) is reported as "interrupted", and an error
            // after the 3-minute budget ran out as "timeout".
            if (Thread.currentThread().isInterrupted() || "interrupted".equals(m)) {
                d.why = "interrupted";
                return d;
            }
            if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {
                d.why = "timeout";
                return d;
            }
            d.why = m == null || m.isEmpty() ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + m;
            return d;
        } finally {
            // v0.5.4: a helper still blocked on this connection is disconnected off this thread (see closeLater).
            if (h != null && !readerStartedRef[0]) disconnectQuiet(h);
            if (h == null) closeLater(active.get());
            if (!moved) deleteQuiet(tmp);
        }
    }

    /**
     * v0.4.5: up to `tries` download tries with the old growing pause (800 ms × try). A successful try clears the
     * failure reason; the callback reports each failed try just before its pause. When every try fails the last
     * reason is kept and `part` plus its `.dl` temp are deleted so no partial file survives.
     * v0.4.7: a full volume ("space") is not retried — the loop stops after the first try and deletes the temp files.
     */
    static Download downloadWithRetries(String url, File part, long maxBytes, String wantSha, int tries, int wait,
            int maxHops, Redirects.Open open, Redirects.Rule rule, String refused, Progress progress, Retry retry,
            Sleeper sleeper) {
        return downloadWithRetries(url, part, maxBytes, wantSha, tries, wait, maxHops, open, rule, refused, progress,
                retry, sleeper, DISK_SPACE);
    }

    static Download downloadWithRetries(String url, File part, long maxBytes, String wantSha, int tries, int wait,
            int maxHops, Redirects.Open open, Redirects.Rule rule, String refused, Progress progress, Retry retry,
            Sleeper sleeper, Space space) {
        // v0.5.2: one 3-minute budget for the whole retry loop (every production path gets it through prepareApk too)
        return downloadWithRetries(url, part, maxBytes, wantSha, tries, wait, maxHops, open, rule, refused, progress,
                retry, sleeper, space, downloadDeadline(System.nanoTime()), Redirects.SYSTEM_CLOCK);
    }

    /**
     * v0.5.2 (PadCTS v1.3.12 · PadRemote v0.1.29 cross-patch): the same retries inside one deadline. Before, each try
     * had its own socket timeouts only, so three tries plus a slow drip could run for minutes. Now a spent budget
     * opens no further connection, a pause that would run past the deadline is not taken (the result becomes
     * "timeout"), and cleanup of a failed download deletes only a regular file or the link itself.
     */
    static Download downloadWithRetries(String url, File part, long maxBytes, String wantSha, int tries, int wait,
            int maxHops, Redirects.Open open, Redirects.Rule rule, String refused, Progress progress, Retry retry,
            Sleeper sleeper, Space space, long deadlineNanos, Redirects.Clock clock) {
        final Download out = new Download();
        final int n = Math.max(1, tries);
        final Redirects.Clock c = clock == null ? Redirects.SYSTEM_CLOCK : clock;
        try {
            for (int t = 1; t <= n; ++t) {
                if (Thread.currentThread().isInterrupted()) {  // v0.5.3: a cancel stops before any further try
                    out.why = "interrupted";
                    out.attempts = t - 1;
                    break;
                }
                if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {
                    out.why = "timeout";  // v0.5.2: no new connection once the download budget is spent
                    break;
                }
                final int attempt = t;
                // v0.5.6 audit: the v0.5.5 wrapper only implemented at(), so atBucket / atBytes fell to the default
                // methods and the TalkBack bucket and byte count were dropped on the real retry path. Forward all
                // three callbacks with this try's attempt number.
                final Progress attemptProgress = progress == null ? null : new Progress() {
                    @Override public void at(int percent, int ignored) {
                        progress.at(percent, attempt);
                    }

                    @Override public void atBucket(int percent, int ignored, int bucket) {
                        progress.atBucket(percent, attempt, bucket);
                    }

                    @Override public void atBytes(long done, long total, int ignored, int bucket) {
                        progress.atBytes(done, total, attempt, bucket);
                    }
                };
                final Download one = downloadApk(url, part, maxBytes, wantSha, wait, maxHops, open, rule, refused,
                        attemptProgress, space, deadlineNanos, c);
                out.attempts = t;
                if (one.ok) {
                    out.ok = true;
                    out.bytes = one.bytes;
                    out.why = "";
                    return out;
                }
                out.why = one.why;
                out.bytes = 0;
                // v0.5.5: keep the mismatch digests of the try that actually ended last (empty for any other reason).
                out.wantSha = one.wantSha;
                out.gotSha = one.gotSha;
                if (isSpace(one.why)) break;  // v0.4.7: free space does not grow by waiting
                if ("interrupted".equals(one.why)) break;  // v0.5.3: a user cancel is never retried
                if (t < n) {
                    final long pause = 800L * t;
                    if (deadlineNanos != Redirects.NO_DEADLINE
                            && UpdateCheck.remainingMs(deadlineNanos, c.nanoTime()) <= pause) {
                        out.why = "timeout";  // v0.5.2: the pause alone would spend the rest of the budget
                        break;
                    }
                    if (retry != null) retry.retrying(t, n - 1, one.why, pause);  // v0.5.3: the retry number and total for the retry notice
                    try {
                        if (sleeper != null) sleeper.sleep(pause);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        out.why = "interrupted";
                        break;
                    }
                    if (Thread.currentThread().isInterrupted()) {  // v0.5.3: interrupted during the pause
                        out.why = "interrupted";
                        break;
                    }
                }
            }
        } catch (Error e) {
            // v0.5.2 audit: an unchecked Error (OOM …) must not leave the temp files behind either.
            if (part != null) {
                deleteQuiet(part);
                deleteQuiet(new File(part.getPath() + ".dl"));
            }
            throw e;
        }
        if (!out.ok && part != null) {
            deleteQuiet(part);
            deleteQuiet(new File(part.getPath() + ".dl"));
        }
        out.ok = false;
        return out;
    }

    // ------------------------------------------------------------------ v0.4.6: install preparation over a filesystem seam

    /**
     * v0.4.6: the file operations Update.install needs, so the whole preparation path (cache reuse, discard of a
     * corrupt cache, .prev backup / restore, cleanup) runs on the JVM over a fake filesystem. The device
     * implementation is {@link #DISK_FS}; the JVM test's FakeFs injects move/delete failures and a symlink escape.
     */
    interface Fs {
        boolean isFile(File f);

        long length(File f);

        /** Lower-case 64-hex SHA-256 of the file, or "" when it cannot be read. */
        String sha256(File f);

        void mkdirs(File dir);

        void move(File from, File to) throws IOException;

        boolean delete(File f);

        String[] list(File dir);

        String canonical(File f) throws IOException;

        /** v0.5.2: true when `f` itself is a symbolic link (never followed). */
        default boolean isSymlink(File f) {
            return UpdateFeed.isSymlinkNoFollow(f);
        }

        /** v0.5.2: true when `f` is a regular file without following links. */
        default boolean isRegularNoFollow(File f) {
            return UpdateFeed.isRegularNoFollow(f);
        }
    }

    /** The real cache directory on the device. */
    static final Fs DISK_FS = new Fs() {
        @Override public boolean isFile(File f) {
            return f != null && f.isFile();
        }

        @Override public long length(File f) {
            return f == null ? 0L : f.length();
        }

        @Override public String sha256(File f) {
            return sha256File(f);
        }

        @Override public void mkdirs(File dir) {
            if (dir != null) dir.mkdirs();
        }

        @Override public void move(File from, File to) throws IOException {
            java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }

        @Override public boolean delete(File f) {
            return f != null && f.delete();
        }

        @Override public String[] list(File dir) {
            return dir == null ? null : dir.list();
        }

        @Override public String canonical(File f) throws IOException {
            return f.getCanonicalPath();
        }
    };

    /** v0.4.6: lower-case hex SHA-256 of a file (streamed), or "" when it cannot be read. Pure Java.
     *  v0.5.7 audit: only a regular file read without following links is hashed (a planted symbolic link is never
     *  followed, so it cannot make the app read an arbitrary target file). */
    static String sha256File(File f) {
        if (f == null || isSymlinkNoFollow(f) || !isRegularNoFollow(f)) return "";
        try (InputStream in = java.nio.file.Files.newInputStream(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            // v0.5.8 audit: the stream itself is opened NOFOLLOW and the path is re-checked, so a file swapped
            // for a symbolic link between the stat above and the open can never make the app hash its target.
            if (isSymlinkNoFollow(f) || !isRegularNoFollow(f)) return "";
            final java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            final byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n);
            final StringBuilder s = new StringBuilder(64);
            for (byte x : md.digest()) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** v0.4.6: the cache file names of one version (the same names Update.install always used). */
    static String apkName(String version) {
        return "SmoothOS-" + version + ".apk";
    }

    static String prevName(String version) {
        return apkName(version) + ".prev";
    }

    static String partName(String version) {
        return apkName(version) + ".part";
    }

    /**
     * v0.4.6 (moved out of Update.cleanup so the real code runs on the JVM over Fs): removes stale .part/.dl temp
     * files and leftovers of other versions inside `dir`, keeping the exact names given in `keep` (this version's
     * APK, .prev, .part and .dl).
     * v0.5.2 audit (PadCTS v1.3.12 parity): only this app's own names (SmoothOS-*) are touched — before, every
     * "*.part" / "*.dl" / "*.prev" in the shared cache directory was deleted, even a file another part of the app
     * owned. A directory or special file is skipped; a symbolic link is removed as the link itself (its target is
     * never deleted or followed), while a regular file is deleted only when its canonical path is inside `dir`.
     * Returns how many files were deleted.
     */
    static int cleanup(File dir, Fs fs, String... keep) {
        if (dir == null || fs == null) return 0;
        final String[] names = fs.list(dir);
        if (names == null) return 0;
        final String base;
        try {
            base = fs.canonical(dir) + File.separator;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
        int removed = 0;
        for (String name : names) {
            if (name == null) continue;
            boolean kept = false;
            if (keep != null) for (String k : keep) if (name.equals(k)) { kept = true; break; }
            if (kept) continue;
            if (!name.startsWith("SmoothOS-")) continue;  // v0.5.2: unrelated *.part/*.dl files are preserved
            if (!(name.endsWith(".part") || name.endsWith(".dl") || name.endsWith(".prev") || name.endsWith(".apk"))) continue;
            final File f = new File(dir, name);
            try {
                if (fs.isSymlink(f)) {
                    if (fs.delete(f)) ++removed;  // deleting the link itself never touches its target
                    continue;
                }
                if (!fs.isRegularNoFollow(f)) continue;  // directories and special files are never touched
                if (fs.canonical(f).startsWith(base) && fs.delete(f)) ++removed;
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return removed;
    }

    /**
     * v0.4.6: puts a freshly downloaded `part` file in the APK slot. An APK already there is kept as .prev first and,
     * when the final move fails, put back in the APK slot (so the app keeps a usable copy instead of only a .prev).
     * Returns "" on success or a short reason on failure; never throws.
     */
    static String commitDownloaded(Fs fs, File part, File apk, File prev) {
        if (fs == null || part == null || apk == null || prev == null) return "files";
        try {
            if (fs.isFile(apk)) fs.move(apk, prev);
        } catch (IOException | RuntimeException e) {
            return reasonOf(e);
        }
        try {
            fs.move(part, apk);
            return "";
        } catch (IOException | RuntimeException e) {
            if (!fs.isFile(apk) && fs.isFile(prev)) {
                try {
                    fs.move(prev, apk);
                } catch (IOException | RuntimeException ignored) {
                }
            }
            return reasonOf(e);
        }
    }

    private static String reasonOf(Exception e) {
        final String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + m;
    }

    /**
     * v0.4.7: what happens to the cache files when handing the verified APK to PackageInstaller fails. The policy
     * stays: the freshly verified APK stays in the APK slot so a retry reuses it without downloading again, and
     * `.prev` stays untouched as the previous version's backup (it is never moved back over the APK slot here —
     * the APK slot is the newer, verified file, and a later install discards an unreadable cache without touching
     * `.prev`). Only an unusable APK slot — missing, empty or larger than the shared bound — is removed so the next
     * attempt downloads again. Returns true when the APK slot was dropped.
     */
    static boolean dropUnusableApk(Fs fs, File apk, File prev) {
        if (fs == null || apk == null) return false;
        if (!fs.isFile(apk)) return false;
        if (usableApkSize(fs.length(apk))) return false;
        try {
            return fs.delete(apk);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean usableApkSize(long bytes) {
        return bytes > 0L && bytes <= MAX_APK;
    }

    /** v0.4.6: what one install preparation produced — a reused cache or a fresh download, a discarded corrupt cache. */
    static final class Prep {
        boolean ok, reused, discarded;
        long bytes;
        /** v0.5.0: how many download tries ran (1..tries); 0 for a reused cache, a discarded corrupt cache or a failure before downloading. */
        int attempts;
        String why = "";
        /** v0.5.5: the expected / received SHA-256 of a final "sha256 mismatch", else "". */
        String wantSha = "", gotSha = "";
    }

    /**
     * v0.4.6 (moved out of Update.install): everything before handing the APK to PackageInstaller, over Fs so the
     * whole path is pinned on the JVM with a fake filesystem and a local fake server:
     *  - makes `dir` and removes stale temp files / other versions' leftovers (cleanup keeps this version's APK,
     *    .prev, .part and .dl);
     *  - reuses a cached APK only when its SHA-256 equals the published digest (or, when the release publishes no
     *    checksum at all, the existing file as before), and removes a stale .part/.dl left from an earlier attempt;
     *  - a cached APK whose digest does not match (or cannot be read) is corrupt: it is deleted and never moved over
     *    the good .prev copy (the old code kept it as .prev, destroying the last good copy);
     *  - downloads through downloadWithRetries (checksum, size bound, retries, .dl cleanup) and commits the .part
     *    file over the APK slot, keeping an existing APK as .prev and restoring it when the final move fails;
     *  - deletes .part and .dl on any failure. `why` is "" on success, else a short reason ("files", "version",
     *    "checksum", "url", "cache", a download reason or a move error).
     */
    static Prep prepareApk(File dir, String version, boolean shaListed, String wantSha, String url,
            long maxBytes, int tries, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused,
            Fs fs, Progress progress, Retry retry, Sleeper sleeper) {
        return prepareApk(dir, version, shaListed, wantSha, url, maxBytes, tries, wait, maxHops, open, rule, refused,
                fs, progress, retry, sleeper, DISK_SPACE);
    }

    /** v0.4.7: the same with the free-space check handed in (the JVM test passes a fake number). */
    static Prep prepareApk(File dir, String version, boolean shaListed, String wantSha, String url,
            long maxBytes, int tries, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused,
            Fs fs, Progress progress, Retry retry, Sleeper sleeper, Space space) {
        // v0.5.2: one 3-minute download budget for the whole preparation (the production path gets it here)
        return prepareApk(dir, version, shaListed, wantSha, url, maxBytes, tries, wait, maxHops, open, rule, refused,
                fs, progress, retry, sleeper, space, downloadDeadline(System.nanoTime()), Redirects.SYSTEM_CLOCK);
    }

    /** v0.5.2: the same with the download deadline and time source handed in (the JVM test drives a fake clock). */
    static Prep prepareApk(File dir, String version, boolean shaListed, String wantSha, String url,
            long maxBytes, int tries, int wait, int maxHops, Redirects.Open open, Redirects.Rule rule, String refused,
            Fs fs, Progress progress, Retry retry, Sleeper sleeper, Space space, long deadlineNanos, Redirects.Clock clock) {
        final Prep p = new Prep();
        if (dir == null || fs == null) {
            p.why = "files";
            return p;
        }
        if (version == null || News.tagVersion(version) == null) {
            p.why = "version";
            return p;
        }
        final String ver = News.tagVersion(version);  // v0.4.6: a leading v is normalised; the file name is always plain
        final String sha = wantSha == null ? "" : wantSha;
        if (shaListed && sha.isEmpty()) {
            p.why = "checksum";
            return p;
        }
        if (url == null || url.isEmpty()) {
            p.why = "url";
            return p;
        }
        final File apk = new File(dir, apkName(ver));
        final File prev = new File(dir, prevName(ver));
        final File part = new File(dir, partName(ver));
        final File dl = new File(part.getPath() + ".dl");
        try {
            fs.mkdirs(dir);
            // v0.5.2 audit: a symlinked cache directory would put the APK somewhere else — refuse it.
            if (fs.isSymlink(dir)) {
                p.why = "files";
                return p;
            }
            cleanup(dir, fs, apk.getName(), prev.getName(), part.getName(), dl.getName());
            if (fs.isFile(apk)) {
                // v0.5.3: a cached APK is reused only when it still has the APK structure (isIntactApk) — a truncated
                // or non-APK cache without a published checksum used to be handed to the installer as it was.
                if (sha.isEmpty() && !shaListed && fs.length(apk) > 0L && isIntactApk(apk)) {
                    // no checksum is published at all: a complete earlier download is reused as before (v0.4.7: an
                    // empty cache file is never a complete download and falls through to the discard below)
                    deleteEntry(fs, part);
                    deleteEntry(fs, dl);
                    p.reused = true;
                    p.bytes = fs.length(apk);
                    p.ok = true;
                    return p;
                }
                if (!sha.isEmpty() && sha.equals(fs.sha256(apk)) && isIntactApk(apk)) {
                    deleteEntry(fs, part);
                    deleteEntry(fs, dl);
                    p.reused = true;
                    p.bytes = fs.length(apk);
                    p.ok = true;
                    return p;
                }
                // v0.4.6 audit: a cached APK whose published checksum does not match (or cannot be read) is corrupt
                // — discard it here instead of moving it over the good .prev copy in commitDownloaded. If it cannot
                // even be deleted, installing anyway would silently replace .prev with the corrupt file: stop.
                if (!fs.delete(apk) && fs.isFile(apk)) {
                    p.why = "cache";
                    return p;
                }
                p.discarded = true;
            }
            // v0.5.2 audit: a planted symlink or a directory at the .part path must not be used — remove a link
            // itself or a stale regular file without following either, and refuse an entry that cannot be removed.
            if (entryExists(part) || fs.isSymlink(part)) {
                deleteEntry(fs, part);
                if (entryExists(part) || fs.isSymlink(part)) {
                    p.why = "files";
                    return p;
                }
            }
            final Download got = downloadWithRetries(url, part, maxBytes, sha, tries, wait, maxHops, open, rule, refused,
                    progress, retry, sleeper, space, deadlineNanos, clock);
            p.attempts = got.attempts;  // v0.5.0: real try count for the download result line (success or last failure)
            p.wantSha = got.wantSha;  // v0.5.5: expected / received SHA of a final mismatch
            p.gotSha = got.gotSha;
            if (!got.ok) {
                p.why = got.why == null ? "" : got.why;
                return p;
            }
            final String moved = commitDownloaded(fs, part, apk, prev);
            if (!moved.isEmpty()) {
                deleteEntry(fs, part);
                deleteEntry(fs, dl);
                p.why = moved;
                return p;
            }
            p.bytes = got.bytes;
            p.ok = true;
            return p;
        } catch (RuntimeException e) {
            deleteEntry(fs, part);
            deleteEntry(fs, dl);
            p.why = reasonOf(e);
            return p;
        }
    }

    /** v0.4.4: lower-case hex SHA-256 of `data` ("" for null or when the algorithm is missing). Pure Java. */
    static String sha256Hex(byte[] data) {
        if (data == null) return "";
        try {
            final java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            final StringBuilder s = new StringBuilder();
            for (byte x : md.digest(data)) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * v0.4.9 (PadCTS v1.3.9 · PadRemote v0.1.26 · PadFont v1.3.7 cross-patch): strict line parser for the downloaded
     * .sha256 asset. Every non-empty line must START with a 64-hex digest followed by the end of the line, a space,
     * a tab or '*' (the usual "&lt;hex&gt;  SmoothOS-x.apk" / "&lt;hex&gt; *file" forms); CR/LF/U+2028/U+2029 line
     * breaks and BOMs are handled. Any line with a 64-hex run that is not that leading digest — a 65-hex run, a
     * hash embedded in a file name, two different digests on separate lines, or a digest elsewhere in a line —
     * rejects the whole file (""). Before (v0.4.3) the first whole 64-hex token anywhere in the text was taken, so a
     * crafted file could pick a different digest than the one the file is about.
     */
    static String parseSha256(String text) {
        return parseSha256Asset(text).digest;
    }

    /** v0.5.7: failure token of a published .sha256 asset whose own content is damaged. */
    static final String SHA_ASSET = "sha-asset";
    /** v0.5.7: the cause codes of a damaged .sha256 asset — 65+ hex run, digest in a file name, two different
     *  digests, an empty file, or any other bad line (format). */
    static final String ASSET_LEN65 = "len65", ASSET_NAME = "name", ASSET_TWO = "two", ASSET_EMPTY = "empty",
            ASSET_FORMAT = "format";

    /** v0.5.7: what {@link #parseSha256Asset(String)} found: the strict lower-case 64-hex digest and an empty
     *  cause when the asset is valid, else an empty digest and one of the cause codes above. */
    static final class ShaAsset {
        final String digest, cause;

        ShaAsset(String digest, String cause) {
            this.digest = digest == null ? "" : digest;
            this.cause = cause == null ? "" : cause;
        }

        boolean ok() {
            return cause.isEmpty() && !digest.isEmpty();
        }
    }

    /**
     * v0.5.7: the same strict line parser as v0.4.9 ({@link #parseSha256}) and the reason a damaged asset was
     * refused: every non-empty line must start with a 64-hex digest followed by the end of the line or one of
     * space, tab, '*'. The cause is chosen in a fixed order — a 65+-hex run (len65), a digest inside a file name or
     * elsewhere in a line (name), two different valid digests on separate lines (two), an empty/blank file
     * (empty), otherwise another bad line (format). A valid file ignores plain lines without any digest, as before.
     */
    static ShaAsset parseSha256Asset(String text) {
        if (text == null || text.isEmpty()) return new ShaAsset("", ASSET_EMPTY);
        final String body = text.replace("\uFEFF", "");
        final String normalized = body.replace("\r\n", "\n").replace('\r', '\n').replace('\u2028', '\n').replace('\u2029', '\n');
        String found = null;
        boolean any = false, bad = false, len65 = false, name = false, two = false, format = false;
        for (String raw : normalized.split("\n", -1)) {
            final String line = raw.trim();
            if (line.isEmpty()) continue;
            any = true;
            final boolean startsHex64 = line.length() >= 64 && Vrr.isSha256Hex(line.substring(0, 64));
            final boolean validLine = startsHex64 && (line.length() == 64 || line.charAt(64) == ' '
                    || line.charAt(64) == '\t' || line.charAt(64) == '*');
            if (!validLine) {
                if (startsHex64) {
                    bad = true;
                    if (isHexDigit(line.charAt(64))) len65 = true;
                    else format = true;
                } else if (hasSha256HexRun(line)) {
                    bad = true;
                    if (hasHexRun(line, 65)) len65 = true;
                    else name = true;
                }
                continue;
            }
            final String rest = line.length() > 64 ? line.substring(65) : "";
            if (hasSha256HexRun(rest)) {
                bad = true;
                if (hasHexRun(rest, 65)) len65 = true;
                else name = true;
                continue;
            }
            final String hex = line.substring(0, 64).toLowerCase(java.util.Locale.ROOT);
            if (found != null && !found.equals(hex)) {
                two = true;
                bad = true;
            } else if (found == null) {
                found = hex;
            }
        }
        if (!any) return new ShaAsset("", ASSET_EMPTY);
        if (!bad && found != null) return new ShaAsset(found, "");
        final String cause = len65 ? ASSET_LEN65 : name ? ASSET_NAME : two ? ASSET_TWO : format ? ASSET_FORMAT : ASSET_FORMAT;
        return new ShaAsset("", cause);
    }

    private static boolean isHexDigit(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /** True when a run of 64 consecutive hex characters appears anywhere in `s`. */
    private static boolean hasSha256HexRun(String s) {
        return hasHexRun(s, 64);
    }

    /** v0.5.7: true when a run of at least `min` consecutive hex characters appears anywhere in `s`. */
    private static boolean hasHexRun(String s, int min) {
        if (s == null || s.length() < min) return false;
        int run = 0;
        for (int i = 0; i < s.length(); ++i) {
            run = isHexDigit(s.charAt(i)) ? run + 1 : 0;
            if (run >= min) return true;
        }
        return false;
    }

    /** Reads at most `max` bytes from `in` (one bounded buffer, never the whole stream). */
    private static byte[] read(InputStream in, int max) throws IOException {
        return read(in, max, Redirects.NO_DEADLINE, null);
    }

    /**
     * v0.4.8: the same bounded read under the whole-chain deadline — the elapsed time is checked between reads, so a
     * slow drip of body bytes cannot stretch a release API check far past its budget (IOException "timeout").
     */
    private static byte[] read(InputStream in, int max, long deadlineNanos, Redirects.Clock clock) throws IOException {
        final byte[] b = new byte[Math.min(65536, Math.max(1, max))];
        final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        final Redirects.Clock c = clock == null ? Redirects.SYSTEM_CLOCK : clock;
        for (int k; out.size() < max; ) {
            if (deadlineNanos != Redirects.NO_DEADLINE && c.nanoTime() >= deadlineNanos) throw new IOException("timeout");
            k = in.read(b, 0, Math.min(b.length, max - out.size()));
            if (k <= 0) break;
            out.write(b, 0, k);
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ release notes summary (v0.4.3)

    /**
     * v0.4.3 (cross-patch with PadCTS v1.3.2 / PadRemote v0.1.21 / PadFont v1.3.1): the markdown release body turned
     * into plain multi-line text for the update dialog — escape sequences, controls, FORMAT characters and lone
     * surrogates removed by Vrr.sanitizeReleaseNotes, markdown rules / table dividers dropped, heading hashes and
     * bold/backtick markers stripped, "- " / "* " turned into "• ", table rows folded into "a · b", and the result
     * capped at `maxChars` when positive (surrogate-safe, ends with one ellipsis).
     */
    static String summarizeBody(String body, int maxChars) {
        if (body == null) return "";
        final String clean = Vrr.sanitizeReleaseNotes(body, 0);
        if (clean.isEmpty()) return "";
        final StringBuilder sb = new StringBuilder();
        for (String raw : clean.split("\n", -1)) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (isMarkdownRule(line)) continue;
            // v0.4.3 audit: strip a run of heading hashes in one linear pass (repeated substring on a hostile 1 MiB '#'
            // line was quadratic).
            int hash = 0;
            while (hash < line.length() && line.charAt(hash) == '#') ++hash;
            if (hash > 0) line = line.substring(hash).trim();
            if (line.startsWith("- ") || line.startsWith("* ")) line = "\u2022 " + line.substring(2).trim();
            if (line.length() >= 3 && line.startsWith("|") && line.endsWith("|")) line = tableRow(line);
            line = line.replace("**", "").replace("`", "").replace("__", "").trim();
            if (line.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
            if (maxChars > 0 && sb.length() >= maxChars) break;
        }
        final String out = sb.toString();
        return maxChars > 0 && out.length() > maxChars ? cut(out, maxChars) : out;
    }

    /** v0.4.3: a markdown horizontal rule or table divider ("---", "***", "|:--|--:|"). */
    private static boolean isMarkdownRule(String line) {
        if (line == null) return false;
        final String s = line.trim();
        if (s.length() < 3) return false;
        int rule = 0;
        boolean other = false;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c == '-' || c == '*' || c == '_') ++rule;
            else if (c == '|' || c == ':' || c == ' ') continue;
            else {
                other = true;
                break;
            }
        }
        return !other && rule >= 3;
    }

    /** v0.4.3: "| a | b |" folded into "a · b"; empty cells skipped; never null. */
    private static String tableRow(String line) {
        final String[] cells = line.substring(1, line.length() - 1).split("\\|", -1);
        final StringBuilder b = new StringBuilder();
        for (String c : cells) {
            final String t = c.trim();
            if (t.isEmpty()) continue;
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append(t);
        }
        return b.toString();
    }

    /**
     * v0.4.3 (PadCTS v1.3.2 / PadRemote v0.1.21 parity): compact one-line form of {@link #summarizeBody} for the
     * collapsed update notes — cleaned lines joined with " · " and capped at `maxChars` (surrogate-safe, never a
     * doubled ellipsis). Empty input returns "".
     */
    static String summarizeLine(String body, int maxChars) {
        final String s = summarizeBody(body, 0);
        if (s.isEmpty()) return "";
        final StringBuilder sb = new StringBuilder();
        for (String raw : s.split("\n", -1)) {
            final String line = raw.trim();
            if (line.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" \u00b7 ");
            sb.append(line);
        }
        String out = sb.toString();
        if (maxChars > 0 && out.length() > maxChars) {
            out = cut(out, maxChars);
        }
        return out;
    }

    /** v0.4.3: true when the cleaned release notes are longer than the collapsed summary, so the dialog offers 더 보기. */
    static boolean notesCollapsible(String body) {
        final String full = summarizeBody(body, 0);
        return !full.isEmpty() && full.length() > NOTES_SUMMARY_CHARS;
    }

    /** v0.4.3: the collapsed one-line release notes for the update dialog. */
    static String notesSummary(String body) {
        return summarizeLine(body, NOTES_SUMMARY_CHARS);
    }

    /** v0.4.3: the expanded multi-line release notes for the update dialog, capped at NOTES_FULL_MAX_CHARS. */
    static String notesFull(String body) {
        return summarizeBody(body, NOTES_FULL_MAX_CHARS);
    }

    /**
     * Cuts `s` to at most `max` characters on a code-point boundary and ends with one "…" (the old "…" is dropped
     * first so the result never ends with two). `max` below 1 returns "".
     */
    static String cut(String s, int max) {
        if (s == null || max <= 0) return "";
        if (s.length() <= max) return s;
        String t = s.substring(0, Math.max(0, max - 1)).trim();
        while (!t.isEmpty() && (t.endsWith("\u2026") || t.endsWith("."))) t = t.substring(0, t.length() - 1).trim();
        while (!t.isEmpty()) {
            final char last = t.charAt(t.length() - 1);
            if (Character.isHighSurrogate(last)) t = t.substring(0, t.length() - 1);
            else if (Character.isLowSurrogate(last)) {
                if (t.length() >= 2 && Character.isHighSurrogate(t.charAt(t.length() - 2))) break;
                t = t.substring(0, t.length() - 1);
            } else break;
        }
        return t + "\u2026";
    }
}
