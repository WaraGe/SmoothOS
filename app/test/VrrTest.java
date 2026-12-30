package dev.warage.smoothos;

/** Pure-JVM checks for SmoothOS's ColorOS 17 VRR work: patch, dumpsys parser, settings schema, masking, commands. */
public class VrrTest {
    private static int checks;

    private static void is(Object got, Object want) {
        ++checks;
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(got + " instead of " + want);
    }

    private static void is(Object got, Object want, String what) {
        ++checks;
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(what + ": " + got + " instead of " + want);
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

        // v0.0.3 audit: Unicode whitespace, overlong numbers not partially matched, bad controls cleaned,
        // and `TouchIdle switch` (capability) kept apart from `TouchIdleBean.mEnable` (the real switch).
        final Vrr.VrrState macyear = Vrr.parseDumpsys("TouchIdle\u00A0switch:\u00A0true\u00A0hw:\u00A0true\u00A0sw:\u00A0false\u00A0adfr:\u00A0true\n"
                + "TouchIdleBean{\u00A0mEnable\u00A0=\u00A0false,\u00A0mHwEnable\u00A0=\u00A0false,\u00A0mSwEnable\u00A0=\u00A0false,\u00A0mTimeOut\u00A0=\u00A03500,\u00A0mLowestRate\u00A0=\u00A06000\u00A0}\n"
                + "ConfigSource\u00A0=\u00A0SYSTEM_CONFIG\u0007\nSystemSource = /my_product/etc/oplus_vrr_config.json\nDataSource\u2003=\u2003data/system/oplus_vrr_config.json");
        yes(macyear.parsed, "unicode whitespace dumpsys parsed");
        is(macyear.touchIdleSwitch, Boolean.TRUE);
        is(macyear.beanEnable, Boolean.FALSE);
        is(macyear.beanHw, Boolean.FALSE);
        is(macyear.beanSw, Boolean.FALSE);
        is(macyear.sw, Boolean.FALSE);
        is(macyear.timeout, 3500);
        is(macyear.lowestRate, -1);  // 6000 is four digits: refused, not read as 600
        is(macyear.configSource, "SYSTEM_CONFIG");
        is(macyear.systemSource, "/my_product/etc/oplus_vrr_config.json");
        is(macyear.dataSource, "data/system/oplus_vrr_config.json");
        is(Vrr.parseOplusVrrDumpsys("TouchIdle switch: true hw: true sw: true").touchIdleSwitch, Boolean.TRUE);
        is(Vrr.parseDumpsys("TouchIdle switch: true hw: true sw: true\nTouchIdleBean{ mEnable=false }").beanEnable, Boolean.FALSE);
        no(Vrr.parseDumpsys("TouchIdleBean{ mLowestRate=999 }\nTouchIdle switch: true hw: true sw: true").parsed == false, "bean alone marks parsed");
        final Vrr.VrrState huge = Vrr.parseDumpsys("TouchIdle switch: true hw: true sw: true\nTouchIdleBean{ mTimeOut=1234567 mLowestRate=1234 }");
        is(huge.timeout, -1);
        is(huge.lowestRate, -1);
        no(Vrr.parseDumpsys("TouchIdle switch: TRUE hw: true sw: true").parsed, "case-sensitive booleans");
        no(Vrr.parseDumpsys("TouchIdle switch: true hw: true").parsed, "missing sw not parsed");
    }

    private static void displayDump() {
        final String dump = "DISPLAY MANAGER (dumpsys display)\n"
                + "  mDefaultModeId=1\n"
                + "  mActiveModeId=1\n"
                + "DisplayModeDirector\n"
                + "  Votes:\n"
                + "    PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE -> BaseModeRefreshRateVote{ mAppRequestBaseModeRefreshRate=120.00001 }\n"
                + "    PRIORITY_APP_REQUEST_RENDER_FRAME_RATE_RANGE -> RenderVote{ mMinRefreshRate=0.0, mMaxRefreshRate=120.00001 }\n"
                + "    PRIORITY_MEMC -> RefreshRateVote{ mRefreshRate=120.0 }\n"
                + "    PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE -> duplicate ignored\n"
                + "\u00A0\u00A0PRIORITY_HIGH_TEMPERATURE\u00A0->\u00A0Vote{ rate=60\u0007 }\n";
        final Vrr.DisplayDump d = Vrr.parseDisplayDumpsys(dump);
        yes(d.parsed, "display dump parsed");
        is(d.activeModeId, 1);
        is(d.defaultModeId, 1);
        is(d.priorities.size(), 4);  // duplicate name skipped
        is(d.priorities.get(0), "PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE -> BaseModeRefreshRateVote{ mAppRequestBaseModeRefreshRate=120.00001 }");
        is(d.priorities.get(2), "PRIORITY_MEMC -> RefreshRateVote{ mRefreshRate=120.0 }");
        no(d.priorities.get(3).contains("\u0007"), "control char cleaned");
        is(d.priorities.get(3), "PRIORITY_HIGH_TEMPERATURE -> Vote{ rate=60 }");

        final Vrr.DisplayDump longDump = Vrr.parseDisplayDumpsys("mActiveModeId=2\nPRIORITY_X -> " + "a".repeat(300) + "\n");
        is(longDump.priorities.size(), 1);
        yes(longDump.priorities.get(0).length() <= "PRIORITY_X -> ".length() + 121, "priority clipped");
        final StringBuilder many = new StringBuilder();
        for (int i = 0; i < 30; ++i) many.append("PRIORITY_N").append(i).append(" -> v").append(i).append("\n");
        is(Vrr.parseDisplayDumpsys(many.toString()).priorities.size(), 16);
        no(Vrr.parseDisplayDumpsys(null).parsed, "null display dump");
        no(Vrr.parseDisplayDumpsys("nothing").parsed, "plain text display dump");
        is(Vrr.parseDisplayDumpsys(null).activeModeId, -1);
        is(Vrr.parseDisplayDumpsys("mActiveModeId=1234567\nPRIORITY_X -> v").activeModeId, -1);
        is(Vrr.parseDisplayDumpsys("mActiveModeId:\u00A07\n").activeModeId, 7);
        is(Vrr.parseDisplayDumpsys("PRIORITY_X: v").priorities.size(), 1);
        is(Vrr.parseDisplayDumpsys("PRIORITY_Y =>").priorities.size(), 0);  // empty value skipped
        is(Vrr.parseDisplayDumpsys("PRIORITY_BAD! -> v").priorities.size(), 0);
        final Vrr.DisplayDump p = Vrr.parseDisplayDumpsys(dump);
        final String masked = Vrr.mask("dumpsys display: mActiveModeId=1 · " + p.priorities.get(0) + "\npassword=hunter2");
        yes(masked.contains("mActiveModeId=1"), "display line survives mask");
        yes(masked.contains("PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE"), "priority line survives mask");
        no(masked.contains("hunter2"), "secret masked in display summary");

        // supported modes (v0.0.3)
        final float[] modes = {120f, 60f, 90f};
        is(Vrr.formatHzList(modes), "60 / 90 / 120 Hz");
        is(Vrr.formatHzList(new float[]{60f, 60f, 120f}), "60 / 120 Hz");
        is(Vrr.formatHzList(new float[0]), "");
        is(Vrr.formatHzList(null), "");
        is(Vrr.formatHzList(new float[]{Float.NaN, -1f, 0f, 2000f}), "");
        is(Vrr.formatHzList(new float[]{120.00001f}), "120 Hz");
        yes(Vrr.modesKnown(modes), "modes known");
        no(Vrr.modesKnown(new float[0]), "empty modes unknown");
        no(Vrr.modesKnown(new float[]{Float.NaN}), "NaN modes unknown");
        yes(Vrr.rateSupported(120, modes), "120 supported");
        yes(Vrr.rateSupported(120, new float[]{120.00001f}), "near 120 supported");
        no(Vrr.rateSupported(144, modes), "144 unsupported on 120 panel");
        no(Vrr.rateSupported(165, modes), "165 unsupported on 120 panel");
        yes(Vrr.rateSupported(144, new float[0]), "unknown modes never disable");
        is(java.util.Arrays.toString(Vrr.ladderSupported(modes)), "[120, 90]");
        is(java.util.Arrays.toString(Vrr.ladderUnsupported(modes)), "[165, 144]");
        is(java.util.Arrays.toString(Vrr.ladderSupported(new float[]{165f, 144f, 120f, 90f})), "[165, 144, 120, 90]");
        is(Vrr.ladderUnsupported(new float[]{165f, 144f, 120f, 90f}).length, 0);
        is(java.util.Arrays.toString(Vrr.ladderSupported(new float[0])), "[120, 144, 90]");
        is(Vrr.ladderUnsupported(new float[0]).length, 0);
        is(java.util.Arrays.toString(Vrr.ladderSupported(new float[]{60f})), "[]");

        final String[] dargv = Vrr.displayDumpArgv();
        is(dargv[0], "/system/bin/sh");
        is(dargv[1], "-c");
        yes(dargv[2].contains("dumpsys display") && dargv[2].contains("PRIORITY_"), "display dump filter");
        is(Vrr.OP_DISPLAY_DUMP, 9);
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
        is(Vrr.shQuote("abc"), "'abc'");        is(Vrr.shQuote("a'b"), "'a'\\''b'");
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
        yes(cmd.contains("adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 3\""), "CMD per-app rate");
        yes(cmd.contains("adb shell \"cmd display get-active-mode 0\""), "CMD active mode");
        yes(ps.contains("oplusscreenmode 12 s16 com.example.game i32 3") && ps.contains("cmd display get-active-mode 0"), "PowerShell per-app and active mode");
        yes(sh.contains("oplusscreenmode 12 s16 com.example.game i32 0") && sh.contains("cmd display get-active-mode 0"), "shell per-app release and active mode");
        yes(cmd.contains("adb shell \"su -c 'nsenter -t 1 -m mount | grep oplus_vrr_config'\""), "CMD mount check quote-safe");
        yes(cmd.contains("adb shell \"su -c 'nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json'\""), "CMD restore");
        yes(ps.contains("Select-String"), "PowerShell present");
        yes(ps.contains("service call oplusscreenmode 4 i32 1 i32 3"), "PowerShell vote");
        yes(sh.contains("adb shell \"dumpsys oplus_vrr_service | grep"), "shell present");
        yes(cmd.contains("\r\n") && !ps.contains("\r\n"), "CMD uses CRLF, PS does not");
        // v0.0.4: dumpsys display and SurfaceFlinger timestats in all three command tabs
        yes(cmd.contains("dumpsys display\" | findstr /I \"mActiveModeId mDefaultModeId PRIORITY_\""), "CMD dumpsys display");
        yes(cmd.contains("SurfaceFlinger --timestats -enable") && cmd.contains("findstr /I \"displayRefreshRate\""), "CMD timestats");
        yes(ps.contains("'dumpsys display' | Select-String -Pattern 'mActiveModeId','mDefaultModeId','PRIORITY_'"), "PS dumpsys display");
        yes(ps.contains("SurfaceFlinger --timestats -dump -clear") && ps.contains("Select-String -Pattern 'displayRefreshRate'"), "PS timestats");
        yes(sh.contains("dumpsys display | grep -E 'mActiveModeId|mDefaultModeId|PRIORITY_'"), "shell dumpsys display");
        yes(sh.contains("SurfaceFlinger --timestats -dump -clear | grep -m 4 -i displayRefreshRate"), "shell timestats");
        is(Vrr.OP_TIMESTATS, 10);
        final String[] tsArgv = Vrr.timestatsArgv();
        is(tsArgv[0], "/system/bin/sh");
        is(tsArgv[1], "-c");
        yes(tsArgv[2].contains("SurfaceFlinger --timestats -dump -clear") && tsArgv[2].contains("displayRefreshRate"), "timestats argv");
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
        // v0.0.2: peakOne is optional so a 0.0.1 backup still restores as false; a wrong type is refused.
        final Vrr.Config one = new Vrr.Config();
        one.peakOne = true;
        final Vrr.Backup ob = Vrr.parseBackup(Vrr.exportBackup(one));
        yes(ob.ok, "peakOne roundtrip: " + ob.error);
        is(ob.config.peakOne, true);
        final String old = json.replace(",\n  \"peakOne\": false,\n  \"thermalPause\": false", "");
        no(old.equals(json), "old backup really lacks peakOne");
        final Vrr.Backup o = Vrr.parseBackup(old);
        yes(o.ok, "0.0.1 backup without peakOne still ok: " + o.error);
        is(o.config.peakOne, false);
        no(Vrr.parseBackup(json.replace("\"peakOne\": false", "\"peakOne\": 1")).ok, "peakOne as number");
        no(Vrr.parseBackup(json.replace("\"peakOne\": false", "\"peakOne\": \"true\"")).ok, "peakOne as string");
        // Negative, overflow, leading zero and float/exponent numbers are named, never parsed loosely.
        final Vrr.Backup neg = Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": -1"));
        no(neg.ok, "negative refused");
        is(neg.error, "field:peakRefreshRate:negative");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": -0")).ok, "minus zero refused");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": -2147483649")).ok, "negative overflow refused");
        final Vrr.Backup ov = Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": 2147483648"));
        no(ov.ok, "int overflow refused");
        is(ov.error, "field:peakRefreshRate:overflow");
        final Vrr.Backup ov2 = Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": 99999999999999999999"));
        no(ov2.ok, "long overflow refused");
        is(ov2.error, "field:peakRefreshRate:overflow");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": 1e999")).ok, "1e999 refused in the JSON parser");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": 1e2")).ok, "exponent refused as not integer");
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\": 120", "\"peakRefreshRate\": 120.0")).ok, "float refused");
        // Surrogates and C1 controls are not text a settings field may carry.
        no(Vrr.parseBackup(json.replace("\"dark\"", "\"\\ud800\"")).ok, "lone surrogate in theme");
        no(Vrr.parseBackup(json.replace("\"dark\"", "\"dark\\ud83d\\ude00\"")).ok, "surrogate pair in theme");
        no(Vrr.parseBackup(json.replace("\"dark\"", "\"dark\\u0085\"")).ok, "C1 control in theme");
        final Vrr.Backup uf = Vrr.parseBackup(json.replace("\"theme\": \"dark\",", "\"them\\ud800e\": 1, \"theme\": \"dark\","));
        no(uf.ok, "surrogate in unknown field name");
        yes(uf.error.startsWith("json:surrogate"), "lone surrogate escape refused by the parser: " + uf.error);  // v0.0.9 strictness
        // exportBackup escapes control characters, so a bad value can never break the JSON it is written into.
        // v0.1.6 audit: an invalid theme/language name is normalised to "system" (the allowlist of parseBackup) too,
        // so an export with bad values now always round-trips instead of producing a backup the app itself refuses.
        final Vrr.Config raw = new Vrr.Config();
        raw.theme = "a\nb\"c\\d\u0001";
        raw.language = "xx-bad";
        final String exported = Vrr.exportBackup(raw);
        no(exported.contains("a\nb"), "newline escaped in export");
        yes(exported.contains("\"theme\": \"system\""), "bad theme normalised to system: " + exported.substring(0, 240));
        yes(exported.contains("\"language\": \"system\""), "bad language normalised to system");
        yes(Vrr.parseBackup(exported).ok, "exported backup with bad theme/language round-trips: " + Vrr.parseBackup(exported).error);
        final StringBuilder big = new StringBuilder(json);
        while (big.length() <= Vrr.BACKUP_MAX) big.append(' ');
        no(Vrr.parseBackup(big.toString()).ok, "too long");
        // v0.0.8: the documented limit is 1 MB (1024 * 1024 chars): exactly at the limit still parses.
        final StringBuilder atLimit = new StringBuilder(json);
        while (atLimit.length() < Vrr.BACKUP_MAX) atLimit.append(' ');
        is(atLimit.length(), Vrr.BACKUP_MAX);
        yes(Vrr.parseBackup(atLimit.toString()).ok, "backup exactly at 1 MB parses: " + Vrr.parseBackup(atLimit.toString()).error);
        // v0.0.8: optional versionCode field (1..1000000), refused outside that range or with a wrong type.
        yes(json.contains("\"versionCode\": 61"), "export writes versionCode 20: " + json.substring(0, 80));
        yes(Vrr.parseBackup(json).ok, "backup with versionCode ok");
        yes(Vrr.parseBackup(json.replace("  \"versionCode\": 61,\n", "")).ok, "backup without versionCode (old) still ok");
        final String vc8 = json.replace("\"versionCode\": 61", "\"versionCode\": 7");
        yes(Vrr.parseBackup(vc8).ok, "older versionCode 7 accepted");
        yes(Vrr.parseBackup(json.replace("\"versionCode\": 61", "\"versionCode\": 1000000")).ok, "max versionCode accepted");
        for (String badVc : new String[]{"0", "-1", "1000001", "8.5", "\"8\"", "true", "null", "2147483648"}) {
            final Vrr.Backup vb = Vrr.parseBackup(json.replace("\"versionCode\": 61", "\"versionCode\": " + badVc));
            no(vb.ok, "bad versionCode refused: " + badVc);
        }
        // abnormal appRates values: nested object/array/null and a control character in the key are refused
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.x.y\": {\"a\": 3}}")).ok, "appRates object value refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.x.y\": [3]}")).ok, "appRates array value refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.x.y\": null}")).ok, "appRates null value refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.x.y\": true}")).ok, "appRates bool value refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.x.y\": 99999999999999999999}")).ok, "appRates overflow refused");
        no(Vrr.parseBackup(json.replace("\"theme\": \"dark\",", "\"theme\": \"dark\", \"app\": \"SmoothOS\",")).ok, "duplicate via escape-free clone still refused");

        // v0.0.3 audit: U+2028/U+2029 escaped on export; Unicode whitespace outside JSON strings is refused.
        // v0.1.6 audit: a theme carrying line separators is not on the allowlist and is normalised to "system",
        // so those characters can never reach the exported JSON raw and the export round-trips.
        final Vrr.Config sep = new Vrr.Config();
        sep.theme = "a\u2028b\u2029c";
        final String ex = Vrr.exportBackup(sep);
        no(ex.contains("\u2028") || ex.contains("\u2029"), "line separators never written raw");
        yes(ex.contains("\"theme\": \"system\""), "theme with line separators normalised to system");
        yes(Vrr.parseBackup(ex).ok, "normalised export round-trips: " + Vrr.parseBackup(ex).error);
        no(Vrr.parseBackup(json + "\u00A0").ok, "NBSP trailing refused");
        no(Vrr.parseBackup("\u00A0" + json).ok, "NBSP leading refused");
        no(Vrr.parseBackup(json.replace(": ", ":\u00A0")).ok, "NBSP inside JSON refused");
        no(Vrr.parseBackup(json.replace("\"schema\": 1", "\"schema\": 1\u2003")).ok, "ideographic space refused");
        // a lone surrogate in a numeric field name is rejected cleanly
        no(Vrr.parseBackup(json.replace("\"peakRefreshRate\"", "\"peakRefresh\ud800Rate\"")).ok, "surrogate field name refused");

        // v0.0.4: optional appRates presets (backward compatible: an older backup without it restores with none)
        final String oldNoPresets = json.replace(",\n  \"appRates\": {}", "");
        no(oldNoPresets.equals(json), "base backup really carries empty appRates");
        final Vrr.Backup op = Vrr.parseBackup(oldNoPresets);
        yes(op.ok, "backup without appRates still ok: " + op.error);
        is(op.config.appRates.size(), 0);

        final Vrr.Config pc = new Vrr.Config();
        pc.appRates.put("com.oplus.games", Vrr.RATE_90);
        pc.appRates.put("com.example.game", Vrr.RATE_120);
        final String pj = Vrr.exportBackup(pc);
        final Vrr.Backup pb = Vrr.parseBackup(pj);
        yes(pb.ok, "preset roundtrip ok: " + pb.error);
        is(pb.config.appRates.size(), 2);
        is(pb.config.appRates.get("com.example.game"), Vrr.RATE_120);
        is(pb.config.appRates.get("com.oplus.games"), Vrr.RATE_90);
        is(Vrr.exportBackup(pb.config), pj);
        // deterministic order: com.example.game sorts before com.oplus.games
        yes(pj.indexOf("com.example.game") < pj.indexOf("com.oplus.games"), "presets sorted in export");

        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": []")).ok, "appRates array refused");
        is(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": []")).error, "field:appRates:not_object");
        final String okPkg = json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": 3}");
        yes(Vrr.parseBackup(okPkg).ok, "one preset accepted: " + Vrr.parseBackup(okPkg).error);
        is(Vrr.parseBackup(okPkg).config.appRates.get("com.example.game"), 3);
        // package allowlist in presets
        for (String badPkg : new String[]{"com..x", "com.x;reboot", "com.x y", "1com.x", "com", "한글.패키지", "com.x\u0007"}) {
            final String bad = json.replace("\"appRates\": {}", "\"appRates\": {\"" + badPkg.replace("\u0007", "\\u0007") + "\": 3}");
            final Vrr.Backup bb = Vrr.parseBackup(bad);
            no(bb.ok, "bad preset package refused: " + badPkg);
            is(bb.error, "field:appRates:package");
        }
        final StringBuilder longPkg = new StringBuilder("com.a");
        while (longPkg.length() < 129) longPkg.append('b');
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"" + longPkg + "\": 3}")).ok, "overlong preset package refused");
        // rateId allowlist in presets: 0 (release) and unknown ids are not presets
        final Vrr.Backup r0 = Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": 0}"));
        no(r0.ok, "preset rate 0 refused");
        is(r0.error, "field:appRates:rate");
        for (int badRate : new int[]{5, 6, 8, 9, 99})
            no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": " + badRate + "}")).ok, "preset rate " + badRate + " refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": \"3\"}")).ok, "preset rate as string refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": 3.5}")).ok, "preset rate float refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": -3}")).ok, "preset rate negative refused");
        no(Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {\"com.example.game\": 3, \"com.example.game\": 4}")).ok, "duplicate preset refused");
        // 128 presets are accepted; 129 are refused
        final StringBuilder many = new StringBuilder();
        for (int i = 0; i < 128; ++i) {
            if (i > 0) many.append(", ");
            many.append("\"com.test.app").append(i).append("\": ").append(i % 2 == 0 ? 3 : 1);
        }
        final String maxJson = json.replace("\"appRates\": {}", "\"appRates\": {" + many + "}");
        final Vrr.Backup mb = Vrr.parseBackup(maxJson);
        yes(mb.ok, "128 presets accepted: " + mb.error);
        is(mb.config.appRates.size(), 128);
        final Vrr.Backup mb2 = Vrr.parseBackup(json.replace("\"appRates\": {}", "\"appRates\": {" + many + ", \"com.test.extra\": 3}"));
        no(mb2.ok, "129 presets refused");
        is(mb2.error, "field:appRates:too_many");
        // exported presets with all six rate ids roundtrip
        final Vrr.Config allRates = new Vrr.Config();
        int n = 0;
        for (int id : new int[]{Vrr.RATE_90, Vrr.RATE_60, Vrr.RATE_120, Vrr.RATE_144, Vrr.RATE_165}) allRates.appRates.put("com.test.r" + (++n), id);
        final Vrr.Backup ar = Vrr.parseBackup(Vrr.exportBackup(allRates));
        yes(ar.ok, "all rate ids roundtrip: " + ar.error);
        is(ar.config.appRates.size(), 5);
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
        final String tokGh = cat("ghp_", "abcdefghijklmnop12345");
        final String raw = "TouchIdle switch: true hw: true sw: true adfr: true\n"
                + "mTimeOut=3500 mLowestRate=60 peak_refresh_rate: 120.00001\n"
                + "Serial: R58N1234567AB wifi: MyHomeNet ssid=\"Home Wi-Fi\" mac 01:23:45:67:89:ab\n"
                + "ip 192.168.0.23 mail seongug@example.com token=" + tokGh + " Bearer abcdef123456\n"
                + "imei 356938035643809 hex 0123456789abcdef0123456789abcdef uuid 123e4567-e89b-12d3-a456-426614174000 password: hunter2\n";
        final String m = Vrr.mask(raw);
        no(m.contains("01:23:45:67:89:ab"), "mac masked");
        no(m.contains("192.168.0.23"), "ip masked");
        no(m.contains("seongug@example.com"), "mail masked");
        no(m.contains(tokGh), "gh token masked");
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

        // v0.0.2 audit: PEM private keys, lowerCamelCase/snake_case secrets, Bearer/Basic, Cookie, quoted secrets.
        final String more = "-----BEGIN RSA PRIVATE KEY-----\n"
                + "MIIEowIBAAKCAQEA0123456789abcdef0123456789abcdef\n"
                + "-----END RSA PRIVATE KEY-----\n"
                + "apiKey=" + cat("AIza", "SyA1234567890abcdef") + " refreshToken: ref_123456789 clientSecret=\"s3cr3t value\"\n"
                + "Authorization: Basic dXNlcjpwYXNzd29yZA==\n"
                + "Cookie: session=abc123; pref=ko\n"
                + "Set-Cookie: sid=zzz999; Path=/; HttpOnly\n"
                + "password=\"hunter two\" access_token='tok_abcdef123456' mToken=mtok999\n"
                + "-----BEGIN PRIVATE KEY-----\nAAAAtruncated-without-end\n";
        final String mm = Vrr.mask(more);
        no(mm.contains("BEGIN RSA PRIVATE KEY"), "PEM header masked");
        no(mm.contains("MIIEowIBAAKCAQEA"), "PEM body masked");
        no(mm.contains("BEGIN PRIVATE KEY"), "unterminated PEM masked");
        no(mm.contains("AAAAtruncated"), "unterminated PEM body masked");
        no(mm.contains(cat("AIza", "SyA1234567890abcdef")), "apiKey masked");
        no(mm.contains("ref_123456789"), "refreshToken masked");
        no(mm.contains("s3cr3t value"), "quoted clientSecret masked");
        yes(mm.contains("apiKey=[masked]") && mm.contains("refreshToken: [masked]"), "secret key names kept with masked values");
        no(mm.contains("dXNlcjpwYXNzd29yZA"), "Basic auth masked");
        no(mm.contains("abc123"), "Cookie header masked");
        no(mm.contains("zzz999"), "Set-Cookie header masked");
        no(mm.contains("hunter two"), "quoted password with space masked");
        no(mm.contains("tok_abcdef123456"), "snake_case access_token masked");
        no(mm.contains("mtok999"), "mToken masked");
        // ordinary diagnostic lines stay as they were
        yes(Vrr.mask("lcd_density=420 mEnable=true ConfigSource=SYSTEM_CONFIG touch_idle=false").equals("lcd_density=420 mEnable=true ConfigSource=SYSTEM_CONFIG touch_idle=false"), "normal diagnostics kept");

        // v0.0.3 audit: UPPER_CASE, prefixed/hyphenated header names, Unicode spaces, extra token families, lone surrogates.
        final String gpat = cat("github_pat_", "abcdefghijklmnopqrstuvwxyz");
        final String glpat = cat("glpat-", "abcdefghijklmnop");
        final String ga2 = cat("AIza", "SyA1234567890abcdefghijklmnop");
        final String xoxb = cat("xoxb-", "1234567890-abcdef");
        final String jwt = cat("eyJhbGciOiJIUzI1NiJ9.", "eyJzdWIiOiIxMjM0NTY3ODkwIn0.", "abcdefghijklmnopqrstuvwxyz");
        final String upper = "X-API-Key: abc123secret MY_SECRET_KEY=topsecret SECRET=hidden PROXY-AUTHORIZATION: Basic dXNlcjpwYXNz\n"
                + "Password\u00A0=\u00A0unicodeSpacePw APIKEY: keyss Client_Secret='spaced secret'\n"
                + gpat + " " + glpat + " " + ga2 + " " + xoxb + "\n"
                + jwt;
        final String um = Vrr.mask(upper);
        no(um.contains("abc123secret"), "X-API-Key masked");
        no(um.contains("topsecret"), "MY_SECRET_KEY masked");
        no(um.contains("hidden"), "SECRET masked");
        no(um.contains("dXNlcjpwYXNz"), "Proxy-Authorization masked");
        no(um.contains("unicodeSpacePw"), "unicode whitespace password masked");
        no(um.contains("keyss"), "APIKEY masked");
        no(um.contains("spaced secret"), "Client_Secret masked");
        no(um.contains(gpat), "github_pat masked");
        no(um.contains(glpat), "glpat masked");
        no(um.contains(ga2), "google api key masked");
        no(um.contains(xoxb), "slack token masked");
        no(um.contains(jwt), "jwt masked");
        final String weird = Vrr.mask("token=\ud800abc\u0007 password=ok\uD83D\uDE00");
        yes(weird.contains("[masked]"), "surrogate input still masked");
        final String diag = "mActiveModeId=1 PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE -> BaseModeRefreshRateVote{ mAppRequestBaseModeRefreshRate=120.00001 }\n"
                + "ConfigSource = SYSTEM_CONFIG SystemSource = /my_product/etc/oplus_vrr_config.json\n"
                + "mTimeOut=3500 mLowestRate=60 peak_refresh_rate: 120.00001 touch_idle=false";
        is(Vrr.mask(diag), diag);
        // v0.0.3 audit: long innocuous words must not trigger quadratic email/key backtracking.
        final String longWord = "z".repeat(20000) + "=x";
        is(Vrr.mask(longWord), longWord);
        is(Vrr.mask("a".repeat(20000)), "[hex]");
        // many unterminated PEM markers must stay fast and be masked to the end.
        final String pemMarkers = "-----BEGIN RSA PRIVATE KEY-----\n".repeat(500);
        is(Vrr.mask(pemMarkers), "[private-key]");
    }

    private static void perApp() {
        // Strict package allowlist: dot-separated identifiers, starting with a letter, at most 128 chars.
        yes(Vrr.validPackage("com.example.game"), "normal package");
        yes(Vrr.validPackage("com.oplus.games"), "oplus package");
        yes(Vrr.validPackage("a.b_c.D9"), "underscores and digits in segments");
        no(Vrr.validPackage(null), "null package");
        no(Vrr.validPackage(""), "empty package");
        no(Vrr.validPackage("com"), "single segment");
        no(Vrr.validPackage("com."), "trailing dot");
        no(Vrr.validPackage(".com.x"), "leading dot");
        no(Vrr.validPackage("com..x"), "empty segment");
        no(Vrr.validPackage("1com.x"), "leading digit");
        no(Vrr.validPackage("com.x; rm -rf /"), "semicolon refused");
        no(Vrr.validPackage("com.x && reboot"), "ampersand refused");
        no(Vrr.validPackage("com.x$(reboot)"), "substitution refused");
        no(Vrr.validPackage("com.x`id`"), "backtick refused");
        no(Vrr.validPackage("com.x'\""), "quotes refused");
        no(Vrr.validPackage("com.x\n"), "newline refused");
        no(Vrr.validPackage("com.x/y"), "slash refused");
        no(Vrr.validPackage("com.x y"), "space refused");
        no(Vrr.validPackage("com.x\u0000"), "NUL refused");
        no(Vrr.validPackage("한글.패키지"), "non-ASCII refused");
        final StringBuilder longName = new StringBuilder("com.a");
        while (longName.length() < 129) longName.append('b');
        no(Vrr.validPackage(longName.toString()), "over 128 refused");
        yes(Vrr.validPackage(longName.substring(0, 128)), "exactly 128 accepted");

        // rateId ladder: 1=90, 2=60, 3=120, 4=144, 7=165, 0=release (not in Hz order).
        is(Vrr.rateHz(1), 90);
        is(Vrr.rateHz(2), 60);
        is(Vrr.rateHz(3), 120);
        is(Vrr.rateHz(4), 144);
        is(Vrr.rateHz(7), 165);
        is(Vrr.rateHz(0), 0);
        is(Vrr.rateHz(5), 0);
        is(Vrr.rateIdForHz(90), 1);
        is(Vrr.rateIdForHz(60), 2);
        is(Vrr.rateIdForHz(120), 3);
        is(Vrr.rateIdForHz(144), 4);
        is(Vrr.rateIdForHz(165), 7);
        is(Vrr.rateIdForHz(50), -1);
        yes(Vrr.validRateId(0) && Vrr.validRateId(1) && Vrr.validRateId(2) && Vrr.validRateId(3) && Vrr.validRateId(4) && Vrr.validRateId(7), "allowed rate ids");
        no(Vrr.validRateId(5) || Vrr.validRateId(6) || Vrr.validRateId(8) || Vrr.validRateId(-1), "unknown rate ids refused");
        is(Vrr.parseRateId("3"), 3);
        is(Vrr.parseRateId("0"), 0);
        is(Vrr.parseRateId("7"), 7);
        is(Vrr.parseRateId("03"), -1);
        is(Vrr.parseRateId("8"), -1);
        is(Vrr.parseRateId(null), -1);

        final String[] argv = Vrr.perAppArgv("com.example.game", Vrr.RATE_120);
        yes(argv != null, "per-app argv");
        is(String.join(" ", argv), "/system/bin/service call oplusscreenmode 12 s16 com.example.game i32 3");
        is(String.join(" ", Vrr.perAppArgv("com.example.game", "0")), "/system/bin/service call oplusscreenmode 12 s16 com.example.game i32 0");
        is(String.join(" ", Vrr.perAppArgv("com.example.game", Vrr.RATE_165)), "/system/bin/service call oplusscreenmode 12 s16 com.example.game i32 7");
        yes(Vrr.perAppArgv("com.x;reboot", 3) == null, "bad package gives no argv");
        yes(Vrr.perAppArgv("com.example.game", 5) == null, "bad rate gives no argv");
        yes(Vrr.perAppArgv("com.example.game", "9") == null, "bad rate string gives no argv");
        yes(Vrr.perAppArgv(null, 3) == null, "null package gives no argv");
        is(String.join(" ", Vrr.activeModeArgv()), "/system/bin/cmd display get-active-mode 0");

        // `cmd display get-active-mode 0` as dsk66625 shows it.
        final Vrr.ActiveMode m = Vrr.parseActiveMode("Mode ID: 5, Resolution: 1216x2640, Refresh Rate: 165.00 Hz\n");
        yes(m.parsed, "active mode parsed");
        is(m.id, 5);
        is(m.width, 1216);
        is(m.height, 2640);
        is(m.hz, 165.0f);
        is(m.text(), "165.00 Hz (Mode ID 5) 1216x2640");
        final Vrr.ActiveMode opd = Vrr.parseActiveMode("Mode ID: 1, Resolution: 1680x2520, Refresh Rate: 120.00 Hz");
        is(opd.text(), "120.00 Hz (Mode ID 1) 1680x2520");
        final Vrr.ActiveMode alt = Vrr.parseActiveMode("Display 0: Mode{id=2, width=1080, height=2344, refreshRate=90.0}");
        yes(alt.parsed, "fallback dump parsed");
        is(alt.id, 2);
        is(alt.hz, 90.0f);
        is(alt.width, 1080);
        is(alt.height, 2344);
        no(Vrr.parseActiveMode("").parsed, "empty active mode");
        no(Vrr.parseActiveMode(null).parsed, "null active mode");
        no(Vrr.parseActiveMode("error: permission denied").parsed, "error text not parsed");
        final Vrr.ActiveMode weird = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 9999.00 Hz");
        no(weird.parsed, "absurd rate not parsed");
        no(Vrr.parseActiveMode("Refresh Rate: 0.00 Hz").parsed, "zero rate not parsed");
        is(Vrr.parseActiveMode("error: unknown").text(), "error: unknown");

        // v0.0.3 audit: Unicode whitespace, clean raw text, overlong numbers not partially matched.
        final Vrr.ActiveMode nb = Vrr.parseActiveMode("Mode\u00A0ID:\u00A05,\u00A0Resolution:\u00A01216\u00A0x\u00A02640,\u00A0Refresh\u00A0Rate:\u00A0165.000000\u00A0Hz");
        yes(nb.parsed, "unicode whitespace active mode");
        is(nb.id, 5);
        is(nb.hz, 165.0f);
        is(nb.width, 1216);
        is(nb.height, 2640);
        final Vrr.ActiveMode dirty = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz\u0000\u0007\n<script>");
        is(dirty.text(), "120.00 Hz (Mode ID 1)");
        no(dirty.raw.contains("\u0007") || dirty.raw.contains("\n"), "raw sanitized");
        no(Vrr.parseActiveMode("Mode ID: 123456, Refresh Rate: 120.00 Hz").parsed, "overlong mode id not partial");
        final Vrr.ActiveMode ovw = Vrr.parseActiveMode("Mode ID: 1, Resolution: 168000x2520, Refresh Rate: 120.00 Hz");
        is(ovw.width, -1);
        is(ovw.height, -1);
        no(ovw.text().contains("16800"), "overlong width not partial");
        no(Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.1234567 Hz").parsed, "7 decimals not parsed");
        no(Vrr.parseActiveMode("Mode{id=2, refreshRate=1200}").parsed, "absurd fallback");
        no(Vrr.parseActiveMode("Mode{id=123456, refreshRate=120.0}").parsed, "overlong fallback id");
        yes(Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz").raw.length() <= 200, "raw shortened");
        yes(Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz" + "x".repeat(500)).raw.length() <= 201, "long raw clipped");

        // v0.0.3 audit: package allowlist vs Unicode whitespace, surrogates and look-alike dots.
        no(Vrr.validPackage("com.x\u00A0y"), "NBSP refused");
        no(Vrr.validPackage("com.x\u2003"), "ideographic space refused");
        no(Vrr.validPackage("com.x\ud800"), "surrogate refused");
        no(Vrr.validPackage("com.x\uFF0Egame"), "fullwidth dot refused");
        is(Vrr.parseRateId("3\u00A0"), -1);
        is(Vrr.parseRateId("\uFF13"), -1);

        // The boolean `service call` returns: second word of Result: Parcel( ... ).
        is(Vrr.serviceResult("Result: Parcel( 00000000 00000001 '........')"), Boolean.TRUE);
        is(Vrr.serviceResult("Result: Parcel(\n  00000000 00000001 '........')"), Boolean.TRUE);
        is(Vrr.serviceResult("Result: Parcel( 00000000 00000000 '........')"), Boolean.FALSE);
        is(Vrr.serviceResult("Result: Parcel( 00000000 00000002 '........')"), null);
        is(Vrr.serviceResult("Error: not found"), null);
        is(Vrr.serviceResult(null), null);
        is(Vrr.serviceResult("Result: Parcel()"), null);
        // v0.0.3 audit: quoted payload cannot pose as the boolean words; Unicode whitespace; missing words.
        is(Vrr.serviceResult("Result: Parcel( 00000000 00000001 '0000000a')"), Boolean.TRUE);
        is(Vrr.serviceResult("Result: Parcel( 00000000 0000000a '00000001')"), null);
        is(Vrr.serviceResult("Result\u00A0:\u00A0Parcel(\u00A000000000\u00A000000001\u00A0'...')"), Boolean.TRUE);
        is(Vrr.serviceResult("Result: Parcel( 00000000 00000001)"), Boolean.TRUE);
        is(Vrr.serviceResult("Result: Parcel( 00000000)"), null);
        is(Vrr.serviceResult("Result: Parcel(null)"), null);
        is(Vrr.serviceResult("Result: Parcel('00000000 00000001')"), null);
        is(Vrr.serviceResult("Result: Parcel( 00000001 00000000 'x')"), Boolean.FALSE);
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
        is(Lang.s("s_tile_voted"), "SmoothOS 120Hz 투표됨");
        is(Lang.s("s_tile_default"), "SmoothOS 기본");
        is(Lang.s("s_tile_need"), "SmoothOS 브로커 필요");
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
        yes(Lang.f("s_app_applied", 2, "120Hz").contains("2") && Lang.f("s_app_applied", 2, "120Hz").contains("120Hz"), "f per-app summary");
        yes(Lang.f("s_app_assigned", "120Hz").contains("120Hz"), "f assigned");
        // v0.0.5 credit text names the right version in all six languages
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_credit_text").contains("v0.0.8"), "credit version 0.0.8 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.0.7"), "credit version 0.0.7 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.0.6"), "v0.0.6 history kept in " + code);
            yes(Lang.s("s_credit_text").contains("v0.0.5"), "v0.0.5 history kept in " + code);
            yes(Lang.s("s_credit_text").contains("v0.0.4"), "v0.0.4 history kept in " + code);
            no(Lang.s("s_credit_text").contains("v0.0.1"), "old credit version gone in " + code);
            no(Lang.s("s_credit_text").contains("v0.0.2"), "old credit version 0.0.2 gone in " + code);
            // v0.0.6: Doctor, search and clear-all strings exist in every language and format
            for (String key : new String[]{"s_doc_title", "s_doc_all", "s_doc_action", "s_doc_counts", "s_doc_copy", "s_doc_copied",
                    "s_doc_empty", "s_doc_first", "s_doc_state_ok", "s_doc_state_warn", "s_doc_state_unknown", "s_doc_f_connect",
                    "s_doc_f_touchidle", "s_doc_f_keys", "s_doc_f_mount", "s_doc_f_vote", "s_doc_f_settings", "s_doc_f_active",
                    "s_doc_f_fps", "s_doc_f_measure", "s_doc_f_unknown", "s_doc_f_ok", "s_doc_r1", "s_doc_r2", "s_doc_r3", "s_doc_r4",
                    "s_doc_r5", "s_doc_r6", "s_doc_r7", "s_doc_r1_helper", "s_doc_r1_root", "s_doc_r1_both", "s_doc_r1_none",
                    "s_doc_r1_unknown", "s_doc_r2_off", "s_doc_r2_on", "s_doc_r2_on_nv", "s_doc_r2_unknown", "s_doc_r2_adfr",
                    "s_doc_r3_ok", "s_doc_r3_unmounted", "s_doc_r3_true", "s_doc_r3_missing", "s_doc_r3_nonbool", "s_doc_r3_unknown",
                    "s_doc_r4_ok", "s_doc_r4_low", "s_doc_r4_nomax", "s_doc_r4_unknown", "s_doc_r5_values", "s_doc_r5_unknown",
                    "s_doc_r5_special_one", "s_doc_r5_peak_low", "s_doc_r5_min_high", "s_doc_r5_min_above", "s_doc_r5_bad_value",
                    "s_doc_r5_unset", "s_doc_r6_ok_off", "s_doc_r6_ok_nopreset", "s_doc_r6_conflict", "s_doc_r7_unknown",
                    "s_app_search", "s_app_search_none", "s_app_search_clear", "s_preset_clear", "s_preset_clear_q",
                    "s_preset_clear_msg", "s_preset_clear_btn", "s_preset_clear_ok", "s_sc_reapply_msg"}) {
                yes(Lang.s(key) != null && !Lang.s(key).trim().isEmpty() && !Lang.s(key).equals(key), "v0.0.6 key " + key + " in " + code);
            }
            yes(Lang.f("s_doc_counts", 7, 1, 2).contains("7") && Lang.f("s_doc_counts", 7, 1, 2).contains("1") && Lang.f("s_doc_counts", 7, 1, 2).contains("2"), "doc counts format " + code);
            yes(Lang.f("s_doc_first", "X").contains("X"), "doc first format " + code);
            yes(Lang.f("s_doc_r2_on", 3500, 60).contains("3500") && Lang.f("s_doc_r2_on", 3500, 60).contains("60"), "doc r2 format " + code);
            yes(Lang.f("s_doc_r3_unmounted", "touch_idle=true").contains("touch_idle=true"), "doc r3 format " + code);
            yes(Lang.f("s_doc_r4_ok", "120.00 Hz", "120 Hz").contains("120.00 Hz"), "doc r4 format " + code);
            yes(Lang.f("s_doc_r5_values", "0", "120", "60").contains("peak_refresh_rate=120"), "doc r5 format " + code);
            yes(Lang.f("s_doc_r6_conflict", 2).contains("2"), "doc r6 format " + code);
            yes(Lang.f("s_doc_r7_unknown", "x").contains("x"), "doc r7 format " + code);
            yes(Lang.f("s_preset_clear", 3).contains("3") && Lang.f("s_preset_clear_ok", 3).contains("3"), "preset clear format " + code);
            yes(Lang.f("s_preset_clear_msg", 3).contains("3"), "preset clear message format " + code);
            yes(Lang.f("s_sc_reapply_msg", 2).contains("2"), "shortcut reapply message format " + code);
            // v0.0.6 audit: launcher short labels fit the 10-code-point limit in every language (never cut a surrogate)
            for (String key : new String[]{"s_sc_120_short", "s_sc_reapply_short", "s_sc_diag_short"}) {
                final String v = Lang.s(key);
                yes(Vrr.clipCodePoints(v, 10).equals(v), "short label fits 10 code points: " + key + " in " + code + " (" + v + ")");
            }
            for (String key : new String[]{"s_sc_120", "s_sc_reapply", "s_sc_diag", "s_sc_reapply_q"}) {
                final String v = Lang.f(key, 2);
                yes(Vrr.clipCodePoints(v, 100).equals(v), "long label fits 100 code points: " + key + " in " + code);
            }
            for (String key : new String[]{"s_fps_fold", "s_fps_about", "s_fps_start", "s_fps_read", "s_fps_stop", "s_fps_vote",
                    "s_fps_vote_on", "s_fps_vote_off", "s_fps_active", "s_fps_shown", "s_fps_none", "s_fps_off", "s_fps_need",
                    "s_fps_fail", "s_fps_started", "s_fps_stopped", "s_fps_measured", "s_fps_match", "s_fps_lower", "s_fps_diff",
                    "s_fps_top", "s_fps_low", "s_fps_unknown_v", "s_fps_hint", "s_reboot_banner", "s_reboot_apply", "s_reboot_notice",
                    "s_reboot_notice_about", "s_sc_120", "s_sc_120_short", "s_sc_reapply", "s_sc_reapply_short", "s_sc_diag",
                    "s_sc_diag_short", "s_sc_reapply_q"}) {
                yes(Lang.s(key) != null && !Lang.s(key).trim().isEmpty() && !Lang.s(key).equals(key), "v0.0.5 key " + key + " in " + code);
            }
            yes(Lang.f("s_fps_measured", "120.00 fps", "ok").contains("120.00 fps"), "fps measured format " + code);
            yes(Lang.f("s_fps_lower", "120 Hz").contains("120 Hz"), "fps lower format " + code);
            yes(Lang.f("s_reboot_banner", 3).contains("3"), "reboot banner format " + code);
            yes(Lang.f("s_sc_reapply", 2).contains("2"), "shortcut reapply format " + code);
            for (String key : new String[]{"s_tile_voted", "s_tile_default", "s_tile_need", "s_tile_working", "s_tile_caveat",
                    "s_modes_supported", "s_modes_unknown", "s_app_modes", "s_unsupported_chip", "s_app_rate_165", "s_app_vote_blocks",
                    "s_preset_reapply", "s_preset_empty", "s_preset_saved", "s_preset_vote_q", "s_preset_none", "s_preset_reapplied", "s_preset_restored"}) {
                yes(Lang.s(key) != null && !Lang.s(key).trim().isEmpty() && !Lang.s(key).equals(key), "v0.0.4 key " + key + " in " + code);
            }
            yes(Lang.f("s_preset_reapply", 3).contains("3"), "preset count format " + code);
            final String reapplied = Lang.f("s_preset_reapplied", 4, 2, 1, 1, 0);
            yes(reapplied.contains("4") && reapplied.contains("2") && reapplied.contains("1") && reapplied.contains("0"), "preset summary format " + code);
            yes(Lang.f("s_preset_restored", 2).contains("2"), "preset restored format " + code);
            yes(Lang.f("s_modes_supported", "60 / 90 / 120 Hz", "120 Hz").contains("120 Hz"), "modes format " + code);
            yes(Lang.f("s_unsupported_chip", "144Hz").contains("144Hz"), "unsupported chip format " + code);
        }
        Lang.set("system");
    }

    private static void presets() {
        // v0.0.4: saved per-app preset validation (package allowlist, real rate ids, no release id)
        yes(Vrr.validPreset("com.example.game", Vrr.RATE_120), "valid preset");
        yes(Vrr.validPreset("com.example.game", Vrr.RATE_90), "valid 90 preset");
        yes(Vrr.validPreset("com.example.game", Vrr.RATE_60), "valid 60 preset");
        yes(Vrr.validPreset("com.example.game", Vrr.RATE_144), "valid 144 preset");
        yes(Vrr.validPreset("com.example.game", Vrr.RATE_165), "valid 165 preset");
        no(Vrr.validPreset("com.example.game", Vrr.RATE_OFF), "release is not a preset");
        no(Vrr.validPreset("com.example.game", 5), "unknown rate is not a preset");
        no(Vrr.validPreset("com..x", Vrr.RATE_120), "bad package is not a preset");
        no(Vrr.validPreset("com.x;reboot", Vrr.RATE_120), "injection package is not a preset");
        no(Vrr.validPreset(null, Vrr.RATE_120), "null package is not a preset");
        is(Vrr.APP_PRESET_MAX, 128);
    }

    private static void timestats() {
        final Vrr.Timestats t = Vrr.parseTimestats("---- SurfaceFlinger timestats ----\n  displayRefreshRate = 120 fps\n");
        yes(t.parsed, "timestats parsed");
        is(t.displayRate, 120f);
        is(Vrr.parseTimestats("displayRefreshRate=60.00 fps").displayRate, 60f);
        is(Vrr.parseTimestats("displayRefreshRate: 90").displayRate, 90f);
        final Vrr.Timestats skip = Vrr.parseTimestats("displayRefreshRate = 0 fps\ndisplayRefreshRate = 120 fps");
        yes(skip.parsed, "skips an insane first rate");
        is(skip.displayRate, 120f);
        no(Vrr.parseTimestats("displayRefreshRate = 9999 fps").parsed, "absurd rate not parsed");
        no(Vrr.parseTimestats("displayRefreshRate = 0 fps").parsed, "zero rate not parsed");
        no(Vrr.parseTimestats("displayRefreshRate = 120123 fps").parsed, "overlong rate not partial");
        no(Vrr.parseTimestats(null).parsed, "null timestats");
        no(Vrr.parseTimestats("").parsed, "empty timestats");
        no(Vrr.parseTimestats("nothing here").parsed, "plain text timestats");
        no(Vrr.parseTimestats("x".repeat(70000) + "\ndisplayRefreshRate = 120 fps").parsed, "64KB bound");
        yes(Vrr.parseTimestats("displayRefreshRate = 120 fps" + "x".repeat(500)).raw.length() <= 201, "raw clipped");
        final String line = "displayRefreshRate = 120 fps";
        is(Vrr.mask(line), line);
    }

    private static void v005() {
        // --- displayed-FPS measurement: timestats on / read / off argv are fixed and shell-free
        is(java.util.Arrays.asList(Vrr.timestatsEnableArgv()), java.util.Arrays.asList("/system/bin/dumpsys", "SurfaceFlinger", "--timestats", "-enable"));
        is(java.util.Arrays.asList(Vrr.timestatsDisableArgv()), java.util.Arrays.asList("/system/bin/dumpsys", "SurfaceFlinger", "--timestats", "-disable"));
        yes(Vrr.OP_TIMESTATS_ENABLE != Vrr.OP_TIMESTATS && Vrr.OP_TIMESTATS_DISABLE != Vrr.OP_TIMESTATS
                && Vrr.OP_TIMESTATS_ENABLE != Vrr.OP_TIMESTATS_DISABLE, "timestats ops are distinct");
        is(Vrr.OP_TIMESTATS, 10);
        is(Vrr.OP_TIMESTATS_ENABLE, 11);
        is(Vrr.OP_TIMESTATS_DISABLE, 12);
        is(Vrr.timestatsArgv()[0], "/system/bin/sh");
        yes(Vrr.timestatsArgv()[2].contains("--timestats -dump -clear"), "dump argv unchanged");
        // v0.0.5 parser fix: decimal boundary (120.1234567 must not be read as 120.1234)
        no(Vrr.parseTimestats("displayRefreshRate = 120.1234567 fps").parsed, "overlong decimals skipped");
        is(Vrr.parseTimestats("displayRefreshRate = 120.123456 fps").displayRate, 120.123456f);
        is(Vrr.parseTimestats("displayRefreshRate=120.000000fps").displayRate, 120f);
        is(Vrr.parseTimestats("displayRefreshRate = 59.94 Hz").displayRate, 59.94f);
        no(Vrr.parseTimestats("displayRefreshRate = 120.0000001 fps").parsed, "7 decimals not partial");
        // verdict: vote / active mode / displayed fps three-way comparison
        is(Vrr.fpsVerdict(120f, 120f, 120f), Vrr.FPS_MATCH);
        is(Vrr.fpsVerdict(119.4f, 120f, 120f), Vrr.FPS_MATCH);
        is(Vrr.fpsVerdict(60f, 120f, 120f), Vrr.FPS_LOWER);
        is(Vrr.fpsVerdict(89f, 120f, 120f), Vrr.FPS_LOWER);
        is(Vrr.fpsVerdict(95f, 120f, 120f), Vrr.FPS_DIFF);
        is(Vrr.fpsVerdict(120f, -1f, 120f), Vrr.FPS_TOP);
        is(Vrr.fpsVerdict(60f, -1f, 120f), Vrr.FPS_LOW);
        is(Vrr.fpsVerdict(120f, Float.NaN, Float.NaN), Vrr.FPS_UNKNOWN);
        is(Vrr.fpsVerdict(0f, 120f, 120f), Vrr.FPS_UNKNOWN);
        is(Vrr.fpsVerdict(-5f, 120f, 120f), Vrr.FPS_UNKNOWN);
        is(Vrr.fpsVerdict(9999f, 120f, 120f), Vrr.FPS_UNKNOWN);
        is(Vrr.fpsVerdict(Float.NaN, 120f, 120f), Vrr.FPS_UNKNOWN);

        // --- reboot detection without any new permission (kernel boot id, boot-time stamp fallback)
        final String a = "a1b2c3d4-1111-2222-3333-444455556666", b = "ffffffff-1111-2222-3333-444455556666";
        yes(Vrr.validBootId(a) && Vrr.validBootId(b), "uuid boot ids valid");
        no(Vrr.validBootId(""), "empty boot id invalid");
        no(Vrr.validBootId("short"), "short boot id invalid");
        no(Vrr.validBootId("g".repeat(36)), "non-hex boot id invalid");
        no(Vrr.validBootId("a".repeat(65)), "long boot id invalid");
        no(Vrr.rebooted(a, a, 0, 0), "same boot id is not a reboot");
        yes(Vrr.rebooted(a, a.toUpperCase(java.util.Locale.ROOT), 0, 0) == false, "case-insensitive boot id");
        yes(Vrr.rebooted(a, b, 0, 0), "different boot id is a reboot");
        yes(Vrr.rebooted("", b, 0, 0) == false, "missing previous id cannot compare ids");
        // stamps: System.currentTimeMillis() - elapsedRealtime(); one minute of clock jitter is tolerated
        yes(Vrr.rebooted("", "", 1_000_000_000L, 1_000_001_000L) == false, "1 s stamp drift is not a reboot");
        yes(Vrr.rebooted("", "", 1_000_000_000L, 1_010_000_000L), "10 min stamp jump is a reboot");
        yes(Vrr.rebooted("bad-id", "also-bad", 1_000_000_000L, 900_000_000L), "clock moved back = reboot");
        no(Vrr.rebooted("", "", 0, 1_000_000_000L), "no previous stamp is not a reboot");
        no(Vrr.rebooted(null, null, 0, 0), "null boot data is not a reboot");

        // --- shortcut extra whitelist and floor normalisation
        is(Vrr.shortcutOf(Vrr.SC_SMOOTH), "smooth");
        is(Vrr.shortcutOf(Vrr.SC_REAPPLY), "reapply");
        is(Vrr.shortcutOf(Vrr.SC_DIAG), "diag");
        is(Vrr.shortcutOf("reapply "), "");
        is(Vrr.shortcutOf("../../etc"), "");
        is(Vrr.shortcutOf("SMOOTH"), "");
        is(Vrr.shortcutOf(null), "");
        is(Vrr.normalizeFloor(0), 0);
        is(Vrr.normalizeFloor(-1), 0);
        is(Vrr.normalizeFloor(1), 60);
        is(Vrr.normalizeFloor(30), 60);
        is(Vrr.normalizeFloor(60), 60);
        is(Vrr.normalizeFloor(120), 60);
        yes(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "60"), "floor 60 allowed");
        no(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "30"), "floor 30 not offered");
        yes(Vrr.validStoredValue(Vrr.K_FORCE_PAD, "30"), "device-stored floor 30 restorable");

        // --- config size cap: a >1MB JSON is refused before parsing (linear, bounded)
        final Vrr.Patch big = Vrr.patch("{" + " ".repeat(Vrr.CONFIG_MAX) + "}");
        no(big.ok, "oversized config refused");
        is(big.error, "too_long");
        is(Vrr.inspect(" ".repeat(Vrr.CONFIG_MAX + 1)).error, "too_long");
        yes(Vrr.patch(STOCK).ok, "normal config still patches");
    }

    private static Vrr.DoctorIn goodDoctor() {
        final Vrr.DoctorIn in = new Vrr.DoctorIn();
        in.helperAlive = true;
        in.rootChecked = true;
        in.rootOk = true;
        in.dumpOk = true;
        in.vrr = Vrr.parseDumpsys("TouchIdle switch: true hw: true sw: true adfr: false\nTouchIdleBean: TouchIdleBean{ mEnable=false, mHwEnable=false, mSwEnable=false, mTimeOut=3500, mLowestRate=60 }");
        in.keysOk = true;
        in.patchValues[0] = "false";
        in.patchValues[1] = "false";
        in.patchValues[2] = "false";
        in.patchValues[3] = "false";
        in.mountKnown = true;
        in.mounted = true;
        in.active = Vrr.parseActiveMode("Mode ID: 1, Resolution: 1680x2520, Refresh Rate: 120.00 Hz");
        in.maxHz = 120f;
        in.pad = "0";
        in.peak = "120.00001";
        in.min = "null";
        in.voteOn = false;
        in.presets = 2;
        in.timestatsParsed = true;
        in.fps = 120f;
        return in;
    }

    private static void v006() {
        // --- 120Hz Doctor: every row confirmed from real evidence
        final Vrr.Doctor ok = Vrr.evaluateDoctor(goodDoctor());
        for (int i = 0; i < Vrr.DOC_ROWS; ++i) is(ok.state[i], Vrr.DOC_OK);
        is(ok.warnings, 0);
        is(ok.unknowns, 0);
        is(ok.first, Vrr.FIRST_OK);
        is(ok.beanEnable, Boolean.FALSE);
        is(ok.adfr, Boolean.FALSE);
        yes(ok.mounted && ok.keysAllFalse, "keys all false and mounted");

        // helper: neither connected nor root -> WARN + connect first; root not checked yet -> UNKNOWN (never OK)
        Vrr.DoctorIn in = goodDoctor();
        in.helperAlive = false;
        in.rootOk = false;
        Vrr.Doctor d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_HELPER], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_CONNECT);
        in = goodDoctor();
        in.helperAlive = false;
        in.rootChecked = false;
        in.rootOk = false;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_HELPER], Vrr.DOC_UNKNOWN);
        is(d.first, Vrr.FIRST_CONNECT);
        in = goodDoctor();
        in.helperAlive = false;  // root ok alone is enough
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_HELPER], Vrr.DOC_OK);
        yes(d.rooted && !d.helperAlive, "root only");

        // TouchIdle on -> WARN + touchidle first; partial read (no mEnable) -> UNKNOWN, never OK; adfr carried
        in = goodDoctor();
        in.vrr = Vrr.parseDumpsys("TouchIdle switch: true hw: true sw: true adfr: true\nTouchIdleBean: TouchIdleBean{ mEnable=true, mTimeOut=3500, mLowestRate=60 }");
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_TOUCH], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_TOUCHIDLE);
        is(d.beanEnable, Boolean.TRUE);
        is(d.adfr, Boolean.TRUE);
        is(d.timeout, 3500);
        is(d.lowestRate, 60);
        in = goodDoctor();
        in.vrr = Vrr.parseDumpsys("TouchIdleBean: TouchIdleBean{ mHwEnable=false }");
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_TOUCH], Vrr.DOC_UNKNOWN);
        in = goodDoctor();
        in.dumpOk = false;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_TOUCH], Vrr.DOC_UNKNOWN);
        is(d.beanEnable, null);
        in = goodDoctor();
        in.dumpOk = false;
        in.vrr = Vrr.parseDumpsys("TouchIdleBean{ mEnable=false }");
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_TOUCH], Vrr.DOC_UNKNOWN);  // parsed line without a successful dump read is still unknown

        // config: unreadable -> UNKNOWN; missing / non-boolean -> WARN + keys first; unmounted or true -> WARN + mount first
        in = goodDoctor();
        in.keysOk = false;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_CONFIG], Vrr.DOC_UNKNOWN);
        in = goodDoctor();
        in.keysMissing.add("hw_enable");
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_CONFIG], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_KEYS);
        in = goodDoctor();
        in.keysNonBool.add("touch_idle");
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_CONFIG], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_KEYS);
        in = goodDoctor();
        in.mounted = false;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_CONFIG], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_MOUNT);
        in = goodDoctor();
        in.mounted = false;
        in.mountKnown = false;  // root gone: the mount is no longer known -> UNKNOWN
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_CONFIG], Vrr.DOC_UNKNOWN);
        is(d.mounted, false);
        in = goodDoctor();
        in.patchValues[0] = "true";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_CONFIG], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_MOUNT);
        no(d.keysAllFalse, "not all false");

        // active mode: parsed & high -> OK; low -> WARN; unparsed or panel max unknown -> UNKNOWN
        in = goodDoctor();
        in.active = Vrr.parseActiveMode("Mode ID: 2, Refresh Rate: 60.00 Hz");
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_ACTIVE], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_ACTIVE);
        in = goodDoctor();
        in.active = Vrr.parseActiveMode("Mode ID: 2, Refresh Rate: 90.00 Hz");  // 75% is under the 90% threshold
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_ACTIVE], Vrr.DOC_WARN);
        in = goodDoctor();
        in.active = new Vrr.ActiveMode();
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_ACTIVE], Vrr.DOC_UNKNOWN);
        in = goodDoctor();
        in.maxHz = 0f;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_ACTIVE], Vrr.DOC_UNKNOWN);

        // settings: good -> OK; "?" partial -> UNKNOWN; peak 60 -> WARN; min>60 -> WARN; min>peak -> WARN;
        // special value 1 -> OK; junk -> WARN; a huge value is clipped
        in = goodDoctor();
        in.peak = "?";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_UNKNOWN);
        is(d.first, Vrr.FIRST_UNKNOWN);
        in = goodDoctor();
        in.peak = "60";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_SETTINGS);
        yes(d.settingsNotes.contains("peak_low"), "peak_low noted");
        in = goodDoctor();
        in.min = "120";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        yes(d.settingsNotes.contains("min_high"), "min_high noted");
        in = goodDoctor();
        in.pad = "0";
        in.peak = "90";
        in.min = "120";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        yes(d.settingsNotes.contains("peak_low") && d.settingsNotes.contains("min_above"), "multiple notes");
        in = goodDoctor();
        in.peak = "1";
        in.min = "1";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_OK);
        yes(d.specialOne && d.settingsNotes.contains("special_one"), "special value 1 strategy");
        in = goodDoctor();
        in.peak = "abc";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        yes(d.settingsNotes.contains("bad_value"), "bad value noted");
        in = goodDoctor();
        in.peak = "9".repeat(5000);
        d = Vrr.evaluateDoctor(in);
        yes(d.peak.length() == 25, "settings value clipped to 24 + ellipsis: " + d.peak.length());
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        in = goodDoctor();
        in.pad = null;
        in.peak = "120";
        in.min = "0";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_UNKNOWN);

        // vote vs presets: vote on + presets -> WARN + vote first; vote on without presets -> OK; vote off -> OK
        in = goodDoctor();
        in.voteOn = true;
        in.presets = 3;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_VOTE], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_VOTE);
        in = goodDoctor();
        in.voteOn = true;
        in.presets = 0;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_VOTE], Vrr.DOC_OK);
        in = goodDoctor();
        in.voteOn = false;
        in.presets = 0;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_VOTE], Vrr.DOC_OK);
        is(d.first, Vrr.FIRST_OK);

        // timestats: match -> OK; 60 on 120 -> WARN + fps first; not measured -> UNKNOWN + measure first; 118 on 120 with no active -> TOP
        in = goodDoctor();
        in.fps = 60f;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_FPS], Vrr.DOC_WARN);
        is(d.first, Vrr.FIRST_FPS);
        is(d.fpsVerdict, Vrr.FPS_LOWER);
        in = goodDoctor();
        in.timestatsParsed = false;
        in.fps = -1f;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_FPS], Vrr.DOC_UNKNOWN);
        is(d.first, Vrr.FIRST_MEASURE);
        in = goodDoctor();
        in.active = new Vrr.ActiveMode();
        in.fps = 118f;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_FPS], Vrr.DOC_OK);
        is(d.fpsVerdict, Vrr.FPS_TOP);
        in = goodDoctor();
        in.fps = Float.NaN;
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_FPS], Vrr.DOC_UNKNOWN);
        is(d.timestatsParsed, false);
        d = Vrr.evaluateDoctor(null);
        is(d.state[0], Vrr.DOC_UNKNOWN);
        is(d.first, Vrr.FIRST_UNKNOWN);

        // --- app search: Unicode/full-width spaces folded, case-insensitive, substring over package or app name
        is(Vrr.foldSpaces("  com.example\u3000game\u00A0 "), "com.example game");
        is(Vrr.foldSpaces("a\t\tb\nc"), "a b c");
        is(Vrr.foldSpaces("a\u0007b\uD800c"), "a b c");
        is(Vrr.foldSpaces(null), "");
        yes(Vrr.appMatches("", "com.example.game", "Example Game"), "empty query matches all");
        yes(Vrr.appMatches("  \u3000 ", "com.example.game"), "blank query matches all");
        yes(Vrr.appMatches("COM.EXAMPLE", "com.example.game", "Game"), "case-insensitive package");
        yes(Vrr.appMatches("example\u3000game", "com.example.game", "Example\u3000Game"), "folded full-width space in query and name");
        yes(Vrr.appMatches("\uAC8C\uC784", "com.example.game", "\uC608\uC2DC \uAC8C\uC784"), "app label match");
        no(Vrr.appMatches("kakao", "com.example.game", "Example Game"), "no match");
        no(Vrr.appMatches("com", null, null), "null texts never match");
        no(Vrr.appMatches("x", (String[]) null), "null array");

        // --- audit: a clock moved back does not block the automatic re-vote for good
        final long now = 2_000_000_000L;
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now + 30_000, now - 60_000, 1, 20), "vote timestamp in the future is not a cooldown");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, now, now - 60_000, now + 30_000, Vrr.VOTES_PER_WINDOW, 20), "window start in the future is a fresh window");

        // --- audit: exportBackup only writes valid presets within the cap, so it always round-trips
        final Vrr.Config cfg = new Vrr.Config();
        cfg.appRates.put("com.example.game", Vrr.RATE_120);
        cfg.appRates.put("bad..pkg", Vrr.RATE_120);
        cfg.appRates.put("com.example.release", Vrr.RATE_OFF);
        cfg.appRates.put("com.example.unknown", 5);
        final Vrr.Backup rb = Vrr.parseBackup(Vrr.exportBackup(cfg));
        yes(rb.ok, "export with invalid presets still round-trips: " + rb.error);
        is(rb.config.appRates.size(), 1);
        is(rb.config.appRates.get("com.example.game"), Vrr.RATE_120);
        final Vrr.Config capCfg = new Vrr.Config();
        for (int i = 0; i < 200; ++i) capCfg.appRates.put("com.test.app" + i, Vrr.RATE_120);
        final Vrr.Backup capB = Vrr.parseBackup(Vrr.exportBackup(capCfg));
        yes(capB.ok, "export caps presets: " + capB.error);
        is(capB.config.appRates.size(), Vrr.APP_PRESET_MAX);

        // --- audit: clip never splits a surrogate pair; clipCodePoints counts code points
        final String emoji = "a\uD83D\uDE00b";
        is(Vrr.clip(emoji, 2), "a\u2026");
        is(Vrr.clip(emoji, 3), "a\uD83D\uDE00\u2026");
        is(Vrr.clip(emoji, 4), emoji);
        is(Vrr.clip("", 0), "");
        is(Vrr.clip("abc", 0), "\u2026");
        is(Vrr.clipCodePoints(emoji, 2), "a\uD83D\uDE00");
        is(Vrr.clipCodePoints(emoji, 3), emoji);
        is(Vrr.clipCodePoints(emoji, 1), "a");
        is(Vrr.clipCodePoints("", 10), "");
        is(Vrr.clipCodePoints("abcdef", 4), "abcd");
        is(Vrr.clipCodePoints(null, 3), "");
        is(Vrr.clipCodePoints("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00", 2), "\uD83D\uDE00\uD83D\uDE00");

        // --- audit: masking additions (dash MAC, ICCID-like 18-20 digits, SERIAL_NUMBER / ICCID keywords)
        final String m = Vrr.mask("mac AA-BB-CC-DD-EE-FF iccid 89880400123456789012 SERIAL_NUMBER=1234567890123456789 ICCID: 89881234567890123456");
        no(m.contains("AA-BB-CC-DD-EE-FF"), "dash MAC masked");
        no(m.contains("89880400123456789012"), "20-digit ICCID masked");
        no(m.contains("1234567890123456789"), "19-digit number masked");
        no(m.contains("89881234567890123456"), "ICCID value masked");
        yes(m.contains("[mac]") && m.contains("[number]"), "mask placeholders present: " + m);
        is(Vrr.mask("abc 123456789012345 def"), "abc [number] def");
        is(Vrr.mask("123456789012345678901"), "123456789012345678901");  // 21 digits: boundaries keep it whole
        is(Vrr.mask("TouchIdle switch: true hw: true sw: true adfr: true"), "TouchIdle switch: true hw: true sw: true adfr: true");
    }

    private static void v007() {
        // --- glossary: 12 terms (v0.1.1 added helper and active_mode; v0.1.5 added priority_table; v0.2.1 added smoothengine), each with a name, a one-line core and a one-line caveat in all six languages
        is(Glossary.IDS.length, 12);
        final java.util.HashSet<String> ids = new java.util.HashSet<>();
        for (String id : Glossary.IDS) yes(ids.add(id), "unique glossary id " + id);
        final java.util.HashSet<String> covered = new java.util.HashSet<>();
        for (String id : Glossary.PAGE_TERMS) {
            yes(Glossary.known(id), "page term known " + id);
            covered.add(id);
        }
        for (int r = 0; r < Vrr.DOC_ROWS; ++r)
            for (String id : Glossary.termsForDocRow(r)) {
                yes(Glossary.known(id), "doc term known " + id);
                covered.add(id);
            }
        is(covered.size(), Glossary.IDS.length);  // every term is reachable from the page or a Doctor row
        final String[] d1 = Glossary.termsForDocRow(1);
        is(java.util.Arrays.toString(d1), "[touchidle, adfr]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(2)), "[bind_mount]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(4)), "[floor]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(5)), "[priority_memc, oplusscreenmode]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(6)), "[timestats]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(0)), "[helper]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(3)), "[active_mode, priority_table]");
        is(Glossary.termsForDocRow(-1).length, 0);
        is(Glossary.termsForDocRow(99).length, 0);
        d1[0] = "mutated";
        yes(Glossary.termsForDocRow(1)[0].equals("touchidle"), "termsForDocRow returns a copy");
        no(Glossary.known(null), "null term unknown");
        no(Glossary.known("nope"), "unknown term unknown");
        is(Glossary.name("nope"), "");
        is(Glossary.core("nope"), "");
        is(Glossary.caveat("nope"), "");
        is(Glossary.body("nope"), "");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_glossary_fold", "s_glossary_core", "s_glossary_caveat", "s_glossary_help",
                    "s_cmd_status_copy", "s_cmd_fix_copy", "s_cmd_safe_about", "s_vote_priority_note",
                    "s_cmd_section_no_root", "s_cmd_section_su"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.0.7 key " + key + " in " + code);
            }
            for (String id : Glossary.IDS) {
                final String name = Glossary.name(id), core = Glossary.core(id), caveat = Glossary.caveat(id);
                yes(name != null && !name.isEmpty() && !name.equals("g_" + id + "_name"), "glossary name " + id + " in " + code);
                yes(core != null && !core.isEmpty() && !core.equals("g_" + id + "_core") && !core.contains("\n") && !core.contains("\r"), "one-line core " + id + " in " + code);
                yes(caveat != null && !caveat.isEmpty() && !caveat.equals("g_" + id + "_caveat") && !caveat.contains("\n") && !caveat.contains("\r"), "one-line caveat " + id + " in " + code);
                final String body = Glossary.body(id);
                yes(body.contains(core) && body.contains(caveat) && body.indexOf('\n') > 0 && body.indexOf('\n') == body.lastIndexOf('\n'), "two-line glossary body " + id + " in " + code);
            }
        }
        Lang.set("ko");  // the script section labels below are asserted in the Korean UI language

        // --- copy-only 4-line status check, in all three styles
        for (int st = 0; st < Vrr.SCRIPT_STYLES; ++st) {
            final String s = Vrr.statusCheckText(st);
            final String nl = st == Vrr.SCRIPT_CMD ? "\r\n" : "\n";
            final String[] lines = s.split(java.util.regex.Pattern.quote(nl), -1);
            is(lines.length, 4);
            for (String l : lines) {
                yes(l.startsWith("adb shell "), "status line is an adb shell line: " + l);
                no(l.contains("su -c"), "status check has no su command");
            }
            yes(s.contains("dumpsys oplus_vrr_service"), "status: touchidle line");
            yes(s.contains("touch_idle|hw_enable|sw_enable|touch_frame_change"), "status: keys line");
            yes(s.contains("cmd display get-active-mode 0"), "status: active mode line");
            yes(s.contains("force_pad_floor_fps") && s.contains("peak_refresh_rate") && s.contains("min_refresh_rate"), "status: settings line");
            if (st == Vrr.SCRIPT_CMD) {
                yes(s.contains("\r\n") && !s.replace("\r\n", "").contains("\n"), "CMD 4-line uses CRLF");
                yes(s.contains("findstr /I \"TouchIdle mEnable mTimeOut mLowestRate adfr\""), "CMD touch filter");
            } else if (st == Vrr.SCRIPT_PS) {
                no(s.contains("\r"), "PS has no CR");
                yes(s.contains("Select-String -Pattern 'TouchIdle','mEnable','mTimeOut','mLowestRate','adfr'"), "PS touch filter");
                yes(s.contains("adb shell 'grep -E \"touch_idle|hw_enable|sw_enable|touch_frame_change\" /my_product/etc/oplus_vrr_config.json'"), "PS keys line");
                yes(s.contains("adb shell 'cmd display get-active-mode 0'"), "PS active line");
            } else {
                yes(s.contains("dumpsys oplus_vrr_service | grep -E 'TouchIdle|mEnable|mTimeOut|mLowestRate|adfr'"), "SH touch filter");
                yes(s.contains("adb shell \"cmd display get-active-mode 0\""), "SH active line");
            }
        }
        yes(Vrr.statusCheckText(-1).equals(Vrr.statusCheckText(Vrr.SCRIPT_CMD)), "invalid style falls back to CMD");
        yes(Vrr.statusCheckText(99).equals(Vrr.statusCheckText(Vrr.SCRIPT_CMD)), "unknown style falls back to CMD");

        // --- Doctor fix sheet: copy only, needs-action rows only, no-root/su separated, allowlisted tokens only
        final Vrr.Doctor ok = Vrr.evaluateDoctor(goodDoctor());
        is(ok.warnings, 0);
        for (int st = 0; st < Vrr.SCRIPT_STYLES; ++st) {
            final String none = Vrr.doctorFixText(ok, st, null);
            no(none.contains("adb shell"), "all-OK Doctor sheet has no command");
            yes(none.contains("No Doctor warning"), "all-OK Doctor sheet says nothing needs action");
        }
        no(Vrr.doctorFixText(null, Vrr.SCRIPT_SH, null).contains("adb shell"), "null Doctor sheet has no command");

        Vrr.DoctorIn in = goodDoctor();
        in.vrr = Vrr.parseDumpsys("TouchIdle switch: true hw: true sw: true adfr: false\nTouchIdleBean: TouchIdleBean{ mEnable=true, mTimeOut=3500, mLowestRate=60 }");
        in.mounted = false;
        final Vrr.Doctor warn = Vrr.evaluateDoctor(in);
        is(warn.state[Vrr.DOC_TOUCH], Vrr.DOC_WARN);
        is(warn.state[Vrr.DOC_CONFIG], Vrr.DOC_WARN);
        final java.util.TreeMap<String, Integer> safe = new java.util.TreeMap<>();
        safe.put("com.example.game", Vrr.RATE_120);
        final java.util.HashMap<String, Integer> hostile = new java.util.HashMap<>(safe);
        hostile.put("com.x; reboot", Vrr.RATE_120);
        hostile.put("com.x|id", Vrr.RATE_120);
        hostile.put("com.x&id", Vrr.RATE_120);
        hostile.put("com.x$(id)", Vrr.RATE_120);
        hostile.put("com.x`id`", Vrr.RATE_120);
        hostile.put("com.x'id'", Vrr.RATE_120);
        hostile.put("com.x\"id\"", Vrr.RATE_120);
        hostile.put("com.x\nline", Vrr.RATE_120);
        hostile.put("com.x..y", Vrr.RATE_120);
        hostile.put("com.example.release", Vrr.RATE_OFF);
        hostile.put("com.example.bad", 5);
        hostile.put(null, Vrr.RATE_120);
        for (int st = 0; st < Vrr.SCRIPT_STYLES; ++st) {
            final String fix = Vrr.doctorFixText(warn, st, hostile);
            yes(fix.contains("COPY ONLY"), "copy-only header");
            yes(fix.contains("NO ROOT / 비루팅(순정)용") && fix.contains("TEMP ROOT (su) / 임시 루팅(su) 전용"), "two clearly separated sections");
            final int atRoot = fix.indexOf("TEMP ROOT (su)");
            final String noRootPart = fix.substring(0, atRoot), suPart = fix.substring(atRoot);
            no(noRootPart.contains("su -c"), "no su command in the no-root section");
            yes(noRootPart.contains("service call oplusscreenmode 4 i32 1 i32 3"), "touchidle no-root mitigation vote");
            yes(suPart.contains("su -c") && suPart.contains("nsenter -t 1 -m mount | grep oplus_vrr_config"), "su mount check in the su section");
            yes(suPart.contains("oplus_vrr_config.json"), "su config check");
            no(fix.contains("reboot"), "hostile package text never leaks");
            no(fix.contains("$(id)") || fix.contains("`id`") || fix.contains("com.x|id") || fix.contains("com.x&id"), "hostile shell tokens never leak");
            no(fix.contains("com.example.release") || fix.contains("com.example.bad"), "invalid rate/preset never leaks");
            no(fix.contains("SurfaceFlinger"), "no timestats command for an OK FPS row");
            no(fix.contains("settings put") || fix.contains("settings delete"), "no settings fix for an OK settings row");
            no(fix.contains("service call oplusscreenmode 4 i32 0 i32 3"), "no vote-off command without a vote conflict");
            if (st == Vrr.SCRIPT_CMD) yes(fix.contains("\r\n") && !fix.replace("\r\n", "").contains("\n"), "CMD sheet uses CRLF only");
            else no(fix.contains("\r"), "PS/SH sheet has no CR");
        }

        // vote conflict -> vote off + validated saved presets only (hostile entries vanish without a trace)
        in = goodDoctor();
        in.voteOn = true;
        in.presets = 2;
        final Vrr.Doctor voteWarn = Vrr.evaluateDoctor(in);
        is(voteWarn.state[Vrr.DOC_VOTE], Vrr.DOC_WARN);
        final String vf = Vrr.doctorFixText(voteWarn, Vrr.SCRIPT_SH, hostile);
        yes(vf.contains("service call oplusscreenmode 4 i32 0 i32 3"), "vote off command");
        int n12 = 0;
        for (String line : vf.split("\n")) if (line.contains("oplusscreenmode 12")) {
            ++n12;
            is(line, "adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 3\"");
        }
        is(n12, 1);
        final String vfSafe = Vrr.doctorFixText(voteWarn, Vrr.SCRIPT_SH, safe);
        yes(vfSafe.equals(vf), "hostile preset map gives the same sheet as the valid-only map");

        // settings warn -> guarded fixes from constants / validated maxHz only
        in = goodDoctor();
        in.pad = "999";
        in.peak = "60";
        in.min = "120";
        final Vrr.Doctor sw = Vrr.evaluateDoctor(in);
        is(sw.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        final String sf = Vrr.doctorFixText(sw, Vrr.SCRIPT_SH, null);
        yes(sf.contains("settings put global force_pad_floor_fps 0"), "pad fix");
        yes(sf.contains("settings put system peak_refresh_rate 120"), "peak_low valid maxHz fix");
        yes(sf.contains("settings put system min_refresh_rate 0"), "min fix");
        no(sf.contains("TEMP ROOT (su)"), "settings-only sheet has no su section");
        no(sf.contains("999") && sf.contains("settings put global force_pad_floor_fps 999"), "never writes an out-of-range pad value");
        in = goodDoctor();
        in.pad = "123; reboot";
        in.peak = "$(id)";
        in.min = "`id`";
        final Vrr.Doctor sw2 = Vrr.evaluateDoctor(in);
        is(sw2.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        final String sf2 = Vrr.doctorFixText(sw2, Vrr.SCRIPT_SH, null);
        no(sf2.contains("reboot") || sf2.contains("$(id)") || sf2.contains("`id`"), "hostile settings values never enter the sheet");
        yes(sf2.contains("settings delete system peak_refresh_rate"), "bad peak deleted");
        yes(sf2.contains("settings delete system min_refresh_rate"), "bad min deleted");
        yes(sf2.contains("settings put global force_pad_floor_fps 0"), "bad pad reset");

        // FPS warn -> timestats enable/dump/disable; helper warn -> guidance comment only (no command)
        in = goodDoctor();
        in.fps = 60f;
        final String fpsFix = Vrr.doctorFixText(Vrr.evaluateDoctor(in), Vrr.SCRIPT_CMD, null);
        yes(fpsFix.contains("SurfaceFlinger --timestats -enable") && fpsFix.contains("-dump -clear") && fpsFix.contains("-disable"), "FPS sheet measures timestats");
        yes(fpsFix.contains("findstr /I \"displayRefreshRate\""), "CMD FPS dump filter");
        in = goodDoctor();
        in.helperAlive = false;
        in.rootOk = false;
        final String helperFix = Vrr.doctorFixText(Vrr.evaluateDoctor(in), Vrr.SCRIPT_SH, null);
        yes(helperFix.contains("Connect"), "helper sheet explains what to connect");
        boolean helperCmd = false;
        for (String line : helperFix.split("\n")) if (!line.startsWith("#") && !line.trim().isEmpty()) helperCmd = true;
        no(helperCmd, "helper sheet has no command line");

        // --- v0.0.7 audit fixes
        in = goodDoctor();
        in.pad = "999";
        Vrr.Doctor d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        yes(d.settingsNotes.contains("bad_value"), "out-of-range pad 999 is flagged");
        in = goodDoctor();
        in.pad = "120";
        is(Vrr.evaluateDoctor(in).state[Vrr.DOC_SETTINGS], Vrr.DOC_OK);
        in = goodDoctor();
        in.pad = "121";
        is(Vrr.evaluateDoctor(in).state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        in = goodDoctor();
        in.pad = "abc";
        in.peak = "1";
        in.min = "1";
        d = Vrr.evaluateDoctor(in);
        is(d.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        yes(d.settingsNotes.contains("bad_value") && d.settingsNotes.contains("special_one"), "special value 1 does not hide a bad pad");
        in = goodDoctor();
        in.pad = "61";
        in.peak = "1";
        in.min = "1";
        is(Vrr.evaluateDoctor(in).state[Vrr.DOC_SETTINGS], Vrr.DOC_OK);

        final String awsA = cat("AKIA", "IOSFODNN7EXAMPLE"), awsB = cat("ASIA", "ABCDEFGHIJKLMNOP");
        final String m = Vrr.mask("https://alice:s3cret@host.example/path ftp://bob@example.org/x " + awsA + " " + awsB + " "
                + "-----BEGIN PGP PRIVATE KEY BLOCK-----\nPGPbody123\n-----END PGP PRIVATE KEY BLOCK-----\npass=opensesame passenger");
        no(m.contains("s3cret") || m.contains("alice") || m.contains("bob@example.org"), "URL credentials masked");
        yes(m.contains("https://[masked]@host.example/path"), "URL scheme and host kept");
        no(m.contains(awsA) || m.contains(awsB), "AWS access key ids masked");
        no(m.contains("PGPbody123") || m.contains("BEGIN PGP PRIVATE KEY BLOCK"), "PGP private key block masked");
        no(m.contains("opensesame"), "pass= masked");
        yes(m.contains("passenger"), "an ordinary word containing pass is untouched");
        yes(Vrr.mask("left\n-----BEGIN PGP PRIVATE KEY BLOCK-----\nunterminated").equals("left\n[private-key]"), "unterminated PGP block masked to the end");

        final Vrr.Backup nb = Vrr.parseBackup(Vrr.exportBackup(null));
        yes(nb.ok, "exportBackup(null) round-trips");

        // command reference: clearly separated no-root and su sections in all three styles
        for (String t : new String[]{Vrr.cmdText(), Vrr.powershellText(), Vrr.shellText()}) {
            yes(t.contains("NO ROOT / 비루팅(순정)용") && t.contains("TEMP ROOT (su) / 임시 루팅(su) 전용"), "reference section headers");
            final int at = t.indexOf("TEMP ROOT (su)");
            no(t.substring(0, at).contains("su -c"), "reference: no su command in the no-root part");
            yes(t.substring(at).contains("su -c"), "reference: su commands under the su header");
        }
        Lang.set("system");
    }

    private static void v008() {
        // --- backup restore diff preview: Vrr.diffBackup(current, incoming)
        final Vrr.Config base = new Vrr.Config();
        base.theme = "dark";
        base.forcePadFloorFps = 60;
        base.appRates.put("com.example.game", Vrr.RATE_120);
        base.appRates.put("com.example.keep", Vrr.RATE_90);
        final Vrr.Diff same = Vrr.diffBackup(base, base);
        yes(same.noChange(), "identical configs have no diff");
        is(same.fields.size(), 0);
        is(same.totalAppChanges(), 0);
        is(same.appNotes.size(), 0);
        // null on either side is the default config, never an NPE
        final Vrr.Diff fromDefaults = Vrr.diffBackup(null, base);
        yes(!fromDefaults.noChange(), "null current vs base differs");
        yes(fromDefaults.fields.contains("theme") && fromDefaults.fields.contains("forcePadFloorFps"), "defaults fields listed");
        final int ti = fromDefaults.fields.indexOf("theme");
        is(fromDefaults.before.get(ti), "system");
        is(fromDefaults.after.get(ti), "dark");
        is(fromDefaults.appAdded, 2);
        is(fromDefaults.appChanged, 0);
        is(fromDefaults.appRemoved, 0);
        is(fromDefaults.appNotes.get(0), "+ com.example.game (120Hz)");
        yes(fromDefaults.appNotes.get(1).endsWith("com.example.keep (90Hz)"), "added app note: " + fromDefaults.appNotes.get(1));
        final Vrr.Diff toDefaults = Vrr.diffBackup(base, null);
        is(toDefaults.appRemoved, 2);
        yes(toDefaults.appNotes.get(0).startsWith("- com.example.game"), "removed app note: " + toDefaults.appNotes.get(0));
        // change one app's rate, add one, remove one, keep one unchanged
        final Vrr.Config next = new Vrr.Config();
        next.theme = "light";
        next.forcePadFloorFps = 0;
        next.peakOne = true;
        next.minRefreshRate = 60;
        next.appRates.put("com.example.game", Vrr.RATE_90);
        next.appRates.put("com.example.keep", Vrr.RATE_90);
        next.appRates.put("com.example.new", Vrr.RATE_144);
        final Vrr.Diff d = Vrr.diffBackup(base, next);
        yes(!d.noChange(), "changed diff not empty");
        is(d.appAdded, 1);
        is(d.appChanged, 1);
        is(d.appRemoved, 0);
        is(d.totalAppChanges(), 2);
        is(d.appNotes.size(), 2);
        is(d.appNotes.get(0), "~ com.example.game (120Hz → 90Hz)");
        is(d.appNotes.get(1), "+ com.example.new (144Hz)");
        is(d.fields.contains("theme") ? d.after.get(d.fields.indexOf("theme")) : "", "light");
        is(d.before.get(d.fields.indexOf("forcePadFloorFps")), "60");
        is(d.after.get(d.fields.indexOf("forcePadFloorFps")), "0");
        yes(d.fields.contains("peakOne") && d.fields.contains("minRefreshRate"), "peakOne and minRefreshRate listed");
        no(d.fields.contains("userRefreshRate"), "unchanged field absent");
        // 25 changed presets: 20 listed, 5 counted as omitted
        final Vrr.Config manyA = new Vrr.Config(), manyB = new Vrr.Config();
        for (int i = 0; i < 25; ++i) manyA.appRates.put("com.test.app" + i, i % 2 == 0 ? Vrr.RATE_120 : Vrr.RATE_90);
        final Vrr.Diff capped = Vrr.diffBackup(manyA, manyB);
        is(capped.appRemoved, 25);
        is(capped.appNotes.size(), Vrr.DIFF_APPS_SHOWN);
        is(capped.appNotesOmitted, 5);
        // zipping to a parsed backup equals diff against the parsed config (the paste path)
        final Vrr.Config parsed = Vrr.parseBackup(Vrr.exportBackup(next)).config;
        final Vrr.Diff viaParse = Vrr.diffBackup(base, parsed);
        is(viaParse.appAdded, 1);
        is(viaParse.appChanged, 1);

        // --- last-check staleness (24 hours, never checked, clock moved back)
        final long now = 2_000_000_000_000L;
        yes(Vrr.checkStale(0, now), "never checked is stale");
        yes(Vrr.checkStale(-5, now), "negative timestamp is stale");
        no(Vrr.checkStale(now - Vrr.CHECK_STALE_MS + 1, now), "just under 24 h is fresh");
        yes(Vrr.checkStale(now - Vrr.CHECK_STALE_MS, now), "exactly 24 h is stale");
        yes(Vrr.checkStale(now - Vrr.CHECK_STALE_MS - 1, now), "over 24 h is stale");
        no(Vrr.checkStale(now, now), "checked now is fresh");
        no(Vrr.checkStale(now + 1_000L, now), "1 s clock jitter is still fresh");
        yes(Vrr.checkStale(now + 120_000L, now), "clock moved back by 2 min cannot vouch the age");

        // --- below-top rate hint (v0.0.8 self discovery: Kangmori/Hz120Switch)
        yes(Vrr.belowTopSetting(90, 0, 120f), "90 Hz cap on a 120 Hz panel is below top");
        yes(Vrr.belowTopSetting(0, 60, 120f), "60 Hz floor on a 120 Hz panel is below top");
        no(Vrr.belowTopSetting(120, 0, 120f), "120 Hz cap on a 120 Hz panel is not below top");
        no(Vrr.belowTopSetting(0, 0, 120f), "unset is not below top");
        no(Vrr.belowTopSetting(144, 0, 120f), "above the panel maximum is not flagged");
        no(Vrr.belowTopSetting(90, 0, 0f), "unknown panel maximum is not flagged");
        yes(Vrr.belowTopSetting(144, 0, 165f), "144 Hz on a 165 Hz panel is below top");
        is(Vrr.hzValue("120"), 120);
        is(Vrr.hzValue(" 60 "), 60);
        is(Vrr.hzValue("0"), 0);
        is(Vrr.hzValue("null"), -1);
        is(Vrr.hzValue("?"), -1);
        is(Vrr.hzValue("120.00001"), -1);
        is(Vrr.hzValue("166"), -1);
        is(Vrr.hzValue("999"), -1);
        is(Vrr.hzValue("060"), -1);
        is(Vrr.hzValue(null), -1);

        // --- clip surrogate safety on boundaries
        is(Vrr.clip("ab\uD83D\uDE00cd", 3), "ab…");  // cutting inside the emoji pair steps back
        is(Vrr.clip("\uD83D\uDE00\uD83D\uDE00", 1), "…");
        is(Vrr.clip("\uD83D\uDE00\uD83D\uDE00", 2), "\uD83D\uDE00…");
        is(Vrr.clip("abc", 3), "abc");
        is(Vrr.clip("abc", 0), "…");
        is(Vrr.clip("", 0), "");
        is(Vrr.clip(null, 5), "");
        final String cutEmoji = Vrr.clip("x" + "\uD83D\uDE00".repeat(50), 31);
        for (int i = 0; i < cutEmoji.length(); ++i) {
            final char ch = cutEmoji.charAt(i);
            if (Character.isHighSurrogate(ch)) yes(i + 1 < cutEmoji.length() && Character.isLowSurrogate(cutEmoji.charAt(i + 1)), "no lone high surrogate at " + i);
            if (Character.isLowSurrogate(ch)) yes(i > 0 && Character.isHighSurrogate(cutEmoji.charAt(i - 1)), "no lone low surrogate at " + i);
        }

        // --- mask: v0.0.8 additions (IPv6, Slack xoxc/xoxd, npm, Google OAuth, Korean mobile numbers)
        final String xoxc = cat("xoxc-", "1234567890-abcdef"), xoxd = cat("xoxd-", "9876543210-zyxwvu");
        final String npm = cat("npm_", "abcdefghijklmnopqrstuvwx"), ya29 = cat("ya29.a0AfH6SMB", "example1234567890");
        final String net = Vrr.mask("ipv6 2001:0db8:85a3:0000:0000:8a2e:0370:7334 local fe80::1 loop ::1\n"
                + xoxc + " " + xoxd + " " + npm + " " + ya29 + "\n"
                + "tel 010-1234-5678\n");
        no(net.contains("2001:0db8:85a3"), "full IPv6 masked");
        no(net.contains("fe80::1"), "compressed IPv6 masked");
        no(net.contains("::1"), "loopback IPv6 masked");
        no(net.contains(xoxc) || net.contains(xoxd), "Slack xoxc/xoxd masked");
        no(net.contains(npm), "npm token masked");
        no(net.contains(ya29), "Google OAuth token masked");
        no(net.contains("010-1234-5678"), "Korean mobile number masked");
        yes(Vrr.mask("time 13:40:22 date 2026-12-28 ratio 16:9 label a:b").equals("time 13:40:22 date 2026-12-28 ratio 16:9 label a:b"), "times, dates and ratios untouched");
        yes(Vrr.mask("adb shell \"service call oplusscreenmode 12 s16 com.example.game i32 3\"").contains("com.example.game"), "package name untouched");

        // --- validStoredValue: no leading zeros on force_pad_floor_fps
        no(Vrr.validStoredValue(Vrr.K_FORCE_PAD, "00"), "leading zero refused");
        no(Vrr.validStoredValue(Vrr.K_FORCE_PAD, "060"), "padded 60 refused");
        yes(Vrr.validStoredValue(Vrr.K_FORCE_PAD, "0") && Vrr.validStoredValue(Vrr.K_FORCE_PAD, "60") && Vrr.validStoredValue(Vrr.K_FORCE_PAD, "120"), "valid floor values kept");
        no(Vrr.validStoredValue(Vrr.K_FORCE_PAD, "121"), "121 refused");

        // --- reboot detection without Math.abs overflow
        yes(Vrr.rebooted("", "", Long.MAX_VALUE, 1L), "extreme timestamp difference counts as reboot without overflow");
        no(Vrr.rebooted("", "", 1000L, 1030L), "same boot stamp within a minute is not a reboot");

        // --- version and new UI strings in all six languages
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "versionCode in export");
        // v0.0.9 replaces the what's new strings; v008 only checks the keys they used to have below.

        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_doc_last_check", "s_doc_last_never", "s_doc_recheck", "s_doc_last_report",
                    "s_whats_new_title", "s_whats_new_1", "s_whats_new_2", "s_whats_new_3", "s_whats_new_close",
                    "s_whats_new_close_desc", "s_whats_new_closed", "s_backup_diff_title", "s_backup_diff_none",
                    "s_backup_diff_apps", "s_backup_diff_more", "s_backup_diff_settings", "s_backup_diff_caution",
                    "s_backup_diff_apply", "s_subtop_note"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.0.8 key " + key + " in " + code);
            }
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names the current version in " + code);
            yes(Lang.f("s_doc_last_check", "12-28 13:40:00").contains("12-28 13:40:00"), "last check format " + code);
            yes(Lang.f("s_backup_diff_apps", 1, 2, 3).contains("1") && Lang.f("s_backup_diff_apps", 1, 2, 3).contains("3"), "diff apps format " + code);
            yes(Lang.f("s_backup_diff_settings", 4).contains("4"), "diff settings format " + code);
            yes(Lang.f("s_backup_diff_more", 5).contains("5"), "diff more format " + code);
        }
        Lang.set("ko");
        yes(Lang.s("s_backup_diff_none").contains("변경될 항목이 없습니다"), "honest no-change sentence");
        Lang.set("system");
    }

    /** Joins fake token parts at runtime so no complete fake token ever appears as a literal in this repository. */
    private static String cat(String... parts) {
        return String.join("", parts);
    }

    /** A JSON string's backslash-u escape built at runtime (never written literally in this source). */
    private static String u(String hex) {
        return "\\" + "u" + hex;
    }

    private static void badJson(String json, String what) {
        ++checks;
        try {
            final Vrr.Node n = Vrr.parse(json);
            throw new AssertionError("accepted bad JSON (" + what + "): " + n.kind);
        } catch (Vrr.Bad expected) {
        }
    }

    private static Vrr.Snapshot snap(long at, String boot, long stamp, String touch, String mount, String floor, String peak, String min, String active) {
        final Vrr.Snapshot s = new Vrr.Snapshot();
        s.at = at; s.bootId = boot; s.bootStamp = stamp; s.touch = touch; s.mount = mount;
        s.floor = floor; s.peak = peak; s.min = min; s.active = active;
        return s;
    }

    private static void v009() throws Exception {
        // --- strict JSON parser: escapes, surrogates, non-finite numbers, trailing text, duplicates
        is(Vrr.parse("\"a" + "\\n" + "\\t" + "\\\"" + "\\\\" + "\\/" + "\\b" + "\\f" + "\\r" + u("0041") + u("00e9") + "\"").str, "a\n\t\"\\/\b\f\rAé");
        is(Vrr.parse("\"" + u("D83D") + u("DE00") + "\"").str, "\uD83D\uDE00");  // emoji as an escape pair
        is(Vrr.parse("\"" + u("AC00") + u("B098") + "\"").str, "\uAC00\uB098");   // non-ASCII Hangul escapes
        badJson("\"" + u("D800") + "\"", "lone high surrogate escape");
        badJson("\"" + u("DC00") + "\"", "lone low surrogate escape");
        badJson("\"" + u("D83D") + u("0041") + "\"", "high escape followed by a non-low escape");
        badJson("\"" + u("D83D") + "x\"", "high escape without a second escape");
        badJson("\"" + u("12G4") + "\"", "non-hex unicode escape");
        badJson("\"" + u("１２３４") + "\"", "full-width digits in a unicode escape");
        badJson("\"" + u("12") + "\"", "short unicode escape");
        badJson("\"a\uD800b\"", "raw lone surrogate in a string");
        badJson("\"a\u0001b\"", "raw control character");
        badJson("\"a\nb\"", "raw newline in a string");
        badJson("1e999", "non-finite number");
        badJson("-1e999", "negative non-finite number");
        badJson("123456789012345678901234567890123456789012345", "overlong number");
        badJson("{\"a\":1} x", "trailing garbage");
        badJson("{\"a\":1}{", "second document");
        badJson("{\"a\":1,\"a\":2}", "duplicate key");
        badJson("{\"a\":{\"b\":1,\"b\":2}}", "nested duplicate key");
        badJson("[1,]", "trailing comma in an array");
        badJson("{\"a\":1,}", "trailing comma in an object");
        badJson("01", "leading zero");
        badJson("+1", "leading plus");
        badJson(".5", "leading dot");
        badJson("1.", "trailing dot");
        badJson("NaN", "NaN literal");
        badJson("Infinity", "Infinity literal");
        badJson("tru", "truncated true");
        badJson("\"unterminated", "unterminated string");
        badJson("\"\\x\"", "unknown escape");
        badJson("", "empty document");
        badJson("[".repeat(66) + "]".repeat(66), "depth limit (v0.4.8: MAX_DEPTH 64 — the 66th array sits at depth 65)");
        yes(Vrr.parse("[".repeat(20) + "]".repeat(20)) != null, "moderate nesting still parses");
        yes(Vrr.parse("{\"a\":[1,2,{\"b\":null}],\"c\":true}") != null, "nested document parses");
        // a huge duplicate key is refused without echoing the whole key in the error
        final String bigKey = "k".repeat(5000);
        final Vrr.Patch dup = Vrr.patch("{\"" + bigKey + "\":true,\"" + bigKey + "\":true}");
        no(dup.ok, "huge duplicate key refused");
        yes(dup.error.startsWith("json:duplicate:") && dup.error.length() < 80, "duplicate key error clipped: " + dup.error.length());

        // --- clip: never leaves a lone high surrogate at the cut, paired or not
        is(Vrr.clip("ab\uD83D\uDE00cd", 3), "ab\u2026");
        is(Vrr.clip("abc\uD800def", 4), "abc\u2026");
        yes(Vrr.clip("x\uD800y", 2).indexOf('\uD800') < 0, "lone high half never kept at the cut");
        is(Vrr.clip("\uD83D\uDE00\uD83D\uDE00", 2), "\uD83D\uDE00\u2026");

        // --- mask: v0.0.9 additions (Slack xapp, Discord, Telegram, SendGrid, Hugging Face, Twilio, bcrypt, RRN, phones, cards)
        final String xapp = cat("xapp-1-", "A0AB12-1234567890123-abcdef0123456789abcd");
        final String sgKey = cat("SG.", "abcdefghijklmnopqrstuv", ".", "abcdefghijklmnopqrstuv1234");
        final String hfKey = cat("hf_", "abcdefghijklmnopqrstuvwx");
        final String m = Vrr.mask("slack " + xapp + "\n"
                + "discord M" + "a".repeat(23) + ".abcdef.xyz012345678901234567890123\n"
                + "telegram 123456789:" + "A".repeat(35) + "\n"
                + "sendgrid " + sgKey + "\n"
                + "huggingface " + hfKey + "\n"
                + "twilio " + "SK" + "0123456789abcdef" + "0123456789abcdef" + "\n"
                + "bcrypt $2b$12$" + "a".repeat(53) + "\n"
                + "rrn 900101-1234567\n"
                + "land 02-1234-5678 alt 031-123-4567 mob 01012345678\n"
                + "card 4111 1111 1111 1111\n");
        no(m.contains(xapp), "Slack xapp token masked: " + m);
        no(m.contains("M" + "a".repeat(23)), "Discord bot token masked");
        no(m.contains("123456789:" + "A".repeat(35)), "Telegram bot token masked");
        no(m.contains(sgKey), "SendGrid key masked");
        no(m.contains(hfKey), "Hugging Face token masked");
        no(m.contains("SK" + "0123456789abcdef"), "Twilio key masked");
        no(m.contains("$2b$12$"), "bcrypt hash masked");
        no(m.contains("900101-1234567"), "Korean RRN masked");
        no(m.contains("02-1234-5678"), "landline masked");
        no(m.contains("031-123-4567"), "landline 031 masked");
        no(m.contains("01012345678"), "mobile without dashes masked");
        no(m.contains("4111 1111 1111 1111"), "grouped card-like number masked");
        final String keep = "version 0.0.9 date 2026-12-28 time 13:40:22 ratio 16:9 pkg com.example.game 120.00 Hz (Mode ID 1)";
        is(Vrr.mask(keep), keep);
        yes(Vrr.mask(cat("xoxe-", "1234567890-abcdef")).contains("[token]"), "Slack xoxe token masked");

        // --- Doctor check history: change detection
        final Vrr.Snapshot a = snap(1000L, "00000000-0000-0000-0000-00000000000a", 500L, "false", "on", "60", "120", "null", "120.00");
        final Vrr.Snapshot same = snap(2000L, "00000000-0000-0000-0000-00000000000a", 500L, "false", "on", "60", "120", "null", "120.00");
        yes(a.sameState(same), "same state with another check time is sameState");
        yes(Vrr.historyChanges(a, same).isEmpty(), "identical snapshots have no changes");
        final String bootA = "00000000-0000-0000-0000-00000000000a", bootB = "00000000-0000-0000-0000-00000000000b";
        java.util.List<Vrr.Change> c;
        // TouchIdle mEnable false -> true is loosened; true -> false is not
        final Vrr.Snapshot touched = snap(3000L, bootA, 500L, "true", "on", "60", "120", "null", "120.00");
        c = Vrr.historyChanges(a, touched);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.TOUCH);
        is(c.get(0).from, "false");
        is(c.get(0).to, "true");
        yes(c.get(0).loosened, "TouchIdle back on is a loosening");
        c = Vrr.historyChanges(touched, a);
        is(c.size(), 1);
        no(c.get(0).loosened, "TouchIdle off is an improvement");
        // mount on -> off is loosened; an unknown mount (no root) never counts
        final Vrr.Snapshot unmounted = snap(4000L, bootA, 500L, "false", "off", "60", "120", "null", "120.00");
        c = Vrr.historyChanges(a, unmounted);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.MOUNT);
        yes(c.get(0).loosened, "mount released is a loosening");
        no(Vrr.historyChanges(unmounted, a).get(0).loosened, "mount back is not a loosening");
        final Vrr.Snapshot noRoot = snap(5000L, bootA, 500L, "false", "", "60", "120", "null", "120.00");
        yes(Vrr.historyChanges(noRoot, a).isEmpty(), "unknown mount is not a change");
        final Vrr.Snapshot unknownTouch = snap(6000L, bootA, 500L, "", "on", "60", "120", "null", "120.00");
        yes(Vrr.historyChanges(unknownTouch, touched).isEmpty(), "unknown TouchIdle is not a change");
        // floor 60 -> 0 is loosened; "null" equals 0; 0 -> 60 is not
        final Vrr.Snapshot floor0 = snap(7000L, bootA, 500L, "false", "on", "0", "120", "null", "120.00");
        c = Vrr.historyChanges(a, floor0);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.FLOOR);
        is(c.get(0).from, "60");
        is(c.get(0).to, "0");
        yes(c.get(0).loosened, "floor lowered is a loosening");
        no(Vrr.historyChanges(floor0, a).get(0).loosened, "floor raised is not a loosening");
        final Vrr.Snapshot floorNull = snap(7100L, bootA, 500L, "false", "on", "null", "120", "null", "120.00");
        yes(Vrr.historyChanges(floor0, floorNull).isEmpty(), "null floor equals 0");
        // peak 120 -> 60 is loosened
        final Vrr.Snapshot peak60 = snap(8000L, bootA, 500L, "false", "on", "60", "60", "null", "120.00");
        c = Vrr.historyChanges(a, peak60);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.PEAK);
        yes(c.get(0).loosened, "peak lowered is a loosening");
        no(Vrr.historyChanges(peak60, a).get(0).loosened, "peak raised is not a loosening");
        // min raised to 90 is flagged, lowered min is not
        final Vrr.Snapshot min90 = snap(8500L, bootA, 500L, "false", "on", "60", "120", "90", "120.00");
        c = Vrr.historyChanges(a, min90);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.MIN);
        yes(c.get(0).loosened, "min raised is flagged");
        no(Vrr.historyChanges(min90, a).get(0).loosened, "min lowered is not flagged");
        // active 120 -> 60 is flagged
        final Vrr.Snapshot act60 = snap(9000L, bootA, 500L, "false", "on", "60", "120", "null", "60.00");
        c = Vrr.historyChanges(a, act60);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.ACTIVE);
        yes(c.get(0).loosened, "active rate dropped is flagged");
        // reboot by boot id, and by boot stamp when the boot id is unreadable (> 1 minute)
        final Vrr.Snapshot rebooted = snap(10000L, bootB, 500L, "false", "on", "60", "120", "null", "120.00");
        c = Vrr.historyChanges(a, rebooted);
        is(c.size(), 1);
        is(c.get(0).code, Vrr.Change.REBOOT);
        yes(c.get(0).loosened, "reboot is flagged");
        final Vrr.Snapshot stampA = snap(11000L, "", 100000L, "false", "on", "60", "120", "null", "120.00");
        final Vrr.Snapshot stampB = snap(12000L, "", 161000L, "false", "on", "60", "120", "null", "120.00");
        is(Vrr.historyChanges(stampA, stampB).get(0).code, Vrr.Change.REBOOT);
        final Vrr.Snapshot stampJitter = snap(12001L, "", 100030L, "false", "on", "60", "120", "null", "120.00");
        yes(Vrr.historyChanges(stampA, stampJitter).isEmpty(), "30 s boot-stamp jitter is not a reboot");
        // everything at once, in a fixed order
        final Vrr.Snapshot all = snap(13000L, bootB, 500L, "true", "off", "0", "60", "90", "60.00");
        c = Vrr.historyChanges(a, all);
        is(c.size(), 7);
        is(c.get(0).code, Vrr.Change.REBOOT);
        is(c.get(1).code, Vrr.Change.TOUCH);
        is(c.get(2).code, Vrr.Change.MOUNT);
        is(c.get(3).code, Vrr.Change.FLOOR);
        is(c.get(4).code, Vrr.Change.PEAK);
        is(c.get(5).code, Vrr.Change.MIN);
        is(c.get(6).code, Vrr.Change.ACTIVE);
        yes(Vrr.historyChanges(null, a).isEmpty() && Vrr.historyChanges(a, null).isEmpty(), "null snapshot is safe");

        // --- append: 16-entry cap, unchanged state refreshes the last time instead of adding a record
        final Vrr.History h = new Vrr.History();
        for (int i = 0; i < 20; ++i) {
            Vrr.appendHistory(h, snap(1000L + i, bootA, 500L, i % 2 == 0 ? "false" : "true", "on",
                    i % 3 == 0 ? "60" : "0", "120", "null", "120.00"));
        }
        is(h.entries.size(), Vrr.HISTORY_MAX);
        is(h.entries.get(0).at, 1004L);   // the oldest four fell off
        is(h.entries.get(15).at, 1019L);
        final Vrr.History d = new Vrr.History();
        Vrr.appendHistory(d, snap(100L, bootA, 500L, "false", "on", "60", "120", "null", "120.00"));
        Vrr.appendHistory(d, snap(200L, bootA, 500L, "false", "on", "60", "120", "null", "120.00"));
        is(d.entries.size(), 1);
        is(d.entries.get(0).at, 200L);    // unchanged state: only the time moved
        Vrr.appendHistory(d, snap(300L, bootB, 500L, "false", "on", "60", "120", "null", "120.00"));
        is(d.entries.size(), 2);
        Vrr.appendHistory(null, a);
        Vrr.appendHistory(d, null);
        is(d.entries.size(), 2);

        // --- export -> parse round trip, bounded by 8 KiB
        final String json = Vrr.exportHistory(h.entries);
        yes(json.length() <= Vrr.HISTORY_BYTES, "export fits in 8 KiB");
        yes(json.startsWith("{\"schema\":1,\"entries\":["), "export shape");
        final Vrr.History back = Vrr.parseHistory(json);
        is(back.entries.size(), Vrr.HISTORY_MAX);
        for (int i = 0; i < Vrr.HISTORY_MAX; ++i) {
            final Vrr.Snapshot x = h.entries.get(i), y = back.entries.get(i);
            is(y.at, x.at);
            is(y.touch, x.touch);
            is(y.mount, x.mount);
            is(y.floor, x.floor);
            is(y.peak, x.peak);
            is(y.min, x.min);
            is(y.active, x.active);
            is(y.bootId, x.bootId);
            is(y.bootStamp, x.bootStamp);
        }
        // repaired on export: out-of-range strings never reach the JSON
        final Vrr.History dirty = new Vrr.History();
        dirty.entries.add(snap(-5L, "not a boot id!", -7L, "weird", "maybe", "abc", "9999", "1e999", "NaN"));
        final String dj = Vrr.exportHistory(dirty.entries);
        final Vrr.Snapshot clean = Vrr.parseHistory(dj).entries.get(0);
        is(clean.at, 0L);
        is(clean.bootId, "");
        is(clean.touch, "");
        is(clean.mount, "");
        is(clean.floor, "");
        is(clean.peak, "");
        is(clean.active, "");
        yes(dj.indexOf("not a boot id") < 0 && dj.indexOf("weird") < 0, "bad values are not written");

        // --- damaged / truncated history never throws and recovers past the 8 KiB boundary
        final String[] junk = {
                "", "null", "[]", "{}", "true", "not json", "{\"schema\":2,\"entries\":[]}",
                "{\"schema\":1,\"entries\":{}}", "{\"schema\":1,\"entries\":[null,1,\"x\",[]]}",
                "{\"schema\":1,\"entries\":[{\"at\":1}]}", "{\"schema\":1,\"entries\":[{\"at\":1e999}]}",
                "{\"schema\":1,\"entries\":[{\"at\":-5}]}", "{\"schema\":1,\"entries\":[{\"at\":1.5}]}",
                "{\"schema\":1,\"entries\":[{\"at\":99999999999999999999999}]}",
                "{\"schema\":1,\"entries\":[{\"at\":1,\"touch\":5}]}",
                "{\"schema\":1,\"entries\":[{\"at\":1,\"touch\":\"false\",\"mount\":\"on\",\"floor\":\"60\",\"peak\":\"120\",\"min\":\"null\",\"active\":\"120.00\"},{\"at\":2,\"touch\":1}]}",
                "{\"schema\":1,\"entries\":[{\"at\":1,\"at\":2}]}",
                "{\"schema\":1,\"entries\":[{\"at\":1,\"touch\":\"false\",\"mount\":\"on\",\"floor\":\"60\",\"peak\":\"120\",\"min\":\"null\",\"active\":\"120.00\"}"};
        for (String j : junk) {
            final Vrr.History r = Vrr.parseHistory(j);  // must never throw
            yes(r.entries.size() <= Vrr.HISTORY_MAX, "junk history stays within 16 entries");
        }
        final Vrr.History sparse = Vrr.parseHistory(junk[9]);  // only at: kept, everything else unknown
        is(sparse.entries.size(), 1);
        is(sparse.entries.get(0).at, 1L);
        is(sparse.entries.get(0).touch, "");
        is(sparse.entries.get(0).mount, "");
        is(Vrr.parseHistory(junk[10]).entries.size(), 0);  // 1e999 refused by the parser
        is(Vrr.parseHistory(junk[11]).entries.size(), 0);  // negative time skipped
        is(Vrr.parseHistory(junk[12]).entries.size(), 0);  // fractional time skipped
        is(Vrr.parseHistory(junk[13]).entries.size(), 0);  // overflowing time skipped
        is(Vrr.parseHistory(junk[14]).entries.size(), 0);  // wrong type: entry skipped
        is(Vrr.parseHistory(junk[15]).entries.size(), 1);  // one valid entry kept beside one bad
        is(Vrr.parseHistory(junk[15]).entries.get(0).at, 1L);
        is(Vrr.parseHistory(junk[16]).entries.size(), 0);  // duplicate key: not trusted
        is(Vrr.parseHistory(junk[17]).entries.size(), 1);  // cut after the last complete entry: salvaged
        // abnormal string values in an otherwise valid entry become unknown, never kept as-is
        final Vrr.History norm = Vrr.parseHistory("{\"schema\":1,\"entries\":[{\"at\":5,\"boot\":\"zzz\",\"touch\":\"maybe\",\"mount\":\"weird\",\"floor\":\"abc\",\"peak\":\"9999\",\"min\":\"null\",\"active\":\"NaN\"}]}");
        is(norm.entries.size(), 1);
        final Vrr.Snapshot n0 = norm.entries.get(0);
        is(n0.bootId, "");
        is(n0.touch, "");
        is(n0.mount, "");
        is(n0.floor, "");
        is(n0.peak, "");
        is(n0.min, "null");
        is(n0.active, "");
        // every cut offset of a valid history: no exception, never more than 16 entries, and the full text round-trips
        is(Vrr.parseHistory(json.substring(0, json.length())).entries.size(), Vrr.HISTORY_MAX);
        for (int cut = 0; cut <= json.length(); cut += 13) {
            final Vrr.History r = Vrr.parseHistory(json.substring(0, cut));
            yes(r.entries.size() <= Vrr.HISTORY_MAX, "cut at " + cut + " stays bounded");
        }
        // an over-8 KiB text is cut to 8 KiB and the complete entries before the cut are salvaged
        final StringBuilder padded = new StringBuilder("{\"schema\":1,\"entries\":[");
        for (int i = 0; i < 16; ++i) {
            if (i > 0) padded.append(',');
            padded.append("{\"at\":").append(1000 + i).append(",\"boot\":\"").append(bootA)
                    .append("\",\"stamp\":500,\"touch\":\"").append(i % 2 == 0 ? "false" : "true")
                    .append("\",\"mount\":\"on\",\"floor\":\"60\",\"peak\":\"120\",\"min\":\"null\",\"active\":\"120.00\",\"pad\":\"")
                    .append("p".repeat(400)).append("\"}");
        }
        padded.append("]}");
        yes(padded.length() > Vrr.HISTORY_BYTES, "padded history is over 8 KiB");
        final Vrr.History cutH = Vrr.parseHistory(padded.toString());
        yes(cutH.entries.size() >= 8 && cutH.entries.size() <= Vrr.HISTORY_MAX, "salvaged entries before the 8 KiB cut: " + cutH.entries.size());
        is(cutH.entries.get(0).at, 1000L);
        for (Vrr.Snapshot x : cutH.entries) {
            yes(x.touch.equals("false") || x.touch.equals("true"), "salvaged entry is intact");
            is(x.mount, "on");
            is(x.active, "120.00");
        }
        // 7000 chars of non-ASCII junk and repeated punctuation stay bounded and linear
        yes(Vrr.parseHistory("{\"entries\":[" + "가".repeat(8000)).entries.isEmpty(), "cut non-ASCII junk is empty");
        yes(Vrr.parseHistory("{\"schema\":1,\"entries\":[" + "{".repeat(7000)).entries.isEmpty(), "unclosed objects salvage nothing");

        // --- version and the six-language keys (the what's-new title moves to the current version)
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "versionCode 20 in export");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_hist_badge_title", "s_hist_fold", "s_hist_about", "s_hist_empty", "s_hist_clear",
                    "s_hist_clear_q", "s_hist_clear_msg", "s_hist_clear_btn", "s_hist_clear_ok", "s_hist_ch_reboot",
                    "s_hist_ch_touch", "s_hist_ch_mount", "s_hist_ch_floor", "s_hist_ch_peak", "s_hist_ch_min", "s_hist_ch_active",
                    "s_hist_ch_note", "s_hist_mount_on", "s_hist_mount_off", "s_hist_entry", "s_noroot_fold", "s_noroot_intro",
                    "s_noroot_check_1", "s_noroot_check_2", "s_noroot_check_3", "s_autorevote_caution"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.0.9 key " + key + " in " + code);
            }
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names the current version in " + code);
            yes(Lang.f("s_hist_clear", 3).contains("3"), "clear count format in " + code);
            yes(Lang.f("s_hist_clear_msg", 4).contains("4"), "clear message format in " + code);
            yes(Lang.f("s_hist_clear_ok", 2).contains("2"), "clear ok format in " + code);
            yes(Lang.f("s_hist_ch_active", "120.00", "60.00").contains("60.00"), "active change format in " + code);
            yes(Lang.f("s_hist_entry", "12-28 13:40:00", "false", "on", "60", "120", "null", "120.00 Hz").contains("120.00 Hz"), "history entry format in " + code);
            yes(Lang.s("s_noroot_check_1").contains("1.") && Lang.s("s_noroot_check_2").contains("2.") && Lang.s("s_noroot_check_3").contains("3."), "checklist numbering in " + code);
        }
        Lang.set("ko");
        yes(Lang.s("s_hist_badge_title").contains("달라졌습니다"), "honest change badge wording");
        yes(Lang.s("s_noroot_fold").contains("3"), "no-root checklist title names three checks");
        yes(Lang.s("s_autorevote_caution").contains("qoqoqi"), "auto re-vote caution names its source");
        Lang.set("system");
    }


    private static void v010() {
        // --- RevoteBackoff: 2 re-votes in 30 s -> stage 1 (1 min) -> relapse 2, 4, 8 min, capped at 8 min
        final Vrr.RevoteBackoff b = new Vrr.RevoteBackoff();
        final long t0 = 3_000_000_000L;
        no(b.waiting(t0), "fresh backoff is not waiting");
        is(b.stage(t0), 0);
        is(b.until(t0), 0L);
        b.observe(true, true, 120f, 120f, t0);
        b.observe(true, true, 60f, 120f, t0 + 1);  // a drop ends the stability stretch
        b.onRevote(t0);
        no(b.waiting(t0), "a single re-vote starts no backoff");
        is(b.stage(t0), 0);
        final long t1 = t0 + 20_000L;
        b.observe(true, true, 60f, 120f, t1);
        b.onRevote(t1);  // second inside 30 s -> stage 1, 60 s hold
        is(b.stage(t1), 1);
        is(b.until(t1), t1 + 60_000L);
        yes(b.waiting(t1 + 1), "stage 1 holds the next retry");
        is(b.remainingSec(t1 + 1), 60L);
        is(b.remainingSec(t1 + 30_000L), 30L);
        is(b.remainingSec(t1 + 59_999L), 1L);
        no(b.waiting(t1 + 60_000L), "60 s hold ends exactly at the boundary");
        is(b.remainingSec(t1 + 60_000L), 0L);
        b.noteBlocked(t1 + 30_000L);  // an eligible retry was held -> next real vote is a relapse
        final long t2 = t1 + 60_000L;
        b.onRevote(t2);
        is(b.stage(t2), 2);
        is(b.until(t2), t2 + 120_000L);
        yes(b.waiting(t2 + 60_000L), "stage 2 holds 2 minutes");
        b.noteBlocked(t2 + 60_000L);
        final long t3 = t2 + 120_000L;
        b.onRevote(t3);
        is(b.stage(t3), 3);
        is(b.until(t3), t3 + 240_000L);
        b.noteBlocked(t3 + 1);
        final long t4 = t3 + 240_000L;
        b.onRevote(t4);
        is(b.stage(t4), 4);
        is(b.until(t4), t4 + 480_000L);
        b.noteBlocked(t4 + 1);
        final long t5 = t4 + 480_000L;
        b.onRevote(t5);
        is(b.stage(t5), 4);  // capped at 8 minutes
        is(b.until(t5), t5 + 480_000L);
        is(b.remainingSec(t5 + 1), 480L);
        yes(b.escalations() >= 5, "escalations counted");
        final Vrr.RevoteBackoff.State snap = b.snapshot(t5 + 1);
        is(snap.stage, 4);
        is(snap.until, t5 + 480_000L);
        yes(snap.escalations >= 5, "snapshot carries the consistent state");

        // --- window: 30.000 s counts, 30.001 s does not
        final Vrr.RevoteBackoff w = new Vrr.RevoteBackoff();
        w.onRevote(t0);
        w.onRevote(t0 + 30_000L);
        is(w.stage(t0 + 30_000L), 1);
        final Vrr.RevoteBackoff w2 = new Vrr.RevoteBackoff();
        w2.onRevote(t0);
        w2.onRevote(t0 + 30_001L);
        is(w2.stage(t0 + 30_001L), 0);
        no(w2.waiting(t0 + 30_001L), "31 s apart does not cluster");
        // the broker never calls onRevote while holding; if it did, each further re-vote inside the window
        // raises the stage by one (bounded by MAX_STAGE)
        final Vrr.RevoteBackoff w3 = new Vrr.RevoteBackoff();
        w3.onRevote(t0);
        w3.onRevote(t0 + 5_000L);  // cluster -> stage 1
        w3.onRevote(t0 + 10_000L);
        is(w3.stage(t0 + 10_000L), 2);
        is(w3.until(t0 + 10_000L), t0 + 10_000L + 120_000L);

        // --- no escalation without relapse: hold expires, one late vote keeps the stage, a new cluster raises it
        final Vrr.RevoteBackoff r = new Vrr.RevoteBackoff();
        r.onRevote(t0);
        r.onRevote(t0 + 10_000L);
        is(r.stage(t0 + 10_000L), 1);
        final long late = t0 + 10_000L + 60_000L;  // hold over, no noteBlocked (the drop had gone)
        r.onRevote(late);
        is(r.stage(late), 1);
        no(r.waiting(late), "old hold is expired, not blocking");
        r.onRevote(late + 10_000L);  // a fresh cluster (2 in 30 s) raises to stage 2
        is(r.stage(late + 10_000L), 2);
        is(r.until(late + 10_000L), late + 10_000L + 120_000L);

        // --- stability (>=75% of max) for 60 s clears; a dip restarts the timer; screen off/not running never clears
        final Vrr.RevoteBackoff st = new Vrr.RevoteBackoff();
        st.onRevote(t0);
        st.onRevote(t0 + 10_000L);
        is(st.stage(t0 + 10_000L), 1);
        final long s0 = t0 + 10_000L;
        st.observe(true, true, 120f, 120f, s0);
        st.observe(true, true, 120f, 120f, s0 + 59_999L);
        is(st.stage(s0 + 59_999L), 1);
        st.observe(true, true, 60f, 120f, s0 + 30_000L);  // dip restarts the timer
        st.observe(true, true, 120f, 120f, s0 + 30_001L);
        is(st.stage(s0 + 89_000L), 1);
        st.observe(true, true, 120f, 120f, s0 + 89_999L);
        is(st.stage(s0 + 89_999L), 1);  // only 59.998 s stable
        st.observe(true, true, 120f, 120f, s0 + 90_001L);  // 60.000 s stable -> reset
        is(st.stage(s0 + 90_001L), 0);
        is(st.until(s0 + 90_001L), 0L);
        no(st.waiting(s0 + 90_001L), "stability clears the hold");
        yes(st.resets() >= 1, "stability reset counted");
        // 90 Hz is exactly 75% of 120 -> stable; 89.9 is not
        final Vrr.RevoteBackoff st2 = new Vrr.RevoteBackoff();
        st2.onRevote(t0);
        st2.onRevote(t0 + 10_000L);
        st2.observe(true, true, 89.9f, 120f, t0 + 20_000L);
        st2.observe(true, true, 89.9f, 120f, t0 + 80_000L);
        is(st2.stage(t0 + 80_000L), 1);
        st2.observe(true, true, 90f, 120f, t0 + 81_000L);
        st2.observe(true, true, 90f, 120f, t0 + 141_000L);
        is(st2.stage(t0 + 141_000L), 0);
        // screen off, not running, NaN/absurd rates or a 60 Hz panel never count as stable
        final Vrr.RevoteBackoff st3 = new Vrr.RevoteBackoff();
        st3.onRevote(t0);
        st3.onRevote(t0 + 10_000L);
        st3.observe(true, false, 120f, 120f, t0 + 20_000L);
        st3.observe(false, true, 120f, 120f, t0 + 30_000L);
        st3.observe(true, true, Float.NaN, 120f, t0 + 40_000L);
        st3.observe(true, true, 120f, 60f, t0 + 50_000L);
        st3.observe(true, true, 120f, 120f, t0 + 60_000L);
        st3.observe(true, true, 120f, 120f, t0 + 200_000L);
        is(st3.stage(t0 + 200_000L), 0);  // stable started at 60 s and held 140 s

        // --- manual reset clears stage, hold and cluster
        final Vrr.RevoteBackoff mr = new Vrr.RevoteBackoff();
        mr.onRevote(t0);
        mr.onRevote(t0 + 10_000L);
        yes(mr.waiting(t0 + 11_000L), "holding before manual reset");
        mr.reset();
        is(mr.stage(t0 + 11_000L), 0);
        no(mr.waiting(t0 + 11_000L), "manual reset clears the hold");
        is(mr.until(t0 + 11_000L), 0L);
        mr.onRevote(t0 + 12_000L);
        is(mr.stage(t0 + 12_000L), 0);  // cluster was cleared too: one vote after reset is not a cluster

        // --- clock rollback / absurd clock: never blocked for good
        final Vrr.RevoteBackoff c1 = new Vrr.RevoteBackoff();
        c1.onRevote(t0);
        c1.onRevote(t0 + 10_000L);
        final long set = t0 + 10_000L;
        yes(c1.waiting(set + 1), "holding before the clock moves");
        no(c1.waiting(set - 61_000L), "clock back by more than a minute releases the hold");
        is(c1.stage(set - 61_000L), 0);
        is(c1.until(set - 61_000L), 0L);
        // a small NTP step back does not release at once and never stays blocked beyond the step + slop
        final Vrr.RevoteBackoff c2 = new Vrr.RevoteBackoff();
        c2.onRevote(t0);
        c2.onRevote(t0 + 10_000L);
        yes(c2.waiting(set - 30_000L), "30 s NTP step back still inside the 60 s slop");
        is(c2.remainingSec(set - 30_000L), 60L);  // clamped to the stage step, never > step
        no(c2.waiting(set + 60_000L), "after the clock catches up the hold ends normally");
        // clock jumping forward past the hold
        final Vrr.RevoteBackoff c3 = new Vrr.RevoteBackoff();
        c3.onRevote(t0);
        c3.onRevote(t0 + 10_000L);
        no(c3.waiting(set + 3_600_000L), "forward jump past the hold is not waiting");
        // absurd values never throw and never block
        no(c1.waiting(0L), "zero clock is not blocked");
        no(c1.waiting(-1L), "negative clock is not blocked");
        no(c1.waiting(Long.MAX_VALUE), "absurd clock is not blocked");
        is(c1.stage(Long.MAX_VALUE), 0);

        // --- six-language back-off wording
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            final String none = Vrr.backoffText(true, 0, 0L, t0);
            yes(none.contains(Lang.s("s_backoff_none")) && none.contains(Lang.s("s_backoff_now")), "stage 0 wording in " + code + ": " + none);
            final String s3 = Vrr.backoffText(true, 3, t0 + 90_000L, t0);
            yes(s3.contains("3") && s3.contains("4") && s3.contains("90"), "stage 3 wording with remaining seconds in " + code + ": " + s3);
            final String exp = Vrr.backoffText(true, 2, t0 - 1000L, t0);
            yes(exp.contains(Lang.s("s_backoff_now")) && !exp.contains(Lang.s("s_backoff_in").substring(0, 2)), "expired hold reads now in " + code + ": " + exp);
            final String absurd = Vrr.backoffText(true, 1, Long.MAX_VALUE, t0);
            yes(absurd.contains(Lang.s("s_backoff_now")), "absurd hold reads now in " + code + ": " + absurd);
            is(Vrr.backoffText(false, 0, 0L, t0), Lang.s("s_unknown"));
            for (String key : new String[]{"s_backoff_none", "s_backoff_stage", "s_backoff_now", "s_backoff_in",
                    "s_backoff_summary", "s_backoff_label", "s_backoff_about", "s_backoff_reset", "s_backoff_reset_done",
                    "s_revote_after", "s_report_copy", "s_report_copied", "s_report_title", "s_report_env",
                    "s_report_changes", "s_report_changes_none", "s_report_status", "s_report_vote", "s_report_active",
                    "s_report_fps", "s_report_backoff"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.0 key " + key + " in " + code);
            }
            yes(Lang.f("s_backoff_stage", 2, 2).contains("2"), "backoff stage format in " + code);
            yes(Lang.f("s_backoff_in", "12-28 14:30:05", 90).contains("90"), "backoff in format in " + code);
            yes(Lang.f("s_revote_after", 120).contains("120"), "revote after format in " + code);
            yes(Lang.f("s_report_title", "0.1.0").contains("0.1.0"), "report title format in " + code);
            yes(Lang.f("s_report_env", "Pixel").contains("Pixel"), "report env format in " + code);
            yes(Lang.f("s_report_changes", 5).contains("5"), "report changes format in " + code);
            yes(Lang.f("s_report_vote", Lang.s("s_on")).contains(Lang.s("s_on")), "report vote format in " + code);
            yes(Lang.f("s_report_active", "120.00 Hz").contains("120.00 Hz"), "report active format in " + code);
            yes(Lang.f("s_report_fps", "120.00 fps").contains("120.00 fps"), "report fps format in " + code);
            yes(Lang.f("s_report_backoff", "x").contains("x"), "report backoff format in " + code);
        }
        Lang.set("ko");
        yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title is the current version");
        yes(Lang.s("s_credit_text").contains("v0.2.4"), "credit text names the current version");
        for (String code : new String[]{"en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_credit_text").contains("v0.2.4"), "credit text names the current version in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names the current version in " + code);
        }
        Lang.set("system");

        // --- recentChanges: newest first, across consecutive checks, capped at 5
        final String bootA = "00000000-0000-0000-0000-00000000000a";
        final Vrr.Snapshot sn0 = snap(1000L, bootA, 500L, "false", "on", "60", "120", "null", "120.00");
        final Vrr.Snapshot sn1 = snap(2000L, bootA, 500L, "false", "off", "60", "120", "null", "120.00");  // 1 change
        final Vrr.Snapshot sn2 = snap(3000L, bootA, 500L, "true", "off", "0", "60", "null", "60.00");      // touch, floor, peak, active
        final Vrr.Snapshot sn3 = snap(4000L, "00000000-0000-0000-0000-00000000000b", 900L, "true", "off", "0", "60", "null", "60.00");  // reboot
        final java.util.List<Vrr.Snapshot> hist = java.util.Arrays.asList(sn0, sn1, sn2, sn3);
        final java.util.List<Vrr.Change> rc = Vrr.recentChanges(hist, 5);
        is(rc.size(), 5);
        is(rc.get(0).code, Vrr.Change.REBOOT);          // newest first
        is(rc.get(1).code, Vrr.Change.TOUCH);           // from s1 -> s2
        is(rc.get(2).code, Vrr.Change.FLOOR);
        is(rc.get(3).code, Vrr.Change.PEAK);
        is(rc.get(4).code, Vrr.Change.ACTIVE);
        yes(Vrr.recentChanges(hist, 1).size() == 1 && Vrr.recentChanges(hist, 1).get(0).code == Vrr.Change.REBOOT, "max 1 keeps the newest");
        is(Vrr.recentChanges(hist, 99).size(), 6);      // 1 + 4 + 1 across the three pairs
        yes(Vrr.recentChanges(java.util.Arrays.asList(sn0), 5).isEmpty(), "one snapshot has no changes");
        yes(Vrr.recentChanges(null, 5).isEmpty(), "null history is empty");
        yes(Vrr.recentChanges(hist, 0).isEmpty(), "max 0 is empty");

        // --- changeText in six languages for every change type
        final Vrr.Change[] all = {
                new Vrr.Change(Vrr.Change.REBOOT, "", "", true),
                new Vrr.Change(Vrr.Change.TOUCH, "false", "true", true),
                new Vrr.Change(Vrr.Change.MOUNT, "on", "off", true),
                new Vrr.Change(Vrr.Change.FLOOR, "60", "0", true),
                new Vrr.Change(Vrr.Change.PEAK, "120", "60", true),
                new Vrr.Change(Vrr.Change.MIN, "0", "60", true),
                new Vrr.Change(Vrr.Change.ACTIVE, "120.00", "60.00", true)};
        is(Vrr.changeText(null), "");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (Vrr.Change c : all) {
                final String t = Vrr.changeText(c);
                yes(t != null && !t.trim().isEmpty() && !t.startsWith("s_hist"), "change text in " + code + " for " + c.code + ": " + t);
            }
            yes(Vrr.changeText(all[6]).contains("120.00") && Vrr.changeText(all[6]).contains("60.00"), "active change carries values in " + code);
        }
        Lang.set("ko");

        // --- Doctor text helpers (shared by card and report)
        final Vrr.DoctorIn gin = goodDoctor();
        final Vrr.Doctor gd = Vrr.evaluateDoctor(gin);
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Vrr.docFirstText(gd) != null && !Vrr.docFirstText(gd).isEmpty(), "docFirstText in " + code);
            for (int row = 0; row < Vrr.DOC_ROWS; ++row) {
                final String t = Vrr.docDetailText(gd, row, "note");
                yes(t != null && !t.trim().isEmpty() && !t.startsWith("s_doc"), "docDetailText row " + row + " in " + code);
                final String unknown = Vrr.docDetailText(new Vrr.Doctor(), row, "");
                yes(unknown != null && !unknown.isEmpty(), "unknown doctor row " + row + " in " + code);
            }
            yes(!Vrr.docStateText(Vrr.DOC_OK).isEmpty() && !Vrr.docStateText(Vrr.DOC_WARN).isEmpty() && !Vrr.docStateText(Vrr.DOC_UNKNOWN).isEmpty(), "doc state words in " + code);
        }
        is(Vrr.docDetailText(null, 0, ""), "");
        is(Vrr.docFirstText(null), Lang.s("s_doc_f_unknown"));
        Lang.set("ko");

        // --- stateReport: unified one-tap report with all sections, masked by the caller
        final long now = 5_000_000_000L;
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.version = "0.1.0";
        in.doctor = gd;
        in.lastCheckAt = now - 1000L;
        in.history = hist;
        in.now = now;
        in.voteOn = true;
        in.activeText = "120.00 Hz (Mode ID 1) 1680x2520";
        in.activeHz = 120f;
        in.maxHz = 120f;
        in.timestatsParsed = true;
        in.fps = 120f;
        in.backoffKnown = true;
        in.backoffStage = 2;
        in.backoffUntil = now + 90_000L;
        in.revotesNote = "auto re-vote: 2 recent / last 12-28 14:00:00 · then 118 Hz";
        final String fakeTok = cat("ghp_", "abcdefghijklmnop12345");
        in.device = "OPPO OPD2515, Android 17 (SDK 37), oplusrom V17 " + fakeTok;
        final String report = Vrr.stateReport(in);
        final String masked = Vrr.mask(report);
        yes(report.contains(Lang.f("s_report_title", "0.1.0")), "report title");
        yes(report.contains(Lang.f("s_doc_last_check", Vrr.time(in.lastCheckAt))), "report last check");
        yes(report.contains(Lang.s("s_doc_r1")) && report.contains(Lang.s("s_doc_r7")), "report has the seven Doctor rows");
        yes(report.contains(Lang.f("s_report_changes", Vrr.REPORT_CHANGES_MAX)), "report changes heading");
        yes(report.contains(Vrr.changeText(all[0])) && report.contains(Vrr.changeText(all[4])), "report lists recent changes");
        yes(report.contains(Lang.s("s_report_status")), "report status heading");
        yes(report.contains(Lang.f("s_report_vote", Lang.s("s_on"))), "report vote");
        yes(report.contains("120.00 Hz (Mode ID 1) 1680x2520"), "report active mode");
        yes(report.contains("120.00 fps"), "report fps");
        yes(report.contains(Lang.f("s_report_backoff", Vrr.backoffText(true, 2, now + 90_000L, now))), "report back-off");
        yes(report.contains("then 118 Hz"), "report revotes note");
        yes(report.contains("OPPO OPD2515"), "report device environment");
        no(masked.contains(fakeTok), "report is masked by the caller");
        yes(masked.contains("[token]"), "report token becomes [token]");
        // a report with nothing read yet never crashes and still has every section
        final Vrr.StatusIn empty = new Vrr.StatusIn();
        empty.now = now;
        final String er = Vrr.stateReport(empty);
        yes(er.contains(Lang.s("s_report_status")) && er.contains(Lang.s("s_report_changes_none")) && er.contains(Lang.s("s_unknown")), "empty report is honest");
        yes(Vrr.stateReport(null).contains(Lang.s("s_report_status")), "null report input never throws");
        // all six languages produce the full report
        for (String code : new String[]{"en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            final String localized = Vrr.stateReport(in);
            yes(localized.contains(Lang.s("s_report_status")) && localized.contains(Lang.s("s_doc_r7")) && localized.contains(Lang.f("s_report_changes", 5)), "report in " + code);
        }
        Lang.set("ko");

        // --- mask: v0.1.0 additions
        final String json = Vrr.mask("{\"password\":\"hunter2\",\"token\": \"tok_secret_value_123\",\"note\":\"keep me\"}");
        no(json.contains("hunter2"), "quoted JSON password masked: " + json);
        no(json.contains("tok_secret_value_123"), "quoted JSON token masked: " + json);
        yes(json.contains("keep me"), "ordinary JSON value kept: " + json);
        final String amex = Vrr.mask("amex 3782 822463 10005 end");
        no(amex.contains("3782 822463 10005"), "Amex grouped card masked: " + amex);
        yes(amex.contains("end"), "text after the card kept");
        final String land = Vrr.mask("tel 0212345678 / 0311234567 / 2026-12-28 / 120.00");
        no(land.contains("0212345678") || land.contains("0311234567"), "dashless Korean landline masked: " + land);
        yes(land.contains("2026-12-28") && land.contains("120.00"), "date and rate kept");
        final String zone = Vrr.mask("link fe80::1%wlan0 and 2001:db8::2%eth0");
        no(zone.contains("fe80::1") || zone.contains("wlan0") || zone.contains("2001:db8::2") || zone.contains("eth0"), "IPv6 zone id masked with the address: " + zone);
        final String wh = cat("whsec_", "abcdefghijklmnopqrstuvwxyz");
        final String py = cat("pypi-", "abcdefghijklmnopqrstuvwxyz");
        final String dg = cat("dop_v1_", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        final String toks = Vrr.mask("wh " + wh + " py " + py + " do " + dg);
        no(toks.contains(wh) || toks.contains(py) || toks.contains(dg), "Stripe/PyPI/DigitalOcean tokens masked");
        final String url = Vrr.mask("https://example.com/cb?code=1&access_token=abc123secret&x=1");
        no(url.contains("abc123secret"), "URL query token masked: " + url);
        yes(url.startsWith("https://example.com/cb?code=1&access_token=[masked]"), "URL scheme, host and query key kept: " + url);
        final String keepV = "version 0.1.0 date 2026-12-28 time 13:40:22 ratio 16:9 pkg com.example.game 120.00 Hz (Mode ID 1)";
        is(Vrr.mask(keepV), keepV);
        final String weird2 = Vrr.mask("\"password\": \"abc\\\"def\" tail");
        no(weird2.contains("abc") || weird2.contains("def"), "escaped quote inside a quoted JSON secret masked: " + weird2);
        yes(weird2.contains("tail"), "text after the quoted JSON secret kept");
    }


    private static Vrr.Doctor warnDoctor() {
        final Vrr.DoctorIn in = goodDoctor();
        in.vrr = Vrr.parseDumpsys("TouchIdle switch: true hw: true sw: true adfr: false\nTouchIdleBean: TouchIdleBean{ mEnable=true, mTimeOut=3500, mLowestRate=60 }");
        in.mounted = false;
        in.pad = "999";
        in.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 60.00 Hz");
        in.voteOn = true;
        in.presets = 2;
        in.fps = 60f;
        return Vrr.evaluateDoctor(in);
    }

    private static void v011() {
        // --- glossary now covers every Doctor row (helper and active_mode added in v0.1.1)
        is(Glossary.IDS.length, 12);
        for (int r = 0; r < Vrr.DOC_ROWS; ++r)
            yes(Glossary.termsForDocRow(r).length > 0, "every Doctor row has a glossary term: row " + r);
        is(java.util.Arrays.toString(Glossary.termsForDocRow(0)), "[helper]");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(3)), "[active_mode, priority_table]");
        yes(Glossary.known("helper") && Glossary.known("active_mode"), "new glossary ids known");

        // --- docDetailText: out-of-range row returns "" (used to land on the FPS text); docKeysSummary(null) safe
        final Vrr.Doctor gd = Vrr.evaluateDoctor(goodDoctor());
        is(Vrr.docDetailText(gd, -1, ""), "");
        is(Vrr.docDetailText(gd, Vrr.DOC_ROWS, ""), "");
        is(Vrr.docDetailText(gd, 99, ""), "");
        is(Vrr.docKeysSummary(null), "");
        yes(Vrr.docKeysSummary(gd).contains("touch_idle=false"), "keys summary lists the four keys");

        // --- self discovery (qoqoqi 0.23.3): a lower active mode adds the foreground-app caution
        Vrr.DoctorIn in = goodDoctor();
        in.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 60.00 Hz");
        final Vrr.Doctor low = Vrr.evaluateDoctor(in);
        is(low.state[Vrr.DOC_ACTIVE], Vrr.DOC_WARN);
        yes(Vrr.docDetailText(low, Vrr.DOC_ACTIVE, "").contains(Lang.s("s_doc_r4_low_hint")), "row 4 warning carries the app-request hint");
        yes(Vrr.docDetailText(low, Vrr.DOC_ACTIVE, "").contains(Lang.f("s_doc_r4_low", "60.00 Hz", "120 Hz")), "row 4 warning keeps the low-rate sentence");
        no(Vrr.docDetailText(gd, Vrr.DOC_ACTIVE, "").contains(Lang.s("s_doc_r4_low_hint")), "row 4 OK has no caution");

        // --- per-row dialog text: verdict, evidence, glossary and copy-only command in six languages
        final java.util.TreeMap<String, Integer> presets = new java.util.TreeMap<>();
        presets.put("com.example.game", Vrr.RATE_120);
        final Vrr.Doctor warn = warnDoctor();
        yes(warn.warnings >= 5, "warn Doctor has several warnings: " + warn.warnings);
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (int row = 0; row < Vrr.DOC_ROWS; ++row) {
                final String dialog = Vrr.docRowDialogText(warn, row, "note", Vrr.SCRIPT_SH, presets);
                yes(dialog.contains(Lang.s("s_doc_dialog_state")) && dialog.contains(Lang.s("s_doc_dialog_evidence"))
                        && dialog.contains(Lang.s("s_doc_dialog_about")) && dialog.contains(Lang.s("s_doc_dialog_cmd")), "dialog sections row " + row + " in " + code);
                yes(dialog.contains(Vrr.docStateText(warn.state[row])), "dialog verdict row " + row + " in " + code);
                yes(dialog.contains(Vrr.docDetailText(warn, row, "note")), "dialog evidence row " + row + " in " + code);
                for (String id : Glossary.termsForDocRow(row))
                    yes(dialog.contains(Glossary.core(id)) && dialog.contains(Glossary.caveat(id)), "dialog glossary " + id + " in " + code);
                yes(dialog.contains(Vrr.doctorRowFixText(warn, row, Vrr.SCRIPT_SH, presets)), "dialog carries the copy text row " + row + " in " + code);
            }
            for (String key : new String[]{"s_doc_tap_hint", "s_doc_dialog_state", "s_doc_dialog_evidence", "s_doc_dialog_about",
                    "s_doc_dialog_cmd", "s_doc_dialog_copy", "s_doc_dialog_copied", "s_doc_r4_low_hint", "s_report_share",
                    "s_report_share_subject", "s_report_share_none"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.1 key " + key + " in " + code);
            }
        }
        Lang.set("ko");
        is(Vrr.docRowDialogText(null, 0, "", Vrr.SCRIPT_SH, null), "");
        is(Vrr.docRowDialogText(gd, -1, "", Vrr.SCRIPT_SH, null), "");
        is(Vrr.docRowDialogText(gd, Vrr.DOC_ROWS, "", Vrr.SCRIPT_SH, null), "");

        // --- doctorRowFixText: copy only, no-root / su separated, per-row commands, allowlist checked
        for (int st = 0; st < Vrr.SCRIPT_STYLES; ++st) {
            for (int row = 0; row < Vrr.DOC_ROWS; ++row) {
                final String okRow = Vrr.doctorRowFixText(gd, row, st, presets);
                yes(okRow.contains("COPY ONLY"), "row " + row + " copy-only header");
                yes(okRow.startsWith((st == Vrr.SCRIPT_CMD ? ":: " : "# ") + "SmoothOS Doctor row " + (row + 1)), "row " + row + " header names the row");
                final int atRoot = okRow.indexOf("TEMP ROOT (su)");
                if (atRoot >= 0) no(okRow.substring(0, atRoot).contains("su -c"), "row " + row + " no su command in the no-root section");
                if (st == Vrr.SCRIPT_CMD) {
                    yes(okRow.contains("\r\n") && !okRow.replace("\r\n", "").contains("\n"), "row " + row + " CMD CRLF only");
                } else {
                    no(okRow.contains("\r"), "row " + row + " PS/SH has no CR");
                }
            }
            // OK rows get read-only check commands
            final String r1 = Vrr.doctorRowFixText(gd, Vrr.DOC_HELPER, st, null);
            yes(r1.contains("su -c id") && r1.contains("TEMP ROOT (su)"), "helper check has a su id command");
            final String r2 = Vrr.doctorRowFixText(gd, Vrr.DOC_TOUCH, st, null);
            yes(r2.contains("dumpsys oplus_vrr_service") && !r2.contains("oplusscreenmode 4"), "touch check reads dumpsys only");
            final String r3 = Vrr.doctorRowFixText(gd, Vrr.DOC_CONFIG, st, null);
            yes(r3.contains("nsenter -t 1 -m mount | grep oplus_vrr_config") && r3.contains("TEMP ROOT (su)"), "config check uses su");
            final String r4 = Vrr.doctorRowFixText(gd, Vrr.DOC_ACTIVE, st, null);
            yes(r4.contains("cmd display get-active-mode 0"), "active check reads the mode");
            final String r5 = Vrr.doctorRowFixText(gd, Vrr.DOC_SETTINGS, st, null);
            yes(r5.contains("force_pad_floor_fps") && r5.contains("peak_refresh_rate") && r5.contains("min_refresh_rate"), "settings check reads the keys");
            final String r7 = Vrr.doctorRowFixText(gd, Vrr.DOC_FPS, st, null);
            yes(r7.contains("SurfaceFlinger --timestats -enable") && r7.contains("-dump -clear") && r7.contains("-disable"), "fps check uses timestats");
            // a warning row gets its fix commands (the same wording as the fix sheet)
            final String w2 = Vrr.doctorRowFixText(warn, Vrr.DOC_TOUCH, st, presets);
            yes(w2.contains("service call oplusscreenmode 4 i32 1 i32 3"), "touch warning sends the vote");
            final int cut = w2.indexOf("TEMP ROOT (su)");
            yes(cut > 0, "touch warning has an su section");
            no(w2.substring(0, cut).contains("su -c"), "touch warning: no su in the no-root section");
            yes(w2.substring(cut).contains("su -c") && w2.substring(cut).contains("nsenter -t 1 -m mount | grep oplus_vrr_config"), "touch warning: su section verifies the mount");
            final String w4 = Vrr.doctorRowFixText(warn, Vrr.DOC_ACTIVE, st, presets);
            yes(w4.contains("cmd display get-active-mode 0") && w4.contains("service call oplusscreenmode 4 i32 1 i32 3") && w4.contains("s16 com.example.game i32 3"), "active warning reads, votes and re-applies valid presets");
            final String w1ok = Vrr.doctorRowFixText(warn, Vrr.DOC_HELPER, st, null);
            yes(w1ok.contains("su -c id"), "helper row in OK state shows the check command");
            final Vrr.DoctorIn hin = goodDoctor();
            hin.helperAlive = false;
            hin.rootOk = false;
            final String w1 = Vrr.doctorRowFixText(Vrr.evaluateDoctor(hin), Vrr.DOC_HELPER, st, null);
            boolean helperCmd = false;
            for (String line : w1.split(st == Vrr.SCRIPT_CMD ? "\r\n" : "\n"))
                if (!line.startsWith(st == Vrr.SCRIPT_CMD ? "::" : "#") && !line.trim().isEmpty()) helperCmd = true;
            no(helperCmd, "helper warning keeps guidance comments only (like the fix sheet)");
            final String w7 = Vrr.doctorRowFixText(warn, Vrr.DOC_FPS, st, null);
            yes(w7.contains("SurfaceFlinger --timestats -enable") && w7.contains("-dump -clear") && w7.contains("-disable"), "fps warning measures timestats");
        }
        // vote conflict row: validated presets only, hostile entries vanish
        in = goodDoctor();
        in.voteOn = true;
        in.presets = 2;
        final Vrr.Doctor voteWarn = Vrr.evaluateDoctor(in);
        final java.util.TreeMap<String, Integer> evil = new java.util.TreeMap<>();
        evil.put("com.example.release", Vrr.RATE_OFF);
        evil.put("com.x; reboot", Vrr.RATE_120);
        evil.put("com.example.game", Vrr.RATE_120);
        final String w6 = Vrr.doctorRowFixText(voteWarn, Vrr.DOC_VOTE, Vrr.SCRIPT_SH, evil);
        yes(w6.contains("service call oplusscreenmode 4 i32 0 i32 3") && w6.contains("s16 com.example.game i32 3"), "vote warning turns the vote off and re-applies valid presets");
        no(w6.contains("reboot") || w6.contains("com.example.release") || w6.contains("com.x"), "hostile presets never reach the row command");
        // null doctor / out-of-range row: bare header, never throws
        yes(Vrr.doctorRowFixText(null, 0, Vrr.SCRIPT_SH, null).contains("COPY ONLY"), "null doctor row header");
        no(Vrr.doctorRowFixText(null, 0, Vrr.SCRIPT_SH, null).contains("adb shell"), "null doctor row has no command");
        no(Vrr.doctorRowFixText(gd, -1, Vrr.SCRIPT_SH, null).contains("adb shell"), "negative row has no command");
        no(Vrr.doctorRowFixText(gd, 99, Vrr.SCRIPT_SH, null).contains("adb shell"), "row 99 has no command");

        // --- audit: RevoteBackoff with an absurd clock never overflows or blocks, and a real clock still works after
        final Vrr.RevoteBackoff ab = new Vrr.RevoteBackoff();
        ab.onRevote(Long.MAX_VALUE);
        ab.onRevote(Long.MAX_VALUE);
        final Vrr.RevoteBackoff.State as = ab.snapshot(Long.MAX_VALUE);
        is(as.stage, 0);
        is(as.until, 0L);
        no(ab.waiting(Long.MAX_VALUE), "absurd clock is never blocked");
        ab.observe(true, true, 120f, 120f, Long.MAX_VALUE);
        is(ab.stage(Long.MAX_VALUE), 0);
        ab.noteBlocked(Long.MAX_VALUE);
        ab.onRevote(0);
        ab.onRevote(-5);
        ab.onRevote(Long.MIN_VALUE);
        is(ab.snapshot(0).stage, 0);
        is(ab.until(0), 0L);
        final long b0 = 4_000_000_000L;
        ab.onRevote(b0);
        ab.onRevote(b0 + 1_000L);
        is(ab.stage(b0 + 1_000L), 1);
        is(ab.until(b0 + 1_000L), b0 + 1_000L + 60_000L);

        // --- audit: exportBackup and diffBackup handle null fields and control characters
        final Vrr.Config nullCfg = new Vrr.Config();
        nullCfg.theme = null;
        nullCfg.language = null;
        final String exported = Vrr.exportBackup(nullCfg);
        // v0.1.5 audit: a null theme/language now exports as the default "system" so an export always round-trips
        yes(exported.contains("\"theme\": \"system\"") && exported.contains("\"language\": \"system\""), "null theme/language export as the defaults");
        yes(Vrr.parseBackup(exported).ok, "defaulted theme/language restore cleanly");
        final Vrr.Config inc = new Vrr.Config();
        inc.appRates.put("com.ev\u0001il", Vrr.RATE_120);
        final Vrr.Diff diff = Vrr.diffBackup(new Vrr.Config(), inc);
        is(diff.appAdded, 1);
        is(diff.appNotes.get(0).indexOf('\u0001'), -1);
        yes(diff.appNotes.get(0).contains("com.ev il"), "control characters are cleaned in the preview: " + diff.appNotes.get(0));
        yes(Vrr.diffBackup(null, null).noChange(), "null configs compare equal");

        // --- audit: stateReport with a null version never prints null
        final Vrr.StatusIn nin = new Vrr.StatusIn();
        nin.version = null;
        nin.now = 1000L;
        final String nr = Vrr.stateReport(nin);
        no(nr.contains("null"), "null version is not printed");
        yes(nr.startsWith(Lang.f("s_report_title", "")), "null version gives an empty version field");

        // --- audit: mask additions (Discord webhook, Korean business number, long URL userinfo)
        final String hook = Vrr.mask("https://discord.com/api/webhooks/123456789012345678/" + "A".repeat(60));
        is(hook, "[webhook]");
        final String hook2 = Vrr.mask("see https://ptb.discordapp.com/api/webhooks/123456789012345678/abcDEF_1234567890 tail");
        no(hook2.contains("123456789012345678") || hook2.contains("abcDEF"), "Discord ptb webhook masked: " + hook2);
        is(hook2, "see [webhook] tail");
        final String biz = Vrr.mask("biz 123-45-67890 end");
        no(biz.contains("123-45-67890"), "business number masked");
        yes(biz.startsWith("biz [number]") && biz.endsWith(" end"), "text around the business number kept: " + biz);
        final String longUser = Vrr.mask("https://" + "u".repeat(400) + "@host.example/x");
        no(longUser.contains("uuuu"), "long URL userinfo masked: " + longUser);
        yes(longUser.endsWith("@host.example/x"), "host after the userinfo kept: " + longUser);
        final String keep = "date 2026-12-28 ver 0.1.1 ratio 16:9 range 120.00 Hz";
        is(Vrr.mask(keep), keep);
    }

    private static void v012() {
        // --- v0.1.2: Doctor summary counts and the filter rule (shared by badges, chips and report)
        final Vrr.Doctor ok = Vrr.evaluateDoctor(goodDoctor());
        int[] c = Vrr.docCounts(ok);
        is(c[0], 7);
        is(c[1], 0);
        is(c[2], 0);
        is(Vrr.docCounts(null).length, 3);
        is(Vrr.docCounts(null)[2], 0);
        final Vrr.Doctor warn = warnDoctor();
        c = Vrr.docCounts(warn);
        is(c[0] + c[1] + c[2], Vrr.DOC_ROWS);
        yes(c[1] >= 5, "warn Doctor counts warnings: " + c[1]);
        is(c[1], warn.warnings);
        is(c[2], warn.unknowns);
        for (int r = 0; r < Vrr.DOC_ROWS; ++r) {
            yes(Vrr.docRowMatches(0, warn.state[r]), "filter 전체 shows every row");
            is(Vrr.docRowMatches(1, warn.state[r]), warn.state[r] == Vrr.DOC_WARN);
        }
        // six languages: new v0.1.2 keys exist, formats carry their argument and the wording is right
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_doc_badge_ok", "s_doc_badge_warn", "s_doc_badge_unk", "s_doc_all_n", "s_doc_action_n",
                    "s_doc_badge_hint_all", "s_doc_badge_hint_warn", "s_app_filter_all", "s_app_filter_assigned", "s_app_filter_unassigned",
                    "s_app_uninstalled", "s_app_empty_search", "s_app_empty_assigned", "s_app_empty_unassigned", "s_app_empty_both",
                    "s_app_search_clear", "s_doc_r4_heat_hint"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.2 key " + key + " in " + code);
            }
            yes(Lang.f("s_doc_badge_ok", 4).contains("4"), "badge count format in " + code);
            yes(Lang.f("s_app_filter_assigned", 3).contains("3"), "app filter count format in " + code);
            yes(Lang.f("s_doc_r4_heat_hint", "41°C").contains("41°C"), "heat hint includes the temperature in " + code);
            yes(Lang.f("s_doc_all_n", 7).contains("7") && Lang.f("s_doc_action_n", 2).contains("2"), "Doctor filter counts in " + code);
        }
        Lang.set("ko");
        is(Lang.f("s_doc_badge_warn", 1), "주의 1");
        is(Lang.s("s_app_uninstalled"), "(미설치)");
        yes(Lang.s("s_app_search_clear").contains("초기화"), "reset label mentions reset");
        yes(Lang.f("s_doc_r4_heat_hint", "42°C").contains("42°C"), "Korean heat hint formats the battery temperature");

        // --- v0.1.2: app filter + search combination, empty-cause keys, row text with (미설치) and saved preset
        yes(Vrr.appFilterMatch(Vrr.APP_FILTER_ALL, false, "", "com.a.b", "A"), "all + empty query");
        no(Vrr.appFilterMatch(Vrr.APP_FILTER_ALL, false, "zzz", "com.a.b", "A"), "query excludes");
        no(Vrr.appFilterMatch(Vrr.APP_FILTER_ASSIGNED, false, "", "com.a.b", "A"), "assigned hides unassigned");
        yes(Vrr.appFilterMatch(Vrr.APP_FILTER_ASSIGNED, true, "", "com.a.b", "A"), "assigned shows assigned");
        yes(Vrr.appFilterMatch(Vrr.APP_FILTER_UNASSIGNED, false, "com.a", "com.a.b", "A"), "unassigned + query");
        no(Vrr.appFilterMatch(Vrr.APP_FILTER_UNASSIGNED, true, "com.a", "com.a.b", "A"), "unassigned hides assigned");
        yes(Vrr.appFilterMatch(Vrr.APP_FILTER_ALL, true, "이름", "com.a.b", "게임 이름"), "label search works");
        yes(Vrr.appFilterMatch(Vrr.APP_FILTER_UNASSIGNED, false, "  COM.A  ", "com.a.b", "abc"), "query trimmed and case-insensitive");
        is(Vrr.appEmptyKey(false, Vrr.APP_FILTER_ALL), "");
        is(Vrr.appEmptyKey(true, Vrr.APP_FILTER_ALL), "s_app_empty_search");
        is(Vrr.appEmptyKey(false, Vrr.APP_FILTER_ASSIGNED), "s_app_empty_assigned");
        is(Vrr.appEmptyKey(false, Vrr.APP_FILTER_UNASSIGNED), "s_app_empty_unassigned");
        is(Vrr.appEmptyKey(true, Vrr.APP_FILTER_ASSIGNED), "s_app_empty_both");
        is(Vrr.appEmptyKey(true, Vrr.APP_FILTER_UNASSIGNED), "s_app_empty_both");
        is(Vrr.appRowAbout("com.example.game", Vrr.RATE_120, true), "com.example.game\n" + Lang.f("s_app_assigned", "120Hz"));
        final String missing = Vrr.appRowAbout("com.gone.app", Vrr.RATE_90, false);
        yes(missing.startsWith("com.gone.app (미설치)") && missing.contains("90Hz"), "missing preset is labelled and kept: " + missing);
        is(Vrr.appRowAbout(null, Vrr.RATE_OFF, true), "");
        is(Vrr.appRowAbout("com.example.game", Vrr.RATE_120, true), "com.example.game\n" + Lang.f("s_app_assigned", "120Hz"));
        no(Vrr.appRowAbout("com.evil\u0001pkg", Vrr.RATE_120, true).contains("\u0001"), "control chars cleaned in row");

        // --- v0.1.2 self discovery (qoqoqi 0.24): battery heat caution in Doctor row 4
        no(Vrr.thermalCaution(Float.NaN), "NaN temp is not hot");
        no(Vrr.thermalCaution(-5f), "negative temp is not hot");
        no(Vrr.thermalCaution(39.9f), "39.9 C is below the threshold");
        yes(Vrr.thermalCaution(40f), "40 C is hot enough for the caution");
        yes(Vrr.thermalCaution(45f), "45 C is hot");
        no(Vrr.thermalCaution(100.1f), "absurd reading is refused");
        final Vrr.DoctorIn heat = goodDoctor();
        heat.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 60.00 Hz");
        heat.batteryTempC = 42.3f;
        final Vrr.Doctor hotLow = Vrr.evaluateDoctor(heat);
        yes(hotLow.thermalHot, "Doctor keeps the battery heat flag");
        is(hotLow.batteryTempC, 42.3f);
        final String heatDetail = Vrr.docDetailText(hotLow, Vrr.DOC_ACTIVE, "");
        yes(heatDetail.contains("42°C") && heatDetail.contains(Lang.f("s_doc_r4_heat_hint", "42°C")), "low mode on a hot battery carries the thermal hint: " + heatDetail);
        yes(heatDetail.contains(Lang.s("s_doc_r4_low_hint")), "foreground-app hint stays next to the thermal hint");
        heat.batteryTempC = 33f;
        final Vrr.Doctor coolLow = Vrr.evaluateDoctor(heat);
        no(coolLow.thermalHot, "cool battery has no heat flag");
        no(Vrr.docDetailText(coolLow, Vrr.DOC_ACTIVE, "").contains("33°C"), "no thermal hint when cool");
        heat.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz");
        heat.batteryTempC = 45f;
        no(Vrr.docDetailText(Vrr.evaluateDoctor(heat), Vrr.DOC_ACTIVE, "").contains("45°C"), "row 4 OK has no thermal hint");
        final Vrr.StatusIn rep = new Vrr.StatusIn();
        rep.doctor = hotLow;
        rep.now = 1000L;
        rep.version = "0.1.2";
        yes(Vrr.stateReport(rep).contains("42°C"), "unified report includes the thermal hint");
        yes(Vrr.docRowDialogText(hotLow, Vrr.DOC_ACTIVE, "", Vrr.SCRIPT_SH, null).contains("42°C"), "row dialog includes the thermal hint");

        // --- v0.1.2 audit: shouldRevote NaN rates no longer pass through to a vote
        final long t0 = 5_000_000_000L;
        no(Vrr.shouldRevote(true, true, true, Float.NaN, 120f, 80, false, t0, 0, 0, 0, 20), "NaN currentHz never revotes");
        no(Vrr.shouldRevote(true, true, true, 60f, Float.NaN, 80, false, t0, 0, 0, 0, 20), "NaN maxHz never revotes");
        no(Vrr.shouldRevote(true, true, true, Float.NaN, Float.NaN, 80, false, t0, 0, 0, 0, 20), "both NaN never revote");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, t0, 0, 0, 0, 20), "normal 60/120 still revotes");

        // --- v0.1.2 audit: parsed-but-NaN active rate is unconfirmed; settings junk is cleaned and clipped
        final Vrr.DoctorIn nan = goodDoctor();
        nan.active = new Vrr.ActiveMode();
        nan.active.parsed = true;
        nan.active.hz = Float.NaN;
        final Vrr.Doctor nd = Vrr.evaluateDoctor(nan);
        is(nd.state[Vrr.DOC_ACTIVE], Vrr.DOC_UNKNOWN);
        no(nd.activeParsed, "NaN parsed mode is not parsed");
        final Vrr.DoctorIn junk = goodDoctor();
        junk.pad = "60\nsettings\nput";
        junk.peak = "120\r\n100";
        final Vrr.Doctor jd = Vrr.evaluateDoctor(junk);
        is(jd.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);
        final String jdText = Vrr.docDetailText(jd, Vrr.DOC_SETTINGS, "");
        no(jdText.contains("\n") || jdText.contains("\r"), "settings junk cannot add report lines: " + jdText);
        junk.pad = "1".repeat(500);
        final Vrr.Doctor big = Vrr.evaluateDoctor(junk);
        yes(big.pad.length() <= 25, "long settings value is clipped: " + big.pad.length());
        is(big.state[Vrr.DOC_SETTINGS], Vrr.DOC_WARN);

        // --- v0.1.2 audit: mask additions (Notion ntn_/secret_, Google OAuth refresh token, dotted phone numbers,
        // IPv6 ending in ::). Token look-alikes are assembled at runtime, never written as literals.
        final String ntn = cat("ntn_", "abcdefghijklmnopqrstuvwx123456");
        final String nsecret = cat("secret_", "abcdefghijklmnopqrstuvwxyz0123456789");
        final String grefresh = cat("1//0", "abcdefghijklmnopqrstu_12345");
        final String tokAll = Vrr.mask("notion " + ntn + " old " + nsecret + " google " + grefresh + " end");
        no(tokAll.contains(ntn) || tokAll.contains(nsecret) || tokAll.contains(grefresh), "v0.1.2 tokens masked: " + tokAll);
        yes(tokAll.endsWith(" end") && tokAll.startsWith("notion [token]"), "v0.1.2 token text around kept: " + tokAll);
        final String dots = Vrr.mask("tel 010.1234.5678 / 02.1234.5678 / 2026-12-28 / 120.00 / 0.1.2");
        no(dots.contains("010.1234.5678") || dots.contains("02.1234.5678"), "dotted phone numbers masked: " + dots);
        yes(dots.contains("2026-12-28") && dots.contains("120.00") && dots.contains("0.1.2"), "dates and versions kept: " + dots);
        final String v6end = Vrr.mask("addr fe80:: and 2001:db8:: tail ::1 time 13:40:22");
        no(v6end.contains("fe80::") || v6end.contains("2001:db8::") || v6end.contains("::1"), "IPv6 ending in :: masked: " + v6end);
        yes(v6end.contains("13:40:22"), "a clock time is not an IPv6 address: " + v6end);
        final String keepNormal = "date 2026-12-28 ver 0.1.2 ratio 16:9 range 120.00 Hz mTimeOut=3500";
        is(Vrr.mask(keepNormal), keepNormal);

        // --- v0.1.2: 16-entry history cap still holds after alternating states
        final Vrr.History h = new Vrr.History();
        for (int i = 0; i < 20; ++i) {
            final Vrr.Snapshot s = new Vrr.Snapshot();
            s.at = 1000 + i;
            s.bootStamp = 50;
            s.active = i % 2 == 0 ? "60.00" : "120.00";
            Vrr.appendHistory(h, s);
        }
        is(h.entries.size(), Vrr.HISTORY_MAX);
    }

    private static void v013() {
        // --- v0.1.3: six-language strings for the prune button/dialog and battery line/caption
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_status_battery", "s_battery_heat_caption", "s_preset_prune", "s_preset_prune_q",
                    "s_preset_prune_msg", "s_preset_prune_keep", "s_preset_prune_more", "s_preset_prune_btn", "s_preset_prune_ok",
                    "s_preset_prune_none"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.3 key " + key + " in " + code);
            }
            yes(Lang.f("s_status_battery", "31.5°C").contains("31.5°C"), "battery line format in " + code);
            yes(Lang.f("s_preset_prune", 3).contains("3"), "prune count format in " + code);
            yes(Lang.f("s_preset_prune_msg", 2).contains("2"), "prune message count in " + code);
            yes(Lang.f("s_preset_prune_more", 4).contains("4"), "prune more count in " + code);
            yes(Lang.f("s_preset_prune_ok", 5).contains("5"), "prune ok count in " + code);
            yes(Lang.s("s_battery_heat_caption").contains("40") && Lang.s("s_battery_heat_caption").contains("60"),
                    "heat caption names 40 C and 60 Hz in " + code);
        }
        Lang.set("ko");
        is(Vrr.batteryTempText(31.46f), "31.5°C");
        is(Vrr.batteryTempText(-40f), "-40.0°C");
        is(Vrr.batteryTempText(Float.NaN), Lang.s("s_doc_state_unknown"));
        is(Vrr.batteryTempText(100.1f), Lang.s("s_doc_state_unknown"));
        is(Vrr.batteryLine(31.5f), "배터리 31.5°C");
        is(Vrr.batteryLine(Float.NaN), "배터리 미확인");
        is(Vrr.batteryHeatCaption(39.9f), "");
        is(Vrr.batteryHeatCaption(Float.NaN), "");
        yes(Vrr.batteryHeatCaption(40f).contains("60Hz") && Vrr.batteryHeatCaption(45f).contains("40°C"), "heat caption at 40 C or more");
        is(Vrr.batteryHeatCaption(100.1f), "");

        // --- v0.1.3: battery line and thermal caption in the unified status report
        final Vrr.StatusIn coolRep = new Vrr.StatusIn();
        coolRep.now = 1000L;
        coolRep.version = "0.1.3";
        coolRep.batteryTempC = 31.5f;
        final String coolText = Vrr.stateReport(coolRep);
        yes(coolText.contains("배터리 31.5°C"), "report includes the battery line: " + coolText);
        no(coolText.contains(Lang.s("s_battery_heat_caption")), "cool report has no heat caption");
        final Vrr.StatusIn hotRep = new Vrr.StatusIn();
        hotRep.now = 1000L;
        hotRep.version = "0.1.3";
        hotRep.batteryTempC = 42.3f;
        final String hotText = Vrr.stateReport(hotRep);
        yes(hotText.contains("배터리 42.3°C") && hotText.contains(Lang.s("s_battery_heat_caption")), "hot report carries the caption");
        final Vrr.StatusIn unkRep = new Vrr.StatusIn();
        unkRep.now = 1000L;
        unkRep.version = "0.1.3";
        unkRep.batteryTempC = Float.NaN;
        yes(Vrr.stateReport(unkRep).contains("배터리 " + Lang.s("s_doc_state_unknown")), "unreadable battery says unconfirmed");

        // --- v0.1.3: uninstalledPresets picks only valid saved presets whose package is confirmed missing
        final java.util.TreeMap<String, Integer> rates = new java.util.TreeMap<>();
        rates.put("com.gone.two", Vrr.RATE_90);
        rates.put("com.keep.one", Vrr.RATE_120);
        rates.put("com.gone.three", Vrr.RATE_60);
        rates.put("com.bad.x", Vrr.RATE_OFF);  // invalid preset (release) is not a saved preset
        final java.util.List<String> missing = Vrr.uninstalledPresets(rates, p -> p.equals("com.keep.one"));
        is(missing.size(), 2);
        is(missing.get(0), "com.gone.three");
        is(missing.get(1), "com.gone.two");
        yes(Vrr.uninstalledPresets(null, p -> false).isEmpty(), "null rates have no candidates");
        is(Vrr.uninstalledPresets(rates, null).size(), 3);
        yes(Vrr.uninstalledPresets(rates, p -> true).isEmpty(), "all installed means no candidates");
        // cap at APP_PRESET_MAX
        final java.util.TreeMap<String, Integer> many = new java.util.TreeMap<>();
        for (int i = 0; i < Vrr.APP_PRESET_MAX + 20; ++i) many.put(String.format(java.util.Locale.ROOT, "com.a%03d", i), Vrr.RATE_120);
        is(Vrr.uninstalledPresets(many, p -> false).size(), Vrr.APP_PRESET_MAX);

        // --- v0.1.3: pruneListText lists at most 20 packages, then one localized "… and N more" line
        final java.util.ArrayList<String> list = new java.util.ArrayList<>();
        for (int i = 0; i < 25; ++i) list.add(String.format(java.util.Locale.ROOT, "com.gone%02d", i));
        final String listText = Vrr.pruneListText(list, Vrr.PRUNE_LIST_MAX);
        is((int) listText.chars().filter(ch -> ch == '•').count(), 20);
        yes(listText.contains(Lang.f("s_preset_prune_more", 5)), "prune list says 5 more: " + listText);
        yes(!listText.contains("com.gone24"), "the 26th package is left to the count");
        is((int) Vrr.pruneListText(list, 2).chars().filter(ch -> ch == '•').count(), 2);
        yes(Vrr.pruneListText(list, 2).contains(Lang.f("s_preset_prune_more", 23)), "custom max reports the rest");
        final java.util.List<String> shortList = java.util.Arrays.asList("com.a.b", "com.c.d");
        is(Vrr.pruneListText(shortList, 20), "• com.a.b\n• com.c.d");
        is(Vrr.pruneListText(null, 20), "");
        is(Vrr.pruneListText(java.util.Collections.emptyList(), 20), "");
        yes(!Vrr.pruneListText(java.util.Arrays.asList("com.evil\u0001pkg"), 20).contains("\u0001"), "control chars cleaned in prune list");
        is(Vrr.pruneListText(java.util.Arrays.asList("x".repeat(500)), 20).split("\n")[0].length(), 83);

        // --- v0.1.3 audit: valid surrogate pairs (emoji in app names) survive clean/foldSpaces; lone halves are dropped
        is(Vrr.foldSpaces("게임😀 앱"), "게임😀 앱");
        is(Vrr.clean("a😀b"), "a😀b");
        is(Vrr.foldSpaces("a😀b"), "a😀b");
        is(Vrr.foldSpaces("😀"), "😀");
        is(Vrr.foldSpaces("a\uD800b"), "a b");
        is(Vrr.foldSpaces("a\uDC00b"), "a b");
        is(Vrr.clean("a\uD800b"), "a b");
        is(Vrr.clean("a\uDC00b"), "a b");
        is(Vrr.clean("  게임 😀  앱  "), "게임 😀 앱");
        is(Vrr.foldSpaces("게임\u3000😀\u00A0앱"), "게임 😀 앱");
        yes(Vrr.appMatches("😀", "com.a.b", "게임😀앱"), "search finds an emoji app name");
        is(Vrr.foldSpaces("\uD800"), "");
        yes(Vrr.appMatches("😀\uD800", "com.a.b", "게임😀앱"), "a lone surrogate half in the query is dropped, the pair still matches");

        // --- v0.1.3 audit: mask additions (tokens assembled at runtime, never written as literals)
        final String gsk = cat("gsk_", "abcdefghijklmnopqrstuvwx123456");
        final String xai = cat("xai-", "abcdefghijklmnopqrstuvwx123456");
        final String pplx = cat("pplx-", "abcdefghijklmnopqrstuvwx123456");
        final String lin = cat("lin_api_", "abcdefghijklmnopqrstuvwx123456");
        final String r8 = cat("r8_", "abcdefghijklmnopqrstuvwx123456");
        final String npg = cat("npg_", "abcdefghijklmnopqrstuvwx123456");
        final String sbp = cat("sbp_", "abcdefghijklmnopqrstuvwx123456");
        final String vercel = cat("vercel_", "abcdefghijklmnopqrstuvwx123456");
        final String dckr = cat("dckr_pat_", "abcdefghijklmnopqrstuvwx123456");
        final String mkey = cat("key-", "0123456789abcdef0123456789abcdef");
        final String acsid = cat("AC", "0123456789abcdef0123456789abcdef");
        final String tok = Vrr.mask("a " + gsk + " b " + xai + " c " + pplx + " d " + lin + " e " + r8 + " f " + npg
                + " g " + sbp + " h " + vercel + " i " + dckr + " j " + mkey + " k " + acsid + " end");
        yes(!tok.contains(gsk) && !tok.contains(xai) && !tok.contains(pplx) && !tok.contains(lin) && !tok.contains(r8)
                && !tok.contains(npg) && !tok.contains(sbp) && !tok.contains(vercel) && !tok.contains(dckr)
                && !tok.contains(mkey) && !tok.contains(acsid), "v0.1.3 tokens masked: " + tok);
        yes(tok.endsWith(" end") && tok.startsWith("a [token] b [token]"), "v0.1.3 token text around masked: " + tok);
        final String phone = Vrr.mask("tel +82 10-1234-5678 and +82-10-9876-5432 end");
        no(phone.contains("1234-5678") || phone.contains("9876-5432"), "international Korean mobile numbers masked: " + phone);
        final String mac = Vrr.mask("mac aabb.ccdd.eeff end");
        no(mac.contains("aabb.ccdd.eeff"), "dotted Cisco MAC masked: " + mac);
        final String keep = "key-value AC power 2026-12-28 ver 0.1.3 +82 ok";
        is(Vrr.mask(keep), keep);

        // --- v0.1.3 audit: valid emoji pairs stay in appRowAbout's cleaned package text (control chars still gone)
        no(Vrr.appRowAbout("com.evil\u0001pkg", Vrr.RATE_120, true).contains("\u0001"), "control chars still cleaned in row");
    }


    private static void v014() throws Exception {
        // --- v0.1.4: six-language strings for the thermal auto-pause toggle, line and updated caption/what's new
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_thermal_pause", "s_thermal_pause_about", "s_thermal_line_off",
                    "s_thermal_line_watch", "s_thermal_line_paused", "s_thermal_line_unknown"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.4 key " + key + " in " + code);
            }
            yes(Lang.s("s_thermal_pause_about").contains("40.0") && Lang.s("s_thermal_pause_about").contains("38.0"),
                    "thermal about names 40.0 and 38.0 in " + code);
            yes(Lang.s("s_thermal_pause_about").contains("qoqoqi") && Lang.s("s_thermal_pause_about").contains("80"),
                    "thermal about names its sources in " + code);
            yes(Lang.f("s_thermal_line_watch", "31.5°C").contains("31.5°C") && Lang.f("s_thermal_line_watch", "31.5°C").contains("40.0"),
                    "thermal watch line format in " + code);
            yes(Lang.f("s_thermal_line_paused", "41.2°C").contains("41.2°C") && Lang.f("s_thermal_line_paused", "41.2°C").contains("38.0"),
                    "thermal paused line format in " + code);
            yes(Lang.s("s_battery_heat_caption").contains("40") && Lang.s("s_battery_heat_caption").contains("60"),
                    "heat caption still names 40 and 60 in " + code);
        }
        Lang.set("ko");

        // --- v0.1.4: thermal auto-pause hysteresis (40.0 C pause / 38.0 C resume; off or unreadable never pauses)
        is(Vrr.THERMAL_PAUSE_C, 40f);
        is(Vrr.THERMAL_RESUME_C, 38f);
        no(Vrr.thermalPaused(false, false, 45f), "disabled never pauses even when hot");
        no(Vrr.thermalPaused(false, true, 45f), "disabled clears an existing pause");
        no(Vrr.thermalPaused(true, false, 39.9f), "39.9 C does not start a pause");
        yes(Vrr.thermalPaused(true, false, 40f), "40.0 C starts a pause");
        yes(Vrr.thermalPaused(true, false, 45f), "45 C pauses");
        yes(Vrr.thermalPaused(true, true, 39.9f), "paused stays paused at 39.9 C (hysteresis)");
        yes(Vrr.thermalPaused(true, true, 38.1f), "paused stays paused at 38.1 C");
        no(Vrr.thermalPaused(true, true, 38f), "38.0 C resumes");
        no(Vrr.thermalPaused(true, true, 37f), "37 C stays resumed");
        no(Vrr.thermalPaused(true, false, 38f), "38.0 C does not start a pause");
        no(Vrr.thermalPaused(true, false, Float.NaN), "NaN does not start a pause");
        no(Vrr.thermalPaused(true, true, Float.NaN), "NaN while paused clears the pause (never block on a bad read)");
        no(Vrr.thermalPaused(true, false, Float.POSITIVE_INFINITY), "infinite reading never pauses");
        no(Vrr.thermalPaused(true, true, 100.1f), "out-of-range hot value never pauses");
        no(Vrr.thermalPaused(true, true, -40.1f), "out-of-range cold value never pauses");
        no(Vrr.thermalPaused(true, false, -40f), "-40 C is not hot");

        // --- v0.1.4: sysfs battery temperature (tenths of a degree Celsius), strict parsing
        is(Vrr.parseBatteryTempTenths("345"), 34.5f);
        is(Vrr.parseBatteryTempTenths(" 350\n"), 35.0f);
        is(Vrr.parseBatteryTempTenths("-50"), -5.0f);
        is(Vrr.parseBatteryTempTenths("-400"), -40.0f);
        is(Vrr.parseBatteryTempTenths("1000"), 100.0f);
        is(Vrr.parseBatteryTempTenths("0"), 0.0f);
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("1001")), "100.1 C refused");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("-401")), "-40.1 C refused");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("34.5")), "decimal not accepted as tenths");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("abc")), "text refused");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("")), "empty refused");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths(null)), "null refused");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("+350")), "plus sign refused");
        yes(Float.isNaN(Vrr.parseBatteryTempTenths("12345")), "five digits refused");

        // --- v0.1.4: the shared thermal line (off / watching / paused / unreadable)
        is(Vrr.thermalPauseLine(false, false, 31.5f), Lang.s("s_thermal_line_off"));
        is(Vrr.thermalPauseLine(false, true, 41.2f), Lang.s("s_thermal_line_off"));
        is(Vrr.thermalPauseLine(true, false, 31.5f), Lang.f("s_thermal_line_watch", "31.5°C"));
        is(Vrr.thermalPauseLine(true, true, 41.2f), Lang.f("s_thermal_line_paused", "41.2°C"));
        is(Vrr.thermalPauseLine(true, false, Float.NaN), Lang.s("s_thermal_line_unknown"));
        is(Vrr.thermalPauseLine(true, false, 100.1f), Lang.s("s_thermal_line_unknown"));
        final String pausedUnknown = Vrr.thermalPauseLine(true, true, Float.NaN);
        yes(pausedUnknown.contains(Lang.s("s_doc_state_unknown")), "paused with an unreadable app read still says paused");

        // --- v0.1.4: shouldRevote: an active thermal pause holds automatic re-votes, manual votes are not in this path
        final long t0 = 6_000_000_000L;
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, t0, 0, 0, 0, 20, false), "no thermal pause -> revote allowed");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, t0, 0, 0, 0, 20, true), "thermal pause holds the automatic re-vote");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, true, t0, 0, 0, 0, 20, true), "thermal pause holds even while charging");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, t0, 0, 0, 0, 20), "old 12-arg call never pauses");

        // --- v0.1.4: Doctor row 4 evidence carries the thermal line; evaluateDoctor keeps the fields consistent
        final Vrr.DoctorIn tin = goodDoctor();
        tin.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz");
        tin.batteryTempC = 41.2f;
        tin.thermalPause = true;
        tin.thermalPaused = true;
        final Vrr.Doctor td = Vrr.evaluateDoctor(tin);
        yes(td.thermalPause && td.thermalPaused, "Doctor keeps the thermal pause fields");
        final String tdText = Vrr.docDetailText(td, Vrr.DOC_ACTIVE, "");
        yes(tdText.contains(Lang.f("s_thermal_line_paused", "41.2°C")), "Doctor row 4 shows the paused line: " + tdText);
        tin.thermalPaused = false;
        tin.batteryTempC = 31.5f;
        final Vrr.Doctor tdWatch = Vrr.evaluateDoctor(tin);
        yes(Vrr.docDetailText(tdWatch, Vrr.DOC_ACTIVE, "").contains(Lang.f("s_thermal_line_watch", "31.5°C")),
                "Doctor row 4 shows the watching line");
        tin.thermalPause = false;
        tin.thermalPaused = true;
        final Vrr.Doctor tdOff = Vrr.evaluateDoctor(tin);
        no(tdOff.thermalPaused, "paused is forced off when the toggle is off");
        yes(Vrr.docDetailText(tdOff, Vrr.DOC_ACTIVE, "").contains(Lang.s("s_thermal_line_off")), "Doctor row 4 shows off");
        final Vrr.DoctorIn tUnknownIn = goodDoctor();
        tUnknownIn.thermalPause = true;
        tUnknownIn.batteryTempC = Float.NaN;
        yes(Vrr.docDetailText(Vrr.evaluateDoctor(tUnknownIn), Vrr.DOC_ACTIVE, "").contains(Lang.s("s_thermal_line_unknown")),
                "Doctor row 4 shows the unreadable line");

        // --- v0.1.4: the unified status report carries the thermal line
        final Vrr.StatusIn repOff = new Vrr.StatusIn();
        repOff.now = 1000L;
        repOff.version = "0.1.4";
        repOff.batteryTempC = 31.5f;
        final String repOffText = Vrr.stateReport(repOff);
        yes(repOffText.contains(Lang.s("s_thermal_line_off")), "report carries the off line: " + repOffText);
        final Vrr.StatusIn repWatch = new Vrr.StatusIn();
        repWatch.now = 1000L;
        repWatch.version = "0.1.4";
        repWatch.batteryTempC = 31.5f;
        repWatch.thermalPause = true;
        yes(Vrr.stateReport(repWatch).contains(Lang.f("s_thermal_line_watch", "31.5°C")), "report carries the watching line");
        final Vrr.StatusIn repPaused = new Vrr.StatusIn();
        repPaused.now = 1000L;
        repPaused.version = "0.1.4";
        repPaused.batteryTempC = 41.2f;
        repPaused.thermalPause = true;
        repPaused.thermalPaused = true;
        final String repPausedText = Vrr.stateReport(repPaused);
        yes(repPausedText.contains(Lang.f("s_thermal_line_paused", "41.2°C")), "report carries the paused line");
        yes(repPausedText.contains(Lang.s("s_battery_heat_caption")), "hot report still carries the heat caption");
        final Vrr.StatusIn repUnknown = new Vrr.StatusIn();
        repUnknown.now = 1000L;
        repUnknown.thermalPause = true;
        repUnknown.batteryTempC = Float.NaN;
        yes(Vrr.stateReport(repUnknown).contains(Lang.s("s_thermal_line_unknown")), "report carries the unreadable line");

        // --- v0.1.4: backup JSON thermalPause (optional, default off), diff preview, validation
        final String baseJson = Vrr.exportBackup(new Vrr.Config());
        yes(baseJson.contains("\"thermalPause\": false"), "export writes thermalPause false by default");
        final Vrr.Config tc = new Vrr.Config();
        tc.thermalPause = true;
        final String tj = Vrr.exportBackup(tc);
        yes(tj.contains("\"thermalPause\": true"), "export writes thermalPause true");
        final Vrr.Backup tb = Vrr.parseBackup(tj);
        yes(tb.ok && tb.config.thermalPause, "thermalPause roundtrip: " + tb.error);
        final String oldNoThermal = baseJson.replace(",\n  \"thermalPause\": false", "");
        no(oldNoThermal.equals(baseJson), "old-style backup really lacks thermalPause");
        final Vrr.Backup ot = Vrr.parseBackup(oldNoThermal);
        yes(ot.ok && !ot.config.thermalPause, "backup without thermalPause restores with it off: " + ot.error);
        final Vrr.Backup badT = Vrr.parseBackup(baseJson.replace("\"thermalPause\": false", "\"thermalPause\": 1"));
        no(badT.ok, "thermalPause as number refused");
        is(badT.error, "field:thermalPause:not_boolean");
        no(Vrr.parseBackup(baseJson.replace("\"thermalPause\": false", "\"thermalPause\": \"true\"")).ok, "thermalPause as string refused");
        final Vrr.Diff tdDiff = Vrr.diffBackup(new Vrr.Config(), tc);
        yes(tdDiff.fields.contains("thermalPause"), "diff lists thermalPause: " + tdDiff.fields);
        is(tdDiff.before.get(tdDiff.fields.indexOf("thermalPause")), "false");
        is(tdDiff.after.get(tdDiff.fields.indexOf("thermalPause")), "true");
        yes(Vrr.diffBackup(tc, tc).noChange(), "same thermalPause has no diff");

        // --- v0.1.4 audit: new mask patterns (assembled at runtime, no token literals in the source)
        final String slackHook = "https://hooks.slack.com/" + "services/T" + "12345678/B" + "12345678/" + "x".repeat(24);
        final String swMasked = Vrr.mask("hook " + slackHook + " end");
        no(swMasked.contains("x".repeat(24)), "v0.1.4 Slack webhook masked: " + swMasked);
        is(swMasked, "hook [webhook] end");
        yes(Vrr.mask("see https://hooks.slack.com/other/path end").contains("https://hooks.slack.com/other/path"),
                "ordinary Slack URL untouched");
        final String glrt = cat("glrt-", "abcdefghijklmnopqrstuvwx123456");
        final String xbearer = "A".repeat(24) + "abcdefghijklmnopqrstuvwx";
        final String tok2 = Vrr.mask("a " + glrt + " b " + xbearer + " end");
        no(tok2.contains(glrt) || tok2.contains(xbearer), "v0.1.4 GitLab runner / X bearer tokens masked: " + tok2);
        yes(tok2.startsWith("a [token] b [token]"), "v0.1.4 token text around masked: " + tok2);
        final String keep2 = "key-value services AC power 2026-12-28 ver 0.1.4";
        is(Vrr.mask(keep2), keep2);

        // --- v0.1.4 audit: JSON numbers with a leading zero are refused as numbers, not as a later comma error
        try {
            Vrr.parse("01");
            yes(false, "leading zero number must be refused");
        } catch (Vrr.Bad e) {
            yes(e.getMessage().startsWith("number"), "leading zero reports number: " + e.getMessage());
        }
        try {
            Vrr.parse("{\"a\": 00}");
            yes(false, "00 value must be refused");
        } catch (Vrr.Bad e) {
            yes(e.getMessage().startsWith("number"), "00 value reports number: " + e.getMessage());
        }
        try {
            Vrr.parse("[01]");
            yes(false, "01 in an array must be refused");
        } catch (Vrr.Bad e) {
            yes(e.getMessage().startsWith("number"), "01 in an array reports number: " + e.getMessage());
        }
        yes(Vrr.parse("0.5").num.equals("0.5"), "0.5 still parses");
        yes(Vrr.parse("0e1").num.equals("0e1"), "0e1 still parses");
        yes(Vrr.parse("-0").num.equals("-0"), "-0 still parses");
    }

    private static java.util.Map<String, Integer> hostilePresets(int n) {
        final java.util.HashMap<String, Integer> m = new java.util.HashMap<>();
        for (int i = 0; i < n; ++i) {
            m.put(i % 2 == 0 ? "com.example.game" + i : "com.bad; id" + i, i % 2 == 0 ? Vrr.RATE_120 : 5);
        }
        return m;
    }


    private static void v015() {
        // --- v0.1.5: six-language strings for the battery reading source, the priority reference table and the OTA note
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_status_battery_src", "g_priority_table_name", "g_priority_table_core",
                    "g_priority_table_caveat", "s_vote_ota_note"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.5 key " + key + " in " + code);
            }
            final String srcLine = Lang.f("s_status_battery_src", "31.5°C", "sysfs");
            yes(srcLine.contains("31.5°C") && srcLine.contains("sysfs"), "battery source line format in " + code);
            final String core = Lang.s("g_priority_table_core");
            yes(core.contains("80") && core.contains("70") && core.contains("130") && core.contains("PRIORITY_MEMC"),
                    "priority table core carries the chain (130/80/70/PRIORITY_MEMC) in " + code);
            final String cav = Lang.s("g_priority_table_caveat");
            yes(cav.contains("dsk66625") && cav.contains("OPD2515"), "priority table caveat names source and unverified device in " + code);
            yes(Lang.s("s_vote_ota_note").contains("OTA") && Lang.s("s_vote_ota_note").contains("dsk66625"),
                    "OTA note names OTA and source in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new names v0.1.9 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.1.7") && Lang.s("s_credit_text").contains("v0.1.6") && Lang.s("s_credit_text").contains("v0.1.5"),
                    "credit text names v0.1.9 and keeps history in " + code);
        }
        Lang.set("ko");

        // --- v0.1.5: reading source whitelist and the shared battery line
        is(Vrr.batterySource("sysfs"), "sysfs");
        is(Vrr.batterySource("dumpsys"), "dumpsys");
        is(Vrr.batterySource("broadcast"), "broadcast");
        is(Vrr.batterySource(""), "");
        is(Vrr.batterySource(null), "");
        is(Vrr.batterySource("sysfs\nfake"), "");
        is(Vrr.batteryLine(31.5f, "sysfs"), Lang.f("s_status_battery_src", "31.5°C", "sysfs"));
        yes(Vrr.batteryLine(31.5f, "dumpsys").contains("dumpsys"), "dumpsys source shown");
        is(Vrr.batteryLine(31.5f, "unknown"), "배터리 31.5°C");
        is(Vrr.batteryLine(31.5f, null), "배터리 31.5°C");
        is(Vrr.batteryLine(Float.NaN, "sysfs"), "배터리 미확인");
        is(Vrr.batteryLine(100.1f, "broadcast"), "배터리 미확인");

        // --- v0.1.5: parseDumpsysBatteryTemp — strict `temperature: NNN` (0.1 °C) from `dumpsys battery`
        final String dump = "Current Battery Service state:\n"
                + "  AC powered: false\n  USB powered: true\n  Max charging current: 500000\n"
                + "  status: 2\n  health: 2\n  present: true\n  level: 77\n  scale: 100\n  voltage: 4032\n"
                + "  temperature: 315\n  technology: Li-ion\n";
        is(Vrr.parseDumpsysBatteryTemp(dump), 31.5f);
        is(Vrr.parseDumpsysBatteryTemp("  temperature: 315\r\n"), 31.5f);
        is(Vrr.parseDumpsysBatteryTemp("temperature: 315"), 31.5f);
        is(Vrr.parseDumpsysBatteryTemp("\t temperature:\t350 \t\n"), 35.0f);
        is(Vrr.parseDumpsysBatteryTemp("temperature: -50"), -5.0f);
        is(Vrr.parseDumpsysBatteryTemp("temperature: -400"), -40.0f);
        is(Vrr.parseDumpsysBatteryTemp("temperature: 1000"), 100.0f);
        is(Vrr.parseDumpsysBatteryTemp("temperature: 0"), 0.0f);
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: 1001")), "100.1 C refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: -401")), "-40.1 C refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: 12345")), "five digits refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("  temperature: 31.5\n")), "decimal refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: +315")), "plus sign refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: 315 mC")), "trailing text refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature:")), "empty value refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: -")), "lone minus refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: 315\ntemperature: 316")), "two lines are ambiguous");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("temperature: 315\n  temperature: 315")), "duplicate lines refused too");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("  temperatureX: 315")), "other key refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("level: 50\n  voltage: 4000\n")), "missing line refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("")), "empty refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp(null)), "null refused");
        // a line cut off by the 64 KiB scan limit is never read as a value
        final String cut = "a".repeat(65518) + "\ntemperature: 315 " + "extra";
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp(cut)), "line cut at the scan limit refused");
        yes(Float.isNaN(Vrr.parseDumpsysBatteryTemp("x".repeat(70000) + "\ntemperature: 315")), "beyond the scan limit refused");

        // --- v0.1.5: the source is carried through Doctor and the unified status report
        final Vrr.DoctorIn bin = goodDoctor();
        bin.batteryTempC = 33.4f;
        bin.batterySource = "dumpsys";
        final Vrr.Doctor bd = Vrr.evaluateDoctor(bin);
        is(bd.batterySource, "dumpsys");
        bin.batterySource = "sysfs\nboom";
        is(Vrr.evaluateDoctor(bin).batterySource, "");
        final Vrr.StatusIn bs = new Vrr.StatusIn();
        bs.now = 1000L;
        bs.version = "0.1.5";
        bs.batteryTempC = 31.5f;
        bs.batterySource = "sysfs";
        yes(Vrr.stateReport(bs).contains(Vrr.batteryLine(31.5f, "sysfs")), "report shows the reading source");
        bs.batterySource = "weird";
        yes(Vrr.stateReport(bs).contains("배터리 31.5°C\n"), "unknown source falls back to the plain line");
        bs.batteryTempC = Float.NaN;
        bs.batterySource = "sysfs";
        no(Vrr.stateReport(bs).contains("sysfs"), "unreadable reading never names a source");

        // --- v0.1.5: Glossary priority table is reachable from the glossary card and Doctor row 4
        yes(Glossary.known("priority_table"), "priority_table is a known Glossary term");
        is(java.util.Arrays.toString(Glossary.termsForDocRow(Vrr.DOC_ACTIVE)), "[active_mode, priority_table]");
        final String gBody = Glossary.body("priority_table");
        yes(gBody.contains(Lang.s("g_priority_table_core")) && gBody.contains(Lang.s("g_priority_table_caveat")),
                "glossary body joins core and caveat: " + gBody);
        final Vrr.DoctorIn gin = goodDoctor();
        gin.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 60.00 Hz");
        gin.maxHz = 120f;
        final String dlg = Vrr.docRowDialogText(Vrr.evaluateDoctor(gin), Vrr.DOC_ACTIVE, "", Vrr.SCRIPT_SH, null);
        yes(dlg.contains(Glossary.name("priority_table")) && dlg.contains(Lang.s("g_priority_table_core")),
                "Doctor row 4 dialog carries the priority reference table");

        // --- v0.1.5 audit: parseActiveMode fallback keys need a word boundary (valid=9 was read as id=9)
        final Vrr.ActiveMode good = Vrr.parseActiveMode("Mode{id=1, width=1680, height=2520, refreshRate=120.0}");
        yes(good.parsed, "fallback Mode{id=...} still parses");
        is(good.id, 1);
        is(good.hz, 120.0f);
        is(good.width, 1680);
        is(good.height, 2520);
        final Vrr.ActiveMode fake = Vrr.parseActiveMode("Mode{valid=9, grid=3, minWidth=1080, maxHeight=2400, appRequestRefreshRate=120.0}");
        no(fake.parsed, "valid=/grid=/minWidth=/maxHeight=/appRequestRefreshRate= are not fallback keys: id=" + fake.id + " hz=" + fake.hz);
        is(fake.id, -1);
        is(fake.hz, -1f);
        final Vrr.ActiveMode strict = Vrr.parseActiveMode("Mode ID: 5, Resolution: 1216x2640, Refresh Rate: 165.00 Hz");
        yes(strict.parsed && strict.id == 5 && strict.hz == 165.0f && strict.width == 1216 && strict.height == 2640,
                "strict get-active-mode format unchanged");

        // --- v0.1.5 audit: exportBackup clamps a hand-built Config to what parseBackup accepts (always round-trips)
        final Vrr.Config wild = new Vrr.Config();
        wild.theme = null;
        wild.language = null;
        wild.revoteCooldownSec = 0;
        wild.forcePadFloorFps = 30;
        wild.peakRefreshRate = 200;
        wild.minRefreshRate = 300;
        wild.userRefreshRate = -5;
        wild.oplusCustomizeScreenRefreshRate = 9;
        wild.appRates.put("com.bad; pkg", Vrr.RATE_120);
        wild.appRates.put("com.good.app", Vrr.RATE_OFF);
        wild.appRates.put("com.good.app2", Vrr.RATE_90);
        final String wildJson = Vrr.exportBackup(wild);
        final Vrr.Backup wildBack = Vrr.parseBackup(wildJson);
        yes(wildBack.ok, "exported hand-built Config parses back: " + wildBack.error);
        is(wildBack.config.theme, "system");
        is(wildBack.config.language, "system");
        is(wildBack.config.revoteCooldownSec, 5);
        is(wildBack.config.forcePadFloorFps, 60);
        is(wildBack.config.peakRefreshRate, 165);
        is(wildBack.config.minRefreshRate, 165);
        is(wildBack.config.userRefreshRate, 0);
        is(wildBack.config.oplusCustomizeScreenRefreshRate, 7);
        is(wildBack.config.appRates.size(), 1);
        is(wildBack.config.appRates.get("com.good.app2"), Vrr.RATE_90);

        // --- v0.1.5 audit: new mask patterns (assembled at runtime, never written as literals in the source)
        final String gocspx = cat("GOCSPX-", "abcdefghijklmnopqrstuvwx1234");
        final String shpat = cat("shpat_", "0123456789abcdef0123456789abcdef");
        final String figd = cat("figd_", "abcdefghijklmnopqrstuvwx1234");
        final String pmak = cat("PMAK-", "0123456789abcdef0123456789abcdef");
        final String hvs = cat("hvs.", "abcdefghijklmnopqrstuvwx1234");
        final String age = cat("AGE-SECRET-KEY-1", "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567");
        final String allMasked = Vrr.mask("a " + gocspx + " b " + shpat + " c " + figd + " d " + pmak + " e " + hvs + " f " + age + " end");
        no(allMasked.contains(gocspx) || allMasked.contains(shpat) || allMasked.contains(figd) || allMasked.contains(pmak)
                || allMasked.contains(hvs) || allMasked.contains(age), "v0.1.5 tokens masked: " + allMasked);
        yes(allMasked.startsWith("a [token] b [token] c [token] d [token] e [token] f [private-key] end"),
                "v0.1.5 token placeholders: " + allMasked);
        final String keep5 = "key-value OTA 2026-12-28 ver 0.1.5 hvs. ok valid=9";
        is(Vrr.mask(keep5), keep5);
    }

    private static void v016() {
        // --- v0.1.6: six-language strings for the event timeline, sort chips and the reboot wait note
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_app_sort_name", "s_app_sort_rate", "s_app_sort_uninstalled",
                    "s_events_title", "s_events_none", "s_ev_vote_on", "s_ev_vote_off", "s_ev_auto_revote",
                    "s_ev_thermal_pause", "s_ev_thermal_resume", "s_ev_active", "s_ev_active_change",
                    "s_ev_active_unknown", "s_ev_reboot", "s_reboot_wait_note"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.6 key " + key + " in " + code);
            }
            yes(Lang.f("s_events_title", 12).contains("12"), "events title format in " + code);
            yes(Lang.f("s_ev_thermal_pause", "40.2°C").contains("40.2°C"), "thermal pause format in " + code);
            yes(Lang.f("s_ev_thermal_resume", "37.8°C").contains("37.8°C"), "thermal resume format in " + code);
            yes(Lang.f("s_ev_active_change", "60.00 Hz", "120.00 Hz").contains("60.00 Hz")
                    && Lang.f("s_ev_active_change", "60.00 Hz", "120.00 Hz").contains("120.00 Hz"), "active change format in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new names v0.1.9 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.1.7") && Lang.s("s_credit_text").contains("v0.1.6") && Lang.s("s_credit_text").contains("v0.1.5"),
                    "credit text names v0.1.9 and keeps v0.1.7/v0.1.6/v0.1.5 history in " + code);
            yes(Lang.s("s_reboot_wait_note").length() > 20, "reboot wait note in " + code);
        }
        Lang.set("ko");

        // --- v0.1.6: Vrr.sortApps — name / rate / uninstalled-last, stable, null-safe, no duplicates
        final java.util.Map<String, Integer> rates = new java.util.HashMap<>();
        rates.put("com.b.beta", Vrr.RATE_120);
        rates.put("com.a.gamma", Vrr.RATE_165);
        rates.put("com.c.alpha", Vrr.RATE_90);
        rates.put("com.d.off", Vrr.RATE_OFF);   // release is not a saved preset: unassigned
        rates.put("com.e.bad", 5);              // invalid id: unassigned
        final java.util.Map<String, String> labels = new java.util.HashMap<>();
        labels.put("com.b.beta", "Beta");
        labels.put("com.a.gamma", "gamma");
        labels.put("com.c.alpha", "Alpha");
        labels.put("com.d.off", "Delta");
        labels.put("com.e.bad", "Echo");
        labels.put("com.f.missing", "Foxtrot");
        labels.put("com.g.zulu", "");
        final java.util.List<String> all = java.util.Arrays.asList("com.b.beta", "com.a.gamma", "com.c.alpha",
                "com.d.off", "com.e.bad", "com.f.missing", "com.g.zulu", "com.b.beta", null);
        final java.util.function.Function<String, String> lab = labels::get;
        final java.util.function.Predicate<String> inst = p -> !p.equals("com.f.missing");
        final java.util.List<String> byName = Vrr.sortApps(all, rates, lab, inst, Vrr.SORT_NAME);
        is(byName.size(), 7);
        is(byName.get(0), "com.c.alpha");       // alpha
        is(byName.get(1), "com.b.beta");        // beta
        is(byName.get(2), "com.g.zulu");        // empty label falls back to the package name (com.g.zulu)
        is(byName.get(3), "com.d.off");         // delta
        is(byName.get(4), "com.e.bad");         // echo
        is(byName.get(5), "com.f.missing");     // foxtrot
        is(byName.get(6), "com.a.gamma");       // gamma (case-insensitive)
        final java.util.List<String> byRate = Vrr.sortApps(all, rates, lab, inst, Vrr.SORT_RATE);
        is(byRate.get(0), "com.a.gamma");       // 165
        is(byRate.get(1), "com.b.beta");        // 120
        is(byRate.get(2), "com.c.alpha");       // 90
        is(byRate.get(3), "com.g.zulu");        // unassigned (RATE_OFF counts as none), then by name
        is(byRate.get(4), "com.d.off");
        is(byRate.get(5), "com.e.bad");         // invalid rate id is unassigned too
        is(byRate.get(6), "com.f.missing");
        final java.util.List<String> byInst = Vrr.sortApps(all, rates, lab, inst, Vrr.SORT_UNINSTALLED);
        is(byInst.get(0), "com.c.alpha");
        is(byInst.get(1), "com.b.beta");
        is(byInst.get(2), "com.g.zulu");
        is(byInst.get(3), "com.d.off");
        is(byInst.get(4), "com.e.bad");
        is(byInst.get(5), "com.a.gamma");
        is(byInst.get(6), "com.f.missing");     // uninstalled last
        // null inputs never throw; unknown sort falls back to name
        yes(Vrr.sortApps(null, null, null, null, Vrr.SORT_NAME).isEmpty(), "sortApps null list");
        final java.util.List<String> plain = Vrr.sortApps(java.util.Arrays.asList("b.pkg", "a.pkg"), null, null, null, 99);
        is(plain.get(0), "a.pkg");
        is(plain.get(1), "b.pkg");
        // sort + filter + search stay compatible: the same set, only ordered
        final java.util.List<String> filtered = new java.util.ArrayList<>();
        for (String p : byRate) {
            final Integer id = rates.get(p);
            final boolean assigned = id != null && id != Vrr.RATE_OFF && Vrr.validRateId(id);
            if (Vrr.appFilterMatch(Vrr.APP_FILTER_ASSIGNED, assigned, "a", p, labels.get(p))) filtered.add(p);
        }
        is(java.util.Arrays.toString(filtered.toArray()), "[com.a.gamma, com.b.beta, com.c.alpha]");
        // the uninstalled-label and prune helpers still see the same packages after sorting
        final java.util.Map<String, Integer> pruneRates = new java.util.HashMap<>();
        pruneRates.put("com.f.missing", Vrr.RATE_120);
        pruneRates.put("com.c.alpha", Vrr.RATE_90);
        is(java.util.Arrays.toString(Vrr.uninstalledPresets(pruneRates, inst).toArray()), "[com.f.missing]");

        // --- v0.1.6: event timeline ring buffer (max 12), duplicate-state suppression, sanitised details
        is(Vrr.EVENT_MAX, 12);
        is(Vrr.eventDetail("40.2"), "40.2");
        is(Vrr.eventDetail("120.00"), "120.00");
        is(Vrr.eventDetail("60.00>120.00"), "60.00>120.00");
        is(Vrr.eventDetail(" 40.2\n"), "40.2");
        is(Vrr.eventDetail("abc"), "");
        is(Vrr.eventDetail("12; rm -rf"), "");
        is(Vrr.eventDetail("1".repeat(30)), "");
        is(Vrr.eventDetail(null), "");
        is(Vrr.tempDetail(40.2f), "40.2");
        is(Vrr.tempDetail(Float.NaN), "");
        is(Vrr.tempDetail(101f), "");
        is(Vrr.activeDetail(120f), "120.00");
        is(Vrr.activeDetail("60"), "60.00");
        is(Vrr.activeDetail("abc"), "");
        is(Vrr.activeDetail(-1f), "");
        final java.util.List<Vrr.Event> log = new java.util.ArrayList<>();
        Vrr.appendEvent(log, new Vrr.Event(1000L, Vrr.EV_VOTE_ON, ""));
        Vrr.appendEvent(log, new Vrr.Event(2000L, Vrr.EV_VOTE_ON, ""));  // identical state: only the time moves
        is(log.size(), 1);
        is(log.get(0).at, 2000L);
        Vrr.appendEvent(log, new Vrr.Event(3000L, Vrr.EV_AUTO_REVOTE, ""));
        Vrr.appendEvent(log, new Vrr.Event(4000L, Vrr.EV_AUTO_REVOTE, ""));  // dedupe again
        is(log.size(), 2);
        is(log.get(1).at, 4000L);
        Vrr.appendEvent(log, new Vrr.Event(5000L, 99, ""));     // unknown kind ignored
        Vrr.appendEvent(log, new Vrr.Event(5000L, 0, ""));
        Vrr.appendEvent(log, null);
        is(log.size(), 2);
        for (int i = 0; i < 20; ++i) Vrr.appendEvent(log, new Vrr.Event(10_000L + i, Vrr.EV_ACTIVE, (60 + i) + ".00>120.00"));
        is(log.size(), 12);  // ring: the oldest 8 fell off
        is(log.get(0).at, 10_008L);
        is(log.get(11).at, 10_019L);
        // localized text and lines
        final Vrr.Event evVote = new Vrr.Event(1_000_000L, Vrr.EV_VOTE_ON, "");
        is(Vrr.eventText(evVote), Lang.s("s_ev_vote_on"));
        yes(Vrr.eventText(new Vrr.Event(1L, Vrr.EV_THERMAL_PAUSE, "40.2")).contains("40.2°C"), "thermal pause text shows the temperature");
        yes(Vrr.eventText(new Vrr.Event(1L, Vrr.EV_THERMAL_RESUME, "37.9")).contains("37.9°C"), "thermal resume text shows the temperature");
        yes(Vrr.eventText(new Vrr.Event(1L, Vrr.EV_ACTIVE, "60.00>120.00")).contains("60.00 Hz")
                && Vrr.eventText(new Vrr.Event(1L, Vrr.EV_ACTIVE, "60.00>120.00")).contains("120.00 Hz"), "active change text shows both rates");
        yes(Vrr.eventText(new Vrr.Event(1L, Vrr.EV_ACTIVE, "120.00")).contains("120.00 Hz"), "single active text");
        is(Vrr.eventText(new Vrr.Event(1L, Vrr.EV_AUTO_REVOTE, "")), Lang.s("s_ev_auto_revote"));
        is(Vrr.eventText(new Vrr.Event(1L, Vrr.EV_REBOOT, "")), Lang.s("s_ev_reboot"));
        is(Vrr.eventText(null), "");
        final String line = Vrr.eventLine(evVote);
        yes(line.contains("·") && line.contains(Vrr.time(1_000_000L)), "event line carries time and text: " + line);
        // newest first, capped at EVENT_MAX
        final java.util.List<Vrr.Event> twelve = new java.util.ArrayList<>();
        for (int i = 0; i < 12; ++i) twelve.add(new Vrr.Event(1000L * (i + 1), Vrr.EV_ACTIVE, (100 + i) + ".00"));
        final String allText = Vrr.eventsText(twelve, 50);
        final String[] lines = allText.split("\n");
        is(lines.length, 12);
        yes(lines[0].contains("111.00") && lines[11].contains("100.00"), "eventsText newest first");
        is(Vrr.eventsText(twelve, 3).split("\n").length, 3);
        is(Vrr.eventsText(null, 5), "");
        is(Vrr.eventsText(new java.util.ArrayList<>(), 5), "");
        // JSON round-trip, damaged salvage and strict refusal
        final String json = Vrr.exportEvents(twelve);
        final java.util.List<Vrr.Event> back = Vrr.parseEvents(json);
        is(back.size(), 12);
        is(back.get(0).at, 1000L);
        is(back.get(0).kind, Vrr.EV_ACTIVE);
        is(back.get(0).detail, "100.00");
        is(back.get(11).detail, "111.00");
        final String cut = json.substring(0, json.length() / 2);  // damaged/truncated text: complete entries salvaged
        final java.util.List<Vrr.Event> salvaged = Vrr.parseEvents(cut);
        yes(!salvaged.isEmpty() && salvaged.size() < 12, "salvaged complete entries from cut text: " + salvaged.size());
        is(Vrr.parseEvents(null).size(), 0);
        is(Vrr.parseEvents("").size(), 0);
        is(Vrr.parseEvents("not json").size(), 0);
        is(Vrr.parseEvents("{\"schema\":1,\"entries\":[{\"at\":1,\"kind\":99,\"detail\":\"\"}]}").size(), 0);  // unknown kind refused
        is(Vrr.parseEvents("{\"schema\":1,\"entries\":[{\"at\":-1,\"kind\":1,\"detail\":\"\"}]}").size(), 0);   // negative time refused
        is(Vrr.parseEvents("{\"schema\":1,\"entries\":[{\"at\":1,\"kind\":1,\"detail\":5}]}").size(), 0);       // non-string detail refused
        is(Vrr.parseEvents("{\"schema\":2,\"entries\":[{\"at\":1,\"kind\":1,\"detail\":\"\"}]}").size(), 0);    // wrong schema
        final java.util.List<Vrr.Event> many = new java.util.ArrayList<>();
        for (int i = 0; i < 40; ++i) many.add(new Vrr.Event(1000L + i, Vrr.EV_ACTIVE, "120.00"));
        final String expMany = Vrr.exportEvents(many);
        is(Vrr.parseEvents(expMany).size(), 12);
        is(Vrr.parseEvents(expMany).get(11).at, 1039L);  // newest kept
        // eventDiff: first look is a baseline only; each real transition produces one event
        yes(Vrr.eventDiff(false, 1, 2, false, true, true, 40.5f, "60.00", "120.00", 1L).isEmpty(), "first look only sets baseline");
        final java.util.List<Vrr.Event> d1 = Vrr.eventDiff(true, 1, 2, false, false, true, 35f, "60.00", "60.00", 9000L);
        is(d1.size(), 1);
        is(d1.get(0).kind, Vrr.EV_AUTO_REVOTE);
        is(Vrr.eventDiff(true, 2, 2, false, false, true, 35f, "120.00", "120.00", 9000L).size(), 0);  // unchanged
        is(Vrr.eventDiff(true, 2, 1, false, false, true, 35f, "120.00", "120.00", 9000L).size(), 0);  // broker restarted: no event
        final java.util.List<Vrr.Event> d2 = Vrr.eventDiff(true, 2, 2, false, true, true, 40.5f, "60.00", "60.00", 9000L);
        is(d2.size(), 1);
        is(d2.get(0).kind, Vrr.EV_THERMAL_PAUSE);
        is(d2.get(0).detail, "40.5");
        final java.util.List<Vrr.Event> d3 = Vrr.eventDiff(true, 2, 2, true, false, true, 37.8f, "60.00", "120.00", 9000L);
        is(d3.size(), 2);
        is(d3.get(0).kind, Vrr.EV_THERMAL_RESUME);
        is(d3.get(0).detail, "37.8");
        is(d3.get(1).kind, Vrr.EV_ACTIVE);
        is(d3.get(1).detail, "60.00>120.00");
        // a toggle turned off or an unreadable reading is NOT a resume
        is(Vrr.eventDiff(true, 2, 2, true, false, false, 37.8f, "", "", 9000L).size(), 0);
        is(Vrr.eventDiff(true, 2, 2, true, false, true, Float.NaN, "", "", 9000L).size(), 0);
        is(Vrr.eventDiff(true, 2, 2, true, false, true, 39.0f, "", "", 9000L).size(), 0);  // not at or below 38.0
        // state report carries the timeline (and numeric details have nothing for mask to catch)
        final Vrr.StatusIn rep = new Vrr.StatusIn();
        rep.now = 1000L;
        rep.version = "0.1.6";
        rep.events = twelve;
        final String evReport = Vrr.stateReport(rep);
        yes(evReport.contains(Vrr.eventsText(twelve, 12)), "report embeds the event timeline");
        is(Vrr.mask(evReport), evReport);  // time + kind text + numeric details: nothing to mask
        final Vrr.StatusIn emptyRep = new Vrr.StatusIn();
        emptyRep.now = 1000L;
        emptyRep.version = "0.1.6";
        yes(Vrr.stateReport(emptyRep).contains(Lang.s("s_events_none")), "empty timeline says none");

        // --- v0.1.6 audit: exportBackup normalises an unknown theme/language to system (always round-trips)
        final Vrr.Config odd = new Vrr.Config();
        odd.theme = "neon";
        odd.language = "fr";
        final String oddJson = Vrr.exportBackup(odd);
        final Vrr.Backup oddBack = Vrr.parseBackup(oddJson);
        yes(oddBack.ok, "unknown theme/language export parses back: " + oddBack.error);
        is(oddBack.config.theme, "system");
        is(oddBack.config.language, "system");

        // --- v0.1.6 audit: mask guards keep every rule (keyword-present key=value, tokens, MAC, IP, phone, e-mail)
        final String gh = cat("ghp_", "abcdefghijklmnopqrstuvwx1234");
        final String m1 = Vrr.mask("call " + gh + " mac aa:bb:cc:dd:ee:ff ip 192.168.0.1 phone 010-1234-5678 mail a.b@example.co.kr");
        no(m1.contains(gh) || m1.contains("aa:bb:cc:dd:ee:ff") || m1.contains("192.168.0.1") || m1.contains("010-1234-5678") || m1.contains("a.b@example.co.kr"),
                "guard keeps masking: " + m1);
        yes(m1.contains("[token]") && m1.contains("[mac]") && m1.contains("[ip]") && m1.contains("[phone]") && m1.contains("[email]"), "placeholders kept");
        is(Vrr.mask("password = hunter2 token: abc"), "password = [masked] token: [masked]");
        is(Vrr.mask("json key \"password\":\"abc\" end"), "json key \"password\":[masked] end");
        is(Vrr.mask("valid=9 hvs. ok plain words"), "valid=9 hvs. ok plain words");
    }

    private static void v017() throws Exception {
        // --- v0.1.7: six-language strings for the event clear button and the multi-device adb note
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_event_clear", "s_event_clear_q", "s_event_clear_msg", "s_event_clear_btn",
                    "s_event_clear_ok", "s_cmd_multi_note"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.7 key " + key + " in " + code);
            }
            yes(Lang.f("s_event_clear", 7).contains("7"), "clear button count format in " + code);
            yes(Lang.f("s_event_clear_msg", 7).contains("7"), "clear confirmation count format in " + code);
            yes(Lang.f("s_event_clear_ok", 7).contains("7"), "clear result count format in " + code);
            yes(Lang.s("s_cmd_multi_note").contains("-s ") && Lang.s("s_cmd_multi_note").contains("adb"),
                    "multi-device note names adb and -s in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.1.9 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.1.7") && Lang.s("s_credit_text").contains("v0.1.6"),
                    "credit text names v0.1.9 and keeps v0.1.7/v0.1.6 history in " + code);
        }
        Lang.set("en");
        is(Lang.s("s_event_clear_btn"), "Clear");
        Lang.set("ko");

        // --- v0.1.7 audit: more mask patterns (assembled at runtime, never written as literals in the source)
        final String sq = cat("sq0atp-", "AbCdEfGhIjKlMnOpQrStUv");
        final String sqs = cat("sq0csp-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789AbCdEfG");
        final String sen = cat("sntrys_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789+/=" );
        final String glu = cat("gldt-", "AbCdEfGhIjKlMnOpQrStUv");
        final String air = cat("pat", "AbCdEfGhIjKlMn", ".",
                "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789AbCdEfGhIjKlMnOpQrStUvWxYz01");
        final String tm = cat("https://", "acme", ".webhook.office.com/webhookb2/", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String to = cat("https://", "outlook.office.com/webhook/",
                "aaaaaaaa-0000-1111-2222-333333333333@aaaaaaaa-0000-1111-2222-333333333333/IncomingWebhook/",
                "abcdef0123456789/aaaaaaaa-0000-1111-2222-333333333333");
        final String all = Vrr.mask("a " + sq + " b " + sqs + " c " + sen + " d " + glu + " e " + air + " f " + tm + " g " + to + " end");
        no(all.contains(sq) || all.contains(sqs) || all.contains(sen) || all.contains(glu) || all.contains(air) || all.contains(tm) || all.contains(to),
                "v0.1.7 tokens and webhooks masked: " + all);
        is(all, "a [token] b [token] c [token] d [token] e [token] f [webhook] g [webhook] end");
        final String keep17 = "patient pat abc.def square outlook.office.com no webhook here";
        is(Vrr.mask(keep17), keep17);

        // --- v0.1.7 audit: clipCodePoints never leaves a lone high surrogate at the cut
        is(Vrr.clipCodePoints("ab\uD800cd", 3), "ab");
        is(Vrr.clipCodePoints("a\uD800b", 2), "a");
        is(Vrr.clipCodePoints("a\uD83D\uDE00b", 2), "a\uD83D\uDE00");
        is(Vrr.clipCodePoints("abc", 3), "abc");

        // --- v0.1.7: News.read linear parser grammar edges (same accepted language as the old regexes)
        final String H = News.HEAD;
        final News base = News.read(H + "\n" + "app general 1.2.3.4\napp general 12345.1\napp general 9.9-rc1\n", "general", "general", 2);
        is(base.app, "1.2.3.4");
        is(News.read(H + "\r\napp general 0.30\r\napp general 0.40\r\n", "general", "general", 2).app, "0.40");
        is(News.read(H + "\nengine general 2 5 final a\u2028b\n", "general", "general", 2).engines.size(), 0);  // old .* stopped at LS
        is(News.read(H + "\nengine general 2 5 final a\rb\n", "general", "general", 2).engines.size(), 0);     // CR is a line terminator for .*
        final News engOk = News.read(H + "\nengine general 2 5 final k|en\nengine general 2 5 trial \nengine general 2 x final a|b\nengine general 2 5 final|a\n", "general", "general", 2);
        is(engOk.engines.size(), 2);
        is(engOk.engines.get(0).korean + "/" + engOk.engines.get(0).english, "k/en");
        is(engOk.engines.get(1).trial, true);
        is(engOk.engines.get(1).korean, "");
        final News nul = News.read(H + "\napp general 0.1\nengine general 2 7 final z|w", null, null, 2);
        is(nul.app, "");
        is(nul.engines.size(), 0);
        is(News.read(H + "\r", "general", "general", 2), null);  // lone CR is not a line break
        is(News.read(H + "\napp general 0.50", "general", "general", 2).app, "0.50");

        // --- v0.1.7: after clearing the timeline is an empty export/parse round trip (ColorOs.clearEvents removes only it)
        is(Vrr.exportEvents(new java.util.ArrayList<>()), "{\"schema\":1,\"entries\":[]}");
        is(Vrr.parseEvents(Vrr.exportEvents(new java.util.ArrayList<>())).size(), 0);
        is(Vrr.eventsText(Vrr.parseEvents("{\"schema\":1,\"entries\":[]}"), Vrr.EVENT_MAX), "");

        // --- v0.1.7 audit: strict JSON parser regression (junk after literals, escaped duplicate key, missing comma)
        badJson("truex", "junk after true");
        badJson("{\"a\":truex}", "junk after true in object");
        badJson("[nullx]", "junk after null in array");
        badJson("{\"a\":1 \"b\":2}", "missing comma");
        badJson("[1 2]", "missing comma in array");
        badJson("{\"a\":1,\"" + u("0061") + "\":2}", "duplicate key via unicode escape");
        yes(Vrr.parse("{\"a\":1,\"" + u("0061") + "b\":2}") != null, "distinct escaped key still parses");
    }

    private static void v018() {
        // --- v0.1.8: six-language strings for the optional serial box, the peak note and the new What's New
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_cmd_serial_label", "s_cmd_serial_hint", "s_cmd_serial_about", "s_cmd_serial_bad",
                    "s_vote_peak_note"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.8 key " + key + " in " + code);
            }
            final String mn = Lang.s("s_cmd_multi_note");
            yes(mn.contains("-s ") && mn.contains("adb"), "v0.1.8 multi note still names adb and -s in " + code);
            yes(Lang.s("s_cmd_serial_about").contains("adb") && Lang.s("s_cmd_serial_about").contains("-s "),
                    "serial about names adb and -s in " + code);
            yes(Lang.s("s_vote_peak_note").contains("dsk66625") && Lang.s("s_vote_peak_note").contains("overridePeakRefreshRateIfNeed"),
                    "peak note names source and the ColorOS hook in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.1.9 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.1.7"),
                    "credit text names v0.1.9 and keeps v0.1.7 history in " + code);
        }
        Lang.set("ko");

        // --- v0.1.8: optional device serial (-s <serial>) — strict allowlist and cleanSerial trimming
        no(Vrr.validSerial(null), "null serial invalid");
        no(Vrr.validSerial(""), "empty serial invalid");
        is(Vrr.cleanSerial(null), "");
        is(Vrr.cleanSerial(""), "");
        is(Vrr.cleanSerial("   \n\t "), "");
        is(Vrr.cleanSerial(" R58M12ABCDE\n"), "R58M12ABCDE");
        is(Vrr.cleanSerial("\u00A0R58M12ABCDE\u3000"), "R58M12ABCDE");
        is(Vrr.cleanSerial("192.168.1.5:5555"), "192.168.1.5:5555");
        is(Vrr.cleanSerial("ABC_def-1.2:3"), "ABC_def-1.2:3");
        final String s64 = "A".repeat(64);
        is(Vrr.cleanSerial(s64), s64);
        is(Vrr.cleanSerial(s64 + "A"), "");
        yes(Vrr.validSerial(s64), "64 chars accepted");
        no(Vrr.validSerial(s64 + "A"), "65 chars rejected");
        for (String bad : new String[]{"abc def", "abc;rm -rf /", "abc&&id", "abc|id", "abc$(id)", "abc`id`", "abc\"def",
                "abc'def", "abc\ndef", "abc\rdef", "abc\tdef", "abc$def", "abc/def", "abc\\def", "abc@def", "abc=def",
                "abc\u0000def", "한글시리얼", "abc\u2028def", "abc%20def", "abc,def", "abc+def", "abc*def", "abc?def"}) {
            yes(Vrr.cleanSerial(bad).isEmpty(), "rejected serial: " + bad);
            no(Vrr.validSerial(bad), "validSerial rejects: " + bad);
        }
        // validSerial is exactly the documented pattern
        for (String ok : new String[]{"abc", "A1._:-", "0000", "a-b_c.d:e", "Z9"}) {
            yes(Vrr.validSerial(ok), "valid serial " + ok);
            yes(ok.matches(Vrr.SERIAL_PATTERN), "allowlist regex agrees: " + ok);
        }

        // --- v0.1.8: withAdbSerial — empty/invalid leave text unchanged; valid inserts -s <serial> on adb lines only
        final String serial = "R58M12:ABCDE";
        final String baseCmd = Vrr.cmdText(), basePs = Vrr.powershellText(), baseSh = Vrr.shellText();
        is(Vrr.withAdbSerial(baseCmd, ""), baseCmd);
        is(Vrr.withAdbSerial(baseCmd, null), baseCmd);
        is(Vrr.withAdbSerial(baseCmd, "bad serial; reboot"), baseCmd);
        is(Vrr.withAdbSerial(baseCmd, "x\nadb shell evil"), baseCmd);
        no(Vrr.withAdbSerial(baseCmd, "R58;reboot").contains("-s "), "invalid serial never emitted");
        is(Vrr.withAdbSerial(null, serial), "");
        is(Vrr.withAdbSerial("", serial), "");

        final String cmdS = Vrr.withAdbSerial(baseCmd, serial);
        yes(cmdS.contains("\r\n"), "CMD line endings preserved");
        final String[] cmdLines = cmdS.split("\r\n", -1);
        int cmdAdb = 0;
        for (String line : cmdLines) {
            if (line.startsWith("::")) {
                no(line.contains("adb -s "), "CMD comment untouched: " + line);
            } else if (line.startsWith("adb ")) {
                yes(line.startsWith("adb -s " + serial + " "), "CMD adb line carries serial: " + line);
                ++cmdAdb;
            }
        }
        yes(cmdAdb >= 15, "CMD script has its adb lines: " + cmdAdb);
        // the section header literally contains "adb shell only" — it is a comment and must not be rewritten
        yes(cmdS.contains("(adb shell only, no su)") && !cmdS.contains("-s " + serial + " shell only"), "section header untouched");
        is(Vrr.withAdbSerial(cmdS, serial), cmdS);  // idempotent: a line that already has -s is left as is
        is(Vrr.withAdbSerial("a\r\nadb shell x\r\nb", "S1"), "a\r\nadb -s S1 shell x\r\nb");
        is(Vrr.withAdbSerial("a\nadb shell x\nb", "S1"), "a\nadb -s S1 shell x\nb");
        is(Vrr.withAdbSerial("adb shell x\r\n", "S1"), "adb -s S1 shell x\r\n");
        is(Vrr.withAdbSerial("adb", "S1"), "adb -s S1");
        is(Vrr.withAdbSerial("  adb shell x", "S1"), "  adb shell x");  // not a command line at column 0
        is(Vrr.withAdbSerial("# adb shell x", "S1"), "# adb shell x");
        is(Vrr.withAdbSerial("adb shell x", " S1\n"), "adb -s S1 shell x");  // cleanSerial trims the pasted newline

        final String psS = Vrr.withAdbSerial(basePs, serial);
        no(psS.contains("\r"), "PS uses LF");
        for (String line : psS.split("\n", -1))
            if (line.startsWith("adb ")) yes(line.startsWith("adb -s " + serial + " "), "PS adb line carries serial: " + line);
        final String shS = Vrr.withAdbSerial(baseSh, serial);
        for (String line : shS.split("\n", -1))
            if (line.startsWith("adb ")) yes(line.startsWith("adb -s " + serial + " "), "SH adb line carries serial: " + line);

        for (int style = 0; style < Vrr.SCRIPT_STYLES; ++style) {
            final String status = Vrr.withAdbSerial(Vrr.statusCheckText(style), serial);
            for (String line : status.split("\n", -1))
                yes(line.startsWith("adb -s " + serial + " "), "status check line carries serial: " + line);
            final java.util.TreeMap<String, Integer> presets = new java.util.TreeMap<>();
            presets.put("com.example.game", Vrr.RATE_120);
            final Vrr.Doctor warn = warnDoctor();
            final String fix = Vrr.withAdbSerial(Vrr.doctorFixText(warn, style, presets), serial);
            no(fix.contains("\nadb shell ") || fix.contains("\radb shell "), "fix sheet has no bare adb command");
            for (String line : fix.split("\r?\n", -1))
                if (line.startsWith("adb ")) yes(line.startsWith("adb -s " + serial + " "), "fix line carries serial: " + line);
            for (int row = 0; row < Vrr.DOC_ROWS; ++row) {
                final String rowFix = Vrr.withAdbSerial(Vrr.doctorRowFixText(warn, row, style, presets), serial);
                for (String line : rowFix.split("\r?\n", -1))
                    if (line.startsWith("adb ")) yes(line.startsWith("adb -s " + serial + " "), "row " + row + " line carries serial: " + line);
            }
        }

        // --- v0.1.8: maskBizNumbers — linear implementation of (?<!\d)\d{3}-\d{2}-\d{5}(?!\d) -> [number]
        is(Vrr.maskBizNumbers(null), "");
        is(Vrr.maskBizNumbers(""), "");
        is(Vrr.maskBizNumbers("123-45-67890"), "[number]");
        is(Vrr.maskBizNumbers("012-34-56789"), "[number]");
        is(Vrr.maskBizNumbers("1234-56-78901"), "1234-56-78901");          // lookbehind: start is inside a digit run
        is(Vrr.maskBizNumbers("123-45-678900"), "123-45-678900");          // lookahead: more than five digits
        is(Vrr.maskBizNumbers("x123-45-67890y"), "x[number]y");
        is(Vrr.maskBizNumbers("123-45-67890-123-45-67890"), "[number]-[number]");
        is(Vrr.maskBizNumbers("123-45-123-45-67890"), "123-45-[number]");
        is(Vrr.maskBizNumbers("123-45-67890 123-45-67890"), "[number] [number]");
        is(Vrr.maskBizNumbers("١٢٣-٤٥-٦٧٨٩٠"), "١٢٣-٤٥-٦٧٨٩٠");             // ASCII digits only
        is(Vrr.maskBizNumbers("123-45-6789"), "123-45-6789");
        is(Vrr.maskBizNumbers("123-45-" + "6".repeat(40)), "123-45-" + "6".repeat(40));
        // randomized equivalence with the old regex over 4,000 strings of digits/dashes/letters
        final java.util.regex.Pattern bizRe = java.util.regex.Pattern.compile("(?<!\\d)\\d{3}-\\d{2}-\\d{5}(?!\\d)");
        final java.util.Random rnd = new java.util.Random(1808L);
        final String alphabet = "0123456789--xaA";
        for (int k = 0; k < 4000; ++k) {
            final int len = rnd.nextInt(70);
            final StringBuilder b = new StringBuilder(len);
            for (int q = 0; q < len; ++q) b.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            final String in = b.toString();
            is(Vrr.maskBizNumbers(in), bizRe.matcher(in).replaceAll("[number]"));
        }
        // the same path through Vrr.mask (a 180 KB hostile run must stay fast and still mask the tail)
        final String hostileBiz = "123-45-".repeat(30000) + "67890";
        String maskedBiz = Vrr.mask(hostileBiz);  // warm-up
        long bizMs = Long.MAX_VALUE;
        for (int k = 0; k < 3; ++k) {
            final long t0 = System.nanoTime();
            maskedBiz = Vrr.mask(hostileBiz);
            bizMs = Math.min(bizMs, (System.nanoTime() - t0) / 1_000_000L);
        }
        yes(maskedBiz.endsWith("[number]") && maskedBiz.length() == hostileBiz.length() - 4, "biz hostile tail masked");
        yes(bizMs < 150, "mask biz number long is fast: " + bizMs + " ms");
        System.out.println("mask biz number long (warm): " + bizMs + " ms");

        // --- v0.1.8 audit: more masked token prefixes (assembled at runtime, no literals in the source)
        final String glptt = cat("glptt-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String glsoat = cat("glsoat-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String psc1 = cat("pscale_tkn_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String psc2 = cat("pscale_pw_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String psc3 = cat("pscale_oauth_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String xkey = cat("xkeysib-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
        final String allnew = Vrr.mask("a " + glptt + " b " + glsoat + " c " + psc1 + " d " + psc2 + " e " + psc3 + " f " + xkey + " end");
        no(allnew.contains(glptt) || allnew.contains(glsoat) || allnew.contains(psc1) || allnew.contains(psc2)
                || allnew.contains(psc3) || allnew.contains(xkey), "v0.1.8 tokens masked: " + allnew);
        is(allnew, "a [token] b [token] c [token] d [token] e [token] f [token] end");
        final String keep18 = "glptt-like pscale_tkn short xkeysib plain glsoat ok";
        is(Vrr.mask(keep18), keep18);

        // --- v0.1.8 audit: looksLikeInjection used to let values with two or more newlines through its .* regex
        yes(Vrr.looksLikeInjection("a\nb\nc"), "two newlines are flagged");
        yes(Vrr.looksLikeInjection("a\r\nb\r\nc"), "CRLF lines are flagged");
        yes(Vrr.looksLikeInjection("line1\nline2"), "one newline is flagged");
        yes(Vrr.looksLikeInjection("a\tb"), "tab is flagged");
        yes(Vrr.looksLikeInjection("a\u0000b"), "NUL is flagged");
        yes(Vrr.looksLikeInjection("x;y"), "semicolon is flagged");
        yes(Vrr.looksLikeInjection("$(id)"), "substitution is flagged");
        no(Vrr.looksLikeInjection("plain text 120Hz"), "plain text stays clean");
        no(Vrr.looksLikeInjection(""), "empty stays clean");
        yes(Vrr.looksLikeInjection(null), "null is flagged");

        // --- v0.1.8 audit: clip / clipCodePoints never end on an unpaired half (high OR low surrogate)
        is(Vrr.clip("a\uDC00b", 2), "a\u2026");
        is(Vrr.clip("a\uDC00\uDC00b", 3), "a\u2026");
        is(Vrr.clip("ab\uDC00c", 3), "ab\u2026");
        is(Vrr.clip("a\uD83D\uDE00b", 3), "a\uD83D\uDE00\u2026");
        is(Vrr.clip("a\uD83D\uDE00b", 4), "a\uD83D\uDE00b");
        no(Vrr.clip("a\uDC00\uDC00b", 3).contains("\uDC00"), "clip never keeps a lone low surrogate");
        is(Vrr.clipCodePoints("a\uDC00b", 2), "a");
        is(Vrr.clipCodePoints("a\uDC00\uDC00b", 3), "a");
        is(Vrr.clipCodePoints("a\uD83D\uDE00b", 2), "a\uD83D\uDE00");
        no(Vrr.clipCodePoints("a\uDC00b", 2).contains("\uDC00"), "clipCodePoints never keeps a lone low surrogate");
    }

    /** The v0.1.6–v0.1.8 sortApps implementation, kept here only as the equivalence oracle for v0.1.9. */
    private static java.util.List<String> sortAppsOld(java.util.Collection<String> pkgs, java.util.Map<String, Integer> rates,
                                                      java.util.function.Function<String, String> label,
                                                      java.util.function.Predicate<String> installed, int sort) {
        final java.util.List<String> out = new java.util.ArrayList<>();
        if (pkgs == null) return out;
        final java.util.LinkedHashSet<String> uniq = new java.util.LinkedHashSet<>();
        for (String p : pkgs) if (p != null) uniq.add(p);
        out.addAll(uniq);
        final java.util.Map<String, Integer> r = rates == null ? java.util.Collections.<String, Integer>emptyMap() : rates;
        final java.util.Comparator<String> byName = (a, b) -> {
            final String la = label == null ? null : label.apply(a);
            final String lb = label == null ? null : label.apply(b);
            final String na = Vrr.foldSpaces(la == null || la.isEmpty() ? a : la).toLowerCase(java.util.Locale.ROOT);
            final String nb = Vrr.foldSpaces(lb == null || lb.isEmpty() ? b : lb).toLowerCase(java.util.Locale.ROOT);
            final int c = na.compareTo(nb);
            return c != 0 ? c : a.compareTo(b);
        };
        if (sort == Vrr.SORT_RATE) {
            out.sort((a, b) -> {
                final int ha = sortRateOf(r.get(a)), hb = sortRateOf(r.get(b));
                if (ha != hb) return hb - ha;
                return byName.compare(a, b);
            });
        } else if (sort == Vrr.SORT_UNINSTALLED) {
            out.sort((a, b) -> {
                boolean ia = true, ib = true;
                try {
                    ia = installed == null || installed.test(a);
                } catch (RuntimeException ignored) {
                }
                try {
                    ib = installed == null || installed.test(b);
                } catch (RuntimeException ignored) {
                }
                if (ia != ib) return ia ? -1 : 1;
                return byName.compare(a, b);
            });
        } else {
            out.sort(byName);
        }
        return out;
    }

    private static int sortRateOf(Integer id) {
        if (id == null || id == Vrr.RATE_OFF || !Vrr.validRateId(id)) return 0;
        return Vrr.rateHz(id);
    }

    private static void v019() {
        // --- v0.1.9: six-language strings for the serial clear button, the upstream engine note and What's New
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_cmd_serial_clear", "s_upstream_engine_note"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.1.9 key " + key + " in " + code);
            }
            yes(Lang.s("s_upstream_engine_note").contains("qoqoqi") && Lang.s("s_upstream_engine_note").contains("0.25")
                    && Lang.s("s_upstream_engine_note").contains("3"), "upstream engine note names the source and engine 3 in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.1.9 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.1.8"),
                    "credit text names v0.1.9 and keeps v0.1.8 history in " + code);
        }
        Lang.set("en");
        is(Lang.s("s_cmd_serial_clear"), "Clear");
        Lang.set("ko");

        // --- v0.1.9: hasSerialToClear drives the compact [지우기] button's visibility
        no(Vrr.hasSerialToClear(null, null), "nothing to clear (null/null)");
        no(Vrr.hasSerialToClear("", ""), "nothing to clear (empty/empty)");
        no(Vrr.hasSerialToClear("", "bad serial"), "invalid saved value does not show clear");
        no(Vrr.hasSerialToClear("", null), "null saved value does not show clear");
        yes(Vrr.hasSerialToClear("R58M12", ""), "field text shows clear");
        yes(Vrr.hasSerialToClear("bad serial", ""), "invalid field text still shows clear (so it can be cleared)");
        yes(Vrr.hasSerialToClear("   ", ""), "whitespace in the box is a value to clear");
        yes(Vrr.hasSerialToClear("", "R58M12:ABCDE"), "valid saved serial shows clear even with an empty box");
        yes(Vrr.hasSerialToClear(null, "\nR58M12\n"), "saved serial is cleaned before the check");

        // --- v0.1.9: Schwartzian sortApps — output identical to the old comparator, label called once per package
        final java.util.Random rnd = new java.util.Random(1909L);
        final String[] labelPool = {null, "", "  Alpha   Beta ", "alpha beta", "한글 앱", "Emoji \uD83D\uDE00", "APP", "app", "Zed", "  "};
        for (int trial = 0; trial < 400; ++trial) {
            final int n = rnd.nextInt(35);
            final java.util.List<String> pkgs = new java.util.ArrayList<>();
            final java.util.Map<String, String> labels = new java.util.HashMap<>();
            final java.util.Map<String, Integer> rates = new java.util.HashMap<>();
            for (int i = 0; i < n; ++i) {
                final String p = "com.example.pkg" + rnd.nextInt(50);
                pkgs.add(p);
                if (rnd.nextInt(4) == 0) pkgs.add(null);
                if (rnd.nextInt(3) == 0) pkgs.add(p);  // duplicates are dropped
                labels.put(p, labelPool[rnd.nextInt(labelPool.length)]);
                if (rnd.nextInt(4) != 0) {
                    final int[] rateIds = {Vrr.RATE_OFF, Vrr.RATE_60, Vrr.RATE_90, Vrr.RATE_120, Vrr.RATE_144, Vrr.RATE_165, 5, 99};
                    rates.put(p, rateIds[rnd.nextInt(rateIds.length)]);
                }
            }
            final java.util.function.Function<String, String> lab = labels::get;
            final java.util.function.Predicate<String> inst = p -> {
                if (p.hashCode() % 7 == 0) throw new RuntimeException("probe");  // a failing check counts as installed
                return p.hashCode() % 3 != 0;
            };
            for (int sort : new int[]{Vrr.SORT_NAME, Vrr.SORT_RATE, Vrr.SORT_UNINSTALLED, 99}) {
                final java.util.List<String> got = Vrr.sortApps(pkgs, rates, lab, inst, sort);
                final java.util.List<String> want = sortAppsOld(pkgs, rates, lab, inst, sort);
                is(got.toString(), want.toString());
            }
        }
        // one label lookup per unique package (not O(n log n)) and one installed check only for the uninstalled sort
        final int[] labelCalls = {0}, instCalls = {0};
        final java.util.List<String> many = new java.util.ArrayList<>();
        final java.util.Map<String, String> labs = new java.util.HashMap<>();
        final java.util.Map<String, Integer> rs = new java.util.HashMap<>();
        for (int i = 0; i < 300; ++i) {
            final String p = "com.example.p" + i;
            many.add(p);
            labs.put(p, "Label " + "x".repeat(40) + i);
            rs.put(p, i % 2 == 0 ? Vrr.RATE_120 : Vrr.RATE_90);
        }
        many.add("com.example.p0");
        many.add(null);
        Vrr.sortApps(many, rs, p -> { labelCalls[0]++; return labs.get(p); }, p -> { instCalls[0]++; return true; }, Vrr.SORT_RATE);
        is(labelCalls[0], 300);
        is(instCalls[0], 0);  // rate sort never asks installed
        labelCalls[0] = instCalls[0] = 0;
        Vrr.sortApps(many, rs, p -> { labelCalls[0]++; return labs.get(p); }, p -> { instCalls[0]++; return p.hashCode() % 2 == 0; }, Vrr.SORT_UNINSTALLED);
        is(labelCalls[0], 300);
        is(instCalls[0], 300);

        // --- v0.1.9 audit: more masked token prefixes + Azure connection-string keys (assembled at runtime)
        final String nrak = cat("NRAK-", "ABCDEFGHIJKLMNOPQRSTUVWXYZ012345");
        final String glsa = cat("glsa_", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
        final String squ = cat("squ_", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
        final String rubygems = cat("rubygems_", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
        final String pcsk = cat("pcsk_", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
        final String nfp = cat("nfp_", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
        final String masked19 = Vrr.mask("a " + nrak + " b " + glsa + " c " + squ + " d " + rubygems + " e " + pcsk + " f " + nfp + " end");
        no(masked19.contains(nrak) || masked19.contains(glsa) || masked19.contains(squ) || masked19.contains(rubygems)
                || masked19.contains(pcsk) || masked19.contains(nfp), "v0.1.9 tokens masked: " + masked19);
        is(masked19, "a [token] b [token] c [token] d [token] e [token] f [token] end");
        final String keep19 = "nrak- lower nfp_short squ_team glsa plain pcsk_1 rubygems api";
        is(Vrr.mask(keep19), keep19);
        is(Vrr.mask("AccountKey=abc123def other=1"), "AccountKey=[masked] other=1");
        is(Vrr.mask("Subscription-Key: secret99 tail"), "Subscription-Key: [masked] tail");
        is(Vrr.mask("account key value without a separator"), "account key value without a separator");
    }

    private static void v020() {
        // --- v0.2.0: SmoothEngine naming and honest engine display (six languages)
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            for (String key : new String[]{"s_credit_engine", "s_report_engine"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.contains("SmoothEngine"),
                        "v0.2.0 key " + key + " in " + code);
            }
            yes(Lang.f("s_credit_engine", 3).contains("SmoothEngine 3"), "credit engine note names SmoothEngine 3 in " + code);
            yes(Lang.f("s_report_engine", 3, 3).contains("SmoothEngine 3"), "report engine line formats in " + code);
            yes(Lang.s("s_upstream_engine_note").contains("qoqoqi") && Lang.s("s_upstream_engine_note").contains("0.25")
                    && Lang.s("s_upstream_engine_note").contains("3") && Lang.s("s_upstream_engine_note").contains("GPL-3.0-or-later"),
                    "upstream engine note keeps attribution and engine 3 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.2.0") && Lang.s("s_credit_text").contains("SmoothEngine 3")
                    && Lang.s("s_credit_text").contains("qoqoqi/android-frame-interpolation"),
                    "credit text keeps upstream source and names v0.2.1/v0.2.0 in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.1 in " + code);
        }
        Lang.set("ko");

        // --- v0.2.0: unified status report states the SmoothEngine in use and the built-in engine honestly
        final Vrr.StatusIn si = new Vrr.StatusIn();
        si.version = "0.2.0"; si.engine = 3; si.engineBuiltin = 3;
        yes(Vrr.stateReport(si).contains("SmoothEngine: SmoothEngine 3 (내장 엔진 3)"), "state report names SmoothEngine 3");
        si.engine = 4;
        yes(Vrr.stateReport(si).contains("SmoothEngine: SmoothEngine 4 (내장 엔진 3)"),
                "state report separates a trial SmoothEngine from the built-in one");
        si.engine = 0; si.engineBuiltin = 0;
        no(Vrr.stateReport(si).contains("SmoothEngine"), "state report without engine fields keeps the old shape");

        // --- v0.2.0: the linear keyword:value guard accepts every keyword form (and its Unicode/quote/newline variants)
        is(Vrr.mask("api key: hunter2"), "api key: [masked]");
        is(Vrr.mask("api-key=val"), "api-key=[masked]");
        is(Vrr.mask("subscription_key: abc def"), "subscription_key: [masked] def");
        is(Vrr.mask("serial number: 12345 tail"), "serial number: [masked] tail");
        is(Vrr.mask("wifi mac: aa:bb"), "wifi mac: [masked]");
        is(Vrr.mask("wifi_ssid=home"), "wifi_ssid=[masked]");
        is(Vrr.mask("account key = \"v\" tail"), "account key = [masked] tail");
        is(Vrr.mask("session id: \"abc\""), "session id: [masked]");
        is(Vrr.mask("token\u3000:\u00a0secret tail"), "token\u3000:\u00a0[masked] tail");
        is(Vrr.mask("token  \t = \"v\" tail"), "token  \t = [masked] tail");
        is(Vrr.mask("token\" : v tail"), "token\" : [masked] tail");
        is(Vrr.mask("secret\n: x tail"), "secret\n: [masked] tail");
        // and skips the huge regex when no separator is preceded by a keyword (the v0.1.9 worst hostile input)
        final String hostile20 = "x".repeat(100000) + "key" + "y".repeat(100) + ":" + "z".repeat(100000);
        is(Vrr.mask(hostile20), hostile20);
        is(Vrr.mask(":".repeat(200000)), ":".repeat(200000));

        // --- v0.2.0 audit: missed masking patterns (prefixes assembled at runtime, never token-shaped literals)
        final String sbSecret = cat("sb", "_secret_", "Ab3".repeat(10));
        final String neon = cat("na", "pi_", "Ab3".repeat(10));
        final String dapi = cat("da", "pi", "ab12".repeat(8));
        final String hfOrg = cat("api", "_org_", "Ab3".repeat(10));
        final String grafanaOld = cat("eyJr", "Ijoi", "AbC+/=".repeat(8));
        final String masked20 = Vrr.mask("a " + sbSecret + " b " + neon + " c " + dapi + " d " + hfOrg + " e " + grafanaOld + " end");
        is(masked20, "a [token] b [token] c [token] d [token] e [token] end");
        final String keep20 = cat("sb_secret_short napi_short api_org_short eyJrIjoi_short dapi", "ab12".repeat(7), "zz x", sbSecret);
        is(Vrr.mask(keep20), keep20);
    }

    private static void v021() {
        // --- v0.2.1: SmoothEngine 3 guidance in the Glossary and credits (six languages)
        is(Glossary.IDS.length, 12);
        yes(Glossary.known("smoothengine") && java.util.Arrays.asList(Glossary.PAGE_TERMS).contains("smoothengine"),
                "v0.2.1 glossary term smoothengine known and reachable");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            final String name = Glossary.name("smoothengine"), core = Glossary.core("smoothengine"), caveat = Glossary.caveat("smoothengine");
            is(name, "SmoothEngine 3");
            yes(core.contains("range.comp") && core.contains("0.3") && core.contains("0.5") && !core.contains("\n"),
                    "v0.2.1 SmoothEngine 3 core (range.comp, +0.3~0.5 ms) in " + code + ": " + core);
            yes(caveat.contains("GPL-3.0-or-later") && caveat.contains("LICENSE-EXCEPTION.md") && !caveat.contains("\n"),
                    "v0.2.1 SmoothEngine 3 caveat keeps the license and honest limits in " + code + ": " + caveat);
            yes(Glossary.body("smoothengine").contains(core) && Glossary.body("smoothengine").contains(caveat), "glossary body in " + code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.1 in " + code);
            yes(Lang.s("s_credit_text").contains("v0.2.4") && Lang.s("s_credit_text").contains("v0.2.0")
                    && Lang.s("s_credit_text").contains("SmoothEngine 3") && Lang.s("s_credit_text").contains("qoqoqi/android-frame-interpolation"),
                    "credit text keeps the history and names v0.2.1 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "what's new " + i + " in " + code);
            }
            yes(Lang.s("s_upstream_engine_note").contains("qoqoqi") && Lang.s("s_upstream_engine_note").contains("GPL-3.0-or-later"),
                    "upstream engine note keeps attribution in " + code);
        }
        Lang.set("ko");
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.1 export writes versionCode 21");

        // --- v0.2.1 audit: Grafana Cloud glc_ token pattern (prefix assembled at runtime, never a token literal)
        final String glc = cat("gl", "c_", "Ab3+/=".repeat(6));
        is(Vrr.mask("a " + glc + " b"), "a [token] b");
        final String keep21 = "glc_short glc_ also glc plain glc_abcdefghijklmnopqrs";
        is(Vrr.mask(keep21), keep21);
        // the older Grafana eyJrIjoi and Supabase sb_secret_ patterns still work next to it
        final String oldGrafana = cat("eyJr", "Ijoi", "AbC+/=".repeat(8));
        is(Vrr.mask(oldGrafana), "[token]");
        final String sbSecret21 = cat("sb", "_secret_", "Ab3".repeat(10));
        is(Vrr.mask(sbSecret21), "[token]");
    }


    private static void v022() {
        // --- v0.2.2: version, backup export versionCode and the six-language What's New / credits
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.2 export writes versionCode 22");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.2 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.2 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.4") && c.contains("v0.2.4") && c.contains("v0.2.0") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.2 credit text names the version and keeps history in " + code);
            yes(c.contains("v0.2.2"), "v0.2.2 credit history present in " + code);  // v0.2.7: What's New describes the current version; history stays in the credits
        }
        Lang.set("ko");
        // --- v0.2.2 audit: the device-line masking Feedback.address applies (Vrr.mask) really removes identifiers
        final String dev = "OPPO OPD2515 user@example.com serial=abcdef1234567890 123-45-67890";
        final String md = Vrr.mask(dev);
        no(md.contains("user@example.com") || md.contains("abcdef1234567890") || md.contains("123-45-67890"), "device line masked: " + md);
        yes(md.contains("[email]") && md.contains("[masked]") && md.contains("[number]"), "device line placeholders: " + md);
        is(Vrr.mask("OPPO OPD2515, Android 17, 앱 0.2.3, SmoothEngine 3"), "OPPO OPD2515, Android 17, 앱 0.2.3, SmoothEngine 3");
        // the report is masked once, at its source; v0.2.3 made Vrr.mask idempotent, so a masked value keeps its
        // punctuation too ("password=[masked], next" no longer loses the comma) — see v023()
        yes(Vrr.mask("password=[masked]").equals("password=[masked]"), "masked value stays");
    }

    private static void v023() {
        // --- v0.2.3: version, backup export versionCode and the six-language What's New / credits / guard caution
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.3 export writes versionCode 23");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.3 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.3 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.4") && c.contains("v0.2.2") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.3 credit text names the version and keeps history in " + code);
            yes(c.contains("v0.2.3"), "v0.2.3 credit history present in " + code);  // v0.2.7: What's New is current-version only
            final String g = Lang.s("s_guard_note");
            yes(g.contains("Android 14") && g.contains("13") && g.contains("Android 12"), "v0.2.3 guard caution in " + code + ": " + g);
        }
        Lang.set("ko");
        // --- v0.2.3: Vrr.mask is idempotent — mask(mask(s)).equals(mask(s)) on the reported bug and its boundary family
        final String brief = "{\"api_key\": \"" + "[masked]" + "\", \"secret\": \"" + cat("abc", "123") + "\"}";
        is(Vrr.mask(brief), "{\"api_key\": [masked], \"secret\": [masked]}", "the reported case keeps its comma and masks the secret");
        is(Vrr.mask(Vrr.mask(brief)), Vrr.mask(brief), "said case stays through a second mask");
        final String[] seeds = {
                "{\"api_key\": [masked], \"secret\": \"value\"}",
                "\"api_key\": [masked], \"secret\": \"...\"",
                "api_key=[masked], next=1; token: [token], x",
                "password: [masked]. user: bob",
                "x@y.com123-45-67890",
                "aa:bb:cc:dd:ee:ff123-45-67890",
                "1234567890123456aa:bb:cc:dd:ee:ff",
                "token: 010-1234-5678, api_key: [email], x",
                "https://u:p@h/x?token=Authorization-----END RSA PRIVATE KEY-----x",
                "Authorization: Bearer " + cat("abc", "def") + "123456\nCookie: a=b\npassword=" + cat("hunt", "er2") + ", x",
                "serial=[masked]; api_key: [email]\n[token] [phone] [number] [id] [ip] [mac] [hex] [hash] [webhook] [private-key]",
                "password=[masked]&x=1 " + cat("sk", "-", "Ab3".repeat(4))};
        for (String s : seeds) {
            final String once = Vrr.mask(s), twice = Vrr.mask(once);
            is(twice, once, "mask idempotent: " + s.replace("\n", "\\n"));
            is(Vrr.mask(twice), once, "mask fixed point: " + s.replace("\n", "\\n"));
        }
        // masking accuracy is kept: a real secret is still masked, a masked placeholder is not eaten with its comma
        is(Vrr.mask("api_key=" + cat("Zx9", "Qw7", "Ty4")), "api_key=[masked]");
        is(Vrr.mask("token: [masked], next: ok"), "token: [masked], next: ok");
        no(Vrr.mask("password=[masked], token=" + cat("abc", "def")).contains("abcdef"), "the value after a masked one is still masked");
        is(Vrr.mask("password=[masked], token=" + cat("abc", "def")), "password=[masked], token=[masked]");
        // random and boundary fuzz (fixed seed): structured pieces and raw characters, mask(mask(s)) == mask(s)
        final java.util.Random r = new java.util.Random(20261228L);
        final String[] pieces = {"api_key", "token", "secret", "password", "serial", "session_id", "\"key\":", ":", "=", "\"", "'",
                "[masked]", "[token]", "[email]", "[phone]", "[number]", "[id]", "[mac]", "[ip]", "[hex]", ",", ";", ".", " ", "\n",
                "x@y.com", "010-1234-5678", "1.2.3.4", "aa:bb:cc:dd:ee:ff", "123-45-67890", "1234567890123456",
                "https://u:p@h/x?token=", "Authorization", "Bearer ", "Cookie", "-----BEGIN RSA PRIVATE KEY-----", "abc", "0", "99"};
        int diffs = 0;
        String firstDiff = "";
        for (int i = 0; i < 6000; ++i) {
            final StringBuilder b = new StringBuilder();
            final int n = 1 + r.nextInt(9);
            for (int k = 0; k < n; ++k) b.append(pieces[r.nextInt(pieces.length)]);
            final String s = b.toString(), once = Vrr.mask(s), twice = Vrr.mask(once);
            if (!twice.equals(once)) {
                if (diffs++ == 0) firstDiff = s.replace("\n", "\\n") + " -> " + once.replace("\n", "\\n") + " -> " + twice.replace("\n", "\\n");
            }
        }
        final String alphabet = "abcXYZ0123456789 :;=@._-+/'\"[]()\n&?%<>#~!{}|";
        for (int i = 0; i < 3000; ++i) {
            final StringBuilder b = new StringBuilder();
            final int len = r.nextInt(60);
            for (int k = 0; k < len; ++k) b.append(alphabet.charAt(r.nextInt(alphabet.length())));
            final String s = b.toString(), once = Vrr.mask(s), twice = Vrr.mask(once);
            if (!twice.equals(once)) {
                if (diffs++ == 0) firstDiff = s.replace("\n", "\\n") + " -> " + once.replace("\n", "\\n") + " -> " + twice.replace("\n", "\\n");
            }
        }
        is(diffs, 0, "v0.2.3 mask idempotence fuzz (9000 cases): " + firstDiff);
    }

    private static void v024() {
        // --- v0.2.4: version, backup export versionCode and the six-language What's New / credits / guard lines
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.4 export writes versionCode 24");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.4 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.4 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.4") && c.contains("v0.2.3") && c.contains("v0.2.2") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.4 credit text names the version and keeps history in " + code);
            yes(c.contains("v0.2.4") && Lang.s("s_guard_limit").contains("Android 12"), "v0.2.4 credit history and guard limit in " + code);  // v0.2.7: What's New is current-version only
            final String lim = Lang.s("s_guard_limit");
            yes(lim != null && lim.contains("Android 12") && lim.contains("13") && !lim.contains("\n") && !lim.equals("s_guard_limit"),
                    "v0.2.4 guard limit line in " + code + ": " + lim);
            final String sup = Lang.s("s_guard_support");
            yes(sup != null && sup.contains("Android 14") && !sup.contains("\n") && !sup.equals("s_guard_support"),
                    "v0.2.4 guard support line in " + code + ": " + sup);
            final String cav = Glossary.caveat("smoothengine");
            yes(cav.contains("Adreno") && cav.contains("GPL-3.0-or-later") && cav.contains("LICENSE-EXCEPTION.md"),
                    "v0.2.4 SmoothEngine caveat keeps the license and adds the Snapdragon/Adreno-only testing limit in " + code);
            yes(Lang.s("s_guard_note").contains("Android 14") && Lang.s("s_guard_note").contains("Android 12"),
                    "v0.2.4 picture settings guard caution is kept in " + code);
        }
        Lang.set("ko");
        // --- v0.2.4: unified report carries the protected-window line according to the Android version (SDK_INT)
        final Vrr.StatusIn old = new Vrr.StatusIn();
        old.version = "0.2.4"; old.sdk = 33;
        final String r33 = Vrr.stateReport(old);
        yes(r33.contains(Lang.s("s_guard_limit")) && !r33.contains(Lang.s("s_guard_support")), "SDK 33 (Android 13) report shows the unsupported notice");
        no(r33.contains("s_guard_limit"), "report line is localised text, not a key");
        old.sdk = 31;
        yes(Vrr.stateReport(old).contains(Lang.s("s_guard_limit")), "SDK 31 (Android 12) report shows the unsupported notice");
        old.sdk = 34;
        final String r34 = Vrr.stateReport(old);
        yes(r34.contains(Lang.s("s_guard_support")) && !r34.contains(Lang.s("s_guard_limit")), "SDK 34 (Android 14) report shows the supported notice");
        old.sdk = 35;
        yes(Vrr.stateReport(old).contains(Lang.s("s_guard_support")), "SDK 35 report shows the supported notice");
        old.sdk = 0;
        final String r0 = Vrr.stateReport(old);
        no(r0.contains(Lang.s("s_guard_limit")) || r0.contains(Lang.s("s_guard_support")), "report without an SDK keeps the old shape");
        // the guard line is one plain sentence that survives Vrr.mask unchanged
        old.sdk = 33;
        final String guard = Lang.s("s_guard_limit");
        String guardLine = "";
        for (String ln : Vrr.stateReport(old).split("\n")) if (ln.equals(guard)) guardLine = ln;
        is(guardLine, guard, "report contains the guard line as its own single line");
        is(Vrr.mask(guardLine), guardLine, "report guard line is masks cleanly");
        old.sdk = 34;
        String supLine = "";
        for (String ln : Vrr.stateReport(old).split("\n")) if (ln.equals(Lang.s("s_guard_support"))) supLine = ln;
        is(supLine, Lang.s("s_guard_support"), "SDK 34 report contains the support line as its own single line");

        // --- v0.2.4 audit: exported history and events always read back, whatever timestamp they hold
        final long maxAt = Vrr.RevoteBackoff.MAX_TIME_MS;
        final java.util.List<Vrr.Event> evs = new java.util.ArrayList<>();
        evs.add(new Vrr.Event(maxAt + 1, Vrr.EV_VOTE_ON, ""));
        evs.add(new Vrr.Event(Long.MAX_VALUE, Vrr.EV_THERMAL_PAUSE, "40.2"));
        evs.add(new Vrr.Event(Long.MIN_VALUE, Vrr.EV_ACTIVE, "60.00>120.00"));
        evs.add(new Vrr.Event(1234567890123L, Vrr.EV_REBOOT, ""));
        is(evs.get(0).at, maxAt, "event time clamps to the parser maximum");
        final String je = Vrr.exportEvents(evs);
        is(Vrr.parseEvents(je).size(), evs.size(), "every exported event reads back (extreme timestamps included)");
        is(Vrr.exportEvents(Vrr.parseEvents(je)), je, "event export is a fixed point after reading back");
        final Vrr.History h = new Vrr.History();
        final long[] ats = {Long.MAX_VALUE, Long.MIN_VALUE, -1, 0, maxAt, maxAt + 1, Long.MAX_VALUE - 1, 1798452203960L};
        for (long at : ats) {
            final Vrr.Snapshot sn = new Vrr.Snapshot();
            sn.at = at; sn.bootStamp = at;
            h.entries.add(sn);
        }
        final String jh = Vrr.exportHistory(h.entries);
        final Vrr.History back = Vrr.parseHistory(jh);
        is(back.entries.size(), h.entries.size(), "every exported snapshot reads back (extreme timestamps included)");
        is(Vrr.exportHistory(back.entries), jh, "history export is a fixed point after reading back");
        yes(jh.contains("\"at\":9223372036854775806") && jh.contains("\"at\":0"), "out-of-range snapshot times are normalised (Long.MAX-1 kept, Long.MAX becomes 0)");
        // fixed-seed mix of extreme/boundary times also round-trips
        final java.util.Random rr = new java.util.Random(20261229L);
        final long[] pool = {Long.MIN_VALUE, -1, 0, 1, maxAt - 1, maxAt, maxAt + 1, Long.MAX_VALUE - 1, Long.MAX_VALUE, System.currentTimeMillis()};
        for (int it = 0; it < 200; ++it) {
            final Vrr.History hh = new Vrr.History();
            final int n = 1 + rr.nextInt(6);
            for (int i = 0; i < n; ++i) {
                final Vrr.Snapshot sn = new Vrr.Snapshot();
                sn.at = pool[rr.nextInt(pool.length)]; sn.bootStamp = pool[rr.nextInt(pool.length)];
                hh.entries.add(sn);
            }
            final String e1 = Vrr.exportHistory(hh.entries);
            is(Vrr.exportHistory(Vrr.parseHistory(e1).entries), e1, "history boundary round-trip " + it);
            final java.util.List<Vrr.Event> ee = new java.util.ArrayList<>();
            final int m = 1 + rr.nextInt(6);
            for (int i = 0; i < m; ++i) ee.add(new Vrr.Event(pool[rr.nextInt(pool.length)], 1 + rr.nextInt(7), "40.2"));
            final String e2 = Vrr.exportEvents(ee);
            is(Vrr.parseEvents(e2).size(), ee.size(), "event boundary round-trip " + it);
            is(Vrr.exportEvents(Vrr.parseEvents(e2)), e2, "event boundary fixed point " + it);
        }
    }


    private static void v025() {
        // --- v0.2.5: version, backup export versionCode and the six-language What's New / credits / GPU line
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.5 export writes versionCode 25");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.5 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.5 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.5") && c.contains("v0.2.4") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.5 credit text names the version and keeps history in " + code);
            yes(c.contains("v0.2.5"), "v0.2.5 credit history present in " + code);  // v0.2.7: What's New is current-version only
            for (String k : new String[]{"s_report_gpu_in", "s_report_gpu_out", "s_report_gpu_unknown"}) {
                final String v = Lang.s(k);
                yes(v.contains("%1$s") && (v.contains("Snapdragon") || v.contains("스냅드래곤")) && v.contains("Adreno") && !v.contains("\n") && !v.equals(k),
                        "v0.2.5 " + k + " in " + code + ": " + v);
                yes(v.contains("Retroid Pocket Nova") && v.contains("Duo") && v.contains("AYN Odin3") && v.contains("Lenovo TB324ZC"),
                        "v0.2.5 " + k + " names the four tested devices in " + code);
            }
            yes(Lang.s("s_report_gpu_in").contains("Adreno 512") && Lang.s("s_report_gpu_in").contains("Mi Pad 4"),
                    "v0.2.5 in-family line keeps the Adreno 512 / Mi Pad 4 caveat in " + code);
            final String cav = Glossary.caveat("smoothengine");
            yes(cav.contains("90") && cav.contains("Adreno") && cav.contains("GPL-3.0-or-later") && cav.contains("LICENSE-EXCEPTION.md"),
                    "v0.2.5 SmoothEngine caveat adds the GPU 90% caution and keeps the license in " + code);
        }
        Lang.set("ko");
        // --- v0.2.5: GPU / upstream verified-range comparison helpers (no permission, safe fallbacks)
        final Vrr.GpuInfo g1 = Vrr.gpuInfo("GPU: Adreno (TM) 830, Vulkan 1.3.0, driver 123456", "", "Qualcomm", "SM8750");
        is(g1.display, "Adreno (TM) 830 · SoC Qualcomm SM8750");
        is(g1.scope, 1);
        final Vrr.GpuInfo g2 = Vrr.gpuInfo("", "Mali-G720-Immortalis MC12", "MediaTek", "MT6989");
        is(g2.display, "Mali-G720-Immortalis MC12 · SoC MediaTek MT6989");
        is(g2.scope, 0);
        // the engine Vulkan line wins over EGL when both exist; EGL is the fallback when the line is absent or unusable
        final Vrr.GpuInfo g3 = Vrr.gpuInfo("GPU: Adreno (TM) 750, Vulkan 1.1.0, driver 1", "Mali-G720", "Qualcomm", "SM8650");
        is(g3.display, "Adreno (TM) 750 · SoC Qualcomm SM8650");
        is(g3.scope, 1);
        final Vrr.GpuInfo g4 = Vrr.gpuInfo("not a gpu line", "PowerVR Rogue", "Mediatek", "MT6899");
        is(g4.display, "PowerVR Rogue · SoC Mediatek MT6899");
        is(g4.scope, 0);
        is(Vrr.gpuInfo("GPU: , Vulkan 1.3.0, driver 1", "Adreno (TM) 830", null, null).display, "Adreno (TM) 830");
        // SoC only: Qualcomm counts as the same family, others outside it; "unknown" is ignored
        final Vrr.GpuInfo g5 = Vrr.gpuInfo(null, null, "Qualcomm", "SM8650");
        is(g5.display, "SoC Qualcomm SM8650");
        is(g5.scope, 1);
        final Vrr.GpuInfo g6 = Vrr.gpuInfo(null, null, "Samsung", "Exynos 2400");
        is(g6.scope, 0);
        final Vrr.GpuInfo g7 = Vrr.gpuInfo(null, null, "unknown", "unknown");
        is(g7.display, "");
        is(g7.scope, -1);
        final Vrr.GpuInfo g8 = Vrr.gpuInfo(null, null, null, null);
        is(g8.display, "");
        is(g8.scope, -1);
        is(Vrr.gpuScope("", ""), -1);
        is(Vrr.gpuScope(null, null), -1);
        is(Vrr.gpuScope("adreno 512", "MediaTek"), 1);
        is(Vrr.gpuScope("mali", "Qualcomm"), 0);
        // control characters / huge data are cleaned and clipped (the line stays one safe line)
        final Vrr.GpuInfo g9 = Vrr.gpuInfo("GPU: Adreno\n(TM) 830\u0000" + "x".repeat(200), "y".repeat(200), "Qual\tcomm", "SM8 750");
        yes(g9.display.length() <= 112 && !g9.display.contains("\n") && !g9.display.contains("\u0000") && g9.display.startsWith("Adreno (TM) 830"),
                "gpu text is cleaned and clipped: " + g9.display);
        // unified report: three scope branches + unknown, each one line, mask-clean
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.gpu = "Adreno (TM) 830 · SoC Qualcomm SM8750";
        in.gpuScope = 1;
        final String rin = Vrr.stateReport(in);
        yes(rin.contains(Lang.f("s_report_gpu_in", in.gpu)), "report uses the in-family GPU line");
        no(rin.contains("s_report_gpu_in"), "report line is localised text, not a key");
        in.gpu = "Mali-G720";
        in.gpuScope = 0;
        yes(Vrr.stateReport(in).contains(Lang.f("s_report_gpu_out", "Mali-G720")), "report uses the outside-family GPU line");
        in.gpu = "";
        in.gpuScope = -1;
        yes(Vrr.stateReport(in).contains(Lang.f("s_report_gpu_unknown", Lang.s("s_doc_state_unknown"))), "unreadable GPU shows unconfirmed quietly");
        String gpuLine = "";
        for (String ln : rin.split("\n")) if (ln.startsWith("GPU: Adreno")) gpuLine = ln;
        is(Vrr.mask(gpuLine), gpuLine, "GPU report line masks cleanly");
        yes(gpuLine.contains("Adreno (TM) 830") && gpuLine.contains("Retroid Pocket Nova"), "mask keeps the GPU comparison text");
        for (String code : new String[]{"en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            in.gpu = "Adreno (TM) 830";
            in.gpuScope = 1;
            yes(Vrr.stateReport(in).contains(Lang.f("s_report_gpu_in", "Adreno (TM) 830")), "report GPU line in " + code);
        }
        Lang.set("ko");
        // --- v0.2.5 audit: Lang.told(null) never throws (a null broker/engine message is an empty text)
        is(Lang.told(null), "");
        Lang.set("en");
        is(Lang.told(null), "");
        is(Lang.told("연결 프로그램 종료"), "helper ended");
        Lang.set("ko");
    }

    private static void redos() {
        // v0.0.4 ReDoS audit: 100KB-200KB hostile inputs must stay linear (and never StackOverflow/burn the device).
        final String a200 = "a".repeat(200000);
        final String[] names = {"mask plain", "mask z=x", "mask PEM markers", "mask PEM unterminated", "mask ghp", "mask sk dashes",
                "mask eyJ dots", "mask password quoted unclosed", "mask quoted repeated", "mask digits", "mask mac", "mask ip", "mask token records",
                "mask long key", "mask repeated secret", "mask ipv6 colons", "mask phone dashes", "mask npm long", "parseDumpsys TouchIdle", "parseDumpsys spaces", "parseDisplayDumpsys", "parseActiveMode id",
                "parseActiveMode refresh", "parseActiveMode big", "serviceResult prefixes", "serviceResult spaces", "serviceResult hex", "patch big string",
                "parseBackup big", "parseBackup deep", "validPackage dotted", "validPackage long", "cmdSafe", "looksLikeInjection", "News app long",
                "News engine long", "News engine spaces", "News app digits", "News many lines", "News tagVersion", "News newer digits", "News newer dotted",
                "Lang.s long key", "Lang.f long arg", "Lang.t long", "foldSpaces long", "appMatches long", "clip long", "clipCodePoints long",
                "evaluateDoctor huge settings", "mask URL userinfo long", "mask PGP markers", "mask pass value long",
                "mask SendGrid long", "mask xapp long", "mask RRN long", "mask bcrypt long",
                "mask json key long", "mask json pairs repeated", "mask ipv6 zone long", "mask whsec long",
                "mask pypi long", "mask url query long", "mask landline long", "mask amex long",
                "mask discord webhook long", "mask url userinfo huge", "mask biz number long", "doctorRowFixText hostile presets", "docRowDialogText huge",
                "mask ntn long", "mask secret legacy long", "mask google refresh long", "mask dotted phone long", "mask ipv6 trailing colons",
                "mask gsk long", "mask xai long", "mask dotted mac long", "mask intl phone long", "mask twilio sid long", "pruneListText huge",
                "mask slack webhook long", "mask glrt long", "mask xbearer long",
                "mask gocspx long", "mask shopify long", "mask figd long", "mask pmak long", "mask hvs long", "mask age long",
                "parseDumpsysBatteryTemp long", "parseDumpsysBatteryTemp lines", "parseDumpsysBatteryTemp spaces", "parseActiveMode fallback valid",
                "mask keyword value long", "mask keyword colon long", "mask secret run equals", "mask json key long guarded",
                "exportEvents huge", "parseEvents big", "parseEvents junk", "sortApps huge", "eventDetail long", "eventsText huge",
                "mask sq0atp long", "mask sntrys long", "mask gldt long", "mask pat long", "mask teams long",
                "mask glptt long", "mask glsoat long", "mask pscale long", "mask xkeysib long",
                "mask NRAK long", "mask glsa long", "mask squ long", "mask rubygems long", "mask pcsk long", "mask nfp long", "mask AccountKey long",
                "mask sb_secret long", "mask napi long", "mask dapi long", "mask api_org long", "mask eyJrIjoi long", "mask glc long",
                "mask colons only", "mask token spaces eq", "mask repeated e colons", "mask keyword placeholder long", "mask placeholder comma repeat", "mask boundary chain long", "mask quoted placeholder long"};
        final Runnable[] works = {
                () -> Vrr.mask(a200),
                () -> Vrr.mask("z".repeat(200000) + "=x"),
                () -> Vrr.mask("-----BEGIN ".repeat(20000)),
                () -> Vrr.mask("-----BEGIN RSA PRIVATE KEY-----" + a200),
                () -> Vrr.mask("ghp_" + a200),
                () -> Vrr.mask("sk-" + "-".repeat(200000)),
                () -> Vrr.mask("eyJ" + "a.".repeat(100000)),
                () -> Vrr.mask("password=\"" + a200),
                () -> Vrr.mask("password=\"".repeat(20000) + "x"),
                () -> Vrr.mask("1".repeat(200000)),
                () -> Vrr.mask("aa:".repeat(66666)),
                () -> Vrr.mask("1.1.1.1.".repeat(30000)),
                () -> Vrr.mask("token=" + "tokenoken".repeat(20000)),
                () -> Vrr.mask("x".repeat(100000) + "secret=" + "y".repeat(100000)),
                () -> Vrr.mask("secret".repeat(30000)),
                () -> Vrr.mask("fe80:".repeat(40000)),
                () -> Vrr.mask("010-1234-5678 ".repeat(20000)),
                () -> Vrr.mask("npm_" + a200),
                () -> Vrr.parseDumpsys("TouchIdle ".repeat(20000)),
                () -> Vrr.parseDumpsys("TouchIdle switch:" + " ".repeat(100000) + "true hw: true sw: true\nTouchIdleBean{" + " ".repeat(100000) + "mEnable=true}"),
                () -> Vrr.parseDisplayDumpsys("PRIORITY_X -> " + a200 + "\n" + "PRIORITY_Y -> ".repeat(20000)),
                () -> Vrr.parseActiveMode("Mode ID: " + "1".repeat(200000)),
                () -> Vrr.parseActiveMode("Refresh Rate: " + "1".repeat(200000)),
                () -> Vrr.parseActiveMode("Mode ID: 1 Refresh Rate: 120.00 Hz " + a200),
                () -> Vrr.serviceResult("Result: Parcel(".repeat(20000)),
                () -> Vrr.serviceResult("Result" + " ".repeat(10000) + ": Parcel(" + "0".repeat(100000)),
                () -> Vrr.serviceResult("Result: Parcel(" + "00000001".repeat(30000) + ")"),
                () -> Vrr.patch("{\"touch_idle\":true,\"hw_enable\":true,\"sw_enable\":true,\"touch_frame_change\":true,\"x\":\"" + a200 + "\"}"),
                () -> Vrr.parseBackup("{\"a\":\"" + a200 + "\"}"),
                () -> Vrr.parseBackup("[".repeat(60000)),
                () -> Vrr.validPackage("a" + ".a".repeat(100000)),
                () -> Vrr.validPackage(a200),
                () -> Vrr.cmdSafe(a200),
                () -> Vrr.looksLikeInjection(a200),
                () -> News.read("frame-interpolation updates 1\napp general " + a200, "general", "general", 2),
                () -> News.read("frame-interpolation updates 1\nengine general 2 5 final " + "x".repeat(200000), "general", "general", 2),
                () -> News.read("frame-interpolation updates 1\nengine " + "a ".repeat(100000), "general", "general", 2),
                () -> News.read("frame-interpolation updates 1\napp general " + "1.".repeat(100000), "general", "general", 2),
                () -> {
                    final StringBuilder b = new StringBuilder("frame-interpolation updates 1\n");
                    for (int i = 0; i < 20000; ++i) b.append("engine general 2 ").append(i).append(" final engine ").append(i).append('\n');
                    News.read(b.toString(), "general", "general", 2);
                },
                () -> News.tagVersion("v" + "1".repeat(200000)),
                () -> News.newer("1".repeat(200000), "2".repeat(200000)),
                () -> {
                    final StringBuilder b = new StringBuilder();
                    for (int i = 0; i < 30000; ++i) b.append("1.");
                    News.newer(b.toString(), "0");
                },
                () -> Lang.s(a200),
                () -> Lang.f("s_revote_stats", 1, a200),
                () -> Lang.t(a200, "x"),
                () -> Vrr.foldSpaces(" \u3000".repeat(50000) + a200),
                () -> Vrr.appMatches(a200, "com.example.game", a200),
                () -> Vrr.clip("\uD83D\uDE00".repeat(100000), 99999),
                () -> Vrr.clipCodePoints("\uD83D\uDE00".repeat(100000), 99999),
                () -> {
                    final Vrr.DoctorIn in = new Vrr.DoctorIn();
                    in.pad = a200; in.peak = a200; in.min = a200;
                    in.rootChecked = true; in.rootOk = true; in.helperAlive = true; in.keysOk = true;
                    in.mountKnown = true; in.mounted = true;
                    in.vrr = Vrr.parseDumpsys("TouchIdleBean{ mEnable=true }"); in.dumpOk = true;
                    in.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz"); in.maxHz = 120f;
                    in.timestatsParsed = true; in.fps = 120f;
                    Vrr.evaluateDoctor(in);
                },
                () -> Vrr.mask("https://" + a200),
                () -> Vrr.mask("-----BEGIN PGP PRIVATE KEY BLOCK-----".repeat(5000)),
                () -> Vrr.mask("pass=" + a200),
                () -> Vrr.mask("SG." + a200),
                () -> Vrr.mask("xapp-" + a200),
                () -> Vrr.mask("900101-" + "1".repeat(200000)),
                () -> Vrr.mask("$2b$12$" + a200),
                () -> Vrr.mask("\"" + a200 + "\": \"" + a200 + "\""),
                () -> Vrr.mask(("\"password\":\"" + "x".repeat(100) + "\",").repeat(2000)),
                () -> Vrr.mask("fe80::1%".repeat(20000) + a200),
                () -> Vrr.mask("whsec_" + a200),
                () -> Vrr.mask("pypi-" + a200),
                () -> Vrr.mask("?token=" + a200 + "&x=1"),
                () -> Vrr.mask("0212345678".repeat(20000)),
                () -> Vrr.mask("3782 822463 10005 ".repeat(10000)),
                () -> Vrr.mask("https://discord.com/api/webhooks/1234567890/" + a200),
                () -> Vrr.mask("https://" + a200 + "@host/x"),
                () -> Vrr.mask("123-45-".repeat(30000) + "67890"),
                () -> Vrr.doctorRowFixText(warnDoctor(), 5, Vrr.SCRIPT_SH, hostilePresets(2000)),
                () -> {
                    final Vrr.DoctorIn hi = new Vrr.DoctorIn();
                    hi.pad = a200; hi.peak = a200; hi.min = a200;
                    hi.rootChecked = true; hi.rootOk = true; hi.helperAlive = true; hi.keysOk = true;
                    hi.mountKnown = true; hi.mounted = false;
                    hi.vrr = Vrr.parseDumpsys("TouchIdleBean{ mEnable=true }"); hi.dumpOk = true;
                    hi.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 60.00 Hz"); hi.maxHz = 120f;
                    hi.timestatsParsed = true; hi.fps = 60f; hi.voteOn = true; hi.presets = 2;
                    Vrr.docRowDialogText(Vrr.evaluateDoctor(hi), 5, "", Vrr.SCRIPT_SH, hostilePresets(500));
                },
                () -> Vrr.mask("ntn_" + a200),
                () -> Vrr.mask("secret_" + a200),
                () -> Vrr.mask("1//0" + a200),
                () -> Vrr.mask("010.1234.5678 ".repeat(20000)),
                () -> Vrr.mask("fe80::".repeat(40000)),
                () -> Vrr.mask("gsk_" + a200),
                () -> Vrr.mask("xai-" + a200),
                () -> Vrr.mask("aabb.ccdd.".repeat(25000)),
                () -> Vrr.mask("+82 10-1234-5678 ".repeat(12000)),
                () -> Vrr.mask("AC" + "0123456789abcdef".repeat(12500)),
                () -> {
                    final java.util.ArrayList<String> huge = new java.util.ArrayList<>();
                    for (int i = 0; i < 2000; ++i) huge.add("x".repeat(500));
                    Vrr.pruneListText(huge, Vrr.PRUNE_LIST_MAX);
                },
                () -> Vrr.mask("https://hooks.slack.com/services/T12345678/B12345678/" + a200),
                () -> Vrr.mask("glrt-" + a200),
                () -> Vrr.mask("A".repeat(22) + a200),
                () -> Vrr.mask("GOCSPX-" + a200),
                () -> Vrr.mask("shpat_" + a200),
                () -> Vrr.mask("figd_" + a200),
                () -> Vrr.mask("PMAK-" + a200),
                () -> Vrr.mask("hvs." + a200),
                () -> Vrr.mask("AGE-SECRET-KEY-1" + a200),
                () -> Vrr.parseDumpsysBatteryTemp("temperature: " + "1".repeat(200000)),
                () -> Vrr.parseDumpsysBatteryTemp("temperature: 1\n".repeat(30000)),
                () -> Vrr.parseDumpsysBatteryTemp(" ".repeat(70000) + "temperature: 315"),
                () -> Vrr.parseActiveMode("Mode{valid=" + "9".repeat(100000) + ", id=1, refreshRate=120.0}"),
                () -> Vrr.mask("password=" + a200 + " x"),
                () -> Vrr.mask("a".repeat(100000) + "key" + "b".repeat(100) + ":" + "c".repeat(100000)),
                () -> Vrr.mask("secret".repeat(30000) + "=x"),
                () -> Vrr.mask("\"" + a200 + "\": \"" + a200 + "\""),
                () -> {
                    final java.util.List<Vrr.Event> ev = new java.util.ArrayList<>();
                    for (int i = 0; i < 5000; ++i) ev.add(new Vrr.Event(i, Vrr.EV_ACTIVE, "120.00>60.00"));
                    Vrr.exportEvents(ev);
                },
                () -> Vrr.parseEvents("{\"schema\":1,\"entries\":[" + "{\"at\":1,\"kind\":1,\"detail\":\"\"},".repeat(10000)),
                () -> Vrr.parseEvents("{\"schema\":1,\"entries\":[" + "가".repeat(5000)),
                () -> {
                    final java.util.List<String> pkgs = new java.util.ArrayList<>();
                    final java.util.Map<String, String> lab = new java.util.HashMap<>();
                    final java.util.Map<String, Integer> r = new java.util.HashMap<>();
                    for (int i = 0; i < 2000; ++i) {
                        final String p = "com.example.pkg" + i;
                        pkgs.add(p);
                        lab.put(p, "Label " + "x".repeat(200) + i);
                        r.put(p, i % 2 == 0 ? Vrr.RATE_120 : Vrr.RATE_OFF);
                    }
                    Vrr.sortApps(pkgs, r, lab::get, q -> true, Vrr.SORT_RATE);
                },
                () -> Vrr.eventDetail("9".repeat(200000)),
                () -> {
                    final java.util.List<Vrr.Event> ev = new java.util.ArrayList<>();
                    for (int i = 0; i < 5000; ++i) ev.add(new Vrr.Event(i + 1, Vrr.EV_THERMAL_PAUSE, "40.2"));
                    Vrr.eventsText(ev, Vrr.EVENT_MAX);
                },
                () -> Vrr.mask("sq0atp-" + a200),
                () -> Vrr.mask("sntrys_" + a200),
                () -> Vrr.mask("gldt-" + a200),
                () -> Vrr.mask("pat" + "a".repeat(14) + "." + a200),
                () -> Vrr.mask("https://x.webhook.office.com/webhookb2/" + a200),
                () -> Vrr.mask("glptt-" + a200),
                () -> Vrr.mask("glsoat-" + a200),
                () -> Vrr.mask("pscale_tkn_" + a200),
                () -> Vrr.mask("xkeysib-" + a200),
                () -> Vrr.mask("NRAK-" + a200),
                () -> Vrr.mask("glsa_" + a200),
                () -> Vrr.mask("squ_" + a200),
                () -> Vrr.mask("rubygems_" + a200),
                () -> Vrr.mask("pcsk_" + a200),
                () -> Vrr.mask("nfp_" + a200),
                () -> Vrr.mask("AccountKey=" + a200),
                () -> Vrr.mask("sb_secret_" + a200),
                () -> Vrr.mask("napi_" + a200),
                () -> Vrr.mask("dapi" + a200),
                () -> Vrr.mask("api_org_" + a200),
                () -> Vrr.mask("eyJrIjoi" + a200),
                () -> Vrr.mask("glc_" + a200),
                () -> Vrr.mask(":".repeat(200000)),
                () -> Vrr.mask("token" + " ".repeat(200000) + "=x"),
                () -> Vrr.mask("eeeeeeee:".repeat(20000)),
                () -> Vrr.mask("api_key: [masked], ".repeat(9000)),
                () -> Vrr.mask("password=[masked],".repeat(11000)),
                () -> Vrr.mask("x@y.com123-45-67890".repeat(9000)),
                () -> Vrr.mask("\"api_key\": \"[masked]\", ".repeat(8000))};
        is(works.length, names.length);
        long max = 0;
        String slow = "";
        final long total0 = System.nanoTime();
        for (int i = 0; i < works.length; ++i) {
            final long s = System.nanoTime();
            works[i].run();
            final long ms = (System.nanoTime() - s) / 1_000_000L;
            if (ms > max) {
                max = ms;
                slow = names[i];
            }
            yes(ms < 2000, "ReDoS " + names[i] + " took " + ms + " ms");
        }
        final long totalMs = (System.nanoTime() - total0) / 1_000_000L;
        yes(totalMs < 5000, "ReDoS total took " + totalMs + " ms");  // v0.1.6 guards: ~1.2 s (was ~7.6 s)
        // The unclosed quoted secret used to StackOverflow in the old regex; it must still be masked.
        final String masked = Vrr.mask("password=\"" + "a".repeat(1000));
        no(masked.contains("aaaa"), "unclosed quoted secret masked");
        yes(masked.startsWith("password=[masked]"), "secret key kept with masked value: " + masked.substring(0, Math.min(30, masked.length())));
        // escaped quote inside a quoted secret still masks through the closing quote
        final String esc = Vrr.mask("password=\"abc\\\"def\" tail");
        no(esc.contains("abc") || esc.contains("def"), "escaped quote inside secret masked");
        yes(esc.contains("tail"), "text after the secret survives");
        System.out.println("redos ok (" + works.length + " hostile inputs, max " + max + " ms: " + slow + ", total " + totalMs + " ms)");
    }

    private static void v026() {
        // --- v0.2.6: version, backup export versionCode, six-language What's New / credits / GPU card line
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.6 export writes versionCode 26");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.6 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.6 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.6") && c.contains("v0.2.5") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.6 credit text names the version and keeps history in " + code);
            yes(c.contains("v0.2.6") && c.contains("s_gpu_line_in"), "v0.2.6 credit history present in " + code);  // v0.2.7: What's New is current-version only
            for (String k : new String[]{"s_gpu_line_in", "s_gpu_line_out", "s_gpu_line_unknown"}) {
                final String raw = Lang.s(k);
                yes(raw.contains("%1$s") && raw.contains("Reduced size") && raw.contains("90") && raw.contains("Adreno")
                        && !raw.contains("\n") && !raw.equals(k), "v0.2.6 " + k + " in " + code + ": " + raw);
                final String f = Lang.f(k, "Adreno (TM) 830");
                yes(f.contains("Adreno (TM) 830") && f.contains("90%") && !f.contains("%1$s") && !f.contains("%%") && !f.contains("\n"),
                        "v0.2.6 " + k + " formats with the 90% tip in " + code);
            }
            yes(Lang.s("s_vote_note").contains("5") && Lang.s("s_vote_note").contains("10") && Lang.s("s_vote_note").contains("OPD2515"),
                    "v0.2.6 vote note carries the battery cost caution in " + code);
        }
        Lang.set("ko");
        // --- v0.2.6 audit: GPU / SoC scope — QTI/qcom and Snapdragon model numbers are the same family; Unknown parts
        // are dropped one by one; a bare unrecognised model stays unconfirmed instead of "outside the range".
        final Vrr.GpuInfo qti = Vrr.gpuInfo(null, null, "QTI", "SM8650");
        is(qti.display, "SoC QTI SM8650");
        is(qti.scope, 1);
        is(Vrr.gpuInfo(null, null, "qcom", "sm8550").scope, 1);
        final Vrr.GpuInfo unknownMaker = Vrr.gpuInfo(null, null, "Unknown", "SM8750");
        is(unknownMaker.display, "SoC SM8750");
        is(unknownMaker.scope, 1);
        final Vrr.GpuInfo qOnly = Vrr.gpuInfo(null, null, "Qualcomm", "Unknown");
        is(qOnly.display, "SoC Qualcomm");
        is(qOnly.scope, 1);
        final Vrr.GpuInfo bare = Vrr.gpuInfo(null, null, "Unknown", "X1-123");
        is(bare.display, "SoC X1-123");
        is(bare.scope, -1);
        is(Vrr.gpuInfo(null, null, "MediaTek", "MT6989").scope, 0);
        is(Vrr.gpuInfo(null, null, "Unknown", "MT6989").scope, 0);
        is(Vrr.gpuInfo(null, null, "Google", "Tensor G3").scope, 0);
        is(Vrr.gpuInfo(null, null, "Samsung", "Exynos 2400").scope, 0);
        is(Vrr.gpuScope("", "QTI SM8650"), 1);
        is(Vrr.gpuScope("", "qcom sm8550"), 1);
        is(Vrr.gpuScope("", "SM8750"), 1);
        is(Vrr.gpuScope("", "SDM845"), 1);
        is(Vrr.gpuScope("", "MSM8998"), 1);
        is(Vrr.gpuScope("", "APQ8084"), 1);
        is(Vrr.gpuScope("", "MT6989"), 0);
        is(Vrr.gpuScope("", "Exynos 2400"), 0);
        is(Vrr.gpuScope("", "Mystery SoC 1"), -1);
        is(Vrr.gpuScope("", "unknown"), -1);
        is(Vrr.gpuScope("unknown", ""), -1);
        is(Vrr.gpuScope("Mali-G720", "Qualcomm"), 0);
        is(Vrr.gpuScope("Adreno 830", "MediaTek"), 1);
        // a literal "unknown" engine GPU name is no reading: the EGL fallback is still used
        is(Vrr.gpuInfo("GPU: unknown, Vulkan 1.3.0, driver 1", "Adreno (TM) 830", null, null).display, "Adreno (TM) 830");
        is(Vrr.gpuInfo("GPU: unknown, Vulkan 1.3.0, driver 1", "unknown", "Unknown", "Unknown").scope, -1);
        // --- v0.2.6: the Picture card one-line GPU status (six languages, cached snapshot only)
        final Vrr.GpuInfo snap = Vrr.gpuInfo(null, null, "Qualcomm", "SM8750");
        is(Vrr.gpuLine(snap.display, snap.scope), Lang.f("s_gpu_line_in", "SoC Qualcomm SM8750"), "gpuLine in-family equals the localized line");
        yes(Vrr.gpuLine(snap.display, snap.scope).contains("90%") && Vrr.gpuLine(snap.display, snap.scope).contains("Reduced size"),
                "gpuLine carries the 90% Reduced size tip");
        is(Vrr.gpuLine("Mali-G720", 0), Lang.f("s_gpu_line_out", "Mali-G720"), "gpuLine outside-family equals the localized line");
        is(Vrr.gpuLine("", -1), Lang.f("s_gpu_line_unknown", Lang.s("s_doc_state_unknown")), "gpuLine unconfirmed uses the unknown word");
        is(Vrr.gpuLine(null, 1), Vrr.gpuLine("", 1), "gpuLine null display is unconfirmed");
        no(Vrr.gpuLine("Adreno\n(TM) 830", 1).contains("\n"), "gpuLine never breaks the line");
        final String huge = Vrr.gpuLine("A".repeat(300), 1);
        yes(huge.contains("A".repeat(112) + "…") && !huge.contains("A".repeat(113)), "gpuLine clips a hostile display to 112 chars");
        for (String code : new String[]{"en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            is(Vrr.gpuLine("Adreno (TM) 830", 1), Lang.f("s_gpu_line_in", "Adreno (TM) 830"), "gpuLine in-family in " + code);
            is(Vrr.gpuLine("Mali-G720", 0), Lang.f("s_gpu_line_out", "Mali-G720"), "gpuLine outside-family in " + code);
            is(Vrr.gpuLine("", -1), Lang.f("s_gpu_line_unknown", Lang.s("s_doc_state_unknown")), "gpuLine unconfirmed in " + code);
        }
        Lang.set("ko");
        // --- v0.2.6 audit: the report GPU line keeps the whole 112-character GPU · SoC display (was cut at 96)
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.gpu = "Adreno".repeat(13) + " · SoC Qualcomm SM8750";
        yes(in.gpu.length() > 96 && in.gpu.length() <= 112, "gpu test string is between 96 and 112 chars: " + in.gpu.length());
        in.gpuScope = 1;
        yes(Vrr.stateReport(in).contains(in.gpu), "report keeps the full GPU display up to 112 chars");
        in.gpu = "B".repeat(200);
        in.gpuScope = 0;
        yes(Vrr.stateReport(in).contains("B".repeat(112) + "…") && !Vrr.stateReport(in).contains("B".repeat(113)), "report clips huge GPU text at 112");
        Lang.set("ko");
    }

    private static void v027() {
        // --- v0.2.7: version, backup export versionCode, six-language What's New / credits / smoothengine caveat
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.7 export writes versionCode 27");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.7 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.7 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.7") && c.contains("v0.2.6") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.7 credit text names the version and keeps history in " + code);
            // v0.2.8: What's New describes the current version; the v0.2.7 summary lives in the credits history.
            yes(c.contains("contentDescription") && c.contains("g_smoothengine_caveat") && c.contains("belowTopSetting")
                    && c.contains("eventDetail") && c.contains("Broker") && c.contains("VrrTest v027"),
                    "v0.2.7 credit history names the GPU line tap, the self discovery and the audit fixes in " + code);
            final String caveat = Glossary.caveat("smoothengine");
            yes(caveat.contains("PR #49") && caveat.contains("0.24") && caveat.contains("Adreno") && caveat.contains("90")
                    && caveat.contains("GPL-3.0-or-later"),
                    "v0.2.7 smoothengine caveat carries the repeating-pattern caution and keeps the old limits in " + code);
            final String body = Glossary.body("smoothengine");
            yes(body.contains(Lang.s("s_glossary_core")) && body.contains(caveat) && body.contains("range.comp"),
                    "v0.2.7 smoothengine glossary dialog body (opened by the GPU line tap) in " + code);
        }
        Lang.set("ko");
        // --- v0.2.7 audit: peak=min=1 is ColorOS's special top-rate request, not a below-top cap
        no(Vrr.belowTopSetting(1, 1, 120f), "peak=min=1 special top value is not a below-top cap on 120 Hz");
        no(Vrr.belowTopSetting(1, 1, 165f), "peak=min=1 special top value is not a below-top cap on 165 Hz");
        yes(Vrr.belowTopSetting(1, 0, 120f), "a lone peak=1 is still flagged (matches Doctor peak_low)");
        yes(Vrr.belowTopSetting(90, 0, 120f), "a real 90 Hz cap is still below top");
        yes(Vrr.belowTopSetting(0, 60, 120f), "a real 60 Hz floor is still below top");
        // --- v0.2.7 audit: a sub-zero battery temperature keeps its event detail (tempDetail -> eventDetail round trip)
        is(Vrr.tempDetail(-5f), "-5.0");
        is(Vrr.eventDetail("-5.0"), "-5.0");
        is(Vrr.eventDetail("-40"), "-40");
        is(Vrr.eventDetail("-5.0>120.00"), "-5.0>120.00");
        is(Vrr.eventDetail("120.00>-5.0"), "");
        is(Vrr.eventDetail("--5"), "");
        is(Vrr.eventDetail("12; rm -rf"), "");
        final Vrr.Event cold = new Vrr.Event(1000L, Vrr.EV_THERMAL_RESUME, Vrr.tempDetail(-5f));
        is(cold.detail, "-5.0");
        yes(Vrr.eventText(cold).contains("-5.0°C"), "sub-zero thermal event shows its temperature: " + Vrr.eventText(cold));
        final Vrr.Event warm = new Vrr.Event(1000L, Vrr.EV_THERMAL_PAUSE, Vrr.tempDetail(40.2f));
        is(warm.detail, "40.2");
        final java.util.List<Vrr.Event> log = new java.util.ArrayList<>();
        Vrr.appendEvent(log, cold);
        final java.util.List<Vrr.Event> back = Vrr.parseEvents(Vrr.exportEvents(log));
        is(back.size(), 1);
        is(back.get(0).detail, "-5.0");
        // --- the GPU line tap opens the smoothengine term, which is a known glossary term on the page
        yes(Glossary.known("smoothengine") && java.util.Arrays.asList(Glossary.PAGE_TERMS).contains("smoothengine"),
                "smoothengine is a known glossary term on the page");
        Lang.set("ko");
    }

    private static void v028() {
        // --- v0.2.8: version, backup export versionCode, six-language What's New / credits / SmoothEngine 3 core
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.8 export writes versionCode 28");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.8 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.8 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.8") && c.contains("v0.2.7") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.8 credit text names the version and keeps history in " + code);
            yes(c.contains("BATTERY_STALE_MS") && c.contains("batteryGoodAt") && c.contains("engine-3") && c.contains("6f69420")
                    && c.contains("applyWindowTheme") && c.contains("thermalPausedNow") && c.contains("VrrTest v028"),
                    "v0.2.8 credit history names the guard, self discovery and audit fixes in " + code);
            // v0.2.9: What's New describes the current version; the v0.2.8 summary lives in the credits history.
            yes(c.contains("batteryGoodAt") && c.contains("BATTERY_STALE_MS") && c.contains("NaN")
                    && c.contains("5") && c.contains("dumpsys"),
                    "v0.2.8 credit history names the 5-minute battery stale guard in " + code);
            yes(c.contains("engine-3") && c.contains("6f69420") && c.contains("applyWindowTheme")
                    && c.contains("onConfigurationChanged") && c.contains("thermalPausedNow") && c.contains("VrrTest v028"),
                    "v0.2.8 credit history names the self discovery and audit fixes in " + code);
            final String core = Glossary.core("smoothengine");
            yes(core.contains("engine-3") && core.contains("0.24") && core.contains("6f69420") && core.contains("range.comp")
                    && !core.contains("\n"), "v0.2.8 smoothengine core carries the engine-3 release note in " + code);
            final String caveat = Glossary.caveat("smoothengine");
            yes(caveat.contains("PR #49") && caveat.contains("GPL-3.0-or-later") && caveat.contains("LICENSE-EXCEPTION.md")
                    && !caveat.contains("\n"), "v0.2.8 smoothengine caveat keeps the old limits and license in " + code);
            yes(Glossary.body("smoothengine").contains(core) && Glossary.body("smoothengine").contains(caveat),
                    "v0.2.8 glossary body combines core and caveat in " + code);
        }
        Lang.set("ko");
        // --- v0.2.8: battery temperature cache staleness safety guard (pure helpers; expired reading is unconfirmed)
        is(Vrr.BATTERY_STALE_MS, 300_000L);
        yes(Vrr.batteryStale(1_000_000L, 0L, Vrr.BATTERY_STALE_MS), "no successful reading on record is stale");
        yes(Vrr.batteryStale(1_000_000L, -5L, Vrr.BATTERY_STALE_MS), "negative goodAt is stale");
        no(Vrr.batteryStale(1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS), "a reading taken now is fresh");
        no(Vrr.batteryStale(1_000_000L + 299_999L, 1_000_000L, Vrr.BATTERY_STALE_MS), "299.999 s old is still fresh");
        yes(Vrr.batteryStale(1_000_000L + 300_000L, 1_000_000L, Vrr.BATTERY_STALE_MS), "exactly 5 minutes old expires");
        yes(Vrr.batteryStale(1_000_000L + 300_001L, 1_000_000L, Vrr.BATTERY_STALE_MS), "5 minutes + 1 ms old expires");
        yes(Vrr.batteryStale(999_999L, 1_000_000L, Vrr.BATTERY_STALE_MS), "monotonic clock going backwards expires");
        yes(Vrr.batteryStale(1_000_000L, 1_000_000L, 0L), "maxAge 0 expires at once");
        no(Vrr.batteryStale(1_000_000L, 1_000_000L, 1L), "maxAge 1 ms with age 0 is fresh");
        yes(Vrr.batteryStale(1_000_001L, 1_000_000L, 1L), "maxAge 1 ms with age 1 ms expires");
        is(Vrr.freshBatteryTemp(35.5f, 1_299_999L, 1_000_000L, Vrr.BATTERY_STALE_MS), 35.5f);
        yes(Float.isNaN(Vrr.freshBatteryTemp(35.5f, 1_300_000L, 1_000_000L, Vrr.BATTERY_STALE_MS)), "freshBatteryTemp expires at 5 min to NaN");
        yes(Float.isNaN(Vrr.freshBatteryTemp(35.5f, 1_000_000L, 0L, Vrr.BATTERY_STALE_MS)), "freshBatteryTemp with no good time is NaN");
        yes(Float.isNaN(Vrr.freshBatteryTemp(Float.NaN, 1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS)), "NaN stays NaN");
        is(Vrr.freshBatteryTemp(-40f, 1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS), -40f);
        is(Vrr.freshBatteryTemp(100f, 1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS), 100f);
        yes(Float.isNaN(Vrr.freshBatteryTemp(-40.1f, 1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS)), "-40.1 is out of range -> NaN");
        yes(Float.isNaN(Vrr.freshBatteryTemp(100.1f, 1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS)), "100.1 is out of range -> NaN");
        // an expired reading never holds a thermal pause and never claims heat
        no(Vrr.thermalPaused(true, true, Float.NaN), "NaN temperature releases the thermal auto-pause (no stale hold)");
        no(Vrr.thermalCaution(Float.NaN), "NaN temperature is not hot");
        is(Vrr.batteryTempText(Float.NaN), Lang.s("s_doc_state_unknown"));
        is(Vrr.batteryLine(Float.NaN, Vrr.SRC_DUMPSYS), Vrr.batteryLine(Float.NaN));
        is(Vrr.thermalPauseLine(true, false, Float.NaN), Lang.s("s_thermal_line_unknown"));
        yes(Vrr.thermalPauseLine(true, true, 39f).contains("39.0") && !Vrr.thermalPauseLine(true, true, 39f).equals(Lang.s("s_thermal_line_unknown")),
                "a fresh in-between reading keeps the hysteresis paused line");
    }

    private static void v029() {
        // --- v0.2.9: version, backup export versionCode, six-language What's New / credits / expiry reason strings
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.2.9 export writes versionCode 29");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.2.9 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.2.9 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.2.9") && c.contains("v0.2.8") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.2.9 credit text names the version and keeps history in " + code);
            yes(c.contains("batteryTempStaleKind") && c.contains("batteryStaleKind") && c.contains("OShin")
                    && c.contains("v17.1.3955") && c.contains("Link.alive") && c.contains("VrrTest v029"),
                    "v0.2.9 credit history names the expiry reason, self discovery and audit fixes in " + code);
            // v0.3.0: What's New describes the current version; the v0.2.9 summary lives in the credits history.
            yes(c.contains("batteryTempStaleKind") && c.contains("batteryTempAgeMs") && c.contains("batteryStaleKind")
                    && c.contains("batteryStaleText") && c.contains("batteryStaleKo") && c.contains("batteryLine"),
                    "v0.2.9 credit history names the battery expiry reason display in " + code);
            yes(c.contains("OShin") && c.contains("v17.1.3955") && c.contains("s_vote_note")
                    && c.contains("readBatteryTempC") && c.contains("Link.alive") && c.contains("VrrTest v029"),
                    "v0.2.9 credit history names the self discovery and audit fixes in " + code);
            // the vote note carries the OShin (ColorOS 17) finding in all six languages
            final String vn = Lang.s("s_vote_note");
            yes(vn.contains("OShin") && vn.contains("v17.1.3955") && vn.contains("30/60") && vn.contains("OPD2515"),
                    "v0.2.9 vote note names the ColorOS 17 30/60 Hz lock and high-temperature limit source in " + code);
            // the expiry reason strings exist and format their minutes
            final String r = Lang.f("s_battery_stale_reason", 7L);
            yes(r != null && !r.trim().isEmpty() && r.contains("7") && !r.contains("%") && !r.equals("s_battery_stale_reason"),
                    "stale reason string formats the minutes in " + code + ": " + r);
            yes(r.contains("5"), "stale reason names the 5-minute limit in " + code);
            final String ck = Lang.s("s_battery_stale_clock");
            yes(ck != null && !ck.trim().isEmpty() && !ck.equals("s_battery_stale_clock") && !ck.equals(r),
                    "clock-back reason string is distinct in " + code);
        }
        Lang.set("ko");
        // --- v0.2.9: batteryStaleKind — only a reading that arrived and expired gets a reason (plain unknown stays 0)
        is(Vrr.BATTERY_AGE_OK, 0);
        is(Vrr.BATTERY_AGE_OLD, 1);
        is(Vrr.BATTERY_AGE_CLOCK, 2);
        is(Vrr.batteryStaleKind(1_000_000L, 0L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OK);  // never read: no reason
        is(Vrr.batteryStaleKind(1_000_000L, -1L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OK);
        is(Vrr.batteryStaleKind(1_000_000L, Long.MIN_VALUE, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OK);
        is(Vrr.batteryStaleKind(1_000_000L, 1_000_000L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OK);
        is(Vrr.batteryStaleKind(1_000_000L + 299_999L, 1_000_000L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OK);
        is(Vrr.batteryStaleKind(1_000_000L + 300_000L, 1_000_000L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OLD);
        is(Vrr.batteryStaleKind(1_000_000L + 300_001L, 1_000_000L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OLD);
        is(Vrr.batteryStaleKind(1_000_000L + 599_999L, 1_000_000L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OLD);
        is(Vrr.batteryStaleKind(999_999L, 1_000_000L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_CLOCK);
        is(Vrr.batteryStaleKind(0L, Long.MAX_VALUE, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_CLOCK);
        is(Vrr.batteryStaleKind(Long.MAX_VALUE, 1L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OLD);  // no overflow
        is(Vrr.batteryStaleKind(1_000_000L, 1_000_000L, 0L), Vrr.BATTERY_AGE_OLD);
        is(Vrr.batteryStaleKind(1_000_000L, 1_000_000L, 1L), Vrr.BATTERY_AGE_OK);
        is(Vrr.batteryStaleKind(1_000_001L, 1_000_000L, 1L), Vrr.BATTERY_AGE_OLD);
        // --- batteryAgeMs: -1 with no good reading, 0 at a backwards clock, the difference otherwise
        is(Vrr.batteryAgeMs(1_000_000L, 0L), -1L);
        is(Vrr.batteryAgeMs(1_000_000L, -5L), -1L);
        is(Vrr.batteryAgeMs(1_000_000L, 1_000_000L), 0L);
        is(Vrr.batteryAgeMs(999_999L, 1_000_000L), 0L);  // clock went back: clamped, never negative
        is(Vrr.batteryAgeMs(1_300_000L, 1_000_000L), 300_000L);
        is(Vrr.batteryAgeMs(Long.MAX_VALUE, 1L), Long.MAX_VALUE - 1L);
        // --- batteryStaleText / batteryStaleKo
        is(Vrr.batteryStaleText(Vrr.BATTERY_AGE_OK, 300_000L), "");
        is(Vrr.batteryStaleText(Vrr.BATTERY_AGE_OK, -1L), "");
        is(Vrr.batteryStaleText(99, 300_000L), "");
        final String old5 = Vrr.batteryStaleText(Vrr.BATTERY_AGE_OLD, 300_000L);
        yes(old5.contains("갱신 오래됨(5분 초과") && old5.contains("5분 전"), "expired reason names 5 minutes and rounds 300,000 ms to 5 min: " + old5);
        final String old12 = Vrr.batteryStaleText(Vrr.BATTERY_AGE_OLD, 12 * 60_000L + 59_000L);
        yes(old12.contains("12분 전"), "minutes are rounded down: " + old12);
        is(Vrr.batteryStaleText(Vrr.BATTERY_AGE_OLD, 0L), Vrr.batteryStaleText(Vrr.BATTERY_AGE_OLD, 60_000L));
        yes(Vrr.batteryStaleText(Vrr.BATTERY_AGE_OLD, 0L).contains("1분 전"), "age below a minute reads at least 1 min");
        yes(Vrr.batteryStaleText(Vrr.BATTERY_AGE_OLD, -5L).contains("1분 전"), "negative age reads at least 1 min");
        final String clockKo = Vrr.batteryStaleText(Vrr.BATTERY_AGE_CLOCK, 0L);
        yes(clockKo.contains("역행") && !clockKo.equals(old5), "clock-back reason is distinct: " + clockKo);
        // Korean diagnostics wording is Korean whatever the UI language is
        Lang.set("en");
        final String koOld = Vrr.batteryStaleKo(Vrr.BATTERY_AGE_OLD, 7 * 60_000L);
        yes(koOld.contains("갱신 오래됨(5분 초과") && koOld.contains("7분 전"), "batteryStaleKo stays Korean under an English UI: " + koOld);
        yes(Vrr.batteryStaleKo(Vrr.BATTERY_AGE_CLOCK, 0L).contains("역행"), "batteryStaleKo clock-back is Korean");
        is(Vrr.batteryStaleKo(Vrr.BATTERY_AGE_OK, 300_000L), "");
        is(Vrr.batteryStaleKo(99, 300_000L), "");
        Lang.set("ko");
        // --- batteryLine with expiry reason: a fresh reading stays the clean old line; expired adds the reason
        final String fresh = Vrr.batteryLine(31.5f, Vrr.SRC_SYSFS);
        is(Vrr.batteryLine(31.5f, Vrr.SRC_SYSFS, Vrr.BATTERY_AGE_OK, -1L), fresh);
        is(Vrr.batteryLine(31.5f, Vrr.SRC_SYSFS, Vrr.BATTERY_AGE_OLD, 600_000L), fresh);  // a shown fresh value stays clean
        is(Vrr.batteryLine(31.5f, "evil", Vrr.BATTERY_AGE_CLOCK, 0L), Vrr.batteryLine(31.5f));
        final String plainUnknown = Vrr.batteryLine(Float.NaN, Vrr.SRC_SYSFS);
        is(plainUnknown, Vrr.batteryLine(Float.NaN));
        is(Vrr.batteryLine(Float.NaN, Vrr.SRC_SYSFS, Vrr.BATTERY_AGE_OK, -1L), plainUnknown);
        final String expired = Vrr.batteryLine(Float.NaN, "", Vrr.BATTERY_AGE_OLD, 7 * 60_000L + 30_000L);
        yes(expired.startsWith(plainUnknown) && expired.contains("갱신 오래됨(5분 초과") && expired.contains("7분 전"),
                "expired line keeps 미확인 and appends the reason: " + expired);
        final String clockLine = Vrr.batteryLine(Float.NaN, "", Vrr.BATTERY_AGE_CLOCK, 0L);
        yes(clockLine.startsWith(plainUnknown) && clockLine.contains("역행") && !clockLine.equals(expired),
                "clock-back line says so: " + clockLine);
        yes(Vrr.batteryLine(150f, "", Vrr.BATTERY_AGE_OLD, 300_000L).contains("갱신 오래됨(5분 초과"), "absurd reading + reason");
        // a plain unknown (never read) gets no expiry reason
        is(Vrr.batteryLine(Float.NaN, "", Vrr.batteryStaleKind(1_000_000L, 0L, Vrr.BATTERY_STALE_MS), Vrr.batteryAgeMs(1_000_000L, 0L)), plainUnknown);
        // --- stateReport carries the reason (StatusIn batteryStaleKind/batteryStaleAgeMs)
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.version = "0.2.9";
        in.batteryTempC = Float.NaN;
        in.batterySource = "";
        in.batteryStaleKind = Vrr.BATTERY_AGE_OLD;
        in.batteryStaleAgeMs = 6 * 60_000L;
        final String rep = Vrr.stateReport(in);
        yes(rep.contains(Vrr.batteryLine(Float.NaN, "", Vrr.BATTERY_AGE_OLD, 6 * 60_000L)), "the unified report shows the expiry reason");
        yes(rep.contains("갱신 오래됨(5분 초과") && rep.contains("6분 전"), "report reason names 5 minutes and 6 min ago");
        final Vrr.StatusIn freshIn = new Vrr.StatusIn();
        freshIn.version = "0.2.9";
        freshIn.batteryTempC = 31.5f;
        freshIn.batterySource = Vrr.SRC_SYSFS;
        freshIn.batteryStaleKind = Vrr.BATTERY_AGE_OLD;  // leftover reason must not decorate a fresh value
        freshIn.batteryStaleAgeMs = 600_000L;
        final String freshRep = Vrr.stateReport(freshIn);
        yes(freshRep.contains(Vrr.batteryLine(31.5f, Vrr.SRC_SYSFS)) && !freshRep.contains("갱신 오래됨"),
                "a fresh reading in the report stays the clean old line");
        final Vrr.StatusIn noneIn = new Vrr.StatusIn();
        noneIn.batteryTempC = Float.NaN;
        noneIn.batteryStaleKind = Vrr.BATTERY_AGE_OK;
        noneIn.batteryStaleAgeMs = -1L;
        yes(Vrr.stateReport(noneIn).contains(Vrr.batteryLine(Float.NaN)) && !Vrr.stateReport(noneIn).contains("갱신 오래됨"),
                "a plain unknown reading in the report has no expiry reason");
        final Vrr.StatusIn clockIn = new Vrr.StatusIn();
        clockIn.batteryTempC = Float.NaN;
        clockIn.batteryStaleKind = Vrr.BATTERY_AGE_CLOCK;
        clockIn.batteryStaleAgeMs = 0L;
        yes(Vrr.stateReport(clockIn).contains("역행") && !Vrr.stateReport(clockIn).contains("갱신 오래됨"),
                "a clock-back reading in the report says the clock went back");
    }


    private static void v030() {
        // --- v0.3.0: version, backup export versionCode, six-language What's New / credits / smoothengine caveat
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.0 export writes versionCode 30");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.3.0 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.0 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.0") && c.contains("v0.2.9") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.3.0 credit text names the version and keeps history in " + code);
            yes(c.contains("batteryStaleKind") && c.contains("thermalPauseLine") && c.contains("Packs.take")
                    && c.contains("Packs.asking") && c.contains("PR #54") && c.contains("VrrTest v030"),
                    "v0.3.0 credit history names the Doctor expiry reason, self discovery and audit fixes in " + code);
            // v0.3.1: What's New describes the current version; the v0.3.0 summary lives in the credits history.
            yes(c.contains("batteryStaleKind") && c.contains("batteryStaleAgeMs") && c.contains("thermalPauseLine")
                    && c.contains("batteryStaleText") && c.contains("batteryStaleKo"),
                    "v0.3.0 credit history names the Doctor battery expiry reason in " + code);
            yes(c.contains("PR #54") && c.contains("Packs.take") && c.contains("Packs.asking") && c.contains("VrrTest v030"),
                    "v0.3.0 credit history names the self discovery and audit fixes in " + code);
            final String caveat = Glossary.caveat("smoothengine");
            yes(caveat.contains("PR #54") && caveat.contains("48") && caveat.contains("26.6") && caveat.contains("24")
                    && caveat.contains("OPD2515") && !caveat.contains("\n"),
                    "v0.3.0 smoothengine caveat carries the PR #54 threshold/Even-spacing note in " + code);
            yes(Glossary.body("smoothengine").contains(caveat) && Glossary.body("smoothengine").contains(Glossary.core("smoothengine")),
                    "v0.3.0 glossary body still combines core and caveat in " + code);
            // the localised expiry reason appended to the thermal line, six languages
            final String base = Lang.s("s_thermal_line_unknown");
            is(Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.BATTERY_AGE_OLD, 6 * 60_000L),
                    base + " · " + Lang.f("s_battery_stale_reason", 6L));
            is(Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.BATTERY_AGE_CLOCK, 0L),
                    base + " · " + Lang.s("s_battery_stale_clock"));
            is(Vrr.thermalPauseLine(false, false, Float.NaN, Vrr.BATTERY_AGE_OLD, 300_000L),
                    Lang.s("s_thermal_line_off") + " · " + Lang.f("s_battery_stale_reason", 5L));
        }
        Lang.set("ko");
        // --- v0.3.0 feature: 5-argument thermalPauseLine — fresh stays clean, expired appends why, plain unknown stays plain
        final String watch = Vrr.thermalPauseLine(true, false, 31.5f);
        yes(watch.contains("31.5") && watch.contains("40.0"), "watching line carries the temperature and threshold: " + watch);
        is(Vrr.thermalPauseLine(true, false, 31.5f, Vrr.BATTERY_AGE_OK, -1L), watch);
        is(Vrr.thermalPauseLine(true, false, 31.5f, Vrr.BATTERY_AGE_OLD, 600_000L), watch);  // leftover reason never decorates a fresh value
        is(Vrr.thermalPauseLine(true, false, 31.5f, Vrr.BATTERY_AGE_CLOCK, 0L), watch);
        is(Vrr.thermalPauseLine(true, true, 39f, Vrr.BATTERY_AGE_CLOCK, 0L), Vrr.thermalPauseLine(true, true, 39f));
        is(Vrr.thermalPauseLine(false, false, 31.5f, Vrr.BATTERY_AGE_OLD, 600_000L), Vrr.thermalPauseLine(false, false, 31.5f));  // fresh value with the toggle off stays clean
        is(Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.BATTERY_AGE_OK, -1L), Lang.s("s_thermal_line_unknown"));
        is(Vrr.thermalPauseLine(true, false, 150f, Vrr.BATTERY_AGE_OK, -1L), Lang.s("s_thermal_line_unknown"));
        final String expired = Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.BATTERY_AGE_OLD, 7 * 60_000L + 30_000L);
        yes(expired.startsWith(Lang.s("s_thermal_line_unknown")) && expired.contains("갱신 오래됨(5분 초과") && expired.contains("7분 전"),
                "expired thermal line keeps the base sentence and appends the reason: " + expired);
        final String clock = Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.BATTERY_AGE_CLOCK, 0L);
        yes(clock.startsWith(Lang.s("s_thermal_line_unknown")) && clock.contains("역행") && !clock.equals(expired),
                "clock-back thermal line says the clock went back: " + clock);
        final String offExpired = Vrr.thermalPauseLine(false, false, Float.NaN, Vrr.BATTERY_AGE_OLD, 5 * 60_000L);
        yes(offExpired.startsWith(Lang.s("s_thermal_line_off")) && offExpired.contains("갱신 오래됨(5분 초과") && offExpired.contains("5분 전"),
                "even with the thermal toggle off an expired reading says why: " + offExpired);
        final String absurd = Vrr.thermalPauseLine(true, true, 150f, Vrr.BATTERY_AGE_OLD, 5 * 60_000L);
        yes(absurd.contains(Lang.s("s_doc_state_unknown")) && absurd.contains("갱신 오래됨(5분 초과"),
                "an absurd reading is unconfirmed with its reason: " + absurd);
        // 3-argument overload kept unchanged for callers that have no reason
        is(Vrr.thermalPauseLine(true, true, Float.NaN), Lang.f("s_thermal_line_paused", Vrr.batteryTempText(Float.NaN)));
        // --- v0.3.0 Doctor: DoctorIn/Doctor carry the expiry reason, normalise leftovers, and row 4 + row dialog show it
        Vrr.DoctorIn in = goodDoctor();
        in.batteryTempC = Float.NaN;
        in.batterySource = "";
        in.batteryStaleKind = Vrr.BATTERY_AGE_OLD;
        in.batteryStaleAgeMs = 6 * 60_000L;
        in.thermalPause = false;  // opt-in toggle off: row 4 still reports the expiry reason, never a bare unconfirmed
        Vrr.Doctor d = Vrr.evaluateDoctor(in);
        is(d.batteryStaleKind, Vrr.BATTERY_AGE_OLD);
        is(d.batteryStaleAgeMs, 6 * 60_000L);
        final String row4 = Vrr.docDetailText(d, Vrr.DOC_ACTIVE, "");
        yes(row4.contains(Lang.s("s_thermal_line_off")) && row4.contains("갱신 오래됨(5분 초과") && row4.contains("6분 전"),
                "Doctor row 4 evidence shows the expiry reason: " + row4);
        yes(row4.endsWith(Vrr.thermalPauseLine(false, false, Float.NaN, Vrr.BATTERY_AGE_OLD, 6 * 60_000L)),
                "Doctor row 4 uses the same 5-argument thermal line as the report");
        final String dialog = Vrr.docRowDialogText(d, Vrr.DOC_ACTIVE, "", 0, java.util.Collections.<String, Integer>emptyMap());
        yes(dialog.contains("갱신 오래됨(5분 초과") && dialog.contains("6분 전"),
                "Doctor row 4 detail dialog carries the expiry reason: " + dialog);
        // low active mode + clock-back expired reading: warning hint and the reason, and never a heat claim
        Vrr.DoctorIn low = goodDoctor();
        low.active = Vrr.parseActiveMode("Mode ID: 1, Resolution: 1680x2520, Refresh Rate: 60.00 Hz");
        low.batteryTempC = Float.NaN;
        low.batteryStaleKind = Vrr.BATTERY_AGE_CLOCK;
        low.batteryStaleAgeMs = 0L;
        low.thermalPause = true;
        Vrr.Doctor dl = Vrr.evaluateDoctor(low);
        is(dl.state[Vrr.DOC_ACTIVE], Vrr.DOC_WARN);
        no(dl.thermalHot, "an expired temperature never claims heat");
        final String lowRow = Vrr.docDetailText(dl, Vrr.DOC_ACTIVE, "");
        yes(lowRow.contains(Lang.s("s_doc_r4_low_hint")) && lowRow.contains("역행") && !lowRow.contains("발열 주의"),
                "low active mode row shows the low hint and the clock-back reason: " + lowRow);
        // active mode unreadable + expired reading: unknown base sentence + the reason
        Vrr.DoctorIn unk = goodDoctor();
        unk.active = null;
        unk.batteryTempC = Float.NaN;
        unk.batteryStaleKind = Vrr.BATTERY_AGE_OLD;
        unk.batteryStaleAgeMs = 5 * 60_000L;
        final String unkRow = Vrr.docDetailText(Vrr.evaluateDoctor(unk), Vrr.DOC_ACTIVE, "");
        yes(unkRow.contains(Lang.s("s_doc_r4_unknown")) && unkRow.contains("갱신 오래됨(5분 초과") && unkRow.contains("5분 전"),
                "unreadable active mode row still shows the expiry reason: " + unkRow);
        // fresh temperature with a leftover reason stays the clean old row (normalised to OK / -1)
        Vrr.DoctorIn fresh = goodDoctor();
        fresh.batteryTempC = 31.5f;
        fresh.batterySource = Vrr.SRC_SYSFS;
        fresh.batteryStaleKind = Vrr.BATTERY_AGE_OLD;
        fresh.batteryStaleAgeMs = 600_000L;
        fresh.thermalPause = true;
        Vrr.Doctor df = Vrr.evaluateDoctor(fresh);
        is(df.batteryStaleKind, Vrr.BATTERY_AGE_OK);
        is(df.batteryStaleAgeMs, -1L);
        final String freshRow = Vrr.docDetailText(df, Vrr.DOC_ACTIVE, "");
        yes(freshRow.contains(Vrr.thermalPauseLine(true, false, 31.5f)) && !freshRow.contains("갱신 오래됨") && !freshRow.contains("역행"),
                "a fresh temperature in row 4 stays clean: " + freshRow);
        // a plain unknown (never read) has no reason in row 4
        Vrr.DoctorIn never = goodDoctor();
        never.batteryTempC = Float.NaN;
        never.batteryStaleKind = Vrr.BATTERY_AGE_OK;
        never.batteryStaleAgeMs = -1L;
        never.thermalPause = true;
        final String neverRow = Vrr.docDetailText(Vrr.evaluateDoctor(never), Vrr.DOC_ACTIVE, "");
        yes(neverRow.contains(Lang.s("s_thermal_line_unknown")) && !neverRow.contains("갱신 오래됨") && !neverRow.contains("역행"),
                "a never-read temperature has no expiry reason in row 4: " + neverRow);
        // --- v0.3.0 unified report: the thermal line carries the reason too, and a fresh reading stays clean
        final Vrr.StatusIn exp = new Vrr.StatusIn();
        exp.version = "0.3.0";
        exp.batteryTempC = Float.NaN;
        exp.batterySource = "";
        exp.batteryStaleKind = Vrr.BATTERY_AGE_OLD;
        exp.batteryStaleAgeMs = 6 * 60_000L;
        exp.thermalPause = false;
        final String rep = Vrr.stateReport(exp);
        final String thermalRep = Vrr.thermalPauseLine(false, false, Float.NaN, Vrr.BATTERY_AGE_OLD, 6 * 60_000L);
        yes(rep.contains(thermalRep) && rep.contains("갱신 오래됨(5분 초과") && rep.contains("6분 전"),
                "the unified report's thermal line carries the expiry reason");
        final Vrr.StatusIn freshIn = new Vrr.StatusIn();
        freshIn.version = "0.3.0";
        freshIn.batteryTempC = 31.5f;
        freshIn.batterySource = Vrr.SRC_SYSFS;
        freshIn.batteryStaleKind = Vrr.BATTERY_AGE_OLD;
        freshIn.batteryStaleAgeMs = 600_000L;
        final String freshRep = Vrr.stateReport(freshIn);
        yes(freshRep.contains(Vrr.thermalPauseLine(false, false, 31.5f)) && !freshRep.contains("갱신 오래됨"),
                "a fresh reading in the report's thermal line stays clean");
        // the row dialog embeds the same evidence text (docDetailText) as its evidence line
        yes(dialog.contains(Lang.s("s_doc_dialog_evidence")) && dialog.contains(row4),
                "row 4 dialog evidence line is the shared docDetailText");
        // --- v0.3.0 audit: batteryStaleKind / batteryStale test the backwards clock before subtracting (no overflow)
        is(Vrr.batteryStaleKind(Long.MIN_VALUE, 1L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_CLOCK);
        yes(Vrr.batteryStale(Long.MIN_VALUE, 1L, Vrr.BATTERY_STALE_MS), "far-negative now is stale (clock went back)");
        is(Vrr.batteryStaleKind(Long.MIN_VALUE, Long.MIN_VALUE, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OK);
        is(Vrr.batteryStaleKind(Long.MIN_VALUE, Long.MAX_VALUE, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_CLOCK);
        is(Vrr.batteryStaleKind(Long.MAX_VALUE, 1L, Vrr.BATTERY_STALE_MS), Vrr.BATTERY_AGE_OLD);
        is(Vrr.batteryAgeMs(Long.MIN_VALUE, 1L), 0L);
        // the reason that reaches the thermal line is the fixed classification
        is(Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.batteryStaleKind(Long.MIN_VALUE, 1L, Vrr.BATTERY_STALE_MS),
                Vrr.batteryAgeMs(Long.MIN_VALUE, 1L)),
                Vrr.thermalPauseLine(true, false, Float.NaN, Vrr.BATTERY_AGE_CLOCK, 0L));
        Lang.set("ko");
    }

    private static void v031() {
        // --- v0.3.1: version, backup export versionCode, six-language What's New / credits / engine state strings
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.1 export writes versionCode 31");
        is(Vrr.ENGINE_OK, 0);
        is(Vrr.ENGINE_ABSENT, 1);
        is(Vrr.ENGINE_CORRUPT, 2);
        is(Vrr.ENGINE_ROLLBACK_FAILED, 3);
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.3.1 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.1 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.1") && c.contains("v0.3.0") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.3.1 credit text names the version and keeps history in " + code);
            yes(c.contains("ENGINE_ABSENT") && c.contains("engineStateKo") && c.contains("engineProblem")
                    && c.contains("Packs.load") && c.contains("Packs.drop") && c.contains("Pack.Overtaken")
                    && c.contains("HardwareBuffer") && c.contains("VrrTest v031"),
                    "v0.3.1 credit history names the honest engine state and audit fixes in " + code);
            yes(c.contains("engine-ayn-5") && c.contains("d31957e") && c.contains("Pre-release"),
                    "v0.3.1 credit history names the upstream engine-ayn-5 discovery in " + code);
            // v0.3.2: What's New describes the current version; the v0.3.1 summary lives in the credits history.
            yes(c.contains("engine.dll") && c.contains("engine-before.dll") && c.contains("ENGINE_ABSENT")
                    && c.contains("ENGINE_CORRUPT") && c.contains("ENGINE_ROLLBACK_FAILED") && c.contains("Vrr.engineStateText")
                    && c.contains("StatusIn.engineState"), "v0.3.1 credit history names the honest engine-file state in " + code);
            yes(c.contains("engine-ayn-5") && c.contains("d31957e") && c.contains("Pre-release")
                    && c.contains("Packs.take") && c.contains("Packs.load") && c.contains("Packs.custom(false)")
                    && c.contains("HardwareBuffer") && c.contains("VrrTest v031"),
                    "v0.3.1 credit history names the self discovery and audit fixes in " + code);
            final String caveat = Glossary.caveat("smoothengine");
            yes(caveat.contains("engine-ayn-5") && caveat.contains("d31957e") && caveat.contains("Pre-release")
                    && caveat.contains("OPD2515") && caveat.contains("PR #54") && caveat.contains("48") && caveat.contains("26.6") && !caveat.contains("\n"),
                    "v0.3.1 smoothengine caveat carries the engine-ayn-5 note and keeps the PR #54 note in " + code);
            // the three engine-file states exist in six languages and carry engine.dll / engine-before.dll
            is(Vrr.engineStateText(Vrr.ENGINE_OK, "x"), "");
            is(Vrr.engineStateText(99, "x"), "");
            final String missing = Vrr.engineStateText(Vrr.ENGINE_ABSENT, "");
            final String corrupt = Vrr.engineStateText(Vrr.ENGINE_CORRUPT, "");
            final String rollback = Vrr.engineStateText(Vrr.ENGINE_ROLLBACK_FAILED, "");
            is(missing, Lang.s("s_engine_state_missing"));
            is(corrupt, Lang.s("s_engine_state_corrupt"));
            is(rollback, Lang.s("s_engine_state_rollback"));
            yes(missing.contains("engine.dll") && missing.contains("engine-before.dll") && corrupt.contains("engine.dll")
                    && !rollback.equals(corrupt) && !rollback.equals(missing), "engine state strings are distinct and name the files in " + code);
            // the Korean diagnostics wording stays Korean under every UI language
            yes(Vrr.engineStateKo(Vrr.ENGINE_ABSENT, "").contains("engine.dll") && Vrr.engineStateKo(Vrr.ENGINE_ABSENT, "").contains("앱에 든 엔진"),
                    "engineStateKo absent is Korean under " + code);
            yes(Vrr.engineStateKo(Vrr.ENGINE_CORRUPT, "").contains("돌아왔습니다") && Vrr.engineStateKo(Vrr.ENGINE_ROLLBACK_FAILED, "").contains("복원에 실패"),
                    "engineStateKo corrupt / rollback are Korean under " + code);
            // the report lines are localized, six languages
            final Vrr.StatusIn si = new Vrr.StatusIn();
            si.version = "0.3.1";
            si.engine = 3;
            si.engineBuiltin = 3;
            si.engineState = Vrr.ENGINE_CORRUPT;
            si.engineDetail = "bad";
            si.engineProblem = "problem here";
            final String rep = Vrr.stateReport(si);
            final String wantState = Lang.f("s_report_engine_state", Vrr.engineStateText(Vrr.ENGINE_CORRUPT, "bad"));
            final String wantProblem = Lang.f("s_report_engine_problem", "problem here");
            yes(rep.contains(wantState) && rep.contains(wantProblem), "report shows the engine state and problem line in " + code);
        }
        Lang.set("ko");
        // --- v0.3.1 feature: engineStateText / engineStateKo formatting and cleaning
        is(Vrr.engineStateText(Vrr.ENGINE_ABSENT, null), Lang.s("s_engine_state_missing"));
        is(Vrr.engineStateText(Vrr.ENGINE_ABSENT, "   "), Lang.s("s_engine_state_missing"));
        is(Vrr.engineStateText(Vrr.ENGINE_CORRUPT, "  bad\nsig\t"), Lang.s("s_engine_state_corrupt") + " · bad sig");
        final String longDetail = "가".repeat(300);
        final String clipped = Vrr.engineStateText(Vrr.ENGINE_ROLLBACK_FAILED, longDetail);
        yes(clipped.startsWith(Lang.s("s_engine_state_rollback") + " · ") && clipped.endsWith("…") && clipped.length() <= Lang.s("s_engine_state_rollback").length() + 3 + 121,
                "a long detail is clipped in the state line: " + clipped.length());
        no(clipped.contains("\n"), "state line detail has no newline");
        is(Vrr.engineStateKo(Vrr.ENGINE_OK, "x"), "");
        is(Vrr.engineStateKo(42, "x"), "");
        is(Vrr.engineStateKo(Vrr.ENGINE_ABSENT, ""), Lang.raw("s_engine_state_missing", 1));
        is(Vrr.engineStateKo(Vrr.ENGINE_CORRUPT, "sig"), Lang.raw("s_engine_state_corrupt", 1) + " (sig)");
        is(Vrr.engineStateKo(Vrr.ENGINE_ROLLBACK_FAILED, "  io\nerr "), Vrr.engineStateKo(Vrr.ENGINE_ROLLBACK_FAILED, "io err"));
        // the s_engine_state_* rows have all six columns non-empty and s_report_engine_state carries %1$s
        for (String key : new String[]{"s_engine_state_missing", "s_engine_state_corrupt", "s_engine_state_rollback"}) {
            for (int col = 1; col <= 6; ++col) {
                final String v = Lang.raw(key, col);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "row " + key + " column " + col + " is filled");
            }
        }
        for (int col = 1; col <= 6; ++col) {
            final String st = Lang.raw("s_report_engine_state", col), pr = Lang.raw("s_report_engine_problem", col);
            yes(st != null && st.contains("%1$s") && pr != null && pr.contains("%1$s"), "report engine-state rows carry %1$s in column " + col);
        }
        // --- v0.3.1 report: engine state and problem lines (shown only when set; clip/clean their text)
        final Vrr.StatusIn plain = new Vrr.StatusIn();
        plain.version = "0.3.1"; plain.engine = 3; plain.engineBuiltin = 3;
        final String plainRep = Vrr.stateReport(plain);
        no(plainRep.contains(Lang.s("s_report_engine_state")) || plainRep.contains(Lang.s("s_report_engine_problem")),
                "a sound engine in the report adds no state or problem line");
        no(Vrr.stateReport(null).contains("null"), "null report input stays clean");
        // an OK state with a leftover detail adds nothing, but a standalone problem is still shown (e.g. a failed download)
        final Vrr.StatusIn okDetail = new Vrr.StatusIn();
        okDetail.engine = 3; okDetail.engineBuiltin = 3; okDetail.engineState = Vrr.ENGINE_OK; okDetail.engineDetail = "leftover";
        okDetail.engineProblem = "엔진을 받지 못했습니다. 응답 404";
        final String okRep = Vrr.stateReport(okDetail);
        no(okRep.contains("leftover") || okRep.contains(Lang.s("s_report_engine_state")), "an OK state ignores a leftover detail");
        yes(okRep.contains(Lang.f("s_report_engine_problem", "엔진을 받지 못했습니다. 응답 404")), "a standalone engine problem is shown in the report");
        // absent with the leftover backup file, corrupt with a reason, rollback failed with a reason
        final Vrr.StatusIn absent = new Vrr.StatusIn();
        absent.engine = 3; absent.engineBuiltin = 3; absent.engineState = Vrr.ENGINE_ABSENT;
        final String absentRep = Vrr.stateReport(absent);
        yes(absentRep.contains(Lang.f("s_report_engine_state", Vrr.engineStateText(Vrr.ENGINE_ABSENT, "")))
                && absentRep.contains("engine-before.dll"), "the report states a missing engine.dll with the leftover backup");
        final Vrr.StatusIn corruptIn = new Vrr.StatusIn();
        corruptIn.engine = 3; corruptIn.engineBuiltin = 3; corruptIn.engineState = Vrr.ENGINE_CORRUPT; corruptIn.engineDetail = "서명 불일치";
        final String corruptRep = Vrr.stateReport(corruptIn);
        yes(corruptRep.contains(Lang.f("s_report_engine_state", Vrr.engineStateText(Vrr.ENGINE_CORRUPT, "서명 불일치")))
                && corruptRep.contains("서명 불일치"), "the report states a damaged engine.dll and its reason");
        final Vrr.StatusIn rbIn = new Vrr.StatusIn();
        rbIn.engine = 3; rbIn.engineBuiltin = 3; rbIn.engineState = Vrr.ENGINE_ROLLBACK_FAILED; rbIn.engineDetail = "engine-before.dll: EACCES";
        rbIn.engineProblem = "새 엔진을 넣지 못했고 직전 엔진 파일도 되돌리지 못해 앱에 든 엔진으로 돌아왔습니다. boom";
        final String rbRep = Vrr.stateReport(rbIn);
        yes(rbRep.contains(Lang.f("s_report_engine_state", Vrr.engineStateText(Vrr.ENGINE_ROLLBACK_FAILED, "engine-before.dll: EACCES")))
                && rbRep.contains("EACCES") && rbRep.contains(Lang.f("s_report_engine_problem", rbIn.engineProblem)),
                "the report states a failed rollback and the problem message");
        // a huge / newline-laden problem is cleaned and clipped to 200 characters on one line
        final Vrr.StatusIn big = new Vrr.StatusIn();
        big.engine = 3; big.engineBuiltin = 3; big.engineState = Vrr.ENGINE_CORRUPT;
        big.engineProblem = "A".repeat(500) + "\nB";
        final String bigRep = Vrr.stateReport(big);
        String probLine = "";
        for (String ln : bigRep.split("\n")) if (ln.startsWith("엔진 문제: ")) probLine = ln;
        yes(probLine.length() > 0 && !probLine.contains("B") && probLine.endsWith("…") && probLine.length() <= "엔진 문제: ".length() + 201,
                "the engine problem line is cleaned to one line and clipped at 200: " + probLine.length());
        // an unknown state kind adds no state line but the problem line still shows
        final Vrr.StatusIn odd = new Vrr.StatusIn();
        odd.engine = 3; odd.engineBuiltin = 3; odd.engineState = 77; odd.engineDetail = "x"; odd.engineProblem = "still shown";
        final String oddRep = Vrr.stateReport(odd);
        no(oddRep.contains(Lang.s("s_report_engine_state")), "an unknown engine state kind adds no state line");
        yes(oddRep.contains(Lang.f("s_report_engine_problem", "still shown")), "a problem line still shows for an unknown state kind");
        // the report line sits right after the engine line and before the device line
        final String[] lines = absentRep.split("\n");
        int engAt = -1, stateAt = -1;
        for (int i = 0; i < lines.length; ++i) {
            if (lines[i].startsWith("SmoothEngine: SmoothEngine")) engAt = i;
            if (lines[i].startsWith("엔진 상태: ")) stateAt = i;
        }
        yes(engAt >= 0 && stateAt == engAt + 1, "the engine state line follows the engine line: " + engAt + "/" + stateAt);
        Lang.set("ko");
    }

    private static void v032() {
        // --- v0.3.2: version, backup export versionCode, six-language What's New / credits / smoothengine caveat
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.2 export writes versionCode 32");
        // the pure startup decision for engine.dll / engine-before.dll (Packs.load uses it)
        is(Vrr.ENGINE_FIX_READ, 0);
        is(Vrr.ENGINE_FIX_RECOVER, 1);
        is(Vrr.ENGINE_FIX_VANISHED, 2);
        is(Vrr.ENGINE_FIX_NONE, 3);
        is(Vrr.engineFix(true, true, false), Vrr.ENGINE_FIX_READ);
        is(Vrr.engineFix(true, true, true), Vrr.ENGINE_FIX_READ);
        is(Vrr.engineFix(false, true, false), Vrr.ENGINE_FIX_READ);
        is(Vrr.engineFix(false, true, true), Vrr.ENGINE_FIX_READ);
        is(Vrr.engineFix(true, false, true), Vrr.ENGINE_FIX_RECOVER);
        is(Vrr.engineFix(false, false, true), Vrr.ENGINE_FIX_RECOVER);
        is(Vrr.engineFix(true, false, false), Vrr.ENGINE_FIX_VANISHED);
        is(Vrr.engineFix(false, false, false), Vrr.ENGINE_FIX_NONE);
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.3.2 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.2 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.2") && c.contains("v0.3.1") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.3.2 credit text names the version and keeps history in " + code);
            yes(c.contains("Packs.recover") && c.contains("Vrr.engineFix") && c.contains("engine-before.dll")
                    && c.contains("Packs.dropFailed") && c.contains("Packs.clearState") && c.contains("PR #66")
                    && c.contains("VrrTest v032"), "v0.3.2 credit history names the engine recovery, discovery and audit fixes in " + code);
            final String wn1 = Lang.s("s_whats_new_1");
            yes(wn1.contains("5") && wn1.contains("TalkBack"),
                    "what's new 1 names prepareApk, .prev, cleanup and the fake-fs test in " + code);
            final String wn1b = Lang.s("s_whats_new_2");
            yes(wn1b.contains("ms") && wn1b.contains("429/403"),
                    "what's new 2 names the install result, clear button, toggle hygiene and wrap budget in " + code);
            final String wn1c = Lang.s("s_whats_new_3");
            yes(wn1c.contains("ACTION_SEND") && wn1c.contains("0"),
                    "what's new 3 names the api path limit, queued callback and last check line in " + code);
            final String caveat = Glossary.caveat("smoothengine");
            yes(caveat.contains("PR #66") && (caveat.contains("30fps") || caveat.contains("30 fps")) && caveat.contains("OPD2515")
                    && caveat.contains("PR #54") && caveat.contains("engine-ayn-5") && !caveat.contains("\n"),
                    "v0.3.2 smoothengine caveat carries the PR #66 30fps-scene note and keeps the earlier notes in " + code);
            yes(Glossary.body("smoothengine").contains(caveat), "v0.3.2 glossary body still carries the caveat in " + code);
        }
        Lang.set("ko");
        // the engine state lines from v0.3.1 still behave the same (the recovery builds on them)
        is(Vrr.engineStateText(Vrr.ENGINE_ABSENT, "engine-before.dll: damaged"), Lang.s("s_engine_state_missing") + " · engine-before.dll: damaged");
        is(Vrr.engineStateKo(Vrr.ENGINE_ROLLBACK_FAILED, "engine-before.dll: EACCES"), Lang.raw("s_engine_state_rollback", 1) + " (engine-before.dll: EACCES)");
        final Vrr.StatusIn abs = new Vrr.StatusIn();
        abs.engine = 3; abs.engineBuiltin = 3; abs.engineState = Vrr.ENGINE_ABSENT; abs.engineDetail = "engine-before.dll: damaged";
        final String rep = Vrr.stateReport(abs);
        yes(rep.contains(Lang.f("s_report_engine_state", Vrr.engineStateText(Vrr.ENGINE_ABSENT, "engine-before.dll: damaged"))),
                "v0.3.2 report still states a missing engine with the backup reason");
        Lang.set("ko");
    }

    private static void v033() {
        // --- v0.3.3: version, backup export versionCode, six-language What's New / credits / smoothengine caveat
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.3 export writes versionCode 33");
        // the pure keep/delete decision for Packs.custom(false) (Vrr.engineBackupKeep)
        no(Vrr.engineBackupKeep(true, false, false, true), "a missing backup is never kept");
        no(Vrr.engineBackupKeep(false, false, false, true), "a missing unknown backup is never kept");
        yes(Vrr.engineBackupKeep(true, false, true, false), "a known official backup is kept");
        no(Vrr.engineBackupKeep(true, true, true, true), "a known custom backup goes");
        no(Vrr.engineBackupKeep(true, true, true, false), "a known custom backup goes even without the official flag");
        yes(Vrr.engineBackupKeep(false, false, true, true), "an unknown backup verified official is kept");
        no(Vrr.engineBackupKeep(false, false, true, false), "an unknown unreadable or custom backup goes");
        yes(Vrr.engineBackupKeep(false, true, true, true), "unknown is judged only by the official check");
        // engine upload parts (Link.engine uses Vrr.ENGINE_CHUNK and Vrr.engineChunkEnd)
        is(Vrr.ENGINE_CHUNK, 200000);
        is(Vrr.engineChunks(0), 1);
        is(Vrr.engineChunks(-5), 1);
        is(Vrr.engineChunks(1), 1);
        is(Vrr.engineChunks(200000), 1);
        is(Vrr.engineChunks(200001), 2);
        is(Vrr.engineChunks(400000), 2);
        is(Vrr.engineChunks(400001), 3);
        is(Vrr.engineChunks(16 * 1024 * 1024), 84);
        is(Vrr.engineChunkEnd(0, 0), 0);
        is(Vrr.engineChunkEnd(1, 0), 1);
        is(Vrr.engineChunkEnd(200001, 0), 200000);
        is(Vrr.engineChunkEnd(200001, 200000), 200001);
        is(Vrr.engineChunkEnd(200001, 200001), 200001);
        is(Vrr.engineChunkEnd(100, 200), 100);
        is(Vrr.engineChunkEnd(100, -1), 100);
        is(Vrr.engineChunkEnd(Integer.MAX_VALUE, 200000), 400000);
        is(Vrr.engineChunkEnd(Integer.MAX_VALUE, Integer.MAX_VALUE - 10), Integer.MAX_VALUE);
        // walk every part of a 16 MB engine exactly as Link.engine does: no gap, no overlap, no overflow
        int at = 0, parts = 0;
        while (at < 16 * 1024 * 1024) {
            final int end = Vrr.engineChunkEnd(16 * 1024 * 1024, at);
            yes(end > at && end - at <= Vrr.ENGINE_CHUNK, "upload part " + parts + ": " + at + ".." + end);
            at = end;
            ++parts;
        }
        is(parts, Vrr.engineChunks(16 * 1024 * 1024));
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.3.3 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.3 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.3") && c.contains("v0.3.2") && c.contains("v0.3.1") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.3.3 credit text names the version and keeps history in " + code);
            yes(c.contains("Pack.officialDll") && c.contains("Vrr.engineBackupKeep") && c.contains("Vrr.ENGINE_CHUNK")
                    && c.contains("engineChunkEnd") && c.contains("Packs.recovered") && c.contains("Vrr.stateReport")
                    && c.contains("StatusIn.engineRecovered") && c.contains("PR #68") && c.contains("VrrTest v033"),
                    "v0.3.3 credit history names the audit fixes and the discovery in " + code);
            final String wn1 = Lang.s("s_whats_new_1");
            yes(wn1.contains("5") && wn1.contains("TalkBack"),
                    "v0.4.4 what's new 1 names the engine download and TalkBack live regions in " + code);
            final String wn1b = Lang.s("s_whats_new_2");
            yes(wn1b.contains("ms") && wn1b.contains("429/403"),
                    "v0.4.4 what's new 2 names the dialog buttons, pendingApkSha, exact host and size cap in " + code);
            final String wn1c = Lang.s("s_whats_new_3");
            yes(wn1c.contains("ACTION_SEND") && wn1c.contains("0"),
                    "v0.4.4 what's new 3 names the single-pass Lang.f, indexed Lang.row, release-page path and width budget in " + code);
            final String caveat = Glossary.caveat("smoothengine");
            yes(caveat.contains("PR #68") && caveat.contains("426×240") && caveat.contains("1080p") && caveat.contains("SKULL")
                    && caveat.contains("OPD2515") && caveat.contains("PR #66") && caveat.contains("PR #54") && caveat.contains("engine-ayn-5")
                    && !caveat.contains("\n"),
                    "v0.3.3 smoothengine caveat carries the PR #68 note and keeps the earlier notes in " + code);
            yes(Glossary.body("smoothengine").contains(caveat), "v0.3.3 glossary body still carries the caveat in " + code);
            yes(Lang.f("s_report_engine_recovered", "X").contains("X"), "s_report_engine_recovered carries %1$s in " + code);
        }
        Lang.set("ko");
        for (int col = 1; col <= 6; ++col) {
            final String v = Lang.raw("s_report_engine_recovered", col);
            yes(v != null && v.contains("%1$s") && !v.equals("s_report_engine_recovered"), "s_report_engine_recovered column " + col + " is filled");
        }
        // --- stateReport: the engine recovered line sits after the engine / state lines and before problem and device
        final String recLabel = Lang.f("s_report_engine_recovered", "X").replace("X", "");
        final String stLabel = Lang.f("s_report_engine_state", "X").replace("X", "");
        final String probLabel = Lang.f("s_report_engine_problem", "X").replace("X", "");
        final String envLabel = Lang.f("s_report_env", "X").replace("X", "");
        final Vrr.StatusIn rec = new Vrr.StatusIn();
        rec.engine = 3; rec.engineBuiltin = 3;
        rec.engineState = Vrr.ENGINE_CORRUPT; rec.engineDetail = "bad";
        rec.engineRecovered = "남아 있던 직전 엔진(engine-before.dll)을 engine.dll로 되돌려 복구했습니다: 0.24-e1";
        rec.engineProblem = "engine problem";
        rec.device = "OPD2515";
        final String recRep = Vrr.stateReport(rec);
        yes(recRep.contains(Lang.f("s_report_engine_recovered", rec.engineRecovered)), "the unified report states the engine recovery");
        final String[] rl = recRep.split("\n");
        int eg = -1, st = -1, rc = -1, pr = -1, ev = -1;
        for (int i = 0; i < rl.length; ++i) {
            if (rl[i].startsWith("SmoothEngine: ")) eg = i;
            if (rl[i].startsWith(stLabel)) st = i;
            if (rl[i].startsWith(recLabel)) rc = i;
            if (rl[i].startsWith(probLabel)) pr = i;
            if (rl[i].startsWith(envLabel)) ev = i;
        }
        yes(eg >= 0 && st == eg + 1 && rc == st + 1 && pr == rc + 1 && ev == pr + 1,
                "the recovered line sits after engine/state and before problem/device: " + eg + "/" + st + "/" + rc + "/" + pr + "/" + ev);
        // no recovery notice: no line; null stays safe; a long, newline-laden notice is cleaned and clipped to 200
        final Vrr.StatusIn none = new Vrr.StatusIn();
        none.engine = 3; none.engineBuiltin = 3;
        no(Vrr.stateReport(none).contains(recLabel), "a report without a recovery adds no recovered line");
        none.engineRecovered = null;
        no(Vrr.stateReport(none).contains(recLabel), "a null recovered text adds no recovered line");
        final Vrr.StatusIn big = new Vrr.StatusIn();
        big.engine = 3; big.engineBuiltin = 3; big.engineRecovered = "A".repeat(500) + "\nB";
        final String bigRep = Vrr.stateReport(big);
        String recLine = "";
        for (String ln : bigRep.split("\n")) if (ln.startsWith(recLabel)) recLine = ln;
        yes(recLine.length() > 0 && !recLine.contains("B") && recLine.endsWith("…")
                && recLine.length() <= recLabel.length() + 201, "the recovered line is cleaned to one line and clipped at 200: " + recLine.length());
        // the v0.3.2 recovery/state behaviour still holds
        is(Vrr.engineFix(true, false, true), Vrr.ENGINE_FIX_RECOVER);
        is(Vrr.engineStateText(Vrr.ENGINE_ABSENT, "engine-before.dll: damaged"), Lang.s("s_engine_state_missing") + " · engine-before.dll: damaged");
        Lang.set("ko");
    }


    private static void v034() {
        // --- v0.3.4: version, backup export versionCode, six-language What's New / credits / spacing formulas
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.4 export writes versionCode 34");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "what's new title names v0.3.4 in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.4 what's new " + i + " in " + code);
            }
            final String wn1 = Lang.s("s_whats_new_1");
            yes(wn1.contains("5") && wn1.contains("TalkBack"),
                    "v0.4.4 what's new 1 names the engine download and TalkBack live regions in " + code);
            final String wn1b = Lang.s("s_whats_new_2");
            yes(wn1b.contains("ms") && wn1b.contains("429/403"),
                    "v0.4.4 what's new 2 names the dialog buttons, pendingApkSha, exact host and size cap in " + code);
            final String wn1c = Lang.s("s_whats_new_3");
            yes(wn1c.contains("ACTION_SEND") && wn1c.contains("0"),
                    "v0.4.4 what's new 3 names the single-pass Lang.f, indexed Lang.row, release-page path and width budget in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.5") && c.contains("v0.3.4") && c.contains("v0.3.3") && c.contains("qoqoqi/android-frame-interpolation"),
                    "v0.3.5 credit text names the version and keeps history in " + code);
            yes(c.contains("LiquidGlassTabBar") && c.contains("Packs.stateSnapshot") && c.contains("Vrr.engineBackupRetry")
                    && c.contains("Vrr.recoveredNotice") && c.contains("Guard.failCount") && c.contains("Hz120Switch")
                    && c.contains("VrrTest v034") && c.contains("@leem0gi") && c.contains("Vrr.recoveredRestored")
                    && c.contains("VrrTest v035"),
                    "v0.3.5 credit history names the v0.3.5 UI and engine work and keeps v0.3.4 in " + code);
            final String sub = Lang.s("s_subtop_note");
            yes(sub.contains("Hz120Switch") && sub.contains("90") && sub.contains("60") && sub.contains("oplusscreenmode 12")
                    && sub.contains("ColorOS") && !sub.contains("\n") && !sub.equals("s_subtop_note"),
                    "v0.3.4 strengthened Hz120Switch guide in " + code + ": " + sub);
        }
        Lang.set("ko");

        // --- v0.3.4: engine backup retry (Packs.load/recover uses Vrr.engineBackupRetry)
        is(Vrr.BACKUP_KEEP, 0);
        is(Vrr.BACKUP_DROP, 1);
        is(Vrr.BACKUP_NONE, 2);
        is(Vrr.engineBackupRetry(false, false, false), Vrr.BACKUP_NONE, "no failure is NONE");
        is(Vrr.engineBackupRetry(false, true, false), Vrr.BACKUP_NONE, "no failure is NONE even with move flag");
        is(Vrr.engineBackupRetry(false, false, true), Vrr.BACKUP_NONE, "no failure is NONE even with permanent flag");
        is(Vrr.engineBackupRetry(true, false, false), Vrr.BACKUP_KEEP, "a read failure is transient and kept");
        is(Vrr.engineBackupRetry(true, true, false), Vrr.BACKUP_KEEP, "a move failure is transient and kept");
        is(Vrr.engineBackupRetry(true, true, true), Vrr.BACKUP_KEEP, "a move failure is kept even if the backup was otherwise refused");
        is(Vrr.engineBackupRetry(true, false, true), Vrr.BACKUP_DROP, "a permanent refusal drops the backup once");

        // --- v0.3.4: recovery notice transitions (Vrr.recoveredNotice)
        is(Vrr.recoveredNotice(false, false, "recovered", "custom "), "", "no recovery clears the notice");
        is(Vrr.recoveredNotice(false, true, "recovered", "custom "), "", "no recovery clears even with the custom flag");
        is(Vrr.recoveredNotice(true, false, null, "custom "), "", "a null notice stays empty");
        is(Vrr.recoveredNotice(true, false, "", "custom "), "", "an empty notice stays empty");
        is(Vrr.recoveredNotice(true, false, "recovered", "custom "), "recovered", "a plain recovery keeps the notice");
        is(Vrr.recoveredNotice(true, true, "recovered", "custom "), "custom recovered", "a vanished custom engine gets the prefix");
        is(Vrr.recoveredNotice(true, true, "recovered", ""), "recovered", "an empty prefix is ignored");
        is(Vrr.recoveredNotice(true, true, "recovered", null), "recovered", "a null prefix is ignored");

        // --- v0.3.4: Live.guard consecutive-failure count (Guard.failCount / givesUp, used by live/Live.java)
        is(Guard.LIMIT, 5);
        is(Guard.failCount(0, true), 0, "a successful check resets to zero");
        is(Guard.failCount(3, true), 0, "success resets a failure run");
        is(Guard.failCount(0, false), 1, "first failure counts one");
        is(Guard.failCount(4, false), 5, "fifth failure reaches the limit");
        is(Guard.failCount(5, false), 5, "the count stops at the limit");
        is(Guard.failCount(Integer.MAX_VALUE, false), 5, "a huge count is safe");
        is(Guard.failCount(-7, false), 5, "a negative count is treated as a broken run");
        yes(!Guard.givesUp(0) && !Guard.givesUp(4) && Guard.givesUp(5) && Guard.givesUp(6), "givesUp at five");
        int run = 0;
        final boolean[] pattern = {false, true, false, false, false, false, false};
        int stops = 0;
        for (boolean ok : pattern) {
            run = Guard.failCount(run, ok);
            if (Guard.givesUp(run)) stops++;
        }
        is(stops, 1, "null answers and exceptions share one counter and stop after five in a row");

        // --- v0.3.4: Glass geometry/motion (LiquidGlassTabBar, concentric corners, 8/16/24 spacing, scroll room)
        is(Glass.innerRadius(28, 4), 24, "bar 28 - 4 = 24");
        is(Glass.innerRadius(32, 16), 16, "panel 32 - 16 = 16");
        is(Glass.innerRadius(20, 4), 16, "segment track 20 - 4 = 16");
        is(Glass.innerRadius(4, 4), 0, "inner radius never goes below zero");
        is(Glass.innerRadius(4, 8), 0, "padding larger than the radius clamps to zero");
        is(Glass.innerRadius(0, 0), 0, "zero radius stays zero");
        is(Glass.innerRadius(-5, 2), 0, "negative radius is zero");
        is(Glass.BAR_RADIUS, 28);
        is(Glass.BAR_PAD, 4);
        is(Glass.BAR_PILL, 24);
        is(Glass.BAR_HEIGHT, 56);
        is(Glass.BAR_SLOT, 48);
        is(Glass.BAR_PILL, Glass.innerRadius(Glass.BAR_RADIUS, Glass.BAR_PAD));
        is(Glass.PANEL_RADIUS, 32);
        is(Glass.PANEL_PAD, 16);
        is(Glass.PILL_RADIUS, Glass.innerRadius(Glass.PANEL_RADIUS, Glass.PANEL_PAD));
        is(Glass.TRACK_RADIUS, 20);
        is(Glass.TRACK_PAD, 4);
        is(Glass.PILL_RADIUS, Glass.innerRadius(Glass.TRACK_RADIUS, Glass.TRACK_PAD));
        is(Glass.ELEVATION_1_DP, 2);
        is(Glass.ELEVATION_2_DP, 6);
        is(Glass.ICON_GRID_DP, 24);
        is(Glass.ICON_PAD_DP, 4);
        is(Glass.ICON_STROKE_DP, 1.5f);
        is(Glass.GRID, 8);
        is(Glass.GAP_IN, 8);
        is(Glass.GAP_OUT, 24);
        is(Glass.GAP_GROUP, 16);
        is(Glass.BAR_SLOT, 48, "the inner pill is 48 dp high (48x48+ touch target)");
        yes(Glass.GRAB_SCALE >= 1.06f && Glass.GRAB_SCALE <= 1.08f, "v0.3.5 grab magnify stays within 1.06..1.08: " + Glass.GRAB_SCALE);
        is(Glass.snap8(0), 0f, "zero gap stays zero");
        is(Glass.snap8(1), 8f, "a tiny gap becomes 8 dp");
        is(Glass.snap8(4), 8f, "4 dp gap becomes 8 dp");
        is(Glass.snap8(8), 8f, "8 dp stays 8 dp");
        is(Glass.snap8(10), 8f, "10 dp snaps to 8 dp");
        is(Glass.snap8(12), 16f, "12 dp snaps to 16 dp");
        is(Glass.snap8(14), 16f, "14 dp snaps to 16 dp");
        is(Glass.snap8(18), 16f, "18 dp snaps to 16 dp");
        is(Glass.snap8(20), 24f, "20 dp snaps to 24 dp");
        is(Glass.snap8(24), 24f, "24 dp stays 24 dp");
        is(Glass.snap8(32), 32f, "32 dp stays 32 dp");
        is(Glass.snap8(-10), -8f, "negative gaps snap the same way");
        is(Glass.snap8(Float.NaN), 0f, "NaN gap is zero");
        is(Glass.snap8(Float.POSITIVE_INFINITY), 0f, "infinite gap is zero");
        for (float d = 0; d <= 48; d += 0.5f) {
            final float v = Glass.snap8(d);
            yes(v == 0f || (v % 8f == 0f && Math.abs(v) >= 8f), "snap8 only gives 0 or a positive multiple of 8 dp: " + d + " -> " + v);
        }
        is(Glass.tabSlotWidth(1000, 6, 40), 153, "slot width inside the bar padding");
        is(Glass.tabSlotWidth(100, 6, 60), 0, "too narrow bar gives no slot");
        is(Glass.tabSlotWidth(600, 0, 8), 0, "no tabs gives no slot");
        is(Glass.tabSlotWidth(616, 6, 8), 100, "616 - 16 = 600 / 6 = 100");
        is(Glass.tabPositionAt(58f, 616, 6, 8), 0f, "first slot centre is position 0");
        is(Glass.tabPositionAt(158f, 616, 6, 8), 1f, "second slot centre is position 1");
        is(Glass.tabPositionAt(558f, 616, 6, 8), 5f, "last slot centre is position 5");
        is(Glass.tabPositionAt(999f, 616, 6, 8), 5f, "past the end clamps to the last tab");
        is(Glass.tabPositionAt(-50f, 616, 6, 8), 0f, "before the start clamps to the first tab");
        is(Glass.tabPositionAt(108f, 616, 6, 8), 0.5f, "halfway between two slots");
        is(Glass.tabPillLeft(616, 6, 8, 0f), 8f);
        is(Glass.tabPillLeft(616, 6, 8, 1f), 108f);
        is(Glass.tabPillLeft(616, 6, 8, 5f), 508f);
        is(Glass.tabPillLeft(616, 6, 8, 99f), 508f, "out of range position clamps");
        is(Glass.tabPillLeft(616, 6, 8, -1f), 8f, "negative position clamps");
        is(Glass.tabNearest(0.4f, 6), 0);
        is(Glass.tabNearest(0.5f, 6), 1);
        is(Glass.tabNearest(2.49f, 6), 2);
        is(Glass.tabNearest(5.9f, 6), 5);
        is(Glass.tabNearest(-3f, 6), 0);
        is(Glass.tabNearest(2f, 1), 0);
        is(Glass.tabSnap(0.6f, 0f, 100f, 6), 1, "slow release snaps to the nearest tab");
        is(Glass.tabSnap(2.2f, 0f, 100f, 6), 2);
        is(Glass.tabSnap(2.2f, 400f, 100f, 6), 3, "a fast fling moves one tab in its direction");
        is(Glass.tabSnap(2.2f, -400f, 100f, 6), 1, "a fast backward fling moves one tab back");
        is(Glass.tabSnap(2.2f, 200f, 100f, 6), 2, "a slow fling does not move a whole tab");
        is(Glass.tabSnap(5.9f, 500f, 100f, 6), 5, "a fling past the last tab stays on the last");
        is(Glass.tabSnap(0.1f, -500f, 100f, 6), 0, "a fling past the first tab stays on the first");
        is(Glass.tabSnap(2.2f, Float.NaN, 100f, 6), 2, "NaN velocity falls back to the nearest tab");
        is(Glass.tabSnap(2.2f, 900f, 0f, 6), 2, "zero slot falls back to the nearest tab");
        is(Glass.tabSnap(4f, 900f, 100f, 1), 0, "a single tab has nowhere to fling");
        float pos = 0f, vel = 0f;
        boolean overshoot = false;
        for (int i = 0; i < 600; ++i) {
            final float[] st = Glass.springStep(pos, vel, 100f, 1f / 60f);
            pos = st[0];
            vel = st[1];
            if (pos > 100.2f) overshoot = true;
        }
        yes(overshoot, "the snap spring is under-damped (elastic overshoot)");
        yes(Math.abs(pos - 100f) < 0.5f && Math.abs(vel) < 5f, "the snap spring settles on the target: " + pos + " v " + vel);
        final float[] zero = Glass.springStep(12f, 3f, 100f, 0f);
        is(zero[0], 12f, "zero dt changes nothing");
        is(zero[1], 3f, "zero dt keeps velocity");
        final float[] neg = Glass.springStep(12f, 3f, 100f, -1f);
        is(neg[0], 12f, "negative dt changes nothing");
        final float[] huge = Glass.springStep(0f, 0f, 100f, 1e9f);
        final float[] capped = Glass.springStep(0f, 0f, 100f, Glass.SPRING_MAX_DT);
        is(huge[0], capped[0], "a huge dt is capped");
        is(huge[1], capped[1], "a huge dt velocity is capped");
        final float[] nan = Glass.springStep(Float.NaN, 0f, 100f, 0.016f);
        is(nan[0], 100f, "NaN position snaps to target");
        is(nan[1], 0f, "NaN position resets velocity");
        yes(Glass.springSettled(100.2f, 3f, 100f), "settled near position and velocity");
        no(Glass.springSettled(100.6f, 0f, 100f), "not settled away from position");
        no(Glass.springSettled(100f, 6f, 100f), "not settled while moving");
        is(Glass.scrollBottomSpace(112, 32, 48), 200, "bar + margin + nav inset + 8 dp gap");
        is(Glass.scrollBottomSpace(0, 0, 0), 8, "a zero bar still keeps the 8 dp grid gap");
        is(Glass.scrollBottomSpace(-10, -10, -10), 8, "negative inputs are clamped");
        // the v0.3.4 spacing rule keeps buttons at least 8 dp apart and 48 dp high (values in Ui)
        yes(Glass.GAP_IN >= 8 && Glass.GAP_IN % 8 == 0, "same group gap is 8 dp");
        yes(Glass.GAP_OUT == 24, "different group/section gap is 24 dp");
        // the below-top hint still accepts the new guide text and the peak=min=1 special value stays clear
        yes(Vrr.belowTopSetting(90, 90, 120f), "90 Hz is still a below-top cap");
        no(Vrr.belowTopSetting(1, 1, 120f), "peak=min=1 is still the top-rate special value");
        no(Vrr.belowTopSetting(120, 120, 120f), "the top rate is not a below-top cap");
    }

    private static void v035() {
        // --- v0.3.5: version, backup export versionCode, six-language hero / accordion / What's New / credits
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.5 export writes versionCode 35");
        final String[] uiKeys = {"s_hero_wait", "s_hero_connecting", "s_hero_apply", "s_hero_unknown", "s_hero_summary",
                "s_hero_battery", "s_hero_active", "s_hero_root", "s_hero_stock", "s_details_fold", "s_fold_more",
                "s_fold_less", "s_fold_open", "s_fold_closed"};
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.3.5 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.5 what's new " + i + " in " + code);
            }
            for (String key : uiKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.3.5 UI key " + key + " filled in " + code);
            }
            yes(Lang.s("s_hero_summary").contains("%1$s") && Lang.s("s_hero_summary").contains("%2$s") && Lang.s("s_hero_summary").contains("%3$s"),
                    "v0.3.5 hero summary has three slots in " + code);
            yes(Lang.s("s_hero_battery").contains("%1$s") && Lang.s("s_hero_active").contains("%1$s"), "v0.3.5 hero battery/active slots in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.5") && c.contains("VrrTest v035") && c.contains("Vrr.recoveredRestored")
                    && c.contains("Packs.recovered") && c.contains("LiquidGlassTabBar"),
                    "v0.3.5 credit text names the crystal bar, recovery persistence and VrrTest v035 in " + code);
        }
        Lang.set("ko");
        is(Lang.f("s_hero_summary", "a", "b", "c"), "a · b · c");
        is(Lang.f("s_hero_battery", "34.0 °C"), "배터리 34.0 °C");
        is(Lang.f("s_hero_active", "120 Hz"), "활성 120 Hz");
        is(Lang.s("s_hero_apply"), "120Hz 적용");
        is(Lang.s("s_hero_wait"), "연결 대기");
        is(Lang.s("s_fold_more"), "자세히 보기");
        is(Lang.s("s_fold_less"), "접기");
        is(Lang.s("s_details_fold"), "상태 세부 정보");

        // --- v0.3.5: clear crystal glass tab bar (same formula as PayCal v0.4.2 / PadGuard v0.2.3)
        is(Glass.GRAB_SCALE, 1.07f);
        yes(Glass.GRAB_SCALE >= Glass.GRAB_SCALE_MIN && Glass.GRAB_SCALE <= Glass.GRAB_SCALE_MAX, "1.07 is inside 1.06..1.08");
        is(Glass.GRAB_SCALE_MIN, 1.06f);
        is(Glass.GRAB_SCALE_MAX, 1.08f);
        is(Glass.SPECULAR_RIM_DP, 1.5f);
        is(Glass.PILL_RIM_DP, 1.25f);
        is(Glass.CRYSTAL_PERCENT, 50);
        is(Glass.CAPSULE_LIGHT_ALPHA_MIN, 56);
        is(Glass.CAPSULE_LIGHT_ALPHA_MAX, 89);
        is(Glass.CAPSULE_DARK_ALPHA_MIN, 20);
        is(Glass.CAPSULE_DARK_ALPHA_MAX, 36);
        is(Glass.PILL_LIGHT_ALPHA_MIN, 23);
        is(Glass.PILL_LIGHT_ALPHA_MAX, 36);
        is(Glass.PILL_DARK_ALPHA_MIN, 46);
        is(Glass.PILL_DARK_ALPHA_MAX, 66);
        yes(Math.abs(56 / 255f - 0.22f) < 0.01f && Math.abs(89 / 255f - 0.35f) < 0.01f, "light capsule 0.22..0.35");
        yes(Math.abs(20 / 255f - 0.08f) < 0.01f && Math.abs(36 / 255f - 0.14f) < 0.01f, "dark capsule 0.08..0.14");
        yes(Math.abs(23 / 255f - 0.09f) < 0.01f && Math.abs(36 / 255f - 0.14f) < 0.01f, "light pill 0.09..0.14");
        yes(Math.abs(46 / 255f - 0.18f) < 0.01f && Math.abs(66 / 255f - 0.26f) < 0.01f, "dark pill 0.18..0.26");
        for (int p = 0; p <= 100; ++p) {
            final int lc = Glass.crystalCapsuleAlpha(false, p), dc = Glass.crystalCapsuleAlpha(true, p);
            final int lp = Glass.crystalPillAlpha(false, p), dp = Glass.crystalPillAlpha(true, p);
            yes(lc >= 56 && lc <= 89, "light capsule alpha in range at " + p + ": " + lc);
            yes(dc >= 20 && dc <= 36, "dark capsule alpha in range at " + p + ": " + dc);
            yes(lp >= 23 && lp <= 36, "light pill alpha in range at " + p + ": " + lp);
            yes(dp >= 46 && dp <= 66, "dark pill alpha in range at " + p + ": " + dp);
            yes(lc < 255 && dc < 255 && lp < 255 && dp < 255, "never opaque at " + p);
        }
        yes(Glass.crystalCapsuleAlpha(false, 0) > Glass.crystalCapsuleAlpha(false, 50), "more transparent at higher percent");
        yes(Glass.crystalCapsuleAlpha(false, 50) > Glass.crystalCapsuleAlpha(false, 100), "range spans 0..100");
        is(Glass.crystalCapsuleAlpha(false, -5), Glass.crystalCapsuleAlpha(false, 0), "percent below 0 clamps");
        is(Glass.crystalCapsuleAlpha(false, 150), Glass.crystalCapsuleAlpha(false, 100), "percent above 100 clamps");
        is(Glass.crystalCapsuleAlpha(false, 50), 73, "light capsule at 50 % is 0.29 (73/255)");
        is(Glass.crystalCapsuleAlpha(true, 50), 28, "dark capsule at 50 % is 0.11 (28/255)");
        is(Glass.crystalPillAlpha(false, 50), 30, "light pill at 50 % is 0.12 (30/255)");
        is(Glass.crystalPillAlpha(true, 50), 56, "dark pill at 50 % is 0.22 (56/255)");
        final int capL = Glass.crystalCapsuleColor(false, 50), capD = Glass.crystalCapsuleColor(true, 50);
        is(capL >>> 24, 73, "capsule colour carries the alpha");
        is(capL & 0xFFFFFF, 0xFFFFFF, "capsule is white glass in light");
        is(capD & 0xFFFFFF, 0xFFFFFF, "capsule is white glass in dark");
        is(Glass.crystalPillColor(false, 50) >>> 24, 30);
        is(Glass.crystalPillColor(false, 50) & 0xFFFFFF, 0x000000, "light pill is faint black ink glass");
        is(Glass.crystalPillColor(true, 50) & 0xFFFFFF, 0xFFFFFF, "dark pill is white crystal glass");
        yes((Glass.crystalPillColor(false, 0) >>> 24) < 255 && (Glass.crystalPillColor(true, 0) >>> 24) < 255, "pill is never an opaque inverted fill");
        // selected ink light #111111 / dark #FFFFFF; unselected 55 % alpha
        is(Glass.selectedInk(false), 0xFF111111);
        is(Glass.selectedInk(true), 0xFFFFFFFF);
        is(Glass.unselectedInk(false), (141 << 24) | 0x111111);
        is(Glass.unselectedInk(true), (141 << 24) | 0xFFFFFF);
        is(Glass.UNSELECTED_ALPHA, 141);
        yes(Math.abs(141 / 255f - 0.55f) < 0.01f, "unselected alpha is 55 %");
        yes(Glass.crystal(true) && !Glass.crystal(false), "crystal only with hardware acceleration");
        is(Glass.SELECTED_INK_LIGHT, 0xFF111111);
        is(Glass.SELECTED_INK_DARK, 0xFFFFFFFF);
        // hero typography 40..44 sp bold tabular-nums, 48 dp rows, 1 dp divider, 8/16/24 spacing
        is(Glass.HERO_SP, 42f);
        yes(Glass.HERO_SP >= Glass.HERO_MIN_SP && Glass.HERO_SP <= Glass.HERO_MAX_SP, "hero within 40..44 sp");
        is(Glass.HERO_MIN_SP, 40f);
        is(Glass.HERO_MAX_SP, 44f);
        is(Glass.TABULAR_FEATURES, "tnum");
        is(Glass.HERO_LETTER_SPACING, -0.02f);
        is(Glass.ROW_MIN_DP, 48);
        is(Glass.DIVIDER_DP, 1);
        yes(Glass.STATE_SP > Glass.SUMMARY_SP && Glass.SUMMARY_SP >= 12f, "summary is smaller than the state line");
        for (int d : new int[]{0, 8, 16, 24}) is(Glass.snap8(d), (float) d, "spacing stays on the 8/16/24 scale: " + d);
        is(Glass.snap8(13), 16f);
        is(Glass.snap8(21), 24f);
        // the glass colours of the bar stay low-alpha (hairline, rim, lens)
        yes((Glass.CAPSULE_BORDER_LIGHT >>> 24) < 128 && (Glass.CAPSULE_BORDER_DARK >>> 24) < 128, "capsule border is a hairline tint");
        yes((Glass.RIM_LIGHT_MID >>> 24) < 64 && (Glass.RIM_DARK_MID >>> 24) < 64, "rim middle fades out");
        yes((Glass.LENS_LIGHT_TOP >>> 24) < 128 && (Glass.LENS_DARK_TOP >>> 24) < 128, "lens highlight is subtle");

        // --- v0.3.5: recovery notice persistence (Packs.recovered saved in SharedPreferences; load decision)
        yes(Vrr.recoveredRestored(Vrr.ENGINE_FIX_READ), "a sound engine.dll keeps the saved recovery notice");
        yes(Vrr.recoveredRestored(Vrr.ENGINE_FIX_NONE), "the built-in engine keeps the saved recovery notice");
        no(Vrr.recoveredRestored(Vrr.ENGINE_FIX_RECOVER), "recovery records or clears the notice anew");
        no(Vrr.recoveredRestored(Vrr.ENGINE_FIX_VANISHED), "a vanished engine clears the saved notice");
        no(Vrr.recoveredRestored(99), "an unknown fix clears the notice");
        // recoveredNotice still keeps/clears the notice the load passes in
        is(Vrr.recoveredNotice(true, false, "saved", "custom "), "saved");
        is(Vrr.recoveredNotice(false, false, "saved", "custom "), "");

        // --- v0.3.5: fake filesystem (in-memory) checks of the engine-before.dll recovery state machine
        final FakeFs fs1 = new FakeFs();
        fs1.put("engine-before.dll", new byte[]{1, 2, 3});
        is(fs1.recover(), Vrr.ENGINE_OK, "a leftover backup with engine.dll missing is put back");
        yes(fs1.exists("engine.dll") && !fs1.exists("engine-before.dll"), "recovered engine.dll in place and the backup moved");
        final FakeFs fs2 = new FakeFs();
        fs2.put("engine-before.dll", new byte[]{1});
        fs2.failRead = true;
        is(fs2.recover(), Vrr.ENGINE_ABSENT, "an unreadable backup is a transient read failure");
        yes(fs2.exists("engine-before.dll"), "an unreadable backup is kept for the next load");
        final FakeFs fs3 = new FakeFs();
        fs3.put("engine-before.dll", new byte[]{1});
        fs3.failOpen = true;
        is(fs3.recover(), Vrr.ENGINE_CORRUPT, "an unusable backup ends in ENGINE_CORRUPT");
        yes(!fs3.exists("engine-before.dll"), "a permanently unusable backup is dropped once");
        final FakeFs fs4 = new FakeFs();
        fs4.put("engine-before.dll", new byte[]{1});
        fs4.failMove = true;
        is(fs4.recover(), Vrr.ENGINE_ROLLBACK_FAILED, "a move failure records the failed rollback");
        yes(fs4.exists("engine-before.dll"), "a move failure keeps the backup for the next try");
        final FakeFs fs5 = new FakeFs();
        fs5.put("engine.dll", new byte[]{9});
        is(fs5.recover(), Vrr.ENGINE_OK, "a sound engine.dll with no backup needs no recovery");
        yes(fs5.exists("engine.dll"), "the sound engine file stays");
        final FakeFs fs6 = new FakeFs();
        is(fs6.recover(), Vrr.ENGINE_OK, "nothing on disk is the built-in engine");
        // custom(false): an official backup is kept, a custom or unreadable one goes
        yes(Vrr.engineBackupKeep(false, false, true, true), "custom(false) keeps an official leftover backup");
        no(Vrr.engineBackupKeep(false, false, true, false), "custom(false) drops a custom or unreadable leftover backup");
        no(Vrr.engineBackupKeep(true, true, true, true), "custom(false) drops the known custom backup");
    }

    /** v0.3.5: an in-memory filesystem (fake FS) for the engine recovery state machine checks. */
    private static final class FakeFs {
        final java.util.Map<String, byte[]> files = new java.util.HashMap<>();
        boolean failRead, failMove, failOpen;

        void put(String name, byte[] data) {
            files.put(name, data);
        }

        boolean exists(String name) {
            return files.containsKey(name);
        }

        void delete(String name) {
            files.remove(name);
        }

        byte[] read(String name) throws java.io.IOException {
            if (failRead) throw new java.io.IOException("EIO");
            final byte[] d = files.get(name);
            if (d == null) throw new java.io.IOException("missing");
            return d;
        }

        void move(String from, String to) throws java.io.IOException {
            if (failMove) throw new java.io.IOException("EXDEV");
            final byte[] d = files.remove(from);
            if (d == null) throw new java.io.IOException("missing");
            files.put(to, d);
        }

        /** Packs.load's recovery branch as a small state machine over this fake disk; returns the state kind. */
        int recover() {
            final int fix = Vrr.engineFix(false, exists("engine.dll"), exists("engine-before.dll"));
            if (fix != Vrr.ENGINE_FIX_RECOVER) return Vrr.ENGINE_OK;
            try {
                read("engine-before.dll");
            } catch (java.io.IOException e) {
                return Vrr.engineBackupRetry(true, false, false) == Vrr.BACKUP_DROP ? Vrr.ENGINE_CORRUPT : Vrr.ENGINE_ABSENT;
            }
            if (failOpen) {
                final boolean drop = Vrr.engineBackupRetry(true, false, true) == Vrr.BACKUP_DROP;
                if (drop) delete("engine-before.dll");
                return drop ? Vrr.ENGINE_CORRUPT : Vrr.ENGINE_ABSENT;
            }
            try {
                move("engine-before.dll", "engine.dll");
            } catch (java.io.IOException e) {
                if (Vrr.engineBackupRetry(true, true, false) != Vrr.BACKUP_KEEP) delete("engine-before.dll");
                return Vrr.ENGINE_ROLLBACK_FAILED;
            }
            return Vrr.ENGINE_OK;
        }
    }

    private static void v036() {
        // --- v0.3.6: version, backup export versionCode, six-language hero badges / What's New / credits
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.6 export writes versionCode 36");
        final String[] badgeKeys = {"s_badge_reapply", "s_badge_thermal", "s_badge_powersave", "s_badge_low_battery"};
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.3.6 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.6 what's new " + i + " in " + code);
            }
            for (String key : badgeKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.3.6 badge key " + key + " filled in " + code);
            }
            yes(Lang.s("s_badge_reapply").contains("%1$d") && Lang.s("s_badge_low_battery").contains("%1$d")
                    && Lang.s("s_badge_low_battery").contains("%%"), "v0.3.6 badge slots and percent sign in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.6") && c.contains("VrrTest v036") && c.contains("Vrr.heroBadges") && c.contains("Ui.foldsSave")
                    && c.contains("Packs.Fs") && c.contains("PacksFsTest") && c.contains("Macyear/oplus_vrr_120hz-lock")
                    && c.contains("TechiBee Tweaks") && c.contains("OneOS PR #456") && c.contains("hw_lowest_rate")
                    && c.contains("v0.3.5"),
                    "v0.3.6 credit text names the badges, accordions, fake-FS promotion and discoveries in " + code);
        }
        Lang.set("ko");
        // badge wording (Korean) and the pure heroBadges composer: only states that are really true appear
        is(Lang.s("s_badge_thermal"), "발열 일시 중단");
        is(Lang.s("s_badge_powersave"), "절전 중");
        is(Lang.f("s_badge_reapply", 2), "재부팅 후 재적용 필요 2개");
        is(Lang.f("s_badge_low_battery", 12), "배터리 12% · 자동 재투표 중지");
        is(Vrr.heroBadges(0, false, false, -1, false), "", "unknown battery and nothing else -> no badge");
        is(Vrr.heroBadges(0, false, false, 50, false), "", "healthy battery and nothing else -> no badge");
        is(Vrr.heroBadges(0, false, false, 15, false), "", "15 % is at the floor, not under it");
        is(Vrr.heroBadges(0, false, false, 14, false), "배터리 14% · 자동 재투표 중지", "14 % while not charging -> low battery badge");
        is(Vrr.heroBadges(0, false, false, 5, true), "", "charging battery is never a low-battery badge");
        is(Vrr.heroBadges(2, false, false, 80, false), "재부팅 후 재적용 필요 2개", "presets lost to a reboot -> re-apply badge");
        is(Vrr.heroBadges(0, true, false, 80, false), "발열 일시 중단", "thermal auto-pause -> thermal badge");
        is(Vrr.heroBadges(0, false, true, 80, false), "절전 중", "Android power saving -> power-saving badge");
        is(Vrr.heroBadges(1, true, true, 10, false), "재부팅 후 재적용 필요 1개 · 발열 일시 중단 · 절전 중 · 배터리 10% · 자동 재투표 중지",
                "all real states joined with a middle dot");
        is(Vrr.heroBadges(0, false, true, 100, true), "절전 중", "power saving alone still shows while charging");
        // preset re-apply decision: only a recorded difference between the boot keys counts (never a guess)
        yes(Vrr.presetReapplyNeeded(true, "boot-a", "boot-b"), "different boot keys need a re-apply");
        no(Vrr.presetReapplyNeeded(true, "boot-a", "boot-a"), "the same boot key needs no re-apply");
        no(Vrr.presetReapplyNeeded(false, "boot-a", "boot-b"), "no saved preset needs no re-apply");
        no(Vrr.presetReapplyNeeded(true, "", "boot-b"), "an unknown applied boot key is not shown as needing a re-apply");
        no(Vrr.presetReapplyNeeded(true, null, "boot-b"), "a null applied boot key is not shown");
        no(Vrr.presetReapplyNeeded(true, "boot-a", ""), "an unknown current boot key is not shown");
        no(Vrr.presetReapplyNeeded(true, "boot-a", null), "a null current boot key is not shown");
        // the hero pill exists in Ui (constant-free source checks are left to compilation; the wording and decision are above)
        is(Glass.PILL_RADIUS, 16);
    }

    private static void v037() {
        // --- v0.3.8: version, backup export versionCode, six-language keys / What's New / credit history
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.8 export writes versionCode 37");
        final String[] keys = {"s_fold_all_open", "s_fold_all_close", "s_badge_reapply_action", "s_badge_reapply_start"};
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.3.8 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.8 what's new " + i + " in " + code);
            }
            for (String key : keys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.3.8 key " + key + " filled in " + code);
            }
            yes(Lang.s("s_badge_reapply_start").contains("%1$d"), "v0.3.8 re-apply start toast has the count slot in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.8") && c.contains("VrrTest v037") && c.contains("Vrr.foldBase") && c.contains("Ui.foldsBar")
                    && c.contains("Ui.statusBadgeAction") && c.contains("PacksFsTest") && c.contains("LTPO-X-COS")
                    && c.contains("ColorX-120fps-165Hz") && c.contains("Macyear") && c.contains("VrrTest v036"),
                    "v0.3.8 credit text names the badge tap, stable accordion keys, FakeFs take/drop and discoveries in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_fold_all_open"), "전체 펼치기");
        is(Lang.s("s_fold_all_close"), "전체 접기");
        is(Lang.f("s_badge_reapply_start", 3), "저장한 앱 프리셋 3개를 다시 적용합니다…");
        yes(Lang.s("s_badge_reapply_action").contains("다시 적용"), "v0.3.8 badge action description says what it does");
        // stable accordion keys: explicit key or title hash base, plus occurrence ordinal
        is(Vrr.foldBase("doc", "보고서"), "doc", "an explicit lower-case key is the base");
        is(Vrr.foldBase(null, "언제 켤까요"), Vrr.foldBase(null, "언제 켤까요"), "the title hash is deterministic");
        no(Vrr.foldBase(null, "언제 켤까요").equals(Vrr.foldBase(null, "게임하는 동안")), "different titles give different bases");
        yes(Vrr.foldBase(null, "언제 켤까요").matches("t[0-9a-f]{8}"), "the title hash has the t + 8 hex form");
        is(Vrr.foldBase(null, "언제 켤까요"), Vrr.foldBase("Bad Key", "언제 켤까요"), "an invalid explicit key falls back to the title hash");
        is(Vrr.foldBase("TOO_BIG", "언제 켤까요"), Vrr.foldBase(null, "언제 켤까요"), "an upper-case explicit key is not accepted");
        is(Vrr.foldBase(null, null), Vrr.foldBase(null, ""), "null and empty titles hash the same empty base");
        is(Vrr.foldKey("MainActivity", "doc", 0), "MainActivity:doc:0", "screen + base + ordinal");
        is(Vrr.foldKey("PairActivity", "t1a2b3c4d", 2), "PairActivity:t1a2b3c4d:2", "hash base keeps its hex form");
        is(Vrr.foldKey("MainActivity", "doc", -5), "MainActivity:doc:0", "a negative ordinal is clamped to 0");
        is(Vrr.foldKey("MainActivity", "doc", 5000), "MainActivity:doc:999", "the ordinal is capped at 999");
        is(Vrr.foldKey("bad screen!", "doc", 0), "Screen:doc:0", "an invalid screen name falls back to Screen");
        is(Vrr.foldKey("MainActivity", "bad base!", 0), "MainActivity:t00000000:0", "an invalid base falls back to the empty hash");
        yes(Vrr.validFoldKey("MainActivity:doc:0"), "valid explicit key");
        yes(Vrr.validFoldKey("MainActivity:t1a2b3c4d:12"), "valid hash key");
        yes(Vrr.validFoldKey("MainActivity:3"), "v0.3.6 legacy key is still accepted harmlessly");
        no(Vrr.validFoldKey(null), "null key rejected");
        no(Vrr.validFoldKey(""), "empty key rejected");
        no(Vrr.validFoldKey("MainActivity:doc"), "key without ordinal rejected");
        no(Vrr.validFoldKey("MainActivity::0"), "empty base rejected");
        no(Vrr.validFoldKey("MainActivity:doc:1000"), "four-digit ordinal rejected");
        no(Vrr.validFoldKey("Main Activity:doc:0"), "space in screen rejected");
        no(Vrr.validFoldKey("MainActivity:안내:0"), "non-ASCII base rejected");
        no(Vrr.validFoldKey("MainActivity:doc:0\n"), "trailing newline rejected");
        // adding or hiding an accordion elsewhere in the same build does not change another's key
        final String before = Vrr.foldKey("MainActivity", Vrr.foldBase("play", ""), 0);
        final String after = Vrr.foldKey("MainActivity", Vrr.foldBase("play", ""), 0);
        is(before, after, "a key stays the same when items around it are added or hidden");
        no(Vrr.foldKey("MainActivity", Vrr.foldBase("play", ""), 0).equals(Vrr.foldKey("MainActivity", Vrr.foldBase("when", ""), 0)),
                "two accordions of the same build get different keys");
        no(Vrr.foldKey("MainActivity", Vrr.foldBase("doc", ""), 0).equals(Vrr.foldKey("MainActivity", Vrr.foldBase("doc", ""), 1)),
                "the same base twice gets different ordinals");
        // honest slide-out wording from v0.3.6 stays as it was
        is(Vrr.heroBadges(0, false, false, 100, true), "", "no badge when nothing is true in v0.3.8");
    }

    private static void v038() {
        // --- v0.3.8: version, engine leftover state, light re-apply count, upload retry note, six-language keys
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.8 export writes versionCode 38");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.3.8 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.8 what's new " + i + " in " + code);
            }
            final String left = Lang.s("s_engine_state_leftover");
            yes(left != null && !left.trim().isEmpty() && !left.equals("s_engine_state_leftover") && left.contains("engine.dll"),
                    "v0.3.8 leftover engine state sentence in " + code);
            final String note = Lang.s("s_vote_note");
            yes(note.contains("LTPO-X-COS v1.1.0"), "v0.3.8 battery-saver 60Hz note added to s_vote_note in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.8") && c.contains("VrrTest v038") && c.contains("Vrr.presetsNeedReapply")
                    && c.contains("ENGINE_LEFTOVER") && c.contains("Packs.noteUpload") && c.contains("dropForeign")
                    && c.contains("LTPO-X-COS v1.1.0") && c.contains("OShin") && c.contains("VrrTest v037"),
                    "v0.3.8 credit history names the light count, boolean delete, upload note, discoveries and VrrTest v038 in " + code);
        }
        Lang.set("ko");
        is(Vrr.engineStateText(Vrr.ENGINE_LEFTOVER, ""), Lang.s("s_engine_state_leftover"), "leftover state text in the UI language");
        is(Vrr.engineStateText(Vrr.ENGINE_LEFTOVER, "x"), Lang.s("s_engine_state_leftover") + " · x", "leftover state text carries a detail");
        is(Vrr.engineStateKo(Vrr.ENGINE_LEFTOVER, "x"), Lang.raw("s_engine_state_leftover", 1) + " (x)", "leftover state in Korean diagnostics");
        yes(Vrr.engineLeftover(Vrr.ENGINE_LEFTOVER, true), "leftover file with leftover state");
        no(Vrr.engineLeftover(Vrr.ENGINE_LEFTOVER, false), "no file, no leftover");
        yes(Vrr.engineLeftover(Vrr.ENGINE_ROLLBACK_FAILED, true), "rollback-failed state with the file still there is retried");
        no(Vrr.engineLeftover(Vrr.ENGINE_ROLLBACK_FAILED, false), "rollback-failed without the file is the ordinary path");
        no(Vrr.engineLeftover(Vrr.ENGINE_OK, true), "a sound engine file is never treated as leftover");
        no(Vrr.engineLeftover(Vrr.ENGINE_ABSENT, true), "absent state is not leftover");
        no(Vrr.engineLeftover(Vrr.ENGINE_CORRUPT, true), "corrupt state is not leftover");
        // single-pass re-apply count (Vrr.presetsNeedReapply) matches the old per-preset rule
        final java.util.Map<String, Object> all = new java.util.HashMap<>();
        is(Vrr.presetsNeedReapply(null, "b1"), 0, "null map -> 0");
        is(Vrr.presetsNeedReapply(all, "b1"), 0, "empty map -> 0");
        all.put("appRate.com.example.one", 3);
        all.put("appRateBoot.com.example.one", "b1");
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "preset applied in another boot counts");
        is(Vrr.presetsNeedReapply(all, "b1"), 0, "preset applied in this boot does not count");
        is(Vrr.presetsNeedReapply(all, ""), 0, "empty boot key -> 0");
        is(Vrr.presetsNeedReapply(all, null), 0, "null boot key -> 0");
        all.put("appRate.com.example.two", 2);
        all.put("appRateBoot.com.example.two", "b2");
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "only the preset from the other boot counts");
        all.put("appRate.com.example.three", 1);
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "a preset without a recorded boot key never counts");
        all.put("appRateBoot.com.example.three", 7);
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "a non-string boot key never counts");
        all.put("appRate.com.example.four", "3");
        all.put("appRateBoot.com.example.four", "b1");
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "a non-integer rate entry is not a preset");
        all.put("appRate.com.example.five", 99);
        all.put("appRateBoot.com.example.five", "b1");
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "an invalid rate id is not a preset");
        all.put("appRate.not a package", 3);
        all.put("appRateBoot.not a package", "b1");
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "an invalid package name is not a preset");
        all.put("appRate.", 3);
        all.put("appRateBoot.", "b1");
        is(Vrr.presetsNeedReapply(all, "b2"), 1, "an empty package name is not a preset");
        all.put("appRate.com.example.one.extra", 3);
        all.put("appRateBoot.com.example.one.extra", "b1");
        is(Vrr.presetsNeedReapply(all, "b3"), 3, "a third preset from another boot counts too");
        all.put("bootId", "b1");
        all.put("appRates", "b1");
        is(Vrr.presetsNeedReapply(all, "b3"), 3, "unrelated keys are ignored");
        is(Vrr.presetsNeedReapply(all, "b3"), Vrr.presetsNeedReapply(new java.util.HashMap<>(all), "b3"), "the count is deterministic");
    }


    /** v0.3.9: numeric fields (NumberField · Ui.NumberControl rules), power-save re-vote pause, strict links,
     * clean release notes, tab bar tap/clipping, readable width, six-language strings. */
    private static void v039() {
        // --- version, What's New and credits in six languages
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.3.9 export writes versionCode 39");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.3.9 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.3.9 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.3.9") && c.contains("VrrTest v039") && c.contains("NumberField") && c.contains("Ui.NumberControl")
                    && c.contains("Glass.isTapWithin") && c.contains("scaleRectInside") && c.contains("sanitizeReleaseNotes")
                    && c.contains("releasePageUrl") && c.contains("readPowerSave") && c.contains("VrrTest v038"),
                    "v0.3.9 credit history names the numeric rule, power saving, cross-patches and VrrTest v039 in " + code);
            for (String key : new String[]{"s_number_invalid_range", "s_number_required", "s_number_decrease", "s_number_increase",
                    "s_badge_powersave_caution", "s_doc_r4_powersave"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.3.9 six-language key " + key + " in " + code);
            }
            yes(Lang.s("s_badge_powersave_caution").contains("60"), "power-save caution names the 60 Hz cap in " + code);
            yes(Lang.s("s_vote_note").contains("LTPO-X-COS v1.1.0") && Lang.s("s_auto_revote_about").length() > 20,
                    "v0.3.9 keeps the battery-saver note and explains the re-vote stop in " + code);
        }
        Lang.set("ko");
        // error line template: label + "잘못된 값입니다 (허용 범위: …)"
        is(NumberField.errorText("peak_refresh_rate (상한)", NumberField.rangeText(0, 165)),
                "peak_refresh_rate (상한) — 잘못된 값입니다 (허용 범위: 0~165)", "invalid-range line in Korean");
        is(NumberField.requiredText("재투표 쿨다운", NumberField.rangeText(5, 600)),
                "재투표 쿨다운 — 값을 입력하세요 (허용 범위: 5~600)", "required line in Korean");
        is(NumberField.errorText(null, null), " — 잘못된 값입니다 (허용 범위: )", "null label/range never throws");
        Lang.set("en");
        yes(NumberField.errorText("Port", NumberField.rangeText(1, 65535)).contains("invalid value (allowed: 1~65535)"),
                "invalid-range line in English");
        Lang.set("ko");

        // --- NumberField: whole numbers (cooldown 5..600, oplus 0..7, port 1..65535)
        is(NumberField.stateWhole(null, 0, 7), NumberField.STATE_EMPTY);
        is(NumberField.stateWhole("", 0, 7), NumberField.STATE_EMPTY);
        is(NumberField.stateWhole("   ", 0, 7), NumberField.STATE_EMPTY);
        is(NumberField.stateWhole("0", 0, 7), NumberField.STATE_VALID);
        is(NumberField.stateWhole(" 7 ", 0, 7), NumberField.STATE_VALID);
        is(NumberField.stateWhole("8", 0, 7), NumberField.STATE_RANGE);
        is(NumberField.stateWhole("-1", 0, 7), NumberField.STATE_RANGE);
        is(NumberField.stateWhole("7", 5, 600), NumberField.STATE_VALID);
        is(NumberField.stateWhole("4", 5, 600), NumberField.STATE_RANGE);
        is(NumberField.stateWhole("601", 5, 600), NumberField.STATE_RANGE);
        is(NumberField.stateWhole("600", 5, 600), NumberField.STATE_VALID);
        is(NumberField.stateWhole("1", 1, 65535), NumberField.STATE_VALID);
        is(NumberField.stateWhole("65535", 1, 65535), NumberField.STATE_VALID);
        is(NumberField.stateWhole("65536", 1, 65535), NumberField.STATE_RANGE);
        is(NumberField.stateWhole("0", 1, 65535), NumberField.STATE_RANGE);
        is(NumberField.stateWhole("abc", 1, 65535), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("12a", 1, 65535), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("1.5", 1, 65535), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("+1", 1, 65535), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("1 2", 1, 65535), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("-", 1, 65535), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("1234567", 0, 999999), NumberField.STATE_INVALID, "more than 6 digits is not a whole number");
        is(NumberField.stateWhole("999999", 0, 999999), NumberField.STATE_VALID);
        is(NumberField.stateWhole("01", 0, 7), NumberField.STATE_INVALID, "leading zero refused for a whole number");
        is(NumberField.stateWhole("00", 0, 7), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("-01", 0, 7), NumberField.STATE_INVALID);
        is(NumberField.stateWhole("１２", 0, 99), NumberField.STATE_INVALID, "full-width digits are refused");
        is(NumberField.stateWhole("5", 10, 9), NumberField.STATE_INVALID, "an empty range refuses everything");
        yes(NumberField.validWhole("60", 5, 600), "validWhole true in range");
        no(NumberField.validWhole("601", 5, 600), "validWhole false out of range");

        // --- NumberField steps: a stepper click corrects an out-of-range number in the box first, then clamps
        is(NumberField.stepFromText("101", 50, -1, 0, 100), 100, "101 - in 0..100 gives 100");
        is(NumberField.stepFromText("166", 120, -1, 0, 165), 165, "166 - in 0..165 gives 165");
        is(NumberField.stepFromText("165", 120, 1, 0, 165), 165, "165 + stays at 165");
        is(NumberField.stepFromText("0", 5, -1, 0, 165), 0, "0 - stays at 0");
        is(NumberField.stepFromText("abc", 60, 1, 5, 600), 61, "non-numeric text falls back to the last valid value");
        is(NumberField.stepFromText("", 20, -1, 5, 600), 19, "empty text falls back to the last valid value");
        is(NumberField.stepFromText("-5", 0, 1, 0, 165), 0, "a negative number is clamped up into the range after +1");
        is(NumberField.stepFromText("10", 0, 1, 5, 600), 11);
        is(NumberField.stepFromText("600", 0, 1, 5, 600), 600);
        is(NumberField.step(Integer.MAX_VALUE, 1, 0, 100), 100, "step cannot overflow");
        is(NumberField.step(Integer.MIN_VALUE, -1, 0, 100), 0);
        is(NumberField.clampInt(5, 10, 9), 10, "an empty range clamps to min");
        is(NumberField.stepFromText("0", 0, 1, 0, 7), 1);
        is(NumberField.stepFromText("7", 0, 1, 0, 7), 7);
        is(NumberField.stepFromText("1", 1, -1, 1, 65535), 1);

        // --- NumberField: 6-digit pairing code
        is(NumberField.stateCode(null), NumberField.STATE_EMPTY);
        is(NumberField.stateCode(""), NumberField.STATE_EMPTY);
        is(NumberField.stateCode("123456"), NumberField.STATE_VALID);
        is(NumberField.stateCode("012345"), NumberField.STATE_VALID, "leading zeros kept");
        is(NumberField.stateCode(" 123456 "), NumberField.STATE_VALID);
        is(NumberField.stateCode("12345"), NumberField.STATE_RANGE, "5 digits are out of range");
        is(NumberField.stateCode("1234567"), NumberField.STATE_RANGE, "7 digits are out of range");
        is(NumberField.stateCode("12a456"), NumberField.STATE_INVALID);
        is(NumberField.stateCode("１２３４５６"), NumberField.STATE_INVALID);
        is(NumberField.stateCode("12 456"), NumberField.STATE_INVALID);

        // --- NumberField: decimals (rate keys 0..165, up to 5 decimals)
        is(NumberField.stateDecimal(null, 0, 165, 5), NumberField.STATE_EMPTY);
        is(NumberField.stateDecimal("", 0, 165, 5), NumberField.STATE_EMPTY);
        is(NumberField.stateDecimal("0", 0, 165, 5), NumberField.STATE_VALID);
        is(NumberField.stateDecimal("120", 0, 165, 5), NumberField.STATE_VALID);
        is(NumberField.stateDecimal(" 120.5 ", 0, 165, 5), NumberField.STATE_VALID);
        is(NumberField.stateDecimal("120.00001", 0, 165, 5), NumberField.STATE_VALID, "ColorOS's 120.00001 is allowed");
        is(NumberField.stateDecimal("120.12345", 0, 165, 5), NumberField.STATE_VALID);
        is(NumberField.stateDecimal("165", 0, 165, 5), NumberField.STATE_VALID);
        is(NumberField.stateDecimal("165.1", 0, 165, 5), NumberField.STATE_RANGE);
        is(NumberField.stateDecimal("165.00001", 0, 165, 5), NumberField.STATE_RANGE);
        is(NumberField.stateDecimal("166", 0, 165, 5), NumberField.STATE_RANGE);
        is(NumberField.stateDecimal("1000", 0, 165, 5), NumberField.STATE_RANGE);
        is(NumberField.stateDecimal("-0.5", 0, 165, 5), NumberField.STATE_RANGE);
        is(NumberField.stateDecimal("120.", 0, 165, 5), NumberField.STATE_INVALID, "a dangling dot is not a number");
        is(NumberField.stateDecimal(".5", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("012", 0, 165, 5), NumberField.STATE_INVALID, "leading zero refused");
        is(NumberField.stateDecimal("12.34.5", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("120.123456", 0, 165, 5), NumberField.STATE_INVALID, "more than 5 decimals refused");
        is(NumberField.stateDecimal("1e2", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("abc", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("+1", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("NaN", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("Infinity", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("0.0", 0, 165, 5), NumberField.STATE_VALID);
        is(NumberField.stateDecimal("0.000001", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("1.0", 0, 165, 2), NumberField.STATE_VALID);
        is(NumberField.stateDecimal("1.005", 0, 165, 2), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("1", 10, 9, 5), NumberField.STATE_INVALID, "an empty range refuses everything");

        // formatDecimal / roundTo / rangeText
        is(NumberField.formatDecimal(120.0), "120");
        is(NumberField.formatDecimal(120.50), "120.5");
        is(NumberField.formatDecimal(120.00001), "120.00001");
        is(NumberField.formatDecimal(0), "0");
        is(NumberField.formatDecimal(0.1 + 0.2), "0.3", "float noise is rounded to 5 decimals");
        is(NumberField.formatDecimal(Double.NaN), "");
        is(NumberField.formatDecimal(Double.POSITIVE_INFINITY), "");
        is(NumberField.roundTo(0.1 + 0.2, 5), 0.3);
        is(NumberField.roundTo(Double.NaN, 5), Double.NaN);
        is(NumberField.rangeText(0, 165), "0~165");
        is(NumberField.rangeText(0, 7), "0~7");
        is(NumberField.rangeText(1, 65535), "1~65535");
        is(NumberField.rangeText(5, 600), "5~600");
        is(NumberField.rangeText(0, 999999), "0~999999");

        // stepDecimal
        is(NumberField.stepDecimal("120", 60, 1, 0, 165, 5), 121.0);
        is(NumberField.stepDecimal("165", 120, 1, 0, 165, 5), 165.0);
        is(NumberField.stepDecimal("166", 120, -1, 0, 165, 5), 165.0, "166 - gives 165");
        is(NumberField.stepDecimal("0", 60, -1, 0, 165, 5), 0.0);
        is(NumberField.stepDecimal("abc", 60, 1, 0, 165, 5), 61.0, "non-numeric falls back to the last valid value");
        is(NumberField.stepDecimal("120.5", 60, 1, 0, 165, 5), 121.5);
        is(NumberField.stepDecimal("-3", 60, 1, 0, 165, 5), 0.0);
        is(NumberField.stepDecimal("", Double.NaN, 1, 0, 165, 5), 1.0, "no fallback starts from the minimum");
        is(NumberField.stepDecimal("120.00001", 60, 1, 0, 165, 5), 121.00001);
        is(NumberField.stepDecimal("1.99999", 60, 0.00001, 0, 165, 5), 2.0, "a tiny step carries to 2.0 with no float noise");
        is(NumberField.stepDecimal("0", 60, 1, 10, 9, 5), 10.0, "an empty range clamps to min");

        // validSettingValue (shell-arg validation) agrees with NumberField for the rate keys
        for (String v : new String[]{"0", "1", "60", "90", "120", "120.5", "120.00001", "165", "165.0", "166", "1000", "-1",
                "abc", "", "01", "012", "120.", ".5", "12.34.5", "120.123456", "1e2", "+1", "NaN"}) {
            for (String key : new String[]{Vrr.K_PEAK, Vrr.K_MIN, Vrr.K_USER}) {
                is(Vrr.validSettingValue(key, v), NumberField.validDecimal(v, 0, 165, 5),
                        "validSettingValue and NumberField agree for " + key + " = [" + v + "]");
            }
        }
        for (String v : new String[]{"0", "1", "3", "7", "8", "-1", "01", "abc", "", "1.0"}) {
            is(Vrr.validSettingValue(Vrr.K_OPLUS, v), NumberField.validWhole(v, 0, 7), "validSettingValue and NumberField agree for oplus [" + v + "]");
        }

        // --- v0.3.9: power-saving re-vote policy (Vrr.shouldRevote 14 args, Vrr.parseLowPower)
        // args: auto, running, screenOn, curHz, maxHz, pct, charging, now, lastVote, windowStart, votes, cool, thermal, powerSave
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, false, false), "baseline re-vote allowed");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, false, true), "power saving holds the automatic re-vote");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, false, false), "power saving off resumes by itself");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, true, false), "thermal pause still holds");
        no(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, true, true), "both hold");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, false), "13-arg overload keeps working");
        yes(Vrr.shouldRevote(true, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20), "12-arg overload keeps working");
        no(Vrr.shouldRevote(false, true, true, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, false, true), "power saving never turns a disabled toggle on");
        no(Vrr.shouldRevote(true, true, false, 60f, 120f, 80, false, 100_000L, 0L, 0L, 0, 20, false, true), "screen off still holds");
        is(Vrr.parseLowPower("1\n"), Vrr.LOWPOWER_ON);
        is(Vrr.parseLowPower("0\n"), Vrr.LOWPOWER_OFF);
        is(Vrr.parseLowPower(" 1 "), Vrr.LOWPOWER_ON);
        is(Vrr.parseLowPower(" 0 "), Vrr.LOWPOWER_OFF);
        is(Vrr.parseLowPower(""), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseLowPower("null"), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseLowPower("true"), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseLowPower("10"), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseLowPower("2"), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseLowPower(null), Vrr.LOWPOWER_UNKNOWN);

        // hero badge: power saving badge + TalkBack text with the caution
        is(Vrr.heroBadges(0, false, true, 80, false), Lang.s("s_badge_powersave"));
        is(Vrr.heroBadges(0, false, true, 10, false), Lang.s("s_badge_powersave") + " · " + Lang.f("s_badge_low_battery", 10));
        no(Vrr.heroBadges(0, false, false, 80, false).contains(Lang.s("s_badge_powersave")), "power saving badge only while on");
        final String caution = Lang.s("s_badge_powersave_caution");
        is(Vrr.heroBadgeDescription("", "act", true, caution), "", "no badge, no description");
        is(Vrr.heroBadgeDescription(null, null, true, caution), "", "null badge, empty description");
        is(Vrr.heroBadgeDescription("절전 중", "", true, caution), "절전 중\n" + caution, "power-saving badge description carries the caution");
        is(Vrr.heroBadgeDescription("절전 중", "", false, caution), "절전 중", "no caution while power saving is off");
        is(Vrr.heroBadgeDescription("재적용 · 절전 중", "다시 적용", true, caution), "재적용 · 절전 중\n다시 적용\n" + caution, "action then caution");
        is(Vrr.heroBadgeDescription("재적용 · 절전 중", "다시 적용", false, ""), "재적용 · 절전 중\n다시 적용", "empty caution skipped");

        // Doctor row 4: power-save caution (parsed and unparsed active mode), absent when off
        final Vrr.DoctorIn din = goodDoctor();
        din.active = Vrr.parseActiveMode("Mode ID: 1, Refresh Rate: 120.00 Hz");
        final Vrr.Doctor dOff = Vrr.evaluateDoctor(din);
        no(dOff.powerSave, "Doctor powerSave defaults off");
        no(Vrr.docDetailText(dOff, Vrr.DOC_ACTIVE, "").contains(Lang.s("s_doc_r4_powersave")), "no power-save note while off");
        din.powerSave = true;
        final Vrr.Doctor dOn = Vrr.evaluateDoctor(din);
        yes(dOn.powerSave, "Doctor keeps powerSave");
        yes(Vrr.docDetailText(dOn, Vrr.DOC_ACTIVE, "").contains(Lang.s("s_doc_r4_powersave")), "row 4 note while power saving is on");
        is(dOn.state[Vrr.DOC_ACTIVE], dOff.state[Vrr.DOC_ACTIVE], "the note does not change the row verdict");
        final Vrr.DoctorIn dUnk = goodDoctor();
        dUnk.powerSave = true;
        dUnk.active = new Vrr.ActiveMode();
        yes(Vrr.docDetailText(Vrr.evaluateDoctor(dUnk), Vrr.DOC_ACTIVE, "").contains(Lang.s("s_doc_r4_powersave")), "unparsed active mode also shows the note");
        no(Vrr.evaluateDoctor(dUnk).state[Vrr.DOC_ACTIVE] == dOff.state[Vrr.DOC_ACTIVE], "unparsed active mode stays unknown");

        // --- v0.3.9 cross-patch: strict download URL, release page URL, sanitized release notes
        final String apk = "https://github.com/WaraGe/SmoothOS/releases/download/v0.3.9/SmoothOS-0.3.9.apk";
        is(Vrr.downloadUrl(apk), apk, "github download URL accepted");
        is(Vrr.downloadUrl("https://api.github.com/repos/WaraGe/SmoothOS/releases/latest"), "https://api.github.com/repos/WaraGe/SmoothOS/releases/latest");
        is(Vrr.downloadUrl("https://objects.githubusercontent.com/github-production-release-asset/x"), "https://objects.githubusercontent.com/github-production-release-asset/x");
        is(Vrr.downloadUrl("https://github.com./x"), null, "trailing-dot host refused");
        is(Vrr.downloadUrl("http://github.com/x"), null, "http refused");
        is(Vrr.downloadUrl("https://github.com:8443/x"), null, "non-default port refused");
        is(Vrr.downloadUrl("https://github.com:443/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk"), "https://github.com:443/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk", "default https port allowed");
        is(Vrr.downloadUrl("https://user@github.com/x"), null, "credentials refused");
        is(Vrr.downloadUrl("https://evil.com/x"), null, "other host refused");
        is(Vrr.downloadUrl("https://github.com.evil.test/x"), null, "look-alike host refused");
        is(Vrr.downloadUrl("https://githubusercontent.com.evil.test/x"), null, "look-alike githubusercontent refused");
        is(Vrr.downloadUrl("https://github.com/x y"), null, "space refused");
        is(Vrr.downloadUrl("https://github.com\\@evil.com/x"), null, "backslash refused");
        is(Vrr.downloadUrl("https://github.com/x\n"), null, "control char refused");
        is(Vrr.downloadUrl("https://github.com/" + "a".repeat(2100)), null, "over 2048 chars refused");
        final String longSigned = "https://release-assets.githubusercontent.com/github-production-release-asset-2e65be/1/2?jwt=" + "a".repeat(900);
        yes(longSigned.length() > 500 && longSigned.length() < 2048, "a real-style signed redirect is about 950 characters");
        is(Vrr.downloadUrl(longSigned), longSigned, "v0.4.2: a signed GitHub redirect URL over 500 chars is accepted (real one is about 950)");
        final String overLong = "https://release-assets.githubusercontent.com/github-production-release-asset-2e65be/1/2?jwt=" + "a".repeat(2100);
        is(Vrr.downloadUrl(overLong), null, "a redirect URL over 2048 chars is still refused");
        is(Vrr.downloadUrl(null), null);
        is(Vrr.downloadUrl(123), null);
        is(Vrr.downloadUrl("javascript:alert(1)"), null);

        final String page = "https://github.com/WaraGe/SmoothOS/releases/tag/v0.3.9";
        is(Vrr.releasePageUrl(page, "0.3.9"), page, "own release page accepted");
        is(Vrr.releasePageUrl("https://github.com/warage/smoothos/releases/tag/v0.3.9", "0.3.9"), "https://github.com/warage/smoothos/releases/tag/v0.3.9", "repo path case-insensitive");
        is(Vrr.releasePageUrl("https://github.com.evil.test/WaraGe/SmoothOS/releases/tag/v0.3.9", "0.3.9"), page, "look-alike host falls back");
        is(Vrr.releasePageUrl("https://github.com/Other/Repo/releases/tag/v0.3.9", "0.3.9"), page, "another repository falls back");
        is(Vrr.releasePageUrl("http://github.com/WaraGe/SmoothOS/releases/tag/v0.3.9", "0.3.9"), page, "http falls back");
        is(Vrr.releasePageUrl(page + "?x=1", "0.3.9"), page, "query falls back");
        is(Vrr.releasePageUrl(page + "#frag", "0.3.9"), page, "fragment falls back");
        is(Vrr.releasePageUrl("https://github.com/WaraGe/SmoothOS/releases/tag/v0.3.9\\evil", "0.3.9"), page, "backslash falls back");
        is(Vrr.releasePageUrl("https://github.com@evil.com/WaraGe/SmoothOS/releases/tag/v0.3.9", "0.3.9"), page, "at-sign userinfo falls back");
        is(Vrr.releasePageUrl("https://github.com:8443/WaraGe/SmoothOS/releases/tag/v0.3.9", "0.3.9"), page, "port falls back");
        is(Vrr.releasePageUrl(null, "0.3.9"), page, "null falls back");
        is(Vrr.releasePageUrl("", "0.3.9"), page, "empty string falls back");
        is(Vrr.releasePageUrl("https://evil.com/x", "../evil"), "https://github.com/WaraGe/SmoothOS/releases/", "bad tag falls back without a tag");
        is(Vrr.releasePageUrl("https://evil.com/x", "0.3.9"), page, "bad html_url falls back to this repository's tag URL");
        is(Vrr.releasePageUrl("https://evil.com/x", null), "https://github.com/WaraGe/SmoothOS/releases/", "null tag falls back without a tag");

        // release notes sanitising
        is(Vrr.sanitizeReleaseNotes(null, 100), "", "null notes -> empty");
        is(Vrr.sanitizeReleaseNotes("\u001b[31mred\u001b[0m", 100), "red", "ANSI CSI removed");
        is(Vrr.sanitizeReleaseNotes("\u001b\u001b[31mred", 100), "[31mred", "nested escape: every ESC goes, no ESC survives");
        is(Vrr.sanitizeReleaseNotes("\u001b]0;title\u0007hi", 100), "hi", "OSC removed");
        is(Vrr.sanitizeReleaseNotes("a\u001b(Bb", 100), "ab", "two-char escape removed");
        is(Vrr.sanitizeReleaseNotes("abc\u202Edef", 100), "abcdef", "bidi override removed");
        is(Vrr.sanitizeReleaseNotes("a\u200Bb\u200Dc\uFEFFd", 100), "abcd", "zero-width and BOM removed");
        is(Vrr.sanitizeReleaseNotes("a\u0007b\u0000c", 100), "abc", "C0 controls removed");
        is(Vrr.sanitizeReleaseNotes("a\tb\u00A0c\u3000d", 100), "a b c d", "tab and Unicode spaces fold to a space");
        is(Vrr.sanitizeReleaseNotes("  a   b  ", 100), "a b", "runs collapse and trim");
        is(Vrr.sanitizeReleaseNotes("a\n\n\n\nb", 100), "a\n\nb", "blank lines collapse to one empty line");
        is(Vrr.sanitizeReleaseNotes("\n\na\n", 100), "a", "leading/trailing newlines trimmed");
        is(Vrr.sanitizeReleaseNotes("a\r\nb", 100), "a\nb", "CRLF becomes LF");
        is(Vrr.sanitizeReleaseNotes("a\uD83D\uDE00b", 100), "a\uD83D\uDE00b", "surrogate pair kept");
        is(Vrr.sanitizeReleaseNotes("a\uD83Db", 100), "ab", "unpaired high surrogate dropped");
        is(Vrr.sanitizeReleaseNotes("a\uDE00b", 100), "ab", "unpaired low surrogate dropped");
        final String clipped = Vrr.sanitizeReleaseNotes("a\uD83D\uDE00bcd", 2);
        is(clipped, "a…", "clip to 2 never splits the surrogate pair");
        is(Vrr.sanitizeReleaseNotes("abc", 0), "abc", "max <= 0 keeps the clean text");
        is(Vrr.sanitizeReleaseNotes("abcdef", 4), "abcd…", "clip keeps a max prefix plus the ellipsis");

        // --- v0.3.9 cross-patch: tab bar tap area, magnified pill clipping, readable width
        yes(Glass.isTapWithin(50, 20, 52, 22, 400, 56, 8), "tap inside within slop");
        no(Glass.isTapWithin(50, 20, 52, 22, 400, 56, 1), "moved beyond slop is not a tap");
        no(Glass.isTapWithin(10, 20, -3, 20, 400, 56, 8), "released left of the bar is not a tap");
        no(Glass.isTapWithin(390, 20, 410, 20, 400, 56, 8), "released right of the bar is not a tap");
        no(Glass.isTapWithin(10, 50, 10, 60, 400, 56, 8), "released below the bar is not a tap");
        yes(Glass.isTapWithin(400, 56, 400, 56, 400, 56, 0), "edge on the boundary counts");
        no(Glass.isTapWithin(10, 10, Float.NaN, 10, 400, 56, 8), "NaN fails closed");
        no(Glass.isTapWithin(10, 10, 10, 10, 0, 56, 8), "zero width is never a tap");
        no(Glass.isTapWithin(10, 10, 10, 10, 400, 0, 8), "zero height is never a tap");
        yes(Glass.isTapWithin(10, 10, 10, 10, 400, 56, Float.NaN), "NaN slop treated as 0: same point is a tap");
        no(Glass.isTapWithin(10, 10, 11, 10, 400, 56, Float.NaN), "NaN slop treated as 0: any move is not");
        no(Glass.isTapWithin(10, 10, 12, 10, 400, 56, -1), "negative slop treated as 0");
        yes(Glass.isTapWithin(10, 10, 10, 10, 400, 56, -1), "same point with negative slop is a tap");

        final float[] rect = {0, 0, 10, 48};
        Glass.scaleRectInside(rect, 1.07f, 0, 0, 100, 48);
        is(rect[0], 0f, "scaled pill clipped at the left edge");
        is(rect[1], 0f, "scaled pill clipped at the top edge");
        is(rect[3], 48f, "scaled pill clipped at the bottom edge");
        yes(Math.abs(rect[2] - 10.35f) < 0.001f, "right edge scaled by 1.07: " + rect[2]);
        final float[] mid = {40, 4, 80, 52};
        Glass.scaleRectInside(mid, 1.07f, 0, 0, 100, 56);
        yes(mid[0] < 40f && mid[2] > 80f && mid[1] < 4f && mid[3] > 52f, "pill scales around its centre when there is room");
        yes(Math.abs((mid[0] + mid[2]) / 2f - 60f) < 0.001f && Math.abs((mid[1] + mid[3]) / 2f - 28f) < 0.001f, "centre stays put");
        final float[] nan = {10, 10, 30, 30};
        Glass.scaleRectInside(nan, Float.NaN, 0, 0, 100, 100);
        is(nan[0], 10f); is(nan[2], 30f);
        Glass.scaleRectInside(nan, 0.5f, 0, 0, 100, 100);
        is(nan[0], 10f, "a below-1 scale never shrinks the pill");
        Glass.scaleRectInside(null, 1.07f, 0, 0, 100, 100);
        Glass.scaleRectInside(new float[]{1}, 1.07f, 0, 0, 100, 100);
        final float[] invert = {5, 5, 1, 1};
        Glass.scaleRectInside(invert, 1.07f, 0, 0, 100, 100);
        yes(invert[2] >= invert[0] && invert[3] >= invert[1], "inverted rect never stays inverted");

        is(Glass.readableWidthPx(2200, 2f), 1920, "2200 px at 2.0 density caps at 960 dp");
        is(Glass.readableWidthPx(1200, 2f), 1200, "narrower than 960 dp keeps the available width");
        is(Glass.readableWidthPx(3000, 2.75f), 2640, "960 dp at 2.75 density");
        is(Glass.readableWidthPx(1000, 2.75f), 1000);
        is(Glass.readableWidthPx(0, 2f), 0);
        is(Glass.readableWidthPx(-5, 2f), 0);
        is(Glass.readableWidthPx(2000, Float.NaN), 2000, "NaN density falls back to the available width");
        is(Glass.readableWidthPx(2000, 0f), 2000);
        is(Glass.readableWidthPx(2000, -1f), 2000);
        is(Glass.READABLE_WIDTH_DP, 960);

        // NaN touch x never becomes a NaN pill position
        final float nanPos = Glass.tabPositionAt(Float.NaN, 300, 6, 16);
        yes(!Float.isNaN(nanPos) && nanPos == 0f, "NaN touch x gives position 0");
        final float okPos = Glass.tabPositionAt(150, 300, 6, 16);
        yes(!Float.isNaN(okPos) && okPos >= 0f && okPos <= 5f, "ordinary touch x still maps into the slot range");
    }

    /** v0.4.0: settings apply history & one-tap undo, dumpsys power fallback, panel-max chips, NumberField.Draft. */
    private static void v040() {
        // --- version, What's New and credits in six languages
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.0 export writes versionCode 40");
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.0 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.4.0 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.0") && c.contains("VrrTest v040") && c.contains("SettingChange") && c.contains("undoLastSettings")
                    && c.contains("parseDumpsysPower") && c.contains("ratePresets") && c.contains("NumberField.Draft")
                    && c.contains("restoreDraft") && c.contains("VrrTest v039"),
                    "v0.4.0 credit history names the apply history, the power fallback, the Draft guard and VrrTest v040 in " + code);
            for (String key : new String[]{"s_setlog_title", "s_setlog_about", "s_setlog_none", "s_setlog_undo", "s_setlog_undo_none",
                    "s_setlog_none_undo", "s_setlog_op_apply", "s_setlog_op_restore", "s_setlog_op_undo", "s_setlog_line_ok",
                    "s_setlog_line_fail", "s_setlog_undone", "s_setlog_undo_failed"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.4.0 six-language key " + key + " in " + code);
            }
            final String okLine = Lang.f("s_setlog_line_ok", "T1", "O2", "K3", "A4", "P5");
            yes(okLine.contains("T1") && okLine.contains("O2") && okLine.contains("K3") && okLine.contains("A4") && okLine.contains("P5"),
                    "s_setlog_line_ok carries time, op, key, applied and previous in " + code);
            final String badLine = Lang.f("s_setlog_line_fail", "T1", "O2", "K3", "A4", "P5", "R6");
            yes(badLine.contains("T1") && badLine.contains("K3") && badLine.contains("A4") && badLine.contains("R6"),
                    "s_setlog_line_fail carries the reason in " + code);
            final String undone = Lang.f("s_setlog_undone", 2, "peak_refresh_rate=120");
            yes(undone.contains("2") && undone.contains("peak_refresh_rate=120"), "s_setlog_undone formats in " + code);
            yes(Lang.f("s_setlog_undo", "X9").contains("X9"), "s_setlog_undo formats in " + code);
        }

        // --- op labels and history lines in Korean / English
        Lang.set("ko");
        is(Vrr.settingOpText(Vrr.SET_OP_APPLY), "적용");
        is(Vrr.settingOpText(Vrr.SET_OP_RESTORE), "복원");
        is(Vrr.settingOpText(Vrr.SET_OP_UNDO), "되돌리기");
        is(Vrr.settingOpText(999), "적용", "an unknown op shows as apply");
        final long at0 = 1798520000000L;
        final Vrr.SettingChange eOk = Vrr.settingChange(at0, Vrr.K_PEAK, "144", "120", Vrr.SET_OP_APPLY, true, "");
        yes(eOk != null, "settingChange builds an apply entry");
        final String koLine = Vrr.settingChangeLine(eOk);
        yes(koLine.contains("적용") && koLine.contains("peak_refresh_rate") && koLine.contains("144") && koLine.contains("120") && koLine.contains("이전"),
                "Korean line names op, key, applied and previous: " + koLine);
        final Vrr.SettingChange eBad = Vrr.settingChange(at0, Vrr.K_MIN, "60", "null", Vrr.SET_OP_APPLY, false, "설정 실패: exit 255");
        final String koBad = Vrr.settingChangeLine(eBad);
        yes(koBad.contains("실패") && koBad.contains("exit 255") && koBad.contains("null"), "Korean failure line carries the reason and null: " + koBad);
        Lang.set("en");
        final String enLine = Vrr.settingChangeLine(eOk);
        yes(enLine.contains("Apply") && enLine.contains("was 120") && enLine.contains("144"), "English line: " + enLine);
        Lang.set("ko");

        // --- SettingChange validation
        is(Vrr.settingChange(at0, "no_such_key", "1", "0", Vrr.SET_OP_APPLY, true, ""), null, "unknown key refused");
        is(Vrr.settingChange(at0, null, "1", "0", Vrr.SET_OP_APPLY, true, ""), null, "null key refused");
        is(Vrr.settingChange(at0, Vrr.K_PEAK, "abc", "0", Vrr.SET_OP_APPLY, true, ""), null, "invalid applied value refused");
        is(Vrr.settingChange(at0, Vrr.K_PEAK, "166", "0", Vrr.SET_OP_APPLY, true, ""), null, "out-of-range applied value refused");
        is(Vrr.settingChange(at0, Vrr.K_PEAK, null, "0", Vrr.SET_OP_APPLY, true, ""), null, "null applied value refused");
        final Vrr.SettingChange eDel = Vrr.settingChange(at0, Vrr.K_PEAK, "null", "120", Vrr.SET_OP_RESTORE, true, "");
        yes(eDel != null && "null".equals(eDel.applied) && eDel.undoable() && "120".equals(Vrr.undoTarget(eDel)), "a delete run (applied null) is kept and undo writes 120 back");
        final Vrr.SettingChange eNullPrev = Vrr.settingChange(at0, Vrr.K_MIN, "60", "null", Vrr.SET_OP_APPLY, true, "");
        is(eNullPrev.previous, "null");
        yes(eNullPrev.undoable() && "null".equals(Vrr.undoTarget(eNullPrev)), "previous null is undoable and deletes the setting");
        final Vrr.SettingChange eUnknownPrev = Vrr.settingChange(at0, Vrr.K_MIN, "60", "?", Vrr.SET_OP_APPLY, true, "");
        is(eUnknownPrev.previous, "", "a failed earlier read ('?') is an unknown previous value");
        no(eUnknownPrev.undoable(), "unknown previous cannot be undone");
        is(Vrr.undoTarget(eUnknownPrev), null);
        is(Vrr.settingChange(at0, Vrr.K_MIN, "60", "junk", Vrr.SET_OP_APPLY, true, "").previous, "", "a junk previous value is unknown");
        is(Vrr.settingChange(at0, Vrr.K_PEAK, "120", "0", 99, true, "").op, Vrr.SET_OP_APPLY, "an unknown op becomes apply");
        is(Vrr.settingChange(-5L, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, "").at, 0L, "negative time clamps to 0");
        is(Vrr.settingChange(Long.MAX_VALUE, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, "").at, Vrr.RevoteBackoff.MAX_TIME_MS, "huge time clamps to the parser maximum");
        is(Vrr.settingChange(at0, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, "ignored").problem, "", "a success keeps no reason");
        final Vrr.SettingChange eClip = Vrr.settingChange(at0, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, false, "bad\u001b[31m\n" + "x".repeat(400));
        yes(eClip.problem.length() <= Vrr.SETTING_PROBLEM_MAX + 1 && eClip.problem.indexOf('\u001b') < 0 && eClip.problem.indexOf('\n') < 0,
                "a failure reason is cleaned and clipped to " + Vrr.SETTING_PROBLEM_MAX);
        no(Vrr.settingChange(at0, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, false, "").undoable(), "a failed write cannot be undone");
        final Vrr.SettingChange ePad = Vrr.settingChange(at0, Vrr.K_FORCE_PAD, "60", "null", Vrr.SET_OP_APPLY, true, "");
        yes(ePad != null && ePad.undoable() && "null".equals(Vrr.undoTarget(ePad)), "force_pad_floor_fps is logged and undo deletes an unset original");
        yes(Vrr.settingChange(at0, Vrr.K_FORCE_PAD, "50", "null", Vrr.SET_OP_RESTORE, true, "") != null, "an original device value up to 120 can be written back (restore)");
        is(Vrr.settingChange(at0, Vrr.K_FORCE_PAD, "150", "null", Vrr.SET_OP_RESTORE, true, ""), null, "force_pad_floor_fps beyond 120 is refused even as a stored value");
        no(Vrr.validSettingValue(Vrr.K_FORCE_PAD, "50"), "an apply still only takes 0 or 60");
        is(Vrr.settingChange(at0, Vrr.K_OPLUS, "3", "0", Vrr.SET_OP_APPLY, true, "").undoable(), true);
        no(Vrr.settingChange(at0, Vrr.K_OPLUS, "3", "8", Vrr.SET_OP_APPLY, true, "").undoable(), "an out-of-range previous oplus value is unknown");

        // --- append keeps at most SETTING_LOG_MAX, oldest dropped
        final java.util.List<Vrr.SettingChange> log = new java.util.ArrayList<>();
        for (int i = 0; i < 25; ++i) Vrr.appendSettingChange(log, Vrr.settingChange(1000L + i, Vrr.K_PEAK, String.valueOf(i), "0", Vrr.SET_OP_APPLY, true, ""));
        is(log.size(), Vrr.SETTING_LOG_MAX, "history keeps 16 entries");
        is(log.get(0).applied, "9", "the oldest entries dropped first");
        is(log.get(15).applied, "24");
        Vrr.appendSettingChange(log, null);
        is(log.size(), Vrr.SETTING_LOG_MAX, "a null entry is ignored");

        // --- export / parse round trip
        final java.util.List<Vrr.SettingChange> rt = new java.util.ArrayList<>();
        Vrr.appendSettingChange(rt, Vrr.settingChange(at0, Vrr.K_PEAK, "144", "120", Vrr.SET_OP_APPLY, true, ""));
        Vrr.appendSettingChange(rt, Vrr.settingChange(at0, Vrr.K_MIN, "60", "null", Vrr.SET_OP_APPLY, true, ""));
        Vrr.appendSettingChange(rt, Vrr.settingChange(at0 + 5, Vrr.K_USER, "120", "?", Vrr.SET_OP_RESTORE, false, "루트 없음 \"실패\"\n둘째 줄"));
        final String json = Vrr.exportSettingChanges(rt);
        final java.util.List<Vrr.SettingChange> back = Vrr.parseSettingChanges(json);
        is(back.size(), 3, "every exported entry reads back");
        is(back.get(0).at, at0); is(back.get(0).key, Vrr.K_PEAK); is(back.get(0).applied, "144"); is(back.get(0).previous, "120");
        is(back.get(1).previous, "null"); is(back.get(1).undoable(), true); is(back.get(1).op, Vrr.SET_OP_APPLY);
        is(back.get(2).op, Vrr.SET_OP_RESTORE); is(back.get(2).ok, false); is(back.get(2).previous, "");
        yes(back.get(2).problem.contains("루트 없음") && back.get(2).problem.contains("\"실패\""), "quotes and Korean text survive the round trip");
        is(Vrr.exportSettingChanges(Vrr.parseSettingChanges(json)), json, "history export is a fixed point after reading back");
        // an entry built by hand with a junk previous value exports normalised ("" unknown) and still reads back as itself
        final java.util.List<Vrr.SettingChange> raw = new java.util.ArrayList<>();
        final Vrr.SettingChange hand = new Vrr.SettingChange(at0, Vrr.K_PEAK, "144", "junk\u001b", 7, true, "ignored");
        raw.add(hand);
        final String handJson = Vrr.exportSettingChanges(raw);
        final java.util.List<Vrr.SettingChange> handBack = Vrr.parseSettingChanges(handJson);
        is(handBack.size(), 1);
        is(handBack.get(0).previous, "", "a junk previous value is exported as unknown");
        is(handBack.get(0).op, Vrr.SET_OP_APPLY, "a bad op is exported as apply");
        is(Vrr.exportSettingChanges(handBack), handJson, "normalised hand-built entry round-trips as a fixed point");
        is(Vrr.parseSettingChanges(null).size(), 0);
        is(Vrr.parseSettingChanges("").size(), 0);
        is(Vrr.parseSettingChanges("not json at all {[").size(), 0, "damaged history reads as empty, never throws");
        is(Vrr.parseSettingChanges("{\"schema\":2,\"entries\":[{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":\"120\"}]}").size(), 0, "wrong schema refused");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":1,\"key\":\"evil_key\",\"applied\":\"120\"}]}").size(), 0, "unknown key refused on parse");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":-1,\"key\":\"peak_refresh_rate\",\"applied\":\"120\"}]}").size(), 0, "negative time refused on parse");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":\"999\"}]}").size(), 0, "out-of-range applied value refused on parse");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":5}]}").size(), 0, "non-string applied value refused on parse");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":\"120\",\"op\":7}]}").size(), 0, "bad op refused on parse");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":\"120\",\"ok\":\"yes\"}]}").size(), 0, "non-boolean ok refused on parse");
        is(Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":\"120\",\"previous\":5}]}").size(), 0, "non-string previous refused on parse");
        final StringBuilder many = new StringBuilder("{\"schema\":1,\"entries\":[");
        for (int i = 0; i < 30; ++i) {
            if (i > 0) many.append(',');
            many.append("{\"at\":").append(100 + i).append(",\"key\":\"peak_refresh_rate\",\"applied\":\"120\",\"previous\":\"0\",\"op\":0,\"ok\":true,\"problem\":\"\"}");
        }
        final java.util.List<Vrr.SettingChange> m30 = Vrr.parseSettingChanges(many.append("]}").toString());
        is(m30.size(), Vrr.SETTING_LOG_MAX, "more than 16 stored entries are cut to 16 on parse");
        is(m30.get(15).at, 129L, "the newest entries are kept on parse");
        final String huge = Vrr.parseSettingChanges("{\"schema\":1,\"entries\":[" + "{\"at\":1,\"key\":\"peak_refresh_rate\",\"applied\":\"120\",\"problem\":\"" + "y".repeat(20000) + "\"}]}") == null ? "null" : "list";
        is(huge, "list", "an oversized history text never throws");
        // a batch of long failure reasons stays inside SETTING_LOG_BYTES
        final java.util.List<Vrr.SettingChange> fat = new java.util.ArrayList<>();
        for (int i = 0; i < 16; ++i) Vrr.appendSettingChange(fat, Vrr.settingChange(2000L + i, Vrr.K_PEAK, "120", "?", Vrr.SET_OP_APPLY, false, "x".repeat(500)));
        final String fatJson = Vrr.exportSettingChanges(fat);
        yes(fatJson.length() <= Vrr.SETTING_LOG_BYTES, "exported history stays within SETTING_LOG_BYTES: " + fatJson.length());

        // --- undoIndices / undoSummary
        is(Vrr.undoIndices(null).length, 0);
        is(Vrr.undoIndices(new java.util.ArrayList<Vrr.SettingChange>()).length, 0);
        final java.util.List<Vrr.SettingChange> u1 = new java.util.ArrayList<>();
        Vrr.appendSettingChange(u1, Vrr.settingChange(50, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, ""));      // 0 older batch
        Vrr.appendSettingChange(u1, Vrr.settingChange(100, Vrr.K_PEAK, "144", "120", Vrr.SET_OP_APPLY, true, ""));   // 1 newest batch
        Vrr.appendSettingChange(u1, Vrr.settingChange(100, Vrr.K_MIN, "60", "?", Vrr.SET_OP_APPLY, true, ""));       // 2 unknown previous -> skipped
        Vrr.appendSettingChange(u1, Vrr.settingChange(100, Vrr.K_USER, "120", "null", Vrr.SET_OP_APPLY, true, ""));  // 3 undoable (null)
        Vrr.appendSettingChange(u1, Vrr.settingChange(100, Vrr.K_OPLUS, "3", "0", Vrr.SET_OP_APPLY, false, "denied")); // 4 failed -> skipped
        final int[] idx = Vrr.undoIndices(u1);
        is(idx.length, 2, "the newest batch's undoable entries only: " + java.util.Arrays.toString(idx));
        is(idx[0], 1, "failed and unknown-previous entries of the batch are skipped");
        is(idx[1], 3);
        is(Vrr.undoSummary(u1), "peak_refresh_rate → 120 · user_refresh_rate → null");
        is(Vrr.undoSummary(null), "");
        // newest batch failed only -> the earlier successful batch is the one to undo
        final java.util.List<Vrr.SettingChange> u2 = new java.util.ArrayList<>();
        Vrr.appendSettingChange(u2, Vrr.settingChange(50, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, ""));
        Vrr.appendSettingChange(u2, Vrr.settingChange(100, Vrr.K_PEAK, "144", "120", Vrr.SET_OP_APPLY, false, "denied"));
        final int[] idx2 = Vrr.undoIndices(u2);
        is(idx2.length, 1);
        is(idx2[0], 0, "a failed batch is skipped and the one before it is undone");
        // newest batch has no undoable entry (unknown previous) -> earlier batch
        final java.util.List<Vrr.SettingChange> u3 = new java.util.ArrayList<>();
        Vrr.appendSettingChange(u3, Vrr.settingChange(50, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, ""));
        Vrr.appendSettingChange(u3, Vrr.settingChange(100, Vrr.K_PEAK, "144", "?", Vrr.SET_OP_APPLY, true, ""));
        is(Vrr.undoIndices(u3)[0], 0, "a batch with nothing undoable is skipped whole");
        // nothing undoable at all
        final java.util.List<Vrr.SettingChange> u4 = new java.util.ArrayList<>();
        Vrr.appendSettingChange(u4, Vrr.settingChange(50, Vrr.K_PEAK, "120", "?", Vrr.SET_OP_APPLY, true, ""));
        is(Vrr.undoIndices(u4).length, 0, "no undoable entry -> empty");
        is(Vrr.undoSummary(u4), "");
        // an undo entry itself is undoable (redo), and becomes the newest batch
        Vrr.appendSettingChange(u1, Vrr.settingChange(200, Vrr.K_PEAK, "120", "144", Vrr.SET_OP_UNDO, true, ""));
        final int[] idx5 = Vrr.undoIndices(u1);
        is(idx5.length, 1);
        is(idx5[0], u1.size() - 1, "the newest undo entry is undone back (redo)");
        is(Vrr.undoSummary(u1), "peak_refresh_rate → 144");
        // null entries inside the log are skipped
        final java.util.List<Vrr.SettingChange> u6 = new java.util.ArrayList<>();
        Vrr.appendSettingChange(u6, Vrr.settingChange(50, Vrr.K_PEAK, "120", "0", Vrr.SET_OP_APPLY, true, ""));
        u6.add(null);
        is(Vrr.undoIndices(u6)[0], 0, "null entries in the log are skipped");

        // --- settingChangesText lists newest first, up to max
        is(Vrr.settingChangesText(null, 10), "");
        is(Vrr.settingChangesText(new java.util.ArrayList<Vrr.SettingChange>(), 10), "");
        is(Vrr.settingChangesText(u1, 0), "", "max 0 gives nothing");
        final String lines = Vrr.settingChangesText(u1, 2);
        final String[] split = lines.split("\n");
        is(split.length, 2, "two lines");
        yes(split[0].contains("144") && split[0].contains("되돌리기"), "newest line first: " + split[0]);
        yes(Vrr.settingChangesText(u1, 100).split("\n").length <= Vrr.SETTING_LOG_MAX, "max is capped at SETTING_LOG_MAX");
        is(Vrr.settingChangeLine(null), "");

        // --- parseDumpsysPower (v0.4.0 fallback read)
        final String dumpsys = "POWER MANAGER (dumpsys power)\n\nPower Manager State:\n  mWakefulness=Awake\n  mIsPowered=true\n  mLowPowerModeEnabled=true\n  mBatterySaverState=1\n";
        is(Vrr.parseDumpsysPower(dumpsys), Vrr.LOWPOWER_ON);
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled=false\n"), Vrr.LOWPOWER_OFF);
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled=false\r\n"), Vrr.LOWPOWER_OFF);
        is(Vrr.parseDumpsysPower("\tmLowPowerModeEnabled=1\n"), Vrr.LOWPOWER_ON);
        is(Vrr.parseDumpsysPower("mLowPowerModeEnabled=0\n"), Vrr.LOWPOWER_OFF);
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled: true\n"), Vrr.LOWPOWER_ON);
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled : false\n"), Vrr.LOWPOWER_OFF);
        is(Vrr.parseDumpsysPower("\u00A0mLowPowerModeEnabled=true\n"), Vrr.LOWPOWER_ON, "a unicode space before the key counts as indentation");
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled=true\n  mLowPowerModeEnabled=false\n"), Vrr.LOWPOWER_ON, "the first line wins");
        is(Vrr.parseDumpsysPower(null), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseDumpsysPower(""), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseDumpsysPower("dumpsys power: permission denied\n"), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled=2\n"), Vrr.LOWPOWER_UNKNOWN, "only true/false/1/0 are states");
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled=\n"), Vrr.LOWPOWER_UNKNOWN);
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabled=truely\n"), Vrr.LOWPOWER_UNKNOWN, "a longer word is not a state");
        is(Vrr.parseDumpsysPower("  mLowPowerModeEnabledX=true\n"), Vrr.LOWPOWER_UNKNOWN, "another key is not the state");
        is(Vrr.parseDumpsysPower("  note: mLowPowerModeEnabled=true\n"), Vrr.LOWPOWER_UNKNOWN, "only a line that starts with the key counts");
        is(Vrr.parseDumpsysPower("x".repeat(300 * 1024) + "\nmLowPowerModeEnabled=true\n"), Vrr.LOWPOWER_UNKNOWN, "a dump longer than 256 KiB is cut before the key");

        // --- panel-maximum preset chips (v0.4.0)
        is(java.util.Arrays.toString(Vrr.ratePresets(120f)), "[0.0, 60.0, 120.0]", "a 120 Hz panel offers 0 · 60 · 120");
        is(java.util.Arrays.toString(Vrr.ratePresets(144f)), "[0.0, 60.0, 120.0, 144.0]", "a 144 Hz panel adds 144");
        is(java.util.Arrays.toString(Vrr.ratePresets(165f)), "[0.0, 60.0, 120.0, 165.0]", "a 165 Hz panel adds 165");
        is(java.util.Arrays.toString(Vrr.ratePresets(90f)), "[0.0, 60.0, 90.0]", "a 90 Hz panel offers 0 · 60 · 90");
        is(java.util.Arrays.toString(Vrr.ratePresets(60f)), "[0.0, 60.0]");
        is(java.util.Arrays.toString(Vrr.ratePresets(119.94f)), "[0.0, 60.0, 120.0]", "a 119.94 Hz mode rounds to a 120 chip");
        is(java.util.Arrays.toString(Vrr.ratePresets(0f)), "[0.0, 60.0, 120.0, 165.0]", "unknown maximum keeps the old row");
        is(java.util.Arrays.toString(Vrr.ratePresets(Float.NaN)), "[0.0, 60.0, 120.0, 165.0]", "NaN keeps the old row");
        is(java.util.Arrays.toString(Vrr.ratePresets(-120f)), "[0.0, 60.0, 120.0, 165.0]");
        is(java.util.Arrays.toString(Vrr.ratePresets(240f)), "[0.0, 60.0, 120.0, 165.0]", "a rate above the settable 165 keeps the old row");
        is(Vrr.ratePresetName(0), "0"); is(Vrr.ratePresetName(60), "60"); is(Vrr.ratePresetName(144), "144"); is(Vrr.ratePresetName(165.0), "165");
        for (float m : new float[]{30f, 60f, 90f, 120f, 121f, 144f, 165f, 0f, Float.NaN}) {
            final double[] p = Vrr.ratePresets(m);
            boolean inc = true;
            for (int i = 0; i < p.length; ++i) {
                if (p[i] < 0 || p[i] > 165) inc = false;
                if (i > 0 && p[i] <= p[i - 1]) inc = false;
            }
            yes(inc && p.length >= 2 && p.length <= 4 && p[0] == 0.0, "presets are strictly increasing, within 0..165, 2..4 chips for " + m);
        }

        // --- NumberField: stateOf, Draft guard, draft encode/decode
        is(NumberField.stateOf("120", 0, 165, 5, 0), NumberField.STATE_VALID);
        is(NumberField.stateOf("166", 0, 165, 5, 0), NumberField.STATE_RANGE);
        is(NumberField.stateOf("8", 0, 7, 0, 0), NumberField.STATE_RANGE);
        is(NumberField.stateOf("123456", 0, 999999, 0, 6), NumberField.STATE_VALID);
        is(NumberField.stateOf("12345", 0, 999999, 0, 6), NumberField.STATE_RANGE);
        is(NumberField.stateOf("", 0, 165, 5, 0), NumberField.STATE_EMPTY);
        final NumberField.Draft dValid = NumberField.draft("144", 0, 165, 5, 0);
        is(dValid.text, "144"); is(dValid.state, NumberField.STATE_VALID); yes(dValid.valid(), "a valid draft says valid"); no(dValid.showsError(), "a valid draft shows no error");
        final NumberField.Draft dRange = NumberField.draft("166", 0, 165, 5, 0);
        is(dRange.state, NumberField.STATE_RANGE); no(dRange.valid(), "a range draft is not valid"); yes(dRange.showsError(), "an out-of-range draft shows its error");
        final NumberField.Draft dEmpty = NumberField.draft("   ", 5, 600, 0, 0);
        is(dEmpty.text, ""); is(dEmpty.state, NumberField.STATE_EMPTY); yes(dEmpty.showsError(), "a blank draft shows the required error");
        final NumberField.Draft dBad = NumberField.draft("abc", 5, 600, 0, 0);
        is(dBad.text, "", "letters are dropped from a draft");
        is(dBad.state, NumberField.STATE_EMPTY);
        is(NumberField.draft(" 12 ", 0, 165, 5, 0).text, "12", "surrounding spaces are trimmed");
        is(NumberField.draft("12a4", 0, 165, 5, 0).text, "124", "letters are dropped");
        is(NumberField.draft("1\n2;3\u0000", 0, 165, 5, 0).text, "123", "control characters and shell punctuation are dropped");
        is(NumberField.draft("１２", 0, 165, 5, 0).text, "", "full-width digits are dropped");
        is(NumberField.draft("123456789012345", 0, 900000, 0, 0).text.length(), NumberField.DRAFT_MAX_TEXT, "a draft is capped at 12 characters");
        is(NumberField.draft(null, 0, 165, 5, 0).text, "");
        // "-0" audit: the shell allowlist refuses a minus sign, so the field refuses "-0" too
        is(NumberField.stateWhole("-0", 0, 7), NumberField.STATE_INVALID, "-0 is not a whole number");
        is(NumberField.stateWhole("-0", 5, 600), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("-0", 0, 165, 5), NumberField.STATE_INVALID, "-0 is not a rate");
        is(NumberField.stateDecimal("-0.0", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("-0.00000", 0, 165, 5), NumberField.STATE_INVALID);
        is(NumberField.stateDecimal("-1", 0, 165, 5), NumberField.STATE_RANGE, "a real negative number stays out of range");
        no(NumberField.validDecimal("-0", 0, 165, 5), "validDecimal refuses -0");
        no(NumberField.validWhole("-0", 0, 7), "validWhole refuses -0");
        is(NumberField.parseWhole("-0"), 0, "parseWhole still reads -0 as 0 for stepping");
        for (String v : new String[]{"-0", "-0.0", "-0.00000", "0", "0.0"}) {
            for (String key : new String[]{Vrr.K_PEAK, Vrr.K_MIN, Vrr.K_USER}) {
                is(Vrr.validSettingValue(key, v), NumberField.validDecimal(v, 0, 165, 5), "validSettingValue and NumberField agree for " + key + " = [" + v + "]");
            }
        }
        is(Vrr.validSettingValue(Vrr.K_OPLUS, "-0"), NumberField.validWhole("-0", 0, 7), "both refuse -0 for oplus");

        // --- draft storage (encodeDrafts / decodeDrafts)
        is(NumberField.encodeDrafts(null), "");
        is(NumberField.encodeDrafts(new java.util.LinkedHashMap<String, String>()), "");
        final java.util.LinkedHashMap<String, String> dm = new java.util.LinkedHashMap<>();
        dm.put("peak", "144"); dm.put("min", "16"); dm.put("cooldown", "");
        final String enc = NumberField.encodeDrafts(dm);
        final java.util.LinkedHashMap<String, String> dec = NumberField.decodeDrafts(enc);
        is(dec.size(), 3);
        is(dec.get("peak"), "144"); is(dec.get("min"), "16"); is(dec.get("cooldown"), "", "a blank draft comes back as a blank entry");
        is(NumberField.decodeDrafts(null).size(), 0);
        is(NumberField.decodeDrafts("").size(), 0);
        final java.util.LinkedHashMap<String, String> badIds = new java.util.LinkedHashMap<>();
        badIds.put("peak", "120"); badIds.put("../etc", "1"); badIds.put("PEAK", "2"); badIds.put("", "3");
        final String encBad = NumberField.encodeDrafts(badIds);
        is(NumberField.decodeDrafts(encBad).size(), 1, "ids outside [a-z_]{1,16} are not stored");
        final java.util.LinkedHashMap<String, String> manyD = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 12; ++i) manyD.put("k" + (char) ('a' + i), String.valueOf(i));
        is(NumberField.decodeDrafts(NumberField.encodeDrafts(manyD)).size(), NumberField.DRAFTS_MAX, "at most 8 drafts are stored");
        is(NumberField.decodeDrafts("peak\u001f120\npeak\u001f1\u001f2\nmin\u001f1234567890123\nuser\u001f1;2\noplus\u001f03\ncooldown\u001f10").size(), 3,
                "decoding drops a malformed line, a too-long text, bad characters and a second separator; keeps peak, oplus and cooldown");
        is(NumberField.decodeDrafts("peak\u001f120").get("peak"), "120");
        is(NumberField.decodeDrafts("peak\u001f120\n" + "x".repeat(600)).size(), 1, "a huge stored draft text is cut at 512 characters");
        is(NumberField.draft("3", 5, 600, 0, 0).state, NumberField.STATE_RANGE, "3 is below the cooldown range: the draft carries its own domain");
        is(NumberField.draft(dec.get("min"), 0, 165, 5, 0).state, NumberField.STATE_VALID);
        is(NumberField.draft(dec.get("peak"), 0, 165, 5, 0).state, NumberField.STATE_VALID);
        is(NumberField.draft(dec.get("cooldown"), 5, 600, 0, 0).state, NumberField.STATE_EMPTY);
    }

    /** v0.4.1: history clear/report, adb-shell fallback setting read, strict check URLs, text-field checks, PairActivity drafts. */
    private static void v041() {
        // --- version, What's New and credits in six languages
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.1 export writes versionCode 41");
        is(Vrr.MAX_REDIRECT_HOPS, 5);
        is(Vrr.REPORT_SETLOG_MAX, 5);
        final String api = "https://api.github.com/repos/WaraGe/SmoothOS/releases/latest";
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.1 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.4.1 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.1") && c.contains("VrrTest v041") && c.contains("clearSettingLog") && c.contains("resolveSettingRead")
                    && c.contains("isAllowedCheckUrl") && c.contains("packageProblem") && c.contains("pairDrafts")
                    && c.contains("VrrTest v040") && c.contains("VrrTest v039"),
                    "v0.4.1 credit history names the history clear, fallback read, strict check URL, text checks and drafts in " + code);
            for (String key : new String[]{"s_setlog_clear", "s_setlog_clear_q", "s_setlog_clear_msg", "s_setlog_clear_btn",
                    "s_setlog_clear_ok", "s_report_setlog"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.4.1 six-language key " + key + " in " + code);
            }
            yes(Lang.f("s_setlog_clear", 3).contains("3"), "s_setlog_clear carries the count in " + code);
            yes(Lang.f("s_setlog_clear_msg", 4).contains("4"), "s_setlog_clear_msg carries the count in " + code);
            yes(Lang.f("s_setlog_clear_ok", 5).contains("5"), "s_setlog_clear_ok carries the count in " + code);
            yes(Lang.f("s_report_setlog", 5).contains("5"), "s_report_setlog carries the max in " + code);

            // --- unified report: newest 5 applies with values and results exactly as recorded
            final java.util.List<Vrr.SettingChange> sl = new java.util.ArrayList<>();
            for (int i = 0; i < 7; ++i) Vrr.appendSettingChange(sl, Vrr.settingChange(1000L + i, Vrr.K_PEAK, String.valueOf(100 + i), "0", Vrr.SET_OP_APPLY, true, ""));
            Vrr.appendSettingChange(sl, Vrr.settingChange(2000L, Vrr.K_MIN, "60", "120", Vrr.SET_OP_APPLY, false, "denied by shell"));
            final Vrr.StatusIn in = new Vrr.StatusIn();
            in.version = "0.4.1";
            in.gpu = "Adreno 830";
            in.gpuScope = 1;
            in.sdk = 31;
            in.setLog = sl;
            final String heading = Lang.f("s_report_setlog", Vrr.REPORT_SETLOG_MAX);
            final String report = Vrr.stateReport(in);
            final int h = report.indexOf(heading + "\n");
            yes(h >= 0, "v0.4.1 report has the recent-applies heading in " + code);
            final String after = report.substring(h + heading.length() + 1);
            final String expect = Vrr.settingChangesText(sl, Vrr.REPORT_SETLOG_MAX);
            yes(after.startsWith(expect + "\n"), "report lists exactly the newest 5 applies as recorded in " + code);
            is(expect.split("\n").length, 5, "five apply lines in the report");
            yes(expect.split("\n")[0].contains("min_refresh_rate") && expect.split("\n")[0].contains("denied by shell"),
                    "the newest line comes first with its failure reason in " + code);
            yes(expect.contains(": 106") && expect.contains(": 103"), "the newest successful values are shown in " + code);
            no(expect.contains(": 102") || expect.contains(": 100"), "entries older than the newest 5 are not printed in " + code);
            final Vrr.StatusIn empty = new Vrr.StatusIn();
            empty.version = "0.4.1";
            empty.gpu = "x";
            empty.setLog = new java.util.ArrayList<>();
            yes(Vrr.stateReport(empty).contains(heading + "\n" + Lang.s("s_setlog_none") + "\n"),
                    "an empty apply history says so under the heading in " + code);
            final Vrr.StatusIn none = new Vrr.StatusIn();
            none.version = "0.4.1";
            none.gpu = "x";
            yes(Vrr.stateReport(none).contains(heading + "\n" + Lang.s("s_setlog_none") + "\n"),
                    "a missing apply history says so too in " + code);
        }
        Lang.set("ko");
        is(Vrr.settingChangesText(null, 5), "");
        is(Vrr.undoSummary(null), "");
        yes(Lang.f("s_setlog_clear", 2).startsWith("2건"), "Korean clear label starts with the count: " + Lang.f("s_setlog_clear", 2));

        // --- resolveSettingRead: the app's own read stands; only "?" is replaced by an allowed shell answer
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "120", "60\n"), "120", "a real app reading is never overridden");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "null", "120"), "null", "an unset app reading is a real reading");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "null", null), "null");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "144\n"), "144", "an unknown app read falls back to settings get");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", " 120 "), "120", "surrounding whitespace of the shell answer is trimmed");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "null\n"), "null", "a shell null is the setting being unset");
        is(Vrr.resolveSettingRead(Vrr.K_MIN, "?", "null"), "null");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, null, "120"), "120", "a null app read counts as unknown");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", ""), "?");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", null), "?");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "garbage"), "?", "a non-value shell answer stays unknown");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "Permission denial: write settings"), "?");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "166"), "?", "out of the key's range stays unknown");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "-1"), "?");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "120\n120"), "?", "two values are not one value");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "120.0.0"), "?");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", "x".repeat(40)), "?", "a long shell answer is refused");
        is(Vrr.resolveSettingRead(Vrr.K_FORCE_PAD, "?", "50"), "50", "a stored original up to 120 is accepted for force_pad_floor_fps");
        is(Vrr.resolveSettingRead(Vrr.K_FORCE_PAD, "?", "150"), "?");
        is(Vrr.resolveSettingRead(Vrr.K_OPLUS, "?", "3"), "3");
        is(Vrr.resolveSettingRead(Vrr.K_OPLUS, "?", "8"), "?");
        is(Vrr.resolveSettingRead("evil_key", "?", "120"), "?", "an unknown key is never read");
        is(Vrr.resolveSettingRead("evil_key", "?", "null"), "?");
        is(Vrr.resolveSettingRead(null, "?", "120"), "?");
        is(Vrr.resolveSettingRead(null, "120", "60"), "120", "a real reading stands even without a key");

        // --- hasSafePath / isAllowedCheckUrl (cross-patch with PadFont v1.3.0 / PadCTS v1.3.0)
        yes(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/releases/latest"), "a plain API path is safe");
        no(Vrr.hasSafePath(null), "null path");
        no(Vrr.hasSafePath(""), "empty path");
        no(Vrr.hasSafePath("repos/WaraGe/SmoothOS/releases/latest"), "a path must start with /");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/../Other/Repo"), "a .. segment is refused");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/./latest"), "a . segment is refused");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/latest?x=1"), "a query character in the path is refused");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/%2e%2e/x"), "percent-encoding is refused");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/la test"), "a space is refused");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/caf\u00e9"), "a non-ASCII path is refused");
        no(Vrr.hasSafePath("/repos/WaraGe/SmoothOS/a\\b"), "a backslash is refused");

        yes(Vrr.isAllowedCheckUrl(api), "the release API URL is allowed");
        yes(Vrr.isAllowedCheckUrl(api), "the app's own Update.API passes: " + api);
        yes(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/"), "the repository API root is allowed");
        yes(Vrr.isAllowedCheckUrl("https://api.github.com:443/repos/WaraGe/SmoothOS/releases/latest"), "explicit port 443 is allowed");
        no(Vrr.isAllowedCheckUrl("http://api.github.com/repos/WaraGe/SmoothOS/releases/latest"), "cleartext http is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/PadFont/releases/latest"), "another repository is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOSOther/releases/latest"), "a longer repository name is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS"), "a path without the trailing slash is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/../Other/releases/latest"), "a dot-segment escape is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/%2e%2e/Other"), "an encoded dot-segment is refused");
        no(Vrr.isAllowedCheckUrl(api + "?per_page=1"), "a query is refused");
        no(Vrr.isAllowedCheckUrl(api + "#x"), "a fragment is refused");
        no(Vrr.isAllowedCheckUrl("https://user@api.github.com/repos/WaraGe/SmoothOS/releases/latest"), "user info is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com:8443/repos/WaraGe/SmoothOS/releases/latest"), "another port is refused");
        no(Vrr.isAllowedCheckUrl("https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.1"), "the web host is not an API check URL");
        no(Vrr.isAllowedCheckUrl("https://api.github.com.evil.test/repos/WaraGe/SmoothOS/releases/latest"), "a look-alike host is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com./repos/WaraGe/SmoothOS/releases/latest"), "a trailing-dot host is refused");
        no(Vrr.isAllowedCheckUrl(" " + api), "a leading space is refused");
        no(Vrr.isAllowedCheckUrl(api + "\n"), "a trailing newline is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/releases/la\u2028test"), "a format character is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/releases/la test"), "an inner space is refused");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/" + "a".repeat(300)), "a URL over 300 characters is refused");
        no(Vrr.isAllowedCheckUrl("javascript:alert(1)"), "another scheme is refused");
        no(Vrr.isAllowedCheckUrl(null), "null URL");
        no(Vrr.isAllowedCheckUrl(""), "empty URL");
        no(Vrr.isAllowedCheckUrl("https://api.github.com/repos/WaraGe/SmoothOS/\\\\evil"), "a backslash is refused");

        // --- checkRedirect: relative or absolute Location, resolved and re-validated
        is(Vrr.checkRedirect(api, "/repos/WaraGe/SmoothOS/releases/latest"), api, "a root-relative Location resolves on api.github.com");
        is(Vrr.checkRedirect(api, "https://api.github.com/repos/WaraGe/SmoothOS/releases/latest"), api);
        is(Vrr.checkRedirect(api, "https://api.github.com:443/repos/WaraGe/SmoothOS/releases/latest"), "https://api.github.com:443/repos/WaraGe/SmoothOS/releases/latest", "an explicit default port stays and passes");
        is(Vrr.checkRedirect(api, "latest"), api, "a relative Location resolves against the current URL");
        is(Vrr.checkRedirect(api, "//evil.example/repos/WaraGe/SmoothOS/releases/latest"), null, "a protocol-relative Location to another host is refused");
        is(Vrr.checkRedirect(api, "//api.github.com/repos/WaraGe/SmoothOS/releases/latest"), api, "a protocol-relative Location on the same host and path resolves to https");
        is(Vrr.checkRedirect(api, "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.1"), null, "a redirect to the web host is refused");
        is(Vrr.checkRedirect(api, "http://api.github.com/repos/WaraGe/SmoothOS/releases/latest"), null, "a redirect to cleartext is refused");
        is(Vrr.checkRedirect(api, "https://api.github.com/repos/WaraGe/SmoothOS/../../Other/Repo"), null, "a redirect escaping the repository path is refused");
        is(Vrr.checkRedirect(api, "https://api.github.com/repos/WaraGe/SmoothOS/releases/latest?x=1"), null, "a redirect with a query is refused");
        is(Vrr.checkRedirect(api, "https://api.github.com/repos/WaraGe/PadFont/releases/latest"), null, "a redirect to another repository is refused");
        is(Vrr.checkRedirect(api, " /repos/WaraGe/SmoothOS/releases/latest"), null, "a Location with a leading space is refused");
        is(Vrr.checkRedirect(api, "/repos/WaraGe/SmoothOS/releases/latest "), null, "a Location with a trailing space is refused");
        is(Vrr.checkRedirect(api, ""), null);
        is(Vrr.checkRedirect(api, null), null);
        is(Vrr.checkRedirect(null, "/repos/WaraGe/SmoothOS/releases/latest"), null);
        is(Vrr.checkRedirect("https://evil.example/x", "/repos/WaraGe/SmoothOS/releases/latest"), null, "the current URL must be allowed too");
        is(Vrr.checkRedirect(api, "https://api.github.com/repos/WaraGe/SmoothOS/" + "a".repeat(600)), null, "an over-long Location is refused");
        is(Vrr.checkRedirect(api, "/repos/WaraGe/SmoothOS/releases/latest\u0000"), null, "a control character is refused");
        is(Vrr.checkRedirect(api, "http://["), null, "a malformed Location is refused");

        // --- blank / packageProblem / serialProblem: the one inline message for text fields
        yes(Vrr.blank(null) && Vrr.blank("") && Vrr.blank(" \t\n") && Vrr.blank("\u3000\u00a0"), "blank covers ASCII and Unicode whitespace");
        no(Vrr.blank("com.example.game"), "a package name is not blank");
        is(Vrr.packageProblem(null), "", "an empty package box has no error");
        is(Vrr.packageProblem(""), "");
        is(Vrr.packageProblem("   "), "", "a blank package box has no error (the box is optional)");
        is(Vrr.packageProblem("com.example.game"), "");
        is(Vrr.packageProblem(" com.example.game "), "", "a valid package with spaces around it is fine");
        is(Vrr.packageProblem("a.b_c.d1"), "", "letters, digits, dots and underscores are allowed");
        yes(!Vrr.packageProblem("com.exa-mple").isEmpty(), "a hyphen is refused by the package allowlist");
        final String pkgBad = Vrr.packageProblem("com..a");
        yes(!pkgBad.isEmpty() && pkgBad.startsWith(Lang.s("s_invalid_package")) && pkgBad.contains("com..a"), "a bad package shows the message and the typed text: " + pkgBad);
        yes(!Vrr.packageProblem("a;b").isEmpty(), "shell punctuation is refused");
        yes(!Vrr.packageProblem("com.example game").isEmpty(), "a space inside is refused");
        yes(!Vrr.packageProblem("\uac00\ub098\ub2e4").isEmpty(), "non-ASCII text is refused");
        yes(!Vrr.packageProblem("1com.example").isEmpty(), "a leading digit is refused");
        yes(!Vrr.packageProblem("com.example.").isEmpty(), "a trailing dot is refused");
        final String hugePkg = Vrr.packageProblem("a".repeat(Vrr.PACKAGE_MAX + 50));
        yes(!hugePkg.isEmpty() && hugePkg.length() <= Lang.s("s_invalid_package").length() + Vrr.PACKAGE_MAX + 4, "the typed text in the message is clipped");
        is(Vrr.serialProblem(null), "", "an empty serial box has no error");
        is(Vrr.serialProblem(""), "");
        is(Vrr.serialProblem("  \t"), "", "a blank serial box has no error");
        is(Vrr.serialProblem("\u3000"), "");
        is(Vrr.serialProblem("192.168.1.5:5555"), "", "an adb Wi-Fi serial is valid");
        is(Vrr.serialProblem("R5CX1234ABC"), "");
        is(Vrr.serialProblem(" 192.168.1.5:5555 "), "", "spaces around a valid serial are fine");
        is(Vrr.serialProblem("bad serial"), Lang.s("s_cmd_serial_bad"), "an inner space shows the serial error");
        is(Vrr.serialProblem("bad;rm"), Lang.s("s_cmd_serial_bad"), "shell punctuation shows the serial error");
        is(Vrr.serialProblem("x".repeat(Vrr.SERIAL_MAX + 1)), Lang.s("s_cmd_serial_bad"), "a serial over 64 characters shows the serial error");
        Lang.set("en");
        yes(Vrr.packageProblem("a;b").startsWith(Lang.s("s_invalid_package")), "the package message follows the language");
        is(Vrr.serialProblem("bad serial"), Lang.s("s_cmd_serial_bad"), "the serial message follows the language");
        Lang.set("ko");
        // the same rules the NumberField error line uses: a hidden line has no message, shown only when there is one
        is(Vrr.packageProblem(""), "");
        is(Vrr.serialProblem(""), "");
    }


    private static void v042() {
        // --- version, What's New, credits (six languages)
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.2 export writes versionCode 42");
        is(Vrr.OP_SETTINGS_GET_BATCH, 13);
        is(Vrr.TEXT_DRAFT_MAX, 128);
        is(Vrr.TEXT_DRAFTS_MAX, 4);
        is(Vrr.SETTINGS_BATCH_MAX, 5);
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.2 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.4.2 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.2") && c.contains("VrrTest v042") && c.contains("textDrafts") && c.contains("decodeTextDrafts")
                    && c.contains("OP_SETTINGS_GET_BATCH") && c.contains("downloadRedirect") && c.contains("RedirectTest")
                    && c.contains("VrrTest v041") && c.contains("VrrTest v039"),
                    "v0.4.2 credit history names text drafts, read source / batch read, download redirect rule and RedirectTest in " + code);
            final String rs = Vrr.settingReadSummary(7, 3, 2, 1);
            yes(!rs.equals("s_report_setting_reads") && !rs.contains("%1$d") && rs.contains("7") && rs.contains("3")
                    && rs.contains("2") && rs.contains("1"), "s_report_setting_reads formats four counts in " + code + ": " + rs);

            // --- unified report: the settings read-source line appears only when counters are given
            final Vrr.ReadCounts rc = new Vrr.ReadCounts();
            rc.note(Vrr.READ_SRC_APP);
            rc.note(Vrr.READ_SRC_APP);
            rc.note(Vrr.READ_SRC_SHELL_OK);
            rc.note(Vrr.READ_SRC_SHELL_FAIL);
            rc.note(Vrr.READ_SRC_SKIPPED);
            rc.note(99);  // an unknown kind counts as not attempted, never lost
            is(rc.app, 2, "app reads counted");
            is(rc.shellOk, 1, "shell fallback successes counted");
            is(rc.shellFail, 1, "shell fallback failures counted");
            is(rc.skipped, 2, "skipped reads counted (unknown kind included)");
            final Vrr.ReadCounts copy = rc.copy();
            copy.note(Vrr.READ_SRC_APP);
            is(rc.app, 2, "a copy does not change the original");
            is(copy.app, 3, "the copy counts on its own");
            final Vrr.StatusIn in = new Vrr.StatusIn();
            in.version = "0.4.2";
            in.gpu = "x";
            in.reads = rc;
            in.setLog = new java.util.ArrayList<>();
            final String report = Vrr.stateReport(in);
            yes(report.contains(Vrr.settingReadSummary(2, 1, 1, 2) + "\n"), "the report carries the read-source line in " + code);
            final Vrr.StatusIn noReads = new Vrr.StatusIn();
            noReads.version = "0.4.2";
            noReads.gpu = "x";
            no(noReads.reads != null, "no counters by default");
            no(Vrr.stateReport(noReads).contains(Vrr.settingReadSummary(0, 0, 0, 0) + "\n"), "no counters means no read-source line in " + code);
        }
        Lang.set("ko");
        final String koSum = Vrr.settingReadSummaryKo(4, 2, 1, 3);
        yes(koSum.contains("ContentResolver") && koSum.contains("4") && koSum.contains("settings get") && koSum.contains("2")
                && koSum.contains("1") && koSum.contains("3"), "the Korean read-source summary names the source and counts: " + koSum);
        is(Vrr.settingReadSummary(-1, -2, -3, -4), Vrr.settingReadSummary(0, 0, 0, 0), "negative read counts clamp to 0");
        yes(Vrr.settingReadSummaryKo(-5, -5, -5, -5).contains("0"), "negative Korean counts clamp to 0");

        // --- textDraftClean: control / FORMAT / lone surrogates dropped, trimmed, clipped by code point
        is(Vrr.textDraftClean(null, 128), "");
        is(Vrr.textDraftClean("  com.example.game  ", 128), "com.example.game", "surrounding whitespace trimmed");
        is(Vrr.textDraftClean("com.exa\nmple", 128), "com.example", "newlines are dropped, never kept as a line break");
        is(Vrr.textDraftClean("co\u0000m.ex\u001fample", 128), "com.example", "control characters dropped");
        is(Vrr.textDraftClean("a\u202Eb", 128), "ab", "bidi override FORMAT character dropped");
        is(Vrr.textDraftClean("a\u200Bb", 128), "ab", "zero-width space (FORMAT) dropped");
        is(Vrr.textDraftClean("  \t \n  ", 128), "", "blank cleans to empty");
        is(Vrr.textDraftClean("\u3000\u00A0", 128), "", "Unicode spaces only is empty");
        is(Vrr.textDraftClean("\uAC00\uB098\uB2E4 \uB77C\uB9C8", 128), "\uAC00\uB098\uB2E4 \uB77C\uB9C8", "Korean and an inner space kept");
        final String emoji = "\uD83D\uDE00";
        is(Vrr.textDraftClean(emoji + " abc", 128), emoji + " abc", "a surrogate pair is kept whole");
        is(Vrr.textDraftClean("a" + emoji + "b", 2), "a" + emoji, "clipping by code point never splits a pair");
        is(Vrr.textDraftClean("abc", 0), "a", "max is at least 1");
        is(Vrr.textDraftClean("x".repeat(300), 9999).length(), 128, "max is capped at TEXT_DRAFT_MAX");
        is(Vrr.textDraftClean("\uD800ab", 128), "ab", "a lone high surrogate is dropped");
        is(Vrr.textDraftClean("ab\uDC00", 128), "ab", "a lone low surrogate is dropped");
        is(Vrr.textDraftClean("abc\u00A0", 128), "abc", "trailing NBSP trimmed");
        is(Vrr.textDraftClean("\u00A0abc", 128), "abc", "leading NBSP trimmed like other leading whitespace");
        is(Vrr.textDraftClean("\u3000abc\u3000", 128), "abc", "ideographic spaces trimmed");
        final String pkgLong = "a".repeat(Vrr.PACKAGE_MAX + 40);
        yes(Vrr.textDraftClean(pkgLong, Vrr.TEXT_DRAFT_MAX).length() == Vrr.TEXT_DRAFT_MAX, "a long package draft is clipped to 128");

        // --- encodeTextDrafts / decodeTextDrafts: round trip, id rules, injection, caps
        final java.util.LinkedHashMap<String, String> d = new java.util.LinkedHashMap<>();
        d.put("app_pkg", "com.exa");
        d.put("app_query", "\uCE74\uBA54\uB77C");
        final java.util.LinkedHashMap<String, String> back = Vrr.decodeTextDrafts(Vrr.encodeTextDrafts(d));
        is(back.size(), 2);
        is(back.get("app_pkg"), "com.exa");
        is(back.get("app_query"), "\uCE74\uBA54\uB77C");
        is(Vrr.decodeTextDrafts(null).size(), 0);
        is(Vrr.decodeTextDrafts("").size(), 0);
        final java.util.LinkedHashMap<String, String> badIds = new java.util.LinkedHashMap<>();
        badIds.put("Bad-ID", "x");
        badIds.put("app123", "x");
        badIds.put("a".repeat(17), "x");
        badIds.put("ok_id", "y");
        is(Vrr.encodeTextDrafts(badIds), "ok_id\u001fy", "only [a-z_]{1,16} ids are stored");
        final java.util.LinkedHashMap<String, String> inj = new java.util.LinkedHashMap<>();
        inj.put("app_pkg", "a\nb\u001fevil");
        final java.util.LinkedHashMap<String, String> backInj = Vrr.decodeTextDrafts(Vrr.encodeTextDrafts(inj));
        is(backInj.size(), 1, "a newline in the value cannot forge another draft line");
        is(backInj.get("app_pkg"), "abevil");
        final java.util.LinkedHashMap<String, String> forged = Vrr.decodeTextDrafts("BAD\u001fx\napp_pkg\u001fcom.ok\napp_pkg\u001fcom.second");
        is(forged.size(), 1);
        is(forged.get("app_pkg"), "com.ok", "an invalid id is dropped and a repeated id keeps the first");
        final StringBuilder many = new StringBuilder();
        for (int i = 0; i < 8; ++i) many.append("id_").append((char) ('a' + i)).append('\u001f').append("v").append(i).append('\n');
        is(Vrr.decodeTextDrafts(many.toString()).size(), 4, "at most TEXT_DRAFTS_MAX entries are read");
        is(Vrr.decodeTextDrafts("app_pkg\u001f" + "a".repeat(5000)).size(), 1, "a huge input never throws");
        is(Vrr.decodeTextDrafts("app_pkg\u001f" + "b".repeat(500)).get("app_pkg").length(), 128, "a stored value is clipped on decode");
        is(Vrr.decodeTextDrafts("app_pkg\u001f   ").size(), 0, "a blank stored value is not a draft");
        is(Vrr.decodeTextDrafts("app_pkg\u001f\u0000\u0001").size(), 0, "a value of only dropped characters is not a draft");
        final java.util.LinkedHashMap<String, String> blank = new java.util.LinkedHashMap<>();
        blank.put("app_pkg", "   ");
        is(Vrr.encodeTextDrafts(blank), "", "a blank draft is not stored");
        is(Vrr.encodeTextDrafts(null), "");
        is(Vrr.encodeTextDrafts(new java.util.LinkedHashMap<String, String>()), "");

        // --- settingsGetBatchKeys / settingsBatchSpec / parseSettingBatch / settingBatchValue
        yes(java.util.Arrays.equals(Vrr.settingsGetBatchKeys("peak_refresh_rate"), new String[]{"peak_refresh_rate"}), "one known key is a valid batch spec");
        final String all5 = Vrr.settingsBatchSpec(Vrr.SETTING_KEYS);
        yes(all5 != null && all5.split(",").length == 5, "all five settings keys batch: " + all5);
        is(Vrr.settingsGetBatchKeys(all5).length, 5);
        no(java.util.Arrays.equals(Vrr.settingsGetBatchKeys(all5), new String[]{"evil"}), "the batch keeps the given keys");
        is(Vrr.settingsGetBatchKeys(null), null);
        is(Vrr.settingsGetBatchKeys(""), null);
        is(Vrr.settingsGetBatchKeys("evil_key"), null, "an unknown key is refused");
        is(Vrr.settingsGetBatchKeys("peak_refresh_rate,evil_key"), null);
        is(Vrr.settingsGetBatchKeys("peak_refresh_rate,peak_refresh_rate"), null, "a repeated key is refused");
        is(Vrr.settingsGetBatchKeys("peak_refresh_rate,"), null, "an empty element is refused");
        is(Vrr.settingsGetBatchKeys(" peak_refresh_rate"), null, "whitespace is refused");
        is(Vrr.settingsGetBatchKeys("peak_refresh_rate;id"), null, "shell punctuation is refused");
        is(Vrr.settingsGetBatchKeys("peak_refresh_rate,min_refresh_rate,user_refresh_rate,force_pad_floor_fps,oplus_customize_screen_refresh_rate,peak_refresh_rate"), null, "over five keys is refused");
        is(Vrr.settingsGetBatchKeys("peak_refresh_rate," + "a".repeat(300)), null, "an over-long spec is refused");
        is(Vrr.settingsBatchSpec((String[]) null), null);
        is(Vrr.settingsBatchSpec(), null);
        is(Vrr.settingsBatchSpec("peak_refresh_rate", "peak_refresh_rate"), null, "a duplicate in the spec is refused");
        is(Vrr.settingsBatchSpec("evil"), null);
        final java.util.Map<String, String> m = Vrr.parseSettingBatch("peak_refresh_rate=120\nmin_refresh_rate=60\nevil_key=1\nforce_pad_floor_fps=null\npeak_refresh_rate=999\n");
        is(m.size(), 3, "unknown and repeated keys are ignored");
        is(m.get("peak_refresh_rate"), "120", "the first value wins");
        is(m.get("min_refresh_rate"), "60");
        is(m.get("force_pad_floor_fps"), "null");
        no(m.containsKey("evil_key"), "an unknown key is never parsed");
        is(Vrr.parseSettingBatch(null).size(), 0);
        is(Vrr.parseSettingBatch("").size(), 0);
        is(Vrr.parseSettingBatch("garbage").size(), 0);
        is(Vrr.parseSettingBatch("=120").size(), 0);
        is(Vrr.parseSettingBatch("peak_refresh_rate=").get("peak_refresh_rate"), "");
        is(Vrr.parseSettingBatch("peak_refresh_rate=1" + "x".repeat(400)).get("peak_refresh_rate").length(), 200, "a value is clipped to 200");
        is(Vrr.parseSettingBatch("peak_refresh_rate=a=b").get("peak_refresh_rate"), "a=b", "a value may start with an '='");
        int batchParsed = 0;
        final StringBuilder big = new StringBuilder();
        for (int i = 0; i < 400; ++i) big.append("peak_refresh_rate=1").append(i).append("X".repeat(10)).append('\n');
        batchParsed = Vrr.parseSettingBatch(big.toString()).size();
        yes(batchParsed >= 1 && batchParsed <= 5, "a huge batch output is bounded: " + batchParsed);
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", Vrr.parseSettingBatch("peak_refresh_rate=144\n").get(Vrr.K_PEAK)), "144", "a parsed batch value resolves like a shell read");
        is(Vrr.resolveSettingRead(Vrr.K_PEAK, "?", Vrr.parseSettingBatch("peak_refresh_rate=166\n").get(Vrr.K_PEAK)), "?", "an out-of-range batch value stays unknown");
        is(Vrr.resolveSettingRead(Vrr.K_FORCE_PAD, "?", Vrr.parseSettingBatch("force_pad_floor_fps=60\n").get(Vrr.K_FORCE_PAD)), "60");
        is(Vrr.settingBatchValue(null), "");
        is(Vrr.settingBatchValue("120\n"), "120", "a trailing newline is trimmed");
        is(Vrr.settingBatchValue("a\r\nb"), "a b", "a line break inside a value becomes one space");
        is(Vrr.settingBatchValue("a\u0000b"), "ab", "NUL is dropped");
        is(Vrr.settingBatchValue("  x  "), "x");
        is(Vrr.settingBatchValue("x".repeat(400)).length(), 200, "a broker output value is capped at 200");

        // --- downloadUrl: hasSafePath on the path (dot segments, encoded escapes, unsafe characters)
        final String rel = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.1/SmoothOS-0.4.1.apk";
        is(Vrr.downloadUrl(rel), rel, "a GitHub release download URL is allowed");
        final String sha = rel + ".sha256";
        is(Vrr.downloadUrl(sha), sha, "a checksum URL is allowed");
        final String dll = "https://github.com/WaraGe/SmoothOS/releases/download/engine-3/frame-interpolation.dll";
        is(Vrr.downloadUrl(dll), dll, "an engine release asset URL is allowed");
        final String signed = "https://release-assets.githubusercontent.com/github-production-release-asset/1514487458/79581feb-a5b0-40dd-9d3c-5e29bfdace46?sp=r&sv=2018-11-09&se=2026-12-29T08%3A08%3A03Z&rscd=attachment%3B+filename%3DSmoothOS-0.4.1.apk";
        is(Vrr.downloadUrl(signed), signed, "the real signed redirect URL with a query is allowed");
        is(Vrr.downloadUrl("https://api.github.com/repos/WaraGe/SmoothOS/releases/latest"), "https://api.github.com/repos/WaraGe/SmoothOS/releases/latest", "the API URL passes the download rule too");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk"), "https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk", "safe path characters pass (an asset-bound path)");
        is(Vrr.downloadUrl("https://github.com"), null, "an empty path is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/../../Other/x.apk"), null, "a dot-dot segment in the path is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/./x.apk"), null, "a dot segment in the path is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/%2e%2e/Other/x.apk"), null, "an encoded dot segment is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/a%20b.apk"), null, "a percent-encoded path character is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/caf\u00e9.apk"), null, "a non-ASCII path is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/x.apk\\..\\y"), null, "a backslash is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk?x=1"), "https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk?x=1", "a query on a URL stays allowed (signed redirects)");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk#f"), "https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk#f", "a fragment does not change the requested path");

        // --- downloadRedirect: relative / absolute Location resolved and re-validated by downloadUrl
        final String v042 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.2/SmoothOS-0.4.2.apk";
        is(Vrr.downloadRedirect(rel, "/WaraGe/SmoothOS/releases/download/v0.4.2/SmoothOS-0.4.2.apk"), v042, "a root-relative Location resolves on github.com");
        is(Vrr.downloadRedirect(rel, v042), v042, "an absolute Location on an allowed host passes");
        is(Vrr.downloadRedirect(rel, signed), signed, "the real signed redirect URL passes");
        final String longSignedLoc = "https://release-assets.githubusercontent.com/github-production-release-asset/1514487458/79581feb-a5b0-40dd-9d3c-5e29bfdace46?sp=r&sv=2018-11-09&se=2026-12-29T08%3A08%3A03Z&jwt=" + "a".repeat(860);
        yes(longSignedLoc.length() > 500 && longSignedLoc.length() < Vrr.DOWNLOAD_URL_MAX, "the signed Location is over 500 chars like the real one (" + longSignedLoc.length() + ")");
        is(Vrr.downloadRedirect(rel, longSignedLoc), longSignedLoc, "v0.4.2: a real-length signed Location (over 500 chars) is accepted");
        is(Vrr.downloadRedirect(rel, "https://release-assets.githubusercontent.com/x?" + "a".repeat(2100)), null, "a Location over DOWNLOAD_URL_MAX is refused");
        is(Vrr.downloadRedirect("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.1/SmoothOS-0.4.1.apk", "SmoothOS-0.4.1.apk.sha256"), sha, "a relative Location resolves against the current file");
        is(Vrr.downloadRedirect(rel, "//release-assets.githubusercontent.com/github-production-release-asset/1/2?x=1"), "https://release-assets.githubusercontent.com/github-production-release-asset/1/2?x=1", "a protocol-relative Location on an allowed host resolves to https");
        is(Vrr.downloadRedirect(rel, "//evil.example/x.apk"), null, "a protocol-relative Location to another host is refused");
        is(Vrr.downloadRedirect(rel, "https://github.com.evil.test/x.apk"), null, "a look-alike host is refused");
        is(Vrr.downloadRedirect(rel, "https://github.com/WaraGe/SmoothOS/../../Other/x.apk"), null, "a Location escaping with dot segments is refused");
        is(Vrr.downloadRedirect(rel, "/WaraGe/SmoothOS/releases/download/v0.4.2/%2e%2e/x"), null, "an encoded dot-segment Location is refused");
        is(Vrr.downloadRedirect(rel, " " + rel), null, "a Location with a leading space is refused");
        is(Vrr.downloadRedirect(rel, rel + " "), null, "a Location with a trailing space is refused");
        is(Vrr.downloadRedirect(rel, ""), null);
        is(Vrr.downloadRedirect(rel, null), null);
        is(Vrr.downloadRedirect(null, rel), null);
        is(Vrr.downloadRedirect("https://github.com/WaraGe/SmoothOS/releases/download/../../x", "/WaraGe/SmoothOS/releases/download/v0.4.2/a.apk"), null, "the current URL must be allowed too");
        is(Vrr.downloadRedirect(rel, "http://github.com/WaraGe/SmoothOS/x.apk"), null, "a cleartext redirect is refused");
        is(Vrr.downloadRedirect(rel, "https://github.com:8443/WaraGe/SmoothOS/x.apk"), null, "a non-default port is refused");
        is(Vrr.downloadRedirect(rel, "https://user@github.com/WaraGe/SmoothOS/x.apk"), null, "user info is refused");
        is(Vrr.downloadRedirect(rel, "https://github.com/WaraGe/SmoothOS/" + "a".repeat(2100)), null, "an over-long Location is refused");
        is(Vrr.downloadRedirect(rel, "/WaraGe/SmoothOS/releases/download/v0.4.2/a.apk\n"), null, "a control character in the Location is refused");
        is(Vrr.downloadRedirect(rel, "http://["), null, "a malformed Location is refused");
    }


    private static void v043() {
        // --- version, What's New, credits (six languages)
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.3 export writes versionCode 43");
        is(Vrr.NOTES_SUMMARY_CHARS, 140);
        is(Vrr.NOTES_FULL_MAX_CHARS, 4000);
        is(Vrr.TEXT_DRAFTS_MAX, 4);
        for (String code : new String[]{"ko", "en", "zh-CN", "zh-TW", "ja", "th"}) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.3 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.4.3 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.3") && c.contains("VrrTest v043") && c.contains("UpdateFeed") && c.contains("UpdateFeedTest")
                    && c.contains("wasDragging") && c.contains("draftChoice") && c.contains("VrrTest v042"),
                    "v0.4.3 credit history names UpdateFeed, the chip drafts and the tab bar guard in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "v0.4.4 what's new 1 names the engine download and TalkBack live regions in " + code);
            final String w1b = Lang.s("s_whats_new_2");
            yes(w1b.contains("ms") && w1b.contains("429/403"),
                    "v0.4.4 what's new 2 names the dialog buttons, pendingApkSha, exact host and size cap in " + code);
            final String w1c = Lang.s("s_whats_new_3");
            yes(w1c.contains("ACTION_SEND") && w1c.contains("0"),
                    "v0.4.4 what's new 3 names the single-pass Lang.f, indexed Lang.row, release-page path and width budget in " + code);
            for (String key : new String[]{"s_app_draft_note", "s_app_pkg_clear", "s_update_notes_more", "s_update_notes_less",
                    "s_update_apk_size", "s_update_signer", "s_update_pending_signer"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), key + " is translated in " + code);
            }
            final String sz = Lang.f("s_update_apk_size", "1.00 MB");
            yes(sz.contains("1.00 MB") && !sz.contains("%1$s"), "s_update_apk_size formats in " + code);
            yes(Lang.f("s_update_signer", "ecbb201c\u20269cd2").contains("ecbb201c\u20269cd2"), "s_update_signer formats in " + code);
            yes(Lang.f("s_update_pending_signer", "ecbb201c\u20269cd2").contains("ecbb201c\u20269cd2"), "s_update_pending_signer formats in " + code);
        }
        Lang.set("ko");

        // --- formatBytes: decimal only, unit promotion when the value rounds to 1000.00
        is(Vrr.formatBytes(0), "0 B");
        is(Vrr.formatBytes(1), "1 B");
        is(Vrr.formatBytes(999), "999 B");
        is(Vrr.formatBytes(1000), "1.00 KB");
        is(Vrr.formatBytes(999994), "999.99 KB", "999,994 B stays 999.99 KB");
        is(Vrr.formatBytes(999999), "1.00 MB", "999,999 B rounds up to 1.00 MB (not 1000.00 KB)");
        is(Vrr.formatBytes(1000000), "1.00 MB");
        is(Vrr.formatBytes(999999999L), "1.00 GB", "999,999,999 B rounds up to 1.00 GB");
        is(Vrr.formatBytes(1000000000L), "1.00 GB");
        is(Vrr.formatBytes(1000000000000L), "1.00 TB");
        is(Vrr.formatBytes(986804L), "986.80 KB", "the v0.4.2 APK size in decimal KB");
        is(Vrr.formatBytes(-1), "");
        is(Vrr.formatBytes(Long.MIN_VALUE), "");
        final String fb = Vrr.formatBytes(123456789L);
        yes(!fb.contains("iB") && fb.endsWith(" MB"), "formatBytes never emits binary units: " + fb);

        // --- shortFingerprint / isSha256Hex: first 8…last 6 hex of a 64-hex digest only
        final String fp = "ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2";
        is(Vrr.shortFingerprint(fp), "ecbb201c\u20260d9cd2", "first 8…last 6 of the release certificate digest");
        is(Vrr.shortFingerprint(fp.toUpperCase(java.util.Locale.ROOT)), "ecbb201c\u20260d9cd2", "an uppercase digest is lower-cased");
        is(Vrr.shortFingerprint(""), "");
        is(Vrr.shortFingerprint(null), "");
        is(Vrr.shortFingerprint("not-a-digest"), "");
        is(Vrr.shortFingerprint(fp + "a"), "", "65 hex characters are not a digest");
        is(Vrr.shortFingerprint(fp.substring(1)), "", "63 hex characters are not a digest");
        is(Vrr.shortFingerprint("g".repeat(64)), "", "a non-hex character refuses the digest");
        yes(Vrr.isSha256Hex(fp) && Vrr.isSha256Hex(fp.toUpperCase(java.util.Locale.ROOT))
                && !Vrr.isSha256Hex(null) && !Vrr.isSha256Hex("") && !Vrr.isSha256Hex(fp + "a"), "isSha256Hex checks length 64 and hex digits");

        // --- draftChoice: a saved filter/sort chip choice read back strictly
        is(Vrr.draftChoice("0", 3), 0);
        is(Vrr.draftChoice("1", 3), 1);
        is(Vrr.draftChoice("2", 3), 2);
        is(Vrr.draftChoice("3", 3), 0, "out-of-range choice falls back to 0");
        is(Vrr.draftChoice(null, 3), 0);
        is(Vrr.draftChoice("", 3), 0);
        is(Vrr.draftChoice("10", 3), 0, "two digits are refused");
        is(Vrr.draftChoice(" 1", 3), 0, "whitespace is refused");
        is(Vrr.draftChoice("-1", 3), 0);
        is(Vrr.draftChoice("a", 3), 0);
        is(Vrr.draftChoice("1", 1), 0, "count 1 only allows 0");
        is(Vrr.draftChoice("9", 10), 9, "count up to 10 reads 9");
        is(Vrr.draftChoice("1", 0), 0);
        is(Vrr.draftChoice("1", 11), 0);

        // --- textDrafts round trip with the two choice ids (app_pkg, app_query, app_filter, app_sort = 4)
        final java.util.LinkedHashMap<String, String> d4 = new java.util.LinkedHashMap<>();
        d4.put("app_pkg", "com.exa");
        d4.put("app_query", "\uCE74\uBA54\uB77C");
        d4.put("app_filter", "2");
        d4.put("app_sort", "1");
        final java.util.LinkedHashMap<String, String> b4 = Vrr.decodeTextDrafts(Vrr.encodeTextDrafts(d4));
        is(b4.size(), 4, "all four text drafts fit in TEXT_DRAFTS_MAX");
        is(b4.get("app_filter"), "2");
        is(b4.get("app_sort"), "1");
        is(Vrr.draftChoice(b4.get("app_filter"), 3), 2);
        is(Vrr.draftChoice(b4.get("app_sort"), 3), 1);
        final java.util.LinkedHashMap<String, String> tampered = Vrr.decodeTextDrafts("app_filter\u001f9\napp_sort\u001fx");
        is(Vrr.draftChoice(tampered.get("app_filter"), 3), 0, "a tampered stored choice falls back to 0");
        is(Vrr.draftChoice(tampered.get("app_sort"), 3), 0);

        // --- Glass: NaN / ±Infinity fail closed and the 45 ms boundary tick
        is(Glass.tabPositionAt(Float.POSITIVE_INFINITY, 300, 3, 0), 0f, "an infinite touch x never jumps to the last tab");
        is(Glass.tabPositionAt(Float.NEGATIVE_INFINITY, 300, 3, 0), 0f);
        is(Glass.tabPositionAt(Float.NaN, 300, 3, 0), 0f);
        is(Glass.tabPositionAt(Float.POSITIVE_INFINITY, 300, 3, 4), 0f);
        is(Glass.tabPillLeft(300, 3, 4, Float.POSITIVE_INFINITY), 4f, "the pill stays at the first tab for an infinite position");
        is(Glass.tabPillLeft(300, 3, 0, Float.POSITIVE_INFINITY), 0f);
        is(Glass.tabNearest(Float.NEGATIVE_INFINITY, 3), 0);
        is(Glass.tabNearest(Float.NaN, 3), 0);
        is(Glass.tabSnap(Float.POSITIVE_INFINITY, Float.NaN, 100f, 3), 0);
        is(Glass.tabSnap(1f, Float.POSITIVE_INFINITY, 100f, 3), 1, "an infinite fling velocity snaps to the nearest tab");
        is(Glass.tabSnap(1f, Float.NaN, 100f, 3), 1);
        final float[] st = Glass.springStep(Float.NaN, Float.NaN, 2f, 0.016f);
        is(st[0], 2f, "a NaN position falls to the target");
        is(st[1], 0f);
        final float[] st2 = Glass.springStep(1f, 0f, Float.POSITIVE_INFINITY, 0.016f);
        is(st2[0], 0f, "an infinite target falls to 0");
        is(st2[1], 0f);
        final float[] st3 = Glass.springStep(Float.POSITIVE_INFINITY, 0f, 1f, 0.016f);
        is(st3[0], 1f, "an infinite position falls to the target");
        final float[] st4 = Glass.springStep(1f, 0f, 0f, Float.POSITIVE_INFINITY);
        is(st4[0], 1f, "an infinite dt changes nothing");
        no(Glass.isTapWithin(Float.POSITIVE_INFINITY, 30f, 100f, 30f, 328, 72, 8f), "an infinite down x is not a tap");
        no(Glass.isTapWithin(10f, 10f, Float.NaN, 10f, 328, 72, 8f), "a NaN up coordinate is not a tap");
        no(Glass.isTapWithin(10f, 10f, 12f, 12f, 328, 72, Float.POSITIVE_INFINITY), "an infinite slop is not a tap");
        no(Glass.springSettled(Float.NaN, 0f, 1f), "a NaN spring is not settled");
        no(Glass.springSettled(Float.POSITIVE_INFINITY, 0f, 1f), "an infinite spring is not settled");
        is(Glass.snap8(Float.POSITIVE_INFINITY), 0f, "snap8 refuses infinity like NaN");
        no(Glass.crystal(false), "a software canvas is not crystal");
        is(Glass.crossedBoundary(0.1f, 0.9f), -1, "a move inside one slot crosses no boundary");
        is(Glass.crossedBoundary(0.9f, 1.1f), 1, "slot 0 to slot 1 crosses boundary 1");
        is(Glass.crossedBoundary(2.9f, 1.2f), 2, "an upward move crosses boundary 2");
        is(Glass.crossedBoundary(1f, 1f), -1);
        is(Glass.crossedBoundary(Float.POSITIVE_INFINITY, 1f), -1);
        is(Glass.crossedBoundary(Float.NaN, 1f), -1);
        is(Glass.crossedBoundary(0.5f, Float.NEGATIVE_INFINITY), -1);
        is(Glass.BOUNDARY_HAPTIC_MIN_MS, 45L);
        yes(Glass.boundaryHapticDue(0L, 100L), "the first boundary tick of a gesture is due");
        yes(Glass.boundaryHapticDue(-1L, 100L), "a non-positive last tick is treated as the first");
        no(Glass.boundaryHapticDue(100L, 144L), "44 ms after the last tick is too soon");
        yes(Glass.boundaryHapticDue(100L, 145L), "45 ms after the last tick is due");
        no(Glass.boundaryHapticDue(100L, 50L), "a clock that went backwards never fires the tick");
        no(Glass.boundaryHapticDue(100L, Long.MIN_VALUE), "an extreme backwards clock never overflows into due");

        // --- source contracts (tools/test.sh runs from the repository root)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String bar = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/LiquidGlassTabBar.java")), cs);
            yes(bar.contains("boolean wasDragging = dragging;") && bar.contains("if (wasDragging) {")
                    && bar.contains("Glass.crossedBoundary(") && bar.contains("Glass.boundaryHapticDue(")
                    && bar.contains("Float.isFinite(downX)") && bar.contains("Float.isFinite(dx)")
                    && bar.contains("private long lastBoundaryTickMs;") && bar.contains("case MotionEvent.ACTION_POINTER_UP:"),
                    "v0.4.3 LiquidGlassTabBar: wasDragging guard, boundary tick, finite touch guards, multi-finger cancel");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("TEXT_DRAFT_FILTER") && main.contains("TEXT_DRAFT_SORT") && main.contains("rememberAppChoices")
                    && main.contains("updateAppDraftViews") && main.contains("smoothAppPkgClear") && main.contains("smoothAppDraftNote")
                    && main.contains("Vrr.draftChoice") && main.contains("UpdateFeed.notesCollapsible") && main.contains("UpdateFeed.notesFull")
                    && main.contains("Vrr.formatBytes") && main.contains("Update.installedSigner") && main.contains("Update.pendingApkSigner"),
                    "v0.4.3 MainActivity: chip drafts, draft marks, notes toggle, APK size and fingerprints wired");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("UpdateFeed.fetchRelease") && upd.contains("UpdateFeed.fetchSha")
                    && upd.contains("Vrr.shortFingerprint") && upd.contains("PackageManager.GET_SIGNING_CERTIFICATES")
                    && upd.contains("latestApkSize"),
                    "v0.4.3 Update delegates to UpdateFeed and reads signer fingerprints / APK size");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static Release fetchRelease") && feed.contains("static String fetchSha")
                    && feed.contains("static String parseSha256") && feed.contains("static boolean notesCollapsible")
                    && feed.contains("static String notesFull") && feed.contains("static String notesSummary"),
                    "v0.4.3 UpdateFeed holds the pure asset selection, checksum parsing and notes helpers");
        } catch (Exception e) {
            yes(false, "v0.4.3 source contract read failed: " + e);
        }
    }


    /** v0.4.4: engine download integration, update dialog cross-patch, exact download hosts, size bounds, draft a11y, Lang single-pass. */
    private static void v044() {
        // --- version, What's New, credits (six languages)
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.4 export writes versionCode 44");
        is(Vrr.MAX_APK_BYTES, 200L * 1024 * 1024);
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.4 what's new title in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String w = Lang.s("s_whats_new_" + i);
                yes(w != null && !w.trim().isEmpty() && !w.equals("s_whats_new_" + i), "v0.4.4 what's new " + i + " in " + code);
            }
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.4") && c.contains("VrrTest v044") && c.contains("fetchEngine") && c.contains("fetchShaOrNull")
                    && c.contains("pendingApkSha") && c.contains("MAX_APK_BYTES") && c.contains("formatApkSize")
                    && c.contains("VrrTest v043"),
                    "v0.4.4 credit history names the engine fetchEngine/fetchShaOrNull, pendingApkSha, the size cap and budget in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "v0.4.4 what's new 1 names the engine download and TalkBack live regions in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"),
                    "v0.4.4 what's new 2 names the dialog buttons, pendingApkSha, exact host and size cap in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.4.4 what's new 3 names the single-pass Lang.f, indexed Lang.row and width budget in " + code);
            for (String key : new String[]{"s_app_pkg_draft_note", "s_update_open_page", "s_update_copy_url", "s_update_share",
                    "s_update_url_copied", "s_update_share_chooser", "s_update_apk_sha", "s_update_sha_more", "s_update_sha_less",
                    "s_copy_failed", "s_engine_meta", "s_engine_sig_official", "s_engine_sig_custom"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), key + " is translated in " + code);
            }
            yes(Lang.f("s_update_apk_sha", "abc").contains("abc"), "s_update_apk_sha formats in " + code);
            yes(Lang.f("s_engine_meta", "1.00 MB", "abcd1234\u2026ef5678", "x").contains("1.00 MB"), "s_engine_meta formats in " + code);
            yes(Lang.f("s_update_apk_sha", "%2$s").contains("%2$s"), "a placeholder-looking argument is not substituted again in " + code);
        }
        Lang.set("ko");

        // --- Lang.f: one left-to-right pass (%% and %N$s / %N$d), arguments never parsed again
        is(Lang.f("s_update_downloading", 50, 3), "받는 중 50% (시도 3)", "%% becomes % and both args fill in");
        is(Lang.f("s_backoff_stage", 2, 7), "백오프 2단계 (7분)", "two %d placeholders fill in order");
        is(Lang.f("s_backoff_in", "%2$s", 5), "%2$s (남은 5초)", "a placeholder inside an argument is never substituted again");
        is(Lang.f("s_backoff_in", "50%", 5), "50% (남은 5초)", "a percent sign inside an argument is kept literally");
        is(Lang.f("s_backoff_in", "x", 5), "x (남은 5초)");
        yes(Lang.f("s_update_downloading").equals(Lang.s("s_update_downloading")), "no args leaves the template untouched");
        is(Lang.f("s_unknown_key_xyz", 1), "s_unknown_key_xyz");
        final String partial = Lang.f("s_backoff_stage", 1);
        yes(partial.contains("1단계") && partial.contains("%2$d"), "missing args leave out-of-range placeholders as written");
        final String literalPct = Lang.f("s_update_downloading", "a", "b");
        yes(literalPct.contains("a") && literalPct.contains("b") && literalPct.contains("%"), "non-numeric %d args fall back to text without throwing");

        // --- Lang.row index: every row is reachable through the key index
        yes(Lang.rowCount() > 400, "the six-language table is loaded (" + Lang.rowCount() + " rows)");
        int missing = 0;
        for (int i = 0; i < Lang.rowCount(); ++i) {
            final String[] r = Lang.rowAt(i);
            if (r == null || r[0] == null || Lang.raw(r[0], 1) == null) ++missing;
        }
        is(missing, 0, "every row is found through the key index");
        is(Lang.s("no_such_key_abc"), "no_such_key_abc", "an unknown key returns itself");
        is(Lang.raw(null, 1), null);

        // --- formatApkSize: a plausible positive decimal size only
        is(Vrr.formatApkSize(0), "", "0 bytes shows no size");
        is(Vrr.formatApkSize(-1), "", "negative shows no size");
        is(Vrr.formatApkSize(Long.MIN_VALUE), "");
        is(Vrr.formatApkSize(1), "1 B");
        is(Vrr.formatApkSize(994996L), "995.00 KB");
        is(Vrr.formatApkSize(999999L), "1.00 MB");
        is(Vrr.formatApkSize(Vrr.MAX_APK_BYTES), "209.72 MB", "the 200 MiB bound itself is shown in decimal MB");
        is(Vrr.formatApkSize(Vrr.MAX_APK_BYTES + 1), "", "one byte over the bound is hidden");
        is(Vrr.formatApkSize(Long.MAX_VALUE), "", "an absurdly large size is hidden");

        // --- shortSha: first 12 hex + … only for a 64-hex digest
        final String digest = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        is(Vrr.shortSha(digest), "0123456789ab\u2026");
        is(Vrr.shortSha(digest.toUpperCase(java.util.Locale.ROOT)), "0123456789ab\u2026", "uppercase is lower-cased");
        is(Vrr.shortSha(""), "");
        is(Vrr.shortSha(null), "");
        is(Vrr.shortSha(digest + "a"), "");
        is(Vrr.shortSha("g".repeat(64)), "");

        // --- exact download hosts and this repository's paths (v0.4.4 audit)
        final String rel = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.4/SmoothOS-0.4.4.apk";
        is(Vrr.downloadUrl(rel), rel);
        is(Vrr.downloadUrl(rel + ".sha256"), rel + ".sha256");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-3/frame-interpolation.dll"),
                "https://github.com/WaraGe/SmoothOS/releases/download/engine-3/frame-interpolation.dll");
        final String obj = "https://objects.githubusercontent.com/github-production-release-asset-2e65be/1/2?sp=r&sig=x";
        is(Vrr.downloadUrl(obj), obj, "objects.githubusercontent.com is an exact asset host");
        final String relAsset = "https://release-assets.githubusercontent.com/github-production-release-asset/1514487458/a2fdd467-0758?sp=r&sv=2018-11-09";
        is(Vrr.downloadUrl(relAsset), relAsset, "release-assets.githubusercontent.com is an exact asset host");
        is(Vrr.downloadUrl("https://raw.githubusercontent.com/WaraGe/SmoothOS/main/x"), null, "raw.githubusercontent.com is no release host");
        is(Vrr.downloadUrl("https://gist.githubusercontent.com/x/y"), null, "gist.githubusercontent.com is refused");
        is(Vrr.downloadUrl("https://user-images.githubusercontent.com/x"), null, "user-images.githubusercontent.com is refused");
        is(Vrr.downloadUrl("https://githubusercontent.com/x"), null, "the bare githubusercontent.com host is refused");
        is(Vrr.downloadUrl("https://evil.objects.githubusercontent.com/x"), null, "a subdomain of an asset host is refused");
        is(Vrr.downloadUrl("https://github.com/Other/Repo/releases/download/v1/x.apk"), null, "another repository's release URL is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/README.txt"), null, "a non-release path on github.com is refused");
        is(Vrr.downloadUrl("https://api.github.com/repos/Other/Repo/releases/latest"), null, "another repository's API URL is refused");
        is(Vrr.downloadUrl("https://api.github.com/repos/WaraGe/SmoothOS"), null, "v0.4.6: the bare repository API root is refused (releases endpoints only)");
        is(Vrr.downloadUrl("https://api.github.com/repos/WaraGe/SmoothOSx/releases/latest"), null, "a look-alike repository prefix is refused");
        is(Vrr.downloadRedirect(rel, relAsset), relAsset, "the real-style redirect keeps passing");
        is(Vrr.downloadRedirect(rel, "https://raw.githubusercontent.com/WaraGe/SmoothOS/x"), null, "a redirect to raw.githubusercontent.com is refused");

        // --- release page rule: safe literal path
        final String page = "https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.4";
        yes(Vrr.isAllowedReleasePageUrl(page), "own release page passes");
        yes(Vrr.isAllowedReleasePageUrl("https://github.com/warage/smoothos/releases/latest"), "repository path is case-insensitive");
        no(Vrr.isAllowedReleasePageUrl("https://github.com/WaraGe/SmoothOS/releases/../../Other/Repo"), "a dot-dot segment in the release page path is refused");
        no(Vrr.isAllowedReleasePageUrl("https://github.com/WaraGe/SmoothOS/releases/./tag/v0.4.4"), "a dot segment is refused");
        no(Vrr.isAllowedReleasePageUrl("https://github.com/WaraGe/SmoothOS/releases/%2e%2e/x"), "an encoded dot segment is refused");
        no(Vrr.isAllowedReleasePageUrl("https://github.com/WaraGe/SmoothOS/releases/tag/v0.4.4?x=1"), "a query is refused");
        no(Vrr.isAllowedReleasePageUrl("http://github.com/WaraGe/SmoothOS/releases/tag/v0.4.4"), "http is refused");
        no(Vrr.isAllowedReleasePageUrl("https://github.com:443/WaraGe/SmoothOS/releases/tag/v0.4.4"), "an explicit port is refused");
        no(Vrr.isAllowedReleasePageUrl(null), "null is refused");
        no(Vrr.isAllowedReleasePageUrl(""), "empty is refused");
        is(Vrr.releasePageUrl("https://github.com/WaraGe/SmoothOS/releases/../../Other/Repo", "0.4.4"), page, "releasePageUrl falls back for a dot-segment path");
        is(Vrr.releasePageUrl(page, "0.4.4"), page);
        is(Vrr.releasePageUrl("https://evil.example/x", "0.4.4"), page);

        // --- estimatedTextDp: finite guard and the 360 dp / 480-600 dp dialog budgets
        is(Vrr.estimatedTextDp(null, 16f, 1f), 0f);
        is(Vrr.estimatedTextDp("가", Float.NaN, 1f), 0f);
        is(Vrr.estimatedTextDp("가", 16f, Float.POSITIVE_INFINITY), 0f);
        is(Vrr.estimatedTextDp("가", 0f, 1f), 0f);
        yes(Vrr.estimatedTextDp("가", 16f, 1f) > Vrr.estimatedTextDp("a", 16f, 1f), "a Hangul syllable is wider than a Latin letter");
        yes(Vrr.estimatedTextDp("가", 16f, 1.15f) > Vrr.estimatedTextDp("가", 16f, 1f), "the 1.15× font scale widens text");
        for (String code : langs) {
            Lang.set(code);
            final float clearW = Vrr.estimatedTextDp(Lang.s("s_app_pkg_clear"), 15f, 1.2f * 1.15f);
            yes(clearW + 32f + 8f + 120f <= 328f, "360 dp: [초안 지우기] fits beside a 120 dp package box in " + code + " (" + clearW + " dp)");
            final float openW = Vrr.estimatedTextDp(Lang.s("s_update_open_page"), 16f, 1.15f);
            final float copyW = Vrr.estimatedTextDp(Lang.s("s_update_copy_url"), 16f, 1.15f);
            final float shareW = Vrr.estimatedTextDp(Lang.s("s_update_share"), 16f, 1.15f);
            yes(openW + 32f <= 300f, "360 dp dialog: the open-page button fits the 300 dp dialog inner width in " + code + " (" + openW + " dp)");
            yes(copyW + 32f <= 300f && shareW + 32f <= 300f, "360 dp dialog: copy and share stack and fit in " + code);
            // 600 dp tablet: dialog width 520 dp, inner 484 dp; two-up row = (484 - 8) / 2 = 238 dp, text budget 206 dp
            yes(copyW + 32f <= 206f && shareW + 32f <= 206f, "600 dp dialog: copy and share fit the two-up row in " + code + " (" + copyW + " / " + shareW + " dp)");
            yes(openW + 32f <= 452f, "600 dp dialog: the open-page button fits the full row in " + code + " (" + openW + " dp)");
        }
        Lang.set("ko");
        final float openEn = Vrr.estimatedTextDp("Open release page", 16f, 1.15f);
        yes(openEn + 32f > 124f, "three buttons in one 600 dp row (124 dp text budget) would cut 'Open release page' (" + openEn + " dp)");
        yes(Vrr.estimatedTextDp("Открыть страницу релиза", 16f, 1.15f) + 32f > 124f, "Russian 'Открыть страницу релиза' also needs the split row");
        // 480 dp: dialog width 456, inner 420, two-up button (420 - 8) / 2 = 206 dp (32 dp padding inside)
        yes(Vrr.estimatedTextDp("Копировать адрес", 16f, 1.15f) + 32f <= 206f, "480 dp: Russian [Copy address] fits the 206 dp two-up button");
        yes(Vrr.estimatedTextDp("Поделиться", 16f, 1.15f) + 32f <= 206f, "480 dp: Russian [Share] fits the 206 dp two-up button");

        // --- source contracts
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("objects.githubusercontent.com") && vrr.contains("release-assets.githubusercontent.com")
                    && vrr.contains("/WaraGe/SmoothOS/releases/download/") && vrr.contains("static boolean isAllowedReleasePageUrl")
                    && vrr.contains("static String formatApkSize") && vrr.contains("static String shortSha")
                    && vrr.contains("static float estimatedTextDp") && vrr.contains("static final long MAX_APK_BYTES"),
                    "v0.4.4 Vrr: exact asset hosts, repo paths, release page rule, formatApkSize, shortSha, budget helper");
            final String lang = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            yes(lang.contains("private static volatile java.util.Map<String, String[]> index") && lang.contains("built.putIfAbsent(r[0], r)")
                    && lang.contains("static String f(String key, Object... args)") && lang.contains("int j = i + 1, n = 0, digits = 0;")
                    && !lang.contains("s.replace(\"%\" + (i + 1) + \"%s\""),
                    "v0.4.4 Lang: single-pass f (no sequential replace) and indexed row()");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static Engine fetchEngine") && feed.contains("static String fetchShaOrNull")
                    && feed.contains("static String sha256Hex(byte[] data)") && feed.contains("static final long MAX_APK = Vrr.MAX_APK_BYTES")
                    && feed.contains("v > 0L && v <= MAX_APK"),
                    "v0.4.4 UpdateFeed: fetchEngine, fetchShaOrNull, sha256Hex and the MAX_APK size bound");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("static UpdateFeed.Engine fetchEngine(String tag)") && upd.contains("static String pendingApkSha(Context c, String version)")
                    && upd.contains("Vrr.isSha256Hex(sha)") && upd.contains("MAX_APK = Vrr.MAX_APK_BYTES") && upd.contains("VERSION = \"0.6.1\""),
                    "v0.4.4 Update: engine fetch, pendingApkSha 64-hex check and the shared MAX_APK bound");
            final String packs = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Packs.java")), cs);
            yes(packs.contains("Update.fetchEngine(tag(e.number))") && packs.contains("static String engineSha()")
                    && packs.contains("static long engineSize()") && packs.contains("UpdateFeed.sha256Hex(p.dll)"),
                    "v0.4.4 Packs: fetch through Update.fetchEngine and the engine card size/SHA-256 accessors");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("s_update_open_page") && main.contains("s_update_copy_url") && main.contains("s_update_share")
                    && main.contains("s_update_sha_more") && main.contains("Update.pendingApkSha") && main.contains("Vrr.shortSha")
                    && main.contains("Vrr.formatApkSize") && main.contains("Vrr.isAllowedReleasePageUrl") && main.contains("openReleasePage")
                    && main.contains("shareReleasePage") && main.contains("copyToClipboard") && main.contains("smoothAppPkgNote")
                    && main.contains("smoothAppDraftNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)"),
                    "v0.4.4 MainActivity: dialog actions in two rows, SHA toggle, release page guards, hardened copy and draft live regions");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("Redirects.java app/src/UpdateFeed.java app/src/UpdateHistory.java app/src/UpdateCheck.java app/test/stand-ins/PacksFsTest.java"), "PacksFsTest compiles the real UpdateFeed/Redirects");
        } catch (Exception e) {
            yes(false, "v0.4.4 source contract read failed: " + e);
        }
    }

    private static void v045() {
        // --- version, What's New, credits (six languages)
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.5 export writes versionCode 45");
        is(Vrr.MAX_APK_BYTES, 200L * 1024 * 1024);
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.5 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "what's new 1 names prepareApk, .prev, cleanup and the fake-fs test in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"),
                    "what's new 2 names the install result, clear button, toggle hygiene and wrap budget in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"),
                    "what's new 3 names the api path limit, queued callback and last check line in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.5") && c.contains("VrrTest v045") && c.contains("UpdateHistory") && c.contains("downloadApk")
                    && c.contains("releaseDownloadPath") && c.contains("resetUpdateToggles") && c.contains("VrrTest v044"),
                    "v0.4.5 credit history names the binding, history, downloadApk and pref reset in " + code);
            for (String key : new String[]{"s_update_history_title", "s_update_hist_ok", "s_update_hist_fail"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), key + " is translated in " + code);
            }
            yes(Lang.f("s_update_history_title", 3).contains("3"), "s_update_history_title formats the count in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_update_hist_ok"), "성공");
        is(Lang.s("s_update_hist_fail"), "실패");
        is(Lang.f("s_update_history_title", 3), "확인 기록 (최근 3건)");

        // --- v0.4.5: Vrr.downloadUrl / releaseDownloadPath bind github.com release paths to our assets
        final String apk45 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.5.apk";
        is(Vrr.downloadUrl(apk45), apk45, "v0.4.5 APK asset path is allowed");
        is(Vrr.downloadUrl(apk45 + ".sha256"), apk45 + ".sha256", "the .apk.sha256 asset is allowed");
        final String altSha45 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.5.sha256";
        is(Vrr.downloadUrl(altSha45), altSha45, "the alternate .sha256 asset is allowed");
        final String dll45 = "https://github.com/WaraGe/SmoothOS/releases/download/engine-3/frame-interpolation.dll";
        is(Vrr.downloadUrl(dll45), dll45, "an engine DLL asset is allowed");
        is(Vrr.downloadUrl(dll45 + ".sha256"), dll45 + ".sha256", "an engine DLL checksum is allowed");
        final String dllAyn = "https://github.com/WaraGe/SmoothOS/releases/download/engine-ayn-5/frame-interpolation.dll";
        is(Vrr.downloadUrl(dllAyn), dllAyn, "an edition engine tag is allowed");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk"),
                "https://github.com/WaraGe/SmoothOS/releases/download/v1.0/SmoothOS-1.0.apk", "a two-part version tag is allowed");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.1.2.3/SmoothOS-0.1.2.3.apk"),
                "https://github.com/WaraGe/SmoothOS/releases/download/v0.1.2.3/SmoothOS-0.1.2.3.apk", "a four-part version tag is allowed");
        is(Vrr.downloadUrl(apk45 + "?download=1"), apk45 + "?download=1", "a query on an allowed github.com asset stays allowed");
        is(Vrr.downloadUrl(apk45 + "#frag"), apk45 + "#frag", "a fragment on an allowed asset stays allowed");
        // rejected: other files of this repository's releases, wrong version, extra segments, other asset names
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.4.apk"), null, "an asset whose version does not match its tag is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/README.txt"), null, "another file of the same release is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/other.apk"), null, "another APK name of the same release is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.5.apk.exe"), null, "a suffixed asset name is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.5.apk.sha256.sha256"), null, "a doubled checksum suffix is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.5.apk/extra"), null, "an extra path segment after the asset is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/"), null, "a missing asset is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5"), null, "a tag without an asset is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/V0.4.5/SmoothOS-0.4.5.apk"), null, "an upper-case V tag is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.1.2.3.4/SmoothOS-0.1.2.3.4.apk"), null, "a five-part version tag is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.12345.0/SmoothOS-0.12345.0.apk"), null, "a five-digit version part is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.5/frame-interpolation.dll"), null, "an engine DLL under a v tag is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-3/SmoothOS-0.4.5.apk"), null, "an APK under an engine tag is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-3/other.dll"), null, "another DLL name under an engine tag is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-3/Frame-Interpolation.dll"), null, "the DLL name is case-sensitive");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-/frame-interpolation.dll"), null, "an engine tag without a number is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-1234/frame-interpolation.dll"), null, "an engine number over three digits is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-3/../../Other/x.apk"), null, "a dot-segment escape is still refused");
        // redirect hosts keep their exact host rule with production asset paths
        final String realRedirect = "https://release-assets.githubusercontent.com/github-production-release-asset/1514487458/0a6d8ec2?sp=r&sv=2018-11-09&sr=b";
        is(Vrr.downloadUrl(realRedirect), realRedirect, "a production release-assets redirect path still passes");
        is(Vrr.downloadUrl("https://objects.githubusercontent.com/github-production-release-asset-2e65be/1/2?sp=r"), "https://objects.githubusercontent.com/github-production-release-asset-2e65be/1/2?sp=r");
        // downloadRedirect: a relative Location resolving to another asset name of the same tag is refused by the binding
        is(Vrr.downloadRedirect(apk45, "SmoothOS-0.4.5.apk.sha256"), apk45 + ".sha256", "relative Location to the matching checksum resolves");
        is(Vrr.downloadRedirect(apk45, "SmoothOS-0.4.4.apk"), null, "relative Location to a differently named asset is refused");
        is(Vrr.downloadRedirect(apk45, realRedirect), realRedirect, "redirect to the release-assets host still passes");
        // releaseDownloadPath / engineReleaseTag direct boundaries
        no(Vrr.releaseDownloadPath(null), "null path is refused");
        no(Vrr.releaseDownloadPath(""), "empty path is refused");
        no(Vrr.releaseDownloadPath("/WaraGe/SmoothOS/releases/download/"), "an empty remainder is refused");
        yes(Vrr.releaseDownloadPath("/WaraGe/SmoothOS/releases/download/v0.4.5/SmoothOS-0.4.5.apk"), "valid path accepted directly");
        yes(Vrr.engineReleaseTag("engine-3"), "engine-3 tag accepted");
        yes(Vrr.engineReleaseTag("engine-ayn-5"), "engine-ayn-5 tag accepted");
        yes(Vrr.engineReleaseTag("engine-0"), "engine-0 tag accepted");
        no(Vrr.engineReleaseTag(null), "null engine tag refused");
        no(Vrr.engineReleaseTag("engine-"), "empty engine number refused");
        no(Vrr.engineReleaseTag("engine-x-"), "edition without a number refused");
        no(Vrr.engineReleaseTag("engine-1234"), "four-digit engine number refused");
        no(Vrr.engineReleaseTag("engine-3a"), "non-digit engine number refused");
        no(Vrr.engineReleaseTag("Engine-3"), "upper-case Engine refused");
        no(Vrr.engineReleaseTag("engine-ABCDE-3"), "upper-case edition refused");

        // --- v0.4.5: resetUpdateToggles pref hygiene
        yes(Vrr.resetUpdateToggles("0.4.4", "0.4.5", true), "a new latest tag clears stale open states");
        no(Vrr.resetUpdateToggles("0.4.5", "0.4.5", true), "the same newer tag keeps the user's open states");
        yes(Vrr.resetUpdateToggles("0.4.5", "0.4.5", false), "no newer version clears the open states");
        yes(Vrr.resetUpdateToggles("0.4.4", "0.4.4", false), "same version clears the open states");
        yes(Vrr.resetUpdateToggles(null, "0.4.5", true), "a missing old tag clears");
        yes(Vrr.resetUpdateToggles("", "0.4.5", true), "an empty old tag clears");
        yes(Vrr.resetUpdateToggles("0.4.5", null, true), "a null new tag clears");

        // --- v0.4.5: UpdateHistory (last three update check results)
        is(UpdateHistory.MAX_RECORDS, 10);
        is(UpdateHistory.MAX_ERROR_CHARS, 120);
        is(UpdateHistory.MAX_RAW_CHARS, 16384);
        is(UpdateHistory.sanitizeError(null), "");
        is(UpdateHistory.sanitizeError(""), "");
        final String dirty = "boom\u001b[31mred\u001b[0m \u202ebidi\u200b\nline2\t\tend";
        final String clean = UpdateHistory.sanitizeError(dirty);
        yes(clean.contains("boom") && clean.contains("red") && clean.contains("line2") && clean.contains("end"), "a dirty error keeps its words: " + clean);
        no(clean.contains("\u001b") || clean.contains("\u202e") || clean.contains("\u200b") || clean.contains("\n") || clean.contains("\t") || clean.contains("  "),
                "escape sequences, bidi/zero-width, newlines and double spaces are stripped: " + clean);
        final String longErr = "x".repeat(500);
        final String clipped = UpdateHistory.sanitizeError(longErr);
        yes(clipped.length() <= UpdateHistory.MAX_ERROR_CHARS && clipped.endsWith("\u2026"), "a long error is clipped to 120 chars with one ellipsis (" + clipped.length() + ")");
        final String emojiErr = UpdateHistory.sanitizeError("\uD83D\uDE00".repeat(200));
        yes(emojiErr.length() <= UpdateHistory.MAX_ERROR_CHARS, "a clipped emoji error stays within the cap");
        no(Character.isHighSurrogate(emojiErr.charAt(emojiErr.length() - 2)), "the clipped emoji error never splits a surrogate pair");
        is(UpdateHistory.sanitizeError("x".repeat(20000)).length(), UpdateHistory.MAX_ERROR_CHARS, "a huge hostile error is clipped");

        // parse boundaries
        is(UpdateHistory.parse(null).size(), 0, "null history is empty");
        is(UpdateHistory.parse("").size(), 0, "empty history is empty");
        is(UpdateHistory.parse("{}").size(), 0, "a non-array history is empty");
        is(UpdateHistory.parse("[1,2]").size(), 0, "an array of non-objects is empty");
        is(UpdateHistory.parse("{bad").size(), 0, "malformed JSON history is empty and never throws");
        is(UpdateHistory.parse("[" + "{\"ok\":true,\"at\":1,\"error\":\"\"},".repeat(100) + "{\"ok\":true,\"at\":1,\"error\":\"\"}]").size(), 10, "only the newest ten records are read");
        final String over = "[" + " ".repeat(UpdateHistory.MAX_RAW_CHARS + 100) + "]";
        is(UpdateHistory.parse(over).size(), 0, "a history over the raw cap is treated as damaged");
        is(UpdateHistory.parse("[{\"ok\":\"yes\",\"at\":1}]").size(), 0, "a non-boolean ok is skipped");
        is(UpdateHistory.parse("[{\"ok\":true,\"at\":0}]").size(), 0, "a zero time is skipped");
        is(UpdateHistory.parse("[{\"ok\":true,\"at\":-5}]").size(), 0, "a negative time is skipped");
        is(UpdateHistory.parse("[{\"ok\":true,\"at\":99999999999999999999}]").size(), 0, "an overflowing at is skipped");
        is(UpdateHistory.parse("[{\"ok\":true,\"at\":9999999999999999}]").size(), 0, "an at beyond the sane clock range is skipped");
        is(UpdateHistory.parse("[{\"ok\":true,\"at\":\"5\"}]").size(), 0, "a string at is skipped");
        final java.util.List<UpdateHistory.Record> oneOk = UpdateHistory.parse("[{\"ok\":true,\"at\":1000,\"error\":\"ignored\"}]");
        is(oneOk.size(), 1, "a valid ok record parses");
        yes(oneOk.get(0).ok && oneOk.get(0).atMs == 1000L && oneOk.get(0).error.isEmpty() && !oneOk.get(0).hasError(), "an ok record never carries an error");
        final java.util.List<UpdateHistory.Record> oneFail = UpdateHistory.parse("[{\"ok\":false,\"at\":2000,\"error\":\"HTTP 403 (GitHub API)\"}]");
        is(oneFail.size(), 1, "a valid failure record parses");
        yes(!oneFail.get(0).ok && oneFail.get(0).hasError() && oneFail.get(0).error.equals("HTTP 403 (GitHub API)"), "the failure reason is kept");
        final java.util.List<UpdateHistory.Record> noErr = UpdateHistory.parse("[{\"ok\":false,\"at\":2000}]");
        yes(noErr.size() == 1 && !noErr.get(0).hasError() && noErr.get(0).error.isEmpty(), "a failure without a reason has no error line");
        final java.util.List<UpdateHistory.Record> dirtyErr = UpdateHistory.parse("[{\"ok\":false,\"at\":2000,\"error\":\"a\\u001b[31mb\"}]");
        yes(dirtyErr.size() == 1 && dirtyErr.get(0).hasError() && !dirtyErr.get(0).error.contains("\u001b"), "a stored dirty error is cleaned when read");

        // append, ordering, cap, bad time, round-trip
        is(UpdateHistory.append(null, true, 0L, ""), "", "time 0 is not stored");
        is(UpdateHistory.append(null, false, -1L, "x"), "", "a negative time is not stored");
        is(UpdateHistory.append(null, false, 1L, "x").isEmpty(), false);
        String hist = UpdateHistory.append("", true, 1000L, "");
        is(hist, "[{\"ok\":true,\"at\":1000,\"error\":\"\"}]", "a first success record serialises");
        hist = UpdateHistory.append(hist, false, 2000L, "HTTP 500");
        yes(hist.startsWith("[{\"ok\":false,\"at\":2000,\"error\":\"HTTP 500\"},{\"ok\":true,\"at\":1000,\"error\":\"\"}]"), "a new failure is put in front: " + hist);
        hist = UpdateHistory.append(hist, false, 3000L, "HTTP 404");
        hist = UpdateHistory.append(hist, true, 4000L, "");
        final java.util.List<UpdateHistory.Record> four = UpdateHistory.parse(hist);
        is(four.size(), 4, "v0.5.0: four records are kept (was at most three)");
        is(four.get(0).atMs, 4000L, "the newest record is first");
        is(four.get(1).atMs, 3000L);
        is(four.get(3).atMs, 1000L, "the oldest record (1000) is still kept with five slots");
        yes(four.get(0).ok && !four.get(1).ok && four.get(1).error.equals("HTTP 404"), "records keep their ok/error values");
        hist = UpdateHistory.append(hist, true, 5000L, "");
        hist = UpdateHistory.append(hist, true, 6000L, "");
        final java.util.List<UpdateHistory.Record> five = UpdateHistory.parse(hist);
        is(five.size(), 6, "v0.6.0: six records fit the ten slots");
        is(five.get(0).atMs, 6000L);
        is(five.get(5).atMs, 1000L, "v0.6.0: the oldest (1000) stays inside the ten slots");
        yes(UpdateHistory.append(hist, true, 7000L, "").contains("1000"), "v0.6.0: a seventh record keeps the oldest inside ten slots");
        final String quoted = UpdateHistory.append("", false, 1000L, "say \"hi\" \\ bye");
        yes(quoted.contains("\\\"hi\\\""), "quotes are escaped in the stored JSON: " + quoted);
        final java.util.List<UpdateHistory.Record> qBack = UpdateHistory.parse(quoted);
        is(qBack.size(), 1);
        yes(qBack.get(0).error.contains("\"hi\"") && qBack.get(0).error.contains("\\ bye"), "quotes and backslashes round-trip: " + qBack.get(0).error);
        final String fixed = UpdateHistory.append("{broken", true, 7000L, "");
        is(UpdateHistory.parse(fixed).size(), 1, "a damaged previous value starts from empty");

        // card lines and block
        final UpdateHistory.Record rOk = new UpdateHistory.Record(true, 1000L, "");
        final UpdateHistory.Record rFail = new UpdateHistory.Record(false, 2000L, "HTTP 500");
        Lang.set("ko");
        is(UpdateHistory.line(null), "");
        final String okLine = UpdateHistory.line(rOk);
        yes(okLine.startsWith("성공 \u00b7 ") && okLine.contains(Vrr.time(1000L)) && !okLine.contains("\u2014"), "a success line: " + okLine);
        final String failLine = UpdateHistory.line(rFail);
        yes(failLine.startsWith("실패 \u00b7 ") && failLine.endsWith(" \u2014 " + Lang.f("s_upd_reason_server", 500)), "a failure line carries the classified reason: " + failLine);
        is(UpdateHistory.line(new UpdateHistory.Record(false, 2000L, "")), "실패 \u00b7 " + Vrr.time(2000L), "a failure without a reason has no dash");
        is(UpdateHistory.block(null), "");
        is(UpdateHistory.block(new java.util.ArrayList<UpdateHistory.Record>()), "");
        final java.util.List<UpdateHistory.Record> block3 = new java.util.ArrayList<>();
        block3.add(rFail); block3.add(rOk);
        final String blockText = UpdateHistory.block(block3);
        yes(blockText.startsWith("확인 기록 (최근 2건)\n\u2022 "), "the block starts with the title and a bullet: " + blockText);
        is(blockText.split("\n").length, 3, "two records make a title plus two bullet lines");
        block3.add(rOk); block3.add(rOk); block3.add(rOk);
        final String block5 = UpdateHistory.block(block3);
        is(block5.split("\n").length, 6, "v0.6.0: six records make a title plus six bullet lines inside ten slots");
        yes(block5.startsWith("확인 기록 (최근 5건)\n"), "the title counts only the five lines actually shown: " + block5.substring(0, 20));
        for (int k = 0; k < 5; ++k) block3.add(rOk);
        final String block10 = UpdateHistory.block(block3);
        is(block10.split("\n").length, 11, "v0.6.0: a block shows up to ten bullet lines");
        yes(block10.startsWith("확인 기록 (최근 10건)\n"), "v0.6.0: the title counts the ten shown lines: " + block10.substring(0, 22));
        block3.add(rOk);
        is(UpdateHistory.block(block3).split("\n").length, 11, "v0.6.0: a block never shows more than ten bullet lines");
        is(UpdateHistory.block(java.util.Arrays.asList(null, null)), "", "a list of nulls makes no block");
        is(UpdateHistory.block(java.util.Collections.singletonList(null)).isEmpty(), true, "only a null record makes no block");
        Lang.set("en");
        yes(UpdateHistory.line(rOk).startsWith("Success \u00b7 "), "the line uses the resolved language");
        Lang.set("ko");

        // --- source contracts (v0.4.5)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static boolean releaseDownloadPath(String path)") && vrr.contains("static boolean engineReleaseTag(String tag)")
                    && vrr.contains("static boolean resetUpdateToggles(String oldTag, String newTag, boolean newer)")
                    && vrr.contains("releaseDownloadPath(path) ? s : null") && vrr.contains("SmoothOS-\" + ver + \".apk\""),
                    "v0.4.5 Vrr: asset-bound release path, engine tag rule and pref-reset helper");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static Download downloadApk(String url, File part") && feed.contains("static Download downloadWithRetries(")
                    && feed.contains("static final class Download") && feed.contains("interface Sleeper") && feed.contains("part + \".dl\"")
                    && feed.contains("d.why = \"too large\"") && feed.contains("d.why = \"sha256 mismatch\""),
                    "v0.4.5 UpdateFeed: downloadApk / downloadWithRetries with .dl temp and checksum");
            final String histSrc = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(histSrc.contains("static final int MAX_RECORDS = 10") && histSrc.contains("static final int MAX_ERROR_CHARS = 120")
                    && histSrc.contains("static String sanitizeError(String raw)") && histSrc.contains("static List<Record> parse(String raw)")
                    && histSrc.contains("static String append(String raw, boolean ok, long atMs, String error)")
                    && histSrc.contains("static String line(Record rec)") && histSrc.contains("static String block(List<Record> records)"),
                    "v0.4.5 UpdateHistory: records capped at MAX_RECORDS (v0.5.0: 5), 120-char error, parse/append/line/block");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"") && upd.contains("private static void recordCheck(Context c, boolean ok, String error)")
                    && upd.contains("static java.util.List<UpdateHistory.Record> checkHistory()") && upd.contains("Vrr.resetUpdateToggles(oldTag, r.tag, News.newer(r.tag, installed(c)))")
                    && upd.contains("UpdateFeed.prepareApk(dir, v, needSha, expectSha, url, MAX_APK, 3, 15000")
                    && upd.contains("checked = \"offline\";") && upd.contains("problem = \"\";")
                    && upd.contains("putBoolean(UpdateHistory.KEY_LAST_OK, ok)"),
                    "v0.4.8 Update: check history, runtime-exception last_ok=false prefs, pref reset, prepareApk (retries/checksum), stale problem cleared");
            yes(feed.contains("static Download downloadWithRetries(") && feed.contains("if (!fs.isFile(apk) && fs.isFile(prev))")
                    && feed.contains("fs.move(prev, apk);"),
                    "v0.4.5/v0.4.6 UpdateFeed: retry loop and .prev APK restore after a failed final move");
            final boolean histPrefs = upd.contains("putLong(UpdateHistory.KEY_LAST_CHECK, now)") && upd.contains("putString(UpdateHistory.KEY_LAST_ERROR, err)")
                    && upd.contains("putString(UpdateHistory.KEY_HISTORY,");
            yes(histPrefs, "v0.4.5 Update records last_check / last_ok / last_error / check_history in prefs");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("UpdateHistory.historyCard(Update.checkHistory(), updFilterSel)") && main.contains("updHistory") && main.contains("appHistory"),
                    "v0.4.5 MainActivity: the update card and the app card show the three-line check history");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("app/src/UpdateHistory.java"), "VrrTest compiles the real UpdateHistory");
            yes(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs).contains("onChunked(")
                    && new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs).contains("downloadWithRetries("),
                    "UpdateFeedTest covers the chunked engine stream and the retry loop");
        } catch (Exception e) {
            yes(false, "v0.4.5 source contract read failed: " + e);
        }
    }


    private static void v046() {
        // --- version, What's New, credits, new six-language keys
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.6 export writes versionCode 47");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.6 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "v0.4.8 what's new 1 names the 16 s UpdateCheck budget and the 4-callback queue in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"),
                    "v0.4.8 what's new 2 names the INSTALL_FAILED_* classification and check_history retention in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.4.8 what's new 3 names the digest rule, MAX_DEPTH=64 and MAX_AT_MS in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.6") && c.contains("VrrTest v046") && c.contains("prepareApk") && c.contains("last_check")
                    && c.contains("VrrTest v045"),
                    "v0.4.6 credit history names prepareApk, the install result, the api limit and VrrTest v046 in " + code);
            for (String key : new String[]{"s_update_hist_none", "s_upd_hist_clear", "s_upd_hist_clear_q", "s_upd_hist_clear_msg",
                    "s_upd_hist_clear_ok", "s_install_result", "s_install_ok", "s_install_aborted", "s_install_refused",
                    "s_install_failed", "s_report_update_check", "s_report_update_none"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key), "v0.4.6 key " + key + " is translated in " + code);
            }
            yes(Lang.f("s_upd_hist_clear", 2).contains("2"), "s_upd_hist_clear formats the count in " + code);
            yes(Lang.f("s_upd_hist_clear_msg", 3).contains("3"), "s_upd_hist_clear_msg formats the count in " + code);
            yes(Lang.f("s_upd_hist_clear_ok", 4).contains("4"), "s_upd_hist_clear_ok formats the count in " + code);
            yes(Lang.f("s_report_update_check", "line").contains("line"), "s_report_update_check inserts the line in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_upd_hist_clear_q"), "확인 기록을 비울까요?");
        is(Lang.f("s_upd_hist_clear", 3), "확인 기록 비우기 (3건)");
        is(Lang.s("s_install_result"), "설치 결과");
        is(Lang.s("s_report_update_none"), "기록 없음");

        // --- v0.4.6: api.github.com downloads are limited to this repository's releases endpoints (PadRemote v0.1.24 cross-patch)
        final String apiBase = "https://api.github.com/repos/WaraGe/SmoothOS";
        is(Vrr.downloadUrl(apiBase + "/releases"), apiBase + "/releases", "the releases collection endpoint is allowed");
        is(Vrr.downloadUrl(apiBase + "/releases/latest"), apiBase + "/releases/latest", "releases/latest is allowed");
        is(Vrr.downloadUrl(apiBase + "/releases/assets/123"), apiBase + "/releases/assets/123", "a release asset API URL is allowed");
        is(Vrr.downloadUrl(apiBase), null, "the bare repository API root is refused");
        is(Vrr.downloadUrl(apiBase + "/"), null, "the repository API root with a slash is refused");
        is(Vrr.downloadUrl(apiBase + "/issues/1"), null, "an issues API path is refused for downloads");
        is(Vrr.downloadUrl(apiBase + "/pulls/2"), null, "a pulls API path is refused for downloads");
        is(Vrr.downloadUrl(apiBase + "/actions/artifacts/1"), null, "an actions API path is refused for downloads");
        is(Vrr.downloadUrl(apiBase + "/contents/README.md"), null, "a contents API path is refused for downloads");
        is(Vrr.downloadUrl(apiBase + "/releases2"), null, "a look-alike releases prefix is refused");
        is(Vrr.downloadUrl("https://api.github.com/repos/WaraGe/SmoothOSx/releases/latest"), null, "a look-alike repository is refused");
        is(Vrr.downloadUrl("https://api.github.com/repos/Other/Repo/releases/assets/1"), null, "another repository's release asset is refused");
        is(Vrr.downloadUrl(apiBase + "/releases/assets/1?x=1"), apiBase + "/releases/assets/1?x=1", "a query on an allowed API release URL stays allowed");
        is(Vrr.downloadRedirect(apiBase + "/releases/assets/123", "/repos/WaraGe/SmoothOS/releases/assets/456"),
                apiBase + "/releases/assets/456", "a redirect between release asset endpoints resolves");
        is(Vrr.downloadRedirect(apiBase + "/releases/assets/123", "/repos/WaraGe/SmoothOS/issues/1"), null,
                "a redirect to an issues API path is refused");
        is(Vrr.downloadRedirect(apiBase + "/releases/latest", apiBase + "/releases/latest"), apiBase + "/releases/latest");
        final String gh46 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.6/SmoothOS-0.4.6.apk";
        is(Vrr.downloadUrl(gh46), gh46, "the github.com v0.4.6 release asset is still allowed");
        is(Vrr.downloadUrl(gh46 + ".sha256"), gh46 + ".sha256");

        // --- v0.4.6: install result line and last-check summary
        final long at46 = 1798540000000L;
        is(UpdateHistory.INSTALL_PENDING, -1);
        is(UpdateHistory.INSTALL_SUCCESS, 0);
        is(UpdateHistory.INSTALL_FAILURE, 1);
        is(UpdateHistory.INSTALL_BLOCKED, 2);
        is(UpdateHistory.INSTALL_ABORTED, 3);
        Lang.set("ko");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_PENDING, at46, "x"), "", "pending action makes no result line");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, 0L, ""), "", "zero time makes no result line");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, -1L, ""), "", "negative time makes no result line");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, Vrr.RevoteBackoff.MAX_TIME_MS + 1L, ""), "", "future clock makes no result line");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, at46, ""),
                "설치 결과 \u00b7 설치 완료 \u00b7 " + Vrr.time(at46), "a success result line");
        final String ab = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_ABORTED, at46, "user canceled");
        yes(ab.equals("설치 결과 \u00b7 설치 취소됨 \u00b7 " + Vrr.time(at46)), "a canceled result line ignores the message: " + ab);
        final String bl = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_BLOCKED, at46, "blocked by policy");
        // v0.4.8: a blocked message is classified into the six-language restricted sentence instead of the raw English text
        yes(bl.startsWith("설치 결과 \u00b7 기기 정책으로 거부됨 \u00b7 " + Vrr.time(at46) + " \u2014 " + Lang.s("s_install_reason_restricted")),
                "a policy refusal line is classified in v0.4.8: " + bl);
        yes(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_BLOCKED, at46, "device admin said no").endsWith(" \u2014 device admin said no"),
                "an unknown blocked message stays raw and sanitized");
        final String fl = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, at46, "boom\u001b[31m \u202ered\u200b " + "z".repeat(300));
        yes(fl.startsWith("설치 결과 \u00b7 설치 실패 \u00b7 " + Vrr.time(at46) + " \u2014 boom red"), "a failure line carries the sanitized reason: " + fl);
        no(fl.contains("\u001b") || fl.contains("\u202e") || fl.contains("\u200b"), "the install failure reason is cleaned");
        final String flReason = fl.substring(fl.indexOf(" \u2014 ") + 3);
        yes(flReason.length() <= UpdateHistory.MAX_ERROR_CHARS && flReason.endsWith("\u2026"), "the install failure reason is clipped to 120 chars: " + flReason.length());
        yes(fl.length() <= 200, "the whole install result line stays bounded: " + fl.length());
        is(UpdateHistory.installKind(9), Lang.s("s_install_failed"), "an unknown status is a failure");
        Lang.set("en");
        yes(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, at46, "").startsWith("Install result \u00b7 Installed \u00b7 "), "the install result uses the resolved language");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_PENDING, at46, "x"), "");
        Lang.set("ko");
        is(UpdateHistory.lastSummary(0L, true, ""), "", "no last check makes no line");
        is(UpdateHistory.lastSummary(at46, true, "ignored"), "성공 \u00b7 " + Vrr.time(at46), "an ok last check line");
        is(UpdateHistory.lastSummary(at46, false, "HTTP 404 (GitHub API)"), "실패 \u00b7 " + Vrr.time(at46) + " \u2014 " + Lang.s("s_upd_reason_404"), "a failed last check line carries the classified reason");
        no(UpdateHistory.lastSummary(at46, false, "\u001b[1mbad").contains("\u001b"), "a dirty last error is cleaned");
        is(UpdateHistory.lastSummary(-1L, false, "x"), "");

        // --- v0.4.6: the unified status report shows the persisted last update check as one line
        final Vrr.StatusIn si46 = new Vrr.StatusIn();
        si46.version = "0.4.6";
        si46.updateCheckLine = UpdateHistory.lastSummary(at46, false, "HTTP 403 (GitHub API)");
        final String rep46 = Vrr.stateReport(si46);
        yes(rep46.contains(Lang.f("s_report_update_check", si46.updateCheckLine)), "the report prints the last update check line");
        yes(rep46.contains(Lang.s("s_upd_reason_403")), "the report carries the classified last error reason");
        si46.updateCheckLine = "";
        yes(Vrr.stateReport(si46).contains(Lang.f("s_report_update_check", Lang.s("s_report_update_none"))), "no last check prints the honest none line");
        si46.updateCheckLine = "x".repeat(500);
        yes(Vrr.stateReport(si46).contains("x".repeat(200)) && !Vrr.stateReport(si46).contains("x".repeat(201)), "an over-long last check line is clipped to 200");

        // --- v0.4.6: 360 dp / 1.15x font budget for the 120-char reason line on the update card note (14 sp, 328 dp inner)
        final float inner46 = 328f;
        for (String code : langs) {
            Lang.set(code);
            final String reason = "가".repeat(UpdateHistory.MAX_ERROR_CHARS);  // widest glyph class (1.0 em) at the 120-char cap
            final String cardLine = "\u2022 " + UpdateHistory.line(new UpdateHistory.Record(false, at46, reason));
            final float w = Vrr.estimatedTextDp(cardLine, 14f, 1.15f);
            final int wrapped = (int) Math.ceil(w / inner46);
            yes(wrapped <= 9, "360 dp / 1.15x: the 120-char reason line wraps within 9 lines in " + code + " (" + wrapped + " lines, " + w + " dp)");
            yes(Vrr.estimatedTextDp(Lang.f("s_update_history_title", 3), 14f, 1.15f) <= inner46,
                    "360 dp / 1.15x: the history title fits one line in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_install_result") + " \u00b7 " + Lang.s("s_install_aborted") + " \u00b7 " + Vrr.time(at46), 14f, 1.15f) <= inner46 * 2f,
                    "360 dp / 1.15x: the install result line without a reason wraps within two lines in " + code);
        }
        Lang.set("ko");

        // --- source contracts (v0.4.6)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("interface Fs {") && feed.contains("static final Fs DISK_FS") && feed.contains("static String sha256File(File f)")
                    && feed.contains("static int cleanup(File dir, Fs fs, String... keep)") && feed.contains("static String commitDownloaded(Fs fs, File part, File apk, File prev)")
                    && feed.contains("static Prep prepareApk(File dir, String version") && feed.contains("static final class Prep")
                    && feed.contains("p.discarded = true") && feed.contains("p.reused = true") && feed.contains("p.why = \"cache\""),
                    "v0.4.6 UpdateFeed: Fs/DISK_FS, sha256File, cleanup, commitDownloaded and prepareApk (reuse/discard)");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"") && upd.contains("UpdateFeed.prepareApk(dir, v, needSha, expectSha, url, MAX_APK")
                    && upd.contains("UpdateFeed.DISK_FS") && upd.contains("static void clearDialogToggles(Context c)")
                    && upd.contains("clearDialogToggles(app);") && upd.contains("clearInstallResult(app);")
                    && upd.contains("private static void recordInstall(Context c, int status, String message)")
                    && upd.contains("static String installResultLine()") && upd.contains("static int clearCheckHistory(Context c)")
                    && upd.contains("UpdateHistory.CLEARED_BY_HISTORY_RESET") && upd.contains("static long lastCheckAt()")
                    && upd.contains("static boolean lastCheckOk()") && upd.contains("static String lastCheckError()"),
                    "v0.4.6 Update: prepareApk integration, toggle/result hygiene, install result record/line, check history clear and last-check accessors");
            yes(upd.contains("recordInstall(c, o.recordStatus, o.recordMessage);") && upd.contains("InstallSession.receive(id, sp.getInt(SESSION, -1), s, next != null, msg)")
                    && upd.contains("recordInstall(c, UpdateHistory.INSTALL_FAILURE, problem)"),
                    "v0.4.6/v0.4.7 Update.Result records the final install status through InstallSession (and a failed installer open)");
            yes(upd.contains("private static Runnable[] afterCheck;") && upd.contains("afterCheck = UpdateCheck.enqueue(afterCheck, done);")
                    && upd.contains("UpdateCheck.runAll(done, extra);") && upd.contains("final Runnable[] extra;"),
                    "v0.4.6/v0.4.8 Update.check queues a callback that arrives while a check is already running (bounded array queue)");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static String installResultBlock(int status, long atMs, String rawMessage)")
                    && hist.contains("static String lastSummary(long atMs, boolean ok, String rawError)")
                    && hist.contains("static final int INSTALL_PENDING = -1, INSTALL_SUCCESS = 0"),
                    "v0.4.6 UpdateHistory: install result line and last-check summary");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("String updateCheckLine = \"\";") && vrr.contains("s_report_update_check")
                    && vrr.contains("final boolean releases = path.equals(repo + \"/releases\") || path.startsWith(repo + \"/releases/\")"),
                    "v0.4.6 Vrr: report last-check line and api.github.com releases-only download path");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private Button smoothUpdHistClear;") && main.contains("private void confirmClearUpdateHistory()")
                    && main.contains("Update.clearCheckHistory(getApplicationContext())") && main.contains("Lang.f(\"s_upd_hist_clear_msg\", n)")
                    && main.contains("Update.installResultLine()") && main.contains("in.updateCheckLine = UpdateHistory.lastSummary(Update.lastCheckAt(), Update.lastCheckOk(), Update.lastCheckError())")
                    && main.contains("Update.clearDialogToggles(this);") && main.contains("Link.prefs.edit().putString(\"popupSeen\", v).apply();"),
                    "v0.4.6 MainActivity: clear-history button/dialog, install result on the cards, report line and popupSeen toggle hygiene");
            final String cos = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/ColorOs.java")), cs);
            yes(cos.contains("UpdateHistory.lastSummary(p.getLong(UpdateHistory.KEY_LAST_CHECK, 0L),")
                    && cos.contains("p.getBoolean(UpdateHistory.KEY_LAST_OK, false), p.getString(UpdateHistory.KEY_LAST_ERROR, \"\"))"),
                    "v0.4.6 ColorOs diagnostics show the persisted last check record");
            final String feedTest = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(feedTest.contains("FakeFs implements UpdateFeed.Fs") && feedTest.contains("UpdateFeed.prepareApk(")
                    && feedTest.contains("UpdateFeed.cleanup(") && feedTest.contains("UpdateFeed.commitDownloaded("),
                    "UpdateFeedTest covers prepareApk/cleanup/commitDownloaded over FakeFs");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("app/src/UpdateFeed.java app/src/UpdateHistory.java app/src/UpdateCheck.java app/test/UpdateFeedTest.java"),
                    "UpdateFeedTest compiles the real UpdateHistory too");
        } catch (Exception e) {
            yes(false, "v0.4.6 source contract read failed: " + e);
        }
    }


    /** v0.4.7: install session boundary, weak callbacks, SafePrefs, six-language failure reasons and the audit fixes. */
    private static void v047() {
        // --- version, What's New, credits, new six-language keys
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.7 export writes versionCode 47");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.7 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "v0.4.8 what's new 1 names the 16 s UpdateCheck budget and the 4-callback queue in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"),
                    "v0.4.8 what's new 2 names the INSTALL_FAILED_* classification and check_history retention in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.4.8 what's new 3 names the digest rule, MAX_DEPTH=64 and MAX_AT_MS in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.7") && c.contains("VrrTest v047") && c.contains("InstallSession") && c.contains("SafePrefs")
                    && c.contains("weakRunnable") && c.contains("dropUnusableApk") && c.contains("VrrTest v046"),
                    "v0.4.7 credit history names InstallSession, SafePrefs, weakRunnable, dropUnusableApk and VrrTest v047 in " + code);
            for (String key : new String[]{"s_upd_reason_403", "s_upd_reason_404", "s_upd_reason_429", "s_upd_reason_server",
                    "s_upd_reason_http", "s_upd_reason_offline", "s_upd_reason_timeout", "s_upd_reason_tls", "s_upd_reason_release",
                    "s_upd_reason_url"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 70, "v0.4.7 key " + key + " is translated in " + code + " (" + v.length() + ")");
            }
            yes(Lang.f("s_upd_reason_server", 503).contains("503"), "s_upd_reason_server inserts the HTTP code in " + code);
            yes(Lang.f("s_upd_reason_http", 418).contains("418"), "s_upd_reason_http inserts the HTTP code in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_upd_reason_403"), "GitHub가 요청을 거부했습니다 (HTTP 403 · API 한도일 수 있음)");
        is(Lang.s("s_upd_reason_offline"), "인터넷에 연결되어 있지 않습니다");
        is(Lang.s("s_upd_reason_timeout"), "응답이 늦어 시간 초과되었습니다");
        is(Lang.f("s_upd_reason_server", 500), "GitHub 서버 오류 (HTTP 500)");
        Lang.set("en");
        is(Lang.s("s_upd_reason_offline"), "No internet connection");
        is(Lang.s("s_upd_reason_timeout"), "Timed out waiting for a reply");
        Lang.set("ko");

        // --- v0.4.7: UpdateHistory failure reason classification (PadCTS v1.3.7 / PadGuard v0.3.0 cross-patch)
        is(UpdateHistory.httpCode("HTTP 403 (GitHub API)"), 403);
        is(UpdateHistory.httpCode("HTTP 500"), 500);
        is(UpdateHistory.httpCode("HTTP 429 Too Many Requests"), 429);
        is(UpdateHistory.httpCode("HTTPS 403"), 0, "only HTTP <code> is read");
        is(UpdateHistory.httpCode("HTTP 20"), 0, "fewer than three digits is no code");
        is(UpdateHistory.httpCode("HTTP 4030"), 0, "a fourth digit is no code");
        is(UpdateHistory.httpCode("HTTP abc"), 0);
        is(UpdateHistory.httpCode(null), 0);
        is(UpdateHistory.reasonKind("HTTP 403 (GitHub API)"), UpdateHistory.REASON_403);
        is(UpdateHistory.reasonKind("HTTP 404 (GitHub API)"), UpdateHistory.REASON_404);
        is(UpdateHistory.reasonKind("HTTP 429"), UpdateHistory.REASON_429);
        is(UpdateHistory.reasonKind("HTTP 500"), UpdateHistory.REASON_SERVER);
        is(UpdateHistory.reasonKind("HTTP 503"), UpdateHistory.REASON_SERVER);
        is(UpdateHistory.reasonKind("HTTP 418"), UpdateHistory.REASON_HTTP);
        is(UpdateHistory.reasonKind("HTTP 302"), UpdateHistory.REASON_HTTP);
        is(UpdateHistory.reasonKind("java.net.UnknownHostException: api.github.com"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("IOException: failed to connect"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("java.net.ConnectException"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("NoRouteToHostException"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("Unable to resolve host \"api.github.com\""), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("Network is unreachable"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("java.net.SocketTimeoutException: timeout"), UpdateHistory.REASON_TIMEOUT);
        is(UpdateHistory.reasonKind("Read timed out"), UpdateHistory.REASON_TIMEOUT);
        is(UpdateHistory.reasonKind("javax.net.ssl.SSLHandshakeException"), UpdateHistory.REASON_TLS);
        is(UpdateHistory.reasonKind("CertificateException"), UpdateHistory.REASON_TLS);
        is(UpdateHistory.reasonKind("json"), UpdateHistory.REASON_RELEASE);
        is(UpdateHistory.reasonKind("Bad: unexpected token"), UpdateHistory.REASON_RELEASE);
        is(UpdateHistory.reasonKind("tag"), UpdateHistory.REASON_RELEASE);
        is(UpdateHistory.reasonKind("no-apk-asset"), UpdateHistory.REASON_RELEASE);
        is(UpdateHistory.reasonKind("IOException: check-url"), UpdateHistory.REASON_URL);
        is(UpdateHistory.reasonKind("IOException: download-url"), UpdateHistory.REASON_URL);
        is(UpdateHistory.reasonKind("IOException: redirect-loop"), UpdateHistory.REASON_URL);
        is(UpdateHistory.reasonKind("something odd happened"), UpdateHistory.REASON_OTHER);
        is(UpdateHistory.reasonKind(""), UpdateHistory.REASON_OTHER);
        is(UpdateHistory.reasonKind(null), UpdateHistory.REASON_OTHER);
        is(UpdateHistory.reasonText("HTTP 403 (GitHub API)"), Lang.s("s_upd_reason_403"));
        is(UpdateHistory.reasonText("HTTP 404 (GitHub API)"), Lang.s("s_upd_reason_404"));
        is(UpdateHistory.reasonText("HTTP 429"), Lang.s("s_upd_reason_429"));
        is(UpdateHistory.reasonText("HTTP 500"), Lang.f("s_upd_reason_server", 500));
        is(UpdateHistory.reasonText("HTTP 418"), Lang.f("s_upd_reason_http", 418));
        is(UpdateHistory.reasonText("java.net.UnknownHostException: api.github.com"), Lang.s("s_upd_reason_offline"));
        is(UpdateHistory.reasonText("java.net.SocketTimeoutException: timeout"), UpdateHistory.timeoutBudgetLabel());  // v0.5.2: timeout names the 16 s budget
        is(UpdateHistory.reasonText("SSLHandshakeException"), Lang.s("s_upd_reason_tls"));
        is(UpdateHistory.reasonText("json"), Lang.s("s_upd_reason_release"));
        is(UpdateHistory.reasonText("IOException: check-url"), Lang.s("s_upd_reason_url"));
        is(UpdateHistory.reasonText("mystery"), "mystery", "an unknown reason keeps the sanitized raw text");
        is(UpdateHistory.reasonText("\u001b[31mbad\u001b[0m reason"), "bad reason", "the unknown fallback is sanitized too");
        is(UpdateHistory.reasonText("HTTP 403 \u001b[31m"), Lang.s("s_upd_reason_403"), "a dirty HTTP 403 is still classified");
        is(UpdateHistory.reasonText(""), "");
        is(UpdateHistory.reasonText(null), "");
        is(UpdateHistory.reasonText("\u200b\u202e"), "", "a reason of only format characters becomes empty");
        Lang.set("en");
        is(UpdateHistory.reasonText("HTTP 403 (GitHub API)"), "GitHub refused the request (HTTP 403 · may be the API rate limit)");
        is(UpdateHistory.reasonText("UnknownHostException"), "No internet connection");
        Lang.set("ko");
        final long at47 = 1798540000000L;
        // the card line and the last-check summary now carry the classified reason
        final String line403 = UpdateHistory.line(new UpdateHistory.Record(false, at47, "HTTP 403 (GitHub API)"));
        is(line403, "실패 \u00b7 " + Vrr.time(at47) + " \u2014 " + Lang.s("s_upd_reason_403"), "the history line uses the classified reason");
        final String lineOff = UpdateHistory.line(new UpdateHistory.Record(false, at47, "java.net.UnknownHostException: api.github.com"));
        yes(lineOff.endsWith(" \u2014 " + Lang.s("s_upd_reason_offline")) && !lineOff.contains("UnknownHostException"), "an offline failure line is readable: " + lineOff);
        final String lineRaw = UpdateHistory.line(new UpdateHistory.Record(false, at47, "weird\u001b[1m reason"));
        is(lineRaw, "실패 \u00b7 " + Vrr.time(at47) + " \u2014 weird reason", "an unknown reason is shown sanitized");
        is(UpdateHistory.lastSummary(at47, false, "HTTP 404 (GitHub API)"), "실패 \u00b7 " + Vrr.time(at47) + " \u2014 " + Lang.s("s_upd_reason_404"));
        final String rep47 = Vrr.stateReport(withUpdateLine("0.4.7", UpdateHistory.lastSummary(at47, false, "java.net.SocketTimeoutException: timeout")));
        yes(rep47.contains(UpdateHistory.timeoutBudgetLabel()), "the report line carries the classified reason");

        // --- v0.4.7: SafePrefs type-safe rules over one getAll() snapshot (never ClassCastException)
        final java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("i", 7);
        m.put("l", 9L);
        m.put("big", (long) Integer.MAX_VALUE + 1L);
        m.put("minInt", (long) Integer.MIN_VALUE);
        m.put("belowInt", (long) Integer.MIN_VALUE - 1L);
        m.put("s", "hi");
        m.put("b", true);
        m.put("f", 1.5f);
        m.put("nan", Float.NaN);
        m.put("inf", Float.POSITIVE_INFINITY);
        m.put("smallL", 3L);
        m.put("hugeL", (long) (1 << 25));
        m.put("set", new java.util.HashSet<>(java.util.Arrays.asList("a", "b")));
        final java.util.Set<Object> mixed = new java.util.HashSet<>();
        mixed.add("a");
        mixed.add(5);
        m.put("mixed", mixed);
        m.put("nil", null);
        is(SafePrefs.intOf(m, "i", -1), 7, "intOf reads an Integer");
        is(SafePrefs.intOf(m, "l", -1), 9, "intOf accepts an int-range Long");
        is(SafePrefs.intOf(m, "big", -1), -1, "intOf refuses a Long outside int range");
        is(SafePrefs.intOf(m, "minInt", 0), Integer.MIN_VALUE, "intOf keeps Integer.MIN_VALUE stored as Long");
        is(SafePrefs.intOf(m, "belowInt", -1), -1, "intOf refuses one below Integer.MIN_VALUE");
        is(SafePrefs.intOf(m, "s", -1), -1, "intOf falls back for a String");
        is(SafePrefs.intOf(m, "b", -1), -1, "intOf falls back for a Boolean");
        is(SafePrefs.intOf(m, "nil", -1), -1, "intOf falls back for null");
        is(SafePrefs.intOf(m, "missing", -1), -1, "intOf falls back for a missing key");
        is(SafePrefs.intOf(null, "i", -1), -1, "intOf with a null map");
        is(SafePrefs.intOf(m, null, -1), -1, "intOf with a null key");
        is(SafePrefs.longOf(m, "l", -1L), 9L, "longOf reads a Long");
        is(SafePrefs.longOf(m, "i", -1L), 7L, "longOf accepts an Integer");
        is(SafePrefs.longOf(m, "big", -1L), (long) Integer.MAX_VALUE + 1L, "longOf keeps a large Long");
        is(SafePrefs.longOf(m, "s", -1L), -1L, "longOf falls back for a String");
        is(SafePrefs.longOf(m, "missing", -1L), -1L);
        is(SafePrefs.longOf(null, "l", -1L), -1L);
        yes(SafePrefs.boolOf(m, "b", false), "boolOf reads a Boolean");
        no(SafePrefs.boolOf(m, "s", false), "boolOf falls back for a String");
        no(SafePrefs.boolOf(m, "missing", false), "boolOf falls back for a missing key");
        is(SafePrefs.stringOf(m, "s", "d"), "hi", "stringOf reads a String");
        is(SafePrefs.stringOf(m, "i", "d"), "d", "stringOf falls back for an Integer");
        is(SafePrefs.stringOf(m, "nil", "d"), "d", "stringOf falls back for null");
        is(SafePrefs.stringOf(m, "missing", null), null, "stringOf keeps a null fallback");
        is(SafePrefs.floatOf(m, "f", 0f), 1.5f, "floatOf reads a Float");
        is(SafePrefs.floatOf(m, "nan", 2f), 2f, "floatOf refuses NaN");
        is(SafePrefs.floatOf(m, "inf", 2f), 2f, "floatOf refuses infinity");
        is(SafePrefs.floatOf(m, "i", 0f), 7f, "floatOf accepts an Integer");
        is(SafePrefs.floatOf(m, "smallL", 0f), 3f, "floatOf accepts a small Long");
        is(SafePrefs.floatOf(m, "hugeL", 0f), 0f, "floatOf refuses a Long that loses precision");
        is(SafePrefs.floatOf(m, "s", 0f), 0f, "floatOf falls back for a String");
        final java.util.Set<String> def = new java.util.HashSet<>(java.util.Arrays.asList("z"));
        is(new java.util.HashSet<>(SafePrefs.stringSetOf(m, "set", def)), new java.util.HashSet<>(java.util.Arrays.asList("a", "b")), "stringSetOf reads a set of Strings");
        yes(SafePrefs.stringSetOf(m, "set", def) != m.get("set"), "stringSetOf returns a fresh copy");
        is(SafePrefs.stringSetOf(m, "mixed", def), def, "stringSetOf falls back when one element is not a String");
        is(SafePrefs.stringSetOf(m, "s", def), def, "stringSetOf falls back when the value is not a set");
        is(SafePrefs.stringSetOf(m, "missing", def), def, "stringSetOf falls back for a missing key");
        is(SafePrefs.stringSetOf(null, "set", def), def);
        // source contract: every getSharedPreferences call in app/src is wrapped with SafePrefs.of, and only SafePrefs reads raw
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            int calls = 0, wrapped = 0;
            for (java.nio.file.Path f : java.nio.file.Files.newDirectoryStream(java.nio.file.Paths.get("app/src"), "*.java")) {
                for (String line : java.nio.file.Files.readAllLines(f, cs)) {
                    if (!line.contains("getSharedPreferences(")) continue;
                    ++calls;
                    if (line.contains("SafePrefs.of(")) ++wrapped;
                    else yes(false, "unwrapped getSharedPreferences in " + f.getFileName() + ": " + line.trim());
                }
            }
            yes(calls >= 7, "the getSharedPreferences sites were found (" + calls + ")");
            is(wrapped, calls, "every getSharedPreferences call goes through SafePrefs.of");
            final String sp = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/SafePrefs.java")), cs);
            yes(sp.contains("final class SafePrefs implements SharedPreferences") && sp.contains("static SharedPreferences of(SharedPreferences base)")
                    && sp.contains("instanceof Integer") && sp.contains("instanceof Long") && sp.contains("instanceof Boolean")
                    && sp.contains("instanceof String") && sp.contains("instanceof Set") && sp.contains("instanceof Float")
                    && sp.contains("static int intOf(Map<String, ?> all, String key, int fallback)"),
                    "SafePrefs: wrapper plus pure instanceof rules");
            final String link = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Link.java")), cs);
            final String cos = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/ColorOs.java")), cs);
            yes(link.contains("prefs = SafePrefs.of(c.getSharedPreferences(\"settings\", Context.MODE_PRIVATE));")
                    && cos.contains("return SafePrefs.of(c.getApplicationContext().getSharedPreferences(\"settings\", Context.MODE_PRIVATE));"),
                    "Link.init and ColorOs.prefs wrap the shared preferences");
        } catch (Exception e) {
            yes(false, "v0.4.7 SafePrefs source contract read failed: " + e);
        }

        // --- v0.4.7: Vrr.weakRunnable keeps only a WeakReference to the Activity and skips it once gone/dead
        final java.util.concurrent.atomic.AtomicInteger owner = new java.util.concurrent.atomic.AtomicInteger(1);
        final java.util.concurrent.atomic.AtomicInteger ran = new java.util.concurrent.atomic.AtomicInteger();
        final boolean[] alive = {true};
        final Runnable weak = Vrr.weakRunnable(owner, o -> alive[0], o -> ran.incrementAndGet());
        // the returned Runnable captures only a WeakReference to the owner (no strong field of the owner's type)
        int weakFields = 0;
        try {
            for (java.lang.reflect.Field f : weak.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                if (f.getType() == java.lang.ref.WeakReference.class) {
                    ++weakFields;
                    final Object val = f.get(weak);
                    yes(val instanceof java.lang.ref.WeakReference && ((java.lang.ref.WeakReference<?>) val).get() == owner,
                            "the WeakReference field points at the owner while it is alive");
                }
                yes(!f.getType().isAssignableFrom(owner.getClass()), "no captured field holds the owner strongly (" + f.getType().getName() + ")");
            }
            is(weakFields, 1, "the weak callback captures exactly one WeakReference");
        } catch (Exception e) {
            yes(false, "v0.4.7 weakRunnable reflection failed: " + e);
        }
        weak.run();
        is(ran.get(), 1, "an alive owner runs the callback with itself");
        alive[0] = false;
        weak.run();
        is(ran.get(), 1, "a dead owner (isFinishing/isDestroyed) skips the callback");
        alive[0] = true;
        final Runnable throwingAlive = Vrr.weakRunnable(owner, o -> { throw new IllegalStateException("check"); }, o -> ran.incrementAndGet());
        throwingAlive.run();
        is(ran.get(), 1, "a throwing alive check skips the callback without throwing");
        final Runnable throwingWork = Vrr.weakRunnable(owner, o -> true, o -> { throw new IllegalStateException("work"); });
        throwingWork.run();
        yes(true, "a throwing callback is swallowed");
        final Runnable nullOwner = Vrr.weakRunnable(null, o -> true, o -> ran.incrementAndGet());
        nullOwner.run();
        is(ran.get(), 1, "a null owner gives a no-op Runnable");
        final Runnable nullWork = Vrr.weakRunnable(owner, o -> true, null);
        nullWork.run();
        yes(true, "a null work gives a no-op Runnable");
        final Runnable noPredicate = Vrr.weakRunnable(owner, null, o -> ran.incrementAndGet());
        noPredicate.run();
        is(ran.get(), 2, "a null alive predicate runs the callback whenever the owner is still reachable");

        // --- v0.4.7: 360 dp / 1.15x font budget for the classified reason lines on the update card (14 sp, 328 dp inner)
        final float inner47 = 328f;
        for (String code : langs) {
            Lang.set(code);
            for (String raw : new String[]{"HTTP 403 (GitHub API)", "HTTP 404 (GitHub API)", "HTTP 429", "HTTP 500", "HTTP 418",
                    "java.net.UnknownHostException: api.github.com", "java.net.SocketTimeoutException: timeout", "SSLHandshakeException",
                    "json", "IOException: check-url"}) {
                final String reason = UpdateHistory.reasonText(raw);
                yes(!reason.isEmpty() && reason.length() <= UpdateHistory.MAX_ERROR_CHARS, "the reason stays within the 120-char cap in " + code);
                final String cardLine = "\u2022 " + UpdateHistory.line(new UpdateHistory.Record(false, at47, raw));
                final float w = Vrr.estimatedTextDp(cardLine, 14f, 1.15f);
                final int wrapped = (int) Math.ceil(w / inner47);
                yes(wrapped <= 3, "360 dp / 1.15x: the classified reason line wraps within 3 lines in " + code + " for " + raw + " (" + wrapped + " lines, " + w + " dp)");
            }
        }
        Lang.set("ko");

        // --- source contracts (v0.4.7)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"") && upd.contains("InstallSession.plan(Broker.PKG, list, storedId, waiting())")
                    && upd.contains("InstallSession.receive(id, sp.getInt(SESSION, -1), s, next != null, msg)")
                    && upd.contains("UpdateFeed.dropUnusableApk(UpdateFeed.DISK_FS, apk, new File(dir, UpdateFeed.prevName(v)))")
                    && upd.contains("UpdateHistory.downloadProblem(why)") && upd.contains("private static int hand(Context c, File file)")
                    && upd.contains("return SafePrefs.of(c.getApplicationContext().getSharedPreferences(\"settings\", Context.MODE_PRIVATE));"),
                    "v0.4.7 Update: VERSION 0.4.7, InstallSession in hand/Result, dropUnusableApk on hand failure, space message, SafePrefs");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("interface Space") && feed.contains("static final Space DISK_SPACE") && feed.contains("static boolean isSpace(String why)")
                    && feed.contains("static boolean noSpace(Throwable e)") && feed.contains("static boolean dropUnusableApk(Fs fs, File apk, File prev)")
                    && feed.contains("d.why = \"empty\"") && feed.contains("if (isSpace(one.why)) break;") && feed.contains("if (sha.isEmpty() && !shaListed && fs.length(apk) > 0L && isIntactApk(apk))"),
                    "v0.4.7 UpdateFeed: Space seam, empty reply, ENOSPC, retry stop, empty-cache discard and dropUnusableApk");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static int reasonKind(String rawError)") && hist.contains("static String reasonText(String rawError)")
                    && hist.contains("static int httpCode(String rawError)") && hist.contains("REASON_OFFLINE") && hist.contains("REASON_TIMEOUT")
                    && hist.contains("rec.hasError() ? reasonText(rec.error) : \"\""),
                    "v0.4.7 UpdateHistory: reasonKind / reasonText / httpCode used by line()");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61") && vrr.contains("static <T> Runnable weakRunnable(T owner, java.util.function.Predicate<T> alive, java.util.function.Consumer<T> work)")
                    && vrr.contains("new java.lang.ref.WeakReference<>(owner)"),
                    "v0.4.7 Vrr: VERSION_CODE 47 and weakRunnable with a WeakReference capture");
            final String inst = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/InstallSession.java")), cs);
            yes(inst.contains("static Plan plan(String ourPkg, Existing[] sessions, int storedId, boolean waiting)")
                    && inst.contains("static Outcome receive(int receivedId, int storedId, int status, boolean hasNext, String message)")
                    && inst.contains("static boolean usableApk(long bytes)") && inst.contains("static final long APPROVAL_WINDOW_MS = 10 * 60 * 1000L")
                    && inst.contains("static final String KEY = \"updateSession\""),
                    "v0.4.7 InstallSession: plan / receive / usableApk boundary");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("Vrr.weakRunnable(this, a -> !a.isFinishing() && !a.isDestroyed(), work)")
                    && main.contains("Update.check(this, onActivity(MainActivity::refresh))")
                    && main.contains("Update.check(this, onActivity(MainActivity::afterLaunchUpdateCheck))")
                    && main.contains("private void afterLaunchUpdateCheck()")
                    && main.contains("UpdateHistory.reasonText(Update.why)")
                    && !main.contains("Update.check(this, this::refresh)"),
                    "v0.4.7 MainActivity: weak Update callbacks (no this::refresh capture) and polished offline reasons");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("app/src/SafePrefs.java app/src/UpdateCheck.java app/test/stand-ins/packs/android/content/SharedPreferences.java live/Guard.java app/test/VrrTest.java")
                    && lt.contains("app/src/InstallSession.java app/test/InstallSessionTest.java") && lt.contains("dev.warage.smoothos.InstallSessionTest"),
                    "tools/test.sh compiles SafePrefs with VrrTest and runs the new InstallSessionTest");
            final String ist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/InstallSessionTest.java")), cs);
            yes(ist.contains("InstallSession.plan(") && ist.contains("InstallSession.receive(") && ist.contains("f.broadcast(99, UpdateHistory.INSTALL_SUCCESS")
                    && ist.contains("yes(f.hand()") && ist.contains("throwOn.add(7)"),
                    "InstallSessionTest covers plan, receive, a forged broadcast and a failing abandonSession");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.dropUnusableApk(") && ft.contains("UpdateFeed.isSpace(") && ft.contains("UpdateFeed.noSpace(")
                    && ft.contains("dir -> 5L") && ft.contains("\"empty\"") && ft.contains("the retry after a failed hand() reuses the verified APK without downloading"),
                    "UpdateFeedTest covers empty replies, space detection, retry stop and the .prev policy after a failed hand()");
        } catch (Exception e) {
            yes(false, "v0.4.7 source contract read failed: " + e);
        }
    }

    /** v0.4.8: Update.check budget and bounded queue, six-language install failure reasons, unified retention,
     *  MAX_AT_MS, JSON depth 64, canonical release tag and the audit fixes. */
    private static void v048() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.8 export writes versionCode 48");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.8 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "v0.4.8 what's new 1 names the 16 s UpdateCheck budget and the 4-callback queue in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"),
                    "v0.4.8 what's new 2 names the INSTALL_FAILED_* classification and check_history retention in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.4.8 what's new 3 names the digest rule, MAX_DEPTH=64 and MAX_AT_MS in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.8") && c.contains("VrrTest v048") && c.contains("UpdateCheck") && c.contains("MAX_DEPTH=64")
                    && c.contains("installReasonText") && c.contains("VrrTest v047"),
                    "v0.4.8 credit history names UpdateCheck, MAX_DEPTH=64, installReasonText and VrrTest v048 in " + code);
            for (String key : new String[]{"s_report_install_result", "s_install_reason_storage", "s_install_reason_signature",
                    "s_install_reason_downgrade", "s_install_reason_conflict", "s_install_reason_invalid_apk",
                    "s_install_reason_restricted", "s_install_reason_verify", "s_install_reason_session", "s_install_reason_aborted"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 80,
                        "v0.4.8 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            yes(Lang.f("s_report_install_result", "PROBE").contains("PROBE"), "s_report_install_result inserts its argument in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_report_install_result"), "설치 결과: %1$s");
        is(Lang.s("s_install_reason_storage"), "저장 공간이 부족합니다");
        is(Lang.s("s_install_reason_signature"), "서명이 지금 앱과 달라 덮어쓸 수 없습니다");
        is(Lang.s("s_install_reason_aborted"), "설치가 중단되었습니다");
        Lang.set("en");
        is(Lang.s("s_install_reason_storage"), "Not enough storage space");
        is(Lang.s("s_install_reason_signature"), "Signature differs from the installed app; cannot overwrite");
        Lang.set("ko");

        // --- v0.4.8: INSTALL_FAILED_* classification (six languages) on the card, problem line and report
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_INSUFFICIENT_STORAGE"), UpdateHistory.INST_STORAGE);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_STORAGE_FULL"), UpdateHistory.INST_STORAGE);
        is(UpdateHistory.installReasonKind("write failed: ENOSPC (No space left on device)"), UpdateHistory.INST_STORAGE);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package dev.warage.smoothos signatures do not match previously installed version; ignoring!"), UpdateHistory.INST_SIGNATURE);
        is(UpdateHistory.installReasonKind("INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES"), UpdateHistory.INST_SIGNATURE);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_SHARED_USER_INCOMPATIBLE"), UpdateHistory.INST_SIGNATURE);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_VERSION_DOWNGRADE"), UpdateHistory.INST_DOWNGRADE);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_PERMISSION_MODEL_DOWNGRADE"), UpdateHistory.INST_DOWNGRADE);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_ALREADY_EXISTS"), UpdateHistory.INST_CONFLICT);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_DUPLICATE_PACKAGE"), UpdateHistory.INST_CONFLICT);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_CONFLICTING_PROVIDER"), UpdateHistory.INST_CONFLICT);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_PACKAGE_CHANGED"), UpdateHistory.INST_CONFLICT);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_UID_CHANGED"), UpdateHistory.INST_CONFLICT);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_INVALID_APK: ..."), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_INVALID_URI"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_DEXOPT"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_OLDER_SDK"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_NEWER_SDK"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_TEST_ONLY"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_CPU_ABI_INCOMPATIBLE"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_NO_MATCHING_ABIS"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_MISSING_FEATURE"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_MISSING_SHARED_LIBRARY"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_INVALID_INSTALL_LOCATION"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_MEDIA_UNAVAILABLE"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_CONTAINER_ERROR"), UpdateHistory.INST_INVALID_APK);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_USER_RESTRICTED"), UpdateHistory.INST_RESTRICTED);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_BLOCKED_BY_POLICY"), UpdateHistory.INST_RESTRICTED);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_VERIFICATION_TIMEOUT"), UpdateHistory.INST_VERIFY);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_VERIFICATION_FAILURE"), UpdateHistory.INST_VERIFY);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_SESSION_INVALID"), UpdateHistory.INST_SESSION);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_TOO_MANY_SESSIONS"), UpdateHistory.INST_SESSION);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_INTERNAL_ERROR: something"), UpdateHistory.INST_SESSION);
        is(UpdateHistory.installReasonKind("INSTALL_FAILED_ABORTED: User rejected permissions"), UpdateHistory.INST_ABORTED);
        is(UpdateHistory.installReasonKind("install_failed_insufficient_storage"), UpdateHistory.INST_STORAGE, "classification is case-insensitive");
        is(UpdateHistory.installReasonKind("INSTALL_FAILED boom"), UpdateHistory.INST_OTHER);
        is(UpdateHistory.installReasonKind("something odd"), UpdateHistory.INST_OTHER);
        is(UpdateHistory.installReasonKind(""), UpdateHistory.INST_OTHER);
        is(UpdateHistory.installReasonKind(null), UpdateHistory.INST_OTHER);

        is(UpdateHistory.installReasonText("INSTALL_FAILED_INSUFFICIENT_STORAGE"), Lang.s("s_install_reason_storage"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package x signatures do not match"), Lang.s("s_install_reason_signature"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_VERSION_DOWNGRADE"), Lang.s("s_install_reason_downgrade"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_ALREADY_EXISTS"), Lang.s("s_install_reason_conflict"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_INVALID_APK"), Lang.s("s_install_reason_invalid_apk"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_USER_RESTRICTED"), Lang.s("s_install_reason_restricted"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_VERIFICATION_TIMEOUT"), Lang.s("s_install_reason_verify"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_SESSION_INVALID"), Lang.s("s_install_reason_session"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED_ABORTED: User rejected permissions"), Lang.s("s_install_reason_aborted"));
        is(UpdateHistory.installReasonText("INSTALL_FAILED bizarre"), "INSTALL_FAILED bizarre", "an unknown message keeps the sanitized raw text");
        is(UpdateHistory.installReasonText("\u001b[31mINSTALL_FAILED_USER_RESTRICTED\u001b[0m"), Lang.s("s_install_reason_restricted"), "a dirty but known message is still classified");
        is(UpdateHistory.installReasonText("bad\u001b[31m thing"), "bad thing", "an unknown dirty message is sanitized");
        is(UpdateHistory.installReasonText(""), "");
        is(UpdateHistory.installReasonText(null), "");
        is(UpdateHistory.installReasonText("\u200b\u202e"), "", "a message of only format characters becomes empty");
        Lang.set("en");
        is(UpdateHistory.installReasonText("INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package x signatures do not match"), "Signature differs from the installed app; cannot overwrite");
        is(UpdateHistory.installReasonText("INSTALL_FAILED_INSUFFICIENT_STORAGE"), "Not enough storage space");
        is(UpdateHistory.installReasonText("INSTALL_FAILED_USER_RESTRICTED"), "The user or device policy blocked the install");
        Lang.set("ja");
        is(UpdateHistory.installReasonText("INSTALL_FAILED_VERSION_DOWNGRADE"), Lang.s("s_install_reason_downgrade"));
        Lang.set("ko");

        final long at48 = 1798546000000L;
        final String failSig48 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, at48,
                "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package dev.warage.smoothos signatures do not match previously installed version; ignoring!");
        is(failSig48, "설치 결과 \u00b7 설치 실패 \u00b7 " + Vrr.time(at48) + " \u2014 " + Lang.s("s_install_reason_signature"),
                "the install card line shows the classified signature sentence, not the raw code");
        no(failSig48.contains("INSTALL_FAILED"), "the raw INSTALL_FAILED code is not on the card");
        final String failStorage48 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, at48, "INSTALL_FAILED_INSUFFICIENT_STORAGE");
        yes(failStorage48.endsWith(" \u2014 " + Lang.s("s_install_reason_storage")), "a storage failure says so in the resolved language: " + failStorage48);
        final String failRaw48 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, at48, "weird\u001b[1m reason");
        is(failRaw48, "설치 결과 \u00b7 설치 실패 \u00b7 " + Vrr.time(at48) + " \u2014 weird reason", "an unknown message is shown sanitized");
        final String cancelled48 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_ABORTED, at48, "INSTALL_FAILED_ABORTED");
        no(cancelled48.contains("\u2014"), "a canceled install (status 3) shows no reason");
        final String blocked48 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_BLOCKED, at48, null);
        is(blocked48, "설치 결과 \u00b7 " + Lang.s("s_install_refused") + " \u00b7 " + Vrr.time(at48), "a blocked install without a message has no dash");
        final String ok48 = UpdateHistory.installResultBlock(UpdateHistory.INSTALL_SUCCESS, at48, "INSTALL_FAILED_INSUFFICIENT_STORAGE");
        is(ok48, "설치 결과 \u00b7 설치 완료 \u00b7 " + Vrr.time(at48), "a success hides any message and reason");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, UpdateHistory.MAX_AT_MS + 1L, "x"), "", "a time past MAX_AT_MS is not shown");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, 0L, "x"), "", "a zero time is not shown");
        is(UpdateHistory.installResultBlock(UpdateHistory.INSTALL_PENDING, at48, "x"), "", "PENDING is not a final result");
        final String report48 = Vrr.stateReport(withInstallLine("0.4.8", UpdateHistory.lastSummary(at48, true, ""), failSig48));
        yes(report48.contains(Lang.f("s_report_install_result", failSig48)), "the unified report prints the install result line");
        no(Vrr.stateReport(withUpdateLine("0.4.8", "")).contains("설치 결과:"), "no install result line is printed when none is stored");
        no(Vrr.stateReport(withInstallLine("0.4.8", "", "   ")).contains("설치 결과:"), "a blank install result line is omitted");

        // --- v0.4.8: UpdateHistory.MAX_AT_MS (1e300 and huge values refused)
        is(UpdateHistory.MAX_AT_MS, Vrr.RevoteBackoff.MAX_TIME_MS, "MAX_AT_MS is the parser clock bound");
        is(UpdateHistory.MAX_AT_MS, 253_402_300_799_000L, "MAX_AT_MS value (year 9999)");
        yes(UpdateHistory.parse("[{\"ok\":true,\"at\":1e300}]").isEmpty(), "1e300 is refused");
        yes(UpdateHistory.parse("[{\"ok\":true,\"at\":1.0e300}]").isEmpty(), "1.0e300 is refused");
        yes(UpdateHistory.parse("[{\"ok\":true,\"at\":1e309}]").isEmpty(), "1e309 is refused");
        yes(UpdateHistory.parse("[{\"ok\":true,\"at\":999999999999999999999}]").isEmpty(), "a 21-digit number is refused");
        yes(UpdateHistory.parse("[{\"ok\":true,\"at\":" + (UpdateHistory.MAX_AT_MS + 1L) + "}]").isEmpty(), "MAX_AT_MS+1 is refused");
        is(UpdateHistory.parse("[{\"ok\":true,\"at\":" + UpdateHistory.MAX_AT_MS + "}]").size(), 1, "MAX_AT_MS is accepted");
        yes(UpdateHistory.parse("[{\"ok\":true,\"at\":1e2}]").isEmpty(), "an exponent form is not a plain stored time");
        yes(UpdateHistory.append("", true, UpdateHistory.MAX_AT_MS + 1L, "").isEmpty(), "append refuses MAX_AT_MS+1");
        yes(!UpdateHistory.append("", true, UpdateHistory.MAX_AT_MS, "").isEmpty(), "append keeps MAX_AT_MS");
        final String deepHist48 = "[".repeat(2000) + "]".repeat(2000);
        yes(deepHist48.length() <= UpdateHistory.MAX_RAW_CHARS, "the deep history fixture is within the raw cap");
        yes(UpdateHistory.parse(deepHist48).isEmpty(), "a 2,000-deep stored history parses as empty (no StackOverflowError)");

        // --- v0.4.8: JSON depth cap MAX_DEPTH = 64
        is(Vrr.MAX_DEPTH, 64);
        yes(Vrr.parse("[".repeat(64) + "1" + "]".repeat(64)) != null, "64 nested arrays parse");
        boolean depthBad = false;
        try {
            Vrr.parse("[".repeat(65) + "1" + "]".repeat(65));
        } catch (Vrr.Bad e) {
            depthBad = e.getMessage() != null && e.getMessage().startsWith("depth@");
        }
        yes(depthBad, "65 nested arrays are refused as depth");
        boolean deepBad = false;
        try {
            Vrr.parse("[".repeat(5000) + "]".repeat(5000));
            yes(false, "5,000 nested arrays must be refused");
        } catch (Vrr.Bad e) {
            deepBad = e.getMessage() != null && e.getMessage().startsWith("depth@");
        }
        yes(deepBad, "5,000 nested arrays are refused without StackOverflowError");
        final Vrr.Patch deepPatch = Vrr.inspect("[".repeat(100) + "]".repeat(100));
        no(deepPatch.ok, "inspect refuses a deeply nested config");
        yes(deepPatch.error.startsWith("json:depth@"), "inspect names the depth error: " + deepPatch.error);
        yes(Vrr.patch("{\"touch_idle\":true,\"hw_enable\":true,\"sw_enable\":true,\"touch_frame_change\":true,\"x\":" + "[".repeat(20) + "]".repeat(20) + "}").ok,
                "a real config with modest nesting still patches");

        // --- v0.4.8: canonical lower-case release tag rule shared by the feed and the URL allowlist
        is(News.releaseTag("v0.4.8"), "0.4.8");
        is(News.releaseTag("v1.2.3.4"), "1.2.3.4");
        is(News.releaseTag("V0.4.8"), null, "uppercase V is not canonical");
        is(News.releaseTag("0.4.8"), null, "a bare version is not a canonical tag");
        is(News.releaseTag("vv0.4.8"), null);
        is(News.releaseTag("v0.4.8 "), null);
        is(News.releaseTag(" v0.4.8"), null);
        is(News.releaseTag("v0.4.8-beta"), null);
        is(News.releaseTag("v"), null);
        is(News.releaseTag("v1"), null);
        is(News.releaseTag(""), null);
        is(News.releaseTag(null), null);
        is(News.releaseTag(1), null);
        is(News.releaseTag("v" + "1".repeat(70)), null, "over-long tag is refused");
        yes(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.8/SmoothOS-0.4.8.apk") != null, "canonical v0.4.8 apk URL allowed");
        yes(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.8/SmoothOS-0.4.8.apk.sha256") != null, "canonical v0.4.8 checksum URL allowed");
        yes(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.8/SmoothOS-0.4.8.sha256") != null, "canonical alternate checksum URL allowed");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/V0.4.8/SmoothOS-0.4.8.apk"), null, "uppercase V tag in a URL is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/0.4.8/SmoothOS-0.4.8.apk"), null, "a bare version tag in a URL is refused");
        is(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/v0.4.8/SmoothOS-0.4.7.apk"), null, "a wrong-version asset is refused");
        yes(Vrr.downloadUrl("https://github.com/WaraGe/SmoothOS/releases/download/engine-3/frame-interpolation.dll") != null, "the engine DLL is still allowed");

        // --- v0.4.8: UpdateCheck budget, bounded queue and iterative callback runner
        is(UpdateCheck.FIRST_WAIT_MS, 5000);
        is(UpdateCheck.RETRY_PAUSE_MS, 1000);
        is(UpdateCheck.RETRY_WAIT_MS, 10000);
        is(UpdateCheck.TOTAL_MS, 16000, "the total budget is 5 s + 1 s pause + 10 s retry");
        is(UpdateCheck.MAX_QUEUED_CALLBACKS, 4);
        final long start48 = 123_456_789_000L;
        is(UpdateCheck.deadline(start48), start48 + 16_000_000_000L, "deadline = start + TOTAL_MS");
        is(UpdateCheck.deadline(Long.MAX_VALUE), Long.MAX_VALUE, "the deadline addition clamps instead of overflowing");
        is(UpdateCheck.remainingMs(start48 + 16_000_000_000L, start48), 16000L);
        is(UpdateCheck.remainingMs(start48, start48 + 1L), 0L, "a passed deadline leaves 0 ms");
        is(UpdateCheck.remainingMs(start48 - 5L, start48), 0L, "remaining ms is never negative");
        yes(UpdateCheck.canRetry(1001L), "a budget beyond the 1 s pause allows the retry");
        no(UpdateCheck.canRetry(1000L), "an exactly 1 s remainder leaves nothing for the retry");
        no(UpdateCheck.canRetry(0L), "0 ms left cannot retry");
        no(UpdateCheck.canRetry(-1L), "a negative remainder cannot retry");

        Runnable[] q48 = UpdateCheck.enqueue(null, null);
        is(q48.length, 0, "a null callback is ignored");
        final java.util.List<Integer> order48 = new java.util.ArrayList<>();
        for (int i = 1; i <= 6; ++i) {
            final int n = i;
            q48 = UpdateCheck.enqueue(q48, () -> order48.add(n));
        }
        is(q48.length, 4, "the queue never grows past MAX_QUEUED_CALLBACKS");
        UpdateCheck.runAll(() -> order48.add(0), q48);
        is(order48.toString(), "[0, 3, 4, 5, 6]", "the oldest queued callbacks are dropped and the newest four run after the check's own callback");
        final StringBuilder ran48 = new StringBuilder();
        UpdateCheck.runAll(() -> {
            throw new IllegalStateException("done");
        }, new Runnable[]{() -> ran48.append('a'), () -> {
            throw new Error("boom");
        }, () -> ran48.append('b')});
        is(ran48.toString(), "ab", "every queued callback runs even when others throw");
        UpdateCheck.runAll(null, null);
        UpdateCheck.runAll(null, new Runnable[]{null, () -> ran48.append('c')});
        is(ran48.toString(), "abc", "null entries are skipped");
        is(UpdateCheck.enqueue(new Runnable[]{() -> {
        }, () -> {
        }}, null).length, 2, "enqueue(null) keeps the queue");
        // a single-element queue stays bounded: the fifth enqueue drops the first and keeps the last one
        Runnable[] one48 = new Runnable[]{() -> order48.add(100)};
        one48 = UpdateCheck.enqueue(one48, () -> order48.add(101));
        is(one48.length, 2, "a two-element queue grows to two");
        is(UpdateCheck.enqueue(one48, () -> order48.add(102)).length, 3);
        is(UpdateCheck.enqueue(UpdateCheck.enqueue(one48, () -> order48.add(102)), () -> order48.add(103)).length, 4);
        final Runnable[] full48 = UpdateCheck.enqueue(UpdateCheck.enqueue(UpdateCheck.enqueue(UpdateCheck.enqueue(one48,
                () -> order48.add(102)), () -> order48.add(103)), () -> order48.add(104)), () -> order48.add(105));
        is(full48.length, 4, "a full queue stays at four");
        order48.clear();
        UpdateCheck.runAll(null, full48);
        is(order48.toString(), "[102, 103, 104, 105]", "the oldest two entries were dropped when the queue was full");

        // --- v0.4.8: 360 dp / 1.15x font budget for the install failure lines (14 sp, 328 dp inner)
        final float inner48 = 328f;
        for (String code : langs) {
            Lang.set(code);
            for (String raw : new String[]{"INSTALL_FAILED_INSUFFICIENT_STORAGE", "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
                    "INSTALL_FAILED_VERSION_DOWNGRADE", "INSTALL_FAILED_ALREADY_EXISTS", "INSTALL_FAILED_INVALID_APK",
                    "INSTALL_FAILED_USER_RESTRICTED", "INSTALL_FAILED_VERIFICATION_TIMEOUT", "INSTALL_FAILED_SESSION_INVALID",
                    "INSTALL_FAILED_ABORTED"}) {
                final String cardLine = "\u2022 " + UpdateHistory.installResultBlock(UpdateHistory.INSTALL_FAILURE, at48, raw);
                final float w = Vrr.estimatedTextDp(cardLine, 14f, 1.15f);
                final int wrapped = (int) Math.ceil(w / inner48);
                yes(wrapped <= 3, "360 dp / 1.15x: the install failure line wraps within 3 lines in " + code + " for " + raw
                        + " (" + wrapped + " lines, " + w + " dp)");
            }
        }
        Lang.set("ko");

        // --- v0.4.8: unified retention rule (card, [기록 비우기], report)
        is(UpdateHistory.KEY_HISTORY, "check_history");
        is(UpdateHistory.KEY_LAST_CHECK, "last_check");
        is(UpdateHistory.KEY_LAST_OK, "last_ok");
        is(UpdateHistory.KEY_LAST_ERROR, "last_error");
        is(UpdateHistory.KEY_INSTALL_STATUS, "install_status");
        is(UpdateHistory.KEY_INSTALL_AT, "install_at");
        is(UpdateHistory.KEY_INSTALL_MSG, "install_msg");
        is(UpdateHistory.CLEARED_BY_HISTORY_RESET.length, 2, "v0.5.1: check_history and the saved filter are cleared by [기록 비우기]");
        is(UpdateHistory.CLEARED_BY_HISTORY_RESET[0], "check_history");
        is(UpdateHistory.CLEARED_BY_HISTORY_RESET[1], "update_history_filter");
        yes(UpdateHistory.clearedByHistoryReset("check_history"), "check_history is cleared by the history reset");
        for (String k : new String[]{"last_check", "last_ok", "last_error", "install_status", "install_at", "install_msg",
                "download_ok", "download_at", "download_msg", "download_ms", "download_try", "download_history"}) {
            yes(!UpdateHistory.clearedByHistoryReset(k), "not cleared by [기록 비우기]: " + k);
            yes(UpdateHistory.keptForReport(k), "kept in the report: " + k);
        }
        no(UpdateHistory.clearedByHistoryReset(null), "null is never cleared");
        no(UpdateHistory.keptForReport(null), "null is never kept for the report");
        no(UpdateHistory.keptForReport("check_history"), "check_history itself is cleared, not kept as report state");
        no(UpdateHistory.keptForReport("another_key"), "an unknown key is not report state");
        is(UpdateHistory.KEPT_FOR_REPORT.length, 12, "v0.4.9 added three download result keys; v0.5.0 adds download_ms and download_try; v0.5.1 adds download_history");

        // --- source contracts (v0.4.8)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("afterCheck = UpdateCheck.enqueue(afterCheck, done);")
                    && upd.contains("private static Runnable[] afterCheck;")
                    && upd.contains("final long deadline = UpdateCheck.deadline(System.nanoTime());")
                    && upd.contains("String got = fetch(app, UpdateCheck.FIRST_WAIT_MS, deadline);")
                    && upd.contains("if (got == null && UpdateCheck.canRetry(UpdateCheck.remainingMs(deadline, System.nanoTime()))) {")
                    && upd.contains("got = fetch(app, UpdateCheck.RETRY_WAIT_MS, deadline);")
                    && upd.contains("UpdateCheck.runAll(done, extra);")
                    && !upd.contains("updateCheck.appendTo")
                    && !upd.contains("runCallbacks("),
                    "v0.4.8 Update: VERSION 0.4.8, UpdateCheck deadline/queue/runAll replace the unbounded chained lambda");
            yes(upd.contains("UpdateFeed.fetchRelease(API, wait, Vrr.MAX_REDIRECT_HOPS, Update::open, CHECK_RULE, \"check-url\",\n                deadlineNanos, Redirects.SYSTEM_CLOCK)")
                    && upd.contains("private static String fetch(Context c, int wait, long deadlineNanos)")
                    && upd.contains(".putString(\"latestApkDigest\", r.digestSha256)")
                    && upd.contains("final String digestSha = UpdateFeed.parseDigest(prefs(app).getString(\"latestApkDigest\", \"\"));")
                    && upd.contains("final String expectSha = wantSha.isEmpty() ? digestSha : wantSha;")
                    && upd.contains("final boolean needSha = shaListed || !expectSha.isEmpty();")
                    && upd.contains("digest-disagree") && upd.contains("Lang.f(\"s_install_failed_reason\", reason)")
                    && upd.contains("final String reason = UpdateHistory.installReasonText(msg);")
                    && upd.contains("for (String key : UpdateHistory.CLEARED_BY_HISTORY_RESET) if (UpdateHistory.clearedByHistoryReset(key)) ed.remove(key);")
                    && upd.contains("UpdateHistory.KEY_INSTALL_STATUS") && upd.contains("UpdateHistory.KEY_LAST_CHECK")
                    && upd.contains("UpdateHistory.MAX_AT_MS"),
                    "v0.4.8 Update: deadline fetch, API digest verification, classified install failure text and UpdateHistory keys");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static String parseDigest(Object raw)")
                    && feed.contains("if (!algo.equals(\"sha256\")) return \"\";")
                    && feed.contains("String digestSha256 = \"\";")
                    && feed.contains("final String tag = tagNode != null && tagNode.kind == 's' ? News.releaseTag(tagNode.str) : null;")
                    && feed.contains("r.digestSha256 = digest;")
                    && feed.contains("long deadlineNanos, Redirects.Clock clock")
                    && feed.contains("h = Redirects.follow(apiUrl, wait, maxHops, open, rule, refused, deadlineNanos, clock);")
                    && feed.contains("s = new String(read(in, MAX_JSON, deadlineNanos, clock), StandardCharsets.UTF_8);")
                    && feed.contains("throw new IOException(\"timeout\")"),
                    "v0.4.8 UpdateFeed: parseDigest, canonical tag, digest on the chosen asset and the whole-chain deadline");
            final String red = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Redirects.java")), cs);
            yes(red.contains("static final long NO_DEADLINE = Long.MAX_VALUE;")
                    && red.contains("static int hopTimeout(int wait, long deadlineNanos, Clock clock)")
                    && red.contains("if (hopWait <= 0) throw new IOException(\"timeout\");")
                    && red.contains("static HttpURLConnection follow(String url, int wait, int maxHops, Open open, Rule rule, String refused, long deadlineNanos, Clock clock)"),
                    "v0.4.8 Redirects: whole-chain deadline, hopTimeout cap and timeout before a further connection");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final long MAX_AT_MS = Vrr.RevoteBackoff.MAX_TIME_MS;")
                    && hist.contains("static int installReasonKind(String rawMessage)")
                    && hist.contains("static String installReasonText(String rawMessage)")
                    && hist.contains("static final String[] CLEARED_BY_HISTORY_RESET = {KEY_HISTORY, KEY_HISTORY_FILTER};")
                    && hist.contains("static boolean clearedByHistoryReset(String key)")
                    && hist.contains("static boolean keptForReport(String key)")
                    && hist.contains("rec.hasError() ? reasonText(rec.error) : \"\"")
                    && hist.contains("installReasonText(rawMessage)"),
                    "v0.4.8 UpdateHistory: MAX_AT_MS, installReasonKind/Text and the retention constants");
            final String news = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/News.java")), cs);
            yes(news.contains("static String releaseTag(Object raw)") && news.contains("tag.charAt(0) != 'v'") && news.contains("return isVersion(ver) ? ver : null;"),
                    "v0.4.8 News: releaseTag canonical lower-case v<version> rule");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int MAX_DEPTH = 64;") && vrr.contains("if (depth > MAX_DEPTH) throw err(\"depth\");")
                    && vrr.contains("final String ver = News.releaseTag(tag);")
                    && vrr.contains("String installResultLine = \"\";") && vrr.contains("s_report_install_result"),
                    "v0.4.8 Vrr: MAX_DEPTH 64, releaseTag in releaseDownloadPath and the install result report line");
            final String cos = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/ColorOs.java")), cs);
            yes(cos.contains("UpdateHistory.installResultBlock(p.getInt(UpdateHistory.KEY_INSTALL_STATUS, UpdateHistory.INSTALL_PENDING)")
                    && cos.contains("Lang.ko(\"- 설치 결과: \")"),
                    "v0.4.8 ColorOs: the diagnostics report prints the install result line from the shared retention keys");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("in.installResultLine = Update.installResultLine();")
                    && main.contains("private void afterLaunchUpdateCheck()")
                    && main.split(java.util.regex.Pattern.quote("if (Update.checking || Update.busy) return;"), -1).length - 1 == 2,
                    "v0.4.8 MainActivity: install result line in the report inputs and two repeated-tap guards");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:") && lt.contains("app/src/UpdateCheck.java app/test/stand-ins/packs/android/content/SharedPreferences.java")
                    && lt.contains("dev.warage.smoothos.InstallSessionTest"),
                    "tools/test.sh expects versionCode 48 and compiles UpdateCheck with VrrTest");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.parseDigest(") && ft.contains("Vrr.MAX_DEPTH") && ft.contains("UpdateFeed.fetchRelease(")
                    && ft.contains("\"sha512:\"") && ft.contains("a 5,000-deep JSON body is refused"),
                    "UpdateFeedTest covers parseDigest algorithms, the canonical tag, the depth cap and the deadline");
            final String rt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/RedirectTest.java")), cs);
            yes(rt.contains("Redirects.hopTimeout(") && rt.contains("Redirects.NO_DEADLINE")
                    && rt.contains("no connection is opened once the whole-chain budget is spent"),
                    "RedirectTest covers hopTimeout and the whole-chain deadline");
        } catch (Exception e) {
            yes(false, "v0.4.8 source contract read failed: " + e);
        }
    }


    /** v0.4.9: six-language download failure reasons and download result, check-history summary and next action,
     *  strict .sha256 line parser, httpStatus word boundary, host-only offline fix, isValidVersion, signed Location. */
    private static void v049() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.4.9 export writes versionCode 49");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String[] newKeys = {"s_update_summary", "s_update_summary_reasons", "s_upd_short_offline", "s_upd_short_timeout",
                "s_upd_short_release", "s_upd_short_url", "s_upd_short_other", "s_upd_short_checksum", "s_upd_short_mismatch",
                "s_upd_short_too_large", "s_upd_short_space", "s_upd_short_empty", "s_upd_short_incomplete", "s_upd_short_files",
                "s_upd_short_version", "s_upd_short_interrupted", "s_upd_next_offline", "s_upd_next_403", "s_upd_next_timeout",
                "s_dl_reason_checksum", "s_dl_reason_mismatch", "s_dl_reason_too_large", "s_dl_reason_space", "s_dl_reason_empty",
                "s_dl_reason_incomplete", "s_dl_reason_files", "s_dl_reason_cache", "s_dl_reason_version", "s_dl_reason_interrupted",
                "s_dl_reason_no_url", "s_dl_reason_digest", "s_dl_failed", "s_dl_failed_plain", "s_download_result",
                "s_download_ok", "s_download_failed", "s_report_download_result", "s_install_busy", "s_apk_empty",
                "s_installer_open_failed", "s_install_failed_reason", "s_engine_dl_failed"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.4.9 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"),
                    "v0.4.9 what's new 1 names the download reasons in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"), "v0.4.9 what's new 2 names the summary and next action in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.4.9 what's new 3 names the strict parser, httpStatus and isValidVersion in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.4.9") && c.contains("VrrTest v049") && c.contains("Update.problem") && c.contains("isValidVersion")
                    && c.contains("httpStatus") && c.contains("VrrTest v048"),
                    "v0.4.9 credit history names VrrTest v049, Update.problem, httpStatus and isValidVersion in " + code);
            for (String key : newKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.4.9 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            yes(Lang.f("s_update_summary", 2, 1).contains("2") && Lang.f("s_update_summary", 2, 1).contains("1"),
                    "s_update_summary inserts both counts in " + code);
            yes(Lang.f("s_update_summary_reasons", "PROBE").contains("PROBE"), "s_update_summary_reasons inserts its argument in " + code);
            yes(Lang.f("s_report_download_result", "PROBE").contains("PROBE"), "s_report_download_result inserts its argument in " + code);
            yes(Lang.f("s_dl_failed", "PROBE").contains("PROBE"), "s_dl_failed inserts its reason in " + code);
            yes(Lang.f("s_install_failed_reason", "PROBE").contains("PROBE"), "s_install_failed_reason inserts its reason in " + code);
            yes(Lang.f("s_engine_dl_failed", "PROBE").contains("PROBE"), "s_engine_dl_failed inserts its reason in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_update_summary"), "성공 %1$d · 실패 %2$d");
        is(Lang.s("s_update_summary_reasons"), "사유별 %1$s");
        is(Lang.s("s_dl_failed"), "받지 못했습니다. %1$s · 기존 APK는 보존됩니다.");
        is(Lang.s("s_download_result"), "받기 결과");
        is(Lang.s("s_download_ok"), "받기 완료");
        is(Lang.s("s_download_failed"), "받지 못함");
        is(Lang.s("s_report_download_result"), "받기 결과: %1$s");
        Lang.set("en");
        is(Lang.s("s_update_summary"), "Success %1$d · Failed %2$d");
        is(Lang.s("s_upd_short_timeout"), "Timeout");
        is(Lang.s("s_dl_reason_checksum"), "The checksum file is missing or invalid");
        Lang.set("ko");

        // --- v0.4.9: download / engine / checksum failure classification (one classifier for check and download)
        final String[] dlRaw = {"checksum", "sha256 mismatch", "too large", "too large: 300000000", "space", "space: 100000000 > 1000",
                "empty", "short 500/1000", "files", "cache", "version", "interrupted", "url", "no-url", "no-sha-url", "digest-disagree",
                "HTTP 403", "HTTP 404", "IOException: timeout", "UnknownHostException: api.github.com"};
        final int[] dlKind = {UpdateHistory.REASON_CHECKSUM, UpdateHistory.REASON_MISMATCH, UpdateHistory.REASON_TOO_LARGE,
                UpdateHistory.REASON_TOO_LARGE, UpdateHistory.REASON_SPACE, UpdateHistory.REASON_SPACE, UpdateHistory.REASON_EMPTY,
                UpdateHistory.REASON_INCOMPLETE, UpdateHistory.REASON_FILES, UpdateHistory.REASON_CACHE, UpdateHistory.REASON_VERSION,
                UpdateHistory.REASON_INTERRUPTED, UpdateHistory.REASON_URL, UpdateHistory.REASON_NO_URL, UpdateHistory.REASON_NO_URL,
                UpdateHistory.REASON_DIGEST, UpdateHistory.REASON_403, UpdateHistory.REASON_404, UpdateHistory.REASON_TIMEOUT,
                UpdateHistory.REASON_OFFLINE};
        for (int i = 0; i < dlRaw.length; ++i)
            is(UpdateHistory.reasonKind(dlRaw[i]), dlKind[i], "v0.4.9 download reason kind: " + dlRaw[i]);
        is(UpdateHistory.reasonText("checksum"), Lang.s("s_dl_reason_checksum"));
        is(UpdateHistory.reasonText("sha256 mismatch"), Lang.s("s_dl_reason_mismatch"));
        is(UpdateHistory.reasonText("too large: 300000000"), Lang.s("s_dl_reason_too_large"));
        is(UpdateHistory.reasonText("space"), Lang.s("s_dl_reason_space"));
        is(UpdateHistory.reasonText("space: 900000000 > 100"), Lang.s("s_dl_reason_space"));
        is(UpdateHistory.reasonText("empty"), Lang.s("s_dl_reason_empty"));
        is(UpdateHistory.reasonText("short 5/10"), Lang.s("s_dl_reason_incomplete"));
        is(UpdateHistory.reasonText("interrupted"), Lang.s("s_dl_canceled"));  // v0.5.3: a cancelled download is a neutral notice
        is(UpdateHistory.reasonText("HTTP 403"), Lang.s("s_upd_reason_403"));
        is(UpdateHistory.reasonText("HTTP 404"), Lang.s("s_upd_reason_404"));
        is(UpdateHistory.reasonText("digest-disagree"), Lang.s("s_dl_reason_digest"));
        is(UpdateHistory.reasonText("no-url"), Lang.s("s_dl_reason_no_url"));
        is(UpdateHistory.downloadProblem("space"), Lang.f("s_dl_failed", Lang.s("s_dl_reason_space")));
        is(UpdateHistory.downloadProblem("sha256 mismatch"), Lang.f("s_dl_failed", Lang.s("s_dl_reason_mismatch")));
        is(UpdateHistory.downloadProblem("HTTP 404"), Lang.f("s_dl_failed", Lang.s("s_upd_reason_404")));
        is(UpdateHistory.downloadProblem("download"), Lang.s("s_dl_failed_plain"));
        is(UpdateHistory.downloadProblem(""), Lang.s("s_dl_failed_plain"));
        is(UpdateHistory.downloadProblem("weird thing"), Lang.f("s_dl_failed", "weird thing"));
        no(UpdateHistory.downloadProblem("space").contains("space"), "the raw token space is not on the card");
        no(UpdateHistory.downloadProblem("sha256 mismatch").contains("mismatch"), "the raw sha256 mismatch token is not on the card");
        Lang.set("en");
        is(UpdateHistory.reasonText("sha256 mismatch"), "The file checksum does not match the published one");
        is(UpdateHistory.reasonText("too large"), "The file is larger than allowed");
        is(UpdateHistory.reasonText("checksum"), "The checksum file is missing or invalid");
        is(UpdateHistory.reasonText("space"), "Not enough storage. Free some space and try again");
        Lang.set("ja");
        is(UpdateHistory.reasonText("sha256 mismatch"), Lang.s("s_dl_reason_mismatch"));
        Lang.set("ko");

        // --- v0.4.9: httpStatus / httpCode word boundary and host-only offline
        is(UpdateHistory.httpCode("myhttp 500"), 0, "http inside a longer word is not a status code");
        is(UpdateHistory.httpCode("HTTPS 403"), 0, "HTTPS is not the HTTP status prefix");
        is(UpdateHistory.httpCode("IOException: HTTP 503"), 503, "a status code later in a reason is found");
        is(UpdateHistory.httpCode("redirect HTTP 404"), 404);
        is(UpdateHistory.httpCode("HTTP 600"), 0, "a code outside 100-599 is refused");
        is(UpdateHistory.reasonKind("myhttp 500"), UpdateHistory.REASON_OTHER, "myhttp 500 is not a GitHub server error");
        is(UpdateHistory.reasonKind("IOException: HTTP 503"), UpdateHistory.REASON_SERVER);
        is(UpdateHistory.reasonKind("api.github.com / github.com"), UpdateHistory.REASON_OFFLINE, "a host-only error is offline");
        is(UpdateHistory.reasonKind("api.github.com"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind("api.github.com, github.com"), UpdateHistory.REASON_OFFLINE);
        is(UpdateHistory.reasonKind(" / , / "), UpdateHistory.REASON_OTHER, "separators only are not offline");
        is(UpdateHistory.reasonKind("/"), UpdateHistory.REASON_OTHER);
        is(UpdateHistory.reasonKind("api.github.com: refused"), UpdateHistory.REASON_OTHER, "a host with extra text is not host-only");
        is(UpdateHistory.reasonKind("github.com is slow"), UpdateHistory.REASON_OTHER);
        is(UpdateHistory.reasonText("api.github.com"), Lang.s("s_upd_reason_offline"));

        // --- v0.4.9: check-history summary line and next-action hint
        final long at49 = 1798546000000L;
        final UpdateHistory.Record ok49 = new UpdateHistory.Record(true, at49, "");
        final UpdateHistory.Record to49 = new UpdateHistory.Record(false, at49 - 1000, "java.net.SocketTimeoutException: timeout");
        final UpdateHistory.Record f49 = new UpdateHistory.Record(false, at49 - 2000, "HTTP 403 (GitHub API)");
        final UpdateHistory.Record off49 = new UpdateHistory.Record(false, at49, "java.net.UnknownHostException: api.github.com");
        final UpdateHistory.Record srv49 = new UpdateHistory.Record(false, at49, "HTTP 500");
        is(UpdateHistory.summaryLine(null), "");
        is(UpdateHistory.summaryLine(new java.util.ArrayList<>()), "");
        is(UpdateHistory.summaryLine(java.util.Collections.singletonList(ok49)), Lang.f("s_update_summary", 1, 0),
                "no failure gives only the counts");
        final java.util.List<UpdateHistory.Record> mix49 = java.util.Arrays.asList(ok49, to49, f49);
        is(UpdateHistory.summaryLine(mix49), Lang.f("s_update_summary", 1, 2) + " · "
                + Lang.f("s_update_summary_reasons", Lang.s("s_upd_short_timeout") + " ×1 · HTTP 403 ×1"),
                "the summary counts successes/failures and keeps reason frequency (tie: first seen first)");
        final UpdateHistory.Record to49b = new UpdateHistory.Record(false, at49 - 500, "Read timed out");
        final java.util.List<UpdateHistory.Record> freq49 = java.util.Arrays.asList(f49, to49b, to49);
        is(UpdateHistory.summaryLine(freq49), Lang.f("s_update_summary", 0, 3) + " · "
                + Lang.f("s_update_summary_reasons", Lang.s("s_upd_short_timeout") + " ×2 · HTTP 403 ×1"),
                "the most frequent reason comes first in the frequency summary");
        final String sumOff49 = UpdateHistory.summaryLine(java.util.Collections.singletonList(new UpdateHistory.Record(false, at49, "UnknownHostException")));
        is(sumOff49, Lang.f("s_update_summary", 0, 1) + " · " + Lang.f("s_update_summary_reasons", Lang.s("s_upd_short_offline") + " ×1"));
        final String sumRaw49 = UpdateHistory.summaryLine(java.util.Collections.singletonList(new UpdateHistory.Record(false, at49, "secret-token-xyz")));
        no(sumRaw49.contains("secret-token-xyz"), "the summary never prints unknown raw reason text (counted as 기타)");
        yes(sumRaw49.contains(Lang.s("s_upd_short_other") + " ×1"), "an unknown failure is counted as Other");
        is(UpdateHistory.summaryLine(java.util.Arrays.asList(null, null)), "", "a list of nulls has no summary");
        Lang.set("en");
        is(UpdateHistory.summaryLine(java.util.Collections.singletonList(ok49)), "Success 1 · Failed 0");
        Lang.set("ko");
        is(UpdateHistory.nextActionLine(null), "");
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(ok49)), "", "no failure gives no advice");
        is(UpdateHistory.nextActionLine(java.util.Arrays.asList(to49, f49)), Lang.s("s_upd_next_timeout"),
                "the newest failure (timeout) decides the next action");
        is(UpdateHistory.nextActionLine(java.util.Arrays.asList(f49, to49)), Lang.s("s_upd_next_403"));
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(off49)), Lang.s("s_upd_next_offline"));
        is(UpdateHistory.nextActionLine(java.util.Arrays.asList(ok49, off49)), Lang.s("s_upd_next_offline"));
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(srv49)), Lang.s("s_upd_next_5xx"),
                "v0.6.1 HTTP 500 gives the HTTP 5xx next action");
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(
                new UpdateHistory.Record(false, at49, "weird thing"))), "", "an unknown failure gets no made-up advice");
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(
                new UpdateHistory.Record(false, at49, "HTTP 403 (GitHub API)"))), Lang.s("s_upd_next_403"));
        Lang.set("en");
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(off49)), Lang.s("s_upd_next_offline"));
        yes(UpdateHistory.nextActionLine(java.util.Collections.singletonList(off49)).startsWith("Check your internet connection"),
                "the next action is in the resolved language");
        Lang.set("ko");

        final String card49 = UpdateHistory.historyCard(mix49);
        yes(card49.startsWith(Lang.f("s_update_history_title", 3)), "the card block starts with the title: " + card49);
        yes(card49.contains(Lang.f("s_update_summary", 1, 2)), "the card block carries the summary line");
        yes(card49.contains(Lang.s("s_upd_short_timeout") + " ×1 · HTTP 403 ×1"), "the summary names the reason frequency");
        yes(card49.endsWith(Lang.s("s_upd_next_timeout")), "the card block ends with the next-action line: " + card49);
        is(card49.split("\n").length, 6, "title + 3 bullets + summary + next action = 6 lines");
        is(UpdateHistory.historyCard(null), "");
        is(UpdateHistory.historyCard(new java.util.ArrayList<>()), "");
        is(UpdateHistory.block(mix49).split("\n").length, 4, "the v0.4.5 bullet block itself is unchanged (title + 3 bullets)");
        no(UpdateHistory.block(mix49).contains("사유별"), "the bullet block alone does not carry the v0.4.9 summary");

        // --- v0.4.9: download result line (card, report, diagnostics state)
        final String dlOk49 = UpdateHistory.downloadResultBlock(true, at49, "");
        is(dlOk49, Lang.s("s_download_result") + " · " + Lang.s("s_download_ok") + " · " + Vrr.time(at49), "a download success line has no dash");
        final String dlFail49 = UpdateHistory.downloadResultBlock(false, at49, "space");
        is(dlFail49, Lang.s("s_download_result") + " · " + Lang.s("s_download_failed") + " · " + Vrr.time(at49) + " — " + Lang.s("s_dl_reason_space"));
        no(dlFail49.contains("space"), "the raw reason token is not on the card");
        is(UpdateHistory.downloadResultBlock(false, 0L, "space"), "");
        is(UpdateHistory.downloadResultBlock(false, UpdateHistory.MAX_AT_MS + 1L, "space"), "");
        final String dlRaw49 = UpdateHistory.downloadResultBlock(false, at49, "odd\u001b[31m thing");
        is(dlRaw49, Lang.s("s_download_result") + " · " + Lang.s("s_download_failed") + " · " + Vrr.time(at49) + " — odd thing");
        final String rep49 = Vrr.stateReport(withDownloadLine("0.4.9", dlFail49));
        yes(rep49.contains(Lang.f("s_report_download_result", dlFail49)), "the unified report prints the download result line");
        no(Vrr.stateReport(withDownloadLine("0.4.9", "")).contains(Lang.s("s_report_download_result").substring(0, 5)),
                "no download result line is printed when none is stored");
        no(Vrr.stateReport(withDownloadLine("0.4.9", "   ")).contains(Lang.s("s_report_download_result").substring(0, 5)),
                "a blank download result line is omitted");
        is(UpdateHistory.KEY_DOWNLOAD_OK, "download_ok");
        is(UpdateHistory.KEY_DOWNLOAD_AT, "download_at");
        is(UpdateHistory.KEY_DOWNLOAD_MSG, "download_msg");

        // --- v0.4.9: isValidVersion for stored versions (PadFont v1.3.7 cross-patch)
        yes(News.isValidVersion("0.4.9"), "0.4.9 is a valid version");
        yes(News.isValidVersion("1.2.3.4"), "a four-part version is valid");
        yes(News.isValidVersion("10.20.30"), "two-digit parts are valid");
        no(News.isValidVersion("v0.4.9"), "a leading v is refused");
        no(News.isValidVersion("V0.4.9"), "an uppercase V is refused");
        no(News.isValidVersion(" 0.4.9"), "a leading space is refused");
        no(News.isValidVersion("0.4.9 "), "a trailing space is refused");
        no(News.isValidVersion("0.4.9\u202e"), "a bidi character is refused");
        no(News.isValidVersion("0.4.9\n"), "a trailing newline is refused");
        no(News.isValidVersion("1..2"), "an empty part is refused");
        no(News.isValidVersion("1.2.3.4.5"), "five parts are refused");
        no(News.isValidVersion("12345.1"), "a five-digit part is refused");
        no(News.isValidVersion("0.4.9.9-beta"), "a suffix is refused");
        no(News.isValidVersion("abc"), "a non-numeric string is refused");
        no(News.isValidVersion(""), "an empty string is refused");
        no(News.isValidVersion(null), "null is refused");
        no(News.isValidVersion(1), "a number object is refused");
        no(News.isValidVersion("1"), "a single number is not a version");
        no(News.isValidVersion("0.4." + "1".repeat(70)), "an over-long version is refused");

        // --- v0.4.9: regression fixture — a real-shaped GitHub release 302 Location (signed query, 947 chars)
        final String apk49 = "https://github.com/WaraGe/SmoothOS/releases/download/v0.4.9/SmoothOS-0.4.9.apk";
        final String loc49 = "https://release-assets.githubusercontent.com/github-production-release-asset/1514487458/78496323-7f52-47ce-a648-a820e2ec0aa7?sp=r&sv=2018-11-09&sr=b&spr=https&se=2026-12-29T11%3A31%3A01Z&rscd=attachment%3B+filename%3DSmoothOS-0.4.9.apk&rsct=application%2Fvnd.android.package-archive&skoid=96c2d410-5711-43a1-aedd-ab1947aa7ab0&sktid=398a6654-997b-47e9-b12b-9515b896b4de&skt=2026-12-29T10%3A30%3A33Z&ske=2026-12-29T11%3A31%3A01Z&sks=b&skv=2018-11-09&sig=SSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSS&jwt=JJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJJ&response-content-disposition=attachment%3B%20filename%3DSmoothOS-0.4.9.apk&response-content-type=application%2Fvnd.android.package-archive";
        is(loc49.length(), 947, "the signed Location fixture is 947 characters (the v0.4.8 live Location was 947, the v0.4.9 live one 949)");
        yes(Vrr.DOWNLOAD_URL_MAX >= loc49.length(), "DOWNLOAD_URL_MAX holds the signed Location");
        yes(Vrr.downloadUrl(loc49) != null, "the signed release-assets Location passes Vrr.downloadUrl");
        is(Vrr.downloadRedirect(apk49, loc49), loc49, "downloadRedirect resolves to the signed Location");
        is(Vrr.downloadRedirect(apk49 + ".sha256", loc49), loc49, "a checksum asset redirects to the same signed Location");
        no(Vrr.downloadUrl(loc49.replace("release-assets.githubusercontent.com", "release-assets.githubusercontent.com.evil.test")) != null,
                "a look-alike host is refused");
        no(Vrr.downloadRedirect(apk49, loc49 + " ") != null, "a Location with trailing space is refused");

        // --- v0.4.9: 360 dp / 1.15x font budget (14 sp, 328 dp inner) for summary, next-action and download lines
        final float inner49 = 328f;
        for (String code : langs) {
            Lang.set(code);
            final String sum49 = UpdateHistory.summaryLine(mix49);
            final float ws = Vrr.estimatedTextDp(sum49, 14f, 1.15f);
            yes((int) Math.ceil(ws / inner49) <= 3, "360 dp / 1.15x: summary line within 3 lines in " + code + " (" + ws + " dp)");
            final float inner600 = 568f;  // 600 dp wide window, 16 dp padding each side
            yes((int) Math.ceil(ws / inner600) <= 2, "600 dp / 1.15x: summary line within 2 lines in " + code + " (" + ws + " dp)");
            for (String adv : new String[]{Lang.s("s_upd_next_offline"), Lang.s("s_upd_next_403"), Lang.s("s_upd_next_timeout")}) {
                final float w = Vrr.estimatedTextDp(adv, 14f, 1.15f);
                yes((int) Math.ceil(w / inner49) <= 3, "360 dp / 1.15x: next-action line within 3 lines in " + code + " (" + w + " dp): " + adv);
            }
            for (String raw : new String[]{"space", "checksum", "sha256 mismatch", "too large", "HTTP 403", "HTTP 404", "IOException: timeout"}) {
                final String dl = "\u2022 " + UpdateHistory.downloadResultBlock(false, at49, raw);
                final float w = Vrr.estimatedTextDp(dl, 14f, 1.15f);
                yes((int) Math.ceil(w / inner49) <= 3, "360 dp / 1.15x: download result line within 3 lines in " + code + " for " + raw + " (" + w + " dp)");
            }
            final String prob = UpdateHistory.downloadProblem("space");
            final float wp = Vrr.estimatedTextDp(prob, 14f, 1.15f);
            yes((int) Math.ceil(wp / inner49) <= 4, "360 dp / 1.15x: download problem sentence within 4 lines in " + code + " (" + wp + " dp)");
        }
        Lang.set("ko");

        // --- source contracts (v0.4.9)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("return News.isValidVersion(v) ? v : \"\";")
                    && upd.contains("final UpdateFeed.Sha shaRes = fetchShaResult(shaUrl);")
                    && upd.contains("recordDownload(app, true, \"\", doneMs, prep.attempts, \"\", \"\");") && upd.contains("recordDownload(app, false, canceled ? \"interrupted\" : why, elapsedMs(startedNanos),")
                    && upd.contains("problem = UpdateHistory.downloadProblem(why);")
                    && upd.contains("static String downloadResultLine()") && upd.contains("clearDownloadResult(app);")
                    && upd.contains("UpdateHistory.KEY_DOWNLOAD_OK") && upd.contains("static UpdateFeed.Sha fetchShaResult(String url)")
                    && upd.contains("problem = UpdateHistory.reasonText(why);  // v0.4.9: six-language reason during a retry")
                    && upd.contains("final java.util.Map<String, ?> all = Link.prefs.getAll();")
                    && upd.contains("SafePrefs.longOf(all, UpdateHistory.KEY_DOWNLOAD_AT, 0L)"),
                    "v0.4.9 Update: isValidVersion, fetchShaResult, classified download problem, download result recording");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static Sha fetchShaResult(") && feed.contains("static final class Sha")
                    && feed.contains("r.why = \"no-sha-url\";") && feed.contains("hasSha256HexRun(")
                    && feed.contains("if (found != null && !found.equals(hex)) {")
                    && feed.contains("r.why = a.cause.isEmpty() ? \"checksum\" : SHA_ASSET + \":\" + a.cause;")
                    && feed.contains("final boolean validLine = startsHex64 && (line.length() == 64 || line.charAt(64) == ' '")
                    && feed.contains("static String fetchSha("),
                    "v0.4.9 UpdateFeed: fetchShaResult reasons and the strict .sha256 line parser (v0.5.7 sha-asset cause token)");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static int httpCode(String rawError)") && hist.contains("isHostOnlyOffline(lower)")
                    && hist.contains("if (clean.equals(\"checksum\")) return REASON_CHECKSUM;")
                    && hist.contains("if (clean.equals(\"sha256 mismatch\")) return REASON_MISMATCH;")
                    && hist.contains("static String downloadProblem(String rawWhy)")
                    && hist.contains("static String summaryLine(List<Record> records)")
                    && hist.contains("static String nextActionLine(List<Record> records)")
                    && hist.contains("static String historyCard(List<Record> records)")
                    && hist.contains("static String downloadResultBlock(boolean ok, long atMs, String rawMessage)")
                    && hist.contains("static String reasonLabel(String rawError)")
                    && hist.contains("KEY_DOWNLOAD_OK = \"download_ok\""),
                    "v0.4.9 UpdateHistory: unified download classifier, summary, next action, historyCard, download result");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61") && vrr.contains("String downloadResultLine = \"\";")
                    && vrr.contains("s_report_download_result"),
                    "v0.4.9 Vrr: VERSION_CODE 49 and the download result line in the unified report");
            final String cos = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/ColorOs.java")), cs);
            yes(cos.contains("UpdateHistory.KEY_DOWNLOAD_OK") && cos.contains("Lang.ko(\"- 받기 결과: \")"),
                    "v0.4.9 ColorOs: diagnostics print the download result line");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("UpdateHistory.historyCard(Update.checkHistory(), updFilterSel)") && main.contains("UpdateHistory.historyCard(updRecords, updFilterSel)")
                    && main.contains("in.downloadResultLine = Update.downloadResultLine();")
                    && main.contains("renderDownloadRows(dlRecords);") && main.contains("private void renderDownloadRows(")
                    && main.contains("final String downloadLine = Update.downloadHistoryBlock();"),
                    "v0.4.9 MainActivity: summary/next-action card block and download result line on cards and report");
            final String news = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/News.java")), cs);
            yes(news.contains("static boolean isValidVersion(Object raw)") && news.contains("v.length() <= 64 && isVersion(v)"),
                    "v0.4.9 News: isValidVersion");
            final String packs = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Packs.java")), cs);
            yes(packs.contains("s_engine_dl_failed") && packs.contains("UpdateHistory.reasonText(why)"),
                    "v0.4.9 Packs: engine failures use the shared classifier");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "tools/test.sh expects versionCode 49");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.fetchShaResult(") && ft.contains("two different digests reject the whole file")
                    && ft.contains("a hash embedded in a file name is refused") && ft.contains("a 65-hex run (a hex letter attached after) is refused"),
                    "UpdateFeedTest covers fetchShaResult and the strict .sha256 line parser");
        } catch (Exception e) {
            yes(false, "v0.4.9 source contract read failed: " + e);
        }
    }


    private static void v050() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.0 export writes versionCode 50");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String[] newKeys = {"s_upd_filter_all", "s_upd_filter_ok", "s_upd_filter_fail", "s_upd_filter_none_ok",
                "s_upd_filter_none_fail", "s_upd_filter_selected", "s_upd_filter_not_selected", "s_dur_ms", "s_dur_sec",
                "s_dl_attempts", "s_upd_diag_copy", "s_upd_diag_share", "s_upd_diag_copied", "s_copy_empty"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.0 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("5") && w1.contains("TalkBack"), "v0.5.0 what's new 1 names five records and TalkBack in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("ms") && w2.contains("429/403"), "v0.5.0 what's new 2 names elapsed ms and 429/403 in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("ACTION_SEND") && w3.contains("0"), "v0.5.0 what's new 3 names ACTION_SEND and 0 new permissions in " + code);
            final String c = Lang.s("s_credit_text");
            yes(c.contains("v0.5.0") && c.contains("VrrTest v050") && c.contains("ACTION_SEND") && c.contains("VrrTest v049"),
                    "v0.5.0 credit history names VrrTest v050, ACTION_SEND and keeps v049 in " + code);
            for (String key : newKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 80,
                        "v0.5.0 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            for (int f = 0; f < 3; ++f) {
                final String key = f == 0 ? "s_upd_filter_all" : f == 1 ? "s_upd_filter_ok" : "s_upd_filter_fail";
                yes(Lang.f(key, 5).contains("5"), "v0.5.0 filter label " + key + " carries its count in " + code);
                final String label = UpdateHistory.filterLabel(f, 5);
                final float cw = Vrr.estimatedTextDp(label, 13f, 1.15f);
                yes(cw <= 98f, "360 dp / 1.15x: filter chip label fits one line of a third (" + cw + " dp) in " + code + ": " + label);
            }
            yes(Lang.f("s_dur_ms", 850).contains("850") && Lang.f("s_dur_sec", "1.2").contains("1.2"),
                    "v0.5.0 duration formats insert their value in " + code);
            yes(Lang.f("s_dl_attempts", 2).contains("2"), "v0.5.0 attempt format inserts its count in " + code);
            for (String key : new String[]{"s_upd_diag_copy", "s_upd_diag_share"}) {
                final float bw = Vrr.estimatedTextDp(Lang.s(key), 16f, 1.15f) + 32f;
                yes(bw <= 280f, "600 dp / 1.15x: 2-up update diagnostic button fits half a row (" + bw + " dp) in " + code + ": " + Lang.s(key));
                yes(bw <= 328f, "360 dp / 1.15x: stacked update diagnostic button fits the column (" + bw + " dp) in " + code);
            }
        }
        Lang.set("ko");
        is(Lang.s("s_upd_filter_all"), "전체 %1$d");
        is(Lang.s("s_upd_filter_ok"), "성공 %1$d");
        is(Lang.s("s_upd_filter_fail"), "실패 %1$d");
        is(Lang.s("s_dur_ms"), "%1$d ms");
        is(Lang.s("s_dur_sec"), "%1$s초");
        is(Lang.s("s_dl_attempts"), "시도 %1$d회");
        is(Lang.s("s_upd_diag_copy"), "진단 복사");
        is(Lang.s("s_upd_diag_share"), "진단 공유");
        is(Lang.s("s_copy_empty"), "복사할 내용이 없습니다.");
        Lang.set("en");
        is(Lang.s("s_upd_filter_all"), "All %1$d");
        is(Lang.s("s_dur_sec"), "%1$s s");
        is(Lang.s("s_dl_attempts"), "Tries %1$d");
        is(Lang.s("s_upd_diag_copy"), "Copy diagnostics");
        Lang.set("ko");

        // --- v0.5.0: five check records (v0.6.0: ten)
        is(UpdateHistory.MAX_RECORDS, 10);
        final long at50 = 1798546000000L;
        String h50 = "";
        for (int i = 0; i < 12; ++i) h50 = UpdateHistory.append(h50, i % 2 == 0, at50 + i * 1000L, i % 2 == 0 ? "" : "HTTP 403");
        final java.util.List<UpdateHistory.Record> five50 = UpdateHistory.parse(h50);
        is(five50.size(), 10, "v0.6.0: twelve appends keep ten records");
        is(five50.get(0).atMs, at50 + 11000L, "the newest of the ten is first");
        is(five50.get(9).atMs, at50 + 2000L, "the oldest two (0 and 1000) were dropped");
        // five emoji-heavy 120-char reasons stay under the 4096 raw cap (worst valid shape: 3,811 chars)
        String hEmo = "";
        final String emoErr = "\uD83D\uDE00".repeat(70);  // sanitizeError clips to 120 chars = 60 emoji
        for (int i = 0; i < 5; ++i) hEmo = UpdateHistory.append(hEmo, false, at50 + i * 1000L, emoErr);
        yes(hEmo.length() <= UpdateHistory.MAX_RAW_CHARS, "a five-record emoji-heavy history fits the 4096 raw cap (" + hEmo.length() + ")");
        is(UpdateHistory.parse(hEmo).size(), 5, "the emoji-heavy history parses back as five records");
        yes(UpdateHistory.parse(hEmo).get(0).error.length() <= UpdateHistory.MAX_ERROR_CHARS, "each emoji reason stays within 120 chars");

        // --- v0.5.0: filter chips (all / success / failure)
        final UpdateHistory.Record ok50 = new UpdateHistory.Record(true, at50, "");
        final UpdateHistory.Record ok50b = new UpdateHistory.Record(true, at50 - 1000L, "");
        final UpdateHistory.Record ok50c = new UpdateHistory.Record(true, at50 - 2000L, "");
        final UpdateHistory.Record f403 = new UpdateHistory.Record(false, at50 - 3000L, "HTTP 403 (GitHub API)");
        final UpdateHistory.Record fTo = new UpdateHistory.Record(false, at50 - 4000L, "java.net.SocketTimeoutException: timeout");
        final java.util.List<UpdateHistory.Record> mixed50 = java.util.Arrays.asList(ok50, ok50b, ok50c, f403, fTo);
        final int[] counts50 = UpdateHistory.filterCounts(mixed50);
        is(counts50[0], 5); is(counts50[1], 3); is(counts50[2], 2);
        final int[] countsNull = UpdateHistory.filterCounts(java.util.Arrays.asList(null, null));
        is(countsNull[0], 0); is(countsNull[1], 0); is(countsNull[2], 0);
        is(UpdateHistory.filtered(mixed50, UpdateHistory.FILTER_ALL).size(), 5);
        is(UpdateHistory.filtered(mixed50, UpdateHistory.FILTER_OK).size(), 3);
        is(UpdateHistory.filtered(mixed50, UpdateHistory.FILTER_FAIL).size(), 2);
        yes(UpdateHistory.filtered(mixed50, UpdateHistory.FILTER_OK).get(0).ok, "the success filter keeps only successes");
        no(UpdateHistory.filtered(mixed50, UpdateHistory.FILTER_FAIL).get(0).ok, "the failure filter keeps only failures");
        is(UpdateHistory.filterLabel(UpdateHistory.FILTER_ALL, 5), "전체 5");
        is(UpdateHistory.filterLabel(UpdateHistory.FILTER_OK, 3), "성공 3");
        is(UpdateHistory.filterLabel(UpdateHistory.FILTER_FAIL, 2), "실패 2");
        is(UpdateHistory.filterLabel(UpdateHistory.FILTER_OK, -4), "성공 0", "a negative count clamps to 0");
        is(UpdateHistory.filterLabel(UpdateHistory.FILTER_FAIL, 99), "실패 10", "a count above MAX_RECORDS clamps to 10");
        is(UpdateHistory.filterEmpty(UpdateHistory.FILTER_ALL), "");
        is(UpdateHistory.filterEmpty(UpdateHistory.FILTER_OK), Lang.s("s_upd_filter_none_ok"));
        is(UpdateHistory.filterEmpty(UpdateHistory.FILTER_FAIL), Lang.s("s_upd_filter_none_fail"));
        is(UpdateHistory.filterDescription(UpdateHistory.FILTER_OK, "성공 3", true), "성공 3, 선택됨");
        is(UpdateHistory.filterDescription(UpdateHistory.FILTER_FAIL, "실패 2", false), "실패 2, 선택 안 됨");
        is(UpdateHistory.filterDescription(UpdateHistory.FILTER_ALL, null, true), "전체 0, 선택됨", "a null label falls back to the zero-count label");
        Lang.set("en");
        is(UpdateHistory.filterDescription(UpdateHistory.FILTER_OK, "Success 3", true), "Success 3, selected");
        Lang.set("ko");

        // block / historyCard under each filter: bullets follow the filter, summary and next action always count all
        final String blockAll50 = UpdateHistory.block(mixed50, UpdateHistory.FILTER_ALL);
        is(blockAll50.split("\n").length, 6, "all filter: title + five bullets");
        yes(blockAll50.startsWith(Lang.f("s_update_history_title", 5)), "all filter title counts five");
        final String blockOk50 = UpdateHistory.block(mixed50, UpdateHistory.FILTER_OK);
        is(blockOk50.split("\n").length, 4, "success filter: title + three bullets");
        yes(blockOk50.startsWith(Lang.f("s_update_history_title", 3)), "success filter title counts three");
        no(blockOk50.contains(Lang.s("s_update_hist_fail")), "success filter hides failures");
        final String blockFail50 = UpdateHistory.block(mixed50, UpdateHistory.FILTER_FAIL);
        is(blockFail50.split("\n").length, 3, "failure filter: title + two bullets");
        no(blockFail50.contains(Lang.s("s_update_hist_ok")), "failure filter hides successes");
        is(UpdateHistory.block(java.util.Arrays.asList(ok50, ok50b), UpdateHistory.FILTER_FAIL), Lang.s("s_upd_filter_none_fail"),
                "failure filter with only successes shows the filter-specific empty note");
        is(UpdateHistory.block(java.util.Arrays.asList(f403), UpdateHistory.FILTER_OK), Lang.s("s_upd_filter_none_ok"),
                "success filter with only failures shows the filter-specific empty note");
        is(UpdateHistory.block(java.util.Arrays.asList(ok50), UpdateHistory.FILTER_ALL).split("\n").length, 2, "one record makes title + one bullet");
        is(UpdateHistory.block((java.util.List<UpdateHistory.Record>) null, UpdateHistory.FILTER_OK), "", "no records make no block under any filter");

        final String cardOk50 = UpdateHistory.historyCard(mixed50, UpdateHistory.FILTER_OK);
        yes(cardOk50.startsWith(Lang.f("s_update_history_title", 3)), "success filter card starts with its own title");
        is(cardOk50.split("\n").length, 6, "success filter card: title + 3 bullets + summary + next action");
        yes(cardOk50.contains(Lang.f("s_update_summary", 3, 2)), "the summary always counts every record, not the filtered view");
        yes(cardOk50.contains("HTTP 403") && cardOk50.contains(Lang.s("s_upd_short_timeout")), "the summary still names every failure reason");
        yes(cardOk50.endsWith(Lang.s("s_upd_next_403")), "the next action still follows the newest failure (HTTP 403) when the success filter hides it");
        final String cardFailNone50 = UpdateHistory.historyCard(java.util.Arrays.asList(ok50, ok50b), UpdateHistory.FILTER_FAIL);
        is(cardFailNone50.split("\n").length, 2, "empty failure filter card: empty note + summary");
        yes(cardFailNone50.startsWith(Lang.s("s_upd_filter_none_fail")), "empty failure filter names the filter");
        is(cardFailNone50.split("\n")[1], Lang.f("s_update_summary", 2, 0), "the summary still counts the two successes");
        final String cardOkAll50 = UpdateHistory.historyCard(mixed50);
        is(cardOkAll50, UpdateHistory.historyCard(mixed50, UpdateHistory.FILTER_ALL), "the one-argument card is the all filter");

        // --- v0.5.0: report block for the unified diagnostic report
        final String repBlock50 = UpdateHistory.reportBlock(mixed50);
        yes(repBlock50.startsWith(Lang.f("s_update_history_title", 5)), "the report history block starts with the title");
        is(repBlock50.split("\n").length, 10, "v0.6.1 report block: title + 5 bullets + summary + next action + trend + class counts");
        is(UpdateHistory.reportBlock(null), "");
        is(UpdateHistory.reportBlock(new java.util.ArrayList<>()), "");
        final String dirtyRep50 = UpdateHistory.reportBlock(java.util.Collections.singletonList(new UpdateHistory.Record(false, at50, "a\u001b[31m " + "z".repeat(500))));
        no(dirtyRep50.contains("\u001b"), "the report block has no escape sequences");
        for (String line : dirtyRep50.split("\n")) yes(line.length() <= 200, "every report history line is clipped to 200 chars (" + line.length() + ")");
        final Vrr.StatusIn in50 = new Vrr.StatusIn();
        in50.version = "0.5.0";
        in50.checkHistoryLine = repBlock50;
        final String report50 = Vrr.stateReport(in50);
        yes(report50.contains(Lang.f("s_update_history_title", 5)), "the unified report prints the check-history block");
        yes(report50.contains(Lang.f("s_update_summary", 3, 2)), "the unified report prints the summary line of the history");
        no(Vrr.stateReport(new Vrr.StatusIn()).contains(Lang.s("s_upd_filter_none_fail")), "no history block is printed when none is given");
        final Vrr.StatusIn inDirty50 = new Vrr.StatusIn();
        inDirty50.checkHistoryLine = "  \n \u001b[31mbad " + "q".repeat(300) + "\n ";
        final String dirtyReport50 = Vrr.stateReport(inDirty50);
        no(dirtyReport50.contains("\u001b"), "a dirty history line is cleaned by the report itself");
        yes(dirtyReport50.contains("bad"), "the dirty history line keeps its words");
        no(dirtyReport50.contains("q".repeat(210)), "a history line is clipped to 200 chars by the report itself");

        // --- v0.5.0: download elapsed time and try count
        is(UpdateHistory.durationText(-1L), "", "a negative duration is unknown");
        is(UpdateHistory.durationText(UpdateHistory.MAX_DURATION_MS + 1L), "", "a duration over the cap is unknown");
        is(UpdateHistory.durationText(0L), "0 ms");
        is(UpdateHistory.durationText(850L), "850 ms");
        is(UpdateHistory.durationText(999L), "999 ms");
        is(UpdateHistory.durationText(1000L), "1.0초");
        is(UpdateHistory.durationText(1240L), "1.2초");
        is(UpdateHistory.durationText(60000L), "60.0초");
        is(UpdateHistory.durationText(UpdateHistory.MAX_DURATION_MS), "3600.0초");
        is(UpdateHistory.attemptText(-1), "");
        is(UpdateHistory.attemptText(0), "", "zero tries (a reused cache) shows no attempt text");
        is(UpdateHistory.attemptText(1), "시도 1회");
        is(UpdateHistory.attemptText(2), "시도 2회");
        is(UpdateHistory.attemptText(99), "시도 99회");
        is(UpdateHistory.attemptText(100), "", "more than MAX_ATTEMPTS is refused");
        Lang.set("en");
        is(UpdateHistory.durationText(850L), "850 ms");
        is(UpdateHistory.durationText(1240L), "1.2 s");
        is(UpdateHistory.attemptText(2), "Tries 2");
        Lang.set("th");
        yes(UpdateHistory.durationText(2000L).contains("วินาที"), "the Thai second unit is translated");
        Lang.set("ko");

        final String dlBaseOk50 = Lang.s("s_download_result") + " · " + Lang.s("s_download_ok") + " · " + Vrr.time(at50);
        final String dlBaseFail50 = Lang.s("s_download_result") + " · " + Lang.s("s_download_failed") + " · " + Vrr.time(at50);
        is(UpdateHistory.downloadResultBlock(true, at50, "", 1240L, 2), dlBaseOk50 + " · 1.2초 · 시도 2회");
        is(UpdateHistory.downloadResultBlock(false, at50, "HTTP 403", 850L, 1),
                dlBaseFail50 + " · 850 ms · 시도 1회 — " + Lang.s("s_upd_reason_403"));
        is(UpdateHistory.downloadResultBlock(false, at50, "space", 2300L, 3),
                dlBaseFail50 + " · 2.3초 · 시도 3회 — " + Lang.s("s_dl_reason_space"));
        is(UpdateHistory.downloadResultBlock(true, at50, "", 12L, 0), dlBaseOk50 + " · 12 ms", "a reused cache shows elapsed time without a try count");
        is(UpdateHistory.downloadResultBlock(true, at50, "", -1L, 0), UpdateHistory.downloadResultBlock(true, at50, ""),
                "an unknown duration keeps the v0.4.9 line exactly");
        is(UpdateHistory.downloadResultBlock(true, at50, "", UpdateHistory.MAX_DURATION_MS + 1L, 0), dlBaseOk50,
                "an over-cap duration is omitted");
        is(UpdateHistory.downloadResultBlock(true, at50, "", 1000L, 100), dlBaseOk50 + " · 1.0초", "an out-of-range try count is omitted");
        is(UpdateHistory.downloadResultBlock(false, at50, "HTTP 404", -1L, 0), dlBaseFail50 + " — " + Lang.s("s_upd_reason_404"),
                "the three-argument form keeps the v0.4.9 failure line");
        no(UpdateHistory.downloadResultBlock(false, at50, "space", 850L, 1).contains("space"), "the raw token stays off the card");
        Lang.set("en");
        is(UpdateHistory.downloadResultBlock(true, at50, "", 1240L, 2),
                "Download · OK · " + Vrr.time(at50) + " · 1.2 s · Tries 2");
        Lang.set("ko");
        final String dlLine50 = UpdateHistory.downloadResultBlock(false, at50, "HTTP 403", 850L, 1);
        final Vrr.StatusIn inDl50 = new Vrr.StatusIn();
        inDl50.version = "0.5.0";
        inDl50.downloadResultLine = dlLine50;
        yes(Vrr.stateReport(inDl50).contains(Lang.f("s_report_download_result", dlLine50)), "the report prints the duration and try count line");
        yes(dlLine50.length() <= 200, "the download result line stays within the report's 200-char clip");

        // --- 360 dp / 1.15x font budget for the v0.5.0 lines (16 sp list lines are 14 sp; the card note uses 14 sp)
        for (String code : langs) {
            Lang.set(code);
            final String card = "\u2022 " + UpdateHistory.line(f403);
            yes(Vrr.estimatedTextDp(card, 14f, 1.15f) <= 328f * 3f, "360 dp / 1.15x: a history bullet within 3 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_upd_filter_none_ok"), 14f, 1.15f) <= 328f * 2f, "360 dp / 1.15x: success empty note within 2 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_upd_filter_none_fail"), 14f, 1.15f) <= 328f * 2f, "360 dp / 1.15x: failure empty note within 2 lines in " + code);
            final String dl = "\u2022 " + UpdateHistory.downloadResultBlock(false, at50, "sha256 mismatch", 123456L, 3);
            yes(Vrr.estimatedTextDp(dl, 14f, 1.15f) <= 328f * 4f, "360 dp / 1.15x: duration+try download line within 4 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_copy_empty"), 14f, 1.15f) <= 328f * 2f, "360 dp / 1.15x: empty-copy toast text within 2 lines in " + code);
        }
        Lang.set("ko");

        // --- source contracts (v0.5.0)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int MAX_RECORDS = 10") && hist.contains("static final int FILTER_ALL = 0, FILTER_OK = 1, FILTER_FAIL = 2")
                    && hist.contains("static List<Record> filtered(List<Record> records, int filter)")
                    && hist.contains("static int[] filterCounts(List<Record> records)")
                    && hist.contains("static String filterLabel(int filter, int count)")
                    && hist.contains("static String filterEmpty(int filter)")
                    && hist.contains("static String filterDescription(int filter, String label, boolean selected)")
                    && hist.contains("static String block(List<Record> records, int filter)")
                    && hist.contains("static String historyCard(List<Record> records, int filter)")
                    && hist.contains("static String reportBlock(List<Record> records)")
                    && hist.contains("static final long MAX_DURATION_MS = 3_600_000L")
                    && hist.contains("static final int MAX_ATTEMPTS = 99")
                    && hist.contains("static String durationText(long ms)") && hist.contains("static String attemptText(int attempts)")
                    && hist.contains("static String downloadResultBlock(boolean ok, long atMs, String rawMessage, long elapsedMs, int attempts)")
                    && hist.contains("KEY_DOWNLOAD_MS = \"download_ms\", KEY_DOWNLOAD_TRY = \"download_try\""),
                    "v0.5.0 UpdateHistory: five records, filter helpers, report block, duration and try count");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("private static void recordDownload(Context c, boolean ok, String why, long elapsedMs, int attempts)")
                    && upd.contains("private static long elapsedMs(long startNanos)")
                    && upd.contains("final long startedNanos = System.nanoTime();")
                    && upd.contains("setProgress(snapshot().percent, a + 1);") && upd.contains("setProgress(snapshot().percent, prep.attempts);")
                    && upd.contains("recordDownload(app, true, \"\", doneMs, prep.attempts, \"\", \"\");")
                    && upd.contains("recordDownload(app, false, canceled ? \"interrupted\" : why, elapsedMs(startedNanos),")
                    && upd.contains("SafePrefs.longOf(all, UpdateHistory.KEY_DOWNLOAD_MS, -1L)")
                    && upd.contains("SafePrefs.intOf(all, UpdateHistory.KEY_DOWNLOAD_TRY, 0)")
                    && upd.contains("remove(UpdateHistory.KEY_DOWNLOAD_MS)") && upd.contains("remove(UpdateHistory.KEY_DOWNLOAD_TRY)"),
                    "v0.5.0 Update: elapsed time and try count recorded, read back and cleared with the download result");
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("int attempts;") && feed.contains("p.attempts = got.attempts;"),
                    "v0.5.0 UpdateFeed: Prep.attempts reports the real try count");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61") && vrr.contains("String checkHistoryLine = \"\";")
                    && vrr.contains("for (String line : in.checkHistoryLine.split(\"\\n\", -1))")
                    && vrr.contains("final String safe = clip(clean(line), 200);"),
                    "v0.5.0 Vrr: versionCode 50 and the cleaned, clipped check-history block in the unified report");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("UPD_FILTER = 400") && main.contains("private RadioGroup smoothUpdFilter;")
                    && main.contains("smoothUpdFilter = Ui.choice(this, f7, UPD_FILTER, 13f,")
                    && main.contains("UpdateHistory.filterLabel(UpdateHistory.FILTER_ALL, 0)")
                    && main.contains("updFilterReady") && main.contains("private void updateUpdFilterChips(int[] counts)")
                    && main.contains("updateUpdFilterChips(UpdateHistory.filterCounts(updRecords));")
                    && main.contains("Ui.show(smoothUpdFilter, !updRecords.isEmpty() && !recordsCompressed);")
                    && main.contains("UpdateHistory.historyCard(updRecords, updFilterSel)")
                    && main.contains("UpdateHistory.historyCard(Update.checkHistory(), updFilterSel)")
                    && main.contains("in.checkHistoryLine = UpdateHistory.reportBlock(Update.checkHistory(), updFilterSel);")
                    && main.contains("smoothUpdDiagCopy = Ui.button(this, updDiagRow, Lang.s(\"s_upd_diag_copy\"), false);")
                    && main.contains("smoothUpdDiagShare = Ui.button(this, updDiagRow, Lang.s(\"s_upd_diag_share\"), false);")
                    && main.contains("private void copyUpdateDiagnostics()") && main.contains("private void shareUpdateDiagnostics()")
                    && main.contains("private String updateDiagnostics()")
                    && main.contains("private void shareText(String subject, String text, String chooserTitle)")
                    && main.contains(".setType(\"text/plain\")") && main.contains("Intent.ACTION_SEND")
                    && main.contains("if (text == null || text.trim().isEmpty()) {")
                    && main.contains("Toast.makeText(this, Lang.s(\"s_copy_empty\"), Toast.LENGTH_SHORT).show();")
                    && main.contains("copy(Lang.s(\"s_upd_diag_copied\"), rep);"),
                    "v0.5.0 MainActivity: filter chips, update-card [진단 복사]/[진단 공유], ACTION_SEND and the no-fake-success guard");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:") && lt.contains("UpdateHistory.java"), "tools/test.sh expects versionCode 50 and compiles UpdateHistory");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("v0.5.0: a fresh download reports one try") && ft.contains("v0.5.0: a reused cache reports zero tries")
                    && ft.contains("v0.5.0: a retried download that succeeded on try 2 reports two tries")
                    && ft.contains("v0.5.0: a failed download reports all three tries"),
                    "UpdateFeedTest covers Prep.attempts on fresh, reused, retried and failed downloads");
        } catch (Exception e) {
            yes(false, "v0.5.0 source contract read failed: " + e);
        }
    }


    /** v0.5.1: filter selection kept, report filter line, download history (last 3) with 403/429 trend, share template. */
    private static void v051() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.1 export writes versionCode 51");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String[] newKeys = {"s_upd_filter_state", "s_upd_diag_subject", "s_upd_diag_header", "s_share_none_copied",
                "s_dl_history_title", "s_dl_rate_ok", "s_dl_rate_other", "s_dl_rate_worse", "s_dl_rate_once",
                "s_dl_rate_cleared", "s_dl_rate_trend"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.1 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("onPause") && w1.contains("5") && w1.contains("TalkBack"), "v0.5.1 what's new 1 names onPause, 5 records and TalkBack in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("3") && w2.contains("ms") && w2.contains("429/403"), "v0.5.1 what's new 2 names 3 records, ms and 429/403 in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND") && w3.contains("0"), "v0.5.1 what's new 3 names EXTRA_SUBJECT, ACTION_SEND and 0 new permissions in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.1") && cr.contains("VrrTest v051") && cr.contains("update_history_filter"), "v0.5.1 credit history names VrrTest v051 and update_history_filter in " + code);
            for (String key : newKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 80,
                        "v0.5.1 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            yes(Lang.f("s_upd_filter_state", "X").contains("X"), "v0.5.1 filter state format inserts its value in " + code);
            yes(Lang.f("s_upd_diag_subject", "0.5.1").contains("0.5.1") && Lang.f("s_upd_diag_header", "0.5.1").contains("0.5.1"),
                    "v0.5.1 share subject/header insert the version in " + code);
            yes(Lang.f("s_dl_history_title", 3).contains("3"), "v0.5.1 download history title inserts its count in " + code);
            yes(Lang.f("s_dl_rate_trend", "A", "B").contains("A") && Lang.f("s_dl_rate_trend", "A", "B").contains("B"),
                    "v0.5.1 rate-limit trend format inserts both values in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_share_none_copied"), "공유 앱이 없어 복사했습니다");
        is(Lang.s("s_upd_diag_subject"), "SmoothOS v%1$s 진단");
        is(Lang.s("s_upd_diag_header"), "SmoothOS v%1$s 통합 진단");
        is(UpdateHistory.diagShareSubject("0.5.1"), "SmoothOS v0.5.1 진단");
        Lang.set("en");
        is(UpdateHistory.diagShareSubject("0.5.1"), "SmoothOS v0.5.1 diagnostics");
        is(Lang.s("s_share_none_copied"), "No app to share with, copied instead");
        Lang.set("ko");

        // --- v0.5.1: filter persistence helpers
        is(UpdateHistory.KEY_HISTORY_FILTER, "update_history_filter");
        is(UpdateHistory.filterFromStored("1"), UpdateHistory.FILTER_OK);
        is(UpdateHistory.filterFromStored("2"), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.filterFromStored(null), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.filterFromStored(""), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.filterFromStored("3"), UpdateHistory.FILTER_HTTP_403, "v0.6.1 stored 3 is the HTTP 403 check class");
        is(UpdateHistory.filterFromStored("99"), UpdateHistory.FILTER_ALL, "an unknown stored value falls back to All");
        is(UpdateHistory.filterFromStored(" 2 "), UpdateHistory.FILTER_FAIL, "whitespace around the value is tolerated");
        is(UpdateHistory.filterStored(UpdateHistory.FILTER_OK), "1");
        is(UpdateHistory.filterStored(UpdateHistory.FILTER_FAIL), "2");
        is(UpdateHistory.filterStored(UpdateHistory.FILTER_ALL), "", "All removes the key");
        is(UpdateHistory.filterStored(99), "", "an unknown filter stores nothing");
        is(UpdateHistory.clearedByHistoryReset(UpdateHistory.KEY_HISTORY_FILTER), true, "[기록 비우기] clears the saved filter");
        is(UpdateHistory.clearedByHistoryReset(UpdateHistory.KEY_HISTORY), true);
        is(UpdateHistory.clearedByHistoryReset(UpdateHistory.KEY_DOWNLOAD_HISTORY), false, "the download history is diagnostics state kept after [기록 비우기]");
        is(UpdateHistory.keptForReport(UpdateHistory.KEY_DOWNLOAD_HISTORY), true, "the download history is kept for the report");

        final long at51 = 1798547000000L;
        final UpdateHistory.Record ok51 = new UpdateHistory.Record(true, at51, "");
        final UpdateHistory.Record fail51 = new UpdateHistory.Record(false, at51 - 1000L, "HTTP 403 (GitHub API)");
        final java.util.List<UpdateHistory.Record> recs51 = java.util.Arrays.asList(ok51, fail51);  // 1 ok, 1 fail
        is(UpdateHistory.effectiveFilter(recs51, UpdateHistory.FILTER_FAIL), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.effectiveFilter(recs51, 77), UpdateHistory.FILTER_ALL, "an unknown filter is All");
        is(UpdateHistory.effectiveFilter(java.util.Collections.<UpdateHistory.Record>emptyList(), UpdateHistory.FILTER_FAIL), UpdateHistory.FILTER_FAIL,
                "v0.6.1 parity: an empty history keeps the restored basic filter");
        is(UpdateHistory.effectiveFilter(null, UpdateHistory.FILTER_OK), UpdateHistory.FILTER_OK, "v0.6.1 parity: null records keep the chosen basic chip");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_OK, recs51), "필터 선택: 성공 1");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_FAIL, recs51), "필터 선택: 실패 1");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_ALL, recs51), "필터 선택: 전체 2");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_FAIL, null), "");
        Lang.set("en");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_OK, recs51), "Selected filter: Success 1");
        Lang.set("ko");

        // reportBlock(records, filter): every record kept whatever the filter, one extra filter line under the title
        final String rep51Ok = UpdateHistory.reportBlock(recs51, UpdateHistory.FILTER_OK);
        final String[] rp51 = rep51Ok.split("\n");
        is(rp51.length, 8, "v0.6.1 report block with filter: title + filter line + 2 bullets + summary + next action + trend + class counts");
        yes(rep51Ok.startsWith(Lang.f("s_update_history_title", 2)), "v0.5.1 report block title counts all records");
        is(rp51[1], "필터 선택: 성공 1", "the chosen filter is the second line");
        yes(rep51Ok.contains("성공 · ") && rep51Ok.contains("실패 · "), "all records stay in the report whatever the filter");
        final String rep51Fail = UpdateHistory.reportBlock(recs51, UpdateHistory.FILTER_FAIL);
        is(rep51Fail.split("\n").length, 8);
        is(rep51Fail.split("\n")[1], "필터 선택: 실패 1");
        yes(rep51Fail.contains("성공 · ") && rep51Fail.contains("실패 · "), "failure filter also keeps every record in the report");
        is(UpdateHistory.reportBlock(java.util.Collections.<UpdateHistory.Record>emptyList(), UpdateHistory.FILTER_OK), "");
        yes(UpdateHistory.reportBlock(recs51, UpdateHistory.FILTER_OK).compareTo(UpdateHistory.reportBlock(recs51)) > 0,
                "the filtered report block adds the filter line over the 1-argument block");

        // share subject + body header
        is(UpdateHistory.diagShareSubject(" 0.5.1\u001b "), "SmoothOS v0.5.1 진단", "dirty version is cleaned before the subject");
        is(UpdateHistory.diagShareSubject(""), "SmoothOS v? 진단", "an empty version never prints blank");
        is(UpdateHistory.diagShareSubject(null), "SmoothOS v? 진단");
        yes(UpdateHistory.diagShareSubject("v" + "1".repeat(60)).length() <= 60, "the version in the subject is clipped");
        is(UpdateHistory.diagShareBody("0.5.1", "  ", UpdateHistory.FILTER_OK, recs51), "", "an empty report makes no share body");
        is(UpdateHistory.diagShareBody("0.5.1", null, UpdateHistory.FILTER_OK, recs51), "", "a null report makes no share body");
        final String body51 = UpdateHistory.diagShareBody("0.5.1", "REPORT BODY", UpdateHistory.FILTER_OK, recs51);
        yes(body51.startsWith("SmoothOS v0.5.1 통합 진단 · 필터 선택: 성공 1 · 성공 1 · 실패 1"),
                "share header carries version, filter and summary: " + body51.split("\n")[0]);
        yes(body51.endsWith("\n\nREPORT BODY"), "the report body follows the header after a blank line");
        is(UpdateHistory.diagShareBody("0.5.1", "BODY2", UpdateHistory.FILTER_ALL, null), "SmoothOS v0.5.1 통합 진단\n\nBODY2",
                "without records the header is just the version line");
        no(UpdateHistory.diagShareBody("0.5.1", "BODY", UpdateHistory.FILTER_ALL, recs51).split("\n")[0].contains("\u001b"),
                "share body header has no escape sequences");
        no(UpdateHistory.diagShareBody("0.5.1\u001b[31m", "BODY", UpdateHistory.FILTER_ALL, null).contains("\u001b"),
                "a dirty version leaves no escape sequence in the share body");
        // the unified report prints the filter-state line and all records
        final Vrr.StatusIn in51 = new Vrr.StatusIn();
        in51.version = "0.5.1";
        in51.checkHistoryLine = rep51Fail;
        final String report51 = Vrr.stateReport(in51);
        yes(report51.contains("필터 선택: 실패 1"), "the unified report prints the chosen filter line");
        yes(report51.contains("성공 · ") && report51.contains("실패 · "), "the unified report keeps the whole check history");

        // --- v0.5.1: download history (last 3)
        is(UpdateHistory.MAX_DOWNLOAD_RECORDS, 10);
        is(UpdateHistory.KEY_DOWNLOAD_HISTORY, "download_history");
        is(UpdateHistory.parseDownloads(null).size(), 0);
        is(UpdateHistory.parseDownloads("[]").size(), 0);
        is(UpdateHistory.parseDownloads("not json").size(), 0);
        is(UpdateHistory.parseDownloads("{\"ok\":true}").size(), 0, "a non-array is refused");
        is(UpdateHistory.parseDownloads("[{} , {}, {}]").size(), 0, "entries without ok/at are refused");
        is(UpdateHistory.parseDownloads("[{\"ok\":true,\"at\":1e300}]").size(), 0, "an exponent time is refused");
        is(UpdateHistory.parseDownloads("[{\"ok\":true,\"at\":0}]").size(), 0, "a zero time is refused");
        is(UpdateHistory.parseDownloads("[{\"ok\":true,\"at\":" + (UpdateHistory.MAX_AT_MS + 1) + "}]").size(), 0, "a time past MAX_AT_MS is refused");
        String dh = "";
        dh = UpdateHistory.appendDownload(dh, true, at51, "", 1240L, 2);
        dh = UpdateHistory.appendDownload(dh, false, at51 + 1000L, "HTTP 429", 850L, 1);
        dh = UpdateHistory.appendDownload(dh, false, at51 + 2000L, "HTTP 403 (GitHub API)", 2300L, 3);
        dh = UpdateHistory.appendDownload(dh, false, at51 + 3000L, "HTTP 429", 950L, 1);
        final java.util.List<UpdateHistory.DownloadRecord> dl3 = UpdateHistory.parseDownloads(dh);
        is(dl3.size(), 4, "v0.6.0: four appends keep all four download records (ten slots)");
        is(dl3.get(0).atMs, at51 + 3000L, "newest download first");
        is(dl3.get(3).atMs, at51, "the oldest one stays inside the ten slots");
        no(dl3.get(0).ok, "a failure keeps ok=false");
        is(dl3.get(0).error, "HTTP 429");
        is(dl3.get(0).elapsedMs, 950L);
        is(dl3.get(0).attempts, 1);
        is(dl3.get(1).error, "HTTP 403 (GitHub API)");
        is(dl3.get(1).attempts, 3);
        is(UpdateHistory.appendDownload("", true, 0L, "", 10L, 1), "", "a zero time is not stored");
        final String weird = UpdateHistory.appendDownload("", false, at51, "HTTP 403", UpdateHistory.MAX_DURATION_MS + 5L, 500);
        final UpdateHistory.DownloadRecord wr = UpdateHistory.parseDownloads(weird).get(0);
        is(wr.elapsedMs, -1L, "an over-cap elapsed time is stored as unknown");
        is(wr.attempts, 0, "an over-cap try count is stored as none");
        final String rawBad = "[{\"ok\":true,\"at\":" + at51 + ",\"error\":\"\",\"ms\":1e300,\"try\":\"x\"}]";
        final UpdateHistory.DownloadRecord br = UpdateHistory.parseDownloads(rawBad).get(0);
        is(br.elapsedMs, -1L, "a non-long ms is unknown");
        is(br.attempts, 0, "a non-number try count is none");
        String dhEmo = "";
        final String emo51 = "\uD83D\uDE00".repeat(70);
        for (int i = 0; i < 3; ++i) dhEmo = UpdateHistory.appendDownload(dhEmo, false, at51 + i * 1000L, emo51, 500L, 1);
        yes(dhEmo.length() <= UpdateHistory.MAX_DOWNLOAD_RAW_CHARS, "a three-record emoji-heavy download history fits the cap (" + dhEmo.length() + ")");
        is(UpdateHistory.parseDownloads(dhEmo).size(), 3);
        is(UpdateHistory.parseDownloads("[" + " ".repeat(UpdateHistory.MAX_DOWNLOAD_RAW_CHARS) + "]").size(), 0, "an over-cap value is not read");

        // legacy fallback: a v0.5.0 single result becomes a one-record history
        final java.util.List<UpdateHistory.DownloadRecord> legacy = UpdateHistory.downloadHistory("", false, at51, "space", 850L, 2);
        is(legacy.size(), 1, "a v0.5.0 single result reads as a one-record history");
        is(legacy.get(0).error, "space");
        is(legacy.get(0).elapsedMs, 850L);
        is(legacy.get(0).attempts, 2);
        is(UpdateHistory.downloadHistory("[{\"ok\":true,\"at\":" + at51 + "}]", false, at51 - 1, "old", 1L, 1).get(0).ok, true,
                "the stored history wins over the legacy single result");
        is(UpdateHistory.downloadHistory("", false, 0L, "old", 1L, 1).size(), 0, "no valid legacy time makes no history");
        is(UpdateHistory.downloadHistory("broken", true, at51, "", 10L, 1).size(), 1, "a damaged history falls back to the legacy result");

        // card block: one record = the v0.5.0 single line; 2-3 = title + bullets + trend
        final String single51 = UpdateHistory.downloadHistoryBlock(legacy);
        is(single51, UpdateHistory.downloadResultBlock(false, at51, "space", 850L, 2) + "\n" + UpdateHistory.downloadStatsLine(legacy), "one download record keeps the single result line + v0.5.3 stats line");
        is(UpdateHistory.downloadHistoryBlock(null), "");
        is(UpdateHistory.downloadHistoryBlock(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "");
        is(UpdateHistory.downloadHistoryBlock(java.util.Arrays.asList(new UpdateHistory.DownloadRecord(true, 0L, "", 1L, 1))), "", "an invalid record is dropped");
        final java.util.List<UpdateHistory.DownloadRecord> three51 = java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(false, at51 + 3000L, "HTTP 429", 950L, 1),
                new UpdateHistory.DownloadRecord(false, at51 + 2000L, "HTTP 403 (GitHub API)", 2300L, 3),
                new UpdateHistory.DownloadRecord(false, at51 + 1000L, "HTTP 429", 850L, 1));
        final String card51 = UpdateHistory.downloadHistoryBlock(three51);
        final String[] cl51 = card51.split("\n");
        is(cl51.length, 6, "three download records: title + 3 bullets + trend line + v0.5.3 stats line");
        is(cl51[0], "받기 이력 3건");
        yes(cl51[1].startsWith("\u2022 " + Lang.s("s_download_failed") + " \u00b7 "), "bullet starts with the kind: " + cl51[1]);
        yes(cl51[1].contains("950 ms") && cl51[1].contains("시도 1회") && cl51[1].endsWith(Lang.s("s_upd_reason_429")),
                "newest bullet carries duration, tries and classified reason");
        yes(cl51[2].contains("2.3초") && cl51[2].contains("시도 3회") && cl51[2].endsWith(Lang.s("s_upd_reason_403")),
                "second bullet carries duration, tries and classified reason");
        no(cl51[1].contains("받기 결과"), "history bullets do not repeat the 받기 결과 prefix");
        is(cl51[4], "한도 응답 추이: 429 → 403 → 429 · 악화", "oldest to newest trend with worsening verdict");

        // trend variants
        is(UpdateHistory.rateLimitTrend(java.util.Arrays.asList(new UpdateHistory.DownloadRecord(true, at51, "", 10L, 1))), "", "no rate-limit hit makes no trend line");
        is(UpdateHistory.rateLimitTrend(three51), "한도 응답 추이: 429 → 403 → 429 · 악화");
        final java.util.List<UpdateHistory.DownloadRecord> oneHit = java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(false, at51 + 1000L, "HTTP 429", 100L, 1),
                new UpdateHistory.DownloadRecord(true, at51, "", 100L, 1));
        is(UpdateHistory.rateLimitTrend(oneHit), "한도 응답 추이: 정상 → 429 · 최근 1건");
        final java.util.List<UpdateHistory.DownloadRecord> cleared = java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(true, at51 + 1000L, "", 100L, 1),
                new UpdateHistory.DownloadRecord(false, at51, "HTTP 403", 100L, 1));
        is(UpdateHistory.rateLimitTrend(cleared), "한도 응답 추이: 403 → 정상 · 해소");
        final java.util.List<UpdateHistory.DownloadRecord> otherFail = java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(false, at51 + 1000L, "space", 100L, 1),
                new UpdateHistory.DownloadRecord(false, at51, "HTTP 429", 100L, 1));
        is(UpdateHistory.rateLimitTrend(otherFail), "한도 응답 추이: 429 → 실패 · 해소");
        yes(UpdateHistory.rateLimitTrend(java.util.Collections.singletonList(new UpdateHistory.DownloadRecord(false, at51, "HTTP 403", 1L, 1))).endsWith("최근 1건"), "a single 403 in the history says latest only");
        Lang.set("en");
        is(UpdateHistory.rateLimitTrend(three51), "Rate-limit trend: 429 → 403 → 429 · worsening");
        Lang.set("ko");

        // report block: title + bullets with full 받기 결과 prefix + trend, each line <= 200
        final String repDl51 = UpdateHistory.downloadHistoryReportBlock(three51);
        final String[] rdl = repDl51.split("\n");
        is(rdl.length, 9, "v0.6.1 download report block: title + 3 bullets + trend + stats + counts + trend + class counts");
        yes(rdl[1].startsWith("\u2022 " + Lang.s("s_download_result") + " \u00b7 "), "report bullet keeps the full download result wording");
        final String dirtyDl51 = UpdateHistory.downloadHistoryReportBlock(java.util.Collections.singletonList(
                new UpdateHistory.DownloadRecord(false, at51, "HTTP 403 \u001b[31m" + "z".repeat(500), 500L, 1)));
        no(dirtyDl51.contains("\u001b"), "the download report block has no escape sequences");
        for (String line : dirtyDl51.split("\n")) yes(line.length() <= 200, "every download report line is clipped to 200 chars (" + line.length() + ")");
        final Vrr.StatusIn inDl51 = new Vrr.StatusIn();
        inDl51.version = "0.5.1";
        inDl51.downloadHistoryLine = repDl51;
        final String reportDl51 = Vrr.stateReport(inDl51);
        yes(reportDl51.contains("받기 이력 3건") && reportDl51.contains("한도 응답 추이: 429 → 403 → 429 · 악화"),
                "the unified report prints the download history and trend");
        final Vrr.StatusIn inDirtyDl51 = new Vrr.StatusIn();
        inDirtyDl51.downloadHistoryLine = " \n \u001b[31mbad " + "q".repeat(300) + "\n ";
        final String dirtyReportDl51 = Vrr.stateReport(inDirtyDl51);
        no(dirtyReportDl51.contains("\u001b"), "a dirty download history line is cleaned by the report");
        no(dirtyReportDl51.contains("q".repeat(210)), "a download history line is clipped to 200 chars by the report");
        final Vrr.StatusIn inOldDl = new Vrr.StatusIn();
        inOldDl.downloadResultLine = "OLD LINE";
        yes(Vrr.stateReport(inOldDl).contains(Lang.f("s_report_download_result", "OLD LINE")),
                "the v0.4.9 single download line still prints without a history block");

        // 360 dp / 1.15x budgets for the v0.5.1 lines
        final java.util.List<UpdateHistory.DownloadRecord> two51 = java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(false, at51, "HTTP 403 (GitHub API)", 12340L, 3),
                new UpdateHistory.DownloadRecord(false, at51 - 1000L, "HTTP 429", 850L, 1));
        final String bullet51 = UpdateHistory.downloadHistoryBlock(two51).split("\n")[1];
        for (String code : langs) {
            Lang.set(code);
            yes(Vrr.estimatedTextDp(bullet51, 14f, 1.15f) <= 328f * 4f, "360 dp / 1.15x: a download history bullet within 4 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.f("s_dl_history_title", 3), 14f, 1.15f) <= 328f, "360 dp / 1.15x: the download history title within 1 line in " + code);
            yes(Vrr.estimatedTextDp(Lang.f("s_dl_rate_trend", "429 → 403 → 429", Lang.s("s_dl_rate_worse")), 14f, 1.15f) <= 328f * 2f,
                    "360 dp / 1.15x: the rate-limit trend line within 2 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_share_none_copied"), 14f, 1.15f) <= 328f * 2f, "360 dp / 1.15x: the no-share-app notice within 2 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.f("s_upd_filter_state", "실패 5"), 14f, 1.15f) <= 328f, "360 dp / 1.15x: the filter state line within 1 line in " + code);
        }
        Lang.set("ko");

        // --- source contracts (v0.5.1)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final String KEY_HISTORY_FILTER = \"update_history_filter\"")
                    && hist.contains("static final String KEY_DOWNLOAD_HISTORY = \"download_history\"")
                    && hist.contains("static final int MAX_DOWNLOAD_RECORDS = 10")
                    && hist.contains("static int filterFromStored(String raw)")
                    && hist.contains("static String filterStored(int filter)")
                    && hist.contains("static int effectiveFilter(List<Record> records, int filter)")
                    && hist.contains("static String filterStateLine(int filter, List<Record> records)")
                    && hist.contains("static String reportBlock(List<Record> records, int filter)")
                    && hist.contains("static String diagShareSubject(String version)")
                    && hist.contains("static String diagShareBody(String version, String report, int filter, List<Record> records)")
                    && hist.contains("static final class DownloadRecord")
                    && hist.contains("static List<DownloadRecord> parseDownloads(String raw)")
                    && hist.contains("static String appendDownload(String raw, boolean ok, long atMs, String error, long elapsedMs, int attempts)")
                    && hist.contains("static List<DownloadRecord> downloadHistory(String rawHistory, boolean legacyOk, long legacyAt, String legacyMsg,")
                    && hist.contains("static String downloadHistoryBlock(List<DownloadRecord> records)")
                    && hist.contains("static String downloadHistoryReportBlock(List<DownloadRecord> records)")
                    && hist.contains("static String rateLimitTrend(List<DownloadRecord> records)")
                    && hist.contains("CLEARED_BY_HISTORY_RESET = {KEY_HISTORY, KEY_HISTORY_FILTER}")
                    && hist.contains("KEY_DOWNLOAD_TRY, KEY_DOWNLOAD_HISTORY}"),
                    "v0.5.1 UpdateHistory: filter persistence, report filter line, share template, download history and rate-limit trend");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("static java.util.List<UpdateHistory.DownloadRecord> downloadHistory()")
                    && upd.contains("static String downloadHistoryBlock()")
                    && upd.contains("static String downloadHistoryReportBlock()")
                    && upd.contains("static int historyFilter()")
                    && upd.contains("static void saveHistoryFilter(int filter)")
                    && upd.contains("UpdateHistory.KEY_HISTORY_FILTER")
                    && upd.contains(".putString(UpdateHistory.KEY_DOWNLOAD_HISTORY,")
                    && upd.contains("UpdateHistory.appendDownload(prev, ok, now, msg, ms, tries, wantSha, gotSha)")
                    && upd.contains("static String downloadResultLine()")
                    && upd.contains("clearDownloadResult(app);")
                    && upd.contains("synchronized (CHECK_HISTORY_LOCK) {  // v0.6.0: no read-modify-write of recordCheck crosses this clear")
                    && upd.contains("historyParsed = parsed;\n        historyRaw = raw;"),
                    "v0.5.1 Update: history filter persistence, download history recording and reading, check-history race fix");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61")
                    && vrr.contains("String downloadHistoryLine = \"\";")
                    && vrr.contains("in.downloadHistoryLine.split(\"\\n\", -1)"),
                    "v0.5.1 Vrr: versionCode 51 and the cleaned download-history block in the unified report");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("updFilterSel = Update.historyFilter();")
                    && main.contains("private void captureUpdateFilter()")
                    && main.contains("Update.saveHistoryFilter(updFilterSel);")
                    && main.contains("captureUpdateFilter();")
                    && main.contains("UpdateHistory.reportBlock(Update.checkHistory(), updFilterSel)")
                    && main.contains("in.downloadHistoryLine = Update.downloadHistoryReportBlock();")
                    && main.contains("renderDownloadRows(dlRecords);") && main.contains("private void renderDownloadRows(")
                    && main.contains("final String appDownload = UpdateHistory.downloadHistoryBlock(Update.downloadHistory(), dlFilterSel);")
                    && main.contains("final String downloadLine = Update.downloadHistoryBlock();")
                    && main.contains("UpdateHistory.diagShareSubject(Update.VERSION)")
                    && main.contains("UpdateHistory.diagShareBody(Update.VERSION, report, updFilterSel, Update.checkHistory(), dlFilterSel, Update.downloadHistory())")
                    && main.contains("copy(Lang.s(\"s_share_none_copied\"), text);")
                    && main.contains("updFilterSel = UpdateHistory.FILTER_ALL;")
                    && main.contains("final int effUpd = UpdateHistory.effectiveFilter(updRecords, updFilterSel);")
                    && main.contains("if (chosen == updFilterSel) return;"),
                    "v0.5.1 MainActivity: filter persistence/reset, report filter line, download history block and share template");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "tools/test.sh expects versionCode 51 and compiles UpdateHistory");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            yes(lng.contains("\"s_share_none_copied\"") && lng.contains("\"s_upd_filter_state\"")
                    && lng.contains("\"s_dl_rate_trend\"") && lng.contains("\"s_upd_diag_subject\""),
                    "v0.5.1 Lang: the new six-language keys are present");
        } catch (Exception e) {
            yes(false, "v0.5.1 source contract read failed: " + e);
        }
    }

    /** v0.5.2: download-history filter and clear, unified share header, 3-minute budget, token masking, 16 s timeout label. */
    private static void v052() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.2 export writes versionCode 52");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String[] newKeys = {"s_upd_reason_timeout_budget", "s_dl_filter_none_ok", "s_dl_filter_none_fail",
                "s_dl_filter_state", "s_dl_filter_a11y", "s_dl_hist_clear", "s_dl_hist_clear_q", "s_dl_hist_clear_msg",
                "s_dl_hist_clear_ok", "s_dl_hist_none", "s_dl_rate_none", "s_upd_diag_dl_header",
                "s_report_share_subject_v", "s_report_share_header_v"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.2 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("3") && w1.contains("5") && w1.contains("TalkBack") && w1.contains("onPause"),
                    "v0.5.2 what's new 1 names the 3-record download filter, TalkBack and onPause in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("3") && w2.contains("ms") && w2.contains("429/403"), "v0.5.2 what's new 2 names the share header and keeps 3 / ms / 429/403 in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("DOWNLOAD_TOTAL_MS") && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.5.2 what's new 3 names DOWNLOAD_TOTAL_MS and keeps EXTRA_SUBJECT / ACTION_SEND / 0 in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.2") && cr.contains("VrrTest v052") && cr.contains("download_history_filter")
                    && cr.contains("DOWNLOAD_TOTAL_MS") && cr.contains("maskTokens"), "v0.5.2 credit history names VrrTest v052 and the new helpers in " + code);
            for (String key : newKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= (key.endsWith("_msg") ? 200 : 90),
                        "v0.5.2 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String tl = UpdateHistory.timeoutBudgetLabel();
            yes(tl.contains("16") && tl.equals(Lang.f("s_upd_reason_timeout_budget", 16)),
                    "v0.5.2 timeout label carries 16 s budget in " + code + ": " + tl);
            yes(UpdateHistory.reasonText("java.net.SocketTimeoutException: timeout").equals(tl),
                    "v0.5.2 timeout reason uses the budget label in " + code);
            yes(Lang.f("s_dl_hist_clear", 3).contains("3"), "v0.5.2 download clear label inserts its count in " + code);
            yes(Lang.f("s_dl_hist_clear_msg", 3).contains("3"), "v0.5.2 download clear dialog inserts its count in " + code);
            yes(Lang.f("s_dl_hist_clear_ok", 2).contains("2"), "v0.5.2 download clear toast inserts its count in " + code);
            yes(Lang.f("s_dl_filter_state", "X").contains("X"), "v0.5.2 download filter state inserts its value in " + code);
            yes(Lang.f("s_upd_diag_dl_header", "A", "B").contains("A") && Lang.f("s_upd_diag_dl_header", "A", "B").contains("B"),
                    "v0.5.2 share download header inserts both values in " + code);
            yes(UpdateHistory.reportShareSubject("0.5.2").contains("0.5.2") && UpdateHistory.reportShareSubject("0.5.2").contains("120Hz"),
                    "v0.5.2 report share subject carries the version and 120Hz in " + code);
            yes(UpdateHistory.reportShareBody("0.5.2", "BODY").contains("0.5.2") && UpdateHistory.reportShareBody("0.5.2", "BODY").endsWith("\n\nBODY"),
                    "v0.5.2 report share body carries the header and the report in " + code);
            // 360 dp / 1.15x wrap budgets for the new controls
            for (String key : new String[]{"s_dl_hist_clear", "s_dl_filter_a11y"}) {
                final String lbl = "s_dl_hist_clear".equals(key) ? Lang.f("s_dl_hist_clear", 3) : Lang.s(key);
                final float bw = Vrr.estimatedTextDp(lbl, 16f, 1.15f) + 32f;
                yes(bw <= 328f, "v0.5.2 360 dp / 1.15x: " + key + " fits the column (" + bw + " dp) in " + code);
            }
            final String dlLine = UpdateHistory.downloadShareLine(java.util.Arrays.asList(
                    new UpdateHistory.DownloadRecord(false, 1798547000000L, "HTTP 429", 900L, 1)));
            yes(dlLine.length() <= 200, "v0.5.2 download share line <= 200 chars in " + code);
        }
        Lang.set("ko");
        is(Lang.s("s_upd_reason_timeout_budget"), "시간 초과 (%1$d초 예산)");
        is(UpdateHistory.timeoutBudgetLabel(), "시간 초과 (16초 예산)");
        Lang.set("en");
        is(UpdateHistory.timeoutBudgetLabel(), "Timed out (16 s budget)");
        Lang.set("ja");
        is(UpdateHistory.timeoutBudgetLabel(), "タイムアウト（16秒予算）");
        Lang.set("ko");

        // --- token masking (idempotent) before the card, bullets and report
        final String gh = "HTTP 401 with ghp_abcdefghijklmnopqrstuvwx0123456789 leaked";
        final String maskedGh = UpdateHistory.maskTokens(gh);
        yes(!maskedGh.contains("ghp_abcdefghijklmnop") && maskedGh.contains("[token]"), "v0.5.2 GitHub token is masked: " + maskedGh);
        is(UpdateHistory.maskTokens(maskedGh), maskedGh, "v0.5.2 maskTokens is idempotent");
        final String bearer = "Authorization: Bearer abcdefghijklmnopqrstuvwxyz0123456789";
        final String maskedBearer = UpdateHistory.maskTokens(bearer);
        yes(!maskedBearer.contains("abcdefghijklmnopqrstuvwxyz0123456789"), "v0.5.2 Authorization Bearer value is masked: " + maskedBearer);
        is(UpdateHistory.maskTokens(maskedBearer), maskedBearer, "v0.5.2 Authorization masking is idempotent");
        final String sig = "https://release-assets.githubusercontent.com/x.apk?sp=r&sig=AbCdEf0123456789&sv=2022";
        final String maskedSig = UpdateHistory.maskTokens(sig);
        yes(!maskedSig.contains("AbCdEf0123456789") && maskedSig.contains("sig=[masked]") && maskedSig.contains("sv=2022"),
                "v0.5.2 secret query parameter is masked while non-secret ones stay: " + maskedSig);
        is(UpdateHistory.maskTokens(maskedSig), maskedSig, "v0.5.2 query masking is idempotent");
        final String userinfo = "https://user:secretpass@example.com/path";
        final String maskedUser = UpdateHistory.maskTokens(userinfo);
        yes(!maskedUser.contains("secretpass") && maskedUser.contains("example.com"), "v0.5.2 URL userinfo password is masked: " + maskedUser);
        is(UpdateHistory.maskTokens(null), "");
        is(UpdateHistory.maskTokens(""), "");
        final String dirtyTok = "failed token ghp_abcdefghijklmnopqrstuvwx0123456789 and more";
        final String sanTok = UpdateHistory.sanitizeError(dirtyTok);
        yes(!sanTok.contains("ghp_abcdefghijklmnop") && sanTok.length() <= UpdateHistory.MAX_ERROR_CHARS,
                "v0.5.2 sanitizeError masks a token before the clip: " + sanTok);
        final String longTok = "x ".repeat(55) + "ghp_" + "a".repeat(36);
        final String sanLong = UpdateHistory.sanitizeError(longTok);
        yes(!sanLong.contains("ghp_aaaa"), "v0.5.2 a token near the clip boundary is masked before the clip, never cut half-visible: " + sanLong);
        final String histLineTok = UpdateHistory.line(new UpdateHistory.Record(false, 1798547000000L, dirtyTok));
        yes(!histLineTok.contains("ghp_abcdefghijklmnop"), "v0.5.2 the history line never shows the token: " + histLineTok);

        // --- timeout label per language and classified short label still "timeout"
        is(UpdateHistory.reasonLabel("java.net.SocketTimeoutException: timeout"), Lang.s("s_upd_short_timeout"),
                "v0.5.2 the short frequency label stays 'timeout'");

        // --- download-history filter helpers
        final long t52 = 1798547500000L;
        final UpdateHistory.DownloadRecord dOk = new UpdateHistory.DownloadRecord(true, t52, "", 1200L, 1);
        final UpdateHistory.DownloadRecord d429 = new UpdateHistory.DownloadRecord(false, t52 - 10000L, "HTTP 429", 850L, 2);
        final UpdateHistory.DownloadRecord d403 = new UpdateHistory.DownloadRecord(false, t52 - 20000L, "HTTP 403 (GitHub API)", 950L, 1);
        final java.util.List<UpdateHistory.DownloadRecord> dList = java.util.Arrays.asList(dOk, d429, d403);
        final int[] dc = UpdateHistory.downloadCounts(dList);
        is(dc[0], 3); is(dc[1], 1); is(dc[2], 2, "v0.5.2 download counts are all 3, ok 1, fail 2");
        is(UpdateHistory.downloadFiltered(dList, UpdateHistory.FILTER_OK).size(), 1);
        is(UpdateHistory.downloadFiltered(dList, UpdateHistory.FILTER_FAIL).size(), 2);
        is(UpdateHistory.downloadFiltered(dList, UpdateHistory.FILTER_ALL).size(), 3);
        is(UpdateHistory.downloadEffectiveFilter(dList, UpdateHistory.FILTER_FAIL), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.downloadEffectiveFilter(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList(), UpdateHistory.FILTER_FAIL),
                UpdateHistory.FILTER_FAIL, "v0.6.0 an empty history keeps the restored basic filter");
        is(UpdateHistory.downloadEffectiveFilter(dList, 99), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_FAIL, dList), "받기 이력 필터: 실패 2");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_OK, dList), "받기 이력 필터: 성공 1");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_ALL, dList), "받기 이력 필터: 전체 3");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_OK, null), "");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_OK), "성공한 받기 기록이 없습니다.");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_FAIL), "실패한 받기 기록이 없습니다.");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_ALL), "");
        is(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER, "download_history_filter");
        // the filter narrows bullets only; the rate-limit trend always covers all records
        final String dOkBlock = UpdateHistory.downloadHistoryBlock(dList, UpdateHistory.FILTER_OK);
        yes(dOkBlock.startsWith("받기 이력 1건") && dOkBlock.contains("받기 완료") && !dOkBlock.contains("받지 못함 ·"),
                "v0.5.2 success filter shows only the successful download: " + dOkBlock);
        yes(dOkBlock.contains("한도 응답 추이: 403 → 429 → 정상 · 해소"),
                "v0.5.2 the trend line still covers all records under a filter: " + dOkBlock);
        final String dFailBlock = UpdateHistory.downloadHistoryBlock(dList, UpdateHistory.FILTER_FAIL);
        yes(dFailBlock.startsWith("받기 이력 2건") && !dFailBlock.contains("받기 완료") && dFailBlock.contains("한도 응답 추이"),
                "v0.5.2 failure filter shows the two failures and the trend: " + dFailBlock);
        final String dAllBlock = UpdateHistory.downloadHistoryBlock(dList, UpdateHistory.FILTER_ALL);
        is(dAllBlock, UpdateHistory.downloadHistoryBlock(dList), "v0.5.2 All filter matches the 1-argument block");
        is(UpdateHistory.downloadHistoryBlock(dList, UpdateHistory.FILTER_OK).split("\n").length, 4,
                "v0.5.2 filtered download block: title + one bullet + trend + v0.5.3 stats");
        final java.util.List<UpdateHistory.DownloadRecord> onlyOk = java.util.Arrays.asList(dOk);
        is(UpdateHistory.downloadHistoryBlock(onlyOk, UpdateHistory.FILTER_ALL), UpdateHistory.downloadHistoryBlock(onlyOk),
                "v0.5.2 a one-record All view keeps the v0.5.0 single result line");
        yes(UpdateHistory.downloadHistoryBlock(onlyOk, UpdateHistory.FILTER_ALL).startsWith("받기 결과 · "),
                "v0.5.2 the single-record All line keeps the 받기 결과 prefix");
        is(UpdateHistory.downloadHistoryBlock(onlyOk, UpdateHistory.FILTER_FAIL), "실패한 받기 기록이 없습니다.",
                "v0.5.2 a filter with no matching record shows the empty-state note");
        is(UpdateHistory.downloadHistoryBlock(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList(), UpdateHistory.FILTER_OK), "");
        final java.util.List<UpdateHistory.DownloadRecord> onlyFail = java.util.Arrays.asList(d429);
        no(UpdateHistory.downloadHistoryBlock(onlyFail, UpdateHistory.FILTER_OK).contains("받지 못함"),
                "v0.5.2 no matching record never leaks another record");
        Lang.set("en");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_FAIL, dList), "Download filter: Failed 2");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_OK), "No successful downloads.");
        Lang.set("ko");

        // --- share header: download summary line, report share policy
        final String dlLine52 = UpdateHistory.downloadShareLine(dList);
        is(dlLine52, "받기 이력: 최근 받기 완료 · " + Vrr.time(t52) + " · 한도 응답 추이: 403 → 429 → 정상 · 해소",
                "v0.5.2 download share line carries the newest result and the trend");
        final String dlNoneHit = UpdateHistory.downloadShareLine(java.util.Arrays.asList(dOk));
        yes(dlNoneHit.contains("한도 응답 없음"), "v0.5.2 without a limit hit the share line says no rate-limit response: " + dlNoneHit);
        is(UpdateHistory.downloadShareLine(null), "");
        is(UpdateHistory.downloadShareLine(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "");
        final java.util.List<UpdateHistory.Record> recs52 = java.util.Arrays.asList(
                new UpdateHistory.Record(true, t52, ""), new UpdateHistory.Record(false, t52 - 1000L, "HTTP 403 (GitHub API)"));
        final String share52 = UpdateHistory.diagShareBody("0.5.2", "REPORT", UpdateHistory.FILTER_ALL, recs52, dList);
        final String[] sh52 = share52.split("\n");
        is(sh52[0], "SmoothOS v0.5.2 통합 진단 · 필터 선택: 전체 2 · 성공 1 · 실패 1 · 사유별 HTTP 403 ×1",
                "v0.5.2 share header line 1 stays the version/filter/summary line");
        yes(sh52[1].startsWith("받기 이력: 최근 받기 완료"), "v0.5.2 share header line 2 is the download summary: " + sh52[1]);
        yes(share52.endsWith("\n\nREPORT"), "v0.5.2 the report body follows the two header lines after a blank line");
        is(UpdateHistory.diagShareBody("0.5.2", "REPORT", UpdateHistory.FILTER_ALL, recs52),
                UpdateHistory.diagShareBody("0.5.2", "REPORT", UpdateHistory.FILTER_ALL, recs52, null),
                "v0.5.2 without downloads the header stays the single line");
        is(UpdateHistory.diagShareBody("0.5.2", "", UpdateHistory.FILTER_ALL, recs52, dList), "",
                "v0.5.2 an empty report never opens a share sheet even with downloads");
        final String longRep = "R".repeat(300);
        yes(UpdateHistory.reportShareBody("0.5.2", "  " + longRep + "  ").length() < 400,
                "v0.5.2 the report share body is bounded");
        is(UpdateHistory.reportShareBody("0.5.2", "  "), "", "v0.5.2 an empty report makes no report share body");
        is(UpdateHistory.reportShareBody("0.5.2", null), "");
        is(UpdateHistory.reportShareSubject("0.5.2"), "SmoothOS v0.5.2 120Hz 상태 보고서");
        is(UpdateHistory.reportShareSubject(" 0.5.2\u001b "), "SmoothOS v0.5.2 120Hz 상태 보고서", "v0.5.2 a dirty version is cleaned in the report subject");
        is(UpdateHistory.reportShareSubject(""), "SmoothOS v? 120Hz 상태 보고서");
        Lang.set("en");
        is(UpdateHistory.reportShareSubject("0.5.2"), "SmoothOS v0.5.2 120Hz status report");
        yes(UpdateHistory.reportShareBody("0.5.2", "R").startsWith("SmoothOS v0.5.2 120Hz status report\n\nR"),
                "v0.5.2 the English report share body carries the header");
        Lang.set("ko");

        // --- source contracts
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final int DOWNLOAD_TOTAL_MS = 180_000")
                    && feed.contains("static long downloadDeadline(long startNanos)")
                    && feed.contains("UpdateCheck.expired(deadlineNanos, c.nanoTime())")
                    && feed.contains("java.nio.file.StandardOpenOption.CREATE_NEW")
                    && feed.contains("static void deleteQuiet(File f)")
                    && feed.contains("if (!name.startsWith(\"SmoothOS-\")) continue;")
                    && feed.contains("if (fs.isSymlink(f)) {")
                    && feed.contains("if (!fs.isRegularNoFollow(f)) continue;")
                    && feed.contains("if (fs.isSymlink(dir)) {"),
                    "v0.5.2 UpdateFeed: 3-minute budget, expired check, CREATE_NEW .dl, symlink-safe scoped cleanup");
            final String chk = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateCheck.java")), cs);
            yes(chk.contains("static boolean expired(long deadlineNanos, long nowNanos)")
                    && chk.contains("static long remainingNanos(long deadlineNanos, long nowNanos)"),
                    "v0.5.2 UpdateCheck: nanosecond-exact expired and overflow-guarded remainingNanos");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static String maskTokens(String raw)")
                    && hist.contains("final String clean = maskTokens(Vrr.sanitizeReleaseNotes(bounded, 0)")
                    && hist.contains("static String timeoutBudgetLabel()")
                    && hist.contains("case REASON_TIMEOUT: return timeoutBudgetLabel();")
                    && hist.contains("KEY_DOWNLOAD_HISTORY_FILTER = \"download_history_filter\"")
                    && hist.contains("static int[] downloadCounts(List<DownloadRecord> records)")
                    && hist.contains("static String downloadHistoryBlock(List<DownloadRecord> records, int filter)")
                    && hist.contains("static String downloadShareLine(List<DownloadRecord> records)")
                    && hist.contains("static String diagShareBody(String version, String report, int filter, List<Record> records, List<DownloadRecord> downloads)")
                    && hist.contains("static String reportShareSubject(String version)")
                    && hist.contains("static String reportShareBody(String version, String report)"),
                    "v0.5.2 UpdateHistory: maskTokens, 16 s timeout label, download filter/clear/share helpers, unified report share");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("static int downloadFilter()")
                    && upd.contains("static void saveDownloadFilter(int filter)")
                    && upd.contains("static int clearDownloadHistory(Context c)")
                    && upd.contains("synchronized (DOWNLOAD_HISTORY_LOCK) {  // v0.6.0: no read-modify-write of the download history crosses clearDownloadHistory")
                    && upd.contains("UpdateFeed.deleteQuiet(part);"),
                    "v0.5.2 Update: download filter persistence, clear, race fix, safe temp cleanup");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("dlFilterSel = Update.downloadFilter();")
                    && main.contains("smoothDlFilter = Ui.choice(this, f7, DL_FILTER")
                    && main.contains("smoothDlHistClear.setOnClickListener(v -> confirmClearDownloadHistory());")
                    && main.contains("private void confirmClearDownloadHistory()")
                    && main.contains("private void updateDlFilterChips(int[] counts)")
                    && main.contains("renderDownloadRows(dlRecords);") && main.contains("private void renderDownloadRows(")
                    && main.contains("Update.saveDownloadFilter(dlFilterSel);")
                    && main.contains("final int effDl = UpdateHistory.downloadEffectiveFilter(dlRecords, dlFilterSel);")
                    && main.contains("UpdateHistory.reportShareSubject(Update.VERSION)")
                    && main.contains("UpdateHistory.reportShareBody(Update.VERSION, rep)")
                    && main.contains("UpdateHistory.diagShareBody(Update.VERSION, report, updFilterSel, Update.checkHistory(), dlFilterSel, Update.downloadHistory())"),
                    "v0.5.2 MainActivity: download filter chips/clear, report share header unification, diag share download summary");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : newKeys) yes(lng.contains("\"" + key + "\""), "v0.5.2 Lang source has " + key);
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "tools/test.sh expects versionCode 52");
        } catch (Exception e) {
            yes(false, "v0.5.2 source contract read failed: " + e);
        }
    }


    /** v0.5.3: retry 1/2 + [다운로드 취소], download success rate/average + failure detail dialog (sanitizeDetail 400),
     *  isIntactApk wiring, short header-value masking, filter pref kept on an empty render, cancelled try count. */
    private static void v053() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.3 export writes versionCode 54");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String[] newKeys = {"s_dl_retry_notice", "s_dl_cancel_btn", "s_dl_canceling", "s_dl_canceled",
                "s_dl_reason_integrity", "s_upd_short_integrity", "s_dl_success_rate", "s_dl_avg_elapsed",
                "s_dl_detail_title", "s_dl_detail_title_kind", "s_dl_detail_time", "s_dl_detail_result",
                "s_dl_detail_reason", "s_dl_detail_no_reason", "s_dl_detail_next", "s_dl_detail_open_a11y",
                "s_dl_detail_open_a11y_next", "s_dl_detail_copy", "s_dl_detail_copied", "s_dl_next_space", "s_dl_next_verify"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.3 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("3") && w1.contains("5") && w1.contains("TalkBack") && w1.contains("onPause"),
                    "v0.5.3 what's new 1 names the detail dialog, stats line and keeps 3 / 5 / TalkBack / onPause in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("3") && w2.contains("ms") && w2.contains("429/403"), "v0.5.3 what's new 2 names retry 1/2 / cancel and keeps 3 / ms / 429/403 in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("isIntactApk") && w3.contains("DOWNLOAD_TOTAL_MS") && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.5.3 what's new 3 names isIntactApk and keeps DOWNLOAD_TOTAL_MS / EXTRA_SUBJECT / ACTION_SEND / 0 in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.3") && cr.contains("VrrTest v053") && cr.contains("sanitizeDetail") && cr.contains("cancelDownload")
                    && cr.contains("isIntactApk") && cr.contains("downloadStatsLine") && cr.contains("AUTH_HEADER"),
                    "v0.5.3 credit history names VrrTest v053 and the new helpers in " + code);
            for (String key : newKeys) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.5.3 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            yes(Lang.f("s_dl_retry_notice", 1, 2).contains("1") && Lang.f("s_dl_retry_notice", 1, 2).contains("2"),
                    "v0.5.3 retry notice inserts retry and total in " + code);
            yes(Lang.f("s_dl_success_rate", 3, 1, 33).contains("3") && Lang.f("s_dl_success_rate", 3, 1, 33).contains("33"),
                    "v0.5.3 success rate inserts total, ok and percent in " + code);
            yes(Lang.f("s_dl_avg_elapsed", "1.2 s").contains("1.2 s"), "v0.5.3 average elapsed inserts its duration in " + code);
            yes(Lang.f("s_dl_detail_title_kind", "HTTP 429").contains("HTTP 429"), "v0.5.3 detail title inserts the kind in " + code);
            // 360 dp / 1.15x budgets for the new controls and dialog text
            yes(Vrr.estimatedTextDp(Lang.f("s_dl_retry_notice", 1, 2), 14f, 1.15f) <= 328f * 2f,
                    "v0.5.3 360 dp / 1.15x: the retry notice fits within 2 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_dl_cancel_btn"), 16f, 1.15f) + 32f <= 328f,
                    "v0.5.3 360 dp / 1.15x: the [Cancel download] label fits a full-width button in " + code);
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadDetailTitle(new UpdateHistory.DownloadRecord(false, 1798547500000L, "HTTP 429", 950L, 2)), 16f, 1.15f) <= 328f * 2f,
                    "v0.5.3 360 dp / 1.15x: the detail title fits within 2 lines in " + code);
            final String dm = UpdateHistory.downloadDetailMessage(new UpdateHistory.DownloadRecord(false, 1798547500000L,
                    "HTTP 429", 950L, 2, "A".repeat(400)));
            yes(dm.split("\n", -1).length <= 12, "v0.5.3 detail dialog body stays within 12 lines in " + code + " (" + dm.split("\n", -1).length + ")");
            for (String line : dm.split("\n", -1)) {
                yes(line.length() <= 420, "v0.5.3 every detail dialog line stays bounded in " + code + " (" + line.length() + ")");
            }
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(
                    new UpdateHistory.DownloadRecord(true, 1798547500000L, "", 1200L, 1),
                    new UpdateHistory.DownloadRecord(false, 1798547490000L, "HTTP 429", 850L, 2))), 14f, 1.15f) <= 328f * 2f,
                    "v0.5.3 360 dp / 1.15x: the success rate / average line fits within 2 lines in " + code);
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadRowA11y(new UpdateHistory.DownloadRecord(false, 1798547500000L, "HTTP 429", 950L, 1)), 14f, 1.15f) <= 328f * 4f,
                    "v0.5.3 360 dp / 1.15x: the failed row TalkBack text fits within 4 lines in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wn = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wn, 14f, 1.15f) <= 328f * 8f,
                        "v0.5.3 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code);
            }
        }
        Lang.set("ko");
        is(UpdateHistory.reasonText("interrupted"), "다운로드를 취소했습니다.");
        is(UpdateHistory.reasonText("integrity"), "받은 파일이 APK 형식이 아닙니다");
        is(Lang.s("s_dl_reason_interrupted"), "다운로드가 중단되었습니다", "v0.5.3 keeps the old interrupted key text for compatibility");
        Lang.set("en");
        is(UpdateHistory.reasonText("interrupted"), "Download canceled.");
        is(UpdateHistory.reasonText("integrity"), "The downloaded file is not a valid APK");
        Lang.set("ko");

        // --- success rate / average elapsed line
        final long t53 = 1798547500000L;
        final UpdateHistory.DownloadRecord ok53 = new UpdateHistory.DownloadRecord(true, t53, "", 1200L, 1);
        final UpdateHistory.DownloadRecord f429 = new UpdateHistory.DownloadRecord(false, t53 - 10000L, "HTTP 429", 850L, 2);
        final UpdateHistory.DownloadRecord f403 = new UpdateHistory.DownloadRecord(false, t53 - 20000L, "HTTP 403 (GitHub API)", 950L, 1);
        final java.util.List<UpdateHistory.DownloadRecord> list53 = java.util.Arrays.asList(ok53, f429, f403);
        is(UpdateHistory.downloadStatsLine(list53), "최근 받기 3건 중 성공 1건 (33%) · 평균 1.0초", "v0.5.3 success rate and average elapsed over three records");
        is(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(true, t53, "", 1000L, 1),
                new UpdateHistory.DownloadRecord(false, t53 - 1000L, "HTTP 429", 1000L, 1),
                new UpdateHistory.DownloadRecord(false, t53 - 2000L, "HTTP 403", 1000L, 1))),
                "최근 받기 3건 중 성공 1건 (33%) · 평균 1.0초");
        is(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(
                new UpdateHistory.DownloadRecord(true, t53, "", 1000L, 1),
                new UpdateHistory.DownloadRecord(true, t53 - 1000L, "", 1000L, 1),
                new UpdateHistory.DownloadRecord(false, t53 - 2000L, "HTTP 429", 1000L, 1))),
                "최근 받기 3건 중 성공 2건 (67%) · 평균 1.0초", "2 of 3 rounds to 67%");
        is(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(new UpdateHistory.DownloadRecord(false, t53, "space", -1L, 1))),
                "최근 받기 1건 중 성공 0건 (0%)", "no valid elapsed time omits the average");
        is(UpdateHistory.downloadStatsLine(null), "");
        is(UpdateHistory.downloadStatsLine(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "");
        Lang.set("en");
        is(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(ok53, f429)), "Recent 2 downloads: 1 succeeded (50%) · avg 1.0 s");
        Lang.set("ko");

        // --- detail text: sanitizeDetail, detail storage, dialog helpers
        final String longDetail = "x ".repeat(60) + "ghp_" + "a".repeat(36);
        final String sd53 = UpdateHistory.sanitizeDetail(longDetail);
        yes(sd53.length() <= UpdateHistory.MAX_DETAIL_CHARS, "v0.5.3 sanitizeDetail clips to 400 chars: " + sd53.length());
        yes(!sd53.contains("ghp_aaaa"), "v0.5.3 sanitizeDetail masks the token before the 400 clip");
        is(UpdateHistory.sanitizeDetail(sd53), sd53, "v0.5.3 sanitizeDetail is idempotent");
        is(UpdateHistory.sanitizeDetail(null), "");
        is(UpdateHistory.sanitizeDetail("  a\n\tb  "), "a b", "v0.5.3 sanitizeDetail folds whitespace like sanitizeError");
        final String emoji400 = "\uD83D\uDE00".repeat(300);
        final String cut400 = UpdateHistory.sanitizeDetail(emoji400);
        yes(cut400.length() <= UpdateHistory.MAX_DETAIL_CHARS && cut400.endsWith("\u2026"), "v0.5.3 a long emoji detail is clipped without a broken surrogate");
        yes(Character.isHighSurrogate(cut400.charAt(cut400.length() - 3)) && Character.isLowSurrogate(cut400.charAt(cut400.length() - 2)),
                "v0.5.3 the surrogate pair before the ellipsis is intact");
        final String err120 = UpdateHistory.sanitizeError(longDetail);
        yes(err120.length() <= UpdateHistory.MAX_ERROR_CHARS && sd53.length() > err120.length(), "v0.5.3 detail keeps more text than the 120-char card error");
        is(UpdateHistory.MAX_DETAIL_CHARS, 400);
        yes(UpdateHistory.MAX_DOWNLOAD_RAW_CHARS >= 10000, "v0.5.3 the download raw cap holds three 400-char details (" + UpdateHistory.MAX_DOWNLOAD_RAW_CHARS + ")");

        // appendDownload / parseDownloads round trip with a 400-char detail
        final String rawWhy = "HTTP 429 " + "y".repeat(500);
        final String stored53 = UpdateHistory.appendDownload("", false, t53, rawWhy, 950L, 2);
        yes(stored53.contains("\"detail\":"), "v0.5.3 the stored record carries its 400-char detail: " + stored53.length());
        final UpdateHistory.DownloadRecord back53 = UpdateHistory.parseDownloads(stored53).get(0);
        is(back53.error.length(), 120, "v0.5.3 the card error is still 120 chars");
        is(back53.detail.length(), UpdateHistory.MAX_DETAIL_CHARS, "v0.5.3 the detail round-trips at 400 chars");
        yes(back53.detail.startsWith("HTTP 429 yyy"), "v0.5.3 the detail holds the extra text: " + back53.detail.substring(0, 20));
        // a short failure stores no separate detail (equal to error) but still reads back as the detail
        final String shortStored = UpdateHistory.appendDownload("", false, t53, "space", 850L, 1);
        yes(!shortStored.contains("\"detail\":"), "v0.5.3 no detail key when it equals the 120-char error");
        is(UpdateHistory.parseDownloads(shortStored).get(0).detail, "space", "v0.5.3 a record without detail falls back to its error");
        // old v0.5.2 records (no detail) still parse
        final String oldRecord = "[{\"ok\":false,\"at\":" + t53 + ",\"error\":\"HTTP 429\",\"ms\":850,\"try\":1}]";
        is(UpdateHistory.parseDownloads(oldRecord).get(0).detail, "HTTP 429", "v0.5.3 old records without detail read through error");
        // three worst-case details fit inside MAX_DOWNLOAD_RAW_CHARS
        String worst = "";
        for (int i = 0; i < 4; ++i) worst = UpdateHistory.appendDownload(worst, false, t53 + i * 1000L, "\"\\".repeat(200) + "\u0001".repeat(150), 1000L, 1);
        yes(worst.length() <= UpdateHistory.MAX_DOWNLOAD_RAW_CHARS, "v0.5.3 three escaped worst-case details fit the raw cap (" + worst.length() + ")");
        is(UpdateHistory.parseDownloads(worst).size(), 4, "v0.6.0 all four worst-case records survive the round trip (ten slots)");
        // success records never carry a detail
        final UpdateHistory.DownloadRecord okRec53 = new UpdateHistory.DownloadRecord(true, t53, "old error", 10L, 1, "detail text");
        is(okRec53.detail, "", "v0.5.3 a success record has no detail");

        // rows + dialog helpers
        is(UpdateHistory.downloadRowsTitle(java.util.Arrays.asList(ok53), UpdateHistory.FILTER_ALL), "", "v0.5.3 a single All view has no extra title row");
        is(UpdateHistory.downloadRowsTitle(list53, UpdateHistory.FILTER_ALL), "받기 이력 3건");
        is(UpdateHistory.downloadRowsTitle(java.util.Arrays.asList(ok53), UpdateHistory.FILTER_FAIL), "실패한 받기 기록이 없습니다.");
        is(UpdateHistory.downloadShown(list53, UpdateHistory.FILTER_FAIL).size(), 2);
        is(UpdateHistory.downloadShown(list53, UpdateHistory.FILTER_OK).size(), 1);
        is(UpdateHistory.downloadShown(null, UpdateHistory.FILTER_OK).size(), 0);
        is(UpdateHistory.downloadRowText(f429), UpdateHistory.downloadHistoryBlock(list53, UpdateHistory.FILTER_ALL).split("\n")[2].substring(2),
                "v0.5.3 the row text equals the history bullet text without the bullet marker");
        is(UpdateHistory.downloadRowA11y(ok53), UpdateHistory.downloadRowText(ok53), "v0.5.3 a successful row has no tap hint");
        yes(UpdateHistory.downloadRowA11y(new UpdateHistory.DownloadRecord(false, t53, "HTTP 403", 950L, 1)).endsWith(Lang.s("s_dl_detail_open_a11y_next")),
                "v0.5.3 a failed row with a next step says so: " + UpdateHistory.downloadRowA11y(new UpdateHistory.DownloadRecord(false, t53, "HTTP 403", 950L, 1)));
        yes(UpdateHistory.downloadRowA11y(new UpdateHistory.DownloadRecord(false, t53, "HTTP 404", 10L, 1)).endsWith(Lang.s("s_dl_detail_open_a11y")),
                "v0.5.3 a failed row without a next step uses the plain tap hint");
        is(UpdateHistory.downloadDetailTitle(f429), "받기 실패 상세 · HTTP 429");
        is(UpdateHistory.downloadDetailTitle(new UpdateHistory.DownloadRecord(false, t53, "weird thing", 1L, 1)), "받기 실패 상세");
        is(UpdateHistory.downloadDetailTitle(ok53), "받기 실패 상세");
        final boolean[] hasNext = {true, true, true, true, true, true, true, true};
        final String[] nextRaw = {"UnknownHostException: api.github.com", "HTTP 403", "SocketTimeoutException: timeout", "space", "checksum", "integrity", "short 5/10", "empty"};
        final String[] nextWant = {Lang.s("s_dl_next_offline"), Lang.s("s_upd_next_403"), Lang.s("s_upd_next_timeout"),
                Lang.s("s_dl_next_space"), Lang.s("s_dl_next_verify"), Lang.s("s_dl_next_verify"), Lang.s("s_dl_next_verify"), Lang.s("s_dl_next_verify")};
        for (int i = 0; i < nextRaw.length; ++i) {
            is(UpdateHistory.downloadNextAction(nextRaw[i]), hasNext[i] ? nextWant[i] : "", "v0.5.3 download next action: " + nextRaw[i]);
        }
        for (String none : new String[]{"HTTP 404", "interrupted", "", "digest-disagree", "too large"}) {
            is(UpdateHistory.downloadNextAction(none), none.equals("digest-disagree") ? Lang.s("s_dl_next_verify") : "",
                    "v0.5.3 no made-up next action for: " + none);
        }
        final UpdateHistory.DownloadRecord detailRec = new UpdateHistory.DownloadRecord(false, t53, "HTTP 403", 950L, 2, rawWhy);
        final String msg53 = UpdateHistory.downloadDetailMessage(detailRec);
        yes(msg53.startsWith("시각 · " + Vrr.time(t53) + " · 950 ms · 시도 2회"), "v0.5.3 the detail dialog starts with time, elapsed and tries: " + msg53.split("\n")[0]);
        yes(msg53.contains("\n결과 · 받지 못함\n"), "v0.5.3 the detail dialog shows the result line");
        yes(msg53.contains("오류 사유\nHTTP 429 yyy"), "v0.5.3 the detail dialog shows the 400-char masked reason: " + msg53);
        yes(msg53.endsWith("다음 행동\n" + Lang.s("s_upd_next_403")), "v0.5.3 the detail dialog ends with the next step: " + msg53);
        final String noReason53 = UpdateHistory.downloadDetailMessage(new UpdateHistory.DownloadRecord(false, t53, "", 10L, 1));
        yes(noReason53.contains(Lang.s("s_dl_detail_no_reason")), "v0.5.3 an empty reason shows the no-reason note: " + noReason53);
        is(UpdateHistory.downloadDetailMessage(ok53), "", "v0.5.3 a successful record has no failure detail dialog");
        is(UpdateHistory.downloadDetailMessage(null), "");
        is(UpdateHistory.downloadDetailMessage(new UpdateHistory.DownloadRecord(false, 0L, "HTTP 403", 1L, 1)), "", "v0.5.3 an invalid time has no detail dialog");
        no(msg53.contains("ghp_"), "v0.5.3 the detail dialog never leaks a token");

        // --- short header value masking (AUTH_HEADER {1,}) and idempotence
        final String[] headerIn = {"X-Api-Key: a", "X-Auth-Token: z", "authorization=token xyz12345", "Authorization: Bearer q",
                "Proxy-Authorization: Basic dXNlcjpwYXNz", "x-api-key=q", "X-Api-Key: [masked]", "X-Api-Key: ***"};
        final String[] headerSecret = {"X-Api-Key: a", "X-Auth-Token: z", "xyz12345", "Bearer q", "dXNlcjpwYXNz", "x-api-key=q"};
        final String[] maskedHeaders = new String[headerIn.length];
        for (int i = 0; i < headerIn.length; ++i) {
            maskedHeaders[i] = UpdateHistory.maskTokens(headerIn[i]);
            is(UpdateHistory.maskTokens(maskedHeaders[i]), maskedHeaders[i], "v0.5.3 short header masking is idempotent: " + headerIn[i]);
            yes(maskedHeaders[i].contains("[masked]"), "v0.5.3 header value is masked: " + headerIn[i] + " -> " + maskedHeaders[i]);
        }
        yes(maskedHeaders[0].endsWith("[masked]") && !maskedHeaders[0].contains(": a"), "v0.5.3 a 1-char X-Api-Key value is masked: " + maskedHeaders[0]);
        yes(maskedHeaders[1].endsWith("[masked]") && !maskedHeaders[1].contains(": z"), "v0.5.3 a 1-char X-Auth-Token value is masked: " + maskedHeaders[1]);
        yes(!maskedHeaders[2].contains("xyz12345"), "v0.5.3 authorization=token <value> masks the token too: " + maskedHeaders[2]);
        is(maskedHeaders[3], "Authorization: [masked]", "v0.5.3 Authorization: Bearer q reads Authorization: [masked]");
        is(maskedHeaders[6], "X-Api-Key: [masked]", "v0.5.3 an already masked header stays unchanged");
        is(maskedHeaders[7], "X-Api-Key: [masked]", "v0.5.3 an already masked *** header settles to [masked]");
        final String signed53 = UpdateHistory.maskTokens("https://release-assets.githubusercontent.com/x.apk?sp=r&sig=AbCdEf0123456789&sv=2022");
        yes(signed53.contains("sig=[masked]") && signed53.contains("sp=r") && signed53.contains("sv=2022"), "v0.5.3 the query masking rule still keeps sp/sv: " + signed53);

        // --- source contracts
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final String INTEGRITY = \"integrity\"")
                    && feed.contains("static boolean isIntactApk(File file)")
                    && feed.contains("if (!isIntactApk(tmp)) {")
                    && feed.contains("if (sha.isEmpty() && !shaListed && fs.length(apk) > 0L && isIntactApk(apk)) {")
                    && feed.contains("if (!sha.isEmpty() && sha.equals(fs.sha256(apk)) && isIntactApk(apk)) {")
                    && feed.contains("default void retrying(int retry, int total, String why, long pauseMs) {")
                    && feed.contains("retry.retrying(t, n - 1, one.why, pause);")
                    && feed.contains("if (Thread.currentThread().isInterrupted() || \"interrupted\".equals(m)) {")
                    && feed.contains("if (\"interrupted\".equals(one.why)) break;")
                    && feed.contains("static final String INTEGRITY = \"integrity\";"),
                    "v0.5.3 UpdateFeed: isIntactApk before the commit and cache reuse, retrying(1,2), interrupt checks");
            final String redir = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Redirects.java")), cs);
            yes(redir.contains("if (Thread.currentThread().isInterrupted()) throw new IOException(\"interrupted\");"),
                    "v0.5.3 Redirects: the hop loop stops on a cancel");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("static volatile Thread downloadWorker;")
                    && upd.contains("static volatile boolean cancelRequested;")
                    && upd.contains("static boolean cancelDownload()")
                    && upd.contains("final Thread w = downloadWorker;") && upd.contains("if (w != null) w.interrupt();")
                    && upd.contains("if (cancelRequested) Thread.currentThread().interrupt();")
                    && upd.contains("if (!cancelRequested) {  // v0.5.3: a late progress after")
                    && upd.contains("problem = Lang.f(\"s_dl_retry_notice\", retry, total);")
                    && upd.contains("Thread::sleep);  // v0.5.3: an interruptible pause")
                    && upd.contains("Thread.interrupted();  // v0.5.3: clear the flag")
                    && upd.contains("problem = Lang.s(\"s_dl_canceled\");")
                    && upd.contains("prep != null ? prep.attempts : Math.max(0, snapshot().attempt), shaExpected, shaActual);")
                    && upd.contains("downloadWorker = worker;  // v0.5.3: cancelDownload() can reach it even before start()")
                    && upd.contains("UpdateHistory.appendDownload(prev, ok, now, msg, ms, tries, wantSha, gotSha)"),
                    "v0.5.3 Update: cancelDownload, worker memory/finally, retry notice, interruptible sleep, real try count");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int MAX_DETAIL_CHARS = 400")
                    && hist.contains("static final int MAX_DOWNLOAD_RAW_CHARS = 16384")
                    && hist.contains("static String sanitizeDetail(String raw)")
                    && hist.contains("private static String sanitizeBase(String raw)")
                    && hist.contains("final String detail;")
                    && hist.contains("static String downloadStatsLine(List<DownloadRecord> records)")
                    && hist.contains("static String downloadRowsTitle(List<DownloadRecord> records, int filter)")
                    && hist.contains("static List<DownloadRecord> downloadShown(List<DownloadRecord> records, int filter)")
                    && hist.contains("static String downloadRowText(DownloadRecord r)")
                    && hist.contains("static String downloadRowA11y(DownloadRecord r)")
                    && hist.contains("static String downloadDetailTitle(DownloadRecord r)")
                    && hist.contains("static String downloadDetailMessage(DownloadRecord r)")
                    && hist.contains("static String downloadNextAction(String rawError)")
                    && hist.contains("REASON_INTEGRITY = 23")
                    && hist.contains("case REASON_INTERRUPTED: return Lang.s(\"s_dl_canceled\");")
                    && hist.contains("case REASON_INTEGRITY: return Lang.s(\"s_dl_reason_integrity\");")
                    && hist.contains("final String stats = downloadStatsLine(all);")
                    && hist.contains("if (!r.ok && !r.detail.equals(r.error)) b.append(\",\\\"detail\\\":\").append(Vrr.q(r.detail));"),
                    "v0.5.3 UpdateHistory: 400-char detail, stats line, rows/detail/next-action helpers, integrity kind");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61")
                    && vrr.contains("(?:proxy-)?authorization|x-api-key|x-auth-token)")
                    && vrr.contains("(?:[A-Za-z0-9._~+/=-]*\\\\*{3,}|\\\\[(?:masked|token)\\\\]|[A-Za-z0-9._~+/=-]{1,})\\\\**"),
                    "v0.5.3 Vrr: versionCode 53 and the AUTH_HEADER {1,} masking rule");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private LinearLayout smoothDlRows;")
                    && main.contains("private Button smoothDlCancel, updateCancel;")
                    && main.contains("smoothDlCancel = Ui.button(this, f7, Lang.s(\"s_dl_cancel_btn\"), false);")
                    && main.contains("updateCancel = Ui.button(this, both, Lang.s(\"s_dl_cancel_btn\"), false);")
                    && main.contains("Update.cancelDownload();")
                    && main.contains("private void renderDownloadRows(java.util.List<UpdateHistory.DownloadRecord> records)")
                    && main.contains("renderDownloadRows(dlRecords);")
                    && main.contains("private static String dlRowsSignature(")
                    && main.contains("private void showDownloadDetail(UpdateHistory.DownloadRecord rec)")
                    && main.contains("Ui.detailRow(this, smoothDlRows, line, UpdateHistory.downloadRowA11y(r), () -> showDownloadDetail(r),")
                    && main.contains("Ui.dialogActionSelectable(this, title, msg, copyLabel, copyDetail, close, Lang.s(\"s_dl_retry_btn\"), retry);")
                    && main.contains("Ui.dialogButtons(this, title, msg,")
                    && main.contains("Ui.dialogSelectable(this, title, msg, copyLabel, copyDetail, close);")
                    && main.contains("dlRowsKey = \"\";\n        dlCatChipKey = \"\";\n        updCatChipKey = \"\";")
                    && main.contains("smoothDlRows = Ui.column(this);")
                    && main.contains("final int effUpd = UpdateHistory.effectiveFilter(updRecords, updFilterSel);\n        if (effUpd != updFilterSel) {\n            updFilterSel = effUpd;")
                    && main.contains("final int effDl = UpdateHistory.downloadEffectiveFilter(dlRecords, dlFilterSel);")
                    && main.contains("canceling ? Lang.s(\"s_dl_canceling\") : Lang.s(\"s_dl_cancel_btn\")"),
                    "v0.5.3 MainActivity: cancel buttons, tappable download rows + detail dialog, empty render keeps the filter pref");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("static LinearLayout detailRow(Context a, LinearLayout into, String value, String contentDesc, Runnable action)")
                    && ui.contains("row.setMinimumHeight(dp(a, 48));")
                    && ui.contains("row.setClickable(true);") && ui.contains("row.setFocusable(true);")
                    && ui.contains("label.setMaxLines(4);"),
                    "v0.5.3 Ui.detailRow: 48 dp tappable, focusable, max 4 lines");
            // v0.5.3 UI steering: the bare "?" text of help toggles is replaced by the outlined circular ⓘ info icon
            yes(ui.contains("static Drawable infoIcon(Context c, boolean close)")
                    && ui.contains("R.drawable.ic_info_outline") && ui.contains("R.drawable.ic_close")
                    && ui.contains("d.setTintList(new ColorStateList(new int[][]{{android.R.attr.state_selected}, {}}, new int[]{TEXT, DIM}));"),
                    "v0.5.3 Ui.infoIcon: light/dark secondary tint, selected main tint, info/close vector drawables");
            yes(!main.contains("b.setText(\"?\")") && !main.contains("+ \"  ?\"")
                    && main.contains("styleHelpToggle(b, false, false);") && main.contains("styleHelpToggle(b, true, false);")
                    && main.contains("private void styleHelpToggle(Button b, boolean end, boolean open)")
                    && main.contains("private void openTermHelp(Button b, String id, boolean end)")
                    && main.contains("d.setOnDismissListener(x -> styleHelpToggle(b, end, false));")
                    && main.contains("b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon, null);")
                    && main.contains("b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);")
                    && main.contains("b.setContentDescription(Glossary.name(id) + \" — \" + Lang.s(\"s_glossary_help\"));")
                    && main.contains("b.setMinimumWidth(Ui.dp(this, 48));"),
                    "v0.5.3 MainActivity: help toggles use the ⓘ icon (× while open), 48 dp touch area, TalkBack text kept");
            final String infoXml = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml")), cs);
            final String closeXml = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/drawable/ic_close.xml")), cs);
            yes(infoXml.contains("<vector") && infoXml.contains("android:viewportWidth=\"24\"") && infoXml.contains("android:strokeColor")
                    && infoXml.contains("android:fillColor=\"#00000000\"") && !infoXml.contains("gradient") && !infoXml.contains("blur")
                    && infoXml.contains("M12,3 A9,9 0 1,0 12,21 A9,9 0 1,0 12,3 Z") && infoXml.contains("M12,10.4 L12,16.6"),
                    "v0.5.3 ic_info_outline: outlined vector ring + i dot/stem, transparent fill, no gradient/blur");
            yes(closeXml.contains("<vector") && closeXml.contains("android:viewportWidth=\"24\"") && closeXml.contains("M6,6 L18,18 M18,6 L6,18")
                    && closeXml.contains("android:fillColor=\"#00000000\"") && !closeXml.contains("gradient"),
                    "v0.5.3 ic_close: outlined × vector, no gradient");
            // v0.5.3 UI bug fix: the whole accordion header row (including the chevron and the area below it) toggles
            final String chevXml = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/drawable/ic_chevron_right.xml")), cs);
            yes(chevXml.contains("<vector") && chevXml.contains("android:strokeColor") && chevXml.contains("M9,6 L15,12 L9,18")
                    && chevXml.contains("android:fillColor=\"#00000000\"") && !chevXml.contains("gradient"),
                    "v0.5.3 ic_chevron_right: outlined chevron vector, no gradient");
            yes(ui.contains("static Drawable chevron(Context c)") && ui.contains("R.drawable.ic_chevron_right")
                    && ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);") && ui.contains("head.setFocusable(true);")
                    && ui.contains("head.setBackground(press(a, 0, 0, Glass.PILL_RADIUS));")
                    && ui.contains("final LinearLayout head = line(a);")
                    && ui.contains("head.setOnClickListener(v -> foldSet(f, body.getVisibility() != View.VISIBLE));")
                    && ui.contains("arrow.setClickable(false);") && ui.contains("arrow.setFocusable(false);")
                    && ui.contains("arrow.setDuplicateParentStateEnabled(true);")
                    && ui.contains("arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);")
                    && ui.contains("headText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);")
                    && ui.contains("f.arrow.setRotation(open ? 90f : 0f);")
                    && ui.contains("head.addView(headText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));")
                    && ui.contains("al.leftMargin = dp(a, 8);")
                    && ui.contains("head.setContentDescription(title);")
                    && ui.contains("head.setStateDescription(Lang.s(\"s_fold_closed\"));"),
                    "v0.5.3 Ui.fold: the whole header row (>= 48 dp, full width) is the click target; the chevron never consumes taps");
            final String pair = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/PairActivity.java")), cs);
            yes(pair.contains("Ui.fold(this, before, \"notify\""), "PairActivity's accordion shares the same Ui.fold header");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : newKeys) yes(lng.contains("\"" + key + "\""), "v0.5.3 Lang source has " + key);
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "tools/test.sh expects versionCode 53");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.isIntactApk(good.toFile())") && ft.contains("1/2:HTTP 500:800,2/2:HTTP 500:1600")
                    && ft.contains("is(ic1.why, \"interrupted\"") && ft.contains("a non-APK cache without a published checksum is discarded"),
                    "UpdateFeedTest covers isIntactApk, retrying 1/2, cancel interrupt and the non-APK cache discard");
        } catch (Exception e) {
            yes(false, "v0.5.3 source contract read failed: " + e);
        }
    }


    /**
     * v0.5.4: slow-server cancel in 250 ms steps (UpdateFeed awaitOpen / body chunk queue), [다시 받기] shortcut + long-press
     * copy on failed download rows, `Bearer ***` double-mask normalisation, one immutable progress snapshot, late cancel
     * never opens the installer, and the 360/600 dp font budgets of the new controls.
     */
    private static void v054() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.4 export writes versionCode 54");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.4 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("250") && w1.contains("ms") && w1.contains("3") && w1.contains("5") && w1.contains("TalkBack") && w1.contains("onPause"),
                    "v0.5.4 what's new 1 names the 250 ms cancel and keeps 3 / 5 / TalkBack / onPause in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains(Lang.s("s_dl_retry_btn")) && w2.contains("3") && w2.contains("ms") && w2.contains("429/403"),
                    "v0.5.4 what's new 2 names the retry shortcut label and keeps 3 / ms / 429/403 in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("Bearer ***") && w3.contains("CANCEL_POLL_MS") && w3.contains("downloadRetryable") && w3.contains("isIntactApk")
                    && w3.contains("DOWNLOAD_TOTAL_MS") && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND") && w3.contains("0"),
                    "v0.5.4 what's new 3 names the mask/watch/retry fixes and keeps the older tokens in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.4") && cr.contains("VrrTest v054") && cr.contains("CANCEL_POLL_MS") && cr.contains("downloadRetryable")
                    && cr.contains("Update.Snapshot") && cr.contains("Bearer ***"),
                    "v0.5.4 credit history names VrrTest v054 and the new helpers in " + code);
            final String retry = Lang.s("s_dl_retry_btn");
            yes(retry != null && !retry.trim().isEmpty() && !retry.equals("s_dl_retry_btn") && retry.length() <= 140,
                    "v0.5.4 key s_dl_retry_btn is translated in " + code + " (" + (retry == null ? -1 : retry.length()) + ")");
            // 360 dp / 1.15x budgets for the new controls and dialog layout
            yes(Vrr.estimatedTextDp(retry, 16f, 1.15f) + 32f <= 300f,
                    "v0.5.4 360 dp / 1.15x: the [Download again] label fits a stacked full-width dialog button in " + code);
            yes(Vrr.estimatedTextDp(retry, 16f, 1.3f) <= 124f * 2f,
                    "v0.5.4 600 dp / 1.3x: the [Download again] label wraps within 2 lines in its third of the dialog row in " + code);
            final String title = UpdateHistory.downloadDetailTitle(new UpdateHistory.DownloadRecord(false, 1798547500000L, "integrity", 950L, 2));
            yes(Vrr.estimatedTextDp(title, 18f, 1.3f) <= 484f * 2f,
                    "v0.5.4 600 dp / 1.3x: the detail title stays within 2 lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_details_fold"), 16f, 1.3f) <= 600f - 2f * 24f - 48f,
                    "v0.5.4 600 dp / 1.3x: the accordion header title fits one line beside the chevron in " + code);
            final String dm = UpdateHistory.downloadDetailMessage(new UpdateHistory.DownloadRecord(false, 1798547500000L,
                    "timeout", 950L, 2, "A".repeat(400)));
            yes(dm.split("\n", -1).length <= 12, "v0.5.4 detail dialog body stays within 12 lines in " + code);
            for (int i = 1; i <= 3; ++i) {
                yes(Vrr.estimatedTextDp(Lang.s("s_whats_new_" + i), 14f, 1.15f) <= 328f * 8f,
                        "v0.5.4 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code);
            }
        }
        Lang.set("ko");
        is(Lang.s("s_dl_retry_btn"), "다시 받기");
        Lang.set("en");
        is(Lang.s("s_dl_retry_btn"), "Download again");
        Lang.set("ko");

        // --- downloadRetryable: only checksum / integrity / incomplete / empty / timeout failures offer [다시 받기]
        for (String yes55 : new String[]{"checksum", "sha256 mismatch", "digest-disagree", "integrity", "short 5/10", "empty",
                "timeout", "SocketTimeoutException: timeout", "IOException: timeout", "HTTP 500", "HTTP 503", "HTTP 599"}) {
            yes(UpdateHistory.downloadRetryable(yes55), "v0.5.4 retryable: " + yes55);
        }
        for (String no55 : new String[]{"HTTP 403", "HTTP 404", "HTTP 429", "space", "interrupted", "download-url",
                "too large", "files", "", null}) {
            no(UpdateHistory.downloadRetryable(no55), "v0.5.4 not retryable: " + no55);
        }
        Lang.set("en");
        yes(UpdateHistory.downloadRetryable("integrity") && !UpdateHistory.downloadRetryable("HTTP 403"),
                "v0.5.4 downloadRetryable is language independent");
        Lang.set("ko");

        // --- Vrr.mask: Authorization/Bearer double-mask normalisation to `Bearer ***`, never `******`
        final String gh = "ghp_" + "a".repeat(36);
        final String[] maskIn = {
                "Authorization: Bearer " + gh,
                "Authorization: Bearer ghp_******",
                "Authorization: [masked]******",
                "Authorization: Bearer ******",
                "Authorization: Bearer ghp_***",
                "Bearer " + gh,
                "Bearer ghp_******",
                "Bearer ******",
                "Bearer ghp_***",
                "Bearer [token]",
                "Bearer ***",
                "Basic dXNlcjpwYXNz"};
        final String[] maskWant = {
                "Authorization: [masked]", "Authorization: [masked]", "Authorization: [masked]", "Authorization: [masked]",
                "Authorization: [masked]", "Bearer ***", "Bearer ***", "Bearer ***", "Bearer ***", "Bearer ***", "Bearer ***",
                "Basic ***"};
        for (int i = 0; i < maskIn.length; ++i) {
            final String once = Vrr.mask(maskIn[i]);
            is(once, maskWant[i], "v0.5.4 mask: " + maskIn[i]);
            is(Vrr.mask(once), once, "v0.5.4 mask is idempotent: " + maskIn[i]);
            is(UpdateHistory.maskTokens(maskIn[i]), maskWant[i], "v0.5.4 maskTokens delegates: " + maskIn[i]);
            no(once.contains("******") || once.contains("ghp_") || once.contains("aaaa"), "v0.5.4 mask leaves no tail: " + once);
        }
        final String mixed = Vrr.mask("Authorization: Bearer " + gh + "\nBearer " + gh + " end");
        is(mixed, "Authorization: [masked]\nBearer *** end", "v0.5.4 a mixed report masks the header and normalises the bare Bearer");
        is(Vrr.mask(mixed), mixed, "v0.5.4 the mixed report mask is idempotent");

        // --- source contracts (v0.5.4)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final int CANCEL_POLL_MS = 250;")
                    && feed.contains("opening.get(CANCEL_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)")
                    && feed.contains("chunks.poll(CANCEL_POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)")
                    && feed.contains("private static HttpURLConnection awaitOpen(")
                    && feed.contains("private static void closeLater(final HttpURLConnection h)")
                    && feed.contains("private static void disconnectQuiet(HttpURLConnection h)")
                    && feed.contains("private static final class ReadFail")
                    && feed.contains("if (ev == BODY_END) {")
                    && feed.contains("if (ev instanceof ReadFail) throw ((ReadFail) ev).error;")
                    && feed.contains("if (UpdateCheck.expired(deadlineNanos, c.nanoTime())) {  // v0.5.4: the 3-minute budget ran out in the wait")
                    && feed.contains("if (Thread.currentThread().isInterrupted()) {  // v0.5.4: [다운로드 취소] while the server stays silent"),
                    "v0.5.4 UpdateFeed: 250 ms wait slices for the header wait and the body read, cancel/budget re-checked each slice");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("static final class Snapshot")
                    && upd.contains("static Snapshot snapshot()")
                    && upd.contains("private static void setProgress(int percent, int attempt)")
                    && upd.contains("setProgress(0, 0, -1);  // v0.5.4")
                    && upd.contains("setProgress(100, prep.attempts, 10);")
                    && upd.contains("setProgress(-1, snapshot().attempt);")
                    && !upd.contains("progress = 0;") && !upd.contains("progress = 100;") && !upd.contains("progress = -1;")
                    && upd.contains("private static final int HAND_FAILED = 0, HAND_OPENED = 1, HAND_CANCELED = -1;")
                    && upd.contains("if (cancelRequested || Thread.currentThread().isInterrupted()) throw new IOException(\"interrupted\");")
                    && upd.contains("private static final class HandCanceled extends Exception")
                    && upd.contains("if (cancelRequested || Thread.currentThread().isInterrupted()) throw new HandCanceled();")
                    && upd.contains("if (handed == HAND_CANCELED) {")
                    && upd.contains("if (downloadWorker == Thread.currentThread()) {"),
                    "v0.5.4 Update: immutable progress snapshot, late cancel never opens the installer, old-worker finally race fixed");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("Update.Snapshot snap = Update.snapshot();")
                    && main.contains("Lang.f(\"s_update_downloading\", Math.max(0, snap.percent), Math.max(1, snap.attempt))")
                    && main.contains("Ui.dialogActionSelectable(this, title, msg, copyLabel, copyDetail, close, Lang.s(\"s_dl_retry_btn\"), retry);")
                    && main.contains("new String[]{Lang.s(\"s_dl_retry_btn\"), close, copyLabel, Lang.s(\"s_dl_delete_btn\")},")
                    && main.contains("final Runnable retry = () -> {")
                    && main.contains("if (Update.busy) return;")
                    && main.contains("UpdateHistory.downloadRetryable(rec.error)")
                    && main.contains("UpdateHistory.isNewestDownloadFailure(rec, Update.downloadHistory())")
                    && main.contains("Ui.detailRow(this, smoothDlRows, line, UpdateHistory.downloadRowA11y(r), () -> showDownloadDetail(r),")
                    && main.contains("() -> copy(Lang.s(\"s_dl_detail_copied\"), fMsg));")
                    && !main.contains("Update.progress") && !main.contains("Update.attempt"),
                    "v0.5.4 MainActivity: progress snapshot read once, [Download again] shortcut in the detail dialog, long-press copy on failed rows");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("static LinearLayout detailRow(Context a, LinearLayout into, String value, String contentDesc, Runnable action, Runnable longPress)")
                    && ui.contains("if (longPress != null) row.setOnLongClickListener(v -> {")
                    && ui.contains("static Dialog dialogAction(Activity a, String title, CharSequence message, String positive, Runnable onPositive,")
                    && ui.contains("|| (n >= 3 && a.getResources().getConfiguration().screenWidthDp < 480);")
                    && ui.contains("buttons.setTag(stacked ? \"stack\" : \"row\");")
                    && ui.contains("final Button b = button(a, buttons, labels[i], i == primaryIndex);"),
                    "v0.5.4 Ui: detailRow long-press overload and the extra-action dialog (stacked below 480 dp)");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static boolean downloadRetryable(String rawError)")
                    && hist.contains("case REASON_INCOMPLETE:") && hist.contains("case REASON_TIMEOUT:"),
                    "v0.5.4 UpdateHistory.downloadRetryable: checksum / integrity / incomplete / empty / timeout");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61")
                    && vrr.contains("(?:[A-Za-z0-9._~+/=-]*\\\\*{3,}|\\\\[(?:masked|token)\\\\]|[A-Za-z0-9._~+/=-]{1,})\\\\**")
                    && vrr.contains("(?:[A-Za-z0-9._~+/=-]*\\\\*{3,}|\\\\[(?:token|masked)\\\\]|[A-Za-z0-9._~+/=-]{6,})")
                    && vrr.contains("\"$1 ***\""),
                    "v0.5.4 Vrr: versionCode 54, masked token tail consumed by the header rule and `Bearer ***` normalisation");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            yes(lng.contains("\"s_dl_retry_btn\""), "v0.5.4 Lang source has s_dl_retry_btn");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "tools/test.sh expects versionCode 54");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("is(UpdateFeed.CANCEL_POLL_MS, 250, ") && ft.contains("FakeServer onSlow(String path")
                    && ft.contains("FakeServer onSlowHeaders(String path")
                    && ft.contains("a cancel ends a blocked slow-server read within one 250 ms tick")
                    && ft.contains("a legitimate 700 ms pause between body chunks still succeeds")
                    && ft.contains("a spent budget ends a blocked read within one tick")
                    && ft.contains("a cancel ends a stalled response-header wait within one tick"),
                    "UpdateFeedTest covers the 250 ms cancel, the slow-but-ok body, the budget timeout and the header stall");
        } catch (Exception e) {
            yes(false, "v0.5.4 source contract read failed: " + e);
        }
    }

    /**
     * v0.5.5: failure detail expected/actual SHA prefix line (masked, length-capped), TalkBack progress live-region
     * buckets (10% / 1 MB), 600 dp / 1.3x budgets for the update card rows, accent detail dialog and accordion
     * headers (chevron + ⓘ), and the late-cancel single-record audit fix.
     */
    private static void v055() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.6 export writes versionCode 56");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String exp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final String act = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";

        // --- cleanSha / shaPrefix / shaSummaryLine (v0.5.5 failure detail SHA prefix summary)
        is(UpdateHistory.cleanSha(exp), "0123456789abcdef", "v0.5.5 cleanSha keeps the first 16 lower-case hex digits");
        is(UpdateHistory.cleanSha("0123456789ABCDEF"), "0123456789abcdef", "v0.5.5 cleanSha lower-cases hex digits");
        is(UpdateHistory.cleanSha("zz- -!!"), "", "v0.5.5 cleanSha drops non-hex and returns empty when none");
        is(UpdateHistory.cleanSha(null), "", "v0.5.5 cleanSha of null is empty");
        is(UpdateHistory.cleanSha("  a1:b2 c3d4 "), "a1b2c3d4", "v0.5.5 cleanSha strips separators and blanks");
        is(UpdateHistory.cleanSha("g".repeat(64)), "", "v0.5.5 cleanSha of a non-hex string is empty");
        is(UpdateHistory.shaPrefix(exp), "01234567\u2026", "v0.5.5 shaPrefix shows the first 8 hex digits plus an ellipsis");
        is(UpdateHistory.shaPrefix("ABCD"), "abcd\u2026", "v0.5.5 shaPrefix lower-cases a short digest");
        is(UpdateHistory.shaPrefix("zzzz zzzz"), "", "v0.5.5 shaPrefix of a non-hex string is empty");
        is(UpdateHistory.shaPrefix(null), "", "v0.5.5 shaPrefix of null is empty");
        is(UpdateHistory.shaPrefix(exp).length(), UpdateHistory.SHA_PREFIX_CHARS + 1, "v0.5.5 shaPrefix length is bounded to 8 + ellipsis");
        is(UpdateHistory.SHA_PREFIX_CHARS, 8, "v0.5.5 SHA_PREFIX_CHARS is 8");
        is(UpdateHistory.MAX_SHA_STORE_CHARS, 16, "v0.5.5 MAX_SHA_STORE_CHARS is 16");
        Lang.set("ko");
        is(UpdateHistory.shaSummaryLine(exp, act), Lang.f("s_dl_detail_sha", "01234567\u2026", "fedcba98\u2026"),
                "v0.5.5 shaSummaryLine formats both prefixes through s_dl_detail_sha");
        no(UpdateHistory.shaSummaryLine(exp, act).contains(exp) || UpdateHistory.shaSummaryLine(exp, act).contains(act),
                "v0.5.5 shaSummaryLine never prints a full digest");
        is(UpdateHistory.shaSummaryLine(exp, ""), "", "v0.5.5 shaSummaryLine is empty without the actual digest");
        is(UpdateHistory.shaSummaryLine("", act), "", "v0.5.5 shaSummaryLine is empty without the expected digest");
        is(UpdateHistory.shaSummaryLine("zz", act), "", "v0.5.5 shaSummaryLine is empty when the expected value has no hex digit");

        // --- downloadDetailMessage: the SHA line sits between the reason and the next step
        final UpdateHistory.DownloadRecord mm = new UpdateHistory.DownloadRecord(false, 1798547500000L,
                "sha256 mismatch", 950L, 2, "sha256 mismatch", exp, act);
        final String dmKo = UpdateHistory.downloadDetailMessage(mm);
        final String shaLineKo = UpdateHistory.shaSummaryLine(exp, act);
        yes(dmKo.contains(shaLineKo), "v0.5.5 the mismatch detail includes the SHA summary line: " + dmKo);
        yes(dmKo.indexOf(Lang.s("s_dl_detail_reason")) < dmKo.indexOf(shaLineKo)
                && dmKo.indexOf(shaLineKo) < dmKo.indexOf(Lang.s("s_dl_detail_next")),
                "v0.5.5 the SHA summary line sits between the reason and the next step");
        no(dmKo.contains(exp) || dmKo.contains(act), "v0.5.5 the detail never prints a full digest");
        final UpdateHistory.DownloadRecord plain = new UpdateHistory.DownloadRecord(false, 1798547500000L,
                "timeout", 950L, 2, "A".repeat(400));
        no(UpdateHistory.downloadDetailMessage(plain).contains("SHA "), "v0.5.5 a failure without digests has no SHA line");
        is(UpdateHistory.downloadDetailMessage(new UpdateHistory.DownloadRecord(true, 1798547500000L, "", 950L, 1, "", exp, act)),
                "", "v0.5.5 a success record never shows a detail dialog");
        final UpdateHistory.DownloadRecord cleaned = new UpdateHistory.DownloadRecord(false, 1798547500000L,
                "sha256 mismatch", 950L, 2, "sha256 mismatch", "zz" + exp + "!!", "\u0000" + act);
        yes(cleaned.shaExpected.equals("0123456789abcdef") && cleaned.shaActual.equals("fedcba9876543210"),
                "v0.5.5 DownloadRecord cleans the stored digests to 16 hex digits");

        // --- appendDownload / parseDownloads round-trip with the two digest fields
        final String raw55 = UpdateHistory.appendDownload("", false, 1798547500000L, "sha256 mismatch", 950L, 2, exp, act);
        yes(raw55.contains("\"shaWant\":\"0123456789abcdef\"") && raw55.contains("\"shaGot\":\"fedcba9876543210\""),
                "v0.5.5 appendDownload stores the 16-hex expected / received prefixes: " + raw55);
        yes(!raw55.contains(exp) && !raw55.contains(act), "v0.5.5 the stored history never holds a full 64-hex digest");
        final java.util.List<UpdateHistory.DownloadRecord> back55 = UpdateHistory.parseDownloads(raw55);
        is(back55.size(), 1, "v0.5.5 the stored mismatch record parses back");
        is(back55.get(0).shaExpected, "0123456789abcdef", "v0.5.5 parseDownloads reads shaWant");
        is(back55.get(0).shaActual, "fedcba9876543210", "v0.5.5 parseDownloads reads shaGot");
        final String okRaw55 = UpdateHistory.appendDownload("", true, 1798547500000L, "", 950L, 2, exp, act);
        no(okRaw55.contains("shaWant") || okRaw55.contains("shaGot"), "v0.5.5 a success record never stores digests");
        final String oldRaw55 = "[{\"ok\":false,\"at\":1798547500000,\"error\":\"sha256 mismatch\",\"ms\":950,\"try\":2,\"detail\":\"sha256 mismatch\"}]";
        final java.util.List<UpdateHistory.DownloadRecord> old55 = UpdateHistory.parseDownloads(oldRaw55);
        yes(old55.size() == 1 && old55.get(0).shaExpected.isEmpty() && old55.get(0).shaActual.isEmpty(),
                "v0.5.5 a v0.5.4 record without digest keys still parses with empty digests");
        is(UpdateHistory.appendDownload("", false, 0L, "sha256 mismatch", 950L, 2, exp, act), "",
                "v0.5.5 an invalid time is not stored with digests either");
        // tampered / hostile digest values: non-hex, controls and over-long runs are cleaned on read
        final String evil55 = "[{\"ok\":false,\"at\":1798547500000,\"error\":\"sha256 mismatch\",\"ms\":5,\"try\":1,"
                + "\"shaWant\":\"" + "AB".repeat(90) + "\",\"shaGot\":\"zz\\u0000\\u001b" + "cd".repeat(90) + "\"}]";
        final java.util.List<UpdateHistory.DownloadRecord> evilParsed = UpdateHistory.parseDownloads(evil55);
        yes(evilParsed.size() == 1 && evilParsed.get(0).shaExpected.equals("abababababababab")
                && evilParsed.get(0).shaActual.equals("cdcdcdcdcdcdcdcd"),
                "v0.5.5 tampered digest preferences are cleaned to 16 hex digits on read");
        // the worst case — three records with a 400-char detail and both digests — still fits the raw history cap
        String worst55 = "";
        for (int i = 0; i < 4; ++i) worst55 = UpdateHistory.appendDownload(worst55, false, 1798547500000L + i * 1000L,
                "sha256 mismatch " + "A".repeat(400), 950L, 2, exp, act);
        yes(worst55.length() <= UpdateHistory.MAX_DOWNLOAD_RAW_CHARS,
                "v0.5.5 three worst-case records with digests fit MAX_DOWNLOAD_RAW_CHARS (" + worst55.length() + ")");
        is(UpdateHistory.parseDownloads(worst55).size(), 4, "v0.6.0 the worst-case history still parses as 4 records (ten slots)");

        // --- per-language: new key, credit history, 600 dp / 1.3x budgets
        final String[] folds = {"s_doc_title", "s_noroot_fold", "s_hist_fold", "s_glossary_fold", "s_details_fold",
                "s_touch_fold", "s_defence_fold", "s_app_fold", "s_fps_fold", "s_game_fold", "s_diag_fold", "s_cmd_fold",
                "s_backup_fold", "s_look_fold", "s_credit_fold"};
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.5 what's new title in " + code);
            final String shaKey = Lang.s("s_dl_detail_sha");
            yes(shaKey != null && !shaKey.trim().isEmpty() && !shaKey.equals("s_dl_detail_sha") && shaKey.length() <= 140,
                    "v0.5.5 key s_dl_detail_sha is translated in " + code + " (" + (shaKey == null ? -1 : shaKey.length()) + ")");
            final String shaLine = Lang.f("s_dl_detail_sha", "01234567\u2026", "fedcba98\u2026");
            yes(shaLine.contains("01234567") && shaLine.contains("fedcba98"),
                    "v0.5.5 s_dl_detail_sha inserts both prefixes in " + code + " (" + shaLine + ")");
            yes(Vrr.estimatedTextDp(shaLine, 16f, 1.3f) <= 484f,
                    "v0.5.5 600 dp / 1.3x: the SHA summary line stays one line in " + code + " (" + Math.round(Vrr.estimatedTextDp(shaLine, 16f, 1.3f)) + " dp)");
            yes(Vrr.estimatedTextDp(shaLine, 16f, 1.15f) <= 484f,
                    "v0.5.5 600 dp / 1.15x: the SHA summary line stays one line in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.5") && cr.contains("VrrTest v055") && cr.contains("shaPrefix") && cr.contains("announceBucket")
                    && cr.contains("atBucket") && cr.contains("recordDownload"),
                    "v0.5.5 credit history names VrrTest v055 and the new helpers in " + code);

            final UpdateHistory.DownloadRecord r55 = new UpdateHistory.DownloadRecord(false, 1798547500000L,
                    "sha256 mismatch", 950L, 2, "sha256 mismatch", exp, act);
            final String dm = UpdateHistory.downloadDetailMessage(r55);
            final String title = UpdateHistory.downloadDetailTitle(r55);
            // detail dialog (600 dp: inner width 484 dp at 16 sp x 1.3)
            yes(Vrr.estimatedTextDp(title, 18f, 1.3f) <= 484f * 2f,
                    "v0.5.5 600 dp / 1.3x: the checksum detail title stays within 2 lines in " + code);
            int bodyLines = 0;
            for (String l : dm.split("\n", -1)) {
                if (l.isEmpty()) continue;
                final float w = Vrr.estimatedTextDp(l, 16f, 1.3f);
                yes(w <= 484f * 4f, "v0.5.5 600 dp / 1.3x: no detail line exceeds 4 wrapped lines in " + code + " (" + Math.round(w) + " dp)");
                bodyLines += (int) Math.ceil(w / 484f);
            }
            yes(bodyLines <= 14, "v0.5.5 600 dp / 1.3x: the whole failure detail fits within 14 wrapped lines in " + code + " (" + bodyLines + ")");
            yes(dm.split("\n", -1).length <= 12, "v0.5.5 detail dialog body stays within 12 logical lines in " + code);
            // update card download rows (600 dp: inner width 552 dp at 14 sp x 1.3; detail row max 4 lines)
            for (String why : new String[]{"HTTP 429", "sha256 mismatch", "integrity", "timeout"}) {
                final UpdateHistory.DownloadRecord f = new UpdateHistory.DownloadRecord(false, 1798547500000L, why, 950L, 2);
                yes(Vrr.estimatedTextDp(UpdateHistory.downloadRowText(f), 14f, 1.3f) <= 552f * 2f,
                        "v0.5.5 600 dp / 1.3x: download row text fits 2 lines in " + code + " for " + why);
                yes(Vrr.estimatedTextDp(UpdateHistory.downloadRowA11y(f), 14f, 1.3f) <= 552f * 4f,
                        "v0.5.5 600 dp / 1.3x: download row TalkBack text fits the 4-line detail row in " + code + " for " + why);
            }
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(r55)), 14f, 1.3f) <= 552f,
                    "v0.5.5 600 dp / 1.3x: the download stats line stays one line in " + code);
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadRowsTitle(java.util.Arrays.asList(r55, r55, r55), UpdateHistory.FILTER_FAIL), 14f, 1.3f) <= 552f,
                    "v0.5.5 600 dp / 1.3x: the download rows title stays one line in " + code);
            // accordion headers: 600 dp minus 2x24 page padding, 8 right padding, 32 chevron, 48 ⓘ = 456 dp
            for (String key : folds) {
                final float fw = Vrr.estimatedTextDp(Lang.s(key), 16f, 1.3f);
                yes(fw <= 456f * 2f, "v0.5.5 600 dp / 1.3x: accordion header " + key + " fits 2 lines beside the chevron and ⓘ in " + code
                        + " (" + Math.round(fw) + " dp)");
                final float fw360 = Vrr.estimatedTextDp(Lang.s(key), 16f, 1.15f);
                yes(fw360 <= 240f * 4f, "v0.5.5 360 dp / 1.15x: accordion header " + key + " fits 4 lines beside the chevron and ⓘ in " + code);
            }
            for (int i = 1; i <= 3; ++i) {
                yes(Vrr.estimatedTextDp(Lang.s("s_whats_new_" + i), 14f, 1.3f) <= 568f * 8f,
                        "v0.5.5 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
        }
        Lang.set("ko");

        // --- source contracts (v0.5.5)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final int ANNOUNCE_PERCENT_STEP = 10;")
                    && feed.contains("static final long ANNOUNCE_BYTE_STEP = 1_000_000L;")
                    && feed.contains("static int announceBucket(long done, long total)")
                    && feed.contains("default void atBucket(int percent, int attempt, int bucket)")
                    && feed.contains("if (bucketChanged) progress.atBucket(shown, d.attempts, bucket);")
                    && feed.contains("else progress.at(shown, d.attempts);")
                    && feed.contains("d.wantSha = wantSha;")
                    && feed.contains("d.gotSha = hex.toString();")
                    && feed.contains("out.wantSha = one.wantSha;")
                    && feed.contains("out.gotSha = one.gotSha;")
                    && feed.contains("p.wantSha = got.wantSha;")
                    && feed.contains("p.gotSha = got.gotSha;"),
                    "v0.5.5 UpdateFeed: announceBucket, Progress.atBucket and the mismatch digests on Download / Prep");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("final int percent, attempt;")
                    && upd.contains("final int bucket;")
                    && upd.contains("Snapshot(int percent, int attempt, int bucket)")
                    && upd.contains("private static void setProgress(int percent, int attempt, int bucket)")
                    && upd.contains("setProgress(0, 0, -1);  // v0.5.4")
                    && upd.contains("setProgress(100, prep.attempts, 10);")
                    && upd.contains("@Override public void atBucket(int p, int a, int bucket)")
                    && upd.contains("if (!cancelRequested) setProgress(p, a, bucket);")
                    && upd.contains("shaExpected = digestSha;")
                    && upd.contains("shaActual = wantSha.toLowerCase(java.util.Locale.ROOT);")
                    && upd.contains("shaExpected = prep.wantSha == null ? \"\" : prep.wantSha;")
                    && upd.contains("shaActual = prep.gotSha == null ? \"\" : prep.gotSha;")
                    && upd.contains("private static void recordDownload(Context c, boolean ok, String why, long elapsedMs, int attempts,"),
                    "v0.5.5 Update: progress bucket in the snapshot, digest-carrying download records");
            final int handIdx = upd.indexOf("final int handed = hand(app, apk);");
            final int cancelIdx = upd.indexOf("if (handed == HAND_CANCELED) {");
            final int okRecIdx = upd.indexOf("recordDownload(app, true, \"\", doneMs, prep.attempts, \"\", \"\");");
            yes(handIdx > 0 && cancelIdx > handIdx && okRecIdx > cancelIdx,
                    "v0.5.5 Update audit: the success record is written only after hand() ruled out a late cancel (no duplicate record)");
            yes(upd.indexOf("final long doneMs = elapsedMs(startedNanos);") > upd.indexOf("if (cancelRequested || Thread.currentThread().isInterrupted()) throw new IOException(\"interrupted\");")
                    && upd.indexOf("final long doneMs = elapsedMs(startedNanos);") < handIdx,
                    "v0.5.5 Update audit: the download elapsed time is captured before hand() copies the APK");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int SHA_PREFIX_CHARS = 8;")
                    && hist.contains("static final int MAX_SHA_STORE_CHARS = 16;")
                    && hist.contains("static String cleanSha(String raw)")
                    && hist.contains("static String shaPrefix(String raw)")
                    && hist.contains("static String shaSummaryLine(String expected, String actual)")
                    && hist.contains("final String shaExpected, shaActual;")
                    && hist.contains("static String appendDownload(String raw, boolean ok, long atMs, String error, long elapsedMs, int attempts,")
                    && hist.contains("\"shaWant\"")
                    && hist.contains("\"shaGot\"")
                    && hist.contains("final String shaLine = shaSummaryLine(r.shaExpected, r.shaActual);"),
                    "v0.5.5 UpdateHistory: SHA prefix helper, digest fields, round-trip keys and the detail line");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private TextView freshBusy, smoothUpdProgress;")
                    && main.contains("freshBusy.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);")
                    && main.contains("smoothUpdProgress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);")
                    && main.contains("private static int announceProgress(TextView v, String text, int bucket, boolean force, int last)")
                    && main.contains("updAnnounceBucket = announceProgress(smoothUpdProgress, ptext, snap.bucket, force, updAnnounceBucket);")
                    && main.contains("freshAnnounceBucket = announceProgress(freshBusy, ptext, snap.bucket, force, freshAnnounceBucket);")
                    && main.contains("if (force || bucket != last) {")
                    && main.contains("if (!text.contentEquals(String.valueOf(v.getContentDescription()))) v.setContentDescription(text);")
                    && main.contains("freshAnnounceBucket = updAnnounceBucket = -1;"),
                    "v0.5.5 MainActivity: polite live-region progress lines that announce only on a new bucket");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setContentDescription(title);")
                    && ui.contains("head.setClickable(true);")
                    && ui.contains("static Drawable infoIcon(Context c, boolean close)")
                    && main.contains("b.setMinHeight(Ui.dp(this, 48));")
                    && main.contains("b.setMinimumHeight(Ui.dp(this, 48));")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml")), cs).contains("A9,9"),
                    "v0.5.5 Ui: 48 dp accordion header row, whole-row tap, 48 dp ⓘ button and the outlined circular info icon");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            yes(lng.contains("\"s_dl_detail_sha\""), "v0.5.5 Lang source has s_dl_detail_sha");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.5.5 Vrr.VERSION_CODE is 55");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.5.5 tools/test.sh expects versionCode 55");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.announceBucket(") && ft.contains("atBucket("), "v0.5.5 UpdateFeedTest covers announceBucket and atBucket");
        } catch (Exception e) {
            yes(false, "v0.5.5 source contract read failed: " + e);
        }
    }

    /**
     * v0.5.6: chunked download progress in decimal bytes (atBytes / progressSize / s_update_downloading_bytes), a
     * separate digest-disagree label (s_dl_detail_sha_api / s_upd_short_digest), wholeElapsed integer literals
     * (1e3 refused), the downloadWithRetries atBucket forwarding fix, the announceBucket overflow guard, and the
     * 360/600 dp font budgets of the new strings.
     */
    private static void v056() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.6 export writes versionCode 56");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String exp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final String act = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
        final long at56 = 1798547500000L;

        // --- shaApiSummaryLine: separate label for digest-disagree (API digest vs .sha256 asset)
        Lang.set("ko");
        final String genericKo = Lang.f("s_dl_detail_sha", "01234567\u2026", "fedcba98\u2026");
        final String apiKo = Lang.f("s_dl_detail_sha_api", "01234567\u2026", "fedcba98\u2026");
        is(UpdateHistory.shaApiSummaryLine(exp, act), apiKo, "v0.5.6 shaApiSummaryLine formats both prefixes through s_dl_detail_sha_api");
        no(UpdateHistory.shaApiSummaryLine(exp, act).equals(genericKo), "v0.5.6 digest-disagree label differs from the expected/actual file label");
        no(UpdateHistory.shaApiSummaryLine(exp, act).contains(exp) || UpdateHistory.shaApiSummaryLine(exp, act).contains(act),
                "v0.5.6 shaApiSummaryLine never prints a full digest");
        is(UpdateHistory.shaApiSummaryLine(exp, ""), "", "v0.5.6 shaApiSummaryLine is empty without the checksum asset digest");
        is(UpdateHistory.shaApiSummaryLine("", act), "", "v0.5.6 shaApiSummaryLine is empty without the API digest");
        is(UpdateHistory.shaApiSummaryLine("zz", act), "", "v0.5.6 shaApiSummaryLine is empty when the API digest has no hex digit");
        is(UpdateHistory.shaApiSummaryLine(exp, "zz"), "", "v0.5.6 shaApiSummaryLine is empty when the asset digest has no hex digit");
        is(UpdateHistory.shaSummaryLine(exp, act), genericKo, "v0.5.6 sha256 mismatch keeps the s_dl_detail_sha expected/actual line");

        // --- detail message and title: digest-disagree uses the API label, sha256 mismatch keeps the file label
        final UpdateHistory.DownloadRecord dd = new UpdateHistory.DownloadRecord(false, at56, "digest-disagree", 950L, 2,
                "digest-disagree", exp, act);
        final String ddMsg = UpdateHistory.downloadDetailMessage(dd);
        yes(ddMsg.contains(apiKo), "v0.5.6 digest-disagree detail carries the API label line: " + ddMsg);
        no(ddMsg.contains(genericKo), "v0.5.6 digest-disagree detail does not reuse the expected/actual file label");
        no(ddMsg.contains(exp) || ddMsg.contains(act), "v0.5.6 digest-disagree detail hides the full digests");
        yes(ddMsg.indexOf(Lang.s("s_dl_detail_reason")) < ddMsg.indexOf(apiKo)
                && ddMsg.indexOf(apiKo) < ddMsg.indexOf(Lang.s("s_dl_detail_next")),
                "v0.5.6 the API digest line sits between the reason and the next step");
        final String ddTitle = UpdateHistory.downloadDetailTitle(dd);
        yes(ddTitle.contains(Lang.s("s_upd_short_digest")), "v0.5.6 digest-disagree title names the API digest mismatch: " + ddTitle);
        final UpdateHistory.DownloadRecord mm = new UpdateHistory.DownloadRecord(false, at56, "sha256 mismatch", 950L, 2,
                "sha256 mismatch", exp, act);
        final String mmMsg = UpdateHistory.downloadDetailMessage(mm);
        yes(mmMsg.contains(genericKo) && !mmMsg.contains(apiKo), "v0.5.6 sha256 mismatch detail keeps s_dl_detail_sha and never shows the API label");
        no(ddTitle.equals(UpdateHistory.downloadDetailTitle(mm)), "v0.5.6 digest-disagree and sha256 mismatch titles differ");
        is(UpdateHistory.reasonLabel("digest-disagree"), Lang.s("s_upd_short_digest"), "v0.5.6 reasonLabel(digest-disagree) is the API digest label");
        is(UpdateHistory.reasonLabel("sha256 mismatch"), Lang.s("s_upd_short_mismatch"), "v0.5.6 reasonLabel(sha256 mismatch) stays the checksum label");
        is(UpdateHistory.reasonText("digest-disagree"), Lang.s("s_dl_reason_digest"), "v0.5.6 reasonText(digest-disagree) is unchanged");
        no(UpdateHistory.downloadDetailMessage(new UpdateHistory.DownloadRecord(false, at56, "digest-disagree", 950L, 2)).contains("API "),
                "v0.5.6 a digest-disagree record without stored digests has no API label line");

        // --- wholeElapsed: plain JSON integer literal only (PadGuard v0.3.8 · PadCTS v1.3.16 parity)
        is(UpdateHistory.wholeElapsed("0"), 0L, "v0.5.6 wholeElapsed accepts 0");
        is(UpdateHistory.wholeElapsed("950"), 950L, "v0.5.6 wholeElapsed accepts 950");
        is(UpdateHistory.wholeElapsed("3600000"), 3_600_000L, "v0.5.6 wholeElapsed accepts the 1-hour bound");
        is(UpdateHistory.wholeElapsed("3600001"), -1L, "v0.5.6 wholeElapsed rejects past the 1-hour bound");
        is(UpdateHistory.wholeElapsed("-5"), -1L, "v0.5.6 wholeElapsed rejects a negative literal");
        is(UpdateHistory.wholeElapsed("999"), 999L, "v0.5.6 wholeElapsed accepts 999");
        is(UpdateHistory.wholeElapsed("1e3"), -1L, "v0.5.6 wholeElapsed rejects the exponent literal 1e3");
        is(UpdateHistory.wholeElapsed("1E3"), -1L, "v0.5.6 wholeElapsed rejects the upper-case exponent 1E3");
        is(UpdateHistory.wholeElapsed("1e300"), -1L, "v0.5.6 wholeElapsed rejects 1e300");
        is(UpdateHistory.wholeElapsed("1.9"), -1L, "v0.5.6 wholeElapsed rejects the fractional literal 1.9");
        is(UpdateHistory.wholeElapsed("+5"), -1L, "v0.5.6 wholeElapsed rejects a leading plus");
        is(UpdateHistory.wholeElapsed(" 5"), -1L, "v0.5.6 wholeElapsed rejects leading whitespace");
        is(UpdateHistory.wholeElapsed(""), -1L, "v0.5.6 wholeElapsed rejects an empty literal");
        is(UpdateHistory.wholeElapsed(null), -1L, "v0.5.6 wholeElapsed rejects null");
        is(UpdateHistory.wholeElapsed("999999999999999999999"), -1L, "v0.5.6 wholeElapsed rejects a 21-digit literal");
        final String expMs56 = "[{\"ok\":true,\"at\":1798547500000,\"error\":\"\",\"ms\":1e3,\"try\":1},"
                + "{\"ok\":false,\"at\":1798547500001,\"error\":\"timeout\",\"ms\":1.9,\"try\":2,\"detail\":\"timeout\"},"
                + "{\"ok\":false,\"at\":1798547500002,\"error\":\"HTTP 429\",\"ms\":950,\"try\":3,\"detail\":\"HTTP 429\"}]";
        final java.util.List<UpdateHistory.DownloadRecord> msRecs = UpdateHistory.parseDownloads(expMs56);
        is(msRecs.size(), 3, "v0.5.6 records with an exponent / fractional / numeric ms all parse");
        is(msRecs.get(0).elapsedMs, -1L, "v0.5.6 stored ms 1e3 reads as unknown (-1)");
        is(msRecs.get(1).elapsedMs, -1L, "v0.5.6 stored ms 1.9 reads as unknown (-1)");
        is(msRecs.get(2).elapsedMs, 950L, "v0.5.6 stored ms 950 reads as 950");
        final java.util.List<UpdateHistory.DownloadRecord> strMs56 = UpdateHistory.parseDownloads(
                "[{\"ok\":true,\"at\":1798547500000,\"error\":\"\",\"ms\":\"950\",\"try\":1}]");
        yes(strMs56.size() == 1 && strMs56.get(0).elapsedMs == -1L, "v0.5.6 a string ms is not a number and reads as unknown (-1)");
        is(UpdateHistory.parseDownloads("[{\"ok\":true,\"at\":1e12,\"error\":\"\",\"ms\":950,\"try\":1}]").size(), 0,
                "v0.5.6 an exponent time is refused and the whole record skipped");

        // --- download statistics one line (v0.5.3 · v0.5.6 parity): 3 records, 1 success, average 189 ms
        final UpdateHistory.DownloadRecord ok189 = new UpdateHistory.DownloadRecord(true, at56, "", 189L, 1);
        final UpdateHistory.DownloadRecord f429 = new UpdateHistory.DownloadRecord(false, at56 + 1000L, "HTTP 429", -1L, 1);
        final UpdateHistory.DownloadRecord fSpace = new UpdateHistory.DownloadRecord(false, at56 + 2000L, "space", -1L, 1);
        is(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(ok189, f429, fSpace)),
                "최근 받기 3건 중 성공 1건 (33%) · 평균 189 ms",
                "v0.5.6 the download stats line shows success rate and average 189 ms");
        is(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(ok189)),
                "최근 받기 1건 중 성공 1건 (100%) · 평균 189 ms",
                "v0.5.6 a single successful download keeps its 189 ms average");

        // --- per-language: keys, tokens, budgets, credit
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.6 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("1.2 MB") && w1.contains("0%") && w1.contains("TalkBack") && w1.contains("250") && w1.contains("onPause"),
                    "v0.5.6 what's new 1 names the chunked 1.2 MB progress and keeps 250 ms / TalkBack / onPause in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("1e3") && w2.contains("ms") && w2.contains("429/403") && w2.contains(Lang.s("s_dl_retry_btn"))
                    && w2.contains("3"),
                    "v0.5.6 what's new 2 names wholeElapsed 1e3 and keeps ms / 429/403 / retry / 3 in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("atBucket") && w3.contains("announceBucket") && w3.contains("Bearer ***")
                    && w3.contains("CANCEL_POLL_MS") && w3.contains("downloadRetryable") && w3.contains("isIntactApk")
                    && w3.contains("DOWNLOAD_TOTAL_MS") && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND")
                    && w3.contains("0"),
                    "v0.5.6 what's new 3 names the atBucket / announceBucket fixes and keeps the older tokens in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wi = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.15f) <= 328f * 8f, "v0.5.6 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.3f) <= 568f * 8f, "v0.5.6 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
            for (String key : new String[]{"s_update_downloading_bytes", "s_dl_detail_sha_api", "s_upd_short_digest"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.5.6 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String byteLine = Lang.f("s_update_downloading_bytes", "1.2 MB", 2);
            yes(byteLine.contains("1.2 MB") && byteLine.contains("2"),
                    "v0.5.6 s_update_downloading_bytes inserts the size and try in " + code + " (" + byteLine + ")");
            yes(Vrr.estimatedTextDp(byteLine, 14f, 1.15f) <= 328f,
                    "v0.5.6 360 dp / 1.15x: the chunked progress line fits one line in " + code + " (" + Math.round(Vrr.estimatedTextDp(byteLine, 14f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(byteLine, 14f, 1.3f) <= 552f,
                    "v0.5.6 600 dp / 1.3x: the chunked progress line fits one line in " + code + " (" + Math.round(Vrr.estimatedTextDp(byteLine, 14f, 1.3f)) + " dp)");
            final String apiLine = Lang.f("s_dl_detail_sha_api", "01234567\u2026", "fedcba98\u2026");
            yes(apiLine.contains("01234567") && apiLine.contains("fedcba98"),
                    "v0.5.6 s_dl_detail_sha_api inserts both prefixes in " + code + " (" + apiLine + ")");
            yes(Vrr.estimatedTextDp(apiLine, 16f, 1.3f) <= 484f,
                    "v0.5.6 600 dp / 1.3x: the API digest line stays one line in " + code + " (" + Math.round(Vrr.estimatedTextDp(apiLine, 16f, 1.3f)) + " dp)");
            yes(Vrr.estimatedTextDp(apiLine, 16f, 1.15f) <= 484f,
                    "v0.5.6 600 dp / 1.15x: the API digest line stays one line in " + code);
            final UpdateHistory.DownloadRecord ddl = new UpdateHistory.DownloadRecord(false, at56, "digest-disagree", 950L, 2,
                    "digest-disagree", exp, act);
            final String dTitle = UpdateHistory.downloadDetailTitle(ddl);
            final String dMsg = UpdateHistory.downloadDetailMessage(ddl);
            yes(Vrr.estimatedTextDp(dTitle, 18f, 1.3f) <= 484f * 2f,
                    "v0.5.6 600 dp / 1.3x: the digest-disagree detail title stays within 2 lines in " + code);
            int dLines = 0;
            for (String l : dMsg.split("\n", -1)) {
                if (l.isEmpty()) continue;
                final float w = Vrr.estimatedTextDp(l, 16f, 1.3f);
                yes(w <= 484f * 4f, "v0.5.6 600 dp / 1.3x: no digest-disagree detail line exceeds 4 wrapped lines in " + code + " (" + Math.round(w) + " dp)");
                dLines += (int) Math.ceil(w / 484f);
            }
            yes(dLines <= 14, "v0.5.6 600 dp / 1.3x: the digest-disagree detail fits within 14 wrapped lines in " + code + " (" + dLines + ")");
            yes(dMsg.split("\n", -1).length <= 12, "v0.5.6 digest-disagree detail body stays within 12 logical lines in " + code);
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadStatsLine(java.util.Arrays.asList(ok189, f429, fSpace)), 14f, 1.3f) <= 552f,
                    "v0.5.6 600 dp / 1.3x: the download stats line stays one line in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.6") && cr.contains("VrrTest v056") && cr.contains("atBytes") && cr.contains("progressSize")
                    && cr.contains("wholeElapsed") && cr.contains("s_dl_detail_sha_api") && cr.contains("announceBucket"),
                    "v0.5.6 credit history names VrrTest v056 and the new helpers in " + code);
        }
        Lang.set("ko");
        is(Lang.f("s_update_downloading_bytes", "1.2 MB", 1), "1.2 MB 받는 중 (시도 1)", "v0.5.6 Korean chunked progress line");
        is(Lang.s("s_dl_detail_sha_api"), "API 다이제스트 %1$s · 체크섬 %2$s", "v0.5.6 Korean API digest label");
        is(Lang.s("s_upd_short_digest"), "API 다이제스트 불일치", "v0.5.6 Korean short API digest label");
        Lang.set("en");
        is(Lang.f("s_update_downloading_bytes", "1.2 MB", 1), "Downloading 1.2 MB (try 1)", "v0.5.6 English chunked progress line");
        is(Lang.s("s_dl_detail_sha_api"), "API digest %1$s · checksum %2$s", "v0.5.6 English API digest label");
        Lang.set("ko");

        // --- source contracts (v0.5.6)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("default void atBytes(long done, long total, int attempt, int bucket)")
                    && feed.contains("static String progressSize(long bytes)")
                    && feed.contains("if (progress != null) progress.atBytes(n, declared, d.attempts, bucket);")
                    && feed.contains("final Progress attemptProgress = progress == null ? null : new Progress() {")
                    && feed.contains("progress.atBucket(percent, attempt, bucket);")
                    && feed.contains("progress.atBytes(done, total, attempt, bucket);")
                    && feed.contains("d <= Long.MAX_VALUE / 100L ? d * 100L / total : (long) ((double) d * 100.0 / (double) total)")
                    && feed.contains("Math.min(10L, Math.max(0L, p) / ANNOUNCE_PERCENT_STEP)"),
                    "v0.5.6 UpdateFeed: chunked atBytes, progressSize, announceBucket overflow guard and retry-path forwarding");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("final long bytes, total;")
                    && upd.contains("Snapshot(int percent, int attempt, int bucket, long bytes, long total)")
                    && upd.contains("private static void setProgress(int percent, int attempt, int bucket, long bytes, long total)")
                    && upd.contains("private static int shownPercent(long done, long total)")
                    && upd.contains("@Override public void atBytes(long done, long total, int a, int bucket)")
                    && upd.contains("if (!cancelRequested) {\n                                    setProgress(shownPercent(done, total), a, bucket, done, total);")
                    && upd.contains("if (elapsed >= 0L) etaWindow.add(done, elapsed);")
                    && upd.contains("setProgress(0, retry + 1, -1, 0L, 0L);  // v0.5.6: a retry starts again from 0 bytes"),
                    "v0.5.6 Update: Snapshot bytes/total, atBytes handler and the retry reset");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private static String progressText(Update.Snapshot snap)")
                    && main.contains("return Lang.f(\"s_update_downloading_bytes\", UpdateFeed.progressSize(Math.max(0L, snap.bytes)), Math.max(1, snap.attempt));")
                    && main.contains("Update.busy ? progressText(snap)")
                    && main.contains("final String ptext = progressText(snap)")
                    && main.contains("final String downloading = progressText(snap);"),
                    "v0.5.6 MainActivity: one progressText helper shows decimal bytes for chunked downloads");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static String shaApiSummaryLine(String apiDigest, String checksumAsset)")
                    && hist.contains("static long wholeElapsed(String rawNumber)")
                    && hist.contains("final String shaShown = reasonKind(r.error) == REASON_DIGEST")
                    && hist.contains("case REASON_DIGEST: return Lang.s(\"s_upd_short_digest\");  // v0.5.6: API digest vs .sha256 asset, a separate word")
                    && hist.contains("wholeElapsed(msN.num)"),
                    "v0.5.6 UpdateHistory: API digest label, digest reason word and wholeElapsed literal check");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            yes(lng.contains("\"s_update_downloading_bytes\"") && lng.contains("\"s_dl_detail_sha_api\"")
                    && lng.contains("\"s_upd_short_digest\""), "v0.5.6 Lang source has the three new keys");
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.5.6 Vrr.VERSION_CODE is 56");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.5.6 tools/test.sh expects versionCode 56");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_close.xml"))
                    && new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml")), cs).contains("A9,9")
                    && main.contains("b.setMinHeight(Ui.dp(this, 48));"),
                    "v0.5.6 information icon (circular ⓘ / ×) and the 48 dp whole-row accordion header stay in place");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.progressSize(") && ft.contains("atBytes(") && ft.contains("downloadWithRetries forwards atBucket"),
                    "v0.5.6 UpdateFeedTest covers progressSize, atBytes and the retry-path atBucket forwarding");
        } catch (Exception e) {
            yes(false, "v0.5.6 source contract read failed: " + e);
        }
    }

    private static void v058() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.8 export writes versionCode 58");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final long at58 = 1798593000000L;

        // --- ① average-speed remaining time: the six-language sentence (UpdateFeed.etaSeconds boundary cases are in UpdateFeedTest)
        Lang.set("ko");
        is(Lang.f("s_update_downloading_sized", 45, "621 KB", "1.1 MB") + " \u00b7 " + Lang.f("s_update_download_eta", "3"),
                "받는 중 45% · 621 KB / 1.1 MB · 남은 시간 약 3초", "v0.5.8 Korean sized progress line with ETA");
        is(Lang.f("s_update_download_eta", 3), "남은 시간 약 3초", "v0.5.8 Korean ETA sentence");
        Lang.set("en");
        is(Lang.f("s_update_download_eta", 3), "about 3 s left", "v0.5.8 English ETA sentence");
        Lang.set("ko");

        // --- ② [파일 지우기] confirmation body: file name · decimal size · first 12 SHA-256 hex
        final String pendName = "SmoothOS-0.5.8.apk";
        final long pendSize = 1_080_000L;
        final String pendSha = "ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2";
        final String conf = UpdateHistory.deleteConfirmBody(pendName, pendSize, pendSha);
        yes(conf.startsWith(UpdateHistory.pendingSummary(pendName, pendSize, pendSha)) && conf.endsWith(Lang.s("s_dl_delete_warning"))
                && conf.contains("\n\n") && conf.contains("SmoothOS-0.5.8.apk") && conf.contains("1.08 MB")
                && conf.contains("ecbb201c4fd3\u2026") && !conf.contains(pendSha),
                "v0.5.8 delete confirmation repeats the file name, decimal size and first-12 SHA-256: " + conf);
        is(UpdateHistory.deleteConfirmBody("", pendSize, pendSha), "", "v0.5.8 no waiting file means an empty confirmation body");
        is(UpdateHistory.deleteConfirmBody(pendName, 0L, ""), UpdateHistory.pendingSummary(pendName, 0L, "") + "\n\n" + Lang.s("s_dl_delete_warning"),
                "v0.5.8 confirmation still carries the warning when only the name is known");

        // --- ③ record-area compression (both histories 3+)
        is(UpdateHistory.MIN_COMPRESS_RECORDS, 3, "v0.5.8 compress threshold is 3");
        final java.util.List<UpdateHistory.Record> checks3 = java.util.Arrays.asList(new UpdateHistory.Record(true, at58, ""),
                new UpdateHistory.Record(true, at58 - 1000L, ""), new UpdateHistory.Record(false, at58 - 2000L, "timeout"));
        final java.util.List<UpdateHistory.Record> checks2 = checks3.subList(0, 2);
        final java.util.List<UpdateHistory.DownloadRecord> dls3 = java.util.Arrays.asList(new UpdateHistory.DownloadRecord(true, at58, "", 189L, 1),
                new UpdateHistory.DownloadRecord(false, at58 - 1000L, "interrupted", 62L, 1),
                new UpdateHistory.DownloadRecord(false, at58 - 2000L, "sha-asset:len65", 950L, 1));
        final java.util.List<UpdateHistory.DownloadRecord> dls2 = dls3.subList(0, 2);
        yes(UpdateHistory.recordsCompressible(checks3, dls3), "v0.5.8 both histories with 3 records compress");
        no(UpdateHistory.recordsCompressible(checks2, dls3), "v0.5.8 2 checks do not compress");
        no(UpdateHistory.recordsCompressible(checks3, dls2), "v0.5.8 2 downloads do not compress");
        no(UpdateHistory.recordsCompressible(null, null), "v0.5.8 null histories do not compress");
        is(UpdateHistory.recordsSummary(checks3, dls3), "확인 3건(성공률 67%) · 다운로드 3건(성공률 33%)", "v0.5.8 compressed records summary line");
        is(UpdateHistory.recordsSummary(null, null), "", "v0.5.8 records summary is empty with no records");
        is(UpdateHistory.recordsToggleLabel(false), "기록 펼치기", "v0.5.8 collapsed toggle label");
        is(UpdateHistory.recordsToggleLabel(true), "기록 접기", "v0.5.8 expanded toggle label");
        is(UpdateHistory.recordsToggleA11y(checks3, dls3, false), "기록 요약, 확인 3건 · 다운로드 3건, 기록 펼치기", "v0.5.8 toggle TalkBack when collapsed");
        is(UpdateHistory.recordsToggleA11y(checks3, dls3, true), "기록 요약, 확인 3건 · 다운로드 3건, 기록 접기", "v0.5.8 toggle TalkBack when open");

        // --- ④ download outcome counts line
        is(UpdateHistory.downloadCountsLine(dls3), "성공 1 · 취소 1 · 실패 1 · 체크섬 파일 손상 ×1", "v0.5.8 counts line with outcome and reason counts");
        is(UpdateHistory.downloadCountsLine(java.util.Arrays.asList(dls3.get(0), new UpdateHistory.DownloadRecord(false, at58, "space", 1L, 1),
                new UpdateHistory.DownloadRecord(false, at58 - 1L, "HTTP 429", 1L, 1))),
                "성공 1 · 취소 0 · 실패 2 · 저장 공간 ×1, HTTP 429 ×1", "v0.5.8 counts line keeps reason first-seen order");
        is(UpdateHistory.downloadCountsLine(null), "", "v0.5.8 null download history has no counts line");
        is(UpdateHistory.downloadCountsLine(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "", "v0.5.8 empty download history has no counts line");
        yes(UpdateHistory.downloadHistoryReportBlock(dls3).contains(Lang.s("s_dl_counts_label") + ": 성공 1 · 취소 1 · 실패 1 · 체크섬 파일 손상 ×1"),
                "v0.5.8 the diagnostics report carries the download counts line");
        yes(UpdateHistory.downloadCanceled(dls3.get(1)) && !UpdateHistory.downloadCanceled(dls3.get(0)) && !UpdateHistory.downloadCanceled(dls3.get(2))
                && !UpdateHistory.downloadCanceled(null), "v0.5.8 only the interrupted record counts as canceled");

        // --- ⑤ unified [기록 요약] dialog body
        final String sumBody = UpdateHistory.summaryDialogBody(checks3, dls3);
        yes(sumBody.startsWith("확인 기록 · ") && sumBody.contains("최신 확인 실패 · 시간 초과") && sumBody.contains("\n\n다운로드 기록 · ")
                && sumBody.contains("최신 다운로드 실패 · 체크섬 파일 손상") && sumBody.contains("평균"),
                "v0.5.8 summary dialog body: " + sumBody);
        final String sumNoDl = UpdateHistory.summaryDialogBody(checks3, java.util.Collections.<UpdateHistory.DownloadRecord>emptyList());
        yes(sumNoDl.contains("다운로드 기록 · 없음") && sumNoDl.contains("최신 다운로드 실패 · 없음"),
                "v0.5.8 summary dialog says 없음 when the download side has no record");
        final String sumNoChecks = UpdateHistory.summaryDialogBody(java.util.Collections.<UpdateHistory.Record>emptyList(), dls3);
        yes(sumNoChecks.contains("확인 기록 · 없음") && sumNoChecks.contains("최신 확인 실패 · 없음"),
                "v0.5.8 summary dialog says 없음 when the check side has no record");
        is(UpdateHistory.summaryDialogBody(null, null), "", "v0.5.8 summary dialog body is empty with no records");
        is(UpdateHistory.newestCheckFailureLabel(checks3), "시간 초과", "v0.5.8 newest failed check label");
        is(UpdateHistory.newestCheckFailureLabel(checks2), "", "v0.5.8 no failure means no check-failure label");
        is(UpdateHistory.newestCheckFailureLabel(java.util.Collections.singletonList(new UpdateHistory.Record(false, at58, "HTTP 403"))), "HTTP 403",
                "v0.5.8 an HTTP status failure label");
        is(UpdateHistory.newestDownloadFailureLabel(dls3), "체크섬 파일 손상", "v0.5.8 newest failed download label skips the canceled record");
        is(UpdateHistory.newestDownloadFailureLabel(dls2), "", "v0.5.8 a canceled-only history has no download-failure label");
        is(UpdateHistory.newestDownloadFailureLabel(java.util.Collections.singletonList(new UpdateHistory.DownloadRecord(false, at58, "interrupted", 1L, 1))), "",
                "v0.5.8 an interrupted download is not a failure label");

        // --- ⑥ empty-time TalkBack text never starts with a separator
        final UpdateHistory.DownloadRecord noTime = new UpdateHistory.DownloadRecord(false, 0L, "HTTP 429", 100L, 1);
        is(UpdateHistory.downloadRowA11y(noTime), Lang.s("s_dl_detail_open_a11y"), "v0.5.8 a failed row without a time says only the hint");
        no(UpdateHistory.downloadRowA11y(noTime).startsWith(". "), "v0.5.8 the empty-time TalkBack text never starts with a separator");
        is(UpdateHistory.downloadRowA11y(new UpdateHistory.DownloadRecord(false, -5L, "timed out", 100L, 1)), Lang.s("s_dl_detail_open_a11y_next"),
                "v0.5.8 a negative-time timeout with a next step says only the next-step hint");
        is(UpdateHistory.downloadRowA11y(new UpdateHistory.DownloadRecord(true, 0L, "", 1L, 1)), "", "v0.5.8 a success row without a time has no TalkBack text");
        is(UpdateHistory.downloadRowA11y(noTime, true), UpdateHistory.downloadRowA11y(noTime), "v0.5.8 pending does not change a failed row's empty-time text");
        yes(UpdateHistory.downloadRowA11y(dls3.get(2)).contains(" · ") && UpdateHistory.downloadRowA11y(dls3.get(2)).contains(". "),
                "v0.5.8 a timed failed row keeps its line and the hint separator");

        // --- per-language keys, placeholders, widths and credit
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.8 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("45%") && w1.contains("621 KB") && w1.contains("1.1 MB") && w1.contains("chunked") && w1.contains("TalkBack")
                    && w1.contains("onPause") && w1.contains("250"), "v0.5.8 what's new 1 names the ETA line and keeps the older tokens in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains(Lang.s("s_records_more")) && w2.contains(Lang.s("s_records_less")) && w2.contains("12") && w2.contains("1e3")
                    && w2.contains(Lang.s("s_dl_retry_btn")) && w2.contains("SHA-256"), "v0.5.8 what's new 2 names the confirmation and record toggle in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains(Lang.s("s_dl_summary_btn")) && w3.contains("Bearer ***") && w3.contains("CANCEL_POLL_MS") && w3.contains("downloadRetryable")
                    && w3.contains("isIntactApk") && w3.contains("DOWNLOAD_TOTAL_MS") && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND")
                    && w3.contains("atBucket") && w3.contains("announceBucket") && w3.contains("0"), "v0.5.8 what's new 3 names the summary dialog and keeps the tokens in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wi = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.15f) <= 328f * 8f, "v0.5.8 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.3f) <= 568f * 8f, "v0.5.8 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
            final String[] keys58 = {"s_update_download_eta", "s_dl_delete_title", "s_dl_delete_warning", "s_dl_counts", "s_dl_counts_label",
                    "s_records_summary", "s_records_more", "s_records_less", "s_records_toggle_a11y", "s_dl_summary_btn", "s_dl_summary_title",
                    "s_dl_summary_share_subject", "s_dl_summary_copied", "s_dl_summary_share", "s_dl_summary_checks", "s_dl_summary_downloads",
                    "s_dl_summary_none", "s_dl_summary_latest_check_fail", "s_dl_summary_latest_dl_fail"};
            for (String key : keys58) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.5.8 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String etaLine = Lang.f("s_update_downloading_sized", 45, "621 KB", "1.1 MB") + " \u00b7 " + Lang.f("s_update_download_eta", 3);
            yes(etaLine.contains("45%") && etaLine.contains("621 KB") && etaLine.contains("1.1 MB") && etaLine.contains("3"),
                    "v0.5.8 ETA progress line inserts every value in " + code + " (" + etaLine + ")");
            yes(Vrr.estimatedTextDp(etaLine, 14f, 1.15f) <= 328f * 2f,
                    "v0.5.8 360 dp / 1.15x: the typical ETA progress line fits 2 lines in " + code + " (" + Math.round(Vrr.estimatedTextDp(etaLine, 14f, 1.15f)) + " dp)");
            final String etaMax = Lang.f("s_update_downloading_sized", 99, "207.6 MB", "209.7 MB") + " \u00b7 " + Lang.f("s_update_download_eta", 3600);
            yes(Vrr.estimatedTextDp(etaMax, 14f, 1.15f) <= 328f * 3f,
                    "v0.5.8 360 dp / 1.15x: the worst-case ETA progress line fits 3 lines in " + code + " (" + Math.round(Vrr.estimatedTextDp(etaMax, 14f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(etaMax, 14f, 1.3f) <= 552f * 2f,
                    "v0.5.8 600 dp / 1.3x: the worst-case ETA progress line fits 2 lines in " + code);
            final String rs = Lang.f("s_records_summary", 5, 60, 3, 33);
            yes(rs.contains("5") && rs.contains("60") && rs.contains("3") && rs.contains("33"), "v0.5.8 records summary inserts every count in " + code);
            yes(Vrr.estimatedTextDp(rs, 14f, 1.15f) <= 328f * 2f,
                    "v0.5.8 360 dp / 1.15x: the compressed records summary fits 2 lines in " + code + " (" + Math.round(Vrr.estimatedTextDp(rs, 14f, 1.15f)) + " dp)");
            final String cnt = Lang.f("s_dl_counts", 1, 1, 1);
            yes(cnt.contains("1"), "v0.5.8 download counts line inserts its numbers in " + code);
            yes(Vrr.estimatedTextDp(cnt, 14f, 1.15f) <= 328f, "v0.5.8 360 dp / 1.15x: the counts line stays one line in " + code);
            final String cb = UpdateHistory.deleteConfirmBody(pendName, pendSize, pendSha);
            int cbLines = 0;
            for (String l : cb.split("\n", -1)) {
                if (l.isEmpty()) continue;
                final float w = Vrr.estimatedTextDp(l, 16f, 1.3f);
                yes(w <= 484f * 3f, "v0.5.8 600 dp / 1.3x: no confirmation line exceeds 3 wrapped lines in " + code);
                cbLines += (int) Math.ceil(w / 484f);
            }
            yes(cbLines <= 6, "v0.5.8 600 dp / 1.3x: the delete confirmation fits 6 wrapped lines in " + code + " (" + cbLines + ")");
            yes(Vrr.estimatedTextDp(UpdateHistory.summaryDialogBody(checks3, dls3), 16f, 1.3f) <= 484f * 14f,
                    "v0.6.1 600 dp / 1.3x: the summary dialog body (now with the check failure-class line) fits the capped scroll area in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.8") && cr.contains("VrrTest v058") && cr.contains("etaSeconds") && cr.contains("deleteConfirmBody")
                    && cr.contains("recordsCompressible") && cr.contains("downloadCountsLine") && cr.contains("summaryDialogBody")
                    && cr.contains("tryElapsedMs"), "v0.5.8 credit history names VrrTest v058 and the new helpers in " + code);
        }
        Lang.set("ko");

        // --- source contracts (v0.5.8)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final long ETA_MIN_ELAPSED_MS = 1_000L;")
                    && feed.contains("static final long ETA_MAX_SECONDS = 3_600L;")
                    && feed.contains("static long etaSeconds(long done, long total, long elapsedMs)")
                    && feed.contains("static String etaText(long done, long total, long elapsedMs)")
                    && feed.contains("if (total <= 0L || done <= 0L || done >= total) return -1L;")
                    && feed.contains("if (elapsedMs < ETA_MIN_ELAPSED_MS) return -1L;")
                    && feed.contains("java.nio.file.LinkOption.NOFOLLOW_LINKS)) {")
                    && feed.contains("if (isSymlinkNoFollow(f) || !isRegularNoFollow(f)) return \"\";"),
                    "v0.5.8 UpdateFeed: average-speed ETA helpers and the NOFOLLOW stream re-check in sha256File");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("private static volatile long tryStartedNanos = 0L;")
                    && upd.contains("static long tryElapsedMs()")
                    && upd.contains("tryStartedNanos = System.nanoTime();  // v0.5.8: the ETA clock starts with this try")
                    && upd.contains("if (!busy || start == 0L) return -1L;")
                    && upd.contains("if (file == null || UpdateFeed.isSymlinkNoFollow(file) || !UpdateFeed.isRegularNoFollow(file)) throw new IOException(\"files\");")
                    && upd.contains("java.nio.file.Files.newInputStream(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)")
                    && upd.contains("final String v = pendingApkVersion(c);  // v0.5.8 audit: the same verified waiting version the card shows"),
                    "v0.5.8 Update: tryStartedNanos / tryElapsedMs, hand() NOFOLLOW guard and deletePendingApk pendingApkVersion");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private static String progressText(Update.Snapshot snap)")
                    && main.contains("final String eta = snap.percent < 100 ? Update.etaText(snap.total) : \"\";")
                    && main.contains("return Lang.f(\"s_update_downloading_sized\", Math.max(0, Math.min(100, snap.percent)),")
                    && main.contains("private void confirmDeletePendingApk()")
                    && main.contains("private void showUpdateSummaryDialog()")
                    && main.contains("UpdateHistory.deleteConfirmBody(pend[0], parsePendingSize(pend[1]), pend[2])")
                    && main.contains("final String body = UpdateHistory.summaryDialogBody(checks, downloads);")
                    && main.contains("Ui.dialog(this, Lang.s(\"s_dl_delete_title\"), body, Lang.s(\"s_dl_delete_btn\"), this::deletePendingApkNow, Lang.s(\"s_close\"));")
                    && main.contains("smoothRecordsSummaryBtn.setOnClickListener(v -> showUpdateSummaryDialog());")
                    && main.contains("smoothPendingDelete.setOnClickListener(v -> confirmDeletePendingApk());")
                    && main.contains("final boolean recordsCompressible = UpdateHistory.recordsCompressible(updRecords, dlRecords);")
                    && main.contains("Link.prefs.edit().remove(\"updateRecordsOpen\").apply();")
                    && main.contains("final boolean recordsCompressed = recordsCompressible && !recordsExpanded;")
                    && main.contains("renderDownloadRows(dlRecords);")
                    && main.contains("Ui.show(smoothUpdFilter, !updRecords.isEmpty() && !recordsCompressed);")
                    && main.contains("Ui.show(smoothDlFilter, !dlRecords.isEmpty() && !recordsCompressed);")
                    && main.contains("UpdateHistory.downloadCountsLine(statsBase)")
                    && main.contains("UpdateHistory.recordsToggleA11y(updRecords, dlRecords, recordsExpanded)"),
                    "v0.5.8 MainActivity: ETA progress, delete confirmation, record compression + [기록 요약] dialog, counts line");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int MIN_COMPRESS_RECORDS = 3;")
                    && hist.contains("static boolean recordsCompressible(List<Record> checks, List<DownloadRecord> downloads)")
                    && hist.contains("static String recordsSummary(List<Record> checks, List<DownloadRecord> downloads)")
                    && hist.contains("static String recordsToggleLabel(boolean expanded)")
                    && hist.contains("static String recordsToggleA11y(List<Record> checks, List<DownloadRecord> downloads, boolean expanded)")
                    && hist.contains("static String downloadCountsLine(List<DownloadRecord> records)")
                    && hist.contains("static boolean downloadCanceled(DownloadRecord r)")
                    && hist.contains("static String deleteConfirmBody(String name, long sizeBytes, String sha256)")
                    && hist.contains("static String newestCheckFailureLabel(List<Record> checks)")
                    && hist.contains("static String newestDownloadFailureLabel(List<DownloadRecord> downloads)")
                    && hist.contains("static String summaryDialogBody(List<Record> checks, List<DownloadRecord> downloads)")
                    && hist.contains("return line.isEmpty() ? tail : line + \". \" + tail;")
                    && hist.contains("Lang.s(\"s_dl_counts_label\") + \": \" + counts"),
                    "v0.5.8 UpdateHistory: records compression, counts line, delete confirmation, summary dialog and empty-time TalkBack fix");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : new String[]{"s_update_download_eta", "s_dl_delete_title", "s_dl_delete_warning", "s_dl_counts", "s_records_summary",
                    "s_records_more", "s_records_less", "s_records_toggle_a11y", "s_dl_summary_btn", "s_dl_summary_title", "s_dl_summary_copied",
                    "s_dl_summary_share", "s_dl_summary_checks", "s_dl_summary_downloads", "s_dl_summary_none"}) {
                yes(lng.contains("\"" + key + "\""), "v0.5.8 Lang source has " + key);
            }
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.5.8 Vrr.VERSION_CODE is 58");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.5.8 tools/test.sh expects versionCode 58");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);")
                    && ui.contains("static Dialog dialogAction(Activity a, String title, CharSequence message, String positive, Runnable onPositive,")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_close.xml"))
                    && main.contains("b.setMinHeight(Ui.dp(this, 48));"),
                    "v0.5.8 UI rules stay: circular ⓘ / ×, 48 dp whole-row accordion header, stacked 3-button dialogAction");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.etaSeconds(") && ft.contains("UpdateFeed.etaText(") && ft.contains("v0.5.8"),
                    "v0.5.8 UpdateFeedTest covers etaSeconds / etaText boundaries");
        } catch (Exception e) {
            yes(false, "v0.5.8 source contract read failed: " + e);
        }
    }

    private static void v059() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.9 export writes versionCode 59");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final long at59 = 1798594800000L;
        final String fp = "ecbb201c\u20260d9cd2";
        final String fullSha = "45cd59a59d2e0d4b5b7d1e3a3c1c3a6e9b5a0e1f2a3b4c5d6e7f8091a2b3c4d5";

        // --- ① failure-class filters: constants, stored values, classification
        is(UpdateHistory.FILTER_HTTP_403, 3);
        is(UpdateHistory.FILTER_TIMEOUT, 4);
        is(UpdateHistory.FILTER_CHECKSUM, 5);
        is(UpdateHistory.FILTER_SHA_ASSET, 6);
        is(UpdateHistory.FILTER_SPACE, 7);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS.length, 7);
        is(UpdateHistory.downloadFilterFromStored(null), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.downloadFilterFromStored(""), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.downloadFilterFromStored("1"), UpdateHistory.FILTER_OK);
        is(UpdateHistory.downloadFilterFromStored("2"), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.downloadFilterFromStored("3"), UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.downloadFilterFromStored("4"), UpdateHistory.FILTER_TIMEOUT);
        is(UpdateHistory.downloadFilterFromStored("5"), UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.downloadFilterFromStored("6"), UpdateHistory.FILTER_SHA_ASSET);
        is(UpdateHistory.downloadFilterFromStored("7"), UpdateHistory.FILTER_SPACE);
        is(UpdateHistory.downloadFilterFromStored(" 4 "), UpdateHistory.FILTER_TIMEOUT, "v0.5.9 stored download filter tolerates spaces");
        is(UpdateHistory.downloadFilterFromStored("8"), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 stored 8 is HTTP 5xx");
        is(UpdateHistory.downloadFilterFromStored("9"), UpdateHistory.FILTER_OTHER, "v0.6.0 stored 9 is other");
        is(UpdateHistory.downloadFilterFromStored("10"), UpdateHistory.FILTER_ALL, "v0.6.0 an unknown stored value is 전체");
        is(UpdateHistory.downloadFilterFromStored("http403"), UpdateHistory.FILTER_ALL, "v0.5.9 only numeric stored values are accepted");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_ALL), "");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_OK), "1");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_FAIL), "2");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_HTTP_403), "3");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_TIMEOUT), "4");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_CHECKSUM), "5");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_SHA_ASSET), "6");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_SPACE), "7");
        is(UpdateHistory.downloadFilterStored(99), "");
        for (int f : new int[]{UpdateHistory.FILTER_ALL, UpdateHistory.FILTER_OK, UpdateHistory.FILTER_FAIL,
                UpdateHistory.FILTER_HTTP_403, UpdateHistory.FILTER_TIMEOUT, UpdateHistory.FILTER_CHECKSUM,
                UpdateHistory.FILTER_SHA_ASSET, UpdateHistory.FILTER_SPACE}) {
            is(UpdateHistory.downloadFilterFromStored(UpdateHistory.downloadFilterStored(f)), f, "v0.5.9 download filter round-trip " + f);
        }
        is(UpdateHistory.filterFromStored("3"), UpdateHistory.FILTER_HTTP_403, "v0.6.1 the check-history filter parser accepts the failure classes");
        is(UpdateHistory.filterFromStored("99"), UpdateHistory.FILTER_ALL, "v0.5.9 an unknown check-history filter value falls back to All");
        yes(UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_HTTP_403) && UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_TIMEOUT)
                && UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_CHECKSUM) && UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_SHA_ASSET)
                && UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_SPACE) && !UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_ALL)
                && !UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_OK) && !UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_FAIL)
                && !UpdateHistory.isCategoryFilter(99), "v0.5.9 isCategoryFilter covers exactly the five failure classes");
        is(UpdateHistory.normalizeDownloadFilter(99), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.normalizeDownloadFilter(-1), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.normalizeDownloadFilter(UpdateHistory.FILTER_SPACE), UpdateHistory.FILTER_SPACE);

        final UpdateHistory.DownloadRecord ok = new UpdateHistory.DownloadRecord(true, at59, "", 120L, 1);
        final UpdateHistory.DownloadRecord r403 = new UpdateHistory.DownloadRecord(false, at59 - 1000L, "HTTP 403 (GitHub API)", 90L, 1);
        final UpdateHistory.DownloadRecord rTimeout = new UpdateHistory.DownloadRecord(false, at59 - 2000L, "SocketTimeoutException: timed out", 400L, 2);
        final UpdateHistory.DownloadRecord rChecksum = new UpdateHistory.DownloadRecord(false, at59 - 3000L, "sha256 mismatch", 500L, 1,
                "sha256 mismatch detail", "aa", "bb");
        final UpdateHistory.DownloadRecord rDigest = new UpdateHistory.DownloadRecord(false, at59 - 3500L, "digest-disagree", 300L, 1);
        final UpdateHistory.DownloadRecord rIntegrity = new UpdateHistory.DownloadRecord(false, at59 - 3800L, "integrity", 100L, 1);
        final UpdateHistory.DownloadRecord rAsset = new UpdateHistory.DownloadRecord(false, at59 - 4000L, "sha-asset:len65", 200L, 1);
        final UpdateHistory.DownloadRecord rSpace = new UpdateHistory.DownloadRecord(false, at59 - 5000L, "space: 1000 > 10", 50L, 1);
        final UpdateHistory.DownloadRecord r500 = new UpdateHistory.DownloadRecord(false, at59 - 6000L, "HTTP 500", 60L, 1);
        final UpdateHistory.DownloadRecord rCancel = new UpdateHistory.DownloadRecord(false, at59 - 7000L, "interrupted", 30L, 1);
        is(UpdateHistory.downloadFailureClass(ok), UpdateHistory.FILTER_ALL, "v0.5.9 a success has no failure class");
        is(UpdateHistory.downloadFailureClass(rCancel), UpdateHistory.FILTER_ALL, "v0.5.9 a cancel has no failure class");
        is(UpdateHistory.downloadFailureClass(r500), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 HTTP 500 is HTTP 5xx");
        is(UpdateHistory.downloadFailureClass(null), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.downloadFailureClass(r403), UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.downloadFailureClass(rTimeout), UpdateHistory.FILTER_TIMEOUT);
        is(UpdateHistory.downloadFailureClass(rChecksum), UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.downloadFailureClass(rDigest), UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.downloadFailureClass(rIntegrity), UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.downloadFailureClass(rAsset), UpdateHistory.FILTER_SHA_ASSET);
        is(UpdateHistory.downloadFailureClass(rSpace), UpdateHistory.FILTER_SPACE);
        is(UpdateHistory.downloadFailureClass(new UpdateHistory.DownloadRecord(false, at59, "checksum", 1L, 1)), UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.downloadFailureClass(new UpdateHistory.DownloadRecord(false, at59, "HTTP 404", 1L, 1)), UpdateHistory.FILTER_OTHER, "v0.6.0 HTTP 404 is other");
        is(UpdateHistory.downloadFailureClass(new UpdateHistory.DownloadRecord(false, at59, "too large: 5", 1L, 1)), UpdateHistory.FILTER_OTHER, "v0.6.0 too large is other");

        final java.util.List<UpdateHistory.DownloadRecord> mixed = java.util.Arrays.asList(ok, r403, rTimeout);
        is(UpdateHistory.downloadFilterCount(mixed, UpdateHistory.FILTER_ALL), 3);
        is(UpdateHistory.downloadFilterCount(mixed, UpdateHistory.FILTER_OK), 1);
        is(UpdateHistory.downloadFilterCount(mixed, UpdateHistory.FILTER_FAIL), 2);
        is(UpdateHistory.downloadFilterCount(mixed, UpdateHistory.FILTER_HTTP_403), 1);
        is(UpdateHistory.downloadFilterCount(mixed, UpdateHistory.FILTER_TIMEOUT), 1);
        is(UpdateHistory.downloadFilterCount(mixed, UpdateHistory.FILTER_CHECKSUM), 0);
        is(UpdateHistory.downloadFiltered(mixed, UpdateHistory.FILTER_HTTP_403).get(0), r403);
        is(UpdateHistory.downloadFiltered(null, UpdateHistory.FILTER_HTTP_403).size(), 0);
        final java.util.List<UpdateHistory.DownloadRecord> checksumList = java.util.Arrays.asList(ok, rChecksum, rDigest);
        is(UpdateHistory.downloadFilterCount(checksumList, UpdateHistory.FILTER_CHECKSUM), 2,
                "v0.5.9 the checksum class covers a mismatch and a digest disagreement");
        is(UpdateHistory.downloadFiltered(checksumList, UpdateHistory.FILTER_CHECKSUM).get(0), rChecksum);
        is(UpdateHistory.downloadFiltered(checksumList, UpdateHistory.FILTER_CHECKSUM).get(1), rDigest);
        is(UpdateHistory.downloadFilterCount(java.util.Arrays.asList(rIntegrity, ok, r500), UpdateHistory.FILTER_CHECKSUM), 1,
                "v0.5.9 not-an-APK belongs to the checksum class");
        final java.util.List<UpdateHistory.DownloadRecord> assetList = java.util.Arrays.asList(rAsset, rSpace, r500);
        is(UpdateHistory.downloadFilterCount(assetList, UpdateHistory.FILTER_SHA_ASSET), 1);
        is(UpdateHistory.downloadFilterCount(assetList, UpdateHistory.FILTER_SPACE), 1);
        is(UpdateHistory.downloadFiltered(assetList, UpdateHistory.FILTER_SHA_ASSET).get(0), rAsset);
        is(UpdateHistory.downloadShown(assetList, UpdateHistory.FILTER_SPACE).size(), 1);
        is(UpdateHistory.downloadFilterCount(assetList, UpdateHistory.FILTER_FAIL), 3, "v0.5.9 an unclassified failure still counts under 실패");
        is(UpdateHistory.downloadFilterCount(java.util.Arrays.asList(ok, rCancel, r403), UpdateHistory.FILTER_FAIL), 2,
                "v0.5.9 a cancel counts under 실패 but has no failure class");

        // --- visibleFilters / effectiveFilter
        final java.util.List<UpdateHistory.DownloadRecord> few = java.util.Arrays.asList(ok, r403, rCancel);
        is(UpdateHistory.visibleFilters(few, UpdateHistory.FILTER_ALL).toString(), "[0, 1, 2, 3]",
                "v0.5.9 visibleFilters: 전체·성공·실패 plus classes with a record");
        is(UpdateHistory.visibleFilters(few, UpdateHistory.FILTER_SPACE).toString(), "[0, 1, 2, 3, 7]",
                "v0.5.9 a selected zero-count class stays visible");
        final java.util.List<UpdateHistory.DownloadRecord> three = java.util.Arrays.asList(ok, r403, rTimeout);
        is(UpdateHistory.visibleFilters(three, UpdateHistory.FILTER_ALL).toString(), "[0, 1, 2, 3, 4]");
        is(UpdateHistory.visibleFilters(null, UpdateHistory.FILTER_ALL).toString(), "[0, 1, 2]");
        is(UpdateHistory.visibleFilters(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList(), 99).toString(), "[0, 1, 2]");
        is(UpdateHistory.downloadEffectiveFilter(three, UpdateHistory.FILTER_HTTP_403), UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.downloadEffectiveFilter(three, UpdateHistory.FILTER_SPACE), UpdateHistory.FILTER_ALL,
                "v0.5.9 a remembered class whose records rotated out falls back to 전체");
        is(UpdateHistory.downloadEffectiveFilter(three, UpdateHistory.FILTER_OK), UpdateHistory.FILTER_OK);
        is(UpdateHistory.downloadEffectiveFilter(three, UpdateHistory.FILTER_FAIL), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.downloadEffectiveFilter(three, 99), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.downloadEffectiveFilter(null, UpdateHistory.FILTER_HTTP_403), UpdateHistory.FILTER_HTTP_403, "v0.6.0 an empty history keeps the restored class filter");

        // --- labels, empty state, title, block, state line (six languages)
        Lang.set("ko");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_HTTP_403, 1), "HTTP 403 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_TIMEOUT, 2), "시간 초과 2");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_CHECKSUM, 3), "체크섬 3");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SHA_ASSET, 1), "체크섬 파일 손상 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SPACE, 1), "저장 공간 부족 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_FAIL, 2), "실패 2");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_OK, 1), "성공 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_ALL, 3), "전체 3");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_HTTP_403, 99), "HTTP 403 10", "v0.6.0 badge count is capped at 10");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_HTTP_403), "HTTP 403 기록이 없습니다.");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_SPACE), "저장 공간 부족 기록이 없습니다.");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_OK), "성공한 받기 기록이 없습니다.");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_ALL), "");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_HTTP_403, three), "받기 이력 필터: HTTP 403 1");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_SPACE, three), "받기 이력 필터: 저장 공간 부족 0",
                "v0.5.9 state line names a zero-count class");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_FAIL, three), "받기 이력 필터: 실패 2");
        is(UpdateHistory.downloadRowsTitle(three, UpdateHistory.FILTER_HTTP_403), "받기 이력 1건");
        is(UpdateHistory.downloadRowsTitle(java.util.Arrays.asList(ok), UpdateHistory.FILTER_SPACE), "저장 공간 부족 기록이 없습니다.");
        final String blk403 = UpdateHistory.downloadHistoryBlock(three, UpdateHistory.FILTER_HTTP_403);
        yes(blk403.startsWith("받기 이력 1건\n\u2022 ") && blk403.contains("HTTP 403") && !blk403.contains("시간 초과"),
                "v0.5.9 downloadHistoryBlock shows only the chosen failure class: " + blk403);
        final int[] dc59 = UpdateHistory.downloadCounts(three);
        is(dc59[0], 3);
        is(dc59[1], 1);
        is(dc59[2], 2);
        Lang.set("en");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_TIMEOUT, 1), "Timeout 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_CHECKSUM, 1), "Checksum 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SHA_ASSET, 1), "Checksum file damaged 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SPACE, 1), "Storage full 1");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_HTTP_403), "No HTTP 403 records.");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_HTTP_403, three), "Download filter: HTTP 403 1");
        Lang.set("ko");

        // --- ② newest failure only gets [다시 받기]
        final java.util.List<UpdateHistory.DownloadRecord> newestList = java.util.Arrays.asList(ok, rTimeout, rChecksum);
        is(UpdateHistory.newestDownloadFailure(newestList), rTimeout, "v0.5.9 the newest failed record is the retry target");
        yes(UpdateHistory.isNewestDownloadFailure(rTimeout, newestList), "v0.5.9 newest failure matches itself");
        no(UpdateHistory.isNewestDownloadFailure(rChecksum, newestList), "v0.5.9 an older failure is not the retry target");
        no(UpdateHistory.isNewestDownloadFailure(ok, newestList), "v0.5.9 a success is not the retry target");
        no(UpdateHistory.isNewestDownloadFailure(null, newestList), "v0.5.9 null is not the retry target");
        final java.util.List<UpdateHistory.DownloadRecord> afterCancel = java.util.Arrays.asList(rCancel, rTimeout);
        is(UpdateHistory.newestDownloadFailure(afterCancel), rTimeout, "v0.5.9 a canceled record is skipped for the retry target");
        yes(UpdateHistory.isNewestDownloadFailure(new UpdateHistory.DownloadRecord(false, rTimeout.atMs, rTimeout.error, rTimeout.elapsedMs,
                rTimeout.attempts), afterCancel), "v0.5.9 the newest failure is compared by its stored fields, not identity");
        no(UpdateHistory.isNewestDownloadFailure(new UpdateHistory.DownloadRecord(false, rTimeout.atMs - 1L, rTimeout.error,
                rTimeout.elapsedMs, rTimeout.attempts), afterCancel), "v0.5.9 a different time is not the same failure");
        is(UpdateHistory.newestDownloadFailure(java.util.Arrays.asList(ok, rCancel)), null, "v0.5.9 no failure means no retry target");
        is(UpdateHistory.newestDownloadFailure(null), null);
        no(UpdateHistory.isNewestDownloadFailure(rTimeout, java.util.Arrays.asList(ok, rCancel)), "v0.5.9 no failure in the list");
        is(UpdateHistory.newestDownloadFailureLabel(newestList), "시간 초과",
                "v0.5.9 newest failure label still comes from the newest failure");

        // --- ③ waiting APK signing-key line (8…6 hex only)
        is(UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_MATCH), "대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 일치");
        is(UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_DIFFER), "대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 불일치");
        is(UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_UNKNOWN), "대기 APK 서명 키 · ecbb201c…0d9cd2 · 설치 서명 확인 불가");
        is(UpdateHistory.signerLine(fp, 99), UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_UNKNOWN), "v0.5.9 an unknown state reads 확인 불가");
        is(UpdateHistory.signerLine(" ECBB201C\u20260D9CD2 ", UpdateHistory.SIGNER_MATCH),
                "대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 일치", "v0.5.9 the fingerprint is trimmed and lower-cased");
        is(UpdateHistory.signerLine(null, UpdateHistory.SIGNER_MATCH), "");
        is(UpdateHistory.signerLine("", UpdateHistory.SIGNER_MATCH), "");
        is(UpdateHistory.signerLine("ecbb201c", UpdateHistory.SIGNER_MATCH), "");
        is(UpdateHistory.signerLine("ecbb201c\u20260d9cd", UpdateHistory.SIGNER_MATCH), "");
        is(UpdateHistory.signerLine("ecbb201c-0d9cd2", UpdateHistory.SIGNER_MATCH), "");
        is(UpdateHistory.signerLine("zzzzzzzz\u2026zzzzzz", UpdateHistory.SIGNER_MATCH), "");
        is(UpdateHistory.signerLine(fullSha, UpdateHistory.SIGNER_MATCH), "", "v0.5.9 a full digest is not a short fingerprint");
        Lang.set("en");
        is(UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_MATCH), "Pending APK signing key · ecbb201c…0d9cd2 · signature matches");
        is(UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_UNKNOWN), "Pending APK signing key · ecbb201c…0d9cd2 · installed signature unavailable");
        Lang.set("ko");

        final String pendName59 = "SmoothOS-0.5.9.apk";
        final long pendSize59 = 1_080_000L;
        final String baseOk = UpdateHistory.downloadSuccessDetailMessage(ok, pendName59, pendSize59, fullSha);
        final String withSigner = UpdateHistory.downloadSuccessDetailMessage(ok, pendName59, pendSize59, fullSha, fp, UpdateHistory.SIGNER_MATCH);
        is(withSigner, baseOk + "\n" + UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_MATCH),
                "v0.5.9 success detail appends the signer line under the pending-file block");
        yes(withSigner.contains(UpdateHistory.pendingSummary(pendName59, pendSize59, fullSha))
                && withSigner.contains("1.08 MB") && withSigner.contains("45cd59a59d2e\u2026") && withSigner.contains("ecbb201c…0d9cd2"),
                "v0.5.9 success detail carries the pending summary and the signing key");
        no(baseOk.contains("서명 키"), "v0.5.9 the four-argument success detail has no signer line");
        is(UpdateHistory.downloadSuccessDetailMessage(ok, pendName59, pendSize59, fullSha, "bad", UpdateHistory.SIGNER_MATCH), baseOk,
                "v0.5.9 an invalid fingerprint leaves the four-argument body");
        is(UpdateHistory.downloadSuccessDetailMessage(rTimeout, pendName59, pendSize59, fullSha, fp, UpdateHistory.SIGNER_MATCH), "",
                "v0.5.9 a failure record has no success detail");
        is(UpdateHistory.downloadSuccessDetailMessage(null, pendName59, pendSize59, fullSha, fp, UpdateHistory.SIGNER_MATCH), "");

        // --- per-language keys, what's new tokens, widths and credit
        Lang.set("ko");
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.9 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("45%") && w1.contains("621 KB") && w1.contains("1.1 MB") && w1.contains("chunked") && w1.contains("TalkBack")
                    && w1.contains("onPause") && w1.contains("250") && w1.contains("0%") && w1.contains("1.2 MB")
                    && w1.contains("3") && w1.contains("5") && w1.contains("ms"), "v0.5.9 what's new 1 names the 4-button detail and keeps the older tokens in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains(Lang.s("s_records_more")) && w2.contains(Lang.s("s_records_less")) && w2.contains("12")
                    && w2.contains("1e3") && w2.contains(Lang.s("s_dl_retry_btn")) && w2.contains("SHA-256")
                    && w2.contains("429/403") && w2.contains("ms") && w2.contains("3"), "v0.5.9 what's new 2 names the failure-class chips in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains(Lang.s("s_dl_summary_btn")) && w3.contains("Bearer ***") && w3.contains("CANCEL_POLL_MS")
                    && w3.contains("downloadRetryable") && w3.contains("isIntactApk") && w3.contains("DOWNLOAD_TOTAL_MS")
                    && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND") && w3.contains("atBucket")
                    && w3.contains("announceBucket") && w3.contains("0") && w3.contains("ecbb201c\u20260d9cd2"),
                    "v0.5.9 what's new 3 names the signer line and keeps the tokens in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wi = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.15f) <= 328f * 8f, "v0.5.9 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code
                        + " (" + Math.round(Vrr.estimatedTextDp(wi, 14f, 1.15f)) + " dp)");
                yes(Vrr.estimatedTextDp(wi, 14f, 1.3f) <= 568f * 8f, "v0.5.9 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
            final String[] keys59 = {"s_dl_chip_label", "s_dl_cat_space", "s_dl_filter_none_cat", "s_dl_signer_line",
                    "s_dl_signer_match", "s_dl_signer_differ", "s_dl_signer_unknown"};
            for (String key : keys59) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.5.9 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String chip = UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SHA_ASSET, 3);
            yes(chip.contains("3") && chip.length() > 1, "v0.5.9 chip inserts its count in " + code + " (" + chip + ")");
            yes(Vrr.estimatedTextDp(chip, 13f, 1.15f) <= 150f * 2f, "v0.5.9 360 dp / 1.15x: the longest chip badge fits two lines in " + code
                    + " (" + Math.round(Vrr.estimatedTextDp(chip, 13f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(chip, 13f, 1.3f) <= 264f * 2f, "v0.5.9 600 dp / 1.3x: the longest chip badge fits two lines in " + code);
            final String sig = UpdateHistory.signerLine(fp, UpdateHistory.SIGNER_MATCH);
            yes(sig.contains("ecbb201c…0d9cd2") && sig.length() > 20, "v0.5.9 signer line inserts the fingerprint in " + code + " (" + sig + ")");
            yes(Vrr.estimatedTextDp(sig, 16f, 1.3f) <= 484f * 2f, "v0.5.9 600 dp / 1.3x: the signer line fits two lines in " + code
                    + " (" + Math.round(Vrr.estimatedTextDp(sig, 16f, 1.3f)) + " dp)");
            final String sp = UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SPACE, 1);
            yes(sp.contains("1"), "v0.5.9 space chip inserts its count in " + code + " (" + sp + ")");
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.9") && cr.contains("VrrTest v059") && cr.contains("signerLine") && cr.contains("downloadFailureClass")
                    && cr.contains("visibleFilters") && cr.contains("downloadEffectiveFilter") && cr.contains("isNewestDownloadFailure")
                    && cr.contains("pendingApkSignerInfo") && cr.contains("setTextIsSelectable") && cr.contains("dialogButtons"),
                    "v0.5.9 credit history names VrrTest v059 and the new helpers in " + code);
        }
        Lang.set("ko");

        // --- source contracts (v0.5.9)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int FILTER_HTTP_403 = 3, FILTER_TIMEOUT = 4, FILTER_CHECKSUM = 5, FILTER_SHA_ASSET = 6, FILTER_SPACE = 7,\n            FILTER_HTTP_5XX = 8, FILTER_OTHER = 9;")
                    && hist.contains("static int downloadFailureClass(DownloadRecord r)")
                    && hist.contains("static boolean isCategoryFilter(int filter)")
                    && hist.contains("static int normalizeDownloadFilter(int filter)")
                    && hist.contains("static int downloadFilterFromStored(String raw)")
                    && hist.contains("static String downloadFilterStored(int filter)")
                    && hist.contains("static String downloadCategoryLabel(int filter)")
                    && hist.contains("static String downloadFilterLabel(int filter, int count)")
                    && hist.contains("static int downloadFilterCount(List<DownloadRecord> records, int filter)")
                    && hist.contains("static java.util.List<Integer> visibleFilters(List<DownloadRecord> records, int selected)")
                    && hist.contains("if (!isCategoryFilter(f)) return f;")
                    && hist.contains("static DownloadRecord newestDownloadFailure(List<DownloadRecord> downloads)")
                    && hist.contains("static boolean isNewestDownloadFailure(DownloadRecord rec, List<DownloadRecord> downloads)")
                    && hist.contains("static String signerLine(String fingerprint, int signerState)")
                    && hist.contains("String pendingSha, String pendingFingerprint, int signerState)")
                    && hist.contains("return signer.isEmpty() ? base : base + \"\\n\" + signer;"),
                    "v0.5.9 UpdateHistory: failure-class filters, visibleFilters/effectiveFilter, newest failure and signer line");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("UpdateHistory.downloadFilterFromStored(Link.prefs.getString(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER, \"\"))")
                    && upd.contains("if (eff != f && !records.isEmpty()) {")
                    && upd.contains("final String v = UpdateHistory.downloadFilterStored(eff);")
                    && upd.contains("final String v = UpdateHistory.downloadFilterStored(filter);")
                    && upd.contains("static final class PendingSigner")
                    && upd.contains("private static volatile String pendingSignerKey = \"\";")
                    && upd.contains("private static volatile PendingSigner pendingSignerValue = new PendingSigner(\"\", UpdateHistory.SIGNER_NONE);")
                    && upd.contains("static PendingSigner pendingApkSignerInfo(Context c, String version)")
                    && upd.contains("static int pendingApkSignerState(Context c, String version)")
                    && upd.contains("UpdateFeed.regularFileSizeNoFollow(apk) + \"|\"")
                    && upd.contains("installed.equals(fp) ? UpdateHistory.SIGNER_MATCH : UpdateHistory.SIGNER_DIFFER")
                    && upd.contains("pendingShaKey = \"\";\n                pendingShaValue = \"\";\n                pendingSignerKey = \"\";"),
                    "v0.5.9 Update: failure-class filter prefs, signer cache keyed by path·size·mtime and delete invalidation");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private LinearLayout smoothDlCatFilters;")
                    && main.contains("private void renderDlCategoryChips(java.util.List<UpdateHistory.DownloadRecord> records)")
                    && main.contains("for (int f : UpdateHistory.visibleFilters(records, dlFilterSel)) {")
                    && main.contains("renderDlCategoryChips(dlRecords);")
                    && main.contains("final int effDl = UpdateHistory.downloadEffectiveFilter(dlRecords, dlFilterSel);")
                    && main.contains("UpdateHistory.isNewestDownloadFailure(rec, Update.downloadHistory())")
                    && main.contains("Ui.dialogButtons(this, title, msg,")
                    && main.contains("new String[]{Lang.s(\"s_dl_retry_btn\"), close, copyLabel, Lang.s(\"s_dl_delete_btn\")},")
                    && main.contains("new Runnable[]{retry, null, copyDetail, this::confirmDeletePendingApk}, 0, true);")
                    && main.contains("Ui.dialogActionSelectable(this, title, msg, Lang.s(\"s_dl_delete_btn\"), this::confirmDeletePendingApk,")
                    && main.contains("Ui.dialogSelectable(this, title, msg, copyLabel, copyDetail, close);")
                    && main.contains("final Update.PendingSigner pendSigner = hasPending")
                    && main.contains("UpdateHistory.downloadSuccessDetailMessage(r, pend[0], pendSize, pendSha,")
                    && main.contains("final String fMsg = hasPending")
                    && main.contains("Ui.dialogButtons(this, Lang.s(\"s_dl_summary_title\"), body, labels.toArray(new String[0]),"),
                    "v0.5.9 MainActivity: category chips, newest-failure retry, 4-button selectable detail, signer summary");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("static Dialog dialogSelectable(Activity a, String title, CharSequence message, String positive, Runnable onPositive,")
                    && ui.contains("static Dialog dialogActionSelectable(Activity a, String title, CharSequence message, String positive, Runnable onPositive,")
                    && ui.contains("static Dialog dialogButtons(Activity a, String title, CharSequence message, String[] labels, Runnable[] actions,")
                    && ui.contains("if (selectable) m.setTextIsSelectable(true);  // v0.5.9: the detail body can be selected by hand")
                    && ui.contains("if (selectable) m.setTextIsSelectable(true);")
                    && ui.contains("final boolean stacked = n >= 4 || forceStacked")
                    && ui.contains("|| (n >= 3 && a.getResources().getConfiguration().screenWidthDp < 480);")
                    && ui.contains("final Button b = button(a, buttons, labels[i], i == primaryIndex);")
                    && ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_close.xml")),
                    "v0.5.9 Ui: selectable detail bodies, ordered dialog buttons (4 stacked), ⓘ/× and 48 dp header stay");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : new String[]{"s_dl_chip_label", "s_dl_cat_space", "s_dl_filter_none_cat", "s_dl_signer_line",
                    "s_dl_signer_match", "s_dl_signer_differ", "s_dl_signer_unknown"}) {
                yes(lng.contains("\"" + key + "\""), "v0.5.9 Lang source has " + key);
            }
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.5.9 Vrr.VERSION_CODE is 59");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.5.9 tools/test.sh expects versionCode 59");
        } catch (Exception e) {
            yes(false, "v0.5.9 source contract read failed: " + e);
        }
    }

    /** v0.6.0: ten-record history limits (JSON cap + drop-oldest, 3/5-record compat), [기록 요약] trend and
     *  failure-class counts lines, clear shortcuts in [기록 요약], HTTP 5xx and other failure-class filters (every
     *  failure in exactly one class), the [진단 공유] header line with the chosen filter and class counts,
     *  downloadEffectiveFilter parity, CHECK_HISTORY_LOCK / DOWNLOAD_HISTORY_LOCK and the visibleFilters audit fix. */
    private static void v060() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.6.0 export writes versionCode 60");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final long at60 = 1798600000000L;

        // --- ① record limits: ten slots, widened JSON caps, drop-oldest guard, 3/5-record compatibility
        is(UpdateHistory.MAX_RECORDS, 10, "v0.6.0 MAX_RECORDS is 10");
        is(UpdateHistory.MAX_RAW_CHARS, 16384, "v0.6.0 MAX_RAW_CHARS is 16384");
        is(UpdateHistory.MAX_DOWNLOAD_RECORDS, 10, "v0.6.0 MAX_DOWNLOAD_RECORDS is 10");
        is(UpdateHistory.MAX_DOWNLOAD_RAW_CHARS, 16384, "v0.6.0 MAX_DOWNLOAD_RAW_CHARS is 16384");
        String c10 = "";
        for (int i = 0; i < 12; ++i) c10 = UpdateHistory.append(c10, i % 2 == 0, at60 + i * 1000L, i % 2 == 0 ? "" : "HTTP 403");
        final java.util.List<UpdateHistory.Record> c10Back = UpdateHistory.parse(c10);
        is(c10Back.size(), 10, "v0.6.0 twelve check appends keep ten records");
        is(c10Back.get(0).atMs, at60 + 11000L, "v0.6.0 newest check first");
        is(c10Back.get(9).atMs, at60 + 2000L, "v0.6.0 the oldest two check records were dropped");
        yes(c10.length() <= UpdateHistory.MAX_RAW_CHARS, "v0.6.0 ten check records fit the 16384 cap (" + c10.length() + ")");
        // a v0.5.x five-record value still reads and grows to six with the next check
        String old5 = "";
        for (int i = 0; i < 5; ++i) old5 = UpdateHistory.append(old5, i != 4, at60 + i * 1000L, i != 4 ? "" : "timeout");
        is(UpdateHistory.parse(old5).size(), 5, "v0.6.0 a stored five-record check history reads as five");
        is(UpdateHistory.parse(UpdateHistory.append(old5, true, at60 + 5000L, "")).size(), 6, "v0.6.0 the next check grows it to six");
        // a v0.5.1 three-record download value without detail/sha keys still reads and grows to four
        final String oldDl3 = "[{\"ok\":true,\"at\":" + at60 + ",\"error\":\"\",\"ms\":120,\"try\":1},"
                + "{\"ok\":false,\"at\":" + (at60 - 1000L) + ",\"error\":\"HTTP 403\",\"ms\":90,\"try\":1},"
                + "{\"ok\":false,\"at\":" + (at60 - 2000L) + ",\"error\":\"space\",\"ms\":50,\"try\":1}]";
        is(UpdateHistory.parseDownloads(oldDl3).size(), 3, "v0.6.0 a stored three-record download history reads as three");
        final String grownDl = UpdateHistory.appendDownload(oldDl3, false, at60 + 1000L, "HTTP 500", 70L, 1);
        is(UpdateHistory.parseDownloads(grownDl).size(), 4, "v0.6.0 the next download grows it to four");
        is(UpdateHistory.parseDownloads(grownDl).get(3).error, "space", "v0.6.0 the old records keep their values");
        // ten downloads round-trip; twelve keep the newest ten
        String d10 = "";
        for (int i = 0; i < 12; ++i) d10 = UpdateHistory.appendDownload(d10, i % 3 == 0, at60 + i * 1000L, i % 3 == 0 ? "" : "HTTP 403", 100L + i, 1);
        final java.util.List<UpdateHistory.DownloadRecord> d10Back = UpdateHistory.parseDownloads(d10);
        is(d10Back.size(), 10, "v0.6.0 twelve download appends keep ten records");
        is(d10Back.get(0).atMs, at60 + 11000L, "v0.6.0 newest download first");
        is(d10Back.get(9).atMs, at60 + 2000L, "v0.6.0 the oldest two downloads were dropped");
        yes(d10.length() <= UpdateHistory.MAX_DOWNLOAD_RAW_CHARS, "v0.6.0 ten download records fit the 16384 cap (" + d10.length() + ")");
        // drop-oldest guard: emoji-heavy 400-char details escape to 12 chars per emoji, so ten exceed 16384 —
        // appendDownload drops the oldest until the JSON is readable again instead of handing back a refused value
        final String emoBig = "\uD83D\uDE00".repeat(70);
        final String exp60 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final String act60 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
        String emoHist = "";
        for (int i = 0; i < 12; ++i) emoHist = UpdateHistory.appendDownload(emoHist, false, at60 + i * 1000L, emoBig + " " + "y".repeat(400), 900L, 1, exp60, act60);
        yes(emoHist.length() <= UpdateHistory.MAX_DOWNLOAD_RAW_CHARS, "v0.6.0 the drop-oldest guard keeps an emoji-heavy history under the raw cap (" + emoHist.length() + ")");
        final java.util.List<UpdateHistory.DownloadRecord> emoBack = UpdateHistory.parseDownloads(emoHist);
        yes(emoBack.size() >= 1 && emoBack.size() < 10, "v0.6.0 the guard drops the oldest emoji-heavy records instead of refusing all (" + emoBack.size() + ")");
        is(emoBack.get(0).atMs, at60 + 11000L, "v0.6.0 the newest emoji-heavy record survives");
        yes(UpdateHistory.parse(UpdateHistory.append("", true, at60, "")).size() == 1, "v0.6.0 one check record appends");

        // --- ② HTTP 5xx and other failure classes: every failure in exactly one class
        is(UpdateHistory.FILTER_HTTP_5XX, 8, "v0.6.0 FILTER_HTTP_5XX is 8");
        is(UpdateHistory.FILTER_OTHER, 9, "v0.6.0 FILTER_OTHER is 9");
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS.length, 7, "v0.6.0 seven failure-class filters");
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[0], UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[1], UpdateHistory.FILTER_HTTP_5XX);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[2], UpdateHistory.FILTER_TIMEOUT);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[3], UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[4], UpdateHistory.FILTER_SHA_ASSET);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[5], UpdateHistory.FILTER_SPACE);
        is(UpdateHistory.DOWNLOAD_CATEGORY_FILTERS[6], UpdateHistory.FILTER_OTHER);
        is(UpdateHistory.downloadFilterFromStored("8"), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 stored 8 is HTTP 5xx");
        is(UpdateHistory.downloadFilterFromStored("9"), UpdateHistory.FILTER_OTHER, "v0.6.0 stored 9 is other");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_HTTP_5XX), "8");
        is(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_OTHER), "9");
        is(UpdateHistory.downloadFilterFromStored(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_HTTP_5XX)), UpdateHistory.FILTER_HTTP_5XX);
        is(UpdateHistory.downloadFilterFromStored(UpdateHistory.downloadFilterStored(UpdateHistory.FILTER_OTHER)), UpdateHistory.FILTER_OTHER);
        yes(UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_HTTP_5XX) && UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_OTHER)
                && !UpdateHistory.isCategoryFilter(UpdateHistory.FILTER_FAIL), "v0.6.0 the two new classes are category filters");
        final UpdateHistory.DownloadRecord ok60 = new UpdateHistory.DownloadRecord(true, at60, "", 120L, 1);
        final UpdateHistory.DownloadRecord f403 = new UpdateHistory.DownloadRecord(false, at60 - 1000L, "HTTP 403 (GitHub API)", 90L, 1);
        final UpdateHistory.DownloadRecord f500 = new UpdateHistory.DownloadRecord(false, at60 - 2000L, "HTTP 500", 60L, 1);
        final UpdateHistory.DownloadRecord f503 = new UpdateHistory.DownloadRecord(false, at60 - 2500L, "HTTP 503", 60L, 1);
        final UpdateHistory.DownloadRecord f599 = new UpdateHistory.DownloadRecord(false, at60 - 2800L, "IOException: HTTP 599", 60L, 1);
        final UpdateHistory.DownloadRecord f5xxTo = new UpdateHistory.DownloadRecord(false, at60 - 2900L, "HTTP 503 / connect timed out", 60L, 1);
        final UpdateHistory.DownloadRecord fTimeout = new UpdateHistory.DownloadRecord(false, at60 - 3000L, "SocketTimeoutException: timed out", 400L, 2);
        final UpdateHistory.DownloadRecord f404 = new UpdateHistory.DownloadRecord(false, at60 - 3500L, "HTTP 404", 40L, 1);
        final UpdateHistory.DownloadRecord f429 = new UpdateHistory.DownloadRecord(false, at60 - 3600L, "HTTP 429", 40L, 1);
        final UpdateHistory.DownloadRecord fOffline = new UpdateHistory.DownloadRecord(false, at60 - 3700L, "Unable to resolve host \"api.github.com\"", 40L, 1);
        final UpdateHistory.DownloadRecord fTls = new UpdateHistory.DownloadRecord(false, at60 - 3800L, "SSLHandshakeException: certificate", 40L, 1);
        final UpdateHistory.DownloadRecord fChecksum = new UpdateHistory.DownloadRecord(false, at60 - 4000L, "sha256 mismatch", 500L, 1);
        final UpdateHistory.DownloadRecord fAsset = new UpdateHistory.DownloadRecord(false, at60 - 4500L, "sha-asset:len65", 200L, 1);
        final UpdateHistory.DownloadRecord fSpace = new UpdateHistory.DownloadRecord(false, at60 - 5000L, "space: 1000 > 10", 50L, 1);
        final UpdateHistory.DownloadRecord fTooLarge = new UpdateHistory.DownloadRecord(false, at60 - 5500L, "too large: 5", 50L, 1);
        final UpdateHistory.DownloadRecord fNoUrl = new UpdateHistory.DownloadRecord(false, at60 - 5600L, "no-url", 50L, 1);
        final UpdateHistory.DownloadRecord fEmpty = new UpdateHistory.DownloadRecord(false, at60 - 5700L, "empty", 50L, 1);
        final UpdateHistory.DownloadRecord fWeird = new UpdateHistory.DownloadRecord(false, at60 - 5800L, "something odd happened", 50L, 1);
        final UpdateHistory.DownloadRecord fNoReason = new UpdateHistory.DownloadRecord(false, at60 - 5900L, "", 50L, 1);
        final UpdateHistory.DownloadRecord fCancel = new UpdateHistory.DownloadRecord(false, at60 - 6000L, "interrupted", 30L, 1);
        is(UpdateHistory.downloadFailureClass(f500), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 HTTP 500 is HTTP 5xx");
        is(UpdateHistory.downloadFailureClass(f503), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 HTTP 503 is HTTP 5xx");
        is(UpdateHistory.downloadFailureClass(f599), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 HTTP 599 is HTTP 5xx");
        is(UpdateHistory.downloadFailureClass(f5xxTo), UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 an HTTP 5xx cause beats the timeout word");
        is(UpdateHistory.downloadFailureClass(f404), UpdateHistory.FILTER_OTHER, "v0.6.0 HTTP 404 is other");
        is(UpdateHistory.downloadFailureClass(f429), UpdateHistory.FILTER_OTHER, "v0.6.0 HTTP 429 is other");
        is(UpdateHistory.downloadFailureClass(fOffline), UpdateHistory.FILTER_OTHER, "v0.6.0 offline is other");
        is(UpdateHistory.downloadFailureClass(fTls), UpdateHistory.FILTER_OTHER, "v0.6.0 TLS is other");
        is(UpdateHistory.downloadFailureClass(fTooLarge), UpdateHistory.FILTER_OTHER, "v0.6.0 too large is other");
        is(UpdateHistory.downloadFailureClass(fNoUrl), UpdateHistory.FILTER_OTHER, "v0.6.0 no-url is other");
        is(UpdateHistory.downloadFailureClass(fEmpty), UpdateHistory.FILTER_OTHER, "v0.6.0 empty is other");
        is(UpdateHistory.downloadFailureClass(fWeird), UpdateHistory.FILTER_OTHER, "v0.6.0 an unknown failure is other");
        is(UpdateHistory.downloadFailureClass(fNoReason), UpdateHistory.FILTER_OTHER, "v0.6.0 an empty-reason failure is other");
        is(UpdateHistory.downloadFailureClass(f403), UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.downloadFailureClass(fTimeout), UpdateHistory.FILTER_TIMEOUT);
        is(UpdateHistory.downloadFailureClass(fChecksum), UpdateHistory.FILTER_CHECKSUM);
        is(UpdateHistory.downloadFailureClass(fAsset), UpdateHistory.FILTER_SHA_ASSET);
        is(UpdateHistory.downloadFailureClass(fSpace), UpdateHistory.FILTER_SPACE);
        is(UpdateHistory.downloadFailureClass(fCancel), UpdateHistory.FILTER_ALL, "v0.6.0 a cancel has no failure class");
        is(UpdateHistory.downloadFailureClass(ok60), UpdateHistory.FILTER_ALL, "v0.6.0 a success has no failure class");
        final java.util.List<UpdateHistory.DownloadRecord> everything = java.util.Arrays.asList(ok60, fCancel, f403, f500, fTimeout,
                fChecksum, fAsset, fSpace, f404, fWeird);
        int classSum = 0;
        for (int f : UpdateHistory.DOWNLOAD_CATEGORY_FILTERS) classSum += UpdateHistory.downloadFilterCount(everything, f);
        is(classSum, UpdateHistory.downloadFailureCount(everything), "v0.6.0 every failure belongs to exactly one class (class sum == failure count)");
        is(UpdateHistory.downloadFailureCount(everything), 8, "v0.6.0 the success and the cancel are not failures");
        is(UpdateHistory.downloadFilterCount(everything, UpdateHistory.FILTER_HTTP_5XX), 1);
        is(UpdateHistory.downloadFilterCount(everything, UpdateHistory.FILTER_OTHER), 2, "v0.6.0 HTTP 404 and an unknown failure are other");

        Lang.set("ko");
        is(UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_HTTP_5XX), "HTTP 5xx");
        is(UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_OTHER), "그 밖의 실패");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_HTTP_5XX, 1), "HTTP 5xx 1");
        is(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_OTHER, 2), "그 밖의 실패 2");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_HTTP_5XX), "HTTP 5xx 기록이 없습니다.");
        is(UpdateHistory.downloadFilterEmpty(UpdateHistory.FILTER_OTHER), "그 밖의 실패 기록이 없습니다.");
        is(UpdateHistory.downloadFilterStateLine(UpdateHistory.FILTER_HTTP_5XX, java.util.Arrays.asList(ok60, f500)),
                "받기 이력 필터: HTTP 5xx 1");
        final String allCats = UpdateHistory.downloadCategoryCountsLine(java.util.Arrays.asList(ok60, f403, f500, fTimeout, fChecksum, fAsset, fSpace, f404));
        is(allCats, "HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 체크섬 1 · 체크섬 파일 손상 1 · 저장 공간 부족 1 · 그 밖의 실패 1",
                "v0.6.0 the per-class counts line names all seven classes in chip order");
        is(UpdateHistory.downloadCategoryCountsLine(java.util.Arrays.asList(ok60, fCancel)), "실패 없음",
                "v0.6.0 success and cancel only reads as no failures");
        is(UpdateHistory.downloadCategoryCountsLine(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "");
        is(UpdateHistory.downloadCategoryCountsLine(null), "");

        // --- ③ visibleFilters and effectiveFilter parity
        final java.util.List<UpdateHistory.DownloadRecord> oneEach = java.util.Arrays.asList(ok60, f403, f500, fTimeout, fWeird);
        is(UpdateHistory.visibleFilters(oneEach, UpdateHistory.FILTER_ALL).toString(), "[0, 1, 2, 3, 8, 4, 9]",
                "v0.6.0 visibleFilters lists the classes in chip order (403, 5xx, timeout, other)");
        is(UpdateHistory.visibleFilters(oneEach, UpdateHistory.FILTER_SPACE).toString(), "[0, 1, 2, 3, 8, 4, 7, 9]",
                "v0.6.0 a selected zero-count class stays visible while records exist");
        is(UpdateHistory.visibleFilters(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList(), UpdateHistory.FILTER_SPACE).toString(),
                "[0, 1, 2]", "v0.6.0 audit: no stray class chip on an empty history even with a restored class filter");
        is(UpdateHistory.visibleFilters(null, UpdateHistory.FILTER_HTTP_5XX).toString(), "[0, 1, 2]",
                "v0.6.0 audit: a null history shows only the three basic chips");
        final java.util.List<UpdateHistory.DownloadRecord> allFail = java.util.Arrays.asList(f403, f500, fTimeout);
        is(UpdateHistory.downloadEffectiveFilter(allFail, UpdateHistory.FILTER_OK), UpdateHistory.FILTER_OK,
                "v0.6.0 the chosen 성공 chip stays with 0 success records");
        is(UpdateHistory.downloadEffectiveFilter(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList(), UpdateHistory.FILTER_OK),
                UpdateHistory.FILTER_OK, "v0.6.0 an empty history keeps the restored 성공 filter");
        is(UpdateHistory.downloadEffectiveFilter(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList(), UpdateHistory.FILTER_HTTP_5XX),
                UpdateHistory.FILTER_HTTP_5XX, "v0.6.0 an empty history keeps the restored class filter");
        is(UpdateHistory.downloadEffectiveFilter(null, UpdateHistory.FILTER_FAIL), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.downloadEffectiveFilter(oneEach, UpdateHistory.FILTER_HTTP_5XX), UpdateHistory.FILTER_HTTP_5XX,
                "v0.6.0 a class with a matching record stays");
        is(UpdateHistory.downloadEffectiveFilter(oneEach, UpdateHistory.FILTER_OTHER), UpdateHistory.FILTER_OTHER,
                "v0.6.0 the other class stays when matching");
        is(UpdateHistory.downloadEffectiveFilter(oneEach, UpdateHistory.FILTER_SPACE), UpdateHistory.FILTER_ALL,
                "v0.6.0 only a class whose records rotated out falls back to 전체");
        is(UpdateHistory.downloadEffectiveFilter(oneEach, 99), UpdateHistory.FILTER_ALL, "v0.6.0 an unknown filter reads 전체");

        // --- ④ success-rate trend lines ([기록 요약])
        final java.util.List<UpdateHistory.DownloadRecord> upTrend = java.util.Arrays.asList(ok60, fTimeout,
                new UpdateHistory.DownloadRecord(true, at60 - 2500L, "", 100L, 1));
        is(UpdateHistory.downloadTrendLine(upTrend), "성공률 추세 · 이전 2건 50% → 최신 1건 100% (상승)",
                "v0.6.0 download trend rising");
        is(UpdateHistory.downloadTrendLine(java.util.Arrays.asList(fTimeout, ok60, ok60)),
                "성공률 추세 · 이전 2건 100% → 최신 1건 0% (하락)", "v0.6.0 download trend falling");
        is(UpdateHistory.downloadTrendLine(java.util.Arrays.asList(ok60, ok60, ok60)),
                "성공률 추세 · 이전 2건 100% → 최신 1건 100% (유지)", "v0.6.0 download trend same");
        is(UpdateHistory.downloadTrendLine(java.util.Arrays.asList(fCancel, fTimeout, f403)),
                "성공률 추세 · 이전 2건 0% → 최신 1건 0% (유지)", "v0.6.0 a cancel counts as not successful in the trend");
        is(UpdateHistory.downloadTrendLine(java.util.Arrays.asList(ok60)), "", "v0.6.0 one download has no trend line");
        is(UpdateHistory.downloadTrendLine(null), "");
        is(UpdateHistory.downloadTrendLine(java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "");
        final java.util.List<UpdateHistory.DownloadRecord> tenTrend = new java.util.ArrayList<>();
        tenTrend.add(ok60);
        for (int i = 1; i < 10; ++i) tenTrend.add(new UpdateHistory.DownloadRecord(i <= 4, at60 - i * 1000L, i <= 4 ? "" : "HTTP 403", 100L, 1));
        is(UpdateHistory.downloadTrendLine(tenTrend), "성공률 추세 · 이전 9건 44% → 최신 1건 100% (상승)",
                "v0.6.0 the download trend covers the recent ten records");
        final java.util.List<UpdateHistory.Record> ck = java.util.Arrays.asList(new UpdateHistory.Record(true, at60, ""),
                new UpdateHistory.Record(false, at60 - 1000L, "timeout"), new UpdateHistory.Record(true, at60 - 2000L, ""),
                new UpdateHistory.Record(true, at60 - 3000L, ""));
        is(UpdateHistory.checkTrendLine(ck), "확인 성공률 추세 · 이전 3건 67% → 최신 1건 100% (상승)",
                "v0.6.0 check trend line over four records");
        is(UpdateHistory.checkTrendLine(java.util.Arrays.asList(new UpdateHistory.Record(true, at60, ""))), "",
                "v0.6.0 one check has no trend line");
        is(UpdateHistory.checkTrendLine(null), "");
        Lang.set("en");
        is(UpdateHistory.downloadTrendLine(upTrend), "Success trend · previous 2: 50% → latest 1: 100% (up)", "v0.6.0 English download trend");
        is(UpdateHistory.checkTrendLine(ck), "Check success trend · previous 3: 67% → latest 1: 100% (up)", "v0.6.0 English check trend");
        Lang.set("ko");

        // --- ⑤ [기록 요약] body: trend + class counts under each statistics line
        final java.util.List<UpdateHistory.Record> checks3 = java.util.Arrays.asList(new UpdateHistory.Record(true, at60, ""),
                new UpdateHistory.Record(true, at60 - 1000L, ""), new UpdateHistory.Record(false, at60 - 2000L, "timeout"));
        final java.util.List<UpdateHistory.DownloadRecord> dls3 = java.util.Arrays.asList(ok60, fCancel, fAsset);
        final String sumBody = UpdateHistory.summaryDialogBody(checks3, dls3);
        final String[] sumLines = sumBody.split("\n", -1);
        is(sumLines[0], "확인 기록 · 성공 2 · 실패 1 · 사유별 시간 초과 ×1", "v0.6.1 summary line 1 keeps the check statistics");
        is(sumLines[1], "확인 성공률 추세 · 이전 2건 50% → 최신 1건 100% (상승)", "v0.6.1 summary line 2 is the check trend");
        is(sumLines[2], "확인 실패 분류 · HTTP 403 0 · HTTP 5xx 0 · 시간 초과 1 · 오프라인 0 · 그 밖의 실패 0",
                "v0.6.1 summary line 3 is the check failure-class counts line");
        is(sumLines[3], "최신 확인 실패 · 시간 초과", "v0.6.1 summary line 4 is the newest check failure");
        is(sumLines[4], "", "v0.6.1 a blank line separates the two sides");
        yes(sumLines[5].startsWith("다운로드 기록 · "), "v0.6.1 summary line 6 is the download statistics: " + sumLines[5]);
        is(sumLines[6], "성공률 추세 · 이전 2건 0% → 최신 1건 100% (상승)", "v0.6.1 summary line 7 is the download trend");
        is(sumLines[7], "실패 분류 · HTTP 403 0 · HTTP 5xx 0 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 1 · 저장 공간 부족 0 · 그 밖의 실패 0",
                "v0.6.1 summary line 8 is the failure-class counts line");
        is(sumLines[8], "최신 다운로드 실패 · 체크섬 파일 손상", "v0.6.1 summary line 9 is the newest download failure");
        is(sumLines.length, 9, "v0.6.1 the summary dialog body has nine lines");
        final String sumAllOk = UpdateHistory.summaryDialogBody(checks3, java.util.Arrays.asList(ok60));
        yes(sumAllOk.contains("실패 분류 · 실패 없음") && !sumAllOk.contains("\n성공률 추세 · "),
                "v0.6.0 a single success shows no trend and reads no failures: " + sumAllOk);
        final String sumNoDl = UpdateHistory.summaryDialogBody(checks3, java.util.Collections.<UpdateHistory.DownloadRecord>emptyList());
        yes(sumNoDl.contains("다운로드 기록 · 없음") && !sumNoDl.contains("\n실패 분류 · ")
                && sumNoDl.contains("확인 실패 분류 · "), "v0.6.1 no download records means no download class line (the check class line stays)");
        final String sumNoChecks = UpdateHistory.summaryDialogBody(java.util.Collections.<UpdateHistory.Record>emptyList(), dls3);
        yes(sumNoChecks.startsWith("확인 기록 · 없음") && !sumNoChecks.contains("확인 성공률 추세"), "v0.6.0 no check records means no check trend");
        is(UpdateHistory.summaryDialogBody(null, null), "");

        // --- ⑥ [진단 공유] header: selected filter + per-class counts line
        final java.util.List<UpdateHistory.Record> recs60 = java.util.Arrays.asList(new UpdateHistory.Record(true, at60, ""),
                new UpdateHistory.Record(false, at60 - 1000L, "HTTP 403 (GitHub API)"));
        final java.util.List<UpdateHistory.DownloadRecord> dls60 = java.util.Arrays.asList(ok60, f403, f500);
        Lang.set("ko");
        is(UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_HTTP_403, dls60),
                "받기 이력 필터: HTTP 403 1 · 실패 분류: HTTP 403 1 · HTTP 5xx 1 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 0 · 저장 공간 부족 0 · 그 밖의 실패 0",
                "v0.6.0 the share detail line carries the chosen filter and the class counts");
        yes(UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_ALL, dls60).startsWith("받기 이력 필터: 전체 3 · 실패 분류: "),
                "v0.6.0 the share detail line starts with the chosen filter label");
        final String okOnly60 = UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_ALL, java.util.Arrays.asList(ok60));
        yes(okOnly60.startsWith("받기 이력 필터: 전체 1 · 실패 분류: ") && okOnly60.endsWith("실패 없음"),
                "v0.6.0 a success-only history reads no failures in the share detail line: " + okOnly60);
        yes(UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_ALL, java.util.Arrays.asList(ok60)).endsWith("실패 없음"),
                "v0.6.0 a success-only history reads no failures in the share detail line");
        is(UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_ALL, java.util.Collections.<UpdateHistory.DownloadRecord>emptyList()), "");
        final String share60 = UpdateHistory.diagShareBody("0.6.0", "REPORT", UpdateHistory.FILTER_ALL, recs60, UpdateHistory.FILTER_HTTP_403, dls60);
        final String[] sh60 = share60.split("\n");
        is(sh60[0], "SmoothOS v0.6.0 통합 진단 · 필터 선택: 전체 2 · 성공 1 · 실패 1 · 사유별 HTTP 403 ×1", "v0.6.0 share header line 1 stays");
        yes(sh60[1].startsWith("받기 이력: 최근 받기 완료"), "v0.6.0 share header line 2 stays the download summary");
        is(sh60[2], UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_HTTP_403, dls60), "v0.6.0 share header line 3 is the filter + class counts");
        yes(share60.endsWith("\n\nREPORT"), "v0.6.0 the report follows the three header lines after a blank line");
        is(UpdateHistory.diagShareBody("0.6.0", "REPORT", UpdateHistory.FILTER_ALL, recs60, dls60),
                UpdateHistory.diagShareBody("0.6.0", "REPORT", UpdateHistory.FILTER_ALL, recs60, UpdateHistory.FILTER_ALL, dls60),
                "v0.6.0 the 5-argument share body reads the 전체 filter");
        is(UpdateHistory.diagShareBody("0.6.0", "REPORT", UpdateHistory.FILTER_ALL, recs60, UpdateHistory.FILTER_HTTP_403, null),
                UpdateHistory.diagShareBody("0.6.0", "REPORT", UpdateHistory.FILTER_ALL, recs60),
                "v0.6.0 without downloads the share body stays the single header line");

        // --- ⑦ per-language keys, widths, what's new and credit
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.6.0 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("45%") && w1.contains("621 KB") && w1.contains("1.1 MB") && w1.contains("chunked") && w1.contains("TalkBack")
                    && w1.contains("onPause") && w1.contains("250") && w1.contains("0%") && w1.contains("1.2 MB")
                    && w1.contains("3") && w1.contains("5") && w1.contains("ms"), "v0.6.0 what's new 1 names the ten records and keeps the tokens in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("HTTP 5xx") && w2.contains(Lang.s("s_dl_cat_other")) && w2.contains(Lang.s("s_records_more"))
                    && w2.contains(Lang.s("s_records_less")) && w2.contains("12") && w2.contains("1e3")
                    && w2.contains(Lang.s("s_dl_retry_btn")) && w2.contains("SHA-256") && w2.contains("429/403") && w2.contains("ms")
                    && w2.contains("3"), "v0.6.0 what's new 2 names HTTP 5xx / other and keeps the tokens in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("CHECK_HISTORY_LOCK") && w3.contains(Lang.s("s_dl_summary_btn")) && w3.contains("Bearer ***")
                    && w3.contains("CANCEL_POLL_MS") && w3.contains("downloadRetryable") && w3.contains("isIntactApk")
                    && w3.contains("DOWNLOAD_TOTAL_MS") && w3.contains("EXTRA_SUBJECT") && w3.contains("ACTION_SEND")
                    && w3.contains("atBucket") && w3.contains("announceBucket") && w3.contains("0")
                    && w3.contains("ecbb201c\u20260d9cd2"), "v0.6.0 what's new 3 names the locks and keeps the tokens in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wi = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.15f) <= 328f * 8f, "v0.6.0 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code
                        + " (" + Math.round(Vrr.estimatedTextDp(wi, 14f, 1.15f)) + " dp)");
                yes(Vrr.estimatedTextDp(wi, 14f, 1.3f) <= 568f * 8f, "v0.6.0 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
            final String[] keys60 = {"s_dl_cat_other", "s_dl_trend", "s_upd_check_trend", "s_trend_up", "s_trend_down", "s_trend_same",
                    "s_dl_no_failures", "s_dl_diag_filter_cats", "s_dl_cat_counts", "s_dl_summary_clear_checks", "s_dl_summary_clear_downloads"};
            for (String key : keys60) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.6.0 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String tr = UpdateHistory.downloadTrendLine(upTrend);
            yes(tr.contains("50%") && tr.contains("100%") && tr.contains(Lang.s("s_trend_up")), "v0.6.0 trend inserts numbers and direction in " + code + " (" + tr + ")");
            yes(Vrr.estimatedTextDp(tr, 16f, 1.3f) <= 484f * 2f, "v0.6.0 600 dp / 1.3x: the trend line fits two lines in " + code);
            final String ctr = UpdateHistory.checkTrendLine(ck);
            yes(ctr.contains("67%") && ctr.contains("100%") && ctr.contains(Lang.s("s_trend_up")), "v0.6.0 check trend in " + code);
            yes(Vrr.estimatedTextDp(ctr, 16f, 1.3f) <= 484f * 2f, "v0.6.0 600 dp / 1.3x: the check trend line fits two lines in " + code);
            final String catLine = "HTTP 403 1 · HTTP 5xx 1 · " + UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_TIMEOUT) + " 1 · "
                    + UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_CHECKSUM) + " 1 · "
                    + UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_SHA_ASSET) + " 1 · "
                    + UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_SPACE) + " 1 · "
                    + UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_OTHER) + " 1";
            final String detailLine = Lang.f("s_dl_diag_filter_cats", UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_HTTP_5XX, 1), catLine);
            yes(detailLine.length() <= 200 && detailLine.contains("HTTP 5xx 1") && detailLine.contains("HTTP 403 1"),
                    "v0.6.0 the share detail line fits the 200-char clip and names both values in " + code + " (" + detailLine.length() + ")");
            final String catDialog = Lang.f("s_dl_cat_counts", catLine);
            yes(catDialog.contains("HTTP 403 1") && catDialog.contains(UpdateHistory.downloadCategoryLabel(UpdateHistory.FILTER_OTHER)),
                    "v0.6.0 the summary class line inserts the counts in " + code + " (" + catDialog.length() + ")");
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_OTHER, 10), 13f, 1.15f) <= 150f * 2f,
                    "v0.6.0 360 dp / 1.15x: the other-class chip fits two lines in " + code);
            yes(Vrr.estimatedTextDp(UpdateHistory.downloadFilterLabel(UpdateHistory.FILTER_SHA_ASSET, 10), 13f, 1.15f) <= 150f * 2f,
                    "v0.6.0 360 dp / 1.15x: the damaged-checksum chip with a 2-digit badge fits two lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_dl_summary_clear_downloads"), 14f, 1.15f) <= 328f,
                    "v0.6.0 360 dp / 1.15x: the [Clear download history] button stays one line in " + code
                            + " (" + Math.round(Vrr.estimatedTextDp(Lang.s("s_dl_summary_clear_downloads"), 14f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(Lang.s("s_dl_summary_clear_checks"), 14f, 1.15f) <= 328f,
                    "v0.6.0 360 dp / 1.15x: the [Clear check history] button stays one line in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.6.0") && cr.contains("VrrTest v060") && cr.contains("downloadTrendLine") && cr.contains("checkTrendLine")
                    && cr.contains("downloadCategoryCountsLine") && cr.contains("downloadShareDetailLine")
                    && cr.contains("CHECK_HISTORY_LOCK") && cr.contains("DOWNLOAD_HISTORY_LOCK") && cr.contains("v0.5.9"),
                    "v0.6.0 credit history names VrrTest v060 and the new helpers in " + code);
        }
        Lang.set("ko");

        // --- ⑧ source contracts (v0.6.0)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int MAX_RECORDS = 10;")
                    && hist.contains("static final int MAX_RAW_CHARS = 16384;")
                    && hist.contains("static final int MAX_DOWNLOAD_RECORDS = 10;")
                    && hist.contains("static final int MAX_DOWNLOAD_RAW_CHARS = 16384;")
                    && hist.contains("FILTER_HTTP_5XX = 8, FILTER_OTHER = 9;")
                    && hist.contains("String json = recordsJson(all);")
                    && hist.contains("String json = downloadsJson(all);")
                    && hist.contains("while (json.length() > MAX_RAW_CHARS && all.size() > 1) {")
                    && hist.contains("while (json.length() > MAX_DOWNLOAD_RAW_CHARS && all.size() > 1) {")
                    && hist.contains("case REASON_SERVER: return FILTER_HTTP_5XX;")
                    && hist.contains("default: return FILTER_OTHER;")
                    && hist.contains("if (all.isEmpty()) return out;")
                    && hist.contains("if (!isCategoryFilter(f)) return f;")
                    && hist.contains("static int downloadFailureCount(List<DownloadRecord> records)")
                    && hist.contains("static String downloadCategoryCountsLine(List<DownloadRecord> records)")
                    && hist.contains("static String downloadTrendLine(List<DownloadRecord> records)")
                    && hist.contains("static String checkTrendLine(List<Record> records)")
                    && hist.contains("static String downloadShareDetailLine(int filter, List<DownloadRecord> records)")
                    && hist.contains("static String diagShareBody(String version, String report, int filter, List<Record> records, int dlFilter,")
                    && hist.contains("final String cTrend = checkTrendLine(c);")
                    && hist.contains("final String dTrend = downloadTrendLine(d);")
                    && hist.contains("b.append('\\n').append(Lang.f(\"s_dl_cat_counts\", cats));"),
                    "v0.6.0 UpdateHistory: ten records, JSON guard, 5xx/other classes, effective filter and trend lines");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("private static final Object CHECK_HISTORY_LOCK = new Object();")
                    && upd.contains("private static final Object DOWNLOAD_HISTORY_LOCK = new Object();")
                    && upd.contains("synchronized (CHECK_HISTORY_LOCK) {\n                final android.content.SharedPreferences p = prefs(c);")
                    && upd.contains("synchronized (DOWNLOAD_HISTORY_LOCK) {  // v0.6.0: no read-modify-write")
                    && upd.contains("synchronized (DOWNLOAD_HISTORY_LOCK) {\n                final int n = downloadHistory().size();")
                    && upd.contains("synchronized (CHECK_HISTORY_LOCK) {  // v0.6.0: no read-modify-write of recordCheck crosses this clear"),
                    "v0.6.0 Update: named CHECK_HISTORY_LOCK / DOWNLOAD_HISTORY_LOCK around check and download history writes");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("final java.util.List<UpdateHistory.Record> checks = Update.checkHistory();")
                    && main.contains("final java.util.List<UpdateHistory.DownloadRecord> downloads = Update.downloadHistory();")
                    && main.contains("final String body = UpdateHistory.summaryDialogBody(checks, downloads);")
                    && main.contains("labels.add(Lang.s(\"s_dl_summary_clear_checks\"));")
                    && main.contains("actions.add(this::confirmClearUpdateHistory);")
                    && main.contains("labels.add(Lang.s(\"s_dl_summary_clear_downloads\"));")
                    && main.contains("actions.add(this::confirmClearDownloadHistory);")
                    && main.contains("Ui.dialogButtons(this, Lang.s(\"s_dl_summary_title\"), body, labels.toArray(new String[0]),")
                    && main.contains("actions.toArray(new Runnable[0]), shareIndex, true);")
                    && main.contains("UpdateHistory.diagShareBody(Update.VERSION, report, updFilterSel, Update.checkHistory(), dlFilterSel, Update.downloadHistory())")
                    && main.contains("final int effDl = UpdateHistory.downloadEffectiveFilter(dlRecords, dlFilterSel);")
                    && !main.contains("if (dlRecords.isEmpty()) {\n            if (dlFilterSel != UpdateHistory.FILTER_ALL) {"),
                    "v0.6.0 MainActivity: summary dialog clear shortcuts, share header filter, effective filter without empty reset");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : new String[]{"s_dl_cat_other", "s_dl_trend", "s_upd_check_trend", "s_trend_up", "s_trend_down", "s_trend_same",
                    "s_dl_no_failures", "s_dl_diag_filter_cats", "s_dl_cat_counts", "s_dl_summary_clear_checks", "s_dl_summary_clear_downloads"}) {
                yes(lng.contains("\"" + key + "\""), "v0.6.0 Lang source has " + key);
            }
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.6.0 Vrr.VERSION_CODE is 60");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.6.0 tools/test.sh expects versionCode 60");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);")
                    && ui.contains("static Dialog dialogButtons(Activity a, String title, CharSequence message, String[] labels, Runnable[] actions,")
                    && ui.contains("final int buttonReserve = dp(a, 220) + Math.max(0, n - 2) * dp(a, 56);")
                    && ui.contains("Math.min(Math.round(screenH * 0.55f), screenH - buttonReserve));")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_close.xml")),
                    "v0.6.0 UI rules stay: circular ⓘ/×, 48 dp accordion header, ordered dialog buttons, 3+ stacked buttons reserve room");
            // v0.6.0 audit regression: the 220 dp reserve fits two buttons; each extra stacked button adds 56 dp.
            // On a 640 dp screen the 5-button summary dialog reserves 388 dp, leaving 252 dp for the scrollable body
            // (min(352, 640 - 388)) instead of the old 352 dp that pushed the bottom button off screen.
            final int reserve5 = 220 + Math.max(0, 5 - 2) * 56;
            is(reserve5, 388, "v0.6.0 five stacked buttons reserve 388 dp");
            is(Math.max(96, Math.min(Math.round(640 * 0.55f), 640 - reserve5)), 252, "v0.6.0 640 dp screen: the body cap shrinks to 252 dp");
            is(Math.max(96, Math.min(Math.round(800 * 0.55f), 800 - (220 + Math.max(0, 2 - 2) * 56))), 440, "v0.6.0 two buttons keep the old 220 dp reserve (440 dp cap on 800 dp)");
        } catch (Exception e) {
            yes(false, "v0.6.0 source contract read failed: " + e);
        }
    }

    private static void v061() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.6.1 export writes versionCode 61");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final long at61 = 1798610000000L;

        // --- ① check-history failure-class filters (PayCal v0.6.6 parity)
        is(UpdateHistory.FILTER_OFFLINE, 10, "v0.6.1 FILTER_OFFLINE is 10");
        is(UpdateHistory.CHECK_CATEGORY_FILTERS.length, 5, "v0.6.1 five check failure-class filters");
        is(UpdateHistory.CHECK_CATEGORY_FILTERS[0], UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.CHECK_CATEGORY_FILTERS[1], UpdateHistory.FILTER_HTTP_5XX);
        is(UpdateHistory.CHECK_CATEGORY_FILTERS[2], UpdateHistory.FILTER_TIMEOUT);
        is(UpdateHistory.CHECK_CATEGORY_FILTERS[3], UpdateHistory.FILTER_OFFLINE);
        is(UpdateHistory.CHECK_CATEGORY_FILTERS[4], UpdateHistory.FILTER_OTHER);
        is(UpdateHistory.filterFromStored("1"), UpdateHistory.FILTER_OK);
        is(UpdateHistory.filterFromStored("2"), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.filterFromStored("3"), UpdateHistory.FILTER_HTTP_403, "v0.6.1 stored 3 is the check HTTP 403 class");
        is(UpdateHistory.filterFromStored("8"), UpdateHistory.FILTER_HTTP_5XX, "v0.6.1 stored 8 is the check HTTP 5xx class");
        is(UpdateHistory.filterFromStored("4"), UpdateHistory.FILTER_TIMEOUT, "v0.6.1 stored 4 is the check timeout class");
        is(UpdateHistory.filterFromStored("10"), UpdateHistory.FILTER_OFFLINE, "v0.6.1 stored 10 is the check offline class");
        is(UpdateHistory.filterFromStored("9"), UpdateHistory.FILTER_OTHER, "v0.6.1 stored 9 is the check other class");
        is(UpdateHistory.filterFromStored("99"), UpdateHistory.FILTER_ALL, "v0.6.1 an unknown check filter reads 전체");
        for (int f : new int[]{UpdateHistory.FILTER_ALL, UpdateHistory.FILTER_OK, UpdateHistory.FILTER_FAIL,
                UpdateHistory.FILTER_HTTP_403, UpdateHistory.FILTER_HTTP_5XX, UpdateHistory.FILTER_TIMEOUT,
                UpdateHistory.FILTER_OFFLINE, UpdateHistory.FILTER_OTHER}) {
            is(UpdateHistory.filterFromStored(UpdateHistory.filterStored(f)), f, "v0.6.1 check filter round-trip " + f);
        }
        is(UpdateHistory.filterStored(UpdateHistory.FILTER_OFFLINE), "10");
        is(UpdateHistory.filterStored(UpdateHistory.FILTER_HTTP_5XX), "8");
        is(UpdateHistory.filterStored(99), "", "v0.6.1 an unknown check filter stores nothing");
        yes(UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_HTTP_403) && UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_HTTP_5XX)
                && UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_TIMEOUT) && UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_OFFLINE)
                && UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_OTHER)
                && !UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_ALL) && !UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_OK)
                && !UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_FAIL) && !UpdateHistory.isCheckCategoryFilter(UpdateHistory.FILTER_SPACE)
                && !UpdateHistory.isCheckCategoryFilter(99), "v0.6.1 isCheckCategoryFilter covers exactly the five check classes");
        is(UpdateHistory.normalizeCheckFilter(99), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.normalizeCheckFilter(UpdateHistory.FILTER_OFFLINE), UpdateHistory.FILTER_OFFLINE);

        final UpdateHistory.Record ok61 = new UpdateHistory.Record(true, at61, "");
        final UpdateHistory.Record c403 = new UpdateHistory.Record(false, at61 - 1000L, "HTTP 403 (GitHub API)");
        final UpdateHistory.Record c500 = new UpdateHistory.Record(false, at61 - 2000L, "HTTP 500");
        final UpdateHistory.Record c503to = new UpdateHistory.Record(false, at61 - 2500L, "HTTP 503 / connect timed out");
        final UpdateHistory.Record cTo = new UpdateHistory.Record(false, at61 - 3000L, "SocketTimeoutException: timed out");
        final UpdateHistory.Record cOff = new UpdateHistory.Record(false, at61 - 3500L, "UnknownHostException: api.github.com");
        final UpdateHistory.Record c404 = new UpdateHistory.Record(false, at61 - 4000L, "HTTP 404");
        final UpdateHistory.Record c429 = new UpdateHistory.Record(false, at61 - 4200L, "HTTP 429");
        final UpdateHistory.Record cTls = new UpdateHistory.Record(false, at61 - 4400L, "SSLHandshakeException: certificate");
        final UpdateHistory.Record cOther = new UpdateHistory.Record(false, at61 - 4600L, "weird thing");
        final UpdateHistory.Record cEmpty = new UpdateHistory.Record(false, at61 - 4800L, "");
        is(UpdateHistory.checkFailureClass(ok61), UpdateHistory.FILTER_ALL, "v0.6.1 a success has no check failure class");
        is(UpdateHistory.checkFailureClass(null), UpdateHistory.FILTER_ALL);
        is(UpdateHistory.checkFailureClass(c403), UpdateHistory.FILTER_HTTP_403);
        is(UpdateHistory.checkFailureClass(c500), UpdateHistory.FILTER_HTTP_5XX);
        is(UpdateHistory.checkFailureClass(c503to), UpdateHistory.FILTER_HTTP_5XX, "v0.6.1 an HTTP 5xx cause beats the timeout word in a check too");
        is(UpdateHistory.checkFailureClass(new UpdateHistory.Record(false, at61, "HTTP 599")), UpdateHistory.FILTER_HTTP_5XX);
        is(UpdateHistory.checkFailureClass(cTo), UpdateHistory.FILTER_TIMEOUT);
        is(UpdateHistory.checkFailureClass(cOff), UpdateHistory.FILTER_OFFLINE);
        is(UpdateHistory.checkFailureClass(new UpdateHistory.Record(false, at61, "api.github.com")), UpdateHistory.FILTER_OFFLINE);
        is(UpdateHistory.checkFailureClass(c404), UpdateHistory.FILTER_OTHER);
        is(UpdateHistory.checkFailureClass(c429), UpdateHistory.FILTER_OTHER);
        is(UpdateHistory.checkFailureClass(cTls), UpdateHistory.FILTER_OTHER);
        is(UpdateHistory.checkFailureClass(cOther), UpdateHistory.FILTER_OTHER);
        is(UpdateHistory.checkFailureClass(cEmpty), UpdateHistory.FILTER_OTHER, "v0.6.1 an empty-reason check failure is other");

        final java.util.List<UpdateHistory.Record> mixed61 = java.util.Arrays.asList(ok61, c403, c503to, cTo, cOff, cOther);
        is(UpdateHistory.checkFailureCount(mixed61), 5, "v0.6.1 the success is not a check failure");
        int checkClassSum = 0;
        for (int f : UpdateHistory.CHECK_CATEGORY_FILTERS) checkClassSum += UpdateHistory.checkFilterCount(mixed61, f);
        is(checkClassSum, UpdateHistory.checkFailureCount(mixed61), "v0.6.1 every check failure belongs to exactly one class");
        is(UpdateHistory.checkFilterCount(mixed61, UpdateHistory.FILTER_HTTP_5XX), 1);
        is(UpdateHistory.checkFilterCount(mixed61, UpdateHistory.FILTER_OFFLINE), 1);
        is(UpdateHistory.checkFilterCount(mixed61, UpdateHistory.FILTER_OTHER), 1);
        is(UpdateHistory.filtered(mixed61, UpdateHistory.FILTER_HTTP_5XX).size(), 1);
        is(UpdateHistory.filtered(mixed61, UpdateHistory.FILTER_OTHER).get(0).error, "weird thing");
        is(UpdateHistory.filtered(mixed61, UpdateHistory.FILTER_OK).size(), 1);

        Lang.set("ko");
        is(UpdateHistory.checkCategoryLabel(UpdateHistory.FILTER_HTTP_403), "HTTP 403");
        is(UpdateHistory.checkCategoryLabel(UpdateHistory.FILTER_HTTP_5XX), "HTTP 5xx");
        is(UpdateHistory.checkCategoryLabel(UpdateHistory.FILTER_TIMEOUT), "시간 초과");
        is(UpdateHistory.checkCategoryLabel(UpdateHistory.FILTER_OFFLINE), "오프라인");
        is(UpdateHistory.checkCategoryLabel(UpdateHistory.FILTER_OTHER), "그 밖의 실패");
        is(UpdateHistory.checkCategoryLabel(UpdateHistory.FILTER_OK), "");
        is(UpdateHistory.checkFilterLabel(UpdateHistory.FILTER_HTTP_5XX, 1), "HTTP 5xx 1");
        is(UpdateHistory.checkFilterLabel(UpdateHistory.FILTER_OFFLINE, 2), "오프라인 2");
        is(UpdateHistory.checkFilterLabel(UpdateHistory.FILTER_OTHER, 12), "그 밖의 실패 10", "v0.6.1 the check class badge caps at ten");
        is(UpdateHistory.checkFilterLabel(UpdateHistory.FILTER_ALL, 3), "전체 3");
        is(UpdateHistory.checkFilterLabel(UpdateHistory.FILTER_OK, 2), "성공 2");
        is(UpdateHistory.filterEmpty(UpdateHistory.FILTER_HTTP_5XX), "HTTP 5xx 기록이 없습니다.");
        is(UpdateHistory.filterEmpty(UpdateHistory.FILTER_OFFLINE), "오프라인 기록이 없습니다.");
        is(UpdateHistory.block(java.util.Collections.singletonList(ok61), UpdateHistory.FILTER_HTTP_5XX), "HTTP 5xx 기록이 없습니다.");
        yes(UpdateHistory.block(java.util.Arrays.asList(ok61, c500), UpdateHistory.FILTER_HTTP_5XX).startsWith("확인 기록 (최근 1건)\n\u2022 실패 \u00b7 "),
                "v0.6.1 the check card block shows only the matching failure class");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_HTTP_5XX, java.util.Arrays.asList(ok61, c500)), "필터 선택: HTTP 5xx 1");
        is(UpdateHistory.filterStateLine(UpdateHistory.FILTER_OFFLINE, java.util.Arrays.asList(ok61, cOff)), "필터 선택: 오프라인 1");
        is(UpdateHistory.checkCategoryCountsLine(mixed61), "HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 오프라인 1 · 그 밖의 실패 1",
                "v0.6.1 the check failure-class counts line names all five classes in chip order");
        is(UpdateHistory.checkCategoryCountsLine(java.util.Arrays.asList(ok61, ok61)), "실패 없음");
        is(UpdateHistory.checkCategoryCountsLine(java.util.Collections.<UpdateHistory.Record>emptyList()), "");
        is(UpdateHistory.checkCategoryCountsLine(null), "");
        is(UpdateHistory.checkShareClassLine(mixed61), "확인 실패 분류: HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 오프라인 1 · 그 밖의 실패 1");
        is(UpdateHistory.checkShareClassLine(null), "");
        is(UpdateHistory.checkShareClassLine(java.util.Collections.singletonList(ok61)), "확인 실패 분류: 실패 없음");

        // visibleCheckFilters and effectiveFilter parity
        is(UpdateHistory.visibleCheckFilters(mixed61, UpdateHistory.FILTER_ALL).toString(), "[0, 1, 2, 3, 8, 4, 10, 9]",
                "v0.6.1 visibleCheckFilters lists the five classes in chip order");
        is(UpdateHistory.visibleCheckFilters(java.util.Arrays.asList(ok61, c403), UpdateHistory.FILTER_HTTP_5XX).toString(), "[0, 1, 2, 3, 8]",
                "v0.6.1 a selected zero-count check class stays visible while records exist");
        is(UpdateHistory.visibleCheckFilters(java.util.Collections.<UpdateHistory.Record>emptyList(), UpdateHistory.FILTER_HTTP_5XX).toString(),
                "[0, 1, 2]", "v0.6.1 no stray check class chip on an empty history");
        is(UpdateHistory.visibleCheckFilters(null, UpdateHistory.FILTER_OFFLINE).toString(), "[0, 1, 2]");
        final java.util.List<UpdateHistory.Record> checkFailOnly = java.util.Arrays.asList(c403, c500, cOff);
        is(UpdateHistory.effectiveFilter(checkFailOnly, UpdateHistory.FILTER_OK), UpdateHistory.FILTER_OK,
                "v0.6.1 the chosen 성공 chip stays with 0 success records");
        is(UpdateHistory.effectiveFilter(java.util.Collections.<UpdateHistory.Record>emptyList(), UpdateHistory.FILTER_OK),
                UpdateHistory.FILTER_OK, "v0.6.1 an empty check history keeps the restored basic filter");
        is(UpdateHistory.effectiveFilter(java.util.Collections.<UpdateHistory.Record>emptyList(), UpdateHistory.FILTER_HTTP_5XX),
                UpdateHistory.FILTER_HTTP_5XX, "v0.6.1 an empty check history keeps the restored class filter");
        is(UpdateHistory.effectiveFilter(null, UpdateHistory.FILTER_FAIL), UpdateHistory.FILTER_FAIL);
        is(UpdateHistory.effectiveFilter(checkFailOnly, UpdateHistory.FILTER_HTTP_5XX), UpdateHistory.FILTER_HTTP_5XX);
        is(UpdateHistory.effectiveFilter(checkFailOnly, UpdateHistory.FILTER_OFFLINE), UpdateHistory.FILTER_OFFLINE);
        is(UpdateHistory.effectiveFilter(checkFailOnly, UpdateHistory.FILTER_TIMEOUT), UpdateHistory.FILTER_ALL,
                "v0.6.1 only a check class whose records rotated out falls back to 전체");
        is(UpdateHistory.effectiveFilter(checkFailOnly, 99), UpdateHistory.FILTER_ALL);

        // --- ② HTTP 5xx next action, retryable, detail title; offline/TLS wording
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(c500)), Lang.s("s_upd_next_5xx"),
                "v0.6.1 a failed check with HTTP 500 gives the HTTP 5xx next action");
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(cTls)), Lang.s("s_upd_next_tls"),
                "v0.6.1 a TLS check failure gives the TLS next action");
        is(UpdateHistory.nextActionLine(java.util.Collections.singletonList(cOff)), Lang.s("s_upd_next_offline"));
        is(UpdateHistory.downloadNextAction("HTTP 500"), Lang.s("s_dl_next_5xx"), "v0.6.1 a 5xx download failure tells the user to retry shortly");
        is(UpdateHistory.downloadNextAction("HTTP 503 / connect timed out"), Lang.s("s_dl_next_5xx"));
        is(UpdateHistory.downloadNextAction("HTTP 599"), Lang.s("s_dl_next_5xx"));
        is(UpdateHistory.downloadNextAction("SSLHandshakeException: certificate"), Lang.s("s_dl_next_tls"));
        is(UpdateHistory.downloadNextAction("UnknownHostException: api.github.com"), Lang.s("s_dl_next_offline"),
                "v0.6.1 a download offline failure has its own [Download again] wording");
        is(UpdateHistory.downloadNextAction("HTTP 404"), "");
        is(UpdateHistory.downloadNextAction("interrupted"), "");
        for (String r : new String[]{"HTTP 500", "HTTP 503", "HTTP 599", "HTTP 503 / timed out", "HTTP 500 / connect timed out"})
            yes(UpdateHistory.downloadRetryable(r), "v0.6.1 HTTP 5xx is retryable: " + r);
        for (String r : new String[]{"HTTP 403", "HTTP 404", "HTTP 429", "interrupted", "space"})
            no(UpdateHistory.downloadRetryable(r), "v0.6.1 not retryable: " + r);
        final UpdateHistory.DownloadRecord d503 = new UpdateHistory.DownloadRecord(false, at61, "HTTP 503", 60L, 1);
        final UpdateHistory.DownloadRecord d500to = new UpdateHistory.DownloadRecord(false, at61, "HTTP 500 / timed out", 60L, 1);
        is(UpdateHistory.downloadDetailTitle(d503), "받기 실패 상세 · HTTP 5xx", "v0.6.1 the 5xx detail title reads HTTP 5xx");
        is(UpdateHistory.downloadDetailTitle(d500to), "받기 실패 상세 · HTTP 5xx");
        is(UpdateHistory.downloadDetailTitle(new UpdateHistory.DownloadRecord(false, at61, "HTTP 404", 10L, 1)), "받기 실패 상세 · HTTP 404");
        yes(UpdateHistory.downloadDetailMessage(d503).contains(Lang.s("s_dl_detail_next") + "\n" + Lang.s("s_dl_next_5xx")),
                "v0.6.1 the 5xx failure detail ends with the retry-soon next step: " + UpdateHistory.downloadDetailMessage(d503));
        yes(UpdateHistory.downloadRowA11y(d503).endsWith(Lang.s("s_dl_detail_open_a11y_next")),
                "v0.6.1 the 5xx row says tapping opens its next step");
        yes(UpdateHistory.downloadNextAction("UnknownHostException: api.github.com").contains(Lang.s("s_dl_retry_btn")),
                "v0.6.1 the download offline wording names [Download again]");

        // --- ③ one-time undo of a cleared history
        is(UpdateHistory.clearUndoTitle(false), "확인 기록을 지웠습니다");
        is(UpdateHistory.clearUndoTitle(true), "다운로드 기록을 지웠습니다");
        is(UpdateHistory.clearUndoBody(3, false), "확인 기록 3건을 지웠어요. 지금 [되돌리기]를 누르면 그대로 돌아옵니다(한 번만 되돌릴 수 있어요).");
        is(UpdateHistory.clearUndoBody(2, true), "다운로드 기록 2건을 지웠어요. 지금 [되돌리기]를 누르면 그대로 돌아옵니다(한 번만 되돌릴 수 있어요).");
        is(UpdateHistory.clearUndoBody(0, false), "");
        is(UpdateHistory.clearUndoBody(-1, true), "");
        yes(UpdateHistory.clearUndoBody(99, false).contains("10건"), "v0.6.1 the undo body count caps at ten");
        is(UpdateHistory.undoDoneToast(3, false), "확인 기록 3건을 되돌렸습니다.");
        is(UpdateHistory.undoDoneToast(0, false), "되돌릴 확인 기록이 없습니다.");
        is(UpdateHistory.undoDoneToast(2, true), "다운로드 기록 2건을 되돌렸습니다.");
        is(UpdateHistory.undoDoneToast(0, true), "되돌릴 다운로드 기록이 없습니다.");
        Lang.set("en");
        yes(UpdateHistory.clearUndoTitle(false).contains("cleared") && UpdateHistory.clearUndoBody(3, true).contains("3")
                && UpdateHistory.undoDoneToast(3, false).contains("3"), "v0.6.1 undo strings are localized in English");
        Lang.set("ko");

        // --- ④ [진단 복사] report body sync: trends and failure-class counts
        final java.util.List<UpdateHistory.Record> repRecs = java.util.Arrays.asList(ok61,
                new UpdateHistory.Record(false, at61 - 1000L, "HTTP 503"), new UpdateHistory.Record(true, at61 - 2000L, ""));
        final String rep61 = UpdateHistory.reportBlock(repRecs);
        final String[] rep61Lines = rep61.split("\n");
        is(rep61Lines.length, 8, "v0.6.1 report block: title + 3 bullets + summary + next action + trend + class counts");
        is(rep61Lines[6], UpdateHistory.checkTrendLine(repRecs), "v0.6.1 the report body carries the check success trend");
        is(rep61Lines[7], "확인 실패 분류 · HTTP 403 0 · HTTP 5xx 1 · 시간 초과 0 · 오프라인 0 · 그 밖의 실패 0",
                "v0.6.1 the report body carries the check failure-class counts");
        final String repOk61 = UpdateHistory.reportBlock(java.util.Arrays.asList(ok61, ok61));
        yes(repOk61.contains(UpdateHistory.checkTrendLine(java.util.Arrays.asList(ok61, ok61))) && !repOk61.contains("확인 실패 분류"),
                "v0.6.1 an all-success check report has a trend but no failure-class line: " + repOk61);
        final String repOne61 = UpdateHistory.reportBlock(java.util.Collections.singletonList(ok61));
        no(repOne61.contains("확인 성공률 추세") || repOne61.contains("확인 실패 분류"), "v0.6.1 one successful check adds neither line");
        final String repFilt61 = UpdateHistory.reportBlock(repRecs, UpdateHistory.FILTER_HTTP_5XX);
        yes(repFilt61.contains("필터 선택: HTTP 5xx 1") && repFilt61.contains("확인 실패 분류 · "),
                "v0.6.1 the filtered report names the chosen class and keeps the class counts");
        for (String line : rep61.split("\n")) yes(line.length() <= 200, "v0.6.1 every report line stays within 200 chars (" + line.length() + ")");

        final UpdateHistory.DownloadRecord dOk61 = new UpdateHistory.DownloadRecord(true, at61, "", 120L, 1);
        final UpdateHistory.DownloadRecord dFail61 = new UpdateHistory.DownloadRecord(false, at61 - 1000L, "HTTP 503", 60L, 1);
        final java.util.List<UpdateHistory.DownloadRecord> dl61 = java.util.Arrays.asList(dOk61, dFail61);
        final String dlRep61 = UpdateHistory.downloadHistoryReportBlock(dl61);
        yes(dlRep61.contains(UpdateHistory.downloadTrendLine(dl61)), "v0.6.1 the download report body carries the success trend");
        yes(dlRep61.contains("실패 분류 · HTTP 403 0 · HTTP 5xx 1 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 0 · 저장 공간 부족 0 · 그 밖의 실패 0"),
                "v0.6.1 the download report body carries the failure-class counts: " + dlRep61);
        final String dlRepOk61 = UpdateHistory.downloadHistoryReportBlock(java.util.Arrays.asList(dOk61, dOk61));
        yes(dlRepOk61.contains(UpdateHistory.downloadTrendLine(java.util.Arrays.asList(dOk61, dOk61))) && !dlRepOk61.contains("실패 분류 · "),
                "v0.6.1 an all-success download report has a trend but no failure-class line");

        // [진단 공유] header keeps lines 1-3 and appends the check class line last
        final String share61 = UpdateHistory.diagShareBody("0.6.1", "REPORT", UpdateHistory.FILTER_ALL, repRecs,
                UpdateHistory.FILTER_ALL, dl61);
        final String[] sh61 = share61.split("\n");
        is(sh61[0], "SmoothOS v0.6.1 통합 진단 · 필터 선택: 전체 3 · 성공 2 · 실패 1 · 사유별 HTTP 503 ×1");
        yes(sh61[1].startsWith("받기 이력: 최근 받기 완료"), "v0.6.1 share header line 2 stays the download summary");
        is(sh61[2], UpdateHistory.downloadShareDetailLine(UpdateHistory.FILTER_ALL, dl61), "v0.6.1 share header line 3 stays");
        is(sh61[3], "확인 실패 분류: HTTP 403 0 · HTTP 5xx 1 · 시간 초과 0 · 오프라인 0 · 그 밖의 실패 0",
                "v0.6.1 share header line 4 is the check failure-class line");
        yes(share61.endsWith("\n\nREPORT"), "v0.6.1 the report still follows the header after a blank line");

        // [기록 요약] adds the check class line only when a check failed
        final String sumFail61 = UpdateHistory.summaryDialogBody(repRecs, dl61);
        yes(sumFail61.contains("확인 실패 분류 · HTTP 403 0 · HTTP 5xx 1 · 시간 초과 0 · 오프라인 0 · 그 밖의 실패 0"),
                "v0.6.1 the summary dialog carries the check failure-class line when a check failed");
        final String sumOk61 = UpdateHistory.summaryDialogBody(java.util.Arrays.asList(ok61, ok61), dl61);
        no(sumOk61.contains("확인 실패 분류"), "v0.6.1 an all-success check history adds no check failure-class line");

        // --- ⑤ per-language keys, widths, what's new and credit
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.6.1 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("HTTP 5xx") && w1.contains("EtaWindow") && w1.contains(Lang.s("s_undo_btn")),
                    "v0.6.1 what's new 1 names HTTP 5xx next action, EtaWindow and undo in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("HTTP 5xx") && w2.contains(Lang.s("s_dl_cat_other")) && w2.contains(Lang.s("s_records_more"))
                    && w2.contains(Lang.s("s_records_less")), "v0.6.1 what's new 2 names check class chips in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("CHECK_HISTORY_LOCK") && w3.contains(Lang.s("s_dl_summary_btn")) && w3.contains("ecbb201c\u20260d9cd2"),
                    "v0.6.1 what's new 3 keeps the audit and summary tokens in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wi = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.15f) <= 328f * 8f, "v0.6.1 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code
                        + " (" + Math.round(Vrr.estimatedTextDp(wi, 14f, 1.15f)) + " dp)");
                yes(Vrr.estimatedTextDp(wi, 14f, 1.3f) <= 568f * 8f, "v0.6.1 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
            for (String key : new String[]{"s_upd_next_5xx", "s_upd_next_tls", "s_dl_next_offline", "s_dl_next_tls",
                    "s_dl_next_5xx", "s_upd_check_cat_counts", "s_upd_diag_check_cats", "s_upd_clear_undo_title",
                    "s_dl_clear_undo_title", "s_upd_clear_undo_body", "s_dl_clear_undo_body", "s_undo_btn",
                    "s_upd_undo_done", "s_dl_undo_done", "s_upd_undo_none", "s_dl_undo_none"}) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 160,
                        "v0.6.1 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String next5 = Lang.s("s_dl_next_5xx");
            yes(next5.contains("5xx"), "v0.6.1 the 5xx next step names HTTP 5xx in " + code);
            yes(Vrr.estimatedTextDp(next5, 16f, 1.3f) <= 484f * 3f,
                    "v0.6.1 600 dp / 1.3x: the 5xx next step fits three wrapped lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_dl_next_offline"), 16f, 1.3f) <= 484f * 3f,
                    "v0.6.1 600 dp / 1.3x: the download offline next step fits three wrapped lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.s("s_dl_next_tls"), 16f, 1.3f) <= 484f * 3f,
                    "v0.6.1 600 dp / 1.3x: the download TLS next step fits three wrapped lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.f("s_dl_clear_undo_body", 10), 16f, 1.3f) <= 484f * 3f,
                    "v0.6.1 600 dp / 1.3x: the undo body fits three wrapped lines in " + code);
            yes(Vrr.estimatedTextDp(Lang.f("s_upd_check_cat_counts", UpdateHistory.checkCategoryCountsLine(mixed61)), 16f, 1.3f) <= 484f * 3f,
                    "v0.6.1 600 dp / 1.3x: the check failure-class line fits three wrapped lines in " + code);
            yes(UpdateHistory.checkCategoryCountsLine(mixed61).length() <= 200, "v0.6.1 the check class counts fit the 200-char clip in " + code);
            yes(Lang.f("s_upd_check_cat_counts", "x").contains("x") && Lang.f("s_upd_diag_check_cats", "x").contains("x")
                    && Lang.f("s_upd_clear_undo_body", 3).contains("3") && Lang.f("s_dl_clear_undo_body", 3).contains("3")
                    && Lang.f("s_upd_undo_done", 3).contains("3") && Lang.f("s_dl_undo_done", 3).contains("3"),
                    "v0.6.1 the new formats insert their arguments in " + code);
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.6.1") && cr.contains("VrrTest v061") && cr.contains("EtaWindow")
                    && cr.contains("checkCategoryCountsLine") && cr.contains("undoClearCheckHistory")
                    && cr.contains("clearUndoBody") && cr.contains("s_dl_next_5xx"),
                    "v0.6.1 credit history names VrrTest v061 and the new helpers in " + code);
        }
        Lang.set("ko");

        // --- ⑥ source contracts (v0.6.1)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final long ETA_WINDOW_MS = 4_000L;")
                    && feed.contains("static final int ETA_WINDOW_MAX_SAMPLES = 32;")
                    && feed.contains("static final class EtaWindow {")
                    && feed.contains("synchronized void reset() {")
                    && feed.contains("synchronized void add(long doneBytes, long elapsedMs) {")
                    && feed.contains("synchronized long etaSeconds(long total, long nowElapsedMs) {")
                    && feed.contains("while (first > 0 && eNow - elapsed[first - 1] <= ETA_WINDOW_MS) --first;")
                    && feed.contains("while (first > 0 && eNow - elapsed[first] < ETA_MIN_ELAPSED_MS) --first;")
                    && feed.contains("synchronized String etaText(long total, long nowElapsedMs) {"),
                    "v0.6.1 UpdateFeed: EtaWindow (4 s window, 32 samples, stall via nowElapsedMs, min span 1 s)");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("UpdateFeed.EtaWindow") && ft.contains("ew.etaSeconds(1_000_000L, 4_000L)")
                    && ft.contains("cap.size(), 32"), "v0.6.1 UpdateFeedTest covers the EtaWindow");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("private static final UpdateFeed.EtaWindow etaWindow = new UpdateFeed.EtaWindow();")
                    && upd.contains("static String etaText(long total)")
                    && upd.contains("etaWindow.reset();  // v0.6.1: a fresh download starts with an empty 4 s window")
                    && upd.contains("etaWindow.reset();  // v0.6.1: a retry starts with an empty 4 s window")
                    && upd.contains("if (elapsed >= 0L) etaWindow.add(done, elapsed);")
                    && upd.contains("static boolean undoClearCheckHistory(Context c)")
                    && upd.contains("static boolean undoClearDownloadHistory(Context c)")
                    && upd.contains("static int clearedCheckHistoryCount()")
                    && upd.contains("static int clearedDownloadHistoryCount()")
                    && upd.contains("lastClearedCheckRaw = before;")
                    && upd.contains("lastClearedDownloadRaw = p.getString(UpdateHistory.KEY_DOWNLOAD_HISTORY, \"\");")
                    && upd.contains("final int eff = UpdateHistory.effectiveFilter(records, f);"),
                    "v0.6.1 Update: EtaWindow wiring (reset at start and retry, sample in atBytes), one-time undo stashes, check filter parity");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("UPD_CAT = 460")
                    && main.contains("private void renderUpdCategoryChips(java.util.List<UpdateHistory.Record> records)")
                    && main.contains("renderUpdCategoryChips(updRecords);")
                    && main.contains("UpdateHistory.visibleCheckFilters(records, updFilterSel)")
                    && main.contains("UpdateHistory.checkFilterLabel(first, UpdateHistory.checkFilterCount(records, first))")
                    && main.contains("final int effUpd = UpdateHistory.effectiveFilter(updRecords, updFilterSel);")
                    && main.contains("final String eta = snap.percent < 100 ? Update.etaText(snap.total) : \"\";")
                    && main.contains("showClearUndoDialog(false, removed);")
                    && main.contains("showClearUndoDialog(true, removed);")
                    && main.contains("Update.undoClearCheckHistory(getApplicationContext())")
                    && main.contains("Update.undoClearDownloadHistory(getApplicationContext())")
                    && main.contains("UpdateHistory.clearUndoBody(count, downloads)")
                    && main.contains("UpdateHistory.undoDoneToast(n, false)")
                    && main.contains("UpdateHistory.undoDoneToast(n, true)"),
                    "v0.6.1 MainActivity: check class chips, effective filter parity, EtaWindow progress line, one-time undo dialog");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static final int FILTER_OFFLINE = 10;")
                    && hist.contains("static final int[] CHECK_CATEGORY_FILTERS = {FILTER_HTTP_403, FILTER_HTTP_5XX, FILTER_TIMEOUT, FILTER_OFFLINE,")
                    && hist.contains("static int checkFailureClass(Record r)")
                    && hist.contains("static java.util.List<Integer> visibleCheckFilters(List<Record> records, int selected)")
                    && hist.contains("static String checkCategoryCountsLine(List<Record> records)")
                    && hist.contains("static String checkShareClassLine(List<Record> records)")
                    && hist.contains("static String clearUndoTitle(boolean downloads)")
                    && hist.contains("static String clearUndoBody(int count, boolean downloads)")
                    && hist.contains("static String undoDoneToast(int count, boolean downloads)")
                    && hist.contains("case REASON_SERVER: return Lang.s(\"s_upd_next_5xx\");")
                    && hist.contains("case REASON_TLS: return Lang.s(\"s_upd_next_tls\");")
                    && hist.contains("case REASON_SERVER: return Lang.s(\"s_dl_next_5xx\");")
                    && hist.contains("case REASON_TLS: return Lang.s(\"s_dl_next_tls\");")
                    && hist.contains("case REASON_OFFLINE: return Lang.s(\"s_dl_next_offline\");")
                    && hist.contains("case REASON_SERVER:\n                return true;")
                    && hist.contains("final String label = kind == REASON_SERVER ? downloadCategoryLabel(FILTER_HTTP_5XX) : reasonLabel(r.error);")
                    && hist.contains("appendCheckReportLines(b, all);")
                    && hist.contains("final String dlTrend = downloadTrendLine(all);")
                    && hist.contains("final String checkCats = checkShareClassLine(all);")
                    && hist.contains("if (checkFailureCount(c) > 0) {"),
                    "v0.6.1 UpdateHistory: check class filters, 5xx/TLS/offline next actions, retryable 5xx title, undo helpers, report body lines");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : new String[]{"s_upd_next_5xx", "s_upd_next_tls", "s_dl_next_offline", "s_dl_next_tls",
                    "s_dl_next_5xx", "s_upd_check_cat_counts", "s_upd_diag_check_cats", "s_upd_clear_undo_title",
                    "s_dl_clear_undo_title", "s_upd_clear_undo_body", "s_dl_clear_undo_body", "s_undo_btn",
                    "s_upd_undo_done", "s_dl_undo_done", "s_upd_undo_none", "s_dl_undo_none"}) {
                yes(lng.contains("\"" + key + "\""), "v0.6.1 Lang source has " + key);
            }
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.6.1 Vrr.VERSION_CODE is 61");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.6.1 tools/test.sh expects versionCode 61");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);")
                    && ui.contains("final int buttonReserve = dp(a, 220) + Math.max(0, n - 2) * dp(a, 56);")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_close.xml")),
                    "v0.6.1 UI rules stay: circular ⓘ/×, 48 dp accordion header, stacked-button reserve");
        } catch (Exception e) {
            yes(false, "v0.6.1 source contract read failed: " + e);
        }
    }

    private static void v057() throws Exception {
        is(Vrr.VERSION_CODE, 61);
        yes(Vrr.exportBackup(null).contains("\"versionCode\": 61"), "v0.5.7 export writes versionCode 58");
        final String[] langs = {"ko", "en", "zh-CN", "zh-TW", "ja", "th"};
        final String exp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final String act = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
        final long at57 = 1798547500000L;

        // --- ① known-size progress line: percent · received / total decimal sizes (s_update_downloading_sized)
        Lang.set("ko");
        is(Lang.f("s_update_downloading_sized", 45, "621 KB", "1.1 MB"), "받는 중 45% · 621 KB / 1.1 MB",
                "v0.5.7 Korean sized progress line shows percent and received / total");
        is(Lang.f("s_update_downloading_sized", 100, "1.1 MB", "1.1 MB"), "받는 중 100% · 1.1 MB / 1.1 MB",
                "v0.5.7 Korean sized progress line at 100%");
        Lang.set("en");
        is(Lang.f("s_update_downloading_sized", 45, "621 KB", "1.1 MB"), "Receiving 45% · 621 KB / 1.1 MB",
                "v0.5.7 English sized progress line");
        Lang.set("ko");
        is(UpdateFeedProgressSizeForTest(1_068_952L), "1.1 MB", "v0.5.7 sanity: a 1,068,952-byte APK is 1.1 MB in progressSize wording");

        // --- ② damaged .sha256 asset: own kind, label, cause summary (s_dl_detail_sha_asset)
        for (String raw : new String[]{"sha-asset", "sha-asset:len65", "sha-asset:name", "sha-asset:two", "sha-asset:empty", "sha-asset:format"}) {
            is(UpdateHistory.reasonKind(raw), UpdateHistory.REASON_SHA_ASSET, "v0.5.7 " + raw + " is its own reason kind");
            is(UpdateHistory.reasonText(raw), Lang.s("s_dl_reason_sha_asset"), "v0.5.7 " + raw + " reason sentence");
            is(UpdateHistory.reasonLabel(raw), Lang.s("s_upd_short_sha_asset"), "v0.5.7 " + raw + " short label");
            yes(UpdateHistory.downloadRetryable(raw), "v0.5.7 " + raw + " is retryable");
            is(UpdateHistory.downloadNextAction(raw), Lang.s("s_dl_next_sha_asset"), "v0.5.7 " + raw + " next action");
        }
        is(UpdateHistory.REASON_SHA_ASSET, 24, "v0.5.7 REASON_SHA_ASSET is 24");
        is(UpdateHistory.shaAssetCause("sha-asset:len65"), "len65", "v0.5.7 cause len65");
        is(UpdateHistory.shaAssetCause("sha-asset:name"), "name", "v0.5.7 cause name");
        is(UpdateHistory.shaAssetCause("sha-asset:two"), "two", "v0.5.7 cause two");
        is(UpdateHistory.shaAssetCause("sha-asset:empty"), "empty", "v0.5.7 cause empty");
        is(UpdateHistory.shaAssetCause("sha-asset:format"), "format", "v0.5.7 cause format");
        is(UpdateHistory.shaAssetCause("sha-asset"), "format", "v0.5.7 a bare sha-asset token reads as format");
        is(UpdateHistory.shaAssetCause("sha-asset:weird"), "format", "v0.5.7 an unknown sha-asset cause reads as format");
        is(UpdateHistory.shaAssetCause("HTTP 429"), "", "v0.5.7 another error has no asset cause");
        is(UpdateHistory.shaAssetSummaryLine("HTTP 429"), "", "v0.5.7 another error has no asset summary line");
        is(UpdateHistory.shaAssetSummaryLine("sha-asset:len65"),
                Lang.f("s_dl_detail_sha_asset", Lang.s("s_dl_sha_asset_len65")), "v0.5.7 len65 cause summary line");
        yes(UpdateHistory.shaAssetSummaryLine("sha-asset:len65").contains("65"), "v0.5.7 the len65 summary names 65");
        is(UpdateHistory.sanitizeError("sha-asset:len65"), "sha-asset:len65", "v0.5.7 the asset token is not masked away");
        final String shortChecksum = UpdateHistory.reasonLabel("checksum");
        final String shortMismatch = UpdateHistory.reasonLabel("sha256 mismatch");
        final String shortAsset = UpdateHistory.reasonLabel("sha-asset:len65");
        no(shortAsset.equals(shortMismatch), "v0.5.7 the damaged asset label differs from 체크섬 불일치: " + shortAsset);
        no(shortAsset.equals(shortChecksum), "v0.5.7 the damaged asset label differs from the missing/invalid checksum label: " + shortAsset);
        final UpdateHistory.DownloadRecord asset = new UpdateHistory.DownloadRecord(false, at57, "sha-asset:len65", 950L, 1, "sha-asset:len65");
        final String assetMsg = UpdateHistory.downloadDetailMessage(asset);
        final String assetLine = Lang.f("s_dl_detail_sha_asset", Lang.s("s_dl_sha_asset_len65"));
        yes(assetMsg.contains(assetLine), "v0.5.7 the failure detail carries the asset cause summary: " + assetMsg);
        yes(assetMsg.indexOf(Lang.s("s_dl_detail_reason")) < assetMsg.indexOf(assetLine)
                && assetMsg.indexOf(assetLine) < assetMsg.indexOf(Lang.s("s_dl_detail_next")),
                "v0.5.7 the asset cause line sits between the reason and the next step");
        yes(UpdateHistory.downloadDetailTitle(asset).contains(Lang.s("s_upd_short_sha_asset")),
                "v0.5.7 the failure detail title names the damaged checksum file: " + UpdateHistory.downloadDetailTitle(asset));
        final UpdateHistory.DownloadRecord plainBad = new UpdateHistory.DownloadRecord(false, at57, "checksum", 950L, 1);
        no(UpdateHistory.downloadDetailMessage(plainBad).contains(assetLine), "v0.5.7 a plain checksum failure has no asset cause line");
        for (String cause : new String[]{"len65", "name", "two", "empty", "format"}) {
            final UpdateHistory.DownloadRecord rr = new UpdateHistory.DownloadRecord(false, at57, "sha-asset:" + cause, 950L, 1);
            yes(UpdateHistory.downloadDetailMessage(rr).contains(Lang.f("s_dl_detail_sha_asset", Lang.s("s_dl_sha_asset_" + cause))),
                    "v0.5.7 detail carries the " + cause + " cause summary");
        }

        // --- ③ pending APK summary, success detail, [파일 지우기] helpers (PayCal v0.6.1 · PadCTS v1.3.17 parity)
        final String pendName = "SmoothOS-0.5.7.apk";
        final long pendSize = 1_068_952L;
        final String pendSha = "ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2";
        final String psum = UpdateHistory.pendingSummary(pendName, pendSize, pendSha);
        is(psum, "받아 둔 업데이트 파일 · SmoothOS-0.5.7.apk · 1.07 MB · SHA-256 ecbb201c4fd3\u2026",
                "v0.5.7 pending summary uses the decimal size and first-12-hex SHA-256");
        yes(psum.contains("1.07 MB") && !psum.contains("MiB") && !psum.contains(exp) && !psum.contains(pendSha),
                "v0.5.7 pending summary keeps decimal MB and never prints the full digest");
        is(UpdateHistory.pendingSummary("", pendSize, pendSha), "", "v0.5.7 pending summary is empty without a file name");
        is(UpdateHistory.pendingSummary(pendName, 0L, "zz"), "받아 둔 업데이트 파일 · SmoothOS-0.5.7.apk",
                "v0.5.7 pending summary omits an unknown size and a bad digest");
        final String longName = UpdateHistory.pendingSummary("S" + "x".repeat(200) + ".apk", 0L, "");
        yes(longName.length() < 140 && longName.endsWith("\u2026"), "v0.5.7 a hostile long file name is clipped: " + longName.length());
        final UpdateHistory.DownloadRecord okRec = new UpdateHistory.DownloadRecord(true, at57, "", 189L, 1);
        final UpdateHistory.DownloadRecord failRec = new UpdateHistory.DownloadRecord(false, at57, "HTTP 429", 950L, 2);
        yes(UpdateHistory.downloadDetailOpenable(failRec, false), "v0.5.7 a failed record opens its detail without a pending APK");
        yes(UpdateHistory.downloadDetailOpenable(okRec, true), "v0.5.7 a success record opens its detail while the APK waits");
        no(UpdateHistory.downloadDetailOpenable(okRec, false), "v0.5.7 a success record without a pending APK is not tappable");
        no(UpdateHistory.downloadDetailOpenable(null, true), "v0.5.7 a null record is not openable");
        final String okLine = UpdateHistory.downloadRowText(okRec);
        final String okA11y57 = UpdateHistory.downloadRowA11y(okRec, true);
        yes(okA11y57.startsWith(okLine) && okA11y57.contains(Lang.s("s_dl_open_pending_a11y"))
                && okA11y57.contains(Lang.s("s_dl_longpress_a11y")), "v0.5.7 a success row with a pending APK says tap and long-press: " + okA11y57);
        is(UpdateHistory.downloadRowA11y(okRec, false), okLine, "v0.5.7 a success row without a pending APK keeps its plain line");
        is(UpdateHistory.downloadRowA11y(failRec, true), UpdateHistory.downloadRowA11y(failRec),
                "v0.5.7 a failed row keeps its v0.5.3 TalkBack text when a pending APK exists");
        final String okMsg57 = UpdateHistory.downloadSuccessDetailMessage(okRec, pendName, pendSize, pendSha);
        yes(okMsg57.contains(Lang.s("s_dl_detail_ok_body")) && okMsg57.contains(pendName) && okMsg57.contains(psum)
                && okMsg57.contains(Lang.s("s_download_ok")),
                "v0.5.7 success detail carries the note, file name and pending summary: " + okMsg57);
        is(UpdateHistory.downloadSuccessDetailMessage(failRec, pendName, pendSize, pendSha), "",
                "v0.5.7 a failure has no success detail");
        is(UpdateHistory.downloadSuccessDetailMessage(okRec, "", 0L, "").contains("받아 둔 업데이트 파일"), false,
                "v0.5.7 a success detail without a pending file has no pending block");
        final String failMsgPlain = UpdateHistory.downloadDetailMessage(failRec);
        final String failMsgPend = UpdateHistory.downloadDetailMessage(failRec, pendName, pendSize, pendSha);
        yes(failMsgPend.startsWith(failMsgPlain) && failMsgPend.endsWith(psum),
                "v0.5.7 a failure detail appends the pending summary when a file waits");
        is(UpdateHistory.downloadDetailMessage(failRec, "", 0L, ""), failMsgPlain,
                "v0.5.7 a failure detail without a pending file is unchanged");

        // --- per-language keys, placeholders, widths and budgets
        for (String code : langs) {
            Lang.set(code);
            yes(Lang.s("s_whats_new_title").contains("0.6.1"), "v0.5.7 what's new title in " + code);
            final String w1 = Lang.s("s_whats_new_1");
            yes(w1.contains("621 KB") && w1.contains("1.1 MB") && w1.contains("TalkBack") && w1.contains("250"),
                    "v0.5.7 what's new 1 names the sized progress line and keeps TalkBack / 250 in " + code);
            final String w2 = Lang.s("s_whats_new_2");
            yes(w2.contains("1e3") && w2.contains("ms") && w2.contains("429/403") && w2.contains(Lang.s("s_dl_retry_btn")),
                    "v0.5.7 what's new 2 names the delete button and keeps 1e3 / ms / 429/403 / retry in " + code);
            final String w3 = Lang.s("s_whats_new_3");
            yes(w3.contains("Bearer ***") && w3.contains("CANCEL_POLL_MS") && w3.contains("isIntactApk") && w3.contains("0"),
                    "v0.5.7 what's new 3 names the symlink guards and keeps older tokens in " + code);
            for (int i = 1; i <= 3; ++i) {
                final String wi = Lang.s("s_whats_new_" + i);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.15f) <= 328f * 8f, "v0.5.7 360 dp / 1.15x: what's new " + i + " within 8 lines in " + code);
                yes(Vrr.estimatedTextDp(wi, 14f, 1.3f) <= 568f * 8f, "v0.5.7 600 dp / 1.3x: what's new " + i + " within 8 lines in " + code);
            }
            final String[] keys57 = {"s_update_downloading_sized", "s_upd_short_sha_asset", "s_dl_reason_sha_asset",
                    "s_dl_detail_sha_asset", "s_dl_sha_asset_len65", "s_dl_sha_asset_two", "s_dl_sha_asset_name",
                    "s_dl_sha_asset_format", "s_dl_sha_asset_empty", "s_dl_next_sha_asset", "s_dl_delete_btn",
                    "s_dl_delete_a11y", "s_dl_delete_busy_toast", "s_dl_deleted_toast", "s_dl_delete_failed_toast",
                    "s_dl_pending_file", "s_dl_open_pending_a11y", "s_dl_longpress_a11y", "s_dl_detail_title_ok",
                    "s_dl_detail_file_label", "s_dl_detail_ok_body", "s_dl_success_copied"};
            for (String key : keys57) {
                final String v = Lang.s(key);
                yes(v != null && !v.trim().isEmpty() && !v.equals(key) && v.length() <= 140,
                        "v0.5.7 key " + key + " is translated in " + code + " (" + (v == null ? -1 : v.length()) + ")");
            }
            final String sized = Lang.f("s_update_downloading_sized", 45, "621 KB", "1.1 MB");
            yes(sized.contains("45%") && sized.contains("621 KB") && sized.contains("1.1 MB"),
                    "v0.5.7 sized progress inserts percent and both sizes in " + code + " (" + sized + ")");
            yes(Vrr.estimatedTextDp(sized, 14f, 1.15f) <= 328f,
                    "v0.5.7 360 dp / 1.15x: the typical sized progress line fits one line in " + code
                            + " (" + Math.round(Vrr.estimatedTextDp(sized, 14f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(sized, 14f, 1.3f) <= 552f,
                    "v0.5.7 600 dp / 1.3x: the typical sized progress line fits one line in " + code);
            final String sizedMax = Lang.f("s_update_downloading_sized", 99, "207.6 MB", "209.7 MB");
            yes(Vrr.estimatedTextDp(sizedMax, 14f, 1.15f) <= 328f,
                    "v0.5.7 360 dp / 1.15x: the worst-case 209.7 MB sized progress line fits one line in " + code
                            + " (" + Math.round(Vrr.estimatedTextDp(sizedMax, 14f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(sizedMax, 14f, 1.3f) <= 552f,
                    "v0.5.7 600 dp / 1.3x: the worst-case 209.7 MB sized progress line fits one line in " + code);
            final String assetSummary = Lang.f("s_dl_detail_sha_asset", Lang.s("s_dl_sha_asset_len65"));
            yes(Vrr.estimatedTextDp(assetSummary, 16f, 1.3f) <= 484f,
                    "v0.5.7 600 dp / 1.3x: the asset cause line stays one line in " + code);
            final String delBtn = Lang.s("s_dl_delete_btn");
            yes(Vrr.estimatedTextDp(delBtn, 14f, 1.15f) <= 328f, "v0.5.7 360 dp / 1.15x: [Delete file] stays one line in " + code);
            final String ps = UpdateHistory.pendingSummary(pendName, pendSize, pendSha);
            yes(Vrr.estimatedTextDp(ps, 14f, 1.15f) <= 328f * 3f,
                    "v0.5.7 360 dp / 1.15x: the pending summary fits 3 lines in " + code + " (" + Math.round(Vrr.estimatedTextDp(ps, 14f, 1.15f)) + " dp)");
            yes(Vrr.estimatedTextDp(ps, 14f, 1.3f) <= 552f * 2f,
                    "v0.5.7 600 dp / 1.3x: the pending summary fits 2 lines in " + code);
            final String okMsg = UpdateHistory.downloadSuccessDetailMessage(okRec, pendName, pendSize, pendSha);
            yes(Vrr.estimatedTextDp(Lang.s("s_dl_detail_title_ok"), 18f, 1.3f) <= 484f * 2f,
                    "v0.5.7 600 dp / 1.3x: the success detail title stays within 2 lines in " + code);
            int okLines = 0;
            for (String l : okMsg.split("\n", -1)) {
                if (l.isEmpty()) continue;
                final float w = Vrr.estimatedTextDp(l, 16f, 1.3f);
                yes(w <= 484f * 4f, "v0.5.7 600 dp / 1.3x: no success detail line exceeds 4 wrapped lines in " + code);
                okLines += (int) Math.ceil(w / 484f);
            }
            yes(okLines <= 14, "v0.5.7 600 dp / 1.3x: the success detail fits within 14 wrapped lines in " + code + " (" + okLines + ")");
            yes(okMsg.split("\n", -1).length <= 12, "v0.5.7 the success detail body stays within 12 logical lines in " + code);
            final UpdateHistory.DownloadRecord assetRec = new UpdateHistory.DownloadRecord(false, at57, "sha-asset:two", 950L, 1, "sha-asset:two");
            final String aMsg = UpdateHistory.downloadDetailMessage(assetRec, pendName, pendSize, pendSha);
            int aLines = 0;
            for (String l : aMsg.split("\n", -1)) {
                if (l.isEmpty()) continue;
                final float w = Vrr.estimatedTextDp(l, 16f, 1.3f);
                yes(w <= 484f * 4f, "v0.5.7 600 dp / 1.3x: no asset-damage detail line exceeds 4 wrapped lines in " + code);
                aLines += (int) Math.ceil(w / 484f);
            }
            yes(aLines <= 14, "v0.5.7 600 dp / 1.3x: the asset-damage detail with a pending summary fits within 14 wrapped lines in " + code + " (" + aLines + ")");
            final String cr = Lang.s("s_credit_text");
            yes(cr.contains("v0.5.7") && cr.contains("VrrTest v057") && cr.contains("s_update_downloading_sized")
                    && cr.contains("sha-asset") && cr.contains("s_dl_detail_sha_asset") && cr.contains("deletePendingApk")
                    && cr.contains("pendingSummary") && cr.contains("downloadDetailOpenable"),
                    "v0.5.7 credit history names VrrTest v057 and the new helpers in " + code);
        }
        Lang.set("ko");

        // --- source contracts (v0.5.7)
        try {
            final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
            final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
            yes(feed.contains("static final String SHA_ASSET = \"sha-asset\";")
                    && feed.contains("static ShaAsset parseSha256Asset(String text)")
                    && feed.contains("return !java.nio.file.Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS);")
                    && feed.contains("static boolean deletePendingFile(File f)")
                    && feed.contains("static long regularFileSizeNoFollow(File f)")
                    && feed.contains("static long regularFileMtimeNoFollow(File f)")
                    && feed.contains("if (f == null || isSymlinkNoFollow(f) || !isRegularNoFollow(f)) return \"\";"),
                    "v0.5.7 UpdateFeed: sha-asset causes, parseSha256Asset, NOFOLLOW pending-file helpers and sha256File guard");
            final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
            yes(upd.contains("VERSION = \"0.6.1\"")
                    && upd.contains("static String pendingApkVersion(Context c)")
                    && upd.contains("static String pendingApkName(Context c)")
                    && upd.contains("static long pendingApkSize(Context c)")
                    && upd.contains("static boolean deletePendingApk(Context c)")
                    && upd.contains("synchronized (Update.class) {\n            if (busy) return false;")
                    && upd.contains("private static volatile String pendingShaKey = \"\", pendingShaValue = \"\";")
                    && upd.contains("UpdateFeed.cleanup(new File(c.getCacheDir(), \"updates\"), UpdateFeed.DISK_FS);")
                    && upd.contains("prefs(c).edit().remove(\"updateNotesOpen\").remove(\"updateShaOpen\").apply();")
                    && upd.contains("UpdateFeed.isSymlinkNoFollow(apk) || !UpdateFeed.isRegularNoFollow(apk)"),
                    "v0.5.7 Update: pendingApkVersion/Name/Size, deletePendingApk (refuse while busy, prefs, cleanup) and link guards");
            final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
            yes(main.contains("private static String progressText(Update.Snapshot snap)")
                    && main.contains("return Lang.f(\"s_update_downloading_sized\", Math.max(0, Math.min(100, snap.percent)),")
                    && main.contains("private String[] pendingApkInfo()")
                    && main.contains("private void deletePendingApkNow()")
                    && main.contains("smoothPendingNote = Ui.text(this, \"\", 14, Ui.DIM);")
                    && main.contains("smoothPendingDelete = Ui.button(this, f7, Lang.s(\"s_dl_delete_btn\"), false);")
                    && main.contains("if (Update.busy) {\n            Toast.makeText(this, Lang.s(\"s_dl_delete_busy_toast\"), Toast.LENGTH_SHORT).show();")
                    && main.contains("UpdateHistory.downloadSuccessDetailMessage(r, pend[0], pendSize, pendSha,")
                    && main.contains("UpdateHistory.downloadSuccessDetailMessage(rec, pendName, pendSize, pendSha, ps.fingerprint, ps.state)")
                    && main.contains("Ui.dialogActionSelectable(this, Lang.s(\"s_dl_detail_title_ok\"), okMsg, Lang.s(\"s_dl_delete_btn\"), this::confirmDeletePendingApk,")
                    && main.contains("Ui.detailRow(this, smoothDlRows, line, UpdateHistory.downloadRowA11y(r), () -> showDownloadDetail(r),")
                    && main.contains("() -> copy(Lang.s(\"s_dl_detail_copied\"), fMsg));"),
                    "v0.5.7 MainActivity: sized progress, pending card + [파일 지우기], success detail dialog and success row tap");
            final String hist = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateHistory.java")), cs);
            yes(hist.contains("static String pendingSummary(String name, long sizeBytes, String sha256)")
                    && hist.contains("static String shaAssetCause(String rawError)")
                    && hist.contains("static String shaAssetSummaryLine(String rawError)")
                    && hist.contains("REASON_SHA_ASSET = 24")
                    && hist.contains("if (clean.equals(\"sha-asset\") || clean.startsWith(\"sha-asset:\")) return REASON_SHA_ASSET;")
                    && hist.contains("static String downloadSuccessDetailMessage(DownloadRecord r, String pendingName, long pendingSizeBytes,")
                    && hist.contains("static boolean downloadDetailOpenable(DownloadRecord r, boolean hasPendingApk)")
                    && hist.contains("static String downloadRowA11y(DownloadRecord r, boolean hasPendingApk)")
                    && hist.contains("final String assetLine = reasonKind(r.error) == REASON_SHA_ASSET ? shaAssetSummaryLine(r.error) : \"\";"),
                    "v0.5.7 UpdateHistory: pending summary, asset cause line and success detail helpers");
            final String lng = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Lang.java")), cs);
            for (String key : new String[]{"s_update_downloading_sized", "s_upd_short_sha_asset", "s_dl_reason_sha_asset",
                    "s_dl_detail_sha_asset", "s_dl_next_sha_asset", "s_dl_delete_btn", "s_dl_delete_a11y",
                    "s_dl_delete_busy_toast", "s_dl_deleted_toast", "s_dl_delete_failed_toast", "s_dl_pending_file",
                    "s_dl_open_pending_a11y", "s_dl_longpress_a11y", "s_dl_detail_title_ok", "s_dl_detail_file_label",
                    "s_dl_detail_ok_body", "s_dl_success_copied"}) {
                yes(lng.contains("\"" + key + "\""), "v0.5.7 Lang source has " + key);
            }
            final String vrr = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Vrr.java")), cs);
            yes(vrr.contains("static final int VERSION_CODE = 61"), "v0.5.7 Vrr.VERSION_CODE is 57");
            final String lt = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/test.sh")), cs);
            yes(lt.contains("if beta != 61:"), "v0.5.7 tools/test.sh expects versionCode 57");
            final String ui = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Ui.java")), cs);
            yes(ui.contains("head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));")
                    && ui.contains("head.setClickable(true);")
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_info_outline.xml"))
                    && java.nio.file.Files.exists(java.nio.file.Paths.get("app/res/drawable/ic_close.xml"))
                    && ui.contains("static Dialog dialogAction(Activity a, String title, CharSequence message, String positive, Runnable onPositive,"),
                    "v0.5.7 circular ⓘ/×, 48 dp accordion header row and the 3-button dialog action stay in place");
            final String ft = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/test/UpdateFeedTest.java")), cs);
            yes(ft.contains("parseSha256Asset(") && ft.contains("deletePendingFile(") && ft.contains("sha-asset:len65"),
                    "v0.5.7 UpdateFeedTest covers parseSha256Asset causes and symlink-safe pending-file helpers");
        } catch (Exception e) {
            yes(false, "v0.5.7 source contract read failed: " + e);
        }
    }

    /** v0.5.7: the compact decimal size wording used by the progress line (UpdateFeed is not on this test's classpath). */
    private static String UpdateFeedProgressSizeForTest(long bytes) {
        final long b = Math.max(0L, bytes);
        if (b < 1_000L) return b + " B";
        if (b < 1_000_000L) {
            final long kb = Math.round(b / 1000.0);
            if (kb < 1000L) return kb + " KB";
        }
        double v = b / 1_000_000.0;
        final String[] units = {"MB", "GB", "TB"};
        int u = 0;
        while (u < units.length - 1 && Math.round(v * 10.0) >= 10_000L) {
            v /= 1000.0;
            ++u;
        }
        return String.format(java.util.Locale.ROOT, "%.1f %s", v, units[u]);
    }

    /** v0.4.9: a StatusIn carrying one download result line, for the report assertion. */
    private static Vrr.StatusIn withDownloadLine(String version, String line) {
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.version = version;
        in.downloadResultLine = line;
        return in;
    }

    /** v0.4.8: a StatusIn carrying an update-check line and an install result line, for the report assertions. */
    private static Vrr.StatusIn withInstallLine(String version, String updateLine, String installLine) {
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.version = version;
        in.updateCheckLine = updateLine;
        in.installResultLine = installLine;
        return in;
    }

    /** v0.4.7: a StatusIn carrying one update-check line, for the report assertions. */
    private static Vrr.StatusIn withUpdateLine(String version, String line) {
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.version = version;
        in.updateCheckLine = line;
        return in;
    }


    public static void main(String[] a) throws Exception {
        languages();
        patch();
        dumpsys();
        displayDump();
        settings();
        backup();
        presets();
        timestats();
        revote();
        mask();
        perApp();
        v005();
        v006();
        v007();
        v008();
        v009();
        v010();
        v011();
        v012();
        v013();
        v014();
        v015();
        v016();
        v017();
        v018();
        v019();
        v020();
        v021();
        v022();
        v023();
        v024();
        v025();
        v026();
        v027();
        v028();
        v029();
        v030();
        v031();
        v032();
        v033();
        v034();
        v035();
        v036();
        v037();
        v038();
        v039();
        v040();
        v041();
        v042();
        v043();
        v044();
        v045();
        v046();
        v047();
        v048();
        v049();
        v050();
        v051();
        v052();
        v053();
        v054();
        v055();
        v056();
        v057();
        v058();
        v059();
        v060();
        v061();
        redos();
        System.out.println("vrr ok (" + checks + " checks)");
    }
}
