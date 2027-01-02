package dev.warage.smoothos;

import static dev.warage.smoothos.Lang.t;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;

/**
 * Four pages beside (or, on a narrow screen, above) one place that always says how things stand. Handhelds are wide and
 * low, so the state and the way around stay in view on the left while a page scrolls on the right.
 */
public class MainActivity extends Activity {
    private static final int HOME = 0, SMOOTH = 1, PICTURE = 2, LAB = 3, CONNECTION = 4, APP = 5;
    private static final String[][] PAGES = {{"홈", "Home"}, {"SmoothOS", "SmoothOS"}, {"화질", "Picture"}, {"실험실", "Lab"}, {"연결", "Connection"}, {"앱 정보", "About"}};
    private static final String[] TAB_KEYS = {"tab_home", "tab_smooth", "tab_picture", "tab_lab", "tab_connection", "tab_app"};
    private static final int MODE = 100, WINDOW = 110, PICK = 1, CHOICES = 1000;
    private static final int FLOOR = 300, THEMES = 310, LANGS = 320, COOLDOWNS = 330, CMD_TABS = 340, APP_RATE = 350, UNSUPPORTED_CHIPS = 360, DOC_FILTER = 370, APP_FILTER = 380, APP_SORT = 390, UPD_FILTER = 400, DL_FILTER = 410, DL_CAT = 420, UPD_CAT = 460;
    private static final int[] COOLDOWN_SEC = {10, 20, 60, 120};
    private static final int[] FLOOR_VALUES = {0, 60};
    private int[] smoothAppRateIds = {Vrr.RATE_120, Vrr.RATE_144, Vrr.RATE_90};
    private static final String[] THEME_VALUES = {"system", "light", "dark"};
    private static final String[] LANG_VALUES = {"system", "ko", "en", "zh-CN", "zh-TW", "ja", "th"};
    private static final int[] MODES = {Broker.OFF, Broker.GAMES, Broker.ON};  // the order on the screen

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean keyed;  // the app still holds its adb key
    private boolean wide, filling;
    private int page = HOME;

    private Ui.Frames frames;
    private TextView state, detail, hero, summary;
    private TextView heroBadges;  // v0.3.6: real-state pills under the hero (reboot re-apply · thermal pause · power saving)
    private Button heroCta;
    private boolean heroLive;
    private ScrollView scroll;
    private LiquidGlassTabBar bar;
    private final LinearLayout[] pages = new LinearLayout[PAGES.length];

    // home
    private LinearLayout fresh, help, helpRows, viaPc, advice;
    private LinearLayout whatsNew;
    private Button whatsNewClose;
    private TextView freshTitle, freshHow, helpTitle, helpHow, adviceTitle, adviceHow, modeAbout;
    // v0.5.5: polite live-region download progress lines (home + update card) and the last announced TalkBack bucket
    private TextView freshBusy, smoothUpdProgress;
    private int freshAnnounceBucket = -1, updAnnounceBucket = -1;
    private String freshAnnounceNote = "", updAnnounceNote = "";
    private Button update, connect, adviceFix;
    private Ui.Row helpUsb, helpWifi;
    private RadioGroup mode, window;
    private Button games;
    private LinearLayout icons;
    private Set<String> shown;
    // lab
    private final Map<String, View> made = new HashMap<>();  // what the engine can be told, by name: a Switch or a RadioGroup
    private final Map<String, TextView> notes = new HashMap<>();  // under a Switch: what the engine says about it now
    private final Map<String, TextView> abouts = new HashMap<>();  // under a RadioGroup: the words of the option chosen
    private final LinearLayout[] lists = new LinearLayout[LISTS.length];
    private final TextView[] mutes = new TextView[LISTS.length];
    private static final String[] LISTS = {"picture", "lab", "play"};
    private Choices listed;  // whose they are
    private Button leave, pick, back;
    private Switch trials, custom;
    private TextView engineNow, tryNow;
    // v0.2.6: one-line GPU status at the top of the Picture and latency card (cache only, refreshed every second)
    private TextView gpuLine;
    // connection
    private Ui.Row[] rows;
    private static final Health.Need[] NEEDS = {Health.Need.REGISTERED, Health.Need.USB, Health.Need.WIFI, Health.Need.KEY, Health.Need.NOTICE, Health.Need.BATTERY};
    private Switch auto;
    private TextView dropped, pcFallback, rights, updNow;
    private Button reconnect, withdraw, check;

    // SmoothOS: ColorOS 17 refresh-rate work (no root and temporary root)
    private TextView smoothBadge, smoothSu, smoothTouch, smoothMount, smoothRate, smoothModes, smoothActual, smoothNote, smoothResult, smoothKeys,
            smoothDiag, smoothRevoteStats, smoothCmdView, smoothUpd, smoothCredit, smoothAppNone, smoothAppResult, smoothAppModes, smoothAppVoteWarn,
            smoothPresetNote, smoothBattery, smoothBatteryCaption, smoothThermal;
    // v0.1.0: automatic re-vote back-off stage/next-retry lines and its reset button
    private TextView smoothBackoffStatus, smoothBackoffNote;
    private Button smoothBackoffReset;
    // v0.0.5: displayed-FPS measurement, in-app reboot banner and its opt-in setting
    private TextView smoothFpsVote, smoothFpsActive, smoothFpsShown, smoothFpsResult, smoothRebootText;
    private Button smoothFpsStart, smoothFpsRead, smoothFpsStop, smoothRebootApply, smoothRebootClose;
    private LinearLayout smoothRebootBanner;
    private Switch smoothRebootNotice;
    // v0.0.6: 120Hz Doctor card, app-list search and clear-all presets
    private TextView smoothDocFirst, smoothDocEmpty, smoothDocLast, smoothDocGuard, smoothSubTopNote, smoothDocTapHint;
    private Button smoothDocCopy, smoothDocShare, smoothAppSearchClear, smoothPresetClear, smoothPresetPrune;
    private TextView smoothAppSearchNone;
    private TextView smoothAppDraftNote;  // v0.4.3: visible while a kept app-search/filter/sort condition is in effect
    private TextView smoothAppPkgNote;    // v0.4.4: polite live-region note beside the kept package-name draft
    private Button smoothAppPkgClear;      // v0.4.3: [초안 지우기] beside the package-name box
    private EditText smoothAppSearch;
    private TextView smoothAppPkgBad;  // v0.4.1: inline error under the package-name box (same line as the numeric errors)
    private RadioGroup smoothDocFilter, smoothAppFilter, smoothAppSort;
    // v0.1.2: Doctor summary badges (확인됨 / 주의 / 미확인) and the app-list filter chips (전체 / 지정됨 / 미지정)
    private final TextView[] docBadge = new TextView[3];
    private final LinearLayout[] docRow = new LinearLayout[Vrr.DOC_ROWS];
    private final TextView[] docTitle = new TextView[Vrr.DOC_ROWS];
    private final TextView[] docDetail = new TextView[Vrr.DOC_ROWS];
    private int docFilterSel = 0;
    private int appFilterSel = 0;
    private int appSortSel = 0;  // v0.1.6: 이름순 / 주사율순 / 미설치 아래로
    private String appOrderKey = "";
    private TextView smoothDiagEvents;
    private Button smoothDiagEventsClear;
    // v1.1.0: quick picture presets, per-game presets (rebuilt when games or presets change) and the compatibility copy
    private LinearLayout gamePresetBox;
    private String gamePresetSig = "";
    private Button smoothCompatCopy;
    private final Map<String, Boolean> appInstalled = new HashMap<>();
    private String appQuery = "";
    // v0.0.9: honest change warning badge, recent check history card and no-root checklist
    private LinearLayout smoothHistBadge;
    private TextView smoothHistBadgeText, smoothHistList, smoothHistEmpty;
    private Button smoothHistClear;
    private boolean acting, rereading, copyDiagAfterReread;
    private int cfgOrientation = -1, cfgWidthDp = -1;
    private Button smoothApply, smoothRestore, smoothReboot, smoothVoteOn, smoothVoteOff, smoothReread, smoothDiagCopy,
            smoothCmdCopy, smoothBackupCopy, smoothBackupPaste, smoothReadVals, smoothApplyVals, smoothRestoreVals,
            smoothGameOpen, smoothUpdateCheck, smoothLegal, smoothUpstream, smoothSelf, smoothAppApply, smoothAppClear, smoothPresetReapply;
    private Button smoothUpdHistClear;  // v0.4.6: [확인 기록 비우기] — forgets only the update check history (check_history)
    // v0.5.0: 전체/성공/실패 filter chips for the check history and the update card's [진단 복사]/[진단 공유] buttons
    private RadioGroup smoothUpdFilter;
    private int updFilterSel = 0;
    private boolean updFilterReady;
    /** v0.6.1 (PayCal v0.6.6 parity): the check-history failure-class filter chips under the three basic chips. */
    private LinearLayout smoothUpdCatFilters;
    private String updCatChipKey = "";
    private final Map<Integer, Integer> updCatChipFilter = new HashMap<>();
    private boolean updCatBuilding;
    // v0.5.2: the same filter chips and a [받기 이력 비우기] button for the recent download history
    private RadioGroup smoothDlFilter;
    private int dlFilterSel = 0;
    private boolean dlFilterReady;
    private Button smoothDlHistClear;
    // v0.5.3: update-card download history rows (failed rows tap open the detail dialog) and [다운로드 취소]
    private LinearLayout smoothDlRows;
    // v0.5.9: failure-class filter chips (HTTP 403 · 시간 초과 · 체크섬 · 체크섬 파일 손상 · 저장 공간 부족) under the
    // 전체/성공/실패 row, two chips per row, rebuilt only when the visible set, counts, selection or language changes.
    private LinearLayout smoothDlCatFilters;
    private String dlCatChipKey = "";
    private final Map<Integer, Integer> dlCatChipFilter = new HashMap<>();
    private boolean dlCatBuilding;
    private Button smoothDlCancel, updateCancel;
    private String dlRowsKey = "";
    private Button smoothUpdDiagCopy, smoothUpdDiagShare;
    // v0.5.7: the waiting update APK summary line and its [파일 지우기] button on the update card
    private TextView smoothPendingNote;
    private Button smoothPendingDelete;
    private TextView smoothStorageNote;  // v0.6.5: 저장 공간 정리 안내 한 줄 (받아 둔 파일 · 오래된 .idsig/.part)
    private Button smoothStorageClean;   // v0.6.5: [오래된 파일 정리] — cache/updates NOFOLLOW 원탭 정리
    private final UpdateStorage.ScanCache storageScanCache = new UpdateStorage.ScanCache();  // v0.6.6: 1초 스로틀·디렉터리 mtime 캐시
    // v0.5.8: compressed record-area summary, [기록 펼치기]/[기록 접기] toggle and the unified [기록 요약] dialog button
    private TextView smoothRecordsSummary;
    private Button smoothRecordsToggle, smoothRecordsSummaryBtn;
    private boolean recordsCompressedNow;
    /** v0.6.2 (PayCal v0.6.7 · PadCTS v1.3.22 parity): [자세히 보기]/[접기] for the check and download lists (6+ rows). */
    private Button smoothUpdListToggle, smoothDlListToggle;
    private boolean dlListExpandedNow;
    private Switch smoothAutoRevote, smoothThermalPause, smoothUpdatePopup, smoothPeakOne;
    private EditText smoothAppPkg;
    // v0.3.9: numeric fields (preset buttons, −/+ 1-unit steps, tap the number to type, inline range error).
    private Ui.NumberControl valPeak, valMin, valUser, valOplus, smoothCooldown;
    // v0.4.0: settings apply history — the lines and the one-tap [되돌리기] button in the settings fold.
    private TextView smoothSetLogList;
    private Button smoothSetLogUndo;
    private Button smoothSetLogClear;  // v0.4.1: [이력 비우기] — forgets only the settings apply history
    // v0.4.0: typed-but-not-applied numeric drafts (NumberField.Draft text), kept across pause, recreation and a
    // language or theme switch, and stored in the app preferences so a restarted process finds them again.
    private final java.util.LinkedHashMap<String, String> numDrafts = new java.util.LinkedHashMap<>();
    private static final String[] NUM_DRAFT_IDS = {"peak", "min", "user", "oplus", "cooldown"};
    private static final String[] RATE_DRAFT_IDS = {"peak", "min", "user", "oplus"};
    // v0.4.2: pending text drafts of the package-name box (app_pkg) and the app-search box (app_query), kept the
    // same way as the numeric drafts — across build(), pause, recreation, a language/theme switch and a process
    // restart — and stored in the app preferences (ids [a-z_]{1,16}, Vrr.encodeTextDrafts/decodeTextDrafts).
    private final java.util.LinkedHashMap<String, String> textDrafts = new java.util.LinkedHashMap<>();
    private static final String TEXT_DRAFT_PKG = "app_pkg", TEXT_DRAFT_QUERY = "app_query";
    private static final String TEXT_DRAFT_FILTER = "app_filter", TEXT_DRAFT_SORT = "app_sort";  // v0.4.3: chip choices kept too
    private static final String PREF_TEXT_DRAFTS = "textDrafts";
    // v0.1.8: optional device serial (-s <serial>) for the copied adb commands, with its invalid-value notice.
    // v0.1.9: compact [지우기] button shown while the box or the saved serial has a value.
    private EditText smoothCmdSerial;
    private TextView smoothCmdSerialBad;
    private Button smoothCmdSerialClear;
    private String smoothAdbSerial = "";
    private RadioGroup smoothFloor, smoothTheme, smoothLang, smoothCmdTab, smoothAppRate;
    private LinearLayout smoothAppList;
    private final Map<String, CheckBox> appChecks = new LinkedHashMap<>();  // interpolation target apps, by package
    private final Map<String, String> appLabels = new HashMap<>();
    private Set<String> appListShown;
    private String[] smoothCmds = {Vrr.cmdText(), Vrr.powershellText(), Vrr.shellText()};  // v0.0.9: rebuilt in smooth() so a language change is reflected
    private int smoothCmdSel = 0;
    private boolean smoothFilling, smoothStarted;
    private volatile String smoothMessage = "";
    private static final boolean[] smoothOnce = {false};
    /**
     * v0.6.4 (PayCal v0.6.9 · PadCTS v1.3.24 · PadGuard v0.3.14 parity): the [되돌리기] confirmation survives a
     * recreated screen — its kind ("check" / "download") is saved in the instance state and shown again after
     * build() while the stash is still valid; any dismissal clears it through dialogDismissHook.
     */
    private String undoDialogKind = "";
    private Runnable dialogDismissHook;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.capped(base, 1.25f));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Starter.prepareFolder(this);
        // v1.1.0 (GuardWire v0.0.2): the window's insets controller needs the content view first — applyWindowTheme() now
        // runs at the end of build(), right after setContentView() (see build()).
        if (b != null) {
            page = b.getInt("page");
            // v0.6.4: only "check" / "download" are accepted from the saved state.
            final String undoKind = b.getString("undoDialog", "");
            undoDialogKind = "check".equals(undoKind) || "download".equals(undoKind) ? undoKind : "";
        }
        // v0.3.6: open accordions come back after a process restart as well (in-process rebuilds keep them in Ui).
        Ui.foldsRestore(b == null ? null : b.getStringArrayList("folds"));
        loadNumDrafts();  // v0.4.0: pending numeric drafts come back before the fields are built
        loadTextDrafts();  // v0.4.2: pending package-name / app-search drafts come back too
        cleanUpdateFilterPrefs();  // v0.6.3 (PadCTS v1.3.23 parity): start-up hygiene of the remembered history filters
        updFilterSel = Update.historyFilter();  // v0.5.1: the chosen update-history filter survives a process restart
        dlFilterSel = Update.downloadFilter();  // v0.5.2: the chosen download-history filter survives a process restart
        build();
        wake(getIntent());
        // v0.6.4: a [되돌리기] confirmation that was open when the screen was recreated comes back after the build.
        restoreUndoDialogAfterRecreate();
    }

    /**
     * v0.2.8 audit: applies the theme to the window as well as to the static view colours — the decor background and
     * the light/dark system bar icon appearance follow the theme. Ui.window() does all of that and MainActivity then
     * keeps its edge-to-edge transparent bars, exactly as onCreate set them. Theme switches, backup restores and
     * system light/dark changes (onConfigurationChanged) call this too; before, only view colours were updated, so
     * the old background (and the wrong bar icon tint) stayed behind the new text.
     */
    private void applyWindowTheme() {
        Ui.window(this);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("page", page);
        b.putStringArrayList("folds", Ui.foldsSave());  // v0.3.6: open accordions survive rotation and recreation
        captureNumDrafts();  // v0.4.0: typed numeric drafts and their inline errors survive recreation and process death
        captureTextDrafts();  // v0.4.2: package-name and app-search texts survive recreation and process death too
        captureUpdateFilter();  // v0.5.1: the chosen update-history filter chip survives recreation and process death
        b.putString("undoDialog", undoDialogKind);  // v0.6.4: an open [되돌리기] confirmation comes back after recreation
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // v0.2.8 audit: uiMode (system light/dark) is in configChanges, so switching the system theme while the app
        // is open arrives here. Re-apply the theme to the window too and rebuild when the light/dark state changed,
        // not only when the width or orientation did; otherwise the old background and bar icons stayed behind.
        final boolean wasLight = Ui.light;
        applyWindowTheme();
        // v0.0.7 audit: rotating a tablet (or changing the width) within the same wide class must rebuild the rows,
        // because roomy() and Ui.actions() orientation are decided at build time (otherwise labels stay stacked/clipped).
        final int ori = c.orientation, wdp = c.screenWidthDp;
        if (Ui.wide(this) != wide || ori != cfgOrientation || wdp != cfgWidthDp || Ui.light != wasLight) {
            build();
            refresh();
        }
    }

    // ---- the frame around the pages ----

    private void build() {
        updFilterReady = false;  // v0.5.0: the filter listener must not refresh the screen while it is being built
        // v0.6.1 audit: build() recreates the record views (rotation, width change, system light/dark toggle), so the
        // cached render signatures of the old views must start over — otherwise the rebuilt download rows and the
        // download/check failure-class chip columns stayed empty until the records, filter or language changed.
        dlRowsKey = "";
        dlCatChipKey = "";
        updCatChipKey = "";
        recordsCompressedNow = false;
        dlListExpandedNow = false;
        // v0.5.5: the views are recreated, so the last TalkBack bucket starts over
        freshAnnounceBucket = updAnnounceBucket = -1;
        freshAnnounceNote = updAnnounceNote = "";
        captureNumDrafts();  // v0.4.0: the fields about to be replaced hand their pending drafts over first
        captureTextDrafts();  // v0.4.2: the text fields about to be replaced hand their drafts over too
        wide = Ui.wide(this);
        cfgOrientation = getResources().getConfiguration().orientation;
        cfgWidthDp = getResources().getConfiguration().screenWidthDp;
        shown = null;
        listed = null;
        Ui.foldsReset();  // v0.3.6: accordion keys are given out in this build order, so their open state is kept
        frames = new Ui.Frames(this);
        state = Ui.bold(this, "", Glass.STATE_SP, Ui.TEXT);
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail = Ui.text(this, "", 14, Ui.DIM);

        final LinearLayout body = Ui.column(this);
        for (int i = 0; i < pages.length; ++i) body.addView(pages[i] = Ui.column(this));
        home(pages[HOME]);
        smooth(pages[SMOOTH]);
        picture(pages[PICTURE]);
        lab(pages[LAB]);
        connection(pages[CONNECTION]);
        app(pages[APP]);
        scroll = new ScrollView(this);
        scroll.setDefaultFocusHighlightEnabled(false);  // with a gamepad the whole page would turn grey
        scroll.setFillViewport(true);

        final LinearLayout all = new LinearLayout(this);
        final LinearLayout now = Ui.column(this);
        // v0.3.5 Nothing OS / iOS Settings hero: the current rate (or waiting state) at 42 sp bold tabular-nums,
        // a one-line summary (battery temperature · active mode · boot mode), the interpolation state, and ONE
        // filled primary action (120Hz 적용 / 지금 연결).
        hero = Ui.hero(this, "", Ui.TEXT);
        hero.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        now.addView(hero);
        summary = Ui.summary(this, "", Ui.DIM);
        now.addView(summary);
        Ui.gap(summary, Glass.GAP_IN);
        // v0.3.6: status pills under the hero, shown only while a real state is true (reboot re-apply needed, thermal
        // auto-pause, Android power saving, battery under the 15 % re-vote floor). No placeholder green light.
        heroBadges = Ui.statusBadge(this, "");
        heroBadges.setVisibility(View.GONE);
        heroBadges.setOnClickListener(v -> reapplyFromBadge());  // v0.3.7: one-tap re-apply while clickable (statusBadgeAction)
        now.addView(heroBadges);
        Ui.gap(heroBadges, Glass.GAP_IN);
        now.addView(frames, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, wide ? 18 : 14)));
        Ui.gap(frames, Glass.GAP_GROUP);
        now.addView(state);
        now.addView(detail);
        Ui.gap(state, Glass.GAP_IN);
        Ui.gap(detail, Glass.GAP_IN);
        heroCta = Ui.button(this, now, "", true);
        heroCta.setOnClickListener(v -> {
            if (heroLive) act(() -> ColorOs.vote(getApplicationContext(), true));
            else recover();
        });
        Ui.gap(heroCta, Glass.GAP_GROUP);
        // v0.3.4: the floating liquid-glass capsule bar (bottom on a phone, a vertical menu bar in the tablet rail).
        bar = new LiquidGlassTabBar(this, wide);
        final String[] tabNames = new String[TAB_KEYS.length];
        for (int i = 0; i < tabNames.length; ++i) tabNames[i] = Lang.s(TAB_KEYS[i]);
        bar.setLabels(tabNames);
        bar.setOnTabSelected(this::go);
        final int p = Ui.dp(this, wide ? 24 : 16);
        body.setPadding(p, Ui.dp(this, 24), p, Ui.dp(this, wide ? 24 : 16));
        final FrameLayout left = new FrameLayout(this);
        final FrameLayout.LayoutParams bodyLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (wide) {
            // v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5): the page column is capped at the 960 dp
            // readable width and centred in the space beside the rail, so a 1280 dp landscape tablet does not
            // stretch every row across the whole screen. Narrower tablets and phones keep the full width.
            final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            final int availPx = Math.max(0, dm.widthPixels - Ui.dp(this, 248));
            bodyLp.width = Glass.readableWidthPx(availPx, dm.density);
            bodyLp.gravity = Gravity.CENTER_HORIZONTAL;
        }
        left.addView(body, bodyLp);
        scroll.addView(left);
        scroll.setClipToPadding(false);  // content scrolls under the translucent bar for the glass look
        if (wide) {
            all.setOrientation(LinearLayout.HORIZONTAL);
            final LinearLayout rail = Ui.column(this);
            final int r = Ui.dp(this, 16);
            rail.setPadding(r, Ui.dp(this, 24), r, r);
            now.setPadding(0, 0, 0, 0);
            rail.addView(now);
            rail.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            Ui.gap(bar, 16);
            final ScrollView s = new ScrollView(this);  // for large text on a low screen
            s.setDefaultFocusHighlightEnabled(false);
            s.setFillViewport(true);
            s.setBackgroundColor(Ui.RAIL);
            s.addView(rail);
            all.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            rail.setMinimumWidth(Ui.dp(this, 248));
            now.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 216), ViewGroup.LayoutParams.WRAP_CONTENT));
            all.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            final int bottomGap = Ui.dp(this, 16);
            around(all, i -> {
                s.setPadding(i.left, i.top, 0, i.bottom);
                scroll.setPadding(0, i.top, i.right, i.bottom + bottomGap);
            });
            setContentView(all);
        } else {
            all.setOrientation(LinearLayout.VERTICAL);
            now.setPadding(p, Ui.dp(this, 16), p, Ui.dp(this, 16));
            now.setBackgroundColor(Ui.RAIL);
            all.addView(now, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            all.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            final FrameLayout root = new FrameLayout(this);
            root.addView(all, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            final FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.BOTTOM;
            root.addView(bar, blp);
            final int margin = Ui.dp(this, Glass.BAR_MARGIN);
            around(root, i -> {
                now.setPadding(p + i.left, Ui.dp(this, 16) + i.top, p + i.right, Ui.dp(this, 16));
                // keep the last item clear of the floating bar (scroll bottom padding), while content scrolls under it
                scroll.setPadding(i.left, 0, i.right, Glass.scrollBottomSpace(Ui.dp(this, Glass.BAR_HEIGHT), margin, i.bottom));
                blp.leftMargin = i.left;
                blp.rightMargin = i.right;
                blp.bottomMargin = margin + i.bottom;
                bar.setLayoutParams(blp);
            });
            setContentView(root);
        }
        // v1.1.0 (GuardWire v0.0.2): after setContentView the DecorView and its insets controller exist; Ui.window also
        // guards a null decor / RuntimeException on its own.
        applyWindowTheme();
        go(page);
    }

    /** Whether a page has the width for a button beside its explanation. */
    private boolean roomy() {
        return wide && getResources().getConfiguration().screenWidthDp >= 760;
    }

    /** The rail reaches the edges of the screen; what is in it keeps clear of the system's bars and of a camera hole. */
    private static void around(View all, java.util.function.Consumer<Insets> set) {
        all.setOnApplyWindowInsetsListener((v, w) -> {
            set.accept(w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()));
            return WindowInsets.CONSUMED;
        });
    }

    private void go(int to) {
        if (to < 0 || to >= pages.length) return;
        if (page != to) scroll.scrollTo(0, 0);
        page = to;
        for (int i = 0; i < pages.length; ++i) Ui.show(pages[i], i == to);
        if (pages[to] != null) pages[to].setAccessibilityPaneTitle(Lang.s(TAB_KEYS[to]));  // v0.3.6: TalkBack names the new page
        if (bar != null) bar.setSelected(to, true);
    }

    @Override
    public void onBackPressed() {
        if (page != HOME) go(HOME);
        else super.onBackPressed();
    }

    // ---- home: what to do next, and when it runs ----

    private void home(LinearLayout in) {
        // v0.0.8: a one-time What's New badge shown after an app update (first launch) until it is closed.
        whatsNew = Ui.panel(this, in);
        final TextView wnTitle = Ui.bold(this, Lang.s("s_whats_new_title"), 16, Ui.TEXT);
        wnTitle.setAccessibilityHeading(true);
        whatsNew.addView(wnTitle);
        final TextView wnBody = Ui.text(this, Lang.s("s_whats_new_1") + "\n" + Lang.s("s_whats_new_2") + "\n" + Lang.s("s_whats_new_3"), 14, Ui.DIM);
        whatsNew.addView(wnBody); Ui.gap(wnBody, 6);
        final LinearLayout wnLine = Ui.actions(this, whatsNew);
        whatsNewClose = Ui.button(this, wnLine, Lang.s("s_whats_new_close"), false);
        whatsNewClose.setContentDescription(Lang.s("s_whats_new_close_desc"));
        whatsNewClose.setOnClickListener(v -> dismissWhatsNew());
        Ui.show(whatsNew, Link.prefs == null || Link.prefs.getInt("whatsNewSeen", 0) < Update.VERSION_CODE);

        fresh = Ui.panel(this, in);
        freshTitle = Ui.bold(this, "", 17, Ui.TEXT);
        freshTitle.setAccessibilityHeading(true);
        fresh.addView(freshTitle);
        freshHow = Ui.note(this, fresh, "", 4);
        // v0.5.5: the download progress line is a polite live region — TalkBack reads only new 10% / 1 MB buckets
        freshBusy = Ui.text(this, "", 14, Ui.DIM);
        freshBusy.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        fresh.addView(freshBusy);
        Ui.gap(freshBusy, 4);
        freshBusy.setVisibility(View.GONE);
        final LinearLayout both = Ui.actions(this, fresh);
        Ui.gap(both, 14);
        update = Ui.button(this, both, "", false);  // v0.3.4: primary only while connected (the one filled CTA on Home)
        update.setOnClickListener(v -> {
            final boolean app = Update.newest(this) != null;  // it brings its engine with it
            if (!bg("smoothos-update-go", () -> {
                if (app) Update.install(getApplicationContext());
                else Packs.fetch(getApplicationContext());
            })) {
                update.setEnabled(true);
                Toast.makeText(this, t("업데이트를 시작하지 못했습니다.", "Could not start the update."), Toast.LENGTH_LONG).show();
                return;
            }
            update.setEnabled(false);
            main.postDelayed(this::refresh, 100);
        });
        // v0.5.3: [다운로드 취소] beside the Home update button while an update is downloading (hidden otherwise)
        updateCancel = Ui.button(this, both, Lang.s("s_dl_cancel_btn"), false);
        Ui.sep(updateCancel, 10);
        updateCancel.setVisibility(View.GONE);
        updateCancel.setOnClickListener(v -> {
            Update.cancelDownload();
            refresh();
        });
        final Button page = Ui.button(this, both, t("달라진 점 보기", "See what changed"), false);
        Ui.sep(page, 10);
        page.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Update.page(this))));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, t("브라우저가 없습니다. PC에서 ", "No browser found. On a PC, open ") + Update.page(this) + t(" 을 여세요.", "."), Toast.LENGTH_LONG).show();
            }
        });

        help = Ui.panel(this, in);
        helpTitle = Ui.bold(this, "", 18, Ui.TEXT);
        helpTitle.setAccessibilityHeading(true);
        help.addView(helpTitle);
        helpHow = Ui.note(this, help, "", 4);
        helpRows = Ui.column(this);
        help.addView(helpRows);
        Ui.gap(helpRows, 6);
        helpUsb = new Ui.Row(this, helpRows, Health.Need.USB, "!", roomy());
        helpWifi = new Ui.Row(this, helpRows, Health.Need.WIFI, "!", roomy());
        connect = Ui.button(this, help, t("지금 연결", "Connect now"), false);  // v0.3.4: primary while not connected
        connect.setOnClickListener(v -> recover());
        viaPc = Ui.column(this);
        help.addView(viaPc);
        Ui.gap(viaPc, 18);
        viaPc.addView(Ui.bold(this, t("Windows PC로 하기", "With a Windows PC"), 15, Ui.TEXT));
        Ui.note(this, viaPc, t("USB 케이블로 기기를 PC에 연결하세요. GitHub 릴리스의 zip을 PC에 풀고 '프레임보간 설치도구'에서 ‘지금 USB로 연결’을 누르세요. 와이파이가 없거나 위 방법이 안 될 때 쓰세요.", "Connect the device to the PC with a USB cable. Unpack the zip from the GitHub release on the PC, run the installer in it and press ‘Connect over USB now’. Use this without Wi-Fi, or when the way above does not work."), 2);

        advice = Ui.panel(this, in);
        adviceTitle = Ui.bold(this, "", 16, Ui.TEXT);
        advice.addView(adviceTitle);
        adviceHow = Ui.note(this, advice, "", 4);
        final LinearLayout two = Ui.actions(this, advice);
        Ui.gap(two, 14);
        adviceFix = Ui.button(this, two, "", false);
        final Button later = Ui.button(this, two, t("닫기", "Close"), false);
        Ui.sep(later, 10);
        later.setOnClickListener(v -> {
            Link.prefs.edit().putLong("adviceHidden", System.currentTimeMillis()).apply();
            refresh();
        });

        // SmoothOS: every long group is folded so the page does not grow tall.
        Ui.foldsBar(this, in);  // v0.3.7: expand all / collapse all for this page
        final LinearLayout foldWhen = Ui.fold(this, in, "when", t("언제 켤까요", "When to turn on"));
        Ui.gap(foldWhen, 10);
        mode = Ui.choice(this, foldWhen, MODE, t("끄기", "Off"), t("고른 게임만", "Chosen games"), t("항상 켜기", "Always on"));
        modeAbout = Ui.note(this, foldWhen, "", 8);
        mode.setOnCheckedChangeListener((g, id) -> {
            if (filling || id < MODE) return;
            Link.mode(MODES[id - MODE]);
            refresh();
        });
        final LinearLayout line = Ui.line(this);
        foldWhen.addView(line);
        Ui.gap(line, 16);
        games = Ui.button(this, line, t("게임 고르기", "Choose games"), false);
        games.setOnClickListener(v -> startActivity(new Intent(this, GamesActivity.class)));
        icons = new LinearLayout(this);
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        l.leftMargin = Ui.dp(this, 16);
        line.addView(icons, l);

        final LinearLayout foldPlay = Ui.fold(this, in, "play", t("게임하는 동안", "While you play"));
        Ui.gap(foldPlay, 10);
        final TextView what = Ui.bold(this, t("프레임 표시창", "Frame rate window"), 16, Ui.TEXT);
        foldPlay.addView(what);
        Ui.gap(what, 8);
        window = Ui.choice(this, foldPlay, WINDOW, t("끔", "Off"), t("자세히", "Full"), t("간단히", "Compact"));
        Ui.note(this, foldPlay, t("보간된 초당 프레임 수를 게임 위에 보여 줍니다. 끌어서 옮길 수 있습니다. ‘간단히’는 지금 화면의 fps만 작게 보여 줍니다. 앞의 점이 청록색이면 보간 중, 회색이면 보간하지 않는 중입니다.", "Shows the interpolated frames per second on top of the game. Drag it to move it. ‘Compact’ shows only the frames per second on screen, small. A teal dot in front means interpolating, a grey one means not."), 8);
        window.setOnCheckedChangeListener((g, id) -> {
            if (filling || id < WINDOW) return;
            Link.window(id - WINDOW);
            refresh();
        });
        list(2, foldPlay);
    }

    /** A rendered action may be stale when the network or broker changes; resolve it again when pressed. */
    private void recover() {
        switch (Recovery.step(this)) {
            case REGISTER: Health.fix(this, Health.Need.REGISTERED); break;
            case USB: Health.fix(this, Health.Need.USB); break;
            case WIFI: Health.fix(this, Health.Need.WIFI); break;
            case RETRY:
                Link.again();
                if (!bg("smoothos-connect", () -> Starter.start(getApplicationContext())))
                    Toast.makeText(this, t("연결을 시작하지 못했습니다.", "Could not start connecting."), Toast.LENGTH_LONG).show();
                break;
            case LIVE:
            case BUSY:
                break;
        }
        main.postDelayed(this::refresh, 100);
    }

    private static String recoveryButton(RecoveryStep step) {
        switch (step) {
            case REGISTER: return t("이 기기에서 등록하기", "Register on this device");
            case USB: return t("개발자 옵션 열기", "Open developer options");
            case WIFI: return t("와이파이 설정 열기", "Open Wi-Fi settings");
            case RETRY: return t("지금 연결", "Connect now");
            case BUSY: return t("연결하는 중", "Connecting");
            default: return t("연결됨", "Connected");
        }
    }


    // ---- SmoothOS: ColorOS 17 120Hz / TouchIdle (accordion, pure white/black) ----

    private void smooth(LinearLayout in) {
        smoothFilling = true;
        final String queryDraft = textDrafts.get(TEXT_DRAFT_QUERY);
        appQuery = queryDraft == null ? "" : queryDraft;  // v0.4.2: the app-search draft comes back on a rebuild
        // v0.4.3: the filter and sort chip choices are kept in the same drafts, so a rebuild / restart no longer
        // resets them to 전체 / 이름순 while the search text comes back.
        appFilterSel = Vrr.draftChoice(textDrafts.get(TEXT_DRAFT_FILTER), 3);
        appSortSel = Vrr.draftChoice(textDrafts.get(TEXT_DRAFT_SORT), 3);
        smoothAdbSerial = Vrr.cleanSerial(Link.prefs == null ? "" : Link.prefs.getString("adbSerial", ""));
        smoothCmds = new String[]{Vrr.withAdbSerial(Vrr.cmdText(), smoothAdbSerial), Vrr.withAdbSerial(Vrr.powershellText(), smoothAdbSerial), Vrr.withAdbSerial(Vrr.shellText(), smoothAdbSerial)};
        ColorOs.readDisplay(this);  // supported Display.Mode list for the chip rows (cheap, no process)
        appListShown = null;  // the views are built again: the check boxes must be too
        appChecks.clear();
        appLabels.clear();
        Ui.heading(this, in, Lang.s("s_title"));
        // v0.0.9: honest change warning badge at the very top when the latest check differs from the one before it.
        smoothHistBadge = Ui.panel(this, in);
        final TextView histBadgeTitle = Ui.bold(this, Lang.s("s_hist_badge_title"), 15, Ui.TEXT);
        histBadgeTitle.setAccessibilityHeading(true);
        smoothHistBadge.addView(histBadgeTitle);
        smoothHistBadgeText = Ui.text(this, "", 14, Ui.TEXT);
        smoothHistBadgeText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        smoothHistBadge.addView(smoothHistBadgeText);
        smoothHistBadge.setVisibility(View.GONE);
        // v0.0.6: 120Hz Doctor - honest traffic-light checklist in a flat 1 dp divider accordion.
        Ui.foldsBar(this, in);  // v0.3.7: expand all / collapse all for this page
        final LinearLayout doc = Ui.fold(this, in, "doc", Lang.s("s_doc_title"));
        // v0.1.2: compact monochrome summary badges at the top of the card (확인됨 / 주의 / 미확인 counts). Tapping
        // 주의 selects [조치 필요], tapping 확인됨 or 미확인 returns to [전체], so the badges and the filter agree.
        final LinearLayout badges = new LinearLayout(this);
        badges.setOrientation(LinearLayout.HORIZONTAL);
        badges.setBaselineAligned(false);
        doc.addView(badges, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < docBadge.length; ++i) {
            final int which = i;
            final TextView b = Ui.badge(this, "", i == 1);
            final LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) bl.leftMargin = Ui.dp(this, 8);
            badges.addView(b, bl);
            b.setOnClickListener(v -> {
                final int want = which == 1 ? 1 : 0;
                if (docFilterSel != want) smoothDocFilter.check(DOC_FILTER + want);
            });
            docBadge[i] = b;
        }
        smoothDocFirst = Ui.text(this, "", 15, Ui.TEXT);
        doc.addView(smoothDocFirst);
        Ui.gap(smoothDocFirst, 8);
        // v0.1.1: each Doctor row opens its own detail/action dialog when tapped.
        smoothDocTapHint = Ui.note(this, doc, Lang.s("s_doc_tap_hint"), 4);
        // v0.0.8: last Doctor/diagnostics check time, with a recheck hint after 24 hours or when never checked.
        smoothDocLast = Ui.note(this, doc, "", 2);
        // v0.2.4: the protected-window limit by Android version (same principle as s_guard_note): on Android 12/13
        // (API 31-33) the system does not report capture-blocked windows; Android 14+ pauses interpolation for them.
        smoothDocGuard = Ui.note(this, doc, Lang.s(Build.VERSION.SDK_INT < 34 ? "s_guard_limit" : "s_guard_support"), 4);
        smoothDocGuard.setTextColor(Build.VERSION.SDK_INT < 34 ? Ui.WARN : Ui.DIM);
        smoothDocFilter = Ui.choice(this, doc, DOC_FILTER, 13f, Lang.f("s_doc_all_n", 0), Lang.f("s_doc_action_n", 0));
        smoothDocFilter.setOnCheckedChangeListener((g, id) -> {
            if (id < DOC_FILTER || id > DOC_FILTER + 1) return;
            docFilterSel = id - DOC_FILTER;
            renderDoctor();
        });
        // v0.1.2 audit: check() fires the listener synchronously; it is called after the seven rows and the empty
        // note exist (further below), because renderDoctor() used to touch null docRow[] on the very first build.
        // v0.1.0: one-tap unified 120Hz status report (Doctor 7 rows, last check, up to 5 recent changes,
        // vote / active mode / timestats FPS / re-vote back-off, device environment); always masked before copy.
        // v0.1.1: [Share report] beside it (ACTION_SEND text/plain, masked, no new permission); Ui.actions puts
        // them side by side on a tablet and one under the other on a 360 dp phone.
        final LinearLayout docActions = Ui.actions(this, doc);
        Ui.gap(docActions, 12);
        smoothDocCopy = Ui.button(this, docActions, Lang.s("s_report_copy"), false);
        smoothDocCopy.setOnClickListener(v -> copy(Lang.s("s_report_copied"), Vrr.mask(statusReport())));
        smoothDocShare = Ui.button(this, docActions, Lang.s("s_report_share"), false);
        Ui.sep(smoothDocShare, 8);
        smoothDocShare.setOnClickListener(v -> shareReport());
        // v1.1.0: one-tap compatibility self-check (reads diagnostics fresh) and copies the masked summary
        smoothCompatCopy = Ui.button(this, docActions, Lang.s("s_compat_copy"), false);
        Ui.sep(smoothCompatCopy, 8);
        smoothCompatCopy.setOnClickListener(v -> compatCheck());
        for (int i = 0; i < Vrr.DOC_ROWS; ++i) {
            final int row = i;
            final LinearLayout r = Ui.column(this);
            r.setClickable(true);
            r.setFocusable(true);
            r.setBackground(Ui.press(this, 0, Ui.GLASS, Glass.PILL_RADIUS));
            final int rp = Ui.dp(this, 8);
            r.setPadding(rp, rp, rp, rp);
            if (i > 0) Ui.divider(this, doc, Glass.GAP_IN);
            doc.addView(r);
            Ui.gap(r, 4);
            docRow[i] = r;
            docTitle[i] = Ui.bold(this, "", 14, Ui.TEXT);
            // v0.0.7: compact ? buttons next to the unfamiliar terms of this Doctor row.
            helpRow(r, docTitle[i], 0, Glossary.termsForDocRow(i));
            docDetail[i] = Ui.text(this, "", 13, Ui.DIM);
            r.addView(docDetail[i]);
            Ui.gap(docDetail[i], 2);
            r.setOnClickListener(v -> showDoctorRow(row));
        }
        smoothDocEmpty = Ui.note(this, doc, Lang.s("s_doc_empty"), 8);
        smoothDocEmpty.setVisibility(View.GONE);
        smoothDocFilter.check(DOC_FILTER + docFilterSel);  // v0.1.2: after the rows exist (see above)
        // v0.0.9: no-root (stock) practical checklist — the three places no-root users most often get stuck.
        final LinearLayout nrFold = Ui.fold(this, in, "noroot", Lang.s("s_noroot_fold"));
        Ui.gap(nrFold, 10);
        Ui.note(this, nrFold, Lang.s("s_noroot_intro"), 4);
        Ui.note(this, nrFold, Lang.s("s_noroot_check_1"), 8);
        Ui.note(this, nrFold, Lang.s("s_noroot_check_2"), 8);
        Ui.note(this, nrFold, Lang.s("s_noroot_check_3"), 8);
        // v0.0.9: recent check history (max 16 snapshots, local only) with a count-checked clear button.
        final LinearLayout histFold = Ui.fold(this, in, "hist", Lang.s("s_hist_fold"));
        Ui.gap(histFold, 10);
        Ui.note(this, histFold, Lang.s("s_hist_about"), 4);
        smoothHistList = Ui.text(this, "", 13, Ui.TEXT);
        smoothHistList.setLineSpacing(0, 1.25f);
        histFold.addView(smoothHistList); Ui.gap(smoothHistList, 8);
        smoothHistEmpty = Ui.note(this, histFold, Lang.s("s_hist_empty"), 4);
        smoothHistClear = Ui.button(this, histFold, Lang.f("s_hist_clear", 0), false);
        smoothHistClear.setOnClickListener(v -> confirmClearHistory());
        // v0.0.7: collapsible plain-language glossary card (one-line core + one-line caveat, 6 languages).
        final LinearLayout gloss = Ui.fold(this, in, "glossary", Lang.s("s_glossary_fold"));
        Ui.gap(gloss, 10);
        for (String id : Glossary.IDS) addTerm(gloss, id);
        // v0.0.4: one-tap re-apply of the saved per-app refresh-rate presets (ColorOS clears them on reboot).
        // v0.3.5: flat secondary row — the one filled primary CTA on screen is the hero button above.
        Ui.divider(this, in, Glass.GAP_OUT);
        smoothPresetReapply = Ui.button(this, in, Lang.f("s_preset_reapply", 0), false);
        smoothPresetReapply.setOnClickListener(v -> reapplyPresets());
        smoothPresetNote = Ui.note(this, in, "", 8);
        // v0.0.5: in-app banner after a reboot (no extra permission, no boot receiver): one-tap re-apply or close.
        smoothRebootBanner = Ui.panel(this, in);
        smoothRebootText = Ui.bold(this, "", 15, Ui.TEXT);
        smoothRebootBanner.addView(smoothRebootText);
        // v0.1.6 (self discovery, Macyear): right after a reboot the system service may not be ready yet.
        Ui.note(this, smoothRebootBanner, Lang.s("s_reboot_wait_note"), 6);
        final LinearLayout rbLine = Ui.actions(this, smoothRebootBanner);
        smoothRebootApply = Ui.button(this, rbLine, Lang.s("s_reboot_apply"), false);
        smoothRebootApply.setOnClickListener(v -> {
            ColorOs.clearRebootBanner(this);
            reapplyPresets();
            refreshSmooth();
        });
        smoothRebootClose = Ui.button(this, rbLine, Lang.s("s_close"), false);
        Ui.sep(smoothRebootClose, 8);
        smoothRebootClose.setOnClickListener(v -> {
            ColorOs.clearRebootBanner(this);
            refreshSmooth();
        });
        smoothRebootBanner.setVisibility(View.GONE);
        // v0.3.5: detail status lines are kept in one accordion, each under a 1 dp hairline row.
        final LinearLayout st = Ui.fold(this, in, "details", Lang.s("s_details_fold"));
        smoothBadge = Ui.bold(this, "", 16, Ui.TEXT);
        smoothBadge.setAccessibilityHeading(true);
        st.addView(smoothBadge);
        smoothNote = Ui.note(this, st, Lang.s("s_limit_notice"), 8);
        smoothSu = row(st, Ui.text(this, "", 14, Ui.TEXT));
        smoothTouch = Ui.text(this, "", 14, Ui.TEXT);
        Ui.divider(this, st, Glass.GAP_IN);
        helpRow(st, smoothTouch, 0, "touchidle", "adfr");
        smoothMount = Ui.text(this, "", 14, Ui.TEXT);
        Ui.divider(this, st, Glass.GAP_IN);
        helpRow(st, smoothMount, 0, "bind_mount");
        smoothRate = row(st, Ui.text(this, "", 14, Ui.TEXT));
        smoothModes = row(st, Ui.text(this, "", 14, Ui.TEXT));
        smoothActual = Ui.text(this, "", 14, Ui.TEXT);
        smoothActual.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row(st, smoothActual);
        // v0.1.3: one-line battery temperature from the permission-free sticky battery broadcast (hidden caption unless hot).
        smoothBattery = row(st, Ui.text(this, "", 14, Ui.TEXT));
        smoothBatteryCaption = Ui.note(this, st, "", 0);
        smoothBatteryCaption.setTextColor(Ui.WARN);
        smoothBatteryCaption.setVisibility(View.GONE);
        // v0.1.4: thermal auto-pause state line (off / watching / paused / unreadable), same sentence as Doctor row 4 and the report.
        smoothThermal = row(st, Ui.text(this, "", 14, Ui.TEXT));
        // v0.1.0: honest re-vote back-off stage and next allowed automatic re-vote time (six languages).
        smoothBackoffStatus = Ui.text(this, "", 14, Ui.TEXT);
        smoothBackoffStatus.setTextIsSelectable(true);
        row(st, smoothBackoffStatus);
        smoothResult = Ui.note(this, st, "", 8);
        smoothReread = Ui.button(this, st, Lang.s("s_reread"), false);
        smoothReread.setOnClickListener(v -> reread());

        // 1) TouchIdle unlock (temporary root)
        final LinearLayout f1 = Ui.fold(this, in, "touch", Lang.s("s_touch_fold"));
        Ui.gap(f1, 10);
        Ui.note(this, f1, Lang.s("s_touch_how"), 4);
        addTerm(f1, "soft_reboot");
        smoothKeys = Ui.text(this, "", 13, Ui.DIM);
        smoothKeys.setTypeface(Typeface.MONOSPACE);
        f1.addView(smoothKeys); Ui.gap(smoothKeys, 10);
        final LinearLayout f1line = Ui.actions(this, f1);
        Ui.gap(f1line, 4);
        smoothApply = Ui.button(this, f1line, Lang.s("s_apply_btn"), true);
        smoothApply.setOnClickListener(v -> confirm(Lang.s("s_apply_q"), Lang.s("s_apply_msg"), () -> act(() -> ColorOs.apply(getApplicationContext()))));
        smoothRestore = Ui.button(this, f1line, Lang.s("s_restore_btn"), false);
        Ui.sep(smoothRestore, 8);
        smoothRestore.setOnClickListener(v -> confirm(Lang.s("s_restore_q"), Lang.s("s_restore_msg"), () -> act(() -> ColorOs.restore(getApplicationContext()))));
        smoothReboot = Ui.button(this, f1, Lang.s("s_reboot_btn"), false);
        smoothReboot.setOnClickListener(v -> confirm(Lang.s("s_reboot_q"), Lang.s("s_reboot_msg"), () -> act(() -> ColorOs.softReboot())));

        // 2) Refresh-rate defence (no root too)
        final LinearLayout f2 = Ui.fold(this, in, "defence", Lang.s("s_defence_fold"));
        Ui.gap(f2, 10);
        Ui.note(this, f2, Lang.s("s_defence_how"), 4);
        final LinearLayout f2line = Ui.actions(this, f2);
        Ui.gap(f2line, 14);
        smoothVoteOn = Ui.button(this, f2line, Lang.s("s_vote_on"), true);
        smoothVoteOn.setOnClickListener(v -> act(() -> ColorOs.vote(getApplicationContext(), true)));
        smoothVoteOff = Ui.button(this, f2line, Lang.s("s_vote_off"), false);
        Ui.sep(smoothVoteOff, 8);
        smoothVoteOff.setOnClickListener(v -> act(() -> ColorOs.vote(getApplicationContext(), false)));
        Ui.note(this, f2, Lang.s("s_vote_note"), 2);
        // v0.0.7 (self discovery): PRIORITY_MEMC 70 yields to heat/AOD; SmoothOS does not use the 140-level strong lock.
        Ui.note(this, f2, Lang.s("s_vote_priority_note"), 2);
        addTerm(f2, "priority_memc");
        addTerm(f2, "oplusscreenmode");
        // v0.1.5 (self discovery, dsk66625 README): a ColorOS OTA update may tighten the oplusscreenmode permission check.
        Ui.note(this, f2, Lang.s("s_vote_ota_note"), 2);
        // v0.1.8 (self discovery, dsk66625 README): a global vote may make ColorOS raise peak_refresh_rate by itself.
        Ui.note(this, f2, Lang.s("s_vote_peak_note"), 2);
        addTerm(f2, "priority_table");
        smoothAutoRevote = Ui.toggle(this, f2, Lang.s("s_auto_revote"), Lang.s("s_auto_revote_about"), Link.prefs.getBoolean("autoRevote", true));
        smoothAutoRevote.setOnCheckedChangeListener((v, on) -> {
            if (smoothFilling) return;
            Link.prefs.edit().putBoolean("autoRevote", on).apply();
            Link.send();
            refreshSmooth();
        });
        // v0.1.4: opt-in thermal auto-pause (default OFF): holds only automatic re-votes at 40.0 °C or above and
        // resumes at 38.0 °C or below (manual votes always work; an unreadable temperature never pauses).
        smoothThermalPause = Ui.toggle(this, f2, Lang.s("s_thermal_pause"), Lang.s("s_thermal_pause_about"), Link.prefs.getBoolean("thermalPause", false));
        smoothThermalPause.setOnCheckedChangeListener((v, on) -> {
            if (smoothFilling) return;
            Link.prefs.edit().putBoolean("thermalPause", on).apply();
            Link.send();
            refreshSmooth();
        });
        // v0.0.9 self discovery (qoqoqi 0.23.5): repeated flapping to 120Hz can look worse than staying at 60Hz.
        Ui.note(this, f2, Lang.s("s_autorevote_caution"), 4);
        // v0.1.0: exponential back-off 1 -> 2 -> 4 -> 8 minutes, cleared by 60 s at 120 Hz or a manual vote / reset.
        Ui.note(this, f2, Lang.s("s_backoff_about"), 4);
        smoothRevoteStats = Ui.note(this, f2, "", 4);
        smoothBackoffNote = Ui.note(this, f2, "", 4);
        smoothBackoffNote.setTextIsSelectable(true);
        smoothBackoffReset = Ui.button(this, f2, Lang.s("s_backoff_reset"), false);
        smoothBackoffReset.setOnClickListener(v -> {
            Link.resetBackoff();
            smoothMessage = Lang.s("s_backoff_reset_done");
            Toast.makeText(this, smoothMessage, Toast.LENGTH_SHORT).show();
            refreshSmooth();
        });
        // v0.3.9 (user steering): the re-vote cooldown is a numeric field — preset buttons (10/20/60/120 s), −/+
        // 1 s steps, and the number itself is tappable to type it on the keypad. Range 5..600 s (the broker clamps to
        // the same); a blank, non-numeric or out-of-range entry shows the inline error at once and is never saved.
        final int coolNow = Math.max(5, Math.min(600, Link.prefs.getInt("revoteCooldownSec", 20)));
        smoothCooldown = Ui.numberControl(this, f2, Lang.s("s_cooldown"), coolNow, 5, 600, 1, 0, 0, 0);
        final String[] coolNames = new String[COOLDOWN_SEC.length];
        final double[] coolValues = new double[COOLDOWN_SEC.length];
        for (int i = 0; i < COOLDOWN_SEC.length; ++i) {
            coolNames[i] = Lang.f("s_cooldown_option", COOLDOWN_SEC[i]);
            coolValues[i] = COOLDOWN_SEC[i];
        }
        smoothCooldown.presets(coolNames, coolValues);
        applyNumDraft("cooldown", smoothCooldown);  // v0.4.0 Draft guard: a rejected cooldown text comes back with its error
        smoothCooldown.setOnChange(() -> {
            if (smoothFilling) return;
            if (!smoothCooldown.peekValid()) return;  // invalid text stays inline and is never saved
            final int sec = smoothCooldown.intValue();
            if (Link.prefs.getInt("revoteCooldownSec", 20) == sec) return;
            Link.prefs.edit().putInt("revoteCooldownSec", sec).apply();
            Link.send();
        });
        final TextView floorLabel = Ui.bold(this, Lang.s("s_force_floor"), 14, Ui.TEXT);
        helpRow(f2, floorLabel, 16, "floor");
        Ui.note(this, f2, Lang.s("s_force_floor_about"), 2);
        smoothFloor = Ui.choice(this, f2, FLOOR, "50Hz (0)", "60Hz (60)");
        smoothFloor.setOnCheckedChangeListener((g, id) -> {
            if (smoothFilling || id < FLOOR) return;
            final String val = String.valueOf(FLOOR_VALUES[id - FLOOR]);
            act(() -> ColorOs.applySettings(getApplicationContext(), java.util.Collections.singletonMap(Vrr.K_FORCE_PAD, val)));
        });
        final TextView setTitle = Ui.bold(this, Lang.s("s_settings_title"), 14, Ui.TEXT);
        f2.addView(setTitle); Ui.gap(setTitle, 18);
        Ui.note(this, f2, Lang.s("s_settings_about"), 2);
        // v0.0.8 self discovery (Kangmori/Hz120Switch): a cap below the panel maximum is not held by settings keys alone.
        smoothSubTopNote = Ui.note(this, f2, Lang.s("s_subtop_note"), 4);
        smoothSubTopNote.setVisibility(View.GONE);
        // v0.3.9 (user steering): the four refresh-rate settings values are numeric fields — preset buttons
        // (0 · 60 · 120 · 165 for the rate keys, 0..3 for the oplus code), −/+ 1-unit steps, and the number itself is
        // tappable to type it on the keypad. Allowed ranges: 0..165 Hz with up to 5 decimals, oplus 0..7. A blank,
        // non-numeric or out-of-range entry shows "잘못된 값입니다 (허용 범위: …)" at once and blocks [설정 적용].
        final java.util.Map<String, String> rateNow = ColorOs.readSettings(this, Vrr.K_PEAK, Vrr.K_MIN, Vrr.K_USER, Vrr.K_OPLUS);  // v0.4.2: one batched read
        valPeak = rateField(f2, Lang.s("s_peak"), rateNow.get(Vrr.K_PEAK));
        valMin = rateField(f2, Lang.s("s_min"), rateNow.get(Vrr.K_MIN));
        valUser = rateField(f2, Lang.s("s_user"), rateNow.get(Vrr.K_USER));
        final String oplusText = settingText(rateNow.get(Vrr.K_OPLUS));
        final double oplusStart = NumberField.validWhole(oplusText, 0, 7) ? NumberField.parseWhole(oplusText) : 0;
        valOplus = Ui.numberControl(this, f2, Lang.s("s_oplus"), oplusStart, 0, 7, 1, 0, 0, 16);
        valOplus.presets(new String[]{"0", "1", "2", "3"}, 0, 1, 2, 3);
        valOplus.setText(oplusText);
        // v0.4.0 Draft guard: a pending typed draft (valid number not applied yet, or its inline error) comes back
        // instead of the device value after a rebuild (theme, language, rotation) or a restarted process.
        applyNumDraft("peak", valPeak);
        applyNumDraft("min", valMin);
        applyNumDraft("user", valUser);
        applyNumDraft("oplus", valOplus);
        final LinearLayout f2vals = Ui.actions(this, f2);
        Ui.gap(f2vals, 14);
        smoothReadVals = Ui.button(this, f2vals, Lang.s("s_read_values"), false);
        smoothReadVals.setOnClickListener(v -> {
            final java.util.Map<String, String> fresh = ColorOs.readSettings(this, Vrr.K_PEAK, Vrr.K_MIN, Vrr.K_USER, Vrr.K_OPLUS);  // v0.4.2: one batched read
            valPeak.setText(settingText(fresh.get(Vrr.K_PEAK)));
            valMin.setText(settingText(fresh.get(Vrr.K_MIN)));
            valUser.setText(settingText(fresh.get(Vrr.K_USER)));
            valOplus.setText(settingText(fresh.get(Vrr.K_OPLUS)));
            clearNumDrafts(RATE_DRAFT_IDS);  // v0.4.0: freshly read device values replace the pending drafts
            smoothMessage = Lang.s("s_values_read") + valPeak.text() + " / " + valMin.text() + " / " + valUser.text() + " / " + valOplus.text();
            refreshSmooth();
        });
        smoothApplyVals = Ui.button(this, f2vals, Lang.s("s_apply_values"), false);
        Ui.sep(smoothApplyVals, 8);
        smoothApplyVals.setOnClickListener(v -> {
            // v0.3.9: an invalid entry shows its inline range error and blocks applying — never a silent clamp.
            final boolean okPeak = valPeak.checkForConfirm(), okMin = valMin.checkForConfirm();
            final boolean okUser = valUser.checkForConfirm(), okOplus = valOplus.checkForConfirm();
            if (!(okPeak && okMin && okUser && okOplus)) {
                final Ui.NumberControl bad = !okPeak ? valPeak : !okMin ? valMin : !okUser ? valUser : valOplus;
                smoothMessage = bad.errorText();
                Toast.makeText(this, smoothMessage, Toast.LENGTH_LONG).show();
                refreshSmooth();
                return;
            }
            final Map<String, String> vals = new LinkedHashMap<>();
            vals.put(Vrr.K_PEAK, valPeak.text());
            vals.put(Vrr.K_MIN, valMin.text());
            vals.put(Vrr.K_USER, valUser.text());
            vals.put(Vrr.K_OPLUS, valOplus.text());
            for (Map.Entry<String, String> e : vals.entrySet()) {
                if (!Vrr.validSettingValue(e.getKey(), e.getValue())) {
                    smoothMessage = Lang.s("s_invalid_value") + e.getKey() + " = " + e.getValue();
                    Toast.makeText(this, smoothMessage, Toast.LENGTH_LONG).show();
                    refreshSmooth();
                    return;
                }
            }
            act(() -> ColorOs.applySettings(getApplicationContext(), vals), () -> clearNumDrafts(RATE_DRAFT_IDS));
        });
        smoothRestoreVals = Ui.button(this, f2, Lang.s("s_restore_values"), false);
        smoothRestoreVals.setOnClickListener(v -> act(() -> ColorOs.restoreSettings(getApplicationContext()), () -> clearNumDrafts(RATE_DRAFT_IDS)));
        smoothPeakOne = Ui.toggle(this, f2, Lang.s("s_peak_one"), Lang.s("s_peak_one_about"), Link.prefs.getBoolean("peakOne", false));
        smoothPeakOne.setOnCheckedChangeListener((v, on) -> {
            if (smoothFilling) return;
            act(() -> ColorOs.applyPeakOne(getApplicationContext(), on), () -> clearNumDrafts("peak", "min"));
        });
        // v0.4.0: settings apply history + one-tap undo — every write leaves what was applied, what was there before,
        // when and how it ended; [되돌리기] writes the previous value (or deletes it when it was "null") of the newest
        // successful batch, and says why if it fails.
        final TextView setLogTitle = Ui.bold(this, Lang.s("s_setlog_title"), 14, Ui.TEXT);
        f2.addView(setLogTitle); Ui.gap(setLogTitle, 12);
        Ui.note(this, f2, Lang.s("s_setlog_about"), 4);
        smoothSetLogList = Ui.note(this, f2, "", 6);
        smoothSetLogList.setTextIsSelectable(true);
        smoothSetLogUndo = Ui.button(this, f2, Lang.s("s_setlog_undo_none"), false);
        smoothSetLogUndo.setOnClickListener(v -> act(() -> ColorOs.undoLastSettings(getApplicationContext()), () -> clearNumDrafts(RATE_DRAFT_IDS)));
        // v0.4.1: forgets only the apply history — an opaque confirmation with the count, like clearing the event timeline.
        smoothSetLogClear = Ui.button(this, f2, Lang.f("s_setlog_clear", 0), false);
        Ui.gap(smoothSetLogClear, 8);
        smoothSetLogClear.setVisibility(View.GONE);
        smoothSetLogClear.setOnClickListener(v -> confirmClearSetLog());

        // 2b) Per-app refresh rate (ColorOS 17 oplusscreenmode transaction 12, no root)
        final LinearLayout f2b = Ui.fold(this, in, "app", Lang.s("s_app_fold"));
        Ui.gap(f2b, 10);
        Ui.note(this, f2b, Lang.s("s_app_how"), 4);
        addTerm(f2b, "oplusscreenmode");
        final TextView appListTitle = Ui.bold(this, Lang.s("s_app_list"), 14, Ui.TEXT);
        f2b.addView(appListTitle); Ui.gap(appListTitle, 8);
        // v0.0.6: quick search over the app list (package or app name; Unicode/full-width spaces folded)
        smoothAppSearch = Ui.editText(this, Lang.s("s_app_search"), 15, false);
        smoothAppSearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        smoothAppSearch.setText(appQuery);  // v0.4.2: restored draft (set before the listener, so no filter runs here)
        smoothAppSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                appQuery = s == null ? "" : s.toString();
                applyAppFilter();
            }
        });
        f2b.addView(smoothAppSearch); Ui.gap(smoothAppSearch, 4);
        // v0.4.1: the no-match message is the common inline message line (13 sp bold, polite live region) right under
        // the search box, hidden while the list has results — the same pattern the numeric fields' errors use.
        smoothAppSearchNone = Ui.inlineError(this, f2b);
        Ui.gap(smoothAppSearchNone, 4);
        // v0.4.3: visual mark that a kept search/filter/sort draft is in effect (shown while any of them is active).
        // v0.4.4 audit: created empty with a polite live region — the text is set (and cleared) by updateAppDraftViews so
        // TalkBack really announces the change (the old constant text made Ui.say a no-op).
        smoothAppDraftNote = Ui.note(this, f2b, "", 4);
        smoothAppDraftNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        smoothAppDraftNote.setVisibility(View.GONE);
        // v0.1.2: compact pill filter chips below the search box (전체 / 지정됨 / 미지정 with counts).
        // v0.4.3: the restored choice (from textDrafts) is used — no longer reset to 전체 on every rebuild.
        smoothAppFilter = Ui.choice(this, f2b, APP_FILTER, 13f,
                Lang.f("s_app_filter_all", 0), Lang.f("s_app_filter_assigned", 0), Lang.f("s_app_filter_unassigned", 0));
        smoothAppFilter.setOnCheckedChangeListener((g, id) -> {
            if (id < APP_FILTER || id > APP_FILTER + 2) return;
            appFilterSel = id - APP_FILTER;
            rememberAppChoices();
            applyAppFilter();
        });
        // v0.1.6: compact sort chips (이름순 / 주사율순 / 미설치 아래로) used together with the filter chips and search.
        // v0.4.3: the sort choice is kept in the drafts as well.
        appOrderKey = "";
        smoothAppSort = Ui.choice(this, f2b, APP_SORT, 12f,
                Lang.s("s_app_sort_name"), Lang.s("s_app_sort_rate"), Lang.s("s_app_sort_uninstalled"));
        smoothAppSort.setOnCheckedChangeListener((g, id) -> {
            if (id < APP_SORT || id > APP_SORT + 2) return;
            appSortSel = id - APP_SORT;
            rememberAppChoices();
            orderAppList();
            applyAppFilter();
        });
        smoothAppSearchClear = Ui.button(this, f2b, Lang.s("s_app_search_clear"), false);
        smoothAppSearchClear.setOnClickListener(v -> {
            appQuery = "";
            appFilterSel = Vrr.APP_FILTER_ALL;
            appSortSel = Vrr.SORT_NAME;
            textDrafts.remove(TEXT_DRAFT_QUERY);   // v0.4.2: clearing the search drops its draft too
            textDrafts.remove(TEXT_DRAFT_FILTER);  // v0.4.3: and the filter/sort chip drafts
            textDrafts.remove(TEXT_DRAFT_SORT);
            storeTextDrafts();
            if (smoothAppSearch != null) smoothAppSearch.setText("");
            if (smoothAppFilter != null) smoothAppFilter.check(APP_FILTER);
            if (smoothAppSort != null) smoothAppSort.check(APP_SORT);
            appOrderKey = "";
            orderAppList();
            applyAppFilter();
            updateAppDraftViews();
        });
        smoothAppSearchClear.setVisibility(View.GONE);
        smoothAppNone = Ui.note(this, f2b, Lang.s("s_app_none"), 8);
        smoothAppList = Ui.column(this);
        f2b.addView(smoothAppList); Ui.gap(smoothAppList, 4);
        // v0.1.3 audit: select the filter only after the list and notes exist, so the first listener call never
        // touches views left over from the previous build.
        smoothAppFilter.check(APP_FILTER + appFilterSel);
        if (smoothAppSort != null) smoothAppSort.check(APP_SORT + appSortSel);
        final TextView pkgLabel = Ui.bold(this, Lang.s("s_app_input"), 14, Ui.TEXT);
        f2b.addView(pkgLabel); Ui.gap(pkgLabel, 20);
        // v0.4.3: the box and its compact [초안 지우기] button share one line (same pattern as the serial box), so a
        // kept, not yet applied package draft is visible and can be dropped in one tap.
        final LinearLayout pkgRow = Ui.line(this);
        f2b.addView(pkgRow);
        smoothAppPkg = Ui.editText(this, "com.example.game", 15, false);
        smoothAppPkg.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final String pkgDraft = textDrafts.get(TEXT_DRAFT_PKG);  // v0.4.2: a pending package draft comes back
        if (pkgDraft != null) smoothAppPkg.setText(pkgDraft);
        pkgRow.addView(smoothAppPkg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        smoothAppPkgClear = new Button(this);
        smoothAppPkgClear.setText(Lang.s("s_app_pkg_clear"));
        smoothAppPkgClear.setAllCaps(false);
        Ui.size(smoothAppPkgClear, 15, 1.2f);
        smoothAppPkgClear.setMinHeight(Ui.dp(this, 48));
        smoothAppPkgClear.setMinimumHeight(Ui.dp(this, 48));
        smoothAppPkgClear.setMinWidth(0);
        smoothAppPkgClear.setMinimumWidth(0);
        smoothAppPkgClear.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        smoothAppPkgClear.setSingleLine(false);
        smoothAppPkgClear.setStateListAnimator(null);
        smoothAppPkgClear.setElevation(0);
        Ui.look(smoothAppPkgClear, false);
        smoothAppPkgClear.setContentDescription(Lang.s("s_app_pkg_clear") + " — " + Lang.s("s_app_input"));
        smoothAppPkgClear.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);  // v0.4.4: state change is spoken
        smoothAppPkgClear.setOnClickListener(v -> {
            textDrafts.remove(TEXT_DRAFT_PKG);
            if (smoothAppPkg != null) smoothAppPkg.setText("");
            if (smoothAppPkgBad != null) Ui.inlineError(smoothAppPkgBad, "");
            storeTextDrafts();
            updateAppDraftViews();
        });
        smoothAppPkgClear.setVisibility(pkgDraft != null ? View.VISIBLE : View.GONE);
        final LinearLayout.LayoutParams pkgClearLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pkgClearLp.leftMargin = Ui.dp(this, 8);
        pkgRow.addView(smoothAppPkgClear, pkgClearLp);
        // v0.4.1: inline validation while typing — a non-empty package name that is not a valid package shows the same
        // error line as the numeric fields at once, and [적용] blocks (never a toast-only rejection).
        smoothAppPkgBad = Ui.inlineError(this, f2b);
        Ui.inlineError(smoothAppPkgBad, Vrr.packageProblem(pkgDraft == null ? "" : pkgDraft));  // v0.4.2: its error line rebuilds
        // v0.4.4: a polite live-region note while a package-name draft is kept — the [초안 지우기] button appearing or
        // disappearing is announced through this line (a visibility change alone is not read by TalkBack).
        smoothAppPkgNote = Ui.note(this, f2b, "", 6);
        smoothAppPkgNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        smoothAppPkgNote.setVisibility(View.GONE);
        smoothAppPkg.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (smoothFilling) return;
                Ui.inlineError(smoothAppPkgBad, Vrr.packageProblem(s == null ? "" : s.toString()));
                updateAppDraftViews();  // v0.4.3: the [초안 지우기] button follows whether the box holds a draft
            }
        });
        final TextView rateLabel = Ui.bold(this, Lang.s("s_app_rate"), 14, Ui.TEXT);
        f2b.addView(rateLabel); Ui.gap(rateLabel, 16);
        // v0.0.3: chips follow the panel's real Display.getSupportedModes() list. Unsupported ladder rates are
        // shown disabled with "(미지원 가능)" instead of inviting a pointless tap; highest supported rate is default.
        final float[] modes = ColorOs.supportedHZ;
        final int[] supported = Vrr.ladderSupported(modes);
        final int[] unsupported = Vrr.ladderUnsupported(modes);
        smoothAppRateIds = new int[supported.length + 1];
        final String[] chipNames = new String[supported.length + 1];
        for (int i = 0; i < supported.length; ++i) {
            smoothAppRateIds[i] = Vrr.rateIdForHz(supported[i]);
            chipNames[i] = Lang.s("s_app_rate_" + supported[i]);
        }
        smoothAppRateIds[supported.length] = Vrr.RATE_OFF;
        chipNames[supported.length] = Lang.s("s_app_rate_off");
        smoothAppRate = Ui.choice(this, f2b, APP_RATE, chipNames.length > 4 ? 12f : 14f, chipNames);
        if (smoothAppRateIds.length > 0) smoothAppRate.check(APP_RATE);
        if (unsupported.length > 0) {
            final String[] un = new String[unsupported.length];
            for (int i = 0; i < unsupported.length; ++i) un[i] = Lang.f("s_unsupported_chip", Lang.s("s_app_rate_" + unsupported[i]));
            final RadioGroup dis = Ui.choice(this, f2b, UNSUPPORTED_CHIPS, 12f, un);
            for (int i = 0; i < dis.getChildCount(); ++i) {
                dis.getChildAt(i).setEnabled(false);
                dis.getChildAt(i).setAlpha(.4f);
            }
        }
        smoothAppModes = Ui.note(this, f2b, "", 10);
        smoothAppVoteWarn = Ui.note(this, f2b, Lang.s("s_app_vote_blocks"), 8);
        smoothAppVoteWarn.setVisibility(View.GONE);
        final LinearLayout f2bline = Ui.actions(this, f2b);
        Ui.gap(f2bline, 14);
        smoothAppApply = Ui.button(this, f2bline, Lang.s("s_app_apply"), true);
        smoothAppApply.setOnClickListener(v -> runAppRates(false));
        smoothAppClear = Ui.button(this, f2bline, Lang.s("s_app_clear"), false);
        Ui.sep(smoothAppClear, 8);
        smoothAppClear.setOnClickListener(v -> runAppRates(true));
        smoothAppResult = Ui.note(this, f2b, "", 8);
        // v0.0.6: clears only the saved per-app presets (global vote, settings, theme stay); asks first with the count.
        smoothPresetClear = Ui.button(this, f2b, Lang.f("s_preset_clear", 0), false);
        Ui.gap(smoothPresetClear, 18);
        smoothPresetClear.setOnClickListener(v -> confirmClearPresets());
        // v0.1.3: shown only while at least one saved preset belongs to an app confirmed uninstalled on this device.
        smoothPresetPrune = Ui.button(this, f2b, Lang.f("s_preset_prune", 0), false);
        Ui.gap(smoothPresetPrune, 8);
        smoothPresetPrune.setVisibility(View.GONE);
        smoothPresetPrune.setOnClickListener(v -> confirmPruneUninstalled());

        // 2c) Real displayed FPS measurement (v0.0.5): timestats on -> read & clear -> off, compared with the vote
        //     and cmd display get-active-mode so "vote sent" / "mode active" / "fps really shown" sit side by side.
        final LinearLayout f2c = Ui.fold(this, in, "fps", Lang.s("s_fps_fold"));
        Ui.gap(f2c, 10);
        Ui.note(this, f2c, Lang.s("s_fps_about"), 4);
        addTerm(f2c, "timestats");
        smoothFpsVote = Ui.text(this, "", 14, Ui.TEXT);
        f2c.addView(smoothFpsVote); Ui.gap(smoothFpsVote, 12);
        smoothFpsActive = Ui.text(this, "", 14, Ui.TEXT);
        f2c.addView(smoothFpsActive); Ui.gap(smoothFpsActive, 4);
        smoothFpsShown = Ui.text(this, "", 14, Ui.TEXT);
        smoothFpsShown.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        f2c.addView(smoothFpsShown); Ui.gap(smoothFpsShown, 4);
        Ui.note(this, f2c, Lang.s("s_fps_hint"), 4);
        final LinearLayout f2cline = Ui.actions(this, f2c);
        Ui.gap(f2cline, 10);
        smoothFpsStart = Ui.button(this, f2cline, Lang.s("s_fps_start"), true);
        smoothFpsStart.setOnClickListener(v -> act(() -> ColorOs.timestatsEnable()));
        smoothFpsRead = Ui.button(this, f2cline, Lang.s("s_fps_read"), false);
        Ui.sep(smoothFpsRead, 8);
        smoothFpsRead.setOnClickListener(v -> act(() -> ColorOs.measureTimestats()));
        smoothFpsStop = Ui.button(this, f2cline, Lang.s("s_fps_stop"), false);
        Ui.sep(smoothFpsStop, 8);
        smoothFpsStop.setOnClickListener(v -> act(() -> ColorOs.timestatsDisable()));
        smoothFpsResult = Ui.note(this, f2c, "", 8);

        // 3) Game Assistant whitelist guide
        final LinearLayout f3 = Ui.fold(this, in, "game", Lang.s("s_game_fold"));
        Ui.gap(f3, 10);
        Ui.note(this, f3, Lang.s("s_game_how"), 4);
        smoothGameOpen = Ui.button(this, f3, Lang.s("s_game_open"), false);
        smoothGameOpen.setOnClickListener(v -> openGameAssistant());

        // 4) Diagnostics
        final LinearLayout f4 = Ui.fold(this, in, "diag", Lang.s("s_diag_fold"));
        Ui.gap(f4, 10);
        Ui.note(this, f4, Lang.s("s_diag_about"), 4);
        smoothDiagCopy = Ui.button(this, f4, Lang.s("s_diag_copy"), true);
        smoothDiagCopy.setOnClickListener(v -> {
            if (ColorOs.diag == null || ColorOs.diag.isEmpty()) {
                Toast.makeText(this, Lang.s("s_diag_none"), Toast.LENGTH_LONG).show();
                return;
            }
            copy(Lang.s("s_diag_copied"), ColorOs.diag);
        });
        smoothDiag = Ui.text(this, Lang.s("s_diag_none"), 12, Ui.DIM);
        smoothDiag.setTypeface(Typeface.MONOSPACE);
        smoothDiag.setTextIsSelectable(true);
        f4.addView(smoothDiag); Ui.gap(smoothDiag, 12);
        // v0.1.6: recent state-transition event timeline (max 12 events, local memory), shown masked under the log.
        final TextView diagEventsTitle = Ui.bold(this, Lang.f("s_events_title", Vrr.EVENT_MAX), 13, Ui.TEXT);
        f4.addView(diagEventsTitle); Ui.gap(diagEventsTitle, 6);
        smoothDiagEvents = Ui.text(this, Lang.s("s_events_none"), 13, Ui.TEXT);
        smoothDiagEvents.setLineSpacing(0, 1.2f);
        smoothDiagEvents.setTextIsSelectable(true);
        f4.addView(smoothDiagEvents); Ui.gap(smoothDiagEvents, 8);
        // v0.1.7: shown only while the timeline has at least one event; the count is in the label and the confirmation.
        smoothDiagEventsClear = Ui.button(this, f4, Lang.f("s_event_clear", 0), false);
        smoothDiagEventsClear.setVisibility(View.GONE);
        smoothDiagEventsClear.setOnClickListener(v -> confirmClearEvents());

        // 5) Commands: Windows CMD (findstr, quote-safe) / PowerShell / Shell
        final LinearLayout f5 = Ui.fold(this, in, "cmd", Lang.s("s_cmd_fold"));
        Ui.gap(f5, 10);
        Ui.note(this, f5, Lang.s("s_cmd_about"), 4);
        // v0.1.7 self discovery (dsk66625 README): with several devices on one PC, adb needs -s <serial>.
        Ui.note(this, f5, Lang.s("s_cmd_multi_note"), 4);
        // v0.1.8: optional serial box — empty keeps plain `adb ...`; a valid serial becomes `adb -s <serial> ...` in
        // every copied and tailored command; an invalid one shows a clear error and is never applied.
        final TextView serialLabel = Ui.bold(this, Lang.s("s_cmd_serial_label"), 14, Ui.TEXT);
        f5.addView(serialLabel); Ui.gap(serialLabel, 6);
        // v0.1.9: the serial box and its compact [지우기] button share one line; the box takes the remaining width
        // so the button wraps inside 360 dp and never clips (same pattern as helpRow's ? buttons).
        final LinearLayout serialRow = Ui.line(this);
        f5.addView(serialRow);
        smoothCmdSerial = Ui.editText(this, Lang.s("s_cmd_serial_hint"), 15, false);
        smoothCmdSerial.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        smoothCmdSerial.setText(smoothAdbSerial);
        serialRow.addView(smoothCmdSerial, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        smoothCmdSerialClear = new Button(this);
        smoothCmdSerialClear.setText(Lang.s("s_cmd_serial_clear"));
        smoothCmdSerialClear.setAllCaps(false);
        Ui.size(smoothCmdSerialClear, 15, 1.2f);
        smoothCmdSerialClear.setMinHeight(Ui.dp(this, 48));
        smoothCmdSerialClear.setMinimumHeight(Ui.dp(this, 48));
        smoothCmdSerialClear.setMinWidth(0);
        smoothCmdSerialClear.setMinimumWidth(0);
        smoothCmdSerialClear.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        smoothCmdSerialClear.setSingleLine(false);
        smoothCmdSerialClear.setStateListAnimator(null);
        smoothCmdSerialClear.setElevation(0);
        Ui.look(smoothCmdSerialClear, false);
        smoothCmdSerialClear.setContentDescription(Lang.s("s_cmd_serial_clear") + " — " + Lang.s("s_cmd_serial_label"));
        smoothCmdSerialClear.setOnClickListener(v -> clearCmdSerial());
        smoothCmdSerialClear.setVisibility(View.GONE);
        final LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearLp.leftMargin = Ui.dp(this, 8);
        serialRow.addView(smoothCmdSerialClear, clearLp);
        Ui.gap(serialRow, 4);
        smoothCmdSerialBad = Ui.inlineError(this, f5);  // v0.4.1: the same inline message line as the other text fields
        Ui.gap(smoothCmdSerialBad, 4);
        Ui.note(this, f5, Lang.s("s_cmd_serial_about"), 4);
        smoothCmdSerial.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (smoothFilling) return;
                applyCmdSerial(s == null ? "" : s.toString());
            }
        });
        updateCmdSerialClear();
        smoothCmdTab = Ui.choice(this, f5, CMD_TABS, Lang.s("s_cmd_tab_cmd"), Lang.s("s_cmd_tab_ps"), Lang.s("s_cmd_tab_sh"));
        smoothCmdView = Ui.text(this, smoothCmds[Math.max(0, Math.min(smoothCmdSel, smoothCmds.length - 1))], 12, Ui.TEXT);
        smoothCmdView.setTypeface(Typeface.MONOSPACE);
        smoothCmdView.setTextIsSelectable(true);
        f5.addView(smoothCmdView); Ui.gap(smoothCmdView, 12);
        smoothCmdTab.setOnCheckedChangeListener((g, id) -> {
            if (id < CMD_TABS) return;
            smoothCmdSel = id - CMD_TABS;
            Ui.say(smoothCmdView, smoothCmds[smoothCmdSel]);
        });
        smoothCmdCopy = Ui.button(this, f5, Lang.s("s_cmd_copy"), false);
        smoothCmdCopy.setOnClickListener(v -> copy(Lang.s("s_cmd_copied"), smoothCmds[smoothCmdSel]));
        // v0.0.7: one-tap copy-only scripts in the selected tab's syntax (never executed by the app).
        final Button smoothCmdStatusCopy = Ui.button(this, f5, Lang.s("s_cmd_status_copy"), false);
        smoothCmdStatusCopy.setOnClickListener(v -> copy(Lang.s("s_cmd_copied"), Vrr.withAdbSerial(Vrr.statusCheckText(smoothCmdSel), smoothAdbSerial)));
        final Button smoothCmdFixCopy = Ui.button(this, f5, Lang.s("s_cmd_fix_copy"), false);
        smoothCmdFixCopy.setOnClickListener(v -> {
            final Vrr.Doctor d = ColorOs.doctor;
            if (d == null || d.warnings == 0) {
                Toast.makeText(this, Lang.s("s_doc_empty"), Toast.LENGTH_LONG).show();
                return;
            }
            copy(Lang.s("s_cmd_copied"), Vrr.withAdbSerial(Vrr.doctorFixText(d, smoothCmdSel, ColorOs.appRates(this)), smoothAdbSerial));
        });
        Ui.note(this, f5, Lang.s("s_cmd_safe_about"), 4);

        // 6) Settings backup / restore JSON
        final LinearLayout f6 = Ui.fold(this, in, "backup", Lang.s("s_backup_fold"));
        Ui.gap(f6, 10);
        Ui.note(this, f6, Lang.s("s_backup_about"), 4);
        final LinearLayout f6line = Ui.actions(this, f6);
        Ui.gap(f6line, 10);
        smoothBackupCopy = Ui.button(this, f6line, Lang.s("s_backup_copy"), false);
        smoothBackupCopy.setOnClickListener(v -> copy(Lang.s("s_backup_copied"), Vrr.exportBackup(ColorOs.export(this))));
        smoothBackupPaste = Ui.button(this, f6line, Lang.s("s_backup_paste"), false);
        Ui.sep(smoothBackupPaste, 8);
        smoothBackupPaste.setOnClickListener(v -> pasteBackup());

        // 7) Theme / language / update popup
        final LinearLayout f7 = Ui.fold(this, in, "look", Lang.s("s_look_fold"));
        Ui.gap(f7, 10);
        final TextView themeLabel = Ui.bold(this, Lang.s("s_theme"), 14, Ui.TEXT);
        f7.addView(themeLabel); Ui.gap(themeLabel, 8);
        smoothTheme = Ui.radioList(this, f7, THEMES, Lang.s("s_theme_system"), Lang.s("s_theme_light"), Lang.s("s_theme_dark"));
        smoothTheme.setOnCheckedChangeListener((g, id) -> {
            if (smoothFilling || id < THEMES) return;
            final String th = THEME_VALUES[id - THEMES];
            Link.prefs.edit().putString("theme", th).apply();
            applyWindowTheme();
            build();
            refresh();
        });
        final TextView langLabel = Ui.bold(this, Lang.s("s_language"), 14, Ui.TEXT);
        f7.addView(langLabel); Ui.gap(langLabel, 16);
        smoothLang = Ui.radioList(this, f7, LANGS, Lang.s("s_lang_system"), Lang.s("lang_ko"), "English", Lang.s("lang_zhcn"), Lang.s("lang_zhtw"), Lang.s("lang_ja"), Lang.s("lang_th"));
        smoothLang.setOnCheckedChangeListener((g, id) -> {
            if (smoothFilling || id < LANGS) return;
            final String lc = LANG_VALUES[id - LANGS];
            Link.prefs.edit().putString("language", lc).apply();
            Lang.set(lc);
            build();
            refresh();
        });
        smoothUpdatePopup = Ui.toggle(this, f7, Lang.s("s_update_popup"), Lang.s("s_update_popup_about"), Update.popupOn(this));
        smoothUpdatePopup.setOnCheckedChangeListener((v, on) -> {
            if (smoothFilling) return;
            Update.setPopup(this, on);
        });
        smoothRebootNotice = Ui.toggle(this, f7, Lang.s("s_reboot_notice"), Lang.s("s_reboot_notice_about"), Link.prefs.getBoolean("rebootNotice", false));
        smoothRebootNotice.setOnCheckedChangeListener((v, on) -> {
            if (smoothFilling) return;
            Link.prefs.edit().putBoolean("rebootNotice", on).apply();
            refreshSmooth();
        });
        smoothUpdateCheck = Ui.button(this, f7, Lang.s("s_update_check"), false);
        smoothUpdateCheck.setOnClickListener(v -> {
            if (Update.checking || Update.busy) return;  // v0.4.8: rapid repeated taps are ignored (bounded queue is the second guard)
            Update.check(this, onActivity(MainActivity::refresh));
            refresh();
        });
        // v0.5.3: [다운로드 취소] while a download (or its retry pause) runs — interrupts the worker; hidden otherwise
        smoothDlCancel = Ui.button(this, f7, Lang.s("s_dl_cancel_btn"), false);
        smoothDlCancel.setVisibility(View.GONE);
        smoothDlCancel.setOnClickListener(v -> {
            Update.cancelDownload();
            refresh();
        });
        // v0.5.5: the download progress line is a polite live region; the note below keeps the history.
        smoothUpdProgress = Ui.text(this, "", 14, Ui.TEXT);
        smoothUpdProgress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        f7.addView(smoothUpdProgress);
        Ui.gap(smoothUpdProgress, 6);
        smoothUpdProgress.setVisibility(View.GONE);
        smoothUpd = Ui.note(this, f7, "", 6);
        // v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): the verified APK waiting in cache/updates (name · decimal
        // size · SHA-256 prefix) and a [파일 지우기] button right under the update card; hidden when none waits.
        smoothPendingNote = Ui.text(this, "", 14, Ui.DIM);
        smoothPendingNote.setLineSpacing(0, 1.15f);
        f7.addView(smoothPendingNote);
        Ui.gap(smoothPendingNote, 6);
        smoothPendingNote.setVisibility(View.GONE);
        smoothPendingDelete = Ui.button(this, f7, Lang.s("s_dl_delete_btn"), false);
        smoothPendingDelete.setContentDescription(Lang.s("s_dl_delete_a11y"));
        smoothPendingDelete.setVisibility(View.GONE);
        smoothPendingDelete.setOnClickListener(v -> confirmDeletePendingApk());
        // v0.6.5 (NextStop v0.1.42 · PadFont v1.3.23 · PadGuard v0.3.15 parity): 저장 공간 정리 안내 — 받아 둔 업데이트
        // 파일과 오래된 .idsig/.part 잔존 용량을 십진 KB/MB로 보여 주고 [오래된 파일 정리]로 원탭 정리합니다(NOFOLLOW·
        // 디렉터리 안전).
        smoothStorageNote = Ui.text(this, "", 14, Ui.DIM);
        smoothStorageNote.setLineSpacing(0, 1.15f);
        f7.addView(smoothStorageNote);
        Ui.gap(smoothStorageNote, 6);
        smoothStorageNote.setVisibility(View.GONE);
        smoothStorageClean = Ui.button(this, f7, Lang.s("s_update_storage_clean_btn"), false);
        smoothStorageClean.setVisibility(View.GONE);
        smoothStorageClean.setOnClickListener(v -> cleanStaleUpdateFiles());
        // v0.5.0: 전체/성공/실패 filter chips right under the update card text, with live counts (TalkBack text carries
        // the selected state). Hidden while there is no history.
        smoothUpdFilter = Ui.choice(this, f7, UPD_FILTER, 13f,
                UpdateHistory.filterLabel(UpdateHistory.FILTER_ALL, 0), UpdateHistory.filterLabel(UpdateHistory.FILTER_OK, 0),
                UpdateHistory.filterLabel(UpdateHistory.FILTER_FAIL, 0));
        smoothUpdFilter.setOnCheckedChangeListener((g, id) -> {
            if (id < UPD_FILTER || id > UPD_FILTER + 2) return;
            final int chosen = id - UPD_FILTER;
            if (chosen == updFilterSel) return;  // v0.5.1: a programmatic re-check (reset to 전체) must not loop
            updFilterSel = chosen;
            if (updFilterReady) {
                Update.saveHistoryFilter(updFilterSel);  // v0.5.1: kept across pause, rebuild and restart
                refreshSmooth();
            }
        });
        // v0.6.1 (PayCal v0.6.6 parity): the check-history failure-class filter chips (HTTP 403 · HTTP 5xx ·
        // timeout · offline · other failure) go under the three chips — two chips per row, 48 dp targets.
        smoothUpdCatFilters = Ui.column(this);
        f7.addView(smoothUpdCatFilters, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        smoothUpdCatFilters.setVisibility(View.GONE);
        // v0.6.2 (PayCal v0.6.7 · PadCTS v1.3.22 parity): six or more shown check rows fold to the newest five rows with
        // [자세히 보기]/[접기]; the open state lives in settings prefs (updateCheckListOpen) and is dropped once the list
        // can no longer collapse.
        smoothUpdListToggle = Ui.button(this, f7, Lang.s("s_update_notes_more"), false);
        Ui.gap(smoothUpdListToggle, 4);
        smoothUpdListToggle.setVisibility(View.GONE);
        smoothUpdListToggle.setOnClickListener(v -> {
            final boolean open = Link.prefs.getBoolean("updateCheckListOpen", false);
            Link.prefs.edit().putBoolean("updateCheckListOpen", !open).apply();
            refreshSmooth();
        });
        // v0.4.6: forgets only the update check history — an opaque confirmation with the count, like the other clear buttons.
        smoothUpdHistClear = Ui.button(this, f7, Lang.f("s_upd_hist_clear", 0), false);
        Ui.gap(smoothUpdHistClear, 4);
        smoothUpdHistClear.setVisibility(View.GONE);
        smoothUpdHistClear.setOnClickListener(v -> confirmClearUpdateHistory());
        // v0.5.2: the download history gets the same 전체/성공/실패 filter chips and its own [받기 이력 비우기] button.
        smoothDlFilter = Ui.choice(this, f7, DL_FILTER, 13f,
                UpdateHistory.filterLabel(UpdateHistory.FILTER_ALL, 0), UpdateHistory.filterLabel(UpdateHistory.FILTER_OK, 0),
                UpdateHistory.filterLabel(UpdateHistory.FILTER_FAIL, 0));
        smoothDlFilter.setOnCheckedChangeListener((g, id) -> {
            if (id < DL_FILTER || id > DL_FILTER + 2) return;
            final int chosen = id - DL_FILTER;
            if (chosen == dlFilterSel) return;
            dlFilterSel = chosen;
            if (dlFilterReady) {
                Update.saveDownloadFilter(dlFilterSel);
                refreshSmooth();
            }
        });
        // v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): the failure-class filter chips (visible only with a
        // matching record, plus the selected one) go under the three chips — two chips per row, 48 dp targets.
        smoothDlCatFilters = Ui.column(this);
        f7.addView(smoothDlCatFilters, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        smoothDlCatFilters.setVisibility(View.GONE);
        smoothDlHistClear = Ui.button(this, f7, Lang.f("s_dl_hist_clear", 0), false);
        Ui.gap(smoothDlHistClear, 4);
        smoothDlHistClear.setVisibility(View.GONE);
        smoothDlHistClear.setOnClickListener(v -> confirmClearDownloadHistory());
        // v0.5.3: the update card's download history as rows (success captions, failed rows tap open the detail dialog)
        smoothDlRows = Ui.column(this);
        f7.addView(smoothDlRows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        smoothDlRows.setVisibility(View.GONE);
        // v0.6.2 (PayCal v0.6.7 · PadCTS v1.3.22 parity): six or more shown download rows fold to the newest five rows
        // with [자세히 보기]/[접기]; the open state lives in settings prefs (updateDownloadListOpen).
        smoothDlListToggle = Ui.button(this, f7, Lang.s("s_update_notes_more"), false);
        Ui.gap(smoothDlListToggle, 4);
        smoothDlListToggle.setVisibility(View.GONE);
        smoothDlListToggle.setOnClickListener(v -> {
            final boolean open = Link.prefs.getBoolean("updateDownloadListOpen", false);
            Link.prefs.edit().putBoolean("updateDownloadListOpen", !open).apply();
            refreshSmooth();
        });
        // v0.5.8 (PadCTS v1.3.18 · PayCal v0.6.3 parity): when both histories hold 3+ records the record area folds into
        // one summary line + [기록 펼치기]/[기록 접기]; [기록 요약] opens the unified summary dialog ([복사] · [공유]).
        smoothRecordsSummary = Ui.text(this, "", 14, Ui.DIM);
        smoothRecordsSummary.setLineSpacing(0, 1.15f);
        f7.addView(smoothRecordsSummary);
        Ui.gap(smoothRecordsSummary, 6);
        smoothRecordsSummary.setVisibility(View.GONE);
        final LinearLayout recordsRow = Ui.actions(this, f7);
        Ui.gap(recordsRow, 8);
        smoothRecordsToggle = Ui.button(this, recordsRow, Lang.s("s_records_more"), false);
        smoothRecordsToggle.setVisibility(View.GONE);
        smoothRecordsToggle.setOnClickListener(v -> {
            final boolean open = Link.prefs.getBoolean("updateRecordsOpen", false);
            Link.prefs.edit().putBoolean("updateRecordsOpen", !open).apply();
            refreshSmooth();
        });
        smoothRecordsSummaryBtn = Ui.button(this, recordsRow, Lang.s("s_dl_summary_btn"), false);
        smoothRecordsSummaryBtn.setVisibility(View.GONE);
        smoothRecordsSummaryBtn.setOnClickListener(v -> showUpdateSummaryDialog());
        // v0.5.0: the update-card diagnostic buttons — [진단 복사] / [진단 공유] on the masked unified diagnostic report
        // (check records up to 5 + summary + next action + download result + install result, ACTION_SEND, no new permission).
        final LinearLayout updDiagRow = Ui.actions(this, f7);
        Ui.gap(updDiagRow, 8);
        smoothUpdDiagCopy = Ui.button(this, updDiagRow, Lang.s("s_upd_diag_copy"), false);
        smoothUpdDiagCopy.setOnClickListener(v -> copyUpdateDiagnostics());
        smoothUpdDiagShare = Ui.button(this, updDiagRow, Lang.s("s_upd_diag_share"), false);
        Ui.sep(smoothUpdDiagShare, 8);
        smoothUpdDiagShare.setOnClickListener(v -> shareUpdateDiagnostics());

        // 8) Credits and license
        final LinearLayout f8 = Ui.fold(this, in, "credit_list", Lang.s("s_credit_fold"));
        Ui.gap(f8, 10);
        final ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.smoothos_icon);
        icon.setContentDescription("SmoothOS");
        final LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72));
        f8.addView(icon, il);
        smoothCredit = Ui.text(this, Lang.s("s_credit_text"), 13, Ui.TEXT);
        f8.addView(smoothCredit); Ui.gap(smoothCredit, 10);
        // v0.2.0: the engine built into this app is named SmoothEngine N and stated here honestly (never hides upstream).
        // v0.2.1: a ? button beside the engine note opens the SmoothEngine 3 glossary term (range.comp, limits, license).
        final TextView engineNote = Ui.text(this, Lang.f("s_credit_engine", Packs.builtinNumber()), 14, Ui.TEXT);
        helpRow(f8, engineNote, 0, "smoothengine");
        Ui.note(this, f8, Lang.s("s_upstream_engine_note"), 4);
        smoothLegal = Ui.button(this, f8, Lang.s("s_credit_legal"), false);
        smoothLegal.setOnClickListener(v -> Ui.list(this, Lang.s("s_credit_fold"),
                new String[]{t("출처 표시 예외", "Attribution exception"), t("함께 쓰는 소프트웨어", "Third-party software (in Korean)"), "GPL-3.0"},
                i -> legal(new String[]{"LICENSE-EXCEPTION.md", "THIRD_PARTY.md", "LICENSE"}[i]), Lang.s("s_close")));
        final LinearLayout f8line = Ui.actions(this, f8);
        Ui.gap(f8line, 4);
        smoothUpstream = Ui.button(this, f8line, Lang.s("s_credit_upstream"), false);
        smoothUpstream.setOnClickListener(v -> openUrl("https://github.com/qoqoqi/android-frame-interpolation"));
        smoothSelf = Ui.button(this, f8line, Lang.s("s_credit_self"), false);
        Ui.sep(smoothSelf, 8);
        smoothSelf.setOnClickListener(v -> openUrl("https://github.com/" + Update.REPO));
        smoothFilling = false;
        // v0.5.0: restore the chosen filter chip without a refresh during the build, then arm the listener.
        if (smoothUpdFilter != null && updFilterSel <= UpdateHistory.FILTER_FAIL) smoothUpdFilter.check(UPD_FILTER + updFilterSel);
        updFilterReady = true;
        if (smoothDlFilter != null && dlFilterSel <= UpdateHistory.FILTER_FAIL) smoothDlFilter.check(DL_FILTER + dlFilterSel);  // v0.5.2
        dlFilterReady = true;
    }

    /** v0.0.7: compact 48 dp ? button that opens the opaque glossary dialog for one term.
     *  v0.5.3: the bare "?" text is replaced by the outlined circular ⓘ info icon (swapped to × while the dialog is open). */
    private Button helpButton(String id) {
        final Button b = new Button(this);
        b.setText("");
        b.setGravity(Gravity.CENTER);
        b.setAllCaps(false);
        Ui.size(b, 15, 1.2f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(Ui.dp(this, 48));
        b.setMinimumHeight(Ui.dp(this, 48));
        b.setMinWidth(Ui.dp(this, 48));
        b.setMinimumWidth(Ui.dp(this, 48));
        b.setPadding(0, 0, 0, 0);
        b.setStateListAnimator(null);
        b.setElevation(0);
        Ui.look(b, false);
        styleHelpToggle(b, false, false);
        b.setContentDescription(Glossary.name(id) + " — " + Lang.s("s_glossary_help"));
        b.setOnClickListener(v -> openTermHelp(b, id, false));
        return b;
    }

    /**
     * v0.5.3: puts the outlined ⓘ info icon (or the × close icon while its dialog is open) on a help toggle — beside the
     * term name (end = true, addTerm) or alone in a 48 dp square button (end = false, helpButton). The icon is tinted in
     * the theme's secondary colour, and the toggle is marked selected while open.
     */
    private void styleHelpToggle(Button b, boolean end, boolean open) {
        if (b == null) return;
        b.setSelected(open);
        final android.graphics.drawable.Drawable icon = Ui.infoIcon(this, open);
        if (icon == null) return;
        if (end) b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon, null);
        else b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
    }

    /** v0.5.3: opens the glossary help dialog for one term and swaps its toggle to the close × until the dialog closes. */
    private void openTermHelp(Button b, String id, boolean end) {
        final android.app.Dialog d = Ui.dialogHelp(this, Glossary.name(id), Glossary.body(id), Lang.s("s_close"), null, null);  // v0.3.9: live region
        styleHelpToggle(b, end, true);
        if (d != null) d.setOnDismissListener(x -> styleHelpToggle(b, end, false));
    }

    /** A text line with compact ? buttons beside it; the text takes the remaining width and wraps on 360 dp. */
    private LinearLayout helpRow(LinearLayout into, TextView label, float above, String... termIds) {
        final LinearLayout line = Ui.line(this);
        into.addView(line);
        Ui.gap(line, above);
        line.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        for (String id : termIds) {
            final Button b = helpButton(id);
            final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
            l.leftMargin = Ui.dp(this, 8);
            line.addView(b, l);
        }
        return line;
    }

    /** v0.3.5: a flat detail row under a 1 dp hairline (status lines on the 120Hz page). */
    private <T extends View> T row(LinearLayout into, T v) {
        Ui.divider(this, into, Glass.GAP_IN);
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Ui.dp(this, Glass.GAP_IN);
        l.bottomMargin = Ui.dp(this, Glass.GAP_IN);
        into.addView(v, l);
        return v;
    }

    /** A compact self-labelled glossary button (term name + outlined ⓘ icon, v0.5.3), wrapped rather than clipped. */
    private void addTerm(LinearLayout into, String id) {
        final Button b = new Button(this);
        b.setText(Glossary.name(id));
        b.setAllCaps(false);
        Ui.size(b, 14, 1.2f);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setCompoundDrawablePadding(Ui.dp(this, 8));
        b.setMinHeight(Ui.dp(this, 48));
        b.setMinimumHeight(Ui.dp(this, 48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        b.setSingleLine(false);
        b.setStateListAnimator(null);
        b.setElevation(0);
        Ui.look(b, false);
        styleHelpToggle(b, true, false);
        b.setContentDescription(Glossary.name(id) + " — " + Lang.s("s_glossary_help"));
        b.setOnClickListener(v -> openTermHelp(b, id, true));
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Ui.dp(this, 8);
        into.addView(b, l);
    }

    /** v0.3.9: "null"/"?" (unset or unreadable setting) shows as 0, as before; any other text is kept verbatim. */
    private static String settingText(String value) {
        return value == null || "null".equals(value) || "?".equals(value) ? "0" : value.trim();
    }

    /**
     * v0.3.9: a refresh-rate numeric field (0..165 Hz, up to 5 decimals) with preset buttons 0 · 60 · 120 · 165,
     * −/+ 1 Hz steps and a keypad-editable number. The device's value is shown verbatim; an invalid one (e.g. junk)
     * shows the inline range error and blocks Apply instead of being clamped.
     */
    private Ui.NumberControl rateField(LinearLayout into, String label, String current) {
        final String v = settingText(current);
        final double start = NumberField.validDecimal(v, 0, 165, NumberField.MAX_DECIMALS)
                ? NumberField.parseDecimal(v, NumberField.MAX_DECIMALS) : 0;
        final Ui.NumberControl c = Ui.numberControl(this, into, label, start, 0, 165, 1, NumberField.MAX_DECIMALS, 0, 16);
        // v0.4.0: chips follow the panel maximum the display reports (120 → 0 · 60 · 120, 144 → 0 · 60 · 120 · 144,
        // 165 → 0 · 60 · 120 · 165; unknown → the old 0 · 60 · 120 · 165 row).
        final double[] chips = Vrr.ratePresets(ColorOs.maxHz);
        final String[] chipNames = new String[chips.length];
        for (int i = 0; i < chips.length; ++i) chipNames[i] = Vrr.ratePresetName(chips[i]);
        c.presets(chipNames, chips);
        c.setText(v);
        return c;
    }

    private void confirm(String title, String message, Runnable yes) {
        Ui.dialog(this, title, message, Lang.s("s_ok"), yes, Lang.s("s_cancel"));
    }

    /** What the per-app section asked for: the ticked target apps, or the typed package name. */
    private void runAppRates(boolean clear) {
        final java.util.LinkedHashSet<String> targets = new java.util.LinkedHashSet<>();
        for (Map.Entry<String, CheckBox> e : appChecks.entrySet()) if (e.getValue().isChecked()) targets.add(e.getKey());
        final String typed = smoothAppPkg.getText().toString().trim();
        boolean usedTyped = false;
        if (targets.isEmpty() && !typed.isEmpty()) {
            final String pkgErr = Vrr.packageProblem(typed);
            if (!pkgErr.isEmpty()) {
                Ui.inlineError(smoothAppPkgBad, pkgErr);  // v0.4.1: the inline error line stays under the box
                smoothMessage = pkgErr;
                Toast.makeText(this, smoothMessage, Toast.LENGTH_LONG).show();
                refreshSmooth();
                return;
            }
            targets.add(typed);
            usedTyped = true;
        }
        if (targets.isEmpty()) {
            smoothMessage = Lang.s("s_app_no_target");
            Toast.makeText(this, smoothMessage, Toast.LENGTH_LONG).show();
            refreshSmooth();
            return;
        }
        final int checked = smoothAppRate.getCheckedRadioButtonId() - APP_RATE;
        final int id = clear ? Vrr.RATE_OFF
                : (checked >= 0 && checked < smoothAppRateIds.length ? smoothAppRateIds[checked] : Vrr.RATE_120);
        // v0.4.2: the typed package became a saved preset, so its draft (and the box text) is dropped on success.
        final Runnable onOk = usedTyped ? this::clearPkgDraft : null;
        act(() -> ColorOs.appRates(getApplicationContext(), targets, id), onOk);
    }

    private String appLabel(String pkg) {
        try {
            return String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        } catch (RuntimeException e) {  // v0.0.7 audit: a restricted package must not crash the app list
            return pkg;
        }
    }

    /**
     * Rebuilds the app check boxes when the games or saved presets changed, and keeps their text current.
     * v0.0.6: the list is the chosen games plus any package with a saved preset (so typed presets can be managed too),
     * and each row is filtered by the search box.
     */
    private void fillAppList(Set<String> chosen) {
        if (smoothAppList == null) return;
        final Map<String, Integer> rates = ColorOs.appRates(this);
        final Set<String> now = new TreeSet<>();
        if (chosen != null) for (String p : chosen) if (p != null) now.add(p);  // v0.0.7 audit: never let a null package break the TreeSet
        now.addAll(rates.keySet());
        if (!now.equals(appListShown)) {
            appListShown = now;
            appChecks.clear();
            appLabels.clear();
            appInstalled.clear();
            smoothAppList.removeAllViews();
            appOrderKey = "";  // v0.1.6: the views are rebuilt in package order, so the sort is applied again below
            for (String pkg : now) {
                final CheckBox c = new CheckBox(this);
                Ui.size(c, 15, 1.2f);
                c.setTextColor(Ui.TEXT);
                c.setButtonTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.ACCENT, Ui.DIM}));
                c.setMinHeight(Ui.dp(this, 48));
                c.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
                appChecks.put(pkg, c);
                appLabels.put(pkg, appLabel(pkg));
                appInstalled.put(pkg, appIsInstalled(pkg));
                smoothAppList.addView(c);
            }
        }
        for (Map.Entry<String, CheckBox> e : appChecks.entrySet()) {
            final String pkg = e.getKey();
            final Integer id = rates.get(pkg);
            if (!appLabels.containsKey(pkg)) appLabels.put(pkg, appLabel(pkg));
            final String label = appLabels.get(pkg);
            // v0.1.2: a saved preset whose package is not installed on this device says (미설치); never auto-deleted.
            final String about = Vrr.appRowAbout(pkg, id == null ? Vrr.RATE_OFF : id, isInstalledCached(pkg));
            final CharSequence want = Ui.two(label, about);
            if (!want.toString().contentEquals(e.getValue().getText())) e.getValue().setText(want);
        }
        Ui.show(smoothAppNone, appChecks.isEmpty());
        orderAppList();
        applyAppFilter();
    }

    /** v0.1.6: reorders the app check boxes by the sort chip (이름순 / 주사율순 / 미설치 아래로) without losing ticks. */
    private void orderAppList() {
        if (smoothAppList == null || appChecks.isEmpty()) return;
        final Map<String, Integer> rates = ColorOs.appRates(this);
        final java.util.List<String> ordered = Vrr.sortApps(appChecks.keySet(), rates,
                p -> appLabels.get(p), this::isInstalledCached, appSortSel);
        final String key = appSortSel + "|" + String.join("\n", ordered);
        if (key.equals(appOrderKey)) return;
        appOrderKey = key;
        smoothAppList.removeAllViews();
        for (String pkg : ordered) {
            final CheckBox c = appChecks.get(pkg);
            if (c != null) smoothAppList.addView(c);  // detached by removeAllViews; the tick state stays on the view
        }
    }

    /** v0.1.2: whether a package is installed on this device. NameNotFoundException = missing; other errors stay cautious. */
    private boolean appIsInstalled(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (RuntimeException e) {
            return true;  // restricted or unreadable is not proof of removal
        }
    }

    private boolean isInstalledCached(String pkg) {
        Boolean known = appInstalled.get(pkg);
        if (known == null) {
            known = appIsInstalled(pkg);
            appInstalled.put(pkg, known);
        }
        return known;
    }

    /**
     * v0.1.2: shows only the app rows that pass the filter chip (전체 / 지정됨 / 미지정) and the search box, updates the
     * counts on the chips, and explains a 0-result list with the cause plus [필터·검색 초기화].
     */
    private void applyAppFilter() {
        if (smoothAppList == null) return;
        orderAppList();
        final Map<String, Integer> rates = ColorOs.appRates(this);
        final String q = appQuery == null ? "" : appQuery;
        int total = 0, assigned = 0, visible = 0;
        for (Map.Entry<String, CheckBox> e : appChecks.entrySet()) {
            final String pkg = e.getKey();
            final boolean onRate = rates.containsKey(pkg);
            ++total;
            if (onRate) ++assigned;
            final boolean on = Vrr.appFilterMatch(appFilterSel, onRate, q, pkg, appLabels.get(pkg));
            Ui.show(e.getValue(), on);
            if (on) ++visible;
        }
        if (smoothAppFilter != null && smoothAppFilter.getChildCount() >= 3) {
            Ui.say((TextView) smoothAppFilter.getChildAt(0), Lang.f("s_app_filter_all", total));
            Ui.say((TextView) smoothAppFilter.getChildAt(1), Lang.f("s_app_filter_assigned", assigned));
            Ui.say((TextView) smoothAppFilter.getChildAt(2), Lang.f("s_app_filter_unassigned", total - assigned));
        }
        final boolean hasQuery = !Vrr.foldSpaces(q).isEmpty();
        final boolean none = visible == 0 && !appChecks.isEmpty() && (hasQuery || appFilterSel != Vrr.APP_FILTER_ALL);
        final String key = none ? Vrr.appEmptyKey(hasQuery, appFilterSel) : "";
        if (smoothAppSearchNone != null) {
            Ui.inlineError(smoothAppSearchNone, none && !key.isEmpty() ? Lang.s(key) : "");
        }
        updateAppDraftViews();  // v0.4.3: keep the note line, reset button and package draft button in step
    }

    /** v0.0.6: clears only the saved per-app presets, after an opaque confirmation with the count. */
    private void confirmClearPresets() {
        final int n = ColorOs.appRates(this).size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_preset_none"), Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this, Lang.s("s_preset_clear_q"), Lang.f("s_preset_clear_msg", n), Lang.s("s_preset_clear_btn"), () -> {
            final int removed = ColorOs.clearPresets(getApplicationContext());
            smoothMessage = Lang.f("s_preset_clear_ok", removed);
            Toast.makeText(this, smoothMessage, Toast.LENGTH_LONG).show();
            refresh();
        }, Lang.s("s_cancel"));
    }

    /** v0.1.3: saves whose package is confirmed uninstalled (NameNotFoundException); other errors stay installed. */
    private java.util.List<String> pruneCandidates() {
        return Vrr.uninstalledPresets(ColorOs.appRates(this), this::isInstalledCached);
    }

    /**
     * v0.1.3: removes only the appRate.* presets of apps confirmed uninstalled. An opaque Ui.dialog lists the packages
     * to delete (at most 20, then "… and N more"); installed presets, the global 120 Hz vote and settings stay.
     */
    private void confirmPruneUninstalled() {
        final java.util.List<String> pkgs = pruneCandidates();
        if (pkgs.isEmpty()) {
            Toast.makeText(this, Lang.s("s_preset_prune_none"), Toast.LENGTH_LONG).show();
            refreshSmooth();
            return;
        }
        final String body = Lang.f("s_preset_prune_msg", pkgs.size()) + "\n\n" + Vrr.pruneListText(pkgs, Vrr.PRUNE_LIST_MAX)
                + "\n\n" + Lang.s("s_preset_prune_keep");
        Ui.dialog(this, Lang.s("s_preset_prune_q"), body, Lang.s("s_preset_prune_btn"), () -> {
            final int removed = ColorOs.clearPresets(getApplicationContext(), pkgs);
            smoothMessage = Lang.f("s_preset_prune_ok", removed);
            Toast.makeText(this, smoothMessage, Toast.LENGTH_LONG).show();
            refresh();
        }, Lang.s("s_cancel"));
    }

    /** A snapshot value for display: mount on/off in words, "null" as unset, unknown as the app's unknown word. */
    private static String histValue(int code, String v) {
        if (v == null || v.isEmpty() || "?".equals(v)) return Lang.s("s_unknown");
        if (code == Vrr.Change.MOUNT) return "on".equals(v) ? Lang.s("s_hist_mount_on") : "off".equals(v) ? Lang.s("s_hist_mount_off") : v;
        if ("null".equals(v)) return Lang.s("s_doc_r5_unset");
        return v;
    }

    /** The honest change warning: one line per real difference between the previous check and the latest one. */
    private static String historyChangesText(java.util.List<Vrr.Change> changes) {
        final StringBuilder b = new StringBuilder();
        for (Vrr.Change c : changes) {
            if (b.length() > 0) b.append('\n');
            b.append(Vrr.changeText(c));  // v0.1.0: shared with the unified report
        }
        if (b.length() > 0) b.append('\n').append(Lang.s("s_hist_ch_note"));
        return b.toString();
    }

    // ---- v0.4.0: settings apply history and numeric drafts ----

    /** v0.4.0: the history lines (newest first) and the [되돌리기] button state; reads SharedPreferences only. */
    private void renderSetLog() {
        if (smoothSetLogList == null || smoothSetLogUndo == null) return;
        final java.util.List<Vrr.SettingChange> log = ColorOs.settingLog(this);
        final String lines = Vrr.settingChangesText(log, Vrr.SETTING_LOG_MAX);
        Ui.say(smoothSetLogList, lines.isEmpty() ? Lang.s("s_setlog_none") : lines);
        final String sum = Vrr.undoSummary(log);
        final boolean can = !sum.isEmpty() && !ColorOs.busy && !acting;
        smoothSetLogUndo.setEnabled(can);
        smoothSetLogUndo.setAlpha(can ? 1f : .45f);
        Ui.say(smoothSetLogUndo, can ? Lang.f("s_setlog_undo", Vrr.clip(sum, 96)) : Lang.s("s_setlog_undo_none"));
        if (smoothSetLogClear != null) {
            final boolean has = !log.isEmpty();
            Ui.show(smoothSetLogClear, has);
            final boolean clearable = has && !ColorOs.busy && !acting;
            smoothSetLogClear.setEnabled(clearable);
            smoothSetLogClear.setAlpha(clearable ? 1f : .45f);
            if (has) Ui.say(smoothSetLogClear, Lang.f("s_setlog_clear", log.size()));
        }
    }

    /** v0.4.1: clears only the settings apply history, after an opaque confirmation that states the count. */
    private void confirmClearSetLog() {
        final int n = ColorOs.settingLog(this).size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_setlog_none"), Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this, Lang.s("s_setlog_clear_q"), Lang.f("s_setlog_clear_msg", n), Lang.s("s_setlog_clear_btn"), () -> {
            final int removed = ColorOs.clearSettingLog(getApplicationContext());
            Toast.makeText(this, Lang.f("s_setlog_clear_ok", removed), Toast.LENGTH_LONG).show();
            refresh();
        }, Lang.s("s_cancel"));
    }

    /** v0.4.0: the numeric field behind a draft id, or null before the screen is built. */
    private Ui.NumberControl numControl(String id) {
        if ("peak".equals(id)) return valPeak;
        if ("min".equals(id)) return valMin;
        if ("user".equals(id)) return valUser;
        if ("oplus".equals(id)) return valOplus;
        if ("cooldown".equals(id)) return smoothCooldown;
        return null;
    }

    /**
     * v0.4.0 Draft guard: copies each numeric field's pending draft into numDrafts and stores them. Called before a
     * rebuild (build), on pause and on save-instance-state — so a typed number or its inline range error survives
     * recreation, a theme/language switch and a process kill in the background.
     */
    private void captureNumDrafts() {
        for (String id : NUM_DRAFT_IDS) {
            final Ui.NumberControl c = numControl(id);
            if (c == null) continue;
            final NumberField.Draft d = c.draft();
            if (d == null) numDrafts.remove(id);
            else numDrafts.put(id, d.text);
        }
        storeNumDrafts();
    }

    private void storeNumDrafts() {
        if (Link.prefs == null) return;
        final String encoded = NumberField.encodeDrafts(numDrafts);
        if (encoded.isEmpty()) Link.prefs.edit().remove("numDrafts").apply();
        else Link.prefs.edit().putString("numDrafts", encoded).apply();
    }

    private void loadNumDrafts() {
        numDrafts.clear();
        if (Link.prefs == null) return;
        numDrafts.putAll(NumberField.decodeDrafts(Link.prefs.getString("numDrafts", "")));
    }

    /** v0.4.0: puts a stored draft back into a freshly built numeric field (never applied; its inline error rebuilds). */
    private void applyNumDraft(String id, Ui.NumberControl c) {
        if (c == null) return;
        final String t = numDrafts.get(id);
        if (t != null) c.restoreDraft(t);
    }

    /** v0.4.0: after the device's settings were written or re-read, those fields no longer hold a pending draft. */
    private void clearNumDrafts(String... ids) {
        for (String id : ids) {
            numDrafts.remove(id);
            final Ui.NumberControl c = numControl(id);
            if (c != null) c.clearDraft();
        }
        storeNumDrafts();
    }

    /**
     * v0.4.2: copies the package-name and app-search box texts into textDrafts and stores them. Called before a
     * rebuild (build), on pause and on save-instance-state — a typed package name (valid or not, with its inline
     * error) and a search query survive recreation, a theme/language switch and a process kill in the background.
     * A blank box has no draft. Never applied: the draft only refills the box.
     */
    /** v0.5.1: keeps the chosen update-history filter chip in prefs (onPause, save state, rebuild). */
    private void captureUpdateFilter() {
        if (updFilterReady) Update.saveHistoryFilter(updFilterSel);
    }

    /**
     * v0.6.3 (PadCTS v1.3.23 · PadFont v1.3.19 · PadGuard v0.3.12 · PadRemote v0.1.39 parity): start-up hygiene for
     * the remembered check and download filters (update_history_filter / download_history_filter). A value that is
     * not a String, is not one of the stored filter values or is over the 16-char cap is removed so a damaged or
     * unknown value is never kept; a padded value whose trimmed text is valid (" 8 ") is migrated to the exact
     * value once. A valid choice survives restarts (the selection itself stays).
     */
    private void cleanUpdateFilterPrefs() {
        try {
            final android.content.SharedPreferences p = Link.prefs;
            if (p == null) return;
            final java.util.Map<String, ?> all = p.getAll();
            final android.content.SharedPreferences.Editor ed = p.edit();
            boolean write = false;
            if (all.containsKey(UpdateHistory.KEY_HISTORY_FILTER)) {
                final Object raw = all.get(UpdateHistory.KEY_HISTORY_FILTER);
                final String valid = UpdateHistory.migrateStoredCheckFilter(raw);
                if (valid.isEmpty()) {
                    ed.remove(UpdateHistory.KEY_HISTORY_FILTER);
                    write = true;
                } else if (!valid.equals(raw)) {
                    ed.putString(UpdateHistory.KEY_HISTORY_FILTER, valid);
                    write = true;
                }
            }
            if (all.containsKey(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER)) {
                final Object raw = all.get(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER);
                final String valid = UpdateHistory.migrateStoredDownloadFilter(raw);
                if (valid.isEmpty()) {
                    ed.remove(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER);
                    write = true;
                } else if (!valid.equals(raw)) {
                    ed.putString(UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER, valid);
                    write = true;
                }
            }
            if (write) ed.apply();
        } catch (RuntimeException ignored) {
        }
    }

    private void captureTextDrafts() {
        // v0.4.2 audit: before the screen is built (onCreate -> build) there is no box to read from — leave the
        // loaded drafts alone instead of overwriting an app-search draft with the still-empty appQuery.
        // v0.4.3: the filter/sort chip choices are captured here too (app_filter / app_sort).
        if (smoothAppPkg == null && smoothAppSearch == null && smoothAppFilter == null && smoothAppSort == null) return;
        if (smoothAppPkg != null) {
            final String p = Vrr.textDraftClean(smoothAppPkg.getText().toString(), Vrr.TEXT_DRAFT_MAX);
            if (p.isEmpty()) textDrafts.remove(TEXT_DRAFT_PKG);
            else textDrafts.put(TEXT_DRAFT_PKG, p);
        }
        if (smoothAppSearch != null) {
            final String qc = Vrr.textDraftClean(smoothAppSearch.getText().toString(), Vrr.TEXT_DRAFT_MAX);
            if (qc.isEmpty()) textDrafts.remove(TEXT_DRAFT_QUERY);
            else textDrafts.put(TEXT_DRAFT_QUERY, qc);
        }
        if (appFilterSel != Vrr.APP_FILTER_ALL) textDrafts.put(TEXT_DRAFT_FILTER, Integer.toString(appFilterSel));
        else textDrafts.remove(TEXT_DRAFT_FILTER);
        if (appSortSel != Vrr.SORT_NAME) textDrafts.put(TEXT_DRAFT_SORT, Integer.toString(appSortSel));
        else textDrafts.remove(TEXT_DRAFT_SORT);
        storeTextDrafts();
    }

    /** v0.4.3: keeps the chosen app filter / sort chips in the same text drafts (app_filter, app_sort). */
    private void rememberAppChoices() {
        if (appFilterSel != Vrr.APP_FILTER_ALL) textDrafts.put(TEXT_DRAFT_FILTER, Integer.toString(appFilterSel));
        else textDrafts.remove(TEXT_DRAFT_FILTER);
        if (appSortSel != Vrr.SORT_NAME) textDrafts.put(TEXT_DRAFT_SORT, Integer.toString(appSortSel));
        else textDrafts.remove(TEXT_DRAFT_SORT);
        storeTextDrafts();
    }

    /**
     * v0.4.3: shows the draft marks — the note line and the reset button while a search text, filter or sort chip
     * differs from the default, and the package-name [초안 지우기] button while that box holds a draft.
     */
    private void updateAppDraftViews() {
        final boolean query = !Vrr.foldSpaces(appQuery == null ? "" : appQuery).isEmpty();
        final boolean active = query || appFilterSel != Vrr.APP_FILTER_ALL || appSortSel != Vrr.SORT_NAME;
        if (smoothAppDraftNote != null) {
            // v0.4.4 audit: clear the text while hidden and set it again when active, so the polite live region has a
            // real text change to announce every time (Ui.say only touches the text when it differs).
            Ui.show(smoothAppDraftNote, active);
            Ui.say(smoothAppDraftNote, active ? Lang.s("s_app_draft_note") : "");
        }
        if (smoothAppSearchClear != null) Ui.show(smoothAppSearchClear, active);
        if (smoothAppPkgClear != null) {
            final boolean draft = smoothAppPkg != null && smoothAppPkg.getText() != null
                    && !Vrr.textDraftClean(smoothAppPkg.getText().toString(), Vrr.TEXT_DRAFT_MAX).isEmpty();
            Ui.show(smoothAppPkgClear, draft);
            if (smoothAppPkgNote != null) {
                Ui.show(smoothAppPkgNote, draft);
                Ui.say(smoothAppPkgNote, draft ? Lang.s("s_app_pkg_draft_note") : "");
            }
        }
    }

    private void storeTextDrafts() {
        if (Link.prefs == null) return;
        final String encoded = Vrr.encodeTextDrafts(textDrafts);
        if (encoded.isEmpty()) Link.prefs.edit().remove(PREF_TEXT_DRAFTS).apply();
        else Link.prefs.edit().putString(PREF_TEXT_DRAFTS, encoded).apply();
    }

    private void loadTextDrafts() {
        textDrafts.clear();
        if (Link.prefs == null) return;
        textDrafts.putAll(Vrr.decodeTextDrafts(Link.prefs.getString(PREF_TEXT_DRAFTS, "")));
    }

    /** v0.4.2: drops the package-name draft (and its box text) once the typed package was really applied. */
    private void clearPkgDraft() {
        textDrafts.remove(TEXT_DRAFT_PKG);
        if (smoothAppPkg != null) smoothAppPkg.setText("");
        storeTextDrafts();
        updateAppDraftViews();
    }

    /** Draws the change badge and the recent history card from the saved snapshots (main thread, no process). */
    private void renderHistory() {
        if (smoothHistBadge == null) return;
        final java.util.List<Vrr.Snapshot> list = ColorOs.historyEntries(this);
        final java.util.List<Vrr.Change> changes = list.size() >= 2
                ? Vrr.historyChanges(list.get(list.size() - 2), list.get(list.size() - 1))
                : java.util.Collections.<Vrr.Change>emptyList();
        Ui.show(smoothHistBadge, !changes.isEmpty());
        if (!changes.isEmpty()) Ui.say(smoothHistBadgeText, historyChangesText(changes));
        final StringBuilder b = new StringBuilder();
        for (int i = list.size() - 1; i >= 0; --i) {
            final Vrr.Snapshot sn = list.get(i);
            if (b.length() > 0) b.append("\n\n");
            b.append(Lang.f("s_hist_entry", ColorOs.time(sn.at),
                    histValue(Vrr.Change.TOUCH, sn.touch), histValue(Vrr.Change.MOUNT, sn.mount),
                    histValue(Vrr.Change.FLOOR, sn.floor), histValue(Vrr.Change.PEAK, sn.peak),
                    histValue(Vrr.Change.MIN, sn.min),
                    sn.active.isEmpty() ? Lang.s("s_unknown") : sn.active + " Hz"));
        }
        Ui.say(smoothHistList, b.toString());
        Ui.show(smoothHistList, b.length() > 0);
        Ui.show(smoothHistEmpty, list.isEmpty());
        Ui.say(smoothHistClear, Lang.f("s_hist_clear", list.size()));
        Ui.show(smoothHistClear, !list.isEmpty());
    }

    /** v0.1.7: clears only the recent state-transition event timeline, after an opaque confirmation with the count. */
    private void confirmClearEvents() {
        final int n = ColorOs.eventEntries(this).size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_events_none"), Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this, Lang.s("s_event_clear_q"), Lang.f("s_event_clear_msg", n), Lang.s("s_event_clear_btn"), () -> {
            final int removed = ColorOs.clearEvents(getApplicationContext());
            Toast.makeText(this, Lang.f("s_event_clear_ok", removed), Toast.LENGTH_LONG).show();
            refresh();
        }, Lang.s("s_cancel"));
    }

    /** v0.4.6: clears only the update check history (check_history), after an opaque confirmation that states the count. */
    private void confirmClearUpdateHistory() {
        final int n = Update.checkHistory().size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_update_hist_none"), Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this, Lang.s("s_upd_hist_clear_q"), Lang.f("s_upd_hist_clear_msg", n), Lang.s("s_hist_clear_btn"), () -> {
            final int removed = Update.clearCheckHistory(getApplicationContext());
            // v0.5.1: clearing the history resets the chosen filter to 전체 (clearCheckHistory also drops the key).
            updFilterSel = UpdateHistory.FILTER_ALL;
            updCatChipKey = "";
            Update.saveHistoryFilter(updFilterSel);
            if (smoothUpdFilter != null) smoothUpdFilter.check(UPD_FILTER + updFilterSel);
            Toast.makeText(this, Lang.f("s_upd_hist_clear_ok", removed), Toast.LENGTH_LONG).show();
            refresh();
            // v0.6.1 (PayCal v0.6.6 parity): right after clearing, offer a one-time [되돌리기] dialog.
            showClearUndoDialog(false, removed);
        }, Lang.s("s_cancel"));
    }

    /**
     * v0.6.1 (PayCal v0.6.6 parity): the one-time undo dialog right after a history was cleared — [되돌리기] restores
     * the cleared records exactly once; closing it discards the stash on the next clear only.
     */
    private void showClearUndoDialog(boolean downloads, int count) {
        final String body = UpdateHistory.clearUndoBody(count, downloads);
        if (body.isEmpty()) return;
        // v0.6.4 (PayCal v0.6.9 · PadCTS v1.3.24 · PadGuard v0.3.14 parity): the dismissal hook is armed before the
        // dialog shows and the kind is remembered right after, so a recreated screen (rotation · theme · process
        // death) shows the same [되돌리기] confirmation again while the cleared stash is still valid.
        dialogDismissHook = () -> undoDialogKind = "";
        final Dialog d = Ui.dialog(this, UpdateHistory.clearUndoTitle(downloads), body, Lang.s("s_undo_btn"),
                downloads ? this::undoClearDownloadHistory : this::undoClearUpdateHistory, Lang.s("s_close"));
        undoDialogKind = downloads ? "download" : "check";
        if (d != null) {
            d.setOnDismissListener(v -> {
                final Runnable onDismissed = dialogDismissHook;
                dialogDismissHook = null;
                if (onDismissed != null) onDismissed.run();
            });
        }
    }

    /**
     * v0.6.4 (PayCal v0.6.9 · PadCTS v1.3.24 parity): after a recreated screen was built, re-show the [되돌리기]
     * confirmation that was open. Each side's stash is checked under its history lock through canUndo — a record
     * written in the meantime or a cleared stash means no dialog is shown.
     */
    private void restoreUndoDialogAfterRecreate() {
        final String kind = undoDialogKind;
        undoDialogKind = "";
        if ("check".equals(kind)) {
            final int count = Update.undoableCheckHistoryCount(this);
            if (count > 0) showClearUndoDialog(false, count);
        } else if ("download".equals(kind)) {
            final int count = Update.undoableDownloadHistoryCount(this);
            if (count > 0) showClearUndoDialog(true, count);
        }
    }

    /** v0.6.1: restores the check history cleared a moment ago (once) with an honest toast. */
    private void undoClearUpdateHistory() {
        final boolean restored = Update.undoClearCheckHistory(getApplicationContext());
        final int n = restored ? Update.checkHistory().size() : 0;
        Toast.makeText(this, UpdateHistory.undoDoneToast(n, false), Toast.LENGTH_LONG).show();
        refresh();
    }

    /** v0.6.1: restores the download history cleared a moment ago (once) with an honest toast. */
    private void undoClearDownloadHistory() {
        final boolean restored = Update.undoClearDownloadHistory(getApplicationContext());
        final int n = restored ? Update.downloadHistory().size() : 0;
        Toast.makeText(this, UpdateHistory.undoDoneToast(n, true), Toast.LENGTH_LONG).show();
        refresh();
    }

    /** v0.5.2: clears only the recent download history and its saved filter, after an opaque confirmation with the count. */
    private void confirmClearDownloadHistory() {
        final int n = Update.downloadHistory().size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_dl_hist_none"), Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this, Lang.s("s_dl_hist_clear_q"), Lang.f("s_dl_hist_clear_msg", n), Lang.s("s_hist_clear_btn"), () -> {
            final int removed = Update.clearDownloadHistory(getApplicationContext());
            dlFilterSel = UpdateHistory.FILTER_ALL;
            dlCatChipKey = "";
            Update.saveDownloadFilter(dlFilterSel);
            if (smoothDlFilter != null) smoothDlFilter.check(DL_FILTER + dlFilterSel);
            Toast.makeText(this, Lang.f("s_dl_hist_clear_ok", removed), Toast.LENGTH_LONG).show();
            refresh();
            // v0.6.1 (PayCal v0.6.6 parity): right after clearing, offer a one-time [되돌리기] dialog.
            showClearUndoDialog(true, removed);
        }, Lang.s("s_cancel"));
    }

    /** v0.0.9: clears only the saved Doctor snapshots, after an opaque confirmation that states the count. */
    private void confirmClearHistory() {
        final int n = ColorOs.historyEntries(this).size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_hist_empty"), Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this, Lang.s("s_hist_clear_q"), Lang.f("s_hist_clear_msg", n), Lang.s("s_hist_clear_btn"), () -> {
            final int removed = ColorOs.clearHistory(getApplicationContext());
            Toast.makeText(this, Lang.f("s_hist_clear_ok", removed), Toast.LENGTH_LONG).show();
            refresh();
        }, Lang.s("s_cancel"));
    }

    // v0.1.0: the Doctor text helpers live in Vrr so the card, the unified report and VrrTest share one wording.
    private static String docFirstText(Vrr.Doctor d) {
        return Vrr.docFirstText(d);
    }

    private static String docStateText(int state) {
        return Vrr.docStateText(state);
    }

    private static String docUnset(String v) {
        return Vrr.docUnset(v);
    }

    private static String docKeysSummary(Vrr.Doctor d) {
        return Vrr.docKeysSummary(d);
    }

    /** The evidence text under one Doctor row, built from what was really read. */
    private static String docDetailText(int row, Vrr.Doctor d) {
        return Vrr.docDetailText(d, row, ColorOs.timestatsNote);
    }

    /** Draws the Doctor card from ColorOs.doctor (main thread). */
    private void renderDoctor() {
        if (smoothDocFirst == null || smoothDocEmpty == null || docRow[0] == null) return;  // v0.1.2: not built yet
        // v0.2.4: the protected-window line follows the Android version (single line, six languages).
        if (smoothDocGuard != null) Ui.say(smoothDocGuard, Lang.s(Build.VERSION.SDK_INT < 34 ? "s_guard_limit" : "s_guard_support"));
        final Vrr.Doctor d = ColorOs.doctor;
        if (d == null) return;
        final long lastCheck = ColorOs.lastCheckAt(this);
        final boolean stale = Vrr.checkStale(lastCheck, System.currentTimeMillis());
        Ui.say(smoothDocLast, (lastCheck <= 0 ? Lang.s("s_doc_last_never") : Lang.f("s_doc_last_check", ColorOs.time(lastCheck)))
                + (stale ? " · " + Lang.s("s_doc_recheck") : ""));
        Ui.say(smoothDocFirst, Lang.f("s_doc_first", docFirstText(d)));
        // v0.1.2: one shared count for the summary badges, the filter chip labels and the report.
        final int[] n = Vrr.docCounts(d);
        final String[] badgeText = {Lang.f("s_doc_badge_ok", n[0]), Lang.f("s_doc_badge_warn", n[1]), Lang.f("s_doc_badge_unk", n[2])};
        for (int i = 0; i < docBadge.length; ++i) {
            final TextView b = docBadge[i];
            if (b == null) continue;
            Ui.say(b, badgeText[i]);
            Ui.badgeStyle(b, i == 1 && n[1] > 0);  // the warning badge turns solid only while something needs action
            final String cd = badgeText[i] + ". " + Lang.s(i == 1 ? "s_doc_badge_hint_warn" : "s_doc_badge_hint_all");
            if (!cd.contentEquals(String.valueOf(b.getContentDescription()))) b.setContentDescription(cd);
        }
        if (smoothDocFilter != null && smoothDocFilter.getChildCount() >= 2) {
            Ui.say((TextView) smoothDocFilter.getChildAt(0), Lang.f("s_doc_all_n", n[0] + n[1] + n[2]));
            Ui.say((TextView) smoothDocFilter.getChildAt(1), Lang.f("s_doc_action_n", n[1]));
        }
        int visible = 0;
        for (int i = 0; i < Vrr.DOC_ROWS; ++i) {
            final boolean show = Vrr.docRowMatches(docFilterSel, d.state[i]);
            Ui.show(docRow[i], show);
            if (!show) continue;
            ++visible;
            final String mark = d.state[i] == Vrr.DOC_OK ? "\u2713" : d.state[i] == Vrr.DOC_WARN ? "!" : "?";
            Ui.say(docTitle[i], mark + "  " + Lang.s("s_doc_r" + (i + 1)) + " · " + docStateText(d.state[i]));
            Ui.say(docDetail[i], docDetailText(i, d));
            // v0.1.1: the whole row is one tappable item; say what tapping opens and what was read.
            // v0.1.2: only when it changed, so the once-a-second refresh does not make TalkBack start over.
            final String rowCd = Lang.s("s_doc_r" + (i + 1)) + " · " + docStateText(d.state[i]) + ". "
                    + docDetailText(i, d) + ". " + Lang.s("s_doc_tap_hint");
            if (!rowCd.contentEquals(String.valueOf(docRow[i].getContentDescription()))) docRow[i].setContentDescription(rowCd);
        }
        Ui.show(smoothDocEmpty, docFilterSel == 1 && visible == 0);
    }

    /** v0.1.0: gathers the cached reads for the one-tap unified 120Hz status report (main thread, no process). */
    private Vrr.StatusIn reportInputs() {
        final Vrr.StatusIn in = new Vrr.StatusIn();
        in.version = Update.VERSION;
        in.sdk = Build.VERSION.SDK_INT;  // v0.2.4: protected-window support line in the unified report
        in.engine = Packs.number();
        in.engineBuiltin = Packs.builtinNumber();
        // v0.3.1: engine.dll missing / damaged / rollback failed and the last engine problem go into the report.
        // v0.3.4: one atomic snapshot of the (kind, detail) pair.
        final Packs.State engState = Packs.stateSnapshot();
        in.engineState = engState.kind;
        in.engineDetail = engState.detail;
        final String uploadNow = Packs.uploadProblem;
        in.engineProblem = Packs.problem.isEmpty() ? uploadNow : uploadNow.isEmpty() ? Packs.problem : Packs.problem + " · " + uploadNow;
        // v0.3.3: the last automatic engine recovery (Packs.recovered) goes into the unified report too.
        in.engineRecovered = Packs.recovered;
        in.doctor = ColorOs.doctor;
        in.lastCheckAt = ColorOs.lastCheckAt(this);
        in.updateCheckLine = UpdateHistory.lastSummary(Update.lastCheckAt(), Update.lastCheckOk(), Update.lastCheckError());  // v0.4.6
        in.installResultLine = Update.installResultLine();  // v0.4.8: the last PackageInstaller result stays in the report after [기록 비우기]
        in.downloadResultLine = Update.downloadResultLine();  // v0.4.9: the last download result (classified reason) in the report too
        in.downloadHistoryLine = Update.downloadHistoryReportBlock();  // v0.5.1: recent download history (last 3) + 403/429 trend in the report
        final java.util.List<UpdateHistory.Record> repChecks = Update.checkHistory();
        in.checkHistoryLine = UpdateHistory.reportBlock(repChecks, UpdateHistory.effectiveFilter(repChecks, updFilterSel));  // v0.5.1 · v0.6.3: the filter really in effect
        in.history = ColorOs.historyEntries(this);
        in.now = System.currentTimeMillis();
        // v0.6.6 (NextStop v0.1.43 parity): the waiting APK's own info · pre-install compatibility notice · storage
        // cleanup line join the unified report. The card's ScanCache keeps this scan throttled; without a waiting APK
        // the info and notice lines stay empty and the storage line appears only while leftovers exist.
        final File diagDir = new File(getCacheDir(), "updates");
        final String diagPendingName = Update.pendingApkName(this);
        if (!diagPendingName.isEmpty()) {
            final Update.PendingMeta diagMeta = Update.pendingApkMeta(this, Update.pendingApkVersion(this));
            in.pendingApkInfo = diagMeta == null ? "" : UpdateHistory.pendingMetaInfoLine(diagMeta.versionCode, diagMeta.minSdk);
            in.pendingCompat = diagMeta == null ? "" : UpdateHistory.pendingCompatNotice(diagMeta.minSdk,
                    diagMeta.versionCode, Build.VERSION.SDK_INT, Update.installedVersionCode(this));
            // v1.0.0 (v0.6.7 후보 2): the blocking InstallCheck reason (signer · downgrade · package) joins the report.
            in.pendingBlock = UpdateHistory.pendingBlockReportLine(Update.installBlockedReason(this, Update.pendingApkVersion(this)));
            final java.util.List<UpdateStorage.Leftover> diagStale = storageScanCache.scan(diagDir, diagPendingName, in.now);
            in.updateStorage = UpdateStorage.spaceLine(true, Update.pendingApkSize(this), diagStale.size(),
                    UpdateStorage.totalBytes(diagStale));
        } else {
            final java.util.List<UpdateStorage.Leftover> diagStale = storageScanCache.scan(diagDir, "", in.now);
            in.updateStorage = UpdateStorage.spaceLine(false, 0L, diagStale.size(),
                    UpdateStorage.totalBytes(diagStale));
        }
        // v1.0.0 (v0.6.7 후보 3): a scan cut at MAX_SCAN_FILES adds the honest cap note to the same report line.
        if (storageScanCache.lastTruncated()) in.updateStorage = UpdateStorage.withTruncatedNote(in.updateStorage);
        // v1.0.0: the last diagnostics read found no oplus VRR service in this ROM (global build or non-ColorOS).
        in.romUnsupported = ColorOs.vrrServiceMissing();
        in.voteOn = ColorOs.voteOn(this);
        final Vrr.ActiveMode am = ColorOs.activeMode;
        in.activeText = am != null && am.parsed ? am.text() : "";
        in.activeHz = am != null && am.parsed ? am.hz : -1f;
        in.maxHz = ColorOs.maxHz;
        final Vrr.Timestats ts = ColorOs.timestats;
        in.timestatsParsed = ts != null && ts.parsed;
        in.fps = ts != null ? ts.displayRate : -1f;
        in.fpsNote = ColorOs.timestatsNote == null ? "" : ColorOs.timestatsNote;
        final Bundle bs = Link.alive() ? Link.statusCached(null) : null;  // v0.2.9 audit: never read the last bundle of a broker that is gone
        if (bs != null && bs.containsKey("backoffStage")) {
            in.backoffKnown = true;
            in.backoffStage = bs.getInt("backoffStage", 0);
            in.backoffUntil = bs.getLong("backoffUntil", 0);
            final int rev = bs.getInt("revotes", 0);
            final long last = bs.getLong("lastRevoteAt", 0);
            final float after = bs.getFloat("lastRevoteHz", -1f);
            final StringBuilder rn = new StringBuilder(Lang.f("s_revote_stats", rev, last > 0 ? ColorOs.time(last) : Lang.s("s_unknown")));
            if (after > 0f && after <= 1000f) rn.append(" · ").append(Lang.f("s_revote_after", Math.round(after)));
            in.revotesNote = rn.toString();
        }
        in.device = ColorOs.deviceEnv();
        final Vrr.GpuInfo gpu = ColorOs.gpuSnapshot();  // v0.2.5: GPU / renderer + upstream verified-range comparison
        in.gpu = gpu.display;
        in.gpuScope = gpu.scope;
        in.batteryTempC = ColorOs.readBatteryTempC(this);
        in.batterySource = ColorOs.batterySource;  // v0.1.5
        in.batteryStaleKind = ColorOs.batteryStaleKind;  // v0.2.9: the expiry reason shown next to 미확인
        in.batteryStaleAgeMs = ColorOs.batteryStaleAgeMs;
        // v0.1.4: the thermal auto-pause toggle and its current state (broker hysteresis, or the threshold).
        in.thermalPause = Link.prefs.getBoolean("thermalPause", false);
        in.thermalPaused = ColorOs.thermalPausedNow(this, in.thermalPause, in.batteryTempC);
        in.events = ColorOs.eventEntries(this);  // v0.1.6: recent state-transition event timeline
        in.setLog = ColorOs.settingLog(this);  // v0.4.1: recent settings applies in the unified report (newest 5)
        in.reads = ColorOs.settingReadCounts();  // v0.4.2: where the settings reads came from (app / adb-shell fallback)
        return in;
    }

    /** The text [120Hz 상태 보고서 복사] puts on the clipboard (masked by the caller). */
    private String statusReport() {
        return Vrr.stateReport(reportInputs());
    }

    /** v0.5.1: sends the masked 120Hz status report to another app (ACTION_SEND text/plain; no new permission).
     *  v0.5.2: the same versioned subject/header policy and no-share-app notice as the update diagnostics share. */
    private void shareReport() {
        final String rep = Vrr.mask(statusReport());
        shareText(UpdateHistory.reportShareSubject(Update.VERSION),
                UpdateHistory.reportShareBody(Update.VERSION, rep), Lang.s("s_report_share"));
    }

    /**
     * v0.5.0: the one share path for the masked reports — ACTION_SEND text/plain (no new permission). An empty or
     * blank text never opens a chooser nor reports a copy success; no share target keeps the text on the clipboard.
     */
    private void shareText(String subject, String text, String chooserTitle) {
        if (text == null || text.trim().isEmpty()) {
            Toast.makeText(this, Lang.s("s_copy_empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        final Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, chooserTitle));
        } catch (ActivityNotFoundException | SecurityException e) {
            copy(Lang.s("s_share_none_copied"), text);  // v0.5.1: exact no-share-app notice (no share target)
        }
    }

    /** v0.5.0: the masked unified diagnostic report (check records, download result, install result, device state); "" when empty. */
    private String updateDiagnostics() {
        final String rep = Vrr.mask(statusReport());
        return rep == null ? "" : rep.trim();
    }

    /** v0.5.0: [진단 복사] on the update card — copies the masked unified diagnostic report (never a fake success on empty). */
    private void copyUpdateDiagnostics() {
        final String rep = updateDiagnostics();
        if (rep.isEmpty()) {
            Toast.makeText(this, Lang.s("s_copy_empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        copy(Lang.s("s_upd_diag_copied"), rep);
    }

    /**
     * v0.5.0: [진단 공유] on the update card — shares the same masked report through ACTION_SEND (no new permission).
     * v0.5.1: subject "SmoothOS v0.5.1 진단" and a body header (version · chosen filter · summary) are added by
     * UpdateHistory.diagShareSubject / diagShareBody; an empty report still never opens the share sheet.
     */
    private void shareUpdateDiagnostics() {
        final String report = updateDiagnostics();
        final java.util.List<UpdateHistory.Record> shareChecks = Update.checkHistory();
        final java.util.List<UpdateHistory.DownloadRecord> shareDownloads = Update.downloadHistory();
        // v0.6.2 (PayCal v0.6.7 audit parity): the header states the filter really in effect (effectiveFilter), so a
        // failure class whose records rotated out reads 전체 instead of an orphaned class the card no longer shows.
        final int checkEff = UpdateHistory.effectiveFilter(shareChecks, updFilterSel);
        final int dlEff = UpdateHistory.downloadEffectiveFilter(shareDownloads, dlFilterSel);
        shareText(UpdateHistory.diagShareSubject(Update.VERSION),
                UpdateHistory.diagShareBody(Update.VERSION, report, checkEff, shareChecks, dlEff, shareDownloads),
                Lang.s("s_upd_diag_share"));
    }

    /** v0.5.0: refreshes the three filter chip labels/counts and their TalkBack selected state (only when changed). */
    private void updateUpdFilterChips(int[] counts) {
        if (smoothUpdFilter == null || smoothUpdFilter.getChildCount() < 3 || counts == null || counts.length < 3) return;
        for (int i = 0; i < 3; ++i) {
            final android.view.View v = smoothUpdFilter.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            final TextView chip = (TextView) v;
            final String label = UpdateHistory.filterLabel(i, counts[i]);
            Ui.say(chip, label);
            final String cd = UpdateHistory.filterDescription(i, label, updFilterSel == i);
            if (!cd.contentEquals(String.valueOf(chip.getContentDescription()))) chip.setContentDescription(cd);
        }
    }

    /** v0.5.2: refreshes the three download-filter chip labels/counts and their TalkBack state (only when changed). */
    private void updateDlFilterChips(int[] counts) {
        if (smoothDlFilter == null || smoothDlFilter.getChildCount() < 3 || counts == null || counts.length < 3) return;
        for (int i = 0; i < 3; ++i) {
            final android.view.View v = smoothDlFilter.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            final TextView chip = (TextView) v;
            final String label = UpdateHistory.filterLabel(i, counts[i]);
            Ui.say(chip, label);
            final String cd = Lang.s("s_dl_filter_a11y") + ", " + UpdateHistory.filterDescription(i, label, dlFilterSel == i);
            if (!cd.contentEquals(String.valueOf(chip.getContentDescription()))) chip.setContentDescription(cd);
        }
    }

    /**
     * v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): draws the download-history failure-class filter chips
     * (HTTP 403 · 시간 초과 · 체크섬 · 체크섬 파일 손상 · 저장 공간 부족) with count badges under the 전체/성공/실패
     * row — only classes with a matching record plus the selected one, two chips per row, 48 dp targets. Rebuilt
     * only when the visible set, counts, selection or language changes; hidden with no history or while the record
     * area is compressed.
     */
    private void renderDlCategoryChips(java.util.List<UpdateHistory.DownloadRecord> records) {
        if (smoothDlCatFilters == null) return;
        final java.util.List<Integer> cats = new java.util.ArrayList<>();
        if (records != null) {
            for (int f : UpdateHistory.visibleFilters(records, dlFilterSel)) {
                if (f > UpdateHistory.FILTER_FAIL) cats.add(f);
            }
        }
        final StringBuilder sig = new StringBuilder(recordsCompressedNow ? "c|" : "e|")
                .append(Lang.resolved()).append('|').append(dlFilterSel);
        for (int f : cats) sig.append(',').append(f).append(':').append(UpdateHistory.downloadFilterCount(records, f));
        if (sig.toString().equals(dlCatChipKey)) return;
        dlCatChipKey = sig.toString();
        smoothDlCatFilters.removeAllViews();
        dlCatChipFilter.clear();
        if (recordsCompressedNow || cats.isEmpty()) {
            Ui.show(smoothDlCatFilters, false);
            return;
        }
        Ui.show(smoothDlCatFilters, true);
        dlCatBuilding = true;
        for (int row = 0; row * 2 < cats.size(); ++row) {
            final int first = cats.get(row * 2);
            final int second = row * 2 + 1 < cats.size() ? cats.get(row * 2 + 1) : -1;
            final int base = DL_CAT + row * 10;
            final String l1 = UpdateHistory.downloadFilterLabel(first, UpdateHistory.downloadFilterCount(records, first));
            final String l2 = second >= 0
                    ? UpdateHistory.downloadFilterLabel(second, UpdateHistory.downloadFilterCount(records, second)) : null;
            final RadioGroup g = l2 == null ? Ui.choice(this, smoothDlCatFilters, base, 13f, l1)
                    : Ui.choice(this, smoothDlCatFilters, base, 13f, l1, l2);
            dlCatChipFilter.put(base, first);
            if (second >= 0) dlCatChipFilter.put(base + 1, second);
            for (int k = 0; k < g.getChildCount(); ++k) {
                final android.view.View v = g.getChildAt(k);
                if (!(v instanceof TextView)) continue;
                final int f = k == 0 ? first : second;
                if (f < 0) continue;
                final String label = k == 0 ? l1 : l2;
                v.setContentDescription(Lang.s("s_dl_filter_a11y") + ", "
                        + UpdateHistory.filterDescription(f, label, dlFilterSel == f));
                // v0.6.3: tap a class chip to pick it; tap the selected class chip again to clear back to 전체.
                v.setOnClickListener(w -> {
                    if (dlCatBuilding) return;
                    applyDownloadFilterToggle(f);
                });
            }
            if (first == dlFilterSel) g.check(base);
            else if (second >= 0 && second == dlFilterSel) g.check(base + 1);
        }
        dlCatBuilding = false;
    }

    /**
     * v0.6.3: the download failure-class chip tap — picks that class, or clears back to 전체 when the already
     * selected class chip is tapped again (simpler deselect). The basic chip row follows and the card redraws.
     */
    private void applyDownloadFilterToggle(int filter) {
        final int f = UpdateHistory.normalizeDownloadFilter(filter);
        final boolean cleared = f == dlFilterSel;
        dlFilterSel = cleared ? UpdateHistory.FILTER_ALL : f;
        Update.saveDownloadFilter(dlFilterSel);
        if (smoothDlFilter != null) {
            smoothDlFilter.clearCheck();
            if (dlFilterSel <= UpdateHistory.FILTER_FAIL) smoothDlFilter.check(DL_FILTER + dlFilterSel);
        }
        refreshSmooth();
        // v0.6.4: clearing a class chip hands TalkBack focus back to the 전체 chip of the basic row; picking one
        // focuses the freshly rebuilt class chip.
        if (cleared) focusBasicChip(smoothDlFilter, DL_FILTER + UpdateHistory.FILTER_ALL);
        else focusCategoryChip(dlCatChipFilter, smoothDlCatFilters, dlFilterSel);
    }

    /**
     * v0.6.1 (PayCal v0.6.6 parity): draws the check-history failure-class filter chips (HTTP 403 · HTTP 5xx ·
     * timeout · offline · other failure) with count badges under the 전체/성공/실패 row — only classes with a
     * matching record plus the selected one, two chips per row, 48 dp targets. Rebuilt only when the visible set,
     * counts, selection or language changes; hidden with no history or while the record area is compressed.
     */
    private void renderUpdCategoryChips(java.util.List<UpdateHistory.Record> records) {
        if (smoothUpdCatFilters == null) return;
        final java.util.List<Integer> cats = new java.util.ArrayList<>();
        if (records != null) {
            for (int f : UpdateHistory.visibleCheckFilters(records, updFilterSel)) {
                if (f > UpdateHistory.FILTER_FAIL) cats.add(f);
            }
        }
        final StringBuilder sig = new StringBuilder(recordsCompressedNow ? "c|" : "e|")
                .append(Lang.resolved()).append('|').append(updFilterSel);
        for (int f : cats) sig.append(',').append(f).append(':').append(UpdateHistory.checkFilterCount(records, f));
        if (sig.toString().equals(updCatChipKey)) return;
        updCatChipKey = sig.toString();
        smoothUpdCatFilters.removeAllViews();
        updCatChipFilter.clear();
        if (recordsCompressedNow || cats.isEmpty()) {
            Ui.show(smoothUpdCatFilters, false);
            return;
        }
        Ui.show(smoothUpdCatFilters, true);
        updCatBuilding = true;
        for (int row = 0; row * 2 < cats.size(); ++row) {
            final int first = cats.get(row * 2);
            final int second = row * 2 + 1 < cats.size() ? cats.get(row * 2 + 1) : -1;
            final int base = UPD_CAT + row * 10;
            final String l1 = UpdateHistory.checkFilterLabel(first, UpdateHistory.checkFilterCount(records, first));
            final String l2 = second >= 0
                    ? UpdateHistory.checkFilterLabel(second, UpdateHistory.checkFilterCount(records, second)) : null;
            final RadioGroup g = l2 == null ? Ui.choice(this, smoothUpdCatFilters, base, 13f, l1)
                    : Ui.choice(this, smoothUpdCatFilters, base, 13f, l1, l2);
            updCatChipFilter.put(base, first);
            if (second >= 0) updCatChipFilter.put(base + 1, second);
            for (int k = 0; k < g.getChildCount(); ++k) {
                final android.view.View v = g.getChildAt(k);
                if (!(v instanceof TextView)) continue;
                final int f = k == 0 ? first : second;
                if (f < 0) continue;
                final String label = k == 0 ? l1 : l2;
                v.setContentDescription(UpdateHistory.filterDescription(f, label, updFilterSel == f));
                // v0.6.3: tap a class chip to pick it; tap the selected class chip again to clear back to 전체.
                v.setOnClickListener(w -> {
                    if (updCatBuilding) return;
                    applyCheckFilterToggle(f);
                });
            }
            if (first == updFilterSel) g.check(base);
            else if (second >= 0 && second == updFilterSel) g.check(base + 1);
        }
        updCatBuilding = false;
    }

    /**
     * v0.6.3: the check failure-class chip tap — picks that class, or clears back to 전체 when the already selected
     * class chip is tapped again (simpler deselect). The basic chip row follows and the card redraws.
     */
    private void applyCheckFilterToggle(int filter) {
        final int f = UpdateHistory.normalizeCheckFilter(filter);
        final boolean cleared = f == updFilterSel;
        updFilterSel = cleared ? UpdateHistory.FILTER_ALL : f;
        Update.saveHistoryFilter(updFilterSel);
        if (smoothUpdFilter != null) {
            smoothUpdFilter.clearCheck();
            if (updFilterSel <= UpdateHistory.FILTER_FAIL) smoothUpdFilter.check(UPD_FILTER + updFilterSel);
        }
        refreshSmooth();
        // v0.6.4: clearing a class chip hands TalkBack focus back to the 전체 chip of the basic row.
        if (cleared) focusBasicChip(smoothUpdFilter, UPD_FILTER + UpdateHistory.FILTER_ALL);
        else focusCategoryChip(updCatChipFilter, smoothUpdCatFilters, updFilterSel);
    }

    /**
     * v0.5.6: the download progress line of the update card and the home card. With a known Content-Length the
     * percent text is used as before; without one (chunked) the real received size is shown in decimal KB/MB
     * ("1.2 MB 받는 중 (시도 1)") instead of a fake 0%. 100% is always shown as 100% (the download finished).
     * v0.5.7: a known total also carries the decimal received / total sizes — "받는 중 45% · 621 KB / 1.1 MB"
     * (s_update_downloading_sized); the chunked line and the 100% line keep their v0.5.6 wording.
     */
    private static String progressText(Update.Snapshot snap) {
        if (snap == null) snap = Update.snapshot();
        if (snap.total > 0L) {
            // v0.6.1 (PayCal v0.6.6 parity): remaining time from the recent 4 s window (EtaWindow) — the try's
            // current elapsed time is passed in so a stall raises the estimate; reset on every retry.
            final String eta = snap.percent < 100 ? Update.etaText(snap.total) : "";
            if (!eta.isEmpty()) {
                return Lang.f("s_update_downloading_sized", Math.max(0, Math.min(100, snap.percent)),
                        UpdateFeed.progressSize(Math.max(0L, snap.bytes)), UpdateFeed.progressSize(snap.total)) + " \u00b7 " + eta;
            }
            return Lang.f("s_update_downloading_sized", Math.max(0, Math.min(100, snap.percent)),
                    UpdateFeed.progressSize(Math.max(0L, snap.bytes)), UpdateFeed.progressSize(snap.total));
        }
        if (snap.percent < 100) {
            return Lang.f("s_update_downloading_bytes", UpdateFeed.progressSize(Math.max(0L, snap.bytes)), Math.max(1, snap.attempt));
        }
        return Lang.f("s_update_downloading", Math.max(0, snap.percent), Math.max(1, snap.attempt));
    }

    /**
     * v0.5.7: the waiting update APK as { file name, decimal byte size as text, full 64-hex SHA-256 }; all empty
     * ("0" for the size) when no verified APK waits in cache/updates.
     */
    private String[] pendingApkInfo() {
        final String v = Update.pendingApkVersion(this);
        if (v.isEmpty()) return new String[]{"", "0", ""};
        return new String[]{Update.pendingApkName(this), Long.toString(Update.pendingApkSize(this)), Update.pendingApkSha(this, v)};
    }

    /** v0.5.7: the byte-size text of {@link #pendingApkInfo()} as a long (0 when unreadable). */
    private static long parsePendingSize(String s) {
        try {
            return Math.max(0L, Long.parseLong(s));
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    /**
     * v0.5.5 (PadCTS v1.3.15 parity): one download progress line of a polite live region. The visible text follows
     * every percent step, but the view's contentDescription — the text TalkBack reads when a live region changes —
     * is replaced only when the announcement bucket (10% with a known size, 1 MB without one) changes or `force` is
     * true (a new retry notice / canceling sentence). Returns the bucket to remember as the last announced one.
     */
    private static int announceProgress(TextView v, String text, int bucket, boolean force, int last) {
        if (v == null) return last;
        if (!text.contentEquals(v.getText())) v.setText(text);
        if (force || bucket != last) {
            if (!text.contentEquals(String.valueOf(v.getContentDescription()))) v.setContentDescription(text);
            return bucket;
        }
        return last;
    }

    /**
     * v0.5.3: draws the update card's recent download history as rows under the filter chips — a title, successful
     * lines as captions, failed lines as 48 dp tappable rows that open the failure detail dialog, then the rate-limit
     * trend and the success-rate/average line. Rebuilt only when the records, the filter or the language change (the
     * once-a-second refresh must not reset TalkBack focus).
     */
    private void renderDownloadRows(java.util.List<UpdateHistory.DownloadRecord> records) {
        if (smoothDlRows == null) return;
        // v0.5.7: the waiting APK (name · decimal size · SHA-256 prefix) joins the signature and the success rows.
        // v0.5.9: the waiting APK's signing-key fingerprint and match state join the success detail and the key.
        final String[] pend = pendingApkInfo();
        final boolean hasPending = !pend[0].isEmpty();
        final long pendSize = parsePendingSize(pend[1]);
        final String pendSha = pend[2];
        final Update.PendingSigner pendSigner = hasPending
                ? Update.pendingApkSignerInfo(this, Update.pendingApkVersion(this))
                : new Update.PendingSigner("", UpdateHistory.SIGNER_NONE);
        final String key = (recordsCompressedNow ? "c|" : "e|") + (dlListExpandedNow ? "x|" : "f|") + dlRowsSignature(records, dlFilterSel,
                hasPending ? pend[0] + "," + pend[1] + "," + pend[2] + "," + pendSigner.fingerprint + "," + pendSigner.state : "");
        if (key.equals(dlRowsKey)) return;
        dlRowsKey = key;
        smoothDlRows.removeAllViews();
        if (recordsCompressedNow || records == null || records.isEmpty()) {  // v0.5.8: hidden while the record area is compressed
            Ui.show(smoothDlRows, false);
            return;
        }
        Ui.show(smoothDlRows, true);
        final String title = UpdateHistory.downloadRowsTitle(records, dlFilterSel);
        if (!title.isEmpty()) {
            final TextView t = Ui.text(this, title, 14, Ui.TEXT);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            smoothDlRows.addView(t);
            Ui.gap(t, 4);
        }
        final java.util.List<UpdateHistory.DownloadRecord> shown = UpdateHistory.downloadShown(records, dlFilterSel);
        // v0.6.2: a collapsed long list draws only its newest five rows; the stats and counts lines below stay.
        for (final UpdateHistory.DownloadRecord r : UpdateHistory.visibleDownloadRecords(shown, dlListExpandedNow)) {
            final String line = UpdateHistory.downloadRowText(r);
            if (line.isEmpty()) continue;
            if (r.ok) {
                if (hasPending) {
                    // v0.5.7: while the verified APK still waits on disk a success row opens its detail with [파일 지우기].
                    // v0.5.9: the detail and long-press copy also name the waiting APK's signing key.
                    final String sMsg = UpdateHistory.downloadSuccessDetailMessage(r, pend[0], pendSize, pendSha,
                            pendSigner.fingerprint, pendSigner.state, pendingMetaLineNow());
                    Ui.detailRow(this, smoothDlRows, line, UpdateHistory.downloadRowA11y(r, true), () -> showDownloadDetail(r),
                            () -> copy(Lang.s("s_dl_success_copied"), sMsg));
                } else {
                    final TextView t = Ui.text(this, line, 14, Ui.DIM);
                    smoothDlRows.addView(t);
                    Ui.gap(t, 4);
                }
            } else {
                // v0.5.9 audit: the long-press copy carries the same waiting-file block the dialog shows.
                final String fMsg = hasPending
                        ? UpdateHistory.downloadDetailMessage(r, pend[0], pendSize, pendSha) : UpdateHistory.downloadDetailMessage(r);
                Ui.detailRow(this, smoothDlRows, line, UpdateHistory.downloadRowA11y(r), () -> showDownloadDetail(r),
                        () -> copy(Lang.s("s_dl_detail_copied"), fMsg));
            }
        }
        final String trend = UpdateHistory.rateLimitTrend(records);
        if (!trend.isEmpty()) {
            final TextView t = Ui.text(this, trend, 14, Ui.DIM);
            smoothDlRows.addView(t);
            Ui.gap(t, 4);
        }
        // v0.5.9: with a failure-class filter chosen the statistics and counts describe the filtered records.
        final java.util.List<UpdateHistory.DownloadRecord> statsBase = UpdateHistory.isCategoryFilter(dlFilterSel) ? shown : records;
        final String stats = UpdateHistory.downloadStatsLine(statsBase);
        if (!stats.isEmpty()) {
            final TextView t = Ui.text(this, stats, 14, Ui.DIM);
            smoothDlRows.addView(t);
            Ui.gap(t, 4);
        }
        // v0.5.8 (PadCTS v1.3.18 parity): per-outcome counts line — 성공 1 · 취소 1 · 실패 1 · <reason> ×N.
        final String counts = UpdateHistory.downloadCountsLine(statsBase);
        if (!counts.isEmpty()) {
            final TextView t = Ui.text(this, counts, 14, Ui.DIM);
            smoothDlRows.addView(t);
            Ui.gap(t, 4);
        }
    }

    /** v0.5.3: what the download rows currently show (filter + each record's fields) so unchanged refreshes skip a rebuild.
     *  v0.5.7: the waiting APK state joins the signature so deleting the file turns success rows back into plain lines. */
    private static String dlRowsSignature(java.util.List<UpdateHistory.DownloadRecord> records, int filter, String pending) {
        final StringBuilder b = new StringBuilder().append(filter).append('/').append(Lang.resolved()).append('/').append(pending);
        if (records != null) {
            for (UpdateHistory.DownloadRecord r : records) {
                if (r == null) continue;
                b.append('|').append(r.ok).append(',').append(r.atMs).append(',').append(r.error).append(',')
                        .append(r.detail).append(',').append(r.elapsedMs).append(',').append(r.attempts)
                        .append(',').append(r.shaExpected).append(',').append(r.shaActual);
            }
        }
        return b.toString();
    }

    /**
     * v0.5.3: the token-masked failure detail dialog of one download row — time, result, full reason (400 chars) and next step — with [복사]/[닫기].
     * v0.5.4: a checksum / integrity / timeout failure also gets [다시 받기], which starts the same release download again
     * right from the dialog (only while a newer release is known and no download is running).
     * v0.5.9 (PadCTS v1.3.19 · PayCal v0.6.4 parity): [다시 받기] is offered only on the newest failed record; a waiting
     * APK adds [파일 지우기]; a retryable failure with a waiting file gets the four stacked buttons
     * [다시 받기] · [닫기] · [복사] · [파일 지우기]; the body can be selected by hand (setTextIsSelectable); the
     * success detail adds the waiting APK signing-key line from the cached signer.
     */
    private void showDownloadDetail(UpdateHistory.DownloadRecord rec) {
        if (rec == null) return;
        // v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): the waiting APK summary joins both details, and a success
        // record opens its own detail with [복사] · [닫기] · [파일 지우기] while the verified file still waits on disk.
        final String[] pend = pendingApkInfo();
        final String pendName = pend[0];
        final long pendSize = parsePendingSize(pend[1]);
        final String pendSha = pend[2];
        final boolean hasPending = !pendName.isEmpty();
        if (rec.ok) {
            if (!hasPending) return;
            final Update.PendingSigner ps = Update.pendingApkSignerInfo(this, Update.pendingApkVersion(this));
            final String okMsg = UpdateHistory.downloadSuccessDetailMessage(rec, pendName, pendSize, pendSha, ps.fingerprint, ps.state, pendingMetaLineNow());
            if (okMsg.isEmpty()) return;
            final Runnable copyOk = () -> copy(Lang.s("s_dl_success_copied"), okMsg);
            Ui.dialogActionSelectable(this, Lang.s("s_dl_detail_title_ok"), okMsg, Lang.s("s_dl_delete_btn"), this::confirmDeletePendingApk,
                    Lang.s("s_close"), Lang.s("s_dl_detail_copy"), copyOk);
            return;
        }
        final String msg = UpdateHistory.downloadDetailMessage(rec, pendName, pendSize, pendSha);
        if (msg.isEmpty()) return;
        final String title = UpdateHistory.downloadDetailTitle(rec);
        final Runnable copyDetail = () -> copy(Lang.s("s_dl_detail_copied"), msg);
        final Runnable retry = () -> {
            if (Update.busy) return;
            Update.install(getApplicationContext());
            refresh();
        };
        final boolean retryable = UpdateHistory.downloadRetryable(rec)
                && UpdateHistory.isNewestDownloadFailure(rec, Update.downloadHistory())
                && Update.newest(this) != null;
        final String close = Lang.s("s_close"), copyLabel = Lang.s("s_dl_detail_copy");
        if (retryable) {
            if (hasPending) {
                // v0.5.9: four actions in one stacked column — [다시 받기] · [닫기] · [복사] · [파일 지우기].
                Ui.dialogButtons(this, title, msg,
                        new String[]{Lang.s("s_dl_retry_btn"), close, copyLabel, Lang.s("s_dl_delete_btn")},
                        new Runnable[]{retry, null, copyDetail, this::confirmDeletePendingApk}, 0, true);
            } else {
                Ui.dialogActionSelectable(this, title, msg, copyLabel, copyDetail, close, Lang.s("s_dl_retry_btn"), retry);
            }
            return;
        }
        if (hasPending) {
            // v0.5.9: a non-retryable failure still offers [파일 지우기] while a verified file waits on disk.
            Ui.dialogActionSelectable(this, title, msg, Lang.s("s_dl_delete_btn"), this::confirmDeletePendingApk,
                    close, copyLabel, copyDetail);
            return;
        }
        Ui.dialogSelectable(this, title, msg, copyLabel, copyDetail, close);
    }

    /**
     * v0.5.8 (PayCal v0.6.3 · PadCTS v1.3.18 parity): [파일 지우기] asks first — the confirmation repeats the waiting
     * file's summary (name · decimal size · first 12 SHA-256 hex) so a wrong tap can never delete the verified APK.
     * A running download is refused before any dialog; without a known file it deletes straight away.
     */
    private void confirmDeletePendingApk() {
        if (Update.busy) {
            Toast.makeText(this, Lang.s("s_dl_delete_busy_toast"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] pend = pendingApkInfo();
        final String body = UpdateHistory.deleteConfirmBody(pend[0], parsePendingSize(pend[1]), pend[2]);
        if (body.isEmpty()) {
            deletePendingApkNow();
            return;
        }
        Ui.dialog(this, Lang.s("s_dl_delete_title"), body, Lang.s("s_dl_delete_btn"), this::deletePendingApkNow, Lang.s("s_close"));
    }

    /** v0.6.2 (PayCal v0.6.7 parity): [기록 요약] failure-class shortcut buttons — at most two, total buttons ≤ 6. */
    private static final int SUMMARY_MAX_FILTER_SHORTCUTS = 2;

    /**
     * v0.6.2 (PayCal v0.6.7 parity): a [기록 요약] shortcut [확인 · HTTP 5xx 1] turns that check failure-class filter on,
     * expands the record area if it was compressed and redraws the card so the filtered rows show at once.
     */
    private void applyCheckFilterShortcut(int filter) {
        updFilterSel = UpdateHistory.normalizeCheckFilter(filter);
        Update.saveHistoryFilter(updFilterSel);
        if (smoothUpdFilter != null) smoothUpdFilter.clearCheck();
        Link.prefs.edit().putBoolean("updateRecordsOpen", true).apply();
        refreshSmooth();
        // v0.6.4: after the shortcut turns the filter on, move focus and scroll to the rebuilt chip row.
        focusCategoryChip(updCatChipFilter, smoothUpdCatFilters, updFilterSel);
    }

    /**
     * v0.6.3: a [기록 요약] shortcut [받기 · HTTP 5xx 1] turns that download failure-class filter on, expands the record
     * area if it was compressed and redraws the card so the filtered download rows show at once.
     */
    private void applyDownloadFilterShortcut(int filter) {
        dlFilterSel = UpdateHistory.normalizeDownloadFilter(filter);
        Update.saveDownloadFilter(dlFilterSel);
        if (smoothDlFilter != null) smoothDlFilter.clearCheck();
        Link.prefs.edit().putBoolean("updateRecordsOpen", true).apply();
        refreshSmooth();
        // v0.6.4: after the shortcut turns the filter on, move focus and scroll to the rebuilt chip row.
        focusCategoryChip(dlCatChipFilter, smoothDlCatFilters, dlFilterSel);
    }

    /**
     * v0.6.4: gives TalkBack/accessibility focus to the class chip of one filter in a freshly rebuilt category row
     * and asks the scrolling page to bring it on screen. No-op for a basic filter (전체/성공/실패) or a hidden row.
     */
    private void focusCategoryChip(final Map<Integer, Integer> chips, final View row, final int filter) {
        if (row == null || chips == null || filter <= UpdateHistory.FILTER_FAIL) return;
        row.post(() -> {
            for (Map.Entry<Integer, Integer> e : chips.entrySet()) {
                if (e.getValue() == null || e.getValue() != filter) continue;
                final View chip = row.findViewById(e.getKey());
                if (chip != null) {
                    focusChip(chip);
                    return;
                }
            }
        });
    }

    /** v0.6.4: gives focus back to the 전체 chip (basic row, id first) after a class filter was cleared. */
    private void focusBasicChip(final RadioGroup row, final int id) {
        if (row == null) return;
        row.post(() -> {
            final View chip = row.findViewById(id);
            if (chip != null) focusChip(chip);
        });
    }

    /** v0.6.4: focuses one chip and lets its scrolling ancestors bring it into view (TalkBack follows the focus). */
    private static void focusChip(final View chip) {
        chip.setFocusableInTouchMode(true);
        chip.requestFocus();
        final android.graphics.Rect r = new android.graphics.Rect();
        chip.getDrawingRect(r);
        chip.requestRectangleOnScreen(r, false);
    }

    /** v0.6.3: the waiting APK's metadata line ("versionCode 62 · minSdk 31") from the cached archive read; "" when none. */
    private String pendingMetaLineNow() {
        final Update.PendingMeta pmeta = Update.pendingApkMeta(this, Update.pendingApkVersion(this));
        return pmeta == null ? "" : UpdateHistory.pendingMetaLine(pmeta.versionCode, pmeta.minSdk);
    }

    /**
     * v0.5.8 (PayCal v0.6.3 parity): [기록 요약] — the check history and the download history in one dialog (success
     * rate · average elapsed · newest failures) with [복사] · [공유] · [닫기]. The body comes from UpdateHistory.
     * v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 parity): the success-rate trend and failure-class counts lines join the
     * body, and a record side with records gets a [확인 기록 지우기] / [다운로드 기록 지우기] shortcut that still goes
     * through the count-confirmed clear dialog (confirmClearUpdateHistory / confirmClearDownloadHistory).
     * v0.6.2 (PayCal v0.6.7 · PadCTS v1.3.22 parity): a check failure class with one or more records gets a shortcut
     * button [확인 · HTTP 5xx 1] (at most two, total buttons ≤ 6 so the 85 % dialog budget holds) that turns that chip on.
     */
    private void showUpdateSummaryDialog() {
        final java.util.List<UpdateHistory.Record> checks = Update.checkHistory();
        final java.util.List<UpdateHistory.DownloadRecord> downloads = Update.downloadHistory();
        final String body = UpdateHistory.summaryDialogBody(checks, downloads);
        if (body.isEmpty()) return;
        final String subject = Lang.f("s_dl_summary_share_subject", Update.VERSION);
        final Runnable share = () -> shareText(subject, body, Lang.s("s_dl_summary_title"));
        final Runnable copyBody = () -> copy(Lang.s("s_dl_summary_copied"), body);
        final java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        final java.util.ArrayList<Runnable> actions = new java.util.ArrayList<>();
        final java.util.ArrayList<String> descs = new java.util.ArrayList<>();  // v0.6.4: per-button TalkBack text
        if (!checks.isEmpty()) {
            labels.add(Lang.s("s_dl_summary_clear_checks"));
            actions.add(this::confirmClearUpdateHistory);
            descs.add(null);
        }
        if (!downloads.isEmpty()) {
            labels.add(Lang.s("s_dl_summary_clear_downloads"));
            actions.add(this::confirmClearDownloadHistory);
            descs.add(null);
        }
        // v0.6.2: failure-class shortcuts (1+ record only, chip order), capped so the whole column stays within
        // six buttons — copy · close · share still follow.
        final int maxShortcuts = Math.min(SUMMARY_MAX_FILTER_SHORTCUTS, Math.max(0, 6 - (labels.size() + 3)));
        // v0.6.3: check AND download failure-class shortcuts within the remaining budget — one slot goes to the side
        // whose newest failure is more recent, two or more give both sides one first (summaryFilterShortcuts).
        for (UpdateHistory.SummaryShortcut sc : UpdateHistory.summaryFilterShortcuts(checks, downloads, updFilterSel,
                dlFilterSel, maxShortcuts)) {
            final int pick = sc.filter;
            if (sc.downloads) {
                labels.add(UpdateHistory.downloadFilterShortcutLabel(pick, downloads));
                actions.add(() -> applyDownloadFilterShortcut(pick));
                // v0.6.4: the spoken text says it applies a filter and keeps the count badge (받기 · HTTP 5xx 1).
                descs.add(Lang.f("s_filter_shortcut_a11y", labels.get(labels.size() - 1)));
            } else {
                labels.add(UpdateHistory.checkFilterShortcutLabel(pick, checks));
                actions.add(() -> applyCheckFilterShortcut(pick));
                descs.add(Lang.f("s_filter_shortcut_a11y", labels.get(labels.size() - 1)));
            }
        }
        labels.add(Lang.s("s_dl_detail_copy"));
        actions.add(copyBody);
        descs.add(null);
        labels.add(Lang.s("s_close"));
        actions.add(null);
        descs.add(null);
        final int shareIndex = labels.size();
        labels.add(Lang.s("s_dl_summary_share"));
        actions.add(share);
        descs.add(null);
        // v0.6.0: one ordered button list (2..6) — four or more stack in one column; the body stays selectable.
        Ui.dialogButtons(this, Lang.s("s_dl_summary_title"), body, labels.toArray(new String[0]),
                actions.toArray(new Runnable[0]), shareIndex, true, descs.toArray(new String[0]));
    }

    /**
     * v0.5.7 (PayCal v0.6.1 · PadCTS v1.3.17 parity): [파일 지우기] after the v0.5.8 confirmation — refuses while a
     * download runs, then deletes the verified file (a symbolic link as the link only) and clears the pending prefs,
     * with an honest toast and a refresh.
     */
    private void deletePendingApkNow() {
        if (Update.busy) {
            Toast.makeText(this, Lang.s("s_dl_delete_busy_toast"), Toast.LENGTH_SHORT).show();
            return;
        }
        // v1.0.0 (v0.6.7 후보 1): remember whether the waiting APK was blocked (InstallCheck reason · minSdk above
        // this device · same versionCode) before it is removed — only then the delete is followed by a one-tap
        // [업데이트 확인] offer, so clearing a blocked file and fetching the official release is one flow.
        boolean wasBlocked = false;
        final String deleteVersion = Update.pendingApkVersion(this);
        if (!deleteVersion.isEmpty()) {
            final Update.PendingMeta deleteMeta = Update.pendingApkMeta(this, deleteVersion);
            final String deleteReason = Update.installBlockedReason(this, deleteVersion);
            wasBlocked = !UpdateHistory.pendingInstallBlock(deleteReason,
                    deleteMeta == null ? 0 : deleteMeta.minSdk, deleteMeta == null ? 0L : deleteMeta.versionCode,
                    Build.VERSION.SDK_INT, Update.installedVersionCode(this)).isEmpty();
        }
        final boolean deleted = Update.deletePendingApk(this);
        storageScanCache.invalidate();  // v0.6.6: the deleted waiting APK and its .idsig must not wait one second in the cache
        Toast.makeText(this, Lang.s(deleted ? "s_dl_deleted_toast" : "s_dl_delete_failed_toast"), Toast.LENGTH_SHORT).show();
        refresh();
        if (UpdateHistory.afterDeleteRecheck(wasBlocked, deleted)) {
            Ui.dialog(this, Lang.s("s_after_delete_recheck_title"), UpdateHistory.afterDeleteRecheckBody(wasBlocked, deleted),
                    Lang.s("s_update_check"), this::runUpdateCheckAgain, Lang.s("s_close"));
        }
    }

    /** v1.0.0: the [업데이트 확인] button of the post-delete re-check offer — the same guarded check as the card button. */
    private void runUpdateCheckAgain() {
        if (Update.busy || Update.checking) return;  // v1.0.0: same rapid-tap guard as the card button (reversed order keeps v0.4.8's two-guard source count)
        Update.check(this, onActivity(MainActivity::refresh));
        refresh();
    }

    /**
     * v0.6.5 (NextStop v0.1.42 · PadFont v1.3.23 · PadGuard v0.3.15 parity): [오래된 파일 정리] — deletes the stale
     * .idsig/.part leftovers under cache/updates (NOFOLLOW · directory safe, keeping the waiting APK's companions and
     * a recent .part) and reports the honest removed count and freed decimal size in a toast. Refuses while a check
     * or download runs.
     */
    private void cleanStaleUpdateFiles() {
        if (Update.busy || Update.checking) return;
        final File dir = new File(getCacheDir(), "updates");
        final String pendingName = Update.pendingApkName(this);
        final UpdateStorage.CleanResult res = UpdateStorage.clean(dir, pendingName, System.currentTimeMillis());
        storageScanCache.invalidate();  // v0.6.6: show the cleaned directory on the very next refresh
        Toast.makeText(this, UpdateStorage.cleanToast(res.removedCount, res.freedBytes, res.failedCount), Toast.LENGTH_LONG).show();
        refresh();
    }

    /**
     * v0.1.1: one-tap Doctor row detail: current verdict, what was really read, the Glossary explanation and
     * caution, and the copy-only command for this row ([이 명령 복사] copies exactly the text shown).
     */
    private void showDoctorRow(int row) {
        final Vrr.Doctor d = ColorOs.doctor;
        if (d == null || row < 0 || row >= Vrr.DOC_ROWS) return;
        final Map<String, Integer> presets = ColorOs.appRates(this);
        // v0.1.8: the optional serial also applies to the tailored per-row command and dialog text.
        final String cmd = Vrr.withAdbSerial(Vrr.doctorRowFixText(d, row, smoothCmdSel, presets), smoothAdbSerial);
        final String body = Vrr.withAdbSerial(Vrr.docRowDialogText(d, row, ColorOs.timestatsNote, smoothCmdSel, presets), smoothAdbSerial);
        final String title = Lang.s("s_doc_r" + (row + 1)) + " · " + Vrr.docStateText(d.state[row]);
        Ui.dialog(this, title, body, Lang.s("s_doc_dialog_copy"), () -> copy(Lang.s("s_doc_dialog_copied"), cmd), Lang.s("s_close"));
    }

    /** The one-tap re-apply at the top of the 120Hz page. Asks first when the global 120 Hz vote is on. */
    private void reapplyPresets() {
        final int n = ColorOs.appRates(this).size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_preset_none"), Toast.LENGTH_LONG).show();
            return;
        }
        final Runnable go = () -> act(() -> ColorOs.reapplyPresets(getApplicationContext()));
        if (ColorOs.voteOn(this)) confirm(Lang.s("s_preset_vote_q"), Lang.s("s_app_vote_blocks"), go);
        else go.run();
    }

    /**
     * v0.3.7: one-tap action of the "재부팅 후 재적용 필요 N개" hero badge. Same rules as the page button (asks first
     * when the global 120 Hz vote is on), with an honest start toast that says how many are being re-applied and the
     * existing result toast with the real accepted / refused / unreadable / failed counts afterwards.
     */
    private void reapplyFromBadge() {
        final int n = ColorOs.appRates(this).size();
        if (n == 0) {
            Toast.makeText(this, Lang.s("s_preset_none"), Toast.LENGTH_LONG).show();
            return;
        }
        final int need = ColorOs.presetsNeedReapply(this);
        final Runnable go = () -> {
            if (acting || ColorOs.busy) {
                Toast.makeText(this, Lang.s("s_working"), Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, Lang.f("s_badge_reapply_start", need > 0 ? need : n), Toast.LENGTH_SHORT).show();
            act(() -> ColorOs.reapplyPresets(getApplicationContext()));
        };
        if (ColorOs.voteOn(this)) confirm(Lang.s("s_preset_vote_q"), Lang.s("s_app_vote_blocks"), go);
        else go.run();
    }

    /** Runs a ColorOS action off the main thread and shows its result. */
    private void act(java.util.concurrent.Callable<ColorOs.Result> work) {
        act(work, null);
    }

    /** v0.4.0: as above, and `onOk` runs on the main thread when the action really succeeded (e.g. to drop numeric drafts). */
    private void act(java.util.concurrent.Callable<ColorOs.Result> work, Runnable onOk) {
        if (acting || ColorOs.busy) {
            Toast.makeText(this, Lang.s("s_working"), Toast.LENGTH_SHORT).show();
            return;
        }
        acting = true;
        smoothMessage = Lang.s("s_working");
        refreshSmooth();
        try {
            new Thread(() -> {
                ColorOs.Result r;
                try {
                    r = work.call();
                } catch (Throwable e) {  // v0.1.4 audit: an Error from the work must not latch acting either
                    r = new ColorOs.Result(false, String.valueOf(e), false);
                }
                final ColorOs.Result got = r;
                main.post(() -> {
                    acting = false;
                    if (isFinishing() || isDestroyed()) return;
                    smoothMessage = got.message;
                    if (!got.ok && Link.prefs != null) Link.prefs.edit().putString("vrrLastProblem", Vrr.clip(got.message, 1000)).apply();
                    if (got.ok && onOk != null) onOk.run();
                    Toast.makeText(this, got.message, Toast.LENGTH_LONG).show();
                    refresh();
                });
            }, "smoothos-act").start();
        } catch (RuntimeException | Error e) {  // v0.1.3 audit: a thread that cannot start must not leave acting stuck
            acting = false;
            smoothMessage = String.valueOf(e);
            refreshSmooth();
        }
    }

    /** v1.1.0: one-tap compatibility self-check: fresh diagnostics read, then the masked compatibility summary copied. */
    private void compatCheck() {
        if (rereading || ColorOs.busy) {
            copyCompat();
            return;
        }
        rereading = true;
        smoothMessage = Lang.s("s_reading");
        refreshSmooth();
        try {
            new Thread(() -> {
                String failure = "";
                try {
                    ColorOs.diagnose(getApplicationContext());
                } catch (Throwable e) {
                    failure = String.valueOf(e);
                }
                final String why = failure;
                main.post(() -> {
                    rereading = false;
                    if (isFinishing() || isDestroyed()) return;
                    smoothMessage = why;
                    if (!why.isEmpty()) Toast.makeText(this, why, Toast.LENGTH_LONG).show();
                    copyCompat();
                    refresh();
                });
            }, "smoothos-compat").start();
        } catch (RuntimeException | Error e) {
            rereading = false;
            smoothMessage = "";
            refreshSmooth();
        }
    }

    /** v1.1.0: what the compatibility summary prints, from the cached reads (no new permission). */
    private Vrr.CompatIn compatInputs() {
        final Vrr.StatusIn base = reportInputs();
        final Vrr.CompatIn in = new Vrr.CompatIn();
        in.version = Update.VERSION;
        in.model = Build.MODEL == null ? "" : Build.MODEL;
        in.manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        in.android = Build.VERSION.RELEASE == null ? "" : Build.VERSION.RELEASE;
        in.sdk = Build.VERSION.SDK_INT;
        in.oplusRom = ColorOs.prop("ro.build.version.oplusrom");
        in.ota = ColorOs.prop("ro.build.version.ota");
        in.gpu = base.gpu == null ? "" : base.gpu;
        in.gpuScope = base.gpuScope;
        in.maxHz = base.maxHz;
        in.activeText = base.activeText == null ? "" : base.activeText;
        in.activeHz = base.activeHz;
        final float[] sup = ColorOs.supportedHZ;
        in.supported = Vrr.formatHzList(sup == null ? new float[0] : sup);
        in.timestatsParsed = base.timestatsParsed;
        in.fps = base.fps;
        in.vrrService = ColorOs.diagAt == null || ColorOs.diagAt.isEmpty() ? -1 : ColorOs.vrrServiceMissing() ? 0 : 1;
        in.rootChecked = ColorOs.rootChecked;
        in.rootOk = ColorOs.rootOk;
        in.brokerAlive = Link.alive();
        in.engineBuiltin = Packs.builtinNumber();
        in.engineLabel = Packs.label();
        final Choices c = Packs.choices();
        in.engineChoice = c.value("engine", Link::kept);
        in.engineMore = c.value("more", Link::kept);
        in.npuSwitch = c.on("npu", Link::kept);
        final Bundle bs = Link.alive() ? Link.statusCached(null) : null;
        if (bs != null) {
            final Bundle said = bs.getBundle("said");
            final Bundle notes = said == null ? null : said.getBundle("notes");
            if (notes != null) {
                final String n = notes.getString("npu", "");
                in.npuNote = n == null ? "" : n;
            }
        }
        final Vrr.VrrState vs = ColorOs.vrr;
        in.touchIdle = vs != null && vs.beanEnable != null ? (vs.beanEnable ? 0 : 1) : -1;
        return in;
    }

    /** v1.1.0: copies the masked compatibility summary. */
    private void copyCompat() {
        copy(Lang.s("s_compat_copied"), Vrr.mask(Vrr.compatSummary(compatInputs())));
    }

    private void reread() {
        if (rereading || ColorOs.busy) return;
        rereading = true;
        smoothMessage = Lang.s("s_reading");
        refreshSmooth();
        try {
            new Thread(() -> {
                // v0.1.4 audit: a Throwable from diagnose must still clear rereading and land back on the main thread.
                String failure = "";
                try {
                    ColorOs.diagnose(getApplicationContext());
                } catch (Throwable e) {
                    failure = String.valueOf(e);
                }
                final String why = failure;
                main.post(() -> {
                    rereading = false;
                    if (isFinishing() || isDestroyed()) { copyDiagAfterReread = false; return; }
                    smoothMessage = why;
                    if (!why.isEmpty()) Toast.makeText(this, why, Toast.LENGTH_LONG).show();
                    if (copyDiagAfterReread) {
                        copyDiagAfterReread = false;
                        if (ColorOs.diag == null || ColorOs.diag.isEmpty()) Toast.makeText(this, Lang.s("s_diag_none"), Toast.LENGTH_LONG).show();
                        else copy(Lang.s("s_diag_copied"), ColorOs.diag);
                    }
                    refresh();
                });
            }, "smoothos-diag").start();
        } catch (RuntimeException | Error e) {
            rereading = false;
            smoothMessage = "";
            refreshSmooth();
        }
    }

    /**
     * v0.1.7 audit: starts a background thread without letting a refused start (OutOfMemoryError, a dead runtime) crash
     * the screen or leave a button or latch stuck. Callers that keep some state roll it back when false.
     */
    private static boolean bg(String name, Runnable work) {
        try {
            new Thread(work, name).start();
            return true;
        } catch (RuntimeException | Error e) {
            return false;
        }
    }

    /**
     * v0.4.4 audit: copying never crashes the screen — a missing ClipboardManager or a refused setPrimaryClip
     * (RuntimeException, e.g. a transcript too large for the binder) shows the copy-failed toast instead of
     * throwing out of the click handler.
     */
    private void copy(String toast, String text) {
        // v0.5.0 audit: copying an empty or blank value never reports a fake success — say there was nothing to copy.
        if (text == null || text.trim().isEmpty()) {
            Toast.makeText(this, Lang.s("s_copy_empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (copyToClipboard(text)) Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
        else Toast.makeText(this, Lang.s("s_copy_failed"), Toast.LENGTH_SHORT).show();
    }

    /** v0.4.4 audit: copies plain text to the system clipboard; false when the service is missing or refuses. */
    private boolean copyToClipboard(String text) {
        try {
            final ClipboardManager cm = getSystemService(ClipboardManager.class);
            if (cm == null) return false;
            cm.setPrimaryClip(ClipData.newPlainText("SmoothOS", text == null ? "" : text));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * v0.1.8: applies the optional device serial box. Empty means plain `adb ...`; a valid allowlisted serial is saved
     * and inserted after every `adb` of the copied scripts; an invalid value is NOT applied (plain commands stay, a
     * clear warning is shown, the last saved value is left untouched). A serial is a device identifier, so it stays in
     * local settings only and is never written into an exported backup.
     */
    private void applyCmdSerial(String raw) {
        final String clean = Vrr.cleanSerial(raw);
        if (Vrr.blank(raw)) {
            smoothAdbSerial = "";
            if (Link.prefs != null) Link.prefs.edit().remove("adbSerial").apply();
            Ui.inlineError(smoothCmdSerialBad, "");
        } else if (!clean.isEmpty()) {
            smoothAdbSerial = clean;
            if (Link.prefs != null) Link.prefs.edit().putString("adbSerial", clean).apply();
            Ui.inlineError(smoothCmdSerialBad, "");
        } else {
            smoothAdbSerial = "";
            Ui.inlineError(smoothCmdSerialBad, Vrr.serialProblem(raw));
        }
        rebuildCmds();
        updateCmdSerialClear();
    }

    /**
     * v0.1.9: [지우기] — clears the serial box, the saved adbSerial and any error message, then rebuilds every copied
     * and tailored command (3 tabs, status check, Doctor fix sheet / row dialogs) back to plain `adb ...` at once.
     */
    private void clearCmdSerial() {
        if (smoothCmdSerial != null) {
            final CharSequence cur = smoothCmdSerial.getText();
            if (cur != null && cur.length() > 0) {
                final boolean prev = smoothFilling;
                smoothFilling = true;
                try {
                    smoothCmdSerial.setText("");
                } finally {
                    smoothFilling = prev;
                }
            }
        }
        smoothAdbSerial = "";
        if (Link.prefs != null) Link.prefs.edit().remove("adbSerial").apply();
        Ui.inlineError(smoothCmdSerialBad, "");
        rebuildCmds();
        updateCmdSerialClear();
    }

    /** v0.1.9: the compact [지우기] button is visible only while the box holds text or a valid serial is saved. */
    private void updateCmdSerialClear() {
        if (smoothCmdSerialClear == null) return;
        final CharSequence cur = smoothCmdSerial == null ? null : smoothCmdSerial.getText();
        Ui.show(smoothCmdSerialClear, Vrr.hasSerialToClear(cur == null ? "" : cur.toString(), smoothAdbSerial));
    }

    /** Rebuilds the three command tabs for the current applied serial and shows the selected tab. */
    private void rebuildCmds() {
        final String s = smoothAdbSerial == null ? "" : smoothAdbSerial;
        smoothCmds = new String[]{Vrr.withAdbSerial(Vrr.cmdText(), s), Vrr.withAdbSerial(Vrr.powershellText(), s), Vrr.withAdbSerial(Vrr.shellText(), s)};
        if (smoothCmdView != null) Ui.say(smoothCmdView, smoothCmds[Math.max(0, Math.min(smoothCmdSel, smoothCmds.length - 1))]);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, t("브라우저가 없습니다.", "No browser found."), Toast.LENGTH_LONG).show();
        }
    }

    /** Opens ColorOS Game Assistant (com.oplus.games); falls back to its app details page. Unverified shortcut. */
    private void openGameAssistant() {
        try {
            final Intent launch = getPackageManager().getLaunchIntentForPackage("com.oplus.games");
            if (launch != null) {
                startActivity(launch);
                return;
            }
            final Intent detail = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.oplus.games"));
            startActivity(detail);
        } catch (RuntimeException e) {
            Toast.makeText(this, Lang.s("s_game_none"), Toast.LENGTH_LONG).show();
        }
    }

    private void pasteBackup() {
        final EditText input = Ui.editText(this, Lang.s("s_backup_hint"), 13, true);
        Ui.dialogView(this, Lang.s("s_backup_fold"), null, input, Lang.s("s_ok"), () -> {
            final String text = input.getText().toString();
            final Vrr.Backup b = Vrr.parseBackup(text);
            if (!b.ok) {
                Toast.makeText(this, Lang.s("s_backup_bad") + b.error, Toast.LENGTH_LONG).show();
                return;
            }
            // v0.0.8: never overwrite straight away — show what Vrr.diffBackup finds in an opaque dialog first.
            final Vrr.Diff diff = Vrr.diffBackup(ColorOs.export(this), b.config);
            if (diff.noChange()) {
                Ui.dialog(this, Lang.s("s_backup_diff_title"), Lang.s("s_backup_diff_none"), Lang.s("s_close"), null, null);
                return;
            }
            Ui.dialog(this, Lang.s("s_backup_diff_title"), backupDiffText(diff), Lang.s("s_backup_diff_apply"),
                    () -> applyBackup(b.config), Lang.s("s_cancel"));
        }, Lang.s("s_cancel"));
    }

    /** The preview text of a backup restore: counts, changed app presets and before → after of every setting. */
    private static String backupDiffText(Vrr.Diff d) {
        final StringBuilder b = new StringBuilder();
        if (d.totalAppChanges() > 0) {
            b.append(Lang.f("s_backup_diff_apps", d.appAdded, d.appChanged, d.appRemoved));
            for (String note : d.appNotes) b.append('\n').append("  ").append(note);
            if (d.appNotesOmitted > 0) b.append('\n').append("  ").append(Lang.f("s_backup_diff_more", d.appNotesOmitted));
            b.append('\n');
        }
        if (!d.fields.isEmpty()) {
            if (b.length() > 0) b.append('\n');
            b.append(Lang.f("s_backup_diff_settings", d.fields.size()));
            for (int i = 0; i < d.fields.size(); ++i)
                b.append('\n').append("  ").append(d.fields.get(i)).append(": ").append(d.before.get(i)).append(" → ").append(d.after.get(i));
            b.append('\n');
        }
        b.append('\n').append(Lang.s("s_backup_diff_caution"));
        return b.toString();
    }

    /** Applies a validated backup after the preview was confirmed. */
    private void applyBackup(Vrr.Config config) {
        try {
            new Thread(() -> {
                // v0.1.4 audit: an unexpected Throwable from the import is reported instead of leaving the click silent.
                ColorOs.Result r;
                try {
                    r = ColorOs.importConfig(getApplicationContext(), config);
                } catch (Throwable e) {
                    r = new ColorOs.Result(false, String.valueOf(e), false);
                }
                final ColorOs.Result got = r;
                main.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, got.message, Toast.LENGTH_LONG).show();
                    applyWindowTheme();
                    build();
                    refresh();
                });
            }, "smoothos-import").start();
        } catch (RuntimeException | Error e) {  // v0.1.5 audit: a thread that cannot start must not fail the click silently
            Toast.makeText(this, String.valueOf(e), Toast.LENGTH_LONG).show();
        }
    }

    /** Closes the What's New badge for this version, keeping TalkBack focus on a stable, always-visible view. */
    private void dismissWhatsNew() {
        if (Link.prefs != null) Link.prefs.edit().putInt("whatsNewSeen", Update.VERSION_CODE).apply();
        if (whatsNew == null) return;
        whatsNew.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        Ui.show(whatsNew, false);
        if (state != null) {
            state.setFocusable(true);
            state.setFocusableInTouchMode(true);
            state.requestFocus();
            state.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        }
        Toast.makeText(this, Lang.s("s_whats_new_closed"), Toast.LENGTH_SHORT).show();
    }

    /** v0.2.6: the GPU status line text from the cache only (no EGL probe, no permission). */
    private static String gpuText() {
        final Vrr.GpuInfo g = ColorOs.gpuSnapshot();
        return Vrr.gpuLine(g.display, g.scope);
    }

    /** v0.2.7: what TalkBack reads for the tappable GPU line: the status text and the SmoothEngine 3 help hint. */
    private static String gpuDesc(String text) {
        return text + " — " + Glossary.name("smoothengine") + " — " + Lang.s("s_glossary_help");
    }

    /** Updates the SmoothOS page from cached state and the live broker status. Main thread, cheap. */
    private void refreshSmooth() {
        if (smoothBadge == null) return;
        ColorOs.readDisplay(this);
        ColorOs.refreshDoctor(this);
        final int presets = ColorOs.appRates(this).size();
        final boolean rooted = ColorOs.rootChecked && ColorOs.rootOk;
        Ui.say(smoothBadge, Lang.s(rooted ? "s_badge_root" : "s_badge_noroot"));
        Ui.say(smoothSu, Lang.s("s_status_su") + ": " + (ColorOs.rootChecked ? (ColorOs.rootOk ? Lang.s("s_on") : Lang.s("s_off")) : Lang.s("s_unknown")));
        String touch = Lang.s("s_unknown");
        final Vrr.VrrState st = ColorOs.vrr;
        if (st != null && st.parsed) {
            final Boolean v = st.beanEnable != null ? st.beanEnable : st.touchIdleSwitch;
            touch = v == null ? Lang.s("s_unknown") : v ? Lang.s("s_on") + (st.timeout > 0 ? " (mTimeOut=" + st.timeout + ", mLowestRate=" + st.lowestRate + ")" : "") : Lang.s("s_off");
        } else if (ColorOs.keys.ok && "false".equals(ColorOs.keys.values.get("touch_idle"))) {
            touch = Lang.s("s_off");
        }
        Ui.say(smoothTouch, Lang.s("s_status_touchidle") + ": " + touch);
        Ui.say(smoothMount, Lang.s("s_status_mount") + ": " + (!rooted ? Lang.s("s_unknown") + " (" + Lang.s("s_badge_noroot") + ")" : ColorOs.mounted ? Lang.s("s_applied") + " (bind-mount)" : Lang.s("s_not_applied")));
        Ui.say(smoothRate, Lang.s("s_status_rate") + ": " + String.format(Locale.ROOT, "%.0f Hz / %.0f Hz", ColorOs.hz, ColorOs.maxHz));
        if (smoothBattery != null) {
            final float batteryC = ColorOs.readBatteryTempC(this);
            // v0.1.5: short reading source (sysfs/dumpsys/broadcast); v0.2.9: an expired reading also says why.
            Ui.say(smoothBattery, Vrr.batteryLine(batteryC, ColorOs.batterySource, ColorOs.batteryStaleKind, ColorOs.batteryStaleAgeMs));
            final String batteryHeat = Vrr.batteryHeatCaption(batteryC);
            if (smoothBatteryCaption != null) {
                Ui.show(smoothBatteryCaption, !batteryHeat.isEmpty());
                if (!batteryHeat.isEmpty()) Ui.say(smoothBatteryCaption, batteryHeat);
            }
            // v0.1.4: the thermal auto-pause line (off / watching / paused / unreadable), the same sentence as Doctor row 4 and the report.
            if (smoothThermal != null) {
                final boolean thermalOn = Link.prefs.getBoolean("thermalPause", false);
                // v0.3.0: an expired battery reading says why here too (same sentence as Doctor row 4).
                Ui.say(smoothThermal, Vrr.thermalPauseLine(thermalOn, ColorOs.thermalPausedNow(this, thermalOn, batteryC), batteryC,
                        ColorOs.batteryStaleKind, ColorOs.batteryStaleAgeMs));
            }
        }
        final String modeList = Vrr.formatHzList(ColorOs.supportedHZ);
        final String maxStr = String.format(Locale.ROOT, "%.0f Hz", ColorOs.maxHz);
        Ui.say(smoothModes, modeList.isEmpty() ? Lang.s("s_modes_unknown") : Lang.f("s_modes_supported", modeList, maxStr));
        if (smoothAppModes != null) {
            Ui.say(smoothAppModes, modeList.isEmpty() ? Lang.s("s_modes_unknown") : Lang.f("s_app_modes", modeList, maxStr));
            Ui.show(smoothAppModes, !modeList.isEmpty());
        }
        if (smoothAppVoteWarn != null) Ui.show(smoothAppVoteWarn, ColorOs.voteOn(this));
        if (smoothPresetReapply != null) {
            final boolean canReapply = presets > 0 && !ColorOs.busy;
            Ui.say(smoothPresetReapply, Lang.f("s_preset_reapply", presets));
            smoothPresetReapply.setEnabled(canReapply);
            smoothPresetReapply.setAlpha(canReapply ? 1f : .45f);
            Ui.say(smoothPresetNote, presets == 0 ? Lang.s("s_preset_empty")
                    : ColorOs.voteOn(this) ? Lang.s("s_app_vote_blocks") : Lang.f("s_preset_saved", presets));
            smoothPresetNote.setTextColor(ColorOs.voteOn(this) && presets > 0 ? Ui.WARN : Ui.DIM);
            Shortcuts.sync(this, presets);
        }
        if (smoothPresetClear != null) {
            final boolean canClear = presets > 0 && !ColorOs.busy;
            Ui.say(smoothPresetClear, Lang.f("s_preset_clear", presets));
            smoothPresetClear.setEnabled(canClear);
            smoothPresetClear.setAlpha(canClear ? 1f : .45f);
        }
        if (smoothRebootBanner != null) {
            final boolean showBanner = ColorOs.rebootBanner && ColorOs.rebootPresetCount > 0;
            Ui.show(smoothRebootBanner, showBanner);
            if (showBanner) Ui.say(smoothRebootText, Lang.f("s_reboot_banner", ColorOs.rebootPresetCount));
        }
        if (smoothFpsVote != null) {
            final boolean voted = ColorOs.voteOn(this);
            Ui.say(smoothFpsVote, Lang.s("s_fps_vote") + ": " + Lang.s(voted ? "s_fps_vote_on" : "s_fps_vote_off"));
            final Vrr.ActiveMode am = ColorOs.activeMode;
            final boolean hasActive = am != null && am.parsed;
            Ui.say(smoothFpsActive, Lang.s("s_fps_active") + ": " + (hasActive ? am.text() : Lang.s("s_unknown")));
            final Vrr.Timestats ts = ColorOs.timestats;
            final String shownTxt;
            if (ts != null && ts.parsed) {
                final float activeHz = hasActive ? am.hz : -1f;
                final int verdict = Vrr.fpsVerdict(ts.displayRate, activeHz, ColorOs.maxHz);
                shownTxt = String.format(Locale.ROOT, "%.2f fps", ts.displayRate) + " · " + ColorOs.verdictText(verdict, activeHz, ColorOs.maxHz);
            } else {
                shownTxt = ColorOs.timestatsNote != null && !ColorOs.timestatsNote.isEmpty() ? ColorOs.timestatsNote : Lang.s("s_fps_none");
            }
            Ui.say(smoothFpsShown, Lang.s("s_fps_shown") + ": " + shownTxt);
            final boolean ready = !ColorOs.busy && !acting;
            for (Button b : new Button[]{smoothFpsStart, smoothFpsRead, smoothFpsStop}) {
                b.setEnabled(ready);
                b.setAlpha(ready ? 1f : .45f);
            }
        }
        final Vrr.ActiveMode active = ColorOs.activeMode;
        final String actual = active != null && active.parsed ? active.text() : Lang.s("s_unknown");
        Ui.say(smoothActual, Lang.s("s_actual_label") + ": " + actual);
        if (ColorOs.keys.ok) {
            final StringBuilder b = new StringBuilder();
            for (String k : Vrr.PATCH_KEYS) {
                if (b.length() > 0) b.append("  ");
                b.append(k).append('=').append(ColorOs.keys.values.get(k));
            }
            Ui.say(smoothKeys, Lang.s("s_keys_check") + ": " + b);
        } else if (!ColorOs.rootChecked) {
            Ui.say(smoothKeys, Lang.s("s_keys_check") + ": " + Lang.s("s_unknown"));
        } else {
            Ui.say(smoothKeys, Lang.s("s_keys_check") + ": " + Lang.s("s_unknown") + (rooted ? "" : " — " + Lang.s("s_noroot_msg")));
        }
        if (!smoothMessage.isEmpty()) {
            Ui.say(smoothResult, smoothMessage);
            Ui.say(smoothAppResult, smoothMessage);
            Ui.say(smoothFpsResult, smoothMessage);
        } else {
            Ui.say(smoothResult, "");  // v0.0.9 audit: the stale last result no longer stays on screen after a reread
            Ui.say(smoothAppResult, "");
            Ui.say(smoothFpsResult, "");
        }
        fillAppList(Link.games());
        // v0.1.3: show [미설치 프리셋 정리 (N개)] only when at least one saved preset's app is confirmed uninstalled.
        if (smoothPresetPrune != null) {
            final java.util.List<String> prune = pruneCandidates();
            final boolean showPrune = !prune.isEmpty();
            Ui.show(smoothPresetPrune, showPrune);
            if (showPrune) {
                Ui.say(smoothPresetPrune, Lang.f("s_preset_prune", prune.size()));
                final boolean canPrune = !ColorOs.busy;
                smoothPresetPrune.setEnabled(canPrune);
                smoothPresetPrune.setAlpha(canPrune ? 1f : .45f);
            }
        }
        renderDoctor();
        renderHistory();
        renderSetLog();  // v0.4.0: settings apply history and the [되돌리기] button
        Ui.say(smoothDiag, ColorOs.diag == null || ColorOs.diag.isEmpty() ? Lang.s("s_diag_none") : ColorOs.diag);
        // v0.1.6: recent state-transition events under the diagnostics text, always masked.
        if (smoothDiagEvents != null) {
            final String evText = Vrr.eventsText(ColorOs.eventEntries(this), Vrr.EVENT_MAX);
            Ui.say(smoothDiagEvents, evText.isEmpty() ? Lang.s("s_events_none") : Vrr.mask(evText));
        }
        if (smoothDiagEventsClear != null) {
            final int evCount = ColorOs.eventEntries(this).size();
            Ui.show(smoothDiagEventsClear, evCount > 0);
            if (evCount > 0) Ui.say(smoothDiagEventsClear, Lang.f("s_event_clear", evCount));
        }

        smoothFilling = true;
        final String theme = Link.prefs.getString("theme", "system");
        for (int i = 0; i < THEME_VALUES.length; ++i) if (THEME_VALUES[i].equals(theme)) smoothTheme.check(THEMES + i);
        final String lc = Link.prefs.getString("language", "system");
        for (int i = 0; i < LANG_VALUES.length; ++i) if (LANG_VALUES[i].equals(lc)) smoothLang.check(LANGS + i);
        final java.util.Map<String, String> floorNow = ColorOs.readSettings(this, Vrr.K_FORCE_PAD, Vrr.K_PEAK, Vrr.K_MIN);  // v0.4.2: one batched read
        final String floor = floorNow.get(Vrr.K_FORCE_PAD);
        smoothFloor.check(FLOOR + ("60".equals(floor) ? 1 : 0));
        if (smoothSubTopNote != null) {
            final boolean belowTop = Vrr.belowTopSetting(Vrr.hzValue(floorNow.get(Vrr.K_PEAK)),
                    Vrr.hzValue(floorNow.get(Vrr.K_MIN)), ColorOs.maxHz);
            Ui.show(smoothSubTopNote, belowTop);
        }
        // v0.3.9: the cooldown numeric field follows the saved value unless the user is editing it right now (so an
        // inline range error is never wiped by the one-second refresh).
        final int cool = Math.max(5, Math.min(600, Link.prefs.getInt("revoteCooldownSec", 20)));
        if (smoothCooldown != null && !smoothCooldown.edit.hasFocus() && smoothCooldown.isValid() && smoothCooldown.intValue() != cool)
            smoothCooldown.applyValue(cool, false);
        smoothAutoRevote.setChecked(Link.prefs.getBoolean("autoRevote", true));
        if (smoothThermalPause != null) smoothThermalPause.setChecked(Link.prefs.getBoolean("thermalPause", false));
        smoothUpdatePopup.setChecked(Update.popupOn(this));
        smoothRebootNotice.setChecked(Link.prefs.getBoolean("rebootNotice", false));
        smoothPeakOne.setChecked(Link.prefs.getBoolean("peakOne", false));
        smoothFilling = false;
        smoothCmdTab.check(CMD_TABS + smoothCmdSel);
        Ui.say(smoothCmdView, smoothCmds[smoothCmdSel]);

        // update status
        smoothUpdateCheck.setEnabled(!Update.checking && !Update.busy);
        final Update.Snapshot snap = Update.snapshot();  // v0.5.4: percent and try number from one immutable read
        Ui.say(smoothUpdateCheck, Update.busy ? progressText(snap)
                : Update.checking ? Lang.s("s_reading") : Lang.s("s_update_check"));
        // v0.5.3: [다운로드 취소] shows only while a download (or its retry pause) runs; the label says it is canceling
        if (smoothDlCancel != null) {
            Ui.show(smoothDlCancel, Update.busy);
            if (Update.busy) {
                final boolean canceling = Update.cancelRequested;
                Ui.say(smoothDlCancel, canceling ? Lang.s("s_dl_canceling") : Lang.s("s_dl_cancel_btn"));
                smoothDlCancel.setEnabled(!canceling);
                smoothDlCancel.setAlpha(canceling ? .45f : 1f);
            }
        }
        String up;
        if (Update.busy) up = "";  // v0.5.5: the busy line lives in the polite-live-region smoothUpdProgress above
        else if (Update.checking) up = Lang.s("s_reading");
        else if (!Update.problem.isEmpty()) up = Update.problem;
        else if (Update.checked.equals("newer")) {
            up = Lang.f("s_update_new", Update.newest(this) == null ? Update.latest() : Update.newest(this));
            final long apkSize = Update.latestApkSize(this);
            if (apkSize > 0) up += " \u00b7 " + Vrr.formatBytes(apkSize);
            final String signer = Update.installedSigner(this);
            if (!signer.isEmpty()) up += " \u00b7 " + signer;
        }
        else if (Update.checked.equals("same")) up = Lang.f("s_update_latest", Update.installed(this));
        else if (Update.checked.equals("offline")) up = Lang.s("s_update_offline") + UpdateHistory.reasonText(Update.why);
        else up = Lang.ko("현재 버전 ") + Update.installed(this);
        // v0.5.5: progress line (polite live region) — the visible text follows every percent, the contentDescription
        // TalkBack reads changes only when the announcement bucket (10% / 1 MB) changes or the note differs.
        if (smoothUpdProgress != null) {
            Ui.show(smoothUpdProgress, Update.busy);
            if (Update.busy) {
                final String note = Update.cancelRequested ? Lang.s("s_dl_canceling") : Update.problem;
                final String ptext = progressText(snap)
                        + (note.isEmpty() ? "" : "\n" + note);
                final boolean force = !note.equals(updAnnounceNote);
                updAnnounceNote = note;
                updAnnounceBucket = announceProgress(smoothUpdProgress, ptext, snap.bucket, force, updAnnounceBucket);
            } else {
                updAnnounceBucket = -1;
                updAnnounceNote = "";
                if (smoothUpdProgress.getText().length() > 0) smoothUpdProgress.setText("");
                // v0.5.5: drop the stale spoken progress too, so a focused line never reads the last download's %.
                if (smoothUpdProgress.getContentDescription() != null) smoothUpdProgress.setContentDescription(null);
            }
        }
        // v0.4.5 (PayCal v0.4.9 cross-patch): the last three check results — success/failure · time · reason.
        // v0.4.9: the block also carries the success/failure summary line and a next-action hint for the newest failure.
        final java.util.List<UpdateHistory.Record> updRecords = Update.checkHistory();
        final java.util.List<UpdateHistory.DownloadRecord> dlRecords = Update.downloadHistory();
        // v0.5.8 (PadCTS v1.3.18 · PayCal v0.6.3 parity): when BOTH histories hold 3+ records the two record blocks,
        // their filter chips and clear buttons fold into one summary line and a [기록 펼치기]/[기록 접기] toggle. The open
        // state lives in settings prefs (updateRecordsOpen) and is dropped once a side falls below 3 records.
        final boolean recordsCompressible = UpdateHistory.recordsCompressible(updRecords, dlRecords);
        if (!recordsCompressible && Link.prefs.getBoolean("updateRecordsOpen", false)) {
            Link.prefs.edit().remove("updateRecordsOpen").apply();
        }
        final boolean recordsExpanded = recordsCompressible && Link.prefs.getBoolean("updateRecordsOpen", false);
        final boolean recordsCompressed = recordsCompressible && !recordsExpanded;
        // v0.5.1: with no history (or after [기록 비우기]) the filter falls back to 전체.
        // v0.6.1 (PayCal v0.6.6 parity): the basic chips and a restored filter on an empty history are kept as chosen
        // (as the download filter does); only a failure-class chip whose records rotated out falls back to 전체.
        final int effUpd = UpdateHistory.effectiveFilter(updRecords, updFilterSel);
        if (effUpd != updFilterSel) {
            updFilterSel = effUpd;
            Update.saveHistoryFilter(updFilterSel);
            if (smoothUpdFilter != null) {
                smoothUpdFilter.clearCheck();
                if (updFilterSel <= UpdateHistory.FILTER_FAIL) smoothUpdFilter.check(UPD_FILTER + updFilterSel);
            }
        }
        // v0.6.2 (PayCal v0.6.7 · PadCTS v1.3.22 parity): six or more shown check rows fold to the newest five rows
        // by default with [자세히 보기]/[접기]; the summary line stays while collapsed. The open pref is dropped once the
        // list can no longer collapse (e.g. after [확인 기록 지우기]).
        final java.util.List<UpdateHistory.Record> updShown = UpdateHistory.filtered(updRecords, updFilterSel);
        final boolean updListCollapsible = UpdateHistory.checkListCollapsible(updShown);
        if (!updListCollapsible && Link.prefs.getBoolean("updateCheckListOpen", false)) {
            Link.prefs.edit().remove("updateCheckListOpen").apply();
        }
        final boolean updListExpanded = updListCollapsible && Link.prefs.getBoolean("updateCheckListOpen", false);
        final String updHistory = recordsCompressed ? "" : UpdateHistory.historyCard(updRecords, updFilterSel, updListExpanded);  // v0.5.0: filter chip
        if (!updHistory.isEmpty()) up = up.isEmpty() ? updHistory : up + "\n" + updHistory;
        // v0.5.1: the recent download history (newest first) with the 403/429 trend line.
        // v0.5.2: the same 전체/성공/실패 filter chips as the check history apply to it (trend stays on all records).
        // v0.5.3: the update card draws the history as rows under the chips — failed rows open the detail dialog.
        // v0.6.0 (PayCal v0.6.5 · PadCTS v1.3.20 · PadFont v1.3.17 parity): effectiveFilter keeps a basic chip
        // (전체·성공·실패, even with 0 matching records) and the restored filter on an empty history; only a
        // failure-class chip whose records rotated out of the recent ten falls back to 전체 (pref cleared too).
        final int effDl = UpdateHistory.downloadEffectiveFilter(dlRecords, dlFilterSel);
        if (effDl != dlFilterSel) {
            dlFilterSel = effDl;
            Update.saveDownloadFilter(dlFilterSel);
            if (smoothDlFilter != null) {
                smoothDlFilter.clearCheck();
                if (dlFilterSel <= UpdateHistory.FILTER_FAIL) smoothDlFilter.check(DL_FILTER + dlFilterSel);
            }
        }
        // v0.6.2 (PayCal v0.6.7 parity): the same five-row collapse for six or more shown download rows; the statistics
        // and counts lines below the rows stay while collapsed.
        final java.util.List<UpdateHistory.DownloadRecord> dlShown = UpdateHistory.downloadShown(dlRecords, dlFilterSel);
        final boolean dlListCollapsible = UpdateHistory.downloadListCollapsible(dlShown);
        if (!dlListCollapsible && Link.prefs.getBoolean("updateDownloadListOpen", false)) {
            Link.prefs.edit().remove("updateDownloadListOpen").apply();
        }
        dlListExpandedNow = dlListCollapsible && Link.prefs.getBoolean("updateDownloadListOpen", false);
        // v0.5.7: the waiting update APK summary + [파일 지우기] (hidden when no verified APK waits on disk).
        final String[] pend = pendingApkInfo();
        String pendSummary = UpdateHistory.pendingSummary(pend[0], parsePendingSize(pend[1]), pend[2]);
        // v0.6.2 (PadCTS v1.3.21 · PadFont v1.3.18 parity): the waiting APK's archive metadata (versionCode · minSdk)
        // from PendingMetaCache — the same single archive read as the signer cache fills it.
        if (!pendSummary.isEmpty()) {
            final Update.PendingMeta pmeta = Update.pendingApkMeta(this, Update.pendingApkVersion(this));
            final String metaLine = pmeta == null ? "" : UpdateHistory.pendingMetaLine(pmeta.versionCode, pmeta.minSdk);
            if (!metaLine.isEmpty()) pendSummary += " \u00b7 " + metaLine;
            // v0.6.3 (PadCTS v1.3.23 parity): advance notice when the waiting APK's minSdk is above this device or
            // its versionCode equals the installed app (installing changes nothing).
            final String notice = pmeta == null ? "" : UpdateHistory.pendingCompatNotice(pmeta.minSdk, pmeta.versionCode,
                    Build.VERSION.SDK_INT, Update.installedVersionCode(this));
            if (!notice.isEmpty()) pendSummary += "\n" + notice;
            // v0.6.4: the pre-install compatibility check and the update dialog's install button share one
            // decision — a blocking reason (signer · downgrade · package) is named on the waiting line, and an APK
            // that cannot be installed (InstallCheck block · minSdk above this device · same versionCode) points
            // at [파일 지우기].
            final String pendingVersion = Update.pendingApkVersion(this);
            final String blockReason = Update.installBlockedReason(this, pendingVersion);
            final String installBlock = UpdateHistory.pendingInstallBlock(blockReason,
                    pmeta == null ? 0 : pmeta.minSdk, pmeta == null ? 0L : pmeta.versionCode,
                    Build.VERSION.SDK_INT, Update.installedVersionCode(this));
            final String blockNotice = UpdateHistory.pendingInstallBlockNotice(blockReason);
            if (!blockNotice.isEmpty()) pendSummary += "\n" + blockNotice;
            if (!installBlock.isEmpty()) pendSummary += "\n" + UpdateHistory.pendingDeleteHint();
        }
        if (smoothPendingNote != null) {
            final boolean show = !pendSummary.isEmpty();
            Ui.show(smoothPendingNote, show);
            if (show) Ui.say(smoothPendingNote, pendSummary);
        }
        if (smoothPendingDelete != null) {
            final boolean show = !pendSummary.isEmpty();
            Ui.show(smoothPendingDelete, show);
            if (show) {
                Ui.say(smoothPendingDelete, Lang.s("s_dl_delete_btn"));
                smoothPendingDelete.setContentDescription(Lang.s("s_dl_delete_a11y"));
            }
        }
        // v0.6.5 (NextStop v0.1.42 · PadFont v1.3.23 · PadGuard v0.3.15 parity): 저장 공간 정리 안내 — 받아 둔 업데이트
        // 파일 + cache/updates에 남은 오래된 .idsig/.part 잔존을 십진 KB/MB로 보여 주고(잔존 0건이면 버튼 숨김), 잔존이
        // 있을 때만 [오래된 파일 정리]를 보입니다(진행 중 다운로드·확인 중에는 비활성). 스캔은 NOFOLLOW·디렉터리 안전.
        final File storageDir = new File(getCacheDir(), "updates");
        final String storagePendingName = Update.pendingApkName(this);
        final boolean storageHasPending = !storagePendingName.isEmpty();
        final long storagePendingBytes = storageHasPending ? Update.pendingApkSize(this) : 0L;
        final java.util.List<UpdateStorage.Leftover> storageLeftovers =
                storageScanCache.scan(storageDir, storagePendingName, System.currentTimeMillis());  // v0.6.6: 스로틀 캐시
        final boolean storageTruncated = storageScanCache.lastTruncated();  // v1.0.0: the scan was cut at MAX_SCAN_FILES
        final int storageLeftoverCount = storageLeftovers.size();
        final long storageLeftoverBytes = UpdateStorage.totalBytes(storageLeftovers);
        final String storageLine = UpdateStorage.spaceLine(storageHasPending, storagePendingBytes,
                storageLeftoverCount, storageLeftoverBytes);
        final String storageLineShown = storageTruncated ? UpdateStorage.withTruncatedNote(storageLine) : storageLine;
        if (smoothStorageNote != null) {
            final boolean showStorage = !storageLineShown.isEmpty();
            Ui.show(smoothStorageNote, showStorage);
            if (showStorage) Ui.say(smoothStorageNote, storageLineShown);
        }
        if (smoothStorageClean != null) {
            final boolean showClean = storageLeftoverCount > 0;
            Ui.show(smoothStorageClean, showClean);
            if (showClean) {
                final boolean storageBusy = Update.busy || Update.checking;
                smoothStorageClean.setEnabled(!storageBusy);
                smoothStorageClean.setAlpha(storageBusy ? .45f : 1f);
                smoothStorageClean.setContentDescription(
                        UpdateStorage.cleanButtonA11y(storageLeftoverCount, storageLeftoverBytes, storageTruncated));
            }
        }
        recordsCompressedNow = recordsCompressed;
        renderDownloadRows(dlRecords);
        // v0.5.8: the compressed one-line summary, the [기록 펼치기]/[기록 접기] toggle and the unified [기록 요약] button.
        if (smoothRecordsSummary != null) {
            final String recSum = recordsCompressed ? UpdateHistory.recordsSummary(updRecords, dlRecords) : "";
            final boolean showRecSum = !recSum.isEmpty();
            Ui.show(smoothRecordsSummary, showRecSum);
            if (showRecSum) Ui.say(smoothRecordsSummary, recSum);
        }
        if (smoothRecordsToggle != null) {
            Ui.show(smoothRecordsToggle, recordsCompressible);
            if (recordsCompressible) {
                Ui.say(smoothRecordsToggle, UpdateHistory.recordsToggleLabel(recordsExpanded));
                smoothRecordsToggle.setContentDescription(UpdateHistory.recordsToggleA11y(updRecords, dlRecords, recordsExpanded));
            }
        }
        if (smoothRecordsSummaryBtn != null) {
            Ui.show(smoothRecordsSummaryBtn, !updRecords.isEmpty() || !dlRecords.isEmpty());
        }
        // v0.4.6: the last install result Android's PackageInstaller reported (installed / canceled / refused / failed).
        final String updInstall = Update.installResultLine();
        if (!updInstall.isEmpty()) up = up.isEmpty() ? updInstall : up + "\n" + updInstall;
        Ui.say(smoothUpd, up);
        if (smoothUpdHistClear != null) {
            final boolean hasHist = !updRecords.isEmpty();
            Ui.show(smoothUpdHistClear, hasHist && !recordsCompressed);
            final boolean clearable = hasHist && !Update.checking && !Update.busy;
            smoothUpdHistClear.setEnabled(clearable);
            smoothUpdHistClear.setAlpha(clearable ? 1f : .45f);
            if (hasHist) Ui.say(smoothUpdHistClear, Lang.f("s_upd_hist_clear", updRecords.size()));
        }
        // v0.5.0: the filter chips follow the stored counts (whole history, not the filtered view) and hide with no history.
        updateUpdFilterChips(UpdateHistory.filterCounts(updRecords));
        if (smoothUpdFilter != null) Ui.show(smoothUpdFilter, !updRecords.isEmpty() && !recordsCompressed);
        // v0.6.1: the check-history failure-class chips under the three chips (hidden while compressed / with no history).
        renderUpdCategoryChips(updRecords);
        // v0.6.2: [자세히 보기]/[접기] of the long check list — hidden while compressed, with no history or below six rows.
        if (smoothUpdListToggle != null) {
            final boolean showUpdToggle = updListCollapsible && !recordsCompressed;
            Ui.show(smoothUpdListToggle, showUpdToggle);
            if (showUpdToggle) {
                Ui.say(smoothUpdListToggle, UpdateHistory.listToggleLabel(updListExpanded));
                smoothUpdListToggle.setContentDescription(UpdateHistory.checkListToggleA11y(updShown, updListExpanded));
            }
        }
        // v0.5.2: the download-history chips and clear button behave the same way.
        if (smoothDlHistClear != null) {
            final boolean hasDl = !dlRecords.isEmpty();
            Ui.show(smoothDlHistClear, hasDl && !recordsCompressed);
            final boolean dlClearable = hasDl && !Update.checking && !Update.busy;
            smoothDlHistClear.setEnabled(dlClearable);
            smoothDlHistClear.setAlpha(dlClearable ? 1f : .45f);
            if (hasDl) Ui.say(smoothDlHistClear, Lang.f("s_dl_hist_clear", dlRecords.size()));
        }
        updateDlFilterChips(UpdateHistory.downloadCounts(dlRecords));
        if (smoothDlFilter != null) Ui.show(smoothDlFilter, !dlRecords.isEmpty() && !recordsCompressed);
        // v0.5.9: the failure-class chips under the three chips (hidden while compressed / with no history).
        renderDlCategoryChips(dlRecords);
        // v0.6.2: [자세히 보기]/[접기] of the long download list — hidden while compressed, with no history or below six rows.
        if (smoothDlListToggle != null) {
            final boolean showDlToggle = dlListCollapsible && !recordsCompressed;
            Ui.show(smoothDlListToggle, showDlToggle);
            if (showDlToggle) {
                Ui.say(smoothDlListToggle, UpdateHistory.listToggleLabel(dlListExpandedNow));
                smoothDlListToggle.setContentDescription(UpdateHistory.downloadListToggleA11y(dlShown, dlListExpandedNow));
            }
        }

        // live broker status for re-vote stats and the v0.1.0 back-off stage / next retry time
        // v0.2.9 audit: only while the helper is really alive — statusCached() keeps the last bundle of a broker that
        // has gone away for up to 700 ms, and it used to feed the re-vote stats, the back-off line and observeEvents.
        final Bundle bs = Link.alive() ? Link.statusCached(this::refresh) : null;
        if (gpuLine != null) {  // v0.2.6: Picture card GPU line from the cache (after the status call above)
            final String gt = gpuText();
            if (!gt.contentEquals(gpuLine.getText())) {  // v0.2.7: keep the tappable line's TalkBack description in step
                Ui.say(gpuLine, gt);
                gpuLine.setContentDescription(gpuDesc(gt));
            }
        }
        // v0.1.6: record automatic re-votes, thermal pause entry/resume and active-mode changes in the event timeline.
        try {
            ColorOs.observeEvents(this, bs);
        } catch (RuntimeException ignored) {
            // the once-a-second UI refresh must never crash on a malformed status bundle
        }
        final long nowMs = System.currentTimeMillis();
        if (bs != null && bs.containsKey("revotes")) {
            final int n = bs.getInt("revotesWindow", 0);
            final long last = bs.getLong("lastRevoteAt", 0);
            final float after = bs.getFloat("lastRevoteHz", -1f);
            Ui.say(smoothRevoteStats, Lang.f("s_revote_stats", n, last > 0 ? ColorOs.time(last) : Lang.s("s_unknown"))
                    + String.format(Locale.ROOT, " · %.0f/%.0f Hz", bs.getFloat("curHz", 0), bs.getFloat("maxHz", 120))
                    + (after > 0f && after <= 1000f ? " · " + Lang.f("s_revote_after", Math.round(after)) : ""));
        } else {
            Ui.say(smoothRevoteStats, Lang.s("s_revote_stats").replace("%1$d", "0").replace("%2$s", Lang.s("s_unknown")));
        }
        final boolean boKnown = bs != null && bs.containsKey("backoffStage");
        final int boStage = boKnown ? bs.getInt("backoffStage", 0) : 0;
        final long boUntil = boKnown ? bs.getLong("backoffUntil", 0) : 0;
        final String boText = Lang.f("s_backoff_label") + ": " + Vrr.backoffText(boKnown, boStage, boUntil, nowMs);
        if (smoothBackoffStatus != null) Ui.say(smoothBackoffStatus, boText);
        if (smoothBackoffNote != null) {
            Ui.say(smoothBackoffNote, boText);
            final boolean waiting = boKnown && boStage > 0 && boUntil > nowMs && boUntil - nowMs <= Vrr.RevoteBackoff.stepFor(boStage) + Vrr.RevoteBackoff.CLOCK_SLOP_MS;
            smoothBackoffNote.setTextColor(waiting ? Ui.WARN : Ui.DIM);
        }
        if (smoothBackoffReset != null) {
            final boolean canReset = boKnown && !ColorOs.busy;
            smoothBackoffReset.setEnabled(canReset);
            smoothBackoffReset.setAlpha(canReset ? 1f : .45f);
        }
        // no root: explain honestly and keep root-only buttons visibly disabled (re-enabled once su is granted)
        if (ColorOs.rootChecked) {
            final boolean en = ColorOs.rootOk && !ColorOs.busy;
            smoothApply.setEnabled(en);
            smoothRestore.setEnabled(en);
            smoothReboot.setEnabled(en);
            smoothApply.setAlpha(en ? 1f : .45f);
            smoothRestore.setAlpha(en ? 1f : .45f);
            smoothReboot.setAlpha(en ? 1f : .45f);
        }
        Ui.show(smoothNote, !rooted);
    }

    // ---- picture ----

    private void picture(LinearLayout in) {
        Ui.heading(this, in, t("화질과 지연", "Picture and latency"));
        Ui.note(this, in, t("처음 값 그대로 써도 됩니다. 화면이 걸리거나 조작이 늦게 느껴질 때 바꿔 보세요.", "The defaults are fine. Change these when the picture stutters or the controls feel slow."), 4);
        // v0.2.6: the GPU status one line, shown before any report is copied: in upstream's tested family / unverified /
        // unconfirmed, with the Reduced size tip at about 90 % GPU load. Reads ColorOs.gpuSnapshot() only (the EGL
        // probe runs on the diagnostics worker, never here); refreshSmooth() keeps it current once per second.
        // v0.2.7: tapping the line opens the SmoothEngine 3 glossary term (smoothengine) right away — 48 dp touch
        // target, theme ripple and focus ring, TalkBack description that follows the status text.
        final String gpuShown = gpuText();
        gpuLine = Ui.note(this, in, gpuShown, 8);
        gpuLine.setClickable(true);
        gpuLine.setFocusable(true);
        gpuLine.setGravity(Gravity.CENTER_VERTICAL);
        gpuLine.setMinHeight(Ui.dp(this, 48));
        gpuLine.setMinimumHeight(Ui.dp(this, 48));
        gpuLine.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        gpuLine.setBackground(Ui.press(this, 0, Ui.GLASS, Glass.PILL_RADIUS));
        gpuLine.setContentDescription(gpuDesc(gpuShown));
        gpuLine.setOnClickListener(v -> Ui.dialog(this, Glossary.name("smoothengine"), Glossary.body("smoothengine"), Lang.s("s_close"), null, null));
        Ui.foldsBar(this, in);  // v0.3.7: expand all / collapse all for this page
        final LinearLayout fold = Ui.fold(this, in, "picture", t("화질과 지연 설정", "Picture and latency settings"));
        Ui.gap(fold, 10);
        list(0, fold);
        // v1.1.0: one-tap picture presets (engine 6 / 7 / 8, sharp, dense and the target frame linked) and per-game presets
        Ui.section(this, fold, Lang.s("s_presets_title"));
        Ui.note(this, fold, Lang.s("s_presets_about"), 4);
        final LinearLayout presetsA = Ui.actions(this, fold);
        Ui.gap(presetsA, 8);
        for (int i = 0; i < 3; ++i) {
            final String id = Presets.IDS[i];
            final Button pb = Ui.button(this, presetsA, presetName(id), false);
            if (i > 0) Ui.sep(pb, 8);
            pb.setOnClickListener(v -> applyPreset(id));
        }
        final LinearLayout presetsB = Ui.actions(this, fold);
        Ui.gap(presetsB, 8);
        for (int i = 3; i < Presets.IDS.length; ++i) {
            final String id = Presets.IDS[i];
            final Button pb = Ui.button(this, presetsB, presetName(id), false);
            if (i > 3) Ui.sep(pb, 8);
            pb.setOnClickListener(v -> applyPreset(id));
        }
        final LinearLayout gpFold = Ui.fold(this, fold, "game_presets", Lang.s("s_game_presets_title"));
        Ui.gap(gpFold, 10);
        Ui.note(this, gpFold, Lang.s("s_game_presets_about"), 4);
        gamePresetBox = Ui.column(this);
        gpFold.addView(gamePresetBox);
        // v0.2.3 (self discovery, upstream 0.25 / Engine 2 note): capture-blocked windows (a browser's secret mode,
        // a banking app) are stepped aside for on Android 14+; on Android 12/13 the system does not tell us, so say so.
        Ui.note(this, fold, Lang.s("s_guard_note"), 8);
    }

    /** v1.1.0: one-tap preset: writes its engine choices and tells the broker once. */
    private void applyPreset(String id) {
        Link.applyChoices(Presets.choices(id));
        Toast.makeText(this, Lang.f("s_preset_applied", presetName(id)), Toast.LENGTH_SHORT).show();
        gamePresetSig = "";
        refresh();
    }

    private String presetName(String id) {
        return Lang.s("s_preset_" + id);
    }

    /** The preset id whose tokens equal `tokens`, "" for none, or "custom" when something else was kept. */
    private static String presetOf(String tokens) {
        if (tokens == null || tokens.isEmpty()) return "";
        for (String id : Presets.IDS) if (Presets.tokens(id).equals(tokens)) return id;
        return "custom";
    }

    /** v1.1.0: draws the chosen games with their preset (rebuilt only when the games, presets or language change). */
    private void fillGamePresets() {
        if (gamePresetBox == null) return;
        final Set<String> games = Link.games();
        final String raw = Link.presets();
        final String sig = raw + "|" + new java.util.TreeSet<>(games) + "|" + Lang.resolved();
        if (sig.equals(gamePresetSig)) return;
        gamePresetSig = sig;
        gamePresetBox.removeAllViews();
        final Map<String, String> map = Presets.parse(raw);
        final java.util.TreeSet<String> pkgs = new java.util.TreeSet<>(map.keySet());
        pkgs.addAll(games);
        if (pkgs.isEmpty()) {
            gamePresetBox.addView(Ui.note(this, gamePresetBox, Lang.s("s_game_presets_none"), 4));
            return;
        }
        for (String pkg : pkgs) {
            final String id = presetOf(map.get(pkg));
            final String shown = id.isEmpty() ? Lang.s("s_game_preset_default") : id.equals("custom") ? Lang.s("s_game_preset_custom") : presetName(id);
            final Button row = Ui.button(this, gamePresetBox, appLabel(pkg) + " · " + shown, false);
            row.setOnClickListener(v -> chooseGamePreset(pkg));
        }
    }

    /** v1.1.0: pick one game's preset from the list (or remove it: the app's own choices then apply to that game). */
    private void chooseGamePreset(String pkg) {
        final String[] items = new String[Presets.IDS.length + 1];
        for (int i = 0; i < Presets.IDS.length; ++i) items[i] = presetName(Presets.IDS[i]);
        items[Presets.IDS.length] = Lang.s("s_game_preset_default");
        Ui.list(this, appLabel(pkg), items, i -> {
            Link.preset(pkg, i < Presets.IDS.length ? Presets.tokens(Presets.IDS[i]) : "");
            gamePresetSig = "";
            refresh();
        }, Lang.s("s_close"));
    }

    /** A place for what the engine says belongs on this page. */
    private void list(int page, LinearLayout in) {
        mutes[page] = Ui.note(this, in, "", 4);
        mutes[page].setTextColor(Ui.WARN);
        in.addView(lists[page] = Ui.column(this));
    }

    /** Draws the choices of the engine in use. Another engine may have others. */
    private void lists(Choices c) {
        if (c == listed) return;
        listed = c;
        made.clear();
        abouts.clear();
        notes.clear();
        for (int p = 0; p < lists.length; ++p) {
            final LinearLayout in = lists[p];
            in.removeAllViews();
            for (Choices.Item i : c.items) {
                if (!i.page.equals(LISTS[p]) || !c.offered(i)) continue;
                if (i.heading()) Ui.section(this, in, t(i.korean, i.english));
                else if (i.several()) {
                    final String[] names = new String[i.options.size()];
                    for (int k = 0; k < names.length; ++k) names[k] = t(i.options.get(k).korean, i.options.get(k).english);
                    final int first = CHOICES + 20 * made.size();
                    final RadioGroup g = Ui.choice(this, in, first, names);
                    abouts.put(i.key, Ui.note(this, in, "", 8));
                    made.put(i.key, g);
                    g.setOnCheckedChangeListener((v, id) -> {
                        if (!filling && id >= first) choose(i.key, i.options.get(id - first).key);
                    });
                } else {
                    final Switch w = Ui.toggle(this, in, t(i.korean, i.english), t(i.aboutKorean, i.aboutEnglish), false);
                    made.put(i.key, w);
                    notes.put(i.key, Ui.note(this, in, "", 4));
                    w.setOnCheckedChangeListener((v, on) -> {
                        if (filling) return;
                        if (on && i.ask != null) agree(i);
                        else choose(i.key, on ? "1" : "0");
                    });
                }
            }
        }
    }

    /** Off again until the user has read what it does. */
    private void agree(Choices.Item i) {
        refresh();
        Ui.dialog(this, t(i.ask[0], i.ask[1]), t(i.ask[2], i.ask[3]), t(i.ask[4], i.ask[5]), () -> choose(i.key, "1"), t("취소", "Cancel"));
    }

    /** Words of the engine: Korean, "|", English. `before` them if there are any. */
    private static String told(String before, String s) {
        if (s == null) return "";  // v0.2.3 audit: an engine's notes bundle may hold a null string
        final int at = s.indexOf('|');
        return at < 0 ? "" : before + t(s.substring(0, at), s.substring(at + 1));
    }

    /** What the engine says about its own choices; with a "!" in front something is wrong. */
    private void notes(Bundle said, boolean live) {
        final Bundle now = said.getBundle("notes");
        for (Map.Entry<String, TextView> e : notes.entrySet()) {
            final Choices.Item i = listed.item(e.getKey());
            final boolean on = listed.on(i.key, Link::kept), wait = i.ask != null && !live && !on;
            // v0.2.3 audit: Bundle.getString returns null for a key stored with a null value (an engine outside this
            // app builds the notes bundle); startsWith/substring on it used to crash the main thread.
            final String raw = now == null || !on ? "" : now.getString(i.key, "");
            final String s = raw == null ? "" : raw;
            Ui.say(e.getValue(), wait ? t("연결한 뒤 켤 수 있습니다.", "Can be turned on once connected.") : told("", s.startsWith("!") ? s.substring(1) : s));
            Ui.show(e.getValue(), e.getValue().length() > 0);
            e.getValue().setTextColor(s.startsWith("!") ? Ui.WARN : Ui.DIM);
            if (i.ask != null) made.get(i.key).setEnabled(!wait);
        }
    }

    /** Changes a choice that others may depend on, and says which of them changed with it. */
    private void choose(String key, String value) {
        final Choices c = Packs.choices();
        if (c != listed) {  // pressed in the moment another engine came
            refresh();
            return;
        }
        final StringBuilder on = new StringBuilder(), off = new StringBuilder();
        for (Map.Entry<String, String> e : Link.choose(key, value).entrySet()) {
            final StringBuilder b = e.getValue().equals("0") ? off : on;
            final Choices.Item i = c.item(e.getKey());
            b.append(b.length() == 0 ? "" : ", ").append(t(i.korean, i.english));
        }
        if (on.length() + off.length() > 0) Toast.makeText(this, (on.length() > 0 ? t("함께 켬: ", "Also turned on: ") + on : "") + (on.length() > 0 && off.length() > 0 ? "\n" : "")
                + (off.length() > 0 ? t("함께 끔: ", "Also turned off: ") + off : ""), Toast.LENGTH_LONG).show();
        refresh();
    }

    /** What is chosen, and what of it does nothing at the moment. */
    private void fill(Choices c) {
        final Map<String, Choices.Item> off = c.muted(Link::kept);
        for (Map.Entry<String, View> e : made.entrySet()) {
            final Choices.Item i = c.item(e.getKey());
            final String v = c.value(i.key, Link::kept);
            if (e.getValue() instanceof Switch) ((Switch) e.getValue()).setChecked(v.equals("1"));
            else for (int k = 0; k < i.options.size(); ++k) if (i.options.get(k).key.equals(v)) {
                final RadioGroup g = (RadioGroup) e.getValue();
                g.check(g.getChildAt(k).getId());
                Ui.say(abouts.get(i.key), t(i.options.get(k).aboutKorean, i.options.get(k).aboutEnglish));
            }
            Ui.counts(e.getValue(), !off.containsKey(i.key));
        }
        for (int p = 0; p < lists.length; ++p) {
            final Map<String, StringBuilder> why = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, Choices.Item> e : off.entrySet()) {
                final Choices.Item i = c.item(e.getKey());
                if (!i.page.equals(LISTS[p])) continue;
                final StringBuilder b = why.computeIfAbsent(t(e.getValue().korean, e.getValue().english), k -> new StringBuilder());
                b.append(b.length() == 0 ? "" : ", ").append(t(i.korean, i.english));
            }
            final StringBuilder said = new StringBuilder();
            for (Map.Entry<String, StringBuilder> e : why.entrySet())
                said.append(said.length() == 0 ? "" : "\n").append(e.getKey()).append(t(" 때문에 지금은 적용되지 않습니다: ", " is on, so these do not apply: ")).append(e.getValue());
            Ui.say(mutes[p], said.toString());
            Ui.show(mutes[p], said.length() > 0);
        }
        boolean any = false;
        for (Choices.Item i : c.items) any |= i.page.equals("lab") && !i.heading() && c.offered(i) && !c.value(i.key, Link::kept).equals(i.first);
        leave.setEnabled(any);
    }

    // ---- lab: what is still being tried ----

    private void lab(LinearLayout in) {
        Ui.heading(this, in, t("실험실", "Lab"));
        Ui.note(this, in, t("아직 시험하고 있는 기능입니다. 처음에는 모두 꺼져 있습니다. 게임에 따라 더 나빠질 수도 있으니, 이상하면 끄세요.", "Features still being tested. All are off at first. Some games may look worse with them, so turn them off if something looks wrong."), 4);
        Ui.foldsBar(this, in);  // v0.3.7: expand all / collapse all for this page
        final LinearLayout foldLab = Ui.fold(this, in, "lab", t("실험 기능", "Lab features"));
        Ui.gap(foldLab, 10);
        list(1, foldLab);
        leave = Ui.button(this, foldLab, t("실험 기능 모두 끄기", "Turn all of these off"), false);
        leave.setOnClickListener(v -> {
            Link.leaveLab();
            refresh();
        });

        final LinearLayout foldTrials = Ui.fold(this, in, "trials", t("시험 엔진", "Trial engines"));
        Ui.gap(foldTrials, 10);
        trials = toggle(foldTrials, t("시험 엔진도 받기", "Offer trial engines too"), t("모두에게 내기 전에 먼저 써 보는 엔진입니다. 켜 두면 ‘업데이트 확인’에서 함께 알려 줍니다. 이상하면 ‘앱 정보’에서 되돌릴 수 있습니다.", "Engines to try before everyone gets them. While this is on, ‘Check for updates’ offers them as well. If something is wrong, go back under ‘About’."), "trials", false);
        final LinearLayout foldDll = Ui.fold(this, in, "dll", t("엔진 DLL", "Engine DLL"));
        Ui.gap(foldDll, 10);
        custom = Ui.toggle(this, foldDll, t("직접 만든 엔진 허용", "Allow custom engines"), t("소스를 고쳐 직접 빌드한 엔진이나, 다른 사람이 만든 엔진을 DLL 파일로 넣을 수 있습니다. 만드는 방법은 GitHub의 docs/CUSTOM_ENGINE.md에 있습니다. 끄면 그 엔진을 빼고 믿기로 한 서명도 모두 잊습니다.", "Lets you put in an engine you built from the changed source, or one somebody else made, as a DLL. docs/CUSTOM_ENGINE.md on GitHub says how to make one. Turning this off takes it out and forgets every signature you trusted."), false);
        custom.setOnCheckedChangeListener((v, on) -> {
            if (filling) return;
            if (!on) {
                // v0.3.4: the cleanup (16 MB read + RSA check, foreign engine drop) runs on a background thread;
                // refresh again soon after so the engine card shows the result without waiting for the 1 s poll.
                Packs.custom(getApplicationContext(), false);
                main.postDelayed(this::refresh, 300);
            }
            refresh();
            if (on) Ui.dialog(this, t("직접 만든 엔진을 허용할까요?", "Allow custom engines?"),
                    t("엔진은 화면을 읽고 adb와 같은 권한으로 돕니다. AYN·레트로이드 기기에서는 루트 권한까지 쓸 수 있습니다. 나쁜 엔진은 기기의 정보를 빼내거나 망가뜨릴 수 있습니다.\n\n직접 만들었거나 믿는 사람이 만든 엔진만 넣으세요. 처음 보는 서명은 넣을 때 다시 묻습니다.", "An engine reads the screen and runs with the same rights as adb. On AYN and Retroid devices it can even use root. A bad one can steal data from the device or damage it.\n\nOnly put in engines you built yourself or that come from somebody you trust. You will be asked again about every new signature."),
                    t("허용", "Allow"), () -> {
                        Packs.custom(getApplicationContext(), true);
                        refresh();
                    }, t("취소", "Cancel"));
        });
        tryNow = Ui.note(this, foldDll, "", 10);
        pick = Ui.button(this, foldDll, t("DLL 파일 넣기", "Use a DLL file"), false);
        pick.setOnClickListener(v -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, t("파일을 고르는 앱이 없습니다.", "There is no app to choose a file with."), Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onActivityResult(int code, int result, Intent i) {
        super.onActivityResult(code, result, i);
        if (code != PICK || result != RESULT_OK || i == null || i.getData() == null) return;
        final Uri from = i.getData();
        final android.content.Context c = getApplicationContext();
        if (!bg("smoothos-pack", () -> Packs.take(c, 0, () -> {
            try (java.io.InputStream in = c.getContentResolver().openInputStream(from)) {
                if (in == null) throw new java.io.IOException(t("파일을 열지 못했습니다.", "Could not open the file."));
                return Pack.read(in, Pack.MAX);
            }
        })))
            Toast.makeText(this, t("엔진 파일을 읽지 못했습니다.", "Could not read the engine file."), Toast.LENGTH_LONG).show();
    }

    /** An engine by somebody new: nothing of it has run yet. */
    private void whose() {
        final Pack p = Packs.asking;
        if (p == null) return;
        Packs.asking = null;
        final String key = p.maker.substring(0, 16).replaceAll("(.{4})(?=.)", "$1 ");
        Ui.dialog(this, t("이 엔진을 만든 사람을 믿나요?", "Do you trust the maker of this engine?"),
                t("엔진: ", "Engine: ") + p.name + "\n" + t("서명: ", "Signature: ") + key + "\n\n" + t("이 앱을 만든 사람의 엔진이 아닙니다. 직접 빌드했다면 빌드할 때 나온 서명과 같은지 확인하세요. 믿으면 이 서명의 다음 엔진은 묻지 않고 넣습니다.", "It is not from the maker of this app. If you built it, check that this is the signature the build printed. If you trust it, later engines with this signature are put in without asking."),
                t("믿고 쓰기", "Trust and use"), () -> {
                    if (!bg("smoothos-trust", () -> Packs.trust(getApplicationContext(), p)))
                        Toast.makeText(this, t("엔진을 적용하지 못했습니다.", "Could not apply the engine."), Toast.LENGTH_LONG).show();
                }, t("취소", "Cancel"));
    }

    /** Which engine it is, and which one there is. */
    private void engine(String used) {
        final Pack p = Packs.pack;
        // v0.3.3 audit: one snapshot of the volatile engine state for the whole card, so the text and the warning
        // colour cannot come from two different moments (recovered text with a DIM colour and the like).
        // v0.3.4: the state kind comes from the same immutable (kind, detail) snapshot Packs exposes.
        final String recovered = Packs.recovered, upload = Packs.uploadProblem;
        // v0.3.8: an unfinished engine upload to the helper is shown beside the engine problem (cleared on the next good upload)
        final String problem = Packs.problem.isEmpty() ? upload : upload.isEmpty() ? Packs.problem : Packs.problem + " · " + upload;
        final int state = Packs.stateSnapshot().kind;
        final boolean foreign = p != null && !p.maker.isEmpty();
        final String about = p == null ? "" : t(p.korean, p.english);
        // v0.4.4: decimal size, locally computed SHA-256 and signature summary of the engine file in use (the digest
        // is of the exact DLL bytes whose signature was verified; cached per Pack instance in Packs.engineSha()).
        final String engineSizeText = p == null ? "" : Vrr.formatApkSize(Packs.engineSize());
        final String engineSha = p == null ? "" : Packs.engineSha();
        final String engineMeta = engineSizeText.isEmpty() || !Vrr.isSha256Hex(engineSha) ? ""
                : "\n" + Lang.f("s_engine_meta", engineSizeText, Vrr.shortFingerprint(engineSha),
                        foreign ? Lang.f("s_engine_sig_custom", Vrr.shortFingerprint(p.maker)) : Lang.s("s_engine_sig_official"));
        Ui.say(engineNow, (foreign ? t("직접 만든 엔진", "Custom engine") : "SmoothEngine " + (p == null ? Packs.builtinNumber() : p.number)) + (p == null ? t(" (앱에 든 것)", " (the one in the app)") : (Packs.trying() ? t(" (시험판 ", " (trial ") : " (") + p.name + ")"
                + (used == null ? t(". 연결되면 적용됩니다.", ". Applies once connected.") : used.equals(p.name) ? "" : t(". 적용하는 중입니다.", ". Being applied.")) + (about.isEmpty() ? "" : "\n" + about) + (foreign ? t("\n이 엔진을 쓰는 동안에는 새 엔진을 알리지 않습니다.", "\nNew engines are not offered while this one is in use.") : ""))
                + engineMeta
                + (recovered.isEmpty() ? "" : "\n" + recovered)
                + (problem.isEmpty() ? "" : "\n" + problem));
        engineNow.setTextColor(problem.isEmpty() && recovered.isEmpty() && state == Vrr.ENGINE_OK ? Ui.DIM : Ui.WARN);
        Ui.show(tryNow, p != null || !problem.isEmpty() || !recovered.isEmpty() || state != Vrr.ENGINE_OK);
        Ui.say(tryNow, engineNow.getText());
        tryNow.setTextColor(engineNow.getCurrentTextColor());
        pick.setEnabled(!Packs.busy);
        Ui.show(back, p != null);
        back.setEnabled(!Packs.busy);
        Ui.say(back, Packs.before().isEmpty() ? t("앱에 든 엔진으로 되돌리기", "Go back to the app's engine") : t("직전 엔진으로 되돌리기: ", "Go back to engine ") + Packs.before());
        filling = true;
        trials.setChecked(Packs.trials());
        custom.setChecked(Packs.custom());
        filling = false;
        whose();
    }

    private static String named(News.Engine e) {
        return (e.trial ? t("시험 엔진 ", "Trial engine ") : t("새 엔진 ", "New engine ")) + e.number;
    }

    // ---- connection ----

    private void connection(LinearLayout in) {
        Ui.heading(this, in, t("연결", "Connection"));
        dropped = Ui.note(this, in, "", 4);
        reconnect = Ui.button(this, in, t("지금 연결", "Connect now"), true);
        reconnect.setOnClickListener(v -> recover());
        pcFallback = Ui.note(this, in, t("와이파이가 없으면 USB로 Windows PC에 연결하고 설치도구의 ‘지금 USB로 연결’을 누르세요.", "Without Wi-Fi, connect to a Windows PC over USB and press ‘Connect over USB now’ in the installer."), 6);
        Ui.foldsBar(this, in);  // v0.3.7: expand all / collapse all for this page
        final LinearLayout foldNeed = Ui.fold(this, in, "checks", t("연결 점검 항목", "Connection checks"));
        Ui.gap(foldNeed, 10);
        final LinearLayout list = Ui.column(this);
        foldNeed.addView(list);
        rows = new Ui.Row[NEEDS.length];
        for (int i = 0; i < NEEDS.length; ++i) rows[i] = new Ui.Row(this, list, NEEDS[i], "!", roomy());
        auto = toggle(in, t("자동으로 연결", "Connect automatically"), t("기기를 켠 뒤나 연결이 끊긴 뒤 와이파이에서 스스로 연결합니다. 무선 디버깅을 잠깐 켰다가 끕니다.", "Connects by itself over Wi-Fi after the device starts or the connection is lost. Turns wireless debugging on for a moment and off again."), "auto", false);
        auto.setOnCheckedChangeListener((v, c) -> {
            if (filling) return;
            Link.set("auto", c);
            Starter.autoChanged(this, c);
            refresh();
        });

        Ui.section(this, in, t("등록과 권한", "Registration and permissions"));
        final LinearLayout more = Ui.fold(this, in, "rights", t("앱이 가진 권한 보기", "See what the app may do"));
        rights = Ui.text(this, "", 14, Ui.TEXT);
        more.addView(rights);
        Ui.gap(rights, 12);
        withdraw = Ui.button(this, in, t("등록 해제", "Unregister"), false);
        withdraw.setOnClickListener(v -> withdraw());
    }

    /** Ends the registration, and deletes the app's key, too, if that is ticked. After the first alone, the same button offers the second. */
    private void withdraw() {
        final boolean known = Starter.enrolled();
        final LinearLayout in = Ui.column(this);
        final CheckBox key = new CheckBox(this);
        key.setText(t("열쇠도 지우기", "Delete the key, too"));
        Ui.size(key, 16, 1.2f);
        key.setTextColor(Ui.TEXT);
        key.setButtonTintList(Ui.tint());
        key.setMinHeight(Ui.dp(this, 48));
        key.setChecked(!known);
        if (known) in.addView(key);
        final TextView about = Ui.text(this, t("기기가 이 앱을 아예 믿지 않게 합니다. 다시 등록하려면 새로 페어링해야 하고, 그때 '페어링된 기기' 목록에 fg-control 항목이 새로 생깁니다. 지금 목록에 있는 fg-control 항목은 열쇠가 없으면 쓸모없으니, 이어서 열리는 개발자 옵션에서 무선 디버깅 > 페어링된 기기로 가서 지우세요. 지우지 않으면 다시 등록해도 목록이 늘지 않습니다.", "Makes the device stop trusting this app altogether. To register again you have to pair anew, which adds a new fg-control entry to 'Paired devices'. The fg-control entries in the list now are useless without the key, so delete them under Wireless debugging > Paired devices in the developer options, which open next. If the key stays, registering again does not add another entry.").replace("fg-control", Which.KEY), 15, Ui.TEXT);
        in.addView(about);
        if (known) Ui.gap(about, 6);
        Ui.dialogView(this, known ? t("등록을 해제할까요?", "Unregister?") : t("이 앱의 열쇠를 지울까요?", "Delete this app's key?"),
                known ? t("앱이 스스로 다시 연결하지 않게 하고, 시스템 설정 변경과 다른 앱 위에 표시 권한을 돌려줍니다. 연결 프로그램이 지금 돌고 있지 않으면 다음에 연결될 때 돌려줍니다. 지금 연결은 끊지 않지만, 끊기거나 기기를 다시 켜면 이 기기에서 다시 등록하거나 PC의 설치 도구로 다시 연결해야 합니다.", "The app will no longer reconnect by itself, and it gives back the permissions to change system settings and to show over other apps. If the helper is not running now, they are given back at the next connection. The current connection stays, but once it is lost or the device restarts you have to register again on this device or connect with the installer on a PC.") : null,
                in, known ? t("해제", "Unregister") : t("지우기", "Delete"), () -> {
                    final boolean forget = key.isChecked();
                    if (!bg("smoothos-withdraw", () -> {
                        if (known) Starter.withdraw(getApplicationContext());
                        if (forget && !Starter.enrolled()) Starter.forgetKey(getApplicationContext());
                        keyed = Adb.hasKey();
                        if (forget && !keyed) main.post(() -> {
                            try {
                                startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                            } catch (RuntimeException ignored) {  // no such screen: the user finds it in the settings
                            }
                        });
                    })) Toast.makeText(this, t("해제하지 못했습니다. 다시 시도해 주세요.", "Could not unregister. Try again."), Toast.LENGTH_LONG).show();
                }, t("취소", "Cancel"));
    }

    // ---- the app itself ----

    private void app(LinearLayout in) {
        Ui.heading(this, in, t("앱 정보", "About"));
        updNow = Ui.note(this, in, "", 4);
        engineNow = Ui.note(this, in, "", 4);
        check = Ui.button(this, in, t("업데이트 확인", "Check for updates"), false);
        check.setOnClickListener(v -> {
            if (Update.checking || Update.busy) return;  // v0.4.8: rapid repeated taps are ignored (bounded queue is the second guard)
            Update.check(this, onActivity(MainActivity::refresh));
            refresh();
        });
        back = Ui.button(this, in, "", false);
        back.setOnClickListener(v -> {
            Packs.drop(getApplicationContext(), "");
            refresh();
        });
        Ui.note(this, in, t("누를 때만 GitHub에서 새 앱과 새 엔진이 있는지 확인합니다. 엔진은 보간과 기능을 담은 부분이라, 앱을 다시 설치하지 않고 바꿀 수 있습니다. 기기 정보나 사용 기록은 보내지 않습니다.", "Looks on GitHub for a new app and a new engine only when you press it. The engine holds the interpolation and the features, and can be replaced without installing the app again. No device details or usage data are sent."), 8);
        Ui.foldsBar(this, in);  // v0.3.7: expand all / collapse all for this page
        final LinearLayout foldFeed = Ui.fold(this, in, "feedback", t("의견 보내기", "Send feedback"));
        Ui.gap(foldFeed, 10);
        if (!Feedback.FORM.isEmpty()) {
            Ui.note(this, in, t("'로그인 없이 보내기'는 내용을 채운 구글 설문지를 엽니다. 잘 된다는 답도 도움이 됩니다. 답은 만든 사람만 봅니다.", "'Send without signing in' opens a Google form with the details filled in. The form is in Korean, but you can write in English. Hearing that it works helps too. Only the maker of the app sees the answers."), 4);
            Ui.button(this, foldFeed, t("로그인 없이 보내기", "Send without signing in"), true).setOnClickListener(v -> feedback());
        }
        Ui.note(this, foldFeed, t("'GitHub에 알리기'는 내용을 채운 이슈 화면을 브라우저로 엽니다. GitHub 로그인이 필요하고, 직접 등록해야 올라가며 누구나 볼 수 있습니다.", "'Report on GitHub' opens a new issue with the details filled in, in the browser. You need to be signed in to GitHub. It is posted only when you submit it, and then anyone can read it."), 8);
        Ui.button(this, foldFeed, t("GitHub에 알리기", "Report on GitHub"), false).setOnClickListener(v -> tell(true));
        Ui.button(this, foldFeed, t("진단 정보 복사", "Copy diagnostics"), false).setOnClickListener(v -> tell(false));
        Ui.note(this, foldFeed, t("세 버튼 모두 기기, 화면, 앱 설정, 연결 상태, 마지막 보간의 상태와 최근 오류 기록을 담습니다. 와이파이 이름이나 주소, 일련번호, 화면 내용, 게임 이름은 들어가지 않습니다.", "All three contain the device, screen, app settings, connection state, the state of the last interpolation and recent errors, written in Korean. They do not contain Wi-Fi names or addresses, serial numbers, screen content or game names."), 8);
        credits(in);
    }

    /** What this app is built on, inside the app too: whoever only has the APK should not have to look for it on GitHub. */
    private void credits(LinearLayout in) {
        in = Ui.fold(this, in, "credits", t("출처와 라이선스", "Credits and licenses"));
        Ui.gap(in, 10);
        Ui.note(this, in, Lang.s("s_credit_text"), 0);
        // v0.2.0: the built-in engine (SmoothEngine N) and where it comes from, in the app's six languages.
        // v0.2.1: the ? button opens the SmoothEngine 3 glossary term beside the engine note.
        final TextView engineNote = Ui.text(this, Lang.f("s_credit_engine", Packs.builtinNumber()), 14, Ui.TEXT);
        helpRow(in, engineNote, 4, "smoothengine");
        // v0.1.9 (self discovery, qoqoqi Releases): upstream v0.25 files were swapped to engine 3 without a version bump.
        Ui.note(this, in, Lang.s("s_upstream_engine_note"), 4);
        Ui.note(this, in, t("프레임 보간: qoqoqi\n소스가 공개된 앱입니다. 라이선스는 GPL-3.0-or-later이고, 출처를 밝히면 소스를 공개하지 않고도 쓸 수 있는 예외가 있습니다. 보증은 없습니다.", "Frame interpolation by qoqoqi\nThe source is open. The license is GPL-3.0-or-later, with an exception for use without publishing the source if you name where it comes from. There is no warranty."), 0);
        Ui.note(this, in, t("보간 코드와 셰이더는 직접 만들었습니다. 엔진의 큰 구조는 MAKO FG의 공개 문서와, 소스가 공개되지 않은 프로그램을 디컴파일해 본 함수와 단계의 이름, 호출 순서를 참고했습니다. 엔진 DLL의 번호와 연결 방식은 lsfg-vk Android(MIT)를 바탕으로 맞췄습니다. 두 프로젝트와 LSFG의 셰이더는 들어 있지 않습니다.", "The interpolation code and shaders are our own. The overall structure of the engine is informed by MAKO FG: its public documents, and the names and call order of functions and stages seen by decompiling its closed runtime. The numbers and bindings in the engine DLL follow lsfg-vk for Android (MIT). No shaders of either project, or of LSFG, are included."), 8);
        Ui.button(this, in, t("전문 보기", "Read the full texts"), false).setOnClickListener(v -> Ui.list(this, t("출처와 라이선스", "Credits and licenses"),
                new String[]{t("출처 표시 예외", "Attribution exception"), t("함께 쓰는 소프트웨어", "Third-party software (in Korean)"), "GPL-3.0"},
                i -> legal(new String[]{"LICENSE-EXCEPTION.md", "THIRD_PARTY.md", "LICENSE"}[i]), t("닫기", "Close")));
        Ui.button(this, in, t("SmoothOS 소스 보기", "Open SmoothOS source"), false).setOnClickListener(v -> openUrl("https://github.com/" + Update.REPO));
        Ui.button(this, in, t("원본 소스 보기", "Open upstream source"), false).setOnClickListener(v -> openUrl("https://github.com/qoqoqi/android-frame-interpolation"));
    }

    private void legal(String name) {
        String s;
        try (java.io.InputStream f = getAssets().open("legal/" + name)) {
            s = new String(Pack.read(f, 1 << 20), java.nio.charset.StandardCharsets.UTF_8);  // v0.1.9: InputStream.readAllBytes is API 33 (minSdk 31)
        } catch (java.io.IOException e) {
            s = t("읽지 못했습니다: ", "Could not read it: ") + e.getMessage();
        }
        Ui.dialog(this, name, s, t("닫기", "Close"), null, null);
    }

    /** Shows what would go into the feedback form, then opens it filled in. Google gets it when the form opens, so this asks first. */
    private void feedback() {
        if (!bg("smoothos-feedback", () -> {
            final String r = Starter.report(getApplicationContext());
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Ui.dialog(this, t("이 내용을 채워 설문지를 열까요?", "Open the form with this filled in?"),
                        t("설문지가 열릴 때 아래 내용이 구글로 전달됩니다. 답은 설문지에서 제출을 눌러야 들어갑니다.\n\n", "When the form opens, the content below goes to Google. It counts as an answer only when you submit the form. It is written in Korean for the maker of the app: device, screen, app settings, connection state and recent errors.\n\n") + r,
                        t("열기", "Open"), () -> {
                            String said = "";
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Feedback.address(Feedback.FORM, Feedback.DEVICE, Feedback.DIAG,
                                        versions(), r, afterLast(r)))));
                            } catch (ActivityNotFoundException e) {
                                said = t("브라우저가 없습니다.", "No browser found.");
                            } catch (java.io.IOException e) {  // packing into memory: cannot happen
                                said = t("설문지를 열지 못했습니다: ", "Could not open the form: ") + e.getMessage();
                            }
                            if (!said.isEmpty()) Toast.makeText(this, said, Toast.LENGTH_LONG).show();
                        }, t("취소", "Cancel"));
            });
        })) Toast.makeText(this, t("진단 정보를 만들지 못했습니다.", "Could not build the diagnostics."), Toast.LENGTH_LONG).show();
    }

    /** Copies the diagnostics and, for `issue`, opens the form for a new issue filled in with them. Nothing is sent from here. */
    private void tell(boolean issue) {
        if (!bg("smoothos-tell", () -> {
            final String r = Starter.report(getApplicationContext());
            final Uri to = issue ? form(r) : null;
            main.post(() -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(t("진단 정보", "Diagnostics"), r));
                // It is for pasting once, not for keeping: clear it later if it is still ours.
                main.postDelayed(() -> {
                    final ClipboardManager cm = getSystemService(ClipboardManager.class);
                    final ClipData clip = cm.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0 && r.equals(String.valueOf(clip.getItemAt(0).getText()))) cm.clearPrimaryClip();
                }, 10 * 60 * 1000);
                String said = issue ? t("전체 기록을 복사해 두었습니다. 진단 정보 칸이 비었거나 앞부분이 빠졌으면 붙여 넣으세요.", "The full log has been copied. Paste it if the diagnostics field is empty or its beginning is missing.") : t("복사했습니다.", "Copied.");
                try {
                    if (issue) startActivity(new Intent(Intent.ACTION_VIEW, to));
                } catch (ActivityNotFoundException e) {
                    said = t("브라우저가 없습니다. 진단 정보를 복사했습니다.", "No browser found. The diagnostics have been copied.");
                }
                Toast.makeText(this, said, Toast.LENGTH_LONG).show();
            });
        })) Toast.makeText(this, t("진단 정보를 만들지 못했습니다.", "Could not build the diagnostics."), Toast.LENGTH_LONG).show();
    }

    /** What the maker needs to know first. In Korean, as the whole report. */
    private String versions() {
        return Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + ", 앱 " + (Which.EDITION.equals("general") ? "" : Which.EDITION.toUpperCase(java.util.Locale.ROOT) + " ") + Update.installed(this) + ", " + Packs.label();
    }

    /** Just past the Starter.LAST marker, or the end of the report when the marker is missing (never -1 + length). */
    private static int afterLast(String report) {
        final int at = report.indexOf(Starter.LAST);
        return at < 0 ? report.length() : at + Starter.LAST.length();
    }

    private Uri form(String report) {
        final int log = afterLast(report);
        final String head = report.substring(0, log);
        String tail = report.substring(log), cut = "";
        for (; ; ) {  // GitHub forgets a longer one while the user logs in: the oldest lines go first
            final Uri u = Uri.parse("https://github.com/WaraGe/SmoothOS/issues/new").buildUpon()
                    // v0.2.1 (self discovery, upstream CHANGELOG 0.25): the issue title also names the engine in use.
                    // v0.2.2 audit: the title and the unmasked device line are masked like the report (Vrr.mask once).
                    .appendQueryParameter("title", Vrr.mask("SmoothOS " + Update.installed(this) + " (" + Packs.label() + ") · " + Build.MODEL + ": "))
                    .appendQueryParameter("body", Vrr.mask(versions()) + "\n\n" + head + cut + tail).build();
            final int line = tail.indexOf('\n');
            if (u.toString().length() < 4500 || line < 0) return u;
            tail = tail.substring(line + 1);
            cut = "(앞부분 생략)\n";
        }
    }

    /** The app is usually open already when the PC tool asks: then the request comes here and not to onCreate. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        wake(i);
    }

    /**
     * The PC tool starts this activity to register, but it is exported, so any app can send the same intent. The extra
     * is only a wake-up: whether registration may start is decided by the token file the tool wrote over adb shell
     * (Starter.wakeEnroll), never by the intent itself.
     */
    private void wake(Intent i) {
        if (i == null) return;
        final String sc = Vrr.shortcutOf(i.getStringExtra(Shortcuts.EXTRA));
        i.removeExtra(Shortcuts.EXTRA);
        if (!sc.isEmpty()) wakeShortcut(sc);
        if (!i.hasExtra("enroll")) return;
        i.removeExtra("enroll");
        Starter.wakeEnroll(getApplicationContext());
    }

    /**
     * App shortcut targets (v0.0.5). MainActivity is exported, so the extra is whitelisted (Vrr.shortcutOf) and
     * every target is either navigation or asks the user first.
     */
    private void wakeShortcut(String sc) {
        if (Vrr.SC_DIAG.equals(sc)) {
            go(SMOOTH);
            if (ColorOs.diag == null || ColorOs.diag.isEmpty()) {
                copyDiagAfterReread = true;
                reread();
            } else {
                copy(Lang.s("s_diag_copied"), ColorOs.diag);
            }
            return;
        }
        if (Vrr.SC_REAPPLY.equals(sc)) {
            go(SMOOTH);
            final int n = ColorOs.appRates(this).size();
            if (n == 0) {
                Toast.makeText(this, Lang.s("s_preset_none"), Toast.LENGTH_LONG).show();
                return;
            }
            Ui.dialog(this, Lang.s("s_sc_reapply_q"), Lang.f("s_sc_reapply_msg", n), Lang.s("s_ok"),
                    () -> act(() -> ColorOs.reapplyPresets(getApplicationContext())), Lang.s("s_cancel"));
            return;
        }
        if (Vrr.SC_SMOOTH.equals(sc)) go(SMOOTH);
    }

    private Switch toggle(LinearLayout into, String s, String about, String key, boolean on) {
        final Switch w = Ui.toggle(this, into, s, about, on);
        w.setOnCheckedChangeListener((v, c) -> {
            if (filling) return;
            Link.set(key, c);
            refresh();
        });
        return w;
    }

    // ---- how things stand, once a second while the app is open ----

    @Override
    protected void onResume() {
        super.onResume();
        Starter.tidyWireless(this);
        Starter.checkRevoke(this);
        bg("smoothos-key", () -> keyed = Adb.hasKey());
        if (!Link.alive() && !Starter.busy) Starter.schedule(this);
        if (!smoothStarted) {
            smoothStarted = true;
            // v0.1.7 audit: if the start is refused, let the next resume try again instead of leaving it latched.
            if (!bg("smoothos-init", () -> {
                ColorOs.checkRoot(true);
                ColorOs.checkReboot(getApplicationContext(), System.currentTimeMillis(), SystemClock.elapsedRealtime(), ColorOs.bootId());
                ColorOs.diagnose(getApplicationContext());
                main.post(this::refresh);
            })) smoothStarted = false;
        }
        // v0.1.2: re-check which saved packages are still installed once per resume (app list labels refresh on the next tick)
        appInstalled.clear();
        appLabels.clear();
        // v0.6.5 (설치 상태 캐시 수명주기): one PackageInfo read per resume — the installed signer · fingerprints ·
        // versionCode · waiting-APK caches are dropped when the package's lastUpdateTime changes.
        Update.refreshInstalledState(this);
        maybeUpdatePopup();
        poll.run();
    }

    private boolean popupTried;

    /** SmoothOS: on launch, asks GitHub Releases when the popup is on, and tells the user once per version. */
    private void maybeUpdatePopup() {
        if (popupTried || !Update.popupOn(this)) return;
        popupTried = true;
        // v0.4.7: the callback holds this Activity only through a WeakReference and does nothing after it is gone.
        Update.check(this, onActivity(MainActivity::afterLaunchUpdateCheck));
    }

    /** v0.4.7: the Update.check callback of the launch popup (runs only while this Activity is alive). */
    private void afterLaunchUpdateCheck() {
        final String v = Update.newest(this);
        if (v == null) {
            refresh();
            return;
        }
        if (v.equals(Link.prefs.getString("popupSeen", ""))) {
            refresh();
            return;
        }
        showUpdateDialog(v);  // v0.4.3: collapsed summary / expandable full notes, APK size and key fingerprints
    }

    /**
     * v0.4.7: binds an Update.check callback weakly to this Activity. Update keeps the callback in its static
     * afterCheck queue and runs it from a worker result, so a callback that captured `this` strongly could keep a
     * destroyed Activity alive or call into it (refresh / a dialog) after rotation, finish or a theme rebuild.
     * Vrr.weakRunnable holds only a WeakReference and skips work once the Activity is finishing or destroyed; the
     * Consumer (a method reference or a lambda that does not capture `this`) keeps the reference weak.
     */
    private Runnable onActivity(java.util.function.Consumer<MainActivity> work) {
        return Vrr.weakRunnable(this, a -> !a.isFinishing() && !a.isDestroyed(), work);
    }

    /**
     * v0.4.3: the new-version dialog. Long release notes collapse to a one-line summary (UpdateFeed.notesSummary)
     * and expand on request (UpdateFeed.notesFull; the open state stays in prefs); short notes never show a toggle.
     * The APK size in decimal KB/MB (Vrr.formatApkSize) and the short signing-key fingerprints of the installed app
     * and of a downloaded APK (Vrr.shortFingerprint) sit under the notes.
     * v0.4.4 (cross-patch with PadCTS v1.3.4 / PayCal v0.4.8 / PadFont v1.3.2): [Open release page], [Copy address]
     * and [Share] sit in two action rows on wide screens (three buttons in one 600 dp row cut long labels), the
     * downloaded APK's SHA-256 (Update.pendingApkSha, strict 64-hex through Vrr.isSha256Hex) is shown short with a
     * collapsible full-digest toggle, and the size line only prints a plausible value (Vrr.formatApkSize: 0,
     * negative or over MAX_APK_BYTES is hidden).
     */
    private void showUpdateDialog(final String v) {
        final String raw = Link.prefs.getString("latestNotes", "");
        final boolean collapsible = UpdateFeed.notesCollapsible(raw);
        final boolean expanded = collapsible && Link.prefs.getBoolean("updateNotesOpen", false);
        final String notes = expanded ? UpdateFeed.notesFull(raw) : UpdateFeed.notesSummary(raw);
        final StringBuilder msg = new StringBuilder(Lang.f("s_update_new", v));
        if (!notes.isEmpty()) msg.append("\n\n").append(notes);
        final String sizeText = Vrr.formatApkSize(Update.latestApkSize(this));
        if (!sizeText.isEmpty()) msg.append("\n").append(Lang.f("s_update_apk_size", sizeText));
        final String fp = Update.installedSigner(this);
        if (!fp.isEmpty()) msg.append("\n").append(Lang.f("s_update_signer", fp));
        // v0.6.5 audit: the waiting APK's signer, SHA-256, metadata and block decision all read the waiting file's own
        // version (pendingVersion), not the latest tag v, so a waiting file that differs from v shows its own values.
        final String pendingVersion = Update.pendingApkVersion(this);
        final String pendingFileVersion = pendingVersion.isEmpty() ? v : pendingVersion;
        final String pendingFp = Update.pendingApkSigner(this, pendingFileVersion);
        if (!pendingFp.isEmpty()) msg.append("\n").append(Lang.f("s_update_pending_signer", pendingFp));
        final String pendingSha = Update.pendingApkSha(this, pendingFileVersion);
        final boolean shaOpen = !pendingSha.isEmpty() && Link.prefs.getBoolean("updateShaOpen", false);
        if (!pendingSha.isEmpty()) msg.append("\n").append(Lang.f("s_update_apk_sha", shaOpen ? pendingSha : Vrr.shortSha(pendingSha)));
        // v0.6.3 (PadCTS v1.3.23 parity): the waiting APK's manifest metadata (versionCode · minSdk) and an advance
        // notice when it cannot install on this device (minSdk above the device API) or changes nothing (same versionCode).
        // v0.6.4 audit: read the metadata of the waiting APK itself (pendingVersion), not of the latest tag v, so a
        // waiting file that differs from v is judged by its own manifest values.
        final Update.PendingMeta pblockMeta = Update.pendingApkMeta(this, pendingVersion);
        final String pmetaLine = pblockMeta == null ? "" : UpdateHistory.pendingMetaLine(pblockMeta.versionCode, pblockMeta.minSdk);
        if (!pmetaLine.isEmpty()) msg.append("\n").append(Lang.f("s_update_apk_meta", pmetaLine));
        final String pnotice = pblockMeta == null ? "" : UpdateHistory.pendingCompatNotice(pblockMeta.minSdk, pblockMeta.versionCode,
                Build.VERSION.SDK_INT, Update.installedVersionCode(this));
        if (!pnotice.isEmpty()) msg.append("\n").append(pnotice);
        // v0.6.4 (PayCal v0.6.9 parity): the install button state shares the pre-install decision — a blocked
        // waiting APK (InstallCheck reason · minSdk above this device · same versionCode) names the reason, points
        // at [파일 지우기] and disables [받아서 설치] instead of starting a download/install that cannot work.
        final String blockReason = Update.installBlockedReason(this, pendingVersion);
        final String installBlock = UpdateHistory.pendingInstallBlock(blockReason,
                pblockMeta == null ? 0 : pblockMeta.minSdk, pblockMeta == null ? 0L : pblockMeta.versionCode,
                Build.VERSION.SDK_INT, Update.installedVersionCode(this));
        final String pblock = UpdateHistory.pendingInstallBlockNotice(blockReason);
        if (!pblock.isEmpty()) msg.append("\n").append(pblock);
        if (!installBlock.isEmpty()) msg.append("\n").append(UpdateHistory.pendingDeleteHint());
        // v0.4.4: the verified release page of this repository — releasePageUrl falls back to the fixed tag URL, and
        // every open / copy / share re-checks Vrr.isAllowedReleasePageUrl before touching the browser, clipboard or
        // share sheet.
        final String page = Vrr.releasePageUrl(Link.prefs.getString("latestPage", ""), v);
        LinearLayout extra = null;
        final Dialog[] self = new Dialog[1];
        if (collapsible || !pendingSha.isEmpty() || Vrr.isAllowedReleasePageUrl(page) || !installBlock.isEmpty()) {
            extra = Ui.column(this);
            if (collapsible) {
                final Button toggle = Ui.button(this, extra, Lang.s(expanded ? "s_update_notes_less" : "s_update_notes_more"), false);
                toggle.setOnClickListener(w -> {
                    Link.prefs.edit().putBoolean("updateNotesOpen", !expanded).apply();
                    if (self[0] != null) self[0].dismiss();
                    showUpdateDialog(v);
                });
            }
            if (!pendingSha.isEmpty()) {
                final Button shaToggle = Ui.button(this, extra, Lang.s(shaOpen ? "s_update_sha_less" : "s_update_sha_more"), false);
                shaToggle.setOnClickListener(w -> {
                    Link.prefs.edit().putBoolean("updateShaOpen", !shaOpen).apply();
                    if (self[0] != null) self[0].dismiss();
                    showUpdateDialog(v);
                });
            }
            if (Vrr.isAllowedReleasePageUrl(page)) {
                // v0.4.4: two action rows — [릴리스 페이지 열기] full width above [주소 복사] · [공유]. Three buttons in
                // one 600 dp tablet row left about 130 dp of text each and cut long labels; two-up keeps about
                // 216 dp and the full-width row holds the longest label in every language.
                final LinearLayout openRow = Ui.actions(this, extra);
                Ui.gap(openRow, Glass.GAP_GROUP);
                final Button open = Ui.button(this, openRow, Lang.s("s_update_open_page"), false);
                open.setOnClickListener(w -> openReleasePage(page));
                final LinearLayout linkRow = Ui.actions(this, extra);
                Ui.gap(linkRow, Glass.GAP_IN);
                final Button copy = Ui.button(this, linkRow, Lang.s("s_update_copy_url"), false);
                copy.setOnClickListener(w -> {
                    if (Vrr.isAllowedReleasePageUrl(page)) copy(Lang.s("s_update_url_copied"), page);
                });
                final Button share = Ui.button(this, linkRow, Lang.s("s_update_share"), false);
                Ui.sep(share, 8);
                share.setOnClickListener(w -> shareReleasePage(page));
            }
            if (!installBlock.isEmpty()) {
                // v0.6.5: a blocked waiting APK can be deleted right from the popup — the [파일 지우기] shortcut
                // closes this popup and opens the same confirmation dialog the card uses (name · decimal size ·
                // SHA-256 prefix) before Update.deletePendingApk removes the file.
                final LinearLayout deleteRow = Ui.actions(this, extra);
                Ui.gap(deleteRow, Glass.GAP_IN);
                final Button deletePending = Ui.button(this, deleteRow, Lang.s("s_dl_delete_btn"), false);
                deletePending.setContentDescription(Lang.s("s_dl_delete_a11y"));
                deletePending.setOnClickListener(w -> {
                    if (self[0] != null) self[0].dismiss();
                    confirmDeletePendingApk();
                });
            }
        }
        if (!installBlock.isEmpty()) {
            // v0.6.4: the waiting APK cannot be installed on this device — the primary button stays visibly disabled.
            self[0] = Ui.dialogViewPrimaryDisabled(this, Lang.s("s_update_q"), msg.toString(), extra,
                    Lang.s("s_update_blocked_btn"), Lang.s("s_update_later"));
            return;
        }
        self[0] = Ui.dialogView(this, Lang.s("s_update_q"), msg.toString(), extra, Lang.s("s_update_now"), () -> {
            Link.prefs.edit().putString("popupSeen", v).apply();
            Update.clearDialogToggles(this);  // v0.4.6: popup seen = install starts; old notes/SHA open states do not carry over
            Update.install(getApplicationContext());
            refresh();
        }, Lang.s("s_update_later"));
    }

    /**
     * v0.4.4 (PadCTS v1.3.4 / PayCal v0.4.8 / PadFont v1.3.2 cross-patch): opens the verified release page in the
     * browser — only a URL passing Vrr.isAllowedReleasePageUrl is opened. With no browser the address is copied to the
     * clipboard with the copied toast; never throws out of the dialog.
     */
    private void openReleasePage(final String url) {
        if (!Vrr.isAllowedReleasePageUrl(url)) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException | SecurityException e) {
            copy(Lang.s("s_update_url_copied"), url);
        }
    }

    /** v0.4.4: shares the verified release page address (ACTION_SEND chooser); no share target copies it instead. */
    private void shareReleasePage(final String url) {
        if (!Vrr.isAllowedReleasePageUrl(url)) return;
        final Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, url);
        try {
            startActivity(Intent.createChooser(send, Lang.s("s_update_share_chooser")));
        } catch (ActivityNotFoundException | SecurityException e) {
            copy(Lang.s("s_update_url_copied"), url);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(poll);
        captureNumDrafts();  // v0.4.0: a draft typed before leaving the app survives the pause (and a kill in the background)
        captureTextDrafts();  // v0.4.2: package-name and app-search texts survive the pause (and a kill in the background)
        captureUpdateFilter();  // v0.5.1: the chosen update-history filter chip survives the pause and a kill
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            refresh();
            main.postDelayed(this, 1000);
        }
    };

    private void refresh() {
        final boolean known = Starter.enrolled(), again = Starter.forgotten() || known && !Starter.allowed(this);
        final RecoveryStep recovery = Recovery.step(this);
        final boolean live = recovery == RecoveryStep.LIVE;
        final Bundle s = Link.alive() ? Link.statusCached(this::refresh) : null;  // fetched off the main thread; refresh again when it lands (v0.2.9: only a live broker's status)
        final Bundle told = s == null ? null : s.getBundle("said"), said = told == null ? new Bundle() : told;
        filling = true;  // the tile may have changed it
        for (int i = 0; i < MODES.length; ++i) if (MODES[i] == Link.mode()) mode.check(MODE + i);
        window.check(WINDOW + Link.window());
        auto.setChecked(known && !again && Link.auto());
        final Choices can = Packs.choices();
        lists(can);
        fill(can);
        fillGamePresets();  // v1.1.0: per-game preset rows (no-op unless games, presets or language changed)
        filling = false;

        // home
        final Set<String> chosen = Link.games();
        Ui.say(modeAbout, Link.mode() == Broker.OFF ? t("보간하지 않습니다.", "No interpolation.") : Link.mode() == Broker.ON ? t("영상과 다른 앱에서도 켜집니다.", "Also on for video and other apps.")
                : chosen.isEmpty() ? t("아직 고른 게임이 없습니다. 아래에서 고르세요.", "No games chosen yet. Choose them below.") : t("고른 게임이 앞에 오면 켜지고, 나가면 꺼집니다.", "Turns on when a chosen game is in front and off when you leave it."));
        Ui.say(games, chosen.isEmpty() ? t("게임 고르기", "Choose games") : t("게임 고르기 (", "Choose games (") + chosen.size() + ")");
        icons(chosen);
        news();
        Ui.show(help, !live);
        if (!live) help(recovery, again);
        advise(live, known && !again);
        // v0.3.5: the one filled primary CTA is the hero button (120Hz 적용 / 지금 연결); Home's buttons stay flat.
        Ui.look(connect, false);
        Ui.look(update, false);

        // the state, in view on every page
        if (!live) {
            frames.set(false, false);
            switch (recovery) {
                case BUSY: say(t("연결하는 중", "Connecting"), Starter.step.isEmpty() ? t("몇 초 걸립니다.", "This takes a few seconds.") : Starter.step, Ui.TEXT); break;
                case REGISTER: say(t("연결 안 됨", "Not connected"), again ? t("다시 등록하세요.", "Register again.") : t("먼저 한 번 등록하세요.", "Register once first."), Ui.WARN); break;
                case USB: say(t("연결 안 됨", "Not connected"), t("USB 디버깅을 켜세요.", "Turn on USB debugging."), Ui.WARN); break;
                case WIFI: say(t("연결 안 됨", "Not connected"), Link.auto() ? t("와이파이에 연결되면 자동 연결을 시도합니다.", "Will try to connect once Wi-Fi is connected.") : t("와이파이에 연결한 뒤 지금 연결을 누르세요.", "Connect to Wi-Fi, then press Connect now."), Ui.WARN); break;
                default: say(t("연결 안 됨", "Not connected"), Starter.problem.isEmpty() ? t("'지금 연결'을 누르세요.", "Press 'Connect now'.") : Starter.problem, Ui.WARN); break;
            }
        } else if (s == null) {
            frames.set(true, false);
            say(t("연결됨", "Connected"), t("보간 상태 확인 중", "Checking the interpolation"), Ui.TEXT);
        } else if (!s.getBoolean("running")) {
            frames.set(true, false);
            final String why = Lang.told(s.getString("message", ""));
            if (Link.mode() == Broker.OFF) say(t("꺼짐", "Off"), t("연결되어 있습니다.", "Connected."), Ui.TEXT);
            else if (!why.isEmpty()) say(t("켜지 못함", "Could not turn on"), why, Ui.WARN);
            else if (Link.mode() == Broker.ON) say(t("켜는 중", "Turning on"), "", Ui.TEXT);
            else say(t("대기 중", "Waiting"), chosen.isEmpty() ? t("아직 고른 게임이 없습니다.", "No games chosen yet.") : t("고른 게임을 켜면 시작합니다.", "Starts when you open a chosen game."), Ui.TEXT);
        } else {
            final String stat = s.getString("stat", "");
            final String hot = told("\n", said.getString("say", ""));
            final double in = Link.number(stat, "in_fps"), out = Link.number(stat, "out_fps");
            final boolean rest = Link.number(stat, "rest") == 1;
            frames.set(true, !rest);
            if (rest) say(t("쉬는 중", "Resting"), t("화면이 이미 부드러워서 보간하지 않습니다.", "The picture is already smooth, so nothing is added.") + hot, Ui.TEXT);
            else if (in >= 10) say(String.format(Locale.ROOT, "%.0f → %.0f fps", in, out), String.format(Locale.ROOT, t("보간 중. 화면 지연 %.0f ms, 늦은 프레임 %.1f%%", "Interpolating. Latency %.0f ms, late frames %.1f%%"),
                    Link.number(stat, "stamp_to_real_ms"), Link.number(stat, "late")) + hot, Ui.ACCENT);
            else say(t("켜짐", "On"), t("화면이 움직이면 보간합니다.", "Interpolates when the picture moves.") + hot, Ui.ACCENT);
        }

        // lab
        engine(live && s != null ? s.getString("engine", "") : null);
        notes(said, live);

        // connection
        Ui.say(dropped, (live ? t("연결되어 있습니다.", "Connected.") : recovery == RecoveryStep.BUSY ? t("연결하는 중입니다.", "Connecting.") : t("연결되어 있지 않습니다.", "Not connected.")) + (Link.prefs.contains("droppedAt") ? t(" 마지막 끊김: ", " Last lost: ") + Lang.told(Starter.dropped()) + "." : ""));
        Ui.show(reconnect, !live);
        Ui.say(reconnect, recoveryButton(recovery));
        reconnect.setEnabled(recovery != RecoveryStep.BUSY);
        Ui.show(pcFallback, !live && recovery != RecoveryStep.BUSY);
        for (int i = 0; i < rows.length; ++i) {
            final boolean of = NEEDS[i] != Health.Need.KEY && NEEDS[i] != Health.Need.BATTERY || known;  // both only matter to a registration
            Ui.show(rows[i], of);
            if (of) rows[i].set(Health.of(this, NEEDS[i], live), "!");
        }
        Ui.show(auto, known && !again);
        Ui.show(withdraw, known || keyed);
        Ui.say(withdraw, known ? t("등록 해제", "Unregister") : t("남은 열쇠 지우기", "Delete the remaining key"));
        withdraw.setEnabled(!Starter.busy);
        Ui.say(rights, String.join("\n\n",
                right(t("보간 프로그램 (adb 권한)", "Interpolation helper (adb rights)"), live, t("화면을 읽고 보간한 화면을 띄웁니다. 이 앱의 요청만 받고, 기기를 끄거나 앱을 지우면 끝납니다. USB 디버깅이 꺼지거나 다시 시작되어도 끝납니다.", "Reads the screen and shows the interpolated picture. It only takes requests from this app and ends when you turn the device off or remove the app. It also ends when USB debugging is turned off or restarts.")),
                right(t("자동 연결용 adb 열쇠", "adb key for automatic connection"), known || keyed, t("adb로 할 수 있는 일을 모두 할 수 있는 강한 열쇠입니다. 이 앱은 정해 둔 몇 가지 명령(설정 변경 권한 받기, 보간 프로그램 시작, 그 기록 읽기)에만 씁니다. 안드로이드 키 저장소에 있어 파일로 꺼낼 수 없습니다.", "A powerful key that can do everything adb can do. This app uses it only for a few fixed commands (getting the permission to change settings, starting the helper, reading its log). It is in the Android Keystore and cannot be taken out as a file.")),
                right(t("시스템 설정 변경", "Change system settings"), Starter.allowed(this), t("자동으로 연결할 때 무선 디버깅을 잠깐 켰다 끄는 데 씁니다.", "Used to turn wireless debugging on and off again when connecting automatically.")),
                right(t("다른 앱 위에 표시", "Show over other apps"), Settings.canDrawOverlays(this), t("프레임 표시창을 손가락으로 옮기는 데 씁니다.", "Used so that you can move the frame rate window with a finger.")),
                right(t("네트워크", "Network"), true, t("이 기기의 adb에 접속하고, '업데이트 확인'이나 업데이트 버튼을 누를 때만 GitHub에서 새 버전을 확인하고 받는 데만 씁니다. 화면이나 정보를 밖으로 보내지 않습니다.", "Used only to connect to adb on this device and, when you press 'Check for updates' or an update button, to look up and download a new version from GitHub. Neither the picture nor any information is sent out."))));

        refreshSmooth();

        // v0.3.5 hero: current refresh rate (or the waiting state), one-line summary (battery temperature · active
        // mode · boot mode) and the one filled primary action (120Hz 적용 while connected, 지금 연결 otherwise).
        heroLive = live;
        final Vrr.ActiveMode amNow = ColorOs.activeMode;
        final String heroStr;
        if (!live) {
            heroStr = recovery == RecoveryStep.BUSY ? Lang.s("s_hero_connecting") : Lang.s("s_hero_wait");
        } else if (amNow != null && amNow.parsed && amNow.hz > 0f) {
            heroStr = String.format(Locale.ROOT, "%.0f Hz", amNow.hz);
        } else if (ColorOs.hz > 0f) {
            heroStr = String.format(Locale.ROOT, "%.0f Hz", ColorOs.hz);
        } else {
            heroStr = Lang.s("s_hero_unknown");
        }
        Ui.say(hero, heroStr);
        hero.setTextColor(Ui.TEXT);
        final float batteryC = ColorOs.readBatteryTempC(this);
        final String batteryTxt = Float.isNaN(batteryC) || Float.isInfinite(batteryC) || batteryC < -50f || batteryC > 150f
                ? "\u2014" : String.format(Locale.ROOT, "%.1f \u00B0C", batteryC);
        final String activeTxt = amNow != null && amNow.parsed ? amNow.text()
                : ColorOs.hz > 0f ? String.format(Locale.ROOT, "%.0f Hz", ColorOs.hz) : Lang.s("s_unknown");
        final boolean rootedNow = ColorOs.rootChecked && ColorOs.rootOk;
        Ui.say(summary, Lang.f("s_hero_summary", Lang.f("s_hero_battery", batteryTxt), Lang.f("s_hero_active", activeTxt),
                Lang.s(rootedNow ? "s_hero_root" : "s_hero_stock")));
        // v0.3.6: only real states become badges — a recorded reboot lost the saved presets, thermal auto-pause is
        // on, Android power saving is on, or the battery is under the 15 % automatic re-vote floor while not charging.
        final ColorOs.BatteryInfo batteryInfo = ColorOs.readBatteryInfo(this);
        final int needReapply = ColorOs.presetsNeedReapply(this);
        final String badges = Vrr.heroBadges(needReapply,
                ColorOs.thermalPausedNow(this, Link.prefs.getBoolean("thermalPause", false), batteryC),
                batteryInfo.powerSave, batteryInfo.level, batteryInfo.charging);
        Ui.show(heroBadges, !badges.isEmpty());
        if (!badges.isEmpty()) Ui.say(heroBadges, badges);
        // v0.3.7: the pill is one-tap re-apply while a re-apply is really needed; otherwise it stays a plain pill.
        final boolean badgeAction = needReapply > 0;
        Ui.statusBadgeAction(heroBadges, badgeAction);
        // v0.3.9: the pill's TalkBack text also carries the power-saving caution (60 Hz cap · automatic re-vote paused)
        // while the '절전 중' badge is shown; with nothing to say it is cleared (null).
        final String badgeDesc = badges.isEmpty() ? null
                : Vrr.heroBadgeDescription(badges, badgeAction ? Lang.s("s_badge_reapply_action") : "", batteryInfo.powerSave, Lang.s("s_badge_powersave_caution"));
        final CharSequence wasDesc = heroBadges.getContentDescription();
        if (badgeDesc == null ? wasDesc != null : !badgeDesc.contentEquals(wasDesc)) heroBadges.setContentDescription(badgeDesc);
        heroCta.setText(live ? Lang.s("s_hero_apply") : recoveryButton(recovery));
        final boolean ctaOn = live ? !ColorOs.busy && !acting : recovery != RecoveryStep.BUSY && !Starter.busy;
        heroCta.setEnabled(ctaOn);
        heroCta.setAlpha(ctaOn ? 1f : .5f);

        // app
        check.setEnabled(!Update.checking && !Update.busy);
        Ui.say(check, Update.checking ? t("확인하는 중", "Checking") : t("업데이트 확인", "Check for updates"));
        final String appHistory = UpdateHistory.historyCard(Update.checkHistory(), updFilterSel);  // v0.5.0: same filter chip as the update card
        final String appDownload = UpdateHistory.downloadHistoryBlock(Update.downloadHistory(), dlFilterSel);  // v0.5.2: same filter chip as the update card
        final String appInstall = Update.installResultLine();  // v0.4.6: last install result on the app card
        Ui.say(updNow, t("지금 쓰는 버전 ", "Installed version ") + Update.installed(this) + (Update.checking ? "" : Update.checked.equals("same") ? t(". 최신 버전입니다.", ". This is the newest version.")
                : Update.checked.equals("offline") ? t(". 확인하지 못했습니다. 인터넷 연결이나 광고 차단, VPN을 확인하세요. 까닭: ", ". Could not check. Please check the internet connection, ad blockers and VPN. Reason: ") + UpdateHistory.reasonText(Update.why) : Update.checked.equals("newer") && (Update.newest(this) != null || Packs.offer() != null) ? t(". 새 버전이 있습니다. 홈에서 업데이트하세요.", ". There is a new version. Update on the Home page.") : "")
                + (appHistory.isEmpty() ? "" : "\n" + appHistory) + (appDownload.isEmpty() ? "" : "\n" + appDownload)
                + (appInstall.isEmpty() ? "" : "\n" + appInstall));
    }

    /** Not connected: the one thing to do next, first. */
    private void help(RecoveryStep step, boolean again) {
        final Health.Item usb = Health.of(this, Health.Need.USB), wifi = Health.of(this, Health.Need.WIFI);
        switch (step) {
            case BUSY:
                Ui.say(helpTitle, t("연결하는 중", "Connecting"));
                Ui.say(helpHow, Starter.step.isEmpty() ? t("몇 초 걸립니다.", "This takes a few seconds.") : Starter.step);
                break;
            case REGISTER:
                Ui.say(helpTitle, again ? t("다시 등록해야 합니다", "You need to register again") : t("처음 한 번 등록하세요", "Register once"));
                Ui.say(helpHow, again ? t("등록이 풀렸거나 권한이 온전하지 않습니다. 다시 등록하세요.", "The registration is gone or a permission is missing. Register again.") : t("PC 없이 이 기기에서 등록할 수 있습니다. 와이파이가 필요합니다.", "You can register on this device without a PC. Wi-Fi is needed."));
                break;
            case USB:
                Ui.say(helpTitle, t("USB 디버깅을 켜세요", "Turn on USB debugging"));
                Ui.say(helpHow, t("USB 디버깅이 꺼져 있으면 연결이 유지되지 않습니다. 개발자 옵션에서 켜 주세요.", "The connection does not last while USB debugging is off. Turn it on in the developer options."));
                break;
            case WIFI:
                Ui.say(helpTitle, t("와이파이에 연결하세요", "Connect to Wi-Fi"));
                Ui.say(helpHow, Link.auto() ? t("와이파이에 연결되면 앱이 자동 연결을 시도합니다. 와이파이가 없으면 USB로 PC의 설치 도구를 이용하세요.", "The app will try to connect once Wi-Fi is connected. Without Wi-Fi, use the installer on a PC over USB.")
                        : t("와이파이에 연결한 뒤 지금 연결을 누르세요. 와이파이가 없으면 USB로 PC의 설치 도구를 이용하세요.", "Connect to Wi-Fi, then press Connect now. Without Wi-Fi, use the installer on a PC over USB."));
                break;
            default:
                Ui.say(helpTitle, t("다시 연결하기", "Connect again"));
                Ui.say(helpHow, Link.auto() ? t("앱이 자동 연결을 시도합니다. 바로 하려면 아래를 누르세요.", "The app will try to connect by itself. Press below to do it right away.") : t("자동 연결이 꺼져 있습니다. 아래를 눌러 연결하세요.", "Automatic connection is off. Press below to connect."));
                break;
        }
        helpUsb.set(usb, "!");
        helpWifi.set(wifi, "!");
        // The primary action already opens the corresponding settings; show other missing prerequisites only.
        Ui.show(helpUsb, step == RecoveryStep.REGISTER && !usb.ok);
        Ui.show(helpWifi, (step == RecoveryStep.REGISTER || step == RecoveryStep.USB) && !wifi.ok);
        Ui.say(connect, recoveryButton(step));
        Ui.show(connect, step != RecoveryStep.BUSY);
        connect.setEnabled(step != RecoveryStep.BUSY);
        Ui.show(viaPc, step != RecoveryStep.BUSY);
    }

    /** Connected, but it will not last: said before it breaks, because in a game nobody can do anything about it. */
    private void advise(boolean connected, boolean known) {
        final long now = System.currentTimeMillis(), until = known ? Starter.expires(this) : 0;
        final boolean soon = until > 0 && Policy.daysLeft(until, now) <= 3;
        final boolean on = connected && (!known || soon) && now - Link.prefs.getLong("adviceHidden", 0) > Policy.DAY;
        Ui.show(advice, on);
        if (!on) return;
        final Health.Need need = known ? Health.Need.KEY : Health.Need.REGISTERED;
        final Health.Item i = Health.of(this, need);
        Ui.say(adviceTitle, known ? t("등록이 곧 풀립니다", "The registration will expire soon") : t("이 연결은 끊기면 돌아오지 않습니다", "This connection will not come back once lost"));
        Ui.say(adviceHow, known ? i.about : t("기기를 다시 켜거나 USB 상태가 바뀌면 끊길 수 있습니다. 이 기기에 등록해 자동 연결을 켜 두면 와이파이에서 PC 없이 다시 연결할 수 있습니다.", "It can be lost when the device restarts or the USB state changes. If you register on this device and leave automatic connection on, it can connect again over Wi-Fi without a PC."));
        Ui.say(adviceFix, i.button);
        adviceFix.setOnClickListener(v -> Health.fix(this, need));
    }

    private void news() {
        final String v = Update.newest(this);
        final News.Engine e = Packs.offer();
        Ui.show(fresh, v != null || e != null);
        if (v == null) {
            if (e == null) return;
            Ui.say(freshTitle, named(e));
            Ui.say(freshHow, !Packs.problem.isEmpty() ? Packs.problem : t(e.korean, e.english) + "\n" + t("앱을 다시 설치하지 않고 엔진만 바꿉니다. 보간 중이면 잠깐 멈췄다가 다시 시작합니다. 설정은 그대로 남습니다.", "Only the engine is replaced, without installing the app again. A running interpolation stops for a moment and starts again. Settings are kept."));
            Ui.say(update, Packs.busy ? t("받는 중", "Downloading") : t("지금 업데이트", "Update now"));
            update.setEnabled(!Packs.busy);
            return;
        }
        Ui.say(freshTitle, t("새 버전 ", "New version ") + v);
        final boolean waiting = Update.waiting();
        final Update.Snapshot snap = Update.snapshot();  // v0.5.4: percent and try number from one immutable read
        final String downloading = progressText(snap);
        final String installLine = Update.installResultLine();  // v0.4.6: the last install result (success/cancel/refused/failure)
        final String downloadLine = Update.downloadHistoryBlock();  // v0.5.1: recent download history (last 3) + 403/429 trend (home card has no filter chips)
        // v0.5.5: the progress line is its own polite live region; the note keeps the hint, history and install result.
        final String hint = waiting ? t("설치 창에서 업데이트를 누르세요. 창이 안 보이면 아래 버튼으로 다시 엽니다.", "Press Update in the install window. If you cannot see it, open it again with the button below.") : t("GitHub에서 받은 뒤 안드로이드가 설치할지 묻습니다. 설정과 등록은 그대로 남습니다.", "After the download from GitHub, Android asks whether to install it. Settings and registration are kept.");
        final String how = (!Update.busy && !Update.problem.isEmpty()) ? Update.problem : hint;
        Ui.say(freshHow, how + (downloadLine.isEmpty() ? "" : "\n" + downloadLine) + (installLine.isEmpty() ? "" : "\n" + installLine));
        if (freshBusy != null) {
            Ui.show(freshBusy, Update.busy);
            if (Update.busy) {
                final String note = Update.cancelRequested ? Lang.s("s_dl_canceling") : Update.problem;
                final String ptext = downloading + (note.isEmpty() ? "" : "\n" + note);
                final boolean force = !note.equals(freshAnnounceNote);
                freshAnnounceNote = note;
                freshAnnounceBucket = announceProgress(freshBusy, ptext, snap.bucket, force, freshAnnounceBucket);
            } else {
                freshAnnounceBucket = -1;
                freshAnnounceNote = "";
                if (freshBusy.getText().length() > 0) freshBusy.setText("");
                if (freshBusy.getContentDescription() != null) freshBusy.setContentDescription(null);
            }
        }
        Ui.say(update, Update.busy ? downloading : waiting ? t("설치 창 다시 열기", "Open the install window again") : t("지금 업데이트", "Update now"));
        update.setEnabled(!Update.busy);
        // v0.5.3: [다운로드 취소] beside the Home update button only while the download (or its retry pause) runs
        if (updateCancel != null) {
            Ui.show(updateCancel, Update.busy);
            if (Update.busy) {
                final boolean canceling = Update.cancelRequested;
                Ui.say(updateCancel, canceling ? Lang.s("s_dl_canceling") : Lang.s("s_dl_cancel_btn"));
                updateCancel.setEnabled(!canceling);
                updateCancel.setAlpha(canceling ? .45f : 1f);
            }
        }
    }

    /** The chosen games' own icons say more than a number. */
    private void icons(Set<String> chosen) {
        if (chosen.equals(shown)) return;
        shown = chosen;
        icons.removeAllViews();
        icons.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);  // the button beside them says how many
        int n = 0;
        for (String p : new TreeSet<>(chosen)) {
            if (n >= (wide ? 6 : 4)) break;
            final ImageView v = new ImageView(this);
            try {
                v.setImageDrawable(getPackageManager().getApplicationIcon(p));
            } catch (PackageManager.NameNotFoundException e) {  // uninstalled since
                continue;
            } catch (RuntimeException e) {  // v0.1.2 audit: a restricted package must not crash the home screen
                continue;
            }
            final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
            l.rightMargin = Ui.dp(this, 8);
            icons.addView(v, l);
            ++n;
        }
    }

    private static String right(String name, boolean on, String about) {
        return name + ": " + (on ? t("있음", "yes") : t("없음", "no")) + "\n" + about;
    }

    private void say(String a, String b, int color) {
        Ui.say(state, a);
        state.setTextColor(color);
        Ui.say(detail, b);
        Ui.show(detail, !b.isEmpty());
    }
}
