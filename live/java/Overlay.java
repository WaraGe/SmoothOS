package dev.warage.smoothos;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * v1.1.0: a game's own preset laid over the user's choices for as long as that game is in front (Features returns the
 * resulting words as FG_CHOSEN when the interpolation starts). The keys and the values it accepts are the same as the
 * app's Presets (live/engine.txt, app/src/Presets.java); the ones it may set are the picture and Lab choices, never
 * "hold". Pure Java: OptionsTest.
 */
final class Overlay {
    static final String[] KEYS = {"engine", "lead", "more", "even", "small", "bar", "sharp", "dense", "npu"};

    private Overlay() {
    }

    private static boolean isSwitch(String k) {
        return k.equals("even") || k.equals("small") || k.equals("bar") || k.equals("sharp") || k.equals("dense") || k.equals("npu");
    }

    private static String valid(String t) {
        final int at = t.indexOf('=');
        if (at <= 0 || at != t.lastIndexOf('=')) return null;
        final String k = t.substring(0, at), v = t.substring(at + 1);
        switch (k) {
            case "engine": return v.equals("6") || v.equals("7") || v.equals("8") ? k : null;
            case "lead": return v.equals("auto") || v.equals("low") || v.equals("3") ? k : null;
            case "more": return v.equals("0") || v.equals("60") || v.equals("1") ? k : null;
            case "even": case "small": case "bar": case "sharp": case "dense": case "npu":
                return v.equals("0") || v.equals("1") ? k : null;
            default: return null;
        }
    }

    /** base words (the app's chosen words) with the preset tokens applied. Unknown or malformed tokens are ignored. */
    static String merge(String base, String preset) {
        final Map<String, String> m = parse(base);
        if (preset != null) for (String t : preset.split(" ")) {
            final String k = valid(t);
            if (k == null) continue;
            final String v = t.substring(t.indexOf('=') + 1);
            if (isSwitch(k) && v.equals("0")) m.remove(k);
            else m.put(k, v);
        }
        return words(m);
    }

    /** The words as key → value; a switch that stands alone ("even") is "1". */
    private static Map<String, String> parse(String words) {
        final Map<String, String> m = new LinkedHashMap<>();
        if (words == null) return m;
        for (String t : words.trim().split(" +")) {
            if (t.isEmpty()) continue;
            final int at = t.indexOf('=');
            if (at > 0) m.put(t.substring(0, at), t.substring(at + 1));
            else m.put(t, "1");
        }
        return m;
    }

    private static String words(Map<String, String> m) {
        final StringBuilder b = new StringBuilder();
        for (String k : KEYS) {
            final String v = m.get(k);
            if (v == null) continue;
            if (isSwitch(k) && !v.equals("1")) continue;
            b.append(b.length() == 0 ? "" : " ").append(k);
            if (!isSwitch(k)) b.append('=').append(v);
        }
        return b.toString();
    }

    static String value(String words, String key) {
        return parse(words).get(key);
    }

    /** True when these words run on the trial engine 8 with the NPU switch on. */
    static boolean npu(String words) {
        final Map<String, String> m = parse(words);
        return "8".equals(m.get("engine")) && "1".equals(m.get("npu"));
    }
}
