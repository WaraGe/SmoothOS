package dev.warage.smoothos;

import java.util.Collections;
import java.util.Set;

/** What the list of updates offers, and to whom. */
public class NewsTest {
    private static void is(Object got, Object want) {
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(got + " instead of " + want);
    }

    private static int above(News n, int number, boolean trials, Integer... not) {
        final News.Engine e = n.above(number, trials, Set.of(not));
        return e == null ? 0 : e.number;
    }

    public static void main(String[] a) {
        final String list = News.HEAD + "\n# written by app/updates.py\napp general 0.24\napp ayn 0.2\nsomething for a later app\n"
                + "engine general 2 12 final 어두운 화면 수정|Dark screen fix\nengine general 2 13 trial 새 탐색|New search\nengine general 3 15 final 새 앱용|For a new app\n"
                + "engine ayn 2 14 final 저지연|Low latency\nengine general 2 x final a|b\nengine general 2 16 maybe a|b\nengine general 2 9999999 final a|b\napp general 9.9-rc1\napp general\n";
        final News n = News.read(list, "general", "general", 2), test = News.read(list.replace("\n", "\r\n"), "beta", "general", 2), ayn = News.read(list, "ayn", "ayn", 2);
        is(n.app, "0.24");
        is(test.app, "");
        is(ayn.app, "0.2");
        is(n.engines.size(), 2);
        is(above(n, 1, false), 12);
        is(above(n, 1, true), 13);
        is(above(n, 12, false), 0);
        is(above(n, 12, true), 13);
        is(above(n, 13, true), 0);
        is(above(n, 1, true, 13), 12);  // one that kept stopping is passed over
        is(above(n, 1, true, 0, 12, 13), 0);
        is(above(test, 1, false), 12);
        is(above(ayn, 1, true), 14);
        is(above(News.read(list, "general", "general", 3), 1, false), 15);
        is(above(News.read(list, "general", "general", 1), 0, true), 0);
        final News.Engine e = n.above(1, false, Collections.emptySet());
        is(e.korean + "/" + e.english, "어두운 화면 수정/Dark screen fix");
        is(n.settled(12), true);
        is(n.settled(13), false);
        is(n.settled(14), false);
        for (String s : new String[]{"", "<!DOCTYPE html>", "\n" + list, News.HEAD + "0\napp general 1.0", "Not Found"}) is(News.read(s, "general", "general", 2), null);
        is(News.read(News.HEAD, "general", "general", 2).app, "");
        is(News.newer("0.10", "0.9"), true);
        is(News.newer("0.9", "0.10"), false);
        is(News.newer("0.11", "0.11"), false);
        is(News.newer("0.11.1", "0.11"), true);
        is(News.newer("0.11", "0.11.0"), false);
        is(News.newer("1.0", "0.99"), true);
        is(News.newer("0.18.5.1", "0.18.5"), true);
        is(News.newer("0.18.6", "0.18.5.1"), true);
        // v0.0.2 audit: no overflow, no exception on odd version strings.
        is(News.newer("999999999999999999999999.1", "0.1"), true);
        is(News.newer("0.1", "999999999999999999999999.1"), false);
        is(News.newer("0001.0002", "1.2"), false);
        is(News.newer("1.2.0", "1.2"), false);
        is(News.newer("1.2", "1.2.0"), false);
        is(News.newer("", "1.0"), false);
        is(News.newer("1.0", ""), true);
        is(News.newer(null, "1.0"), false);
        is(News.newer("1.0", null), false);
        is(News.newer("1.x", "1.0"), false);
        is(News.newer("1.x", "0.9"), true);
        is(News.newer("1.-1", "1.0"), false);
        is(News.newer("1.0.", "1.0"), false);
        is(News.read(null, "general", "general", 2), null);
        // v0.0.2 audit: release tag validation (Update.fetch uses News.tagVersion).
        is(News.tagVersion("v0.0.2"), "0.0.2");
        is(News.tagVersion("V1.2.3"), "1.2.3");
        is(News.tagVersion("0.0.2"), "0.0.2");
        is(News.tagVersion("v0.0"), "0.0");
        is(News.tagVersion("v1.2.3.4"), "1.2.3.4");
        is(News.tagVersion("v"), null);
        is(News.tagVersion("V"), null);
        is(News.tagVersion(""), null);
        is(News.tagVersion("vv0.0.2"), null);
        is(News.tagVersion("v v0.0.2"), null);
        is(News.tagVersion(" v0.0.2"), null);
        is(News.tagVersion("v0.0.2 "), null);
        is(News.tagVersion("v0.0.2-beta"), null);
        is(News.tagVersion("v0.0.2\n"), null);
        is(News.tagVersion("v1"), null);
        is(News.tagVersion("v1.2.3.4.5"), null);
        is(News.tagVersion("v12345.0"), null);
        is(News.tagVersion("v0.12345"), null);
        is(News.tagVersion("v1e999"), null);
        is(News.tagVersion("v0.0.2; reboot"), null);
        is(News.tagVersion(Integer.valueOf(1)), null);
        is(News.tagVersion(Double.valueOf(Double.POSITIVE_INFINITY)), null);
        is(News.tagVersion(Boolean.TRUE), null);
        is(News.tagVersion(new Object()), null);
        is(News.tagVersion(null), null);
        // v0.4.8 (PadCTS v1.3.8 cross-patch): the canonical release tag is lower-case "v" + the exact version text.
        is(News.releaseTag("v0.4.8"), "0.4.8");
        is(News.releaseTag("v1.2.3.4"), "1.2.3.4");
        is(News.releaseTag("V0.4.8"), null);
        is(News.releaseTag("0.4.8"), null);
        is(News.releaseTag("vv0.4.8"), null);
        is(News.releaseTag("v0.4.8 "), null);
        is(News.releaseTag(" v0.4.8"), null);
        is(News.releaseTag("v0.4.8-beta"), null);
        is(News.releaseTag("v"), null);
        is(News.releaseTag("v1"), null);
        is(News.releaseTag(""), null);
        is(News.releaseTag(null), null);
        is(News.releaseTag(Integer.valueOf(4)), null);
        is(News.releaseTag("v" + "1".repeat(70)), null);
        final StringBuilder veryLong = new StringBuilder("v");
        while (veryLong.length() < 100) veryLong.append('1');
        is(News.tagVersion(veryLong.toString()), null);
        final StringBuilder parts = new StringBuilder("v1");
        while (parts.length() < 80) parts.append(".1");
        is(News.tagVersion(parts.toString()), null);
        // v0.0.3 audit: Unicode whitespace / digits / surrogates / controls never slip through.
        is(News.tagVersion("\u00A0v0.0.3"), null);
        is(News.tagVersion("v0.0.3\u00A0"), null);
        is(News.tagVersion("v0.0.3\u2003"), null);
        is(News.tagVersion("v0.0.3\u2028"), null);
        is(News.tagVersion("v\uFF10.\uFF10.\uFF13"), null);
        is(News.tagVersion("v\u0660.\u0660.\u0663"), null);
        is(News.tagVersion("v0.0.3\ud800"), null);
        is(News.tagVersion("v0.0.3\u0000"), null);
        is(News.tagVersion("v0.0.3\n"), null);
        is(News.tagVersion("v0000.0000"), "0000.0000");
        // newer(): non-ASCII digits, Unicode spaces, signs and controls count as 0 instead of throwing.
        is(News.newer("\uFF11.\uFF10", "0.9"), false);
        is(News.newer("1.0", "\u0661.\u0660"), true);
        is(News.newer("\u00A01.0", "0.9"), false);
        is(News.newer("1.0\u00A0", "1.0"), false);
        is(News.newer("+1.0", "0.9"), false);
        is(News.newer("0.+1", "0.1"), false);
        is(News.newer("1.0\u0000", "1.0"), false);
        is(News.newer("0000000000000000000000000000001.0", "1.0"), false);
        is(News.newer("1.0", "0000000000000000000000000000001.0"), false);
        is(News.newer("1.0000000000000000000000000000001", "1.0"), true);
        if (a.length > 0) {  // what app/updates.py wrote
            final String[] w = a[1].split(",");
            try {
                final News t = News.read(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])), "UTF-8"), "general", "general", Integer.parseInt(w[0]));
                is(t.app + "," + above(t, 0, false) + "," + above(t, 0, true), a[1].substring(w[0].length() + 1));
            } catch (java.io.IOException x) {
                throw new AssertionError(x);
            }
        }
        System.out.println("list of updates ok");
    }
}
