"""python tools/api_check_test.py: the boundary cases of the API 31 static check (v0.2.3)."""
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import api_check as a


class Test(unittest.TestCase):
    def test_strip_java(self):
        code = a.strip_java(
            'String s = "x.readAllBytes()"; // transferTo(\n'
            "char c = '\\''; /* String.repeat( */ int n = 1;\n"
            'String t = """\n hexFormat.repeat(9) \n"""; String r = "end";'
        )
        self.assertEqual(list(__import__("re").finditer(r"\.readAllBytes\s*\(|\.transferTo\s*\(|\.repeat\s*\(|HexFormat", code)), [])
        # an unterminated string or comment is still walked to the end without raising
        self.assertIsInstance(a.strip_java('String s = "never closed'), str)
        self.assertIsInstance(a.strip_java('/* never closed'), str)

    def test_platform_order(self):
        self.assertEqual(a.platform_level("android-9"), 9)
        self.assertEqual(a.platform_level("android-35"), 35)
        self.assertEqual(a.platform_level("android-35-ext"), -1)
        names = sorted(["android-9", "android-35", "android-34"], key=a.platform_level)
        self.assertEqual(names, ["android-9", "android-34", "android-35"])

    def test_api_since(self):
        self.assertEqual(a.api_since("31", 1), 31)
        self.assertEqual(a.api_since(None, 26), 26)
        self.assertEqual(a.api_since("Baklava", 35), 35)  # a preview code name falls back to the class / default level
        self.assertEqual(a.api_since("Baklava", "VanillaIceCream"), a.MAX_API + 1)

    def test_api_xml(self):
        xml = ('<api version="1"><class name="A" since="31" extends="B">'
               '<method name="m()V" since="Baklava"/><field name="f" since="30"/></class>'
               '<class name="B" since="1"><method name="m()V"/></class></api>')
        with tempfile.TemporaryDirectory() as t:
            p = Path(t) / "api-versions.xml"
            p.write_text(xml, "utf-8")
            api = a.Api(p)
        self.assertEqual(api.class_since("A"), 31)
        self.assertEqual(api.field_since("A", "f"), 30)
        self.assertEqual(api.method_since("A", "m()V"), 31)  # non-numeric since → the class level, never a low value
        self.assertEqual(api.method_since("B", "m()V"), 1)
        self.assertIsNone(api.method_since("A", "missing()V"))

    def test_broken_xml_and_source_scan(self):
        with tempfile.TemporaryDirectory() as t:
            p = Path(t) / "api-versions.xml"
            p.write_text("<api><class", "utf-8")
            with self.assertRaises((a.ET.ParseError, ValueError, OSError)):
                a.Api(p)
        self.assertEqual(a.source_scan(), [])


if __name__ == "__main__":
    unittest.main()
