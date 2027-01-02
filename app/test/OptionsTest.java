package dev.warage.smoothos;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The list of choices the engine gives the app (live/engine.txt), and what the engine makes of what comes back. */
public class OptionsTest {
    private static final String[] SWITCHES = {"small", "even", "bar", "npu", "sharp", "dense"};
    private static final Set<String> LATER = Set.of("sharp", "dense");  // 0.23 did not have them

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    /** The rules of engine.txt, written out: only switches flip together, a choice only changes itself. */
    private static Map<String, String> before(String key, boolean on, Set<String> now) {
        final Map<String, String> r = new TreeMap<>();
        if (now.contains(key) != on) r.put(key, on ? "1" : "0");
        return r;
    }

    private static boolean same(Options a, Options b) {
        return a.lead.equals(b.lead) && a.engine.equals(b.engine) && a.goal.equals(b.goal)
                && a.environment().equals(b.environment()) && Arrays.equals(a.size(1920, 1080), b.size(1920, 1080))
                && Arrays.equals(a.plan(1280, 720), b.plan(1280, 720));
    }

    /** As Engine reads it. */
    private static Options read(String words) {
        final Set<String> on = new HashSet<>(Arrays.asList(words.split(" ")));
        String lead = "auto", more = "0", engine = "6";
        for (String w : on) {
            if (w.startsWith("lead=")) lead = w.substring(5);
            else if (w.startsWith("more=")) more = w.substring(5);
            else if (w.startsWith("engine=")) engine = w.substring(7);
        }
        return new Options(lead, more, engine, on::contains);
    }

    public static void main(String[] args) throws Exception {
        final String text = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        final Choices c = Choices.parse(text);
        for (String l : text.split("\n")) check(l.matches("(#|section |switch |choice |option |needs |never |mutes |only |ask |number |for ).*"), "an unknown line: " + l);
        check(text.contains("\nnumber 8\n") && text.contains("\nfor general\n"), "engine number 8, for general");
        for (Choices.Item i : c.items) {
            check(i.page.equals("picture") || i.page.equals("lab") || i.page.equals("play"), "page: " + i.page);
            for (Choices.Item w : i.several() ? i.options : java.util.List.of(i)) for (String[] x : new String[][]{{w.korean, w.english}, {w.aboutKorean, w.aboutEnglish}})
                check(w.heading() && x == null || x[0].isEmpty() && x[1].isEmpty() && w.heading() || x[0].matches("(?s).*[가-힣].*") && !x[1].isEmpty() && !x[1].matches("(?s).*[가-힣].*"), "words: " + w.key + " " + x[0]);
        }
        final Set<String> all = new HashSet<>(Set.of("hold", "lead", "even", "small", "bar", "engine", "more", "npu", "sharp", "dense"));
        check(c.keys().equals(all), "Options and engine.txt know different choices: " + c.keys());
        for (String k : c.keys()) check(c.item(k).first.equals(k.equals("lead") ? "auto" : k.equals("engine") ? "6" : k.equals("even") || k.equals("bar") || k.equals("hold") ? "1" : "0"), "first: " + k);
        final Choices maker = Choices.parse("switch a|lab|0|가|A||\nonly a maker oppo oneplus realme\nswitch b|lab|0|나|B||\nswitch c|lab|0|다|C||\nnever b c\n");
        maker.here("Retroid", s -> false);
        check(!maker.offered(maker.item("a")) && !maker.words(k -> "1").contains("a"), "offered on another device");
        maker.here("OnePlus", s -> false);
        check(maker.offered(maker.item("a")) && maker.words(k -> "1").contains("a"), "not offered");
        check(maker.with("b", "1", Map.of("c", "1")::get).equals(Map.of("b", "1", "c", "0")), "never both");
        final Choices some = Choices.parse("switch a|lab|0|가|A||\nswitch b|lab|0|나|B||\nswitch c|lab|0|다|C||\nonly a maker ayn\nonly a service S\nonly b weather rain\nask c|제목|Title|글\\n줄|Text|켜기|On\n");
        some.here("AYN", "S"::equals);
        check(some.offered(some.item("a")) && !some.offered(some.item("b")) && some.offered(some.item("c")) && some.item("c").ask[2].equals("글\n줄"), "only and ask");
        some.here("AYN", s -> false);
        check(!some.offered(some.item("a")), "without the service");

        // v1.1.0: at first the stable engine 6 is chosen, so the target frame and the NPU are muted and left out of the words
        check(c.words(k -> null).equals("hold lead=auto even bar engine=6"), "at first: " + c.words(k -> null));
        check(c.words(k -> "nonsense").equals(c.words(k -> null)), "nothing kept is the same as first");
        check(c.muted(k -> null).keySet().equals(Set.of("more", "npu")), "engine 6 mutes target frame and NPU: " + c.muted(k -> null).keySet());
        check(c.muted(k -> k.equals("engine") ? "7" : null).keySet().equals(Set.of("npu")), "engine 7 allows the target frame but not the NPU");
        check(c.muted(k -> k.equals("engine") ? "8" : null).isEmpty(), "engine 8 allows both");
        check(c.muted(k -> k.equals("engine") ? "8" : k.equals("lead") ? "low" : null).keySet().equals(Set.of("more")), "low latency still mutes the target frame");
        check(Choices.migrateEngine(null, "1").equals(Map.of("engine", "7")) && Choices.migrateEngine(null, "0").isEmpty()
                && Choices.migrateEngine("6", "1").isEmpty() && Choices.migrateEngine(null, null).isEmpty(), "v1.1.0 migration keeps the old 120 fps switch on engine 7");

        final int n = SWITCHES.length;
        final byte[] fine = Plan.fine(1280, 720), dense = Plan.fine(1280, 720, true), large = Plan.fine(1920, 1080);
        check(!Arrays.equals(fine, dense), "dense does nothing");
        int combos = 0;
        for (String lead : new String[]{"auto", "low", "3"}) for (String engine : new String[]{"6", "7", "8"}) for (String more : new String[]{"0", "60", "1"})
            for (int mask = 0; mask < 1 << n; ++mask) {
                ++combos;
                final Set<String> on = new HashSet<>();
                final Map<String, String> kept = new HashMap<>(Map.of("lead", lead, "engine", engine, "more", more));
                for (int k = 0; k < n; ++k) {
                    if ((mask >> k & 1) != 0) on.add(SWITCHES[k]);
                    kept.put(SWITCHES[k], on.contains(SWITCHES[k]) ? "1" : "0");
                }
                final Options o = new Options(lead, more, engine, on::contains);
                final String at = lead + " engine=" + engine + " more=" + more + " " + on;
                final boolean low = lead.equals("low");
                final String want = engine.equals("6") || low ? "" : "1".equals(more) ? "120" : "60".equals(more) ? "60" : "";
                check(o.goal.equals(want), "goal " + want + ": " + at);
                check(Arrays.equals(o.plan(1280, 720), on.contains("dense") ? dense : fine) && Arrays.equals(o.plan(1920, 1080), large), "plan: " + at);
                final Map<String, String> e = o.environment();
                check(java.util.Objects.equals(e.get("FG_GOAL"), want.isEmpty() ? null : want), "FG_GOAL: " + at);
                check(e.containsKey("FG_LOW_LATENCY") == low && e.containsKey("FG_SHARP") == on.contains("sharp"), at);
                check(e.containsKey("FG_UNEVEN") != on.contains("even") && e.containsKey("FG_KEEPBAR") != on.contains("bar"), at);
                check((o.size(1920, 1080)[0] == 1440) == on.contains("small"), "size: " + at);
                // the app leaves out what does not apply, and that changes nothing the engine sees
                final String words = c.words(kept::get);
                check(same(o, read(words)), "words: " + at + " gives " + words);
                for (String k : c.muted(kept::get).keySet()) check(!words.matches("(.* )?" + k + "(=.*)?( .*)?") && !words.matches("(.* )?" + k + "( .*)?"), "muted: " + k + " " + at);
                if (engine.equals("6")) check(!words.contains("more=") && !words.contains("npu"), "engine 6 words: " + words);
                if (engine.equals("7")) check(!words.contains("npu"), "engine 7 has no NPU: " + words);
                if (engine.equals("8")) check(words.contains("npu") == (on.contains("npu") && !low) || (on.contains("npu") && words.contains("npu")), "engine 8 NPU: " + at);
                // a switch only changes itself; the choices only change themselves
                for (String key : SWITCHES) for (boolean to : new boolean[]{false, true}) {
                    final Map<String, String> change = c.with(key, to ? "1" : "0", kept::get);
                    check(change.equals(before(key, to, on)), key + " " + to + ": " + at + " gives " + change);
                }
                for (String to : new String[]{"auto", "low", "3"}) check(c.with("lead", to, kept::get).equals(to.equals(lead) ? Map.of() : Map.of("lead", to)), "lead " + to + ": " + at);
                for (String to : new String[]{"6", "7", "8"}) check(c.with("engine", to, kept::get).equals(to.equals(engine) ? Map.of() : Map.of("engine", to)), "engine " + to + ": " + at);
                for (String to : new String[]{"0", "60", "1"}) check(c.with("more", to, kept::get).equals(to.equals(more) ? Map.of() : Map.of("more", to)), "more " + to + ": " + at);
                // the choices of versions before give the same; the old 120 fps switch stays on through the migration
                final Map<String, Boolean> old = new HashMap<>();
                for (String k : SWITCHES) if (!LATER.contains(k) && !k.equals("npu")) old.put(k, on.contains(k));
                old.put("stable", lead.equals("3"));
                old.put("lowLatency", low);
                old.put("fine", true);
                final Map<String, String> now = Choices.since023(old::get);
                final Map<String, String> kept2 = new HashMap<>(now);
                kept2.putAll(Choices.migrateEngine(kept2.get("engine"), kept2.get("more")));
                final String w2 = c.words(kept2::get);
                final Set<String> on2 = new HashSet<>();
                for (String k : SWITCHES) if (c.on(k, kept2::get)) on2.add(k);
                check(!on2.contains("npu") && read(w2).engine.equals(now.get("more") != null && now.get("more").equals("1") ? "7" : "6"), "since 0.23: " + at + " gives " + now);
                check(!read(w2).goal.isEmpty() == (low ? false : "1".equals(now.get("more"))), "since 0.23 goal: " + at);
            }
        check(Choices.since023(k -> null).isEmpty(), "a new installation");
        check(Choices.since023(Map.of("more", true, "even", true, "light", true, "hud", true)::get).equals(Map.of("more", "0", "even", "1")), "more pictures without the new method did nothing");
        // v1.1.0: the per-game preset overlay (live/java/Overlay.java) laid over the app's chosen words
        final String baseWords = "lead=auto even bar engine=6";
        check(Overlay.merge(baseWords, "").equals("engine=6 lead=auto even bar"), "base words normalised in key order");
        check(Overlay.merge(baseWords, "engine=7 more=1").equals("engine=7 lead=auto more=1 even bar"), "preset turns on engine 7 and target 120");
        check(Overlay.merge("engine=7 lead=auto more=1 even bar", "engine=6 more=0 even=0").equals("engine=6 lead=auto more=0 bar"), "preset turns switches off and restores engine 6");
        check(Overlay.merge("engine=8 lead=auto even bar npu", "sharp=1 small=1").equals("engine=8 lead=auto even small bar sharp npu"), "preset adds sharp and small");
        check(Overlay.merge(baseWords, "bad=1 engine=9 lead=sideways").equals("engine=6 lead=auto even bar"), "unknown or malformed preset tokens are ignored");
        check(Overlay.npu("engine=8 lead=auto npu") && !Overlay.npu("engine=8 lead=auto") && !Overlay.npu("engine=7 lead=auto npu")
                && !Overlay.npu("engine=6 lead=auto"), "the NPU runs only on engine 8 with its switch on");
        final Options viaOverlay = read(Overlay.merge(baseWords, "engine=7 more=60"));
        check(viaOverlay.goal.equals("60") && viaOverlay.engine.equals("7"), "an overlaid preset reaches Options: " + Overlay.merge(baseWords, "engine=7 more=60"));
        final Options overNpu = read(Overlay.merge(baseWords, "engine=8 npu=1"));
        check(Overlay.npu(Overlay.merge(baseWords, "engine=8 npu=1")) && overNpu.environment().containsKey("FG_LOW_LATENCY") == false,
                "a per-game preset can run engine 8 with the NPU");
        System.out.println(combos + " combinations of the options ok (engine 6 / 7 / 8)");
    }
}
