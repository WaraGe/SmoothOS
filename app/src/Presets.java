package dev.warage.smoothos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.1.0: one-tap interpolation / picture presets and per-game preset assignments.
 *
 * A preset is a fixed set of engine choices (live/engine.txt keys). The same tokens are written to the user's choices
 * when a preset is applied in one tap, and stored per game package for the engine to lay over the choices while that
 * game is in front (features: FG_CHOSEN in the start environment). Pure Java: VrrTest v070.
 */
final class Presets {
    static final String[] IDS = {"stable", "clarity", "lowlat", "saver", "target120"};
    /** Engine choices a preset may set, in the order they go into the words. */
    static final String[] KEYS = {"engine", "lead", "more", "even", "small", "bar", "sharp", "dense", "npu"};
    static final int MAX_RAW = 4096, MAX_ENTRIES = 256;
    /** Same package rule as Vrr.PACKAGE_PATTERN / PACKAGE_MAX; kept here so Presets stays pure for OptionsTest. */
    static final String PKG_PATTERN = "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+";
    static final int PKG_MAX = 128;

    static boolean validPkg(String p) {
        return p != null && p.length() <= PKG_MAX && p.matches(PKG_PATTERN);
    }

    private Presets() {
    }

    /** The preset's engine choices as tokens: `key=value`, one space between. */
    static String tokens(String id) {
        switch (id == null ? "" : id) {
            case "clarity":   return "engine=6 lead=auto even=1 small=0 bar=1 sharp=1 dense=1 more=0 npu=0";
            case "lowlat":    return "engine=6 lead=low even=1 small=0 bar=1 sharp=0 dense=0 more=0 npu=0";
            case "saver":     return "engine=6 lead=3 even=0 small=1 bar=1 sharp=0 dense=0 more=0 npu=0";
            case "target120": return "engine=7 lead=auto even=1 small=0 bar=1 sharp=0 dense=0 more=1 npu=0";
            default:          return "engine=6 lead=auto even=1 small=0 bar=1 sharp=0 dense=0 more=0 npu=0";
        }
    }

    /** The preset as choice key → value, for writing into the stored choices. */
    static Map<String, String> choices(String id) {
        final Map<String, String> m = new LinkedHashMap<>();
        for (String t : tokens(id).split(" ")) {
            final int at = t.indexOf('=');
            if (at > 0) m.put(t.substring(0, at), t.substring(at + 1));
        }
        return m;
    }

    /** True when every token is a known engine choice key with an allowed value. */
    static boolean validTokens(String tokens) {
        if (tokens == null || tokens.isEmpty() || tokens.length() > 200) return false;
        for (String t : tokens.split(" ")) if (validToken(t) == null) return false;
        return true;
    }

    private static String validToken(String t) {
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

    /**
     * Keeps only well-formed `pkg=token,token,...` entries (valid package name, valid tokens, at most MAX_ENTRIES),
     * rebuilt in a canonical form, or "" when the text is too long or nothing is left. Never throws.
     */
    static String sanitize(String raw) {
        if (raw == null || raw.length() > MAX_RAW) return "";
        final StringBuilder b = new StringBuilder();
        int entries = 0;
        for (String e : raw.trim().split(" +")) {
            if (e.isEmpty() || entries >= MAX_ENTRIES) continue;
            final int at = e.indexOf('=');
            if (at <= 0 || at == e.length() - 1) continue;
            final String pkg = e.substring(0, at);
            if (!validPkg(pkg)) continue;
            final String[] ts = e.substring(at + 1).split(",");
            final StringBuilder one = new StringBuilder();
            for (String t : ts) if (validToken(t) != null) one.append(one.length() == 0 ? "" : ",").append(t);
            if (one.length() == 0) continue;
            b.append(b.length() == 0 ? "" : " ").append(pkg).append('=').append(one);
            ++entries;
        }
        return b.toString();
    }

    /** package → tokens of the sanctioned text. */
    static Map<String, String> parse(String raw) {
        final Map<String, String> m = new LinkedHashMap<>();
        for (String e : sanitize(raw).split(" ")) {
            if (e.isEmpty()) continue;
            final int at = e.indexOf('=');
            m.put(e.substring(0, at), e.substring(at + 1));
        }
        return m;
    }

    /** The same text with one package's tokens set, or removed when tokens is empty or invalid. */
    static String with(String raw, String pkg, String tokens) {
        if (pkg == null || !validPkg(pkg)) return sanitize(raw);
        final Map<String, String> m = parse(raw);
        if (tokens == null || tokens.isEmpty()) m.remove(pkg);
        else if (validTokens(tokens)) m.put(pkg, tokens);
        final StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (b.length() > 0) b.append(' ');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return sanitize(b.toString());
    }

    /** The ten tokens as a list (for the tests). */
    static List<String> list(String tokens) {
        return new ArrayList<>(Arrays.asList(tokens.split(" ")));
    }
}
