package dev.warage.smoothos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SmoothOS: the parts of the ColorOS 17 (OPD2515) refresh-rate work that need no Android.
 *
 * <p>Kept free of Android so that tools/test.sh can hold them on a PC: the JSON patch of
 * {@code /my_product/etc/oplus_vrr_config.json} (TouchIdle), the parser for
 * {@code dumpsys oplus_vrr_service}, the per-app refresh-rate request (ColorOS 17
 * {@code oplusscreenmode} transaction 12, rateId 1=90, 2=60, 3=120, 4=144, 7=165, 0=release),
 * the actual active display mode parser ({@code cmd display get-active-mode 0}) and the
 * {@code service call} return-value reader, strict validation of backed-up settings, masking of
 * diagnostics, and the command builders (Windows CMD, PowerShell, shell) with injection defence.
 *
 * <p>The original file on the device is never written to: a validated copy is bind-mounted over it
 * in PID 1's mount namespace (nsenter -t 1 -m), and a cold reboot returns to stock.
 */
final class Vrr {
    /** The stock ColorOS 17 config. Never written in place. */
    static final String DST = "/my_product/etc/oplus_vrr_config.json";
    /** Where SmoothOS keeps its work copy and the untouched original copy (root shell only). */
    static final String DIR = "/data/local/tmp/smoothos";
    static final String WORK = DIR + "/oplus_vrr_config.smoothos.json";
    static final String BACKUP = DIR + "/oplus_vrr_config.original.json";
    /** The keys the brief names; all four must exist as booleans before anything is changed. */
    static final String[] PATCH_KEYS = {"touch_idle", "hw_enable", "sw_enable", "touch_frame_change"};

    /** ColorOS 17 OplusDisplayModeService vote: 4 = requestRefreshRate, rateId 3 = 120 Hz. */
    static final String VOTE_ON = "service call oplusscreenmode 4 i32 1 i32 3";
    static final String VOTE_OFF = "service call oplusscreenmode 4 i32 0 i32 3";

    /**
     * ColorOS 17 (verified on OnePlus 15T, ColorOS 17.0.1.200) per-app request: transaction 12 is
     * requestGameRefreshRate(String pkg, int rateId). The rate ids are not in Hz order: 1=90, 2=60,
     * 3=120, 4=144, 7=165, and 0 releases the app's entry. The table is in-memory and cleared by a reboot.
     */
    static final int TX_APP_RATE = 12;
    static final int RATE_OFF = 0, RATE_90 = 1, RATE_60 = 2, RATE_120 = 3, RATE_144 = 4, RATE_165 = 7;
    static final String PACKAGE_PATTERN = "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+";
    static final int PACKAGE_MAX = 128;
    /** v0.0.4: how many per-app refresh-rate presets a backup or the local setting may hold. */
    static final int APP_PRESET_MAX = 128;
    /** v0.1.2: app-list filter chips — 전체 / 지정됨 / 미지정. */
    static final int APP_FILTER_ALL = 0, APP_FILTER_ASSIGNED = 1, APP_FILTER_UNASSIGNED = 2;
    /** v0.1.6: app-list sort chips — 이름순 / 주사율순 / 미설치 아래로. */
    static final int SORT_NAME = 0, SORT_RATE = 1, SORT_UNINSTALLED = 2;
    /** v0.1.3: the confirmation dialog lists at most this many packages to prune, then "… and N more". */
    static final int PRUNE_LIST_MAX = 20;
    /** v0.1.2 (self discovery, qoqoqi 0.24): battery temperature (°C) at or above which the system may thermal-throttle. */
    static final float HOT_BATTERY_C = 40f;
    /** v0.1.4: thermal auto-pause hysteresis — pause automatic re-votes at 40.0 °C or above, resume at 38.0 °C or below. */
    static final float THERMAL_PAUSE_C = 40f, THERMAL_RESUME_C = 38f;
    /**
     * v0.1.5: where a battery temperature reading came from. Only these three tokens are ever shown; anything else
     * (an older helper that sends none, a corrupted bundle) becomes "" and the plain line is used instead.
     */
    static final String SRC_SYSFS = "sysfs", SRC_DUMPSYS = "dumpsys", SRC_BROADCAST = "broadcast";
    /**
     * v0.2.8: how long a last good battery temperature read stays valid without a new successful read (5 minutes).
     * After that the Broker expires it honestly to NaN/미확인 (Vrr.batteryStale) instead of keeping a stale value for ever.
     */
    static final long BATTERY_STALE_MS = 5L * 60L * 1000L;
    /**
     * v0.2.9: why a battery reading that did arrive is no longer current: 0 = not expired, 1 = the last good reading
     * is at least maxAgeMs old, 2 = the monotonic clock went backwards. A plain unknown (never read) is 0: only an
     * expired reading gets a reason ("갱신 오래됨(5분 초과)" and the like) next to 미확인.
     */
    static final int BATTERY_AGE_OK = 0, BATTERY_AGE_OLD = 1, BATTERY_AGE_CLOCK = 2;

    /**
     * v0.3.1: the honest state of the engine file on disk (Packs), so a missing, damaged or failed-rollback
     * engine.dll is never quietly reported as a success. 0 = the built-in engine or a sound engine.dll is in use,
     * 1 = engine.dll is missing while engine-before.dll was left behind (interrupted / failed restore),
     * 2 = engine.dll could not be used (damaged, wrong signature or edition) and the built-in engine is back,
     * 3 = restoring the previous engine failed, so the built-in engine is back,
     * 4 = v0.3.8: a dropped engine's engine.dll could not be removed and stays on disk until the next load retries.
     */
    static final int ENGINE_OK = 0, ENGINE_ABSENT = 1, ENGINE_CORRUPT = 2, ENGINE_ROLLBACK_FAILED = 3, ENGINE_LEFTOVER = 4;

    /**
     * v0.3.8: a state whose engine.dll may still be the engine we dropped but could not delete. load() retries the
     * delete before reading engine.dll, so the dropped engine is never read back silently. (A rollback-failed state
     * with engine.dll still on disk can only come from a delete that failed before the restore move.)
     */
    static boolean engineLeftover(int kind, boolean engineFile) {
        return engineFile && (kind == ENGINE_LEFTOVER || kind == ENGINE_ROLLBACK_FAILED);
    }

    /**
     * v0.3.2: what Packs.load should do with the engine files on disk, decided from what is there (pure, so VrrTest
     * checks it). ENGINE_FIX_READ = read and check engine.dll (nothing in memory) or keep it (already in use),
     * ENGINE_FIX_RECOVER = engine.dll is gone while engine-before.dll is still there (try to put it back),
     * ENGINE_FIX_VANISHED = engine.dll disappeared under a running engine with no backup (say so, back to the app's),
     * ENGINE_FIX_NONE = nothing on disk (built-in engine; a saved state stays visible).
     */
    static final int ENGINE_FIX_READ = 0, ENGINE_FIX_RECOVER = 1, ENGINE_FIX_VANISHED = 2, ENGINE_FIX_NONE = 3;

    /** v0.3.2: the startup decision for engine.dll / engine-before.dll. `inUse`: an engine is held in memory. */
    static int engineFix(boolean inUse, boolean engineFile, boolean backup) {
        if (engineFile) return ENGINE_FIX_READ;
        if (backup) return ENGINE_FIX_RECOVER;
        return inUse ? ENGINE_FIX_VANISHED : ENGINE_FIX_NONE;
    }

    /**
     * v0.3.5: whether a recovery notice saved in the preferences stays after this load's engine-fix decision.
     * ENGINE_FIX_READ (a sound engine.dll is on disk) and ENGINE_FIX_NONE (nothing on disk — the built-in engine,
     * e.g. after an update replaced the app) keep it, so a recovery is still visible in the engine card and the
     * diagnostics after a restart. ENGINE_FIX_RECOVER decides anew (recover() records or clears it) and
     * ENGINE_FIX_VANISHED clears it (the engine is gone, an old recovery no longer fits).
     */
    static boolean recoveredRestored(int fix) {
        return fix == ENGINE_FIX_READ || fix == ENGINE_FIX_NONE;
    }

    /**
     * v0.3.3: whether Packs.custom(false) keeps the leftover engine-before.dll backup. `known`: the backup is a Pack
     * already read into memory (`custom`: it is from another maker); otherwise `official` is whether its bytes
     * verified as an engine of the maker of this app. A known official backup, or an existing unknown file that
     * verifies as official, stays for the automatic recovery (Packs.recover); a custom or unreadable one goes.
     */
    static boolean engineBackupKeep(boolean known, boolean custom, boolean exists, boolean official) {
        if (!exists) return false;
        return known ? !custom : official;
    }

    /** v0.3.3: one part of an engine upload from the app to the broker (Link.engine), and how many parts `total` bytes take. */
    static final int ENGINE_CHUNK = 200000;

    static int engineChunks(int total) {
        return total <= 0 ? 1 : (total - 1) / ENGINE_CHUNK + 1;
    }

    /** v0.3.3: the end offset of the part that starts at `from`, without int overflow for a hostile `from`. */
    static int engineChunkEnd(int total, int from) {
        if (from < 0 || from >= total) return total;
        final long end = (long) from + ENGINE_CHUNK;
        return end >= total ? total : (int) end;
    }

    /**
     * v0.3.4: after Packs.load tried to put a leftover engine-before.dll back as engine.dll, decide whether the next
     * load should keep the backup for another try or drop it once and show the honest state. `failed`: the recovery
     * failed; `moveFailed`: moving the file back failed (a transient disk error → keep); `permanent`: reading or
     * checking the backup refused it for good (overtaken, another edition, custom engines off, unknown maker, damaged
     * → drop once). Nothing failed → ENGINE_BACKUP_NONE. Pure, so VrrTest checks every combination.
     */
    static final int BACKUP_KEEP = 0, BACKUP_DROP = 1, BACKUP_NONE = 2;

    static int engineBackupRetry(boolean failed, boolean moveFailed, boolean permanent) {
        if (!failed) return BACKUP_NONE;
        if (moveFailed) return BACKUP_KEEP;
        return permanent ? BACKUP_DROP : BACKUP_KEEP;
    }

    /**
     * v0.3.4: the recovery notice Packs shows after a startup check: cleared when nothing was recovered now, kept as
     * it is otherwise, and prefixed with "the custom engine was taken out" when a vanished custom engine came back
     * as the official backup. Pure, so VrrTest checks the transitions.
     */
    static String recoveredNotice(boolean recoveredNow, boolean customTakenOut, String notice, String prefix) {
        if (!recoveredNow || notice == null || notice.isEmpty()) return "";
        if (!customTakenOut || prefix == null || prefix.isEmpty()) return notice;
        return prefix + notice;
    }

    static final String K_FORCE_PAD = "force_pad_floor_fps";
    static final String K_PEAK = "peak_refresh_rate";
    static final String K_MIN = "min_refresh_rate";
    static final String K_USER = "user_refresh_rate";
    static final String K_OPLUS = "oplus_customize_screen_refresh_rate";
    static final String[] SETTING_KEYS = {K_FORCE_PAD, K_PEAK, K_MIN, K_USER, K_OPLUS};

    static final int OP_VOTE_ON = 1, OP_VOTE_OFF = 2, OP_SETTINGS_GET = 3, OP_SETTINGS_PUT = 4, OP_DUMPSYS_VRR = 5, OP_SETTINGS_RESTORE = 6,
            OP_APP_RATE = 7, OP_ACTIVE_MODE = 8, OP_DISPLAY_DUMP = 9, OP_TIMESTATS = 10,
            /** v0.0.5: one-tap displayed-FPS measurement — timestats on, read & clear, off. */
            OP_TIMESTATS_ENABLE = 11, OP_TIMESTATS_DISABLE = 12,
            /** v0.4.2: one broker call reads up to five known setting keys (`settings get` each) in a single round trip. */
            OP_SETTINGS_GET_BATCH = 13;

    /** Upper bound for the stock JSON read from the device (patch/inspect stay linear and bounded). */
    static final int CONFIG_MAX = 1024 * 1024;

    /** App-shortcut extras this app accepts (anything else is ignored). */
    static final String SC_SMOOTH = "smooth", SC_REAPPLY = "reapply", SC_DIAG = "diag";

    /** Whitespace as dumpsys and service output can carry it: ASCII plus Unicode spaces (NBSP, ideographic space). */
    private static final String WS = "[\\s\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000]";
    /** Horizontal whitespace only: for line-based parsing where a match must not cross a line break. */
    private static final String HWS = "[\\t \\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000]";
    /** One character that is not whitespace by the same rule. */
    private static final String NWS = "[^\\s\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000]";

    static final String PACKAGE = "dev.warage.smoothos";
    static final int SCHEMA = 1;
    /** v0.0.8: the app's own versionCode, kept in step with AndroidManifest.xml (checked by tools/test.sh). */
    static final int VERSION_CODE = 70;
    /** A backup JSON larger than this (1 MB) is refused before parsing. */
    static final int BACKUP_MAX = 1024 * 1024;
    /** v0.0.8: the Doctor card asks for a re-check when the last check is older than 24 hours. */
    static final long CHECK_STALE_MS = 24L * 60 * 60 * 1000;
    static final String[] THEMES = {"system", "light", "dark"};
    static final String[] LANGUAGES = {"system", "ko", "en", "zh-CN", "zh-TW", "ja", "th"};
    /** Cold/warm window of the automatic re-vote budget. */
    static final long VOTE_WINDOW_MS = 10 * 60 * 1000L;
    static final int VOTES_PER_WINDOW = 8;
    static final int BATTERY_FLOOR = 15;

    /**
     * Removes control characters and lone surrogates and collapses every whitespace run to one space.
     * v0.1.3 audit: a valid surrogate pair (an emoji) is one character and is kept; only a lone half is dropped.
     */
    static String clean(String s) {
        if (s == null) return "";
        final StringBuilder b = new StringBuilder(s.length());
        boolean gap = false;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                if (gap) {
                    b.append(' ');
                    gap = false;
                }
                b.append(c).append(s.charAt(++i));
                continue;
            }
            final boolean ws = Character.isWhitespace(c) || Character.isSpaceChar(c) || c < 0x20 || (c >= 0x7f && c <= 0x9f) || Character.isSurrogate(c);
            if (ws) {
                gap = b.length() > 0;
                continue;
            }
            if (gap) {
                b.append(' ');
                gap = false;
            }
            b.append(c);
        }
        return b.toString();
    }

    /**
     * Shortens to `max` chars with an ellipsis. v0.0.6 audit: when the cut falls between the two halves of a
     * surrogate pair (an emoji), step back one char so the result never carries a lone surrogate.
     */
    static String clip(String s, int max) {
        if (s == null) return "";
        if (max <= 0) return s.isEmpty() ? "" : "…";
        if (s.length() <= max) return s;
        int cut = max;
        // v0.0.9 audit: always step back over a high surrogate at the cut, paired or not, so no result can end in half a pair.
        // v0.1.8 audit: a lone low surrogate at the cut is not a character either; step back over any unpaired half
        // while keeping an intact high+low pair whole.
        while (cut > 0) {
            final char last = s.charAt(cut - 1);
            if (Character.isHighSurrogate(last)) {
                --cut;
            } else if (Character.isLowSurrogate(last)) {
                if (cut >= 2 && Character.isHighSurrogate(s.charAt(cut - 2))) break;
                --cut;
            } else {
                break;
            }
        }
        return s.substring(0, cut) + "…";
    }

    /** At most `max` Unicode code points, never splitting a surrogate pair (v0.0.6: launcher shortcut labels). */
    static String clipCodePoints(String s, int max) {
        if (s == null || max <= 0) return "";
        int n = 0, i = 0;
        while (i < s.length() && n < max) {
            i += Character.isHighSurrogate(s.charAt(i)) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1)) ? 2 : 1;
            ++n;
        }
        if (i >= s.length()) return s;
        // v0.1.7 audit: a cut that lands just after an unpaired high surrogate must not return that lone half.
        // v0.1.8 audit: the same for an unpaired low surrogate at the cut (a valid high+low pair stays whole).
        while (i > 0) {
            final char last = s.charAt(i - 1);
            if (Character.isHighSurrogate(last)) {
                --i;
            } else if (Character.isLowSurrogate(last)) {
                if (i >= 2 && Character.isHighSurrogate(s.charAt(i - 2))) break;
                --i;
            } else {
                break;
            }
        }
        return s.substring(0, i);
    }

    /**
     * Folds every Unicode space (NBSP U+00A0, ideographic/full-width space U+3000, ...) into one ASCII space,
     * drops control characters and lone surrogates and trims (v0.0.6 app search).
     */
    static String foldSpaces(String s) {
        if (s == null) return "";
        final StringBuilder b = new StringBuilder(s.length());
        boolean gap = false;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            // v0.1.3 audit: keep a valid surrogate pair (emoji in an app name) instead of dropping both halves.
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                if (gap) {
                    b.append(' ');
                    gap = false;
                }
                b.append(c).append(s.charAt(++i));
                continue;
            }
            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || c < 0x20 || (c >= 0x7f && c <= 0x9f) || Character.isSurrogate(c)) {
                gap = b.length() > 0;
                continue;
            }
            if (gap) {
                b.append(' ');
                gap = false;
            }
            b.append(c);
        }
        return b.toString();
    }

    /**
     * Whether the search text matches any of the given texts (package, app name): spaces folded, case-insensitive,
     * substring. An empty query matches everything; null texts never match.
     */
    static boolean appMatches(String query, String... texts) {
        final String q = foldSpaces(query).toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) return true;
        if (texts == null) return false;
        for (String t : texts) {
            if (t != null && foldSpaces(t).toLowerCase(java.util.Locale.ROOT).contains(q)) return true;
        }
        return false;
    }

    /** v0.1.2: whether one app row passes the filter chip (전체 / 지정됨 / 미지정) and the search box together. */
    static boolean appFilterMatch(int filter, boolean assigned, String query, String pkg, String label) {
        if (filter == APP_FILTER_ASSIGNED && !assigned) return false;
        if (filter == APP_FILTER_UNASSIGNED && assigned) return false;
        return appMatches(query, pkg, label);
    }

    /** v0.1.2: the Lang key that explains a 0-result app list, or "" when there is nothing to explain. */
    static String appEmptyKey(boolean hasQuery, int filter) {
        if (hasQuery && filter != APP_FILTER_ALL) return "s_app_empty_both";
        if (hasQuery) return "s_app_empty_search";
        if (filter == APP_FILTER_ASSIGNED) return "s_app_empty_assigned";
        if (filter == APP_FILTER_UNASSIGNED) return "s_app_empty_unassigned";
        return "";
    }

    /**
     * v0.1.2: the second line of one app row — the package name, an honest (not installed) note when the package is
     * gone from this device, and the saved preset if there is one. Presets of missing packages are never deleted here.
     */
    static String appRowAbout(String pkg, int rateId, boolean installed) {
        final StringBuilder b = new StringBuilder(pkg == null ? "" : clean(pkg));
        if (!installed) b.append(' ').append(Lang.s("s_app_uninstalled"));
        if (rateId != RATE_OFF && validRateId(rateId)) b.append('\n').append(Lang.f("s_app_assigned", rateHz(rateId) + "Hz"));
        return b.toString();
    }

    /**
     * v0.1.3: saved appRate presets whose package is confirmed missing (the installed predicate is false). Only valid
     * presets count, the list is sorted by package and capped at APP_PRESET_MAX. Never mutates the map.
     */
    static List<String> uninstalledPresets(Map<String, Integer> rates, java.util.function.Predicate<String> installed) {
        final List<String> out = new ArrayList<>();
        if (rates == null || rates.isEmpty()) return out;
        for (Map.Entry<String, Integer> e : rates.entrySet()) {
            final String pkg = e.getKey();
            final Integer id = e.getValue();
            if (pkg == null || id == null || !validPreset(pkg, id)) continue;
            if (installed != null && installed.test(pkg)) continue;
            out.add(pkg);
        }
        java.util.Collections.sort(out);
        if (out.size() > APP_PRESET_MAX) return new ArrayList<>(out.subList(0, APP_PRESET_MAX));
        return out;
    }

    /**
     * v0.1.3: the plain list of packages shown in the prune confirmation dialog: at most `max` (capped at
     * PRUNE_LIST_MAX) names, then one localized "… and N more" line. Control characters are cleaned and names clipped.
     */
    static String pruneListText(List<String> pkgs, int max) {
        if (pkgs == null || pkgs.isEmpty()) return "";
        final int lim = Math.max(1, Math.min(max <= 0 ? PRUNE_LIST_MAX : max, PRUNE_LIST_MAX));
        final StringBuilder b = new StringBuilder();
        int shown = 0;
        for (String pkg : pkgs) {
            if (pkg == null) continue;
            if (shown >= lim) break;
            if (shown > 0) b.append('\n');
            b.append("• ").append(clip(clean(pkg), 80));
            ++shown;
        }
        int total = 0;
        for (String pkg : pkgs) if (pkg != null) ++total;
        final int rest = total - shown;
        if (rest > 0) b.append('\n').append(Lang.f("s_preset_prune_more", rest));
        return b.toString();
    }

    /**
     * v0.1.6: orders the app list for the sort chips. Every package given is returned exactly once (duplicates and
     * nulls dropped), so the check boxes, the search, the filter chips, the (not installed) label and the uninstalled
     * preset prune all keep working on the same set.
     * <ul>
     *   <li>SORT_NAME (이름순): app label, case-insensitive and space-folded, then package name.</li>
     *   <li>SORT_RATE (주사율순): assigned presets first by refresh rate (high → low), unassigned last, then name.</li>
     *   <li>SORT_UNINSTALLED (미설치 아래로): installed apps first, uninstalled last, each by name.</li>
     * </ul>
     * A null or empty label falls back to the package name; null maps/predicates never throw. The sort is stable
     * (label, then package) so equal keys keep a deterministic order.
     */
    static List<String> sortApps(java.util.Collection<String> pkgs, Map<String, Integer> rates,
                                 java.util.function.Function<String, String> label,
                                 java.util.function.Predicate<String> installed, int sort) {
        final ArrayList<String> out = new ArrayList<>();
        if (pkgs == null) return out;
        final java.util.LinkedHashSet<String> uniq = new java.util.LinkedHashSet<>();
        for (String p : pkgs) if (p != null) uniq.add(p);
        if (uniq.isEmpty()) return out;
        final Map<String, Integer> r = rates == null ? java.util.Collections.<String, Integer>emptyMap() : rates;
        final boolean byRate = sort == SORT_RATE, byInst = sort == SORT_UNINSTALLED;
        // v0.1.9: Schwartzian transform — look up the label, fold spaces, lower-case it, and read the rate / installed
        // flag ONCE per package instead of on every comparison. The comparator below then only compares precomputed
        // keys (the old version called the label function and folded its text O(n log n) times: sortApps huge
        // ~40-80 ms on a PC JVM, now a few ms). Key order is total (name, then package), so the result is identical.
        final Key[] keys = new Key[uniq.size()];
        int k = 0;
        for (String p : uniq) {
            final Key key = new Key();
            key.pkg = p;
            final String la = label == null ? null : label.apply(p);
            key.name = foldSpaces(la == null || la.isEmpty() ? p : la).toLowerCase(java.util.Locale.ROOT);
            key.hz = byRate ? rateOf(r.get(p)) : 0;
            boolean inst = true;
            if (byInst && installed != null) {
                try {
                    inst = installed.test(p);
                } catch (RuntimeException ignored) {
                    inst = true;  // v0.1.6 audit: a failing installed check counts as installed (kept)
                }
            }
            key.installed = inst;
            keys[k++] = key;
        }
        final java.util.Comparator<Key> cmp = (a, b) -> {
            if (byRate) {
                if (a.hz != b.hz) return b.hz - a.hz;  // high Hz first, unassigned (0) last
            } else if (byInst) {
                if (a.installed != b.installed) return a.installed ? -1 : 1;
            }
            final int c = a.name.compareTo(b.name);
            return c != 0 ? c : a.pkg.compareTo(b.pkg);
        };
        Arrays.sort(keys, cmp);
        out.ensureCapacity(keys.length);
        for (Key key : keys) out.add(key.pkg);
        return out;
    }

    /** v0.1.9: one precomputed sort key of sortApps (package, folded lower-case name key, Hz, installed flag). */
    private static final class Key {
        String pkg, name;
        int hz;
        boolean installed;
    }

    /** v0.1.6: the Hz of a saved preset for sorting; unassigned, released or invalid presets count as 0 (last). */
    private static int rateOf(Integer id) {
        if (id == null || id == RATE_OFF || !validRateId(id)) return 0;
        return rateHz(id);
    }

    // ------------------------------------------------------------------ JSON

    static final class Bad extends Exception {
        Bad(String m) {
            super(m);
        }
    }

    /** A parsed JSON value with its exact span in the source text (so patching can touch only the literals). */
    static final class Node {
        char kind;  // o object, a array, s string, b boolean, n number, z null
        String str; // decoded string for 's'
        boolean bool;
        String num; // exact number text for 'n'
        LinkedHashMap<String, Node> obj;
        ArrayList<Node> arr;
        int start, end;

        String raw(String src) {
            return src.substring(start, end);
        }
    }

    /** v0.4.8 (PadFont v1.3.6 · PadGuard v0.3.1 · PadCTS v1.3.8 cross-patch): the deepest JSON container nesting
     *  accepted by {@link #parse(String)} — a hostile response or stored pref with thousands of '[' would otherwise
     *  recurse until StackOverflowError. 64 containers + the scalar inside them is still accepted; 65 is refused. */
    static final int MAX_DEPTH = 64;

    private static final class P {
        final String s;
        int i;

        P(String s) {
            this.s = s;
        }

        void ws() {
            while (i < s.length()) {
                final char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') ++i;
                else break;
            }
        }

        Bad err(String m) {
            return new Bad(m + "@" + i);
        }

        Node value(int depth) throws Bad {
            if (depth > MAX_DEPTH) throw err("depth");  // v0.4.8: MAX_DEPTH (was 40)
            ws();
            if (i >= s.length()) throw err("eof");
            final char c = s.charAt(i);
            final Node n = new Node();
            n.start = i;
            if (c == '{') {
                n.kind = 'o';
                n.obj = new LinkedHashMap<>();
                ++i;
                ws();
                if (i < s.length() && s.charAt(i) == '}') {
                    ++i;
                    n.end = i;
                    return n;
                }
                for (; ; ) {
                    ws();
                    if (i >= s.length() || s.charAt(i) != '"') throw err("key");
                    final Node k = stringNode();
                    ws();
                    if (i >= s.length() || s.charAt(i) != ':') throw err("colon");
                    ++i;
                    final Node v = value(depth + 1);
                    if (n.obj.containsKey(k.str)) throw err("duplicate:" + clip(k.str, 24));  // v0.0.9 audit: never echo a huge key
                    n.obj.put(k.str, v);
                    ws();
                    if (i >= s.length()) throw err("eof_obj");
                    final char d = s.charAt(i++);
                    if (d == '}') break;
                    if (d != ',') throw err("comma");
                }
                n.end = i;
                return n;
            }
            if (c == '[') {
                n.kind = 'a';
                n.arr = new ArrayList<>();
                ++i;
                ws();
                if (i < s.length() && s.charAt(i) == ']') {
                    ++i;
                    n.end = i;
                    return n;
                }
                for (; ; ) {
                    n.arr.add(value(depth + 1));
                    ws();
                    if (i >= s.length()) throw err("eof_arr");
                    final char d = s.charAt(i++);
                    if (d == ']') break;
                    if (d != ',') throw err("comma");
                }
                n.end = i;
                return n;
            }
            if (c == '"') return stringNode();
            if (s.startsWith("true", i)) {
                n.kind = 'b';
                n.bool = true;
                i += 4;
                n.end = i;
                return n;
            }
            if (s.startsWith("false", i)) {
                n.kind = 'b';
                n.bool = false;
                i += 5;
                n.end = i;
                return n;
            }
            if (s.startsWith("null", i)) {
                n.kind = 'z';
                i += 4;
                n.end = i;
                return n;
            }
            if (c == '-' || (c >= '0' && c <= '9')) {
                final int from = i;
                if (c == '-') ++i;
                if (i >= s.length()) throw err("number");
                if (s.charAt(i) == '0') {
                    ++i;
                    // v0.1.4 audit: a leading zero followed by another digit (01) is not a JSON number; refuse it here
                    // with the honest reason instead of letting the container report a missing comma later.
                    if (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') throw err("number");
                } else if (s.charAt(i) >= '1' && s.charAt(i) <= '9') {
                    while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') ++i;
                } else throw err("number");
                if (i < s.length() && s.charAt(i) == '.') {
                    ++i;
                    final int d = i;
                    while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') ++i;
                    if (i == d) throw err("number");
                }
                if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                    ++i;
                    if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) ++i;
                    final int d = i;
                    while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') ++i;
                    if (i == d) throw err("number");
                }
                n.kind = 'n';
                n.num = s.substring(from, i);
                if (n.num.length() > 40) throw err("number");
                try {
                    final double d = Double.parseDouble(n.num);
                    if (Double.isNaN(d) || Double.isInfinite(d)) throw err("number");
                } catch (NumberFormatException e) {
                    throw err("number");
                }
                n.end = i;
                return n;
            }
            throw err("value");
        }

        Node stringNode() throws Bad {
            final Node n = new Node();
            n.kind = 's';
            n.start = i;
            ++i; // opening quote
            final StringBuilder b = new StringBuilder();
            for (; ; ) {
                if (i >= s.length()) throw err("eof_str");
                final char c = s.charAt(i++);
                if (c == '"') break;
                if (c < 0x20) throw err("control_char");
                if (c != '\\') {
                    // v0.0.9 audit: a raw surrogate pair is one character; a lone surrogate is not JSON text.
                    if (Character.isHighSurrogate(c)) {
                        if (i >= s.length() || !Character.isLowSurrogate(s.charAt(i))) throw err("surrogate");
                        b.append(c).append(s.charAt(i++));
                    } else if (Character.isLowSurrogate(c)) {
                        throw err("surrogate");
                    } else {
                        b.append(c);
                    }
                    continue;
                }
                if (i >= s.length()) throw err("eof_escape");
                final char e = s.charAt(i++);
                switch (e) {
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u': {
                        // v0.0.9 audit: the four-hex unicode escape is decoded as ASCII hex only (no regex per escape); a high
                        // surrogate must be followed by a matching low surrogate escape; lone halves are refused.
                        final char hi = (char) hex4();
                        if (Character.isHighSurrogate(hi)) {
                            if (i + 1 >= s.length() || s.charAt(i) != '\\' || s.charAt(i + 1) != 'u') throw err("surrogate");
                            i += 2;
                            final char lo = (char) hex4();
                            if (!Character.isLowSurrogate(lo)) throw err("surrogate");
                            b.append(hi).append(lo);
                        } else if (Character.isLowSurrogate(hi)) {
                            throw err("surrogate");
                        } else {
                            b.append(hi);
                        }
                        break;
                    }
                    default: throw err("escape");
                }
            }
            n.str = b.toString();
            n.end = i;
            return n;
        }

        /** Exactly four ASCII hex digits at i, advanced past them; anything else (full-width digits, letters, EOF) is an error. */
        private int hex4() throws Bad {
            if (i + 4 > s.length()) throw err("unicode");
            int v = 0;
            for (int k = 0; k < 4; ++k) {
                final char h = s.charAt(i + k);
                final int d = h >= '0' && h <= '9' ? h - '0' : h >= 'a' && h <= 'f' ? h - 'a' + 10 : h >= 'A' && h <= 'F' ? h - 'A' + 10 : -1;
                if (d < 0) throw err("unicode");
                v = (v << 4) | d;
            }
            i += 4;
            return v;
        }
    }

    static Node parse(String s) throws Bad {
        if (s == null) throw new Bad("null");
        final P p = new P(s);
        final Node n = p.value(0);
        p.ws();
        if (p.i != s.length()) throw new Bad("trailing@" + p.i);
        return n;
    }

    // ------------------------------------------------------------------ oplus_vrr_config.json patch

    static final class Patch {
        boolean ok;
        String json = "";
        String error = "";
        List<String> missing = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        Map<String, String> values = new LinkedHashMap<>();
    }

    private static Patch fail(Patch p, String why) {
        p.ok = false;
        p.error = why;
        return p;
    }

    /** Reads the four keys without changing anything: true/false/missing/non-boolean, or error "json:...". */
    static Patch inspect(String text) {
        final Patch p = new Patch();
        if (text == null || text.isEmpty()) return fail(p, "empty");
        if (text.length() > CONFIG_MAX) return fail(p, "too_long");
        final Node root;
        try {
            root = parse(text);
        } catch (Bad e) {
            return fail(p, "json:" + e.getMessage());
        }
        if (root.kind != 'o') return fail(p, "not_object");
        for (String k : PATCH_KEYS) {
            final Node n = root.obj.get(k);
            if (n == null) {
                p.missing.add(k);
                p.values.put(k, "missing");
            } else if (n.kind == 'b') {
                p.values.put(k, String.valueOf(n.bool));
            } else {
                p.values.put(k, "non-boolean");
            }
        }
        p.ok = true;
        return p;
    }

    /**
     * Checks that all four keys exist and are booleans, then turns each one that is true into false.
     * Only those literal tokens are replaced; every other byte of the stock file stays as it was.
     * A missing key or a key of another type stops the whole patch ("abort safely").
     */
    static Patch patch(String original) {
        final Patch p = new Patch();
        if (original == null || original.isEmpty()) return fail(p, "empty");
        if (original.length() > CONFIG_MAX) return fail(p, "too_long");
        final Node root;
        try {
            root = parse(original);
        } catch (Bad e) {
            return fail(p, "json:" + e.getMessage());
        }
        if (root.kind != 'o') return fail(p, "not_object");
        final List<String> nonBool = new ArrayList<>();
        final List<Node> flip = new ArrayList<>();
        for (String k : PATCH_KEYS) {
            final Node n = root.obj.get(k);
            if (n == null) {
                p.missing.add(k);
                p.values.put(k, "missing");
                continue;
            }
            if (n.kind != 'b') {
                nonBool.add(k);
                p.values.put(k, "non-boolean");
                continue;
            }
            p.values.put(k, String.valueOf(n.bool));
            if (n.bool) {
                p.changed.add(k);
                flip.add(n);
            }
        }
        if (!p.missing.isEmpty()) return fail(p, "missing:" + String.join(",", p.missing));
        if (!nonBool.isEmpty()) return fail(p, "not_boolean:" + String.join(",", nonBool));
        if (flip.isEmpty()) {
            p.ok = true;
            p.json = original;
            return p;
        }
        flip.sort((a, b) -> Integer.compare(b.start, a.start));
        final StringBuilder b = new StringBuilder(original);
        for (Node n : flip) b.replace(n.start, n.end, "false");
        final String made = b.toString();
        // The result must still be the same document with only those values changed.
        final Patch check = inspect(made);
        if (!check.ok || !check.missing.isEmpty()) return fail(p, "verify_failed");
        for (String k : PATCH_KEYS) if (!"false".equals(check.values.get(k))) return fail(p, "verify_failed:" + k);
        p.ok = true;
        p.json = made;
        return p;
    }

    // ------------------------------------------------------------------ dumpsys oplus_vrr_service

    static final class VrrState {
        boolean parsed;
        Boolean touchIdleSwitch, hw, sw, adfr;
        Boolean beanEnable, beanHw, beanSw;
        int timeout = -1, lowestRate = -1;
        String configSource = "", systemSource = "", dataSource = "";
    }

    private static Boolean flag(java.util.regex.Matcher m, int g) {
        if (m == null || m.group(g) == null) return null;
        return "true".equals(m.group(g));
    }

    static VrrState parseDumpsys(String d) {
        final VrrState s = new VrrState();
        if (d == null) return s;
        final String text = d.length() > 512 * 1024 ? d.substring(0, 512 * 1024) : d;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "TouchIdle" + WS + "+switch" + WS + "*:" + WS + "*(true|false)" + WS + "+hw" + WS + "*:" + WS + "*(true|false)"
                        + WS + "+sw" + WS + "*:" + WS + "*(true|false)(?:" + WS + "+adfr" + WS + "*:" + WS + "*(true|false))?").matcher(text);
        if (m.find()) {
            s.parsed = true;
            s.touchIdleSwitch = flag(m, 1);
            s.hw = flag(m, 2);
            s.sw = flag(m, 3);
            s.adfr = flag(m, 4);
        }
        final int at = text.indexOf("TouchIdleBean");
        if (at >= 0) {
            final String b = text.substring(at, Math.min(text.length(), at + 600));
            m = java.util.regex.Pattern.compile("mEnable" + WS + "*=" + WS + "*(true|false)").matcher(b);
            if (m.find()) {
                s.parsed = true;
                s.beanEnable = flag(m, 1);
            }
            m = java.util.regex.Pattern.compile("mHwEnable" + WS + "*=" + WS + "*(true|false)").matcher(b);
            if (m.find()) s.beanHw = flag(m, 1);
            m = java.util.regex.Pattern.compile("mSwEnable" + WS + "*=" + WS + "*(true|false)").matcher(b);
            if (m.find()) s.beanSw = flag(m, 1);
            m = java.util.regex.Pattern.compile("mTimeOut" + WS + "*=" + WS + "*(\\d{1,6})(?![0-9])").matcher(b);
            if (m.find()) s.timeout = Integer.parseInt(m.group(1));
            m = java.util.regex.Pattern.compile("mLowestRate" + WS + "*=" + WS + "*(\\d{1,3})(?![0-9])").matcher(b);
            if (m.find()) s.lowestRate = Integer.parseInt(m.group(1));
        }
        m = java.util.regex.Pattern.compile("ConfigSource" + WS + "*=" + WS + "*(" + NWS + "{1,64})").matcher(text);
        if (m.find()) s.configSource = clean(m.group(1));
        m = java.util.regex.Pattern.compile("SystemSource" + WS + "*=" + WS + "*(" + NWS + "{1,128})").matcher(text);
        if (m.find()) s.systemSource = clean(m.group(1));
        m = java.util.regex.Pattern.compile("DataSource" + WS + "*=" + WS + "*(" + NWS + "{1,128})").matcher(text);
        if (m.find()) s.dataSource = clean(m.group(1));
        return s;
    }

    /** Alias for the audit brief's name: the same parser as {@link #parseDumpsys(String)}. */
    static VrrState parseOplusVrrDumpsys(String d) {
        return parseDumpsys(d);
    }

    /** What `dumpsys display` says about the active mode and the votes (only safe fields are kept). */
    static final class DisplayDump {
        boolean parsed;
        int activeModeId = -1, defaultModeId = -1;
        final List<String> priorities = new ArrayList<>();  // "NAME -> value", sanitized and shortened
    }

    /**
     * Parses `mActiveModeId`, `mDefaultModeId` and `PRIORITY_*` vote lines from `dumpsys display`.
     * The Macyear/oplus_vrr_120hz-lock dump shows the format: `PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE ->
     * BaseModeRefreshRateVote{ mAppRequestBaseModeRefreshRate=120.00001 }` and `mActiveModeId=1`.
     * Every value is cleaned (no control characters, surrogates or newlines) and at most 120 characters.
     */
    static DisplayDump parseDisplayDumpsys(String out) {
        final DisplayDump d = new DisplayDump();
        if (out == null) return d;
        final String text = out.length() > 512 * 1024 ? out.substring(0, 512 * 1024) : out;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("mActiveModeId" + WS + "*[=:]" + WS + "*(\\d{1,6})(?![0-9])").matcher(text);
        if (m.find()) {
            d.activeModeId = Integer.parseInt(m.group(1));
            d.parsed = true;
        }
        m = java.util.regex.Pattern.compile("mDefaultModeId" + WS + "*[=:]" + WS + "*(\\d{1,6})(?![0-9])").matcher(text);
        if (m.find()) d.defaultModeId = Integer.parseInt(m.group(1));
        m = java.util.regex.Pattern.compile("(?m)^" + HWS + "*(PRIORITY_[A-Z0-9_]{1,48})" + HWS + "*(?:->|=>|:)" + HWS + "*([^\\r\\n]{0,240})").matcher(text);
        final java.util.HashSet<String> seen = new java.util.HashSet<>();
        while (m.find() && d.priorities.size() < 16) {
            final String name = m.group(1);
            final String value = clean(m.group(2));
            if (value.isEmpty() || !seen.add(name)) continue;
            d.priorities.add(name + " -> " + clip(value, 120));
            d.parsed = true;
        }
        return d;
    }

    // ------------------------------------------------------------------ settings keys

    static String namespaceOf(String key) {
        if (K_FORCE_PAD.equals(key)) return "global";
        if (K_OPLUS.equals(key)) return "secure";
        if (K_PEAK.equals(key) || K_MIN.equals(key) || K_USER.equals(key)) return "system";
        return "";
    }

    static boolean knownKey(String key) {
        return !namespaceOf(key).isEmpty();
    }

    /**
     * Strict value check for the refresh-rate settings. Only digits (and a short decimal for the
     * rate keys) are allowed, so no character of a value can ever reach a shell. Ranges:
     * force_pad_floor_fps 0 (50 Hz) or 60 (60 Hz floor; ColorOS never lifts idle above 60 here),
     * peak/min/user 0..165 (0 = unset), oplus_customize_screen_refresh_rate 0..7.
     */
    static boolean validSettingValue(String key, String value) {
        if (key == null || value == null) return false;
        if (K_FORCE_PAD.equals(key)) return "0".equals(value) || "60".equals(value);
        if (K_OPLUS.equals(key)) return value.matches("[0-7]");
        if (K_PEAK.equals(key) || K_MIN.equals(key) || K_USER.equals(key)) {
            if (!value.matches("(0|[1-9][0-9]{0,2})(\\.[0-9]{1,5})?")) return false;
            final double d = Double.parseDouble(value);
            return d >= 0 && d <= 165;
        }
        return false;
    }

    /** ProcessBuilder argv for `settings put`; null when the key or value is not allowed. No shell is involved. */
    static String[] settingsPutArgv(String key, String value) {
        final String ns = namespaceOf(key);
        if (ns.isEmpty() || !validSettingValue(key, value)) return null;
        return new String[]{"/system/bin/settings", "put", ns, key, value};
    }

    static String[] settingsDeleteArgv(String key) {
        final String ns = namespaceOf(key);
        if (ns.isEmpty()) return null;
        return new String[]{"/system/bin/settings", "delete", ns, key};
    }

    /**
     * The looser check for writing back a value the device itself reported earlier (restore):
     * force_pad_floor_fps 0..120, the rate keys 0..165 with decimals, oplus 0..7, or "null" to delete.
     */
    static boolean validStoredValue(String key, String value) {
        if (key == null || value == null) return false;
        if ("null".equals(value)) return knownKey(key);
        if (K_FORCE_PAD.equals(key)) return value.matches("(0|[1-9][0-9]{0,2})") && Integer.parseInt(value) <= 120;
        return validSettingValue(key, value);
    }

    static String[] settingsRestoreArgv(String key, String value) {
        if (!validStoredValue(key, value)) return null;
        if ("null".equals(value)) return settingsDeleteArgv(key);
        final String ns = namespaceOf(key);
        return new String[]{"/system/bin/settings", "put", ns, key, value};
    }

    static String[] settingsGetArgv(String key) {
        final String ns = namespaceOf(key);
        if (ns.isEmpty()) return null;
        return new String[]{"/system/bin/settings", "get", ns, key};
    }

    static String[] voteArgv(boolean on) {
        return new String[]{"/system/bin/service", "call", "oplusscreenmode", "4", "i32", on ? "1" : "0", "i32", "3"};
    }

    // ------------------------------------------------------------------ per-app rate & actual active mode

    /**
     * Package names that may be passed to the shell: dot-separated Java identifiers, starting with a letter,
     * at most 128 characters. No space, semicolon, quote, slash, dollar, backtick, newline or leading digit can
     * pass, so nothing of the value can be read as a shell token even before ProcessBuilder's argv array is used.
     */
    static boolean validPackage(String p) {
        return p != null && p.length() <= PACKAGE_MAX && p.matches(PACKAGE_PATTERN);
    }

    static boolean validRateId(int id) {
        return id == RATE_OFF || id == RATE_90 || id == RATE_60 || id == RATE_120 || id == RATE_144 || id == RATE_165;
    }

    /**
     * A saved per-app refresh-rate preset: a valid package name and a real rate (1=90, 2=60, 3=120, 4=144, 7=165).
     * 0 (release) is never a preset: releasing removes the entry instead.
     */
    static boolean validPreset(String pkg, int rateId) {
        return rateId != RATE_OFF && validRateId(rateId) && validPackage(pkg);
    }

    /** Parses a decimal rateId string; -1 when it is not one of the ColorOS ids. */
    static int parseRateId(String s) {
        if (s == null) return -1;
        switch (s) {
            case "0": return RATE_OFF;
            case "1": return RATE_90;
            case "2": return RATE_60;
            case "3": return RATE_120;
            case "4": return RATE_144;
            case "7": return RATE_165;
            default: return -1;
        }
    }

    /** Hz for a ColorOS rateId (1=90, 2=60, 3=120, 4=144, 7=165); 0 for anything else (including 0 = release). */
    static int rateHz(int id) {
        switch (id) {
            case RATE_90: return 90;
            case RATE_60: return 60;
            case RATE_120: return 120;
            case RATE_144: return 144;
            case RATE_165: return 165;
            default: return 0;
        }
    }

    /** ColorOS rateId for a Hz value, or -1 when the ladder has no such step. */
    static int rateIdForHz(int hz) {
        switch (hz) {
            case 90: return RATE_90;
            case 60: return RATE_60;
            case 120: return RATE_120;
            case 144: return RATE_144;
            case 165: return RATE_165;
            default: return -1;
        }
    }

    /**
     * argv for `service call oplusscreenmode 12 s16 &#60;pkg&#62; i32 &#60;rateId&#62;` (no shell, no user text
     * outside the allowlist). null when the package or the rate id is not allowed.
     */
    static String[] perAppArgv(String pkg, int rateId) {
        if (!validPackage(pkg) || !validRateId(rateId)) return null;
        return new String[]{"/system/bin/service", "call", "oplusscreenmode", String.valueOf(TX_APP_RATE), "s16", pkg, "i32", String.valueOf(rateId)};
    }

    static String[] perAppArgv(String pkg, String rateId) {
        final int id = parseRateId(rateId);
        return id < 0 ? null : perAppArgv(pkg, id);
    }

    /** argv for `cmd display get-active-mode 0`: the mode the display is really running now. */
    static String[] activeModeArgv() {
        return new String[]{"/system/bin/cmd", "display", "get-active-mode", "0"};
    }

    /**
     * argv for the filtered `dumpsys display`: only mode-id and PRIORITY_* lines, so the output stays small.
     * The script is a constant of this app; no user text reaches the shell.
     */
    static String[] displayDumpArgv() {
        return new String[]{"/system/bin/sh", "-c",
                "/system/bin/dumpsys display | /system/bin/grep -E 'mActiveModeId|mDefaultModeId|PRIORITY_' || true"};
    }

    /**
     * argv for the filtered SurfaceFlinger timestats dump (v0.0.4, from Macyear/oplus_vrr_120hz-lock's
     * verification steps): `displayRefreshRate = 120 fps` is the rate SurfaceFlinger really presented.
     * The script is a constant of this app; no user text reaches the shell.
     */
    static String[] timestatsArgv() {
        return new String[]{"/system/bin/sh", "-c",
                "/system/bin/dumpsys SurfaceFlinger --timestats -dump -clear 2>/dev/null | /system/bin/grep -m 4 -i 'displayRefreshRate' || true"};
    }

    /** argv that turns SurfaceFlinger timestats on (v0.0.5 measurement start). No shell, constant text. */
    static String[] timestatsEnableArgv() {
        return new String[]{"/system/bin/dumpsys", "SurfaceFlinger", "--timestats", "-enable"};
    }

    /** argv that turns SurfaceFlinger timestats off (v0.0.5 measurement stop). No shell, constant text. */
    static String[] timestatsDisableArgv() {
        return new String[]{"/system/bin/dumpsys", "SurfaceFlinger", "--timestats", "-disable"};
    }

    /** What `dumpsys SurfaceFlinger --timestats -dump -clear` says the display really presented. */
    static final class Timestats {
        boolean parsed;
        float displayRate = -1f;
        String raw = "";
    }

    /**
     * Parses the `displayRefreshRate = 120 fps` line of a timestats dump, keeping only a sane rate
     * (0 &lt; fps &lt;= 1000). Input is bounded to 64KB and the pattern is linear (no nested quantifiers).
     */
    static Timestats parseTimestats(String out) {
        final Timestats t = new Timestats();
        if (out == null) return t;
        final String s = clean(out.length() > 64 * 1024 ? out.substring(0, 64 * 1024) : out);
        if (s.isEmpty()) return t;
        t.raw = clip(s, 200);
        // v0.0.5 audit: 1-6 decimals and a digit/dot boundary so "120.1234567" is skipped instead of read as 120.1234.
        final java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "displayRefreshRate" + WS + "*[=:]" + WS + "*(\\d{1,4}(?:\\.\\d{1,6})?)(?![0-9.])" + WS + "*(?:fps|Hz)?").matcher(s);
        while (m.find()) {
            final float hz = parseHz(m.group(1));
            if (hz > 0f && hz <= 1000f) {
                t.displayRate = hz;
                t.parsed = true;
                break;
            }
        }
        return t;
    }

    // ------------------------------------------------------------------ displayed-FPS measurement verdict (v0.0.5)

    static final int FPS_UNKNOWN = 0, FPS_MATCH = 1, FPS_LOWER = 2, FPS_DIFF = 3, FPS_TOP = 4, FPS_LOW = 5;

    /**
     * Compares the fps SurfaceFlinger really presented with the display's active mode and the panel maximum.
     * MATCH: within 3 Hz of the active mode. LOWER: well below the active mode (below 75%) — what TouchIdle's
     * software strategy looks like: the panel mode stays 120 Hz while drawing drops to 60 (or a still screen).
     * DIFF: below the active mode but not by that much. TOP/LOW: no active mode to compare, judged against the
     * panel maximum (90% or more = TOP). UNKNOWN: the measurement is not a sane rate.
     */
    static int fpsVerdict(float shownFps, float activeHz, float panelMaxHz) {
        if (Float.isNaN(shownFps) || shownFps <= 0f || shownFps > 1000f) return FPS_UNKNOWN;
        if (!Float.isNaN(activeHz) && activeHz > 0f && activeHz <= 1000f) {
            if (Math.abs(shownFps - activeHz) <= 3f) return FPS_MATCH;
            if (shownFps < activeHz * 0.75f) return FPS_LOWER;
            return FPS_DIFF;
        }
        if (!Float.isNaN(panelMaxHz) && panelMaxHz > 0f && panelMaxHz <= 1000f) {
            return shownFps >= panelMaxHz * 0.9f ? FPS_TOP : FPS_LOW;
        }
        return FPS_UNKNOWN;
    }

    // ------------------------------------------------------------------ reboot detection & shortcuts (v0.0.5)

    /** A kernel boot id is a UUID-like hex string (8-64 characters of hex and dashes). */
    static boolean validBootId(String s) {
        return s != null && s.length() >= 8 && s.length() <= 64 && s.matches("[0-9a-fA-F-]+");
    }

    /**
     * Whether the device rebooted since the last look, using no extra permission: the kernel boot id from
     * /proc/sys/kernel/random/boot_id when both reads are valid, otherwise the boot wall-clock stamp
     * (System.currentTimeMillis() - SystemClock.elapsedRealtime()) with one minute of clock-jitter tolerance.
     */
    static boolean rebooted(String prevBootId, String curBootId, long prevStamp, long curStamp) {
        if (validBootId(prevBootId) && validBootId(curBootId)) return !prevBootId.equalsIgnoreCase(curBootId);
        if (prevStamp > 0 && curStamp > 0) {
            // v0.0.8 audit: compare both directions instead of Math.abs, which overflows for extreme values.
            final long d = curStamp - prevStamp;
            return d > 60_000L || d < -60_000L;
        }
        return false;
    }

    /** Whitelists an app-shortcut extra ("smooth", "reapply", "diag"); anything else becomes "". */
    static String shortcutOf(String extra) {
        if (SC_SMOOTH.equals(extra) || SC_REAPPLY.equals(extra) || SC_DIAG.equals(extra)) return extra;
        return "";
    }

    /**
     * force_pad_floor_fps is a switch, not a number: 0 = 50 Hz floor, any non-zero value = 60 Hz floor
     * (Lkxuii/refresh-rate-switch measurement). Used when exporting settings so a backup always round-trips.
     */
    static int normalizeFloor(int raw) {
        return raw <= 0 ? 0 : 60;
    }

    /** ColorOS's rate ladder as (Hz -> rateId): 165=7, 144=4, 120=3, 90=1 (highest first). 60 is not offered. */
    static final int[] RATE_LADDER_HZ = {165, 144, 120, 90};

    static boolean modesKnown(float[] modes) {
        if (modes == null) return false;
        for (float hz : modes) if (!Float.isNaN(hz) && hz > 0.5f && hz <= 1000f) return true;
        return false;
    }

    /** Whether the panel reports a mode at or within 1 Hz of `hz`. Unknown modes never disable anything. */
    static boolean rateSupported(int hz, float[] modes) {
        if (!modesKnown(modes)) return true;
        for (float m : modes) if (!Float.isNaN(m) && Math.abs(m - hz) <= 1.0f) return true;
        return false;
    }

    /** Ladder rates the panel supports, highest first; {120,144,90} when the modes are unknown (0.0.2 behaviour). */
    static int[] ladderSupported(float[] modes) {
        if (!modesKnown(modes)) return new int[]{120, 144, 90};
        final int[] out = new int[RATE_LADDER_HZ.length];
        int n = 0;
        for (int hz : RATE_LADDER_HZ) if (rateSupported(hz, modes)) out[n++] = hz;
        return Arrays.copyOf(out, n);
    }

    /** Ladder rates the panel does not report, highest first (empty when the modes are unknown). */
    static int[] ladderUnsupported(float[] modes) {
        if (!modesKnown(modes)) return new int[0];
        final int[] out = new int[RATE_LADDER_HZ.length];
        int n = 0;
        for (int hz : RATE_LADDER_HZ) if (!rateSupported(hz, modes)) out[n++] = hz;
        return Arrays.copyOf(out, n);
    }

    /** "60 / 90 / 120 Hz" from the display's supported refresh rates (distinct, ascending, rounded). */
    static String formatHzList(float[] modes) {
        if (modes == null) return "";
        final java.util.TreeSet<Integer> set = new java.util.TreeSet<>();
        for (float hz : modes) {
            if (Float.isNaN(hz) || hz <= 0f || hz > 1000f) continue;
            set.add(Math.round(hz));
        }
        if (set.isEmpty()) return "";
        final StringBuilder b = new StringBuilder();
        int n = 0;
        for (int hz : set) {
            if (n++ >= 8) break;
            if (b.length() > 0) b.append(" / ");
            b.append(hz);
        }
        return b + " Hz";
    }

    /** The actual active display mode as `cmd display get-active-mode 0` prints it. */
    static final class ActiveMode {
        boolean parsed;
        int id = -1, width = -1, height = -1;
        float hz = -1f;
        String raw = "";

        /** "120.00 Hz (Mode ID 1) 1680x2520" when parsed; the raw text (shortened) or "" otherwise. */
        String text() {
            if (!parsed) return raw;
            final StringBuilder b = new StringBuilder();
            b.append(String.format(java.util.Locale.ROOT, "%.2f Hz", hz));
            if (id >= 0) b.append(" (Mode ID ").append(id).append(')');
            if (width > 0 && height > 0) b.append(' ').append(width).append('x').append(height);
            return b.toString();
        }
    }

    /**
     * Parses `Mode ID: 5, Resolution: 1216x2640, Refresh Rate: 165.00 Hz` (dsk66625's verified ColorOS 17
     * format) and, as a fallback, a `Mode{id=1, width=1680, height=2520, refreshRate=120.0}` dump.
     * Anything that does not state a sane refresh rate (0 &lt; hz &lt;= 1000) is left unparsed.
     */
    static ActiveMode parseActiveMode(String out) {
        final ActiveMode m = new ActiveMode();
        if (out == null) return m;
        final String s = clean(out.length() > 512 * 1024 ? out.substring(0, 512 * 1024) : out);
        if (s.isEmpty()) return m;
        m.raw = clip(s, 200);
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("Mode" + WS + "*ID" + WS + "*:" + WS + "*(\\d{1,5})(?![0-9])").matcher(s);
        if (x.find()) m.id = Integer.parseInt(x.group(1));
        x = java.util.regex.Pattern.compile("Refresh" + WS + "*Rate" + WS + "*:" + WS + "*(\\d{1,3}(?:\\.\\d{1,6})?)" + WS + "*Hz").matcher(s);
        if (x.find()) m.hz = parseHz(x.group(1));
        x = java.util.regex.Pattern.compile("Resolution" + WS + "*:" + WS + "*(\\d{1,5})(?![0-9])" + WS + "*x" + WS + "*(\\d{1,5})(?![0-9])").matcher(s);
        if (x.find()) {
            m.width = Integer.parseInt(x.group(1));
            m.height = Integer.parseInt(x.group(2));
        }
        if (m.hz <= 0f) {
            // v0.1.5 audit: the fallback keys need a word boundary, or `valid=9` / `minWidth=...` would be read as id/width.
            final String key = "(?<![A-Za-z0-9_])";
            x = java.util.regex.Pattern.compile(key + "id" + WS + "*=" + WS + "*(\\d{1,5})(?![0-9])").matcher(s);
            if (x.find()) m.id = Integer.parseInt(x.group(1));
            x = java.util.regex.Pattern.compile(key + "refreshRate" + WS + "*=" + WS + "*([0-9]{1,3}(?:\\.[0-9]{1,6})?)(?![0-9.])").matcher(s);
            if (x.find()) m.hz = parseHz(x.group(1));
            x = java.util.regex.Pattern.compile(key + "width" + WS + "*=" + WS + "*(\\d{1,5})(?![0-9])").matcher(s);
            if (x.find()) m.width = Integer.parseInt(x.group(1));
            x = java.util.regex.Pattern.compile(key + "height" + WS + "*=" + WS + "*(\\d{1,5})(?![0-9])").matcher(s);
            if (x.find()) m.height = Integer.parseInt(x.group(1));
        }
        if (m.hz > 0f && m.hz <= 1000f && m.id >= 0 && m.id <= 99999) {
            m.parsed = true;
        } else {
            m.hz = -1f;
        }
        return m;
    }

    private static float parseHz(String s) {
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return -1f;
        }
    }

    /**
     * The boolean a `service call` returns: `Result: Parcel( 00000000 00000001 '........')` is TRUE,
     * the same with 00000000 in the second word is FALSE. null when the output cannot be read that way.
     */
    static Boolean serviceResult(String out) {
        if (out == null) return null;
        // v0.0.4 ReDoS audit: the old `Result ... Parcel\((.*?)\)` regex was quadratic when many `Result: Parcel(`
        // prefixes had no closing parenthesis (each attempt scanned to the end). Find the prefix, then use indexOf.
        final java.util.regex.Matcher open = java.util.regex.Pattern.compile("Result" + WS + "*:" + WS + "*Parcel" + WS + "*\\(").matcher(out);
        if (!open.find()) return null;
        final int from = open.end();
        final int close = out.indexOf(')', from);
        if (close < 0) return null;
        String body = out.substring(from, Math.min(close, from + 8192));
        final int quote = body.indexOf('\'');
        if (quote >= 0) body = body.substring(0, quote);  // the quoted ASCII payload is not one of the parcel words
        final java.util.regex.Matcher h = java.util.regex.Pattern.compile("(?<![0-9a-fA-F])([0-9a-fA-F]{8})(?![0-9a-fA-F])").matcher(body);
        int n = 0;
        while (h.find()) {
            if (++n == 2) {
                final String w = h.group(1);
                if (w.equalsIgnoreCase("00000000")) return Boolean.FALSE;
                if (w.equalsIgnoreCase("00000001")) return Boolean.TRUE;
                return null;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ settings backup JSON

    static final class Config {
        String theme = "system", language = "system";
        boolean updatePopup = true, autoRevote = true, peakOne = false;
        /** v0.1.4: pause automatic re-vote while the battery is hot (default OFF; 40.0 °C pause / 38.0 °C resume). */
        boolean thermalPause = false;
        int revoteCooldownSec = 20;
        int forcePadFloorFps = 0;
        int peakRefreshRate = 0, minRefreshRate = 0, userRefreshRate = 0;
        int oplusCustomizeScreenRefreshRate = 0;
        /** Saved per-app refresh-rate presets (package -> rateId), sorted so exports are deterministic. */
        final java.util.TreeMap<String, Integer> appRates = new java.util.TreeMap<>();
    }

    static final class Backup {
        boolean ok;
        String error = "";
        Config config = new Config();
    }

    /** Control characters (C0 and C1), lone or paired surrogates: none belongs in a settings string. */
    private static boolean control(String s) {
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c < 0x20 || (c >= 0x7f && c <= 0x9f) || Character.isSurrogate(c)) return true;
        }
        return false;
    }

    /**
     * A whole number field. Negative values, decimals, exponents and anything that does not fit an int are
     * reported by name (negative / overflow / not_integer) instead of being parsed loosely.
     */
    private static int integer(Node n, String field, int min, int max, Backup out) {
        if (n.kind != 'n') {
            out.error = "field:" + field + ":not_integer";
            return 0;
        }
        final String t = n.num;
        if (t.startsWith("-")) {
            out.error = "field:" + field + (t.matches("-[0-9]{1,18}") ? ":negative" : ":not_integer");
            return 0;
        }
        if (!t.matches("[0-9]+")) {
            out.error = "field:" + field + ":not_integer";
            return 0;
        }
        if (t.matches("0[0-9]+") || t.matches("[0-9]{11,}")) {
            out.error = "field:" + field + ":overflow";
            return 0;
        }
        final long v = Long.parseLong(t);
        if (v > Integer.MAX_VALUE) {
            out.error = "field:" + field + ":overflow";
            return 0;
        }
        if (v < min || v > max) {
            out.error = "field:" + field + ":range";
            return 0;
        }
        return (int) v;
    }

    private static boolean bool(Node n, String field, Backup out) {
        if (n.kind != 'b') {
            out.error = "field:" + field + ":not_boolean";
            return false;
        }
        return n.bool;
    }

    private static String pick(Node n, String field, String[] allowed, Backup out) {
        if (n.kind != 's') {
            out.error = "field:" + field + ":not_string";
            return "";
        }
        if (control(n.str) || n.str.length() > 64) {
            out.error = "field:" + field + ":control_or_long";
            return "";
        }
        for (String a : allowed) if (a.equals(n.str)) return a;
        out.error = "field:" + field + ":value";
        return "";
    }

    private static final String[] FIELDS = {"schema", "app", "package", "theme", "language", "updatePopup", "autoRevote",
            "revoteCooldownSec", "forcePadFloorFps", "peakRefreshRate", "minRefreshRate", "userRefreshRate", "oplusCustomizeScreenRefreshRate"};
    /** Added in 0.0.2: optional, so a backup written by 0.0.1 still restores (as false). */
    private static final String PEAK_ONE = "peakOne";
    /** Added in 0.0.4: optional per-app presets, so older backups still restore (as an empty list). */
    private static final String APP_RATES = "appRates";
    /** Added in 0.0.8: optional versionCode of the app that wrote the backup (1..1000000); older backups lack it. */
    private static final String VERSION_CODE_FIELD = "versionCode";
    /** Added in 0.1.4: optional thermal auto-pause switch; backups from 0.1.3 and before restore with it off. */
    private static final String THERMAL_PAUSE = "thermalPause";
    static final int VERSION_CODE_MAX = 1_000_000;

    private static boolean knownField(String k) {
        if (PEAK_ONE.equals(k) || APP_RATES.equals(k) || VERSION_CODE_FIELD.equals(k) || THERMAL_PAUSE.equals(k)) return true;
        for (String f : FIELDS) if (f.equals(k)) return true;
        return false;
    }

    /** Parses a settings backup with per-field strict checks; anything unexpected is refused whole. */
    static Backup parseBackup(String json) {
        final Backup out = new Backup();
        if (json == null || json.isEmpty()) {
            out.error = "empty";
            return out;
        }
        if (json.length() > BACKUP_MAX) {
            out.error = "too_long";
            return out;
        }
        final Node root;
        try {
            root = parse(json);
        } catch (Bad e) {
            out.error = "json:" + e.getMessage();
            return out;
        }
        if (root.kind != 'o') {
            out.error = "not_object";
            return out;
        }
        for (String k : root.obj.keySet()) {
            if (!knownField(k)) {
                out.error = "unknown_field:" + (control(k) || k.length() > 64 ? "?" : k);
                return out;
            }
        }
        for (String k : FIELDS) {
            if (!root.obj.containsKey(k)) {
                out.error = "missing:" + k;
                return out;
            }
        }
        final Config c = out.config;
        if (integer(root.obj.get("schema"), "schema", SCHEMA, SCHEMA, out) != SCHEMA) {
            if (out.error.isEmpty()) out.error = "field:schema:range";
            return out;
        }
        if (root.obj.get("app").kind != 's' || !"SmoothOS".equals(root.obj.get("app").str)) {
            out.error = "field:app:value";
            return out;
        }
        if (root.obj.get("package").kind != 's' || !PACKAGE.equals(root.obj.get("package").str)) {
            out.error = "field:package:value";
            return out;
        }
        if (root.obj.containsKey(VERSION_CODE_FIELD)) {
            integer(root.obj.get(VERSION_CODE_FIELD), VERSION_CODE_FIELD, 1, VERSION_CODE_MAX, out);
            if (!out.error.isEmpty()) return out;
        }
        c.theme = pick(root.obj.get("theme"), "theme", THEMES, out);
        if (!out.error.isEmpty()) return out;
        c.language = pick(root.obj.get("language"), "language", LANGUAGES, out);
        if (!out.error.isEmpty()) return out;
        c.updatePopup = bool(root.obj.get("updatePopup"), "updatePopup", out);
        if (!out.error.isEmpty()) return out;
        c.autoRevote = bool(root.obj.get("autoRevote"), "autoRevote", out);
        if (!out.error.isEmpty()) return out;
        c.revoteCooldownSec = integer(root.obj.get("revoteCooldownSec"), "revoteCooldownSec", 5, 600, out);
        if (!out.error.isEmpty()) return out;
        final int floor = integer(root.obj.get("forcePadFloorFps"), "forcePadFloorFps", 0, 120, out);
        if (!out.error.isEmpty()) return out;
        if (floor != 0 && floor != 60) {
            out.error = "field:forcePadFloorFps:value";
            return out;
        }
        c.forcePadFloorFps = floor;
        c.peakRefreshRate = integer(root.obj.get("peakRefreshRate"), "peakRefreshRate", 0, 165, out);
        if (!out.error.isEmpty()) return out;
        c.minRefreshRate = integer(root.obj.get("minRefreshRate"), "minRefreshRate", 0, 165, out);
        if (!out.error.isEmpty()) return out;
        c.userRefreshRate = integer(root.obj.get("userRefreshRate"), "userRefreshRate", 0, 165, out);
        if (!out.error.isEmpty()) return out;
        if (c.minRefreshRate > 0 && c.peakRefreshRate > 0 && c.minRefreshRate > c.peakRefreshRate) {
            out.error = "field:minRefreshRate:above_peak";
            return out;
        }
        c.oplusCustomizeScreenRefreshRate = integer(root.obj.get("oplusCustomizeScreenRefreshRate"), "oplusCustomizeScreenRefreshRate", 0, 7, out);
        if (!out.error.isEmpty()) return out;
        if (root.obj.containsKey(PEAK_ONE)) {
            c.peakOne = bool(root.obj.get(PEAK_ONE), PEAK_ONE, out);
            if (!out.error.isEmpty()) return out;
        }
        if (root.obj.containsKey(THERMAL_PAUSE)) {
            c.thermalPause = bool(root.obj.get(THERMAL_PAUSE), THERMAL_PAUSE, out);
            if (!out.error.isEmpty()) return out;
        }
        if (root.obj.containsKey(APP_RATES)) {
            final Node n = root.obj.get(APP_RATES);
            if (n.kind != 'o') {
                out.error = "field:appRates:not_object";
                return out;
            }
            if (n.obj.size() > APP_PRESET_MAX) {
                out.error = "field:appRates:too_many";
                return out;
            }
            for (Map.Entry<String, Node> e : n.obj.entrySet()) {
                final String pkg = e.getKey();
                if (control(pkg) || pkg.length() > PACKAGE_MAX || !validPackage(pkg)) {
                    out.error = "field:appRates:package";
                    return out;
                }
                final int id = integer(e.getValue(), "appRates", 0, 7, out);
                if (!out.error.isEmpty()) return out;
                if (!validPreset(pkg, id)) {
                    out.error = "field:appRates:rate";
                    return out;
                }
                c.appRates.put(pkg, id);
            }
        }
        out.ok = true;
        return out;
    }

    static String q(String s) {
        if (s == null) return "\"\"";  // v0.1.1 audit: a null field in a hand-built Config must not throw from exportBackup
        final StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else if (c == 0x2028 || c == 0x2029 || c < 0x20 || (c >= 0x7f && c <= 0x9f) || Character.isSurrogate(c)) b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static String exportBackup(Config c) {
        if (c == null) c = new Config();
        // v0.1.5 audit: a hand-built Config with null/out-of-range fields used to export a backup its own parser refused.
        // Every field is now clamped to what parseBackup accepts, so an export always round-trips.
        // v0.1.6 audit: an unknown theme/language name in a hand-built Config was exported as is and then refused by
        // parseBackup; the same allowlist as parseBackup falls back to "system" so an export always round-trips.
        final String theme = c.theme != null && java.util.Arrays.asList(THEMES).contains(c.theme) ? c.theme : "system";
        final String language = c.language != null && java.util.Arrays.asList(LANGUAGES).contains(c.language) ? c.language : "system";
        final int cooldown = Math.max(5, Math.min(600, c.revoteCooldownSec));
        final int floor = normalizeFloor(c.forcePadFloorFps);
        final int peak = Math.max(0, Math.min(165, c.peakRefreshRate));
        int min = Math.max(0, Math.min(165, c.minRefreshRate));
        if (min > 0 && peak > 0 && min > peak) min = peak;
        final int user = Math.max(0, Math.min(165, c.userRefreshRate));
        final int oplus = Math.max(0, Math.min(7, c.oplusCustomizeScreenRefreshRate));
        final StringBuilder b = new StringBuilder();
        b.append("{\n")
                .append("  \"schema\": ").append(SCHEMA).append(",\n")
                .append("  \"versionCode\": ").append(VERSION_CODE).append(",\n")
                .append("  \"app\": \"SmoothOS\",\n")
                .append("  \"package\": ").append(q(PACKAGE)).append(",\n")
                .append("  \"theme\": ").append(q(theme)).append(",\n")
                .append("  \"language\": ").append(q(language)).append(",\n")
                .append("  \"updatePopup\": ").append(c.updatePopup).append(",\n")
                .append("  \"autoRevote\": ").append(c.autoRevote).append(",\n")
                .append("  \"revoteCooldownSec\": ").append(cooldown).append(",\n")
                .append("  \"forcePadFloorFps\": ").append(floor).append(",\n")
                .append("  \"peakRefreshRate\": ").append(peak).append(",\n")
                .append("  \"minRefreshRate\": ").append(min).append(",\n")
                .append("  \"userRefreshRate\": ").append(user).append(",\n")
                .append("  \"oplusCustomizeScreenRefreshRate\": ").append(oplus).append(",\n")
                .append("  \"peakOne\": ").append(c.peakOne).append(",\n")
                .append("  \"thermalPause\": ").append(c.thermalPause).append(",\n");
        b.append("  \"appRates\": {");
        int n = 0;
        final java.util.TreeMap<String, Integer> sorted = new java.util.TreeMap<>();
        // v0.0.6 audit: only valid presets within the documented cap are written, so an export always round-trips
        // through parseBackup (an invalid entry used to produce a backup the app itself refused).
        if (c.appRates != null) for (java.util.Map.Entry<String, Integer> e : c.appRates.entrySet())
            if (e.getKey() != null && e.getValue() != null && validPreset(e.getKey(), e.getValue()) && sorted.size() < APP_PRESET_MAX)
                sorted.put(e.getKey(), e.getValue());
        for (java.util.Map.Entry<String, Integer> e : sorted.entrySet()) {
            b.append(n++ == 0 ? "\n" : ",\n").append("    ").append(q(e.getKey())).append(": ").append(e.getValue());
        }
        b.append(n == 0 ? "}\n" : "\n  }\n").append("}");
        return b.toString();
    }

    // ------------------------------------------------------------------ backup restore preview (v0.0.8)

    /** What restoring a backup would change, calculated before anything is written. */
    static final class Diff {
        /** Setting field names that differ (theme, forcePadFloorFps, ...), with the before/after text. */
        final List<String> fields = new ArrayList<>();
        final List<String> before = new ArrayList<>();
        final List<String> after = new ArrayList<>();
        int appAdded, appChanged, appRemoved;
        /** "+ pkg (120Hz)" / "~ pkg (90Hz → 120Hz)" / "- pkg (120Hz)", at most DIFF_APPS_SHOWN entries. */
        final List<String> appNotes = new ArrayList<>();
        int appNotesOmitted;

        boolean noChange() {
            return fields.isEmpty() && appAdded == 0 && appChanged == 0 && appRemoved == 0;
        }

        int totalAppChanges() {
            return appAdded + appChanged + appRemoved;
        }
    }

    /** How many per-app changes the preview lists by name; the rest are counted. */
    static final int DIFF_APPS_SHOWN = 20;

    private static String show(String s) {
        return s == null ? "" : s;
    }

    /**
     * Compares the current settings with an incoming backup without changing either. Every restored setting is
     * compared (theme, language, switches, cooldown, force_pad_floor_fps, peak/min/user rates, oplus customisation,
     * peakOne) and the per-app presets are counted as added, changed (rate differs) or removed. Null on either side
     * is treated as the default Config so the call is always safe.
     */
    static Diff diffBackup(Config current, Config incoming) {
        final Config cur = current == null ? new Config() : current;
        final Config in = incoming == null ? new Config() : incoming;
        final Diff d = new Diff();
        field(d, "theme", cur.theme, in.theme);
        field(d, "language", cur.language, in.language);
        field(d, "updatePopup", cur.updatePopup, in.updatePopup);
        field(d, "autoRevote", cur.autoRevote, in.autoRevote);
        field(d, "thermalPause", cur.thermalPause, in.thermalPause);
        field(d, "peakOne", cur.peakOne, in.peakOne);
        field(d, "revoteCooldownSec", cur.revoteCooldownSec, in.revoteCooldownSec);
        field(d, "forcePadFloorFps", cur.forcePadFloorFps, in.forcePadFloorFps);
        field(d, "peakRefreshRate", cur.peakRefreshRate, in.peakRefreshRate);
        field(d, "minRefreshRate", cur.minRefreshRate, in.minRefreshRate);
        field(d, "userRefreshRate", cur.userRefreshRate, in.userRefreshRate);
        field(d, "oplusCustomizeScreenRefreshRate", cur.oplusCustomizeScreenRefreshRate, in.oplusCustomizeScreenRefreshRate);
        final java.util.TreeSet<String> pkgs = new java.util.TreeSet<>();
        if (cur.appRates != null) pkgs.addAll(cur.appRates.keySet());
        if (in.appRates != null) pkgs.addAll(in.appRates.keySet());
        for (String pkg : pkgs) {
            if (pkg == null) continue;
            final Integer a = cur.appRates == null ? null : cur.appRates.get(pkg);
            final Integer b = in.appRates == null ? null : in.appRates.get(pkg);
            final String note;
            // v0.1.1 audit: clean before showing, so a control character in a hand-built Config cannot break the preview
            final String shown = clip(clean(pkg), 80);
            if (a == null && b != null) {
                ++d.appAdded;
                note = "+ " + shown + " (" + rateHz(b) + "Hz)";
            } else if (a != null && b == null) {
                ++d.appRemoved;
                note = "- " + shown + " (" + rateHz(a) + "Hz)";
            } else if (a != null && !a.equals(b)) {
                ++d.appChanged;
                note = "~ " + shown + " (" + rateHz(a) + "Hz → " + rateHz(b) + "Hz)";
            } else {
                continue;
            }
            if (d.appNotes.size() < DIFF_APPS_SHOWN) d.appNotes.add(note);
            else ++d.appNotesOmitted;
        }
        return d;
    }

    private static void field(Diff d, String name, Object cur, Object in) {
        final String a = show(String.valueOf(cur)), b = show(String.valueOf(in));
        if (a.equals(b)) return;
        d.fields.add(name);
        d.before.add(a);
        d.after.add(b);
    }

    // ------------------------------------------------------------------ check timestamps (v0.0.8)

    /**
     * Whether the Doctor card should advise checking again: never checked (0 or less), 24 hours or more since the
     * last check, or the clock moved back by more than a minute (then the age cannot be trusted).
     */
    static boolean checkStale(long lastCheckAt, long nowMs) {
        if (lastCheckAt <= 0) return true;
        if (nowMs < lastCheckAt) return nowMs < lastCheckAt - 60_000L;
        return nowMs - lastCheckAt >= CHECK_STALE_MS;
    }

    // ------------------------------------------------------------------ Doctor check history (v0.0.9)

    /** How many Doctor / diagnostics snapshots are kept on the device. */
    static final int HISTORY_MAX = 16;
    /** The history JSON stays within 8 KiB; older entries fall off first, and a cut file is salvaged safely. */
    static final int HISTORY_BYTES = 8 * 1024;
    static final int HISTORY_SCHEMA = 1;
    static final int SNAP_FIELD_MAX = 32;
    /** How many objects salvageHistory() will even try to read from a damaged text. */
    private static final int SALVAGE_TRIES = 64;

    /** One Doctor / diagnostics snapshot: the few values whose change matters after the fact. */
    static final class Snapshot {
        long at;            // wall clock ms of the check
        String bootId = ""; // /proc/sys/kernel/random/boot_id when readable
        long bootStamp;     // wall - elapsedRealtime (boot time estimate, compared with one minute of jitter)
        String touch = "";  // TouchIdleBean.mEnable: "true", "false" or "" unknown
        String mount = "";  // bind-mount: "on", "off" or "" unknown (no root)
        String floor = "";  // force_pad_floor_fps
        String peak = "";   // peak_refresh_rate
        String min = "";    // min_refresh_rate
        String active = ""; // actual active rate in Hz, e.g. "120.00"; "" unknown

        /** Same boot (boot id, or boot stamp within a minute) and the same values: nothing changed. */
        boolean sameState(Snapshot o) {
            if (o == null) return false;
            if (rebooted(o.bootId, bootId, o.bootStamp, bootStamp)) return false;
            return touch.equals(o.touch) && mount.equals(o.mount) && floor.equals(o.floor)
                    && peak.equals(o.peak) && min.equals(o.min) && active.equals(o.active);
        }
    }

    /** The saved snapshots, oldest first; the last entry is the newest check. At most HISTORY_MAX entries. */
    static final class History {
        final List<Snapshot> entries = new ArrayList<>();
    }

    /** One difference between the previous snapshot and the current one. */
    static final class Change {
        static final int REBOOT = 1, TOUCH = 2, MOUNT = 3, FLOOR = 4, PEAK = 5, MIN = 6, ACTIVE = 7;
        final int code;
        final String from, to;
        /** True when the change loosens the 120Hz work: TouchIdle on again, mount released, a cap lowered, a reboot. */
        final boolean loosened;

        Change(int code, String from, String to, boolean loosened) {
            this.code = code;
            this.from = from == null ? "" : from;
            this.to = to == null ? "" : to;
            this.loosened = loosened;
        }
    }

    /** A history string field: cleaned, printable ASCII only, at most SNAP_FIELD_MAX characters; anything else is "". */
    private static String snapValue(String v) {
        if (v == null) return "";
        final String c = clean(v);
        return c.length() <= SNAP_FIELD_MAX && c.matches("[\\x20-\\x7E]*") ? c : "";
    }

    /** A kernel boot id kept in the history: hex digits and dashes, 8..64 characters (a UUID is 36). */
    private static String bootValue(String v) {
        if (v == null) return "";
        final String c = clean(v);
        return validBootId(c) && c.length() <= 64 ? c : "";
    }

    /** A settings value kept in a snapshot: "null" stays "null", a short non-negative number stays, anything else is "". */
    private static String snapSetting(String v) {
        if (v == null) return "";
        final String t = clean(v);
        if (t.isEmpty() || "?".equals(t)) return "";
        if ("null".equals(t)) return "null";
        if (t.length() <= 12 && t.matches("(0|[1-9][0-9]{0,2})(\\.[0-9]{1,5})?")) return t;
        return "";
    }

    /** An active rate string ("120.00") kept only when it is a short non-negative number. */
    private static String activeValue(String v) {
        final String t = snapSetting(v);
        return t.isEmpty() || "null".equals(t) ? "" : t;
    }

    /** A comparable number for a snapshot value: "null" counts as 0, unknown ("", "?") is null. */
    private static String histNum(String v) {
        if (v == null || v.isEmpty() || "?".equals(v)) return null;
        if ("null".equals(v)) return "0";
        return v.matches("(0|[1-9][0-9]{0,2})(\\.[0-9]{1,5})?") ? v : null;
    }

    /**
     * What changed between the previous snapshot and the current one. A value that could not be read in either check
     * ("" — e.g. the mount without root, TouchIdle without dumpsys) never counts as a change.
     */
    static List<Change> historyChanges(Snapshot prev, Snapshot cur) {
        final List<Change> out = new ArrayList<>();
        if (prev == null || cur == null) return out;
        if (rebooted(prev.bootId, cur.bootId, prev.bootStamp, cur.bootStamp))
            out.add(new Change(Change.REBOOT, "", "", true));
        if (!prev.touch.isEmpty() && !cur.touch.isEmpty() && !prev.touch.equals(cur.touch))
            out.add(new Change(Change.TOUCH, prev.touch, cur.touch, "true".equals(cur.touch)));
        if (!prev.mount.isEmpty() && !cur.mount.isEmpty() && !prev.mount.equals(cur.mount))
            out.add(new Change(Change.MOUNT, prev.mount, cur.mount, "off".equals(cur.mount)));
        addNum(out, Change.FLOOR, prev.floor, cur.floor, false);
        addNum(out, Change.PEAK, prev.peak, cur.peak, false);
        addNum(out, Change.MIN, prev.min, cur.min, true);
        if (!prev.active.isEmpty() && !cur.active.isEmpty() && !prev.active.equals(cur.active)) {
            try {
                final int cmp = Double.compare(Double.parseDouble(prev.active), Double.parseDouble(cur.active));
                if (cmp != 0) out.add(new Change(Change.ACTIVE, prev.active, cur.active, cmp > 0));
            } catch (RuntimeException ignored) {
            }
        }
        return out;
    }

    /** Numeric change of a settings value. higherIsWorse: a larger value is the loosening (min raised); else a lower one (floor/peak lowered). */
    private static void addNum(List<Change> out, int code, String a0, String b0, boolean higherIsWorse) {
        final String a = histNum(a0), b = histNum(b0);
        if (a == null || b == null) return;
        try {
            final int cmp = Double.compare(Double.parseDouble(a), Double.parseDouble(b));  // compare(prev, cur)
            if (cmp == 0) return;
            final boolean loosened = higherIsWorse ? cmp < 0 : cmp > 0;
            out.add(new Change(code, a0, b0, loosened));
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Adds a snapshot. One whose state equals the last entry only refreshes that entry's time (a repeated check in
     * the same state is not a second record); beyond HISTORY_MAX the oldest entry falls off.
     */
    static void appendHistory(History h, Snapshot s) {
        if (h == null || s == null) return;
        if (!h.entries.isEmpty()) {
            final Snapshot last = h.entries.get(h.entries.size() - 1);
            if (last.sameState(s)) {
                last.at = s.at;
                last.bootStamp = s.bootStamp;
                return;
            }
        }
        h.entries.add(s);
        while (h.entries.size() > HISTORY_MAX) h.entries.remove(0);
    }

    private static String historyEntryJson(Snapshot s) {
        // v0.2.4 audit: historyFrom refuses at or stamp above Long.MAX_VALUE - 1; clamp exports into its range so an
        // exported entry is never silently dropped when read back.
        final long max = Long.MAX_VALUE - 1;
        return "{\"at\":" + Math.max(0L, Math.min(s.at, max))
                + ",\"boot\":" + q(bootValue(s.bootId))
                + ",\"stamp\":" + Math.max(0L, Math.min(s.bootStamp, max))
                + ",\"touch\":" + q("true".equals(s.touch) || "false".equals(s.touch) ? s.touch : "")
                + ",\"mount\":" + q("on".equals(s.mount) || "off".equals(s.mount) ? s.mount : "")
                + ",\"floor\":" + q(snapSetting(s.floor))
                + ",\"peak\":" + q(snapSetting(s.peak))
                + ",\"min\":" + q(snapSetting(s.min))
                + ",\"active\":" + q(activeValue(s.active))
                + "}";
    }

    /** Writes the history as compact ASCII JSON no larger than HISTORY_BYTES, dropping the oldest entries first. */
    static String exportHistory(List<Snapshot> entries) {
        final List<Snapshot> keep = new ArrayList<>();
        if (entries != null) for (Snapshot s : entries) if (s != null) keep.add(s);
        while (keep.size() > HISTORY_MAX) keep.remove(0);
        for (; ; ) {
            final StringBuilder b = new StringBuilder("{\"schema\":").append(HISTORY_SCHEMA).append(",\"entries\":[");
            for (int i = 0; i < keep.size(); ++i) {
                if (i > 0) b.append(',');
                b.append(historyEntryJson(keep.get(i)));
            }
            final String json = b.append("]}").toString();
            if (json.length() <= HISTORY_BYTES || keep.isEmpty()) return json;
            keep.remove(0);
        }
    }

    private static void normalizeHistory(History h) {
        while (h.entries.size() > HISTORY_MAX) h.entries.remove(0);
    }

    /** A non-negative JSON integer within 0..max, or -1 when missing, not a number, negative, fractional or overflowing. */
    private static long histLong(Node n, long max) {
        if (n == null || n.kind != 'n') return -1;
        final String t = n.num;
        if (!t.matches("[0-9]{1,19}")) return -1;
        try {
            final long v = Long.parseLong(t);
            return v >= 0 && v <= max ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** One snapshot from a parsed JSON object; null when a field has the wrong type. Unknown string values become "". */
    private static Snapshot historyFrom(Node n) {
        if (n == null || n.kind != 'o') return null;
        final long at = histLong(n.obj.get("at"), Long.MAX_VALUE - 1);
        if (at < 0) return null;
        final Node boot = n.obj.get("boot"), stamp = n.obj.get("stamp"), touch = n.obj.get("touch"), mount = n.obj.get("mount"),
                floor = n.obj.get("floor"), peak = n.obj.get("peak"), min = n.obj.get("min"), active = n.obj.get("active");
        if (boot != null && boot.kind != 's') return null;
        for (Node x : new Node[]{touch, mount, floor, peak, min, active}) if (x != null && x.kind != 's') return null;
        final Snapshot s = new Snapshot();
        s.at = at;
        if (stamp != null) {
            final long st = histLong(stamp, Long.MAX_VALUE - 1);
            if (st < 0) return null;
            s.bootStamp = st;
        }
        s.bootId = boot == null ? "" : bootValue(boot.str);
        final String to = touch == null ? "" : snapValue(touch.str);
        s.touch = "true".equals(to) || "false".equals(to) ? to : "";
        final String mo = mount == null ? "" : snapValue(mount.str);
        s.mount = "on".equals(mo) || "off".equals(mo) ? mo : "";
        s.floor = floor == null ? "" : snapSetting(floor.str);
        s.peak = peak == null ? "" : snapSetting(peak.str);
        s.min = min == null ? "" : snapSetting(min.str);
        s.active = active == null ? "" : activeValue(active.str);
        return s;
    }

    /**
     * Reads the saved history. Never throws: a damaged, truncated or oversized text falls back to salvaging whatever
     * complete entry objects it still holds (within HISTORY_BYTES and HISTORY_MAX), or to an empty history.
     */
    static History parseHistory(String json) {
        final History h = new History();
        if (json == null || json.isEmpty()) return h;
        final String text = json.length() > HISTORY_BYTES ? json.substring(0, HISTORY_BYTES) : json;
        final Node root;
        try {
            root = parse(text);
        } catch (Bad ignored) {
            // v0.1.6 audit: only a cut or damaged text is salvaged. A complete JSON document of another schema or shape
            // is refused whole instead of pulling its entries out anyway.
            salvageHistory(text, h);
            return h;
        }
        if (root.kind == 'o') {
            final long schema = histLong(root.obj.get("schema"), 1000);
            final Node arr = root.obj.get("entries");
            if (schema == HISTORY_SCHEMA && arr != null && arr.kind == 'a') {
                for (Node e : arr.arr) {
                    final Snapshot s = historyFrom(e);
                    if (s != null) h.entries.add(s);
                }
                normalizeHistory(h);
            }
        }
        return h;
    }

    /** Pulls every complete entry object out of the entries array of a damaged or 8 KiB-cut history text. */
    private static void salvageHistory(String text, History h) {
        final int key = text.indexOf("\"entries\"");
        final int open = key < 0 ? -1 : text.indexOf('[', key);
        if (open < 0) return;
        int i = open + 1, tries = 0;
        while (i < text.length() && h.entries.size() < HISTORY_MAX && tries < SALVAGE_TRIES) {
            if (text.charAt(i) != '{') {
                ++i;
                continue;
            }
            ++tries;
            final int from = i;
            int depth = 0, end = -1;
            boolean inStr = false, esc = false;
            for (; i < text.length(); ++i) {
                final char ch = text.charAt(i);
                if (inStr) {
                    if (esc) esc = false;
                    else if (ch == '\\') esc = true;
                    else if (ch == '"') inStr = false;
                    continue;
                }
                if (ch == '"') inStr = true;
                else if (ch == '{') ++depth;
                else if (ch == '}' && --depth == 0) {
                    end = i + 1;
                    ++i;
                    break;
                }
            }
            if (end < 0) break;  // the last object was cut off
            try {
                final Snapshot s = historyFrom(parse(text.substring(from, end)));
                if (s != null) h.entries.add(s);
            } catch (Bad | RuntimeException ignored) {
            }
        }
        normalizeHistory(h);
    }


    // ------------------------------------------------------------------ v0.1.6: recent state-transition event timeline

    /** v0.1.6: how many recent state-transition events are kept in local memory on this device (no permission). */
    static final int EVENT_MAX = 12;
    /** The timeline JSON stays within 4 KiB; older entries fall off first, and a cut text is salvaged safely. */
    static final int EVENT_BYTES = 4 * 1024;
    static final int EVENT_SCHEMA = 1;
    /** Event kinds: vote on/off, automatic re-vote, thermal pause entered/resumed, active mode change, reboot. */
    static final int EV_VOTE_ON = 1, EV_VOTE_OFF = 2, EV_AUTO_REVOTE = 3, EV_THERMAL_PAUSE = 4, EV_THERMAL_RESUME = 5,
            EV_ACTIVE = 6, EV_REBOOT = 7;

    /** One event: when it happened, what kind, and a short language-neutral detail (Hz, °C or before>after). */
    static final class Event {
        long at;
        int kind;
        String detail = "";

        Event() {
        }

        Event(long at, int kind, String detail) {
            // v0.2.4 audit: the parser accepts at <= MAX_TIME_MS; clamp here too so an exported event always reads back
            this.at = Math.max(0L, Math.min(at, RevoteBackoff.MAX_TIME_MS));
            this.kind = kind;
            this.detail = eventDetail(detail);
        }

        boolean sameAs(Event o) {
            return o != null && kind == o.kind && detail.equals(o.detail);
        }
    }

    /**
     * A short numeric detail kept in the timeline: "40.2", "120.00" or "60.00>120.00" (at most 24 chars). Anything
     * else (letters, control characters, injections) becomes "", so a stored or shown timeline can never carry text.
     */
    static String eventDetail(String v) {
        if (v == null) return "";
        final String t = clean(v);
        if (t.length() > 24) return "";
        // v0.2.7 audit: a cold battery reads below zero (tempDetail(-5f) is "-5.0"), and the old pattern dropped the
        // leading minus, so a thermal event at a sub-zero temperature lost its detail and showed as unknown. Only the
        // first number may carry the sign (a temperature); a rate-change pair ("60.00>120.00") is two positive rates.
        return t.matches("-?[0-9]{1,4}(\\.[0-9]{1,4})?(>[0-9]{1,4}(\\.[0-9]{1,4})?)?") ? t : "";
    }

    private static boolean eventKind(int k) {
        return k >= EV_VOTE_ON && k <= EV_REBOOT;
    }

    /**
     * Adds one event to the ring buffer. A repeat of the last event's exact state (same kind and detail) is not a
     * second row — its time is refreshed instead, so repeated automatic re-votes or a steady active mode never fill
     * the timeline with duplicate spam. Beyond EVENT_MAX the oldest entry falls off. Unknown kinds are ignored.
     */
    static void appendEvent(List<Event> log, Event e) {
        if (log == null || e == null || !eventKind(e.kind)) return;
        final Event n = new Event(Math.max(0L, e.at), e.kind, e.detail);
        if (!log.isEmpty()) {
            final Event last = log.get(log.size() - 1);
            if (last.sameAs(n)) {
                last.at = n.at;
                return;
            }
        }
        log.add(n);
        while (log.size() > EVENT_MAX) log.remove(0);
    }

    /** Localized sentence of one event (no time), six languages. */
    static String eventText(Event e) {
        if (e == null) return "";
        switch (e.kind) {
            case EV_VOTE_ON: return Lang.s("s_ev_vote_on");
            case EV_VOTE_OFF: return Lang.s("s_ev_vote_off");
            case EV_AUTO_REVOTE: return Lang.s("s_ev_auto_revote");
            case EV_THERMAL_PAUSE: return Lang.f("s_ev_thermal_pause", detailTemp(e.detail));
            case EV_THERMAL_RESUME: return Lang.f("s_ev_thermal_resume", detailTemp(e.detail));
            case EV_ACTIVE: {
                final String d = eventDetail(e.detail);
                final int a = d.indexOf('>');
                if (a <= 0) return d.isEmpty() ? Lang.s("s_ev_active_unknown") : Lang.f("s_ev_active", d + " Hz");
                return Lang.f("s_ev_active_change", d.substring(0, a) + " Hz", d.substring(a + 1) + " Hz");
            }
            case EV_REBOOT: return Lang.s("s_ev_reboot");
            default: return "";
        }
    }

    private static String detailTemp(String d) {
        final String t = eventDetail(d);
        return t.isEmpty() ? Lang.s("s_unknown") : t + "°C";
    }

    /** One timeline line: "MM-dd HH:mm:ss · text". */
    static String eventLine(Event e) {
        if (e == null) return "";
        return time(e.at) + " · " + eventText(e);
    }

    /** The newest up-to-`max` events as plain lines (newest first); "" when none. `max` is capped at EVENT_MAX. */
    static String eventsText(List<Event> entries, int max) {
        if (entries == null || entries.isEmpty() || max <= 0) return "";
        final int lim = Math.min(max, EVENT_MAX);
        final StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = entries.size() - 1; i >= 0 && n < lim; --i) {
            final Event e = entries.get(i);
            if (e == null || !eventKind(e.kind)) continue;
            if (b.length() > 0) b.append('\n');
            b.append(eventLine(e));
            ++n;
        }
        return b.toString();
    }

    private static String eventJson(Event e) {
        // v0.2.4 audit: exportEvents promises that its output reads back; eventFrom refuses at > MAX_TIME_MS, so
        // normalise the timestamp into the parser's range (0 = unknown time, already clamped for negative values).
        final long at = Math.max(0L, Math.min(e.at, RevoteBackoff.MAX_TIME_MS));
        return "{\"at\":" + at + ",\"kind\":" + e.kind + ",\"detail\":" + q(eventDetail(e.detail)) + "}";
    }

    /** Writes the timeline as compact ASCII JSON no larger than EVENT_BYTES, dropping the oldest entries first. */
    static String exportEvents(List<Event> entries) {
        final List<Event> keep = new ArrayList<>();
        if (entries != null) for (Event e : entries) if (e != null && eventKind(e.kind)) keep.add(e);
        while (keep.size() > EVENT_MAX) keep.remove(0);
        for (; ; ) {
            final StringBuilder b = new StringBuilder("{\"schema\":").append(EVENT_SCHEMA).append(",\"entries\":[");
            for (int i = 0; i < keep.size(); ++i) {
                if (i > 0) b.append(',');
                b.append(eventJson(keep.get(i)));
            }
            final String json = b.append("]}").toString();
            if (json.length() <= EVENT_BYTES || keep.isEmpty()) return json;
            keep.remove(0);
        }
    }

    private static Event eventFrom(Node n) {
        if (n == null || n.kind != 'o') return null;
        final long at = histLong(n.obj.get("at"), RevoteBackoff.MAX_TIME_MS);
        final Node k = n.obj.get("kind"), d = n.obj.get("detail");
        if (at < 0 || k == null || k.kind != 'n' || (d != null && d.kind != 's')) return null;
        if (!k.num.matches("[0-9]{1,2}")) return null;
        final int kind = Integer.parseInt(k.num);
        if (!eventKind(kind)) return null;
        return new Event(at, kind, d == null ? "" : eventDetail(d.str));
    }

    /**
     * Reads the saved timeline. Never throws: a damaged, truncated or oversized text falls back to salvaging whatever
     * complete entry objects it still holds (within EVENT_BYTES and EVENT_MAX), or to an empty list.
     */
    static List<Event> parseEvents(String json) {
        final List<Event> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        final String text = json.length() > EVENT_BYTES ? json.substring(0, EVENT_BYTES) : json;
        final Node root;
        try {
            root = parse(text);
        } catch (Bad ignored) {
            // only a cut or damaged text is salvaged; a complete JSON document of another schema or shape is refused whole
            salvageEvents(text, out);
            return out;
        }
        if (root.kind == 'o') {
            final long schema = histLong(root.obj.get("schema"), 1000);
            final Node arr = root.obj.get("entries");
            if (schema == EVENT_SCHEMA && arr != null && arr.kind == 'a') {
                for (Node e : arr.arr) {
                    final Event ev = eventFrom(e);
                    if (ev != null) out.add(ev);
                }
                while (out.size() > EVENT_MAX) out.remove(0);
            }
        }
        return out;
    }

    /** Pulls every complete entry object out of the entries array of a damaged or 4 KiB-cut timeline text. */
    private static void salvageEvents(String text, List<Event> out) {
        final int key = text.indexOf("\"entries\"");
        final int open = key < 0 ? -1 : text.indexOf('[', key);
        if (open < 0) return;
        int i = open + 1, tries = 0;
        while (i < text.length() && out.size() < EVENT_MAX && tries < SALVAGE_TRIES) {
            if (text.charAt(i) != '{') {
                ++i;
                continue;
            }
            ++tries;
            final int from = i;
            int depth = 0, end = -1;
            boolean inStr = false, esc = false;
            for (; i < text.length(); ++i) {
                final char ch = text.charAt(i);
                if (inStr) {
                    if (esc) esc = false;
                    else if (ch == '\\') esc = true;
                    else if (ch == '"') inStr = false;
                    continue;
                }
                if (ch == '"') inStr = true;
                else if (ch == '{') ++depth;
                else if (ch == '}' && --depth == 0) {
                    end = i + 1;
                    ++i;
                    break;
                }
            }
            if (end < 0) break;  // the last object was cut off
            try {
                final Event ev = eventFrom(parse(text.substring(from, end)));
                if (ev != null) out.add(ev);
            } catch (Bad | RuntimeException ignored) {
            }
        }
        while (out.size() > EVENT_MAX) out.remove(0);
    }

    /**
     * v0.1.6: the events one observation of the live state produces. `seen` false (the first look after install) only
     * sets the baseline and yields nothing. prevRevotes < 0 or an empty prevActive means unknown (no event).
     * Returned oldest first, ready for appendEvent. A thermal resume is only recorded while the toggle is on, the
     * reading is sane and at or below 38.0 °C — an unreadable reading or turning the toggle off is not a resume.
     */
    static List<Event> eventDiff(boolean seen, int prevRevotes, int revotes, boolean prevPaused, boolean paused,
                                 boolean thermalEnabled, float tempC, String prevActive, String active, long now) {
        final List<Event> out = new ArrayList<>();
        if (!seen) return out;
        if (prevRevotes >= 0 && revotes > prevRevotes) out.add(new Event(now, EV_AUTO_REVOTE, ""));
        final String tp = tempDetail(tempC);
        if (!prevPaused && paused) out.add(new Event(now, EV_THERMAL_PAUSE, tp));
        else if (prevPaused && !paused && thermalEnabled && !tp.isEmpty() && tempC <= THERMAL_RESUME_C)
            out.add(new Event(now, EV_THERMAL_RESUME, tp));
        final String pa = activeDetail(prevActive), ca = activeDetail(active);
        if (!pa.isEmpty() && !ca.isEmpty() && !pa.equals(ca)) out.add(new Event(now, EV_ACTIVE, pa + ">" + ca));
        return out;
    }

    /** "40.2" for a sane battery reading, else "" (never a NaN or absurd value in the timeline). */
    static String tempDetail(float tempC) {
        if (Float.isNaN(tempC) || tempC < -40f || tempC > 100f) return "";
        return String.format(java.util.Locale.ROOT, "%.1f", tempC);
    }

    /** "120.00" for a sane active rate string, else "" (canonical two decimals). */
    static String activeDetail(String hz) {
        if (hz == null) return "";
        final String t = hz.trim();
        if (!t.matches("[0-9]{1,4}(\\.[0-9]{1,4})?")) return "";
        final float f = Float.parseFloat(t);
        return activeDetail(f);
    }

    /** "120.00" for a sane active rate in Hz, else "". */
    static String activeDetail(float hz) {
        if (Float.isNaN(hz) || hz <= 0f || hz > 1000f) return "";
        return String.format(java.util.Locale.ROOT, "%.2f", hz);
    }

    // ------------------------------------------------------------------ v0.1.0: backoff wording, unified status report, shared Doctor text

    /** Formatted wall-clock time (MM-dd HH:mm:ss) or the unknown word for absurd values; never throws. */
    static String time(long ms) {
        if (ms <= 0 || ms > RevoteBackoff.MAX_TIME_MS) return Lang.s("s_unknown");
        try {
            return java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
                    .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(ms));
        } catch (RuntimeException e) {
            return Lang.s("s_unknown");
        }
    }

    /** The six-language sentence of a displayed-FPS verdict (shared by the FPS fold, Doctor row 7 and the report). */
    static String verdictText(int verdict, float activeHz, float maxHz) {
        switch (verdict) {
            case FPS_MATCH: return Lang.s("s_fps_match");
            case FPS_LOWER: return Lang.f("s_fps_lower", String.format(java.util.Locale.ROOT, "%.0f Hz", activeHz));
            case FPS_DIFF: return Lang.f("s_fps_diff", String.format(java.util.Locale.ROOT, "%.0f Hz", activeHz));
            case FPS_TOP: return Lang.s("s_fps_top");
            case FPS_LOW: return Lang.f("s_fps_low", String.format(java.util.Locale.ROOT, "%.0f Hz", maxHz));
            default: return Lang.s("s_fps_unknown_v");
        }
    }

    /** The honest back-off line: stage (1→2→4→8 min) and the next allowed automatic re-vote time. */
    static String backoffText(boolean known, int stage, long until, long now) {
        if (!known) return Lang.s("s_unknown");
        final int st = Math.max(0, Math.min(RevoteBackoff.MAX_STAGE, stage));
        final String stageTxt = st <= 0 ? Lang.s("s_backoff_none")
                : Lang.f("s_backoff_stage", st, RevoteBackoff.stepFor(st) / 60_000L);
        final long step = RevoteBackoff.stepFor(st);
        final long left = until - now;
        // a hold longer than this stage can set is a broken clock, not a real wait: say "now" honestly
        final boolean holding = st > 0 && now > 0 && until > 0 && left > 0 && left <= step + RevoteBackoff.CLOCK_SLOP_MS;
        final String next;
        if (holding) {
            final long sec = Math.max(1L, (Math.min(left, step) + 999L) / 1000L);
            next = Lang.f("s_backoff_in", time(until), sec);
        } else {
            next = Lang.s("s_backoff_now");
        }
        return Lang.f("s_backoff_summary", stageTxt, next);
    }

    private static String histValueText(int code, String v) {
        if (v == null || v.isEmpty() || "?".equals(v)) return Lang.s("s_unknown");
        if (code == Change.MOUNT) return "on".equals(v) ? Lang.s("s_hist_mount_on") : "off".equals(v) ? Lang.s("s_hist_mount_off") : v;
        if ("null".equals(v)) return Lang.s("s_doc_r5_unset");
        return v;
    }

    /** One localized line for a history change (shared by the change badge and the report). */
    static String changeText(Change c) {
        if (c == null) return "";
        final String from = histValueText(c.code, c.from), to = histValueText(c.code, c.to);
        switch (c.code) {
            case Change.REBOOT: return Lang.s("s_hist_ch_reboot");
            case Change.TOUCH: return Lang.f("s_hist_ch_touch", from, to);
            case Change.MOUNT: return Lang.f("s_hist_ch_mount", from, to);
            case Change.FLOOR: return Lang.f("s_hist_ch_floor", from, to);
            case Change.PEAK: return Lang.f("s_hist_ch_peak", from, to);
            case Change.MIN: return Lang.f("s_hist_ch_min", from, to);
            case Change.ACTIVE: return Lang.f("s_hist_ch_active", from, to);
            default: return "";
        }
    }

    /** How many recent state changes the one-tap 120Hz report lists. */
    static final int REPORT_CHANGES_MAX = 5;

    /** The newest `max` changes across the saved snapshots, newest first (at most one pair's worth per check). */
    static List<Change> recentChanges(List<Snapshot> entries, int max) {
        final List<Change> out = new ArrayList<>();
        if (entries == null || max <= 0) return out;
        for (int i = entries.size() - 1; i >= 1 && out.size() < max; --i) {
            for (Change c : historyChanges(entries.get(i - 1), entries.get(i))) {
                if (out.size() >= max) break;
                out.add(c);
            }
        }
        return out;
    }

    /** The first thing to do, in the six languages (Doctor card and report). */
    static String docFirstText(Doctor d) {
        if (d == null) return Lang.s("s_doc_f_unknown");
        final String f = d.first;
        if (FIRST_CONNECT.equals(f)) return Lang.s("s_doc_f_connect");
        if (FIRST_TOUCHIDLE.equals(f)) return Lang.s("s_doc_f_touchidle");
        if (FIRST_KEYS.equals(f)) return Lang.s("s_doc_f_keys");
        if (FIRST_MOUNT.equals(f)) return Lang.s("s_doc_f_mount");
        if (FIRST_VOTE.equals(f)) return Lang.s("s_doc_f_vote");
        if (FIRST_SETTINGS.equals(f)) return Lang.s("s_doc_f_settings");
        if (FIRST_ACTIVE.equals(f)) return Lang.s("s_doc_f_active");
        if (FIRST_FPS.equals(f)) return Lang.s("s_doc_f_fps");
        if (FIRST_MEASURE.equals(f)) return Lang.s("s_doc_f_measure");
        if (FIRST_OK.equals(f)) return Lang.s("s_doc_f_ok");
        return Lang.s("s_doc_f_unknown");
    }

    static String docStateText(int state) {
        return Lang.s(state == DOC_OK ? "s_doc_state_ok" : state == DOC_WARN ? "s_doc_state_warn" : "s_doc_state_unknown");
    }

    /** v0.1.2: [ok, warn, unknown] row counts shared by the summary badges, the filter chips and the report. */
    static int[] docCounts(Doctor d) {
        final int[] n = new int[3];
        if (d == null) return n;
        for (int i = 0; i < DOC_ROWS; ++i) {
            if (d.state[i] == DOC_OK) ++n[0];
            else if (d.state[i] == DOC_WARN) ++n[1];
            else ++n[2];
        }
        return n;
    }

    /** v0.1.2: whether a Doctor row is visible under filter 0 (전체) or 1 (조치 필요 only). */
    static boolean docRowMatches(int filter, int state) {
        return filter == 0 || state == DOC_WARN;
    }

    /**
     * v0.1.2 (self discovery, qoqoqi 0.24): true when a sane battery reading is 40 °C or hotter. The system may then
     * lower the refresh rate for thermal protection, so a low active mode is not necessarily TouchIdle or an app.
     */
    static boolean thermalCaution(float tempC) {
        return !Float.isNaN(tempC) && tempC >= HOT_BATTERY_C && tempC <= 100f;
    }

    /** v0.1.3: "31.5°C" for a sane battery reading, or the localized unconfirmed word when it could not be read. */
    static String batteryTempText(float tempC) {
        if (Float.isNaN(tempC) || tempC < -40f || tempC > 100f) return Lang.s("s_doc_state_unknown");
        return String.format(java.util.Locale.ROOT, "%.1f°C", tempC);
    }

    /** v0.1.3: the one-line battery reading ("배터리 31.5°C") shared by the 120Hz page and the unified report. */
    static String batteryLine(float tempC) {
        return Lang.f("s_status_battery", batteryTempText(tempC));
    }

    /** v0.1.5: only the three known reading sources (sysfs, dumpsys, broadcast) pass; anything else is "". */
    static String batterySource(String s) {
        return SRC_SYSFS.equals(s) || SRC_DUMPSYS.equals(s) || SRC_BROADCAST.equals(s) ? s : "";
    }

    /**
     * v0.2.8: true when a battery temperature reading must be expired: no successful reading is on record (goodAt <= 0),
     * the last good reading is at least maxAgeMs old (elapsedRealtime, monotonic), or the monotonic clock went backwards.
     * A dead sensor (sysfs and the dumpsys fallback both failing) must neither look like a fresh reading nor hold a
     * thermal auto-pause for ever; the caller then shows NaN/unconfirmed (Vrr.freshBatteryTemp returns NaN).
     */
    static boolean batteryStale(long now, long goodAt, long maxAgeMs) {
        if (goodAt <= 0) return true;  // no successful reading on record: the value is NaN already (or untrustworthy)
        // v0.3.0 audit: compare before subtracting. With a far negative now (Long.MIN_VALUE) and a positive goodAt,
        // now - goodAt overflows to a large positive age; this order keeps the clock-backwards reading stale without it.
        if (now < goodAt) return true;
        return now - goodAt >= maxAgeMs;
    }

    /**
     * v0.2.8: the battery temperature to show: a sane reading (-40..100 °C) only while its last good reading time is
     * still fresh; anything else becomes NaN (shown as unconfirmed), never a stale value as if it were current.
     */
    static float freshBatteryTemp(float tempC, long now, long goodAt, long maxAgeMs) {
        if (Float.isNaN(tempC) || tempC < -40f || tempC > 100f) return Float.NaN;
        return batteryStale(now, goodAt, maxAgeMs) ? Float.NaN : tempC;
    }

    /**
     * v0.2.9: why a kept battery temperature reading was expired (see BATTERY_AGE_*). Unlike batteryStale(), which also
     * calls "no reading at all" stale, a plain unknown is not an expiry (0): only a reading that did arrive and then
     * aged out (1) or whose monotonic clock went backwards (2) gets a reason to show next to 미확인.
     */
    static int batteryStaleKind(long now, long goodAt, long maxAgeMs) {
        if (goodAt <= 0) return BATTERY_AGE_OK;
        // v0.3.0 audit: test the backwards clock before subtracting, so now - goodAt cannot overflow (e.g. now =
        // Long.MIN_VALUE, goodAt = 1 used to wrap to a positive age and be misreported as "갱신 오래됨" instead of
        // "갱신 시각 역행").
        if (now < goodAt) return BATTERY_AGE_CLOCK;
        return now - goodAt >= maxAgeMs ? BATTERY_AGE_OLD : BATTERY_AGE_OK;
    }

    /** v0.2.9: age in ms of the last good battery reading (0 when the clock went backwards), -1 when none is on record. */
    static long batteryAgeMs(long now, long goodAt) {
        if (goodAt <= 0) return -1L;
        return now <= goodAt ? 0L : now - goodAt;
    }

    /**
     * v0.2.9: the localized reason an expired battery reading is unconfirmed, six languages ("" while fresh or when no
     * reading was ever on record). kind is a BATTERY_AGE_* value; ageMs is batteryAgeMs() (minutes are rounded down, at
     * least 1 so an expiry at exactly 5 minutes reads "5분 전" rather than "0").
     */
    static String batteryStaleText(int kind, long ageMs) {
        if (kind == BATTERY_AGE_OLD) return Lang.f("s_battery_stale_reason", Math.max(1L, ageMs / 60_000L));
        if (kind == BATTERY_AGE_CLOCK) return Lang.s("s_battery_stale_clock");
        return "";
    }

    /** v0.2.9: the same reason in Korean for the diagnostics summary, whatever the UI language is. */
    static String batteryStaleKo(int kind, long ageMs) {
        if (kind == BATTERY_AGE_OLD) {
            final String row = Lang.raw("s_battery_stale_reason", 1);
            return row == null ? "" : String.format(java.util.Locale.ROOT, row, Math.max(1L, ageMs / 60_000L));
        }
        if (kind == BATTERY_AGE_CLOCK) {
            final String row = Lang.raw("s_battery_stale_clock", 1);
            return row == null ? "" : row;
        }
        return "";
    }

    /**
     * v0.1.5: the battery line with a short reading source when one is known ("배터리 31.5°C · 읽기 출처: sysfs").
     * An unreadable reading never shows a source, and an unknown source keeps the plain line of v0.1.3.
     */
    static String batteryLine(float tempC, String source) {
        final String s = batterySource(source);
        if (s.isEmpty() || Float.isNaN(tempC) || tempC < -40f || tempC > 100f) return batteryLine(tempC);
        return Lang.f("s_status_battery_src", batteryTempText(tempC), s);
    }

    /**
     * v0.2.9: the battery line that also says why an expired reading is unconfirmed. A fresh reading is exactly the
     * clean v0.1.5 line (no reason added); an expired one keeps "배터리 미확인" and appends the localized reason, e.g.
     * " · 갱신 오래됨(5분 초과 · 마지막 성공 7분 전)" or the clock-backwards wording.
     */
    static String batteryLine(float tempC, String source, int staleKind, long staleAgeMs) {
        final String base = batteryLine(tempC, source);
        final boolean sane = !Float.isNaN(tempC) && tempC >= -40f && tempC <= 100f;
        if (sane) return base;  // a fresh value stays clean even if a caller passes a leftover reason
        final String why = batteryStaleText(staleKind, staleAgeMs);
        return why.isEmpty() ? base : base + " · " + why;
    }

    /** v0.1.3: the thermal-protection caption at 40 °C or hotter; empty string otherwise. */
    static String batteryHeatCaption(float tempC) {
        return thermalCaution(tempC) ? Lang.s("s_battery_heat_caption") : "";
    }

    /**
     * v0.1.4 (self discovery, qoqoqi 0.25 + dsk66625): the thermal auto-pause state with hysteresis. Only while the
     * user turned the toggle on: pause automatic re-votes at 40.0 °C or above, stay paused until the reading falls to
     * 38.0 °C or below, and keep the state in between (no flapping around one threshold). An unreadable reading
     * (NaN, outside -40..100 °C) never pauses — the existing behaviour stays and a bad read cannot block votes.
     * Turning the toggle off always clears the pause. Manual votes never go through this.
     */
    /**
     * v0.3.6: whether a saved per-app refresh-rate preset has to be sent again after a reboot. ColorOS keeps per-app
     * rates in memory only, so the boot key stored when the preset was applied (`appRateBoot.<pkg>`) differs from the
     * current one once the device restarted. An unknown key on either side is never shown as needing a re-apply —
     * only a real, recorded difference counts (no made-up warning, no fake green light).
     */
    static boolean presetReapplyNeeded(boolean hasPreset, String appliedBootKey, String curBootKey) {
        if (!hasPreset) return false;
        if (appliedBootKey == null || appliedBootKey.isEmpty() || curBootKey == null || curBootKey.isEmpty()) return false;
        return !appliedBootKey.equals(curBootKey);
    }

    /**
     * v0.3.8: how many saved per-app presets were applied in another boot, read in ONE pass over the preferences map
     * instead of building the whole appRates map and looking up each boot key separately every second on the main
     * thread. `all` is a SharedPreferences.getAll() map: a preset is "appRate.<pkg>" with an Integer rate id that
     * passes validPreset; its boot key is "appRateBoot.<pkg>" in the same map. An unknown or non-string key never
     * counts (same rule as presetReapplyNeeded). Null map or empty current boot key → 0.
     */
    static int presetsNeedReapply(java.util.Map<String, ?> all, String curBootKey) {
        if (all == null || curBootKey == null || curBootKey.isEmpty()) return 0;
        final String ratePrefix = "appRate.", bootPrefix = "appRateBoot.";
        int n = 0;
        for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
            final String k = e.getKey();
            if (k == null || !k.startsWith(ratePrefix) || !(e.getValue() instanceof Integer)) continue;
            final String pkg = k.substring(ratePrefix.length());
            if (!validPreset(pkg, (Integer) e.getValue())) continue;
            final Object boot = all.get(bootPrefix + pkg);
            final String applied = boot instanceof String ? (String) boot : "";
            if (presetReapplyNeeded(true, applied, curBootKey)) ++n;
        }
        return n;
    }

    /**
     * v0.3.6: the short hero status badges under the 42 sp rate — only states that are really true right now:
     * presets lost to a reboot (N), thermal auto-pause engaged, Android power saving, or a battery under the 15 %
     * automatic re-vote floor while not charging. Nothing to say is "" (no placeholder or fake green light).
     */
    static String heroBadges(int reapplyCount, boolean thermalPaused, boolean powerSave, int batteryPct, boolean charging) {
        final StringBuilder b = new StringBuilder();
        if (reapplyCount > 0) joinBadge(b, Lang.f("s_badge_reapply", reapplyCount));
        if (thermalPaused) joinBadge(b, Lang.s("s_badge_thermal"));
        if (powerSave) joinBadge(b, Lang.s("s_badge_powersave"));
        if (batteryPct >= 0 && batteryPct < BATTERY_FLOOR && !charging) joinBadge(b, Lang.f("s_badge_low_battery", batteryPct));
        return b.toString();
    }

    /** One badge after another, separated by a middle dot; an empty badge is skipped. */
    private static void joinBadge(StringBuilder b, String s) {
        if (s == null || s.isEmpty()) return;
        if (b.length() > 0) b.append(" · ");
        b.append(s);
    }

    /**
     * v0.3.9: the TalkBack text of the hero status pill — the badges themselves, the one-tap re-apply action while the
     * pill is clickable, and, while the power-saving badge is shown, the caution that the system may cap the top rate
     * at 60 Hz and automatic re-votes pause until power saving ends. "" when there is no badge.
     */
    static String heroBadgeDescription(String badges, String actionText, boolean powerSave, String caution) {
        if (badges == null || badges.isEmpty()) return "";
        final StringBuilder b = new StringBuilder(badges);
        if (actionText != null && !actionText.isEmpty()) b.append("\n").append(actionText);
        if (powerSave && caution != null && !caution.isEmpty()) b.append("\n").append(caution);
        return b.toString();
    }

    /**
     * v0.3.7: the stable base of an accordion key — an explicit lower-case key when the caller gives one, otherwise a
     * hash of the title (FNV-1a, 8 hex digits). The title itself is not stored so the key stays short and safe in
     * saved instance state; an item added or hidden elsewhere on the page never shifts this base.
     */
    static String foldBase(String explicitKey, String title) {
        if (explicitKey != null && explicitKey.matches("[a-z0-9_]{1,32}")) return explicitKey;
        final String t = title == null ? "" : title;
        int h = 0x811c9dc5;
        for (int i = 0; i < t.length(); ++i) {
            h ^= t.charAt(i);
            h *= 0x01000193;
        }
        return String.format(java.util.Locale.ROOT, "t%08x", h);
    }

    /**
     * v0.3.7: a stable accordion key: screen + base + occurrence ordinal (0 for the first accordion with that base).
     * v0.3.6 used the build order alone (MainActivity:3), so adding or hiding one accordion opened the wrong one.
     */
    static String foldKey(String screen, String base, int ordinal) {
        final String cls = screen != null && screen.matches("[A-Za-z]{1,40}") ? screen : "Screen";
        final String b = base != null && base.matches("[a-z0-9_]{1,32}|t[0-9a-f]{8}") ? base : "t00000000";
        return cls + ":" + b + ":" + Math.max(0, Math.min(999, ordinal));
    }

    /** v0.3.7: accepts the stable key form, and the old build-order form of v0.3.6 (harmless, just never matches now). */
    static boolean validFoldKey(String k) {
        return k != null && k.matches("[A-Za-z]{1,40}:(?:[a-z0-9_]{1,32}:|t[0-9a-f]{8}:)?[0-9]{1,3}");
    }

    static boolean thermalPaused(boolean enabled, boolean wasPaused, float tempC) {
        if (!enabled) return false;
        if (Float.isNaN(tempC) || tempC < -40f || tempC > 100f) return false;
        if (wasPaused) return tempC > THERMAL_RESUME_C;
        return tempC >= THERMAL_PAUSE_C;
    }

    /**
     * v0.1.4: battery temperature from a sysfs "temp" file, which is in tenths of a degree Celsius (345 = 34.5 °C).
     * Only a plain integer in -400..1000 (-40.0..100.0 °C) is accepted; anything else is NaN (unknown, never pause).
     */
    static float parseBatteryTempTenths(String raw) {
        if (raw == null) return Float.NaN;
        final String t = raw.trim();
        if (!t.matches("-?[0-9]{1,4}")) return Float.NaN;
        return tenthsToC(t);
    }

    /** A plain integer already checked for digits: tenths of a degree in -400..1000 (-40.0..100.0 °C), else NaN. */
    private static float tenthsToC(String t) {
        final int v = Integer.parseInt(t);
        if (v < -400 || v > 1000) return Float.NaN;
        return v / 10f;
    }

    /**
     * v0.1.5 (Broker fallback): battery temperature from the `dumpsys battery` output, whose `temperature: 315` line is
     * in tenths of a degree Celsius as in Android's BatteryService dump. Strict: only a line that is exactly
     * `temperature:` plus a plain integer (optional leading spaces/tabs, CR/LF allowed) in -400..1000 counts; the
     * line must appear once (two temperature lines are ambiguous and refused), decimals, signs like '+', trailing
     * text and a line cut off at the 64 KiB scan limit are refused too. Anything else is NaN (unknown, never pause).
     */
    static float parseDumpsysBatteryTemp(String out) {
        if (out == null || out.isEmpty()) return Float.NaN;
        final int limit = Math.min(out.length(), 64 * 1024);
        int found = Integer.MIN_VALUE;
        int start = 0;
        while (start < limit) {
            int end = out.indexOf('\n', start);
            if (end < 0 || end > limit) end = limit;
            // a line cut off by the 64 KiB limit is not a complete value
            final boolean complete = end < limit || out.length() <= limit;
            int a = start, e = end;
            if (e > a && out.charAt(e - 1) == '\r') --e;
            while (a < e && (out.charAt(a) == ' ' || out.charAt(a) == '\t')) ++a;
            while (e > a && (out.charAt(e - 1) == ' ' || out.charAt(e - 1) == '\t')) --e;
            if (e - a >= 12 && out.startsWith("temperature:", a)) {
                if (!complete) return Float.NaN;
                int p = a + 12;
                while (p < e && (out.charAt(p) == ' ' || out.charAt(p) == '\t')) ++p;
                int q = p;
                if (q < e && out.charAt(q) == '-') ++q;
                final int digits = q;
                while (q < e && out.charAt(q) >= '0' && out.charAt(q) <= '9') ++q;
                if (q == digits || q - digits > 4 || q != e) return Float.NaN;  // empty, 5+ digits or trailing text
                final int v = Integer.parseInt(out.substring(p, e));
                if (v < -400 || v > 1000) return Float.NaN;
                if (found != Integer.MIN_VALUE) return Float.NaN;  // two temperature lines: ambiguous
                found = v;
            }
            if (end >= limit) break;
            start = end + 1;
        }
        return found == Integer.MIN_VALUE ? Float.NaN : found / 10f;
    }

    /**
     * v0.1.4: the one thermal auto-pause line shared by the 120Hz page, Doctor row 4 and the unified report:
     * off / watching / paused / unreadable (six languages). A paused state from the broker is shown as paused even
     * when the app's own temperature read is missing.
     */
    static String thermalPauseLine(boolean enabled, boolean paused, float tempC) {
        if (!enabled) return Lang.s("s_thermal_line_off");
        if (paused) return Lang.f("s_thermal_line_paused", batteryTempText(tempC));
        if (Float.isNaN(tempC) || tempC < -40f || tempC > 100f) return Lang.s("s_thermal_line_unknown");
        return Lang.f("s_thermal_line_watch", batteryTempText(tempC));
    }

    /**
     * v0.3.0: the thermal line that also says why an expired battery reading is unconfirmed, so the 120 Hz Doctor
     * row 4 (and its row dialog), the 120 Hz page and the unified report agree with the battery line. A fresh reading
     * is exactly the clean v0.1.4 line; an expired one keeps the base sentence and appends the localized reason, e.g.
     * " · 갱신 오래됨(5분 초과 · 마지막 성공 7분 전)" or the clock-backwards wording. This is also how the reason
     * reaches row 4 even while the opt-in thermal auto-pause toggle (default OFF) is off — as long as the reading
     * expired, it is never silently dropped as a plain unconfirmed.
     */
    static String thermalPauseLine(boolean enabled, boolean paused, float tempC, int staleKind, long staleAgeMs) {
        final String base = thermalPauseLine(enabled, paused, tempC);
        final boolean sane = !Float.isNaN(tempC) && tempC >= -40f && tempC <= 100f;
        if (sane) return base;  // a fresh value stays clean even if a caller passes a leftover reason
        final String why = batteryStaleText(staleKind, staleAgeMs);
        return why.isEmpty() ? base : base + " · " + why;
    }

    static String docUnset(String v) {
        return v == null || "null".equals(v) ? Lang.s("s_doc_r5_unset") : v;
    }

    /** "touch_idle=false hw_enable=false ..." from the Doctor's four values. */
    static String docKeysSummary(Doctor d) {
        if (d == null) return "";  // v0.1.1 audit: null Doctor never throws
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < PATCH_KEYS.length; ++i) {
            if (b.length() > 0) b.append(' ');
            b.append(PATCH_KEYS[i]).append('=').append(d.patchValues[i]);
        }
        return b.toString();
    }

    /** The evidence text under one Doctor row (shared by the card and the report). */
    static String docDetailText(Doctor d, int row, String timestatsNote) {
        if (d == null || row < 0 || row >= DOC_ROWS) return "";  // v0.1.1 audit: an out-of-range row used to land on the FPS text
        switch (row) {
            case DOC_HELPER:
                if (d.helperAlive && d.rooted) return Lang.s("s_doc_r1_both");
                if (d.helperAlive) return Lang.s("s_doc_r1_helper");
                if (d.rooted) return Lang.s("s_doc_r1_root");
                if (d.state[DOC_HELPER] == DOC_UNKNOWN) return Lang.s("s_doc_r1_unknown");
                return Lang.s("s_doc_r1_none");
            case DOC_TOUCH: {
                if (d.beanEnable == null) return Lang.s("s_doc_r2_unknown");
                String s = d.beanEnable
                        ? (d.timeout > 0 && d.lowestRate > 0 ? Lang.f("s_doc_r2_on", d.timeout, d.lowestRate) : Lang.s("s_doc_r2_on_nv"))
                        : Lang.s("s_doc_r2_off");
                if (Boolean.TRUE.equals(d.adfr)) s += " · " + Lang.s("s_doc_r2_adfr");
                return s;
            }
            case DOC_CONFIG:
                if (d.state[DOC_CONFIG] == DOC_UNKNOWN) return Lang.s("s_doc_r3_unknown");
                if (!d.keysMissing.isEmpty()) return Lang.f("s_doc_r3_missing", String.join(", ", d.keysMissing));
                if (!d.keysNonBool.isEmpty()) return Lang.f("s_doc_r3_nonbool", String.join(", ", d.keysNonBool));
                if (!d.mounted) return Lang.f("s_doc_r3_unmounted", docKeysSummary(d));
                if (!d.keysAllFalse) return Lang.f("s_doc_r3_true", docKeysSummary(d));
                return Lang.s("s_doc_r3_ok");
            case DOC_ACTIVE: {
                // v0.1.4: the thermal auto-pause state (off / watching / paused / unreadable) is always part of this
                // row's evidence, so the Doctor card, its row dialog and the report agree.
                // v0.3.0: an expired battery temperature also carries its expiry reason here (row 4 and its dialog).
                final String thermal = thermalPauseLine(d.thermalPause, d.thermalPaused, d.batteryTempC,
                        d.batteryStaleKind, d.batteryStaleAgeMs);
                // v0.3.9: while Android power saving is on, row 4 says the system may cap the rate at 60 Hz and the
                // automatic re-vote is held — the same caution the hero '절전 중' badge carries for TalkBack.
                final String powerNote = d.powerSave ? " · " + Lang.s("s_doc_r4_powersave") : "";
                if (!d.activeParsed) return Lang.s("s_doc_r4_unknown") + " · " + thermal + powerNote;
                final String act = String.format(java.util.Locale.ROOT, "%.2f Hz", d.activeHz);
                final String max = String.format(java.util.Locale.ROOT, "%.0f Hz", d.maxHz);
                String s;
                if (d.state[DOC_ACTIVE] == DOC_WARN) {
                    s = Lang.f("s_doc_r4_low", act, max) + " · " + Lang.s("s_doc_r4_low_hint");
                    // v0.1.2: when the battery is hot (>= 40 °C) add the thermal-protection possibility (qoqoqi 0.24).
                    if (d.thermalHot) s += " · " + Lang.f("s_doc_r4_heat_hint", String.format(java.util.Locale.ROOT, "%.0f°C", d.batteryTempC));
                } else if (d.state[DOC_ACTIVE] == DOC_UNKNOWN) {
                    s = Lang.f("s_doc_r4_nomax", act);
                } else {
                    s = Lang.f("s_doc_r4_ok", act, max);
                }
                return s + " · " + thermal + powerNote;
            }
            case DOC_SETTINGS: {
                if (d.state[DOC_SETTINGS] == DOC_UNKNOWN) return Lang.s("s_doc_r5_unknown");
                final String vals = Lang.f("s_doc_r5_values", docUnset(d.pad), docUnset(d.peak), docUnset(d.min));
                if (d.settingsNotes.isEmpty()) return vals;
                final StringBuilder b = new StringBuilder(vals).append(" — ");
                int n = 0;
                for (String note : d.settingsNotes) {
                    if (n++ > 0) b.append(" · ");
                    b.append(Lang.s("s_doc_r5_" + note));
                }
                return b.toString();
            }
            case DOC_VOTE:
                if (d.state[DOC_VOTE] == DOC_WARN) return Lang.f("s_doc_r6_conflict", d.presets);
                if (d.voteOn) return Lang.s("s_doc_r6_ok_nopreset");
                return Lang.f("s_doc_r6_ok_off", d.presets);
            default: {
                if (!d.timestatsParsed) {
                    final String note = timestatsNote == null || timestatsNote.isEmpty() ? Lang.s("s_fps_off") : timestatsNote;
                    return Lang.f("s_doc_r7_unknown", note);
                }
                final String shown = String.format(java.util.Locale.ROOT, "%.2f fps", d.fps);
                return shown + " · " + verdictText(d.fpsVerdict, d.activeParsed ? d.activeHz : -1f, d.maxHz);
            }
        }
    }

    /**
     * v0.3.1: the six-language sentence of an engine-on-disk state (missing, damaged, failed rollback). "" for
     * ENGINE_OK or an unknown kind. `detail` is cleaned and clipped to 120 characters and appended after " · "
     * only when it holds something.
     */
    static String engineStateText(int kind, String detail) {
        final String key = kind == ENGINE_ABSENT ? "s_engine_state_missing"
                : kind == ENGINE_CORRUPT ? "s_engine_state_corrupt"
                : kind == ENGINE_ROLLBACK_FAILED ? "s_engine_state_rollback"
                : kind == ENGINE_LEFTOVER ? "s_engine_state_leftover" : "";
        if (key.isEmpty()) return "";
        final String base = Lang.s(key);
        final String d = clip(clean(detail == null ? "" : detail), 120);
        return d.isEmpty() ? base : base + " · " + d;
    }

    /** v0.3.1: the same state in Korean for the Korean diagnostics summary, whatever the UI language is. */
    static String engineStateKo(int kind, String detail) {
        final String key = kind == ENGINE_ABSENT ? "s_engine_state_missing"
                : kind == ENGINE_CORRUPT ? "s_engine_state_corrupt"
                : kind == ENGINE_ROLLBACK_FAILED ? "s_engine_state_rollback"
                : kind == ENGINE_LEFTOVER ? "s_engine_state_leftover" : "";
        if (key.isEmpty()) return "";
        final String base = Lang.raw(key, 1);
        if (base == null) return "";
        final String d = clip(clean(detail == null ? "" : detail), 120);
        return d.isEmpty() ? base : base + " (" + d + ")";
    }

    /** Everything the one-tap 120Hz status report prints, gathered by the app from its cached reads. */
    /**
     * v1.0.0 (글로벌롬 안전 확인): true when a dumpsys answer says the ColorOS VRR service cannot be found — the
     * signatures are the system's own runaway messages ("Can't find service: oplus_vrr_service", "service not found",
     * or a line naming oplus_vrr_service with "not found"). A plain empty or permission-denied answer is not proof
     * of a missing service and returns false, so the report never blames the ROM when only the helper is absent.
     */
    static boolean serviceNotFound(String s) {
        if (s == null || s.isEmpty()) return false;
        final String low = s.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("can't find service") || low.contains("cannot find service") || low.contains("service not found"))
            return true;
        return low.contains("oplus_vrr_service") && low.contains("not found");
    }

    static final class StatusIn {
        String version = "";
        Doctor doctor;
        long lastCheckAt;
        List<Snapshot> history;
        long now;
        boolean voteOn;
        String activeText = "";
        float activeHz = -1f, maxHz = -1f;
        boolean timestatsParsed;
        float fps = -1f;
        String fpsNote = "";
        boolean backoffKnown;
        int backoffStage;
        long backoffUntil;
        String revotesNote = "";  // optional auto re-vote count / rate right after
        String device = "";
        /** v0.1.3: battery temperature (°C), NaN when it could not be read. */
        float batteryTempC = Float.NaN;
        /** v0.1.4: thermal auto-pause toggle and the current paused state (from the broker, or the threshold when not connected). */
        boolean thermalPause, thermalPaused;
        /** v0.1.5: where batteryTempC came from (sysfs, dumpsys, broadcast or ""). */
        String batterySource = "";
        /** v0.2.9: why batteryTempC is unconfirmed after expiring (BATTERY_AGE_*; 0 fresh or never read). */
        int batteryStaleKind;
        /** v0.2.9: age in ms of the last good battery reading (>= 0), -1 when none is on record. */
        long batteryStaleAgeMs = -1L;
        /** v0.1.6: recent state-transition events (oldest first, at most EVENT_MAX). */
        List<Event> events;
        /** v0.2.0: the SmoothEngine number in use and the one built into the app (0 = not given, line omitted). */
        int engine, engineBuiltin;
        /** v0.3.1: honest engine-file state (ENGINE_*), its short detail and the last engine problem message. */
        int engineState;
        String engineDetail = "", engineProblem = "";
        /** v0.3.3: the last automatic engine recovery (Packs.recovered), shown in the unified report when set. */
        String engineRecovered = "";
        /** v0.2.4: the device's Build.VERSION.SDK_INT (0 = not given, the protected-window line is omitted). */
        int sdk;
        /** v0.2.5: the GPU / SoC text (empty = nothing could be read, shown as unconfirmed) and 1/0/-1 for the upstream family check. */
        String gpu = "";
        int gpuScope = -1;
        /** v0.4.1: recent settings apply history (oldest first, at most SETTING_LOG_MAX); the report lists the newest REPORT_SETLOG_MAX. */
        List<SettingChange> setLog;
        /** v0.4.2: settings read-source counters this run (app ContentResolver / shell fallback); null omits the line. */
        ReadCounts reads;
        /** v0.4.6: the persisted last update check (UpdateHistory.lastSummary: ok/failed · time — reason), "" omits. */
        String updateCheckLine = "";
        /** v0.4.8: the persisted last install result (UpdateHistory.installResultBlock), "" omits. */
        String installResultLine = "";
        /** v0.4.9: the persisted last download result (UpdateHistory.downloadResultBlock), "" omits. */
        String downloadResultLine = "";
        /** v0.5.1: the recent download history block (UpdateHistory.downloadHistoryReportBlock: up to 3 + trend), "" omits. */
        String downloadHistoryLine = "";
        /** v0.5.0: the shown check history block (UpdateHistory.reportBlock: records + summary + next action), "" omits. */
        String checkHistoryLine = "";
        /** v0.6.6 (NextStop v0.1.43 parity): waiting APK info line (UpdateHistory.pendingMetaInfoLine) — "" omits. */
        String pendingApkInfo = "";
        /** v0.6.6: waiting APK pre-install compatibility notice (UpdateHistory.pendingCompatNotice) — "" omits. */
        String pendingCompat = "";
        /** v0.6.6: storage cleanup line (UpdateStorage.spaceLine: leftovers count + decimal size) — "" omits. */
        String updateStorage = "";
        /** v1.0.0 (v0.6.7 후보 2): blocking install reason line of the waiting APK (UpdateHistory.pendingBlockReportLine) — "" omits. */
        String pendingBlock = "";
        /** v1.0.0: the ROM answered no oplus VRR service (dumpsys oplus_vrr_service empty) — the safe-guidance line is added. */
        boolean romUnsupported;
    }

    /** v0.2.5: the GPU / renderer text and the upstream verified-range comparison (no new permission). */
    /** v1.1.0: what the one-tap compatibility self-check gathers (all from cached reads; no new permission). */
    static final class CompatIn {
        String version = "", model = "", manufacturer = "", android = "", oplusRom = "", ota = "";
        String gpu = "";
        int gpuScope = -1, sdk = 0;
        float maxHz = -1f, activeHz = -1f, fps = -1f;
        String activeText = "", supported = "", fpsNote = "";
        boolean timestatsParsed;
        /** 1 = oplus_vrr_service answered, 0 = missing (global build or non-ColorOS), -1 = not checked yet. */
        int vrrService = -1;
        boolean rootChecked, rootOk, brokerAlive;
        int engineBuiltin = 0;
        String engineLabel = "", engineChoice = "6", engineMore = "0", npuNote = "";
        boolean npuSwitch;
        /** TouchIdle: 1 = off (good), 0 = on (attention), -1 = unknown. */
        int touchIdle = -1;
    }

    /**
     * v1.1.0: does this device meet upstream trial engine 8's NPU requirement (Snapdragon 8 Gen 2 / Hexagon V73 or later,
     * Android 13+)? 1 = meets it by the maker family and SDK (not verified on this device), 0 = does not meet it,
     * -1 = cannot be told. Only text facts: the GPU / SoC line and the SDK.
     */
    static int npuRequirement(String gpu, int sdk) {
        if (sdk > 0 && sdk < 33) return 0;
        final String g = clean(gpu == null ? "" : gpu).toLowerCase(java.util.Locale.ROOT);
        if (g.isEmpty()) return -1;
        if (g.contains("mali") || g.contains("mediatek") || g.contains("mtk") || g.contains("dimensity")
                || g.contains("exynos") || g.contains("xclipse") || g.contains("tensor") || g.contains("kirin")
                || g.contains("hisilicon")) return 0;
        if (g.contains("adreno")) return 1;
        return gpuScope("", g) == 1 ? 1 : gpuScope("", g) == 0 ? 0 : -1;
    }

    /** v1.1.0: the compatibility self-check as one short plain-text summary (Korean; mask before copying). */
    static String compatSummary(CompatIn in) {
        final StringBuilder b = new StringBuilder();
        if (in == null) in = new CompatIn();
        b.append(Lang.ko("SmoothOS 호환성 요약 · v")).append(clip(clean(in.version), 24)).append('\n');
        final String model = clip(clean(in.model == null ? "" : in.model), 40);
        final String maker = clip(clean(in.manufacturer == null ? "" : in.manufacturer), 32);
        b.append(Lang.ko("- 기기: ")).append(maker.isEmpty() ? "-" : maker).append(' ').append(model.isEmpty() ? Lang.ko("미확인") : model)
                .append(" · Android ").append(clip(clean(in.android == null ? "" : in.android), 24)).append(" (SDK ").append(in.sdk).append(')');
        if (in.oplusRom != null && !in.oplusRom.isEmpty()) b.append(" · oplusrom ").append(clip(clean(in.oplusRom), 40));
        if (in.ota != null && !in.ota.isEmpty()) b.append(" · ota ").append(clip(clean(in.ota), 40));
        b.append('\n');
        final String gpuShown = in.gpu == null || in.gpu.trim().isEmpty() ? Lang.ko("미확인") : clip(clean(in.gpu), 112);
        b.append("- SoC/GPU: ").append(gpuShown).append(" — ").append(in.gpuScope > 0 ? Lang.ko("상류 검증 계열(스냅드래곤/Adreno, 같은 기기라는 뜻은 아님)")
                : in.gpuScope == 0 ? Lang.ko("상류 검증 범위 밖(미검증)") : Lang.ko("계열 미확인")).append('\n');
        b.append("- Vulkan: ").append(in.gpu == null || in.gpu.trim().isEmpty() ? Lang.ko("엔진 보고 미확인") : Lang.ko("엔진 보고 있음(") + clip(clean(in.gpu), 64) + ")").append('\n');
        b.append(Lang.ko("- 화면: 최대 ")).append(in.maxHz > 0 ? String.format(java.util.Locale.ROOT, "%.1f Hz", in.maxHz) : Lang.ko("미확인"))
                .append(Lang.ko(" · 지원 ")).append(in.supported == null || in.supported.isEmpty() ? Lang.ko("미확인") : clip(clean(in.supported), 60))
                .append(Lang.ko(" · 활성 ")).append(in.activeText == null || in.activeText.isEmpty() ? Lang.ko("미확인") : clip(clean(in.activeText), 80))
                .append(Lang.ko(" · 표시 FPS ")).append(in.timestatsParsed ? String.format(java.util.Locale.ROOT, "%.2f", in.fps) : Lang.ko("미측정"));
        if (in.timestatsParsed && in.activeHz > 0) {
            final int v = fpsVerdict(in.fps, in.activeHz, in.maxHz);
            b.append(" (").append(v == FPS_MATCH ? Lang.ko("일치") : v == FPS_TOP ? Lang.ko("최대에 가까움")
                    : v == FPS_LOWER || v == FPS_LOW ? Lang.ko("낮음(TouchIdle SW 강등 의심)") : v == FPS_DIFF ? Lang.ko("활성 모드와 다름") : Lang.ko("미확인")).append(')');
        }
        b.append('\n');
        b.append(Lang.ko("- VRR 서비스(oplus_vrr_service): ")).append(in.vrrService == 1 ? Lang.ko("있음") : in.vrrService == 0
                ? Lang.ko("없음(글로벌롬 등 — 120Hz 제어 비활성, 보간·읽기 진단만)") : Lang.ko("미확인(진단 전)")).append('\n');
        b.append(Lang.ko("- 임시 루팅(su): ")).append(!in.rootChecked ? Lang.ko("미확인") : in.rootOk ? Lang.ko("확인됨(TouchIdle 해제 가능)") : Lang.ko("없음(비루팅)"))
                .append(Lang.ko(" · ADB 도우미: ")).append(in.brokerAlive ? Lang.ko("연결됨") : Lang.ko("끊김")).append(Lang.ko(" · Shizuku: 미사용(직접 ADB 연결)")).append('\n');
        b.append(Lang.ko("- 보호 창(비밀 모드·은행 앱): ")).append(in.sdk >= 34 ? Lang.ko("지원(Android 14+)") : Lang.ko("미지원(Android 12·13)")).append('\n');
        b.append("- TouchIdle: ").append(in.touchIdle == 1 ? Lang.ko("꺼짐(mEnable=false)") : in.touchIdle == 0 ? Lang.ko("켜짐(mEnable=true — 주의)") : Lang.ko("미확인")).append('\n');
        final String pick = "7".equals(in.engineChoice) ? Lang.ko("7 · 시험(목표 프레임)") : "8".equals(in.engineChoice) ? Lang.ko("8 · 시험(NPU 보간)") : Lang.ko("6 · 안정");
        final String target = "60".equals(in.engineMore) ? Lang.ko("60fps로 채우기") : "1".equals(in.engineMore) ? Lang.ko("120fps로 채우기") : Lang.ko("두 배로");
        final String label = in.engineLabel == null || in.engineLabel.isEmpty() ? "SmoothEngine " + in.engineBuiltin : clip(clean(in.engineLabel), 40);
        b.append(Lang.ko("- 엔진: 내장 SmoothEngine ")).append(in.engineBuiltin).append(Lang.ko(" · 사용 중 ")).append(label).append(Lang.ko(" · 선택 ")).append(pick)
                .append(Lang.ko(" · 목표 ")).append(target).append(Lang.ko(" · NPU 스위치 ")).append(in.npuSwitch ? Lang.ko("켜짐") : Lang.ko("꺼짐")).append('\n');
        final int req = npuRequirement(in.gpu, in.sdk);
        b.append(Lang.ko("- NPU 보간(엔진 8) 요건: 스냅드래곤 8 Gen 2 이상(Hexagon V73+)·Android 13+ → 이 기기: "))
                .append(req == 1 ? Lang.ko("요건 충족 추정(실기기 미검증)") : req == 0 ? Lang.ko("요건 미달(미지원)") : Lang.ko("판정 불가(SoC 미확인)")).append('\n');
        final String note = in.npuNote == null ? "" : in.npuNote;
        final int bar = note.indexOf('|');
        final String noteKo = bar > 0 ? note.substring(0, bar) : note;
        if (noteKo.startsWith("!")) b.append(Lang.ko("- NPU 상태(주의): ")).append(clip(clean(noteKo.substring(1)), 160)).append('\n');
        else if (!noteKo.isEmpty()) b.append(Lang.ko("- NPU 상태: ")).append(clip(clean(noteKo), 160)).append('\n');
        if ("7".equals(in.engineChoice) || "8".equals(in.engineChoice))
            b.append(Lang.ko("- 시험 엔진 주의: 상류 시험판(실제 게임·장기 사용 검증 부족). 이상하면 실험실의 엔진을 6 · 안정으로 되돌리거나 [실험 기능 모두 끄기]를 누르세요.\n"));
        return b.toString();
    }

    static final class GpuInfo {
        /** "Adreno (TM) 830 · SoC Qualcomm SM8750" (cleaned and short); "" when nothing was readable. */
        String display = "";
        /** 1 = Snapdragon/Adreno family (upstream's four tested devices' maker family), 0 = outside it, -1 = unknown. */
        int scope = -1;
    }

    /**
     * v0.2.5: the GPU / renderer name and the upstream verified-range comparison, from what the app can read without
     * any permission: the engine's Vulkan line ("GPU: &lt;name&gt;, Vulkan ...", reused from the broker), the light
     * EGL GL_RENDERER read when that is not there, and Build.SOC_MANUFACTURER / SOC_MODEL (API 31). Any missing or
     * malformed value is ignored; everything unreadable gives an empty display and scope -1 (shown as unconfirmed).
     */
    static GpuInfo gpuInfo(String engineLine, String eglRenderer, String socManufacturer, String socModel) {
        final GpuInfo g = new GpuInfo();
        String name = "";
        if (engineLine != null) {
            final String line = clean(engineLine);
            if (line.startsWith("GPU:")) {
                String rest = line.substring(4).trim();
                final int at = rest.indexOf(", Vulkan ");
                if (at >= 0) rest = rest.substring(0, at);
                name = clip(clean(rest), 64);
                if (name.equalsIgnoreCase("unknown")) name = "";  // v0.2.6 audit: a literal "unknown" is no reading (EGL may still answer)
            }
        }
        if (name.isEmpty() && eglRenderer != null) {
            name = clip(clean(eglRenderer), 64);
            if (name.equalsIgnoreCase("unknown")) name = "";
        }
        // v0.2.6 audit: "Unknown" is Build.SOC_MANUFACTURER / SOC_MODEL's own default. They are dropped part by part,
        // so a missing maker no longer shows "SoC Unknown SM8750" (nor a missing model "SoC Qualcomm Unknown").
        String maker = clean(socManufacturer == null ? "" : socManufacturer);
        String model = clean(socModel == null ? "" : socModel);
        if (maker.equalsIgnoreCase("unknown")) maker = "";
        if (model.equalsIgnoreCase("unknown")) model = "";
        String soc = clip((maker + " " + model).trim(), 48);
        if (!name.isEmpty() && !soc.isEmpty()) g.display = clip(name + " · SoC " + soc, 112);
        else if (!name.isEmpty()) g.display = name;
        else if (!soc.isEmpty()) g.display = "SoC " + soc;
        g.scope = gpuScope(name, soc);
        return g;
    }

    /**
     * Whether a GPU (or, when the GPU name is unreadable, its SoC) is in the maker family upstream tested (the four
     * Snapdragon/Adreno devices of v0.25). 1 = that family (not the same device), 0 = outside it, -1 = unknown.
     */
    static int gpuScope(String gpu, String soc) {
        final String g = (gpu == null ? "" : gpu).trim().toLowerCase(java.util.Locale.ROOT);
        final String s = (soc == null ? "" : soc).trim().toLowerCase(java.util.Locale.ROOT);
        if (!g.isEmpty() && !g.equals("unknown")) return g.contains("adreno") ? 1 : 0;
        if (s.isEmpty() || s.equals("unknown") || s.equals("unknown unknown")) return -1;
        // v0.2.6 audit: Qualcomm's own ro.soc.manufacturer often reads QTI (or qcom), and a bare Snapdragon model
        // number (SM8650, SDM845, MSM8998, APQ..., QCS...) is Qualcomm too. v0.2.5 only knew qualcomm/snapdragon, so
        // such a device was told it was "outside the tested range".
        if (s.contains("qualcomm") || s.contains("snapdragon") || s.contains("qti") || s.contains("qcom")
                || s.matches(".*\\b(?:sm|sdm|msm|apq|qcs)[0-9]{3,4}.*")) return 1;
        // v0.2.6 audit: only a maker or model we can place outside Qualcomm may be called "outside the range"; a bare
        // unrecognised model is not proof of another maker, so it stays unconfirmed (-1).
        if (s.contains("mediatek") || s.contains("mtk") || s.contains("dimensity") || s.matches(".*\\bmt[0-9]{3,4}\\b.*")
                || s.contains("samsung") || s.contains("exynos") || s.contains("google") || s.contains("tensor")
                || s.contains("kirin") || s.contains("hisilicon") || s.contains("unisoc") || s.contains("spreadtrum")
                || s.contains("apple") || s.contains("intel") || s.contains("nvidia") || s.contains("rockchip")
                || s.contains("amlogic") || s.contains("broadcom")) return 0;
        return -1;
    }

    /**
     * v0.2.6: the one-line GPU status for the Picture and latency card (six languages): the cached GPU / SoC text and
     * how it compares with upstream's tested range, ending with the tip to use Reduced size at about 90 % GPU load.
     * Pure text: it only reads what {@link ColorOs#gpuSnapshot()} cached (never probes EGL on the main thread).
     */
    static String gpuLine(String display, int scope) {
        final String shown = display == null || display.trim().isEmpty() ? Lang.s("s_doc_state_unknown") : clip(clean(display), 112);
        return Lang.f(scope > 0 ? "s_gpu_line_in" : scope == 0 ? "s_gpu_line_out" : "s_gpu_line_unknown", shown);
    }

    /**
     * One plain-text 120Hz status report: Doctor 7 rows, last check time, up to 5 recent state changes,
     * the vote / active mode / timestats FPS / re-vote back-off status, and the device environment (no
     * sensitive identifiers). The caller must pass the result through {@link #mask(String)} before copying.
     */
    static String stateReport(StatusIn in) {
        final StringBuilder b = new StringBuilder();
        if (in == null) in = new StatusIn();
        b.append(Lang.f("s_report_title", clip(clean(in.version), 24))).append('\n');
        if (in.engineBuiltin > 0)
            b.append(Lang.f("s_report_engine", in.engine > 0 ? in.engine : in.engineBuiltin, in.engineBuiltin)).append('\n');
        // v0.3.1: engine.dll missing / damaged / rollback failed is never hidden as a quiet success in the report.
        if (in.engineState != ENGINE_OK) {
            final String es = engineStateText(in.engineState, in.engineDetail);
            if (!es.isEmpty()) b.append(Lang.f("s_report_engine_state", es)).append('\n');
        }
        // v0.3.3: an automatic engine recovery (Packs.recovered) is stated in the unified report too.
        if (in.engineRecovered != null && !in.engineRecovered.isEmpty())
            b.append(Lang.f("s_report_engine_recovered", clip(clean(in.engineRecovered), 200))).append('\n');
        if (in.engineProblem != null && !in.engineProblem.isEmpty())
            b.append(Lang.f("s_report_engine_problem", clip(clean(in.engineProblem), 200))).append('\n');
        if (in.device != null && !in.device.isEmpty())
            b.append(Lang.f("s_report_env", clip(clean(in.device), 160))).append('\n');
        // v0.2.5: GPU / renderer and how it compares with upstream's verified range (Snapdragon/Adreno, four devices).
        // Any read failure stays quietly unconfirmed; no new permission and nothing here is a device identifier.
        // v0.2.6 audit: 96 cut the SoC part off a name+SoC display (GpuInfo caps it at 112); the same 112 is used here now.
        final String gpuShown = in.gpu == null || in.gpu.trim().isEmpty() ? Lang.s("s_doc_state_unknown") : clip(clean(in.gpu), 112);
        b.append(Lang.f(in.gpuScope > 0 ? "s_report_gpu_in" : in.gpuScope == 0 ? "s_report_gpu_out" : "s_report_gpu_unknown", gpuShown)).append('\n');
        // v0.2.4: the honest protected-window limit by Android version (the same principle as s_guard_note in the
        // picture settings): Android 12/13 (API 31-33) cannot detect capture-blocked windows; Android 14+ pauses.
        if (in.sdk > 0) b.append(Lang.s(in.sdk < 34 ? "s_guard_limit" : "s_guard_support")).append('\n');
        // v0.4.2: where the settings values in this run came from — the app ContentResolver or the adb-shell
        // settings get fallback (and how often the fallback worked or failed), stated honestly as counters.
        if (in.reads != null)
            b.append(settingReadSummary(in.reads.app, in.reads.shellOk, in.reads.shellFail, in.reads.skipped)).append('\n');
        // v0.4.6: the persisted last update check (last_check / last_ok / last_error) as one honest line too — the
        // check state used to live only in the process and vanished from the report after a restart.
        b.append(Lang.f("s_report_update_check", in.updateCheckLine == null || in.updateCheckLine.trim().isEmpty()
                ? Lang.s("s_report_update_none") : clip(clean(in.updateCheckLine), 200))).append('\n');
        // v0.6.6 (NextStop v0.1.43 parity): the waiting APK's own info · pre-install compatibility notice · storage
        // cleanup line — each omitted when empty (no waiting APK / no notice / nothing to clean). All three values are
        // already localized one-line strings; clean · clip keeps them a single bounded line like every report line.
        if (in.pendingApkInfo != null && !in.pendingApkInfo.trim().isEmpty())
            b.append(clip(clean(in.pendingApkInfo), 200)).append('\n');
        if (in.pendingCompat != null && !in.pendingCompat.trim().isEmpty())
            b.append(Lang.f("s_report_pending_notice", clip(clean(in.pendingCompat), 200))).append('\n');
        if (in.updateStorage != null && !in.updateStorage.trim().isEmpty())
            b.append(clip(clean(in.updateStorage), 200)).append('\n');
        // v1.0.0 (v0.6.7 후보 2): the blocking install reason of the waiting APK (InstallCheck signer / downgrade /
        // package) — already a localized one-line sentence; clean · clip keeps it one bounded line like the rest.
        if (in.pendingBlock != null && !in.pendingBlock.trim().isEmpty())
            b.append(clip(clean(in.pendingBlock), 200)).append('\n');
        // v1.0.0: a ROM whose oplus VRR service did not answer (e.g. a global build or a non-ColorOS ROM) gets the
        // honest guidance line — the vote and TouchIdle unlock cannot work there, the rest stays safe.
        if (in.romUnsupported) b.append(Lang.s("s_report_rom_unsupported")).append('\n');
        // v0.5.0: the check history (up to five records, summary, next action) is part of the unified report so the
        // update card's [진단 복사]/[진단 공유] carries the check records, the download result and the install result
        // together. UpdateHistory.reportBlock already cleans and clips every line; blank means nothing to add.
        if (in.checkHistoryLine != null && !in.checkHistoryLine.trim().isEmpty()) {
            for (String line : in.checkHistoryLine.split("\n", -1)) {
                final String safe = clip(clean(line), 200);
                if (!safe.isEmpty()) b.append(safe).append('\n');
            }
        }
        // v0.4.8: the last PackageInstaller result (success / canceled / refused / failed reason) is diagnostics state
        // too: [기록 비우기] clears only check_history, so the report keeps this line even after a reset.
        if (in.installResultLine != null && !in.installResultLine.trim().isEmpty())
            b.append(Lang.f("s_report_install_result", clip(clean(in.installResultLine), 200))).append('\n');
        // v0.4.9: the last download result (ok / failed with the classified six-language reason) is printed too —
        // the card, the diagnostic report and this unified report show the same UpdateHistory.downloadResultBlock line.
        // v0.5.1: the recent download history (up to 3 records + the 403/429 trend line) replaces the single line when
        // present; every line is cleaned and clipped to 200 chars here as well.
        if (in.downloadHistoryLine != null && !in.downloadHistoryLine.trim().isEmpty()) {
            for (String line : in.downloadHistoryLine.split("\n", -1)) {
                final String safe = clip(clean(line), 200);
                if (!safe.isEmpty()) b.append(safe).append('\n');
            }
        } else if (in.downloadResultLine != null && !in.downloadResultLine.trim().isEmpty())
            b.append(Lang.f("s_report_download_result", clip(clean(in.downloadResultLine), 200))).append('\n');
        final long last = in.lastCheckAt;
        b.append(last <= 0 ? Lang.s("s_doc_last_never") : Lang.f("s_doc_last_check", time(last)))
                .append(checkStale(last, in.now) ? " · " + Lang.s("s_doc_recheck") : "").append('\n');
        final Doctor d = in.doctor;
        if (d != null) {
            final int[] n = docCounts(d);
            b.append('\n').append(Lang.s("s_doc_title")).append(" — ").append(Lang.f("s_doc_counts", n[0], n[1], n[2])).append('\n');
            b.append(Lang.f("s_doc_first", docFirstText(d))).append('\n');
            for (int i = 0; i < DOC_ROWS; ++i)
                b.append('[').append(docStateText(d.state[i])).append("] ").append(Lang.s("s_doc_r" + (i + 1)))
                        .append(" — ").append(docDetailText(d, i, in.fpsNote)).append('\n');
        }
        b.append('\n').append(Lang.f("s_report_changes", REPORT_CHANGES_MAX)).append('\n');
        final List<Change> changes = recentChanges(in.history, REPORT_CHANGES_MAX);
        if (changes.isEmpty()) b.append(Lang.s("s_report_changes_none")).append('\n');
        else for (Change c : changes) b.append("- ").append(changeText(c)).append('\n');
        // v0.1.6: recent state-transition event timeline (vote / auto re-vote / thermal pause-resume / active mode / reboot).
        // The caller masks the whole report with Vrr.mask before copying or sharing, and the lines themselves only
        // carry a whitelisted kind, a numeric detail and the time.
        b.append('\n').append(Lang.f("s_report_events", EVENT_MAX)).append('\n');
        final String evText = eventsText(in.events, EVENT_MAX);
        if (evText.isEmpty()) b.append(Lang.s("s_events_none")).append('\n');
        else b.append(evText).append('\n');
        // v0.4.1: the newest settings applies from the history — time, op, key, value written and result as recorded
        // (failed writes keep their reason); the same honest lines the settings fold shows, never a guessed outcome.
        b.append('\n').append(Lang.f("s_report_setlog", REPORT_SETLOG_MAX)).append('\n');
        final String slText = settingChangesText(in.setLog, REPORT_SETLOG_MAX);
        if (slText.isEmpty()) b.append(Lang.s("s_setlog_none")).append('\n');
        else b.append(slText).append('\n');
        b.append('\n').append(Lang.s("s_report_status")).append('\n');
        b.append(Lang.f("s_report_vote", Lang.s(in.voteOn ? "s_on" : "s_off"))).append('\n');
        b.append(Lang.f("s_report_active", in.activeText == null || in.activeText.trim().isEmpty() ? Lang.s("s_unknown") : clip(clean(in.activeText), 120))).append('\n');
        // v0.2.9: an expired reading also says why ("갱신 오래됨(5분 초과 …)"); a fresh value stays the clean line.
        b.append(batteryLine(in.batteryTempC, in.batterySource, in.batteryStaleKind, in.batteryStaleAgeMs)).append('\n');
        final String batteryHeat = batteryHeatCaption(in.batteryTempC);
        if (!batteryHeat.isEmpty()) b.append(batteryHeat).append('\n');
        // v0.1.4: thermal auto-pause state line (off / watching / paused / unreadable), always present for consistency.
        // v0.3.0: an expired reading says why here too, matching the battery line and Doctor row 4.
        b.append(thermalPauseLine(in.thermalPause, in.thermalPaused, in.batteryTempC,
                in.batteryStaleKind, in.batteryStaleAgeMs)).append('\n');
        final String fps;
        if (in.timestatsParsed && !Float.isNaN(in.fps) && in.fps > 0f && in.fps <= 1000f) {
            fps = String.format(java.util.Locale.ROOT, "%.2f fps", in.fps) + " · "
                    + verdictText(fpsVerdict(in.fps, in.activeHz, in.maxHz), in.activeHz, in.maxHz);
        } else {
            fps = Lang.s("s_unknown") + (in.fpsNote == null || in.fpsNote.trim().isEmpty() ? "" : " (" + clip(clean(in.fpsNote), 120) + ")");
        }
        b.append(Lang.f("s_report_fps", fps)).append('\n');
        b.append(Lang.f("s_report_backoff", backoffText(in.backoffKnown, in.backoffStage, in.backoffUntil, in.now))).append('\n');
        if (in.revotesNote != null && !in.revotesNote.isEmpty()) b.append(clip(clean(in.revotesNote), 200)).append('\n');
        return b.toString();
    }

    // ------------------------------------------------------------------ below-top rate hint (v0.0.8 self discovery)

    /** A settings Hz string as a whole number 0..165, or -1 when unreadable (e.g. "null", "?", decimals). */
    static int hzValue(String s) {
        if (s == null) return -1;
        final String t = s.trim();
        if (!t.matches("(0|[1-9][0-9]{0,2})")) return -1;
        final int v = Integer.parseInt(t);
        return v <= 165 ? v : -1;
    }

    /**
     * Kangmori/Hz120Switch (ColorOS 16/17): a level below the panel maximum (e.g. 90 Hz on a 120 Hz panel) is not
     * held by the peak/min settings keys alone because vendor secondary pages override them; the per-app
     * oplusscreenmode 12 request is the path that works there. True when peak or min asks for such a below-top cap.
     */
    static boolean belowTopSetting(int peak, int min, float maxHz) {
        if (Float.isNaN(maxHz) || maxHz < 90f || maxHz > 1000f) return false;
        // v0.2.7 audit: peak = min = 1 is ColorOS's special "top rate" request (the specialOne branch of
        // evaluateDoctor), not a below-top cap. It used to trip the below-top notice on the 120Hz page whenever the
        // peak-one strategy was on.
        if (peak == 1 && min == 1) return false;
        final float top = maxHz * 0.9f;
        return (peak > 0 && peak < top) || (min > 0 && min < top);
    }

    // ------------------------------------------------------------------ automatic re-vote rule

    /**
     * Whether to send the 120 Hz vote again now. A drop below 75% of the panel's maximum (120 on OPD2515),
     * with the screen on and interpolation running, invites a vote after the cooldown. Battery below 15%
     * (while not charging) and more than VOTES_PER_WINDOW votes in VOTE_WINDOW_MS hold it back.
     * v0.1.0: the broker first checks {@link RevoteBackoff#waiting(long)} so clustered re-votes back off
     * 1 → 2 → 4 → 8 minutes instead of flapping.
     */
    static boolean shouldRevote(boolean autoRevote, boolean running, boolean screenOn,
                                float currentHz, float maxHz, int batteryPct, boolean charging,
                                long nowMs, long lastVoteAt, long windowStart, int votesInWindow, int cooldownSec) {
        return shouldRevote(autoRevote, running, screenOn, currentHz, maxHz, batteryPct, charging, nowMs,
                lastVoteAt, windowStart, votesInWindow, cooldownSec, false, false);
    }

    /**
     * v0.1.4: as above, and an active thermal auto-pause ({@link #thermalPaused}) holds every automatic re-vote.
     * Only the automatic path passes through here; manual votes go straight to the vote and are never gated.
     */
    static boolean shouldRevote(boolean autoRevote, boolean running, boolean screenOn,
                                float currentHz, float maxHz, int batteryPct, boolean charging,
                                long nowMs, long lastVoteAt, long windowStart, int votesInWindow, int cooldownSec,
                                boolean thermalPaused) {
        return shouldRevote(autoRevote, running, screenOn, currentHz, maxHz, batteryPct, charging, nowMs,
                lastVoteAt, windowStart, votesInWindow, cooldownSec, thermalPaused, false);
    }

    /**
     * v0.3.9 (v0.3.8 candidate ①): as above, and Android power saving ({@code PowerManager.isPowerSaveMode()} /
     * {@code settings get global low_power}, no permission) holds every automatic re-vote while it is on. The
     * decision itself is stateless: as soon as the caller reads power saving off again, the next eligible tick
     * revotes on its own — no separate resume step is needed. Manual votes are never gated.
     */
    static boolean shouldRevote(boolean autoRevote, boolean running, boolean screenOn,
                                float currentHz, float maxHz, int batteryPct, boolean charging,
                                long nowMs, long lastVoteAt, long windowStart, int votesInWindow, int cooldownSec,
                                boolean thermalPaused, boolean powerSave) {
        if (thermalPaused || powerSave) return false;
        if (!autoRevote || !running || !screenOn) return false;
        // v0.1.2 audit: NaN compares false against every bound and used to pass straight through to a vote.
        if (Float.isNaN(maxHz) || Float.isNaN(currentHz) || maxHz < 90f || currentHz <= 0f) return false;
        if (currentHz >= maxHz * 0.75f) return false;
        if (batteryPct >= 0 && batteryPct < BATTERY_FLOOR && !charging) return false;
        final int cool = Math.max(5, Math.min(600, cooldownSec));
        final long coolMs = cool * 1000L;
        // v0.0.6 audit: a clock that moved back (NTP, the user changing the time) must not hold the vote back for good:
        // only a vote that is really older than the cooldown is in cooldown, and a saved window in the future is a fresh one.
        if (lastVoteAt > 0 && nowMs >= lastVoteAt && nowMs - lastVoteAt < coolMs) return false;
        if (windowStart <= 0 || nowMs < windowStart || nowMs - windowStart > VOTE_WINDOW_MS) return true; // a fresh window
        return votesInWindow < VOTES_PER_WINDOW;
    }

    // ------------------------------------------------------------------ v0.3.9: power saving, strict links, clean notes

    static final int LOWPOWER_UNKNOWN = -1, LOWPOWER_OFF = 0, LOWPOWER_ON = 1;

    /**
     * v0.3.9: classifies the output of {@code settings get global low_power}, which is the setting behind
     * PowerManager.isPowerSaveMode(). "1" is on, "0" is off; "" / "null" / anything else is unknown and never
     * pauses a re-vote (the same fail-open rule as an unreadable battery temperature).
     */
    static int parseLowPower(String out) {
        if (out == null) return LOWPOWER_UNKNOWN;
        final String s = out.trim();
        if ("1".equals(s)) return LOWPOWER_ON;
        if ("0".equals(s)) return LOWPOWER_OFF;
        return LOWPOWER_UNKNOWN;
    }

    /**
     * v0.4.0 (v0.3.9 candidate ①): the fallback read for power saving when `settings get global low_power` cannot be
     * read (blocked, empty, "null", a ROM that hides it). `dumpsys power` prints PowerManagerService's
     * mLowPowerModeEnabled=true/false line (also accepted: =1 / =0 and a ':' separator). The first such line wins;
     * output without it, empty output, or a huge dump (only the first 256 KiB is read) is unknown, which never
     * pauses a re-vote — the same fail-open rule as before.
     */
    static int parseDumpsysPower(String out) {
        if (out == null || out.isEmpty()) return LOWPOWER_UNKNOWN;
        final String text = out.length() > 256 * 1024 ? out.substring(0, 256 * 1024) : out;
        final java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?m)^" + HWS + "*mLowPowerModeEnabled" + HWS + "*[=:]" + HWS + "*(true|false|1|0)(?![A-Za-z0-9_])")
                .matcher(text);
        if (!m.find()) return LOWPOWER_UNKNOWN;
        final String v = m.group(1);
        return "true".equals(v) || "1".equals(v) ? LOWPOWER_ON : LOWPOWER_OFF;
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5), tightened in v0.4.4 (PadCTS v1.3.3 / PadFont
     * v1.3.2 / PayCal v0.4.8 parity): a download URL we are willing to fetch — https only, on GitHub's own release
     * hosts EXACTLY: github.com under this repository's /WaraGe/SmoothOS/releases/download/ path, api.github.com
     * under /repos/WaraGe/SmoothOS/..., or the two hosts GitHub redirects release assets to
     * (objects.githubusercontent.com and release-assets.githubusercontent.com). The old *.githubusercontent.com
     * suffix also admitted raw / user-images / gist hosts, which a release asset never comes from. No userinfo,
     * only the default https port, no backslash, no control or space characters, at most DOWNLOAD_URL_MAX
     * characters (v0.4.2: the real GitHub redirect URL with its signed query is about 950 characters), and the
     * path must stay literal (hasSafePath — no dot segment, %2e%2e or unsafe character). The signed query string
     * on a githubusercontent redirect is not part of the path and stays allowed.
     * Anything else (another scheme, host, port, credentials or path) is null.
     */
    /**
     * v0.4.5: the release tag of an engine asset ("engine-3", "engine-ayn-5"): "engine-", an optional lowercase
     * edition and 1..3 digits. Anything else (uppercase, punctuation, a bare "engine-", 4+ digits) is false.
     */
    static boolean engineReleaseTag(String tag) {
        if (tag == null || !tag.startsWith("engine-")) return false;
        final String rest = tag.substring("engine-".length());
        final int dash = rest.indexOf('-');
        final String num;
        if (dash >= 0) {
            final String ed = rest.substring(0, dash);
            if (ed.isEmpty() || ed.length() > 8) return false;
            for (int i = 0; i < ed.length(); ++i) {
                final char c = ed.charAt(i);
                if (c < 'a' || c > 'z') return false;
            }
            num = rest.substring(dash + 1);
        } else {
            num = rest;
        }
        if (num.isEmpty() || num.length() > 3) return false;
        for (int i = 0; i < num.length(); ++i) {
            final char c = num.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /**
     * v0.4.5: the github.com release-download path after /WaraGe/SmoothOS/releases/download/ must be exactly
     * `tag/asset` for one of this project's own release assets: `v&lt;ver&gt;/SmoothOS-&lt;ver&gt;.apk`, `.apk.sha256` or
     * `.sha256` (ver = 1..4 dot-separated numbers of 1..4 digits, the same as a release tag), or
     * `engine-N/frame-interpolation.dll` (or `.dll.sha256`). Any other tag, asset name, version mismatch or extra
     * path segment is false — the old prefix-only check admitted any file of this repository's releases.
     */
    static boolean releaseDownloadPath(String path) {
        final String prefix = "/WaraGe/SmoothOS/releases/download/";
        if (path == null || !path.startsWith(prefix)) return false;
        final String rest = path.substring(prefix.length());
        final int slash = rest.indexOf('/');
        if (slash <= 0 || slash == rest.length() - 1 || rest.indexOf('/', slash + 1) >= 0) return false;
        final String tag = rest.substring(0, slash), asset = rest.substring(slash + 1);
        final String ver = News.releaseTag(tag);  // v0.4.8: one canonical lowercase v<version> tag rule (PadCTS v1.3.8)
        if (ver != null) {
            return asset.equals("SmoothOS-" + ver + ".apk") || asset.equals("SmoothOS-" + ver + ".apk.sha256")
                    || asset.equals("SmoothOS-" + ver + ".sha256");
        }
        return engineReleaseTag(tag) && (asset.equals("frame-interpolation.dll") || asset.equals("frame-interpolation.dll.sha256"));
    }

    static String downloadUrl(Object raw) {
        if (!(raw instanceof String)) return null;
        final String s = (String) raw;
        if (!s.startsWith("https://") || s.length() > DOWNLOAD_URL_MAX) return null;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7f || c == '\\') return null;  // spaces, controls, backslash (URL parser tricks)
        }
        try {
            final java.net.URI u = new java.net.URI(s);
            final String host = u.getHost();
            if (host == null || u.getUserInfo() != null) return null;
            final int port = u.getPort();
            if (port != -1 && port != 443) return null;  // v0.0.7 audit: only the default https port
            final String h = host.toLowerCase(java.util.Locale.ROOT);
            if (h.endsWith(".")) return null;  // "github.com." is not GitHub
            final String path = u.getRawPath();
            if (!hasSafePath(path)) return null;
            if (h.equals("github.com")) return releaseDownloadPath(path) ? s : null;  // v0.4.5: tag/asset bound
            if (h.equals("api.github.com")) {
                // v0.4.6 (PadRemote v0.1.24 cross-patch): only this repository's releases endpoints (releases,
                // releases/latest, releases/assets/<id>) are update downloads — issues / pulls / the bare
                // repository root under /repos/WaraGe/SmoothOS are not.
                final String repo = "/repos/WaraGe/SmoothOS";
                final boolean own = path.equals(repo) || path.startsWith(repo + "/");
                final boolean releases = path.equals(repo + "/releases") || path.startsWith(repo + "/releases/");
                return own && releases ? s : null;
            }
            return h.equals("objects.githubusercontent.com") || h.equals("release-assets.githubusercontent.com") ? s : null;
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    /**
     * v0.4.4: true only for an https github.com page under this repository's /WaraGe/SmoothOS/releases/ path —
     * exact host, no port, credentials, query, fragment, backslash or at-sign, at most 300 characters, and a
     * literal path (hasSafePath: a dot segment such as /releases/../../Other/Repo is refused).
     */
    static boolean isAllowedReleasePageUrl(String url) {
        if (url == null || url.length() > 300 || !url.startsWith("https://github.com/")) return false;
        if (url.indexOf('?') >= 0 || url.indexOf('#') >= 0) return false;
        for (int i = 0; i < url.length(); ++i) {
            final char c = url.charAt(i);
            if (c <= 0x20 || c == 0x7f || c == '\\' || c == '@') return false;
        }
        try {
            final java.net.URI u = new java.net.URI(url);
            if (u.getHost() == null || !"github.com".equals(u.getHost().toLowerCase(java.util.Locale.ROOT))) return false;
            if (u.getUserInfo() != null || u.getPort() != -1) return false;
            final String path = u.getRawPath();
            return hasSafePath(path) && path.regionMatches(true, 0, "/WaraGe/SmoothOS/releases/", 0, "/WaraGe/SmoothOS/releases/".length());
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5), hardened in v0.4.4: the GitHub release web page
     * from the API's html_url. Only a URL that passes {@link #isAllowedReleasePageUrl} (https github.com, exact
     * host, no port/credentials/query/fragment/backslash, this repository's /WaraGe/SmoothOS/releases/ path, safe
     * literal path) is kept; anything else (another host such as github.com.evil.test, another repository, a dot
     * segment, a non-string) falls back to the repository's own release URL.
     */
    static String releasePageUrl(String raw, String tag) {
        final String fallback = "https://github.com/WaraGe/SmoothOS/releases/" + (tag != null && tag.matches("[0-9]+(\\.[0-9]+){1,3}") ? "tag/v" + tag : "");
        if (raw instanceof String && isAllowedReleasePageUrl((String) raw)) return (String) raw;
        return fallback;
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5): release notes are remote text shown in the update
     * dialog. Removes ANSI/VT escape sequences (to a fixed point), C0/C1 controls (except newline), every Unicode
     * FORMAT character (bidi overrides/isolates, zero-width spaces and joiners, BOM), unpaired surrogates, folds
     * tab/CR/Unicode spaces to a single space, collapses space runs, caps blank lines and clips to `max` characters
     * without splitting a surrogate pair. Never null.
     */
    static String sanitizeReleaseNotes(String raw, int max) {
        if (raw == null) return "";
        String s = raw;
        String prev;
        int guard = 0;
        do {
            prev = s;
            s = stripEscapes(s);
            if (++guard > 8) break;
        } while (!s.equals(prev));
        final StringBuilder out = new StringBuilder(Math.min(s.length(), 8192));
        boolean pendingSpace = false;
        int newlines = 0;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c == '\n') {
                if (out.length() == 0) continue;
                pendingSpace = false;
                if (newlines < 2) out.append('\n');
                ++newlines;
                continue;
            }
            if (c == ' ' || c == '\t' || c == '\r' || c == '\u00a0' || c == '\u3000' || c == '\u2028' || c == '\u2029') {
                if (out.length() > 0 && newlines == 0) pendingSpace = true;
                continue;
            }
            if (c < 0x20 || c == 0x7f || (c >= 0x80 && c <= 0x9f)) continue;
            if (Character.getType(c) == Character.FORMAT) continue;
            if (Character.isSurrogate(c)) {
                if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                    if (pendingSpace) {
                        out.append(' ');
                        pendingSpace = false;
                    }
                    newlines = 0;
                    out.append(c).append(s.charAt(++i));
                }
                continue;
            }
            if (pendingSpace) {
                out.append(' ');
                pendingSpace = false;
            }
            newlines = 0;
            out.append(c);
        }
        int end = out.length();
        while (end > 0 && (out.charAt(end - 1) == ' ' || out.charAt(end - 1) == '\n')) --end;
        final String clean = out.toString().substring(0, end);
        return max > 0 && clean.length() > max ? clip(clean, max) : clean;
    }

    /** Removes ESC-introduced sequences (CSI, OSC, two-char escapes) in one pass. */
    private static String stripEscapes(String s) {
        if (s.indexOf('\u001b') < 0) return s;
        final StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c != '\u001b') {
                b.append(c);
                continue;
            }
            if (i + 1 >= s.length()) break;
            final char n = s.charAt(i + 1);
            if (n == '[') {  // CSI: parameters 0x30-0x3F, intermediates 0x20-0x2F, final 0x40-0x7E
                int j = i + 2;
                while (j < s.length()) {
                    final char x = s.charAt(j);
                    if (x >= 0x20 && x <= 0x3f) {
                        ++j;
                    } else {
                        break;
                    }
                }
                i = j;  // skip the final byte too (or stop at the end)
            } else if (n == ']') {  // OSC: up to BEL or ST (ESC \)
                int j = i + 2;
                while (j < s.length()) {
                    final char x = s.charAt(j);
                    if (x == '\u0007') break;
                    if (x == '\u001b' && j + 1 < s.length() && s.charAt(j + 1) == '\\') {
                        ++j;
                        break;
                    }
                    ++j;
                }
                i = j;
            } else {
                // two-character escape: ESC, optional intermediates (0x20-0x2F) and the final byte
                int j = i + 1;
                while (j < s.length() && s.charAt(j) >= 0x20 && s.charAt(j) <= 0x2f) ++j;
                i = j;
            }
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ v0.4.0: settings apply history & one-tap undo

    static final int SETTING_LOG_SCHEMA = 1;
    /** Most entries kept in the history (the oldest drop first). */
    static final int SETTING_LOG_MAX = 16;
    /** The stored history never grows past this many characters. */
    static final int SETTING_LOG_BYTES = 8 * 1024;
    static final int SETTING_PROBLEM_MAX = 120;
    static final int SET_OP_APPLY = 0, SET_OP_RESTORE = 1, SET_OP_UNDO = 2;

    /**
     * v0.4.0 (v0.3.9 candidate ②): one refresh-rate settings write we attempted — what was written, what the device
     * held right before, when, and how it ended. `previous` "null" means the setting was unset (undo deletes it);
     * "" means the earlier value could not be read, so the entry cannot be undone.
     */
    static final class SettingChange {
        long at;
        String key = "";
        String applied = "";
        String previous = "";
        int op = SET_OP_APPLY;
        boolean ok;
        String problem = "";

        SettingChange() {
        }

        SettingChange(long at, String key, String applied, String previous, int op, boolean ok, String problem) {
            this.at = Math.max(0L, Math.min(at, RevoteBackoff.MAX_TIME_MS));
            this.key = key == null ? "" : key;
            this.applied = applied == null ? "" : applied;
            this.previous = previous == null ? "" : previous;
            this.op = op == SET_OP_RESTORE || op == SET_OP_UNDO ? op : SET_OP_APPLY;
            this.ok = ok;
            this.problem = problem == null ? "" : problem;
        }

        /** True when one tap can put this entry back: the write succeeded and the value before it is known. */
        boolean undoable() {
            return undoTarget(this) != null;
        }
    }

    /**
     * Builds a history entry, or null when the key or the written value is not a settings value this app may write.
     * A previous value that is not a storable settings value (e.g. the "?" of a failed read) becomes "" (unknown,
     * not undoable). A failure reason is cleaned and clipped; a success keeps no reason.
     */
    static SettingChange settingChange(long at, String key, String applied, String previous, int op, boolean ok, String problem) {
        if (key == null || !knownKey(key)) return null;
        if (applied == null || !validStoredValue(key, applied)) return null;
        final String prev = previous != null && validStoredValue(key, previous) ? previous : "";
        final String why = ok ? "" : clip(clean(problem), SETTING_PROBLEM_MAX);
        return new SettingChange(at, key, applied, prev, op, ok, why);
    }

    /** Adds one entry, dropping the oldest beyond SETTING_LOG_MAX. */
    static void appendSettingChange(List<SettingChange> log, SettingChange e) {
        if (log == null || e == null) return;
        log.add(new SettingChange(e.at, e.key, e.applied, e.previous, e.op, e.ok, e.problem));
        while (log.size() > SETTING_LOG_MAX) log.remove(0);
    }

    /** The value [되돌리기] writes for one entry — its previous value ("null" = delete the setting), or null when it cannot be undone. */
    static String undoTarget(SettingChange e) {
        if (e == null || !e.ok || e.previous == null || e.previous.isEmpty()) return null;
        if (e.key == null || !knownKey(e.key) || !validStoredValue(e.key, e.previous)) return null;
        return e.previous;
    }

    /**
     * v0.4.0: the entries one [되돌리기] tap reverts, as indices into `log` (oldest of the batch first) — the newest
     * batch (all entries sharing one `at`, one Apply/Restore/Undo press) that contains at least one undoable entry.
     * A write that failed changed nothing and is skipped; a batch with nothing undoable is skipped as a whole and
     * the one before it is considered. Empty when there is nothing to undo.
     */
    static int[] undoIndices(List<SettingChange> log) {
        if (log == null || log.isEmpty()) return new int[0];
        int end = log.size();
        while (end > 0) {
            final SettingChange last = log.get(end - 1);
            if (last == null) {
                --end;
                continue;
            }
            final long at = last.at;
            int start = end - 1;
            while (start > 0 && log.get(start - 1) != null && log.get(start - 1).at == at) --start;
            int n = 0;
            for (int i = start; i < end; ++i) if (log.get(i).undoable()) ++n;
            if (n > 0) {
                final int[] out = new int[n];
                int k = 0;
                for (int i = start; i < end; ++i) if (log.get(i).undoable()) out[k++] = i;
                return out;
            }
            end = start;
        }
        return new int[0];
    }

    /** "peak_refresh_rate → 120 · min_refresh_rate → 0" for the batch [되돌리기] would undo; "" when none. */
    static String undoSummary(List<SettingChange> log) {
        final int[] idx = undoIndices(log);
        if (idx.length == 0) return "";
        final StringBuilder b = new StringBuilder();
        for (int i : idx) {
            final SettingChange e = log.get(i);
            if (b.length() > 0) b.append(" · ");
            b.append(e.key).append(" → ").append(e.previous);
        }
        return b.toString();
    }

    /** "적용" / "복원" / "되돌리기" in the current language. */
    static String settingOpText(int op) {
        switch (op) {
            case SET_OP_RESTORE: return Lang.s("s_setlog_op_restore");
            case SET_OP_UNDO: return Lang.s("s_setlog_op_undo");
            default: return Lang.s("s_setlog_op_apply");
        }
    }

    /** One history line: "12-29 16:02:11 · 적용 · peak_refresh_rate: 144 (이전 120)" or "… · 실패 — reason". */
    static String settingChangeLine(SettingChange e) {
        if (e == null) return "";
        final String prev = e.previous.isEmpty() ? Lang.s("s_unknown") : e.previous;
        if (e.ok) return Lang.f("s_setlog_line_ok", time(e.at), settingOpText(e.op), e.key, e.applied, prev);
        return Lang.f("s_setlog_line_fail", time(e.at), settingOpText(e.op), e.key, e.applied, prev,
                e.problem.isEmpty() ? Lang.s("s_unknown") : e.problem);
    }

    /** The newest up-to-`max` history lines (newest first); "" when none. `max` is capped at SETTING_LOG_MAX. */
    static String settingChangesText(List<SettingChange> entries, int max) {
        if (entries == null || entries.isEmpty() || max <= 0) return "";
        final int lim = Math.min(max, SETTING_LOG_MAX);
        final StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = entries.size() - 1; i >= 0 && n < lim; --i) {
            final SettingChange e = entries.get(i);
            if (e == null) continue;
            if (b.length() > 0) b.append('\n');
            b.append(settingChangeLine(e));
            ++n;
        }
        return b.toString();
    }

    private static String settingChangeJson(SettingChange e) {
        final long at = Math.max(0L, Math.min(e.at, RevoteBackoff.MAX_TIME_MS));
        return "{\"at\":" + at + ",\"key\":" + q(e.key) + ",\"applied\":" + q(e.applied) + ",\"previous\":" + q(e.previous)
                + ",\"op\":" + e.op + ",\"ok\":" + e.ok + ",\"problem\":" + q(clip(clean(e.problem), SETTING_PROBLEM_MAX)) + "}";
    }

    /** Writes the history as compact ASCII JSON no larger than SETTING_LOG_BYTES, dropping the oldest entries first. */
    static String exportSettingChanges(List<SettingChange> entries) {
        final List<SettingChange> keep = new ArrayList<>();
        if (entries != null) {
            for (SettingChange e : entries) {
                if (e == null) continue;
                // v0.4.0: every exported entry is normalised by the same factory the parser trusts, so an export
                // always reads back as itself (an invalid previous value becomes "", a reason is cleaned and clipped).
                final SettingChange n = settingChange(e.at, e.key, e.applied, e.previous, e.op, e.ok, e.problem);
                if (n != null) keep.add(n);
            }
        }
        while (keep.size() > SETTING_LOG_MAX) keep.remove(0);
        for (; ; ) {
            final StringBuilder b = new StringBuilder("{\"schema\":").append(SETTING_LOG_SCHEMA).append(",\"entries\":[");
            for (int i = 0; i < keep.size(); ++i) {
                if (i > 0) b.append(',');
                b.append(settingChangeJson(keep.get(i)));
            }
            final String json = b.append("]}").toString();
            if (json.length() <= SETTING_LOG_BYTES || keep.isEmpty()) return json;
            keep.remove(0);
        }
    }

    private static SettingChange settingChangeFrom(Node n) {
        if (n == null || n.kind != 'o') return null;
        final Node at = n.obj.get("at"), key = n.obj.get("key"), applied = n.obj.get("applied"), previous = n.obj.get("previous"),
                op = n.obj.get("op"), ok = n.obj.get("ok"), problem = n.obj.get("problem");
        final long t = histLong(at, RevoteBackoff.MAX_TIME_MS);
        if (t < 0 || key == null || key.kind != 's' || applied == null || applied.kind != 's') return null;
        if (previous != null && previous.kind != 's') return null;
        if (problem != null && problem.kind != 's') return null;
        int o = SET_OP_APPLY;
        if (op != null) {
            if (op.kind != 'n' || !op.num.matches("[0-2]")) return null;
            o = Integer.parseInt(op.num);
        }
        boolean good = true;
        if (ok != null) {
            if (ok.kind != 'b') return null;
            good = ok.bool;
        }
        return settingChange(t, key.str, applied.str, previous == null ? "" : previous.str, o, good, problem == null ? "" : problem.str);
    }

    /**
     * Reads the saved settings history. Never throws: a damaged or cut text reads as an empty history (the next
     * write replaces it), and every entry passes the same checks as {@link #settingChange} — an unknown key, a value
     * the shell allowlist would refuse, a negative time or a non-string field drops that entry. At most
     * SETTING_LOG_MAX entries, never more than SETTING_LOG_BYTES characters read.
     */
    static List<SettingChange> parseSettingChanges(String json) {
        final List<SettingChange> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        final Node root;
        try {
            root = parse(json.length() > SETTING_LOG_BYTES ? json.substring(0, SETTING_LOG_BYTES) : json);
        } catch (Bad e) {
            return out;
        }
        if (root != null && root.kind == 'o') {
            final long schema = histLong(root.obj.get("schema"), 1000);
            final Node arr = root.obj.get("entries");
            if (schema == SETTING_LOG_SCHEMA && arr != null && arr.kind == 'a') {
                for (Node e : arr.arr) {
                    final SettingChange c = settingChangeFrom(e);
                    if (c != null) out.add(c);
                }
                while (out.size() > SETTING_LOG_MAX) out.remove(0);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ v0.4.0: panel-maximum preset chips

    /**
     * v0.4.0 (v0.3.9 candidate ③): preset chips for the refresh-rate fields from the panel maximum the display
     * reports — always 0 and 60; 120 when the panel reaches 120 Hz; and the panel maximum itself when it is another
     * rate (90, 144, 165 …). An unknown maximum (0, NaN, negative, or over the settable 165) keeps the old 0 · 60 · 120 ·
     * 165 row.
     * Strictly increasing and at most 4 values: OPD2515 (120 Hz panel) shows 0 · 60 · 120, a 144 Hz panel 0 · 60 ·
     * 120 · 144 and a 165 Hz panel 0 · 60 · 120 · 165.
     */
    static double[] ratePresets(float maxHz) {
        final long top = Float.isNaN(maxHz) ? 0L : Math.round(maxHz);
        if (top < 1L || top > 165L) return new double[]{0, 60, 120, 165};  // unknown or beyond the settable range: the old row
        final java.util.TreeSet<Long> set = new java.util.TreeSet<>();
        set.add(0L);
        set.add(60L);
        if (top >= 120) set.add(120L);
        set.add(top);
        final double[] out = new double[set.size()];
        int i = 0;
        for (Long v : set) out[i++] = v;
        return out;
    }

    /** The chip label of a preset value: a whole number without a trailing ".0" ("0", "60", "120", "144"). */
    static String ratePresetName(double hz) {
        return String.valueOf(Math.round(hz));
    }

    // ------------------------------------------------------------------ v0.4.1: history summary, fallback setting read, strict check URLs, text-field checks

    /** How many apply history entries the unified status report prints (newest first). */
    static final int REPORT_SETLOG_MAX = 5;

    /**
     * v0.4.1: combines the app's own settings read (ContentResolver) with the adb-shell `settings get` output used as
     * a fallback. The app's answer stands whenever it is a real reading (a value or "null"); only an unknown read
     * ("?") is replaced by a shell answer that is itself an allowed stored value for that key or "null". Anything
     * else (empty output, an error line, a number outside the key's range, a longer text) stays "?" (unknown).
     */
    static String resolveSettingRead(String key, String appRead, String shellOut) {
        if (appRead != null && !"?".equals(appRead)) return appRead;
        if (key == null || shellOut == null) return "?";
        final String s = shellOut.trim();
        if (s.length() > 32) return "?";
        if ("null".equals(s)) return knownKey(key) ? "null" : "?";
        return validStoredValue(key, s) ? s : "?";
    }

    /** v0.4.1 (cross-patch with PadFont v1.3.0 / PadCTS v1.3.0): manual redirect hops allowed for one update request. */
    static final int MAX_REDIRECT_HOPS = 5;

    /**
     * v0.4.1 (cross-patch with PadFont v1.3.0): a URL path that stays literal once a server normalises it — only
     * A-Z a-z 0-9 - _ . ~ / and no "." or ".." segment (a path like /repos/WaraGe/SmoothOS/../../Other/Repo
     * would escape the allowed prefix).
     */
    static boolean hasSafePath(String path) {
        if (path == null || path.isEmpty() || path.charAt(0) != '/') return false;
        for (int i = 0; i < path.length(); ++i) {
            final char c = path.charAt(i);
            final boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '/' || c == '-' || c == '_' || c == '.' || c == '~';
            if (!ok) return false;
        }
        for (String seg : path.split("/", -1)) if (".".equals(seg) || "..".equals(seg)) return false;
        return true;
    }

    /**
     * v0.4.1 (cross-patch with PadFont v1.3.0 / PadCTS v1.3.0): the release API check may only talk to https
     * api.github.com paths of THIS repository (/repos/WaraGe/SmoothOS/...) — no cleartext, no other host, no
     * user@host, no unusual port, no query or fragment, no control/format character and no dot-segment path escape.
     */
    static boolean isAllowedCheckUrl(String url) {
        if (url == null || url.isEmpty() || url.length() > 300) return false;
        for (int i = 0; i < url.length(); ++i) {
            final char c = url.charAt(i);
            if (c <= 0x20 || c >= 0x7f || Character.getType(c) == Character.FORMAT) return false;
        }
        try {
            final java.net.URI u = new java.net.URI(url);
            if (!"https".equalsIgnoreCase(u.getScheme())) return false;
            if (u.getUserInfo() != null) return false;
            final int port = u.getPort();
            if (port != -1 && port != 443) return false;
            final String host = u.getHost();
            if (host == null || !"api.github.com".equals(host.toLowerCase(java.util.Locale.ROOT))) return false;
            if (u.getRawQuery() != null || u.getRawFragment() != null) return false;
            final String path = u.getPath();
            return path != null && hasSafePath(path) && path.startsWith("/repos/WaraGe/SmoothOS/");
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    /**
     * v0.4.1: the next URL of a release-API check redirect: `location` (root-relative or absolute) is resolved
     * against `current`, and the result must again pass isAllowedCheckUrl. null when it is empty, has surrounding
     * whitespace, is malformed or leaves this repository's api.github.com paths.
     */
    static String checkRedirect(String current, String location) {
        if (current == null || location == null || location.isEmpty() || location.length() > 500) return null;
        if (!location.equals(location.trim()) || !isAllowedCheckUrl(current)) return null;
        try {
            final String next = new java.net.URL(new java.net.URL(current), location).toString();
            return isAllowedCheckUrl(next) ? next : null;
        } catch (java.net.MalformedURLException e) {
            return null;
        }
    }

    /** v0.4.1: true when the text is empty or only whitespace (Unicode spaces count as blank). */
    static boolean blank(String s) {
        if (s == null) return true;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (!(Character.isWhitespace(c) || Character.isSpaceChar(c))) return false;
        }
        return true;
    }

    /**
     * v0.4.1: the inline message under the package-name box — "" for an empty box (the box is optional) or a valid
     * package; otherwise the invalid-package message with the typed text cleaned and clipped.
     */
    static String packageProblem(String raw) {
        final String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) return "";
        return validPackage(t) ? "" : Lang.s("s_invalid_package") + clip(clean(t), PACKAGE_MAX);
    }

    /** v0.4.1: the inline message under the adb serial box — "" for a blank or valid serial, else the serial error. */
    static String serialProblem(String raw) {
        if (blank(raw)) return "";
        return cleanSerial(raw).isEmpty() ? Lang.s("s_cmd_serial_bad") : "";
    }

    // ------------------------------------------------------------------ v0.4.2: text drafts, read-source diagnostics, download redirects, batch reads

    /** v0.4.2: longest text kept in a text-field draft (a package name is at most 128 characters). */
    static final int TEXT_DRAFT_MAX = 128;
    /** v0.4.2: at most this many text-field drafts are stored (package name, app search). */
    static final int TEXT_DRAFTS_MAX = 4;
    /** v0.4.2: id shape of a text draft, the same as NumberField drafts (app_pkg, app_query). */
    static final String DRAFT_ID_PATTERN = "[a-z_]{1,16}";

    /**
     * v0.4.2: the text kept for a text-field draft — control characters (newlines, separators), FORMAT characters
     * (bidi overrides, zero-width joiners) and lone surrogates dropped, leading/trailing whitespace trimmed, at most
     * `max` (capped at TEXT_DRAFT_MAX) code points without splitting a surrogate pair. Never null.
     */
    static String textDraftClean(String raw, int max) {
        if (raw == null) return "";
        final int cap = Math.max(1, Math.min(TEXT_DRAFT_MAX, max));
        final StringBuilder b = new StringBuilder(Math.min(raw.length(), cap + 8));
        int kept = 0;
        for (int i = 0; i < raw.length(); ) {
            final int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            final int type = Character.getType(cp);
            if (Character.isISOControl(cp) || type == Character.FORMAT || type == Character.SURROGATE) continue;
            if ((Character.isWhitespace(cp) || Character.isSpaceChar(cp)) && kept == 0) continue;  // no leading space in a draft
            if (kept >= cap) break;
            b.appendCodePoint(cp);
            ++kept;
        }
        // v0.4.2 api_check: codePointBefore/substring are called on a String (StringBuilder's CharSequence defaults
        // are not in Android's API table).
        final String built = b.toString();
        int end = built.length();
        while (end > 0) {
            final int cp = built.codePointBefore(end);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            end -= Character.charCount(cp);
        }
        return built.substring(0, end);
    }

    /**
     * v0.4.2: stores text-field drafts as "id + U+001F + text" lines. Ids are [a-z_]{1,16}, values cleaned by
     * textDraftClean, blank values skipped (a cleared box has no draft), at most TEXT_DRAFTS_MAX entries. "" when none.
     */
    static String encodeTextDrafts(java.util.Map<String, String> drafts) {
        if (drafts == null || drafts.isEmpty()) return "";
        final StringBuilder b = new StringBuilder();
        int n = 0;
        for (java.util.Map.Entry<String, String> e : drafts.entrySet()) {
            if (e == null || e.getKey() == null || !e.getKey().matches(DRAFT_ID_PATTERN)) continue;
            final String t = textDraftClean(e.getValue(), TEXT_DRAFT_MAX);
            if (t.isEmpty()) continue;
            if (b.length() > 0) b.append('\n');
            b.append(e.getKey()).append('\u001f').append(t);
            if (++n >= TEXT_DRAFTS_MAX) break;
        }
        return b.toString();
    }

    /**
     * v0.4.2: reads what encodeTextDrafts wrote. Never throws: a line whose id is not [a-z_]{1,16}, whose text is
     * blank or consists only of dropped characters is skipped; at most TEXT_DRAFTS_MAX entries, input capped at 1 KiB.
     */
    static java.util.LinkedHashMap<String, String> decodeTextDrafts(String s) {
        final java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<>();
        if (s == null || s.isEmpty()) return out;
        final String text = s.length() > 1024 ? s.substring(0, 1024) : s;
        for (String line : text.split("\n", -1)) {
            if (out.size() >= TEXT_DRAFTS_MAX) break;
            final int k = line.indexOf('\u001f');
            if (k <= 0 || k > 16) continue;
            final String id = line.substring(0, k);
            if (!id.matches(DRAFT_ID_PATTERN)) continue;
            final String t = textDraftClean(line.substring(k + 1), TEXT_DRAFT_MAX);
            if (t.isEmpty() || out.containsKey(id)) continue;  // a repeated id keeps the first entry
            out.put(id, t);
        }
        return out;
    }

    /** v0.4.2: where a settings read came from — the app ContentResolver, the shell fallback (read / failed), or not attempted. */
    static final int READ_SRC_APP = 0, READ_SRC_SHELL_OK = 1, READ_SRC_SHELL_FAIL = 2, READ_SRC_SKIPPED = 3;

    /** v0.4.2: counters of settings reads this run, stated honestly in the diagnostics and the unified report. */
    static final class ReadCounts {
        int app, shellOk, shellFail, skipped;

        void note(int kind) {
            if (kind == READ_SRC_APP) ++app;
            else if (kind == READ_SRC_SHELL_OK) ++shellOk;
            else if (kind == READ_SRC_SHELL_FAIL) ++shellFail;
            else ++skipped;
        }

        ReadCounts copy() {
            final ReadCounts c = new ReadCounts();
            c.app = app;
            c.shellOk = shellOk;
            c.shellFail = shellFail;
            c.skipped = skipped;
            return c;
        }
    }

    /** v0.4.2: the one-line settings read-source summary of the unified report in the resolved language. */
    static String settingReadSummary(int app, int shellOk, int shellFail, int skipped) {
        return Lang.f("s_report_setting_reads", Math.max(0, app), Math.max(0, shellOk), Math.max(0, shellFail), Math.max(0, skipped));
    }

    /** v0.4.2: the same summary for the Korean-only diagnostics text (ColorOs.diagnoseLocked). */
    static String settingReadSummaryKo(int app, int shellOk, int shellFail, int skipped) {
        return Lang.ko("앱 ContentResolver ") + Math.max(0, app) + Lang.ko("회 · adb 셸 `settings get` 대체 성공 ") + Math.max(0, shellOk)
                + Lang.ko("회 · 실패 ") + Math.max(0, shellFail) + Lang.ko("회 · 미확인(미시도) ") + Math.max(0, skipped) + Lang.ko("회");
    }

    /** v0.4.2: at most this many keys in one batched `settings get` helper call. */
    static final int SETTINGS_BATCH_MAX = 5;

    /**
     * v0.4.2: the keys of a batched helper read, from the comma-separated spec the app sends to the broker. Each
     * key must be one of this app's known setting keys, no duplicates, 1..SETTINGS_BATCH_MAX entries; anything else
     * (empty, unknown key, too many, empty element) is null — no free text ever reaches the command line.
     */
    static String[] settingsGetBatchKeys(String spec) {
        if (spec == null || spec.isEmpty() || spec.length() > 200) return null;
        final String[] parts = spec.split(",", -1);
        if (parts.length < 1 || parts.length > SETTINGS_BATCH_MAX) return null;
        final java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String k : parts) if (!knownKey(k) || !seen.add(k)) return null;
        return parts;
    }

    /** v0.4.2: builds the broker spec for a batch of known keys (validated by settingsGetBatchKeys); null when invalid. */
    static String settingsBatchSpec(String... keys) {
        if (keys == null || keys.length < 1 || keys.length > SETTINGS_BATCH_MAX) return null;
        final StringBuilder b = new StringBuilder();
        final java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String k : keys) {
            if (!knownKey(k) || !seen.add(k)) return null;
            if (b.length() > 0) b.append(',');
            b.append(k);
        }
        final String spec = b.toString();
        return settingsGetBatchKeys(spec) == null ? null : spec;
    }

    /**
     * v0.4.2: parses the broker's batched `settings get` answer — one `key=value` line per key (the broker flattens
     * a value to one line). Unknown or repeated keys are ignored, at most SETTINGS_BATCH_MAX entries, input capped
     * at 4 KiB; never throws. Missing keys simply stay absent (the read stays "?").
     */
    static java.util.LinkedHashMap<String, String> parseSettingBatch(String out) {
        final java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        if (out == null || out.isEmpty()) return m;
        final String text = out.length() > 4096 ? out.substring(0, 4096) : out;
        for (String line : text.split("\n", -1)) {
            if (m.size() >= SETTINGS_BATCH_MAX) break;
            final int eq = line.indexOf('=');
            if (eq <= 0 || eq > 64) continue;
            final String k = line.substring(0, eq);
            if (!knownKey(k) || m.containsKey(k)) continue;
            String v = line.substring(eq + 1);
            if (v.length() > 200) v = v.substring(0, 200);
            m.put(k, v);
        }
        return m;
    }

    /** v0.4.2: one broker output value flattened to a single line (for the batched answer), at most 200 chars. */
    static String settingBatchValue(String raw) {
        if (raw == null) return "";
        final StringBuilder b = new StringBuilder(Math.min(raw.length(), 200));
        for (int i = 0; i < raw.length() && b.length() < 200; ++i) {
            final char c = raw.charAt(i);
            if (c == '\n' || c == '\r') {
                if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
                continue;
            }
            if (c == 0) continue;
            b.append(c);
        }
        return b.toString().trim();
    }

    /** v0.4.2: longest download URL / redirect Location accepted (the real signed GitHub redirect is about 950). */
    static final int DOWNLOAD_URL_MAX = 2048;

    /**
     * v0.4.2: the next URL of a download redirect: `location` resolved against `current`, both checked by
     * downloadUrl (GitHub hosts, no dot segments, safe path); null when the current URL or the location is not
     * allowed, has surrounding whitespace, or the resolved URL leaves the download allowlist.
     */
    static String downloadRedirect(String current, String location) {
        if (current == null || location == null || location.isEmpty() || location.length() > DOWNLOAD_URL_MAX) return null;
        if (!location.equals(location.trim()) || downloadUrl(current) == null) return null;
        try {
            final String next = new java.net.URL(new java.net.URL(current), location).toString();
            return downloadUrl(next) != null ? next : null;
        } catch (java.net.MalformedURLException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ v0.4.3: decimal sizes, key fingerprints, release notes summary, choice drafts

    /** v0.4.3: collapsed release-note summary length on the update dialog. */
    static final int NOTES_SUMMARY_CHARS = 140;
    /** v0.4.3: safety cap of the expanded release notes shown on the update dialog. */
    static final int NOTES_FULL_MAX_CHARS = 4000;

    /**
     * v0.4.3 (PadFont v1.3.1 / PadRemote v0.1.21 parity): decimal size label using only B / KB / MB / GB / TB
     * (1,000 B = 1 KB, 1,000,000 B = 1 MB — the user's rule: decimal units only, never binary units). Negative
     * input returns "". The unit is promoted when the value ROUNDS to 1000.00, so 999,999 B shows 1.00 MB
     * instead of 1000.00 KB.
     */
    static String formatBytes(long bytes) {
        if (bytes < 0L) return "";
        if (bytes < 1000L) return bytes + " B";
        double v = bytes / 1000.0;
        final String[] units = {"KB", "MB", "GB", "TB"};
        int u = 0;
        while (u < units.length - 1 && Math.round(v * 100.0) >= 100000L) {
            v /= 1000.0;
            ++u;
        }
        return String.format(java.util.Locale.ROOT, "%.2f %s", v, units[u]);
    }

    /** v0.4.3: true for a 64-character hex string (a SHA-256 digest), upper or lower case. */
    static boolean isSha256Hex(String s) {
        if (s == null || s.length() != 64) return false;
        for (int i = 0; i < 64; ++i) {
            final char c = s.charAt(i);
            final boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    /**
     * v0.4.3 (cross-patch with PadCTS v1.3.2 / PadRemote v0.1.21 / PadFont v1.3.1): short signing-certificate
     * fingerprint for the update dialog — the first 8 hex characters, an ellipsis and the last 6 hex characters
     * of a SHA-256 (e.g. "ecbb201c\u2026d9cd2"). Anything that is not a 64-hex digest returns "".
     */
    static String shortFingerprint(String sha256) {
        if (!isSha256Hex(sha256)) return "";
        final String s = sha256.toLowerCase(java.util.Locale.ROOT);
        return s.substring(0, 8) + "\u2026" + s.substring(s.length() - 6);
    }

    /** v0.4.4: largest APK / engine file an update or engine download accepts (200 MiB; Update.MAX_APK uses it too). */
    static final long MAX_APK_BYTES = 200L * 1024 * 1024;

    /**
     * v0.4.4: the APK size label for the update dialog — decimal KB/MB (formatBytes) only for a plausible positive
     * size up to MAX_APK_BYTES; 0, a negative value or an absurdly large one (a tampered preference or a hostile
     * JSON "size") returns "" so the dialog shows no size line instead of an enormous number.
     */
    static String formatApkSize(long bytes) {
        return bytes > 0L && bytes <= MAX_APK_BYTES ? formatBytes(bytes) : "";
    }

    /** v0.4.4 (PadCTS v1.3.4 / PayCal v0.4.8 parity): the first 12 hex characters of a 64-hex SHA-256 and "…", or "". */
    static String shortSha(String sha) {
        if (!isSha256Hex(sha)) return "";
        return sha.toLowerCase(java.util.Locale.ROOT).substring(0, 12) + "\u2026";
    }

    /**
     * v0.4.5: whether the update dialog's saved expand states (updateNotesOpen, updateShaOpen) must be cleared: when
     * the latest release is not newer than the installed app (same or older), or when the latest tag changed to a
     * different version (a stale open state of an older release must not carry over to the next one).
     */
    static boolean resetUpdateToggles(String oldTag, String newTag, boolean newer) {
        if (!newer) return true;
        return oldTag == null || newTag == null || !oldTag.equals(newTag);
    }

    /**
     * v0.4.7: binds a callback to an owner held weakly (the Activity) so a static callback queue (Update.afterCheck)
     * or a worker thread never keeps a destroyed Activity alive and never calls into it once `alive` says no or the
     * owner is gone. The returned Runnable captures only a WeakReference to `owner` — no strong field of the owner's
     * type — runs `work.accept(owner)` when the owner is still there and alive, and swallows a RuntimeException from
     * `alive`/`work` so one callback can never break the queue. A null owner or work gives a no-op Runnable.
     */
    static <T> Runnable weakRunnable(T owner, java.util.function.Predicate<T> alive, java.util.function.Consumer<T> work) {
        if (owner == null || work == null) return () -> { };
        final java.lang.ref.WeakReference<T> ref = new java.lang.ref.WeakReference<>(owner);
        return () -> {
            final T t = ref.get();
            if (t == null) return;
            if (alive != null) {
                boolean ok;
                try {
                    ok = alive.test(t);
                } catch (RuntimeException e) {
                    ok = false;
                }
                if (!ok) return;
            }
            try {
                work.accept(t);
            } catch (RuntimeException ignored) {
                // a broken callback must not stop the next queued one (Update.runCallbacks does the same)
            }
        };
    }

    /**
     * v0.4.4: a conservative on-screen width estimate in dp of `text` at `sp` scaled by `fontScale` — 1.0 em for
     * CJK/Hangul/Kana/Thai/full-width characters, 0.62 em for ASCII digits and capitals, 0.55 em for lowercase,
     * 0.34 em for a space, 0.75 em for other ASCII punctuation, 0.58 em for Cyrillic and other alphabets. Used only by the
     * layout-budget tests (360 dp phone, 480/600 dp dialog rows) to pin that a label fits its button row with
     * margin; not real font metrics. Non-finite or non-positive sizes return 0.
     */
    static float estimatedTextDp(String text, float sp, float fontScale) {
        if (text == null || text.isEmpty() || !Float.isFinite(sp) || !Float.isFinite(fontScale) || sp <= 0f || fontScale <= 0f) return 0f;
        final double em = (double) sp * (double) fontScale;
        double w = 0;
        for (int i = 0; i < text.length(); ) {
            final int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == ' ') w += 0.34;
            else if (cp < 0x80) w += (cp >= '0' && cp <= '9' || cp >= 'A' && cp <= 'Z') ? 0.62 : (cp >= 'a' && cp <= 'z') ? 0.55 : 0.75;
            else if (cp == 0x0E31 || (cp >= 0x0E34 && cp <= 0x0E3A) || (cp >= 0x0E47 && cp <= 0x0E4E)) w += 0.0;  // Thai combining marks
            else if (cp >= 0x0E00 && cp <= 0x0E7F) w += 0.65;  // Thai base characters and vowels
            else if (cp >= 0x2E80) w += 1.0;  // CJK, Hangul, Kana, full-width forms
            else w += 0.58;  // Cyrillic and other alphabets
        }
        return (float) (w * em);
    }

    /**
     * v0.4.3: a saved app-filter / app-sort chip choice ("0".."count-1") read back strictly — a single ASCII digit
     * inside 0..count-1; a missing, blank or tampered value falls back to 0 (전체 / 이름순).
     */
    static int draftChoice(String raw, int count) {
        if (raw == null || raw.length() != 1 || count < 1 || count > 10) return 0;
        final int n = raw.charAt(0) - '0';
        return n >= 0 && n < count ? n : 0;
    }

    // ------------------------------------------------------------------ auto re-vote backoff (v0.1.0, qoqoqi v0.24 principle)

    /**
     * Stops the 60↔120 Hz flapping that feels worse than staying at 60 Hz: when automatic re-votes pile up
     * inside a short window (30 s), the next automatic retry waits 1 → 2 → 4 → 8 minutes (capped at 8).
     * Continued 120 Hz (≥75% of the panel maximum for 60 s) or a manual vote / reset clears the stage.
     * Pure wall-clock arithmetic; a clock that moves backwards (NTP, manual change) can never hold a retry
     * off for good. All methods are synchronized: the broker's main thread updates it while status() reads it.
     */
    static final class RevoteBackoff {
        static final long WINDOW_MS = 30_000L;
        /** Auto re-votes inside WINDOW_MS that count as a cluster and start the backoff. */
        static final int REVOTES_TO_BACKOFF = 2;
        static final long[] STEP_MS = {60_000L, 120_000L, 240_000L, 480_000L};
        static final int MAX_STAGE = STEP_MS.length;
        /** How long 120 Hz must hold in a row before the stage resets. */
        static final long STABLE_MS = 60_000L;
        static final long CLOCK_SLOP_MS = 60_000L;
        static final long MAX_TIME_MS = 253_402_300_799_000L;
        private static final int KEEP = 16;

        private int stage;
        private long until, setAt, stableSince, lastSeenAt;
        private final long[] recent = new long[KEEP];
        private int recentCount;
        private boolean waited;  // an eligible retry was held by the backoff since the last vote
        private int escalations, resets;

        /** The wait a stage adds in ms: 0 for stage 0, then 1, 2, 4 and 8 minutes. */
        static long stepFor(int stage) {
            return stage <= 0 ? 0L : STEP_MS[Math.min(stage, MAX_STAGE) - 1];
        }

        private void clearStage() {
            stage = 0; until = 0; setAt = 0; stableSince = 0; recentCount = 0; waited = false;
        }

        /** Releases anything a backwards or absurd wall clock could keep. Safe to call on every read. */
        private void sanitize(long now) {
            if (now <= 0 || now > MAX_TIME_MS) {
                clearStage();
                lastSeenAt = Math.max(0L, now);
                return;
            }
            if (lastSeenAt > 0 && now < lastSeenAt - CLOCK_SLOP_MS) {
                // the clock went back by more than a minute (NTP / user changed it): new timeline, no old hold
                clearStage();
                lastSeenAt = now;
                return;
            }
            if (until > 0) {
                final long max = stepFor(stage) + CLOCK_SLOP_MS;
                if (now < setAt - CLOCK_SLOP_MS || until - now > max) {  // a hold further ahead than this stage can ever set
                    until = 0;
                    setAt = 0;
                }
            }
            if (stableSince > 0 && now < stableSince) stableSince = now;
            if (now > lastSeenAt) lastSeenAt = now;
        }

        /** True while the next automatic re-vote must wait. */
        synchronized boolean waiting(long now) {
            sanitize(now);
            return until > 0 && now < until;
        }

        /** Seconds left of the hold (0 when not waiting), clamped to the stage's step for an honest display. */
        synchronized long remainingSec(long now) {
            sanitize(now);
            if (until <= 0 || now >= until) return 0L;
            final long step = stepFor(stage);
            final long left = Math.min(until - now, step);
            return Math.max(1L, (left + 999L) / 1000L);
        }

        synchronized int stage(long now) {
            sanitize(now);
            return stage;
        }

        synchronized long until(long now) {
            sanitize(now);
            return until;
        }

        synchronized int escalations() {
            return escalations;
        }

        /** One consistent read of the back-off state for the broker's status bundle (v0.1.0). */
        synchronized State snapshot(long now) {
            sanitize(now);
            final State st = new State();
            st.stage = stage;
            st.until = until;
            st.escalations = escalations;
            return st;
        }

        static final class State {
            int stage;
            long until;
            int escalations;
        }

        synchronized int resets() {
            return resets;
        }

        /** Notes that an eligible retry was held back, so the next real vote counts as a relapse. */
        synchronized void noteBlocked(long now) {
            sanitize(now);
            if (now <= 0 || now > MAX_TIME_MS) return;  // v0.1.1 audit: an absurd clock never touches the state
            if (until > 0 && now < until) waited = true;
        }

        /**
         * Watches the live rate: ≥75% of the panel maximum while running with the screen on counts as stable;
         * after STABLE_MS in a row the stage and hold clear. Any dip restarts the stability timer.
         */
        synchronized void observe(boolean running, boolean screenOn, float curHz, float maxHz, long now) {
            sanitize(now);
            if (now <= 0 || now > MAX_TIME_MS) return;  // v0.1.1 audit: an absurd clock never starts or clears a stage
            final boolean stable = running && screenOn && !Float.isNaN(curHz) && !Float.isNaN(maxHz)
                    && maxHz >= 90f && maxHz <= 1000f && curHz > 0f && curHz >= maxHz * 0.75f;
            if (!stable) {
                stableSince = 0;
                return;
            }
            if (stableSince == 0) stableSince = now;
            if (now - stableSince >= STABLE_MS && (stage > 0 || until > 0 || recentCount > 0)) {
                clearStage();
                ++resets;
                stableSince = now;
            }
        }

        /**
         * Records an automatic re-vote really sent at now. Two re-votes inside WINDOW_MS start the backoff
         * (stage 1 → 1 minute); a vote after a served backoff wait (relapse) raises the stage by one up to 4.
         * Every escalation holds the next automatic retry for the stage's step (1, 2, 4, 8 minutes).
         */
        synchronized void onRevote(long now) {
            sanitize(now);
            // v0.1.1 audit: with now = Long.MAX_VALUE, now + stepFor(stage) overflowed to a negative hold; refuse the record
            if (now <= 0 || now > MAX_TIME_MS) return;
            int n = 0;
            for (int i = 0; i < recentCount; ++i)
                if (recent[i] <= now && now - recent[i] <= WINDOW_MS) recent[n++] = recent[i];
            recentCount = n;
            if (recentCount >= KEEP) {
                System.arraycopy(recent, recentCount - (KEEP - 1), recent, 0, KEEP - 1);  // keep the newest KEEP-1
                recentCount = KEEP - 1;
            }
            recent[recentCount++] = now;
            final boolean cluster = recentCount >= REVOTES_TO_BACKOFF;
            if (!cluster && !waited) return;
            if (stage < MAX_STAGE) ++stage;
            until = now + stepFor(stage);
            setAt = now;
            waited = false;
            ++escalations;
        }

        /** A manual 120 Hz vote or [Reset] clears the stage, the hold and the cluster. */
        synchronized void reset() {
            clearStage();
            ++resets;
        }
    }

    // ------------------------------------------------------------------ 120Hz Doctor (v0.0.6)

    /** What one checked row says. A partial read, "?" or a missing permission is never OK. */
    static final int DOC_OK = 0, DOC_WARN = 1, DOC_UNKNOWN = 2;
    static final int DOC_ROWS = 7;
    static final int DOC_HELPER = 0, DOC_TOUCH = 1, DOC_CONFIG = 2, DOC_ACTIVE = 3, DOC_SETTINGS = 4, DOC_VOTE = 5, DOC_FPS = 6;

    /** The one line at the top of the Doctor card: the first thing to do, in the order that unblocks the rest. */
    static final String FIRST_CONNECT = "connect", FIRST_TOUCHIDLE = "touchidle", FIRST_KEYS = "keys", FIRST_MOUNT = "mount",
            FIRST_VOTE = "vote", FIRST_SETTINGS = "settings", FIRST_ACTIVE = "active", FIRST_FPS = "fps",
            FIRST_MEASURE = "measure", FIRST_UNKNOWN = "unknown", FIRST_OK = "ok";

    /** Everything the Doctor knows, gathered from ColorOs' cached reads (or a unit test). */
    static final class DoctorIn {
        boolean helperAlive;
        boolean rootChecked, rootOk;
        /** dumpsys oplus_vrr_service answered and parsed (a partial line still counts as not read). */
        boolean dumpOk;
        VrrState vrr = new VrrState();
        boolean keysOk;
        final List<String> keysMissing = new ArrayList<>(), keysNonBool = new ArrayList<>();
        final String[] patchValues = new String[PATCH_KEYS.length];
        boolean mountKnown, mounted;
        ActiveMode active = new ActiveMode();
        float maxHz;
        String pad, peak, min;   // null = not read yet, "?" = read failed, "null" = setting unset
        boolean voteOn;
        int presets;
        boolean timestatsParsed;
        float fps = -1f;
        /** v0.1.2: battery temperature (°C), NaN when it could not be read. */
        float batteryTempC = Float.NaN;
        /** v0.1.5: where the battery reading came from (sysfs, dumpsys, broadcast or ""). */
        String batterySource = "";
        /** v0.1.4: the thermal auto-pause toggle and the current paused state. */
        boolean thermalPause, thermalPaused;
        /** v0.3.0: why batteryTempC is unconfirmed after expiring (BATTERY_AGE_*; 0 fresh or never read). */
        int batteryStaleKind;
        /** v0.3.0: age in ms of the last good battery reading (>= 0), -1 when none is on record. */
        long batteryStaleAgeMs = -1L;
        /** v0.3.9: Android power saving is really on (PowerManager.isPowerSaveMode, no permission) — row 4 caution. */
        boolean powerSave;
    }

    /** The Doctor card's verdict: a state per row, the evidence behind it, and the first thing to do. */
    static final class Doctor {
        final int[] state = new int[DOC_ROWS];
        String first = FIRST_UNKNOWN;        int warnings, unknowns;
        boolean helperAlive, rooted;
        Boolean beanEnable, adfr;
        int timeout = -1, lowestRate = -1;
        boolean keysOk, mounted, mountKnown, keysAllFalse;
        final List<String> keysMissing = new ArrayList<>(), keysNonBool = new ArrayList<>();
        final String[] patchValues = new String[PATCH_KEYS.length];
        boolean activeParsed; float activeHz, maxHz;
        String pad = "", peak = "", min = "";
        boolean specialOne;
        final List<String> settingsNotes = new ArrayList<>();
        boolean voteOn; int presets;
        boolean timestatsParsed; float fps; int fpsVerdict = FPS_UNKNOWN;
        float batteryTempC = Float.NaN;
        /** v0.1.5: where the battery reading came from (sysfs, dumpsys, broadcast or ""); never anything else. */
        String batterySource = "";
        /** v0.1.2: battery is hot enough (>= 40 °C) that the low active mode may be thermal protection. */
        boolean thermalHot;
        /** v0.1.4: thermal auto-pause toggle and current paused state (row 4 evidence). */
        boolean thermalPause, thermalPaused;
        /** v0.3.0: why the battery temperature is unconfirmed after expiring (row 4 evidence; 0 fresh or never read). */
        int batteryStaleKind;
        /** v0.3.0: age in ms of the last good battery reading (>= 0), -1 when none is on record. */
        long batteryStaleAgeMs = -1L;
        /** v0.3.9: Android power saving is really on — row 4 shows the 60 Hz cap / paused re-vote caution. */
        boolean powerSave;

        /** v0.0.6: an unevaluated Doctor says UNKNOWN everywhere, never the int default 0 (which is DOC_OK). */
        Doctor() {
            java.util.Arrays.fill(state, DOC_UNKNOWN);
        }
    }

    private static final String NUM_OR_UNSET = "(0|[1-9][0-9]{0,2})(\\.[0-9]{1,5})?";

    /**
     * Classifies the seven Doctor rows from what was really read. Rules (v0.0.6):
     * <ul>
     *   <li>OK only when the evidence was actually read and is in the good state;</li>
     *   <li>a partial read (e.g. TouchIdleBean without mEnable), "?" from settings and a missing helper/su are UNKNOWN, never OK;</li>
     *   <li>WARN when something definite needs action.</li>
     * </ul>
     */
    static Doctor evaluateDoctor(DoctorIn in) {
        final Doctor d = new Doctor();
        if (in == null) return d;
        d.helperAlive = in.helperAlive;
        d.rooted = in.rootChecked && in.rootOk;

        // 1) interpolation helper (broker) / temporary root (su)
        if (in.helperAlive || d.rooted) d.state[DOC_HELPER] = DOC_OK;
        else if (!in.rootChecked) d.state[DOC_HELPER] = DOC_UNKNOWN;
        else d.state[DOC_HELPER] = DOC_WARN;

        // 2) TouchIdleBean.mEnable - the real switch (TouchIdle switch: true only states capability)
        final VrrState st = in.vrr;
        d.beanEnable = in.dumpOk && st != null ? st.beanEnable : null;
        d.adfr = in.dumpOk && st != null ? st.adfr : null;
        d.timeout = st == null ? -1 : st.timeout;
        d.lowestRate = st == null ? -1 : st.lowestRate;
        if (d.beanEnable == null) d.state[DOC_TOUCH] = DOC_UNKNOWN;
        else d.state[DOC_TOUCH] = d.beanEnable ? DOC_WARN : DOC_OK;

        // 3) oplus_vrr_config.json four keys and the bind-mount
        d.keysOk = in.keysOk;
        d.mountKnown = in.mountKnown;
        d.mounted = in.mountKnown && in.mounted;
        d.keysMissing.addAll(in.keysMissing);
        d.keysNonBool.addAll(in.keysNonBool);
        boolean allFalse = in.keysOk && in.keysMissing.isEmpty() && in.keysNonBool.isEmpty();
        for (int i = 0; i < PATCH_KEYS.length; ++i) {
            final String v = in.patchValues[i];
            d.patchValues[i] = v == null ? "?" : v;
            if (!"false".equals(v)) allFalse = false;
        }
        d.keysAllFalse = allFalse;
        if (!in.keysOk) d.state[DOC_CONFIG] = DOC_UNKNOWN;
        else if (!in.keysMissing.isEmpty() || !in.keysNonBool.isEmpty()) d.state[DOC_CONFIG] = DOC_WARN;
        else if (!in.mountKnown) d.state[DOC_CONFIG] = DOC_UNKNOWN;
        else if (!in.mounted || !allFalse) d.state[DOC_CONFIG] = DOC_WARN;
        else d.state[DOC_CONFIG] = DOC_OK;

        // 4) actual active display mode (v0.1.2 audit: a parsed flag with a NaN or absurd rate is unreadable, not a warning)
        d.activeParsed = in.active != null && in.active.parsed
                && !Float.isNaN(in.active.hz) && in.active.hz > 0f && in.active.hz <= 1000f;
        d.activeHz = d.activeParsed ? in.active.hz : -1f;
        d.maxHz = in.maxHz;
        d.batteryTempC = in.batteryTempC;
        d.batterySource = batterySource(in.batterySource);
        d.thermalHot = thermalCaution(in.batteryTempC);
        d.thermalPause = in.thermalPause;
        d.thermalPaused = in.thermalPause && in.thermalPaused;
        d.powerSave = in.powerSave;  // v0.3.9: row 4 power-saving caution (60 Hz cap · automatic re-vote paused)
        // v0.3.0: only a reading that expired (not a fresh one or a plain unknown) carries a reason; anything else is
        // normalised so a stale reason can never decorate a fresh temperature in Doctor row 4.
        final boolean batterySane = !Float.isNaN(in.batteryTempC) && in.batteryTempC >= -40f && in.batteryTempC <= 100f;
        d.batteryStaleKind = batterySane ? BATTERY_AGE_OK
                : in.batteryStaleKind == BATTERY_AGE_OLD || in.batteryStaleKind == BATTERY_AGE_CLOCK ? in.batteryStaleKind : BATTERY_AGE_OK;
        d.batteryStaleAgeMs = d.batteryStaleKind == BATTERY_AGE_OK ? -1L : in.batteryStaleAgeMs;
        if (!d.activeParsed) d.state[DOC_ACTIVE] = DOC_UNKNOWN;
        else if (Float.isNaN(in.maxHz) || in.maxHz < 90f || in.maxHz > 1000f) d.state[DOC_ACTIVE] = DOC_UNKNOWN;
        else d.state[DOC_ACTIVE] = d.activeHz >= in.maxHz * 0.9f ? DOC_OK : DOC_WARN;

        // 5) system settings: force_pad_floor_fps / peak_refresh_rate / min_refresh_rate
        // v0.1.2 audit: clean the raw settings before clipping so control characters/newlines cannot break the card,
        // the row dialog or the line-based status report when another app wrote junk into a settings key.
        d.pad = clip(clean(in.pad == null ? "?" : in.pad), 24);
        d.peak = clip(clean(in.peak == null ? "?" : in.peak), 24);
        d.min = clip(clean(in.min == null ? "?" : in.min), 24);
        final boolean readable = !"?".equals(d.pad) && !"?".equals(d.peak) && !"?".equals(d.min);
        d.specialOne = "1".equals(d.peak) && "1".equals(d.min);
        boolean bad = false;
        if (readable) {
            // v0.0.7 audit: force_pad_floor_fps was only checked as 1-3 digits, so an out-of-range value such as 999
            // counted as fine, and the peak=min=1 special branch skipped the pad check altogether.
            final boolean padOk = "null".equals(d.pad) || (d.pad.matches("[0-9]{1,3}") && Integer.parseInt(d.pad) <= 120);
            if (!padOk) {
                if (!d.settingsNotes.contains("bad_value")) d.settingsNotes.add("bad_value");
                bad = true;
            }
            if (d.specialOne) {
                d.settingsNotes.add("special_one");
            } else {
                final boolean peakUnset = "null".equals(d.peak), minUnset = "null".equals(d.min);
                final boolean peakNum = !peakUnset && d.peak.matches(NUM_OR_UNSET), minNum = !minUnset && d.min.matches(NUM_OR_UNSET);
                final double pk = peakNum ? Double.parseDouble(d.peak) : -1, mn = minNum ? Double.parseDouble(d.min) : -1;
                if ((!peakNum && !peakUnset) || (!minNum && !minUnset) || pk > 165 || mn > 165) {
                    if (!d.settingsNotes.contains("bad_value")) d.settingsNotes.add("bad_value");
                    bad = true;
                }
                if (peakNum && pk > 0 && !Float.isNaN(in.maxHz) && in.maxHz >= 90f && in.maxHz <= 1000f && pk < in.maxHz * 0.9f) {
                    d.settingsNotes.add("peak_low");
                    bad = true;
                }
                if (minNum && mn > 60) {
                    d.settingsNotes.add("min_high");
                    bad = true;
                }
                if (peakNum && minNum && pk > 0 && mn > 0 && mn > pk) {
                    d.settingsNotes.add("min_above");
                    bad = true;
                }
            }
        }
        if (bad) d.state[DOC_SETTINGS] = DOC_WARN;
        else if (!readable) d.state[DOC_SETTINGS] = DOC_UNKNOWN;
        else d.state[DOC_SETTINGS] = DOC_OK;

        // 6) global 120 Hz vote vs saved per-app presets
        d.voteOn = in.voteOn;
        d.presets = Math.max(0, in.presets);
        d.state[DOC_VOTE] = in.voteOn && d.presets > 0 ? DOC_WARN : DOC_OK;

        // 7) displayed FPS from SurfaceFlinger timestats (only when it was measured)
        d.timestatsParsed = in.timestatsParsed && !Float.isNaN(in.fps) && in.fps > 0f && in.fps <= 1000f;
        d.fps = d.timestatsParsed ? in.fps : -1f;
        if (!d.timestatsParsed) {
            d.state[DOC_FPS] = DOC_UNKNOWN;
        } else {
            d.fpsVerdict = fpsVerdict(d.fps, d.activeParsed ? d.activeHz : -1f, in.maxHz);
            d.state[DOC_FPS] = d.fpsVerdict == FPS_MATCH || d.fpsVerdict == FPS_TOP ? DOC_OK
                    : d.fpsVerdict == FPS_UNKNOWN ? DOC_UNKNOWN : DOC_WARN;
        }

        for (int i = 0; i < DOC_ROWS; ++i) {
            if (d.state[i] == DOC_WARN) ++d.warnings;
            else if (d.state[i] == DOC_UNKNOWN) ++d.unknowns;
        }
        // First thing to do: the first warning in the order that unblocks the rest, then the unread items.
        if (d.state[DOC_HELPER] == DOC_WARN) d.first = FIRST_CONNECT;
        else if (d.state[DOC_TOUCH] == DOC_WARN) d.first = FIRST_TOUCHIDLE;
        else if (d.state[DOC_CONFIG] == DOC_WARN) d.first = !d.keysMissing.isEmpty() || !d.keysNonBool.isEmpty() ? FIRST_KEYS : FIRST_MOUNT;
        else if (d.state[DOC_VOTE] == DOC_WARN) d.first = FIRST_VOTE;
        else if (d.state[DOC_SETTINGS] == DOC_WARN) d.first = FIRST_SETTINGS;
        else if (d.state[DOC_ACTIVE] == DOC_WARN) d.first = FIRST_ACTIVE;
        else if (d.state[DOC_FPS] == DOC_WARN) d.first = FIRST_FPS;
        else if (d.state[DOC_HELPER] != DOC_OK) d.first = FIRST_CONNECT;
        else if (d.state[DOC_FPS] == DOC_UNKNOWN) d.first = FIRST_MEASURE;
        else if (d.unknowns > 0) d.first = FIRST_UNKNOWN;
        else d.first = FIRST_OK;
        return d;
    }

    // ------------------------------------------------------------------ diagnostics masking

    /**
     * Removes things nobody should paste into an issue: serials, MACs, SSIDs, IPv4, e-mails, tokens, long hex.
     *
     * <p>v0.2.3: idempotent — {@code mask(mask(s)).equals(mask(s))}. Masking one item can expose a boundary the
     * earlier rules look for (\b, (?&lt;!\d), (?![A-Z0-9])): a number after an address (x@y.com123-45-67890) hid the
     * address's end until the number became [number], and an unmasked neighbor hid a MAC's word boundary. The
     * rules therefore run again on their own output until nothing changes (every pass is linear; text without
     * anything to mask finishes in one pass). A second problem was the keyword:value rule consuming the comma
     * after an already-masked value ({"api_key": [masked], "secret": ...} lost the comma when masked again); the
     * placeholder [masked]/[token]/... is now matched as a whole value on its own, so text after it survives.
     */
    static String mask(String s) {
        if (s == null) return "";
        String t = maskOnce(s);
        if (t.equals(s)) return t;  // nothing matched: s is already a fixed point
        for (int pass = 0; pass < MASK_PASSES; ++pass) {
            final String next = maskOnce(t);
            if (next.equals(t)) return t;
            t = next;
        }
        return t;
    }

    /** Upper bound on mask passes for one call (the rules only replace text with placeholders, so it settles). */
    private static final int MASK_PASSES = 12;

    private static String maskOnce(String s) {
        if (s == null) return "";
        String t = s;
        // v0.1.6: every rule below runs only when the text holds something it could possibly match. The guards are
        // necessary conditions taken from the ORIGINAL text (a missing literal means no match is possible), so the
        // result is byte-for-byte the same as running all rules in order while hostile 200 KB inputs skip almost
        // every scan instead of paying for ~90 unanchored passes (ReDoS timing: ~310 ms -> a few tens of ms).
        final String low = t.toLowerCase(java.util.Locale.ROOT);
        final MaskScan sc = new MaskScan(t, low);  // v0.1.8: one-time character-presence filter for the guarded scans
        final int digitRun = maxRun(t, 10), hexRun = maxRun(t, 16);  // v0.1.8: one linear pass for the necessary-condition guards
        final int colons = countChar(t, ':'), dashes = countChar(t, '-'), dots = countChar(t, '.'), spaces = countChar(t, ' ');
        final boolean digit = hasDigit(t), under = t.indexOf('_') >= 0, at = t.indexOf('@') >= 0,
                eq = t.indexOf('=') >= 0, slash2 = sc.tHas(t, "://"), qmark = t.indexOf('?') >= 0 || t.indexOf('&') >= 0;
        final boolean pem = sc.tHas(t, "-----BEGIN ");
        if (pem) t = t.replaceAll("(?s)-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----(?:(?!-----BEGIN ).)*?-----END [A-Z0-9 ]*PRIVATE KEY-----", "[private-key]");
        if (pem) t = t.replaceAll("(?s)-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----.*", "[private-key]");
        if (sc.tHas(t, "-----BEGIN PGP PRIVATE KEY BLOCK-----")) t = t.replaceAll("(?s)-----BEGIN PGP PRIVATE KEY BLOCK-----(?:(?!-----BEGIN ).)*?-----END PGP PRIVATE KEY BLOCK-----", "[private-key]");
        if (sc.tHas(t, "-----BEGIN PGP PRIVATE KEY BLOCK-----")) t = t.replaceAll("(?s)-----BEGIN PGP PRIVATE KEY BLOCK-----.*", "[private-key]");
        if (colons >= 5) t = t.replaceAll("(?i)\\b([0-9a-f]{2}:){5}[0-9a-f]{2}\\b", "[mac]");
        // v0.1.8 audit: cheap necessary conditions before the dash-based scans (ReDoS: mask biz number long 55 ms -> a few ms).
        if (dashes >= 5 && hasMacDashShape(t)) t = t.replaceAll("(?i)\\b([0-9a-f]{2}-){5}[0-9a-f]{2}\\b", "[mac]");
        if (dots >= 2) t = t.replaceAll("(?i)\\b(?:[0-9a-f]{4}\\.){2}[0-9a-f]{4}\\b", "[mac]");
        if (digit && dots >= 3) t = t.replaceAll("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b", "[ip]");
        if (colons >= 7) t = t.replaceAll("(?i)\\b(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}(?:%[0-9A-Za-z_.-]{1,32})?\\b", "[ip]");
        if (colons >= 2) t = t.replaceAll("(?i)\\b(?:[0-9a-f]{1,4}:){1,6}:[0-9a-f]{1,4}(?:%[0-9A-Za-z_.-]{1,32})?\\b", "[ip]");
        if (sc.tHas(t, "::")) t = t.replaceAll("(?i)(?<![0-9a-f:]):{2}(?:[0-9a-f]{1,4}:){0,5}[0-9a-f]{1,4}(?![0-9a-f:])", "[ip]");
        if (sc.tHas(t, "::")) t = t.replaceAll("(?i)\\b(?:[0-9a-f]{1,4}:){1,7}:(?:%[0-9A-Za-z_.-]{1,32})?(?![0-9a-f:])", "[ip]");
        if (digit && (dashes > 0 || dots > 0) && t.indexOf('0') >= 0) t = t.replaceAll("(?<!\\d)01[016789][.-]\\d{3,4}[.-]\\d{4}(?!\\d)", "[phone]");
        if (sc.tHas(t, "+82")) t = t.replaceAll("(?<!\\d)\\+82[-. ]?10[-. ]?\\d{3,4}[-. ]?\\d{4}(?!\\d)", "[phone]");
        if (digit && (dashes > 0 || dots > 0) && t.indexOf('0') >= 0) t = t.replaceAll("(?<!\\d)0[2-9]\\d?[.-]\\d{3,4}[.-]\\d{4}(?!\\d)", "[phone]");
        if (digit && t.indexOf('0') >= 0) t = t.replaceAll("(?<!\\d)01[016789]\\d{7,8}(?!\\d)", "[phone]");
        if (digit && t.indexOf('0') >= 0) t = t.replaceAll("(?<!\\d)0[2-9]\\d?\\d{7,8}(?!\\d)", "[phone]");
        if (digit && (dashes > 0 || spaces > 0) && hasPhone4x4Shape(t)) t = t.replaceAll("(?<!\\d)\\d{4}[ -]\\d{4}[ -]\\d{4}[ -]\\d{4}(?!\\d)", "[number]");
        if (digit && (dashes > 0 || spaces > 0) && digitRun >= 6) t = t.replaceAll("(?<!\\d)\\d{4}[ -]\\d{6}[ -]\\d{5}(?!\\d)", "[number]");
        if (digit && dashes > 0 && digitRun >= 6) t = t.replaceAll("(?<!\\d)\\d{6}-[1-8]\\d{6}(?!\\d)", "[id]");
        if (slash2 && at) t = t.replaceAll("(?i)\\b([a-z][a-z0-9+.-]{1,15}://)[^/\\s@]{1,1024}@", "$1[masked]@");
        if (at) t = t.replaceAll("(?i)(?<![A-Z0-9._%+-])[A-Z0-9._%+-]++@[A-Z0-9.-]{1,253}\\.[A-Z]{2,24}(?![A-Z0-9])", "[email]");
        if (under && sc.lowHas("gh")) t = t.replaceAll("(?i)\\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{10,}\\b", "[token]");
        if (sc.lowHas("github_pat_")) t = t.replaceAll("(?i)\\bgithub_pat_[A-Za-z0-9_]{20,}\\b", "[token]");
        if (sc.lowHas("glpat-")) t = t.replaceAll("(?i)\\bglpat-[A-Za-z0-9_-]{16,}\\b", "[token]");
        if (sc.lowHas("xox") && dashes > 0) t = t.replaceAll("(?i)\\bxox[abprscde]-[A-Za-z0-9-]{10,}\\b", "[token]");
        if (sc.lowHas("xapp-")) t = t.replaceAll("(?i)\\bxapp-[A-Za-z0-9-]{10,}\\b", "[token]");
        if (dots > 0 && (t.indexOf('M') >= 0 || t.indexOf('N') >= 0)) t = t.replaceAll("(?<![A-Za-z0-9])[MN][A-Za-z\\d]{23,27}\\.[A-Za-z\\d_-]{6,10}\\.[A-Za-z\\d_-]{27,40}(?![A-Za-z0-9])", "[token]");
        if (digit && colons > 0) t = t.replaceAll("(?<!\\d)\\d{8,10}:[A-Za-z0-9_-]{35}(?![A-Za-z0-9_-])", "[token]");
        if (sc.tHas(t, "SG.") && dots > 0) t = t.replaceAll("\\bSG\\.[A-Za-z0-9_-]{16,64}\\.[A-Za-z0-9_-]{16,64}\\b", "[token]");
        if (sc.tHas(t, "hf_")) t = t.replaceAll("\\bhf_[A-Za-z0-9]{20,}\\b", "[token]");
        if (sc.tHas(t, "SK")) t = t.replaceAll("\\bSK[0-9a-fA-F]{32}\\b", "[token]");
        if (sc.tHas(t, "$2")) t = t.replaceAll("\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}", "[hash]");
        if (sc.tHas(t, "npm_")) t = t.replaceAll("\\bnpm_[A-Za-z0-9]{20,}\\b", "[token]");
        if (sc.tHas(t, "ya29.")) t = t.replaceAll("\\bya29\\.[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.tHas(t, "ntn_")) t = t.replaceAll("\\bntn_[A-Za-z0-9]{20,}\\b", "[token]");
        if (sc.tHas(t, "secret_")) t = t.replaceAll("\\bsecret_[A-Za-z0-9]{32,}\\b", "[token]");
        if (sc.tHas(t, "1//0")) t = t.replaceAll("(?<![A-Za-z0-9_])1//0[A-Za-z0-9_-]{20,}", "[token]");
        if (sc.anyLow("gsk_", "lin_api_", "r8_", "npg_", "sbp_", "vercel_", "dckr_pat_", "dckr_oat_", "doo_v1_")) t = t.replaceAll("\\b(?:gsk|lin_api|r8|npg|sbp|vercel|dckr_pat|dckr_oat|doo_v1)_[A-Za-z0-9_-]{16,}\\b", "[token]");
        if (sc.anyLow("xai-", "pplx-")) t = t.replaceAll("\\b(?:xai|pplx)-[A-Za-z0-9_-]{16,}\\b", "[token]");
        if (sc.tHas(t, "key-")) t = t.replaceAll("\\bkey-[0-9a-f]{32}\\b", "[token]");
        if (sc.tHas(t, "AC")) t = t.replaceAll("\\bAC[0-9a-fA-F]{32}\\b", "[token]");
        if (sc.lowHas("hooks.slack.com/services/")) t = t.replaceAll("(?i)https?://hooks\\.slack\\.com/services/[A-Z0-9]{6,20}/[A-Z0-9]{6,20}/[A-Za-z0-9]{12,64}", "[webhook]");
        if (sc.anyLow("glrt-", "glcbt-", "glimt-", "gloas-", "gldt-", "glptt-", "glsoat-")) t = t.replaceAll("\\b(?:glrt|glcbt|glimt|gloas|gldt|glptt|glsoat)-[A-Za-z0-9_-]{20,}\\b", "[token]");
        // v0.1.8 audit: PlanetScale service tokens and Brevo API keys.
        if (sc.anyLow("pscale_tkn_", "pscale_oauth_", "pscale_pw_")) t = t.replaceAll("(?i)\\b(?:pscale_tkn|pscale_oauth|pscale_pw)_[A-Za-z0-9_.-]{20,}\\b", "[token]");
        if (sc.lowHas("xkeysib-")) t = t.replaceAll("(?i)\\bxkeysib-[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.lowHas("aiza")) t = t.replaceAll("\\bAIza[0-9A-Za-z_\\-]{20,}\\b", "[token]");
        if (sc.anyT(t, "AKIA", "ASIA", "AGPA", "AIDA", "AROA", "AIPA", "ANPA", "ANVA")) t = t.replaceAll("\\b(?:AKIA|ASIA|AGPA|AIDA|AROA|AIPA|ANPA|ANVA)[A-Z0-9]{16}\\b", "[token]");
        if (sc.anyLow("sk-", "sk_", "pk-", "pk_", "rk-", "rk_")) t = t.replaceAll("(?i)\\b(?:sk|pk|rk)[-_][A-Za-z0-9_-]{12,}\\b", "[token]");
        // v0.1.7 audit: more prefixed tokens (Square, Sentry, GitLab deploy token, Airtable PAT) and Teams webhooks.
        if (sc.anyLow("sq0atp-", "sq0csp-")) t = t.replaceAll("\\b(?:sq0atp|sq0csp)-[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.anyLow("sntrys_", "sntryu_")) t = t.replaceAll("\\b(?:sntrys|sntryu)_[A-Za-z0-9_+/=-]{20,}", "[token]");
        if (sc.tHas(t, "pat") && dots > 0) t = t.replaceAll("\\bpat[A-Za-z0-9]{14}\\.[A-Za-z0-9]{64}\\b", "[token]");
        if (sc.tHas(t, "whsec_")) t = t.replaceAll("\\bwhsec_[A-Za-z0-9]{16,}\\b", "[token]");
        if (sc.tHas(t, "pypi-")) t = t.replaceAll("\\bpypi-[A-Za-z0-9_-]{16,}\\b", "[token]");
        if (sc.tHas(t, "dop_v1_")) t = t.replaceAll("\\bdop_v1_[0-9a-f]{64}\\b", "[token]");
        if (sc.tHas(t, "eyJ")) t = t.replaceAll("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b", "[token]");
        if (sc.lowHas("discord") && sc.lowHas("/api/webhooks/")) t = t.replaceAll("(?i)https?://(?:ptb\\.|canary\\.)?discord(?:app)?\\.com/api/webhooks/\\d{1,25}/[A-Za-z0-9_-]{10,}", "[webhook]");
        if (sc.lowHas("webhook.office.com") || (sc.lowHas("outlook.office.com") && sc.lowHas("/webhook"))) t = t.replaceAll("(?i)https?://(?:[a-z0-9-]+\\.)*(?:webhook\\.office\\.com|outlook\\.office\\.com)/(?:webhookb2|webhook)/[A-Za-z0-9._~:/?#@!$&()*+,;=%-]{1,512}", "[webhook]");
        if (sc.tHas(t, "AAAAAAAAAA")) t = t.replaceAll("\\bA{22}[A-Za-z0-9%_-]{20,}\\b", "[token]");
        if (sc.tHas(t, "GOCSPX-")) t = t.replaceAll("\\bGOCSPX-[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.lowHas("shp") && under) t = t.replaceAll("(?i)\\b(?:shpat|shpss|shpca|shppa|shpaf)_[0-9a-f]{32}\\b", "[token]");
        if (sc.tHas(t, "figd_")) t = t.replaceAll("\\bfigd_[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.tHas(t, "PMAK-")) t = t.replaceAll("\\bPMAK-[A-Za-z0-9_-]{16,}\\b", "[token]");
        if (sc.tHas(t, "hvs.")) t = t.replaceAll("\\bhvs\\.[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.tHas(t, "AGE-SECRET-KEY-1")) t = t.replaceAll("\\bAGE-SECRET-KEY-1[A-Z0-9]{20,}\\b", "[private-key]");
        // v0.1.9 audit: New Relic, Grafana, SonarQube, RubyGems, Pinecone and Netlify token prefixes.
        if (sc.tHas(t, "NRAK-")) t = t.replaceAll("\\bNRAK-[A-Z0-9]{20,}\\b", "[token]");
        if (sc.anyLow("glsa_", "squ_", "rubygems_", "pcsk_", "nfp_")) t = t.replaceAll("(?i)\\b(?:glsa|squ|rubygems|pcsk|nfp)_[A-Za-z0-9_-]{20,}\\b", "[token]");
        // v0.2.0 audit: more token prefixes (Supabase secret key, Neon, Databricks PAT, Hugging Face org token) and
        // Grafana's older service-account token (base64 JSON starting eyJrIjoi).
        if (sc.tHas(t, "sb_secret_")) t = t.replaceAll("\\bsb_secret_[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.tHas(t, "napi_")) t = t.replaceAll("\\bnapi_[A-Za-z0-9_-]{20,}\\b", "[token]");
        if (sc.tHas(t, "dapi") && digit) t = t.replaceAll("\\bdapi[0-9a-f]{32}\\b", "[token]");
        if (sc.tHas(t, "api_org_")) t = t.replaceAll("\\bapi_org_[A-Za-z0-9]{20,}\\b", "[token]");
        if (sc.tHas(t, "eyJrIjoi")) t = t.replaceAll("\\beyJrIjoi[A-Za-z0-9+/=_-]{20,}", "[token]");
        // v0.2.1 audit: Grafana Cloud API keys (glc_ + base64 JSON; the same shape as the older eyJrIjoi tokens).
        if (sc.tHas(t, "glc_")) t = t.replaceAll("\\bglc_[A-Za-z0-9+/=_-]{20,}", "[token]");
        if (digit && dashes > 0 && digitRun >= 5) t = maskBizNumbers(t);
        // v0.5.3 cross-patch (PadCTS v1.3.13 · PadFont v1.3.10): header values of ANY length after a scheme word are
        // masked — `authorization=token xyz` used to leave the token readable after masking only the scheme word, and a
        // 1-char `X-Api-Key: a` / `X-Auth-Token: z` slipped through value-minimum rules. The rule covers `:` and `=`, an
        // optional Bearer/token/Basic scheme, and treats an already-masked [masked]/[token]/*** as a placeholder, so
        // masking stays idempotent.
        // v0.5.4 cross-patch (PadCTS v1.3.14 · PadFont v1.3.11): an already-masked token tail (`ghp_***`, `ghp_******`)
        // and a legacy star run glued after the placeholder (`[masked]******`) are consumed as ONE value, so
        // `Authorization: Bearer ghp_…` can never settle as `[masked]******` or `******`.
        if ((colons > 0 || eq) && (sc.lowHas("authorization") || sc.lowHas("x-api-key") || sc.lowHas("x-auth-token")))
            t = t.replaceAll("(?i)\\b((?:proxy-)?authorization|x-api-key|x-auth-token)" + WS + "*([:=])" + WS + "*"
                    + "(?:(?:bearer|token|basic)" + WS + "+)?(?:[A-Za-z0-9._~+/=-]*\\*{3,}|\\[(?:masked|token)\\]|[A-Za-z0-9._~+/=-]{1,})\\**", "$1$2 [masked]");
        if (qmark && eq) t = t.replaceAll("(?i)([?&](?:token|access_token|refresh_token|api_key|apikey|key|secret|sig|signature|password)=)[^&\\s#]{1,256}", "$1[masked]");
        if (colons > 0 && sc.lowHas("cookie")) t = t.replaceAll("(?i)\\b(?:set-)?cookie" + WS + "*:" + WS + "*[^\\r\\n]+", "Cookie: [masked]");
        if ((colons > 0 || eq) && hasKeywordValueShape(low) && sc.anyLow("token", "secret", "pass", "pwd", "key", "session", "cookie", "authorization", "credential", "serial", "imei", "meid", "android", "iccid", "ssid", "bssid", "wifi", "signature")) t = t.replaceAll("(?i)(?<![A-Za-z0-9_-])([A-Za-z0-9_-]*(?:token[-_ ]?(?:value|val)|secret[-_ ]?(?:key|value|val)|(?:token|secret)|password|passwd|pwd|passcode|passphrase|pass|api[-_ ]?key|access[-_ ]?key|private[-_ ]?key|account[-_ ]?key|subscription[-_ ]?key|session[-_ ]?id|sessionid|cookie|authorization|credentials?|serial(?:[-_ ]?(?:no|number))?|imei|meid|android[-_ ]?id|iccid|ssid|bssid|wifi(?:[-_ ]?(?:name|ssid|mac))?|signature))\\b([\"']?)(" + WS + "*[:=]" + WS + "*)(\\[(?:masked|token|email|phone|number|id|ip|mac|hex|hash|webhook|private-key)\\]|\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+){0,64}\"|'[^']*'|" + NWS + "+)", "$1$2$3[masked]");
        // v0.5.4 cross-patch (PadCTS v1.3.14 · PadFont v1.3.11): a bare `Bearer …` is normalised to one fixed shape
        // `Bearer ***` — a real token, a masked token tail (`ghp_***` / `ghp_******`), a legacy star run (`******`)
        // and the older `[token]` placeholder all settle there, and the rule is idempotent (`Bearer ***` stays as is).
        if (sc.lowHas("bearer") || sc.lowHas("basic")) t = t.replaceAll("(?i)\\b(Bearer|Basic)" + WS + "+(?:[A-Za-z0-9._~+/=-]*\\*{3,}|\\[(?:token|masked)\\]|[A-Za-z0-9._~+/=-]{6,})", "$1 ***");
        if (digit && digitRun >= 15) t = t.replaceAll("(?<!\\d)\\d{15,20}(?!\\d)", "[number]"); // IMEI/ICCID-like long digit runs (v0.0.6: 18-20 digits too)
        if (hexRun >= 24) t = t.replaceAll("\\b[0-9a-fA-F]{24,}\\b", "[hex]");
        if (dashes > 0 && t.length() >= 36 && hexRun >= 12) t = t.replaceAll("\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b", "[id]");
        return t;
    }

    /**
     * v0.1.8: the longest run of characters of one class in the original text: kind 10 = ASCII digits, 16 = ASCII hex
     * digits. Replacements only ever remove digits and never create a 12-char hex run (every placeholder holds a
     * non-hex character), so the count is a safe necessary condition for the later numeric/hex rules.
     */
    private static int maxRun(String s, int kind) {
        int best = 0, run = 0;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            final boolean ok = c >= '0' && c <= '9'
                    || kind == 16 && ((c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'));
            if (ok) {
                if (++run > best) best = run;
            } else {
                run = 0;
            }
        }
        return best;
    }

    /** v0.1.8: five dashes three characters apart (necessary for aa-bb-cc-dd-ee-ff MACs), as one plain character scan. */
    private static boolean hasMacDashShape(String s) {
        final int n = s.length();
        for (int k = 0; k + 12 < n; ++k) {
            if (s.charAt(k) == '-' && s.charAt(k + 3) == '-' && s.charAt(k + 6) == '-'
                    && s.charAt(k + 9) == '-' && s.charAt(k + 12) == '-') return true;
        }
        return false;
    }

    /** v0.1.8: a 4+4+4+4 digit card-like shape separated by spaces/hyphens (necessary for the NoRoot match). */
    private static boolean hasPhone4x4Shape(String s) {
        final int n = s.length();
        for (int k = 0; k + 19 <= n; ++k) {
            if (!asciiDigit(s.charAt(k)) || !asciiDigit(s.charAt(k + 1)) || !asciiDigit(s.charAt(k + 2)) || !asciiDigit(s.charAt(k + 3))) continue;
            final char a = s.charAt(k + 4);
            if (a != ' ' && a != '-') continue;
            if (!asciiDigit(s.charAt(k + 5)) || !asciiDigit(s.charAt(k + 6)) || !asciiDigit(s.charAt(k + 7)) || !asciiDigit(s.charAt(k + 8))) continue;
            final char b = s.charAt(k + 9);
            if (b != ' ' && b != '-') continue;
            if (!asciiDigit(s.charAt(k + 10)) || !asciiDigit(s.charAt(k + 11)) || !asciiDigit(s.charAt(k + 12)) || !asciiDigit(s.charAt(k + 13))) continue;
            final char c = s.charAt(k + 14);
            if (c != ' ' && c != '-') continue;
            if (asciiDigit(s.charAt(k + 15)) && asciiDigit(s.charAt(k + 16)) && asciiDigit(s.charAt(k + 17)) && asciiDigit(s.charAt(k + 18))) return true;
        }
        return false;
    }

    /**
     * v0.1.8: the Korean business number 123-45-67890 rule as a linear scan. Same matches as the regular expression
     * {@code (?<!\d)\d{3}-\d{2}-\d{5}(?!\d)} (ASCII digits, non-overlapping left to right, replaced with [number]),
     * without the regex engine's per-position cost on hostile inputs like "123-45-" repeated 30,000 times.
     */
    static String maskBizNumbers(String t) {
        if (t == null || t.length() < 12) return t == null ? "" : t;
        StringBuilder b = null;
        int last = 0;
        final int n = t.length();
        for (int i = 0; i + 12 <= n; ++i) {
            if (!asciiDigit(t.charAt(i))) continue;
            if (i > 0 && asciiDigit(t.charAt(i - 1))) continue;
            if (asciiDigit(t.charAt(i + 1)) && asciiDigit(t.charAt(i + 2)) && t.charAt(i + 3) == '-'
                    && asciiDigit(t.charAt(i + 4)) && asciiDigit(t.charAt(i + 5)) && t.charAt(i + 6) == '-'
                    && asciiDigit(t.charAt(i + 7)) && asciiDigit(t.charAt(i + 8)) && asciiDigit(t.charAt(i + 9))
                    && asciiDigit(t.charAt(i + 10)) && asciiDigit(t.charAt(i + 11))
                    && (i + 12 >= n || !asciiDigit(t.charAt(i + 12)))) {
                if (b == null) b = new StringBuilder(n);
                b.append(t, last, i).append("[number]");
                last = i + 12;
                i = i + 11;  // the matcher resumes at the end of the match
            }
        }
        if (b == null) return t;
        return b.append(t, last, n).toString();
    }

    /**
     * v0.2.0: the keyword + optional quote + whitespace + ':'/'=' + whitespace + value rule as one linear scan.
     * Necessary condition for the big regex below: walking back from every ':'/'=' over the regex's own whitespace
     * class and an optional quote, the word before it must end with one of that rule's keywords (the optional
     * [-_ ] separators expanded). The lookback stops at the first non-space character, so the run of spaces before
     * each separator is walked once (linear); the keyword list is grouped by its last letter. On the hostile
     * {@code "a"*100000 + "key" + "b"*100 + ":" + "c"*100000} input no separator is preceded by a keyword, so
     * the regex is skipped entirely (was the last ~40 ms ReDoS input). It can only return false when no match is
     * possible.
     */
    private static final String[][] KW_BY_LAST = keywordSuffixes();

    private static String[][] keywordSuffixes() {
        final java.util.TreeSet<String> set = new java.util.TreeSet<>();
        final String[] seps = {"", "-", "_", " "};
        for (String s : seps) {
            for (String t : new String[]{"value", "val"}) set.add("token" + s + t);
            for (String t : new String[]{"key", "value", "val"}) set.add("secret" + s + t);
            for (String st : new String[]{"api", "access", "private", "account", "subscription"}) set.add(st + s + "key");
            set.add("session" + s + "id");
            set.add("serial" + s + "no");
            set.add("serial" + s + "number");
            set.add("android" + s + "id");
            set.add("wifi" + s + "name");
            set.add("wifi" + s + "ssid");
            set.add("wifi" + s + "mac");
        }
        for (String k : new String[]{"token", "secret", "password", "passwd", "pwd", "passcode", "passphrase", "pass",
                "sessionid", "cookie", "authorization", "credential", "credentials", "serial", "imei", "meid",
                "androidid", "iccid", "ssid", "bssid", "wifi", "signature"}) set.add(k);
        final String[][] by = new String[128][];
        for (int c = 0; c < 128; ++c) {
            int n = 0;
            for (String k : set) if (k.charAt(k.length() - 1) == c) ++n;
            if (n == 0) continue;
            final String[] a = new String[n];
            int i = 0;
            for (String k : set) if (k.charAt(k.length() - 1) == c) a[i++] = k;
            by[c] = a;
        }
        return by;
    }

    /** The whitespace class the masking regex uses (Java \\s plus the Unicode spaces in WS). */
    private static boolean isMaskWs(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f'
                || c == 0x00A0 || c == 0x1680 || (c >= 0x2000 && c <= 0x200A) || c == 0x202F || c == 0x205F || c == 0x3000;
    }

    private static boolean hasKeywordValueShape(String low) {
        final int n = low.length();
        for (int i = 0; i < n; ++i) {
            final char c = low.charAt(i);
            if (c != ':' && c != '=') continue;
            int j = i - 1;
            while (j >= 0 && isMaskWs(low.charAt(j))) --j;
            if (j < 0) continue;
            final char q = low.charAt(j);
            if (q == '"' || q == '\'') --j;
            if (j < 0) continue;
            final char last = low.charAt(j);
            if (last >= 128) continue;
            final String[] kws = KW_BY_LAST[last];
            if (kws == null) continue;
            for (String kw : kws) {
                final int st = j - kw.length() + 1;
                if (st >= 0 && low.regionMatches(st, kw, 0, kw.length())) return true;
            }
        }
        return false;
    }

    private static boolean asciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * v0.1.8: a necessary-condition filter for the guarded mask scans. A needle that contains a character the text
     * does not hold can never match, so on hostile inputs with a narrow alphabet (e.g. "123-45-" repeated) almost
     * every literal scan is skipped without touching the 200 KB string. The tables are supersets (they only ever
     * add characters), so they can never hide a real match. `low` stays the original lower-cased text (as before);
     * the `t` table is refreshed when a replacement produced a new string (identity check).
     */
    private static final class MaskScan {
        final String low;
        final boolean[] pl = new boolean[128];
        boolean[] pt = new boolean[128];
        String ptKey;

        MaskScan(String t, String low) {
            this.low = low;
            fill(pl, low);
            ensureT(t);
        }

        private static void fill(boolean[] p, String s) {
            for (int i = 0; i < s.length(); ++i) {
                final char c = s.charAt(i);
                if (c < 128) p[c] = true;
            }
        }

        private void ensureT(String t) {
            if (t == ptKey) return;
            ptKey = t;
            Arrays.fill(pt, false);
            fill(pt, t);
        }

        private static boolean has(String s, boolean[] present, String needle) {
            for (int i = 0; i < needle.length(); ++i) {
                final char c = needle.charAt(i);
                if (c < 128 && !present[c]) return false;
            }
            return s.contains(needle);
        }

        boolean lowHas(String needle) {
            return has(low, pl, needle);
        }

        boolean anyLow(String... needles) {
            for (String n : needles) if (lowHas(n)) return true;
            return false;
        }

        boolean tHas(String t, String needle) {
            ensureT(t);
            return has(t, pt, needle);
        }

        boolean anyT(String t, String... needles) {
            ensureT(t);
            for (String n : needles) if (has(t, pt, n)) return true;
            return false;
        }
    }

    private static int countChar(String s, char c) {
        int n = 0;
        for (int i = 0, k; (k = s.indexOf(c, i)) >= 0; i = k + 1) ++n;
        return n;
    }

    private static boolean hasDigit(String s) {
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c >= '0' && c <= '9') return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ v0.1.8: optional adb serial (-s <serial>)

    /** The longest accepted device serial (adb serials are short; the cap keeps every copied script bounded). */
    static final int SERIAL_MAX = 64;
    /** Strict allowlist for the optional serial: letters, digits, dot, underscore, colon and hyphen only. */
    static final String SERIAL_PATTERN = "[A-Za-z0-9._:-]{1,64}";

    /**
     * v0.1.9: whether the compact [지우기] button belongs beside the serial box — the box holds any text (valid or
     * not) or a valid serial is saved. Empty box, whitespace-free saved value and invalid saved text hide it.
     */
    static boolean hasSerialToClear(String fieldText, String savedSerial) {
        return (fieldText != null && !fieldText.isEmpty()) || (savedSerial != null && !cleanSerial(savedSerial).isEmpty());
    }

    /** Whether the exact string matches the serial allowlist: no space, quote, ; & | $ ` newline or other symbol. */
    static boolean validSerial(String s) {
        if (s == null || s.isEmpty() || s.length() > SERIAL_MAX) return false;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (!((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == ':' || c == '-')) return false;
        }
        return true;
    }

    /**
     * v0.1.8: trims surrounding whitespace (including Unicode spaces, CR/LF/TAB — a paste from `adb devices` carries a
     * newline) and returns the serial only when the result passes the strict allowlist; otherwise "". Interior
     * whitespace, quotes, ; & | $ `, backslashes, slashes, NUL and anything else are refused.
     */
    static String cleanSerial(String raw) {
        if (raw == null) return "";
        int a = 0, e = raw.length();
        while (a < e && serialSpace(raw.charAt(a))) ++a;
        while (e > a && serialSpace(raw.charAt(e - 1))) --e;
        final String s = raw.substring(a, e);
        return validSerial(s) ? s : "";
    }

    private static boolean serialSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    /**
     * v0.1.8: puts {@code -s <serial>} after the leading {@code adb} of every command line in a copied script (CMD,
     * PowerShell or Shell), leaving comments, blank lines, other text and the exact line endings untouched. An empty or
     * invalid serial (cleanSerial) returns the text unchanged; a line that already carries `adb -s ` is left as is.
     */
    static String withAdbSerial(String text, String serial) {
        if (text == null || text.isEmpty()) return text == null ? "" : text;
        final String s = cleanSerial(serial);
        if (s.isEmpty()) return text;
        final StringBuilder b = new StringBuilder(text.length() + 64);
        final int n = text.length();
        int i = 0;
        while (i < n) {
            int e = i;
            while (e < n && text.charAt(e) != '\n' && text.charAt(e) != '\r') ++e;
            final String line = text.substring(i, e);
            if (line.startsWith("adb ") && !line.startsWith("adb -s ")) {
                b.append("adb -s ").append(s).append(line, 3, line.length());
            } else if (line.equals("adb")) {
                b.append("adb -s ").append(s);
            } else {
                b.append(line);
            }
            if (e < n) {
                if (text.charAt(e) == '\r' && e + 1 < n && text.charAt(e + 1) == '\n') {
                    b.append("\r\n");
                    i = e + 2;
                } else {
                    b.append(text.charAt(e));
                    i = e + 1;
                }
            } else {
                i = e;
            }
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ commands and quoting

    /** POSIX single-quote quoting; NUL is never allowed. Used by tests to prove injection is defused. */
    static String shQuote(String s) {
        if (s == null) return "''";
        if (s.indexOf('\0') >= 0) throw new IllegalArgumentException("nul");
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** Windows CMD double-quote safety for a single argument (rejects control characters and quotes). */
    static boolean cmdSafe(String s) {
        return s != null && s.matches("[A-Za-z0-9 ._:/\\\\=@,+\\-\\[\\]]{0,200}");
    }

    static boolean looksLikeInjection(String s) {
        if (s == null) return true;
        if (s.contains("$(") || s.contains("..")) return true;
        // v0.1.8 audit: the old regex ".*[<chars>].*" could not cross line terminators with its .* parts, so a value
        // with two newlines ("a\nb\nc") escaped the check. Scan every character instead (also linear on huge input).
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c == ';' || c == '&' || c == '|' || c == '`' || c == '$' || c == '<' || c == '>' || c == '"' || c == '\''
                    || c == '\r' || c == '\n' || c == '\t' || c == '\0') return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ v0.0.7: copy-only status / Doctor scripts

    static final int SCRIPT_CMD = 0, SCRIPT_PS = 1, SCRIPT_SH = 2;
    static final int SCRIPT_STYLES = 3;

    private static int scriptStyle(int style) {
        return style == SCRIPT_PS || style == SCRIPT_SH ? style : SCRIPT_CMD;
    }

    private static String comment(int style, String text) {
        return (scriptStyle(style) == SCRIPT_CMD ? ":: " : "# ") + text;
    }

    /** `adb shell` line in the chosen style. The device command is a constant of this app or allowlisted tokens. */
    private static String adbShell(int style, String device) {
        return scriptStyle(style) == SCRIPT_PS ? "adb shell '" + device + "'" : "adb shell \"" + device + "\"";
    }

    private static final String CONFIG_PATH = "/my_product/etc/oplus_vrr_config.json";
    private static final String SETTINGS_READ_DEVICE =
            "settings get global force_pad_floor_fps; settings get system peak_refresh_rate; settings get system min_refresh_rate";
    private static final String KEY_PATTERN = "touch_idle|hw_enable|sw_enable|touch_frame_change";
    /** Section headers come from Lang (6 languages) so the copy-pasted script matches the UI language. */
    static String sectionNoRoot() {
        return Lang.s("s_cmd_section_no_root");
    }

    static String sectionSu() {
        return Lang.s("s_cmd_section_su");
    }
    private static final String[] DOCTOR_ROW_LABELS = {
            "helper/su link", "TouchIdle (mEnable)", "oplus_vrr_config.json keys/mount",
            "active display mode", "refresh-rate settings", "global vote vs app presets", "displayed FPS (timestats)"
    };

    private static String lineTouch(int style) {
        final int st = scriptStyle(style);
        if (st == SCRIPT_CMD) return "adb shell \"dumpsys oplus_vrr_service\" | findstr /I \"TouchIdle mEnable mTimeOut mLowestRate adfr\"";
        if (st == SCRIPT_PS) return "adb shell 'dumpsys oplus_vrr_service' | Select-String -Pattern 'TouchIdle','mEnable','mTimeOut','mLowestRate','adfr'";
        return adbShell(st, "dumpsys oplus_vrr_service | grep -E 'TouchIdle|mEnable|mTimeOut|mLowestRate|adfr'");
    }

    private static String lineKeys(int style) {
        final int st = scriptStyle(style);
        if (st == SCRIPT_PS) return "adb shell 'grep -E \"" + KEY_PATTERN + "\" " + CONFIG_PATH + "'";
        return adbShell(st, "grep -E '" + KEY_PATTERN + "' " + CONFIG_PATH);
    }

    private static String lineActive(int style) {
        return adbShell(style, "cmd display get-active-mode 0");
    }

    private static String lineSettingsRead(int style) {
        return adbShell(style, SETTINGS_READ_DEVICE);
    }

    private static String lineVote(int style, boolean on) {
        return adbShell(style, "service call oplusscreenmode 4 i32 " + (on ? 1 : 0) + " i32 3");
    }

    /** Per-app reapply line; null when the package or rate is not on the allowlist (never emitted). */
    private static String linePerApp(int style, String pkg, int rateId) {
        if (!validPreset(pkg, rateId) || looksLikeInjection(pkg)) return null;
        return adbShell(style, "service call oplusscreenmode 12 s16 " + pkg + " i32 " + rateId);
    }

    private static String lineTimestatsEnable(int style) {
        return adbShell(style, "dumpsys SurfaceFlinger --timestats -enable");
    }

    private static String lineTimestatsDump(int style) {
        final int st = scriptStyle(style);
        if (st == SCRIPT_CMD) return "adb shell \"dumpsys SurfaceFlinger --timestats -dump -clear\" | findstr /I \"displayRefreshRate\"";
        if (st == SCRIPT_PS) return "adb shell 'dumpsys SurfaceFlinger --timestats -dump -clear' | Select-String -Pattern 'displayRefreshRate'";
        return adbShell(st, "dumpsys SurfaceFlinger --timestats -dump -clear | grep -m 4 -i displayRefreshRate");
    }

    private static String lineTimestatsDisable(int style) {
        return adbShell(style, "dumpsys SurfaceFlinger --timestats -disable");
    }

    private static String lineSuMount(int style) {
        if (scriptStyle(style) == SCRIPT_PS) return "adb shell 'su -c \"nsenter -t 1 -m mount | grep oplus_vrr_config\"'";
        return "adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\"";
    }

    private static String lineSuConfig(int style) {
        final int st = scriptStyle(style);
        if (st == SCRIPT_CMD) return "adb shell \"su -c 'nsenter -t 1 -m cat " + CONFIG_PATH + "'\" | findstr /I \"touch_idle hw_enable sw_enable touch_frame_change\"";
        if (st == SCRIPT_PS) return "adb shell 'su -c \"nsenter -t 1 -m cat " + CONFIG_PATH + "\"' | Select-String -Pattern 'touch_idle','hw_enable','sw_enable','touch_frame_change'";
        return adbShell(st, "su -c 'nsenter -t 1 -m cat " + CONFIG_PATH + "' | grep -E '" + KEY_PATTERN + "'");
    }

    /**
     * v0.0.7: the four-line current status check in the chosen style (Windows CMD, PowerShell, Shell).
     * Exactly four lines, constant text only: TouchIdle, the four config keys, active mode, settings.
     */
    static String statusCheckText(int style) {
        final int st = scriptStyle(style);
        final String[] lines = {lineTouch(st), lineKeys(st), lineActive(st), lineSettingsRead(st)};
        return String.join(st == SCRIPT_CMD ? "\r\n" : "\n", lines);
    }

    private static boolean padDisplayOk(String v) {
        if (v == null || "null".equals(v)) return true;
        return v.matches("[0-9]{1,3}") && Integer.parseInt(v) <= 120;
    }

    private static boolean rateDisplayOk(String v) {
        if (v == null || "null".equals(v)) return true;
        return v.matches("(0|[1-9][0-9]{0,2})(\\.[0-9]{1,5})?") && Double.parseDouble(v) <= 165;
    }

    /** Appends one reapply line per allowlisted preset (sorted, capped at APP_PRESET_MAX). Invalid entries vanish. */
    private static void addPresetCommands(int style, List<String> into, Map<String, Integer> presets) {
        if (presets == null || presets.isEmpty()) return;
        final java.util.TreeMap<String, Integer> sorted = new java.util.TreeMap<>();
        for (Map.Entry<String, Integer> e : presets.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) sorted.put(e.getKey(), e.getValue());
        }
        int n = 0;
        for (Map.Entry<String, Integer> e : sorted.entrySet()) {
            if (n >= APP_PRESET_MAX) break;
            final String line = linePerApp(style, e.getKey(), e.getValue());
            if (line == null) continue;
            if (n++ == 0) into.add(comment(style, "saved app presets (allowlist-checked; rateId 1=90 2=60 3=120 4=144 7=165)"));
            into.add(line);
        }
    }

    /**
     * v0.0.7: copy-only fix sheet for the Doctor rows that need action (DOC_WARN). Nothing here is ever executed
     * by the app. No-root (stock) and temporary-root (su) commands sit in clearly separate sections, and every
     * package name or value that enters a command is checked against the allowlists first (invalid entries are
     * omitted, so shell metacharacters can never reach a command).
     */
    static String doctorFixText(Vrr.Doctor d, int style, Map<String, Integer> presets) {
        final int st = scriptStyle(style);
        final String nl = st == SCRIPT_CMD ? "\r\n" : "\n";
        final List<String> out = new ArrayList<>();
        out.add(comment(st, "SmoothOS Doctor fix sheet — COPY ONLY (nothing runs automatically)"));
        if (d == null || d.warnings == 0) {
            out.add(comment(st, "No Doctor warning — nothing needs action."));
            return String.join(nl, out);
        }
        final List<String> noRoot = new ArrayList<>(), su = new ArrayList<>();
        final StringBuilder names = new StringBuilder();
        for (int r = 0; r < DOC_ROWS; ++r) {
            if (d.state[r] != DOC_WARN) continue;
            if (names.length() > 0) names.append("; ");
            names.append(r + 1).append(' ').append(DOCTOR_ROW_LABELS[r]);
            addWarnRowCommands(d, r, st, presets, noRoot, su);
        }
        out.add(comment(st, "Needs action: " + names));
        if (!noRoot.isEmpty()) {
            out.add(comment(st, sectionNoRoot()));
            out.addAll(noRoot);
        }
        if (!su.isEmpty()) {
            out.add(comment(st, sectionSu()));
            out.addAll(su);
        }
        return String.join(nl, out);
    }

    /** v0.1.1: the copy-only commands for one Doctor row that needs action (shared by the fix sheet and the row dialog). */
    private static void addWarnRowCommands(Vrr.Doctor d, int r, int st, Map<String, Integer> presets, List<String> noRoot, List<String> su) {
        switch (r) {
            case DOC_HELPER:
                noRoot.add(comment(st, "1. helper/su: connect the interpolation helper in the app (Connect tab -> Connect now) or grant temporary root (su)."));
                break;
            case DOC_TOUCH:
                noRoot.add(comment(st, "2. TouchIdle is on: without root, send the 120 Hz vote and leave refresh-rate defence on."));
                noRoot.add(lineVote(st, true));
                su.add(comment(st, "2. TouchIdle (temporary root): apply TouchIdle unlock in the app (TouchIdle unlock fold), then verify the mount and the four keys."));
                su.add(lineSuMount(st));
                su.add(lineSuConfig(st));
                break;
            case DOC_CONFIG:
                noRoot.add(comment(st, "3. oplus_vrr_config.json keys/mount: only temporary root (su) can inspect or fix them — see the su section."));
                su.add(comment(st, "3. oplus_vrr_config.json keys/mount: check the bind-mount and the four keys; apply TouchIdle unlock in the app if it is not mounted."));
                su.add(lineSuMount(st));
                su.add(lineSuConfig(st));
                break;
            case DOC_ACTIVE:
                noRoot.add(comment(st, "4. active mode is below the panel maximum: read the active mode, send the 120 Hz vote, and re-apply the saved presets below."));
                noRoot.add(lineActive(st));
                noRoot.add(lineVote(st, true));
                addPresetCommands(st, noRoot, presets);
                break;
            case DOC_SETTINGS: {
                noRoot.add(comment(st, "5. refresh-rate settings: read them, then apply only the safe resets below that match the warning."));
                final java.util.LinkedHashSet<String> fix = new java.util.LinkedHashSet<>();
                fix.add(lineSettingsRead(st));
                if (!padDisplayOk(d.pad)) fix.add(adbShell(st, "settings put global force_pad_floor_fps 0"));
                if (!rateDisplayOk(d.peak)) fix.add(adbShell(st, "settings delete system peak_refresh_rate"));
                if (!rateDisplayOk(d.min)) fix.add(adbShell(st, "settings delete system min_refresh_rate"));
                if (d.settingsNotes.contains("peak_low")) {
                    final int hz = Float.isNaN(d.maxHz) ? -1 : Math.round(d.maxHz);
                    if (hz >= 90 && hz <= 165) fix.add(adbShell(st, "settings put system peak_refresh_rate " + hz));
                    else fix.add(adbShell(st, "settings delete system peak_refresh_rate"));
                }
                if (d.settingsNotes.contains("min_high") || d.settingsNotes.contains("min_above"))
                    fix.add(adbShell(st, "settings put system min_refresh_rate 0"));
                noRoot.addAll(fix);
                break;
            }
            case DOC_VOTE:
                noRoot.add(comment(st, "6. the global 120 Hz vote conflicts with saved app presets: turn the vote off, then re-apply the saved presets (validated)."));
                noRoot.add(lineVote(st, false));
                addPresetCommands(st, noRoot, presets);
                break;
            case DOC_FPS:
                noRoot.add(comment(st, "7. displayed FPS: measure again with SurfaceFlinger timestats (enable, read & clear, then disable)."));
                noRoot.add(lineTimestatsEnable(st));
                noRoot.add(lineTimestatsDump(st));
                noRoot.add(lineTimestatsDisable(st));
                break;
            default:
                break;
        }
    }

    /** v0.1.1: read-only check commands for a Doctor row that is not warning (OK or unconfirmed). Copy only. */
    private static void addCheckRowCommands(int row, int st, Map<String, Integer> presets, List<String> noRoot, List<String> su) {
        switch (row) {
            case DOC_HELPER:
                noRoot.add(comment(st, "1. helper/su: connect the interpolation helper in the app (Connect tab -> Connect now)."));
                su.add(comment(st, "1. temporary root (su): allow SmoothOS in KernelSU, then check that su answers."));
                su.add(adbShell(st, "su -c id"));
                break;
            case DOC_TOUCH:
                noRoot.add(lineTouch(st));
                break;
            case DOC_CONFIG:
                noRoot.add(comment(st, "3. oplus_vrr_config.json keys/mount can only be read with temporary root (su) - see the su section."));
                su.add(lineSuMount(st));
                su.add(lineSuConfig(st));
                break;
            case DOC_ACTIVE:
                noRoot.add(lineActive(st));
                break;
            case DOC_SETTINGS:
                noRoot.add(lineSettingsRead(st));
                break;
            case DOC_VOTE:
                noRoot.add(comment(st, "6. global vote vs app presets: the app shows the vote it last sent; saved presets (validated) are listed below."));
                addPresetCommands(st, noRoot, presets);
                break;
            case DOC_FPS:
                noRoot.add(lineTimestatsEnable(st));
                noRoot.add(lineTimestatsDump(st));
                noRoot.add(lineTimestatsDisable(st));
                break;
            default:
                break;
        }
    }

    /**
     * v0.1.1: the copy-only command text for ONE Doctor row (the row detail dialog's [Copy this command] button).
     * A row that needs action gets its fix commands (same text as the fix sheet); an OK or unconfirmed row gets
     * read-only check commands. No-root and temporary-root (su) commands are in clearly separate sections.
     */
    static String doctorRowFixText(Vrr.Doctor d, int row, int style, Map<String, Integer> presets) {
        final int st = scriptStyle(style);
        final String nl = st == SCRIPT_CMD ? "\r\n" : "\n";
        final List<String> out = new ArrayList<>();
        out.add(comment(st, "SmoothOS Doctor row " + (row + 1) + " — COPY ONLY (nothing runs automatically)"));
        if (d == null || row < 0 || row >= DOC_ROWS) return String.join(nl, out);
        final List<String> noRoot = new ArrayList<>(), su = new ArrayList<>();
        if (d.state[row] == DOC_WARN) addWarnRowCommands(d, row, st, presets, noRoot, su);
        else addCheckRowCommands(row, st, presets, noRoot, su);
        if (!noRoot.isEmpty()) {
            out.add(comment(st, sectionNoRoot()));
            out.addAll(noRoot);
        }
        if (!su.isEmpty()) {
            out.add(comment(st, sectionSu()));
            out.addAll(su);
        }
        return String.join(nl, out);
    }

    /**
     * v0.1.1: everything the per-row Doctor dialog shows in one pure-Java text: the verdict, the evidence that was
     * really read, the plain-language explanation and caution from the Glossary, and the copy-only command.
     */
    static String docRowDialogText(Vrr.Doctor d, int row, String timestatsNote, int style, Map<String, Integer> presets) {
        if (d == null || row < 0 || row >= DOC_ROWS) return "";
        final StringBuilder b = new StringBuilder();
        b.append(Lang.s("s_doc_dialog_state")).append(": ").append(docStateText(d.state[row])).append('\n');
        b.append(Lang.s("s_doc_dialog_evidence")).append(": ").append(docDetailText(d, row, timestatsNote)).append('\n');
        final String[] terms = Glossary.termsForDocRow(row);
        if (terms.length > 0) {
            b.append('\n').append(Lang.s("s_doc_dialog_about")).append('\n');
            for (String id : terms) {
                b.append("• ").append(Glossary.name(id)).append(" — ").append(Glossary.core(id)).append('\n');
                b.append("   ").append(Lang.s("s_glossary_caveat")).append(": ").append(Glossary.caveat(id)).append('\n');
            }
        }
        b.append('\n').append(Lang.s("s_doc_dialog_cmd")).append('\n');
        b.append(doctorRowFixText(d, row, style, presets));
        return b.toString();
    }

    /** The commands a user can paste into Windows CMD (findstr, quote-safe), PowerShell, or bash. */
    static String cmdText() {
        return String.join("\r\n",
                ":: SmoothOS - Windows CMD (findstr, quote-safe)",
                ":: " + sectionNoRoot(),
                ":: 1) TouchIdle state",
                "adb shell \"dumpsys oplus_vrr_service\" | findstr /I \"TouchIdle mEnable mTimeOut mLowestRate\"",
                ":: 2) VRR config keys",
                "adb shell \"grep -E 'touch_idle|hw_enable|sw_enable|touch_frame_change' /my_product/etc/oplus_vrr_config.json\"",
                ":: 3) 120 Hz vote (on / off)",
                "adb shell \"service call oplusscreenmode 4 i32 1 i32 3\"",
                "adb shell \"service call oplusscreenmode 4 i32 0 i32 3\"",
                ":: 4) refresh-rate settings",
                "adb shell \"settings get global force_pad_floor_fps\"",
                "adb shell \"settings get system peak_refresh_rate\"",
                "adb shell \"settings get system min_refresh_rate\"",
                "adb shell \"settings get system user_refresh_rate\"",
                "adb shell \"settings get secure oplus_customize_screen_refresh_rate\"",
                ":: 6) per-app rate (ColorOS 17 transaction 12: 1=90 2=60 3=120 4=144 7=165, 0=release)",
                "adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 3\"",
                "adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 0\"",
                ":: 7) actual active display mode",
                "adb shell \"cmd display get-active-mode 0\"",
                ":: 8) display mode votes (dumpsys display)",
                "adb shell \"dumpsys display\" | findstr /I \"mActiveModeId mDefaultModeId PRIORITY_\"",
                ":: 9) SurfaceFlinger timestats (real displayed refresh rate)",
                "adb shell \"dumpsys SurfaceFlinger --timestats -enable\"",
                "adb shell \"dumpsys SurfaceFlinger --timestats -dump -clear\" | findstr /I \"displayRefreshRate\"",
                ":: " + sectionSu(),
                ":: 5) temporary root (su): mount state, apply check, restore",
                "adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\"",
                "adb shell \"su -c 'nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json'\" | findstr /I \"touch_idle hw_enable sw_enable touch_frame_change\"",
                "adb shell \"su -c 'nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json'\"");
    }

    static String powershellText() {
        return String.join("\n",
                "# SmoothOS - PowerShell",
                "# " + sectionNoRoot(),
                "# 1) TouchIdle state",
                "adb shell 'dumpsys oplus_vrr_service' | Select-String -Pattern 'TouchIdle','mEnable','mTimeOut','mLowestRate'",
                "# 2) VRR config keys",
                "adb shell 'grep -E \"touch_idle|hw_enable|sw_enable|touch_frame_change\" /my_product/etc/oplus_vrr_config.json'",
                "# 3) 120 Hz vote (on / off)",
                "adb shell 'service call oplusscreenmode 4 i32 1 i32 3'",
                "adb shell 'service call oplusscreenmode 4 i32 0 i32 3'",
                "# 4) refresh-rate settings",
                "adb shell 'settings get global force_pad_floor_fps'",
                "adb shell 'settings get system peak_refresh_rate'",
                "adb shell 'settings get system min_refresh_rate'",
                "adb shell 'settings get system user_refresh_rate'",
                "adb shell 'settings get secure oplus_customize_screen_refresh_rate'",
                "# 6) per-app rate (ColorOS 17 transaction 12: 1=90 2=60 3=120 4=144 7=165, 0=release)",
                "adb shell 'service call oplusscreenmode 12 s16 com.example.game i32 3'",
                "adb shell 'service call oplusscreenmode 12 s16 com.example.game i32 0'",
                "# 7) actual active display mode",
                "adb shell 'cmd display get-active-mode 0'",
                "# 8) display mode votes (dumpsys display)",
                "adb shell 'dumpsys display' | Select-String -Pattern 'mActiveModeId','mDefaultModeId','PRIORITY_'",
                "# 9) SurfaceFlinger timestats (real displayed refresh rate)",
                "adb shell 'dumpsys SurfaceFlinger --timestats -enable'",
                "adb shell 'dumpsys SurfaceFlinger --timestats -dump -clear' | Select-String -Pattern 'displayRefreshRate'",
                "# " + sectionSu(),
                "# 5) temporary root (su): mount state, apply check, restore",
                "adb shell 'su -c \"nsenter -t 1 -m mount | grep oplus_vrr_config\"'",
                "adb shell 'su -c \"nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json\"' | Select-String -Pattern 'touch_idle','hw_enable','sw_enable','touch_frame_change'",
                "adb shell 'su -c \"nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json\"'");
    }

    static String shellText() {
        return String.join("\n",
                "# SmoothOS - bash / zsh / Linux / macOS / Android shell",
                "# " + sectionNoRoot(),
                "# 1) TouchIdle state",
                "adb shell \"dumpsys oplus_vrr_service | grep -E 'TouchIdle|mEnable|mTimeOut|mLowestRate'\"",
                "# 2) VRR config keys",
                "adb shell \"grep -E 'touch_idle|hw_enable|sw_enable|touch_frame_change' /my_product/etc/oplus_vrr_config.json\"",
                "# 3) 120 Hz vote (on / off)",
                "adb shell \"service call oplusscreenmode 4 i32 1 i32 3\"",
                "adb shell \"service call oplusscreenmode 4 i32 0 i32 3\"",
                "# 4) refresh-rate settings",
                "adb shell \"settings get global force_pad_floor_fps\"",
                "adb shell \"settings get system peak_refresh_rate\"",
                "adb shell \"settings get system min_refresh_rate\"",
                "adb shell \"settings get system user_refresh_rate\"",
                "adb shell \"settings get secure oplus_customize_screen_refresh_rate\"",
                "# 6) per-app rate (ColorOS 17 transaction 12: 1=90 2=60 3=120 4=144 7=165, 0=release)",
                "adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 3\"",
                "adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 0\"",
                "# 7) actual active display mode",
                "adb shell \"cmd display get-active-mode 0\"",
                "# 8) display mode votes (dumpsys display)",
                "adb shell \"dumpsys display | grep -E 'mActiveModeId|mDefaultModeId|PRIORITY_'\"",
                "# 9) SurfaceFlinger timestats (real displayed refresh rate)",
                "adb shell \"dumpsys SurfaceFlinger --timestats -enable\"",
                "adb shell \"dumpsys SurfaceFlinger --timestats -dump -clear | grep -m 4 -i displayRefreshRate\"",
                "# " + sectionSu(),
                "# 5) temporary root (su): mount state, apply check, restore",
                "adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\"",
                "adb shell \"su -c 'nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json' | grep -E 'touch_idle|hw_enable|sw_enable|touch_frame_change'\"",
                "adb shell \"su -c 'nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json'\"");
    }

    private Vrr() {
    }
}
