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
 * {@code dumpsys oplus_vrr_service}, strict validation of backed-up settings, masking of diagnostics,
 * and the command builders (Windows CMD, PowerShell, shell) with injection defence.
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

    static final String K_FORCE_PAD = "force_pad_floor_fps";
    static final String K_PEAK = "peak_refresh_rate";
    static final String K_MIN = "min_refresh_rate";
    static final String K_USER = "user_refresh_rate";
    static final String K_OPLUS = "oplus_customize_screen_refresh_rate";
    static final String[] SETTING_KEYS = {K_FORCE_PAD, K_PEAK, K_MIN, K_USER, K_OPLUS};

    static final int OP_VOTE_ON = 1, OP_VOTE_OFF = 2, OP_SETTINGS_GET = 3, OP_SETTINGS_PUT = 4, OP_DUMPSYS_VRR = 5, OP_SETTINGS_RESTORE = 6;

    static final String PACKAGE = "dev.warage.smoothos";
    static final int SCHEMA = 1;
    static final String[] THEMES = {"system", "light", "dark"};
    static final String[] LANGUAGES = {"system", "ko", "en", "zh-CN", "zh-TW", "ja", "th"};
    /** Cold/warm window of the automatic re-vote budget. */
    static final long VOTE_WINDOW_MS = 10 * 60 * 1000L;
    static final int VOTES_PER_WINDOW = 8;
    static final int BATTERY_FLOOR = 15;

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
            if (depth > 40) throw err("depth");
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
                    if (n.obj.containsKey(k.str)) throw err("duplicate:" + k.str);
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
                    b.append(c);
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
                        if (i + 4 > s.length()) throw err("unicode");
                        final String h = s.substring(i, i + 4);
                        if (!h.matches("[0-9a-fA-F]{4}")) throw err("unicode");
                        b.append((char) Integer.parseInt(h, 16));
                        i += 4;
                        break;
                    }
                    default: throw err("escape");
                }
            }
            n.str = b.toString();
            n.end = i;
            return n;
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
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "TouchIdle\\s+switch\\s*:\\s*(true|false)\\s+hw\\s*:\\s*(true|false)\\s+sw\\s*:\\s*(true|false)(?:\\s+adfr\\s*:\\s*(true|false))?").matcher(d);
        if (m.find()) {
            s.parsed = true;
            s.touchIdleSwitch = flag(m, 1);
            s.hw = flag(m, 2);
            s.sw = flag(m, 3);
            s.adfr = flag(m, 4);
        }
        final int at = d.indexOf("TouchIdleBean");
        if (at >= 0) {
            final String b = d.substring(at, Math.min(d.length(), at + 600));
            m = java.util.regex.Pattern.compile("mEnable=(true|false)").matcher(b);
            if (m.find()) {
                s.parsed = true;
                s.beanEnable = flag(m, 1);
            }
            m = java.util.regex.Pattern.compile("mHwEnable=(true|false)").matcher(b);
            if (m.find()) s.beanHw = flag(m, 1);
            m = java.util.regex.Pattern.compile("mSwEnable=(true|false)").matcher(b);
            if (m.find()) s.beanSw = flag(m, 1);
            m = java.util.regex.Pattern.compile("mTimeOut=(\\d{1,6})").matcher(b);
            if (m.find()) s.timeout = Integer.parseInt(m.group(1));
            m = java.util.regex.Pattern.compile("mLowestRate=(\\d{1,3})").matcher(b);
            if (m.find()) s.lowestRate = Integer.parseInt(m.group(1));
        }
        m = java.util.regex.Pattern.compile("ConfigSource\\s*=\\s*(\\S+)").matcher(d);
        if (m.find()) s.configSource = m.group(1);
        m = java.util.regex.Pattern.compile("SystemSource\\s*=\\s*(\\S+)").matcher(d);
        if (m.find()) s.systemSource = m.group(1);
        m = java.util.regex.Pattern.compile("DataSource\\s*=\\s*(\\S+)").matcher(d);
        if (m.find()) s.dataSource = m.group(1);
        return s;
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
        if (K_FORCE_PAD.equals(key)) return value.matches("([0-9]{1,3})") && Integer.parseInt(value) <= 120;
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

    // ------------------------------------------------------------------ settings backup JSON

    static final class Config {
        String theme = "system", language = "system";
        boolean updatePopup = true, autoRevote = true;
        int revoteCooldownSec = 20;
        int forcePadFloorFps = 0;
        int peakRefreshRate = 0, minRefreshRate = 0, userRefreshRate = 0;
        int oplusCustomizeScreenRefreshRate = 0;
    }

    static final class Backup {
        boolean ok;
        String error = "";
        Config config = new Config();
    }

    private static boolean control(String s) {
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c < 0x20 || c == 0x7f) return true;
        }
        return false;
    }

    private static int integer(Node n, String field, int min, int max, Backup out) {
        if (n.kind != 'n' || !n.num.matches("-?[0-9]{1,4}")) {
            out.error = "field:" + field + ":not_integer";
            return 0;
        }
        final int v = Integer.parseInt(n.num);
        if (v < min || v > max) {
            out.error = "field:" + field + ":range";
            return 0;
        }
        return v;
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

    /** Parses a settings backup with per-field strict checks; anything unexpected is refused whole. */
    static Backup parseBackup(String json) {
        final Backup out = new Backup();
        if (json == null || json.isEmpty()) {
            out.error = "empty";
            return out;
        }
        if (json.length() > 65536) {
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
            if (!Arrays.asList(FIELDS).contains(k)) {
                out.error = "unknown_field:" + (control(k) ? "?" : k);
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
        out.ok = true;
        return out;
    }

    private static String q(String s) {
        final StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static String exportBackup(Config c) {
        return "{\n"
                + "  \"schema\": " + SCHEMA + ",\n"
                + "  \"app\": \"SmoothOS\",\n"
                + "  \"package\": " + q(PACKAGE) + ",\n"
                + "  \"theme\": " + q(c.theme) + ",\n"
                + "  \"language\": " + q(c.language) + ",\n"
                + "  \"updatePopup\": " + c.updatePopup + ",\n"
                + "  \"autoRevote\": " + c.autoRevote + ",\n"
                + "  \"revoteCooldownSec\": " + c.revoteCooldownSec + ",\n"
                + "  \"forcePadFloorFps\": " + c.forcePadFloorFps + ",\n"
                + "  \"peakRefreshRate\": " + c.peakRefreshRate + ",\n"
                + "  \"minRefreshRate\": " + c.minRefreshRate + ",\n"
                + "  \"userRefreshRate\": " + c.userRefreshRate + ",\n"
                + "  \"oplusCustomizeScreenRefreshRate\": " + c.oplusCustomizeScreenRefreshRate + "\n"
                + "}";
    }

    // ------------------------------------------------------------------ automatic re-vote rule

    /**
     * Whether to send the 120 Hz vote again now. A drop below 75% of the panel's maximum (120 on OPD2515),
     * with the screen on and interpolation running, invites a vote after the cooldown. Battery below 15%
     * (while not charging) and more than VOTES_PER_WINDOW votes in VOTE_WINDOW_MS hold it back.
     */
    static boolean shouldRevote(boolean autoRevote, boolean running, boolean screenOn,
                                float currentHz, float maxHz, int batteryPct, boolean charging,
                                long nowMs, long lastVoteAt, long windowStart, int votesInWindow, int cooldownSec) {
        if (!autoRevote || !running || !screenOn) return false;
        if (maxHz < 90f || currentHz <= 0f) return false;
        if (currentHz >= maxHz * 0.75f) return false;
        if (batteryPct >= 0 && batteryPct < BATTERY_FLOOR && !charging) return false;
        final int cool = Math.max(5, Math.min(600, cooldownSec));
        if (lastVoteAt > 0 && nowMs - lastVoteAt < cool * 1000L) return false;
        if (windowStart <= 0 || nowMs - windowStart > VOTE_WINDOW_MS) return true; // a fresh window
        return votesInWindow < VOTES_PER_WINDOW;
    }

    // ------------------------------------------------------------------ diagnostics masking

    /** Removes things nobody should paste into an issue: serials, MACs, SSIDs, IPv4, e-mails, tokens, long hex. */
    static String mask(String s) {
        if (s == null) return "";
        String t = s;
        t = t.replaceAll("(?i)\\b([0-9a-f]{2}:){5}[0-9a-f]{2}\\b", "[mac]");
        t = t.replaceAll("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b", "[ip]");
        t = t.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "[email]");
        t = t.replaceAll("(?i)\\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{10,}\\b", "[token]");
        t = t.replaceAll("(?i)\\b(?:sk|pk|rk)-[A-Za-z0-9_-]{12,}\\b", "[token]");
        t = t.replaceAll("(?i)\\bBearer\\s+[A-Za-z0-9._~+/-]{8,}=*", "Bearer [token]");
        t = t.replaceAll("(?i)\\b(serial(?:no|number)?|imei|meid|android_id|ssid|bssid|wifi(?:[_ ]?(?:name|ssid|mac))?|token|password|passwd|secret|api[_ ]?key|access[_ ]?key)\\b(\\s*[:=]\\s*)(\"[^\"]*\"|'[^']*'|\\S+)", "$1$2[masked]");
        t = t.replaceAll("(?<!\\d)\\d{15,17}(?!\\d)", "[number]"); // IMEI-like long digit runs
        t = t.replaceAll("\\b[0-9a-fA-F]{24,}\\b", "[hex]");
        t = t.replaceAll("\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b", "[id]");
        return t;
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
        return s.matches(".*[;&|`$<>\\\"'\\r\\n\\t\\x00].*") || s.contains("$(") || s.contains("..");
    }

    /** The commands a user can paste into Windows CMD (findstr, quote-safe), PowerShell, or bash. */
    static String cmdText() {
        return String.join("\r\n",
                ":: SmoothOS - Windows CMD (findstr, quote-safe)",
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
                ":: 5) temporary root (su): mount state, apply check, restore",
                "adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\"",
                "adb shell \"su -c 'nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json'\" | findstr /I \"touch_idle hw_enable sw_enable touch_frame_change\"",
                "adb shell \"su -c 'nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json'\"");
    }

    static String powershellText() {
        return String.join("\n",
                "# SmoothOS - PowerShell",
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
                "# 5) temporary root (su): mount state, apply check, restore",
                "adb shell 'su -c \"nsenter -t 1 -m mount | grep oplus_vrr_config\"'",
                "adb shell 'su -c \"nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json\"' | Select-String -Pattern 'touch_idle','hw_enable','sw_enable','touch_frame_change'",
                "adb shell 'su -c \"nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json\"'");
    }

    static String shellText() {
        return String.join("\n",
                "# SmoothOS - bash / zsh / Linux / macOS / Android shell",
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
                "# 5) temporary root (su): mount state, apply check, restore",
                "adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\"",
                "adb shell \"su -c 'nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json' | grep -E 'touch_idle|hw_enable|sw_enable|touch_frame_change'\"",
                "adb shell \"su -c 'nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json'\"");
    }

    private Vrr() {
    }
}
