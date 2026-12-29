package dev.warage.smoothos;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * v0.3.6: the real Packs.load / recover / customOff code paths driven directly on a fake in-memory disk (FakeFs).
 * Only the smallest Android stand-ins live beside it (app/test/stand-ins/packs: Context, SharedPreferences,
 * AssetManager, Build, Link, Update) plus a throwaway RSA key and self-signed certificate made only for this test.
 * Run by tools/test.sh on a PC: java -cp out/test/packs-classes dev.warage.smoothos.PacksFsTest live/engine.txt
 *
 * What it checks on the fake disk: recovery of a leftover official engine-before.dll, a transient read failure
 * kept and retried, an unusable backup dropped once, a move failure kept for the next load, loading a sound
 * engine.dll and removing a leftover temp file, a vanished engine, an overtaken engine retired quietly, and
 * customOff keeping an official backup while dropping a foreign one / a foreign engine in use.
 * v0.3.7 adds the take / drop / dropFailed paths (145 checks): installing from the built-in engine and on top of an
 * existing one, restoring the old engine after a failed move, a failed restore state, leftover engine-new.dll
 * cleanup, orphan engine-before.dll cleanup, the unknown-maker asking flow and trust(), going back and recording
 * left / failed engines, recovery after a failed drop restore, late dropFailed reports and the busy guards.
 */
public class PacksFsTest {
    private static int checks, failed;

    private static void yes(boolean ok, String what) {
        ++checks;
        if (!ok) {
            ++failed;
            System.out.println("FAIL: " + what);
        }
    }

    private static void no(boolean ok, String what) {
        yes(!ok, what);
    }

    private static void is(Object got, Object want, String what) {
        ++checks;
        if (got == null ? want != null : !got.equals(want)) {
            ++failed;
            System.out.println("FAIL: " + what + " — got " + got + ", want " + want);
        }
    }

    /** A throwaway RSA key + self-signed certificate made only for this test (never part of the app or its key). */
    private static final String CERT_DER =
            "MIIEITCCAomgAwIBAgIUVuXkxxkMJSVGtqboNkwsbrKwlHQwDQYJKoZIhvcNAQELBQAwIDEeMBwGA1UEAwwVc21vb3Rob3Mg"
            + "ZmFrZSBmcyB0ZXN0MB4XDTI2MTIyODE1MDgwMVoXDTM2MTIyNTE1MDgwMVowIDEeMBwGA1UEAwwVc21vb3Rob3MgZmFrZSBm"
            + "cyB0ZXN0MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAm4LKJew34uzQc5jGf7w1i0Nn+ROk+uZAZtou+uI6mLzr"
            + "GSFt6oArQI7AmjgtEn4nqe9Ia4sftQ5AwK3cTh87ParUHegq6tSRs49dSf/uehzC+/TqN6PgiNYh2VxHQyNpzNce4MHbzKxM"
            + "/9yOOFRuO2j3wu3qIpv2wyUMl40Bsd9lSQMaj8SuS73ieIkuf9ZWeBizrQj1PzYTe0DJcMmqDNYfV4w+tIKPwQi4GEaXeqsT"
            + "xFyzpYiimMx1JyI9Z3jOCK/e2FNhCgnFBrXC4hV6/ojZIVqeytBMk56pvC1DTbLF3kIV+0li7hkBGALtZyYIyKPC6eg+u2rF"
            + "p4vkQnDXPWEf7V9yZS7tWdaZe/l0AjuDWnglNw70Fs6DwgFEUEXgwSuyi3kNEaNVE65h72McCq9BMCq23cWWhcC8EGTH+oQ3"
            + "65pi+PwdZ561ekyfx4ln4DcXir5CEfHIQydN0ynLikI84j3BYRXRNZFPg/EF6IhPbGbsiGBk38XUEPpG+ot9AgMBAAGjUzBR"
            + "MB0GA1UdDgQWBBQmVVez7ahz7lx1MJtZpu3Ik4kvbjAfBgNVHSMEGDAWgBQmVVez7ahz7lx1MJtZpu3Ik4kvbjAPBgNVHRMB"
            + "Af8EBTADAQH/MA0GCSqGSIb3DQEBCwUAA4IBgQBtk3IFVB88MjoaiblQdaXRGzDb8Qa7X3ek8CS/reN7bVxW5PtZjo6sEZky"
            + "MIrF85UsZ327syxrdGSA8iraTo38ObMi8tV0Gz7F8FK/YNBioSzadQmxGh1er3vQqTlAJ387Gx/+Kr77SUhE/uaWcSw3F4I7"
            + "WjLQ+tiO7tqDMk6CWL+b29qMHb6VT6K6FPMt6E4P+4VQIF+23aMLdxC96ZmGlKOYdHYMqMzDmZ8FaZfjiIY6lM2Si3timtc2"
            + "VEhz1lH55bB5MAJYwqR0Nw9CqX1wt+/vbcehmniAnapjJb3qu/0q/gQ7BHodH7rfbcknwrbvC/DM9xG1KyYnvzZjqXhZYaw7"
            + "Zzk2s6LOBoeTfaU0t5zK3vEy6G+KQ3xHJSLDzyDejGwCWLTqpsWTZF9og7NEvzQOEjhax1cdLjN42Wt6WbH9P+BxVaKaH84D"
            + "pLuT/koTFZwtqbFsy8mhIKMGDQSZuLh3HSb0KhWlwU7K5lG7yo0LThif/QHIB9zzur+bqOQ=";
    private static final String KEY_PK8 =
            "MIIG/QIBADANBgkqhkiG9w0BAQEFAASCBucwggbjAgEAAoIBgQCbgsol7Dfi7NBzmMZ/vDWLQ2f5E6T65kBm2i764jqYvOsZ"
            + "IW3qgCtAjsCaOC0Sfiep70hrix+1DkDArdxOHzs9qtQd6Crq1JGzj11J/+56HML79Oo3o+CI1iHZXEdDI2nM1x7gwdvMrEz/"
            + "3I44VG47aPfC7eoim/bDJQyXjQGx32VJAxqPxK5LveJ4iS5/1lZ4GLOtCPU/NhN7QMlwyaoM1h9XjD60go/BCLgYRpd6qxPE"
            + "XLOliKKYzHUnIj1neM4Ir97YU2EKCcUGtcLiFXr+iNkhWp7K0EyTnqm8LUNNssXeQhX7SWLuGQEYAu1nJgjIo8Lp6D67asWn"
            + "i+RCcNc9YR/tX3JlLu1Z1pl7+XQCO4NaeCU3DvQWzoPCAURQReDBK7KLeQ0Ro1UTrmHvYxwKr0EwKrbdxZaFwLwQZMf6hDfr"
            + "mmL4/B1nnrV6TJ/HiWfgNxeKvkIR8chDJ03TKcuKQjziPcFhFdE1kU+D8QXoiE9sZuyIYGTfxdQQ+kb6i30CAwEAAQKCAYAH"
            + "ApMOuRJ+2/p8j4E5LliCjdgQwgowljMGf+TYwdxu2KtHX3qnNL5eY2D6wrgDaqTqk+MBmAymmn0gQmYZLm669amorHfMzKbB"
            + "v59ur8cGAahnd6+cMPq06GQvumlq9Rx2k6bsbki0dfrlmMFfeCzc6Dss8hEZHMs3mkKyTTSrmjykWSu4Gd9agjWEhfiO4jBV"
            + "KxXkYbA+eHdR2caK20hbWkag6W1FMVJ+GuDDlWEMMkyKkDw35Mwhk6vfRvuaH7el7NSfLIiPifvOCjIjm0o8BVV4voSDuGqn"
            + "EMvkBOgwtEL7d511cE5FDlbDkoiBQEAoIZBMAnDxdKTmv1ya8jNZfHkcuHE2GojKommPLLGpinjyLa8ebFoJLjgjfHRh5pyq"
            + "WhA4tELChj4E+IOy7wV9luzmEkQdQ9Aqfar4NBq425Fx820BpcOFg9UXQCAKthEB0h3Uf84vb3mqXnEJJelDMMwge5tZuShZ"
            + "RhAX5mg2iA4vvVuIsoPaQjbF6P1x6HkCgcEAzcRsho+mkfiDGGXV4FnMzu+mkVBX/6WLrgJzg8GqvNSOjqx9Yb/3SOaUhwKz"
            + "1De2PG+80ApBZlBglb65A8o4L6WzwvOADgH/Sd0I3u2MHyxSJXtcqdSD9nNemy5CzbNQOAZSvrdYTufY14Qjy24qPaksSeuM"
            + "rpAuOSHZ7NCG/xed8KNXLFR103szQBzZ4r2FIdSbWuah12SdYeL6EDcbLow4WLHJ5R4wWe+7Kg4knz7Sm3pPP6pvtcVNut4g"
            + "VoWlAoHBAMF5jnBA7J09Da0PolPSs3dzdcG3SDl2gDXsBlD2DV3w2jO88Zx7V7oHLWGNo4zBndbb4WV5eV23uqD/VUn55INR"
            + "AHr2bUy75dZU7PVTaQECMfO/KvBdKx/sHNYvEP2Oz5+if1c1//7kbQfB8F9L2B6o7cDc0S/uCBB/ILcEERC3VjFlOzyRXqJt"
            + "gLQicjiVDsCghFKJKmaO5FAndS5L18F10oNfvm/QMbUZXqDbRCotJ3qXMT4MSICWC34Og+72+QKBwQDIo9+u1iP18fzirWn/"
            + "eZDbt5MT3uPvw9yPsJQyxYVW22ymcktQJX9a9nudqmTvaeOoysuxkE51FasYWQDPUT+4NjsyvX0AK7Jis8USm08mlnEDW2bf"
            + "svl6NsTpTBKXwWFXP9MvZFgXmLs4awD8PE+0EGG/Mo/bJ3vq+bcl06/OzZiULLGz6Cd8L4Wp3ngXP/WxJz7VRE5LWTCdYlWz"
            + "uggnO1M2KSZU4zsCd2BpgaD0Jq32LS1ZRzfmZp2EuVOPCoECgcBjJFYQQcS+Il4Ss7M7/vmGGX1bQf9ZqtaySvtFm4BoBhba"
            + "clThGfdvVWQ03C7V3xVx14TdyeyeUJrrC0x6NvqZK/XyDLsfmh2Bwk0WvaJOKQDN5cUsHKIPnp98RewP8pGEPPHCD+LZi9Yv"
            + "Jnt1adkahPgoXz82r2Qkh/CMuCHCjiA1+ajsNZXn5/MO26PqSL+hh9+mp7E5krl+NWn/yk+KTEUOmw5sH6SJJ7Hs/c8lSbQ0"
            + "RquuHv88HSdQdkG3P4kCgcBWKwZbvAHDYwoMHmee+HXBD/vffI4uQhzVhNcrUD+xQtyWZhIJYnSU7csObXcf0Qk/OvECmaLw"
            + "CayPr3hoWAKFpxj+ssiIv7uHDVlTcgKKVSrxam91OorX9qZw+Q/yfPz2/CTMwEdUG5vwwyAc03bA9HD/KHZR0SO6Q5uPejTV"
            + "aZEfIUMXZiA0y6KW0fuIfDyAvcvu2Be9i9uQjQLUrba9Ho2ATy7V2v4BefQ+UXvQPj6yrqfq1CUZEZgef2lSTUk=";

    private static byte[] zip(String about) throws IOException {
        final ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (String n : new String[]{"classes.dex", "engine.txt", "liblive.so"}) {
                z.putNextEntry(new ZipEntry(n));
                z.write(n.equals("engine.txt") ? about.getBytes(StandardCharsets.UTF_8) : n.getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return b.toByteArray();
    }

    /** As pack.py does: the signed engine (magic, two-byte signature length, signature, zip). */
    private static byte[] signed(byte[] zip, PrivateKey k) throws Exception {
        final Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(k);
        s.update(Pack.PURPOSE);
        s.update(zip);
        final byte[] g = s.sign();
        final ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(Pack.MAGIC);
        b.write(g.length >> 8);
        b.write(g.length);
        b.write(g);
        b.write(zip);
        return b.toByteArray();
    }

    /** The whole DLL as Packs stores it: MZ header, the signed engine, its length (4 bytes) and the FGED tail. */
    private static byte[] dll(byte[] signedEngine) {
        final ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write('M');
        b.write('Z');
        b.write(1);
        b.write(2);
        b.write(3);
        b.write(4);
        b.write(signedEngine, 0, signedEngine.length);
        final int n = signedEngine.length;
        b.write(n >>> 24);
        b.write(n >>> 16);
        b.write(n >>> 8);
        b.write(n);
        b.write('F');
        b.write('G');
        b.write('E');
        b.write('D');
        return b.toByteArray();
    }

    private static String about(String name, String ko, String en, byte[] engineTxt) {
        return "api " + Pack.API + "\nname " + name + "\nko " + ko + "\nen " + en + "\n" + new String(engineTxt, StandardCharsets.UTF_8);
    }

    /** An engine of this app's maker (signed with the throwaway test key that the fake engine.cer names). */
    private static byte[] official(byte[] engineTxt, PrivateKey appKey) throws Exception {
        return dll(signed(zip(about("test-eng", "테스트 엔진", "test engine", engineTxt)), appKey));
    }

    /** Another official engine with its own name (a different content id) for take / drop scenarios. */
    private static byte[] officialNamed(String name, byte[] engineTxt, PrivateKey appKey) throws Exception {
        return dll(signed(zip(about(name, "테스트 엔진", "test engine", engineTxt)), appKey));
    }

    /** A custom engine: signed with another key and carrying its maker's public key in maker.txt. */
    private static byte[] foreign(byte[] engineTxt, KeyPair other) throws Exception {
        final ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (String n : new String[]{"classes.dex", "engine.txt", "liblive.so"}) {
                z.putNextEntry(new ZipEntry(n));
                z.write(n.equals("engine.txt") ? about("custom-eng", "직접 만든 엔진", "custom engine", engineTxt).getBytes(StandardCharsets.UTF_8) : n.getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry(Pack.MAKER));
            z.write(Base64.getEncoder().encode(other.getPublic().getEncoded()));
            z.closeEntry();
        }
        return dll(signed(b.toByteArray(), other.getPrivate()));
    }

    /** In-memory SharedPreferences (Link.prefs). */
    static final class MemPrefs implements SharedPreferences {
        final Map<String, Object> m = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(m);
        }

        @Override
        public String getString(String k, String d) {
            final Object v = m.get(k);
            return v instanceof String ? (String) v : d;
        }

        @Override
        public int getInt(String k, int d) {
            final Object v = m.get(k);
            return v instanceof Integer ? (Integer) v : d;
        }

        @Override
        public long getLong(String k, long d) {
            final Object v = m.get(k);
            return v instanceof Long ? (Long) v : d;
        }

        @Override
        public boolean getBoolean(String k, boolean d) {
            final Object v = m.get(k);
            return v instanceof Boolean ? (Boolean) v : d;
        }

        @Override
        public float getFloat(String k, float d) {
            final Object v = m.get(k);
            return v instanceof Float ? (Float) v : d;
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        }

        @SuppressWarnings("unchecked")
        @Override
        public Set<String> getStringSet(String k, Set<String> d) {
            final Object v = m.get(k);
            return v instanceof Set ? new HashSet<>((Set<String>) v) : d;
        }

        @Override
        public boolean contains(String k) {
            return m.containsKey(k);
        }

        @Override
        public Editor edit() {
            return new MemEditor(this);
        }
    }

    static final class MemEditor implements SharedPreferences.Editor {
        private final MemPrefs p;
        private final Map<String, Object> put = new HashMap<>();
        private final Set<String> remove = new HashSet<>();
        private boolean clear;

        MemEditor(MemPrefs p) {
            this.p = p;
        }

        public SharedPreferences.Editor putString(String k, String v) {
            put.put(k, v);
            return this;
        }

        public SharedPreferences.Editor putInt(String k, int v) {
            put.put(k, v);
            return this;
        }

        public SharedPreferences.Editor putLong(String k, long v) {
            put.put(k, v);
            return this;
        }

        public SharedPreferences.Editor putBoolean(String k, boolean v) {
            put.put(k, v);
            return this;
        }

        public SharedPreferences.Editor putStringSet(String k, Set<String> v) {
            put.put(k, v == null ? null : new HashSet<>(v));
            return this;
        }

        public SharedPreferences.Editor remove(String k) {
            remove.add(k);
            return this;
        }

        public SharedPreferences.Editor clear() {
            clear = true;
            return this;
        }

        public void apply() {
            if (clear) p.m.clear();
            for (String k : remove) p.m.remove(k);
            p.m.putAll(put);
        }

        public boolean commit() {
            apply();
            return true;
        }
    }

    /** The in-memory fake disk behind Packs.Fs. */
    static final class FakeFs implements Packs.Fs {
        final Map<String, byte[]> files = new HashMap<>();
        boolean failReadBefore, failMove;
        /** v0.3.7: fail only specific moves ("from>to"), so a rollback move can succeed while the new one fails. */
        final Set<String> failMoves = new HashSet<>();

        void put(String n, byte[] d) {
            files.put(n, d.clone());
        }

        @Override
        public boolean exists(String n) {
            return files.containsKey(n);
        }

        @Override
        public byte[] read(String n, int max) throws IOException {
            if (failReadBefore && n.equals("engine-before.dll")) throw new IOException("EIO");
            final byte[] d = files.get(n);
            if (d == null) throw new IOException("missing " + n);
            if (d.length > max) throw new IOException("too large");
            return d.clone();
        }

        @Override
        public void write(String n, byte[] data) {
            files.put(n, data.clone());
        }

        /** v0.3.8: deletes of these names fail and leave the file on disk. */
        final Set<String> failDeletes = new HashSet<>();

        @Override
        public boolean delete(String n) {
            if (files.containsKey(n) && failDeletes.contains(n)) return false;
            files.remove(n);
            return !files.containsKey(n);
        }

        @Override
        public void move(String from, String to) throws IOException {
            if (failMove || failMoves.contains(from + ">" + to)) throw new IOException("EXDEV " + from + ">" + to);
            final byte[] d = files.remove(from);
            if (d == null) throw new IOException("missing " + from);
            files.put(to, d);
        }
    }

    /** One scenario from a clean slate: fresh preferences, a new fake disk, Packs reset and the built-in engine read. */
    private static final class Rig {
        final MemPrefs prefs = new MemPrefs();
        final FakeFs fs = new FakeFs();

        Rig(Context ctx) {
            Packs.resetForTest();
            Link.prefs = prefs;
            Link.engineCalls = 0;
            Link.sendCalls = 0;
            Packs.fs = fs;
            Packs.init(ctx);
        }
    }

    public static void main(String[] a) throws Exception {
        Lang.set("ko");
        final byte[] engineTxt = Files.readAllBytes(Paths.get(a[0]));
        final KeyFactory kf = KeyFactory.getInstance("RSA");
        final PrivateKey appKey = kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(KEY_PK8)));
        final byte[] certDer = Base64.getDecoder().decode(CERT_DER);
        final PublicKey appPub = CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(certDer)).getPublicKey();
        final KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(3072);
        final KeyPair other = g.generateKeyPair();
        final int num = Pack.engineNumber(new String(engineTxt, StandardCharsets.UTF_8));
        final byte[] dllOk = official(engineTxt, appKey);
        final String higher = new String(engineTxt, StandardCharsets.UTF_8).replaceFirst("(?m)^number \\d+", "number " + (num + 1));
        final byte[] dllOk2 = officialNamed("test-eng2", higher.getBytes(StandardCharsets.UTF_8), appKey);
        final int num2 = num + 1;
        final byte[] dllForeign = foreign(engineTxt, other);
        final String maker = Pack.any(Pack.inside(dllForeign), appPub).maker;
        final AssetManager assets = new AssetManager();
        assets.put("engine.cer", certDer);
        assets.put("engine.txt", engineTxt);
        final Context ctx = new Context(new java.io.File("/nonexistent-smoothos-test"), assets);
        Rig r;

        // 1) a leftover official engine-before.dll is recovered into engine.dll through Packs.load / recover
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dllOk);
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "recovered backup leaves state OK");
        yes(r.fs.exists("engine.dll") && !r.fs.exists("engine-before.dll"), "backup moved to engine.dll on the fake disk");
        yes(Packs.pack != null && Packs.pack.number == num, "the recovered engine is in use");
        yes(Packs.recovered.contains("test-eng"), "recovery notice names the engine");
        yes(String.valueOf(r.prefs.getString("engineRecovered", "")).contains("test-eng"), "recovery notice saved in preferences");
        is(Link.engineCalls, 1, "broker resynced after recovery");
        is(Packs.problem, "", "no problem after recovery");
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "second load with the recovered file keeps OK");
        yes(Packs.recovered.contains("test-eng"), "saved recovery notice kept across the next load");
        is(Link.engineCalls, 1, "no extra resync when nothing changed");

        // 2) a transient read failure keeps the backup and retries; once readable, the next load recovers it
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dllOk);
        r.fs.failReadBefore = true;
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ABSENT, "unreadable backup -> ENGINE_ABSENT");
        yes(r.fs.exists("engine-before.dll"), "unreadable backup kept for the next load");
        yes(Packs.stateDetail().contains("EIO"), "detail carries the read error");
        is(r.prefs.getInt("engineState", -1), Vrr.ENGINE_ABSENT, "absent state persisted");
        is(Link.engineCalls, 0, "nothing was in use, so no broker resync");
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ABSENT, "transient read failure is retried and kept");
        yes(r.fs.exists("engine-before.dll"), "backup still kept after the retry");
        r.fs.failReadBefore = false;
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "after the read works again the backup is recovered");
        yes(r.fs.exists("engine.dll") && !r.fs.exists("engine-before.dll"), "backup moved after the retry");
        is(Link.engineCalls, 1, "broker resynced when the retry recovered the engine");

        // 3) an unusable backup is dropped once and the honest state stays across the next load
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dll(new byte[]{1, 2, 3}));
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_CORRUPT, "garbage backup -> ENGINE_CORRUPT");
        no(r.fs.exists("engine-before.dll"), "permanently unusable backup deleted once");
        yes(Packs.problem.contains("engine-before.dll"), "problem names the backup");
        yes(Packs.stateDetail().contains("정리"), "detail says the unusable backup was cleaned up");
        is(r.prefs.getInt("engineState", -1), Vrr.ENGINE_CORRUPT, "corrupt state persisted");
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_CORRUPT, "saved corrupt state stays on the next load");
        is(Link.engineCalls, 0, "a dropped backup for an idle app does not resync the broker again");
        no(r.fs.exists("engine-before.dll"), "the dropped backup does not come back");

        // 4) a move failure records the failed rollback and keeps the backup
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dllOk);
        r.fs.failMove = true;
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ROLLBACK_FAILED, "move failure -> ENGINE_ROLLBACK_FAILED");
        yes(r.fs.exists("engine-before.dll"), "move failure keeps the backup for the next load");
        no(r.fs.exists("engine.dll"), "engine.dll is not there after the failed move");
        yes(Packs.problem.contains("engine-before.dll"), "problem explains the failed rollback");

        // 5) a sound engine.dll loads, a leftover temp file is removed, and the second load keeps the engine
        r = new Rig(ctx);
        r.fs.put("engine.dll", dllOk);
        r.fs.put("engine-new.dll", new byte[]{7});
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "sound engine.dll loads OK");
        yes(Packs.pack != null && Packs.pack.number == num, "engine.dll is in use");
        no(r.fs.exists("engine-new.dll"), "leftover temp file is removed");
        is(Link.engineCalls, 0, "no resync when a valid engine.dll is simply loaded");
        Packs.load(ctx);
        is(Link.engineCalls, 0, "second load with the engine in use keeps it without a resync");

        // 6) engine.dll vanishing under a running engine (the same rig as 5)
        r.fs.delete("engine.dll");
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_CORRUPT, "engine.dll vanishing under a running engine -> ENGINE_CORRUPT");
        yes(Packs.stateDetail().contains("사라졌"), "detail says the engine file disappeared");
        yes(Packs.pack == null, "no engine in use after it vanished");
        is(Link.engineCalls, 1, "broker told to go back to the built-in engine");
        is(Packs.recovered, "", "a vanished engine clears the recovery notice");

        // 7) an engine the app has overtaken is retired quietly
        final String low = new String(engineTxt, StandardCharsets.UTF_8).replaceFirst("(?m)^number \\d+", "number " + (num - 1));
        r = new Rig(ctx);
        r.fs.put("engine.dll", official(low.getBytes(StandardCharsets.UTF_8), appKey));
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "an engine the app overtook is retired quietly");
        no(r.fs.exists("engine.dll"), "the overtaken engine.dll is removed");
        is(Packs.problem, "", "no problem message for an overtaken engine");
        yes(Packs.pack == null, "the built-in engine stays in use");
        is(Link.engineCalls, 1, "broker resumes the built-in engine");

        // 8) customOff: an official leftover backup is kept
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dllOk);
        Packs.customOff(ctx);
        yes(r.fs.exists("engine-before.dll"), "custom(false) keeps an official leftover backup");
        is(Packs.problem, "", "no problem when an official backup is kept");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "state stays OK with an official backup kept");

        // 9) customOff: a foreign leftover backup goes, and the stale ABSENT state that described it is cleared
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dllForeign);
        r.fs.failReadBefore = true;
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ABSENT, "setup: unreadable foreign backup gives ENGINE_ABSENT");
        r.fs.failReadBefore = false;
        Packs.customOff(ctx);
        no(r.fs.exists("engine-before.dll"), "custom(false) drops a foreign leftover backup");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "the ABSENT state that described it is cleared");

        // 10) customOff: a foreign engine in use is taken out through the real drop() path on the fake disk
        r = new Rig(ctx);
        r.prefs.edit().putBoolean("custom", true).putStringSet("makers", new HashSet<>(Collections.singleton(maker))).apply();
        r.fs.put("engine.dll", dllForeign);
        Packs.load(ctx);
        yes(Packs.pack != null && Packs.foreign(), "foreign engine in use with custom engines on and its maker trusted");
        r.prefs.edit().putBoolean("custom", false).remove("makers").apply();
        Packs.customOff(ctx);
        yes(Packs.pack == null, "custom(false) takes the foreign engine out");
        no(r.fs.exists("engine.dll"), "the foreign engine file is deleted on the fake disk");
        is(Packs.problem, "", "no problem after taking the foreign engine out");
        is(Link.engineCalls, 1, "broker told about the foreign engine taken out");
        is(Link.sendCalls, 1, "screen told about the foreign engine taken out");

        // 11) a load with nothing on disk is the built-in engine and keeps the fake disk empty
        r = new Rig(ctx);
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "nothing on disk is the built-in engine");
        is(r.fs.files.size(), 0, "the built-in engine writes no file");
        is(Packs.problem, "", "no problem with the built-in engine");

        // 12) v0.3.7 take: a new official engine from the built-in one, then a newer one keeps the old as engine-before.dll
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "take from the built-in engine leaves state OK");
        yes(Packs.pack != null && Packs.pack.number == num && Packs.pack.name.equals("test-eng"), "the taken engine is in use");
        yes(r.fs.exists("engine.dll") && !r.fs.exists("engine-new.dll") && !r.fs.exists("engine-before.dll"), "take leaves only engine.dll");
        is(Packs.before(), "", "no previous engine when taking from the built-in one");
        is(Link.engineCalls, 1, "broker resynced after take");
        is(Link.sendCalls, 1, "screen told after take");
        is(Packs.problem, "", "no problem after a good take");
        Packs.take(ctx, 0, () -> dllOk2);
        yes(Packs.pack != null && Packs.pack.number == num2, "the newer engine is in use after the second take");
        is(Packs.before(), "test-eng", "the previous engine stays as before");
        yes(r.fs.exists("engine.dll") && r.fs.exists("engine-before.dll") && !r.fs.exists("engine-new.dll"), "the old engine is moved to engine-before.dll");
        is(Link.engineCalls, 2, "broker resynced after the second take");
        is(Link.sendCalls, 2, "screen told after the second take");

        // 13) take from the built-in engine removes an orphan engine-before.dll left by an earlier failed restore
        r = new Rig(ctx);
        r.fs.put("engine-before.dll", dllOk);
        Packs.take(ctx, 0, () -> dllOk2);
        yes(Packs.pack != null && Packs.pack.number == num2, "take with an orphan backup installs the new engine");
        no(r.fs.exists("engine-before.dll"), "orphan engine-before.dll is deleted when there is no engine before");
        is(Packs.before(), "", "no before after the orphan cleanup");

        // 14) take: a failed move of the new engine restores the old engine file
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        r.fs.failMoves.add("engine-new.dll>engine.dll");
        Packs.take(ctx, 0, () -> dllOk2);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "a restored failed take keeps state OK");
        yes(Packs.pack != null && Packs.pack.number == num, "the old engine is still in use after the restored failure");
        is(Packs.before(), "", "a restored failure points at no previous engine (the old backup was replaced)");
        yes(r.fs.exists("engine.dll") && !r.fs.exists("engine-before.dll") && !r.fs.exists("engine-new.dll"), "the old engine.dll is back and no temp or backup is left");
        yes(java.util.Arrays.equals(r.fs.files.get("engine.dll"), dllOk), "the restored engine.dll is exactly the old engine");
        is(Link.engineCalls, 1, "no broker resync for a take that was cleanly rolled back");
        is(Link.sendCalls, 1, "no screen message for a take that was cleanly rolled back");
        yes(Packs.problem.contains("EXDEV"), "the problem states the failed move");

        // 15) take: a failed move and a failed restore -> honest rollback-failed state, backup kept, broker resynced
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        r.fs.failMoves.add("engine-new.dll>engine.dll");
        r.fs.failMoves.add("engine-before.dll>engine.dll");
        Packs.take(ctx, 0, () -> dllOk2);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ROLLBACK_FAILED, "failed take restore -> ENGINE_ROLLBACK_FAILED");
        yes(Packs.stateDetail().contains("EXDEV"), "the take rollback detail carries the restore error");
        yes(Packs.pack == null, "no engine in use after the failed take restore");
        yes(r.fs.exists("engine-before.dll") && !r.fs.exists("engine.dll") && !r.fs.exists("engine-new.dll"), "the backup stays and the temp file is removed after the failed restore");
        is(r.prefs.getInt("engineState", -1), Vrr.ENGINE_ROLLBACK_FAILED, "the rollback-failed state is persisted after take");
        is(Link.engineCalls, 2, "broker told to go back to the built-in engine");
        is(Link.sendCalls, 1, "screen not told as a new engine when the restore failed");
        yes(Packs.problem.contains("EXDEV"), "the problem explains the failed take restore");

        // 16) take: a wrong number or a provider error cleans a leftover engine-new.dll and keeps the old engine
        r = new Rig(ctx);
        r.fs.put("engine-new.dll", new byte[]{9, 9});
        Packs.take(ctx, num + 5, () -> dllOk);
        yes(Packs.pack == null && !r.fs.exists("engine.dll"), "an engine with another number is not installed");
        no(r.fs.exists("engine-new.dll"), "a leftover engine-new.dll is removed after a refused take");
        yes(Packs.problem.contains("번호"), "the problem says the number differed");
        Packs.take(ctx, 0, () -> {
            throw new IOException("net down");
        });
        yes(Packs.problem.contains("net down"), "a provider failure is reported honestly");
        no(r.fs.exists("engine-new.dll"), "no temp file is left after a provider failure");
        is(Link.engineCalls, 0, "no broker call for failed takes");

        // 17) take: a custom engine from a new maker asks first (Unknown -> asking), then trust() installs it
        r = new Rig(ctx);
        r.prefs.edit().putBoolean("custom", true).apply();
        Packs.take(ctx, 0, () -> dllForeign);
        yes(Packs.asking != null && maker.equals(Packs.asking.maker), "an unknown maker is held in Packs.asking");
        yes(Packs.pack == null && !r.fs.exists("engine.dll") && !r.fs.exists("engine-new.dll"), "nothing is installed while asking");
        is(Packs.problem, "", "no problem while asking the user");
        is(Link.engineCalls, 0, "broker untouched while asking");
        final Pack asked = Packs.asking;
        Packs.asking = null;
        Packs.trust(ctx, asked);
        yes(Packs.pack != null && Packs.foreign(), "a trusted custom engine is in use after trust()");
        yes(r.fs.exists("engine.dll") && !r.fs.exists("engine-new.dll"), "the custom engine file is installed");
        yes(Packs.asking == null, "asking stays clear after trust()");
        is(Link.engineCalls, 1, "broker resynced after installing the custom engine");
        is(Link.sendCalls, 1, "screen told after installing the custom engine");

        // 18) drop: goes back to the previous engine and forgets the one that was dropped
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        Packs.take(ctx, 0, () -> dllOk2);
        Packs.drop(ctx, "");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "drop to the previous engine keeps state OK");
        yes(Packs.pack != null && Packs.pack.number == num, "the previous engine is in use after drop");
        is(Packs.before(), "", "no engine before after going back");
        yes(r.fs.exists("engine.dll") && !r.fs.exists("engine-before.dll") && !r.fs.exists("engine-new.dll"), "only the previous engine.dll remains after drop");
        yes(java.util.Arrays.equals(r.fs.files.get("engine.dll"), dllOk), "engine.dll is the previous engine after drop");
        is(r.prefs.getInt("engineLeft", 0), num2, "an engine left by hand is remembered as left");
        is(r.prefs.getInt("engineFailed", 0), 0, "not marked failed when the user chose to go back");
        is(Packs.problem, "", "no problem for a user-chosen drop");
        is(Link.engineCalls, 3, "broker resynced after drop");
        is(Link.sendCalls, 3, "screen told after drop");

        // 19) drop with a failure reason records FAILED and explains it honestly
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        Packs.take(ctx, 0, () -> dllOk2);
        Packs.drop(ctx, "kept stopping");
        is(r.prefs.getInt("engineFailed", 0), num2, "a failed engine is recorded as failed");
        yes(Packs.problem.contains("kept stopping") && Packs.problem.length() > 20, "the problem explains why the engine was dropped");
        yes(Packs.pack != null && Packs.pack.number == num, "the previous engine is restored after a failed engine drop");

        // 20) drop: a failed restore keeps engine-before.dll, records ENGINE_ROLLBACK_FAILED, and the next load recovers it
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        Packs.take(ctx, 0, () -> dllOk2);
        r.fs.failMoves.add("engine-before.dll>engine.dll");
        Packs.drop(ctx, "");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ROLLBACK_FAILED, "drop restore failure -> ENGINE_ROLLBACK_FAILED");
        yes(Packs.stateDetail().contains("EXDEV"), "the drop rollback detail carries the restore error");
        yes(Packs.pack == null, "no engine in use after the failed drop restore");
        yes(r.fs.exists("engine-before.dll") && !r.fs.exists("engine.dll"), "the backup is kept and no engine.dll remains after the failed drop restore");
        is(r.prefs.getInt("engineState", -1), Vrr.ENGINE_ROLLBACK_FAILED, "the rollback-failed state is persisted after drop");
        final int callsAfterDrop = Link.engineCalls;
        r.fs.failMoves.clear();
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "the next load recovers the backup kept by the failed drop");
        yes(Packs.pack != null && Packs.pack.number == num && r.fs.exists("engine.dll") && !r.fs.exists("engine-before.dll"), "the backup is moved back to engine.dll by load");
        yes(Packs.recovered.contains("test-eng"), "the recovery notice is set after the drop recovery");
        is(Link.engineCalls, callsAfterDrop + 1, "broker resynced when load recovered the engine");

        // 21) drop with no previous engine removes an orphan engine-before.dll
        r = new Rig(ctx);
        r.fs.put("engine.dll", dllOk);
        Packs.load(ctx);
        yes(Packs.pack != null && Packs.before().isEmpty(), "setup: engine.dll in use with no before");
        r.fs.put("engine-before.dll", dllOk2);
        Packs.drop(ctx, "");
        yes(Packs.pack == null, "drop with no before goes to the built-in engine");
        no(r.fs.exists("engine.dll"), "engine.dll is deleted by drop");
        no(r.fs.exists("engine-before.dll"), "the orphan engine-before.dll is deleted by drop");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "state OK after dropping to the built-in engine");
        is(Packs.problem, "", "no problem after a clean drop to the built-in engine");

        // 22) dropFailed: a late report for another engine does nothing; a matching id drops that engine
        r = new Rig(ctx);
        r.fs.put("engine.dll", dllOk);
        Packs.load(ctx);
        final String usedId = Packs.pack.id;
        Packs.dropFailed(ctx, "another-engine-id", "late");
        yes(Packs.pack != null && r.fs.exists("engine.dll"), "dropFailed ignores a report for another engine");
        is(Link.engineCalls, 0, "no broker resync for an ignored late report");
        Packs.dropFailed(ctx, usedId, "kept stopping");
        yes(Packs.pack == null && !r.fs.exists("engine.dll"), "dropFailed drops the engine whose id matches");
        is(r.prefs.getInt("engineFailed", 0), num, "dropFailed records the failed engine number");
        is(Link.engineCalls, 1, "broker resynced after dropFailed dropped the engine");

        // 23) busy: take and drop do nothing while another engine change is in progress
        r = new Rig(ctx);
        r.fs.put("engine.dll", dllOk);
        Packs.load(ctx);
        Packs.busy = true;
        Packs.take(ctx, 0, () -> dllOk2);
        Packs.drop(ctx, "");
        yes(Packs.pack != null && Packs.pack.number == num && r.fs.exists("engine.dll"), "take and drop are ignored while busy");
        is(Link.engineCalls, 0, "no broker call while busy");
        Packs.busy = false;

        // 24) load: keeps engine-new.dll of an in-flight take while busy, removes it when idle (v0.3.7 audit)
        r = new Rig(ctx);
        r.fs.put("engine-new.dll", new byte[]{4, 5, 6});
        Packs.busy = true;
        Packs.load(ctx);
        yes(r.fs.exists("engine-new.dll"), "load keeps engine-new.dll while a take is in flight");
        Packs.busy = false;
        Packs.load(ctx);
        no(r.fs.exists("engine-new.dll"), "load removes a leftover engine-new.dll when idle");

        // 25) v0.3.8 drop: engine.dll delete fails with no previous engine -> honest ENGINE_LEFTOVER, next load retries
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        yes(Packs.pack != null && Packs.pack.number == num, "setup: engine taken before the delete-failure drop");
        r.fs.failDeletes.add("engine.dll");
        Packs.drop(ctx, "");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_LEFTOVER, "failed engine.dll delete -> ENGINE_LEFTOVER");
        yes(Packs.pack == null, "no engine in use after the failed delete");
        yes(r.fs.exists("engine.dll"), "the engine file stays on the fake disk when the delete fails");
        yes(Packs.problem.contains("engine.dll") && Packs.problem.contains("다음"), "the problem says the engine file is still there and will be removed next start");
        is(r.prefs.getInt("engineState", -1), Vrr.ENGINE_LEFTOVER, "leftover state persisted");
        is(Vrr.engineStateText(Vrr.ENGINE_LEFTOVER, "").isEmpty(), false, "leftover state has a sentence");
        yes(Vrr.engineLeftover(Vrr.ENGINE_LEFTOVER, true), "engineLeftover(LEFTOVER, file) is true");
        no(Vrr.engineLeftover(Vrr.ENGINE_LEFTOVER, false), "engineLeftover(LEFTOVER, no file) is false");
        yes(Vrr.engineLeftover(Vrr.ENGINE_ROLLBACK_FAILED, true), "engineLeftover(ROLLBACK_FAILED, file) is true");
        no(Vrr.engineLeftover(Vrr.ENGINE_OK, true), "engineLeftover(OK, file) is false");
        final int callsBeforeLeftoverLoad = Link.engineCalls;
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_LEFTOVER, "load with the delete still failing keeps ENGINE_LEFTOVER");
        yes(Packs.pack == null, "the dropped engine is NOT read back while the delete fails");
        yes(Packs.problem.contains("engine.dll"), "load keeps an honest leftover problem");
        is(Link.engineCalls, callsBeforeLeftoverLoad, "no broker resync while the leftover stays");
        r.fs.failDeletes.clear();
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "once the delete works the leftover state clears");
        no(r.fs.exists("engine.dll"), "load retries the delete and removes the leftover engine.dll");
        yes(Packs.pack == null, "the built-in engine is in use after the leftover is removed");
        is(Packs.problem, "", "no problem once the leftover is removed");
        is(r.prefs.getInt("engineState", Vrr.ENGINE_OK), Vrr.ENGINE_OK, "cleared leftover state persisted");

        // 26) drop with a previous engine: a failed engine.dll delete is harmless when the restore move replaces it
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        Packs.take(ctx, 0, () -> dllOk2);
        r.fs.failDeletes.add("engine.dll");
        Packs.drop(ctx, "");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "restore move replaces engine.dll even when delete failed -> OK");
        yes(Packs.pack != null && Packs.pack.number == num, "the previous engine is in use");
        yes(java.util.Arrays.equals(r.fs.files.get("engine.dll"), dllOk), "engine.dll is exactly the previous engine");
        is(Packs.before(), "", "no before after the restored drop");
        is(Packs.problem, "", "no problem when the restore move replaced the file");

        // 27) drop: delete fails and the restore move fails too -> ROLLBACK_FAILED with the leftover noted, load retries first
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        Packs.take(ctx, 0, () -> dllOk2);
        r.fs.failDeletes.add("engine.dll");
        r.fs.failMoves.add("engine-before.dll>engine.dll");
        Packs.drop(ctx, "");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ROLLBACK_FAILED, "delete + restore failure -> ENGINE_ROLLBACK_FAILED");
        yes(Packs.stateDetail().contains("EXDEV") && Packs.stateDetail().contains("engine.dll"), "detail names the restore error and the leftover engine.dll");
        yes(Packs.pack == null, "no engine in use");
        yes(r.fs.exists("engine.dll") && r.fs.exists("engine-before.dll"), "both files remain after the double failure");
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_ROLLBACK_FAILED, "load keeps ROLLBACK_FAILED while the leftover delete still fails");
        yes(Packs.pack == null, "the dropped engine is not read back before its delete succeeds");
        r.fs.failDeletes.clear();
        r.fs.failMoves.clear();
        Packs.load(ctx);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "load removes the leftover, then recovers the backup");
        yes(Packs.pack != null && Packs.pack.number == num, "the previous engine is back in use after the recovery");
        no(r.fs.exists("engine-before.dll"), "the backup is consumed by the recovery");
        yes(Packs.recovered.contains("test-eng"), "the recovery notice names the engine");

        // 28) customOff leaves an official engine alone and still drops the foreign one it saw (named by id)
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        r.prefs.edit().putBoolean("custom", false).remove("makers").apply();
        Packs.customOff(ctx);
        yes(Packs.pack != null && Packs.pack.number == num && r.fs.exists("engine.dll"), "customOff keeps an official engine in use");
        is(Link.engineCalls, 1, "no extra resync for an official engine in customOff");
        r = new Rig(ctx);
        r.prefs.edit().putBoolean("custom", true).putStringSet("makers", new HashSet<>(Collections.singleton(maker))).apply();
        r.fs.put("engine.dll", dllForeign);
        Packs.load(ctx);
        yes(Packs.pack != null && Packs.foreign(), "setup: foreign engine in use");
        r.prefs.edit().putBoolean("custom", false).remove("makers").apply();
        Packs.customOff(ctx);
        yes(Packs.pack == null && !r.fs.exists("engine.dll"), "customOff drops the foreign engine by its id");

        // 29) v0.3.8 noteUpload: cleared on success, honest next-connection retry note on failures, clipped reason
        Packs.noteUpload(Packs.UPLOAD_REFUSED, "");
        yes(Packs.uploadProblem.contains("다음 연결") && Packs.uploadProblem.contains("다시"), "refused upload names the next-connection retry");
        Packs.noteUpload(Packs.UPLOAD_MOVED, "");
        yes(Packs.uploadProblem.contains("바뀌어") && Packs.uploadProblem.contains("다음 연결"), "helper changed mid-upload says so and that it is resent");
        Packs.noteUpload(Packs.UPLOAD_ERROR, "DeadObjectException");
        yes(Packs.uploadProblem.contains("DeadObjectException") && Packs.uploadProblem.contains("다음 연결"), "upload error carries the reason and the retry note");
        final StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 400; ++i) huge.append('x');
        Packs.noteUpload(Packs.UPLOAD_ERROR, huge.toString());
        yes(Packs.uploadProblem.length() < 260, "a long upload error is clipped");
        Packs.noteUpload(Packs.UPLOAD_OK, "");
        is(Packs.uploadProblem, "", "a good upload clears the upload problem");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "upload notes leave the engine state alone");

        // 30) a leftover engine state is cleared by a new take
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        r.fs.failDeletes.add("engine.dll");
        Packs.drop(ctx, "");
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_LEFTOVER, "setup: leftover state before a new take");
        Packs.take(ctx, 0, () -> dllOk2);
        is(Packs.stateSnapshot().kind, Vrr.ENGINE_OK, "a new take clears the leftover state");
        yes(Packs.pack != null && Packs.pack.number == num2 && r.fs.exists("engine.dll"), "the new engine is in use after the leftover");

        // 31) v0.4.4 engine card metadata: size and SHA-256 of the engine DLL in use, cleared for the built-in engine
        r = new Rig(ctx);
        Packs.take(ctx, 0, () -> dllOk);
        is(Packs.engineSize(), (long) dllOk.length, "engineSize reports the whole engine DLL in use");
        is(Packs.engineSha(), UpdateFeed.sha256Hex(dllOk), "engineSha is the SHA-256 of the engine DLL in use");
        yes(Vrr.isSha256Hex(Packs.engineSha()), "the engine digest is a 64-hex SHA-256");
        Packs.take(ctx, 0, () -> dllOk2);
        is(Packs.engineSha(), UpdateFeed.sha256Hex(dllOk2), "a new engine replaces the cached digest");
        is(Packs.engineSize(), (long) dllOk2.length, "a new engine replaces the cached size");
        Packs.drop(ctx, "");
        yes(Packs.pack != null, "dropping the second engine goes back to the first");
        is(Packs.engineSha(), UpdateFeed.sha256Hex(dllOk), "going back to the previous engine shows its digest");
        is(Packs.engineSize(), (long) dllOk.length, "going back to the previous engine shows its size");
        Packs.drop(ctx, "");
        yes(Packs.pack == null, "the built-in engine is in use after dropping the only replacement");
        is(Packs.engineSize(), 0L, "the built-in engine reports no size");
        is(Packs.engineSha(), "", "the built-in engine reports no digest");

        if (failed > 0) throw new AssertionError(failed + " of " + checks + " checks failed");
        System.out.println("PacksFsTest ok (" + checks + " checks on the real Packs code over FakeFs)");
    }
}
