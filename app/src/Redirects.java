package dev.warage.smoothos;

import java.io.IOException;
import java.net.HttpURLConnection;

/**
 * v0.4.2: the one manual redirect-following loop of SmoothOS updates (Update.follow): the first URL and every hop
 * are validated by the caller's rule before any connection is made, HttpURLConnection never follows a redirect by
 * itself, and at most `maxHops` requests are made. Pure Java (no Android imports) so the JVM test can drive this
 * exact loop against a local fake HTTP server — with the real Vrr download/API rules (refusing the local server
 * before connecting) and with a local test rule (exercising hop counting, relative Location and dot-segment refusal).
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

    /**
     * Follows up to `maxHops` requests and returns the final connection (200 or a 4xx reply, never a redirect).
     * A refused first URL or hop throws IOException with `refused` (e.g. "check-url" / "download-url"); a missing,
     * malformed or refused Location throws IOException "redirect"; running out of hops throws IOException
     * "redirect-loop". The connection is disconnected on every failure path.
     */
    static HttpURLConnection follow(String url, int wait, int maxHops, Open open, Rule rule, String refused) throws IOException {
        String at = url;
        for (int hop = 0; hop < maxHops; ++hop) {
            if (at == null || rule == null || !rule.allowed(at)) throw new IOException(refused == null ? "refused" : refused);
            final HttpURLConnection h = open.open(at);
            h.setConnectTimeout(wait);
            h.setReadTimeout(wait);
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
