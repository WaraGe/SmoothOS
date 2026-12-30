package dev.warage.smoothos;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * v0.6.2 (PadFont v1.3.19 · PadCTS v1.3.22 · PayCal v0.6.7 parity): pure-Java pre-install compatibility check for the
 * in-app update. Android's package installer only says "App not installed" when the downloaded APK was signed with a
 * different key, when its versionCode is lower than the installed one, or when the package name differs. This class
 * decides that up front so the app can explain it in its own words instead of letting the installer fail silently.
 * Unknown archive values (null/blank signers, versionCode 0) never block — the system installer stays the final
 * authority. No Android imports, so the JVM tests pin every rule.
 */
final class InstallCheck {
    /** The downloaded APK may be installed over the running app. */
    static final String OK = "ok";
    /** The installed app and the downloaded APK are signed by different keys. */
    static final String SIGNER_MISMATCH = "signer_mismatch";
    /** The downloaded APK has a lower versionCode than the installed app. */
    static final String DOWNGRADE = "downgrade";
    /** The downloaded APK is a different package. */
    static final String PACKAGE_MISMATCH = "package_mismatch";
    /** v0.6.2: the failure token of a blocked install — "install-blocked:" + reason (UpdateHistory.reasonKind reads it). */
    static final String TOKEN_PREFIX = "install-blocked:";

    private InstallCheck() {
    }

    /**
     * v0.6.2: turns a set of certificate fingerprints (lower/upper-case SHA-256 hex) into one canonical comma-joined
     * value: trimmed, lower-cased, de-duplicated and sorted so signer order does not matter. "" when none is usable.
     */
    static String normalizeFingerprints(String[] sha256Hexes) {
        if (sha256Hexes == null) return "";
        final TreeSet<String> set = new TreeSet<>();
        for (String h : sha256Hexes) {
            if (h == null) continue;
            final String t = h.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty()) set.add(t);
        }
        final StringBuilder sb = new StringBuilder();
        for (String h : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(h);
        }
        return sb.toString();
    }

    /** v0.6.2: true when both canonical signer sets are known and identical. */
    static boolean sameSigners(String installedSigners, String archiveSigners) {
        if (installedSigners == null || archiveSigners == null) return false;
        final String a = installedSigners.trim().toLowerCase(Locale.ROOT);
        final String b = archiveSigners.trim().toLowerCase(Locale.ROOT);
        if (a.isEmpty() || b.isEmpty()) return false;
        return a.equals(b);
    }

    /**
     * v0.6.2: true when every signer fingerprint of the installed app also appears in the archive's signer list. An
     * ordinary re-sign gives two equal sets ({@link #sameSigners}); with Android's APK Signature Scheme v3 key
     * rotation the new APK's signing history lists its new key first and the previous key that signed the installed
     * app after it, so the installed set is a strict subset while Android still accepts the update through the proof.
     */
    static boolean signersCoverInstalled(String installedSigners, String archiveSigners) {
        if (installedSigners == null || archiveSigners == null) return false;
        final String a = installedSigners.trim().toLowerCase(Locale.ROOT);
        final String b = archiveSigners.trim().toLowerCase(Locale.ROOT);
        if (a.isEmpty() || b.isEmpty()) return false;
        final Set<String> archive = new TreeSet<>();
        for (String s : b.split(",")) {
            final String t = s.trim();
            if (!t.isEmpty()) archive.add(t);
        }
        if (archive.isEmpty()) return false;
        int count = 0;
        for (String s : a.split(",")) {
            final String t = s.trim();
            if (t.isEmpty()) continue;
            count++;
            if (!archive.contains(t)) return false;
        }
        return count > 0;
    }

    /** v0.6.2: true when the archive would be refused with INSTALL_FAILED_VERSION_DOWNGRADE. */
    static boolean isDowngrade(long installedVersionCode, long archiveVersionCode) {
        return installedVersionCode > 0 && archiveVersionCode > 0 && archiveVersionCode < installedVersionCode;
    }

    /**
     * v0.6.2: returns {@link #OK}, {@link #PACKAGE_MISMATCH}, {@link #SIGNER_MISMATCH} or {@link #DOWNGRADE}.
     * Unknown archive values (null/blank signers, versionCode 0) never block the install.
     */
    static String check(String installedPackage, String archivePackage, String installedSigners, String archiveSigners,
            long installedVersionCode, long archiveVersionCode) {
        if (installedPackage != null && archivePackage != null && !archivePackage.trim().isEmpty()
                && !installedPackage.equals(archivePackage.trim())) {
            return PACKAGE_MISMATCH;
        }
        if (archiveSigners != null && !archiveSigners.trim().isEmpty()
                && installedSigners != null && !installedSigners.trim().isEmpty()
                && !sameSigners(installedSigners, archiveSigners)
                && !signersCoverInstalled(installedSigners, archiveSigners)) {
            return SIGNER_MISMATCH;
        }
        if (isDowngrade(installedVersionCode, archiveVersionCode)) return DOWNGRADE;
        return OK;
    }

    /** v0.6.2: Lang key of the dialog body explaining {@code reason} (the blocking reasons only); "" otherwise. */
    static String messageKey(String reason) {
        if (SIGNER_MISMATCH.equals(reason)) return "s_install_block_signer";
        if (DOWNGRADE.equals(reason)) return "s_install_block_downgrade";
        if (PACKAGE_MISMATCH.equals(reason)) return "s_install_block_package";
        return "";
    }

    /** v0.6.2: Lang key of the short reason label for the card / failure history; "" otherwise. */
    static String shortKey(String reason) {
        if (SIGNER_MISMATCH.equals(reason)) return "s_install_short_signer";
        if (DOWNGRADE.equals(reason)) return "s_install_short_downgrade";
        if (PACKAGE_MISMATCH.equals(reason)) return "s_install_short_package";
        return "";
    }

    /**
     * v0.6.5 (설치 상태 캐시 수명주기): stamp of the installed package state the in-memory caches were filled from —
     * "versionCode|lastUpdateTime" (negative or unknown parts clamp to 0). "" when both are unknown (0), so a failed
     * read never looks like a new package.
     */
    static String installedStamp(long versionCode, long lastUpdateTime) {
        if (versionCode <= 0L && lastUpdateTime <= 0L) return "";
        return Math.max(0L, versionCode) + "|" + Math.max(0L, lastUpdateTime);
    }

    /**
     * v0.6.5: true when the installed-state caches filled under {@code cachedStamp} must be dropped because the
     * installed package changed. A cold cache (no stamp yet) or an unreadable current stamp ("") never drops
     * anything — only a known, different stamp does.
     */
    static boolean installedStateStale(String cachedStamp, String currentStamp) {
        final String c = cachedStamp == null ? "" : cachedStamp;
        final String n = currentStamp == null ? "" : currentStamp;
        if (c.isEmpty() || n.isEmpty()) return false;
        return !c.equals(n);
    }
}
