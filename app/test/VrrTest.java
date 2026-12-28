package dev.warage.smoothos;

/** Pure-JVM checks for SmoothOS's ColorOS 17 VRR work: patch, dumpsys parser, settings schema, masking, commands. */
public class VrrTest {
    private static int checks;

    private static void is(Object got, Object want) {
        ++checks;
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(got + " instead of " + want);
    }

    private static void yes(boolean b, String what) {
        ++checks;
        if (!b) throw new AssertionError(what);
    }

    private static void no(boolean b, String what) {
        ++checks;
        if (b) throw new AssertionError(what);
    }

    private static final String STOCK = "{\n"
            + "  \"touch_idle\": true,\n"
            + "  \"darkmode_enable\": false,\n"
            + "  \"hw_enable\": true,\n"
            + "  \"sw_enable\": true,\n"
            + "  \"mvt_enable\": true,\n"
            + "  \"timeout\": 3500,\n"
            + "  \"touch_frame_change\": true,\n"
            + "  \"strategy\": { \"note\": \"touch_idle:true in a string stays\" },\n"
            + "  \"hw_lowest_rate\": 60\n"
            + "}";

    private static void patch() {
        final Vrr.Patch p = Vrr.patch(STOCK);
        yes(p.ok, "stock patch ok: " + p.error);
        is(p.changed.size(), 4);
        is(p.missing.size(), 0);
        yes(p.json.contains("\"touch_idle\": false"), "touch_idle false");
        yes(p.json.contains("\"hw_enable\": false"), "hw_enable false");
        yes(p.json.contains("\"sw_enable\": false"), "sw_enable false");
        yes(p.json.contains("\"touch_frame_change\": false"), "touch_frame_change false");
        // Everything else stays byte for byte.
        yes(p.json.contains("\"mvt_enable\": true"), "other switch untouched");
        yes(p.json.contains("\"timeout\": 3500"), "timeout untouched");
        yes(p.json.contains("\"strategy\": { \"note\": \"touch_idle:true in a string stays\" }"), "string untouched");
        yes(p.json.contains("\"hw_lowest_rate\": 60"), "extra key untouched");
        is(p.json.length(), STOCK.length() + 4);
        // Idempotent.
        final Vrr.Patch again = Vrr.patch(p.json);
        yes(again.ok, "second patch ok");
        is(again.json, p.json);
        is(again.changed.size(), 0);

        // A missing key aborts safely.
        final Vrr.Patch missing = Vrr.patch(STOCK.replace("  \"hw_enable\": true,\n", ""));
        no(missing.ok, "missing key refuses");
        is(missing.error, "missing:hw_enable");
        is(missing.missing.size(), 1);
        is(missing.json, "");

        // A key that is not a boolean aborts safely (hard-coded assumption forbidden).
        final Vrr.Patch type = Vrr.patch(STOCK.replace("\"touch_idle\": true", "\"touch_idle\": 1"));
        no(type.ok, "non-boolean refuses");
        is(type.error, "not_boolean:touch_idle");

        // A nested look-alike does not count as the top-level key.
        final Vrr.Patch nested = Vrr.patch("{\"x\":{\"touch_idle\":true},\"hw_enable\":true,\"sw_enable\":true,\"touch_frame_change\":true}");
        no(nested.ok, "nested key refused");
        yes(nested.error.startsWith("missing:"), "lists missing top-level keys");

        // Malformed JSON, trailing bytes, duplicates and non-objects are refused.
        no(Vrr.patch(STOCK.substring(0, STOCK.length() - 2)).ok, "truncated json");
        no(Vrr.patch(STOCK + " x").ok, "trailing garbage");
        no(Vrr.patch("[1,2,3]").ok, "array root");
        no(Vrr.patch("").ok, "empty");
        no(Vrr.patch(null).ok, "null");
        no(Vrr.patch("{\"touch_idle\":true,\"touch_idle\":false,\"hw_enable\":true,\"sw_enable\":true,\"touch_frame_change\":true}").ok, "duplicate key");
        no(Vrr.patch("{\"touch_idle\": true, \"hw_enable\": true, \"sw_enable\": true, \"touch_frame_change\": true, \"x\": \"a\u0001b\"}").ok, "raw control char in string");

        final Vrr.Patch ins = Vrr.inspect(STOCK);
        yes(ins.ok, "inspect ok");
        is(ins.values.get("touch_idle"), "true");
        is(ins.values.get("hw_enable"), "true");
        is(ins.missing.size(), 0);
        final Vrr.Patch insMissing = Vrr.inspect("{\"touch_idle\": false, \"sw_enable\": \"x\"}");
        yes(insMissing.ok, "inspect still parses");
        is(insMissing.values.get("touch_idle"), "false");
        is(insMissing.values.get("hw_enable"), "missing");
        is(insMissing.values.get("sw_enable"), "non-boolean");
    }

    private static void dumpsys() {
        final String d = "OplusRefreshRateService\n"
                + "  ConfigSource = SYSTEM_CONFIG\n"
                + "  SystemSource = /my_product/etc/oplus_vrr_config.json\n"
                + "  DataSource = data/system/oplus_vrr_config.json\n"
                + "  TouchIdle switch: true hw: true sw: true adfr: true\n"
                + "  TouchIdleBean: TouchIdleBean{ mEnable=true, mHwEnable=true, mSwEnable=true, mTimeOut=3500, mLowestRate=60 }\n";
        final Vrr.VrrState s = Vrr.parseDumpsys(d);
        yes(s.parsed, "dumpsys parsed");
        is(s.touchIdleSwitch, Boolean.TRUE);
        is(s.hw, Boolean.TRUE);
        is(s.sw, Boolean.TRUE);
        is(s.adfr, Boolean.TRUE);
        is(s.beanEnable, Boolean.TRUE);
        is(s.beanHw, Boolean.TRUE);
        is(s.beanSw, Boolean.TRUE);
        is(s.timeout, 3500);
        is(s.lowestRate, 60);
        is(s.configSource, "SYSTEM_CONFIG");
        is(s.systemSource, "/my_product/etc/oplus_vrr_config.json");
        is(s.dataSource, "data/system/oplus_vrr_config.json");

        final Vrr.VrrState after = Vrr.parseDumpsys("TouchIdle switch: false hw: false sw: false adfr: false\nTouchIdleBean: TouchIdleBean{ mEnable=false, mTimeOut=3500, mLowestRate=60 }");
        is(after.touchIdleSwitch, Boolean.FALSE);
        is(after.beanEnable, Boolean.FALSE);
        is(after.adfr, Boolean.FALSE);

        final Vrr.VrrState none = Vrr.parseDumpsys("nothing here");
        no(none.parsed, "no TouchIdle lines -> not parsed");
        is(none.timeout, -1);
        no(Vrr.parseDumpsys(null).parsed, "null");
    }

    private static void settings() {
        yes(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "0"), "floor 0");
        yes(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "60"), "floor 60");
        no(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "120"), "floor 120 refused");
        no(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "60; rm -rf /"), "semicolon refused");
        yes(Vrr.validSettingValue(Vrr.K_PEAK, "120"), "peak 120");
        yes(Vrr.validSettingValue(Vrr.K_PEAK, "120.00001"), "peak decimal");
        no(Vrr.validSettingValue(Vrr.K_PEAK, "165.1"), "over 165 refused");
        no(Vrr.validSettingValue(Vrr.K_MIN, "-1"), "negative refused");
        no(Vrr.validSettingValue(Vrr.K_USER, "120\n"), "newline refused");
        no(Vrr.validSettingValue(Vrr.K_USER, "$(reboot)"), "substitution refused");
        no(Vrr.validSettingValue(Vrr.K_USER, "120'"), "quote refused");
        no(Vrr.validSettingValue(Vrr.K_OPLUS, "8"), "oplus 8 refused");
        yes(Vrr.validSettingValue(Vrr.K_OPLUS, "3"), "oplus 3");
        no(Vrr.validSettingValue("other_key", "1"), "unknown key");
        no(Vrr.validSettingValue(null, "1"), "null key");

        is(Vrr.namespaceOf(Vrr.K_FORCE_PAD), "global");
        is(Vrr.namespaceOf(Vrr.K_PEAK), "system");
        is(Vrr.namespaceOf(Vrr.K_OPLUS), "secure");
        is(Vrr.namespaceOf("x"), "");

        final String[] put = Vrr.settingsPutArgv(Vrr.K_FORCE_PAD, "60");
        yes(put != null, "argv for valid put");
        is(String.join(" ", put), "/system/bin/settings put global force_pad_floor_fps 60");
        yes(Vrr.settingsPutArgv(Vrr.K_PEAK, "120;id") == null, "invalid value gives no argv");
        yes(Vrr.settingsPutArgv("x", "1") == null, "unknown key gives no argv");
        final String[] vote = Vrr.voteArgv(true);
        is(String.join(" ", vote), "/system/bin/service call oplusscreenmode 4 i32 1 i32 3");
        is(String.join(" ", Vrr.voteArgv(false)), "/system/bin/service call oplusscreenmode 4 i32 0 i32 3");

        // Quoting and command safety.
        is(Vrr.shQuote("abc"), "'abc'");
        is(Vrr.shQuote("a'b"), "'a'\\''b'");
        boolean threw = false;
        try {
            Vrr.shQuote("a\0b");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        yes(threw, "NUL rejected by shQuote");
        yes(Vrr.cmdSafe("dumpsys oplus_vrr_service"), "cmdSafe normal");
        yes(Vrr.cmdSafe("findstr /I TouchIdle mEnable"), "cmdSafe with spaces");
        no(Vrr.cmdSafe("a\" & del *"), "cmdSafe rejects quote and ampersand");
        no(Vrr.cmdSafe("a\nb"), "cmdSafe rejects newline");
        yes(Vrr.looksLikeInjection("60; reboot"), "semicolon flagged");
        yes(Vrr.looksLikeInjection("$(reboot)"), "substitution flagged");
        yes(Vrr.looksLikeInjection("../../etc/passwd"), "traversal flagged");
        no(Vrr.looksLikeInjection("120.00001"), "plain number not injection");

        final String cmd = Vrr.cmdText(), ps = Vrr.powershellText(), sh = Vrr.shellText();
        yes(cmd.contains("findstr /I \"TouchIdle mEnable mTimeOut mLowestRate\""), "CMD findstr present");
        yes(cmd.contains("adb shell \"service call oplusscreenmode 4 i32 1 i32 3\""), "CMD vote quote-safe");
        yes(cmd.contains("adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\""), "CMD mount check quote-safe");
        yes(cmd.contains("adb shell \"su -c 'nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json'\""), "CMD restore");
        yes(ps.contains("Select-String"), "PowerShell present");
        yes(ps.contains("service call oplusscreenmode 4 i32 1 i32 3"), "PowerShell vote");
        yes(sh.contains("adb shell \"dumpsys oplus_vrr_service | grep"), "shell present");
        yes(cmd.contains("\r\n") && !ps.contains("\r\n"), "CMD uses CRLF, PS does not");
    }

    private static void backup() {
        final Vrr.Config c = new Vrr.Config();
        c.theme = "dark";
        c.language = "ja";
        c.updatePopup = false;
        c.autoRevote = true;
        c.revoteCooldownSec = 45;
        c.forcePadFloorFps = 60;
        c.peakRefreshRate = 120;
        c.minRefreshRate = 60;
        c.userRefreshRate = 120;
        c.oplusCustomizeScreenRefreshRate = 3;
        final String json = Vrr.exportBackup(c);
        final Vrr.Backup b = Vrr.parseBackup(json);
        yes(b.ok, "roundtrip ok: " + b.error);
        is(b.config.theme, "dark");
        is(b.config.language, "ja");
        is(b.config.updatePopup, false);
        is(b.config.autoRevote, true);
        is(b.config.revoteCooldownSec, 45);
        is(b.config.forcePadFloorFps, 60);
        is(b.config.peakRefreshRate, 120);
        is(b.config.minRefreshRate, 60);
        is(b.config.userRefreshRate, 120);
        is(b.config.oplusCustomizeScreenRefreshRate, 3);
        is(Vrr.exportBackup(b.config), json);

        final Vrr.Config d = new Vrr.Config();
        yes(Vrr.parseBackup(Vrr.exportBackup(d)).ok, "defaults roundtrip");

        // Strict refusals.
        no(Vrr.parseBackup(json.replace("\"dark\"", "\"purple\"")).ok, "bad theme");
        no(Vrr.parseBackup(json.replace("\"theme\": \"dark\"", "\"theme\": \"dark\\u0007\"")).ok, "control char in theme");
        no(Vrr.parseBackup(json.replace("\"ja\"", "\"日本語\"")).ok, "bad language");
        no(Vrr.parseBackup(json.replace("\"revoteCooldownSec\": 45", "\"revoteCooldownSec\": 4")).ok, "cooldown low");
        no(Vrr.parseBackup(json.replace("\"revoteCooldownSec\": 45", "\"revoteCooldownSec\": 601")).ok, "cooldown high");
        no(Vrr.parseBackup(json.replace("\"revoteCooldownSec\": 45", "\"revoteCooldownSec\": 4.5")).ok, "cooldown float");
        no(Vrr.parseBackup(json.replace("\"revoteCooldownSec\": 45", "\"revoteCooldownSec\": \"45\"")).ok, "cooldown string");
        no(Vrr.parseBackup(json.replace("\"forcePadFloorFps\": 60", "\"forcePadFloorFps\": 120")).ok, "floor 120");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": 166")).ok, "peak range");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": -1")).ok, "peak negative");
        no(Vrr.parseBackup(json.replace("\"oplusCustomizeScreenRefreshRate\": 3", "\"oplusCustomizeScreenRefreshRate\": 8")).ok, "oplus range");
        no(Vrr.parseBackup(json.replace("\"minRefreshRate\": 60", "\"minRefreshRate\": 144")).ok, "min above peak");
        no(Vrr.parseBackup(json.replace("\"updatePopup\": false", "\"updatePopup\": 0")).ok, "bool as number");
        no(Vrr.parseBackup(json.replace("\"schema\": 1", "\"schema\": 2")).ok, "schema");
        no(Vrr.parseBackup(json.replace("\"app\": \"SmoothOS\"", "\"app\": \"Other\"")).ok, "app");
        no(Vrr.parseBackup(json.replace("\"package\": \"dev.warage.smoothos\"", "\"package\": \"x\"")).ok, "package");
        no(Vrr.parseBackup(json.replace("\"theme\": \"dark\",", "\"theme\": \"dark\", \"extra\": 1,")).ok, "unknown field");
        no(Vrr.parseBackup("{\"schema\":1}").ok, "missing fields");
        no(Vrr.parseBackup("").ok, "empty");
        no(Vrr.parseBackup(null).ok, "null");
        no(Vrr.parseBackup("[]").ok, "array");
        no(Vrr.parseBackup(json + " trailing").ok, "trailing");
        no(Vrr.parseBackup(json.replace("\"dark\"", "\"dark\", \"theme\": \"light\"")).ok, "duplicate");
        no(Vrr.parseBackup(json).ok == false, "valid still ok");
        final StringBuilder big = new StringBuilder(json);
        while (big.length() <= 65536) big.append(' ');
        no(Vrr.parseBackup(big.toString()).ok, "too long");
    }

    private static void revote() {
        final long now = 1_000_000_000L;
        // 120Hz panel dropped to 60Hz, running, screen on, battery fine: vote.
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, 0, 0, 0, 20), "drop -> revote");
        // exact cooldown boundary
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now - 10_000, now - 60_000, 1, 20), "in cooldown");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now - 20_000, now - 60_000, 1, 20), "after cooldown");
        // not dropped
        no(Vrr.shouldRevote(true, true, true, 120f, 120f, 80, false, now, 0, 0, 0, 20), "120 fine");
        no(Vrr.shouldRevote(true, true, true, 90f, 120f, 80, false, now, 0, 0, 0, 20), "90 is 75% threshold");
        yes(Vrr.shouldRevote(true, true, true, 89.9f, 120f, 80, false, now, 0, 0, 0, 20), "below 75%");
        // toggles and safety
        no(Vrr.shouldRevote(false, true, true, 60f, 120f, 80, false, now, 0, 0, 0, 20), "auto off");
        no(Vrr.shouldRevote(true, false, true, 60f, 120f, 80, false, now, 0, 0, 0, 20), "not running");
        no(Vrr.shouldRevote(true, true, false, 60f, 120f, 80, false, now, 0, 0, 0, 20), "screen off");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 10, false, now, 0, 0, 0, 20), "battery low");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 10, true, now, 0, 0, 0, 20), "battery low but charging");
        no(Vrr.shouldRevote(true, true, true, 60f, 60f, 80, false, now, 0, 0, 0, 20), "60Hz panel");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now - 60_000, now - 60_000, Vrr.VOTES_PER_WINDOW, 20), "window budget exhausted");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now - 60_000, now - Vrr.VOTE_WINDOW_MS - 1, Vrr.VOTES_PER_WINDOW, 20), "new window resets budget");
        // cooldown clamped to 5..600
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now - 1000, 0, 0, 1), "cooldown never under 5s");
    }

    private static void mask() {
        final String raw = "TouchIdle switch: true hw: true sw: true adfr: true\n"
                + "mTimeOut=3500 mLowestRate=60 peak_refresh_rate: 120.00001\n"
                + "Serial: R58N1234567AB wifi: MyHomeNet ssid=\"Home Wi-Fi\" mac 01:23:45:67:89:ab\n"
                + "ip 192.168.0.23 mail seongug@example.com token=ghp_abcdefghijklmnop12345 Bearer abcdef123456\n"
                + "imei 356938035643809 hex 0123456789abcdef0123456789abcdef uuid 123e4567-e89b-12d3-a456-426614174000 password: hunter2\n";
        final String m = Vrr.mask(raw);
        no(m.contains("01:23:45:67:89:ab"), "mac masked");
        no(m.contains("192.168.0.23"), "ip masked");
        no(m.contains("seongug@example.com"), "mail masked");
        no(m.contains("ghp_abcdefghijklmnop12345"), "gh token masked");
        no(m.contains("abcdef123456"), "bearer masked");
        no(m.contains("356938035643809"), "imei masked");
        no(m.contains("0123456789abcdef0123456789abcdef"), "hex masked");
        no(m.contains("123e4567-e89b-12d3-a456-426614174000"), "uuid masked");
        no(m.contains("R58N1234567AB"), "serial masked");
        no(m.contains("MyHomeNet"), "ssid masked");
        no(m.contains("Home Wi-Fi"), "quoted ssid masked");
        no(m.contains("hunter2"), "password masked");
        yes(m.contains("TouchIdle switch: true hw: true sw: true adfr: true"), "TouchIdle line kept");
        yes(m.contains("mTimeOut=3500"), "timeout kept");
        yes(m.contains("peak_refresh_rate: 120.00001"), "rate kept");
        is(Vrr.mask(null), "");
        is(Vrr.mask("plain text 120Hz"), "plain text 120Hz");
    }

    private static void languages() {
        final java.util.HashSet<String> keys = new java.util.HashSet<>();
        for (int i = 0; i < Lang.rowCount(); ++i) {
            final String[] r = Lang.rowAt(i);
            yes(r.length == 7, "row has key + 6 languages: " + r[0]);
            yes(keys.add(r[0]), "unique key: " + r[0]);
            for (int c = 1; c < 7; ++c) yes(r[c] != null && !r[c].trim().isEmpty(), "non-empty: " + r[0] + " col " + c);
        }
        yes(Lang.rowCount() >= 100, "enough SmoothOS sentences: " + Lang.rowCount());
        Lang.set("ko"); is(Lang.s("tab_home"), "홈");
        Lang.set("en"); is(Lang.s("tab_home"), "Home");
        Lang.set("zh-CN"); is(Lang.s("tab_home"), "主页");
        Lang.set("zh-TW"); is(Lang.s("tab_home"), "首頁");
        Lang.set("ja"); is(Lang.s("tab_home"), "ホーム");
        Lang.set("th"); is(Lang.s("tab_home"), "หน้าหลัก");
        Lang.set("system");
        is(Lang.s("no_such_key_xyz"), "no_such_key_xyz");
        // every one of the six languages resolves to distinct text for a real sentence
        final java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            is(Lang.resolved(), code);
            seen.add(Lang.s("s_defence_fold"));
        }
        yes(seen.size() >= 5, "six languages are really translated");
        Lang.set("system");
        // f() replaces both %1$d style and %s style
        Lang.set("en");
        yes(Lang.f("s_cooldown_option", 20).contains("20"), "f formats");
        yes(Lang.f("s_revote_stats", 3, "now").contains("3") && Lang.f("s_revote_stats", 3, "now").contains("now"), "f two args");
        Lang.set("system");
    }

    public static void main(String[] a) {
        languages();
        patch();
        dumpsys();
        settings();
        backup();
        revote();
        mask();
        System.out.println("vrr ok (" + checks + " checks)");
    }
}
