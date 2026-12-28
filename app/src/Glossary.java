package dev.warage.smoothos;

/**
 * SmoothOS v0.0.7: plain-language glossary for the unfamiliar terms on the 120Hz page and the 120Hz Doctor.
 *
 * <p>Every term has a one-line core ({@code g_<id>_core}) and a one-line caveat ({@code g_<id>_caveat}) in
 * all six languages, plus its display name ({@code g_<id>_name}). No Android here so VrrTest checks the
 * coverage on a PC.
 */
final class Glossary {
    /** Terms in the order of the glossary card. */
    static final String[] IDS = {
            "touchidle", "adfr", "oplusscreenmode", "floor", "priority_memc", "bind_mount", "timestats", "soft_reboot",
            // v0.1.1: every Doctor row now has at least one plain-language term (rows 1 and 4 used to have none).
            "helper", "active_mode",
            // v0.1.5: the ColorOS refresh-rate priority reference table (dsk66625 material, marked unverified on OPD2515).
            "priority_table",
            // v0.2.1: the built-in SmoothEngine 3 (range.comp, upstream PC +0.3~0.5 ms/frame, honest limits, GPL-3.0-or-later).
            "smoothengine"
    };

    /** Terms shown beside each 120Hz Doctor row; the index is Vrr.DOC_HELPER .. Vrr.DOC_FPS. */
    private static final String[][] DOC_TERMS = {
            {"helper"},                           // DOC_HELPER (v0.1.1)
            {"touchidle", "adfr"},                // DOC_TOUCH
            {"bind_mount"},                       // DOC_CONFIG
            {"active_mode", "priority_table"},   // DOC_ACTIVE (v0.1.1; v0.1.5 priority reference table)
            {"floor"},                            // DOC_SETTINGS
            {"priority_memc", "oplusscreenmode"}, // DOC_VOTE
            {"timestats"}                         // DOC_FPS
    };

    /** Terms placed beside the 120Hz page controls (status rows and folds). */
    static final String[] PAGE_TERMS = {"touchidle", "adfr", "bind_mount", "floor", "oplusscreenmode", "priority_memc", "timestats", "soft_reboot", "smoothengine"};

    static boolean known(String id) {
        if (id == null) return false;
        for (String x : IDS) if (x.equals(id)) return true;
        return false;
    }

    /** The glossary terms for a Doctor row (defensive copy; empty for rows without a term). */
    static String[] termsForDocRow(int row) {
        if (row < 0 || row >= DOC_TERMS.length) return new String[0];
        return DOC_TERMS[row].clone();
    }

    static String name(String id) {
        return known(id) ? Lang.s("g_" + id + "_name") : "";
    }

    static String core(String id) {
        return known(id) ? Lang.s("g_" + id + "_core") : "";
    }

    static String caveat(String id) {
        return known(id) ? Lang.s("g_" + id + "_caveat") : "";
    }

    /** One-line core + one-line caveat, shown in an opaque Ui.dialog. */
    static String body(String id) {
        if (!known(id)) return "";
        return Lang.s("s_glossary_core") + ": " + core(id) + "\n" + Lang.s("s_glossary_caveat") + ": " + caveat(id);
    }

    private Glossary() {
    }
}
