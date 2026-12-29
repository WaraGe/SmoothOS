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
 * v0.4.2: JVM test of the real update redirect loop (Redirects.follow, used by Update.follow for the release API
 * check, the APK download, Update.fetchSha and Packs.fetch) against a local fake HTTP server.
 *
 * It pins:
 *  1. the real Vrr download / API rules refuse the local server BEFORE any connection is made (0 requests seen);
 *  2. a local allow-rule exercises the loop itself — relative / root-relative / absolute Location, the five-hop
 *     limit (five requests at most, a sixth hop never requested), a missing or unsafe Location, dot-segment and
 *     cross-host escape refusal, a final 404 returned as the final connection, and maxHops 1;
 *  3. the same escape shapes against the real Vrr rules (no connection: pure URL validation).
 */
public class RedirectTest {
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
        final String location;
        final String body;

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
            thread = new Thread(this::loop, "fake-http");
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

    /** The real download rule (Game Update.follow DOWNLOAD_RULE): first URL and hops by Vrr.downloadUrl/downloadRedirect. */
    private static final Redirects.Rule REAL_DOWNLOAD = new Redirects.Rule() {
        @Override
        public boolean allowed(String url) {
            return Vrr.downloadUrl(url) != null;
        }

        @Override
        public String redirect(String current, String location) {
            return Vrr.downloadRedirect(current, location);
        }
    };

    /** The real release-API rule (Update.follow CHECK_RULE): Vrr.isAllowedCheckUrl / checkRedirect. */
    private static final Redirects.Rule REAL_CHECK = new Redirects.Rule() {
        @Override
        public boolean allowed(String url) {
            return Vrr.isAllowedCheckUrl(url);
        }

        @Override
        public String redirect(String current, String location) {
            return Vrr.checkRedirect(current, location);
        }
    };

    /** A local allow-rule: only http://127.0.0.1:port/safe/... with a safe path (Vrr.hasSafePath), no query/fragment. */
    private static Redirects.Rule localRule(final int port) {
        final String prefix = "http://127.0.0.1:" + port + "/safe/";
        return new Redirects.Rule() {
            @Override
            public boolean allowed(String url) {
                if (url == null || !url.startsWith(prefix) || url.indexOf('?') >= 0 || url.indexOf('#') >= 0) return false;
                try {
                    final URI u = new URI(url);
                    return "http".equals(u.getScheme()) && "127.0.0.1".equals(u.getHost()) && u.getPort() == port
                            && u.getUserInfo() == null && Vrr.hasSafePath(u.getRawPath());
                } catch (Exception e) {
                    return false;
                }
            }

            @Override
            public String redirect(String current, String location) {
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

    private static String readBody(HttpURLConnection h) throws IOException {
        try (InputStream in = h.getInputStream()) {
            final byte[] b = new byte[1024];
            final StringBuilder sb = new StringBuilder();
            for (int n; (n = in.read(b)) > 0; ) sb.append(new String(b, 0, n, StandardCharsets.UTF_8));
            return sb.toString();
        }
    }

    private static String failure(Redirects.Rule rule, String url, int maxHops, String refused) {
        try {
            final HttpURLConnection h = Redirects.follow(url, 3000, maxHops, RedirectTest::open, rule, refused);
            h.disconnect();
            return "no error";
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    public static void main(String[] a) throws Exception {
        try (FakeServer s = new FakeServer()) {
            final String base = "http://127.0.0.1:" + s.port();
            s.on("/safe/start", 200, null, "hello");

            // 1) the real download rule refuses the local host BEFORE connecting: the server sees no request
            is(failure(REAL_DOWNLOAD, base + "/safe/start", 5, "download-url"), "download-url", "the download rule's refusal label is passed through");
            is(s.seen.size(), 0, "no connection was made for a refused download URL");
            is(failure(REAL_DOWNLOAD, "https://127.0.0.1:" + s.port() + "/safe/start", 5, "download-url"), "download-url", "the download rule refuses an https local address");
            is(failure(REAL_DOWNLOAD, "http://localhost:" + s.port() + "/safe/start", 5, "download-url"), "download-url", "the download rule refuses localhost");
            is(failure(REAL_DOWNLOAD, "https://github.com/WaraGe/SmoothOS/releases/download/../../Other/x.apk", 5, "download-url"), "download-url", "the download rule refuses a first URL with dot segments");
            is(failure(REAL_DOWNLOAD, "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.1/../evil.apk", 5, "download-url"), "download-url", "the download rule refuses a first URL with a .. segment");
            is(s.seen.size(), 0, "still no connection for any refused first URL");

            // 2) the real release-API rule refuses the local host too (check-url) before connecting
            is(failure(REAL_CHECK, base + "/safe/start", 5, "check-url"), "check-url", "the check rule's refusal label is passed through");
            is(failure(REAL_CHECK, "http://127.0.0.1:" + s.port() + "/repos/WaraGe/SmoothOS/releases/latest", 5, "check-url"), "check-url", "the check rule refuses a local API path");
            is(s.seen.size(), 0, "no connection was made for a refused API URL");

            // 3) a plain 200 is returned as the final connection with its body
            final Redirects.Rule rule = localRule(s.port());
            HttpURLConnection h = Redirects.follow(base + "/safe/start", 3000, 5, RedirectTest::open, rule, "refused");
            is(h.getResponseCode(), 200, "a direct 200 comes back");
            is(readBody(h), "hello", "the body of the final response is readable");
            h.disconnect();
            is(s.seen.size(), 1, "one request for a direct 200");

            // 4) relative and root-relative redirects are followed through the real loop
            s.seen.clear();
            s.on("/safe/r0", 302, "/safe/r1", null);
            s.on("/safe/r1", 301, "r2", null);
            s.on("/safe/r2", 307, base + "/safe/r3", null);
            s.on("/safe/r3", 308, "/safe/final", null);
            s.on("/safe/final", 200, null, "done");
            h = Redirects.follow(base + "/safe/r0", 3000, 5, RedirectTest::open, rule, "refused");
            is(h.getResponseCode(), 200, "four redirects resolve to the final 200 within five requests");
            is(readBody(h), "done");
            h.disconnect();
            is(s.seen.size(), 5, "five requests made for four redirects");
            is(String.join(",", s.seen), "/safe/r0,/safe/r1,/safe/r2,/safe/r3,/safe/final", "each hop is requested in order");

            // 5) exactly five requests: a fifth 302 has no sixth request and fails with redirect-loop
            s.seen.clear();
            s.on("/safe/h1", 302, "/safe/h2", null);
            s.on("/safe/h2", 302, "/safe/h3", null);
            s.on("/safe/h3", 302, "/safe/h4", null);
            s.on("/safe/h4", 302, "/safe/h5", null);
            s.on("/safe/h5", 302, "/safe/h6", null);
            s.on("/safe/h6", 200, null, "too far");
            is(failure(rule, base + "/safe/h1", 5, "refused"), "redirect-loop", "a sixth redirect hop fails as redirect-loop");
            is(s.seen.size(), 5, "only five requests are made before giving up");
            no(s.seen.contains("/safe/h6"), "the sixth hop is never requested");

            // 6) missing or unsafe Location is refused without a second request
            s.seen.clear();
            s.on("/safe/noloc", 302, null, null);
            s.on("/safe/space", 302, "/safe/ne xt", null);
            is(failure(rule, base + "/safe/noloc", 5, "refused"), "redirect", "a 302 without Location is refused");
            is(failure(rule, base + "/safe/space", 5, "refused"), "redirect", "a Location with an inner space is refused");
            is(s.seen.size(), 2, "each refused Location stops after the first request");

            // 7) dot-segment and cross-host Location are refused by the rule (and by Vrr.downloadRedirect on real URLs)
            s.seen.clear();
            s.on("/safe/escape", 302, "/safe/../secret", null);
            s.on("/safe/secret", 200, null, "secret");
            s.on("/safe/evil", 302, "http://evil.example/safe/x", null);
            s.on("/safe/proto", 302, "//evil.example/safe/x", null);
            is(failure(rule, base + "/safe/escape", 5, "refused"), "redirect", "a dot-segment Location is refused by the rule");
            is(failure(rule, base + "/safe/evil", 5, "refused"), "redirect", "a redirect to another host is refused");
            is(failure(rule, base + "/safe/proto", 5, "refused"), "redirect", "a protocol-relative redirect to another host is refused");
            is(s.seen.size(), 3, "no escape target was ever requested");
            no(s.seen.contains("/safe/secret") || s.seen.contains("/safe/../secret"), "the escaped path is never fetched");
            // the same shapes against the real download rule (pure validation, no connection)
            final String real = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.1/SmoothOS-0.4.1.apk";
            is(REAL_DOWNLOAD.redirect(real, "/WaraGe/SmoothOS/releases/download/../../Other/x.apk"), null, "the real download rule refuses a dot-segment Location");
            is(REAL_DOWNLOAD.redirect(real, "//evil.example/x.apk"), null, "the real download rule refuses a cross-host protocol-relative Location");
            is(REAL_DOWNLOAD.redirect(real, "/WaraGe/SmoothOS/releases/download/v0.4.2/SmoothOS-0.4.2.apk"), "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.2/SmoothOS-0.4.2.apk", "the real download rule resolves a legitimate relative Location");

            // 8) a final 404 is returned (not an exception) so callers can report the status code
            s.on("/safe/missing", 404, null, "nope");
            h = Redirects.follow(base + "/safe/missing", 3000, 5, RedirectTest::open, rule, "refused");
            is(h.getResponseCode(), 404, "a 404 is returned as the final connection");
            h.disconnect();

            // 9) maxHops 1 allows a direct 200 but refuses the first redirect
            s.on("/safe/one", 302, "/safe/final", null);
            is(failure(rule, base + "/safe/one", 1, "refused"), "redirect-loop", "one hop cannot follow a redirect");
            h = Redirects.follow(base + "/safe/final", 3000, 1, RedirectTest::open, rule, "refused");
            is(h.getResponseCode(), 200, "one hop still allows a direct 200");
            h.disconnect();

            // 10) v0.4.8: whole-chain deadline — hopTimeout caps each hop's timeout by the budget left, and a spent
            // budget stops the loop before another connection (the old per-hop wait let 5 hops run 5 × connect+read)
            final long[] now = {1_000_000_000L};
            final Redirects.Clock clock = () -> now[0];
            is(Redirects.hopTimeout(5000, Redirects.NO_DEADLINE, clock), 5000, "no deadline keeps the configured wait");
            is(Redirects.hopTimeout(5000, now[0] + 3_000_000_000L, clock), 3000, "the wait is capped by the time left (3 s)");
            is(Redirects.hopTimeout(5000, now[0] + 5_000_000_000L, clock), 5000, "a larger budget never extends the wait past wait");
            is(Redirects.hopTimeout(5000, now[0] + 200_000L, clock), 1, "a sub-millisecond remainder counts as 1 ms");
            is(Redirects.hopTimeout(5000, now[0] + 1L, clock), 1, "one nanosecond left is still 1 ms");
            is(Redirects.hopTimeout(5000, now[0], clock), 0, "an exactly spent budget is 0");
            is(Redirects.hopTimeout(5000, now[0] - 1L, clock), 0, "a passed deadline is 0");
            is(Redirects.hopTimeout(0, now[0] + 1_000_000_000L, clock), 0, "a non-positive wait is 0");
            is(Redirects.hopTimeout(-5, Redirects.NO_DEADLINE, clock), 0, "a negative wait is 0");
            is(Redirects.hopTimeout(5000, Redirects.NO_DEADLINE, null), 5000, "a null clock with no deadline keeps wait");
            final long realNow = System.nanoTime();
            final int realLeft = Redirects.hopTimeout(5000, realNow + 2_000_000_000L, null);
            yes(realLeft >= 1 && realLeft <= 2000, "a null clock falls back to System.nanoTime (" + realLeft + ")");

            // an already spent budget throws timeout BEFORE connecting: the fake server sees no request
            s.seen.clear();
            s.on("/safe/dead", 200, null, "never");
            try {
                final HttpURLConnection dead = Redirects.follow(base + "/safe/dead", 3000, 5, RedirectTest::open, rule, "refused",
                        now[0] - 1L, clock);
                dead.disconnect();
                yes(false, "an expired deadline must throw timeout");
            } catch (IOException e) {
                is(e.getMessage(), "timeout", "an expired deadline throws timeout");
            }
            is(s.seen.size(), 0, "no connection is opened once the whole-chain budget is spent");

            // a redirect chain running past its deadline stops before the next hop: each hop "takes" 2 s, budget 3 s
            final long[] tick = {0L};
            final Redirects.Open ticking = url -> {
                tick[0] += 2_000_000_000L;
                return RedirectTest.open(url);
            };
            s.seen.clear();
            s.on("/safe/d0", 302, "/safe/d1", null);
            s.on("/safe/d1", 302, "/safe/d2", null);
            s.on("/safe/d2", 302, "/safe/d3", null);
            s.on("/safe/d3", 200, null, "late");
            try {
                Redirects.follow(base + "/safe/d0", 3000, 5, ticking, rule, "refused", 3_000_000_000L, () -> tick[0]).disconnect();
                yes(false, "a chain past its deadline must throw timeout");
            } catch (IOException e) {
                is(e.getMessage(), "timeout", "the chain stops as timeout when the budget is spent");
            }
            is(String.join(",", s.seen), "/safe/d0,/safe/d1", "only the hops inside the budget (3 s budget, 2 s per hop) are requested");

            // a chain that finishes inside the budget still returns the final 200 (5 s budget, 2 s per hop)
            tick[0] = 0L;
            s.seen.clear();
            s.on("/safe/e0", 302, "/safe/e1", null);
            s.on("/safe/e1", 200, null, "in time");
            h = Redirects.follow(base + "/safe/e0", 3000, 5, ticking, rule, "refused", 5_000_000_000L, () -> tick[0]);
            is(h.getResponseCode(), 200, "a chain inside the deadline returns the final 200");
            is(readBody(h), "in time");
            h.disconnect();
            is(String.join(",", s.seen), "/safe/e0,/safe/e1", "both hops inside the budget are requested");
        }
        System.out.println("redirect ok (" + checks + " checks)");
    }
}
