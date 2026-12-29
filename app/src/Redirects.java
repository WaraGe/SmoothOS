package dev.warage.smoothos;

import java.io.IOException;
import java.net.HttpURLConnection;

/**
 * v0.4.2: the one manual redirect-following loop of SmoothOS updates (Update.follow): the first URL and every hop
 * are validated by the caller's rule before any connection is made, HttpURLConnection never follows a redirect by
 * itself, and at most `maxHops` requests are made. Pure Java (no Android imports) so the JVM test can drive this
 * exact loop against a local fake HTTP server — with the real Vrr download/API rules (refusing the local server
 * before connecting) and with a local test rule (exercising hop counting, relative Location and dot-segment refusal).
 *
 * v0.4.8: a whole-chain deadline (`deadlineNanos`, a monotonic time from {@link Clock}; {@link #NO_DEADLINE} = none).
 * Before, `wait` bounded one hop only, so a 5-hop release API check could take 5 × (connect + read) = up to 50 s for
 * a 5 s attempt (and 151 s for the first attempt + retry). With a deadline the remaining budget caps every hop's
 * connect/read timeout and a spent budget stops the loop with IOException "timeout" before another connection.
 */
final class Redirects {
    /** Opens a connection for an already validated URL (Update.open sets headers and no automatic redirects). */
    interface Open {
        HttpURLConnection open(String url) throws IOException;
    }

    /** The URL rule: `allowed` gates the first URL and every hop, `redirect` resolves and validates a Location. */
    interface Rule {
        boolean allowed(String url);

        String redirect(String current, String location);
    }

    /** v0.4.8: monotonic time source for the total-budget guard (System.nanoTime on the device and the JVM). */
    interface Clock {
        long nanoTime();
    }

    static final Clock SYSTEM_CLOCK = System::nanoTime;

    /** v0.4.8: no whole-chain deadline — `wait` stays the per-hop timeout exactly as before. */
    static final long NO_DEADLINE = Long.MAX_VALUE;

    /** v0.4.8: the timeout for one hop — `wait` capped by the time left until `deadlineNanos`; 0 when the budget is
     *  spent. A ceiling (any positive remainder counts as at least 1 ms) so a sub-millisecond remainder never turns
     *  into a zero timeout. Pure static so the budget arithmetic is tested with a fake clock. */
    static int hopTimeout(int wait, long deadlineNanos, Clock clock) {
        if (wait <= 0) return 0;
        if (deadlineNanos == NO_DEADLINE) return wait;
        final Clock c = clock == null ? SYSTEM_CLOCK : clock;
        final long leftNanos = deadlineNanos - c.nanoTime();
        if (leftNanos <= 0L) return 0;
        final long leftMs = (leftNanos + 999_999L) / 1_000_000L;
        return (int) Math.max(1L, Math.min(wait, Math.min(leftMs, Integer.MAX_VALUE)));
    }

    /**
     * Follows up to `maxHops` requests and returns the final connection (200 or a 4xx reply, never a redirect).
     * A refused first URL or hop throws IOException with `refused` (e.g. "check-url" / "download-url"); a missing,
     * malformed or refused Location throws IOException "redirect"; running out of hops throws IOException
     * "redirect-loop". The connection is disconnected on every failure path.
     */
    static HttpURLConnection follow(String url, int wait, int maxHops, Open open, Rule rule, String refused) throws IOException {
        return follow(url, wait, maxHops, open, rule, refused, NO_DEADLINE, SYSTEM_CLOCK);
    }

    /** v0.4.8: the same loop with a whole-chain deadline (monotonic nanoTime, {@link #NO_DEADLINE} = none). */
    static HttpURLConnection follow(String url, int wait, int maxHops, Open open, Rule rule, String refused, long deadlineNanos) throws IOException {
        return follow(url, wait, maxHops, open, rule, refused, deadlineNanos, SYSTEM_CLOCK);
    }

    /** v0.4.8: the same with the time source handed in (the JVM test passes a fake clock). */
    static HttpURLConnection follow(String url, int wait, int maxHops, Open open, Rule rule, String refused, long deadlineNanos, Clock clock) throws IOException {
        String at = url;
        final Clock c = clock == null ? SYSTEM_CLOCK : clock;
        for (int hop = 0; hop < maxHops; ++hop) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("interrupted");  // v0.5.3: a cancelled download stops before the next hop
            if (at == null || rule == null || !rule.allowed(at)) throw new IOException(refused == null ? "refused" : refused);
            final int hopWait = hopTimeout(wait, deadlineNanos, c);
            if (hopWait <= 0) throw new IOException("timeout");  // v0.4.8: the whole-chain budget is spent — no more connections
            final HttpURLConnection h = open.open(at);
            h.setConnectTimeout(hopWait);
            h.setReadTimeout(hopWait);
            try {
                final int code = h.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    final String to = h.getHeaderField("Location");
                    h.disconnect();
                    if (to == null) throw new IOException("redirect");
                    final String next = rule.redirect(at, to);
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

    private Redirects() {
    }
}
