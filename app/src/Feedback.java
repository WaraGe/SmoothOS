package dev.warage.smoothos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPOutputStream;

/**
 * The address of the feedback form with the diagnostics filled in, for those without a GitHub account. The form
 * takes about 8,000 characters in an address and a Korean letter costs nine of them, so the diagnostics go in
 * packed: tools/feedback/devices.py unpacks them. Nothing Android in here, so that tools/test.sh can run it.
 */
final class Feedback {
    /** What tools/feedback/form.gs printed. */
    static final String FORM = "", DEVICE = "entry.484374718", DIAG = "entry.1622681009";

    static final int LONGEST = 7500;
    private static final String CUT = "(앞부분 생략)\n";

    /** `log` is where the log starts in `report`; its oldest lines go first when all of it would be too long. */
    static String address(String form, String deviceEntry, String diagEntry, String device, String report, int log) throws IOException {
        if (report == null) report = "";
        if (device == null) device = "";
        // v0.2.2 audit: the device line (manufacturer, model, Android, app and engine) went into the form unmasked,
        // while the report was already masked at its source (Starter.report). Mask it here, once, so a model string or
        // engine name that holds an e-mail, serial or token cannot leak through the form address. The report itself is
        // not masked again: it is masked exactly once, where it is built (v0.2.3 made Vrr.mask idempotent, so masking
        // it again would be harmless, but one masking point stays simpler to follow).
        device = Vrr.mask(device);
        // v0.2.1 audit: an out-of-range log offset (negative, past the end, or 0 from a missing marker) used to throw
        // StringIndexOutOfBounds; clamp it instead so the whole report is still packed and sent.
        final int at = Math.max(0, Math.min(log, report.length()));
        final String start = form + "?usp=pp_url&" + deviceEntry + "=" + java.net.URLEncoder.encode(device, "UTF-8") + "&" + diagEntry + "=";
        final String head = report.substring(0, at);
        String tail = report.substring(at), cut = "";
        for (; ; ) {
            final String all = start + pack(head + cut + tail);
            final int line = tail.indexOf('\n');
            if (all.length() <= LONGEST) return all;
            if (line >= 0) {
                tail = tail.substring(line + 1);
                cut = CUT;
                continue;
            }
            // v0.2.5 audit: the rest is one line with no newline (e.g. a long trace or diagnostics line that did not end
            // in one). Whole lines cannot shorten it any more, so drop the oldest characters of that line too and keep its
            // newest suffix: the address never exceeds LONGEST unless even the head alone is longer.
            if (tail.isEmpty()) return all;
            int lo = 0, hi = tail.length();
            while (lo < hi) {
                final int mid = (lo + hi) >>> 1;
                final String candidate = start + pack(head + CUT + tail.substring(mid));
                if (candidate.length() <= LONGEST) hi = mid;
                else lo = mid + 1;
            }
            while (lo < tail.length() && (start + pack(head + CUT + tail.substring(lo))).length() > LONGEST) ++lo;
            return start + pack(head + CUT + tail.substring(lo));
        }
    }

    /** The engine in the line about the device: its number, and its name if it is not one given out for everyone. */
    static String engine(int number, String name, boolean foreign, boolean trial) {
        return "SmoothEngine " + number + (foreign ? " (직접 만든 것 " + name + ")" : trial ? " (시험판 " + name + ")" : "");
    }

    /** Letters that need no escaping in an address. */
    static String pack(String s) throws IOException {
        final ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(b)) {
            z.write(s.getBytes(StandardCharsets.UTF_8));
        }
        return "FG1." + Base64.getUrlEncoder().withoutPadding().encodeToString(b.toByteArray());
    }
}
