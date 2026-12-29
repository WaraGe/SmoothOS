package dev.warage.smoothos;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.4.5 (cross-patch with PayCal v0.4.9 UpdateHistory): the last three update-check results shown on the update
 * card — success or failure, the check time and the failure reason. Pure Java (only the strict Vrr JSON parser),
 * so the JVM tests pin every boundary:
 *  - {@link #append(String, boolean, long, String)} puts the newest result first and keeps at most
 *    {@link #MAX_RECORDS} (3) entries; a record with a time of 0 or below (or beyond the sane clock range) is not
 *    stored, and a damaged previous value starts an empty history instead of throwing;
 *  - {@link #parse(String)} ignores a non-array, an over-long (over {@link #MAX_RAW_CHARS}) or tampered value and
 *    every entry whose ok/at has the wrong shape, never throws;
 *  - a failure reason goes through {@link #sanitizeError(String)}: ANSI escapes, control/format characters and
 *    lone surrogates dropped, newlines folded to one space and clipped to {@link #MAX_ERROR_CHARS} (surrogate
 *    safe) — remote or device text never reaches the card or TalkBack raw;
 *  - {@link #line(Record)} is the one card line: "성공 · 12-29 17:40:00" or "실패 · 12-29 17:40:00 — reason".
 */
final class UpdateHistory {
    /** Entries kept for the card (three lines). */
    static final int MAX_RECORDS = 3;
    /** Longest failure reason on one line (surrogate-safe clip with an ellipsis). */
    static final int MAX_ERROR_CHARS = 120;
    /** Stored history text longer than this is treated as damaged and not read. */
    static final int MAX_RAW_CHARS = 4096;

    static final class Record {
        final boolean ok;
        final long atMs;
        final String error;

        Record(boolean ok, long atMs, String error) {
            this.ok = ok;
            this.atMs = atMs;
            this.error = error == null ? "" : error;
        }

        boolean hasError() {
            return !ok && !error.isEmpty();
        }
    }

    private UpdateHistory() {
    }

    /**
     * One safe line of failure reason: escape sequences, controls and FORMAT characters go through
     * Vrr.sanitizeReleaseNotes, newlines/tabs and space runs fold to a single space, and the result is clipped to
     * MAX_ERROR_CHARS characters. Never null.
     */
    static String sanitizeError(String raw) {
        if (raw == null) return "";
        // cap the input first (a hostile exception message may be huge), then strip escapes/controls/FORMAT chars
        final String bounded = raw.length() > 4096 ? raw.substring(0, 4096) : raw;
        final String clean = Vrr.sanitizeReleaseNotes(bounded, 0).replace('\n', ' ').trim();
        final StringBuilder b = new StringBuilder(Math.min(clean.length(), MAX_ERROR_CHARS + 8));
        boolean space = false;
        for (int i = 0; i < clean.length(); ++i) {
            final char c = clean.charAt(i);
            if (c == ' ' || c == '\t') {
                if (!space && b.length() > 0) b.append(' ');
                space = true;
            } else {
                b.append(c);
                space = false;
            }
        }
        String s = b.toString().trim();
        if (s.length() > MAX_ERROR_CHARS) {  // v0.4.5: cap at MAX_ERROR_CHARS including the ellipsis, surrogate-safe
            int end = MAX_ERROR_CHARS - 1;
            if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) --end;
            s = s.substring(0, end).trim() + "\u2026";
        }
        return s;
    }

    /** Reads the stored history (newest first, at most MAX_RECORDS). A damaged or tampered value is an empty list. */
    static List<Record> parse(String raw) {
        final List<Record> out = new ArrayList<>();
        if (raw == null) return out;
        final String text = raw.trim();
        if (text.isEmpty() || text.length() > MAX_RAW_CHARS) return out;
        try {
            final Vrr.Node root = Vrr.parse(text);
            if (root == null || root.kind != 'a') return out;
            for (Vrr.Node n : root.arr) {
                if (out.size() >= MAX_RECORDS) break;
                if (n == null || n.kind != 'o') continue;
                final Vrr.Node okNode = n.obj.get("ok"), atNode = n.obj.get("at"), errNode = n.obj.get("error");
                if (okNode == null || okNode.kind != 'b' || atNode == null || atNode.kind != 'n' || atNode.num == null) continue;
                final long at;
                try {
                    at = Long.parseLong(atNode.num);
                } catch (NumberFormatException e) {
                    continue;
                }
                if (at <= 0L || at > Vrr.RevoteBackoff.MAX_TIME_MS) continue;
                final boolean ok = okNode.bool;
                final String err = !ok && errNode != null && errNode.kind == 's' ? sanitizeError(errNode.str) : "";
                out.add(new Record(ok, at, err));
            }
        } catch (Vrr.Bad | RuntimeException e) {
            return new ArrayList<>();
        }
        return out;
    }

    /**
     * Puts one new result in front of the stored history and serialises the newest MAX_RECORDS entries as compact
     * JSON. A time of 0 or below (or beyond the sane clock range) is not stored; a damaged old value is ignored.
     */
    static String append(String raw, boolean ok, long atMs, String error) {
        final List<Record> prev = parse(raw);
        final List<Record> all = new ArrayList<>(MAX_RECORDS);
        if (atMs > 0L && atMs <= Vrr.RevoteBackoff.MAX_TIME_MS) {
            all.add(new Record(ok, atMs, ok ? "" : sanitizeError(error)));
        }
        for (Record r : prev) {
            if (all.size() >= MAX_RECORDS) break;
            if (r != null) all.add(r);
        }
        if (all.isEmpty()) return "";
        final StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < all.size(); ++i) {
            final Record r = all.get(i);
            if (i > 0) b.append(',');
            b.append("{\"ok\":").append(r.ok).append(",\"at\":").append(r.atMs).append(",\"error\":").append(Vrr.q(r.error)).append('}');
        }
        return b.append(']').toString();
    }

    /** One card line: "성공 · 12-29 17:40:00" or "실패 · 12-29 17:40:00 — reason" in the resolved language. */
    static String line(Record rec) {
        if (rec == null) return "";
        // v0.4.7: the failure reason is classified and shown in the resolved language (reasonText); an unknown
        // reason falls back to the sanitized raw text.
        final String reason = rec.hasError() ? reasonText(rec.error) : "";
        return Lang.s(rec.ok ? "s_update_hist_ok" : "s_update_hist_fail") + " \u00b7 " + Vrr.time(rec.atMs)
                + (reason.isEmpty() ? "" : " \u2014 " + reason);
    }

    // ------------------------------------------------------------------ v0.4.7: failure reason classification

    /** v0.4.7 (cross-patch with PadCTS v1.3.7 / PadGuard v0.3.0): the failure kinds of an update check. */
    static final int REASON_OTHER = 0, REASON_403 = 1, REASON_404 = 2, REASON_429 = 3, REASON_SERVER = 4, REASON_HTTP = 5,
            REASON_OFFLINE = 6, REASON_TIMEOUT = 7, REASON_TLS = 8, REASON_RELEASE = 9, REASON_URL = 10;

    /** The HTTP status code of a reason like "HTTP 403 (GitHub API)" or "HTTP 500", or 0 when there is none. */
    static int httpCode(String rawError) {
        if (rawError == null || !rawError.startsWith("HTTP ")) return 0;
        int i = 5, code = 0, digits = 0;
        while (i < rawError.length() && digits < 3) {
            final char c = rawError.charAt(i);
            if (c < '0' || c > '9') break;
            code = code * 10 + (c - '0');
            ++i;
            ++digits;
        }
        if (digits != 3) return 0;
        if (i < rawError.length()) {
            final char c = rawError.charAt(i);
            if (c != ' ' && c != '(') return 0;  // "HTTP 4030" or "HTTP 403x" is not a status code
        }
        return code;
    }

    /**
     * v0.4.7: sorts one cleaned failure reason into a kind so the card can say it in the user's language instead of
     * showing a Java exception name: HTTP 403 (GitHub API rate limit), 404, 429, 5xx, another HTTP code, offline
     * (UnknownHostException / ConnectException / NoRouteToHostException / unresolved host / unreachable network),
     * timeout (SocketTimeoutException / timed out), TLS/certificate, release information (json / Bad / tag /
     * no-apk-asset) and a refused address (check-url / download-url / redirect). Anything else is REASON_OTHER.
     */
    static int reasonKind(String rawError) {
        if (rawError == null || rawError.isEmpty()) return REASON_OTHER;
        final int code = httpCode(rawError);
        if (code > 0) {
            if (code == 403) return REASON_403;
            if (code == 404) return REASON_404;
            if (code == 429) return REASON_429;
            if (code >= 500 && code <= 599) return REASON_SERVER;
            return REASON_HTTP;
        }
        final String lower = rawError.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("unknownhost") || lower.contains("connectexception") || lower.contains("noroutetohost")
                || lower.contains("network is unreachable") || lower.contains("unable to resolve host")
                || lower.contains("eai_noname") || lower.contains("failed to connect") || lower.contains("offline"))
            return REASON_OFFLINE;
        if (lower.contains("sockettimeout") || lower.contains("timed out") || lower.contains("timeout")) return REASON_TIMEOUT;
        if (lower.contains("ssl") || lower.contains("certificate") || lower.contains("certpath") || lower.contains("trust"))
            return REASON_TLS;
        if (rawError.equals("json") || rawError.startsWith("Bad") || rawError.equals("tag") || rawError.equals("no-apk-asset"))
            return REASON_RELEASE;
        if (rawError.contains("check-url") || rawError.contains("download-url") || lower.contains("redirect"))
            return REASON_URL;
        return REASON_OTHER;
    }

    /**
     * v0.4.7: the card text of one failure reason: the localized sentence of its kind (six languages), or the
     * sanitized raw text for an unknown reason (never the raw unsafe text — sanitizeError runs first). "" for an
     * empty or fully stripped reason.
     */
    static String reasonText(String rawError) {
        final String clean = sanitizeError(rawError);
        if (clean.isEmpty()) return "";
        switch (reasonKind(clean)) {
            case REASON_403: return Lang.s("s_upd_reason_403");
            case REASON_404: return Lang.s("s_upd_reason_404");
            case REASON_429: return Lang.s("s_upd_reason_429");
            case REASON_SERVER: return Lang.f("s_upd_reason_server", httpCode(clean));
            case REASON_HTTP: return Lang.f("s_upd_reason_http", httpCode(clean));
            case REASON_OFFLINE: return Lang.s("s_upd_reason_offline");
            case REASON_TIMEOUT: return Lang.s("s_upd_reason_timeout");
            case REASON_TLS: return Lang.s("s_upd_reason_tls");
            case REASON_RELEASE: return Lang.s("s_upd_reason_release");
            case REASON_URL: return Lang.s("s_upd_reason_url");
            default: return clean;
        }
    }

    /** The whole card block: a title line with the count and one bullet line per record; "" when there is none. */
    static String block(List<Record> records) {
        if (records == null || records.isEmpty()) return "";
        final List<Record> keep = new ArrayList<>(MAX_RECORDS);
        for (Record r : records) {
            if (r == null || keep.size() >= MAX_RECORDS) continue;
            keep.add(r);
        }
        if (keep.isEmpty()) return "";
        // v0.4.5: the title counts the lines actually shown (never more than MAX_RECORDS)
        final StringBuilder b = new StringBuilder(Lang.f("s_update_history_title", keep.size()));
        for (Record r : keep) b.append('\n').append('\u2022').append(' ').append(line(r));
        return b.toString();
    }

    // ------------------------------------------------------------------ v0.4.6: install result, last check summary

    /** v0.4.6: PackageInstaller status codes used by the install result line (same values as PackageInstaller.STATUS_*). */
    static final int INSTALL_PENDING = -1, INSTALL_SUCCESS = 0, INSTALL_FAILURE = 1, INSTALL_BLOCKED = 2, INSTALL_ABORTED = 3;

    /** v0.4.6: the kind word of an install result: installed / canceled / refused by policy / failed. */
    static String installKind(int status) {
        if (status == INSTALL_SUCCESS) return Lang.s("s_install_ok");
        if (status == INSTALL_ABORTED) return Lang.s("s_install_aborted");
        if (status == INSTALL_BLOCKED) return Lang.s("s_install_refused");
        return Lang.s("s_install_failed");
    }

    /**
     * v0.4.6: one card line for the last install result Update.Result received — "설치 결과 · 설치 완료 · 12-29 18:40:12"
     * (success / canceled / refused by device policy / failed, with the sanitized reason when there is one). "" for
     * PENDING_USER_ACTION or a time outside the sane clock range. Never throws.
     */
    static String installResultBlock(int status, long atMs, String rawMessage) {
        if (status == INSTALL_PENDING || atMs <= 0L || atMs > Vrr.RevoteBackoff.MAX_TIME_MS) return "";
        final String reason = status == INSTALL_SUCCESS || status == INSTALL_ABORTED ? "" : sanitizeError(rawMessage);
        return Lang.s("s_install_result") + " \u00b7 " + installKind(status) + " \u00b7 " + Vrr.time(atMs)
                + (reason.isEmpty() ? "" : " \u2014 " + reason);
    }

    /** v0.4.6: the stored last update check record (last_check / last_ok / last_error) as one line, or "" when none. */
    static String lastSummary(long atMs, boolean ok, String rawError) {
        if (atMs <= 0L || atMs > Vrr.RevoteBackoff.MAX_TIME_MS) return "";
        return line(new Record(ok, atMs, ok ? "" : sanitizeError(rawError)));
    }
}
