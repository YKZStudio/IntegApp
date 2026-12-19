import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import debug_client
import pack


class PackageTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.source = Path(tmp.name) / "src"
        self.source.mkdir()
        self.output = self.source.parent / "notes.integapp"
        self.manifest = dict(format=2, id="com.example.notes", name="笔记", version="1", entry="ui.json")
        self.write("ui.json", {"widgets": []})

    def write(self, name, data):
        (self.source / name).write_text(json.dumps(data), encoding="utf-8")

    def build(self):
        self.write("manifest.json", self.manifest)
        pack.pack(self.source, self.output)

    def test_download_urls(self):
        item = dict(path="notes.txt", bytes=5, sha256="a" * 64)
        self.manifest["downloads"] = [item]
        item["url"] = "https://example.org:8443/notes%20file?q=1"
        self.build()
        original = self.output.read_bytes()
        for url in ("https://example.org/#", "https://example.org:abc/a", "https://example.org:65536", "https://example.org:0",
                    "https://example.org/a b", "https://example.org/%xy"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                item["url"] = url
                self.build()
        self.assertEqual(original, self.output.read_bytes())

    def test_raw_path_brackets_rejected_like_catalog_url(self):
        # CatalogUrlTest covers the same addresses in the Kotlin installer.
        item = dict(path="dict.txt", bytes=5, sha256="a" * 64)
        self.manifest["downloads"] = [item]
        for url in ("https://example.org/dict%5B1%5D.txt", "https://[2001:db8::1]/a",
                    "https://example.org/a?items[]=1"):
            with self.subTest(url=url):
                item["url"] = url
                self.build()
        for url in ("https://example.org/dict[1].txt", "https://example.org/a[", "https://[2001:db8::1]/a]"):
            with self.subTest(url=url), self.assertRaisesRegex(ValueError, "invalid HTTPS download URL"):
                item["url"] = url
                self.build()

    def test_script_operation_matches_runtime(self):
        self.write("ui.json", {"widgets": [], "scripts": "logic.json"})
        step = dict(op=" status ", value="ok")
        self.write("logic.json", {"scripts": {"show": [step]}})
        with self.assertRaises(ValueError):
            self.build()
        step["op"] = "status"
        self.write("logic.json", {"scripts": {"show": [step]}})
        self.build()
        with zipfile.ZipFile(self.output) as archive:
            self.assertIsNone(archive.testzip())

    def script(self, steps):
        self.write("ui.json", {"scripts": "logic.json", "widgets": [
            dict(type="input", id="note", label="Note"),
            dict(type="button", label="Run", action="script.run", script="run"),
        ]})
        self.write("logic.json", {"scripts": {"run": steps}})
        self.build()

    def test_script_text_math_conditions_and_legacy_operations(self):
        ref = {"field": "note"}
        steps = [dict(op="field.set", target="note", value=" 1 ")]
        for op in ("text.trim", "text.upper", "text.lower", "text.length"):
            steps.append(dict(op=op, target="note", value=ref))
        steps.append(dict(op="text.concat", target="note", value={"field": " note "}, other=".25"))
        for op in ("math.add", "math.subtract", "math.multiply", "math.divide"):
            steps.append(dict(op=op, target="note", value=ref, other=" +.5\n"))
        for op in ("if.equal", "if.contains", "if.greater", "if.less"):
            steps.append(dict(op=op, value=ref, other="-2.", skip=1))
        steps.extend([
            dict(op="if.blank", value="", skip=1), dict(op="data.put", key="saved", value=ref),
            dict(op="data.get", key="saved", target="note"), dict(op="data.remove", key="saved"),
            dict(op="option.get", key="extra", target="note"), dict(op="asset.text", path="a.txt", target="note"),
            dict(op="status", value=ref),
        ])
        self.script(steps)
        with zipfile.ZipFile(self.output) as archive:
            self.assertEqual(steps, json.loads(archive.read("logic.json"))["scripts"]["run"])

    def test_script_rejects_missing_or_invalid_operands(self):
        for step in [
            dict(op="text.trim", value="x"), dict(op="text.upper", value="x", target="unknown"),
            dict(op="text.lower", target="note"), dict(op="text.length", value=3, target="note"),
            dict(op="text.concat", target="note", value="x"),
            dict(op="text.concat", target="note", value="x", other={"field": "missing"}),
            dict(op="math.add", target="note", value={"field": "note", "x": 1}, other="1"),
            dict(op="math.subtract", value="1", other="2"),
            dict(op="if.contains", value="abc", skip=1), dict(op="if.blank", skip=1),
            dict(op="if.greater", value="5", other=False, skip=1),
            dict(op="if.less", value="1", other="2e2", skip=1),
            dict(op="math.divide", target="note", value="1", other=" -0.00 "),
        ]:
            with self.subTest(step=step), self.assertRaises(ValueError):
                self.script([step, dict(op="status", value="done")])

    def test_script_decimal_limits(self):
        step = dict(op="math.multiply", target="note", value="9" * 128, other={"field": "note"})
        self.script([step])
        for value in ("9" * 129, "", " ", "+", ".", "1,2", "NaN", "-Infinity", "1e99999999", "１２", 1, True, None):
            with self.subTest(value=value), self.assertRaises(ValueError):
                self.script([dict(step, value=value)])

    def test_script_forward_skips_only(self):
        for op in ("if.blank", "if.equal", "if.contains", "if.greater", "if.less"):
            guard = dict(op=op, value="1", skip=1)
            if op != "if.blank":
                guard["other"] = "2"
            last = dict(op="status", value="ok")
            self.script([guard, last])  # A false condition may skip the final instruction.
            for skip in (-1, 0, 2, True, 1.0, "1", None):
                with self.subTest(op=op, skip=skip), self.assertRaises(ValueError):
                    self.script([dict(guard, skip=skip), last])
            with self.subTest(op=op), self.assertRaises(ValueError):
                self.script([guard])

    def test_script_utf16_and_instruction_limits(self):
        step = dict(op="text.length", target="note", value="😀" * 4096)
        self.script([step])
        with self.assertRaises(ValueError):
            self.script([dict(step, value=step["value"] + "x")])
        short = dict(op="status", value="ok")
        self.script([short] * 64)
        with self.assertRaises(ValueError):
            self.script([short] * 65)

    def test_duplicate_widgets_rejected(self):
        for layout in ('{"widgets":[],"widgets":[]}',
                       '{"widgets":[{"type":"text","text":"original","text":"replacement"}]}'):
            with self.subTest(layout=layout), self.assertRaisesRegex(ValueError, "duplicate JSON key"):
                (self.source / "ui.json").write_text(layout, encoding="utf-8")
                self.build()


class DebugClientTest(unittest.TestCase):
    def test_response_shape(self):
        self.assertEqual("正常", debug_client.parse_reply(b'{"output":"\\u6b63\\u5e38"}\n'))
        for reply in (b'[]\n', b'null\n', b'{}\n', b'{"output":1}\n', b'{"output":""}'):
            with self.subTest(reply=reply), self.assertRaises(ValueError):
                debug_client.parse_reply(reply)
