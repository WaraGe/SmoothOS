package dev.warage.smoothos;

/**
 * v0.6.5: in-memory holder of the one-time [되돌리기] stash kept right after the check or download history was cleared
 * (v0.6.1 · v0.6.4). The rules stay in {@link UpdateHistory#canUndo} / {@link UpdateHistory#canUndoDownload}; this
 * holder keeps the fields and the consume-once lifecycle in pure Java, so the JVM tests pin the
 * undoable*HistoryCount / undo*History paths that Update runs under its history locks.
 */
final class UndoStash {
    /** One check-history stash: the raw JSON and the record count it held. */
    static final class Check {
        final String raw;
        final int count;

        Check(String raw, int count) {
            this.raw = raw == null ? "" : raw;
            this.count = Math.max(0, count);
        }
    }

    /** One download-history stash: the recent-array JSON and the legacy single-result keys it removed. */
    static final class Download {
        final String raw;
        final int count;
        final boolean legacy;
        final boolean ok;
        final long at;
        final String msg;
        final long ms;
        final int tries;

        Download(String raw, int count, boolean legacy, boolean ok, long at, String msg, long ms, int tries) {
            this.raw = raw == null ? "" : raw;
            this.count = Math.max(0, count);
            this.legacy = legacy;
            this.ok = ok;
            this.at = at;
            this.msg = msg == null ? "" : msg;
            this.ms = ms;
            this.tries = Math.max(0, tries);
        }
    }

    private String checkRaw = "";
    private int checkCount = 0;
    private String downloadRaw = "";
    private int downloadCount = 0;
    private boolean downloadLegacy = false;
    private boolean downloadOk = false;
    private long downloadAt = 0L;
    private String downloadMsg = "";
    private long downloadMs = -1L;
    private int downloadTries = 0;

    /** Keeps the cleared check history for one [되돌리기]. */
    synchronized void stashCheck(String raw, int count) {
        checkRaw = raw == null ? "" : raw;
        checkCount = Math.max(0, count);
    }

    /**
     * The cleared check-record count when the [되돌리기] confirmation may still be shown — the stash is present,
     * count > 0 and no new check record was stored in the meantime ({@link UpdateHistory#canUndo}). 0 otherwise.
     */
    synchronized int undoableCheckCount(String storedRaw) {
        return UpdateHistory.canUndo(checkRaw, checkCount, storedRaw) ? checkCount : 0;
    }

    /** The count of the last cleared check history (even after a new record blocked undo); 0 when none was cleared. */
    synchronized int clearedCheckCount() {
        return checkCount;
    }

    /**
     * Takes the check stash for the one undo. The stash is consumed either way (one undo only); null when the last
     * clear left no raw JSON to restore.
     */
    synchronized Check takeCheck() {
        final Check out = checkRaw.isEmpty() ? null : new Check(checkRaw, checkCount);
        checkRaw = "";
        checkCount = 0;
        return out;
    }

    /** Keeps the cleared download history (the recent-array JSON and the legacy single-result keys) for one [되돌리기]. */
    synchronized void stashDownload(String raw, int count, boolean legacy, boolean ok, long at, String msg, long ms, int tries) {
        downloadRaw = raw == null ? "" : raw;
        downloadCount = Math.max(0, count);
        downloadLegacy = legacy;
        downloadOk = ok;
        downloadAt = at;
        downloadMsg = msg == null ? "" : msg;
        downloadMs = ms;
        downloadTries = Math.max(0, tries);
    }

    /**
     * The cleared download-record count when the [되돌리기] confirmation may still be shown — a stash (history array or
     * legacy single result), count > 0 and no new download record stored in the meantime
     * ({@link UpdateHistory#canUndoDownload}). 0 otherwise.
     */
    synchronized int undoableDownloadCount(String storedRaw) {
        return UpdateHistory.canUndoDownload(downloadRaw, downloadLegacy, downloadCount, storedRaw) ? downloadCount : 0;
    }

    /** The count of the last cleared download history (even after a new record blocked undo); 0 when none was cleared. */
    synchronized int clearedDownloadCount() {
        return downloadCount;
    }

    /**
     * Takes the download stash for the one undo. The stash is consumed either way (one undo only); null when neither
     * the array JSON nor the legacy single result was kept.
     */
    synchronized Download takeDownload() {
        final boolean has = !downloadRaw.isEmpty() || downloadLegacy;
        final Download out = has ? new Download(downloadRaw, downloadCount, downloadLegacy, downloadOk, downloadAt,
                downloadMsg, downloadMs, downloadTries) : null;
        downloadRaw = "";
        downloadCount = 0;
        downloadLegacy = false;
        downloadOk = false;
        downloadAt = 0L;
        downloadMsg = "";
        downloadMs = -1L;
        downloadTries = 0;
        return out;
    }
}
