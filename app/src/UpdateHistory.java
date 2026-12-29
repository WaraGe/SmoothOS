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
    /** Entries kept for the card (v0.5.0: five lines, was three). */
    static final int MAX_RECORDS = 5;
    /** Longest failure reason on one line (surrogate-safe clip with an ellipsis). */
    static final int MAX_ERROR_CHARS = 120;
    /**
     * Stored history text longer than this is treated as damaged and not read.
     * v0.5.0 audit: with five records the worst valid value is 5 x (41 JSON chars + 120 chars escaped to 6 chars each
     * by Vrr.q) + separators = 3,811 chars, which still fits this 4096 cap — a test pins a five-record emoji-heavy
     * history just under the cap and the over-cap case.
     */
    static final int MAX_RAW_CHARS = 4096;
    /** v0.5.0: the history filter chips — all / only successes / only failures. */
    static final int FILTER_ALL = 0, FILTER_OK = 1, FILTER_FAIL = 2;
    /** v0.5.0: longest download duration shown on the card (1 hour); beyond or negative reads as unknown (""). */
    static final long MAX_DURATION_MS = 3_600_000L;
    /** v0.5.0: largest try count shown (above this is damaged data and omitted). */
    static final int MAX_ATTEMPTS = 99;
    /**
     * v0.4.8 (PadCTS v1.3.8 · PadFont v1.3.6 naming): the latest stored check time accepted — the same bound as the
     * parser's clock (Vrr.RevoteBackoff.MAX_TIME_MS). A JSON number such as 1e300 or 999999999999999999999 is
     * refused by parse/append/lastSummary/installResultBlock instead of being printed as a bogus timestamp.
     */
    static final long MAX_AT_MS = Vrr.RevoteBackoff.MAX_TIME_MS;

    /** v0.4.8: the stored update-record keys — one place for the card, [기록 비우기], the install result and the report. */
    static final String KEY_HISTORY = "check_history", KEY_LAST_CHECK = "last_check", KEY_LAST_OK = "last_ok",
            KEY_LAST_ERROR = "last_error", KEY_INSTALL_STATUS = "install_status", KEY_INSTALL_AT = "install_at",
            KEY_INSTALL_MSG = "install_msg";

    /**
     * v0.4.8: one unified retention rule for the stored update records.
     *  - [기록 비우기] removes ONLY {@link #CLEARED_BY_HISTORY_RESET} (check_history);
     *  - the last check (last_check/last_ok/last_error) and the last install result (install_status/install_at/
     *    install_msg) are diagnostics state: they stay after [기록 비우기] and are printed in the diagnostic report;
     *  - a new install attempt clears only the previous install result (Update.clearInstallResult).
     */
    /** v0.4.9: the last download result (ok, time, raw failure reason) — like the install result it is diagnostics state. */
    static final String KEY_DOWNLOAD_OK = "download_ok", KEY_DOWNLOAD_AT = "download_at", KEY_DOWNLOAD_MSG = "download_msg";
    /** v0.5.0: the last download's elapsed time (ms) and try count — diagnostics state kept like the result. */
    static final String KEY_DOWNLOAD_MS = "download_ms", KEY_DOWNLOAD_TRY = "download_try";
    static final String[] CLEARED_BY_HISTORY_RESET = {KEY_HISTORY};
    static final String[] KEPT_FOR_REPORT = {KEY_LAST_CHECK, KEY_LAST_OK, KEY_LAST_ERROR, KEY_INSTALL_STATUS,
            KEY_INSTALL_AT, KEY_INSTALL_MSG, KEY_DOWNLOAD_OK, KEY_DOWNLOAD_AT, KEY_DOWNLOAD_MSG, KEY_DOWNLOAD_MS,
            KEY_DOWNLOAD_TRY};

    /** v0.4.8: true when the key is removed by [기록 비우기]. */
    static boolean clearedByHistoryReset(String key) {
        if (key == null) return false;
        for (String k : CLEARED_BY_HISTORY_RESET) if (key.equals(k)) return true;
        return false;
    }

    /** v0.4.8: true when the key is diagnostics state kept after [기록 비우기] and shown in the report. */
    static boolean keptForReport(String key) {
        if (key == null) return false;
        for (String k : KEPT_FOR_REPORT) if (key.equals(k)) return true;
        return false;
    }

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
                    at = Long.parseLong(atNode.num);  // v0.4.8: 1e300 / 1e309 / 999999999999999999999 are not plain longs
                } catch (NumberFormatException e) {
                    continue;
                }
                if (at <= 0L || at > MAX_AT_MS) continue;  // v0.4.8: MAX_AT_MS bound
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
        if (atMs > 0L && atMs <= MAX_AT_MS) {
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

    /**
     * v0.4.7 (cross-patch with PadCTS v1.3.7 / PadGuard v0.3.0): the failure kinds of an update check.
     * v0.4.9: the same classifier covers the download/engine/checksum failures too (checksum, sha256 mismatch,
     * too large, space, empty, incomplete, files, cache, version, interrupted, no address, digest disagreement).
     */
    static final int REASON_OTHER = 0, REASON_403 = 1, REASON_404 = 2, REASON_429 = 3, REASON_SERVER = 4, REASON_HTTP = 5,
            REASON_OFFLINE = 6, REASON_TIMEOUT = 7, REASON_TLS = 8, REASON_RELEASE = 9, REASON_URL = 10,
            REASON_CHECKSUM = 11, REASON_MISMATCH = 12, REASON_TOO_LARGE = 13, REASON_SPACE = 14, REASON_EMPTY = 15,
            REASON_INCOMPLETE = 16, REASON_FILES = 17, REASON_CACHE = 18, REASON_VERSION = 19, REASON_INTERRUPTED = 20,
            REASON_NO_URL = 21, REASON_DIGEST = 22;

    /**
     * The first HTTP status code of a reason — "HTTP 403 (GitHub API)", "HTTP 500", "IOException: HTTP 404" or
     * "redirect HTTP 404" — or 0 when there is none (100–599, three digits not followed by another digit).
     * v0.4.9 (PadCTS v1.3.9 · PadRemote v0.1.26 · PadFont v1.3.7 cross-patch): the scan finds "http " only at a word
     * start, so "myhttp 500" (an address that merely ends in "http") and "HTTPS 403" are refused instead of being
     * read as a GitHub status; a code inside a longer reason is still found.
     */
    static int httpCode(String rawError) {
        if (rawError == null || rawError.isEmpty()) return 0;
        final String lower = sanitizeError(rawError).toLowerCase(java.util.Locale.ROOT);
        int from = 0;
        while (from < lower.length()) {
            final int i = lower.indexOf("http ", from);
            if (i < 0) return 0;
            final boolean wordStart = i == 0 || !isWordChar(lower.charAt(i - 1));
            if (wordStart) {
                final int p = i + 5;
                if (p + 3 <= lower.length()) {
                    final char a = lower.charAt(p), b = lower.charAt(p + 1), c = lower.charAt(p + 2);
                    final boolean digits = a >= '0' && a <= '9' && b >= '0' && b <= '9' && c >= '0' && c <= '9';
                    final boolean end = p + 3 == lower.length() || lower.charAt(p + 3) < '0' || lower.charAt(p + 3) > '9';
                    if (digits && end) {
                        final int code = (a - '0') * 100 + (b - '0') * 10 + (c - '0');
                        if (code >= 100 && code <= 599) return code;
                    }
                }
            }
            from = i + 5;
        }
        return 0;
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
    }

    /**
     * True when the cleaned error text is nothing but this project's GitHub hosts (one or two of them joined by
     * " / ", commas or spaces) — a DNS failure whose message is only the host name (e.g. "UnknownHostException:
     * api.github.com"). v0.4.9 audit (PadRemote v0.1.26 cross-patch): at least one GitHub host must really be
     * present, so an error made only of separators (" / , ") is not misreported as offline.
     */
    private static boolean isHostOnlyOffline(String lower) {
        boolean anyHost = false;
        String rest = lower;
        for (String host : new String[]{"api.github.com", "github.com", "objects.githubusercontent.com",
                "release-assets.githubusercontent.com"}) {
            if (rest.contains(host)) {
                anyHost = true;
                rest = rest.replace(host, " ");
            }
        }
        if (!anyHost) return false;
        rest = rest.replace("/", " ").replace(",", " ").replace(" ", "");
        return rest.isEmpty();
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
        final String clean = sanitizeError(rawError);
        if (clean.isEmpty()) return REASON_OTHER;
        final int code = httpCode(clean);
        if (code > 0) {
            if (code == 403) return REASON_403;
            if (code == 404) return REASON_404;
            if (code == 429) return REASON_429;
            if (code >= 500 && code <= 599) return REASON_SERVER;
            return REASON_HTTP;
        }
        final String lower = clean.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("unknownhost") || lower.contains("connectexception") || lower.contains("noroutetohost")
                || lower.contains("network is unreachable") || lower.contains("unable to resolve host")
                || lower.contains("could not resolve host") || lower.contains("no address associated")
                || lower.contains("eai_noname") || lower.contains("failed to connect") || lower.contains("offline")
                || isHostOnlyOffline(lower))
            return REASON_OFFLINE;
        if (lower.contains("sockettimeout") || lower.contains("timed out") || lower.contains("timeout") || lower.contains("time out"))
            return REASON_TIMEOUT;
        if (lower.contains("ssl") || lower.contains("certificate") || lower.contains("certpath") || lower.contains("trust"))
            return REASON_TLS;
        if (clean.equals("json") || clean.startsWith("Bad") || clean.equals("tag") || clean.equals("no-apk-asset"))
            return REASON_RELEASE;
        // v0.4.9: download-phase tokens from UpdateFeed (downloadApk / downloadWithRetries / prepareApk / fetchEngine /
        // fetchShaResult / commitDownloaded)
        if (clean.equals("no-url") || clean.equals("no-sha-url")) return REASON_NO_URL;
        if (clean.equals("url") || clean.contains("check-url") || clean.contains("download-url") || lower.contains("redirect"))
            return REASON_URL;
        if (clean.equals("checksum")) return REASON_CHECKSUM;
        if (clean.equals("sha256 mismatch")) return REASON_MISMATCH;
        if (clean.equals("digest-disagree")) return REASON_DIGEST;
        if (clean.equals("too large") || clean.startsWith("too large:")) return REASON_TOO_LARGE;
        if (clean.equals("space") || clean.startsWith("space:")) return REASON_SPACE;
        if (clean.equals("empty")) return REASON_EMPTY;
        if (clean.startsWith("short ")) return REASON_INCOMPLETE;
        if (clean.equals("files")) return REASON_FILES;
        if (clean.equals("cache")) return REASON_CACHE;
        if (clean.equals("version")) return REASON_VERSION;
        if (clean.equals("interrupted")) return REASON_INTERRUPTED;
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
            case REASON_CHECKSUM: return Lang.s("s_dl_reason_checksum");
            case REASON_MISMATCH: return Lang.s("s_dl_reason_mismatch");
            case REASON_TOO_LARGE: return Lang.s("s_dl_reason_too_large");
            case REASON_SPACE: return Lang.s("s_dl_reason_space");
            case REASON_EMPTY: return Lang.s("s_dl_reason_empty");
            case REASON_INCOMPLETE: return Lang.s("s_dl_reason_incomplete");
            case REASON_FILES: return Lang.s("s_dl_reason_files");
            case REASON_CACHE: return Lang.s("s_dl_reason_cache");
            case REASON_VERSION: return Lang.s("s_dl_reason_version");
            case REASON_INTERRUPTED: return Lang.s("s_dl_reason_interrupted");
            case REASON_NO_URL: return Lang.s("s_dl_reason_no_url");
            case REASON_DIGEST: return Lang.s("s_dl_reason_digest");
            default: return clean;
        }
    }

    /**
     * v0.4.9: the unified Update.problem sentence of one failed download / checksum / engine download — the
     * classified reason in the resolved language inside "받지 못했습니다. %1$s · 기존 APK는 보존됩니다." (or the
     * plain retry sentence when the reason is empty). Six languages; never throws.
     */
    static String downloadProblem(String rawWhy) {
        final String clean = sanitizeError(rawWhy);
        if (clean.isEmpty() || clean.equals("download")) return Lang.s("s_dl_failed_plain");
        final String reason = reasonText(clean);
        return reason.isEmpty() ? Lang.s("s_dl_failed_plain") : Lang.f("s_dl_failed", reason);
    }

    /**
     * v0.4.9: a short label of one failure reason for the frequency summary — "HTTP 403", the localized short word
     * for offline / timeout / release / url, or a short download kind word. "" for an empty reason.
     */
    static String reasonLabel(String rawError) {
        final String clean = sanitizeError(rawError);
        if (clean.isEmpty()) return "";
        switch (reasonKind(clean)) {
            case REASON_403: return "HTTP 403";
            case REASON_404: return "HTTP 404";
            case REASON_429: return "HTTP 429";
            case REASON_SERVER:
            case REASON_HTTP: return "HTTP " + httpCode(clean);
            case REASON_OFFLINE: return Lang.s("s_upd_short_offline");
            case REASON_TIMEOUT: return Lang.s("s_upd_short_timeout");
            case REASON_TLS: return "TLS";
            case REASON_RELEASE: return Lang.s("s_upd_short_release");
            case REASON_URL:
            case REASON_NO_URL: return Lang.s("s_upd_short_url");
            case REASON_CHECKSUM: return Lang.s("s_upd_short_checksum");
            case REASON_MISMATCH:
            case REASON_DIGEST: return Lang.s("s_upd_short_mismatch");
            case REASON_TOO_LARGE: return Lang.s("s_upd_short_too_large");
            case REASON_SPACE: return Lang.s("s_upd_short_space");
            case REASON_EMPTY: return Lang.s("s_upd_short_empty");
            case REASON_INCOMPLETE: return Lang.s("s_upd_short_incomplete");
            case REASON_FILES:
            case REASON_CACHE: return Lang.s("s_upd_short_files");
            case REASON_VERSION: return Lang.s("s_upd_short_version");
            case REASON_INTERRUPTED: return Lang.s("s_upd_short_interrupted");
            default: return Lang.s("s_upd_short_other");
        }
    }

    /** The whole card block: a title line with the count and one bullet line per record; "" when there is none. */
    static String block(List<Record> records) {
        return block(records, FILTER_ALL);
    }

    /**
     * v0.5.0: the card block for one filter chip — only the matching records as bullets (up to MAX_RECORDS), the
     * filter-specific empty note when nothing matches, and the title with the number of lines actually shown.
     * "" when there is no valid record at all.
     */
    static String block(List<Record> records, int filter) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final List<Record> show = filtered(all, filter);
        if (show.isEmpty()) return filterEmpty(filter);
        // v0.4.5: the title counts the lines actually shown (never more than MAX_RECORDS)
        final StringBuilder b = new StringBuilder(Lang.f("s_update_history_title", show.size()));
        for (Record r : show) b.append('\n').append('\u2022').append(' ').append(line(r));
        return b.toString();
    }

    /** v0.5.0: the valid records that match one filter chip (FILTER_ALL / FILTER_OK / FILTER_FAIL), order kept. */
    static List<Record> filtered(List<Record> records, int filter) {
        final List<Record> out = new ArrayList<>(MAX_RECORDS);
        for (Record r : kept(records)) {
            if (filter == FILTER_OK && !r.ok) continue;
            if (filter == FILTER_FAIL && r.ok) continue;
            out.add(r);
        }
        return out;
    }

    /** v0.5.0: counts over the shown history — { all, success, failure } (never more than MAX_RECORDS). */
    static int[] filterCounts(List<Record> records) {
        final List<Record> all = kept(records);
        int ok = 0;
        for (Record r : all) if (r.ok) ++ok;
        return new int[]{all.size(), ok, all.size() - ok};
    }

    /** v0.5.0: the six-language label of one filter chip with its count, e.g. "전체 5" / "성공 2" / "실패 3". */
    static String filterLabel(int filter, int count) {
        final int n = Math.max(0, Math.min(MAX_RECORDS, count));
        if (filter == FILTER_OK) return Lang.f("s_upd_filter_ok", n);
        if (filter == FILTER_FAIL) return Lang.f("s_upd_filter_fail", n);
        return Lang.f("s_upd_filter_all", n);
    }

    /** v0.5.0: the empty-state sentence of one filter chip; "" for FILTER_ALL (an empty all-list shows no card). */
    static String filterEmpty(int filter) {
        if (filter == FILTER_OK) return Lang.s("s_upd_filter_none_ok");
        if (filter == FILTER_FAIL) return Lang.s("s_upd_filter_none_fail");
        return "";
    }

    /**
     * v0.5.0: the TalkBack text of one filter chip — its label and count plus the selected state in the resolved
     * language, so the chosen filter is spoken even where a chip is re-read after its count changes.
     */
    static String filterDescription(int filter, String label, boolean selected) {
        final String l = label == null ? filterLabel(filter, 0) : label;
        return l + ", " + Lang.s(selected ? "s_upd_filter_selected" : "s_upd_filter_not_selected");
    }

    /** v0.4.9: the non-null records shown on the card (at most MAX_RECORDS, order kept). */
    private static List<Record> kept(List<Record> records) {
        final List<Record> keep = new ArrayList<>(MAX_RECORDS);
        if (records == null) return keep;
        for (Record r : records) {
            if (r == null || keep.size() >= MAX_RECORDS) continue;
            keep.add(r);
        }
        return keep;
    }

    /**
     * v0.4.9: one summary line over the shown records — success / failure counts and the failure reason frequency,
     * most frequent first: "성공 2 · 실패 1 · 사유별 시간 초과 ×1 · HTTP 403 ×1" (six languages). Failures with no
     * reason count as "기타 ×N"; unknown raw text is never printed here. "" when there is no valid record.
     */
    static String summaryLine(List<Record> records) {
        final List<Record> keep = kept(records);
        if (keep.isEmpty()) return "";
        int ok = 0;
        final java.util.LinkedHashMap<Integer, int[]> counts = new java.util.LinkedHashMap<>();
        final java.util.HashMap<Integer, String> samples = new java.util.HashMap<>();
        for (Record r : keep) {
            if (r.ok) {
                ++ok;
                continue;
            }
            final String clean = sanitizeError(r.error);
            final int kind = reasonKind(clean);
            final int[] n = counts.get(kind);
            if (n == null) {
                counts.put(kind, new int[]{1});
                samples.put(kind, clean);
            } else {
                ++n[0];
            }
        }
        final int fail = keep.size() - ok;
        String out = Lang.f("s_update_summary", ok, fail);
        if (fail > 0) {
            final List<Integer> kinds = new ArrayList<>(counts.keySet());
            kinds.sort((a, b) -> Integer.compare(counts.get(b)[0], counts.get(a)[0]));  // stable: ties keep first-seen order
            final StringBuilder b = new StringBuilder();
            for (int kind : kinds) {
                if (b.length() > 0) b.append(" \u00b7 ");
                final String label = kind == REASON_OTHER ? Lang.s("s_upd_short_other") : reasonLabel(samples.get(kind));
                b.append(label).append(" \u00d7").append(counts.get(kind)[0]);
            }
            out += " \u00b7 " + Lang.f("s_update_summary_reasons", b.toString());
        }
        return out;
    }

    /**
     * v0.4.9: one next-action hint for the newest failure in the shown records (six languages): offline, HTTP 403
     * (GitHub API rate limit) and timeout get a concrete sentence; any other failure gives "" (no made-up advice).
     * A list with no failure gives "".
     */
    static String nextActionLine(List<Record> records) {
        for (Record r : kept(records)) {
            if (r.ok) continue;
            switch (reasonKind(sanitizeError(r.error))) {
                case REASON_OFFLINE: return Lang.s("s_upd_next_offline");
                case REASON_403: return Lang.s("s_upd_next_403");
                case REASON_TIMEOUT: return Lang.s("s_upd_next_timeout");
                default: return "";
            }
        }
        return "";
    }

    /**
     * v0.4.9: the whole card block — the v0.4.5 title + bullet lines, then the summary line (summaryLine) and the
     * next-action line (nextActionLine) when there is one. "" when there is no valid record. The bullet block itself
     * (block) is unchanged so older tests and layouts still match it.
     */
    static String historyCard(List<Record> records) {
        return historyCard(records, FILTER_ALL);
    }

    /**
     * v0.5.0: the whole card block for one filter chip. The bullet lines follow the chosen filter (or the filter's
     * empty-state note), while the summary line and the next-action hint are ALWAYS computed over all shown records
     * — a filter never changes the counts or hides a failure's advice.
     */
    static String historyCard(List<Record> records, int filter) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final String b = block(all, filter);
        String out = b;
        final String sum = summaryLine(all);
        if (!sum.isEmpty()) out += "\n" + sum;
        final String next = nextActionLine(all);
        if (!next.isEmpty()) out += "\n" + next;
        return out;
    }

    /**
     * v0.5.0: the check-history part of the unified diagnostic report — every shown record as one cleaned, clipped
     * line, then the summary and next action, each on its own line. "" when there is no valid record.
     */
    static String reportBlock(List<Record> records) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final StringBuilder b = new StringBuilder(clipLine(Lang.f("s_update_history_title", all.size())));
        for (Record r : all) b.append('\n').append("\u2022 ").append(clipLine(line(r)));
        final String sum = summaryLine(all);
        if (!sum.isEmpty()) b.append('\n').append(clipLine(sum));
        final String next = nextActionLine(all);
        if (!next.isEmpty()) b.append('\n').append(clipLine(next));
        return b.toString();
    }

    /** v0.5.0: one report line — cleaned of controls/FORMAT and clipped to 200 characters (surrogate safe). */
    private static String clipLine(String s) {
        return Vrr.clip(Vrr.clean(s), 200);
    }

    /**
     * v0.4.9: one card/report line for the last download result — "받기 결과 · 받기 완료 · 12-29 20:10:00" or
     * "받기 결과 · 받지 못함 · 12-29 20:10:00 — <classified six-language reason>". "" for a time outside the sane
     * clock range. The same block is shown on the card, stored under KEY_DOWNLOAD_* and printed in the report.
     */
    static String downloadResultBlock(boolean ok, long atMs, String rawMessage) {
        return downloadResultBlock(ok, atMs, rawMessage, -1L, 0);
    }

    /**
     * v0.5.0: the same line with the download's elapsed time and try count — "... · 12-29 20:10:00 · 1.2초 · 2회 시도"
     * (or "... · 850 ms · 1회 시도"), then the dash and the classified reason on a failure. A negative or over
     * MAX_DURATION_MS time and a try count outside 1..MAX_ATTEMPTS are omitted instead of shown as a guess. A cached
     * APK (0 tries) shows only the elapsed time. The three-argument form keeps the v0.4.9 line unchanged.
     */
    static String downloadResultBlock(boolean ok, long atMs, String rawMessage, long elapsedMs, int attempts) {
        if (atMs <= 0L || atMs > MAX_AT_MS) return "";
        final String reason = ok ? "" : reasonText(rawMessage);
        final String dur = durationText(elapsedMs);
        final String att = attemptText(attempts);
        return Lang.s("s_download_result") + " \u00b7 " + Lang.s(ok ? "s_download_ok" : "s_download_failed")
                + " \u00b7 " + Vrr.time(atMs) + (dur.isEmpty() ? "" : " \u00b7 " + dur)
                + (att.isEmpty() ? "" : " \u00b7 " + att) + (reason.isEmpty() ? "" : " \u2014 " + reason);
    }

    /** v0.5.0: elapsed time text — "850 ms" under one second, "1.2초" (six languages) from one second; "" when out of range. */
    static String durationText(long ms) {
        if (ms < 0L || ms > MAX_DURATION_MS) return "";
        if (ms < 1000L) return Lang.f("s_dur_ms", ms);
        return Lang.f("s_dur_sec", String.format(java.util.Locale.ROOT, "%.1f", ms / 1000.0));
    }

    /** v0.5.0: try count text ("2회 시도", six languages); "" for 0 (cached reuse / not attempted) or out of range. */
    static String attemptText(int attempts) {
        if (attempts < 1 || attempts > MAX_ATTEMPTS) return "";
        return Lang.f("s_dl_attempts", attempts);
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

    // ------------------------------------------------------------------ v0.4.8: install failure classification

    /** v0.4.8: install failure message kinds from PackageInstaller's EXTRA_STATUS_MESSAGE ("INSTALL_FAILED_*"). */
    static final int INST_OTHER = 0, INST_STORAGE = 1, INST_SIGNATURE = 2, INST_DOWNGRADE = 3, INST_CONFLICT = 4,
            INST_INVALID_APK = 5, INST_RESTRICTED = 6, INST_VERIFY = 7, INST_SESSION = 8, INST_ABORTED = 9;

    /**
     * v0.4.8: sorts one PackageInstaller failure message into a kind so the card, the problem line and the report can
     * say it in the user's language instead of showing "INSTALL_FAILED_UPDATE_INCOMPATIBLE" raw:
     * storage (INSUFFICIENT_STORAGE / STORAGE_FULL / no space), signature (UPDATE_INCOMPATIBLE /
     * INCONSISTENT_CERTIFICATES / SHARED_USER_INCOMPATIBLE / *_SIGNATURE* / *CERTIFICATE*), downgrade
     * (VERSION_DOWNGRADE / PERMISSION_MODEL_DOWNGRADE), conflict (ALREADY_EXISTS / DUPLICATE_PACKAGE /
     * CONFLICTING_PROVIDER / PACKAGE_CHANGED / UID_CHANGED), invalid APK (INVALID_APK / INVALID_URI / DEXOPT /
     * OLDER_SDK / NEWER_SDK / TEST_ONLY / CPU_ABI / NO_MATCHING_ABIS / MISSING_FEATURE / MISSING_SHARED_LIBRARY /
     * INVALID_INSTALL_LOCATION / MEDIA_UNAVAILABLE / CONTAINER_ERROR), aborted (INSTALL_FAILED_ABORTED /
     * USER_REJECTED), restricted (USER_RESTRICTED / BLOCKED), verify (VERIFICATION_TIMEOUT / VERIFICATION_FAILURE),
     * session/internal (SESSION_INVALID / TOO_MANY_SESSIONS / INTERNAL_ERROR). Anything else is INST_OTHER.
     */
    static int installReasonKind(String rawMessage) {
        if (rawMessage == null || rawMessage.isEmpty()) return INST_OTHER;
        final String u = rawMessage.toUpperCase(java.util.Locale.ROOT);
        if (u.contains("INSUFFICIENT_STORAGE") || u.contains("STORAGE_FULL") || u.contains("NO SPACE LEFT") || u.contains("ENOSPC"))
            return INST_STORAGE;
        if (u.contains("UPDATE_INCOMPATIBLE") || u.contains("INCONSISTENT_CERTIFICATES") || u.contains("SHARED_USER_INCOMPATIBLE")
                || u.contains("SIGNATURE") || u.contains("CERTIFICATE"))
            return INST_SIGNATURE;
        if (u.contains("VERSION_DOWNGRADE") || u.contains("PERMISSION_MODEL_DOWNGRADE")) return INST_DOWNGRADE;
        if (u.contains("ALREADY_EXISTS") || u.contains("DUPLICATE_PACKAGE") || u.contains("CONFLICTING_PROVIDER")
                || u.contains("PACKAGE_CHANGED") || u.contains("UID_CHANGED"))
            return INST_CONFLICT;
        if (u.contains("INVALID_APK") || u.contains("INVALID_URI") || u.contains("DEXOPT") || u.contains("OLDER_SDK")
                || u.contains("NEWER_SDK") || u.contains("TEST_ONLY") || u.contains("CPU_ABI") || u.contains("NO_MATCHING_ABIS")
                || u.contains("MISSING_FEATURE") || u.contains("MISSING_SHARED_LIBRARY") || u.contains("INVALID_INSTALL_LOCATION")
                || u.contains("MEDIA_UNAVAILABLE") || u.contains("CONTAINER_ERROR"))
            return INST_INVALID_APK;
        if (u.contains("INSTALL_FAILED_ABORTED") || u.contains("USER_REJECTED")) return INST_ABORTED;
        if (u.contains("USER_RESTRICTED") || u.contains("BLOCKED")) return INST_RESTRICTED;
        if (u.contains("VERIFICATION_TIMEOUT") || u.contains("VERIFICATION_FAILURE") || u.contains("VERIFY")) return INST_VERIFY;
        if (u.contains("SESSION_INVALID") || u.contains("TOO_MANY_SESSIONS") || u.contains("INTERNAL_ERROR")) return INST_SESSION;
        return INST_OTHER;
    }

    /**
     * v0.4.8: the card text of one PackageInstaller failure message: the localized sentence of its kind (six
     * languages), or the sanitized raw message for an unknown reason. "" for an empty or fully stripped message.
     */
    static String installReasonText(String rawMessage) {
        final String clean = sanitizeError(rawMessage);
        if (clean.isEmpty()) return "";
        switch (installReasonKind(clean)) {
            case INST_STORAGE: return Lang.s("s_install_reason_storage");
            case INST_SIGNATURE: return Lang.s("s_install_reason_signature");
            case INST_DOWNGRADE: return Lang.s("s_install_reason_downgrade");
            case INST_CONFLICT: return Lang.s("s_install_reason_conflict");
            case INST_INVALID_APK: return Lang.s("s_install_reason_invalid_apk");
            case INST_RESTRICTED: return Lang.s("s_install_reason_restricted");
            case INST_VERIFY: return Lang.s("s_install_reason_verify");
            case INST_SESSION: return Lang.s("s_install_reason_session");
            case INST_ABORTED: return Lang.s("s_install_reason_aborted");
            default: return clean;
        }
    }

    /**
     * v0.4.6: one card line for the last install result Update.Result received — "설치 결과 · 설치 완료 · 12-29 18:40:12"
     * (success / canceled / refused by device policy / failed, with the reason when there is one). "" for
     * PENDING_USER_ACTION or a time outside the sane clock range. Never throws.
     * v0.4.8: a failed install's raw EXTRA_STATUS_MESSAGE (INSTALL_FAILED_*) goes through installReasonText, so the
     * card shows a six-language sentence instead of the raw PackageInstaller code, and any raw text is sanitized.
     * The same block is what the diagnostic report prints (UpdateHistory.KEPT_FOR_REPORT), so card and report can
     * never disagree.
     */
    static String installResultBlock(int status, long atMs, String rawMessage) {
        if (status == INSTALL_PENDING || atMs <= 0L || atMs > MAX_AT_MS) return "";
        final String reason = status == INSTALL_SUCCESS || status == INSTALL_ABORTED ? "" : installReasonText(rawMessage);
        return Lang.s("s_install_result") + " \u00b7 " + installKind(status) + " \u00b7 " + Vrr.time(atMs)
                + (reason.isEmpty() ? "" : " \u2014 " + reason);
    }

    /** v0.4.6: the stored last update check record (last_check / last_ok / last_error) as one line, or "" when none. */
    static String lastSummary(long atMs, boolean ok, String rawError) {
        if (atMs <= 0L || atMs > MAX_AT_MS) return "";
        return line(new Record(ok, atMs, ok ? "" : sanitizeError(rawError)));
    }
}
