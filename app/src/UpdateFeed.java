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
        final String tag = tagNode != null && tagNode.kind == 's' ? News.tagVersion(tagNode.str) : null;
        if (tag == null) {
            r.why = "tag";
            return r;
        }
        r.tag = tag;
        String apk = "", sha = "";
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
        final Vrr.Node bodyNode = root.obj.get("body");
        final String notes = bodyNode != null && bodyNode.kind == 's' ? bodyNode.str : "";
        r.notes = Vrr.sanitizeReleaseNotes(notes, NOTES_FULL_MAX_CHARS);
        final Vrr.Node pageNode = root.obj.get("html_url");
        final String page = pageNode != null && pageNode.kind == 's' ? pageNode.str : "";
        r.page = Vrr.releasePageUrl(page, tag);
        return r;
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
        final Release r = new Release();
        HttpURLConnection h = null;
        try {
            h = Redirects.follow(apiUrl, wait, maxHops, open, rule, refused);
            final int code = h.getResponseCode();
            if (code != 200) {
                r.why = "HTTP " + code + (code == 403 || code == 404 ? " (GitHub API)" : "");
                return r;
            }
            final String s;
            try (InputStream in = h.getInputStream()) {
                s = new String(read(in, MAX_JSON), StandardCharsets.UTF_8);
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
        if (url == null || url.isEmpty()) return "";
        HttpURLConnection h = null;
        try {
            h = Redirects.follow(url, wait, maxHops, open, rule, refused);
            if (h.getResponseCode() != 200) return "";
            try (InputStream in = h.getInputStream()) {
                return parseSha256(new String(read(in, MAX_SHA), StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            return "";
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

    /** v0.4.5: what one APK download (one or several tries) produced for Update.install. */
    static final class Download {
        boolean ok;
        String why = "";
        long bytes;
        int attempts;
    }

    /** v0.4.5: progress of one APK download try: 0..99 percent and the 1-based try number. */
    interface Progress {
        void at(int percent, int attempt);
    }

    /** v0.4.5: called after a failed try right before the pause (try number, reason, pause in ms). */
    interface Retry {
        void waiting(int attempt, String why, long pauseMs);
    }

    /** v0.4.5: the pause between download tries (Update passes SystemClock::sleep; tests record the pauses). */
    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    /**
     * v0.4.5 (moved out of Update.download so the real code runs against a local fake server): one APK download try
     * through the shared redirect loop. The body is written to `part + ".dl"` and moved over `part` only after it is
     * complete — HTTP 200, not over maxBytes whether declared by Content-Length or streamed chunked without one,
     * the declared length matched when present, and the published SHA-256 matched when wantSha is a digest. The
     * ".dl" temp file is always removed on failure, so no partial file stays behind and `part` keeps its old bytes.
     */
    static Download downloadApk(String url, File part, long maxBytes, String wantSha, int wait, int maxHops,
            Redirects.Open open, Redirects.Rule rule, String refused, Progress progress) {
        final Download d = new Download();
        d.attempts = 1;
        if (part == null || maxBytes <= 0L) {
            d.why = "url";
            return d;
        }
        final File tmp = new File(part.getPath() + ".dl");
        HttpURLConnection h = null;
        boolean moved = false;
        try {
            h = Redirects.follow(url, wait, maxHops, open, rule, refused);
            final int code = h.getResponseCode();
            if (code != 200) {
                d.why = "HTTP " + code;
                return d;
            }
            final long declared = h.getContentLengthLong();
            if (declared > maxBytes) {
                d.why = "too large: " + declared;
                return d;
            }
            final java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            long n = 0;
            int last = -1;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                final byte[] b = new byte[65536];
                int k;
                while ((k = in.read(b)) > 0) {
                    if (n + (long) k > maxBytes) {
                        d.why = "too large";
                        return d;
                    }
                    out.write(b, 0, k);
                    md.update(b, 0, k);
                    n += k;
                    if (declared > 0L) {
                        final int p = (int) Math.min(100L, n * 100L / declared);
                        if (p != last) {
                            last = p;
                            if (progress != null) progress.at(Math.max(0, Math.min(99, p)), d.attempts);
                        }
                    }
                }
            }
            if (declared >= 0L && n != declared) {
                d.why = "short " + n + "/" + declared;
                return d;
            }
            d.bytes = n;
            if (wantSha != null && !wantSha.isEmpty()) {
                final StringBuilder hex = new StringBuilder(64);
                for (byte x : md.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", x));
                if (!wantSha.equals(hex.toString())) {
                    d.why = "sha256 mismatch";
                    return d;
                }
            }
            java.nio.file.Files.move(tmp.toPath(), part.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            moved = true;
            d.ok = true;
            return d;
        } catch (Exception e) {
            final String m = e.getMessage();
            d.why = m == null || m.isEmpty() ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + m;
            return d;
        } finally {
            if (h != null) h.disconnect();
            if (!moved && tmp.exists()) tmp.delete();
        }
    }

    /**
     * v0.4.5: up to `tries` download tries with the old growing pause (800 ms × try). A successful try clears the
     * failure reason; the callback reports each failed try just before its pause. When every try fails the last
     * reason is kept and `part` plus its `.dl` temp are deleted so no partial file survives.
     */
    static Download downloadWithRetries(String url, File part, long maxBytes, String wantSha, int tries, int wait,
            int maxHops, Redirects.Open open, Redirects.Rule rule, String refused, Progress progress, Retry retry,
            Sleeper sleeper) {
        final Download out = new Download();
        final int n = Math.max(1, tries);
        for (int t = 1; t <= n; ++t) {
            final int attempt = t;
            final Download one = downloadApk(url, part, maxBytes, wantSha, wait, maxHops, open, rule, refused,
                    progress == null ? null : (percent, ignored) -> progress.at(percent, attempt));
            out.attempts = t;
            if (one.ok) {
                out.ok = true;
                out.bytes = one.bytes;
                out.why = "";
                return out;
            }
            out.why = one.why;
            out.bytes = 0;
            if (t < n) {
                final long pause = 800L * t;
                if (retry != null) retry.waiting(t, one.why, pause);
                try {
                    if (sleeper != null) sleeper.sleep(pause);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    out.why = "interrupted";
                    break;
                }
            }
        }
        if (part != null) {
            part.delete();
            new File(part.getPath() + ".dl").delete();
        }
        out.ok = false;
        return out;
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
     * v0.4.3: the first whole 64-hex SHA-256 token in a checksum file ("&lt;hex&gt;  SmoothOS-x.apk"), lower-cased, or "".
     * The old regex \b([0-9a-fA-F]{64})\b is replaced by a linear scan with the same rule: a run of hex digits is
     * accepted only when its length is exactly 64 and neither the character before nor after is a Java word
     * character ([A-Za-z0-9_]) — so a 65-char run or a letter attached to the token is refused.
     */
    static String parseSha256(String text) {
        if (text == null || text.isEmpty()) return "";
        final int n = text.length();
        int i = 0;
        while (i < n) {
            if (!isHex(text.charAt(i))) {
                ++i;
                continue;
            }
            final int start = i;
            while (i < n && isHex(text.charAt(i))) ++i;
            final int len = i - start;
            if (len != 64) continue;
            final boolean before = start > 0 && isWord(text.charAt(start - 1));
            final boolean after = i < n && isWord(text.charAt(i));
            if (before || after) continue;
            return text.substring(start, i).toLowerCase(java.util.Locale.ROOT);
        }
        return "";
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /** Java regex \b word character class (ASCII letters, digits and underscore). */
    private static boolean isWord(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    /** Reads at most `max` bytes from `in` (one bounded buffer, never the whole stream). */
    private static byte[] read(InputStream in, int max) throws IOException {
        final byte[] b = new byte[Math.min(65536, Math.max(1, max))];
        final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int k; out.size() < max && (k = in.read(b, 0, Math.min(b.length, max - out.size()))) > 0; ) out.write(b, 0, k);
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
