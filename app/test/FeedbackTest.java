package dev.warage.smoothos;

import java.io.ByteArrayInputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/** The address of the feedback form: short enough for Google, and the diagnostics come out of it as they went in. */
public class FeedbackTest {
    static final String FORM = "https://docs.google.com/forms/d/e/1FAIpQLSc0000000000000000000000000000000000000000000000000/viewform";

    public static void main(String[] args) throws Exception {
        final String head = "프레임 보간 0.21\n기기: AYN Odin3 (QTI SM8750)\nAndroid 15, build\n연결: 됨, 등록: 함\n기록(오래된 것부터):\n";
        final String small = head + "  1.0초 연결됨\n";
        final String a = Feedback.address(FORM, "entry.12", "entry.34", "AYN Odin3 & 앱 0.21", small, head.length());
        check(a.startsWith(FORM + "?usp=pp_url&entry.12=") && URLDecoder.decode(field(a, "entry.12"), "UTF-8").equals("AYN Odin3 & 앱 0.21"), "device");
        check(unpack(field(a, "entry.34")).equals(small), "a short report comes out whole");

        // Starter keeps 5,000 letters and Broker sends 1,500 bytes: that much goes in whole, even when it is hard to pack
        check(unpack(field(Feedback.address(FORM, "entry.12", "entry.34", "x", head + log(6500), head.length()), "entry.34")).equals(head + log(6500)), "the longest report comes out whole");

        final String log = log(20000), newest = log.substring(log.lastIndexOf("\n", log.length() - 2) + 1);
        final String b = Feedback.address(FORM, "entry.12", "entry.34", "x", head + log, head.length());
        final String out = unpack(field(b, "entry.34"));
        check(b.length() <= Feedback.LONGEST, "length " + b.length());
        check(out.startsWith(head + "(앞부분 생략)\n") && out.endsWith(newest), "the oldest lines go first");
        check(b.matches("[A-Za-z0-9:/?&=._%+*-]+"), "nothing left to escape");
        check(Feedback.engine(2, "0.24-e2", false, false).equals("SmoothEngine 2") && Feedback.engine(3, "x", false, true).equals("SmoothEngine 3 (시험판 x)")
                && Feedback.engine(3, "x", true, true).equals("SmoothEngine 3 (직접 만든 것 x)"), "engine");
        // v0.2.1 audit: an out-of-range log offset or null fields must not throw; the report is still packed whole.
        check(unpack(field(Feedback.address(FORM, "entry.12", "entry.34", null, small, 99999), "entry.34")).equals(small), "offset past the end");
        check(unpack(field(Feedback.address(FORM, "entry.12", "entry.34", "x", small, -5), "entry.34")).equals(small), "negative offset");
        check(unpack(field(Feedback.address(FORM, "entry.12", "entry.34", "x", null, 10), "entry.34")).isEmpty(), "null report");
        // v0.2.2 audit: the device line is masked here like the report (it used to go into the form as it was).
        final String secretDevice = "OPPO OPD2515 user@example.com " + "123-45-67890" + " token=" + "abcdefghijklmnop";
        final String dev = URLDecoder.decode(field(Feedback.address(FORM, "entry.12", "entry.34", secretDevice, small, head.length()), "entry.12"), "UTF-8");
        check(!dev.contains("user@example.com") && !dev.contains("123-45-67890") && !dev.contains("abcdefghijklmnop"), "device masked: " + dev);
        check(dev.contains("[email]") && dev.contains("[number]") && dev.contains("[masked]"), "device placeholders: " + dev);
        // an ordinary device line is unchanged by masking, and the report arrives already masked (not masked twice)
        final String plainDevice = "OPPO OPD2515, Android 17, 앱 0.2.2, SmoothEngine 3";
        check(URLDecoder.decode(field(Feedback.address(FORM, "entry.12", "entry.34", plainDevice, small, head.length()), "entry.12"), "UTF-8").equals(plainDevice), "plain device kept");
        final String alreadyMarch = head + "password=[masked], next line\n";
        check(unpack(field(Feedback.address(FORM, "entry.12", "entry.34", "x", alreadyMarch, head.length()), "entry.34")).equals(alreadyMarch), "report not masked again");
        // v0.2.5 audit: a tail that is ONE long line with no newline (e.g. a long trace or diagnostics line) must still
        // fit LONGEST — it used to return the whole over-long address. The newest suffix of the line is kept.
        final String huge1 = hugeLine(20000);
        final String d = Feedback.address(FORM, "entry.12", "entry.34", "x", head + huge1, head.length());
        check(d.length() <= Feedback.LONGEST, "single long tail line length " + d.length());
        check(d.matches("[A-Za-z0-9:/?&=._%+*-]+"), "long tail line address is plain");
        final String cut = "(앞부분 생략)\n";
        final String tailOut = unpack(field(d, "entry.34"));
        check(tailOut.startsWith(head + cut), "long tail line keeps the head and the cut marker");
        final String suffix = tailOut.substring((head + cut).length());
        check(suffix.length() > 100 && suffix.length() < huge1.length() && huge1.endsWith(suffix), "long tail line keeps only its newest suffix (" + suffix.length() + "/" + huge1.length() + ")");
        System.out.println("feedback address ok");
    }

    static String log(int letters) {
        final Random r = new Random(1);
        final StringBuilder b = new StringBuilder();
        for (int i = 0; b.length() < letters; ++i) b.append(String.format("%6d초 끊긴 뒤 다시 연결 %016x\n", i, r.nextLong()));
        return b.toString();
    }

    /** One incompressible line with no newline: the gzip size of the address stays close to the text length. */
    static String hugeLine(int letters) {
        final Random r = new Random(2);
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < letters; ++i) b.append("0123456789abcdef".charAt(r.nextInt(16)));
        return b.toString();
    }

    static String field(String url, String name) {
        final int i = url.indexOf("&" + name + "=") + name.length() + 2, end = url.indexOf('&', i);
        return end < 0 ? url.substring(i) : url.substring(i, end);
    }

    static String unpack(String s) throws Exception {
        check(s.startsWith("FG1."), "mark");
        return new String(new GZIPInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(s.substring(4)))).readAllBytes(), StandardCharsets.UTF_8);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
