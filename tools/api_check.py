"""python tools/api_check.py: keeps SmoothOS inside Android API 31 (minSdk 31).

SmoothOS declares minSdkVersion 31 (Android 12/12L). Calling a method that only exists from API 33 on (e.g.
InputStream.readAllBytes, ByteArrayOutputStream.toString(Charset), String.repeat) compiled fine with `--release 11`
but crashed with NoSuchMethodError on Android 12/12L (fixed in v0.1.9). This check runs inside tools/test.sh:

1. Always: a lightweight scan of app/src and live/java (comments and string literals stripped) for the API 33+
   patterns seen in past regressions.
2. When an Android SDK's data/api-versions.xml is found: compile app/src and live/java against android.jar, read
   every method/field/class reference with javap, and compare it with api-versions.xml. Any reference whose
   `since` is above 31 (or a method/class missing from Android's API table) fails the check.

Exit code 0 when clean, 1 otherwise. Without an SDK only step 1 runs (and says so).
"""
import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAX_API = 31

# A pattern that returned API 33+ (or a Java 11 method Android does not have) in an earlier release.
FORBIDDEN = [
    (r"\.transferTo\s*\(", "InputStream.transferTo (API 33)"),
    (r"\.readAllBytes\s*\(", "InputStream.readAllBytes (API 33)"),
    (r"\.readNBytes\s*\(", "InputStream.readNBytes (API 33)"),
    (r"\.writeBytes\s*\(", "OutputStream/ByteArrayOutputStream.writeBytes (API 33)"),
    (r"\.toString\s*\(\s*(?:java\.nio\.charset\.)?StandardCharsets\s*\.", "ByteArrayOutputStream.toString(Charset) (API 33)"),
    (r"Files\s*\.\s*readString\s*\(", "Files.readString (not in Android)"),
    (r"Files\s*\.\s*writeString\s*\(", "Files.writeString (not in Android)"),
    (r"\.repeat\s*\(", "String.repeat (API 33)"),
    (r"\.isBlank\s*\(", "String.isBlank (API 33)"),
    (r"\.stripLeading\s*\(|\.stripTrailing\s*\(|\.strip\s*\(", "String.strip* (API 33)"),
    (r"\.lines\s*\(\s*\)", "String.lines (API 33)"),
    (r"\.indent\s*\(", "String.indent (API 33/34)"),
    (r"\.translateEscapes\s*\(", "String.translateEscapes (API 33/34)"),
    (r"\.toList\s*\(\s*\)", "Stream.toList (API 33/34)"),
    (r"HexFormat", "java.util.HexFormat (API 34)"),
]


def strip_java(text):
    """Return the source with comments and string/char literals blanked (same length is not needed)."""
    out = []
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            i = text.find("\n", i)
            if i < 0:
                break
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
            out.append(" ")
            continue
        if c == '"':
            if text.startswith('"""', i):
                j = text.find('"""', i + 3)
                i = n if j < 0 else j + 3
            else:
                i += 1
                while i < n and text[i] != '"':
                    i += 2 if text[i] == "\\" else 1
                i += 1
            out.append('""')
            continue
        if c == "'":
            i += 1
            while i < n and text[i] != "'":
                i += 2 if text[i] == "\\" else 1
            i += 1
            out.append("''")
            continue
        out.append(c)
        i += 1
    return "".join(out)


def source_scan():
    bad = []
    files = sorted((ROOT / "app/src").glob("*.java")) + sorted((ROOT / "live/java").glob("*.java"))
    for f in files:
        code = strip_java(f.read_text("utf-8"))
        # Files.readAllBytes is API 26 and allowed; only the InputStream instance method is not.
        code = re.sub(r"Files\s*\.\s*readAllBytes", "Files.ALLOWED_READ", code)
        for pat, why in FORBIDDEN:
            for m in re.finditer(pat, code):
                line = code.count("\n", 0, m.start()) + 1
                # line number above is for the stripped text; report the file and snippet instead
                bad.append(f"{f.relative_to(ROOT)}: {why} near {m.group(0)!r}")
    return bad


def platform_level(path):
    """v0.2.3 audit: sort platforms by their API level, not as text ("android-9" would sort above "android-35" and
    the newest api-versions.xml would never be picked when an old SDK is installed beside it). Unreadable names go last."""
    name = Path(path).name
    tail = name.rsplit("-", 1)[-1]
    return int(tail) if tail.isdigit() else -1


def find_sdk():
    cands = []
    for var in ("ANDROID_HOME", "ANDROID_SDK_ROOT", "FG_SDK"):
        v = os.environ.get(var)
        if v:
            cands.append(Path(v))
    cands += [Path.home() / ".cache/fg-tools/sdk", Path("/workspace/.cache/fg-tools/sdk"),
              Path.home() / ".cache/toolchain/sdk", Path("/workspace/.cache/toolchain/sdk")]
    for sdk in cands:
        platforms = sorted(((sdk / "platforms").glob("android-*") if (sdk / "platforms").is_dir() else []),
                           key=platform_level)
        for p in reversed(platforms):
            xml = p / "data/api-versions.xml"
            jar = p / "android.jar"
            if xml.is_file() and jar.is_file():
                return p, xml, jar
    return None


def api_since(value, default):
    """v0.2.3 audit: an api-versions.xml written for a preview SDK may carry a non-numeric `since` (a code name such
    as "Baklava"); int() used to crash the whole check. Such an entry is treated as the API it belongs to (or the
    default when even that is unreadable), never as a low number that would hide an API-level problem."""
    try:
        return int(value if value is not None else default)
    except (TypeError, ValueError):
        try:
            return int(default)
        except (TypeError, ValueError):
            return MAX_API + 1


class Api:
    """android/data/api-versions.xml: classes -> since, extends/implements, methods, fields."""

    def __init__(self, xml):
        self.classes = {}
        root = ET.parse(str(xml)).getroot()
        for c in root.findall("class"):
            name = c.get("name")
            since = api_since(c.get("since"), 1)
            supers = [e.get("name") for e in c.findall("extends")] + [e.get("name") for e in c.findall("implements")]
            methods = {}
            for m in c.findall("method"):
                methods[m.get("name")] = api_since(m.get("since"), since)
            fields = {}
            for f in c.findall("field"):
                fields[f.get("name")] = api_since(f.get("since"), since)
            self.classes[name] = (since, supers, methods, fields)
        self._memo_m = {}
        self._memo_f = {}

    def method_since(self, cls, sig, seen=None):
        key = (cls, sig)
        if key in self._memo_m:
            return self._memo_m[key]
        if seen is None:
            seen = set()
        if cls in seen:
            return None
        seen.add(cls)
        info = self.classes.get(cls)
        if info is None:
            return None
        since, supers, methods, _ = info
        if sig in methods:
            res = methods[sig]
        else:
            res = None
            for s in supers:
                res = self.method_since(s, sig, seen)
                if res is not None:
                    break
            if res is None and cls != "java/lang/Object" and "java/lang/Object" in self.classes:
                # every class inherits Object's methods; not every class in the table repeats them
                res = self.method_since("java/lang/Object", sig, seen)
        self._memo_m[key] = res
        return res

    def field_since(self, cls, name, seen=None):
        key = (cls, name)
        if key in self._memo_f:
            return self._memo_f[key]
        if seen is None:
            seen = set()
        if cls in seen:
            return None
        seen.add(cls)
        info = self.classes.get(cls)
        if info is None:
            return None
        since, supers, _, fields = info
        if name in fields:
            res = fields[name]
        else:
            res = None
            for s in supers:
                res = self.field_since(s, name, seen)
                if res is not None:
                    break
        self._memo_f[key] = res
        return res

    def class_since(self, cls):
        info = self.classes.get(cls)
        return None if info is None else info[0]

    # Android's libcore puts @CovariantReturnType bridges (presentAfter = 28) on Buffer's clear/flip/rewind/mark/reset/
    # position/limit so java.nio.ByteBuffer.clear() returning ByteBuffer works at runtime even though the SDK stub
    # (and api-versions.xml) lists only Buffer.clear() returning Buffer.
    COVARIANT_BUFFER = {"clear", "flip", "rewind", "mark", "reset", "position", "limit"}

    def covariant_since(self, owner, member, desc):
        if not owner.startswith("java/nio/") or member not in self.COVARIANT_BUFFER:
            return None
        params_end = desc.index(")") + 1
        prefix = member + desc[:params_end]
        return self._any_return(owner, prefix)

    def _any_return(self, cls, prefix, seen=None):
        if seen is None:
            seen = set()
        if cls in seen:
            return None
        seen.add(cls)
        info = self.classes.get(cls)
        if info is None:
            return None
        since, supers, methods, _ = info
        for sig, s in methods.items():
            if sig.startswith(prefix):
                return s
        for sup in supers:
            r = self._any_return(sup, prefix, seen)
            if r is not None:
                return r
        return None


REF = re.compile(r"//\s*(?:(?:Interface)?Method|Field|class)\s+([^\s.,:;]+)(?:\.([^:\s]+):(\S+))?")


def compile_and_check(platform, api):
    jdk_bin = os.environ.get("JAVA_HOME", "")
    javac = shutil.which("javac")
    java = shutil.which("java")
    javap = shutil.which("javap")
    if not javac or not java or not javap:
        print("api check: javac/java/javap not on PATH, skipped the class check")
        return []
    jar = platform / "android.jar"
    out = ROOT / "out/test/api-check"
    shutil.rmtree(out, ignore_errors=True)
    app_cls, eng_cls, stub = out / "app", out / "engine", out / "stub"
    for d in (app_cls, eng_cls, stub / "dev/warage/smoothos"):
        d.mkdir(parents=True, exist_ok=True)
    (stub / "dev/warage/smoothos/R.java").write_text(
        "package dev.warage.smoothos;\npublic final class R { public static final class drawable {"
        " public static final int smoothos_icon = 0x7f010001; public static final int ic_info_outline = 0x7f010002;"
        " public static final int ic_close = 0x7f010003; public static final int ic_chevron_right = 0x7f010004; } }\n",
        "utf-8")
    live = ROOT / "live"
    common = [javac, "-encoding", "UTF-8", "--release", "11", "-nowarn", "-cp", str(jar)]
    subprocess.run(common + ["-d", str(eng_cls)] + sorted(str(p) for p in (live / "java").glob("*.java"))
                   + sorted(str(p) for p in live.glob("*.java") if not p.name.endswith("Test.java")), check=True)
    subprocess.run(common + ["-d", str(app_cls), str(stub / "dev/warage/smoothos/R.java")]
                   + sorted(str(p) for p in (ROOT / "app/src").glob("*.java")), check=True)
    names = []
    for d in (app_cls, eng_cls):
        for p in d.rglob("*.class"):
            names.append(str(p.relative_to(d))[:-len(".class")].replace(os.sep, "."))
    dis = subprocess.run([javap, "-c", "-p", "-cp", f"{app_cls}{os.pathsep}{eng_cls}", *sorted(names)],
                         capture_output=True, text=True, check=True).stdout
    bad = set()
    checked = 0
    own = ("dev/warage/smoothos/",)
    for line in dis.splitlines():
        m = REF.search(line)
        if not m:
            continue
        owner = m.group(1)
        while owner.startswith("["):
            owner = owner[1:]
        if owner.startswith("L") and owner.endswith(";"):
            owner = owner[1:-1]
        if owner.startswith(own) or owner.startswith("dev/warage/smoothos$"):
            continue
        if "/" not in owner:  # primitive array etc.
            continue
        checked += 1
        cs = api.class_since(owner)
        member, desc = m.group(2), m.group(3)
        if member is not None and member.startswith('"') and member.endswith('"'):
            member = member[1:-1]
        if cs is None:
            if owner.startswith(("java/", "javax/", "android/", "dalvik/", "org/json/", "org/xml/")):
                bad.add(f"{owner}: class not in Android api-versions.xml")
            continue
        if cs > MAX_API:
            bad.add(f"{owner}: class since API {cs}")
        if member is None:
            continue
        if desc is not None and desc.startswith("("):
            # javap prints Method owner.name:(desc)ret; api-versions.xml uses the same name(desc)ret form.
            sig = member + desc
            since = api.method_since(owner, sig)
            if since is None:
                since = api.covariant_since(owner, member, desc)
            if since is None:
                bad.add(f"{owner}.{member}{desc}: method not in Android API table")
            elif since > MAX_API:
                bad.add(f"{owner}.{member}{desc}: API {since}")
        else:
            since = api.field_since(owner, member)
            if since is None:
                bad.add(f"{owner}.{member}: field not in Android API table")
            elif since > MAX_API:
                bad.add(f"{owner}.{member}: API {since}")
    for b in sorted(bad):
        print("API > 31:", b)
    print(f"api check: {checked} references in {len(names)} classes checked against api-versions.xml (max API {MAX_API})")
    return sorted(bad)


def main():
    bad = source_scan()
    for b in bad:
        print("forbidden API pattern:", b)
    sdk = find_sdk()
    if sdk is None:
        print("api check: no Android SDK api-versions.xml found; only the source pattern check ran")
    else:
        platform, xml, jar = sdk
        try:
            api = Api(xml)
        except (ET.ParseError, OSError, ValueError) as e:
            # v0.2.3 audit: an unreadable or damaged api-versions.xml used to end the check with a traceback; the
            # source pattern scan above still ran, so say so plainly and report its result.
            print(f"api check: could not read {xml} ({e}); only the source pattern check ran")
            api = None
        if api is not None:
            try:
                bad += compile_and_check(platform, api)
            except subprocess.CalledProcessError as e:
                print("api check: compilation failed:", e)
                return 1
            except OSError as e:
                print("api check: could not run the class check:", e)
                return 1
    if bad:
        print(f"api check failed: {len(bad)} problem(s) for minSdk {MAX_API}")
        return 1
    print(f"api check ok (minSdk {MAX_API})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
