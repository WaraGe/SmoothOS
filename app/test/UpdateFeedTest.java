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
        final boolean chunked;  // v0.4.5: Transfer-Encoding: chunked, no Content-Length
        final int declared;     // v0.4.5: -1 = body length; >= 0 = a (possibly wrong) Content-Length
        final int slowGapMs;    // v0.5.4: pause in the middle of the body (or before the headers)
        final int splitAt;      // v0.5.4: bytes sent before the pause
        final boolean slowHeaders;  // v0.5.4: pause before the status line (a server that never answers quickly)

        Resp(int code, String location, String body) {
            this(code, location, body, false, -1);
        }

        Resp(int code, String location, String body, boolean chunked, int declared) {
            this(code, location, body, chunked, declared, 0, 0, false);
        }

        Resp(int code, String location, String body, int slowGapMs, int splitAt, boolean slowHeaders) {
            this(code, location, body, false, -1, slowGapMs, splitAt, slowHeaders);
        }

        private Resp(int code, String location, String body, boolean chunked, int declared, int slowGapMs, int splitAt,
                boolean slowHeaders) {
            this.code = code;
            this.location = location;
            this.body = body;
            this.chunked = chunked;
            this.declared = declared;
            this.slowGapMs = slowGapMs;
            this.splitAt = splitAt;
            this.slowHeaders = slowHeaders;
        }
    }

    /** One-thread HTTP/1.1 fake server: answers one request per connection then closes. */
    private static final class FakeServer implements Closeable {
        final ServerSocket ss;
        final Map<String, Resp> routes = new HashMap<>();
        final Map<String, java.util.Deque<Resp>> seq = new HashMap<>();  // v0.4.5: one answer per call, the last repeats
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

        /** v0.4.5: a chunked reply (no Content-Length) — the caller's maxBytes bound must stop a streamed body. */
        FakeServer onChunked(String path, int code, String body) {
            routes.put(path, new Resp(code, null, body, true, -1));
            return this;
        }

        /** v0.4.5: a reply whose Content-Length header is `declared` (not the body length) — short-body test. */
        FakeServer onDeclared(String path, int code, String body, int declared) {
            routes.put(path, new Resp(code, null, body, false, declared));
            return this;
        }

        /** v0.4.5: successive replies for one path; the last reply repeats after the queue runs out. */
        FakeServer onSeq(String path, Resp... replies) {
            seq.put(path, new java.util.ArrayDeque<>(java.util.Arrays.asList(replies)));
            return this;
        }

        /** v0.5.4: a slow body — headers, the first `splitAt` body bytes, a pause of `gapMs`, then the rest. */
        FakeServer onSlow(String path, int code, String body, int splitAt, int gapMs) {
            routes.put(path, new Resp(code, null, body, gapMs, splitAt, false));
            return this;
        }

        /** v0.5.4: a slow server — the request is read and recorded, then it stays silent for `gapMs` before the status line. */
        FakeServer onSlowHeaders(String path, int code, String body, int gapMs) {
            routes.put(path, new Resp(code, null, body, gapMs, 0, true));
            return this;
        }

        static Resp reply(int code, String body) {
            return new Resp(code, null, body);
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
                    Resp r;
                    final java.util.Deque<Resp> dq = seq.get(path);
                    if (dq != null) {
                        synchronized (dq) {
                            r = dq.size() > 1 ? dq.pollFirst() : dq.peekFirst();
                        }
                    } else {
                        r = routes.get(path);
                    }
                    if (r == null) r = new Resp(404, null, "not found");
                    final StringBuilder out = new StringBuilder();
                    out.append("HTTP/1.1 ").append(r.code).append(" X\r\n");
                    if (r.location != null) out.append("Location: ").append(r.location).append("\r\n");
                    final byte[] body = r.body == null ? new byte[0] : r.body.getBytes(StandardCharsets.UTF_8);
                    if (r.chunked) out.append("Transfer-Encoding: chunked\r\n");
                    else out.append("Content-Length: ").append(r.declared >= 0 ? r.declared : body.length).append("\r\n");
                    out.append("Connection: close\r\n\r\n");
                    if (r.slowHeaders && r.slowGapMs > 0) {
                        try {
                            Thread.sleep(r.slowGapMs);  // v0.5.4: a server that answers late
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                    final OutputStream os = s.getOutputStream();
                    os.write(out.toString().getBytes(StandardCharsets.ISO_8859_1));
                    if (r.chunked && body.length > 0) {
                        os.write((Integer.toHexString(body.length) + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
                        os.write(body);
                        os.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                    } else if (!r.slowHeaders && r.slowGapMs > 0) {
                        final int cut = Math.max(0, Math.min(body.length, r.splitAt));
                        os.write(body, 0, cut);
                        os.flush();
                        try {
                            Thread.sleep(r.slowGapMs);  // v0.5.4: a slow drip / long pause in the middle of the body
                        } catch (InterruptedException ignored) {
                            break;
                        }
                        os.write(body, cut, body.length - cut);
                    } else {
                        os.write(body);
                    }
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


    /** v0.4.6: a filesystem over a real temp directory with failure injection and a simulated symlink escape. */
    private static final class FakeFs implements UpdateFeed.Fs {
        final java.io.File dir;
        final java.util.Set<String> failMoves = new java.util.HashSet<>();    // "fromName>toName"
        final java.util.Set<String> failDeletes = new java.util.HashSet<>();  // fileName
        final java.util.Map<String, String> outside = new java.util.HashMap<>();  // fileName -> canonical path outside dir
        int moves, deletes;

        FakeFs(java.nio.file.Path root) {
            dir = root.toFile();
        }

        java.io.File file(String name) {
            return new java.io.File(dir, name);
        }

        void write(String name, String text) throws IOException {
            java.nio.file.Files.write(file(name).toPath(), text.getBytes(StandardCharsets.UTF_8));
        }

        String read(String name) throws IOException {
            return new String(java.nio.file.Files.readAllBytes(file(name).toPath()), StandardCharsets.UTF_8);
        }

        boolean has(String name) {
            return file(name).isFile();
        }

        @Override public boolean isFile(java.io.File f) {
            return f != null && f.isFile();
        }

        @Override public long length(java.io.File f) {
            return f == null ? 0L : f.length();
        }

        @Override public String sha256(java.io.File f) {
            return UpdateFeed.sha256File(f);
        }

        @Override public void mkdirs(java.io.File d) {
            if (d != null) d.mkdirs();
        }

        @Override public void move(java.io.File from, java.io.File to) throws IOException {
            ++moves;
            if (failMoves.contains(from.getName() + ">" + to.getName()))
                throw new IOException("EXDEV " + from.getName() + ">" + to.getName());
            java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }

        @Override public boolean delete(java.io.File f) {
            ++deletes;
            if (f == null) return true;
            if (failDeletes.contains(f.getName()) && f.isFile()) return false;
            return f.delete();
        }

        @Override public String[] list(java.io.File d) {
            return d == null ? null : d.list();
        }

        @Override public String canonical(java.io.File f) throws IOException {
            if (f == null) throw new IOException("null");
            final String name = f.getName();
            if (!f.equals(dir) && outside.containsKey(name)) return outside.get(name);
            return f.getCanonicalPath();
        }
    }

    /** v0.4.6: deletes a whole temp tree (files only in these tests). */
    private static void deleteTree(java.nio.file.Path root) throws IOException {
        if (root == null || !java.nio.file.Files.exists(root)) return;
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(root)) {
            final java.util.List<java.nio.file.Path> paths = new ArrayList<>();
            walk.forEach(paths::add);
            Collections.reverse(paths);
            for (java.nio.file.Path p : paths) java.nio.file.Files.deleteIfExists(p);
        }
    }

    /** v0.4.6: one isolated fake cache directory. */
    private static final class Rig implements Closeable {
        final java.nio.file.Path root;
        final FakeFs fs;

        Rig() throws IOException {
            root = java.nio.file.Files.createTempDirectory("smoothos-prep-");
            fs = new FakeFs(root);
        }

        java.io.File dir() {
            return root.toFile();
        }

        @Override public void close() throws IOException {
            deleteTree(root);
        }
    }

    private static final String VER46 = "0.4.6";
    private static final String APK46 = UpdateFeed.apkName(VER46);
    private static final String PREV46 = UpdateFeed.prevName(VER46);
    private static final String PART46 = UpdateFeed.partName(VER46);

    /**
     * v0.5.3: a 253-byte minimal APK (stored ZIP: PK\3\4 magic, non-empty AndroidManifest.xml and classes.dex) whose
     * every byte is < 0x80, so it round-trips through UTF-8 as a String like the older text fixtures did.
     */
    private static final String ASCII_APK = hexText(
            "504b030414000000000000002100385f430e0a0000000a00000013000000416e64726f69644d616e69666573742e786d6c"
            + "4d414e49464553542122504b0304140000000000000021007d121a6e09000000090000000b000000636c61737365732e646578"
            + "44455844415441212c504b0102140014000000000000002100385f430e0a0000000a000000130000000000000000000000000000000000416e64726f69644d616e69666573742e786d6c504b01021400140000000000000021007d121a6e09000000090000000b000000000000000000000000003b000000636c61737365732e646578504b050600000000020002007a0000006d0000000000");

    /** v0.5.3: two hex digits per char (all bytes < 0x80) back into a String. */
    private static String hexText(String hex) {
        final StringBuilder b = new StringBuilder(hex.length() / 2);
        for (int i = 0; i + 1 < hex.length(); i += 2) b.append((char) Integer.parseInt(hex.substring(i, i + 2), 16));
        return b.toString();
    }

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
            final String altSha = releaseJson("v0.4.3", apkUrl, shaUrl, "SmoothOS-0.4.3.sha256", 1000L, "짧은 노트", "https://evil.example/x");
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
            // v0.4.8: only the canonical lower-case v<version> release tag is accepted (the same rule as the asset URL)
            is(UpdateFeed.parse(releaseJson("0.4.3", apkUrl, shaUrl, "SmoothOS-0.4.3.apk.sha256", 1000L, "x", "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3")).why,
                    "tag", "a bare-version release tag (0.4.3) is refused");
            is(UpdateFeed.parse(releaseJson("V0.4.3", apkUrl, shaUrl, "SmoothOS-0.4.3.apk.sha256", 1000L, "x", "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3")).why,
                    "tag", "an uppercase V release tag is refused");
            is(UpdateFeed.parse(releaseJson("v0.4.3 ", apkUrl, shaUrl, "SmoothOS-0.4.3.apk.sha256", 1000L, "x", "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.3")).why,
                    "tag", "a release tag with a trailing space is refused");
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

            // 6) parseSha256 direct cases — v0.4.9 (PadCTS v1.3.9 · PadRemote v0.1.26 · PadFont v1.3.7 cross-patch):
            // strict line parser: only a line that starts with the 64-hex digest and ends, or is followed by a space,
            // tab or '*' may carry a digest; two different digests, a hash embedded elsewhere in a line or in a file
            // name, and a 65-hex run all reject the whole file. Before, the first whole 64-hex token anywhere won.
            is(UpdateFeed.parseSha256(shaHex), shaHex, "a bare 64-hex digest parses");
            is(UpdateFeed.parseSha256(shaHex + "\n"), shaHex, "a trailing newline is fine");
            is(UpdateFeed.parseSha256(shaHex.toUpperCase(java.util.Locale.ROOT) + "  SmoothOS-0.4.3.apk\n"), shaHex,
                    "uppercase is lower-cased and the standard '<hex>  <file>' line parses");
            is(UpdateFeed.parseSha256(shaHex + " *SmoothOS-0.4.3.apk"), shaHex, "the '<hex> *<file>' binary form parses");
            is(UpdateFeed.parseSha256(shaHex + "\tSmoothOS-0.4.3.apk"), shaHex, "a tab separator parses");
            is(UpdateFeed.parseSha256("  " + shaHex + "  file.apk  "), shaHex, "leading/trailing blanks around the line are trimmed");
            is(UpdateFeed.parseSha256("\uFEFF" + shaHex + "  file.apk\r\n"), shaHex, "a BOM and CRLF are handled");
            is(UpdateFeed.parseSha256(shaHex + "\r" + shaHex + "  b.apk"), shaHex, "CR-only line breaks split the lines");
            is(UpdateFeed.parseSha256(shaHex + "\u2028" + shaHex + " b.apk"), shaHex, "U+2028 is a line break");
            is(UpdateFeed.parseSha256(shaHex + "\u2029" + shaHex + " b.apk"), shaHex, "U+2029 is a line break");
            is(UpdateFeed.parseSha256(shaHex + "\n\n" + shaHex + "  other.apk\n"), shaHex,
                    "the same digest on two lines (and blank lines) is accepted once");
            is(UpdateFeed.parseSha256(shaHex + "  a.apk\n" + "f".repeat(64) + "  b.apk\n"), "",
                    "two different digests reject the whole file");
            is(UpdateFeed.parseSha256(shaHex + "  a.apk\n" + "f".repeat(64)), "",
                    "a second, different bare digest rejects the whole file");
            is(UpdateFeed.parseSha256("x " + shaHex + " y"), "", "a digest not at the start of a line is refused");
            is(UpdateFeed.parseSha256("first " + "ab".repeat(32) + " second " + shaHex), "",
                    "a line holding two other digests is refused (no first-token pick)");
            is(UpdateFeed.parseSha256("SmoothOS-" + shaHex + ".apk"), "", "a hash embedded in a file name is refused");
            is(UpdateFeed.parseSha256(shaHex + "  SmoothOS-" + shaHex + ".apk"), "",
                    "another 64-hex run inside the file name part is refused");
            is(UpdateFeed.parseSha256("a" + shaHex), "", "a hex letter attached before refuses the run");
            is(UpdateFeed.parseSha256(shaHex + "a"), "", "a 65-hex run (a hex letter attached after) is refused");
            is(UpdateFeed.parseSha256(shaHex + "a  file.apk"), "", "a 65-hex run with a file name is refused");
            is(UpdateFeed.parseSha256(shaHex + "_x  file.apk"), "", "an underscore after the digest is no separator");
            is(UpdateFeed.parseSha256(shaHex + "\uac00  file.apk"), "", "a non-ASCII character after the digest is no separator");
            is(UpdateFeed.parseSha256(shaHex + "-file.apk"), "", "a hyphen after the digest is no separator");
            is(UpdateFeed.parseSha256("g" + shaHex + "  file.apk"), "", "a non-hex word letter attached before refuses the line");
            is(UpdateFeed.parseSha256("garbage\n" + shaHex + "  file.apk"), shaHex, "a plain non-hash line is ignored, the valid line still parses");
            is(UpdateFeed.parseSha256("no digest here\n" + shaHex + "  a.apk"), shaHex, "a comment line without any hash is ignored");
            is(UpdateFeed.parseSha256("note " + shaHex + "\n" + shaHex + "  a.apk"), "", "a malformed hash line anywhere rejects the whole file");
            is(UpdateFeed.parseSha256("not a digest\n"), "", "a non-digest checksum file is empty");
            is(UpdateFeed.parseSha256(""), "");
            is(UpdateFeed.parseSha256(null), "");
            is(UpdateFeed.parseSha256("no digest here"), "");
            // fetchShaResult: the same strict parser plus the failure reason the download classifier uses
            final UpdateFeed.Sha okSha = UpdateFeed.fetchShaResult(base + "/safe/sha/out", 3000, 5, UpdateFeedTest::open, rule, "refused");
            yes(okSha.ok(), "fetchShaResult reports ok for a valid checksum asset");
            is(okSha.digest, shaHex);
            is(okSha.why, "", "no failure reason on success");
            final UpdateFeed.Sha sha404 = UpdateFeed.fetchShaResult(base + "/safe/sha/404", 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(sha404.ok(), "a 404 checksum reply is not ok");
            is(sha404.why, "HTTP 404", "a 404 checksum reply keeps its HTTP status");
            is(sha404.digest, "");
            s.on("/safe/sha/403", 403, null, "rate limited");
            is(UpdateFeed.fetchShaResult(base + "/safe/sha/403", 3000, 5, UpdateFeedTest::open, rule, "refused").why, "HTTP 403",
                    "a 403 checksum reply keeps HTTP 403");
            final UpdateFeed.Sha shaBad = UpdateFeed.fetchShaResult(base + "/safe/sha/bad", 3000, 5, UpdateFeedTest::open, rule, "refused");
            is(shaBad.why, "sha-asset:len65", "v0.5.7 a 200 checksum reply with a 65-hex run is a damaged asset (sha-asset:len65)");
            is(shaBad.digest, "");
            is(UpdateFeed.fetchShaResult("", 3000, 5, UpdateFeedTest::open, rule, "refused").why, "no-sha-url",
                    "an empty checksum URL says no-sha-url");
            is(UpdateFeed.fetchShaResult(null, 3000, 5, UpdateFeedTest::open, rule, "refused").why, "no-sha-url",
                    "a null checksum URL says no-sha-url");
            final UpdateFeed.Sha shaRefused = UpdateFeed.fetchShaResult(base + "/safe/sha/sha256", 3000, 5, UpdateFeedTest::open, REAL_DOWNLOAD, "download-url");
            is(shaRefused.why, "IOException: download-url", "a refused checksum URL keeps the refusal reason");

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

            // 11) v0.4.5: a chunked engine stream without a declared Content-Length stops at maxBytes
            s.onChunked("/safe/engine/chunked-big.dll", 200, "0123456789A");  // 11 bytes, max 10
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/chunked-big.dll", null, 10, 3000, 5, UpdateFeedTest::open, rule, "refused");
            no(eng.ok(), "a chunked engine stream without Content-Length is refused once it passes maxBytes");
            is(eng.why, "too large", "the over-cap chunked stream reports too large");
            yes(eng.dll == null, "no bytes are kept from the over-cap chunked stream");
            s.onChunked("/safe/engine/chunked-fit.dll", 200, "0123456789");  // exactly 10 bytes
            eng = UpdateFeed.fetchEngine(base + "/safe/engine/chunked-fit.dll", null, 10, 3000, 5, UpdateFeedTest::open, rule, "refused");
            yes(eng.ok(), "a chunked engine stream of exactly maxBytes is accepted: " + eng.why);
            is(eng.size, 10L, "the chunked body length is recorded");
            is(new String(eng.dll, StandardCharsets.UTF_8), "0123456789");
            is(UpdateFeed.fetchEngine(base + "/safe/engine/chunked-big.dll", null, 0, 3000, 5, UpdateFeedTest::open, rule, "refused").why, "url");

            // 12) v0.4.5: UpdateFeed.downloadApk / downloadWithRetries (the real Update.install path) on the local server
            final java.nio.file.Path tmpDir = java.nio.file.Files.createTempDirectory("smoothos-apk-");
            final java.io.File part = tmpDir.resolve("SmoothOS-9.9.9.apk.part").toFile();
            final java.io.File dl = new java.io.File(part.getPath() + ".dl");
            final String apkText = ASCII_APK;
            final byte[] apkBytes = apkText.getBytes(StandardCharsets.UTF_8);
            final String apkHex = UpdateFeed.sha256Hex(apkBytes);
            final List<String> progressSeen = new ArrayList<>();
            s.on("/safe/apk/good.apk", 200, null, apkText);
            UpdateFeed.Download got = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", part, 1024, apkHex, 3000, 5,
                    UpdateFeedTest::open, rule, "refused", (pct, at) -> progressSeen.add(pct + "@" + at));
            yes(got.ok, "a 200 APK download with a matching checksum succeeds: " + got.why);
            is(got.bytes, (long) apkBytes.length, "the downloaded byte count is returned");
            yes(part.isFile() && !dl.exists(), "the part file is in place and the .dl temp is gone");
            is(new String(java.nio.file.Files.readAllBytes(part.toPath()), StandardCharsets.UTF_8), apkText);
            yes(!progressSeen.isEmpty() && progressSeen.get(progressSeen.size() - 1).equals("99@1"), "progress reaches 99% on try 1: " + progressSeen);

            // a 302 redirect to the asset is followed inside the download
            part.delete();
            progressSeen.clear();
            s.on("/safe/apk/redir.apk", 302, "/safe/apk/good.apk", null);
            got = UpdateFeed.downloadApk(base + "/safe/apk/redir.apk", part, 1024, apkHex, 3000, 5, UpdateFeedTest::open, rule, "refused", null);
            yes(got.ok && part.isFile() && !dl.exists(), "a redirected APK download lands as the part file: " + got.why);

            // wrong checksum -> refused, no part created, no .dl left
            part.delete();
            got = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", part, 1024, "00".repeat(32), 3000, 5, UpdateFeedTest::open, rule, "refused", null);
            no(got.ok, "a checksum mismatch refuses the APK download");
            is(got.why, "sha256 mismatch");
            no(part.exists() || dl.exists(), "a checksum mismatch leaves neither the part file nor the .dl temp");

            // 404, declared length over the cap, chunked body over the cap
            s.on("/safe/apk/missing.apk", 404, null, "no");
            is(UpdateFeed.downloadApk(base + "/safe/apk/missing.apk", part, 1024, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null).why, "HTTP 404");
            s.onDeclared("/safe/apk/long.apk", 200, apkText, 5000);
            is(UpdateFeed.downloadApk(base + "/safe/apk/long.apk", part, 1024, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null).why,
                    "too large: 5000", "a declared Content-Length over maxBytes is refused before reading");
            s.onChunked("/safe/apk/chunkbig.apk", 200, apkText);
            got = UpdateFeed.downloadApk(base + "/safe/apk/chunkbig.apk", part, 10, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null);
            no(got.ok, "a chunked APK body over maxBytes is refused");
            is(got.why, "too large");
            no(part.exists() || dl.exists(), "an over-cap chunked download leaves no partial file");
            // a body shorter than its declared Content-Length is refused and cleaned up
            s.onDeclared("/safe/apk/short.apk", 200, apkText, apkBytes.length + 50);
            got = UpdateFeed.downloadApk(base + "/safe/apk/short.apk", part, 1024, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null);
            no(got.ok, "a short body is refused");
            yes(got.why.startsWith("short ") || got.why.startsWith("IOException"), "the short body names the length mismatch: " + got.why);
            no(part.exists() || dl.exists(), "a short download leaves no partial file");

            // the real download rule refuses the local host before connecting (0 requests)
            s.seen.clear();
            got = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", part, 1024, null, 3000, 5, UpdateFeedTest::open, REAL_DOWNLOAD, "download-url", null);
            no(got.ok, "the real download rule refuses the local APK URL");
            is(got.why, "IOException: download-url");
            is(s.seen.size(), 0, "no connection was made for the refused APK URL");

            // retries: 500, 500, 200 -> succeeds on try 3 with 800 / 1600 ms pauses
            final List<String> pauses = new ArrayList<>();
            final List<String> retryReasons = new ArrayList<>();
            progressSeen.clear();
            s.onSeq("/safe/apk/flaky.apk", FakeServer.reply(500, "boom1"), FakeServer.reply(500, "boom2"), FakeServer.reply(200, apkText));
            got = UpdateFeed.downloadWithRetries(base + "/safe/apk/flaky.apk", part, 1024, apkHex, 3, 3000, 5, UpdateFeedTest::open, rule, "refused",
                    (pct, at) -> progressSeen.add(pct + "@" + at), (att, why, pause) -> retryReasons.add(att + ":" + why + ":" + pause),
                    ms -> pauses.add(String.valueOf(ms)));
            yes(got.ok && got.attempts == 3, "two failures then a 200 succeeds on try 3 (attempts=" + got.attempts + ")");
            is(String.join(",", pauses), "800,1600", "the growing pauses are 800 ms then 1600 ms");
            is(String.join(",", retryReasons), "1:HTTP 500:800,2:HTTP 500:1600", "each failed try reports its attempt, reason and pause");
            yes(part.isFile() && !dl.exists(), "the retried download leaves only the part file");
            yes(progressSeen.contains("99@3"), "progress carries the try number of the successful try: " + progressSeen);

            // all tries fail -> the last reason stays, and no .part/.dl file survives
            part.delete();
            s.onSeq("/safe/apk/always500.apk", FakeServer.reply(500, "x"));
            got = UpdateFeed.downloadWithRetries(base + "/safe/apk/always500.apk", part, 1024, null, 3, 3000, 5, UpdateFeedTest::open, rule, "refused", null, null, null);
            no(got.ok, "all three tries failing fails the download");
            is(got.attempts, 3);
            is(got.why, "HTTP 500", "the last failure reason is kept");
            no(part.exists() || dl.exists(), "no .part or .dl file survives a failed download");
            // a part file left from an earlier run is removed when every try fails too
            java.nio.file.Files.write(part.toPath(), apkBytes);
            got = UpdateFeed.downloadWithRetries(base + "/safe/apk/always500.apk", part, 1024, null, 2, 3000, 5, UpdateFeedTest::open, rule, "refused", null, null, null);
            no(got.ok || part.exists(), "a stale part file is deleted when the retries all fail");

            // interrupted before the next pause stops cleanly as "interrupted" (no pause callback needed)
            got = UpdateFeed.downloadWithRetries(base + "/safe/apk/always500.apk", part, 1024, null, 3, 3000, 5, UpdateFeedTest::open, rule, "refused", null, null,
                    ms -> { throw new InterruptedException("stop"); });
            no(got.ok, "an interrupted retry stops");
            is(got.why, "interrupted");
            is(got.attempts, 1);
            no(part.exists() || dl.exists(), "an interrupted download leaves no file");
            yes(Thread.currentThread().isInterrupted(), "v0.5.3: the interrupted try keeps the flag set for the worker's finally to clear");
            Thread.interrupted();  // the fixture runs on the test thread; clear what the interrupted try set

            // invalid arguments
            is(UpdateFeed.downloadApk(base + "/safe/apk/good.apk", part, 0, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null).why, "url", "maxBytes 0 is refused");
            is(UpdateFeed.downloadApk(base + "/safe/apk/good.apk", null, 1024, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null).why, "url", "a null part file is refused");

            // 13) v0.4.6: UpdateFeed.prepareApk / cleanup / commitDownloaded over FakeFs + the local fake server
            final String apk46Text = ASCII_APK;
            final String apk46Hex = UpdateFeed.sha256Hex(apk46Text.getBytes(StandardCharsets.UTF_8));
            s.on("/safe/prep/SmoothOS-0.4.6.apk", 200, null, apk46Text);
            final String prepUrl = base + "/safe/prep/SmoothOS-0.4.6.apk";

            // fresh download: part -> apk, no .part/.dl/.prev left, progress and byte count returned
            try (Rig rig = new Rig()) {
                final List<String> p46 = new ArrayList<>();
                s.seen.clear();
                UpdateFeed.Prep prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", rig.fs, (pct, at) -> p46.add(pct + "@" + at), null, null);
                yes(prep.ok, "prepareApk downloads a fresh APK: " + prep.why);
                yes(!prep.reused && !prep.discarded, "a fresh download is neither reused nor discarded");
                is(prep.bytes, (long) apk46Text.length(), "prepareApk returns the byte count");
                is(prep.attempts, 1, "v0.5.0: a fresh download reports one try");
                is(rig.fs.read(APK46), apk46Text, "the APK slot holds the downloaded bytes");
                no(rig.fs.has(PART46) || rig.fs.has(PART46 + ".dl") || rig.fs.has(PREV46), "no .part/.dl/.prev file is left after a fresh download");
                yes(p46.contains("99@1"), "prepareApk passes the download progress through: " + p46);
                is(String.join(",", s.seen), "/safe/prep/SmoothOS-0.4.6.apk", "one request for a fresh cache");

                // cache reuse: the checksum matches -> no request at all, stale .part/.dl leftovers removed
                rig.fs.write(PART46, "stale-part");
                rig.fs.write(PART46 + ".dl", "stale-dl");
                s.seen.clear();
                prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", rig.fs, null, null, null);
                yes(prep.ok && prep.reused, "a cached APK whose checksum matches is reused");
                is(prep.bytes, (long) apk46Text.length(), "a reused cache reports its byte count");
                is(prep.attempts, 0, "v0.5.0: a reused cache reports zero tries");
                is(s.seen.size(), 0, "a reused cache makes no request");
                no(rig.fs.has(PART46) || rig.fs.has(PART46 + ".dl"), "stale .part/.dl leftovers are removed on reuse");
                is(rig.fs.read(APK46), apk46Text, "the reused cache stays intact");

                // no checksum published at all: an existing complete APK is reused as before (0 requests)
                rig.fs.write(APK46, apk46Text);
                s.seen.clear();
                prep = UpdateFeed.prepareApk(rig.dir(), VER46, false, "", prepUrl, 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", rig.fs, null, null, null);
                yes(prep.ok && prep.reused && s.seen.size() == 0, "without a published checksum an existing complete APK is reused");
                is(rig.fs.read(APK46), apk46Text, "the unverified cache is not rewritten");
            }

            // corrupt cache: discarded (not moved over .prev), good .prev kept, fresh download takes the slot
            try (Rig rig = new Rig()) {
                rig.fs.write(APK46, "CORRUPT-CACHE");
                rig.fs.write(PREV46, "GOOD-PREVIOUS");
                s.seen.clear();
                UpdateFeed.Prep prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", rig.fs, null, null, null);
                yes(prep.ok && prep.discarded && !prep.reused, "a cached APK with a wrong checksum is discarded and downloaded again: " + prep.why);
                is(prep.attempts, 1, "v0.5.0: the fresh download after a discard reports one try");
                is(rig.fs.read(APK46), apk46Text, "the APK slot holds the fresh download");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", "the good .prev copy is not overwritten by the corrupt cache");
                no(rig.fs.has(PART46) || rig.fs.has(PART46 + ".dl"), "no temp file survives the corrupt-cache replacement");

                // corrupt cache that cannot be deleted: refused as "cache" before any request (never touches .prev)
                rig.fs.write(APK46, "CORRUPT-CACHE");
                rig.fs.failDeletes.add(APK46);
                s.seen.clear();
                prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", rig.fs, null, null, null);
                no(prep.ok, "an undeletable corrupt cache stops the install");
                is(prep.why, "cache", "the undeletable corrupt cache is reported as cache");
                is(s.seen.size(), 0, "no download starts while the corrupt cache cannot be removed");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", ".prev stays untouched");
            }

            // argument and configuration refusals make no request
            try (Rig rig = new Rig()) {
                s.seen.clear();
                is(UpdateFeed.prepareApk(null, VER46, true, apk46Hex, prepUrl, 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null).why, "files");
                is(UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", null, null, null, null).why, "files");
                is(UpdateFeed.prepareApk(rig.dir(), "../0.4.6", true, apk46Hex, prepUrl, 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null).why, "version");
                is(UpdateFeed.prepareApk(rig.dir(), "0.4.6/..", true, apk46Hex, prepUrl, 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null).why, "version");
                is(UpdateFeed.prepareApk(rig.dir(), VER46, true, "", prepUrl, 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null).why, "checksum", "shaListed with no digest is refused");
                is(UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, "", 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null).why, "url");
                is(UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, null, 1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null).why, "url");
                is(s.seen.size(), 0, "invalid prepareApk arguments make no request");
                // a leading v in the version is normalised to the plain file name (SmoothOS-0.4.6.apk)
                final UpdateFeed.Prep vPrep = UpdateFeed.prepareApk(rig.dir(), "v0.4.6", true, apk46Hex, prepUrl, 1024, 1, 3000, 5, UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                yes(vPrep.ok, "a leading v version is accepted and normalised: " + vPrep.why);
                is(rig.fs.read(APK46), apk46Text, "the normalised version names the APK slot");
                // real download rule refuses the local host before connecting (the reused cache was removed first)
                rig.fs.file(APK46).delete();
                s.seen.clear();
                is(UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 1, 3000, 5, UpdateFeedTest::open, REAL_DOWNLOAD, "download-url", rig.fs, null, null, null).why,
                        "IOException: download-url");
                is(s.seen.size(), 0, "the real download rule refuses the local URL inside prepareApk");
            }

            // download failure: the reason is kept, the existing .prev stays, no temp file survives
            try (Rig rig = new Rig()) {
                rig.fs.write(PREV46, "KEEP-ME");
                s.on("/safe/prep/missing.apk", 404, null, "no");
                UpdateFeed.Prep prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, base + "/safe/prep/missing.apk", 1024, 1, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                no(prep.ok, "a 404 download fails prepareApk");
                is(prep.why, "HTTP 404", "the download failure reason is carried");
                is(prep.attempts, 1, "v0.5.0: a failed download on its only try reports one try");
                is(rig.fs.read(PREV46), "KEEP-ME", ".prev stays after a failed download");
                no(rig.fs.has(APK46) || rig.fs.has(PART46) || rig.fs.has(PART46 + ".dl"), "a failed prepare leaves no APK or temp file");
            }

            // retries inside prepareApk: 500 then 200 succeeds on try 2 with the 800 ms pause
            try (Rig rig = new Rig()) {
                final List<String> pauses46 = new ArrayList<>();
                final List<String> retry46 = new ArrayList<>();
                s.onSeq("/safe/prep/flaky.apk", FakeServer.reply(500, "x"), FakeServer.reply(200, apk46Text));
                UpdateFeed.Prep prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, base + "/safe/prep/flaky.apk", 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, (pct, at) -> { }, (att, why, pause) -> retry46.add(att + ":" + why + ":" + pause),
                        ms -> pauses46.add(String.valueOf(ms)));
                yes(prep.ok, "a retried download inside prepareApk succeeds: " + prep.why);
                is(String.join(",", pauses46), "800", "the first retry pauses 800 ms");
                is(String.join(",", retry46), "1:HTTP 500:800", "the retry callback reports the failed try and reason");
                is(prep.attempts, 2, "v0.5.0: a retried download that succeeded on try 2 reports two tries");
                is(rig.fs.read(APK46), apk46Text, "the retried bytes land in the APK slot");
            }

            // v0.5.0: every try fails inside prepareApk -> attempts counts the last try (3), .part/.dl cleaned
            try (Rig rig = new Rig()) {
                final List<String> pauses50 = new ArrayList<>();
                s.onSeq("/safe/prep/always500.apk", FakeServer.reply(500, "x"));
                UpdateFeed.Prep prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, base + "/safe/prep/always500.apk", 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, ms -> pauses50.add(String.valueOf(ms)));
                no(prep.ok, "all tries failing fails prepareApk");
                is(prep.why, "HTTP 500");
                is(prep.attempts, 3, "v0.5.0: a failed download reports all three tries");
                is(String.join(",", pauses50), "800,1600", "the pauses are 800 ms and 1600 ms before the last try");
                no(rig.fs.has(APK46) || rig.fs.has(PART46) || rig.fs.has(PART46 + ".dl"), "no APK or temp file survives the failed retries");
            }

            // commit failure: part deleted, nothing left over; direct commit keeps .prev and restores it on a failed final move
            try (Rig rig = new Rig()) {
                rig.fs.failMoves.add(PART46 + ">" + APK46);
                UpdateFeed.Prep prep = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 1, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                no(prep.ok, "a failed final move fails prepareApk");
                yes(prep.why.contains("EXDEV"), "the move failure reason is reported: " + prep.why);
                no(rig.fs.has(APK46) || rig.fs.has(PART46) || rig.fs.has(PART46 + ".dl"), "a failed commit deletes the .part and .dl files");
            }
            try (Rig rig = new Rig()) {
                // no existing APK: part simply becomes the APK
                rig.fs.write(PART46, "NEW");
                is(UpdateFeed.commitDownloaded(rig.fs, rig.fs.file(PART46), rig.fs.file(APK46), rig.fs.file(PREV46)), "", "commit without an existing APK succeeds");
                is(rig.fs.read(APK46), "NEW", "the part file becomes the APK");
                no(rig.fs.has(PART46) || rig.fs.has(PREV46), "no .part/.prev after a plain commit");

                // an existing APK is kept as .prev before the new one is moved in
                rig.fs.write(APK46, "OLD");
                rig.fs.write(PART46, "NEW2");
                is(UpdateFeed.commitDownloaded(rig.fs, rig.fs.file(PART46), rig.fs.file(APK46), rig.fs.file(PREV46)), "", "commit over an existing APK succeeds");
                is(rig.fs.read(APK46), "NEW2", "the new download takes the APK slot");
                is(rig.fs.read(PREV46), "OLD", "the previous APK is kept as .prev");

                // final move fails: .prev is restored into the APK slot
                rig.fs.write(APK46, "OLD3");
                rig.fs.write(PART46, "NEW3");
                rig.fs.failMoves.add(PART46 + ">" + APK46);
                final String failed = UpdateFeed.commitDownloaded(rig.fs, rig.fs.file(PART46), rig.fs.file(APK46), rig.fs.file(PREV46));
                yes(!failed.isEmpty() && failed.contains("EXDEV"), "a failed final move returns its reason: " + failed);
                is(rig.fs.read(APK46), "OLD3", "the previous APK is restored into the APK slot after a failed final move");
                no(rig.fs.has(PREV46), ".prev was moved back as the restored APK");
                yes(rig.fs.has(PART46), "the caller still holds the .part file when commit fails");

                // final move and restore both fail: no APK slot, .prev stays for the next attempt
                rig.fs.write(APK46, "OLD4");
                rig.fs.write(PART46, "NEW4");
                rig.fs.failMoves.add(PREV46 + ">" + APK46);
                final String failed2 = UpdateFeed.commitDownloaded(rig.fs, rig.fs.file(PART46), rig.fs.file(APK46), rig.fs.file(PREV46));
                yes(!failed2.isEmpty(), "a failed final move and restore still reports a reason");
                no(rig.fs.has(APK46), "no APK slot is left when the restore also fails");
                is(rig.fs.read(PREV46), "OLD4", ".prev keeps the previous APK for the next attempt");

                is(UpdateFeed.commitDownloaded(null, rig.fs.file(PART46), rig.fs.file(APK46), rig.fs.file(PREV46)), "files", "a null filesystem is refused");
                is(UpdateFeed.commitDownloaded(rig.fs, null, rig.fs.file(APK46), rig.fs.file(PREV46)), "files", "a null part file is refused");
            }

            // cleanup: keeps the exact keep names, removes other versions/temp files, never follows a symlink outside
            final java.nio.file.Path clRoot = java.nio.file.Files.createTempDirectory("smoothos-clean-");
            try {
                final FakeFs cfs = new FakeFs(clRoot);
                cfs.write(APK46, "keep-apk");
                cfs.write(PREV46, "keep-prev");
                cfs.write(PART46, "keep-part");
                cfs.write(PART46 + ".dl", "keep-dl");
                cfs.write("SmoothOS-0.4.5.apk", "old-apk");
                cfs.write("SmoothOS-0.4.5.apk.prev", "old-prev");
                // v0.5.2: only this app's own temp files are cleaned — an unrelated *.part / *.dl stays
                cfs.write("SmoothOS-0.4.5.apk.part", "old-part");
                cfs.write("SmoothOS-0.4.5.apk.part.dl", "old-dl");
                cfs.write("stale.part", "unrelated-part");
                cfs.write("stale.dl", "unrelated-dl");
                cfs.write("notes.txt", "unrelated");
                cfs.write("other.apk", "unrelated-apk-name");
                // a symlink-like entry resolving outside the cache directory (must never be followed/deleted)
                final java.nio.file.Path outRoot = java.nio.file.Files.createTempDirectory("smoothos-out-");
                final java.nio.file.Path outside = outRoot.resolve("outside.apk");
                java.nio.file.Files.write(outside, "outside-data".getBytes(StandardCharsets.UTF_8));
                cfs.write("SmoothOS-evil.apk", "link-placeholder");
                cfs.outside.put("SmoothOS-evil.apk", outside.toFile().getCanonicalPath());
                // v0.5.2: a real symbolic link at a SmoothOS-* temp name is removed as the link itself (its target is
                // never touched), and a directory with an own name is skipped (never deleted as a file)
                java.nio.file.Files.createSymbolicLink(cfs.file("SmoothOS-link.apk.part").toPath(), outside);
                java.nio.file.Files.createDirectory(cfs.file("SmoothOS-dir.apk").toPath());
                final int removed = UpdateFeed.cleanup(clRoot.toFile(), cfs, APK46, PREV46, PART46, PART46 + ".dl");
                is(removed, 5, "v0.5.2 cleanup removes the four old leftovers plus the planted symlink (as the link) and skips the directory and outside-pointing entry");
                yes(cfs.has(APK46) && cfs.has(PREV46) && cfs.has(PART46) && cfs.has(PART46 + ".dl"), "cleanup keeps the exact keep names");
                yes(!cfs.has("SmoothOS-0.4.5.apk") && !cfs.has("SmoothOS-0.4.5.apk.prev") && !cfs.has("SmoothOS-0.4.5.apk.part") && !cfs.has("SmoothOS-0.4.5.apk.part.dl"), "other versions and own temp files are removed");
                yes(cfs.has("stale.part") && cfs.has("stale.dl"), "v0.5.2 audit: unrelated *.part / *.dl files are preserved");
                yes(cfs.has("notes.txt") && cfs.has("other.apk"), "unrelated files are kept");
                yes(cfs.has("SmoothOS-evil.apk"), "a regular file resolving outside the cache directory is not followed");
                yes(!java.nio.file.Files.exists(cfs.file("SmoothOS-link.apk.part").toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        && java.nio.file.Files.isRegularFile(outside), "the planted symlink is removed as the link itself, target untouched");
                yes(java.nio.file.Files.exists(cfs.file("SmoothOS-dir.apk").toPath()) && cfs.file("SmoothOS-dir.apk").isDirectory(), "v0.5.2 audit: a directory with an own name is never deleted");
                yes(java.nio.file.Files.exists(outside), "the outside file is untouched");
                is(UpdateFeed.cleanup(null, cfs, APK46), 0, "cleanup with a null dir removes nothing");
                is(UpdateFeed.cleanup(clRoot.toFile(), null, APK46), 0, "cleanup with a null filesystem removes nothing");
                // part and .dl are removed as well when they are not in the keep list
                is(UpdateFeed.cleanup(clRoot.toFile(), cfs, APK46, PREV46), 2, "stale .part and .dl go when only the APK and .prev are kept");
                no(cfs.has(PART46) || cfs.has(PART46 + ".dl"), "the .part and .dl are gone");
                deleteTree(outRoot);
            } finally {
                deleteTree(clRoot);
            }

            // 14) v0.4.6: install result line and last-check summary (UpdateHistory, six languages)
            Lang.set("ko");
            final long t46 = 1798540000000L;
            is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_PENDING, t46, "x"), "", "a pending user action is not a result");
            is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, 0L, ""), "", "a zero time is not shown");
            is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, t46, ""),
                    "설치 결과 \u00b7 설치 완료 \u00b7 " + Vrr.time(t46), "a success install result line");
            final String aborted46 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_ABORTED, t46, "");
            yes(aborted46.contains(Lang.s("s_install_aborted")) && aborted46.contains(Lang.s("s_install_result")) && aborted46.contains(Vrr.time(t46)), "a canceled install result line: " + aborted46);
            yes(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_BLOCKED, t46, "blocked by admin").contains(Lang.s("s_install_refused")), "a policy refusal is named");
            final String fail46 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, t46, "INSTALL_FAILED \u001b[31mboom\u001b[0m " + "y".repeat(200));
            yes(fail46.startsWith("설치 결과 \u00b7 설치 실패 \u00b7 " + Vrr.time(t46) + " \u2014 INSTALL_FAILED boom"), "a failure carries the sanitized reason: " + fail46);
            no(fail46.contains("\u001b") || fail46.length() > 200, "the failure reason is cleaned and clipped");
            Lang.set("en");
            yes(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, t46, "").startsWith("Install result \u00b7 Installed \u00b7 "), "the install result follows the resolved language");
            Lang.set("ko");
            is(UpdateHistory.lastSummary(0L, true, ""), "", "no last check time makes no line");
            is(UpdateHistory.lastSummary(-5L, true, ""), "", "a negative last check time makes no line");
            is(UpdateHistory.lastSummary(Vrr.RevoteBackoff.MAX_TIME_MS + 1L, true, ""), "", "an insane last check time makes no line");
            is(UpdateHistory.lastSummary(t46, true, "ignored"), "성공 \u00b7 " + Vrr.time(t46), "an ok last check line has no reason");
            final String lastFail46 = UpdateHistory.lastSummary(t46, false, "HTTP 403 (GitHub API)");
            is(lastFail46, "실패 \u00b7 " + Vrr.time(t46) + " \u2014 " + Lang.s("s_upd_reason_403"), "a failed last check line carries the classified reason");
            yes(!UpdateHistory.lastSummary(t46, false, "bad\u001b[1m").contains("\u001b"), "a dirty last error is sanitized");
            is(UpdateFeed.apkName(VER46), "SmoothOS-0.4.6.apk", "the APK cache name");
            is(PREV46, "SmoothOS-0.4.6.apk.prev", "the .prev cache name");
            is(PART46, "SmoothOS-0.4.6.apk.part", "the .part cache name");

            // 15) v0.4.7: an empty 200 reply, full-volume space detection, retry stop and the .prev policy after a failed hand()
            Lang.set("ko");
            yes(UpdateFeed.isSpace("space") && UpdateFeed.isSpace("space: 100 > 5"), "isSpace matches the space reasons");
            no(UpdateFeed.isSpace("spacecraft") || UpdateFeed.isSpace(null) || UpdateFeed.isSpace(""), "isSpace refuses other text");
            yes(UpdateFeed.noSpace(new IOException("write failed: ENOSPC (No space left on device)")), "an ENOSPC IOException is a space failure");
            yes(UpdateFeed.noSpace(new IOException("outer", new IOException("No space left on device"))), "a nested no-space cause is found");
            no(UpdateFeed.noSpace(new IOException("Permission denied")), "another IOException is not a space failure");
            no(UpdateFeed.noSpace(null), "null is not a space failure");

            // empty 200 body: never a valid APK (used to be accepted when no checksum was published)
            try (Rig rig = new Rig()) {
                s.on("/safe/prep/empty-body.apk", 200, null, "");
                final java.io.File partE = new java.io.File(rig.dir(), PART46);
                UpdateFeed.Download dE = UpdateFeed.downloadApk(base + "/safe/prep/empty-body.apk", partE, 1024, "", 3000, 5,
                        UpdateFeedTest::open, rule, "r", null);
                no(dE.ok, "a 200 with an empty body is refused");
                is(dE.why, "empty", "the empty reply reason");
                no(partE.exists() || new java.io.File(partE.getPath() + ".dl").exists(), "an empty reply leaves no part or temp file");
                dE = UpdateFeed.downloadApk(base + "/safe/prep/empty-body.apk", partE, 1024, apk46Hex, 3000, 5,
                        UpdateFeedTest::open, rule, "r", null);
                is(dE.why, "empty", "an empty body is refused as empty even when a checksum was expected");
                final UpdateFeed.Prep pE = UpdateFeed.prepareApk(rig.dir(), VER46, false, "", base + "/safe/prep/empty-body.apk", 1024, 1, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                no(pE.ok, "prepareApk fails on an empty reply");
                is(pE.why, "empty", "prepareApk carries the empty reason");
                no(rig.fs.has(APK46) || rig.fs.has(PART46), "no APK slot or part is left after an empty reply");

                // v0.4.7: a cached EMPTY file is not a complete download when no checksum is published — discarded and
                // downloaded again instead of being reused as the APK
                rig.fs.write(APK46, "");
                s.on("/safe/prep/refill.apk", 200, null, apk46Text);
                final UpdateFeed.Prep pEmptyCache = UpdateFeed.prepareApk(rig.dir(), VER46, false, "", base + "/safe/prep/refill.apk", 1024, 1, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                yes(pEmptyCache.ok && pEmptyCache.discarded && !pEmptyCache.reused, "an empty cached APK is discarded and downloaded again: " + pEmptyCache.why);
                is(rig.fs.read(APK46), apk46Text, "the fresh download fills the APK slot after an empty cache");
            }

            // free-space preflight on the declared size, and a full volume stops the retry loop after one try
            try (Rig rig = new Rig()) {
                s.on("/safe/prep/space-body.apk", 200, null, apk46Text);
                final java.io.File partS = new java.io.File(rig.dir(), PART46);
                final UpdateFeed.Space tight = dir -> 5L;
                UpdateFeed.Download dS = UpdateFeed.downloadApk(base + "/safe/prep/space-body.apk", partS, 1024, "", 3000, 5,
                        UpdateFeedTest::open, rule, "r", null, tight);
                no(dS.ok, "a declared size larger than the free space is refused");
                yes(UpdateFeed.isSpace(dS.why) && dS.why.startsWith("space: "), "the space reason names the numbers: " + dS.why);
                no(partS.exists() || new java.io.File(partS.getPath() + ".dl").exists(), "a refused preflight leaves no file");
                dS = UpdateFeed.downloadApk(base + "/safe/prep/space-body.apk", partS, 1024, "", 3000, 5,
                        UpdateFeedTest::open, rule, "r", null, dir -> -1L);
                yes(dS.ok, "an unknown free space (-1) never refuses a download: " + dS.why);
                partS.delete();
                dS = UpdateFeed.downloadApk(base + "/safe/prep/space-body.apk", partS, 1024, "", 3000, 5,
                        UpdateFeedTest::open, rule, "r", null, dir -> 1_000_000L);
                yes(dS.ok, "a free space larger than the declared size passes: " + dS.why);
                partS.delete();

                final List<String> pausesS = new ArrayList<>();
                final List<String> retriesS = new ArrayList<>();
                s.seen.clear();
                final UpdateFeed.Download dR = UpdateFeed.downloadWithRetries(base + "/safe/prep/space-body.apk", partS, 1024, "", 3, 3000, 5,
                        UpdateFeedTest::open, rule, "r", null, (att, w, p) -> retriesS.add(att + ":" + w), ms -> pausesS.add(String.valueOf(ms)), tight);
                no(dR.ok, "the retried download still fails on a full volume");
                yes(UpdateFeed.isSpace(dR.why), "the space reason is kept: " + dR.why);
                is(dR.attempts, 1, "a full volume is not retried");
                is(s.seen.size(), 1, "the server saw exactly one request on a full volume");
                is(pausesS.size() + retriesS.size(), 0, "no pause and no retry callback on a full volume");
                no(partS.exists() || new java.io.File(partS.getPath() + ".dl").exists(), "no temp file survives the space refusal");

                // prepareApk with the same tight volume: one request, .prev kept, no APK slot
                rig.fs.write(PREV46, "KEEP-SPACE");
                s.seen.clear();
                final UpdateFeed.Prep pS = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, base + "/safe/prep/space-body.apk", 1024, 3, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null, tight);
                no(pS.ok, "prepareApk fails when the cache volume has no room");
                yes(UpdateFeed.isSpace(pS.why), "prepareApk carries the space reason: " + pS.why);
                is(s.seen.size(), 1, "prepareApk does not retry on a full volume");
                is(rig.fs.read(PREV46), "KEEP-SPACE", ".prev stays when the volume is full");
                no(rig.fs.has(APK46) || rig.fs.has(PART46), "no APK slot or part after the space refusal");
            }

            // .prev policy after a failed hand(): the verified APK stays in the slot for a retry (reused, 0 requests) and
            // .prev is never moved back; only an unusable (empty / oversized) APK slot is cleared
            try (Rig rig = new Rig()) {
                rig.fs.write(APK46, apk46Text);
                rig.fs.write(PREV46, "GOOD-PREVIOUS");
                no(UpdateFeed.dropUnusableApk(rig.fs, rig.fs.file(APK46), rig.fs.file(PREV46)), "a healthy APK slot stays after a failed hand()");
                is(rig.fs.read(APK46), apk46Text, "the verified APK stays for the retry");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", ".prev stays untouched after a failed hand()");
                s.seen.clear();
                final UpdateFeed.Prep retry = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 1, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                yes(retry.ok && retry.reused, "the retry after a failed hand() reuses the verified APK without downloading");
                is(s.seen.size(), 0, "no request is made for the retry after a failed hand()");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", ".prev still holds the previous version after the retry");

                rig.fs.write(APK46, "");
                yes(UpdateFeed.dropUnusableApk(rig.fs, rig.fs.file(APK46), rig.fs.file(PREV46)), "an empty APK slot is dropped after a failed hand()");
                no(rig.fs.has(APK46), "the empty APK slot is cleared");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", ".prev is not moved back over an unusable APK slot by hand failure");
                no(UpdateFeed.dropUnusableApk(rig.fs, rig.fs.file(APK46), rig.fs.file(PREV46)), "a missing APK slot drops nothing");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", ".prev is kept when the APK slot is missing");
                no(UpdateFeed.dropUnusableApk(null, rig.fs.file(APK46), rig.fs.file(PREV46)), "a null filesystem drops nothing");
                no(UpdateFeed.dropUnusableApk(rig.fs, null, rig.fs.file(PREV46)), "a null apk drops nothing");
                final UpdateFeed.Prep afterDrop = UpdateFeed.prepareApk(rig.dir(), VER46, true, apk46Hex, prepUrl, 1024, 1, 3000, 5,
                        UpdateFeedTest::open, rule, "r", rig.fs, null, null, null);
                yes(afterDrop.ok && !afterDrop.reused, "after an unusable slot was dropped the next install downloads again and succeeds: " + afterDrop.why);
                is(rig.fs.read(APK46), apk46Text, "the fresh download fills the APK slot");
                is(rig.fs.read(PREV46), "GOOD-PREVIOUS", ".prev survived the whole sequence");
            }

            // 16) v0.4.8: digest algorithm strictness, JSON depth cap, canonical tag and the whole-chain deadline
            final String shaHex48 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
            is(UpdateFeed.parseDigest("sha256:" + shaHex48), shaHex48, "sha256:<64 hex> digest is accepted");
            is(UpdateFeed.parseDigest("SHA256:" + shaHex48.toUpperCase(java.util.Locale.ROOT)), shaHex48, "SHA256: (any case) is accepted and lower-cased");
            is(UpdateFeed.parseDigest("  sha256: " + shaHex48 + "  "), shaHex48, "surrounding blanks are trimmed");
            is(UpdateFeed.parseDigest(shaHex48), shaHex48, "a bare 64-hex digest is accepted");
            is(UpdateFeed.parseDigest(shaHex48.toUpperCase(java.util.Locale.ROOT)), shaHex48, "a bare digest is lower-cased");
            is(UpdateFeed.parseDigest("sha512:" + shaHex48 + shaHex48), "", "a sha512: digest is refused");
            is(UpdateFeed.parseDigest("sha512:" + shaHex48), "", "a short sha512: digest is never cut to 64 hex");
            is(UpdateFeed.parseDigest("md5:" + shaHex48), "", "an md5: digest is refused");
            is(UpdateFeed.parseDigest("sha1:" + shaHex48), "", "a sha1: digest is refused");
            is(UpdateFeed.parseDigest("sha256:" + shaHex48.substring(1)), "", "a 63-hex sha256 digest is refused");
            is(UpdateFeed.parseDigest("sha256:" + shaHex48 + "f"), "", "a 65-hex sha256 digest is refused");
            is(UpdateFeed.parseDigest("sha256:"), "", "an empty sha256 digest is refused");
            is(UpdateFeed.parseDigest(":" + shaHex48), "", "an empty algorithm is refused");
            is(UpdateFeed.parseDigest("sha256:" + shaHex48 + ":x"), "", "trailing text after the digest is refused");
            is(UpdateFeed.parseDigest("sha256:" + shaHex48 + " x"), "", "a space and text after the digest is refused");
            is(UpdateFeed.parseDigest("sha256:" + shaHex48 + shaHex48), "", "a 128-hex digest with sha256: is refused");
            is(UpdateFeed.parseDigest(null), "", "null digest");
            is(UpdateFeed.parseDigest(123), "", "a non-string digest is refused");
            is(UpdateFeed.parseDigest(new Object()), "", "an object digest is refused");

            // the chosen APK asset's own digest is carried (never another asset's); another algorithm is ignored
            final String apk48 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.8/SmoothOS-0.4.8.apk";
            final String page48 = "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.8";
            final String baseJson48 = releaseJson("v0.4.8", apk48, apk48 + ".sha256", "SmoothOS-0.4.8.apk.sha256", 1000L, "notes", page48);
            final String apkEntry48 = "{\"name\":\"SmoothOS-0.4.8.apk\",\"browser_download_url\":\"" + apk48 + "\",\"size\":1000}";
            yes(baseJson48.contains(apkEntry48), "the fixture carries the APK asset entry");
            final String digestJson48 = baseJson48.replace(apkEntry48,
                    "{\"name\":\"SmoothOS-0.4.8.apk\",\"browser_download_url\":\"" + apk48 + "\",\"size\":1000,\"digest\":\"sha256:" + shaHex48 + "\"}");
            UpdateFeed.Release dr48 = UpdateFeed.parse(digestJson48);
            yes(dr48.ok(), "a release with a sha256: digest parses: " + dr48.why);
            is(dr48.digestSha256, shaHex48, "the chosen APK asset's digest is carried");
            is(dr48.apkUrl, apk48, "the APK URL is unchanged by the digest");
            UpdateFeed.Release dr512 = UpdateFeed.parse(digestJson48.replace("sha256:", "sha512:"));
            yes(dr512.ok(), "a release whose digest uses sha512: still parses");
            is(dr512.digestSha256, "", "a sha512: digest is ignored, not cut to 64 hex");
            is(dr512.apkUrl, apk48, "the APK asset stays available with another algorithm's digest");
            is(dr512.shaUrl, apk48 + ".sha256", "the .sha256 asset stays available too");
            is(UpdateFeed.parse(digestJson48.replace("sha256:", "md5:")).digestSha256, "", "an md5: digest is ignored");
            is(UpdateFeed.parse(digestJson48.replace("sha256:" + shaHex48, "sha256:" + shaHex48.substring(1))).digestSha256, "",
                    "a malformed digest leaves digestSha256 empty");
            // a digest on the .sha256 asset (not the APK) is never adopted as the APK's digest
            final String shaEntry48 = "{\"name\":\"SmoothOS-0.4.8.apk.sha256\",\"browser_download_url\":\"" + apk48 + ".sha256\",\"size\":90}";
            yes(baseJson48.contains(shaEntry48), "the fixture carries the sha256 asset entry");
            final String digestOnSha48 = baseJson48.replace(shaEntry48,
                    "{\"name\":\"SmoothOS-0.4.8.apk.sha256\",\"browser_download_url\":\"" + apk48 + ".sha256\",\"size\":90,\"digest\":\"sha256:" + shaHex48 + "\"}");
            is(UpdateFeed.parse(digestOnSha48).digestSha256, "", "a digest on the .sha256 asset is not adopted");
            is(UpdateFeed.parse(digestOnSha48).apkUrl, apk48, "the APK asset stays selected");

            // JSON depth cap: 64 nested arrays parse, 65 are refused; a 5,000-deep body is a Bad, never StackOverflowError
            yes(Vrr.parse("[".repeat(64) + "1" + "]".repeat(64)) != null, "64 nested arrays (scalar at depth 64) still parse");
            boolean depthRefused = false;
            try {
                Vrr.parse("[".repeat(65) + "1" + "]".repeat(65));
            } catch (Vrr.Bad e) {
                depthRefused = e.getMessage() != null && e.getMessage().startsWith("depth@");
            }
            yes(depthRefused, "65 nested arrays are refused with the depth error");
            is(Vrr.MAX_DEPTH, 64, "Vrr.MAX_DEPTH is 64");
            final String deep5000 = "[".repeat(5000) + "]".repeat(5000);
            UpdateFeed.Release deepR = UpdateFeed.parse(deep5000);
            no(deepR.ok(), "a 5,000-deep JSON body is refused");
            yes(deepR.why != null && deepR.why.startsWith("Bad"), "the depth refusal names the strict parser: " + deepR.why);

            // whole-chain deadline in fetchRelease: an expired deadline makes no request and is IOException: timeout
            s.on("/safe/api/latest", 302, "/safe/api/rel", null);
            s.on("/safe/api/rel", 200, null, baseJson48);
            s.seen.clear();
            UpdateFeed.Release expired48 = UpdateFeed.fetchRelease(base + "/safe/api/latest", 3000, 5, UpdateFeedTest::open, rule,
                    "refused", -1L, () -> 0L);
            no(expired48.ok(), "an expired deadline fails the release fetch");
            is(expired48.why, "IOException: timeout", "an expired deadline is reported as IOException: timeout");
            is(s.seen.size(), 0, "no request is made with an expired whole-chain deadline");

            // a body read that runs past the deadline stops as timeout (the fake clock advances 1 s per call)
            final String bigJson48 = releaseJson("v0.4.8", apk48, apk48 + ".sha256", "SmoothOS-0.4.8.apk.sha256", 1000L,
                    "x".repeat(150_000), page48);
            s.on("/safe/api/big", 200, null, bigJson48);
            final long[] slowNow = {0L};
            final Redirects.Clock slowClock = () -> {
                final long v = slowNow[0];
                slowNow[0] += 1_000_000_000L;
                return v;
            };
            UpdateFeed.Release slowR48 = UpdateFeed.fetchRelease(base + "/safe/api/big", 3000, 5, UpdateFeedTest::open, rule,
                    "refused", 2_500_000_000L, slowClock);
            no(slowR48.ok(), "a slow body read past the deadline fails");
            is(slowR48.why, "IOException: timeout", "a slow body read is reported as IOException: timeout");

            // the same release inside a generous budget parses normally
            slowNow[0] = 0L;
            UpdateFeed.Release bigOk48 = UpdateFeed.fetchRelease(base + "/safe/api/big", 3000, 5, UpdateFeedTest::open, rule,
                    "refused", 60_000_000_000L, () -> slowNow[0]);
            yes(bigOk48.ok(), "a release inside the budget parses: " + bigOk48.why);
            is(bigOk48.digestSha256, "", "no digest in this fixture");
            is(bigOk48.tag, "0.4.8", "the canonical tag yields the plain version");

            java.nio.file.Files.deleteIfExists(part.toPath());
            java.nio.file.Files.deleteIfExists(dl.toPath());
            java.nio.file.Files.deleteIfExists(tmpDir);

            // 17) v0.5.2: 3-minute download budget, nanosecond-exact expired, symlink-safe .part/.dl handling
            is(UpdateFeed.DOWNLOAD_TOTAL_MS, 180_000, "v0.5.2 DOWNLOAD_TOTAL_MS is 3 minutes");
            is(UpdateFeed.downloadDeadline(1_000L), 180_000_000_000L + 1_000L, "downloadDeadline adds 3 minutes in nanos");
            is(UpdateFeed.downloadDeadline(Long.MAX_VALUE - 5L), Long.MAX_VALUE, "downloadDeadline is clamped instead of wrapping");
            is(UpdateFeed.downloadDeadline(Long.MIN_VALUE), Long.MIN_VALUE + 180_000_000_000L, "no negative wrap for a negative start");
            yes(!UpdateCheck.expired(Redirects.NO_DEADLINE, Long.MAX_VALUE), "NO_DEADLINE never expires");
            yes(!UpdateCheck.expired(Long.MAX_VALUE, Long.MAX_VALUE), "Long.MAX_VALUE deadline never expires");
            yes(!UpdateCheck.expired(1_000_000_000L, 999_999_999L), "v0.5.2: 1 ns before the deadline is NOT expired (was expired with ms truncation)");
            yes(UpdateCheck.expired(1_000_000_000L, 1_000_000_000L), "exactly at the deadline is expired");
            yes(UpdateCheck.expired(1_000_000_000L, 1_000_000_001L), "1 ns after the deadline is expired");
            yes(UpdateCheck.expired(-5L, 0L), "a deadline before zero expires at 0");
            yes(!UpdateCheck.expired(Long.MAX_VALUE - 10L, Long.MIN_VALUE + 10L), "opposite-side subtraction overflow does not report expired");
            yes(UpdateCheck.expired(Long.MIN_VALUE + 10L, Long.MAX_VALUE - 10L), "opposite-side subtraction overflow reports expired");
            is(UpdateCheck.remainingNanos(1_000L, 0L), 1_000L, "remainingNanos keeps nanosecond precision");
            is(UpdateCheck.remainingNanos(1_000L, 1_000L), 0L, "remainingNanos is 0 at the deadline");
            is(UpdateCheck.remainingNanos(1_000L, 2_000L), 0L, "remainingNanos never goes negative");
            is(UpdateCheck.remainingNanos(1L, Long.MIN_VALUE), Long.MAX_VALUE, "remainingNanos overflow saturates instead of wrapping negative");
            is(UpdateCheck.remainingNanos(Long.MAX_VALUE - 1L, Long.MIN_VALUE + 1L), Long.MAX_VALUE, "remainingNanos overflow saturates instead of going negative");

            final java.nio.file.Path bRoot = java.nio.file.Files.createTempDirectory("smoothos-budget-");
            try {
                final FakeFs bfs = new FakeFs(bRoot);
                s.on("/safe/apk/good.apk", 200, null, apkText);

                // an already spent budget makes no connection and reports timeout
                s.seen.clear();
                UpdateFeed.Download dB0 = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", bfs.file("SmoothOS-9.9.9.apk.part"),
                        1024, apkHex, 3000, 5, UpdateFeedTest::open, rule, "refused", null, UpdateFeed.DISK_SPACE, -1L, () -> 0L);
                no(dB0.ok, "an expired download budget fails");
                is(dB0.why, "timeout", "an expired download budget reports timeout");
                is(s.seen.size(), 0, "no request is made with a spent download budget");
                no(bfs.has("SmoothOS-9.9.9.apk.part") || bfs.has("SmoothOS-9.9.9.apk.part.dl"), "no file is left by an expired budget");

                // downloadWithRetries: first 500, then the remaining budget (100 ms) is less than the 800 ms pause ->
                // stops as timeout without a second request and without a retry callback
                final java.io.File bPart = bfs.file("SmoothOS-9.9.9.apk.part");
                s.onSeq("/safe/apk/always500.apk", FakeServer.reply(500, "x"));
                final long[] bNow = {1_000_000_000L};
                final List<String> bRetry = new ArrayList<>();
                final List<String> bPauses = new ArrayList<>();
                UpdateFeed.Download dB1 = UpdateFeed.downloadWithRetries(base + "/safe/apk/always500.apk", bPart, 1024, null, 3,
                        3000, 5, UpdateFeedTest::open, rule, "refused", null, (att, w, p) -> bRetry.add(att + ":" + w),
                        ms -> bPauses.add(String.valueOf(ms)), UpdateFeed.DISK_SPACE, 1_000_000_000L + 100_000_000L, () -> bNow[0]);
                no(dB1.ok, "a download whose pause would pass the budget fails");
                is(dB1.why, "timeout", "v0.5.2: a pause that would spend the rest of the budget reports timeout");
                is(dB1.attempts, 1, "only one try ran before the budget stopped the retries");
                is(bRetry.size() + bPauses.size(), 0, "no retry callback or pause is taken past the budget");
                no(bfs.has("SmoothOS-9.9.9.apk.part") || bfs.has("SmoothOS-9.9.9.apk.part.dl"), "no .part/.dl survives a budget timeout");

                // a generous fake deadline succeeds on try 1
                bNow[0] = 1_000_000_000L;
                UpdateFeed.Download dB2 = UpdateFeed.downloadWithRetries(base + "/safe/apk/good.apk", bPart, 1024, apkHex, 3,
                        3000, 5, UpdateFeedTest::open, rule, "refused", null, null, null, UpdateFeed.DISK_SPACE,
                        1_000_000_000L + 180_000_000_000L, () -> bNow[0]);
                yes(dB2.ok && dB2.attempts == 1, "a download inside the 3-minute budget succeeds: " + dB2.why);
                yes(bfs.has("SmoothOS-9.9.9.apk.part") && !bfs.has("SmoothOS-9.9.9.apk.part.dl"), "the successful try leaves only the part file");

                // a planted symlink at the .part path and at the .dl path must not be followed: the outside target is
                // never written/truncated, the link is replaced by the real file
                final java.nio.file.Path outFile = java.nio.file.Files.createTempFile("smoothos-out-target-", ".txt");
                java.nio.file.Files.write(outFile, "OUTSIDE".getBytes(StandardCharsets.UTF_8));
                final java.io.File linkPart = bfs.file("SmoothOS-link.apk.part");
                java.nio.file.Files.createSymbolicLink(linkPart.toPath(), outFile);
                final java.io.File linkDl = new java.io.File(linkPart.getPath() + ".dl");
                java.nio.file.Files.createSymbolicLink(linkDl.toPath(), outFile);
                UpdateFeed.Download dB3 = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", linkPart, 1024, apkHex, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", null);
                yes(dB3.ok, "a download with planted .part/.dl symlinks succeeds: " + dB3.why);
                is(new String(java.nio.file.Files.readAllBytes(outFile), StandardCharsets.UTF_8), "OUTSIDE",
                        "v0.5.2 audit: the symlink targets are never written or truncated");
                yes(java.nio.file.Files.isRegularFile(linkPart.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        && !java.nio.file.Files.isSymbolicLink(linkPart.toPath())
                        && new String(java.nio.file.Files.readAllBytes(linkPart.toPath()), StandardCharsets.UTF_8).equals(apkText),
                        "the .part slot ends as a regular file holding the APK");
                no(bfs.has("SmoothOS-link.apk.part.dl") || java.nio.file.Files.exists(linkDl.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS),
                        "the planted .dl link is gone");

                // a directory at the .dl path is refused as "files" and left untouched
                final java.io.File dirDl = new java.io.File(bfs.file("SmoothOS-dirlink.apk.part").getPath() + ".dl");
                java.nio.file.Files.createDirectory(dirDl.toPath());
                UpdateFeed.Download dB4 = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", bfs.file("SmoothOS-dirlink.apk.part"),
                        1024, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null);
                is(dB4.why, "files", "v0.5.2 audit: a directory at the .dl path is refused instead of being deleted");
                yes(java.nio.file.Files.isDirectory(dirDl.toPath()), "the directory at the .dl path is untouched");

                // prepareApk refuses a symlinked cache directory (the APK would land somewhere else)
                final java.nio.file.Path realDir = java.nio.file.Files.createTempDirectory("smoothos-real-updates-");
                final java.io.File linkDir = bfs.file("updates-link");
                java.nio.file.Files.createSymbolicLink(linkDir.toPath(), realDir);
                s.on("/safe/prep/SmoothOS-0.4.6.apk", 200, null, apk46Text);
                s.seen.clear();
                UpdateFeed.Prep pLinkDir = UpdateFeed.prepareApk(linkDir, VER46, true, apk46Hex, base + "/safe/prep/SmoothOS-0.4.6.apk",
                        1024, 1, 3000, 5, UpdateFeedTest::open, rule, "r", bfs, null, null, null, UpdateFeed.DISK_SPACE,
                        1_000_000_000L + 180_000_000_000L, () -> 1_000_000_000L);
                no(pLinkDir.ok, "a symlinked cache directory is refused");
                is(pLinkDir.why, "files", "the symlinked cache directory reason");
                is(s.seen.size(), 0, "no request is made into a symlinked cache directory");
                yes(java.nio.file.Files.isDirectory(realDir) && realDir.toFile().list().length == 0, "nothing was written into the symlink target");

                // prepareApk passes the budget down: a spent deadline fails before any request with timeout
                s.seen.clear();
                UpdateFeed.Prep pSpent = UpdateFeed.prepareApk(bfs.dir, VER46, true, apk46Hex, base + "/safe/prep/SmoothOS-0.4.6.apk",
                        1024, 3, 3000, 5, UpdateFeedTest::open, rule, "r", bfs, null, null, null, UpdateFeed.DISK_SPACE,
                        -1L, () -> 0L);
                no(pSpent.ok, "prepareApk fails with a spent download budget");
                is(pSpent.why, "timeout", "prepareApk carries the budget timeout reason");
                is(s.seen.size(), 0, "prepareApk opens no connection once the 3-minute budget is spent");

                deleteTree(realDir);
                java.nio.file.Files.deleteIfExists(outFile);
            } finally {
                deleteTree(bRoot);
            }
            // 18) v0.5.3: APK structure check (isIntactApk), retry 1/2 notice, cancel (interrupt) and the non-APK cache discard
            final java.nio.file.Path iDir = java.nio.file.Files.createTempDirectory("smoothos-intact-");
            try {
                final java.nio.file.Path good = iDir.resolve("good.apk");
                java.nio.file.Files.write(good, ASCII_APK.getBytes(StandardCharsets.UTF_8));
                yes(UpdateFeed.isIntactApk(good.toFile()), "v0.5.3: the minimal ZIP with AndroidManifest.xml + classes.dex passes isIntactApk");
                no(UpdateFeed.isIntactApk(null), "isIntactApk(null) is false");
                no(UpdateFeed.isIntactApk(iDir.toFile()), "a directory is not an APK");
                final java.nio.file.Path tiny = iDir.resolve("tiny.apk");
                java.nio.file.Files.write(tiny, "PK".getBytes(StandardCharsets.UTF_8));
                no(UpdateFeed.isIntactApk(tiny.toFile()), "a file shorter than the EOCD is refused");
                final java.nio.file.Path plain = iDir.resolve("plain.apk");
                java.nio.file.Files.write(plain, "PK-not-really-a-zip-".repeat(4).getBytes(StandardCharsets.UTF_8));
                no(UpdateFeed.isIntactApk(plain.toFile()), "the PK magic alone without ZIP entries is refused");
                final java.nio.file.Path noDex = iDir.resolve("nodex.apk");
                java.nio.file.Files.write(noDex, zipOf(new String[]{"AndroidManifest.xml", "MANIFEST"}));
                no(UpdateFeed.isIntactApk(noDex.toFile()), "a ZIP without classes.dex is refused");
                final java.nio.file.Path emptyDex = iDir.resolve("emptydex.apk");
                java.nio.file.Files.write(emptyDex, zipOf(new String[]{"AndroidManifest.xml", "MANIFEST", "classes.dex", ""}));
                no(UpdateFeed.isIntactApk(emptyDex.toFile()), "an empty classes.dex is refused");
                final java.nio.file.Path emptyManifest = iDir.resolve("emptymanifest.apk");
                java.nio.file.Files.write(emptyManifest, zipOf(new String[]{"AndroidManifest.xml", "", "classes.dex", "DEX"}));
                no(UpdateFeed.isIntactApk(emptyManifest.toFile()), "an empty AndroidManifest.xml is refused");
                final java.nio.file.Path link = iDir.resolve("link.apk");
                java.nio.file.Files.createSymbolicLink(link, good);
                no(UpdateFeed.isIntactApk(link.toFile()), "a symbolic link to an intact APK is refused (NOFOLLOW)");

                // the downloaded body must pass the structure check even when its checksum matches
                final String notApk = "PK-not-an-apk-0123456789abcdefghijklmnopqrstuvwxyz0123456789";
                final String notApkHex = UpdateFeed.sha256Hex(notApk.getBytes(StandardCharsets.UTF_8));
                s.on("/safe/apk/notapk.apk", 200, null, notApk);
                final Rig irig = new Rig();
                try {
                    final java.io.File ipart = irig.fs.file("SmoothOS-9.9.7.apk.part");
                    UpdateFeed.Download bad = UpdateFeed.downloadApk(base + "/safe/apk/notapk.apk", ipart, 1024, notApkHex, 3000, 5,
                            UpdateFeedTest::open, rule, "refused", null);
                    no(bad.ok, "v0.5.3: a body that is not an APK is refused even with a matching checksum");
                    is(bad.why, "integrity", "the structure failure reports the integrity token");
                    no(irig.fs.has("SmoothOS-9.9.7.apk.part") || irig.fs.has("SmoothOS-9.9.7.apk.part.dl"), "no part/.dl survives an integrity refusal");
                    s.on("/safe/apk/pkonly.apk", 200, null, "PK\u0003\u0004" + "y".repeat(40));
                    is(UpdateFeed.downloadApk(base + "/safe/apk/pkonly.apk", ipart, 1024, null, 3000, 5, UpdateFeedTest::open, rule, "refused", null).why,
                            "integrity", "the PK magic alone is refused as integrity");

                    // retry notice: retrying(1, 2) then retrying(2, 2) with the pause; waiting() is not called
                    final List<String> notices = new ArrayList<>();
                    s.onSeq("/safe/apk/retrynotice.apk", FakeServer.reply(500, "a"), FakeServer.reply(500, "b"), FakeServer.reply(200, ASCII_APK));
                    UpdateFeed.Download rn = UpdateFeed.downloadWithRetries(base + "/safe/apk/retrynotice.apk", ipart, 1024,
                            UpdateFeed.sha256Hex(ASCII_APK.getBytes(StandardCharsets.UTF_8)), 3, 3000, 5, UpdateFeedTest::open, rule, "refused", null,
                            new UpdateFeed.Retry() {
                                @Override public void waiting(int attempt, String why, long pauseMs) { notices.add("waiting:" + attempt); }
                                @Override public void retrying(int retry, int total, String why, long pauseMs) { notices.add(retry + "/" + total + ":" + why + ":" + pauseMs); }
                            }, ms -> { });
                    yes(rn.ok && rn.attempts == 3, "v0.5.3: the retry-notice download succeeds on try 3: " + rn.why);
                    is(String.join(",", notices), "1/2:HTTP 500:800,2/2:HTTP 500:1600", "retrying reports \"다시 시도 1/2\" and \"2/2\" with the growing pause");

                    // a thread already interrupted never downloads (cancel pressed before the worker starts)
                    Thread.currentThread().interrupt();
                    s.seen.clear();
                    UpdateFeed.Download pre = UpdateFeed.downloadWithRetries(base + "/safe/apk/good.apk", ipart, 1024, null, 3, 3000, 5,
                            UpdateFeedTest::open, rule, "refused", null, null, null);
                    Thread.interrupted();
                    no(pre.ok, "v0.5.3: an already-interrupted thread downloads nothing");
                    is(pre.why, "interrupted", "the early cancel reports interrupted");
                    is(pre.attempts, 0, "the early cancel runs zero tries");
                    is(s.seen.size(), 0, "no request is made when already interrupted");
                    Thread.currentThread().interrupt();
                    s.seen.clear();
                    UpdateFeed.Download pre2 = UpdateFeed.downloadApk(base + "/safe/apk/good.apk", ipart, 1024, null, 3000, 5,
                            UpdateFeedTest::open, rule, "refused", null);
                    Thread.interrupted();
                    is(pre2.why, "interrupted", "downloadApk also stops before the connection when interrupted");
                    is(s.seen.size(), 0, "downloadApk makes no request when already interrupted");

                    // a cancel during the retry pause wakes the sleep at once, never retries and leaves no temp file
                    final List<String> icRetry = new ArrayList<>();
                    s.onSeq("/safe/apk/always500c.apk", FakeServer.reply(500, "x"));
                    UpdateFeed.Download ic1 = UpdateFeed.downloadWithRetries(base + "/safe/apk/always500c.apk", ipart, 1024, null, 3, 3000, 5,
                            UpdateFeedTest::open, rule, "refused", null,
                            new UpdateFeed.Retry() {
                                @Override public void waiting(int attempt, String why, long pauseMs) { }
                                @Override public void retrying(int retry, int total, String why, long pauseMs) { icRetry.add(retry + "/" + total); }
                            }, ms -> { throw new InterruptedException("cancel"); });
                    no(ic1.ok, "v0.5.3: a cancel during the retry pause stops the download");
                    is(ic1.why, "interrupted", "the cancelled download reports interrupted");
                    is(ic1.attempts, 1, "only the failed try ran before the cancel");
                    is(String.join(",", icRetry), "1/2", "the pause of retry 1/2 was entered and no second retry followed");
                    yes(Thread.currentThread().isInterrupted(), "the interrupt flag stays set for the worker's finally to clear");
                    Thread.interrupted();
                    no(irig.fs.has("SmoothOS-9.9.7.apk.part") || irig.fs.has("SmoothOS-9.9.7.apk.part.dl"), "a cancelled download leaves no temp file");

                    // an interrupt set inside the sleeper (no InterruptedException) is caught right after the pause too
                    UpdateFeed.Download ic2 = UpdateFeed.downloadWithRetries(base + "/safe/apk/always500c.apk", ipart, 1024, null, 3, 3000, 5,
                            UpdateFeedTest::open, rule, "refused", null, null, ms -> Thread.currentThread().interrupt());
                    Thread.interrupted();
                    no(ic2.ok, "v0.5.3: an interrupt set during the pause stops before the next try");
                    is(ic2.why, "interrupted", "the post-pause interrupt reports interrupted");
                    is(ic2.attempts, 1, "the post-pause interrupt does not run a second try");
                    no(irig.fs.has("SmoothOS-9.9.7.apk.part"), "no part file after the post-pause cancel");

                    // prepareApk with a non-APK cache and no published checksum: discarded and downloaded again
                    try (Rig rig2 = new Rig()) {
                        rig2.fs.write(APK46, "earlier-unverified-download");
                        s.seen.clear();
                        UpdateFeed.Prep pBad = UpdateFeed.prepareApk(rig2.dir(), VER46, false, "", prepUrl, 1024, 3, 3000, 5,
                                UpdateFeedTest::open, rule, "refused", rig2.fs, null, null, null);
                        yes(pBad.ok && pBad.discarded && !pBad.reused, "v0.5.3: a non-APK cache without a published checksum is discarded and downloaded again: " + pBad.why);
                        is(rig2.fs.read(APK46), apk46Text, "the fresh APK fills the slot after the non-APK cache was discarded");
                        is(s.seen.size(), 1, "one request after discarding the non-APK cache");
                    }

                    // reason classification of the new integrity token
                    Lang.set("ko");
                    is(UpdateHistory.reasonKind("integrity"), UpdateHistory.REASON_INTEGRITY, "integrity is its own reason kind");
                    is(UpdateHistory.reasonText("integrity"), Lang.s("s_dl_reason_integrity"), "integrity has a six-language sentence");
                    is(UpdateHistory.downloadNextAction("integrity"), Lang.s("s_dl_next_verify"), "integrity suggests trying the download again");
                    is(UpdateHistory.reasonText("interrupted"), Lang.s("s_dl_canceled"), "interrupted is a neutral cancellation notice");
                    is(UpdateHistory.downloadNextAction("interrupted"), "", "a cancelled download has no next action");
                    is(UpdateHistory.downloadNextAction("space"), Lang.s("s_dl_next_space"), "a full volume suggests freeing storage");
                } finally {
                    irig.close();
                }
            } finally {
                deleteTree(iDir);
            }

            // 19) v0.5.4: 250 ms wait slices — a cancel or a spent 3-minute budget ends a blocked slow-server read within
            // one slice, while a legitimately slow server (no cancel) still finishes because SO_TIMEOUT is not sliced.
            is(UpdateFeed.CANCEL_POLL_MS, 250, "v0.5.4 CANCEL_POLL_MS is 250 ms");
            final String slowSha = UpdateFeed.sha256Hex(ASCII_APK.getBytes(StandardCharsets.UTF_8));
            final java.nio.file.Path wDir = java.nio.file.Files.createTempDirectory("smoothos-watch-");
            try {
                final FakeFs wfs = new FakeFs(wDir);
                final java.io.File wpart = wfs.file("SmoothOS-9.9.8.apk.part");

                // (a) cancel while the body read is blocked: ends within one tick, far before the 1200 ms server pause
                try (FakeServer slow = new FakeServer()) {
                    final Redirects.Rule srule = localRule(slow.port());
                    final String sbase = "http://127.0.0.1:" + slow.port() + "/safe/";
                    slow.onSlow("/safe/slow.apk", 200, ASCII_APK, 40, 1200);
                    final UpdateFeed.Download[] slowGot = new UpdateFeed.Download[1];
                    final Thread worker = new Thread(() -> slowGot[0] = UpdateFeed.downloadApk(sbase + "slow.apk", wpart, 1 << 20,
                            slowSha, 15000, 5, UpdateFeedTest::open, srule, "refused", null, UpdateFeed.DISK_SPACE,
                            Redirects.NO_DEADLINE, Redirects.SYSTEM_CLOCK), "slow-cancel");
                    worker.start();
                    for (int i = 0; i < 300 && !slow.seen.contains("/safe/slow.apk"); ++i) Thread.sleep(10);
                    Thread.sleep(120);  // inside the 1200 ms pause between the first 40 bytes and the rest
                    final long t0 = System.nanoTime();
                    worker.interrupt();
                    worker.join(3000);
                    final long cancelMs = (System.nanoTime() - t0) / 1_000_000L;
                    no(worker.isAlive(), "v0.5.4: the slow-server download ends after a cancel");
                    yes(slowGot[0] != null && !slowGot[0].ok, "v0.5.4: the cancelled slow download is not ok");
                    is(slowGot[0].why, "interrupted", "v0.5.4: the watch-disconnected slow download reports interrupted, not a truncated body");
                    yes(cancelMs <= 700, "v0.5.4: a cancel ends a blocked slow-server read within one 250 ms tick (took " + cancelMs + " ms; server pause 1200 ms, read timeout 15 s)");
                    no(wfs.has("SmoothOS-9.9.8.apk.part") || wfs.has("SmoothOS-9.9.8.apk.part.dl"), "v0.5.4: no temp file after a watch cancel");
                    Thread.interrupted();
                }

                // (b) the same slow body without a cancel finishes: SO_TIMEOUT stays 15 s, so a 700 ms pause is not a failure
                try (FakeServer slow = new FakeServer()) {
                    final Redirects.Rule srule = localRule(slow.port());
                    final String sbase = "http://127.0.0.1:" + slow.port() + "/safe/";
                    slow.onSlow("/safe/slowok.apk", 200, ASCII_APK, 40, 700);
                    final UpdateFeed.Download okSlow = UpdateFeed.downloadApk(sbase + "slowok.apk", wpart, 1 << 20, slowSha,
                            15000, 5, UpdateFeedTest::open, srule, "refused", null, UpdateFeed.DISK_SPACE,
                            Redirects.NO_DEADLINE, Redirects.SYSTEM_CLOCK);
                    yes(okSlow.ok && okSlow.bytes == ASCII_APK.getBytes(StandardCharsets.UTF_8).length,
                            "v0.5.4: a legitimate 700 ms pause between body chunks still succeeds (SO_TIMEOUT is not sliced to 250 ms): " + okSlow.why);
                    is(wfs.read("SmoothOS-9.9.8.apk.part"), ASCII_APK, "v0.5.4: the slow download's bytes are intact");
                    UpdateFeed.deleteQuiet(wpart);
                }

                // (c) a spent 3-minute budget cuts a blocked slow read within one tick and reports timeout
                try (FakeServer slow = new FakeServer()) {
                    final Redirects.Rule srule = localRule(slow.port());
                    final String sbase = "http://127.0.0.1:" + slow.port() + "/safe/";
                    slow.onSlow("/safe/slowtimeout.apk", 200, ASCII_APK, 40, 1200);
                    final long t0 = System.nanoTime();
                    final UpdateFeed.Download late = UpdateFeed.downloadApk(sbase + "slowtimeout.apk", wpart, 1 << 20, slowSha,
                            15000, 5, UpdateFeedTest::open, srule, "refused", null, UpdateFeed.DISK_SPACE,
                            t0 + 300_000_000L, Redirects.SYSTEM_CLOCK);
                    final long budgetMs = (System.nanoTime() - t0) / 1_000_000L;
                    no(late.ok, "v0.5.4: a download past its 3-minute budget fails");
                    is(late.why, "timeout", "v0.5.4: the budget watch reports timeout (not SocketException / short body)");
                    yes(budgetMs <= 900, "v0.5.4: a spent budget ends a blocked read within one tick (took " + budgetMs + " ms, deadline 300 ms, server pause 1200 ms)");
                    no(wfs.has("SmoothOS-9.9.8.apk.part") || wfs.has("SmoothOS-9.9.8.apk.part.dl"), "v0.5.4: no temp file after a budget timeout");
                }

                // (d) a server that stalls before the status line: the 250 ms header wait ends on a cancel too
                try (FakeServer slow = new FakeServer()) {
                    final Redirects.Rule srule = localRule(slow.port());
                    final String sbase = "http://127.0.0.1:" + slow.port() + "/safe/";
                    slow.onSlowHeaders("/safe/slowhdr.apk", 200, ASCII_APK, 1200);
                    final UpdateFeed.Download[] hdrGot = new UpdateFeed.Download[1];
                    final Thread worker = new Thread(() -> hdrGot[0] = UpdateFeed.downloadApk(sbase + "slowhdr.apk", wpart, 1 << 20,
                            slowSha, 15000, 5, UpdateFeedTest::open, srule, "refused", null, UpdateFeed.DISK_SPACE,
                            Redirects.NO_DEADLINE, Redirects.SYSTEM_CLOCK), "slow-header-cancel");
                    worker.start();
                    for (int i = 0; i < 300 && !slow.seen.contains("/safe/slowhdr.apk"); ++i) Thread.sleep(10);
                    Thread.sleep(120);
                    final long t0 = System.nanoTime();
                    worker.interrupt();
                    worker.join(3000);
                    final long hdrMs = (System.nanoTime() - t0) / 1_000_000L;
                    no(worker.isAlive(), "v0.5.4: the slow-header download ends after a cancel");
                    is(hdrGot[0].why, "interrupted", "v0.5.4: a cancel while waiting for the response headers reports interrupted");
                    yes(hdrMs <= 700, "v0.5.4: a cancel ends a stalled response-header wait within one tick (took " + hdrMs + " ms)");
                    Thread.interrupted();
                }
            } finally {
                deleteTree(wDir);
            }

            // 20) v0.5.5: announceBucket (10% / 1 MB), Progress.atBucket, and the expected / received SHA-256 carried
            // on a checksum mismatch (Download / Prep / failure detail)
            is(UpdateFeed.ANNOUNCE_PERCENT_STEP, 10, "v0.5.5 the announcement percent step is 10");
            is(UpdateFeed.ANNOUNCE_BYTE_STEP, 1_000_000L, "v0.5.5 the announcement byte step is 1 MB (decimal)");
            is(UpdateFeed.ANNOUNCE_MAX_MB, 209, "v0.5.5 the unknown-size bucket cap is 209 MB (the 200 MiB APK bound)");
            is(UpdateFeed.announceBucket(0L, 1_000_000L), 0, "v0.5.5 known total: 0% is bucket 0");
            is(UpdateFeed.announceBucket(99_999L, 1_000_000L), 0, "v0.5.5 known total: 9.9% is bucket 0");
            is(UpdateFeed.announceBucket(100_000L, 1_000_000L), 1, "v0.5.5 known total: 10% is bucket 1");
            is(UpdateFeed.announceBucket(999_999L, 1_000_000L), 9, "v0.5.5 known total: 99.9% is bucket 9");
            is(UpdateFeed.announceBucket(1_000_000L, 1_000_000L), 10, "v0.5.5 known total: 100% is bucket 10");
            is(UpdateFeed.announceBucket(5_000_000L, 1_000_000L), 10, "v0.5.5 known total: past the total caps at bucket 10");
            is(UpdateFeed.announceBucket(-50L, 1_000_000L), 0, "v0.5.5 a negative count counts as 0");
            is(UpdateFeed.announceBucket(0L, -1L), 0, "v0.5.5 unknown total: 0 bytes is bucket 0");
            is(UpdateFeed.announceBucket(999_999L, 0L), 0, "v0.5.5 unknown total: 999,999 bytes is still bucket 0");
            is(UpdateFeed.announceBucket(1_000_000L, -1L), 1, "v0.5.5 unknown total: 1 MB is bucket 1");
            is(UpdateFeed.announceBucket(1_399_012L, -1L), 1, "v0.5.5 unknown total: 1,399,012 bytes is bucket 1");
            is(UpdateFeed.announceBucket(2_500_000L, -1L), 2, "v0.5.5 unknown total: 2.5 MB is bucket 2");
            is(UpdateFeed.announceBucket(Long.MAX_VALUE, -1L), 209, "v0.5.5 unknown total: Long.MAX_VALUE caps at 209");
            is(UpdateFeed.announceBucket(-10L, -1L), 0, "v0.5.5 unknown total: a negative count counts as 0");
            final int[] defaultCalls = {0};
            final UpdateFeed.Progress defaultProgress = (percent, attempt) -> defaultCalls[0]++;
            defaultProgress.atBucket(50, 1, 5);
            is(defaultCalls[0], 1, "v0.5.5 the default atBucket delegates to the two-argument at()");

            try (Rig rig55 = new Rig()) {
                final java.io.File part55 = rig55.fs.file("SmoothOS-9.9.9.apk.part");
                final String goodHex = UpdateFeed.sha256Hex(ASCII_APK.getBytes(StandardCharsets.UTF_8));
                final String wrongHex = "00".repeat(32);
                s.on("/safe/apk/v55.apk", 200, null, ASCII_APK);
                UpdateFeed.Download mm = UpdateFeed.downloadApk(base + "/safe/apk/v55.apk", part55, 2048, wrongHex, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", null);
                no(mm.ok, "v0.5.5 a checksum mismatch is not ok");
                is(mm.why, "sha256 mismatch", "v0.5.5 the short reason token stays sha256 mismatch");
                is(mm.wantSha, wrongHex, "v0.5.5 the mismatch carries the expected SHA-256");
                is(mm.gotSha, goodHex, "v0.5.5 the mismatch carries the received SHA-256");
                UpdateFeed.Download ok55 = UpdateFeed.downloadApk(base + "/safe/apk/v55.apk", part55, 2048, goodHex, 3000, 5,
                        UpdateFeedTest::open, rule, "refused", null);
                yes(ok55.ok && ok55.wantSha.isEmpty() && ok55.gotSha.isEmpty(), "v0.5.5 a matching download carries no mismatch digests");
                s.onSeq("/safe/apk/v55seq.apk", FakeServer.reply(500, "x"), FakeServer.reply(200, ASCII_APK));
                UpdateFeed.Download allMm = UpdateFeed.downloadWithRetries(base + "/safe/apk/v55seq.apk", part55, 2048, wrongHex,
                        2, 3000, 5, UpdateFeedTest::open, rule, "refused", null, null, ms -> { });
                no(allMm.ok, "v0.5.5 retries ending in a checksum mismatch fail");
                is(allMm.why, "sha256 mismatch", "v0.5.5 the final reason is the mismatch");
                is(allMm.attempts, 2, "v0.5.5 both tries ran");
                is(allMm.wantSha, wrongHex, "v0.5.5 the retried mismatch keeps the expected SHA-256");
                is(allMm.gotSha, goodHex, "v0.5.5 the retried mismatch keeps the received SHA-256");
                UpdateFeed.Prep prep55 = UpdateFeed.prepareApk(rig55.dir(), "9.9.9", true, wrongHex, base + "/safe/apk/v55.apk",
                        2048, 1, 3000, 5, UpdateFeedTest::open, rule, "refused", rig55.fs, null, null, null);
                no(prep55.ok, "v0.5.5 prepareApk fails on a checksum mismatch");
                is(prep55.why, "sha256 mismatch", "v0.5.5 prepareApk keeps the mismatch token");
                is(prep55.wantSha, wrongHex, "v0.5.5 prepareApk carries the expected SHA-256");
                is(prep55.gotSha, goodHex, "v0.5.5 prepareApk carries the received SHA-256");
                no(rig55.fs.has("SmoothOS-9.9.9.apk") || rig55.fs.has("SmoothOS-9.9.9.apk.part") || rig55.fs.has("SmoothOS-9.9.9.apk.part.dl"),
                        "v0.5.5 a mismatch leaves no APK or temp file behind");
                Lang.set("ko");
                final String rawRec55 = UpdateHistory.appendDownload("", false, 1798547500000L, prep55.why, 950L, prep55.attempts,
                        prep55.wantSha, prep55.gotSha);
                final java.util.List<UpdateHistory.DownloadRecord> recs55 = UpdateHistory.parseDownloads(rawRec55);
                yes(recs55.size() == 1, "v0.5.5 the mismatch record from prepareApk parses");
                final String detail55 = UpdateHistory.downloadDetailMessage(recs55.get(0));
                yes(detail55.contains("00000000\u2026") && detail55.contains(goodHex.substring(0, 8) + "\u2026"),
                        "v0.5.5 the failure detail shows the masked expected / received prefixes: " + detail55);
                no(detail55.contains(wrongHex) || detail55.contains(goodHex), "v0.5.5 the failure detail hides the full digests");

                // known Content-Length: one progress event per percent change, atBucket only for a new 10% bucket
                final String big = "A".repeat(1_048_576);
                s.on("/safe/apk/v55big.apk", 200, null, big);
                final List<String> at55 = new ArrayList<>(), bucket55 = new ArrayList<>();
                final UpdateFeed.Progress pr55 = new UpdateFeed.Progress() {
                    @Override public void at(int percent, int attempt) { at55.add(percent + "@" + attempt); }
                    @Override public void atBucket(int percent, int attempt, int bucket) { bucket55.add(bucket + ":" + percent + "@" + attempt); }
                };
                final UpdateFeed.Download bigGot = UpdateFeed.downloadApk(base + "/safe/apk/v55big.apk", part55, 2_000_000, null,
                        15000, 5, UpdateFeedTest::open, rule, "refused", pr55);
                is(bigGot.why, "integrity", "v0.5.5 the 1 MB fixture is downloaded fully and then rejected as not an APK");
                is(bucket55.size(), 11, "v0.5.5 a known 1 MB body announces 11 buckets (0..10): " + bucket55);
                final StringBuilder wantBuckets = new StringBuilder();
                for (int i = 0; i <= 10; ++i) { if (i > 0) wantBuckets.append(','); wantBuckets.append(i); }
                final StringBuilder gotBuckets = new StringBuilder();
                for (int i = 0; i < bucket55.size(); ++i) {
                    final String b = bucket55.get(i);
                    if (i > 0) gotBuckets.append(',');
                    gotBuckets.append(b.substring(0, b.indexOf(':')));
                }
                is(gotBuckets.toString(), wantBuckets.toString(), "v0.5.5 atBucket is called in ascending order 0..10");
                yes(bucket55.get(0).startsWith("0:") && bucket55.get(10).startsWith("10:99@1"),
                        "v0.5.5 the first bucket is 0 and the last is bucket 10 at 99%: " + bucket55);
                yes(at55.size() >= 1, "v0.5.5 percent steps inside an existing bucket use at(), not atBucket: " + at55);
                yes(at55.size() + bucket55.size() >= 16, "v0.5.5 every 64 KB chunk gives one progress event (no duplicates): " + at55.size() + "+" + bucket55.size());

                // unknown Content-Length (chunked): no percent, a new bucket only at each decimal MB
                final String huge = "A".repeat(1_500_000);
                s.onChunked("/safe/apk/v55huge.apk", 200, huge);
                final List<String> at55u = new ArrayList<>(), bucket55u = new ArrayList<>();
                final UpdateFeed.Progress pr55u = new UpdateFeed.Progress() {
                    @Override public void at(int percent, int attempt) { at55u.add(percent + "@" + attempt); }
                    @Override public void atBucket(int percent, int attempt, int bucket) { bucket55u.add(bucket + ":" + percent + "@" + attempt); }
                };
                final UpdateFeed.Download hugeGot = UpdateFeed.downloadApk(base + "/safe/apk/v55huge.apk", part55, 2_000_000, null,
                        15000, 5, UpdateFeedTest::open, rule, "refused", pr55u);
                no(hugeGot.ok, "v0.5.5 the 1.5 MB chunked fixture is not an APK");
                is(hugeGot.why, "integrity", "v0.5.5 the 1.5 MB chunked fixture is downloaded fully and rejected as not an APK");
                is(bucket55u.size(), 2, "v0.5.5 an unknown-size 1.5 MB body announces buckets 0 and 1 only: " + bucket55u);
                yes(bucket55u.get(0).startsWith("0:0@1") && bucket55u.get(1).startsWith("1:0@1"),
                        "v0.5.5 the unknown-size buckets step at 1 MB with no percent: " + bucket55u);
                is(at55u.size(), 0, "v0.5.5 an unknown-size body never reports a percent step");
            }

            // 21) v0.5.6: chunked progress bytes (atBytes / progressSize), announceBucket overflow guard, and
            // downloadWithRetries forwarding atBucket + atBytes (the v0.5.5 wrapper dropped both)
            is(UpdateFeed.progressSize(-5L), "0 B", "v0.5.6 a negative byte count reads as 0 B");
            is(UpdateFeed.progressSize(0L), "0 B", "v0.5.6 0 bytes");
            is(UpdateFeed.progressSize(999L), "999 B", "v0.5.6 below 1 KB stays bytes");
            is(UpdateFeed.progressSize(1000L), "1 KB", "v0.5.6 1,000 B is 1 KB (whole number)");
            is(UpdateFeed.progressSize(999_499L), "999 KB", "v0.5.6 999,499 B is 999 KB");
            is(UpdateFeed.progressSize(999_500L), "1.0 MB", "v0.5.6 999,500 B promotes to 1.0 MB instead of 1000 KB");
            is(UpdateFeed.progressSize(1_000_000L), "1.0 MB", "v0.5.6 1 MB is decimal 1.0 MB");
            is(UpdateFeed.progressSize(1_200_000L), "1.2 MB", "v0.5.6 1,200,000 B is 1.2 MB");
            is(UpdateFeed.progressSize(1_048_576L), "1.0 MB", "v0.5.6 1 MiB is shown as decimal 1.0 MB, not 1.0 MiB");
            is(UpdateFeed.progressSize(209_715_200L), "209.7 MB", "v0.5.6 the 200 MiB APK bound is 209.7 MB in decimal");
            is(UpdateFeed.progressSize(999_950_000L), "1.0 GB", "v0.5.6 999.95 MB rounds up to 1.0 GB");
            is(UpdateFeed.progressSize(1_000_000_000_000L), "1.0 TB", "v0.5.6 1e12 B is 1.0 TB");
            for (long b : new long[]{0L, 999L, 1000L, 1_200_000L, 209_715_200L, 1_000_000_000_000L}) {
                final String ps = UpdateFeed.progressSize(b);
                yes(!ps.contains("iB") && !ps.contains("KiB") && !ps.contains("MiB"), "v0.5.6 progressSize never uses binary units: " + ps);
            }
            // overflow guard: Long.MAX_VALUE * 100 wrapped to a negative percent and a negative bucket before
            is(UpdateFeed.announceBucket(Long.MAX_VALUE, 1_000_000L), 10, "v0.5.6 announceBucket: Long.MAX_VALUE of 1 MB is bucket 10");
            is(UpdateFeed.announceBucket(500_000_000_000_000_000L, 1_000_000_000_000_000_000L), 5, "v0.5.6 announceBucket: 50% of a 1e18 total is bucket 5 even though done * 100 would overflow a long");
            is(UpdateFeed.announceBucket(Long.MAX_VALUE, Long.MAX_VALUE), 10, "v0.5.6 announceBucket: done == total is bucket 10");
            is(UpdateFeed.announceBucket(1L, 1_000_000L), 0, "v0.5.6 announceBucket: 1 byte of 1 MB is bucket 0");
            yes(UpdateFeed.announceBucket(500_000_000_000_000_000L, 1_000_000_000_000_000_000L) >= 0, "v0.5.6 announceBucket never returns a negative bucket");
            final int[] dflt56 = {0};
            final UpdateFeed.Progress def56 = (percent, attempt) -> dflt56[0]++;
            def56.atBytes(123_456L, 0L, 1, 0);
            is(dflt56[0], 0, "v0.5.6 the default atBytes is a no-op so older listeners are unaffected");

            try (Rig rig56 = new Rig()) {
                final java.io.File part56 = rig56.fs.file("SmoothOS-9.9.9.apk.part");
                // chunked 1.5 MB: atBytes on every 64 KB read with total <= 0; legacy atBucket still 0 and 1
                final String huge56 = "A".repeat(1_500_000);
                s.onChunked("/safe/apk/v56huge.apk", 200, huge56);
                final List<String> bytes56 = new ArrayList<>(), bucket56 = new ArrayList<>(), pct56 = new ArrayList<>();
                final UpdateFeed.Progress pr56 = new UpdateFeed.Progress() {
                    @Override public void at(int percent, int attempt) { pct56.add(percent + "@" + attempt); }
                    @Override public void atBucket(int percent, int attempt, int bucket) { bucket56.add(bucket + ":" + percent + "@" + attempt); }
                    @Override public void atBytes(long done, long total, int attempt, int bucket) { bytes56.add(done + "/" + total + "@" + attempt + "#" + bucket); }
                };
                final UpdateFeed.Download chunk56 = UpdateFeed.downloadApk(base + "/safe/apk/v56huge.apk", part56, 2_000_000, null,
                        15000, 5, UpdateFeedTest::open, rule, "refused", pr56);
                is(chunk56.why, "integrity", "v0.5.6 the 1.5 MB chunked fixture downloads fully and is rejected as not an APK");
                yes(bytes56.size() >= 20, "v0.5.6 atBytes is called on every 64 KB read (at least 20 for 1.5 MB): " + bytes56.size());
                long prevDone = 0L;
                boolean mono56 = true, total56 = true, att56 = true;
                int lastB56 = -1;
                boolean b56 = true;
                for (String e : bytes56) {
                    final long d = Long.parseLong(e.substring(0, e.indexOf('/')));
                    if (d <= prevDone) mono56 = false;
                    prevDone = d;
                    if (!e.contains("/-1@1#")) total56 = false;
                    final int b = Integer.parseInt(e.substring(e.indexOf('#') + 1));
                    if (b < lastB56) b56 = false;
                    lastB56 = b;
                }
                yes(mono56, "v0.5.6 atBytes done grows strictly on every chunk: " + bytes56.get(0) + " ... " + bytes56.get(bytes56.size() - 1));
                yes(total56, "v0.5.6 a chunked response reports total <= 0 on every atBytes call");
                is(prevDone, 1_500_000L, "v0.5.6 the last atBytes done is the whole 1,500,000 byte body");
                yes(b56 && bytes56.get(0).endsWith("#0") && lastB56 == 1, "v0.5.6 atBytes buckets are non-decreasing 0..1: " + lastB56);
                is(bucket56.size(), 2, "v0.5.6 legacy atBucket still fires only for the two 1 MB buckets: " + bucket56);
                yes(bucket56.get(0).startsWith("0:0@1") && bucket56.get(1).startsWith("1:0@1"), "v0.5.6 legacy unknown-size buckets keep percent 0: " + bucket56);
                is(pct56.size(), 0, "v0.5.6 a chunked body never reports a fake percent step");

                // known Content-Length: atBytes carries the declared total and the final bucket 10
                final String big56 = "A".repeat(1_048_576);
                s.on("/safe/apk/v56big.apk", 200, null, big56);
                final List<String> kb56 = new ArrayList<>();
                final UpdateFeed.Progress pr56k = new UpdateFeed.Progress() {
                    @Override public void at(int percent, int attempt) { }
                    @Override public void atBytes(long done, long total, int attempt, int bucket) { kb56.add(done + "/" + total + "@" + attempt + "#" + bucket); }
                };
                UpdateFeed.downloadApk(base + "/safe/apk/v56big.apk", part56, 2_000_000, null, 15000, 5,
                        UpdateFeedTest::open, rule, "refused", pr56k);
                yes(kb56.size() >= 16, "v0.5.6 a known 1 MB body reports atBytes at least 16 times: " + kb56.size());
                is(kb56.get(0), "65536/1048576@1#0", "v0.5.6 first known-size chunk carries the declared total and bucket 0: " + kb56.get(0));
                is(kb56.get(kb56.size() - 1), "1048576/1048576@1#10", "v0.5.6 last known-size chunk is the total with bucket 10: " + kb56.get(kb56.size() - 1));

                // downloadWithRetries must forward atBucket and atBytes with this try's attempt number
                final List<Integer> rwBuckets56 = new ArrayList<>();
                final List<Long> rwDone56 = new ArrayList<>();
                final List<Integer> rwAtt56 = new ArrayList<>();
                final UpdateFeed.Progress rw56 = new UpdateFeed.Progress() {
                    @Override public void at(int percent, int attempt) { }
                    @Override public void atBucket(int percent, int attempt, int bucket) { rwBuckets56.add(bucket); }
                    @Override public void atBytes(long done, long total, int attempt, int bucket) { rwDone56.add(done); rwAtt56.add(attempt); }
                };
                final UpdateFeed.Download rwGot56 = UpdateFeed.downloadWithRetries(base + "/safe/apk/v56huge.apk", part56, 2_000_000,
                        null, 1, 15000, 5, UpdateFeedTest::open, rule, "refused", rw56, null, ms -> { });
                is(rwGot56.why, "integrity", "v0.5.6 the retry-path chunked fixture downloads and is rejected as not an APK");
                is(rwBuckets56.size(), 2, "v0.5.6 downloadWithRetries forwards atBucket to the caller (was dropped in v0.5.5): " + rwBuckets56);
                yes(rwBuckets56.size() == 2 && rwBuckets56.get(0) == 0 && rwBuckets56.get(1) == 1,
                        "v0.5.6 forwarded buckets are 0 then 1: " + rwBuckets56);
                yes(!rwDone56.isEmpty() && rwDone56.get(rwDone56.size() - 1) == 1_500_000L,
                        "v0.5.6 downloadWithRetries forwards atBytes up to the whole body: " + (rwDone56.isEmpty() ? 0 : rwDone56.get(rwDone56.size() - 1)));
                yes(!rwAtt56.isEmpty() && rwAtt56.get(rwAtt56.size() - 1) == 1 && rwAtt56.get(0) == 1,
                        "v0.5.6 the forwarded callbacks carry the try number (1), not a stale attempt");
            }
        }
        // 22) v0.5.7: the .sha256 asset's own damage is classified (65-hex / file-name hash / two digests / empty /
        // format), and the pending-file helpers never follow a symbolic link or touch a directory.
        final String okSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final UpdateFeed.ShaAsset good = UpdateFeed.parseSha256Asset(okSha + "  SmoothOS-0.5.7.apk\n");
        yes(good.ok() && good.digest.equals(okSha) && good.cause.isEmpty(), "v0.5.7 a valid asset parses with no cause");
        final UpdateFeed.ShaAsset l65 = UpdateFeed.parseSha256Asset(okSha + "a  file.apk");
        yes(!l65.ok() && l65.digest.isEmpty() && l65.cause.equals("len65"), "v0.5.7 a 65-hex run is len65: " + l65.cause);
        is(UpdateFeed.parseSha256Asset(okSha + "a").cause, "len65", "v0.5.7 a bare 65-hex run is len65");
        is(UpdateFeed.parseSha256Asset("a" + okSha).cause, "len65", "v0.5.7 a hex letter before the digest makes a 65-hex run (len65)");
        is(UpdateFeed.parseSha256Asset("SmoothOS-" + okSha + ".apk").cause, "name", "v0.5.7 a hash embedded in a file name is name");
        is(UpdateFeed.parseSha256Asset(okSha + "  SmoothOS-" + okSha + ".apk").cause, "name", "v0.5.7 a hash in the file-name part is name");
        is(UpdateFeed.parseSha256Asset(okSha + "  a.apk\n" + "f".repeat(64) + "  b.apk\n").cause, "two", "v0.5.7 two different digests is two");
        is(UpdateFeed.parseSha256Asset("").cause, "empty", "v0.5.7 an empty asset is empty");
        is(UpdateFeed.parseSha256Asset(" \n\n ").cause, "empty", "v0.5.7 a blank asset is empty");
        is(UpdateFeed.parseSha256Asset(null).cause, "empty", "v0.5.7 a null asset is empty");
        is(UpdateFeed.parseSha256Asset("no digest here\n").cause, "format", "v0.5.7 plain text without any digest is format");
        is(UpdateFeed.parseSha256Asset(okSha + "_x  file.apk").cause, "format", "v0.5.7 a bad separator after the digest is format");
        yes(UpdateFeed.parseSha256Asset(okSha + "  a.apk\n" + okSha + "  b.apk\n").ok(), "v0.5.7 two identical digests are still a valid asset");
        is(UpdateFeed.parseSha256(okSha + "a  file.apk"), "", "v0.5.7 parseSha256 stays empty for a damaged asset");
        is(UpdateFeed.parseSha256Asset(okSha + "a  file.apk").digest, "", "v0.5.7 a damaged asset carries no digest");

        final java.nio.file.Path pRoot = java.nio.file.Files.createTempDirectory("smoothos-pending-");
        try {
            final java.io.File reg = pRoot.resolve("SmoothOS-0.5.7.apk").toFile();
            java.nio.file.Files.write(reg.toPath(), "hello".getBytes(StandardCharsets.UTF_8));
            is(UpdateFeed.regularFileSizeNoFollow(reg), 5L, "v0.5.7 a regular file reports its size without following links");
            yes(UpdateFeed.regularFileMtimeNoFollow(reg) > 0L, "v0.5.7 a regular file reports its mtime");
            yes(UpdateFeed.sha256File(reg).length() == 64, "v0.5.7 sha256File hashes a regular file");
            final java.io.File target = pRoot.resolve("target.bin").toFile();
            java.nio.file.Files.write(target.toPath(), "secret-target".getBytes(StandardCharsets.UTF_8));
            final java.io.File link = pRoot.resolve("link.apk").toFile();
            java.nio.file.Files.createSymbolicLink(link.toPath(), target.toPath());
            is(UpdateFeed.regularFileSizeNoFollow(link), 0L, "v0.5.7 a symbolic link reports size 0 (never followed)");
            is(UpdateFeed.sha256File(link), "", "v0.5.7 sha256File refuses a symbolic link");
            yes(UpdateFeed.deletePendingFile(link), "v0.5.7 deletePendingFile removes a symbolic link (true)");
            no(UpdateFeed.entryExists(link), "v0.5.7 the symbolic link itself is gone");
            yes(target.isFile() && target.length() == 13L, "v0.5.7 the link target is untouched");
            final java.io.File dir = pRoot.resolve("SmoothOS-dir.apk").toFile();
            yes(dir.mkdirs(), "v0.5.7 test directory created");
            no(UpdateFeed.deletePendingFile(dir), "v0.5.7 deletePendingFile refuses a real directory (false)");
            yes(dir.isDirectory(), "v0.5.7 the directory is preserved");
            yes(UpdateFeed.deletePendingFile(reg), "v0.5.7 deletePendingFile removes a regular file");
            no(reg.exists(), "v0.5.7 the regular file is gone");
            yes(UpdateFeed.deletePendingFile(reg), "v0.5.7 deleting a missing file counts as gone");
        } finally {
            try (java.util.stream.Stream<java.nio.file.Path> w = java.nio.file.Files.walk(pRoot)) {
                w.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try {
                        java.nio.file.Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
        // --- v0.5.8: average-speed remaining time (UpdateFeed.etaSeconds / etaText)
        Lang.set("ko");
        is(UpdateFeed.ETA_MIN_ELAPSED_MS, 1_000L, "v0.5.8 ETA needs at least 1 s of elapsed time");
        is(UpdateFeed.ETA_MAX_SECONDS, 3_600L, "v0.5.8 ETA is omitted above one hour");
        is(UpdateFeed.etaSeconds(500_000L, 1_000_000L, 1_000L), 1L, "v0.5.8 half done in 1 s leaves 1 s");
        is(UpdateFeed.etaSeconds(500_000L, 1_000_000L, 2_000L), 2L, "v0.5.8 half done in 2 s leaves 2 s");
        is(UpdateFeed.etaSeconds(621_000L, 1_100_000L, 1_900L), 2L, "v0.5.8 621 KB of 1.1 MB in 1.9 s leaves 2 s (rounded up)");
        is(UpdateFeed.etaSeconds(999L, 1_000L, 1_000L), 1L, "v0.5.8 a fraction of a second rounds up to 1");
        is(UpdateFeed.etaSeconds(0L, 1_000_000L, 5_000L), -1L, "v0.5.8 nothing received yet is omitted");
        is(UpdateFeed.etaSeconds(1_000_000L, 1_000_000L, 5_000L), -1L, "v0.5.8 a finished download has no ETA");
        is(UpdateFeed.etaSeconds(1_200_000L, 1_000_000L, 5_000L), -1L, "v0.5.8 done past the total has no ETA");
        is(UpdateFeed.etaSeconds(1_000L, 0L, 5_000L), -1L, "v0.5.8 chunked (unknown total) has no ETA");
        is(UpdateFeed.etaSeconds(1_000L, -5L, 5_000L), -1L, "v0.5.8 a negative total has no ETA");
        is(UpdateFeed.etaSeconds(1_000L, 1_000_000L, 999L), -1L, "v0.5.8 under 1 s elapsed is omitted");
        is(UpdateFeed.etaSeconds(1_000L, 1_000_000L, 1_000L), 999L, "v0.5.8 exactly 1 s elapsed gives a 999 s estimate");
        is(UpdateFeed.etaSeconds(1_000L, 4_000_000L, 1_000L), -1L, "v0.5.8 an estimate beyond one hour is omitted");
        is(UpdateFeed.etaSeconds(1_000L, 3_602_000L, 1_000L), -1L, "v0.5.8 just past one hour is omitted");
        is(UpdateFeed.etaSeconds(1_000L, 3_601_000L, 1_000L), 3_600L, "v0.5.8 exactly one hour is still shown");
        is(UpdateFeed.etaSeconds(1L, 2L, Long.MAX_VALUE), -1L, "v0.5.8 a huge elapsed time gives no bogus ETA");
        yes(UpdateFeed.etaSeconds(Long.MAX_VALUE / 2, Long.MAX_VALUE, 1_000L) >= 1L, "v0.5.8 huge byte counts do not overflow");
        is(UpdateFeed.etaText(0L, 1_000_000L, 5_000L), "", "v0.5.8 etaText is empty when omitted");
        is(UpdateFeed.etaText(500_000L, 1_000_000L, 1_000L), "남은 시간 약 1초", "v0.5.8 Korean etaText");
        is(UpdateFeed.etaText(621_000L, 1_100_000L, 1_900L), "남은 시간 약 2초", "v0.5.8 Korean etaText from the 621 KB sample");
        Lang.set("en");
        is(UpdateFeed.etaText(500_000L, 1_000_000L, 1_000L), "about 1 s left", "v0.5.8 English etaText");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            final String t = UpdateFeed.etaText(500_000L, 1_000_000L, 1_000L);
            yes(t.contains("1") && !t.contains("%"), "v0.5.8 etaText carries the number in " + code + " (" + t + ")");
        }
        Lang.set("ko");
        // --- v0.6.1: recent-window (4 s) remaining time (UpdateFeed.EtaWindow, PayCal v0.6.6 parity)
        is(UpdateFeed.ETA_WINDOW_MS, 4_000L, "v0.6.1 the EtaWindow spans the last 4 s");
        is(UpdateFeed.ETA_WINDOW_MAX_SAMPLES, 32, "v0.6.1 the EtaWindow keeps at most 32 samples");
        final UpdateFeed.EtaWindow ew = new UpdateFeed.EtaWindow();
        is(ew.size(), 0, "v0.6.1 a fresh window is empty");
        is(ew.etaSeconds(1_000_000L), -1L, "v0.6.1 an empty window has no estimate");
        is(ew.etaText(1_000_000L), "", "v0.6.1 an empty window has no sentence");
        ew.add(100_000L, 0L);
        ew.add(200_000L, 1_000L);
        ew.add(300_000L, 2_000L);
        is(ew.size(), 3, "v0.6.1 three samples are kept");
        is(ew.etaSeconds(1_000_000L), 7L, "v0.6.1 100 KB/s over 2 s leaves 7 s of 1 MB");
        is(ew.etaText(1_000_000L), "남은 시간 약 7초", "v0.6.1 Korean window sentence");
        is(ew.etaSeconds(1_000_000L, 2_000L), 7L, "v0.6.1 the current elapsed time equal to the last sample keeps the estimate");
        is(ew.etaSeconds(1_000_000L, 4_000L), 14L, "v0.6.1 a 2 s stall slows the 4 s rate (200 KB over 4 s): 7 s becomes 14 s");
        is(ew.etaSeconds(1_000_000L, 7_000L), -1L, "v0.6.1 after a stall longer than the window with one sample inside it is omitted");
        is(ew.etaSeconds(1_000_000L, 1_000L), 7L, "v0.6.1 a time before the last sample reads as the last sample time");
        is(ew.etaSeconds(0L, 2_000L), -1L, "v0.6.1 an unknown total is omitted");
        is(ew.etaSeconds(300_000L, 2_000L), -1L, "v0.6.1 a finished download is omitted");
        // non-monotonic or duplicate samples are ignored
        ew.add(250_000L, 1_500L);
        ew.add(350_000L, 1_000L);
        ew.add(300_000L, 2_000L);
        is(ew.size(), 3, "v0.6.1 backwards bytes, backwards time and duplicates are ignored");
        ew.add(400_000L, 3_000L);
        is(ew.size(), 4, "v0.6.1 a monotonic sample is accepted");
        ew.add(-1L, 4_000L);
        ew.add(500_000L, -1L);
        is(ew.size(), 4, "v0.6.1 negative samples are ignored");
        // at most 32 samples: the oldest is dropped
        final UpdateFeed.EtaWindow cap = new UpdateFeed.EtaWindow();
        for (int i = 0; i < 40; ++i) cap.add(1_000L * (i + 1), 100L * i);
        is(cap.size(), 32, "v0.6.1 the window keeps at most 32 samples");
        cap.reset();
        is(cap.size(), 0, "v0.6.1 reset empties the window");
        is(cap.etaSeconds(1_000_000L), -1L, "v0.6.1 reset clears the estimate");
        // one hour cap and huge numbers
        final UpdateFeed.EtaWindow slow = new UpdateFeed.EtaWindow();
        slow.add(1_000L, 0L);
        slow.add(2_000L, 1_000L);
        is(slow.etaSeconds(5_000_000L), -1L, "v0.6.1 an estimate above one hour is omitted");
        is(slow.etaSeconds(3_601_000L), 3_599L, "v0.6.1 just under one hour is still shown");
        final UpdateFeed.EtaWindow huge = new UpdateFeed.EtaWindow();
        huge.add(Long.MAX_VALUE / 4, 0L);
        huge.add(Long.MAX_VALUE / 2, 1_000L);
        final long big = huge.etaSeconds(Long.MAX_VALUE);
        yes(big == -1L || big > 0L, "v0.6.1 huge byte counts never produce a bogus negative/overflow estimate (" + big + ")");
        Lang.set("en");
        final String enWindow = ew.etaText(1_000_000L);
        yes(enWindow.contains("s left") && !enWindow.contains("%"), "v0.6.1 English window sentence carries the seconds: " + enWindow);
        Lang.set("ko");
        System.out.println("update feed ok (" + checks + " checks)");
    }

    /** v0.5.3: a small in-memory ZIP of name/value pairs (for isIntactApk fixtures), written to bytes. */
    private static byte[] zipOf(String... nameValue) throws IOException {
        final java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(bos)) {
            for (int i = 0; i + 1 < nameValue.length; i += 2) {
                z.putNextEntry(new java.util.zip.ZipEntry(nameValue[i]));
                if (!nameValue[i + 1].isEmpty()) z.write(nameValue[i + 1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return bos.toByteArray();
    }
}
