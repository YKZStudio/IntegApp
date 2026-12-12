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

    def test_duplicate_widgets_rejected(self):
        (self.source / "ui.json").write_text('{"widgets":[],"widgets":[]}', encoding="utf-8")
        with self.assertRaises(ValueError):
            self.build()


class DebugClientTest(unittest.TestCase):
    def test_response_shape(self):
        self.assertEqual("正常", debug_client.parse_reply(b'{"output":"\\u6b63\\u5e38"}\n'))
        for reply in (b'[]\n', b'null\n', b'{}\n', b'{"output":1}\n', b'{"output":""}'):
            with self.subTest(reply=reply), self.assertRaises(ValueError):
                debug_client.parse_reply(reply)
