package dev.warage.smoothos;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * v0.6.5 (NextStop v0.1.42 · PadFont v1.3.23 · PadGuard v0.3.15 parity): storage cleanup — finds leftover
 * {@code .idsig}/{@code .part} files in the app's {@code cache/updates} directory, reports their size in decimal
 * KB/MB and cleans them in one tap. Pure Java, no Android imports.
 *
 * <ul>
 *   <li>{@link #scan(File, String, long)} — leftover entries ordered by name. Only {@code SmoothOS-*.apk.idsig} and
 *       {@code SmoothOS-*.apk.part} are targets. The companions of the waiting APK ({@code <pending>.idsig} ·
 *       {@code <pending>.part}) and a recent (younger than six hours, {@link #STALE_PART_AGE_MS}) {@code .part} are
 *       left alone so a running download or a pending install never races the cleanup.
 *       v0.6.6: {@link ScanCache} reuses a scan for one second while the pending name and the directory's own mtime
 *       are unchanged; {@link #deletePendingIdsig(File)} removes the waiting APK's own companion `.idsig` with it.</li>
 *   <li>Symbolic links are never followed (NOFOLLOW) — a link counts as 0 bytes and only the link itself is removed.
 *       Real directories and special files are neither counted nor deleted (directory safe). A directory that is
 *       itself a link or not a directory is never touched.</li>
 *   <li>{@link #clean(File, String, long)} — removes only what a fresh {@link #scan} still finds, and only when the
 *       entry is a link or a regular file (NOFOLLOW). Returns the removed count, freed bytes and failure count.</li>
 *   <li>{@link #spaceLine(boolean, long, int, long)} — the one caption line on the update card,
 *       {@code 저장 공간 정리 · 받아 둔 업데이트 파일 695.45 KB · 오래된 .idsig/.part 2건 3.15 KB}. Decimal units only
 *       ({@link Vrr#formatBytes(long)}).</li>
 * </ul>
 */
final class UpdateStorage {
    private UpdateStorage() {
    }

    /** Prefix of this app's own files in cache/updates (the same one UpdateFeed.cleanup uses). */
    static final String PREFIX = "SmoothOS-";
    /** Suffix of the update APK (the same one UpdateFeed.apkName uses). */
    static final String SUFFIX = ".apk";
    /** A .part younger than this may belong to a download still running — left alone (six hours). */
    static final long STALE_PART_AGE_MS = 6L * 60L * 60L * 1000L;
    /** Upper bound of directory entries inspected in one scan — a huge directory never stalls a render. */
    static final int MAX_SCAN_FILES = 512;
    /** v0.6.6: the throttled scan cache reuses a scan for at most this long (one second) while the directory mtime
     *  and the pending name are unchanged. */
    static final long SCAN_THROTTLE_MS = 1000L;

    /** One leftover entry. {@code symlink} means the link itself (size 0); {@code part} marks `.part`. */
    static final class Leftover {
        final String name;
        final long sizeBytes;
        final boolean symlink;
        final boolean part;

        Leftover(String name, long sizeBytes, boolean symlink, boolean part) {
            this.name = name == null ? "" : name;
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.symlink = symlink;
            this.part = part;
        }
    }

    /** Result of a one-tap cleanup — removed count · freed bytes · failed count. */
    static final class CleanResult {
        final int removedCount;
        final long freedBytes;
        final int failedCount;

        CleanResult(int removedCount, long freedBytes, int failedCount) {
            this.removedCount = Math.max(0, removedCount);
            this.freedBytes = Math.max(0L, freedBytes);
            this.failedCount = Math.max(0, failedCount);
        }
    }

    /** True for a plain file name of this app's APK — the only shape a pending name may protect. */
    static boolean safePendingName(String name) {
        if (name == null || name.isEmpty() || name.length() > 96) return false;
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) return false;
        for (int i = 0; i < name.length(); ++i) {
            final char c = name.charAt(i);
            if (c == '/' || c == '\\' || c < 0x20 || c == '*') return false;
        }
        return true;
    }

    /**
     * Leftover {@code .idsig}/{@code .part} entries (ordered by name). A directory that is a link or not a directory
     * gives an empty list. Only a safe pending name ({@link #safePendingName}) protects its companions.
     */
    static List<Leftover> scan(File dir, String pendingFileName, long nowMs) {
        final List<Leftover> out = new ArrayList<>();
        if (dir == null || isSymlink(dir) || !dir.isDirectory()) {
            return Collections.unmodifiableList(out);
        }
        final File[] files = dir.listFiles();
        if (files == null) return Collections.unmodifiableList(out);
        final String keep = safePendingName(pendingFileName) ? pendingFileName : "";
        int seen = 0;
        for (File f : files) {
            if (f == null) continue;
            // v0.6.6 audit: check the name before any filesystem stat, and count only candidate entries toward
            // MAX_SCAN_FILES — before, every unrelated entry paid a NOFOLLOW stat call and counted toward the cap,
            // so a directory with many other files could stop the scan before reaching its .idsig/.part files.
            final String n = f.getName();
            if (!n.startsWith(PREFIX)) continue;
            final boolean idsig = n.endsWith(SUFFIX + ".idsig");
            final boolean part = n.endsWith(SUFFIX + ".part");
            if (!idsig && !part) continue;
            if (++seen > MAX_SCAN_FILES) break;
            final boolean link = isSymlink(f);
            // Directories and special files (FIFO etc.) are neither counted nor deleted. A link is seen only as the
            // link itself (NOFOLLOW).
            if (!link && !isRegularNoFollow(f)) continue;
            // A waiting APK's companion may be used by the pending install right now — keep it.
            if (!keep.isEmpty() && (n.equals(keep + ".idsig") || n.equals(keep + ".part"))) continue;
            if (part && !link) {
                // Leave a recent .part alone so the cleanup never races an in-flight download.
                final long modified = f.lastModified();
                if (modified <= 0L || nowMs - modified < STALE_PART_AGE_MS) continue;
            }
            final long size = link ? 0L : regularFileSizeNoFollow(f);
            out.add(new Leftover(n, size, link, part));
        }
        Collections.sort(out, new Comparator<Leftover>() {
            @Override
            public int compare(Leftover a, Leftover b) {
                return a.name.compareTo(b.name);
            }
        });
        return Collections.unmodifiableList(out);
    }

    /** Total bytes of the leftover list (for the decimal size label). Null counts as 0. */
    static long totalBytes(List<Leftover> leftovers) {
        if (leftovers == null) return 0L;
        long sum = 0L;
        for (Leftover l : leftovers) {
            if (l == null) continue;
            sum += Math.max(0L, l.sizeBytes);
        }
        return sum;
    }

    /**
     * One-tap cleanup — deletes only what a fresh scan still finds. A directory that is a link or not a directory is
     * untouched and returns 0 removed. A link is unlinked alone, a regular file (NOFOLLOW) is deleted, and anything
     * that became a directory/special file after the scan counts as a failure.
     */
    static CleanResult clean(File dir, String pendingFileName, long nowMs) {
        if (dir == null || isSymlink(dir) || !dir.isDirectory()) {
            return new CleanResult(0, 0L, 0);
        }
        final List<Leftover> found = scan(dir, pendingFileName, nowMs);
        int removed = 0;
        int failed = 0;
        long freed = 0L;
        for (Leftover l : found) {
            if (l == null) continue;
            final File f = new File(dir, l.name);
            final boolean link = isSymlink(f);
            if (!link && !isRegularNoFollow(f)) {
                failed++;
                continue;
            }
            if (deleteEntry(f)) {
                removed++;
                freed += Math.max(0L, l.sizeBytes);
            } else {
                failed++;
            }
        }
        return new CleanResult(removed, freed, failed);
    }

    /** True when `f` itself is a symbolic link (the link is never followed); a runtime error reads as a link. */
    static boolean isSymlink(File f) {
        try {
            return f != null && Files.isSymbolicLink(f.toPath());
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** True when `f` is a regular file without following links. */
    static boolean isRegularNoFollow(File f) {
        try {
            return f != null && Files.isRegularFile(f.toPath(), LinkOption.NOFOLLOW_LINKS);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Byte size of a regular file read without following links — 0 for a missing entry, a link, a directory or a special file. */
    static long regularFileSizeNoFollow(File f) {
        try {
            if (f == null) return 0L;
            final BasicFileAttributes a = Files.readAttributes(f.toPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return a.isRegularFile() ? Math.max(0L, a.size()) : 0L;
        } catch (IOException | RuntimeException e) {
            return 0L;
        }
    }

    /**
     * v0.6.6: the directory's own last-modified time (ms) read without following links — -1 when the path is missing,
     * a symbolic link, not a directory or unreadable. Entries added, removed or renamed change it, so a cached scan
     * keyed on this value is stale at once.
     */
    static long dirMtimeNoFollow(File dir) {
        try {
            if (dir == null) return -1L;
            final BasicFileAttributes a = Files.readAttributes(dir.toPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (a.isSymbolicLink() || !a.isDirectory()) return -1L;
            return Math.max(0L, a.lastModifiedTime().toMillis());
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    /**
     * v0.6.6 (candidate 3): a one-second throttle cache for the card's once-a-second storage scan. A scan runs again
     * only when the pending name or the directory's own mtime changed, or when at least {@link #SCAN_THROTTLE_MS}
     * elapsed since the last scan (so a growing .part size still refreshes about once a second). A clock that moved
     * backwards rescans at once instead of holding a stale list. Thread-safe; the cached list is immutable.
     */
    static final class ScanCache {
        private String dirPath = "";
        private String pending = "";
        private long mtime = Long.MIN_VALUE;
        private long lastScanMs = Long.MIN_VALUE;
        private List<Leftover> cached = Collections.emptyList();

        synchronized List<Leftover> scan(File dir, String pendingFileName, long nowMs) {
            if (dir == null) return Collections.emptyList();
            final String p = dir.getPath();
            final String pend = pendingFileName == null ? "" : pendingFileName;
            final long nowMtime = dirMtimeNoFollow(dir);
            final boolean sameKey = p.equals(dirPath) && pend.equals(pending) && nowMtime == mtime;
            final boolean fresh = lastScanMs != Long.MIN_VALUE && nowMs >= lastScanMs
                    && nowMs - lastScanMs < SCAN_THROTTLE_MS;
            if (sameKey && fresh && cached != null) return cached;
            final List<Leftover> found = UpdateStorage.scan(dir, pendingFileName, nowMs);
            dirPath = p;
            pending = pend;
            mtime = nowMtime;
            lastScanMs = nowMs;
            cached = found;
            return found;
        }

        synchronized void invalidate() {
            dirPath = "";
            pending = "";
            mtime = Long.MIN_VALUE;
            lastScanMs = Long.MIN_VALUE;
            cached = Collections.emptyList();
        }
    }

    /**
     * v0.6.6 (candidate 1): removes only the deleted waiting APK's own companion {@code <name>.idsig} in the same
     * directory, so [파일 지우기] never leaves it behind for [오래된 파일 정리]. Own-only: the name must pass
     * {@link #safePendingName} and have a parent directory. NOFOLLOW: a link is removed as the link itself, a real
     * directory or special file is left untouched. True when no `.idsig` remains at the path (missing counts as
     * gone); false for an unsafe name or a failed delete.
     */
    static boolean deletePendingIdsig(File apk) {
        if (apk == null) return false;
        final String name = apk.getName();
        final File dir = apk.getParentFile();
        if (dir == null || !safePendingName(name)) return false;
        final File idsig = new File(dir, name + ".idsig");
        if (isSymlink(idsig) || isRegularNoFollow(idsig)) {
            try {
                idsig.delete();
            } catch (RuntimeException ignored) {
            }
        }
        return !existsNoFollow(idsig);
    }

    /** True when anything (a file, a link itself, a directory, a special file) exists at the path. */
    private static boolean existsNoFollow(File f) {
        try {
            return f != null && Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Deletes the link itself or a regular file without ever following a symbolic link. */
    private static boolean deleteEntry(File f) {
        try {
            if (isSymlink(f)) return f.delete();
            if (isRegularNoFollow(f)) return f.delete();
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The storage cleanup caption line — {@code 저장 공간 정리 · 받아 둔 업데이트 파일 695.45 KB · 오래된 .idsig/.part 2건
     * 3.15 KB}. Empty when neither a waiting file nor a leftover exists. With only a waiting file it ends with
     * {@code · 오래된 .idsig/.part 없음}; with only leftovers it omits the waiting-file part.
     */
    static String spaceLine(boolean hasPending, long pendingBytes, int leftoverCount, long leftoverBytes) {
        if (!hasPending && leftoverCount <= 0) return "";
        final StringBuilder sb = new StringBuilder(Lang.s("s_update_storage_title"));
        if (hasPending) {
            sb.append(" \u00b7 ").append(Lang.f("s_update_storage_pending",
                    pendingBytes > 0L ? Vrr.formatBytes(pendingBytes) : "0 B"));
        }
        if (leftoverCount > 0) {
            sb.append(" \u00b7 ").append(Lang.f("s_update_storage_leftovers", leftoverCount,
                    Vrr.formatBytes(Math.max(0L, leftoverBytes))));
        } else if (hasPending) {
            sb.append(" \u00b7 ").append(Lang.s("s_update_storage_none_left"));
        }
        return sb.toString();
    }

    /** TalkBack description of the cleanup button — {@code 오래된 .idsig·.part 파일 2건 (3.15 KB) 정리}. */
    static String cleanButtonA11y(int leftoverCount, long leftoverBytes) {
        if (leftoverCount <= 0) return "";
        return Lang.f("s_update_storage_clean_a11y", leftoverCount, Vrr.formatBytes(Math.max(0L, leftoverBytes)));
    }

    /** Toast after a one-tap cleanup — honest nothing-to-clean · all cleaned · partial failure. */
    static String cleanToast(int removedCount, long freedBytes, int failedCount) {
        if (removedCount <= 0 && failedCount <= 0) return Lang.s("s_update_storage_toast_none");
        if (removedCount <= 0) return Lang.s("s_update_storage_toast_failed");
        if (failedCount > 0) return Lang.f("s_update_storage_toast_partial", removedCount, failedCount);
        return Lang.f("s_update_storage_toast_cleaned", removedCount, Vrr.formatBytes(Math.max(0L, freedBytes)));
    }
}
