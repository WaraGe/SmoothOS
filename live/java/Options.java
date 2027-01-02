package dev.warage.smoothos;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * What the user's choices (../../live/engine.txt) mean for the picture: the size and the settings of Live. Part of the
 * engine; the app does not look at it. The rules between the choices are in engine.txt, too; the few repeated here only keep a
 * wrong combination from making a wrong plan. No Android here, so OptionsTest goes through every combination.
 */
final class Options {
    /** Refreshes from capture to picture: "3", "low" or "auto". */
    final String lead;
    /** Which SmoothEngine the user picked in the Lab: "6" (stable), "7" (trial: target frame) or "8" (trial: NPU). */
    final String engine;
    /** Frames a second the output is filled up to: "60", "120" or "" for twice the game. */
    final String goal;
    final boolean small, even, bar, sharp, dense;

    Options(String lead, String more, String engine, Predicate<String> chosen) {
        this.lead = "3".equals(lead) || "low".equals(lead) ? lead : "auto";
        this.engine = "7".equals(engine) || "8".equals(engine) ? engine : "6";
        even = chosen.test("even");
        small = chosen.test("small");
        // v1.1.0: the target frame (engine 7) is not part of the stable engine 6, and Low latency leaves it off as upstream
        // "1" is 120: up to engine 6 this was a switch for 120 fps, and who had it on keeps that
        final boolean trials = !this.engine.equals("6");
        goal = !trials || this.lead.equals("low") ? "" : "1".equals(more) ? "120" : "60".equals(more) ? "60" : "";
        bar = chosen.test("bar");
        sharp = chosen.test("sharp");
        dense = chosen.test("dense");
    }

    /** The size the interpolation works at, for a screen of w x h. */
    int[] size(int w, int h) {
        return small ? Plan.smaller(w, h) : new int[]{w, h};
    }

    byte[] plan(int w, int h) {
        return Plan.fine(w, h, dense);
    }

    /** The settings of Live (docs/FLAGS.md). */
    Map<String, String> environment() {
        final Map<String, String> e = new TreeMap<>();
        if (lead.equals("low")) e.put("FG_LOW_LATENCY", "1");
        if (!even) e.put("FG_UNEVEN", "1");
        if (!bar) e.put("FG_KEEPBAR", "1");
        if (!goal.isEmpty()) e.put("FG_GOAL", goal);
        if (sharp) e.put("FG_SHARP", "1");
        return e;
    }
}
