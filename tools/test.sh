#!/usr/bin/env bash
# bash tools/test.sh: the tests that need neither a device nor the Android SDK, in a second or two. GitHub runs them for every
# push and pull request (.github/workflows/test.yml); tools/build_linux.sh runs them before it builds.
# Needs g++, JDK 11 or later and Python 3 with numpy and Pillow.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p out/test
for t in live/*_test.cpp npu/*_test.cpp; do
    n=$(basename "$t" .cpp)
    g++ -std=c++17 -O1 -Wall -Wextra -Werror -pthread "$t" -o "out/test/$n"
    echo "== $n"
    "out/test/$n"
    # the same test under AddressSanitizer + UndefinedBehaviorSanitizer, where the compiler has them
    if g++ -std=c++17 -O1 -Wall -Wextra -Werror -pthread -fsanitize=address,undefined -fno-sanitize-recover=all "$t" -o "out/test/$n-asan" 2>/dev/null; then
        echo "== $n (asan+ubsan)"
        "out/test/$n-asan"
    fi
done
echo "== version"
# The version string is written by hand in three places; they must agree, or the in-app update
# check (which reads the latest release tag) silently compares against the wrong number.
python3 - <<'PY'
import re, sys
from pathlib import Path
manifest = re.search(r'android:versionName="([^"]+)"', Path('app/AndroidManifest.xml').read_text('utf-8'))[1]
beta = int(re.search(r'android:versionCode="(\d+)"', Path('app/AndroidManifest.xml').read_text('utf-8'))[1])
readme = re.search(r'지금 버전은 \*\*([^*]+)\*\*', Path('README.md').read_text('utf-8'))[1]
changelog = re.search(r'^## (\d+(?:\.\d+){1,3}) ', Path('CHANGELOG.md').read_text('utf-8'), re.M)[1]
updater = re.search(r'static final String VERSION = "([^"]+)"', Path('app/src/Update.java').read_text('utf-8'))[1]
if not manifest == readme == changelog == updater:
    sys.exit(f'version mismatch: AndroidManifest.xml {manifest}, README.md {readme}, CHANGELOG.md {changelog}, Update.java {updater}')
if beta != 70:
    sys.exit(f'versionCode mismatch: AndroidManifest.xml {beta} (expected 68)')
for r in sorted(Path('.').glob('README*.md')) + sorted(Path('docs').glob('README*.md')):
    if manifest not in r.read_text('utf-8'):
        sys.exit(f'README missing version {manifest}: {r.name}')
print('version', manifest, 'agrees in manifest, READMEs, CHANGELOG and Update.java')
PY
echo "== test build beside the app"
python3 app/which.py
echo "== plans"
rm -rf out/test/classes
javac -encoding UTF-8 --release 11 -d out/test/classes live/java/Plan.java app/test/PlanTest.java
python3 app/plans.py out/test/classes
echo "== lifecycle"
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/ChildSlot.java live/java/DisplayOverride.java app/test/LifecycleTest.java
java -cp out/test/classes dev.warage.smoothos.LifecycleTest
echo "== policy"
javac -encoding UTF-8 --release 11 -d out/test/classes live/java/Plan.java app/src/Policy.java app/src/Lang.java app/src/RecoveryStep.java app/test/PolicyTest.java
java -cp out/test/classes dev.warage.smoothos.PolicyTest
echo "== options"
javac -encoding UTF-8 --release 11 -d out/test/classes live/java/Plan.java live/java/Options.java live/java/Overlay.java app/src/Choices.java app/src/Presets.java app/test/OptionsTest.java
java -cp out/test/classes dev.warage.smoothos.OptionsTest live/engine.txt
echo "== trial engine"
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Lang.java app/src/Which.java app/src/Choices.java app/src/Pack.java app/test/PackTest.java
java -cp out/test/classes dev.warage.smoothos.PackTest live/engine.txt
echo "== system display library"
javac -encoding UTF-8 --release 11 -d out/test/classes live/java/ServerJars.java app/test/ServerJarsTest.java
java -cp out/test/classes dev.warage.smoothos.ServerJarsTest
echo "== diagnostics"
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Session.java app/test/SessionTest.java
java -cp out/test/classes dev.warage.smoothos.SessionTest

javac -encoding UTF-8 --release 11 -d out/test/classes live/java/Pin.java app/test/PinTest.java
java -cp out/test/classes dev.warage.smoothos.PinTest

echo "== interpolation on the NPU"
javac -encoding UTF-8 --release 11 -d out/test/classes live/java/Npu.java app/test/NpuTest.java
java -cp out/test/classes dev.warage.smoothos.NpuTest

# Rate.java reads and sets the display mode through hidden interfaces. RateTest runs it against stand-ins of those few
# classes (Android 13's shape, a 165 Hz panel) to check the 120 Hz pin, its release and the takeover after a restart.
# It lives in app/test/stand-ins so that app/build.py, which compiles app/test against the real android.jar, leaves it out.
rm -rf out/test/rate-classes out/test/rate-stubs
python3 - <<'PY'
from pathlib import Path
stubs = {
 'android/hardware/display/DisplayManagerGlobal.java': r'''package android.hardware.display;
public class DisplayManagerGlobal {
  public static class Address { public long getPhysicalDisplayId() { return 7; } }
  public static class Info { public Address address = new Address(); }
  public static DisplayManagerGlobal getInstance() { return new DisplayManagerGlobal(); }
  public Info getDisplayInfo(int d) { return new Info(); }
}''',
 'android/os/Build.java': r'''package android.os; public class Build { public static class VERSION { public static final int SDK_INT = 33; } }''',
 'android/os/IBinder.java': r'''package android.os; public interface IBinder {}''',
 'android/os/Binder.java': r'''package android.os; public class Binder implements IBinder {}''',
 'android/view/SurfaceControl.java': r'''package android.view;
import android.os.IBinder;
public class SurfaceControl {
  public static class Mode { public int id, width, height, group; public float refreshRate;
    public Mode(int id, int w, int h, float r) { this.id = id; width = w; height = h; refreshRate = r; } }
  public static class Info { public int activeDisplayModeId; public Mode[] supportedDisplayModes; }
  public static class Specs { public int defaultMode; public float primaryRefreshRateMin, primaryRefreshRateMax, appRequestRefreshRateMin, appRequestRefreshRateMax;
    public Specs() {}
    public Specs(Specs o) { defaultMode = o.defaultMode; primaryRefreshRateMin = o.primaryRefreshRateMin; primaryRefreshRateMax = o.primaryRefreshRateMax; appRequestRefreshRateMin = o.appRequestRefreshRateMin; appRequestRefreshRateMax = o.appRequestRefreshRateMax; }
    @Override public boolean equals(Object x) { if (!(x instanceof Specs)) return false; Specs o = (Specs) x; return defaultMode == o.defaultMode && primaryRefreshRateMin == o.primaryRefreshRateMin && primaryRefreshRateMax == o.primaryRefreshRateMax && appRequestRefreshRateMin == o.appRequestRefreshRateMin && appRequestRefreshRateMax == o.appRequestRefreshRateMax; }
    @Override public int hashCode() { return defaultMode; }
    @Override public String toString() { return "mode " + defaultMode + " primary " + primaryRefreshRateMin + "-" + primaryRefreshRateMax + " app " + appRequestRefreshRateMin + "-" + appRequestRefreshRateMax; } }
  public static Info info = new Info();
  public static Specs specs;
  public static IBinder token = new IBinder() {};
  public static IBinder getPhysicalDisplayToken(long id) { return token; }
  public static Info getDynamicDisplayInfo(IBinder t) { return info; }
  public static Specs getDesiredDisplayModeSpecs(IBinder t) { return new Specs(specs); }
  public static boolean setDesiredDisplayModeSpecs(IBinder t, Specs s) { specs = new Specs(s); for (Mode m : info.supportedDisplayModes) if (m.id == s.defaultMode) info.activeDisplayModeId = m.id; return true; }
}''',
}
for name, body in stubs.items():
    p = Path('out/test/rate-stubs') / name
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(body + '\n')
PY
javac -encoding UTF-8 --release 11 -d out/test/rate-classes $(find out/test/rate-stubs -name '*.java') live/java/DisplayOverride.java live/java/ServerJars.java live/java/Rate.java app/test/stand-ins/RateTest.java
java -cp out/test/rate-classes dev.warage.smoothos.RateTest

# The same against Android 17's shape, where the setter takes a list and the specs name their display.
rm -rf out/test/rate17-classes out/test/rate17-stubs
python3 - <<'PY'
from pathlib import Path
old = Path('out/test/rate-stubs')
stubs = {f: (old / f).read_text('utf-8') for f in ('android/hardware/display/DisplayManagerGlobal.java', 'android/os/IBinder.java')}
stubs['android/os/Build.java'] = 'package android.os; public class Build { public static class VERSION { public static final int SDK_INT = 37; } }'
stubs['android/os/Binder.java'] = 'package android.os; public class Binder implements IBinder {}'
stubs['dev/warage/smoothos/ServerJars.java'] = r"""package dev.warage.smoothos;
class ServerJars {
  static String note = "";
  static Boolean known() { return true; }
  static Class<?> load() { return Control.class; }
  public static class Control { public static android.os.IBinder getPhysicalDisplayToken(long id) { return android.view.SurfaceControl.token; } }
}"""
stubs['android/view/SurfaceControl.java'] = r"""package android.view;
import android.os.*;
public class SurfaceControl {
  public static class Mode { public int id, width = 1680, height = 2520, group; public float peakRefreshRate; public Mode(int id, float r) { this.id = id; peakRefreshRate = r; } }
  public static class Info { public int activeDisplayModeId; public float renderFrameRate = 1000; public Mode[] supportedDisplayModes; }
  public static class Range { public float min, max; void copy(Range o) { min = o.min; max = o.max; } boolean same(Range o) { return min == o.min && max == o.max; } public String toString() { return min + "-" + max; } }
  public static class Ranges { public final Range physical = new Range(), render = new Range(); void copy(Ranges o) { physical.copy(o.physical); render.copy(o.render); } boolean same(Ranges o) { return physical.same(o.physical) && render.same(o.render); } }
  public static class Specs { public IBinder displayToken; public int defaultMode; public final Ranges primaryRanges = new Ranges(), appRequestRanges = new Ranges();
    public Specs() {}
    public Specs(Specs o) { displayToken = o.displayToken; defaultMode = o.defaultMode; primaryRanges.copy(o.primaryRanges); appRequestRanges.copy(o.appRequestRanges); }
    @Override public boolean equals(Object x) { if (!(x instanceof Specs)) return false; Specs o = (Specs) x; return displayToken == o.displayToken && defaultMode == o.defaultMode && primaryRanges.same(o.primaryRanges) && appRequestRanges.same(o.appRequestRanges); }
    @Override public int hashCode() { return 0; }
    @Override public String toString() { return "mode " + defaultMode + " primary " + primaryRanges.physical + " app " + appRequestRanges.physical; } }
  public static Info info = new Info();
  public static Specs specs;
  public static IBinder token = new Binder(), applied;
  public static Info getDynamicDisplayInfo(long id) { return info; }
  public static Specs getDesiredDisplayModeSpecs(IBinder t) { Specs s = new Specs(specs); s.displayToken = t; return s; }
  public static boolean setDesiredDisplayModeSpecs(IBinder apply, Specs[] all) {
    if (apply == null || all.length != 1 || all[0].displayToken != token) throw new IllegalArgumentException("display named wrongly");
    applied = apply; specs = new Specs(all[0]); info.activeDisplayModeId = specs.defaultMode; return true; }
}"""
for name, body in stubs.items():
    p = Path('out/test/rate17-stubs') / name
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(body + '\n')
PY
javac -encoding UTF-8 --release 11 -d out/test/rate17-classes $(find out/test/rate17-stubs -name '*.java') live/java/DisplayOverride.java live/java/Rate.java app/test/stand-ins/Rate17Test.java
java -cp out/test/rate17-classes dev.warage.smoothos.Rate17Test
echo "== update"
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/News.java app/test/NewsTest.java
java -cp out/test/classes dev.warage.smoothos.NewsTest
python3 app/updates_test.py out/test/classes
echo "== pairing"
# The pairing client of 'PC 없이 등록' (Spake2, Pairing) is plain Java; tools/pair_interop/run.sh checks it against BoringSSL and the real adb.
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Spake2.java app/src/Pairing.java app/test/PairingTest.java
java -cp out/test/classes dev.warage.smoothos.PairingTest
echo "== feedback"
# v0.2.2: Feedback.address masks the device line with Vrr.mask, so Vrr and its Lang/Glossary/News companions are built here too.
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Vrr.java app/src/Lang.java app/src/Glossary.java app/src/News.java app/src/Feedback.java app/test/FeedbackTest.java
java -cp out/test/classes dev.warage.smoothos.FeedbackTest
python3 tools/feedback/devices_test.py
echo "== SmoothOS ColorOS VRR"
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Vrr.java app/src/Lang.java app/src/Glossary.java app/src/News.java app/src/Glass.java app/src/NumberField.java app/src/UpdateHistory.java app/src/SafePrefs.java app/src/UpdateCheck.java app/test/stand-ins/packs/android/content/SharedPreferences.java live/Guard.java app/test/VrrTest.java app/src/InstallCheck.java app/src/DialogFit.java app/src/UpdateStorage.java app/src/UndoStash.java app/src/Choices.java app/src/Presets.java
java -cp out/test/classes dev.warage.smoothos.VrrTest
echo "== install session boundary"
# v0.4.7: the pure-Java PackageInstaller session rules of Update.hand() / Update.Result (InstallSession) on a fake installer
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Vrr.java app/src/Lang.java app/src/Glossary.java app/src/News.java app/src/UpdateHistory.java app/src/UpdateCheck.java app/src/InstallSession.java app/test/InstallSessionTest.java app/src/InstallCheck.java
java -cp out/test/classes dev.warage.smoothos.InstallSessionTest
echo "== update redirects on a local fake HTTP server"
# v0.4.2: the real Redirects.follow loop (Update.follow for the release API check, APK download, fetchSha and Packs.fetch)
# against a fake HTTP server: the real Vrr rules refuse the local host before connecting; a local rule drives relative
# Location, the five-hop limit, dot-segment escape and cross-host refusal.
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Vrr.java app/src/Lang.java app/src/Glossary.java app/src/News.java app/src/Redirects.java app/test/RedirectTest.java
java -cp out/test/classes dev.warage.smoothos.RedirectTest
echo "== update feed on a local fake API server"
# v0.4.3: the pure Java UpdateFeed (release API asset selection, checksum parsing, notes summary) against a local
# fake HTTP server, through the same Redirects.follow loop: the real Vrr rules refuse the local host before
# connecting; a local allow-rule exercises the 302 redirect, asset selection, failure reasons and fetchSha.
javac -encoding UTF-8 --release 11 -d out/test/classes app/src/Vrr.java app/src/Lang.java app/src/Glossary.java app/src/News.java app/src/Redirects.java app/src/UpdateFeed.java app/src/UpdateHistory.java app/src/UpdateCheck.java app/test/UpdateFeedTest.java app/src/InstallCheck.java
java -cp out/test/classes dev.warage.smoothos.UpdateFeedTest
echo "== engine files on a fake disk"
# v0.3.6 / v0.3.7: the real Packs load / recover / customOff / take / drop / dropFailed code paths run on an in-memory FakeFs, with the smallest Android
# stand-ins (Context, SharedPreferences, AssetManager, Build, Link, Update) under app/test/stand-ins/packs.
rm -rf out/test/packs-classes
javac -encoding UTF-8 --release 11 -d out/test/packs-classes $(find app/test/stand-ins/packs -name '*.java') app/src/Packs.java app/src/Pack.java app/src/Choices.java app/src/Vrr.java app/src/Lang.java app/src/Glossary.java app/src/News.java app/src/Feedback.java app/src/Which.java app/src/Redirects.java app/src/UpdateFeed.java app/src/UpdateHistory.java app/src/UpdateCheck.java app/test/stand-ins/PacksFsTest.java app/src/InstallCheck.java
java -cp out/test/packs-classes dev.warage.smoothos.PacksFsTest live/engine.txt
echo "== both languages"
python3 tools/api_check.py
python3 tools/api_check_test.py
python3 tools/lang_test.py
echo "== frame probe"
python3 tools/frame_probe_test.py
