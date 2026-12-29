package dev.warage.smoothos;

import java.util.ArrayList;
import java.util.List;

/**
 * What there is to get: one small text file on GitHub that names the newest apps and every engine (docs/ENGINE_PACK.md). It only
 * says what to ask for. Whether a file is ours is up to its signature, so a wrong list can do no more than offer nothing.
 */
final class News {
    /** The first line of the list. Anything else, such as the page of a hotel's Wi-Fi, is not the list. */
    static final String HEAD = "frame-interpolation updates 1";

    static final class Engine {
        final int number;
        final boolean trial;
        final String korean, english;  // what is new in it

        private Engine(int number, boolean trial, String korean, String english) {
            this.number = number;
            this.trial = trial;
            this.korean = korean;
            this.english = english;
        }
    }

    /** The newest app of this kind, or "" where the list has none. */
    final String app;
    /** Only those of this edition that this app can run. */
    final List<Engine> engines;

    private News(String app, List<Engine> engines) {
        this.app = app;
        this.engines = engines;
    }

    /**
     * `kind` is of the app, `edition` of its engines: a test build beside the app runs those of the ordinary one. Null for what is not the list.
     * v0.1.7: the long list is walked by plain character checks instead of compiling a regex for every line (the old
     * per-line `String.matches` took ~80-190 ms on a 20,000-line hostile list and ~10 ms on one 200 KB line). The
     * accepted grammar is exactly the same as the old two patterns; NewsTest and the equivalence harness hold it.
     */
    static News read(String text, String kind, String edition, int api) {
        if (text == null || text.length() > 1024 * 1024) return null;
        final int n = text.length();
        int end = text.indexOf('\n');
        final int firstEnd = end < 0 ? n : (end > 0 && text.charAt(end - 1) == '\r' ? end - 1 : end);
        if (!text.regionMatches(0, HEAD, 0, HEAD.length()) || firstEnd != HEAD.length()) return null;
        String app = "";
        final List<Engine> engines = new ArrayList<>();
        int start = end < 0 ? n : end + 1;
        while (start < n) {
            int nl = text.indexOf('\n', start);
            if (nl < 0) nl = n;
            int e = nl;
            if (e > start && nl < n && text.charAt(e - 1) == '\r') --e;  // "\r?\n" consumes one \r before the newline
            final int len = e - start;
            // app <kind> <version>   (exactly: "app " [a-z]+ " " 1-4 digits ("." 1-4 digits){1,3})
            if (len > 4 && text.regionMatches(start, "app ", 0, 4)) {
                int p = start + 4;
                int k = p;
                while (k < e && isLower(text.charAt(k))) ++k;
                if (k > p && k < e && text.charAt(k) == ' ') {
                    final String line = text.substring(p, k);
                    final int vFrom = k + 1;
                    if (isVersion(text, vFrom, e)) {
                        final String version = text.substring(vFrom, e);
                        if (line.equals(kind) && (app.isEmpty() || newer(version, app))) app = version;
                    }
                }
            }
            // engine <edition> <api> <number> (final|trial) <rest>   (rest may be empty; the space before it is required)
            else if (len > 7 && text.regionMatches(start, "engine ", 0, 7)) {
                int p = start + 7;
                int k = p;
                while (k < e && isLower(text.charAt(k))) ++k;
                if (k > p && k < e && text.charAt(k) == ' ') {
                    final String ed = text.substring(p, k);
                    final int aFrom = k + 1;
                    int aTo = aFrom;
                    while (aTo < e && isDigit(text.charAt(aTo))) ++aTo;
                    if (aTo > aFrom && aTo - aFrom <= 6 && aTo < e && text.charAt(aTo) == ' ') {
                        final int numFrom = aTo + 1;
                        int numTo = numFrom;
                        while (numTo < e && isDigit(text.charAt(numTo))) ++numTo;
                        if (numTo > numFrom && numTo - numFrom <= 6 && numTo < e && text.charAt(numTo) == ' ') {
                            final int howFrom = numTo + 1;
                            final boolean fin = text.regionMatches(howFrom, "final ", 0, 6) && howFrom + 6 <= e;
                            final boolean tri = !fin && text.regionMatches(howFrom, "trial ", 0, 6) && howFrom + 6 <= e;
                            if (fin || tri) {
                                final int apiTok = Integer.parseInt(text.substring(aFrom, aTo));
                                final String rest = text.substring(howFrom + 6, e);
                                // the old pattern's `.*` stopped at Java line terminators (CR, NEL, LS, PS): same refusal
                                if (ed.equals(edition) && apiTok == api && !hasLineTerminator(rest)) {
                                    final int number = Integer.parseInt(text.substring(numFrom, numTo));
                                    final int bar = rest.indexOf('|');
                                    final String ko = bar < 0 ? rest : rest.substring(0, bar);
                                    final String en = bar < 0 ? rest : rest.substring(bar + 1);
                                    engines.add(new Engine(number, tri, ko, en));
                                }
                            }
                        }
                    }
                }
            }
            start = nl + 1;
        }
        return new News(app, engines);
    }

    private static boolean isLower(char c) {
        return c >= 'a' && c <= 'z';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** Java's regex line terminators other than the \n that already split the lines. */
    private static boolean hasLineTerminator(String s) {
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029') return true;
        }
        return false;
    }

    /**
     * 1-4 ASCII digits, then 1-3 groups of "." followed by 1-4 ASCII digits, and nothing else:
     * the same set as the old regex "\d{1,4}(\.\d{1,4}){1,3}", checked in one linear pass.
     */
    private static boolean isVersion(String s, int from, int to) {
        int i = from;
        int d = 0;
        while (i < to && isDigit(s.charAt(i))) {
            ++i;
            if (++d > 4) return false;
        }
        if (d == 0) return false;
        int groups = 0;
        while (i < to) {
            if (s.charAt(i) != '.') return false;
            ++i;
            d = 0;
            while (i < to && isDigit(s.charAt(i))) {
                ++i;
                if (++d > 4) return false;
            }
            if (d == 0) return false;
            if (++groups > 3) return false;
        }
        return groups >= 1;
    }

    private static boolean isVersion(String s) {
        return s != null && isVersion(s, 0, s.length());
    }

    /** The newest engine above the one in use, or null. `not`: one that kept stopping here, or that the user has just left. */
    Engine above(int number, boolean trials, java.util.Set<Integer> not) {
        Engine best = null;
        for (Engine e : engines)
            if (e.number > number && (trials || !e.trial) && !not.contains(e.number) && (best == null || e.number > best.number)) best = e;
        return best;
    }

    /** Given out for everyone, and not just to try. */
    boolean settled(int number) {
        for (Engine e : engines) if (e.number == number && !e.trial) return true;
        return false;
    }

    /**
     * The version a release tag names ("v0.0.3" or "0.0.3"), or null when it is not a plain version string.
     * Only a real string in the release JSON counts: a number (1e999 becomes Infinity), a boolean, null or
     * anything else is refused. A lone "v", "vv1.0", a suffix or a part longer than four digits is refused too.
     */
    static String tagVersion(Object raw) {
        if (!(raw instanceof String)) return null;
        String tag = (String) raw;
        if (tag.length() > 64) return null;
        if (tag.startsWith("v") || tag.startsWith("V")) tag = tag.substring(1);
        if (!isVersion(tag)) return null;
        return tag;
    }

    /**
     * v0.4.8 (PadCTS v1.3.8 cross-patch): the canonical release tag of this repository — a lower-case "v" followed by
     * the exact version text ("v0.4.8" → "0.4.8"). Uppercase "V", a bare version, a double "v", surrounding spaces or
     * any suffix is refused (null). UpdateFeed.parse and Vrr.releaseDownloadPath share this one rule so the tag the
     * API names and the tag in the asset URL can never disagree.
     */
    static String releaseTag(Object raw) {
        if (!(raw instanceof String)) return null;
        final String tag = (String) raw;
        if (tag.length() < 2 || tag.length() > 64 || tag.charAt(0) != 'v') return null;
        final String ver = tag.substring(1);
        return isVersion(ver) ? ver : null;
    }

    /**
     * v0.4.9 (PadFont v1.3.7 cross-patch): true when `version` is a plain numeric version such as "0.4.9" — 1–4
     * digits, then 1–3 groups of "." and 1–4 digits, and nothing else (no leading "v", no spaces, no suffix or
     * invisible character, at most 64 characters). A stored preference value (latestVersion, the installed version)
     * is checked with this before it is shown, compared or put into a URL.
     */
    static boolean isValidVersion(Object raw) {
        if (!(raw instanceof String)) return false;
        final String v = (String) raw;
        return v.length() <= 64 && isVersion(v);
    }

    /** 0.10 comes after 0.9. Missing or non-numeric parts count as 0; any size of number is compared without overflow. */
    static boolean newer(String a, String b) {
        if (a == null || b == null) return false;
        final String[] x = a.split("\\.", -1), y = b.split("\\.", -1);
        for (int i = 0; i < Math.max(x.length, y.length); ++i) {
            final int d = comparePart(i < x.length ? x[i] : "0", i < y.length ? y[i] : "0");
            if (d != 0) return d > 0;
        }
        return false;
    }

    private static int comparePart(String a, String b) {
        final String x = digits(a), y = digits(b);
        if (x.length() != y.length()) return x.length() < y.length() ? -1 : 1;
        return Integer.compare(x.compareTo(y), 0);
    }

    /** Digits only, leading zeros removed; anything with a non-digit (or nothing) is 0. */
    private static String digits(String s) {
        if (s == null || s.isEmpty()) return "0";
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c < '0' || c > '9') return "0";
        }
        int i = 0;
        while (i < s.length() - 1 && s.charAt(i) == '0') ++i;
        return s.substring(i);
    }
}
