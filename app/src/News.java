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

    /** `kind` is of the app, `edition` of its engines: a test build beside the app runs those of the ordinary one. Null for what is not the list. */
    static News read(String text, String kind, String edition, int api) {
        if (text == null || text.length() > 1024 * 1024) return null;
        final String[] lines = text.split("\r?\n");
        if (!lines[0].equals(HEAD)) return null;
        String app = "";
        final List<Engine> engines = new ArrayList<>();
        for (String l : lines) {  // a line this app does not know is for a later one
            final String[] w = l.split(" ", 6);
            if (l.matches("app [a-z]+ \\d{1,4}(\\.\\d{1,4}){1,3}")) {
                if (w[1].equals(kind) && (app.isEmpty() || newer(w[2], app))) app = w[2];
            } else if (l.matches("engine [a-z]+ \\d{1,6} \\d{1,6} (final|trial) .*")) {
                if (!w[1].equals(edition) || Integer.parseInt(w[2]) != api) continue;
                final String[] said = w[5].split("\\|", 2);
                engines.add(new Engine(Integer.parseInt(w[3]), w[4].equals("trial"), said[0], said[said.length - 1]));
            }
        }
        return new News(app, engines);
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
        if (!tag.matches("\\d{1,4}(\\.\\d{1,4}){1,3}")) return null;
        return tag;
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
