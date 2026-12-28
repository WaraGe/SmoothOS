package dev.warage.smoothos;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;

import java.util.ArrayList;
import java.util.List;

/**
 * SmoothOS v0.0.5: launcher app shortcuts (long-press the icon):
 * <ul>
 *   <li>120Hz 페이지 열기 (always)</li>
 *   <li>앱 프리셋 재적용 (N개) — only while saved per-app presets exist</li>
 *   <li>진단 요약 복사 (always)</li>
 * </ul>
 * Dynamic only, so the labels follow the app's six languages. No manifest permission or static shortcut XML is
 * added. The intents go to the exported MainActivity, whose shortcut extra is whitelisted by Vrr.shortcutOf;
 * re-applying presets always asks first (wakeShortcut).
 */
final class Shortcuts {
    static final String ACTION = "dev.warage.smoothos.action.SHORTCUT";
    static final String EXTRA = "shortcut";
    /** v0.0.6: the launcher accepts only short labels within its limit; anything longer is clipped, never thrown on. */
    static final int SHORT_MAX = 10, LONG_MAX = 100;
    private static volatile String shown = "";
    // v0.1.2 audit: a wall-clock backoff breaks when the user sets the clock back; elapsedRealtime is monotonic.
    private static volatile long retryAtElapsed;

    private Shortcuts() {
    }

    static void sync(Context c, int presetCount) {
        if (c == null) return;
        try {
            final Context app = c.getApplicationContext();
            final int n = Math.max(0, Math.min(presetCount, Vrr.APP_PRESET_MAX));
            final String key = Lang.resolved() + "/" + n;
            final long now = android.os.SystemClock.elapsedRealtime();
            if (key.equals(shown) || now < retryAtElapsed) return;
            final ShortcutManager sm = app.getSystemService(ShortcutManager.class);
            if (sm == null) {
                retryAtElapsed = now + 60_000L;  // v0.0.7 audit: back off instead of retrying every second
                return;
            }
            final int max = Math.min(3, sm.getMaxShortcutCountPerActivity());
            if (max <= 0) {
                retryAtElapsed = now + 60_000L;
                return;
            }
            final List<ShortcutInfo> list = new ArrayList<>();
            add(app, list, "open120", Lang.s("s_sc_120_short"), Lang.s("s_sc_120"), Vrr.SC_SMOOTH);
            if (n > 0 && list.size() < max) add(app, list, "reapply", Lang.s("s_sc_reapply_short"), Lang.f("s_sc_reapply", n), Vrr.SC_REAPPLY);
            if (list.size() < max) add(app, list, "diag", Lang.s("s_sc_diag_short"), Lang.s("s_sc_diag"), Vrr.SC_DIAG);
            if (!sm.setDynamicShortcuts(list)) {  // v0.1.3 audit: false is a failure; retry instead of marking it shown
                retryAtElapsed = now + 60_000L;
                return;
            }
            shown = key;
            retryAtElapsed = 0;
        } catch (RuntimeException e) {
            // a launcher without shortcut support (or a refused label) must never break the 120Hz page; try again
            // no more than once a minute instead of every second.
            retryAtElapsed = android.os.SystemClock.elapsedRealtime() + 60_000L;
        }
    }

    private static void add(Context c, List<ShortcutInfo> list, String id, String shortLabel, String longLabel, String extra) {
        final Intent i = new Intent(c, MainActivity.class).setAction(ACTION).putExtra(EXTRA, extra)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        final ShortcutInfo si = new ShortcutInfo.Builder(c, id)
                .setShortLabel(Vrr.clipCodePoints(shortLabel, SHORT_MAX))
                .setLongLabel(Vrr.clipCodePoints(longLabel, LONG_MAX))
                .setIcon(Icon.createWithResource(c, R.drawable.smoothos_icon))
                .setIntent(i)
                .build();
        list.add(si);
    }
}
