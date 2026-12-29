package dev.warage.smoothos;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v0.4.3: JVM test of the pure Java update feed (UpdateFeed) against a local fake HTTP server.
 *
 * It pins:
 *  1. the real Vrr check / download rules refuse the local server BEFORE connecting (0 requests);
 *  2. a local allow-rule drives the whole round trip of UpdateFeed.fetchRelease: a 302 redirect, the strict JSON
 *     selection of the APK / .sha256 assets (browser_download_url), the sanitized notes, the release page and the
 *     APK size — and the failure reasons (HTTP 403/404, HTTP 500, bad JSON, bad tag, no APK, hostile asset URL,
 *     redirect loop);
 *  3. UpdateFeed.fetchSha through the same loop: checksum text with a redirect, uppercase digest lower-cased,
 *     whole-token SHA-256 rule (65 hex, attached letter, two tokens), 404 and empty URL;
 *  4. the release-note summary helpers: notesCollapsible / notesSummary / notesFull (markdown stripped, escapes
 *     removed, surrogate-safe caps) and the shared cut().
 * v0.4.4 adds: the asset size bound (0 / negative / huge / over MAX_APK refused), fetchEngine (DLL 302 round trip
 * with a published .sha256 through a redirect, no checksum published = 404, mismatch, unusable checksum, size cap,
 * refusal by the real rule before connecting, redirect loop), fetchShaOrNull and sha256Hex.
 */
public class UpdateFeedTest {
    private static int checks;

    private static void is(Object got, Object want) {
        is(got, want, null);
    }

    private static void is(Object got, Object want, String what) {
        ++checks;
        if (got == null ? want != null : !got.equals(want))
            throw new AssertionError((what == null ? "" : what + ": ") + got + " instead of " + want);
    }

    private static void yes(boolean b, String what) {
        ++checks;
        if (!b) throw new AssertionError(what);
    }

    private static void no(boolean b, String what) {
        ++checks;
        if (b) throw new AssertionError(what);
    }

    private static final class Resp {
        final int code;
        final String location, body;

        Resp(int code, String location, String body) {
            this.code = code;
            this.location = location;
            this.body = body;
        }
    }

    /** One-thread HTTP/1.1 fake server: answers one request per connection then closes. */
    private static final class FakeServer implements Closeable {
        final ServerSocket ss;
        final Map<String, Resp> routes = new HashMap<>();
        final List<String> seen = Collections.synchronizedList(new ArrayList<>());
        final Thread thread;
        volatile boolean closed;

        FakeServer() throws IOException {
            ss = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            thread = new Thread(this::loop, "fake-api-http");
            thread.setDaemon(true);
            thread.start();
        }

        int port() {
            return ss.getLocalPort();
        }

        FakeServer on(String path, int code, String location, String body) {
            routes.put(path, new Resp(code, location, body));
            return this;
        }

        private void loop() {
            while (!closed) {
                try (Socket s = ss.accept()) {
                    s.setSoTimeout(4000);
                    final BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
                    final String req = in.readLine();
                    if (req == null) continue;
                    final String[] parts = req.split(" ");
                    final String target = parts.length > 1 ? parts[1] : "";
                    final int q = target.indexOf('?');
                    final String path = q >= 0 ? target.substring(0, q) : target;
                    String line;
                    while ((line = in.readLine()) != null && !line.isEmpty()) {
                        // headers ignored
                    }
                    seen.add(path);
                    Resp r = routes.get(path);
                    if (r == null) r = new Resp(404, null, "not found");
                    final StringBuilder out = new StringBuilder();
                    out.append("HTTP/1.1 ").append(r.code).append(" X\r\n");
                    if (r.location != null) out.append("Location: ").append(r.location).append("\r\n");
                    final byte[] body = r.body == null ? new byte[0] : r.body.getBytes(StandardCharsets.UTF_8);
                    out.append("Content-Length: ").append(body.length).append("\r\n");
                    out.append("Connection: close\r\n\r\n");
                    final OutputStream os = s.getOutputStream();
                    os.write(out.toString().getBytes(StandardCharsets.ISO_8859_1));
                    os.write(body);
                    os.flush();
                } catch (IOException e) {
                    // closed server or a broken client: keep serving until closed
                }
            }
        }

        @Override
        public void close() throws IOException {
            closed = true;
            ss.close();
        }
    }

    /** Mirrors Update.open: no automatic redirects, short timeouts (the loop sets them again). */
    private static HttpURLConnection open(String url) throws IOException {
        final HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(false);
        h.setRequestProperty("User-Agent", "SmoothOS-test");
        h.setConnectTimeout(4000);
        h.setReadTimeout(4000);
        return h;
    }

    private static final Redirects.Rule REAL_CHECK = new Redirects.Rule() {
        @Override public boolean allowed(String url) {
            return Vrr.isAllowedCheckUrl(url);
        }

        @Override public String redirect(String current, String location) {
            return Vrr.checkRedirect(current, location);
        }
    };

    private static final Redirects.Rule REAL_DOWNLOAD = new Redirects.Rule() {
        @Override public boolean allowed(String url) {
            return Vrr.downloadUrl(url) != null;
        }

        @Override public String redirect(String current, String location) {
            return Vrr.downloadRedirect(current, location);
        }
    };

    /** A local allow-rule: only http://127.0.0.1:port/safe/... with a safe path (Vrr.hasSafePath), no query/fragment. */
    private static Redirects.Rule localRule(final int port) {
        final String prefix = "http://127.0.0.1:" + port + "/safe/";
        return new Redirects.Rule() {
            @Override public boolean allowed(String url) {
                if (url == null || !url.startsWith(prefix) || url.indexOf('?') >= 0 || url.indexOf('#') >= 0) return false;
                try {
                    final URI u = new URI(url);
                    return "http".equals(u.getScheme()) && "127.0.0.1".equals(u.getHost()) && u.getPort() == port
                            && u.getUserInfo() == null && Vrr.hasSafePath(u.getRawPath());
                } catch (Exception e) {
                    return false;
                }
            }

            @Override public String redirect(String current, String location) {
                if (location == null || location.isEmpty() || !location.equals(location.trim())) return null;
                try {
                    final String next = new URL(new URL(current), location).toString();
                    return allowed(next) ? next : null;
                } catch (MalformedURLException e) {
                    return null;
                }
            }
        };
    }

    private static String releaseJson(String tag, String apkUrl, String shaUrl, String shaName, long size, String notes, String htmlUrl) {
        final String ver = tag.startsWith("v") ? tag.substring(1) : tag;
        final StringBuilder b = new StringBuilder();
        b.append("{\"tag_name\":\"").append(tag).append("\",\"html_url\":\"").append(htmlUrl).append("\",\"body\":\"");
        b.append(notes.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"));
        b.append("\",\"assets\":[");
        b.append("{\"name\":\"README.txt\",\"browser_download_url\":\"https://github.com/WaraGe/SmoothOS/README.txt\",\"size\":12},");
        if (apkUrl != null) b.append("{\"name\":\"SmoothOS-").append(ver).append(".apk\",\"browser_download_url\":\"").append(apkUrl)
                .append("\",\"size\":").append(size).append("},");
        if (shaName != null) b.append("{\"name\":\"").append(shaName).append("\",\"browser_download_url\":\"").append(shaUrl).append("\",\"size\":90},");
        b.append("{\"name\":\"SmoothOS-old.apk\",\"browser_download_url\":\"https://github.com/WaraGe/SmoothOS/releases/download/v0.4.2/SmoothOS-0.4.2.apk\",\"size\":986804}");
        b.append("]}");
        return b.toString();
    }

    private static final String LONG_NOTES = "## SmoothOS v0.4.3\n\n"
            + "- 앱 검색 필터·정렬 칩 선택까지 초안 보존 (app_filter · app_sort)\n"
            + "- **업데이트 창**에 `APK 크기` 와 짧은 서명 지문\n"
            + "| 항목 | 값 |\n|---|---|\n| 크기 | 0.99 MB |\n"
            + "---\n"
            + "- 긴 설명 " + "가나다라마바사 ".repeat(30).trim() + "\n";

    public static void main(String[] a) throws Exception {
        try (FakeServer s = new FakeServer()) {
            final String base = "http://127.0.0.1:" + s.port();
            final Redirects.Rule rule = localRule(s.port());

            // 1) the real check / download rules refuse the local host before connecting: no request reaches the server
            s.on("/safe/api/latest", 200, null, "{}");
            UpdateFeed.Release refused = UpdateFeed.fetchRelease(base + "/safe/api/latest", 3000, 5, UpdateFeedTest::open, REAL_CHECK, "check-url");
            no(refused.ok(), "the real check rule refuses the local API URL");
            is(refused.why, "IOException: check-url", "the refusal reason names check-url");
            is(s.seen.size(), 0, "no connection was made for the refused release API URL");
            is(UpdateFeed.fetchSha(base + "/safe/sha/sha256", 3000, 5, UpdateFeedTest::open, REAL_DOWNLOAD, "download-url"), "",
                    "the real download rule refuses the local checksum URL");
            is(s.seen.size(), 0, "no connection was made for the refused checksum URL");

            // 2) full round trip: 302 redirect, strict JSON selection, notes cleaning, page and size. The asset URLs
            // inside the JSON are the real GitHub release URLs (the real Vrr.downloadUrl rule validates them), while
            // the API answer itself comes from the local fake server.
            final String apkUrl = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.3/SmoothOS-0.4.3.apk";
            final String shaUrl = apkUrl + ".sha256";
            final String json = releaseJson("v0.4.3", apkUrl, shaUrl, "SmoothOS-0.4.3.apk.sha256", 999999L, LONG_NOTES,
                    "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3");
            s.on("/safe/api/latest", 302, "/safe/api/rel", null);
            s.on("/safe/api/rel", 200, null, json);
            UpdateFeed.Release r = UpdateFeed.fetchRelease(base + "/safe/api/latest", 3000, 5, UpdateFeedTest::open, rule, "refused");
            yes(r.ok(), "local release JSON round trip passes: " + r.why);
            is(r.tag, "0.4.3", "tag version strips the v");
            is(r.apkUrl, apkUrl, "the exact SmoothOS-0.4.3.apk asset is selected");
            is(r.shaUrl, shaUrl, "the SmoothOS-0.4.3.apk.sha256 asset is selected");
            yes(r.shaListed, "a listed checksum sets shaListed");
            is(r.apkSize, 999999L, "the APK asset size is carried (999,999 B)");
            is(r.page, "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3", "the repository release page html_url is kept");
            yes(r.notes.contains("SmoothOS v0.4.3") && !r.notes.contains("\u001b"), "notes are kept as cleaned text");
            is(String.join(",", s.seen), "/safe/api/latest,/safe/api/rel", "the 302 redirect was followed once");

            // alternate checksum name SmoothOS-<tag>.sha256 is accepted too
            final String altSha = releaseJson("0.4.3", apkUrl, shaUrl, "SmoothOS-0.4.3.sha256", 1000L, "짧은 노트", "https://evil.example/x");
            UpdateFeed.Release alt = UpdateFeed.parse(altSha);
            yes(alt.ok(), "the alternate SmoothOS-<tag>.sha256 name parses");
            is(alt.shaUrl, shaUrl, "the alternate checksum asset is selected");
            is(alt.apkSize, 1000L);
            is(alt.page, "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3", "an off-repo html_url falls back to the fixed release page");

            // 3) selection failures and reasons
            UpdateFeed.Release evilApk = UpdateFeed.parse(releaseJson("v0.4.3", "https://evil.example/SmoothOS-0.4.3.apk", shaUrl,
                    "SmoothOS-0.4.3.apk.sha256", 10L, "x", "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3"));
            no(evilApk.ok(), "an APK asset on a foreign host is not accepted");
            is(evilApk.why, "no-apk-asset", "no allowed APK asset is reported as no-apk-asset");
            UpdateFeed.Release evilSha = UpdateFeed.parse(releaseJson("v0.4.3", apkUrl, "https://evil.example/SmoothOS-0.4.3.apk.sha256",
                    "SmoothOS-0.4.3.apk.sha256", 10L, "x", "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3"));
            yes(evilSha.ok(), "an allowed APK still parses when the checksum URL is disallowed");
            yes(evilSha.shaListed, "a listed checksum with a refused URL still promises a checksum");
            is(evilSha.shaUrl, "", "the refused checksum URL is not stored");
            is(evilSha.apkUrl, apkUrl);
            is(UpdateFeed.parse("{\"assets\":[]}").why, "tag", "missing tag_name is tag");
            is(UpdateFeed.parse("{\"tag_name\":\"vv1\"}").why, "tag", "a malformed tag is tag");
            is(UpdateFeed.parse("[1,2]").why, "json", "a non-object root is json");
            is(UpdateFeed.parse("{bad").why.substring(0, 3), "Bad", "malformed JSON names the strict parser error");
            is(UpdateFeed.parse(null).why, "json", "null JSON is json");

            // 4) HTTP replies and redirect loop through the local server
            s.on("/safe/api/403", 403, null, "rate limited");
            UpdateFeed.Release f403 = UpdateFeed.fetchRelease(base + "/safe/api/403", 3000, 5, UpdateFeedTest::open, rule, "refused");
            is(f403.why, "HTTP 403 (GitHub API)", "403 is reported as a GitHub API error");
            s.on("/safe/api/404", 404, null, "missing");
            is(UpdateFeed.fetchRelease(base + "/safe/api/404", 3000, 5, UpdateFeedTest::open, rule, "refused").why, "HTTP 404 (GitHub API)");
            s.on("/safe/api/500", 500, null, "boom");
            is(UpdateFeed.fetchRelease(base + "/safe/api/500", 3000, 5, UpdateFeedTest::open, rule, "refused").why, "HTTP 500", "500 has no GitHub API suffix");
            s.on("/safe/api/loop", 302, "/safe/api/loop", null);
            is(UpdateFeed.fetchRelease(base + "/safe/api/loop", 3000, 2, UpdateFeedTest::open, rule, "refused").why, "IOException: redirect-loop",
                    "a redirect loop runs out of hops honestly");

            // 5) fetchSha round trip: 302 + uppercase digest + whole-token rule
            final String shaHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
            s.seen.clear();
            s.on("/safe/sha/start", 302, "/safe/sha/out", null);
            s.on("/safe/sha/out", 200, null, shaHex.toUpperCase(java.util.Locale.ROOT) + "  SmoothOS-0.4.3.apk\n");
            is(UpdateFeed.fetchSha(base + "/safe/sha/start", 3000, 5, UpdateFeedTest::open, rule, "refused"), shaHex,
                    "the checksum round trip follows a redirect and lower-cases the digest");
            is(String.join(",", s.seen), "/safe/sha/start,/safe/sha/out");
            s.on("/safe/sha/404", 404, null, shaHex);
            is(UpdateFeed.fetchSha(base + "/safe/sha/404", 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "a non-200 checksum reply is empty");
            is(UpdateFeed.fetchSha("", 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "an empty checksum URL is empty");
            is(UpdateFeed.fetchSha(null, 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "a null checksum URL is empty");
            s.on("/safe/sha/bad", 200, null, shaHex + "f  SmoothOS-0.4.3.apk\n");
            is(UpdateFeed.fetchSha(base + "/safe/sha/bad", 3000, 5, UpdateFeedTest::open, rule, "refused"), "",
                    "a 65-hex run is not a whole token");

            // 6) parseSha256 direct cases
            is(UpdateFeed.parseSha256(shaHex), shaHex, "a bare 64-hex digest parses");
            is(UpdateFeed.parseSha256(shaHex.toUpperCase(java.util.Locale.ROOT) + "  file.apk"), shaHex, "uppercase is lower-cased");
            is(UpdateFeed.parseSha256("x " + shaHex + " y"), shaHex, "spaces around the digest are word boundaries");
            is(UpdateFeed.parseSha256("a" + shaHex), "", "a hex letter attached before refuses the run");
            is(UpdateFeed.parseSha256(shaHex + "a"), "", "a hex letter attached after refuses the run");
            is(UpdateFeed.parseSha256(shaHex + "_x"), "", "an underscore is a word character");
            is(UpdateFeed.parseSha256(shaHex + "\uac00"), shaHex, "a non-ASCII letter is not a Java word character");
            is(UpdateFeed.parseSha256("first " + "ab".repeat(32) + " second " + shaHex), "ab".repeat(32), "the first whole token wins");
            is(UpdateFeed.parseSha256("g" + shaHex), "", "a non-hex word letter attached before refuses the run (\\b needs a word boundary)");
            is(UpdateFeed.parseSha256(""), "");
            is(UpdateFeed.parseSha256(null), "");
            is(UpdateFeed.parseSha256("no digest here"), "");

            // 7) release-note summary helpers
            final String shortNotes = "## v0.4.3\n\n- 짧은 노트\n";
            no(UpdateFeed.notesCollapsible(shortNotes), "short notes show no toggle");
            no(UpdateFeed.notesCollapsible(""), "empty notes show no toggle");
            no(UpdateFeed.notesCollapsible(null), "null notes show no toggle");
            yes(UpdateFeed.notesCollapsible(LONG_NOTES), "long notes offer the toggle");
            final String full = UpdateFeed.notesFull("## v0.4.3\n\n- 하나\n- 둘\n");
            is(full, "v0.4.3\n\u2022 하나\n\u2022 둘", "notesFull strips markdown heading and turns bullets into •");
            final String fullLong = UpdateFeed.notesFull(LONG_NOTES);
            yes(fullLong.length() <= UpdateFeed.NOTES_FULL_MAX_CHARS, "notesFull stays within the 4,000-char cap (" + fullLong.length() + ")");
            yes(fullLong.length() > UpdateFeed.NOTES_SUMMARY_CHARS, "long notes expand beyond the summary length");
            yes(fullLong.contains("0.99 MB") && fullLong.contains("\u00b7") && !fullLong.contains("|") && !fullLong.contains("**")
                    && !fullLong.contains("`"), "notesFull folds a table row with · and strips markdown markers");
            final String sum = UpdateFeed.notesSummary(LONG_NOTES);
            yes(!sum.contains("\n") && sum.contains(" \u00b7 "), "notesSummary is a single line joined with · : " + sum);
            yes(sum.length() <= UpdateFeed.NOTES_SUMMARY_CHARS && sum.endsWith("\u2026"), "notesSummary is capped with one ellipsis (" + sum.length() + ")");
            yes(UpdateFeed.notesFull("#".repeat(200000) + " 제목").length() <= 100, "a hostile heading line of 200,000 hashes is stripped linearly");
            final String escNotes = UpdateFeed.notesFull("## t\n\n- a\u001b[31mred\u001b[0m \u202ebidi\u200b\n");
            yes(!escNotes.contains("\u001b") && !escNotes.contains("\u202e") && !escNotes.contains("\u200b"), "escape sequences and FORMAT characters never reach the dialog");
            final String emojiNotes = UpdateFeed.summarizeLine("# " + "\uD83D\uDE00".repeat(600), 0);
            yes(emojiNotes.length() > 1000, "summarizeLine without a cap keeps the whole line");
            yes(UpdateFeed.notesFull("- " + "가".repeat(6000)).length() <= UpdateFeed.NOTES_FULL_MAX_CHARS,
                    "notesFull caps notes longer than 4,000 characters");
            final String cutEmoji = UpdateFeed.cut("\uD83D\uDE00".repeat(200), 11);
            yes(cutEmoji.length() <= 11 && cutEmoji.endsWith("\u2026"), "cut caps at max characters with an ellipsis: " + cutEmoji.length());
            yes(!Character.isHighSurrogate(cutEmoji.charAt(cutEmoji.length() - 2)),
                    "cut never leaves a lone high surrogate before the ellipsis");
            is(UpdateFeed.cut("abc", 5), "abc", "cut leaves a short string unchanged");
            is(UpdateFeed.cut("abcdef", 5), "abcd\u2026", "cut keeps max-1 characters and one ellipsis");
            is(UpdateFeed.cut("abcd\u2026ef", 5), "abcd\u2026", "cut never doubles an ellipsis");
            is(UpdateFeed.cut(null, 5), "", "cut(null) is empty");
            is(UpdateFeed.cut("abcdef", 0), "", "cut with max 0 is empty");

            // 8) v0.4.4: the asset size bound — 0, negative, huge and over MAX_APK (200 MiB) are refused (0)
            is(UpdateFeed.MAX_APK, Vrr.MAX_APK_BYTES);
            is(Vrr.MAX_APK_BYTES, 200L * 1024 * 1024);
            final String apk44 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.4/SmoothOS-0.4.4.apk";
            final String page44 = "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.4";
            is(UpdateFeed.parse(releaseJson("v0.4.4", apk44, apk44 + ".sha256", "SmoothOS-0.4.4.apk.sha256", 0L, "x", page44)).apkSize, 0L,
                    "a size of 0 is refused");
            is(UpdateFeed.parse(releaseJson("v0.4.4", apk44, apk44 + ".sha256", "SmoothOS-0.4.4.apk.sha256", -5L, "x", page44)).apkSize, 0L,
                    "a negative size is refused");
            is(UpdateFeed.parse(releaseJson("v0.4.4", apk44, apk44 + ".sha256", "SmoothOS-0.4.4.apk.sha256", Vrr.MAX_APK_BYTES + 1L, "x", page44)).apkSize, 0L,
                    "a size one byte over MAX_APK is refused");
            is(UpdateFeed.parse(releaseJson("v0.4.4", apk44, apk44 + ".sha256", "SmoothOS-0.4.4.apk.sha256", Vrr.MAX_APK_BYTES, "x", page44)).apkSize,
                    Vrr.MAX_APK_BYTES, "a size at MAX_APK is kept");
            final String hugeSizeJson = releaseJson("v0.4.4", apk44, apk44 + ".sha256", "SmoothOS-0.4.4.apk.sha256", 0L, "x", page44)
                    .replace("\"size\":0", "\"size\":999999999999999999999");
            final UpdateFeed.Release hugeSize = UpdateFeed.parse(hugeSizeJson);
            yes(hugeSize.ok() && hugeSize.apkSize == 0L, "a size that overflows a long is refused (0), not an error: " + hugeSize.why);
            is(UpdateFeed.parse(releaseJson("v0.4.4", apk44, apk44 + ".sha256", "SmoothOS-0.4.4.apk.sha256", 994996L, "x", page44)).apkSize, 994996L);
            is(Vrr.formatApkSize(0L), "", "formatApkSize hides a 0 size");
            is(Vrr.formatApkSize(Vrr.MAX_APK_BYTES + 1L), "", "formatApkSize hides an over-bound size");
            is(Vrr.formatApkSize(994996L), "995.00 KB");

            // 9) v0.4.4: fetchEngine round trips on the local fake server
            is(UpdateFeed.sha256Hex("abc".getBytes(StandardCharsets.UTF_8)),
                    "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", "sha256Hex matches the known abc vector");
            is(UpdateFeed.sha256Hex(null), "", "sha256Hex(null) is empty");
            final String dllText = "FGE1-engine-dll-bytes-0123456789";
            final byte[] dllBytes = dllText.getBytes(StandardCharsets.UTF_8);
            final String dllHex = UpdateFeed.sha256Hex(dllBytes);
            final StringBuilder mdHex = new StringBuilder();
            try {
                for (byte b : java.security.MessageDigest.getInstance("SHA-256").digest(dllBytes))
                    mdHex.append(String.format(java.util.Locale.ROOT, "%02x", b));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            yes(dllHex.length() == 64 && dllHex.equals(mdHex.toString()), "sha256Hex agrees with MessageDigest directly");
            final String dllPath = "/safe/engine/frame-interpolation.dll";
            final String shaPath = dllPath + ".sha256";
            s.seen.clear();
            s.on(dllPath, 302, "/safe/engine/out.bin", null);
            s.on("/safe/engine/out.bin", 200, null, dllText);
            s.on(shaPath, 302, "/safe/engine/sha.out", null);
            s.on("/safe/engine/sha.out", 200, null, dllHex.toUpperCase(java.util.Locale.ROOT) + "  frame-interpolation.dll\n");
            UpdateFeed.Engine eng = UpdateFeed.fetchEngine(base + dllPath, base + shaPath, 1024, 3000, 5, UpdateFeedTest::open, rule, "refused");
            yes(eng.ok(), "engine DLL round trip with 302 redirects and a published checksum passes: " + eng.why);
            is(new String(eng.dll, StandardCharsets.UTF_8), dllText, "the received DLL bytes are returned");
            is(eng.size, (long) dllBytes.length);
            is(eng.sha256, dllHex, "the SHA-256 is computed locally");
            yes(eng.shaListed && eng.shaMatched, "the published checksum (through its own 302, upper case) matched");
            is(String.join(",", s.seen), "/safe/engine/frame-interpolation.dll,/safe/engine/out.bin,/safe/engine/frame-interpolation.dll.sha256,/safe/engine/sha.out",
                    "the DLL and checksum redirects were each followed once");

            // no checksum published: the .sha256 URL answers 404 -> accepted with the locally computed digest
            s.on("/safe/engine/nosha.dll", 200, null, dllText);
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/nosha.dll", base + "/safe/engine/nosha.dll.sha256", 1024, 3000, 5, UpdateFeedTest::open, rule, "refused");
            yes(eng.ok(), "a 404 checksum means none published and the DLL is accepted: " + eng.why);
            no(eng.shaListed, "no checksum was listed");
            is(eng.sha256, dllHex, "the local SHA-256 is still recorded");
            is(eng.size, (long) dllBytes.length);

            // published checksum differs -> refused, no bytes handed back
            s.on("/safe/engine/mismatch.dll", 200, null, dllText);
            s.on("/safe/engine/mismatch.dll.sha256", 200, null, "00".repeat(32) + "  frame-interpolation.dll\n");
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/mismatch.dll", base + "/safe/engine/mismatch.dll.sha256", 1024, 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(eng.ok(), "a different published checksum refuses the engine");
            is(eng.why, "sha256 mismatch");
            yes(eng.dll == null, "no bytes are handed back on a checksum mismatch");
            yes(eng.shaListed && !eng.shaMatched, "the mismatch is recorded");
            is(eng.sha256, dllHex);

            // checksum answers 200 without a digest, or 500 -> refused as "checksum"
            s.on("/safe/engine/badsha.dll", 200, null, dllText);
            s.on("/safe/engine/badsha.dll.sha256", 200, null, "not a digest\n");
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/badsha.dll", base + "/safe/engine/badsha.dll.sha256", 1024, 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(eng.ok(), "a checksum reply without a 64-hex token refuses the engine");
            is(eng.why, "checksum");
            s.on("/safe/engine/errsha.dll", 200, null, dllText);
            s.on("/safe/engine/errsha.dll.sha256", 500, null, dllHex);
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/errsha.dll", base + "/safe/engine/errsha.dll.sha256", 1024, 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(eng.ok(), "a 500 checksum reply refuses the engine");
            is(eng.why, "checksum");

            // DLL 404, size caps, empty URL, redirect loop, and the real rule refusing before connecting
            s.on("/safe/engine/missing.dll", 404, null, "no");
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/missing.dll", null, 1024, 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(eng.ok(), "a 404 DLL is a failed download");
            is(eng.why, "HTTP 404");
            s.on("/safe/engine/big.dll", 200, null, "0123456789abcdefghij");
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/big.dll", null, 10, 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(eng.ok(), "a DLL larger than the cap is refused");
            is(eng.why, "too large: 20", "the declared Content-Length over the cap is reported");
            yes(eng.dll == null, "no bytes are kept over the cap");
            is(UpdateFeed.fetchEngine(base + dllPath, null, 0, 3000, 5, UpdateFeedTest::open, rule, "refused").why, "url", "maxBytes 0 is refused");
            is(UpdateFeed.fetchEngine(null, null, 1024, 3000, 5, UpdateFeedTest::open, rule, "refused").why, "url", "a null DLL URL is refused");
            is(UpdateFeed.fetchEngine("", null, 1024, 3000, 5, UpdateFeedTest::open, rule, "refused").why, "url", "an empty DLL URL is refused");
            s.on("/safe/engine/loop", 302, "/safe/engine/loop", null);
            is(UpdateFeed.fetchEngine(base + "/safe/engine/loop", null, 1024, 3000, 2, UpdateFeedTest::open, rule, "refused").why, "IOException: redirect-loop",
                    "a redirect loop runs out of hops honestly");
            s.seen.clear();
            eng = UpdateFeed.fetchEngine(base + dllPath, base + shaPath, 1024, 3000, 5, UpdateFeedTest::open, REAL_DOWNLOAD, "download-url");
            no(eng.ok(), "the real download rule refuses the local engine URL");
            is(eng.why, "IOException: download-url", "the refusal reason names download-url");
            is(s.seen.size(), 0, "no connection was made for the refused engine URL");

            // 10) v0.4.4: fetchShaOrNull — null only on 404, "" on any other failure
            is(UpdateFeed.fetchShaOrNull(base + shaPath, 3000, 5, UpdateFeedTest::open, rule, "refused"), dllHex, "valid checksum returns the digest");
            s.on("/safe/sha/f404.sha256", 404, null, dllHex);
            is(UpdateFeed.fetchShaOrNull(base + "/safe/sha/f404.sha256", 3000, 5, UpdateFeedTest::open, rule, "refused"), null, "HTTP 404 means no checksum published");
            s.on("/safe/sha/f500.sha256", 500, null, dllHex);
            is(UpdateFeed.fetchShaOrNull(base + "/safe/sha/f500.sha256", 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "HTTP 500 is a checksum failure");
            s.on("/safe/sha/garbage.sha256", 200, null, "nothing here");
            is(UpdateFeed.fetchShaOrNull(base + "/safe/sha/garbage.sha256", 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "a 200 without a digest is a failure");
            is(UpdateFeed.fetchShaOrNull("", 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "an empty URL is a failure, not 404");
            is(UpdateFeed.fetchShaOrNull(null, 3000, 5, UpdateFeedTest::open, rule, "refused"), "", "a null URL is a failure, not 404");
        }
        System.out.println("update feed ok (" + checks + " checks)");
    }
}
