package dev.warage.smoothos;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings tile for SmoothOS (v0.0.3): one tap turns the 120 Hz vote on or off.
 *
 * <p>The label says honestly what this app last sent: {@code SmoothOS 120Hz 투표됨}, {@code SmoothOS 기본},
 * or {@code SmoothOS 브로커 필요}. A vote is not a lock: TouchIdle, heat and AOD can still lower the rate,
 * which the subtitle repeats. When neither the helper (broker) nor temporary root is available, the tile
 * does not crash: it opens the app so the user can connect.
 */
public class SmoothOsTileService extends TileService {
    // v0.1.3 audit: an atomic flag closes the check-then-set race when the tile is tapped twice quickly.
    private static final java.util.concurrent.atomic.AtomicBoolean working = new java.util.concurrent.atomic.AtomicBoolean();

    @Override
    public void onTileAdded() {
        show();
    }

    @Override
    public void onStartListening() {
        show();
    }

    @Override
    public void onClick() {
        final Context ctx = getApplicationContext();
        ensureInit(ctx);
        if (!working.compareAndSet(false, true)) return;
        if (Link.alive() || (ColorOs.rootChecked && ColorOs.rootOk)) {
            vote(ctx);
            return;
        }
        if (ColorOs.rootChecked) {  // checked and no su: the app says how to connect
            working.set(false);
            openApp();
            return;
        }
        // v0.0.6 audit: the root state had not been looked at in this process yet (the tile used to say "helper
        // needed" even with su granted). Check it off the main thread, then vote or open the app.
        show();
        try {
            new Thread(() -> {
                ColorOs.Result r = null;
                boolean can;
                try {
                    can = ColorOs.checkRoot(true);
                } catch (RuntimeException e) {
                    can = false;
                }
                if (can) {
                    try {
                        r = ColorOs.vote(ctx, !ColorOs.voteOn(ctx));
                    } catch (RuntimeException ignored) {
                    }
                }
                finish(r, r == null || !r.ok);  // v0.0.7 audit: a failed vote after su was granted must open the app with the reason
            }, "smoothos-tile-vote").start();
        } catch (RuntimeException | Error e) {  // v0.1.3 audit: a thread that cannot start must not leave the tile stuck
            working.set(false);
            show();
        }
    }

    /** Sends the global 120 Hz vote and shows the honest result on the tile. */
    private void vote(Context ctx) {
        final boolean want = !ColorOs.voteOn(ctx);
        show();
        try {
            new Thread(() -> {
                ColorOs.Result r = null;
                try {
                    r = ColorOs.vote(ctx, want);
                } catch (RuntimeException ignored) {
                    // keep the panel alive; show() below puts the honest last state back
                } finally {
                    finish(r, r == null || !r.ok);
                }
            }, "smoothos-tile-vote").start();
        } catch (RuntimeException | Error e) {
            working.set(false);
            show();
        }
    }

    /** Back on the main thread: redraw the tile and open the app when the vote could not be sent. */
    private void finish(ColorOs.Result r, boolean failed) {
        working.set(false);
        try {
            getMainExecutor().execute(() -> {
                show();
                if (failed) openApp();  // missing helper/permission: open the app with the reason
            });
        } catch (RuntimeException ignored) {
            // service already gone
        }
    }

    /** Normally LinkProvider has initialised Link before any service; stay safe if it has not. */
    private static void ensureInit(Context ctx) {
        if (Link.prefs == null) {
            try {
                Link.init(ctx);
            } catch (RuntimeException ignored) {
            }
        } else {
            Lang.set(Link.prefs.getString("language", "system"));
        }
    }

    /** True when the vote can actually be sent right now: the helper is connected or su is granted. */
    private static boolean available(Context ctx) {
        return Link.alive() || (ColorOs.rootChecked && ColorOs.rootOk);
    }

    private void openApp() {
        final Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startActivityAndCollapse(i);
            }
        } catch (RuntimeException e) {
            try {
                startActivity(i);
            } catch (RuntimeException ignored) {
                // nothing else safe from a tile; never crash the Quick Settings panel
            }
        }
    }

    private void show() {
        final Tile t = getQsTile();
        if (t == null) return;
        final Context ctx = getApplicationContext();
        ensureInit(ctx);
        try {
            final boolean avail = available(ctx);
            final boolean on = avail && ColorOs.voteOn(ctx);
            t.setState(on && !working.get() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            final String status;
            if (working.get()) status = Lang.s("s_tile_working");
            else if (!avail) status = Lang.s("s_tile_need");
            else status = on ? Lang.s("s_tile_voted") : Lang.s("s_tile_default");
            t.setLabel(status);
            t.setSubtitle(Lang.s("s_tile_caveat"));
            t.updateTile();
        } catch (RuntimeException ignored) {
            // the tile service is going away: leave it as it was
        }
    }
}
