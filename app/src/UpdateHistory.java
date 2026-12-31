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
    /** Entries kept for the card (v0.6.0: ten lines, was five; v0.5.0: five, was three). */
    static final int MAX_RECORDS = 10;
    /** Longest failure reason on one line (surrogate-safe clip with an ellipsis). */
    static final int MAX_ERROR_CHARS = 120;
    /** v0.5.3 (PadCTS v1.3.11 · PadGuard v0.3.5 parity): longest failure detail kept for the detail dialog (400, surrogate safe). */
    static final int MAX_DETAIL_CHARS = 400;
    /**
     * v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 · PadGuard v0.3.13 parity): failure classification reads the full stored
     * detail up to this many characters (the detail cap), not the 120-char card label — a status or TLS cue past the
     * card label still picks the right class, chip and next step.
     */
    static final int MAX_CLASSIFY_CHARS = MAX_DETAIL_CHARS;
    /** v0.6.3 (PadCTS v1.3.23 · PadFont v1.3.19 · PadGuard v0.3.12 · PadRemote v0.1.39 parity): longest stored filter value accepted (the longest real key is "11"). */
    static final int MAX_FILTER_CHARS = 16;
    /** v0.5.5: how many leading hex digits of an expected / actual SHA-256 the failure detail shows. */
    static final int SHA_PREFIX_CHARS = 8;
    /** v0.5.5: the most hex digits kept for one stored expected / actual SHA-256. */
    static final int MAX_SHA_STORE_CHARS = 16;
    /**
     * Stored history text longer than this is treated as damaged and not read.
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): raised 4,096 → 16,384 for ten records. With ten records the
     * worst valid value is 10 x (41 JSON chars + 120 chars escaped to 6 chars each by Vrr.q) + separators ≈ 7.6 KB,
     * which fits this 16,384 cap; {@link #append} drops the oldest record when a value would still exceed the cap, so
     * a stored history always reads back. Existing 3- and 5-record values parse unchanged.
     */
    static final int MAX_RAW_CHARS = 16384;
    /** v0.5.0: the history filter chips — all / only successes / only failures. */
    static final int FILTER_ALL = 0, FILTER_OK = 1, FILTER_FAIL = 2;
    /**
     * v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): the download-history failure-class filters — HTTP 403,
     * timeout, checksum, damaged checksum file and storage space. Used only by the download history (the check
     * history keeps ALL/OK/FAIL); the stored values are "3".."7" so the older "1"/"2" choices still read back.
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): HTTP 5xx ("8") and every other failure ("9", 그 밖의 실패) join
     * the classes, so every failed (not canceled) download belongs to exactly one failure-class chip.
     */
    static final int FILTER_HTTP_403 = 3, FILTER_TIMEOUT = 4, FILTER_CHECKSUM = 5, FILTER_SHA_ASSET = 6, FILTER_SPACE = 7,
            FILTER_HTTP_5XX = 8, FILTER_OTHER = 9;
    /** v0.6.1 (PayCal v0.6.6 parity): the offline failure class of the check history (stored "10"). */
    static final int FILTER_OFFLINE = 10;
    /**
     * v0.6.4 (PayCal v0.6.9 parity): the TLS (security connection) failure class gets its own chip and count
     * (stored "11") instead of hiding in 그 밖의 실패 — both the check and the download history use it.
     */
    static final int FILTER_TLS = 11;
    static final int[] DOWNLOAD_CATEGORY_FILTERS = {FILTER_HTTP_403, FILTER_HTTP_5XX, FILTER_TIMEOUT, FILTER_CHECKSUM,
            FILTER_SHA_ASSET, FILTER_SPACE, FILTER_TLS, FILTER_OTHER};
    /**
     * v0.6.1 (PayCal v0.6.6 parity): the check-history failure-class filters — HTTP 403, HTTP 5xx, timeout, offline,
     * TLS (v0.6.4) and every other failure. Every failed check belongs to exactly one of the six classes.
     */
    static final int[] CHECK_CATEGORY_FILTERS = {FILTER_HTTP_403, FILTER_HTTP_5XX, FILTER_TIMEOUT, FILTER_OFFLINE,
            FILTER_TLS, FILTER_OTHER};
    /**
     * v0.5.9: how the waiting APK's signing key compares with the installed app — none (no readable key), match
     * (서명 일치), differ (서명 불일치) or unknown (the installed key could not be read).
     */
    static final int SIGNER_NONE = 0, SIGNER_MATCH = 1, SIGNER_DIFFER = 2, SIGNER_UNKNOWN = 3;
    /** v0.5.1: persisted filter choice ("1" success, "2" failure; absent = all) — survives pause, rebuild and restart. */
    static final String KEY_HISTORY_FILTER = "update_history_filter";
    /** v0.5.1: recent download-result history (up to MAX_DOWNLOAD_RECORDS, newest first). */
    static final String KEY_DOWNLOAD_HISTORY = "download_history";
    /** v0.5.2: persisted filter choice of the download history ("1" success, "2" failure; absent = all). */
    static final String KEY_DOWNLOAD_HISTORY_FILTER = "download_history_filter";
    /** v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): recent download results kept, ten (was three). */
    static final int MAX_DOWNLOAD_RECORDS = 10;
    /**
     * v0.5.1: stored download history longer than this is damaged and not read.
     * v0.5.3 audit: each of the three records now also carries a 400-char detail (escaped up to 6x by JSON quoting), so
     * the old 4,096 cap could silently drop the whole history once details were saved — raised to 16,384 (worst case
     * about 9,600) and pinned by a round-trip test.
     * v0.6.0: with ten records the worst valid value is 10 x (error 120 + detail 400, each escaped 2x at most +
     * keys/digests) ≈ 11.5 KB, inside this 16,384 cap; {@link #appendDownload} drops the oldest record if a value
     * would still exceed the cap. Existing 3-record JSON without detail/sha keys parses unchanged.
     */
    static final int MAX_DOWNLOAD_RAW_CHARS = 16384;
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
    /** v0.5.1: [기록 비우기] also forgets the saved filter choice (it returns to 전체 with the empty history). */
    static final String[] CLEARED_BY_HISTORY_RESET = {KEY_HISTORY, KEY_HISTORY_FILTER};
    static final String[] KEPT_FOR_REPORT = {KEY_LAST_CHECK, KEY_LAST_OK, KEY_LAST_ERROR, KEY_INSTALL_STATUS,
            KEY_INSTALL_AT, KEY_INSTALL_MSG, KEY_DOWNLOAD_OK, KEY_DOWNLOAD_AT, KEY_DOWNLOAD_MSG, KEY_DOWNLOAD_MS,
            KEY_DOWNLOAD_TRY, KEY_DOWNLOAD_HISTORY};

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
     * Vrr.sanitizeReleaseNotes, newlines/tabs and space runs fold to a single space, tokens and signatures are
     * masked by {@link #maskTokens(String)} and the result is clipped to MAX_ERROR_CHARS characters. Never null.
     * v0.5.3: the shared cleaning lives in {@link #sanitizeBase(String)} so the 400-char detail uses the same path.
     */
    static String sanitizeError(String raw) {
        return clipClean(sanitizeBase(raw), MAX_ERROR_CHARS);
    }

    /**
     * v0.5.5: cleans one expected or received SHA-256 — only hex digits are kept (lower-cased) and at most
     * MAX_SHA_STORE_CHARS of them, so a tampered or foreign string can never smuggle anything else into the
     * failure detail or the stored history. "" when there is no hex digit at all.
     */
    static String cleanSha(String raw) {
        if (raw == null) return "";
        final StringBuilder b = new StringBuilder(MAX_SHA_STORE_CHARS);
        for (int i = 0; i < raw.length() && b.length() < MAX_SHA_STORE_CHARS; ++i) {
            final char c = Character.toLowerCase(raw.charAt(i));
            if ((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) b.append(c);
        }
        return b.toString();
    }

    /**
     * v0.5.5: the short front summary of one SHA-256 — its first SHA_PREFIX_CHARS hex digits plus one ellipsis (the
     * rest is masked) — or "" when there is no hex digit. Always at most SHA_PREFIX_CHARS + 1 characters.
     */
    static String shaPrefix(String raw) {
        final String hex = cleanSha(raw);
        if (hex.isEmpty()) return "";
        return hex.substring(0, Math.min(SHA_PREFIX_CHARS, hex.length())) + "\u2026";
    }

    /**
     * v0.5.5: one summary line comparing the expected and the received SHA-256 prefixes ("SHA 기대 a1b2c3d4… ·
     * 실제 9f8e7d6c…", six languages), or "" when either side is missing so no partial line is ever shown.
     */
    static String shaSummaryLine(String expected, String actual) {
        final String e = shaPrefix(expected), a = shaPrefix(actual);
        if (e.isEmpty() || a.isEmpty()) return "";
        return Lang.f("s_dl_detail_sha", e, a);
    }

    /**
     * v0.5.6: the separate label of a digest-disagree failure — the API digest and the published .sha256 asset are
     * two different published values, not an expected and a downloaded file, so the line names which is which
     * ("API 다이제스트 a1b2c3d4… · 체크섬 9f8e7d6c…", six languages, s_dl_detail_sha_api). Same masking and length
     * rules as {@link #shaSummaryLine(String, String)}; "" when either side is missing.
     */
    static String shaApiSummaryLine(String apiDigest, String checksumAsset) {
        final String e = shaPrefix(apiDigest), a = shaPrefix(checksumAsset);
        if (e.isEmpty() || a.isEmpty()) return "";
        return Lang.f("s_dl_detail_sha_api", e, a);
    }

    /** v0.5.7: longest file name shown in the pending-file summary / success detail (surrogate safe). */
    static final int MAX_FILE_CHARS = 80;

    /** v0.5.7: one safe single-line file name — cleaned, token-masked, clipped to MAX_FILE_CHARS. */
    static String cleanFile(String raw) {
        if (raw == null) return "";
        return clipClean(sanitizeBase(raw), MAX_FILE_CHARS);
    }

    /**
     * v0.6.2 (PadCTS v1.3.21 · PadFont v1.3.18 PendingMeta parity): one line of the waiting APK's archive metadata —
     * "versionCode 62 · minSdk 31". Unknown (0) parts are omitted ("" when neither is known); absurd values clamp.
     */
    static String pendingMetaLine(long versionCode, int minSdk) {
        final StringBuilder b = new StringBuilder();
        if (versionCode > 0L) b.append("versionCode ").append(Math.min(versionCode, 9_999_999_999L));
        if (minSdk > 0) {
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append("minSdk ").append(Math.min(minSdk, 999));
        }
        return b.toString();
    }

    /**
     * v0.6.6 (NextStop v0.1.43 parity): the localized waiting-APK info line of the diagnostic report —
     * "대기 APK 정보 · versionCode 66 · minSdk 31" (six languages, s_pending_meta_info); "" when both fields are
     * unknown (0), so a missing archive never prints an invented line.
     */
    static String pendingMetaInfoLine(long versionCode, int minSdk) {
        final String meta = pendingMetaLine(versionCode, minSdk);
        return meta.isEmpty() ? "" : Lang.f("s_pending_meta_info", meta);
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 parity): the advance notice for the waiting APK when its manifest metadata
     * says the install cannot help or cannot run on this device — the APK's minSdk is higher than the device SDK, or
     * its versionCode equals the installed app's (installing changes nothing). "" when both are fine or unknown
     * (0), so a missing value never raises a false alarm. The minSdk notice wins when both apply.
     */
    static String pendingCompatNotice(int minSdk, long versionCode, int deviceSdk, long installedVersionCode) {
        if (minSdk > 0 && deviceSdk > 0 && minSdk > deviceSdk) {
            return Lang.f("s_pending_warn_minsdk", Math.min(minSdk, 999), Math.min(deviceSdk, 999));
        }
        if (versionCode > 0L && installedVersionCode > 0L && versionCode == installedVersionCode) {
            return Lang.f("s_pending_warn_same", Math.min(versionCode, 9_999_999_999L));
        }
        return "";
    }

    /**
     * v0.6.4 (PayCal v0.6.9 parity): the reason the waiting APK cannot be installed, decided before the installer
     * opens — a blocking {@link InstallCheck} reason (signer_mismatch · downgrade · package_mismatch), a minSdk above
     * this device's API ("minsdk"), or the same versionCode as the installed app ("same", installing changes
     * nothing). "" when installing can proceed or the values are unknown (0), so a missing value never blocks.
     * The card waiting line and the update dialog's install button state both read this one decision.
     */
    static String pendingInstallBlock(String blockReason, int minSdk, long archiveVersionCode, int deviceSdk,
            long installedVersionCode) {
        if (InstallCheck.SIGNER_MISMATCH.equals(blockReason) || InstallCheck.DOWNGRADE.equals(blockReason)
                || InstallCheck.PACKAGE_MISMATCH.equals(blockReason)) return blockReason;
        if (minSdk > 0 && deviceSdk > 0 && minSdk > deviceSdk) return "minsdk";
        if (archiveVersionCode > 0L && installedVersionCode > 0L && archiveVersionCode == installedVersionCode) return "same";
        return "";
    }

    /**
     * v0.6.4: the card/popup line naming a blocking InstallCheck reason — "이 파일은 설치할 수 없어요 · 서명 불일치."
     * (six languages, s_pending_warn_block with the short reason label). "" for OK, "", "minsdk" or "same" (the
     * compatibility notice already names those).
     */
    static String pendingInstallBlockNotice(String blockReason) {
        final String key = InstallCheck.shortKey(blockReason);
        return key.isEmpty() ? "" : Lang.f("s_pending_warn_block", Lang.s(key));
    }

    /** v0.6.4: the [파일 지우기] hint under a blocked waiting APK — "…[파일 지우기]로 지우고 공식 릴리스를 다시 확인해 주세요." */
    static String pendingDeleteHint() {
        return Lang.s("s_pending_delete_hint");
    }

    /**
     * v1.0.0 (v0.6.7 후보 1): after [파일 지우기], offer one fresh [업데이트 확인] only when the file just removed was
     * a blocked waiting APK (InstallCheck reason · minSdk above this device · same versionCode) and the delete really
     * succeeded. A plain delete of a good or unreadable file never nags, and a failed delete offers nothing.
     */
    static boolean afterDeleteRecheck(boolean wasBlocked, boolean deleted) {
        return wasBlocked && deleted;
    }

    /** v1.0.0: the dialog body of the post-delete re-check offer (six languages, s_after_delete_recheck_body); "" when no offer is made. */
    static String afterDeleteRecheckBody(boolean wasBlocked, boolean deleted) {
        return afterDeleteRecheck(wasBlocked, deleted) ? Lang.s("s_after_delete_recheck_body") : "";
    }

    /**
     * v1.0.0 (v0.6.7 후보 2): the blocking install reason line of the unified diagnostic report for the waiting APK —
     * "설치 차단: 이 파일은 설치할 수 없어요 · 서명 불일치 — [파일 지우기]로 지우고 공식 릴리스를 다시 확인해 주세요."
     * (s_report_pending_block with the short InstallCheck label). "" for OK / "" and for the minSdk / same versionCode
     * cases, which the pre-install notice line (pendingCompatNotice) already names — never two lines for one cause.
     */
    static String pendingBlockReportLine(String blockReason) {
        final String key = InstallCheck.shortKey(blockReason);
        return key.isEmpty() ? "" : Lang.f("s_report_pending_block", Lang.s(key));
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): one line describing the verified update APK waiting on disk
     * — "받아 둔 업데이트 파일 · SmoothOS-0.5.7.apk · 1.07 MB · SHA-256 ecbb201c4fd3…" (six languages,
     * s_dl_pending_file). The decimal size (formatBytes: KB/MB/GB/TB) and the first-12-hex digest are omitted
     * when unknown; "" when the file name is empty.
     */
    static String pendingSummary(String name, long sizeBytes, String sha256) {
        final String file = cleanFile(name);
        if (file.isEmpty()) return "";
        final StringBuilder sb = new StringBuilder(Lang.s("s_dl_pending_file")).append(" \u00b7 ").append(file);
        if (sizeBytes > 0L) {
            final String size = Vrr.formatBytes(sizeBytes);
            if (!size.isEmpty()) sb.append(" \u00b7 ").append(size);
        }
        final String sha = Vrr.isSha256Hex(sha256) ? Vrr.shortSha(sha256.trim().toLowerCase(java.util.Locale.ROOT)) : "";
        if (!sha.isEmpty()) sb.append(" \u00b7 SHA-256 ").append(sha);
        return sb.toString();
    }

    /**
     * v0.5.7: the cause code of a damaged .sha256 asset token ("sha-asset:len65" -> "len65") — len65, name, two,
     * empty or format (unknown / missing cause reads as format). "" for any other error.
     */
    static String shaAssetCause(String rawError) {
        final String clean = sanitizeError(rawError);
        if (!clean.startsWith("sha-asset")) return "";
        String rest = clean.substring("sha-asset".length());
        if (rest.startsWith(":")) rest = rest.substring(1);
        if (rest.equals("len65") || rest.equals("name") || rest.equals("two") || rest.equals("empty")) return rest;
        return "format";
    }

    /**
     * v0.5.7: the cause summary line of a damaged .sha256 asset failure — "체크섬 파일 손상 · 원인: 65자 해시" (six
     * languages, s_dl_detail_sha_asset) with the localized cause word; "" for any other error.
     */
    static String shaAssetSummaryLine(String rawError) {
        final String cause = shaAssetCause(rawError);
        if (cause.isEmpty()) return "";
        return Lang.f("s_dl_detail_sha_asset", Lang.s("s_dl_sha_asset_" + cause));
    }

    /**
     * v0.5.3 (PadCTS v1.3.11 · PadGuard v0.3.5 parity): the full failure reason for the detail dialog — the same
     * cleaning and token masking as {@link #sanitizeError(String)}, clipped to MAX_DETAIL_CHARS (400, surrogate safe).
     */
    static String sanitizeDetail(String raw) {
        return clipClean(sanitizeBase(raw), MAX_DETAIL_CHARS);
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 · PadGuard v0.3.13 parity): the cleaned, token-masked failure text used
     * ONLY for classification — up to MAX_CLASSIFY_CHARS (400) so a status or TLS cue past the 120-char card label is
     * still classified. The card label ({@link #sanitizeError(String)}) stays 120 chars. Never null.
     */
    static String classifyText(String raw) {
        return clipClean(sanitizeBase(raw), MAX_CLASSIFY_CHARS);
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 parity): the failure text one download record is classified by — the
     * stored detail (up to 400 chars) when present, otherwise the card error. "" for null or a successful record.
     */
    static String classifySource(DownloadRecord rec) {
        if (rec == null || rec.ok) return "";
        final String detail = rec.detail == null ? "" : rec.detail.trim();
        return detail.isEmpty() ? (rec.error == null ? "" : rec.error) : detail;
    }

    /** v0.6.3: the failure text one check record is classified by (its cleaned error). "" for null or a success. */
    static String classifySource(Record rec) {
        if (rec == null || rec.ok) return "";
        return rec.error == null ? "" : rec.error;
    }

    /** Cleaned and token-masked text before the field clip: bounded input, controls removed, whitespace folded. */
    private static String sanitizeBase(String raw) {
        if (raw == null) return "";
        // cap the input first (a hostile exception message may be huge), then strip escapes/controls/FORMAT chars
        final String bounded = raw.length() > 4096 ? raw.substring(0, 4096) : raw;
        // v0.5.2 cross-patch (PadCTS v1.3.12 · PadRemote v0.1.29 · PadFont v1.3.9): tokens and signatures are
        // masked before the card line or report can show them, and before the field clip so a token in the middle
        // is masked as a whole instead of being cut in half and left half-readable.
        final String clean = maskTokens(Vrr.sanitizeReleaseNotes(bounded, 0).replace('\n', ' ').trim());
        final StringBuilder b = new StringBuilder(Math.min(clean.length(), MAX_DETAIL_CHARS + 8));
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
        return b.toString().trim();
    }

    /** Surrogate-safe clip to `maxChars` with one trailing ellipsis; never null. */
    private static String clipClean(String clean, int maxChars) {
        if (clean == null) return "";
        if (clean.length() > maxChars) {
            int end = maxChars - 1;
            if (end > 0 && Character.isHighSurrogate(clean.charAt(end - 1))) --end;
            clean = clean.substring(0, end).trim() + "\u2026";
        }
        return clean;
    }

    /**
     * v0.5.2 cross-patch (PadCTS v1.3.12 · PadRemote v0.1.29 · PadFont v1.3.9): masks tokens and signatures in a
     * failure reason so the card, the history bullet and the diagnostics report never show a credential — GitHub
     * tokens (ghp_/gho_/…/github_pat_), Authorization / X-Api-Key header values, a bare Bearer token, URL user:pass
     * credentials and secret-looking query/form parameter values (token, access_token, sig, signature, key, password…).
     * Delegates to {@link Vrr#mask(String)}, which already covers those rules and runs them to a fixed point, so
     * masking is idempotent: maskTokens(maskTokens(x)).equals(maskTokens(x)). Never null.
     */
    static String maskTokens(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return Vrr.mask(raw);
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
        // v0.6.0 (PayCal v0.6.5 audit parity): never hand back a value longer than MAX_RAW_CHARS that parse() would
        // refuse as a whole — an over-cap value drops the oldest record until it fits (ten records with quotes and
        // backslashes stay far below the cap, so this is a last-resort guard only).
        String json = recordsJson(all);
        while (json.length() > MAX_RAW_CHARS && all.size() > 1) {
            all.remove(all.size() - 1);
            json = recordsJson(all);
        }
        return json.length() <= MAX_RAW_CHARS ? json : "";
    }

    /** v0.6.0: one place that serialises the check history (newest first) as compact JSON. */
    private static String recordsJson(List<Record> all) {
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
            REASON_NO_URL = 21, REASON_DIGEST = 22, REASON_INTEGRITY = 23, REASON_SHA_ASSET = 24,
            /** v0.6.2 (PadCTS v1.3.22 · PayCal v0.6.7 parity): the pre-install compatibility check refused the APK. */
            REASON_INSTALL_BLOCKED = 25;

    /**
     * The first HTTP status code of a reason — "HTTP 403 (GitHub API)", "HTTP 500", "IOException: HTTP 404" or
     * "redirect HTTP 404" — or 0 when there is none (100–599, three digits not followed by another digit).
     * v0.4.9 (PadCTS v1.3.9 · PadRemote v0.1.26 · PadFont v1.3.7 cross-patch): the scan finds "http " only at a word
     * start, so "myhttp 500" (an address that merely ends in "http") and "HTTPS 403" are refused instead of being
     * read as a GitHub status; a code inside a longer reason is still found.
     * v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 parity): the status is read from the 400-char classify text, not the
     * 120-char card label.
     */
    static int httpCode(String rawError) {
        if (rawError == null || rawError.isEmpty()) return 0;
        final String lower = classifyText(rawError).toLowerCase(java.util.Locale.ROOT);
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
        // v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 · PadGuard v0.3.13 parity): classify from the full 400-char detail text.
        final String clean = classifyText(rawError);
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
        if (clean.equals("sha-asset") || clean.startsWith("sha-asset:")) return REASON_SHA_ASSET;  // v0.5.7: the asset content itself is damaged
        if (clean.equals("integrity")) return REASON_INTEGRITY;  // v0.5.3: APK structure check failed
        if (clean.equals("too large") || clean.startsWith("too large:")) return REASON_TOO_LARGE;
        if (clean.equals("space") || clean.startsWith("space:")) return REASON_SPACE;
        if (clean.equals("empty")) return REASON_EMPTY;
        if (clean.startsWith("short ")) return REASON_INCOMPLETE;
        if (clean.equals("files")) return REASON_FILES;
        if (clean.equals("cache")) return REASON_CACHE;
        if (clean.equals("version")) return REASON_VERSION;
        if (clean.equals("interrupted")) return REASON_INTERRUPTED;
        // v0.6.2 (PadCTS v1.3.22 · PayCal v0.6.7 parity): the pre-install compatibility check refused the APK —
        // "install-blocked:signer_mismatch" / ":downgrade" / ":package_mismatch".
        if (clean.startsWith(InstallCheck.TOKEN_PREFIX)) return REASON_INSTALL_BLOCKED;
        return REASON_OTHER;
    }

    /** v0.6.2: the blocking reason inside an "install-blocked:…" token, or "" for any other failure text. */
    static String installBlockReason(String rawError) {
        final String clean = classifyText(rawError);
        if (!clean.startsWith(InstallCheck.TOKEN_PREFIX)) return "";
        return clean.substring(InstallCheck.TOKEN_PREFIX.length()).trim();
    }

    /**
     * v0.4.7: the card text of one failure reason: the localized sentence of its kind (six languages), or the
     * sanitized raw text for an unknown reason (never the raw unsafe text — sanitizeError runs first). "" for an
     * empty or fully stripped reason.
     */
    static String reasonText(String rawError) {
        final String clean = sanitizeError(rawError);
        if (clean.isEmpty()) return "";
        switch (reasonKind(rawError)) {
            case REASON_403: return Lang.s("s_upd_reason_403");
            case REASON_404: return Lang.s("s_upd_reason_404");
            case REASON_429: return Lang.s("s_upd_reason_429");
            case REASON_SERVER: return Lang.f("s_upd_reason_server", httpCode(rawError));
            case REASON_HTTP: return Lang.f("s_upd_reason_http", httpCode(rawError));
            case REASON_OFFLINE: return Lang.s("s_upd_reason_offline");
            case REASON_TIMEOUT: return timeoutBudgetLabel();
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
            case REASON_INTERRUPTED: return Lang.s("s_dl_canceled");  // v0.5.3: a user cancel is a neutral notice, not an error
            case REASON_NO_URL: return Lang.s("s_dl_reason_no_url");
            case REASON_DIGEST: return Lang.s("s_dl_reason_digest");
            case REASON_INTEGRITY: return Lang.s("s_dl_reason_integrity");
            case REASON_SHA_ASSET: return Lang.s("s_dl_reason_sha_asset");  // v0.5.7
            case REASON_INSTALL_BLOCKED: {  // v0.6.2: the clear pre-install explanation (never a silent installer failure)
                final String key = InstallCheck.messageKey(installBlockReason(rawError));
                return key.isEmpty() ? clean : Lang.s(key);
            }
            default: return clean;
        }
    }

    /**
     * v0.5.2 cross-patch: the localized timeout reason with the whole-check time budget — "시간 초과 (16초 예산)".
     * Read from {@link UpdateCheck#TOTAL_MS} so the label can never disagree with the real budget.
     */
    static String timeoutBudgetLabel() {
        return Lang.f("s_upd_reason_timeout_budget", UpdateCheck.TOTAL_MS / 1000);
    }

    /**
     * v0.4.9: the unified Update.problem sentence of one failed download / checksum / engine download — the
     * classified reason in the resolved language inside "받지 못했습니다. %1$s · 기존 APK는 보존됩니다." (or the
     * plain retry sentence when the reason is empty). Six languages; never throws.
     */
    static String downloadProblem(String rawWhy) {
        final String clean = sanitizeError(rawWhy);
        if (clean.isEmpty() || clean.equals("download")) return Lang.s("s_dl_failed_plain");
        // v0.6.3: the sentence classifies from the full raw reason (up to 400 chars), not the 120-char card clip.
        final String reason = reasonText(rawWhy);
        return reason.isEmpty() ? Lang.s("s_dl_failed_plain") : Lang.f("s_dl_failed", reason);
    }

    /**
     * v0.4.9: a short label of one failure reason for the frequency summary — "HTTP 403", the localized short word
     * for offline / timeout / release / url, or a short download kind word. "" for an empty reason.
     */
    static String reasonLabel(String rawError) {
        // v0.6.3: classify from the 400-char text; the short label never prints the reason text itself.
        final String clean = classifyText(rawError);
        if (clean.isEmpty()) return "";
        switch (reasonKind(clean)) {
            case REASON_403: return "HTTP 403";
            case REASON_404: return "HTTP 404";
            case REASON_429: return "HTTP 429";
            case REASON_SERVER: return "HTTP " + httpCode(clean) + " (HTTP 5xx)";  // v0.6.2: the code is annotated with its class
            case REASON_HTTP: return "HTTP " + httpCode(clean);
            case REASON_OFFLINE: return Lang.s("s_upd_short_offline");
            case REASON_TIMEOUT: return Lang.s("s_upd_short_timeout");
            case REASON_TLS: return Lang.s("s_upd_short_tls");  // v0.6.3: 보안 연결 실패 (PadCTS v1.3.23 parity)
            case REASON_RELEASE: return Lang.s("s_upd_short_release");
            case REASON_URL:
            case REASON_NO_URL: return Lang.s("s_upd_short_url");
            case REASON_CHECKSUM: return Lang.s("s_upd_short_checksum");
            case REASON_MISMATCH: return Lang.s("s_upd_short_mismatch");
            case REASON_DIGEST: return Lang.s("s_upd_short_digest");  // v0.5.6: API digest vs .sha256 asset, a separate word
            case REASON_SHA_ASSET: return Lang.s("s_upd_short_sha_asset");  // v0.5.7: the .sha256 asset itself is damaged
            case REASON_TOO_LARGE: return Lang.s("s_upd_short_too_large");
            case REASON_SPACE: return Lang.s("s_upd_short_space");
            case REASON_EMPTY: return Lang.s("s_upd_short_empty");
            case REASON_INCOMPLETE: return Lang.s("s_upd_short_incomplete");
            case REASON_FILES:
            case REASON_CACHE: return Lang.s("s_upd_short_files");
            case REASON_VERSION: return Lang.s("s_upd_short_version");
            case REASON_INTERRUPTED: return Lang.s("s_upd_short_interrupted");
            case REASON_INTEGRITY: return Lang.s("s_upd_short_integrity");  // v0.5.3
            case REASON_INSTALL_BLOCKED: {  // v0.6.2: a short label of the blocked install reason
                final String key = InstallCheck.shortKey(installBlockReason(clean));
                return key.isEmpty() ? Lang.s("s_upd_short_other") : Lang.s(key);
            }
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
        return block(records, filter, true);
    }

    /**
     * v0.6.2: the card block with the long-list collapse — collapsed lists newer than five keep only the newest
     * {@link #COLLAPSED_VISIBLE_RECORDS} (5) bullets while the title still names the whole matching count; expanded
     * lists (or lists of five or fewer) show every matching record as before.
     */
    static String block(List<Record> records, int filter, boolean expanded) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final List<Record> show = filtered(all, filter);
        if (show.isEmpty()) return filterEmpty(filter);
        // v0.4.5: the title counts the matching records (never more than MAX_RECORDS); v0.6.2: the collapsed list draws
        // only its newest five rows under that title.
        final StringBuilder b = new StringBuilder(Lang.f("s_update_history_title", show.size()));
        for (Record r : visibleCheckRecords(show, expanded)) b.append('\n').append('\u2022').append(' ').append(line(r));
        return b.toString();
    }

    // ------------------------------------------------------------------ v0.6.2: long record lists collapse to five

    /** v0.6.2 (PayCal v0.6.7 · PadCTS v1.3.22 parity): a collapsed record list keeps its newest five rows. */
    static final int COLLAPSED_VISIBLE_RECORDS = 5;
    /** v0.6.2: the least number of valid rows that makes one list collapsible (five shown + at least one hidden). */
    static final int MIN_COLLAPSE_RECORDS = COLLAPSED_VISIBLE_RECORDS + 1;

    /** v0.6.2: true when the shown check records hold six or more valid rows — then only five are drawn by default. */
    static boolean checkListCollapsible(List<Record> shown) {
        if (shown == null) return false;
        int n = 0;
        for (Record r : shown) {
            if (r != null && ++n >= MIN_COLLAPSE_RECORDS) return true;
        }
        return false;
    }

    /** v0.6.2: true when the shown download records hold six or more valid rows — then only five are drawn by default. */
    static boolean downloadListCollapsible(List<DownloadRecord> shown) {
        if (shown == null) return false;
        int n = 0;
        for (DownloadRecord r : shown) {
            if (r != null && ++n >= MIN_COLLAPSE_RECORDS) return true;
        }
        return false;
    }

    /** v0.6.2: the check rows to draw — collapsed keeps the newest five, expanded up to MAX_RECORDS; null skipped. */
    static List<Record> visibleCheckRecords(List<Record> shown, boolean expanded) {
        final List<Record> out = new ArrayList<>(MAX_RECORDS);
        if (shown == null) return out;
        final int limit = expanded ? MAX_RECORDS : COLLAPSED_VISIBLE_RECORDS;
        for (Record r : shown) {
            if (r == null) continue;
            if (out.size() >= limit) break;
            out.add(r);
        }
        return out;
    }

    /** v0.6.2: the download rows to draw — collapsed keeps the newest five, expanded up to MAX_DOWNLOAD_RECORDS. */
    static List<DownloadRecord> visibleDownloadRecords(List<DownloadRecord> shown, boolean expanded) {
        final List<DownloadRecord> out = new ArrayList<>(MAX_DOWNLOAD_RECORDS);
        if (shown == null) return out;
        final int limit = expanded ? MAX_DOWNLOAD_RECORDS : COLLAPSED_VISIBLE_RECORDS;
        for (DownloadRecord r : shown) {
            if (r == null) continue;
            if (out.size() >= limit) break;
            out.add(r);
        }
        return out;
    }

    /** v0.6.2: the collapse toggle label — 접기 when expanded, 자세히 보기 when collapsed (six languages). */
    static String listToggleLabel(boolean expanded) {
        return Lang.s(expanded ? "s_update_notes_less" : "s_update_notes_more");
    }

    /** v0.6.2: TalkBack text of the check-list toggle — "확인 기록 10건 자세히 보기" (six languages). */
    static String checkListToggleA11y(List<Record> shown, boolean expanded) {
        return Lang.f("s_upd_list_toggle_a11y", listCount(shown), listToggleLabel(expanded));
    }

    /** v0.6.2: TalkBack text of the download-list toggle — "다운로드 기록 10건 자세히 보기" (six languages). */
    static String downloadListToggleA11y(List<DownloadRecord> shown, boolean expanded) {
        return Lang.f("s_dl_list_toggle_a11y", downloadListCount(shown), listToggleLabel(expanded));
    }

    /** v0.6.2: valid check rows in the shown list, at most MAX_RECORDS. */
    private static int listCount(List<Record> shown) {
        if (shown == null) return 0;
        int n = 0;
        for (Record r : shown) {
            if (r == null) continue;
            if (++n >= MAX_RECORDS) break;
        }
        return n;
    }

    /** v0.6.2: valid download rows in the shown list, at most MAX_DOWNLOAD_RECORDS. */
    private static int downloadListCount(List<DownloadRecord> shown) {
        if (shown == null) return 0;
        int n = 0;
        for (DownloadRecord r : shown) {
            if (r == null) continue;
            if (++n >= MAX_DOWNLOAD_RECORDS) break;
        }
        return n;
    }

    /**
     * v0.6.2: [기록 요약] dialog shortcut button name for one check failure class — "확인 · HTTP 5xx 1" (the same
     * class name and count badge as the card chip, six languages).
     */
    static String checkFilterShortcutLabel(int filter, List<Record> records) {
        final int f = normalizeCheckFilter(filter);
        return Lang.f("s_upd_filter_shortcut", checkFilterLabel(f, checkFilterCount(records, f)));
    }

    /**
     * v0.6.3: [기록 요약] dialog shortcut button name for one download failure class — "받기 · HTTP 5xx 1" (the same
     * class name and count badge as the download chip, six languages).
     */
    static String downloadFilterShortcutLabel(int filter, List<DownloadRecord> records) {
        final int f = normalizeDownloadFilter(filter);
        return Lang.f("s_dl_filter_shortcut", downloadFilterLabel(f, downloadFilterCount(records, f)));
    }

    /** v0.6.3: one [기록 요약] shortcut — a check class (downloads=false) or a download class (downloads=true). */
    static final class SummaryShortcut {
        final boolean downloads;
        final int filter;

        SummaryShortcut(boolean downloads, int filter) {
            this.downloads = downloads;
            this.filter = filter;
        }
    }

    /**
     * v0.6.3: the [기록 요약] failure-class shortcut buttons within the remaining button budget (max). Only classes
     * with at least one matching record are offered (chip order). When the budget leaves one slot and both sides have
     * a failure class, the side whose newest failure is more recent goes first (a tie gives the slot to check); with
     * two or more slots both sides get one first, alternating check → download → check …, so a download shortcut is
     * reachable whenever downloads have a failure class. Null/empty histories and max <= 0 give an empty list.
     */
    static List<SummaryShortcut> summaryFilterShortcuts(List<Record> checks, List<DownloadRecord> downloads,
            int checkFilter, int dlFilter, int max) {
        final List<SummaryShortcut> out = new ArrayList<>();
        if (max <= 0) return out;
        final List<Integer> c = new ArrayList<>();
        for (int f : visibleCheckFilters(checks, effectiveFilter(checks, checkFilter))) {
            if (f > FILTER_FAIL && checkFilterCount(checks, f) > 0) c.add(f);
        }
        final List<Integer> d = new ArrayList<>();
        for (int f : visibleFilters(downloads, downloadEffectiveFilter(downloads, dlFilter))) {
            if (f > FILTER_FAIL && downloadFilterCount(downloads, f) > 0) d.add(f);
        }
        boolean dlFirst = !c.isEmpty() && !d.isEmpty() && max == 1
                && newestDownloadFailureAt(downloads) > newestCheckFailureAt(checks);
        int ci = 0, di = 0;
        while (out.size() < max && (ci < c.size() || di < d.size())) {
            if (dlFirst) {
                if (di < d.size()) out.add(new SummaryShortcut(true, d.get(di++)));
                else if (ci < c.size()) out.add(new SummaryShortcut(false, c.get(ci++)));
            } else {
                if (ci < c.size()) out.add(new SummaryShortcut(false, c.get(ci++)));
                else if (di < d.size()) out.add(new SummaryShortcut(true, d.get(di++)));
            }
            dlFirst = !dlFirst;
        }
        return out;
    }

    /** v0.6.3: newest failed check record's time, or 0 when there is none. */
    private static long newestCheckFailureAt(List<Record> checks) {
        for (Record r : kept(checks)) if (r != null && !r.ok) return r.atMs;
        return 0L;
    }

    /** v0.6.3: newest failed (not canceled) download record's time, or 0 when there is none. */
    private static long newestDownloadFailureAt(List<DownloadRecord> downloads) {
        final DownloadRecord r = newestDownloadFailure(downloads);
        return r == null ? 0L : r.atMs;
    }

    /**
     * v0.5.0: the valid records that match one filter chip (전체 / 성공 / 실패 or a v0.6.1 failure class), order kept.
     */
    static List<Record> filtered(List<Record> records, int filter) {
        final List<Record> out = new ArrayList<>(MAX_RECORDS);
        final int f = normalizeCheckFilter(filter);
        for (Record r : kept(records)) {
            if (f == FILTER_OK && !r.ok) continue;
            if (f == FILTER_FAIL && r.ok) continue;
            if (isCheckCategoryFilter(f) && checkFailureClass(r) != f) continue;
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
        final int f = normalizeCheckFilter(filter);
        if (f == FILTER_OK) return Lang.s("s_upd_filter_none_ok");
        if (f == FILTER_FAIL) return Lang.s("s_upd_filter_none_fail");
        if (isCheckCategoryFilter(f)) return Lang.f("s_dl_filter_none_cat", checkCategoryLabel(f));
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

    /**
     * v0.5.1: the stored check filter value — "1" success, "2" failure; v0.6.1 also "3" HTTP 403, "8" HTTP 5xx,
     * "4" timeout, "10" offline and "9" other failure. Anything else reads 전체.
     */
    static int filterFromStored(String raw) {
        if (raw == null) return FILTER_ALL;
        final String t = raw.trim();
        if ("1".equals(t)) return FILTER_OK;
        if ("2".equals(t)) return FILTER_FAIL;
        if ("3".equals(t)) return FILTER_HTTP_403;
        if ("8".equals(t)) return FILTER_HTTP_5XX;
        if ("4".equals(t)) return FILTER_TIMEOUT;
        if ("10".equals(t)) return FILTER_OFFLINE;
        if ("11".equals(t)) return FILTER_TLS;
        if ("9".equals(t)) return FILTER_OTHER;
        return FILTER_ALL;
    }

    /** v0.5.1: the string stored for one check filter; "" for 전체 (the caller removes the key). */
    static String filterStored(int filter) {
        if (filter == FILTER_OK) return "1";
        if (filter == FILTER_FAIL) return "2";
        if (isCheckCategoryFilter(filter)) return Integer.toString(filter);
        return "";
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 · PadFont v1.3.19 · PadGuard v0.3.12 · PadRemote v0.1.39 parity): true when raw is
     * exactly one stored check-filter value within the length cap — "1"·"2"·"3"·"4"·"8"·"9"·"10"·"11" (the values
     * filterStored writes). "" (전체, no key), "0" or anything else is not a stored value.
     */
    static boolean isValidCheckFilter(String raw) {
        if (!validFilterDigits(raw)) return false;
        return filterFromStored(raw) != FILTER_ALL;
    }

    /** v0.6.3: the stored check-filter value itself when valid, or "" for a damaged / unknown / over-long value. */
    static String sanitizeStoredCheckFilter(String raw) {
        return isValidCheckFilter(raw) ? raw : "";
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 parity): start-up hygiene decision for one check-filter value from SharedPreferences —
     * an exact valid value stays, a padded value whose trimmed text is valid (" 8 ") is migrated to the trimmed value
     * once, and anything else (non-String, unknown, over-long) returns "" so the caller removes the pref.
     */
    static String migrateStoredCheckFilter(Object raw) {
        if (!(raw instanceof String)) return "";
        final String text = (String) raw;
        if (isValidCheckFilter(text)) return text;
        final String trimmed = text.trim();
        return isValidCheckFilter(trimmed) ? trimmed : "";
    }

    /** v0.6.3: a stored filter candidate is non-empty ASCII digits within MAX_FILTER_CHARS. */
    private static boolean validFilterDigits(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_FILTER_CHARS) return false;
        for (int i = 0; i < raw.length(); ++i) {
            final char c = raw.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /**
     * v0.5.1: the check filter really in effect.
     * v0.6.1 (PayCal v0.6.6 · downloadEffectiveFilter parity): the basic chips 전체 · 성공 · 실패 stay as the user
     * chose them (a chosen 성공 chip with 0 success records stays, and an empty history keeps the restored filter).
     * Only a failure-class chip whose matching records have all rotated out of the recent ten falls back to 전체.
     */
    static int effectiveFilter(List<Record> records, int filter) {
        final int f = normalizeCheckFilter(filter);
        if (!isCheckCategoryFilter(f)) return f;
        final List<Record> all = kept(records);
        if (all.isEmpty()) return f;
        if (checkFilterCount(all, f) > 0) return f;
        return FILTER_ALL;
    }

    // ------------------------------------------------------------------ v0.6.1: check-history failure-class filters

    /**
     * v0.6.1 (PayCal v0.6.6 parity): the failure class of one failed check record — HTTP 403, HTTP 5xx (500..599,
     * an HTTP status is classified before a timeout word), timeout, offline, or every other failure (404, 429, TLS,
     * release, address, unknown, empty reason). A success gives FILTER_ALL, so every failure lands in one class.
     */
    static int checkFailureClass(Record r) {
        if (r == null || r.ok) return FILTER_ALL;
        switch (reasonKind(classifySource(r))) {
            case REASON_403: return FILTER_HTTP_403;
            case REASON_SERVER: return FILTER_HTTP_5XX;
            case REASON_TIMEOUT: return FILTER_TIMEOUT;
            case REASON_OFFLINE: return FILTER_OFFLINE;
            case REASON_TLS: return FILTER_TLS;  // v0.6.4: TLS has its own chip and count
            default: return FILTER_OTHER;
        }
    }

    /** v0.6.1: true when the filter is one of the five check-history failure-class filters. */
    static boolean isCheckCategoryFilter(int filter) {
        for (int f : CHECK_CATEGORY_FILTERS) if (filter == f) return true;
        return false;
    }

    /** v0.6.1: any unknown check filter value reads as 전체. */
    static int normalizeCheckFilter(int filter) {
        if (filter == FILTER_OK || filter == FILTER_FAIL || isCheckCategoryFilter(filter)) return filter;
        return FILTER_ALL;
    }

    /** v0.6.1: the localized name of one check failure class without its count ("HTTP 403", "HTTP 5xx", "오프라인", …). */
    static String checkCategoryLabel(int filter) {
        switch (filter) {
            case FILTER_HTTP_403: return "HTTP 403";
            case FILTER_HTTP_5XX: return "HTTP 5xx";
            case FILTER_TIMEOUT: return Lang.s("s_upd_short_timeout");
            case FILTER_OFFLINE: return Lang.s("s_upd_short_offline");
            case FILTER_TLS: return "TLS";  // v0.6.4 (PayCal v0.6.9 parity)
            case FILTER_OTHER: return Lang.s("s_dl_cat_other");
            default: return "";
        }
    }

    /** v0.6.1: how many of the valid check records match one filter (전체 · 성공 · 실패 or a failure class). */
    static int checkFilterCount(List<Record> records, int filter) {
        return filtered(records, filter).size();
    }

    /** v0.6.1: the chip text of one check filter with its count badge — "전체 3", "성공 1", "HTTP 5xx 1", … */
    static String checkFilterLabel(int filter, int count) {
        final int n = Math.max(0, Math.min(MAX_RECORDS, count));
        final int f = normalizeCheckFilter(filter);
        if (f == FILTER_ALL || f == FILTER_OK || f == FILTER_FAIL) return filterLabel(f, n);
        return Lang.f("s_dl_chip_label", checkCategoryLabel(f), n);
    }

    /** v0.6.1: how many valid recent check records are failures. */
    static int checkFailureCount(List<Record> records) {
        int n = 0;
        for (Record r : kept(records)) if (!r.ok) ++n;
        return n;
    }

    /**
     * v0.6.1 (PayCal v0.6.6 parity): the check filter chips to draw — 전체, 성공 and 실패 always, then each failure
     * class that has at least one matching record; the selected class stays visible while records exist so the user
     * can switch away. With no valid record at all only the three basic chips are returned.
     */
    static java.util.List<Integer> visibleCheckFilters(List<Record> records, int selected) {
        final List<Integer> out = new ArrayList<>(3 + CHECK_CATEGORY_FILTERS.length);
        final int cur = normalizeCheckFilter(selected);
        out.add(FILTER_ALL);
        out.add(FILTER_OK);
        out.add(FILTER_FAIL);
        final List<Record> all = kept(records);
        if (all.isEmpty()) return out;
        for (int f : CHECK_CATEGORY_FILTERS) {
            if (f == cur || checkFilterCount(all, f) > 0) out.add(f);
        }
        return out;
    }

    /**
     * v0.6.1 (PayCal v0.6.6 parity): one line of failure-class counts over the valid recent check records in the
     * chip order and wording — "HTTP 403 0 · HTTP 5xx 1 · 시간 초과 0 · 오프라인 0 · 그 밖의 실패 0". "" when there
     * is no valid record, "실패 없음" when no check failed. Counts add up to the failure count.
     */
    static String checkCategoryCountsLine(List<Record> records) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        if (checkFailureCount(all) == 0) return Lang.s("s_dl_no_failures");
        final StringBuilder b = new StringBuilder();
        for (int f : CHECK_CATEGORY_FILTERS) {
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append(checkCategoryLabel(f)).append(' ').append(checkFilterCount(all, f));
        }
        return b.toString();
    }

    /**
     * v0.6.5 (PadGuard v0.3.15 · NextStop v0.1.42 · PadFont v1.3.23 parity): the compact [기록 요약] check failure-class
     * line — only the classes that actually have records, in chip order (e.g. {@code HTTP 5xx 1}). "" when nothing
     * failed. The zero-padded list stays in {@link #checkCategoryCountsLine} for the [진단 공유] header.
     */
    static String checkSummaryCategoryLine(List<Record> records) {
        final List<Record> all = kept(records);
        if (checkFailureCount(all) == 0) return "";
        final StringBuilder b = new StringBuilder();
        for (int f : CHECK_CATEGORY_FILTERS) {
            final int n = checkFilterCount(all, f);
            if (n <= 0) continue;
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append(checkCategoryLabel(f)).append(' ').append(n);
        }
        return b.toString();
    }

    /** v0.6.1: the [진단 공유] header line of the check failure classes — "확인 실패 분류: HTTP 403 0 · …"; "" when none. */
    static String checkShareClassLine(List<Record> records) {
        final String counts = checkCategoryCountsLine(records);
        return counts.isEmpty() ? "" : Lang.f("s_upd_diag_check_cats", counts);
    }

    // ------------------------------------------------------------------ v0.5.9: download failure-class filters

    /**
     * v0.5.9 (PadCTS v1.3.19 parity): the class of one failed download record — FILTER_HTTP_403, FILTER_TIMEOUT,
     * FILTER_CHECKSUM (checksum / sha256 mismatch / API digest disagreement / not-an-APK), FILTER_SHA_ASSET
     * (damaged .sha256 file) or FILTER_SPACE.
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): HTTP 5xx (500..599, reasonKind's REASON_SERVER — an HTTP code
     * is always classified before a timeout so "HTTP 503 / timed out" is HTTP 5xx) and every other failure
     * (offline, TLS, HTTP 404/429/other, release/url, too large, empty, incomplete, files, cache, version, unknown)
     * become FILTER_HTTP_5XX and FILTER_OTHER. Only a success and a user cancel (interrupted) give FILTER_ALL, so
     * every failed download belongs to exactly one failure-class chip.
     */
    static int downloadFailureClass(DownloadRecord r) {
        if (r == null || r.ok || downloadCanceled(r)) return FILTER_ALL;
        switch (reasonKind(classifySource(r))) {  // v0.6.3: the stored 400-char detail first
            case REASON_403: return FILTER_HTTP_403;
            case REASON_SERVER: return FILTER_HTTP_5XX;
            case REASON_TIMEOUT: return FILTER_TIMEOUT;
            case REASON_CHECKSUM:
            case REASON_MISMATCH:
            case REASON_DIGEST:
            case REASON_INTEGRITY: return FILTER_CHECKSUM;
            case REASON_SHA_ASSET: return FILTER_SHA_ASSET;
            case REASON_SPACE: return FILTER_SPACE;
            case REASON_TLS: return FILTER_TLS;  // v0.6.4: TLS has its own chip and count
            default: return FILTER_OTHER;
        }
    }

    /** v0.5.9: true when the filter is one of the failure-class filters (v0.6.0: seven classes). */
    static boolean isCategoryFilter(int filter) {
        for (int f : DOWNLOAD_CATEGORY_FILTERS) if (filter == f) return true;
        return false;
    }

    /** v0.5.9: any unknown download filter value reads as 전체. */
    static int normalizeDownloadFilter(int filter) {
        if (filter == FILTER_OK || filter == FILTER_FAIL || isCategoryFilter(filter)) return filter;
        return FILTER_ALL;
    }

    /**
     * v0.5.9: the stored download filter ("1" success, "2" failure, "3" HTTP 403, "4" timeout, "5" checksum,
     * "6" damaged checksum file, "7" storage space; anything else 전체). The old "1"/"2" values are unchanged.
     * v0.6.0: "8" HTTP 5xx, "9" 그 밖의 실패.
     */
    static int downloadFilterFromStored(String raw) {
        if (raw == null) return FILTER_ALL;
        final String t = raw.trim();
        if ("1".equals(t)) return FILTER_OK;
        if ("2".equals(t)) return FILTER_FAIL;
        if ("3".equals(t)) return FILTER_HTTP_403;
        if ("4".equals(t)) return FILTER_TIMEOUT;
        if ("5".equals(t)) return FILTER_CHECKSUM;
        if ("6".equals(t)) return FILTER_SHA_ASSET;
        if ("7".equals(t)) return FILTER_SPACE;
        if ("8".equals(t)) return FILTER_HTTP_5XX;
        if ("9".equals(t)) return FILTER_OTHER;
        if ("11".equals(t)) return FILTER_TLS;
        return FILTER_ALL;
    }

    /** v0.5.9: the string stored for one download filter; "" for 전체 (the caller removes the key). */
    static String downloadFilterStored(int filter) {
        if (filter == FILTER_OK) return "1";
        if (filter == FILTER_FAIL) return "2";
        if (isCategoryFilter(filter)) return Integer.toString(filter);
        return "";
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 parity): true when raw is exactly one stored download-filter value within the length
     * cap — "1".."9" and "11" (the values downloadFilterStored writes, v0.6.4 adds TLS). "" (전체, no key), "10" (a
     * check-only class), "0" or anything else is not a stored value.
     */
    static boolean isValidDownloadFilter(String raw) {
        if (!validFilterDigits(raw)) return false;
        return downloadFilterFromStored(raw) != FILTER_ALL;
    }

    /** v0.6.3: the stored download-filter value itself when valid, or "" for a damaged / unknown / over-long value. */
    static String sanitizeStoredDownloadFilter(String raw) {
        return isValidDownloadFilter(raw) ? raw : "";
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 parity): start-up hygiene decision for one download-filter value from SharedPreferences
     * — an exact valid value stays, a padded value whose trimmed text is valid (" 8 ") is migrated to the trimmed
     * value once, and anything else (non-String, unknown, over-long) returns "" so the caller removes the pref.
     */
    static String migrateStoredDownloadFilter(Object raw) {
        if (!(raw instanceof String)) return "";
        final String text = (String) raw;
        if (isValidDownloadFilter(text)) return text;
        final String trimmed = text.trim();
        return isValidDownloadFilter(trimmed) ? trimmed : "";
    }

    /** v0.5.9: the localized name of one failure class without its count ("HTTP 403", "시간 초과", "체크섬", …). */
    static String downloadCategoryLabel(int filter) {
        switch (filter) {
            case FILTER_HTTP_403: return "HTTP 403";
            case FILTER_HTTP_5XX: return "HTTP 5xx";
            case FILTER_TIMEOUT: return Lang.s("s_upd_short_timeout");
            case FILTER_CHECKSUM: return Lang.s("s_upd_short_checksum");
            case FILTER_SHA_ASSET: return Lang.s("s_upd_short_sha_asset");
            case FILTER_SPACE: return Lang.s("s_dl_cat_space");
            case FILTER_TLS: return "TLS";  // v0.6.4 (PayCal v0.6.9 parity)
            case FILTER_OTHER: return Lang.s("s_dl_cat_other");
            default: return "";
        }
    }

    /**
     * v0.5.9: the chip text of one download filter with its count badge — "전체 3", "성공 1", "실패 2", or
     * "HTTP 403 1" · "시간 초과 1" · "체크섬 1" · "체크섬 파일 손상 1" · "저장 공간 부족 1" for the failure classes.
     * v0.6.0: the badge count is capped at MAX_DOWNLOAD_RECORDS (10, was 3); the seven classes add HTTP 5xx and
     * 그 밖의 실패.
     */
    static String downloadFilterLabel(int filter, int count) {
        final int n = Math.max(0, Math.min(MAX_DOWNLOAD_RECORDS, count));
        final int f = normalizeDownloadFilter(filter);
        if (f == FILTER_ALL || f == FILTER_OK || f == FILTER_FAIL) return filterLabel(f, n);
        return Lang.f("s_dl_chip_label", downloadCategoryLabel(f), n);
    }

    /** v0.5.9: how many of the valid download records match one filter. */
    static int downloadFilterCount(List<DownloadRecord> records, int filter) {
        return downloadFiltered(records, filter).size();
    }

    /**
     * v0.5.9 (PadCTS v1.3.19 visibleFilters parity): the download filter chips to draw — 전체, 성공 and 실패 always,
     * then each failure class that has at least one matching record (a zero-count class badge never clutters the
     * card). The currently selected class stays in the list even when its count drops to 0, so the selected chip is
     * always visible and the user can switch away.
     * v0.6.0 audit: with no valid record at all only the three basic chips are returned — otherwise a restored
     * failure-class filter on an empty history (now kept by downloadEffectiveFilter) would draw a stray class chip
     * row while the basic chips are hidden. Every failed (not canceled) record now has a class, so a class with a
     * record is always visible.
     */
    static java.util.List<Integer> visibleFilters(List<DownloadRecord> records, int selected) {
        final List<Integer> out = new ArrayList<>(3 + DOWNLOAD_CATEGORY_FILTERS.length);
        final int cur = normalizeDownloadFilter(selected);
        out.add(FILTER_ALL);
        out.add(FILTER_OK);
        out.add(FILTER_FAIL);
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return out;
        for (int f : DOWNLOAD_CATEGORY_FILTERS) {
            if (f == cur || downloadFilterCount(all, f) > 0) out.add(f);
        }
        return out;
    }


    /** v0.5.1: one report line of the chosen filter chip with its count ("필터 선택: 성공 3"); "" when no history. */
    static String filterStateLine(int filter, List<Record> records) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final int f = normalizeCheckFilter(filter);
        final int[] counts = filterCounts(all);
        final int count = f == FILTER_OK ? counts[1] : f == FILTER_FAIL ? counts[2]
                : isCheckCategoryFilter(f) ? checkFilterCount(all, f) : counts[0];
        return Lang.f("s_upd_filter_state", checkFilterLabel(f, count));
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
            final int kind = reasonKind(classifySource(r));  // v0.6.3: classify from the full failure text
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
     * v0.4.9: one next-action hint for the newest failure in the shown records (six languages): offline, HTTP 403,
     * HTTP 5xx (v0.6.1), timeout and TLS (v0.6.1) get a concrete sentence; any other failure gives "" (no made-up
     * advice). A list with no failure gives "".
     */
    static String nextActionLine(List<Record> records) {
        for (Record r : kept(records)) {
            if (r.ok) continue;
            switch (reasonKind(classifySource(r))) {
                case REASON_OFFLINE: return Lang.s("s_upd_next_offline");
                case REASON_403: return Lang.s("s_upd_next_403");
                case REASON_SERVER: return Lang.s("s_upd_next_5xx");
                case REASON_TIMEOUT: return Lang.s("s_upd_next_timeout");
                case REASON_TLS: return Lang.s("s_upd_next_tls");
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
        return historyCard(records, filter, true);
    }

    /**
     * v0.6.2: the card block with the long-list collapse. The summary line and next-action hint always stay — even
     * while the list is collapsed to its newest five rows — because they are computed over every shown record.
     */
    static String historyCard(List<Record> records, int filter, boolean expanded) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final String b = block(all, filter, expanded);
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
        appendCheckReportLines(b, all);
        return b.toString();
    }

    /**
     * v0.5.1: the report block with the chosen filter written as one extra line right under the title. Every
     * shown record (up to MAX_RECORDS) is still listed whatever filter is selected, so the diagnostic report keeps
     * the whole history and only states which chip is chosen. "" when there is no valid record.
     */
    static String reportBlock(List<Record> records, int filter) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        final StringBuilder b = new StringBuilder(clipLine(Lang.f("s_update_history_title", all.size())));
        final String fs = filterStateLine(filter, all);
        if (!fs.isEmpty()) b.append('\n').append(clipLine(fs));
        for (Record r : all) b.append('\n').append("\u2022 ").append(clipLine(line(r)));
        final String sum = summaryLine(all);
        if (!sum.isEmpty()) b.append('\n').append(clipLine(sum));
        final String next = nextActionLine(all);
        if (!next.isEmpty()) b.append('\n').append(clipLine(next));
        appendCheckReportLines(b, all);
        return b.toString();
    }

    /**
     * v0.6.1: the two check-history lines added to the diagnostic report body ([진단 복사] / [진단 공유]) — the
     * success-rate trend (two or more records) and the failure-class counts line (only when a check failed).
     */
    private static void appendCheckReportLines(StringBuilder b, List<Record> all) {
        final String trend = checkTrendLine(all);
        if (!trend.isEmpty()) b.append('\n').append(clipLine(trend));
        if (checkFailureCount(all) > 0) {
            final String cats = checkCategoryCountsLine(all);
            if (!cats.isEmpty()) b.append('\n').append(clipLine(Lang.f("s_upd_check_cat_counts", cats)));
        }
    }

    /** v0.5.1: the share subject of the update-card diagnostic report (EXTRA_SUBJECT): "SmoothOS v0.5.1 진단". */
    static String diagShareSubject(String version) {
        final String v = safeVersion(version);
        return Lang.f("s_upd_diag_subject", v.isEmpty() ? "?" : v);
    }

    /**
     * v0.5.1: the share body of the update-card diagnostic report — a header (app version · chosen filter ·
     * summary, one line) above the masked report. "" when the report itself is empty (no empty share).
     */
    static String diagShareBody(String version, String report, int filter, List<Record> records) {
        return diagShareBody(version, report, filter, records, null);
    }

    /**
     * v0.5.2: the same share body with one more header line for the recent download history (newest result and
     * 403/429 trend, {@link #downloadShareLine}) when there is any download record.
     * v0.6.0: also carries the chosen download filter and the failure-class counts line
     * ({@link #downloadShareDetailLine}, the selected chip reads 전체 when no filter is given).
     */
    static String diagShareBody(String version, String report, int filter, List<Record> records, List<DownloadRecord> downloads) {
        return diagShareBody(version, report, filter, records, FILTER_ALL, downloads);
    }

    /**
     * v0.6.0: the share body with the chosen download filter chip (dlFilter) beside the download history, so the
     * header names the selected failure class and the per-class failure counts. The 5-argument form reads 전체.
     */
    static String diagShareBody(String version, String report, int filter, List<Record> records, int dlFilter,
            List<DownloadRecord> downloads) {
        final String rep = report == null ? "" : report.trim();
        if (rep.isEmpty()) return "";
        final String v = safeVersion(version);
        final StringBuilder header = new StringBuilder(clipLine(Lang.f("s_upd_diag_header", v.isEmpty() ? "?" : v)));
        final List<Record> all = kept(records);
        if (!all.isEmpty()) {
            final String fs = filterStateLine(filter, all);
            if (!fs.isEmpty()) header.append(" \u00b7 ").append(clipLine(fs));
            final String sum = summaryLine(all);
            if (!sum.isEmpty()) header.append(" \u00b7 ").append(clipLine(sum));
        }
        final String dl = downloadShareLine(downloads);
        if (!dl.isEmpty()) header.append('\n').append(clipLine(dl));
        final String dlDetail = downloadShareDetailLine(dlFilter, downloads);
        if (!dlDetail.isEmpty()) header.append('\n').append(clipLine(dlDetail));
        // v0.6.1 (PayCal v0.6.6 parity): the check-history failure-class counts join the header as its last line.
        final String checkCats = checkShareClassLine(all);
        if (!checkCats.isEmpty()) header.append('\n').append(clipLine(checkCats));
        return header + "\n\n" + rep;
    }

    /** v0.5.2: the share subject of the 120Hz status report — the same versioned subject policy as the diagnostics. */
    static String reportShareSubject(String version) {
        final String v = safeVersion(version);
        return Lang.f("s_report_share_subject_v", v.isEmpty() ? "?" : v);
    }

    /** v0.5.2: the share body of the 120Hz status report — one versioned header line above the masked report; "" when empty. */
    static String reportShareBody(String version, String report) {
        final String rep = report == null ? "" : report.trim();
        if (rep.isEmpty()) return "";
        final String v = safeVersion(version);
        return Lang.f("s_report_share_header_v", v.isEmpty() ? "?" : v) + "\n\n" + rep;
    }

    /** v0.5.1: a clean, short version string for the share subject and header (never raw stored text). */
    private static String safeVersion(String version) {
        if (version == null) return "";
        return Vrr.clip(Vrr.clean(version.trim()), 24);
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
        final String body = downloadRecordText(ok, atMs, rawMessage, elapsedMs, attempts);
        return body.isEmpty() ? "" : Lang.s("s_download_result") + " \u00b7 " + body;
    }

    /** v0.5.1: one download record without the "받기 결과 · " prefix (used inside the history bullets). */
    private static String downloadRecordText(boolean ok, long atMs, String rawMessage, long elapsedMs, int attempts) {
        if (atMs <= 0L || atMs > MAX_AT_MS) return "";
        final String reason = ok ? "" : reasonText(rawMessage);
        final String dur = durationText(elapsedMs);
        final String att = attemptText(attempts);
        return Lang.s(ok ? "s_download_ok" : "s_download_failed") + " \u00b7 " + Vrr.time(atMs)
                + (dur.isEmpty() ? "" : " \u00b7 " + dur) + (att.isEmpty() ? "" : " \u00b7 " + att)
                + (reason.isEmpty() ? "" : " \u2014 " + reason);
    }

    // ------------------------------------------------------------------ v0.5.1: recent download history (last 3)

    /** v0.5.1: one stored download result — ok, time, sanitized reason, elapsed ms (-1 unknown) and try count (0 none). */
    static final class DownloadRecord {
        final boolean ok;
        final long atMs;
        final String error;
        /** v0.5.3: the masked full failure reason for the detail dialog (up to MAX_DETAIL_CHARS; "" for a success). */
        final String detail;
        final long elapsedMs;
        final int attempts;
        /** v0.5.5: cleaned hex prefixes (up to MAX_SHA_STORE_CHARS) of the expected / received SHA-256 of a checksum
         *  failure, "" for every other result. Shown as a short masked line in the failure detail. */
        final String shaExpected, shaActual;

        DownloadRecord(boolean ok, long atMs, String error, long elapsedMs, int attempts) {
            this(ok, atMs, error, elapsedMs, attempts, error, "", "");
        }

        DownloadRecord(boolean ok, long atMs, String error, long elapsedMs, int attempts, String detail) {
            this(ok, atMs, error, elapsedMs, attempts, detail, "", "");
        }

        DownloadRecord(boolean ok, long atMs, String error, long elapsedMs, int attempts, String detail,
                String shaExpected, String shaActual) {
            this.ok = ok;
            this.atMs = atMs;
            this.error = error == null ? "" : error;
            final String d = detail == null ? "" : detail;
            this.detail = ok ? "" : (d.isEmpty() ? this.error : d);
            this.elapsedMs = elapsedMs;
            this.attempts = attempts;
            this.shaExpected = ok ? "" : cleanSha(shaExpected);
            this.shaActual = ok ? "" : cleanSha(shaActual);
        }

        boolean hasError() {
            return !ok && !error.isEmpty();
        }
    }

    /** v0.5.1: an elapsed time accepted on the card — 0..MAX_DURATION_MS, anything else unknown (-1). */
    private static long validElapsed(long ms) {
        return ms >= 0L && ms <= MAX_DURATION_MS ? ms : -1L;
    }

    /**
     * v0.5.6 (PadGuard v0.3.8 · PadCTS v1.3.16 parity): a stored elapsed time must be a plain JSON integer literal
     * of ASCII digits — a fractional value ("1.9"), an exponent ("1e3" / "1e300"), a sign, a decimal point or any
     * other text reads as unknown (-1) instead of being parsed loosely into a bogus duration. The JSON parser keeps
     * the exact number text in Vrr.Node.num, so the literal itself is checked before any numeric conversion.
     */
    static long wholeElapsed(String rawNumber) {
        if (rawNumber == null || rawNumber.isEmpty() || rawNumber.length() > 18) return -1L;
        for (int i = 0; i < rawNumber.length(); ++i) {
            final char c = rawNumber.charAt(i);
            if (c < '0' || c > '9') return -1L;
        }
        try {
            return validElapsed(Long.parseLong(rawNumber));
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /** v0.5.1: a try count accepted on the card — 0..MAX_ATTEMPTS, anything else none (0). */
    private static int validAttempts(int attempts) {
        return attempts >= 0 && attempts <= MAX_ATTEMPTS ? attempts : 0;
    }

    /** v0.5.1: parses the stored download history (newest first, at most MAX_DOWNLOAD_RECORDS); damaged = empty. */
    static List<DownloadRecord> parseDownloads(String raw) {
        final List<DownloadRecord> out = new ArrayList<>();
        if (raw == null) return out;
        final String text = raw.trim();
        if (text.isEmpty() || text.length() > MAX_DOWNLOAD_RAW_CHARS) return out;
        try {
            final Vrr.Node root = Vrr.parse(text);
            if (root == null || root.kind != 'a') return out;
            for (Vrr.Node n : root.arr) {
                if (out.size() >= MAX_DOWNLOAD_RECORDS) break;
                if (n == null || n.kind != 'o') continue;
                final Vrr.Node okN = n.obj.get("ok"), atN = n.obj.get("at"), errN = n.obj.get("error");
                final Vrr.Node msN = n.obj.get("ms"), tryN = n.obj.get("try"), detailN = n.obj.get("detail");
                final Vrr.Node shaWantN = n.obj.get("shaWant"), shaGotN = n.obj.get("shaGot");
                if (okN == null || okN.kind != 'b' || atN == null || atN.kind != 'n' || atN.num == null) continue;
                final long at;
                try {
                    at = Long.parseLong(atN.num);
                } catch (NumberFormatException e) {
                    continue;
                }
                if (at <= 0L || at > MAX_AT_MS) continue;
                final boolean ok = okN.bool;
                final String err = !ok && errN != null && errN.kind == 's' ? sanitizeError(errN.str) : "";
                // v0.5.3: a record written before the detail existed falls back to its 120-char error.
                String detail = !ok && detailN != null && detailN.kind == 's' ? sanitizeDetail(detailN.str) : "";
                if (!ok && detail.isEmpty()) detail = err;
                // v0.5.6: the stored number literal itself must be plain digits (1e3 / 1.9 rejected by wholeElapsed).
                final long ms = msN != null && msN.kind == 'n' && msN.num != null ? wholeElapsed(msN.num) : -1L;
                int tries = 0;
                if (tryN != null && tryN.kind == 'n' && tryN.num != null) {
                    try {
                        tries = validAttempts(Integer.parseInt(tryN.num));
                    } catch (NumberFormatException ignored) {
                    }
                }
                out.add(new DownloadRecord(ok, at, err, ms, tries, detail,
                        !ok && shaWantN != null && shaWantN.kind == 's' ? cleanSha(shaWantN.str) : "",
                        !ok && shaGotN != null && shaGotN.kind == 's' ? cleanSha(shaGotN.str) : ""));
            }
        } catch (Vrr.Bad | RuntimeException e) {
            return new ArrayList<>();
        }
        return out;
    }

    /**
     * v0.5.1: puts one new download result in front of the stored history and serialises the newest
     * MAX_DOWNLOAD_RECORDS entries. An invalid time is not stored; out-of-range elapsed time / tries become
     * unknown (-1 / 0); a damaged old value is ignored instead of throwing.
     */
    static String appendDownload(String raw, boolean ok, long atMs, String error, long elapsedMs, int attempts) {
        return appendDownload(raw, ok, atMs, error, elapsedMs, attempts, "", "");
    }

    /** v0.5.5: the same plus the expected / received SHA-256 of a checksum failure (hex-only, capped; "" otherwise). */
    static String appendDownload(String raw, boolean ok, long atMs, String error, long elapsedMs, int attempts,
            String shaExpected, String shaActual) {
        final List<DownloadRecord> prev = parseDownloads(raw);
        final List<DownloadRecord> all = new ArrayList<>(MAX_DOWNLOAD_RECORDS);
        if (atMs > 0L && atMs <= MAX_AT_MS) {
            // v0.5.3: the card error (120) and the detail dialog text (400) are both derived from the raw reason here.
            all.add(new DownloadRecord(ok, atMs, ok ? "" : sanitizeError(error), validElapsed(elapsedMs), validAttempts(attempts),
                    ok ? "" : sanitizeDetail(error), ok ? "" : cleanSha(shaExpected), ok ? "" : cleanSha(shaActual)));
        }
        for (DownloadRecord r : prev) {
            if (all.size() >= MAX_DOWNLOAD_RECORDS) break;
            if (r != null) all.add(r);
        }
        if (all.isEmpty()) return "";
        // v0.6.0: drop-oldest guard (same as the check history) so a serialised value is always re-readable.
        String json = downloadsJson(all);
        while (json.length() > MAX_DOWNLOAD_RAW_CHARS && all.size() > 1) {
            all.remove(all.size() - 1);
            json = downloadsJson(all);
        }
        return json.length() <= MAX_DOWNLOAD_RAW_CHARS ? json : "";
    }

    /** v0.6.0: one place that serialises the download history (newest first) as compact JSON. */
    private static String downloadsJson(List<DownloadRecord> all) {
        final StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < all.size(); ++i) {
            final DownloadRecord r = all.get(i);
            if (i > 0) b.append(',');
            b.append("{\"ok\":").append(r.ok).append(",\"at\":").append(r.atMs).append(",\"error\":")
                    .append(Vrr.q(r.error)).append(",\"ms\":").append(r.elapsedMs).append(",\"try\":")
                    .append(r.attempts);
            // v0.5.3: "detail" is written only when it differs from the 120-char error (old records read through error).
            if (!r.ok && !r.detail.equals(r.error)) b.append(",\"detail\":").append(Vrr.q(r.detail));
            // v0.5.5: the checksum digests are written only when present (old records simply lack the keys).
            if (!r.ok && !r.shaExpected.isEmpty()) b.append(",\"shaWant\":").append(Vrr.q(r.shaExpected));
            if (!r.ok && !r.shaActual.isEmpty()) b.append(",\"shaGot\":").append(Vrr.q(r.shaActual));
            b.append('}');
        }
        return b.append(']').toString();
    }

    /**
     * v0.5.1: the recent download history read from prefs — the new array when it has any valid record, otherwise
     * the single v0.4.9/v0.5.0 legacy result (keys download_ok/at/msg/ms/try) as a one-record history.
     */
    static List<DownloadRecord> downloadHistory(String rawHistory, boolean legacyOk, long legacyAt, String legacyMsg,
            long legacyMs, int legacyTries) {
        final List<DownloadRecord> parsed = parseDownloads(rawHistory);
        if (!parsed.isEmpty()) return parsed;
        final List<DownloadRecord> out = new ArrayList<>(1);
        if (legacyAt > 0L && legacyAt <= MAX_AT_MS) {
            out.add(new DownloadRecord(legacyOk, legacyAt, legacyOk ? "" : sanitizeError(legacyMsg),
                    validElapsed(legacyMs), validAttempts(legacyTries), legacyOk ? "" : sanitizeDetail(legacyMsg), "", ""));
        }
        return out;
    }

    /** v0.5.1: the non-null valid download records (at most MAX_DOWNLOAD_RECORDS, order kept). */
    private static List<DownloadRecord> keptDownloads(List<DownloadRecord> records) {
        final List<DownloadRecord> keep = new ArrayList<>(MAX_DOWNLOAD_RECORDS);
        if (records == null) return keep;
        for (DownloadRecord r : records) {
            if (r == null || r.atMs <= 0L || r.atMs > MAX_AT_MS || keep.size() >= MAX_DOWNLOAD_RECORDS) continue;
            keep.add(r);
        }
        return keep;
    }

    /**
     * v0.5.1: the card block of the recent download history. One record keeps the v0.5.0 single result line; two or
     * three records are a title + bullet lines + the 403/429 rate-limit trend when present. "" when none.
     */
    static String downloadHistoryBlock(List<DownloadRecord> records) {
        return downloadHistoryBlock(records, FILTER_ALL);
    }

    /**
     * v0.5.2: the download-history card block for one filter chip — the same UX as the check history. Only the
     * matching bullets are shown (or the filter's empty-state note); the 403/429 trend line always looks at the
     * whole history, so a filter never hides a worsening rate limit. One record with 전체 keeps the v0.5.0 single
     * result line. "" when there is no valid record at all.
     */
    static String downloadHistoryBlock(List<DownloadRecord> records, int filter) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        final int f = normalizeDownloadFilter(filter);
        final List<DownloadRecord> show = downloadFiltered(all, f);
        if (show.isEmpty()) return downloadFilterEmpty(f);
        if (all.size() == 1 && f == FILTER_ALL) {
            final DownloadRecord r = show.get(0);
            final String stats = downloadStatsLine(all);  // v0.5.3: success rate and average elapsed
            return downloadResultBlock(r.ok, r.atMs, classifySource(r), r.elapsedMs, r.attempts) + (stats.isEmpty() ? "" : "\n" + stats);
        }
        final StringBuilder b = new StringBuilder(Lang.f("s_dl_history_title", show.size()));
        for (DownloadRecord r : show) {
            b.append('\n').append('\u2022').append(' ')
                    .append(downloadRecordText(r.ok, r.atMs, classifySource(r), r.elapsedMs, r.attempts));
        }
        final String trend = rateLimitTrend(all);
        if (!trend.isEmpty()) b.append('\n').append(trend);
        final String stats = downloadStatsLine(all);  // v0.5.3: success rate / average elapsed over all records
        if (!stats.isEmpty()) b.append('\n').append(stats);
        return b.toString();
    }

    /**
     * v0.5.3 (PadCTS v1.3.11 · PadGuard v0.3.5 parity): one line of recent download statistics over all records —
     * "최근 받기 3건 중 성공 1건 (33%) · 평균 1.2초" (six languages). The average covers only records with a sane
     * elapsed time and is omitted when there is none. "" when there is no valid record.
     */
    static String downloadStatsLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        int ok = 0, timed = 0;
        long sum = 0L;
        for (DownloadRecord r : all) {
            if (r.ok) ++ok;
            if (r.elapsedMs >= 0L && r.elapsedMs <= MAX_DURATION_MS) {
                sum += r.elapsedMs;
                ++timed;
            }
        }
        final int total = all.size();
        int pct = (int) Math.round(ok * 100.0 / total);
        if (pct < 0) pct = 0;
        if (pct > 100) pct = 100;
        String out = Lang.f("s_dl_success_rate", total, ok, pct);
        if (timed > 0) {
            final long avg = Math.min(MAX_DURATION_MS, Math.max(0L, sum / timed));
            final String dur = durationText(avg);
            if (!dur.isEmpty()) out += " \u00b7 " + Lang.f("s_dl_avg_elapsed", dur);
        }
        return out;
    }

    /**
     * v0.5.3: the title line of the update card's download rows for one filter chip — "" for the single-record
     * 전체 view (its row alone is enough), the filter's empty-state note when nothing matches, else the count title.
     */
    static String downloadRowsTitle(List<DownloadRecord> records, int filter) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        final int f = normalizeDownloadFilter(filter);
        final List<DownloadRecord> show = downloadFiltered(all, f);
        if (show.isEmpty()) return downloadFilterEmpty(f);
        if (all.size() == 1 && f == FILTER_ALL) return "";
        return Lang.f("s_dl_history_title", show.size());
    }

    /** v0.5.3: the download records the update card's rows show for one filter chip (kept order, at most 3). */
    static List<DownloadRecord> downloadShown(List<DownloadRecord> records, int filter) {
        final int f = normalizeDownloadFilter(filter);
        return downloadFiltered(keptDownloads(records), f);
    }

    /** v0.5.3: one download record's row text without the "받기 결과 · " prefix (the same shape as the history bullets). */
    static String downloadRowText(DownloadRecord r) {
        if (r == null || r.atMs <= 0L || r.atMs > MAX_AT_MS) return "";
        return downloadRecordText(r.ok, r.atMs, classifySource(r), r.elapsedMs, r.attempts);
    }

    /** v0.5.3: TalkBack text of one download row — a failed row says that tapping opens its detail and next step. */
    static String downloadRowA11y(DownloadRecord r) {
        final String line = downloadRowText(r);
        if (r == null) return line;
        if (r.ok) return line;
        final String tail = downloadNextAction(r).isEmpty() ? Lang.s("s_dl_detail_open_a11y") : Lang.s("s_dl_detail_open_a11y_next");
        // v0.5.8 audit (PadCTS v1.3.18 parity): a record with an empty or invalid time has no line to lead with —
        // say only the hint, never a sentence that starts with ". " (the old code built ". 탭하여 …").
        return line.isEmpty() ? tail : line + ". " + tail;
    }

    /** v0.5.3: the detail dialog title of a failed download — "받기 실패 상세 · HTTP 429" or plain when unclassified. */
    static String downloadDetailTitle(DownloadRecord r) {
        if (r == null || r.ok) return Lang.s("s_dl_detail_title");
        // v0.6.3 (PadCTS v1.3.23 · PayCal v0.6.8 parity): classify from the stored 400-char detail first; a TLS
        // failure names itself 보안 연결 실패 in the title too.
        final String raw = classifySource(r);
        final int kind = reasonKind(raw);
        if (kind == REASON_OTHER) return Lang.s("s_dl_detail_title");
        // v0.6.1: an HTTP 5xx failure names its class "HTTP 5xx" instead of one code (the title was HTTP 503).
        final String label = kind == REASON_SERVER ? downloadCategoryLabel(FILTER_HTTP_5XX) : reasonLabel(raw);
        return label.isEmpty() ? Lang.s("s_dl_detail_title") : Lang.f("s_dl_detail_title_kind", label);
    }

    /**
     * v0.5.3 (PadCTS v1.3.11 · PadGuard v0.3.5 parity): the detail dialog body of one failed download — time, elapsed
     * and tries, the result, the masked full reason (up to 400 chars from the stored detail, else the error) and a
     * next step when there is one. "" for a success or an invalid record.
     */
    static String downloadDetailMessage(DownloadRecord r) {
        if (r == null || r.ok || r.atMs <= 0L || r.atMs > MAX_AT_MS) return "";
        final StringBuilder b = new StringBuilder();
        b.append(Lang.s("s_dl_detail_time")).append(" \u00b7 ").append(Vrr.time(r.atMs));
        final String dur = durationText(r.elapsedMs);
        if (!dur.isEmpty()) b.append(" \u00b7 ").append(dur);
        final String att = attemptText(r.attempts);
        if (!att.isEmpty()) b.append(" \u00b7 ").append(att);
        b.append('\n').append(Lang.s("s_dl_detail_result")).append(" \u00b7 ").append(Lang.s("s_download_failed"));
        String reason = sanitizeDetail(r.detail);
        if (reason.isEmpty()) reason = sanitizeDetail(r.error);
        final String raw = classifySource(r);  // v0.6.3: the full 400-char detail drives every classification below
        // v0.6.2: a pre-install blocked failure shows its explanation, never the internal install-blocked:… token.
        if (reasonKind(raw) == REASON_INSTALL_BLOCKED) {
            final String explained = reasonText(raw);
            if (!explained.isEmpty()) reason = explained;
        }
        b.append("\n\n").append(Lang.s("s_dl_detail_reason")).append('\n')
                .append(reason.isEmpty() ? Lang.s("s_dl_detail_no_reason") : reason);
        // v0.5.5: a checksum mismatch adds one short line with the masked expected / actual SHA-256 prefixes.
        final String shaLine = shaSummaryLine(r.shaExpected, r.shaActual);
        // v0.5.6: a digest-disagree failure says which published value is the API digest and which is the .sha256
        // asset instead of reusing the expected/actual file label (s_dl_detail_sha_api).
        final String shaShown = reasonKind(raw) == REASON_DIGEST
                ? shaApiSummaryLine(r.shaExpected, r.shaActual) : shaLine;
        if (!shaShown.isEmpty()) b.append("\n\n").append(shaShown);
        // v0.5.7: a damaged .sha256 asset adds its own cause line between the reason / SHA line and the next step.
        final String assetLine = reasonKind(raw) == REASON_SHA_ASSET ? shaAssetSummaryLine(raw) : "";
        if (!assetLine.isEmpty()) b.append("\n\n").append(assetLine);
        final String next = downloadNextAction(r);
        if (!next.isEmpty()) b.append("\n\n").append(Lang.s("s_dl_detail_next")).append('\n').append(next);
        return b.toString();
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): the detail body of one successful download record — time,
     * elapsed and tries, the result, the pending file name (when known), a short note and the waiting APK
     * summary (name · decimal size · SHA-256 first 12 hex). "" for a failure or an invalid record.
     */
    static String downloadSuccessDetailMessage(DownloadRecord r, String pendingName, long pendingSizeBytes,
            String pendingSha) {
        if (r == null || !r.ok || r.atMs <= 0L || r.atMs > MAX_AT_MS) return "";
        final StringBuilder b = new StringBuilder();
        b.append(Lang.s("s_dl_detail_time")).append(" \u00b7 ").append(Vrr.time(r.atMs));
        final String dur = durationText(r.elapsedMs);
        if (!dur.isEmpty()) b.append(" \u00b7 ").append(dur);
        final String att = attemptText(r.attempts);
        if (!att.isEmpty()) b.append(" \u00b7 ").append(att);
        b.append('\n').append(Lang.s("s_dl_detail_result")).append(" \u00b7 ").append(Lang.s("s_download_ok"));
        final String file = cleanFile(pendingName);
        if (!file.isEmpty()) b.append('\n').append(Lang.s("s_dl_detail_file_label")).append(" \u00b7 ").append(file);
        b.append("\n\n").append(Lang.s("s_dl_detail_ok_body"));
        final String pending = pendingSummary(pendingName, pendingSizeBytes, pendingSha);
        if (!pending.isEmpty()) b.append("\n\n").append(pending);
        return b.toString();
    }

    /**
     * v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): one line naming the waiting APK's signing key and whether it
     * matches the installed app — "대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 일치" (six languages,
     * s_dl_signer_line). The fingerprint must be the 8…6 hex shape Vrr.shortFingerprint produces; anything else
     * gives "" so a damaged value is never shown as a verified key. An unknown state reads as 확인 불가.
     */
    static String signerLine(String fingerprint, int signerState) {
        if (fingerprint == null) return "";
        final String fp = fingerprint.trim().toLowerCase(java.util.Locale.ROOT);
        if (fp.length() != 15 || fp.charAt(8) != '\u2026') return "";
        for (int i = 0; i < fp.length(); ++i) {
            if (i == 8) continue;
            final char c = fp.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return "";
        }
        final String stateKey = signerState == SIGNER_MATCH ? "s_dl_signer_match"
                : signerState == SIGNER_DIFFER ? "s_dl_signer_differ" : "s_dl_signer_unknown";
        return Lang.f("s_dl_signer_line", fp, Lang.s(stateKey));
    }

    /**
     * v0.5.9: the success detail with the waiting APK signing-key line appended under the pending-file block —
     * "… \n대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 일치". Without a valid fingerprint (or for a failure / invalid
     * record) this is exactly the four-argument body.
     */
    static String downloadSuccessDetailMessage(DownloadRecord r, String pendingName, long pendingSizeBytes,
            String pendingSha, String pendingFingerprint, int signerState) {
        return downloadSuccessDetailMessage(r, pendingName, pendingSizeBytes, pendingSha, pendingFingerprint, signerState, "");
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 parity): the success detail with the waiting APK's manifest metadata
     * ({@link #pendingMetaLine(long, int)} — "versionCode 62 \u00b7 minSdk 31") as its own line under the signer line, so the
     * success detail dialog names the same metadata as the card and the update popup. A blank or hostile value is
     * cleaned and clipped; empty metadata gives exactly the six-argument body.
     */
    static String downloadSuccessDetailMessage(DownloadRecord r, String pendingName, long pendingSizeBytes,
            String pendingSha, String pendingFingerprint, int signerState, String pendingMeta) {
        final String base = downloadSuccessDetailMessage(r, pendingName, pendingSizeBytes, pendingSha);
        if (base.isEmpty()) return "";
        final String signer = signerLine(pendingFingerprint, signerState);
        final String meta = cleanMeta(pendingMeta);
        final StringBuilder b = new StringBuilder(base);
        if (!signer.isEmpty()) b.append("\n").append(signer);
        if (!meta.isEmpty()) b.append("\n").append(Lang.f("s_dl_meta_line", meta));
        return b.toString();
    }

    /** v0.6.3: one safe line of waiting-APK metadata — cleaned, token-masked and clipped to 80 chars; "" when empty. */
    private static String cleanMeta(String raw) {
        if (raw == null) return "";
        return clipClean(sanitizeBase(raw), 80);
    }

    /**
     * v0.5.7: the failure detail body plus the waiting-APK summary block when a verified APK is still on disk.
     * Without a pending file this is exactly {@link #downloadDetailMessage(DownloadRecord)}.
     */
    static String downloadDetailMessage(DownloadRecord r, String pendingName, long pendingSizeBytes,
            String pendingSha) {
        final String base = downloadDetailMessage(r);
        if (base.isEmpty()) return "";
        final String pending = pendingSummary(pendingName, pendingSizeBytes, pendingSha);
        return pending.isEmpty() ? base : base + "\n\n" + pending;
    }

    /**
     * v0.5.7: true when a record's detail dialog can be opened — a failed record, or a successful record while its
     * verified APK is still waiting on disk.
     */
    static boolean downloadDetailOpenable(DownloadRecord r, boolean hasPendingApk) {
        if (r == null) return false;
        return !r.ok || hasPendingApk;
    }

    /**
     * v0.5.7: TalkBack text of a download row that can be opened — a failed row keeps its v0.5.3 tap hint, and a
     * successful row with a waiting APK says it opens the waiting file details and that a long press copies them.
     * Rows without a pending APK keep the plain line.
     */
    static String downloadRowA11y(DownloadRecord r, boolean hasPendingApk) {
        if (r == null) return "";
        if (!r.ok) return downloadRowA11y(r);
        final String line = downloadRowText(r);
        if (!hasPendingApk || line.isEmpty()) return line;
        return line + ". " + Lang.s("s_dl_open_pending_a11y") + ". " + Lang.s("s_dl_longpress_a11y");
    }

    /**
     * v0.5.3: the concrete next step of one failed download (six languages), or "" when there is nothing the user can
     * do differently (a cancel, HTTP 404, a refused address …). Offline/403/timeout reuse the update-check wording.
     * v0.6.1: HTTP 5xx ("잠시 뒤 [다시 받기]"), TLS and a download-specific offline sentence get their own next actions.
     */
    static String downloadNextAction(String rawError) {
        final String clean = classifyText(rawError);
        if (clean.isEmpty()) return "";
        switch (reasonKind(clean)) {
            case REASON_OFFLINE: return Lang.s("s_dl_next_offline");
            case REASON_403: return Lang.s("s_upd_next_403");
            case REASON_SERVER: return Lang.s("s_dl_next_5xx");
            case REASON_TIMEOUT: return Lang.s("s_upd_next_timeout");
            case REASON_TLS: return Lang.s("s_dl_next_tls");
            case REASON_SPACE: return Lang.s("s_dl_next_space");
            case REASON_CHECKSUM:
            case REASON_MISMATCH:
            case REASON_DIGEST:
            case REASON_INTEGRITY:
            case REASON_INCOMPLETE:
            case REASON_EMPTY: return Lang.s("s_dl_next_verify");
            case REASON_SHA_ASSET: return Lang.s("s_dl_next_sha_asset");  // v0.5.7: the .sha256 asset itself is damaged
            default: return "";
        }
    }

    /**
     * v0.6.1: HTTP 5xx, TLS and a download-specific offline sentence get their own next actions.
     * v0.6.3 (PadCTS v1.3.23 parity): a record is classified from its stored 400-char detail first, so a TLS or
     * 5xx cue past the 120-char card label still gets its own next step.
     */
    static String downloadNextAction(DownloadRecord rec) {
        return rec == null || rec.ok ? "" : downloadNextAction(classifySource(rec));
    }

    /**
     * v0.5.4: true for a failed download whose detail dialog offers the [다시 받기] shortcut — a checksum / integrity /
     * incomplete / empty failure or a timeout, where downloading the same release again can actually succeed. An HTTP
     * 404, a refused address, a full volume or a cancel has nothing to retry immediately, so it returns false.
     * v0.6.1: an HTTP 5xx server failure is retryable too ("잠시 뒤 [다시 받기]").
     */
    static boolean downloadRetryable(String rawError) {
        switch (reasonKind(rawError)) {
            case REASON_CHECKSUM:
            case REASON_MISMATCH:
            case REASON_DIGEST:
            case REASON_SHA_ASSET:
            case REASON_INTEGRITY:
            case REASON_INCOMPLETE:
            case REASON_EMPTY:
            case REASON_TIMEOUT:
            case REASON_SERVER:
                return true;
            default:
                return false;
        }
    }

    /** v0.6.3 (PadCTS v1.3.23 parity): retryable decided from the record's stored 400-char detail first. */
    static boolean downloadRetryable(DownloadRecord rec) {
        return rec != null && !rec.ok && downloadRetryable(classifySource(rec));
    }

    /** v0.5.2: counts over the shown download history — { all, success, failure } (never more than MAX_DOWNLOAD_RECORDS). */
    static int[] downloadCounts(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        int ok = 0;
        for (DownloadRecord r : all) if (r.ok) ++ok;
        return new int[]{all.size(), ok, all.size() - ok};
    }

    /** v0.5.2: the valid download records that match one filter chip — 전체 / 성공 / 실패 or a v0.5.9 failure class. */
    static List<DownloadRecord> downloadFiltered(List<DownloadRecord> records, int filter) {
        final List<DownloadRecord> out = new ArrayList<>(MAX_DOWNLOAD_RECORDS);
        final int f = normalizeDownloadFilter(filter);
        for (DownloadRecord r : keptDownloads(records)) {
            if (f == FILTER_OK && !r.ok) continue;
            if (f == FILTER_FAIL && r.ok) continue;
            if (isCategoryFilter(f) && downloadFailureClass(r) != f) continue;
            out.add(r);
        }
        return out;
    }

    /**
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 · PadFont v1.3.17 parity): the download filter really in effect.
     * The basic chips 전체 · 성공 · 실패 are kept as the user chose them — a chosen 성공 chip with 0 matching
     * records stays, and with no valid record at all the restored filter is kept (it comes back with the next
     * record). Only a failure-class chip whose matching records have all rotated out of the last ten records falls
     * back to 전체, so new records are never hidden behind a class chip that is no longer shown. An unknown value
     * reads as 전체.
     */
    static int downloadEffectiveFilter(List<DownloadRecord> records, int filter) {
        final int f = normalizeDownloadFilter(filter);
        if (!isCategoryFilter(f)) return f;
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return f;
        if (downloadFilterCount(all, f) > 0) return f;
        return FILTER_ALL;
    }

    /** v0.6.0: how many valid recent download records are failures (a success or a user cancel is not a failure). */
    static int downloadFailureCount(List<DownloadRecord> records) {
        int n = 0;
        for (DownloadRecord r : keptDownloads(records)) if (!r.ok && !downloadCanceled(r)) ++n;
        return n;
    }

    /**
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): one line of failure-class counts over the valid recent
     * records in the chip order and wording — "HTTP 403 1 · HTTP 5xx 0 · 시간 초과 1 · 체크섬 0 · 체크섬 파일 손상 0 ·
     * 저장 공간 부족 0 · 그 밖의 실패 0". "" when there is no valid record, "실패 없음" when no failure (success or
     * cancel only). Because every failure now belongs to exactly one class the counts add up to the failure count.
     */
    static String downloadCategoryCountsLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        if (downloadFailureCount(all) == 0) return Lang.s("s_dl_no_failures");
        final StringBuilder b = new StringBuilder();
        for (int f : DOWNLOAD_CATEGORY_FILTERS) {
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append(downloadCategoryLabel(f)).append(' ').append(downloadFilterCount(all, f));
        }
        return b.toString();
    }

    /**
     * v0.6.5 (PadGuard v0.3.15 · NextStop v0.1.42 · PadFont v1.3.23 parity): the compact [기록 요약] download
     * failure-class line — only the classes that actually have records, in chip order (e.g. {@code HTTP 5xx 1 ·
     * TLS 1}). "" when nothing failed. The zero-padded list stays in {@link #downloadCategoryCountsLine} for the
     * [진단 공유] header.
     */
    static String downloadSummaryCategoryLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (downloadFailureCount(all) == 0) return "";
        final StringBuilder b = new StringBuilder();
        for (int f : DOWNLOAD_CATEGORY_FILTERS) {
            final int n = downloadFilterCount(all, f);
            if (n <= 0) continue;
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append(downloadCategoryLabel(f)).append(' ').append(n);
        }
        return b.toString();
    }

    /** v0.6.0: the direction word of one success-rate trend (상승 · 하락 · 유지, six languages). */
    private static String trendDirection(int newestPct, int olderPct) {
        return Lang.s(newestPct > olderPct ? "s_trend_up" : newestPct < olderPct ? "s_trend_down" : "s_trend_same");
    }

    /**
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): the success-rate trend over the recent download records —
     * the newest record's result against the success rate of the older ones (newest-first order):
     * "성공률 추세 · 이전 2건 50% → 최신 1건 100% (상승)" (six languages). A cancel or failure counts as not successful.
     * "" with fewer than two valid records.
     */
    static String downloadTrendLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.size() < 2) return "";
        final int newestPct = all.get(0).ok ? 100 : 0;
        int olderOk = 0;
        for (int i = 1; i < all.size(); ++i) if (all.get(i).ok) ++olderOk;
        final int olderTotal = all.size() - 1;
        final int olderPct = percentOf(olderOk, olderTotal);
        return Lang.f("s_dl_trend", olderTotal, olderPct, newestPct, trendDirection(newestPct, olderPct));
    }

    /**
     * v0.6.0 (PadCTS v1.3.20 parity): the same trend over the recent update-check records —
     * "확인 성공률 추세 · 이전 4건 50% → 최신 1건 100% (상승)". "" with fewer than two valid records.
     */
    static String checkTrendLine(List<Record> records) {
        final List<Record> all = kept(records);
        if (all.size() < 2) return "";
        final int newestPct = all.get(0).ok ? 100 : 0;
        int olderOk = 0;
        for (int i = 1; i < all.size(); ++i) if (all.get(i).ok) ++olderOk;
        final int olderTotal = all.size() - 1;
        final int olderPct = percentOf(olderOk, olderTotal);
        return Lang.f("s_upd_check_trend", olderTotal, olderPct, newestPct, trendDirection(newestPct, olderPct));
    }

    /** v0.5.2: the empty-state sentence of one download filter chip; "" for FILTER_ALL. */
    static String downloadFilterEmpty(int filter) {
        final int f = normalizeDownloadFilter(filter);
        if (f == FILTER_OK) return Lang.s("s_dl_filter_none_ok");
        if (f == FILTER_FAIL) return Lang.s("s_dl_filter_none_fail");
        if (isCategoryFilter(f)) return Lang.f("s_dl_filter_none_cat", downloadCategoryLabel(f));
        return "";
    }

    /** v0.5.2: the report line of the chosen download filter chip with its count; "" when no download history. */
    static String downloadFilterStateLine(int filter, List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        final int f = normalizeDownloadFilter(filter);
        final int[] counts = downloadCounts(all);
        final int count = f == FILTER_OK ? counts[1] : f == FILTER_FAIL ? counts[2]
                : isCategoryFilter(f) ? downloadFilterCount(all, f) : counts[0];
        return Lang.f("s_dl_filter_state", downloadFilterLabel(f, count));
    }

    /**
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): the second download line of the [진단 공유] header — the chosen
     * filter chip with its count and the per-class failure counts in one line:
     * "받기 이력 필터: HTTP 403 1 · 실패 분류: HTTP 403 1 · HTTP 5xx 0 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 0 ·
     * 저장 공간 부족 0 · 그 밖의 실패 0" (six languages). "" when there is no valid download record.
     */
    static String downloadShareDetailLine(int filter, List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        final int f = normalizeDownloadFilter(filter);
        final String label = downloadFilterLabel(f, downloadFilterCount(all, f));
        final String cats = downloadCategoryCountsLine(all);
        return Lang.f("s_dl_diag_filter_cats", label, cats);
    }

    /**
     * v0.5.2: the share header line of the recent download history — the newest result and the 403/429 trend ("한도
     * 응답 없음" when no limit hit). "" when there is no download record.
     */
    static String downloadShareLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        final DownloadRecord n = all.get(0);
        final String latest = Lang.s(n.ok ? "s_download_ok" : "s_download_failed") + " \u00b7 " + Vrr.time(n.atMs);
        final String trend = rateLimitTrend(all);
        return Lang.f("s_upd_diag_dl_header", latest, trend.isEmpty() ? Lang.s("s_dl_rate_none") : trend);
    }

    /**
     * v0.5.1: the download-history block of the unified diagnostic report — title, up to three cleaned/clipped
     * record lines (full "받기 결과 · ..." form) and the 403/429 trend line. "" when none.
     */
    static String downloadHistoryReportBlock(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        final StringBuilder b = new StringBuilder(clipLine(Lang.f("s_dl_history_title", all.size())));
        for (DownloadRecord r : all) {
            final String body = downloadRecordText(r.ok, r.atMs, classifySource(r), r.elapsedMs, r.attempts);
            if (body.isEmpty()) continue;
            b.append('\n').append("\u2022 ").append(clipLine(Lang.s("s_download_result") + " \u00b7 " + body));
        }
        final String trend = rateLimitTrend(all);
        if (!trend.isEmpty()) b.append('\n').append(clipLine(trend));
        final String stats = downloadStatsLine(all);  // v0.5.3: success rate and average elapsed
        if (!stats.isEmpty()) b.append('\n').append(clipLine(stats));
        final String counts = downloadCountsLine(all);  // v0.5.8: per-outcome counts line
        if (!counts.isEmpty()) b.append('\n').append(clipLine(Lang.s("s_dl_counts_label") + ": " + counts));
        // v0.6.1: the diagnostic report body carries the download success-rate trend and failure-class counts.
        final String dlTrend = downloadTrendLine(all);
        if (!dlTrend.isEmpty()) b.append('\n').append(clipLine(dlTrend));
        if (downloadFailureCount(all) > 0) {
            final String cats = downloadCategoryCountsLine(all);
            if (!cats.isEmpty()) b.append('\n').append(clipLine(Lang.f("s_dl_cat_counts", cats)));
        }
        return b.toString();
    }

    /**
     * v0.5.1: the 403/429 rate-limit trend over the shown download history (oldest to newest arrow sequence):
     * "한도 응답 추이: 정상 → 429 → 429 · 악화". "" when no record hit HTTP 403/429. Verdict: 악화 when the newest
     * record is a limit hit and the limit hit more than once, 최근 1건 for one hit at the newest, 해소 when the
     * newest is no longer a limit hit.
     */
    static String rateLimitTrend(List<DownloadRecord> records) {
        final List<DownloadRecord> keep = keptDownloads(records);
        if (keep.isEmpty()) return "";
        int hits = 0;
        final StringBuilder seq = new StringBuilder();
        for (int i = keep.size() - 1; i >= 0; --i) {  // oldest first
            final DownloadRecord r = keep.get(i);
            final int kind = r.ok ? -1 : reasonKind(classifySource(r));
            final String token;
            if (r.ok) token = Lang.s("s_dl_rate_ok");
            else if (kind == REASON_403) {
                token = "403";
                ++hits;
            } else if (kind == REASON_429) {
                token = "429";
                ++hits;
            } else token = Lang.s("s_dl_rate_other");
            if (seq.length() > 0) seq.append(" \u2192 ");
            seq.append(token);
        }
        if (hits == 0) return "";
        final DownloadRecord newest = keep.get(0);
        final int newestKind = newest.ok ? -1 : reasonKind(classifySource(newest));
        final boolean newestHit = newestKind == REASON_403 || newestKind == REASON_429;
        final String verdict = newestHit ? (hits >= 2 ? Lang.s("s_dl_rate_worse") : Lang.s("s_dl_rate_once"))
                : Lang.s("s_dl_rate_cleared");
        return Lang.f("s_dl_rate_trend", seq.toString(), verdict);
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

    // ------------------------------------------------------------------ v0.5.8 (PadCTS v1.3.18 · PayCal v0.6.3 parity)

    /**
     * v0.5.8: the update card's record area folds into one summary line + [기록 펼치기]/[기록 접기] once BOTH the
     * check history and the download history hold at least this many valid records.
     */
    static final int MIN_COMPRESS_RECORDS = 3;

    /** v0.5.8: rounded 0..100 percentage; 0 for an empty side. */
    private static int percentOf(int part, int total) {
        if (total <= 0) return 0;
        int pct = (int) Math.round(part * 100.0 / total);
        if (pct < 0) pct = 0;
        if (pct > 100) pct = 100;
        return pct;
    }

    /** v0.5.8: true when both the check history and the download history hold 3 or more valid records. */
    static boolean recordsCompressible(List<Record> checks, List<DownloadRecord> downloads) {
        return kept(checks).size() >= MIN_COMPRESS_RECORDS && keptDownloads(downloads).size() >= MIN_COMPRESS_RECORDS;
    }

    /**
     * v0.5.8: the one-line summary of the compressed record area —
     * "확인 5건(성공률 60%) · 다운로드 3건(성공률 33%)" (six languages). Success means an ok check / an ok download;
     * canceled and failed downloads count in the total only. "" when neither side has a record.
     */
    static String recordsSummary(List<Record> checks, List<DownloadRecord> downloads) {
        final List<Record> c = kept(checks);
        final List<DownloadRecord> d = keptDownloads(downloads);
        if (c.isEmpty() && d.isEmpty()) return "";
        int checkOk = 0;
        for (Record r : c) if (r.ok) ++checkOk;
        int dlOk = 0;
        for (DownloadRecord r : d) if (r.ok) ++dlOk;
        return Lang.f("s_records_summary", c.size(), percentOf(checkOk, c.size()), d.size(), percentOf(dlOk, d.size()));
    }

    /** v0.5.8: the compressed record area's toggle label — 기록 펼치기 when collapsed, 기록 접기 when open. */
    static String recordsToggleLabel(boolean expanded) {
        return Lang.s(expanded ? "s_records_less" : "s_records_more");
    }

    /** v0.5.8: TalkBack description of the record-area toggle — "기록 요약, 확인 5건 · 다운로드 3건, 기록 펼치기". */
    static String recordsToggleA11y(List<Record> checks, List<DownloadRecord> downloads, boolean expanded) {
        return Lang.f("s_records_toggle_a11y", kept(checks).size(), keptDownloads(downloads).size(), recordsToggleLabel(expanded));
    }

    /** v0.5.8: true when a failed download record was a user cancel (the worker recorded "interrupted"). */
    static boolean downloadCanceled(DownloadRecord r) {
        return r != null && !r.ok && reasonKind(classifySource(r)) == REASON_INTERRUPTED;
    }

    /**
     * v0.6.6 (PadGuard v0.3.16 · PadRemote v0.1.43 parity): the compact [기록 요약] check counts line — only the totals
     * over the recent ten records, "성공 3 · 실패 2" (s_update_summary), without the per-reason listing (the class line
     * under it names every failure class). The detailed {@link #summaryLine} keeps the per-reason breakdown for the
     * card, the share header and the report. "" with no valid record.
     */
    static String summaryCountsLine(List<Record> records) {
        final List<Record> all = kept(records);
        if (all.isEmpty()) return "";
        int ok = 0;
        for (Record r : all) if (r.ok) ++ok;
        return Lang.f("s_update_summary", ok, all.size() - ok);
    }

    /**
     * v0.6.6 (PadGuard v0.3.16 · PadRemote v0.1.43 parity): the compact [기록 요약] download counts line —
     * "성공 1 · 취소 1 · 실패 2" (s_dl_counts) over the recent ten records, without the per-reason listing that
     * {@link #downloadCountsLine} keeps for the report. "" with no valid record.
     */
    static String downloadSummaryCountsLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        int ok = 0, canceled = 0, failed = 0;
        for (DownloadRecord r : all) {
            if (r.ok) ++ok;
            else if (downloadCanceled(r)) ++canceled;
            else ++failed;
        }
        return Lang.f("s_dl_counts", ok, canceled, failed);
    }

    /**
     * v0.5.8 (PadCTS v1.3.18 parity): the per-outcome counts line of the stored download records —
     * "성공 1 · 취소 1 · 실패 1 · 체크섬 불일치 ×1" — plus each failure reason with its count in first-seen order.
     * Success is ok; canceled is the interrupted record; every other result counts as a failure. "" when none.
     */
    static String downloadCountsLine(List<DownloadRecord> records) {
        final List<DownloadRecord> all = keptDownloads(records);
        if (all.isEmpty()) return "";
        int ok = 0, canceled = 0, failed = 0;
        final java.util.LinkedHashMap<String, Integer> reasons = new java.util.LinkedHashMap<>();
        for (DownloadRecord r : all) {
            if (r.ok) {
                ++ok;
            } else if (downloadCanceled(r)) {
                ++canceled;
            } else {
                ++failed;
                String why = reasonLabel(classifySource(r));
                if (why.isEmpty()) why = Lang.s("s_upd_short_other");
                final Integer prev = reasons.get(why);
                reasons.put(why, prev == null ? 1 : prev + 1);
            }
        }
        final StringBuilder b = new StringBuilder(Lang.f("s_dl_counts", ok, canceled, failed));
        if (!reasons.isEmpty()) {
            b.append(" \u00b7 ");
            boolean first = true;
            for (java.util.Map.Entry<String, Integer> e : reasons.entrySet()) {
                if (!first) b.append(", ");
                first = false;
                b.append(e.getKey()).append(" \u00d7").append(e.getValue());
            }
        }
        return b.toString();
    }

    /**
     * v0.5.8 (PayCal v0.6.3 · PadCTS v1.3.18 parity): the body of the [파일 지우기] confirmation dialog — the waiting
     * file summary (name · decimal size · first 12 SHA-256 hex) and, after a blank line, the warning that the
     * install button disappears. "" when no waiting file is known.
     */
    static String deleteConfirmBody(String name, long sizeBytes, String sha256) {
        final String sum = pendingSummary(name, sizeBytes, sha256);
        return sum.isEmpty() ? "" : sum + "\n\n" + Lang.s("s_dl_delete_warning");
    }

    /** v0.5.8: short label of the newest failed check record, or "" when there is no failure. */
    static String newestCheckFailureLabel(List<Record> checks) {
        for (Record r : kept(checks)) {
            if (r.ok) continue;
            final String label = reasonLabel(classifySource(r));
            return label.isEmpty() ? Lang.s("s_upd_short_other") : label;
        }
        return "";
    }

    /** v0.5.8: short label of the newest failed (not canceled) download record, or "" when there is none. */
    static String newestDownloadFailureLabel(List<DownloadRecord> downloads) {
        final DownloadRecord r = newestDownloadFailure(downloads);
        if (r == null) return "";
        final String label = reasonLabel(classifySource(r));
        return label.isEmpty() ? Lang.s("s_upd_short_other") : label;
    }

    /**
     * v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): the newest failed (not success, not canceled) download record
     * in newest-first order, or null. Only this record is offered the [다시 받기] shortcut.
     */
    static DownloadRecord newestDownloadFailure(List<DownloadRecord> downloads) {
        for (DownloadRecord r : keptDownloads(downloads)) {
            if (r.ok || downloadCanceled(r)) continue;
            return r;
        }
        return null;
    }

    /**
     * v0.5.9: true when rec is the newest failed download record among the stored records — only that one keeps
     * the [다시 받기] shortcut; an older failure stays read-only. Compared by every stored field it shows.
     */
    static boolean isNewestDownloadFailure(DownloadRecord rec, List<DownloadRecord> downloads) {
        if (rec == null) return false;
        final DownloadRecord newest = newestDownloadFailure(downloads);
        if (newest == null) return false;
        return newest == rec || (newest.atMs == rec.atMs && newest.ok == rec.ok && newest.elapsedMs == rec.elapsedMs
                && newest.attempts == rec.attempts && newest.error.equals(rec.error) && newest.detail.equals(rec.detail)
                && newest.shaExpected.equals(rec.shaExpected) && newest.shaActual.equals(rec.shaActual));
    }

    /**
     * v0.5.8 (PayCal v0.6.3 [기록 요약] parity): the unified summary dialog body for the check and download records —
     * "확인 기록 · <summaryLine>" / [확인 성공률 추세] / "최신 확인 실패 · <label>" / blank line /
     * "다운로드 기록 · <stats>" / [성공률 추세] / [실패 분류별 건수] / "최신 다운로드 실패 · <label>" (six languages);
     * "없음" when a side has no record. "" when both are empty.
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): adds the success-rate trend lines ("성공률 추세 · 이전 N건 P%
     * → 최신 1건 Q% (방향)" and the check equivalent) under each statistics line and the failure-class counts line
     * under the download statistics.
     * v0.6.6 (PadGuard v0.3.16 · PadRemote v0.1.43 parity): the counts lines are compact — the check statistics line
     * drops the per-reason listing (summaryCountsLine) and the download side gets a "건수 · 성공 · 취소 · 실패" line
     * (downloadSummaryCountsLine) instead of per-reason labels; the class lines carry the failure classes.
     */
    static String summaryDialogBody(List<Record> checks, List<DownloadRecord> downloads) {
        final List<Record> c = kept(checks);
        final List<DownloadRecord> d = keptDownloads(downloads);
        if (c.isEmpty() && d.isEmpty()) return "";
        final String none = Lang.s("s_dl_summary_none");
        final StringBuilder b = new StringBuilder();
        final String checkSum = summaryCountsLine(c);  // v0.6.6: compact totals, no per-reason listing
        b.append(Lang.s("s_dl_summary_checks")).append(" \u00b7 ").append(checkSum.isEmpty() ? none : checkSum);
        final String cTrend = checkTrendLine(c);
        if (!cTrend.isEmpty()) b.append('\n').append(cTrend);
        // v0.6.1 (PayCal v0.6.6 parity): the check failure-class counts line, only when a check failed.
        if (checkFailureCount(c) > 0) {
            // v0.6.5 (PadGuard v0.3.15 parity): the summary lists only the classes that actually have records.
            final String cCats = checkSummaryCategoryLine(c);
            if (!cCats.isEmpty()) b.append('\n').append(Lang.f("s_upd_check_cat_counts", cCats));
        }
        final String checkFail = newestCheckFailureLabel(c);
        b.append('\n').append(Lang.s("s_dl_summary_latest_check_fail")).append(" \u00b7 ").append(checkFail.isEmpty() ? none : checkFail);
        b.append("\n\n");
        final String dlSum = downloadStatsLine(d);
        b.append(Lang.s("s_dl_summary_downloads")).append(" \u00b7 ").append(dlSum.isEmpty() ? none : dlSum);
        final String dTrend = downloadTrendLine(d);
        if (!dTrend.isEmpty()) b.append('\n').append(dTrend);
        // v0.6.6 (PadGuard v0.3.16 · PadRemote v0.1.43 parity): compact download counts line — no per-reason breakdown
        // in the summary dialog (the failure-class line right below names every class).
        if (!d.isEmpty()) {
            final String dlCounts = downloadSummaryCountsLine(d);
            if (!dlCounts.isEmpty()) b.append('\n').append(Lang.f("s_upd_summary_counts", dlCounts));
        }
        // v0.6.5 (PadGuard v0.3.15 · PadFont v1.3.23 parity): the summary lists only the classes that actually have
        // records, and only when a download failed (a success-only history reads no failure-class line).
        if (downloadFailureCount(d) > 0) {
            final String cats = downloadSummaryCategoryLine(d);
            if (!cats.isEmpty()) b.append('\n').append(Lang.f("s_dl_cat_counts", cats));
        }
        final String dlFail = newestDownloadFailureLabel(d);
        b.append('\n').append(Lang.s("s_dl_summary_latest_dl_fail")).append(" \u00b7 ").append(dlFail.isEmpty() ? none : dlFail);
        return b.toString();
    }

    // ------------------------------------------------------------------ v0.6.1: one-time undo of a cleared history

    /**
     * v0.6.1 (PayCal v0.6.6 parity): the title of the one-time undo dialog shown right after a history was cleared —
     * "확인 기록을 지웠습니다" / "다운로드 기록을 지웠습니다" (six languages).
     */
    static String clearUndoTitle(boolean downloads) {
        return Lang.s(downloads ? "s_dl_clear_undo_title" : "s_upd_clear_undo_title");
    }

    /** v0.6.1: the body of the undo dialog — the cleared count and that it can be undone once; "" for 0 or less. */
    static String clearUndoBody(int count, boolean downloads) {
        if (count <= 0) return "";
        return Lang.f(downloads ? "s_dl_clear_undo_body" : "s_upd_clear_undo_body", Math.min(MAX_RECORDS, count));
    }

    /** v0.6.1: the toast after an undo — the restored count, or that there was nothing to restore. */
    static String undoDoneToast(int count, boolean downloads) {
        if (count > 0) return Lang.f(downloads ? "s_dl_undo_done" : "s_upd_undo_done", Math.min(MAX_RECORDS, count));
        return Lang.s(downloads ? "s_dl_undo_none" : "s_upd_undo_none");
    }

    /**
     * v0.6.4 (PayCal v0.6.9 · PadCTS v1.3.24 · PadGuard v0.3.14 parity): whether the [되돌리기] confirmation may be
     * shown again after the screen was recreated — a non-empty stash, count > 0, and no check record stored in the
     * meantime (the stored value is empty or holds no valid record). Same guard as Update.undoClearCheckHistory.
     */
    static boolean canUndo(String stashRaw, int count, String storedRaw) {
        if (stashRaw == null || stashRaw.isEmpty() || count <= 0) return false;
        return storedRaw == null || parse(storedRaw).isEmpty();
    }

    /**
     * v0.6.4: the download counterpart of {@link #canUndo(String, int, String)} — a legacy single-result stash
     * (no history array, downloaded before v0.5.1) counts as a stash as well, just like Update.undoClearDownloadHistory.
     */
    static boolean canUndoDownload(String stashRaw, boolean legacy, int count, String storedRaw) {
        if ((stashRaw == null || stashRaw.isEmpty()) && !legacy) return false;
        if (count <= 0) return false;
        return storedRaw == null || parseDownloads(storedRaw).isEmpty();
    }
}
