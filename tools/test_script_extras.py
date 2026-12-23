"""Offline script contract checks for the format-2 package builder."""
import json
import tempfile
import unittest
from pathlib import Path

import pack


class ScriptExtrasTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.source = Path(folder.name) / "app"
        self.source.mkdir()
        self.ref = {"field": "a"}
        self.status = dict(op="status", value={"default": "Done", "zh-CN": "完成"})
        self.get = dict(op="https.get", url="https://example.org:8443/path?q=1", target="a")

    def write(self, file, data):
        path = self.source / file
        path.write_text(json.dumps(data), encoding="utf-8")
        return path

    def validate(self, *steps, permissions=()):
        path = self.write("logic.json", {"scripts": {"run": steps}})
        return pack.validate_scripts(path, {"a"}, permissions)

    def test_package_requires_https_in_manifest(self):
        manifest = dict(format=2, id="demo.script", version="1", name="Script", entry="ui.json")
        self.write("manifest.json", manifest)
        self.write("ui.json", dict(scripts="logic.json", widgets=[dict(type="input", id="a", label="A")]))
        self.validate(self.get, dict(op="https.post", url=self.ref, target="a", body=self.ref), permissions=["https"])
        output = self.source.parent / "test.integapp"
        with self.assertRaises(ValueError):
            pack.pack(self.source, output)
        self.write("manifest.json", dict(manifest, permissions=["https"]))
        pack.pack(self.source, output)
        self.assertTrue(output.is_file())

    def test_objects_arrays_and_dynamic_operands(self):
        steps = [dict(op="json.get", key="名称", value=self.ref, target="a"),
                 dict(op="json.set", key="a", value="{}", other=self.ref, target="a"),
                 dict(op="json.keys", value=self.ref, target="a"),
                 dict(op="array.get", index=self.ref, value=self.ref, target="a"),
                 dict(op="array.set", index=0, value=self.ref, other="", target="a"),
                 dict(op="array.append", value="[]", other=self.ref, target="a"),
                 dict(op="array.length", value=self.ref, target="a"),
                 dict(op="loop.repeat", count=self.ref, steps=1), self.status]
        self.assertEqual(steps, self.validate(*steps)["run"])

    def test_bad_translations_urls_and_limits(self):
        invalid = [dict(self.status, value={"zh": "missing default"}),
                   dict(self.status, value={"default": "bad", "field": "a"}),
                   dict(self.status, value={"default": "ok", "fr": "x" * 8193}),
                   dict(op="math.divide", value="1", other={"default": "1", "fr": "0"}, target="a"),
                   dict(self.get, body="x"), dict(self.get, op="https.post", body="文" * 3000),
                   dict(self.get, url={"default": self.get["url"], "zh": "http://example.org"})]
        invalid += [dict(self.get, url=url) for url in ["https://a:0/", "http://example.org/", "https://a#",
                                                        "https://@host/", "https://a b/", "https://a/%zz"]]
        invalid += [dict(op="array.get", index=i, target="a", value="[]") for i in (-1, 512, True, 1.5, "０")]
        for step in invalid:
            with self.subTest(op=step["op"]), self.assertRaises(ValueError):
                self.validate(step, permissions=["https"])

    def test_loop_structure(self):
        loop = dict(op="loop.repeat", count=64, steps=1)
        guard = dict(op="if.blank", value="", skip=1)
        self.validate(dict(guard, skip=2), loop, self.status)
        self.validate(dict(loop, steps=2), guard, self.status)
        for steps in [[loop], [loop, loop, self.status], [guard, loop, self.status], [loop, guard, self.status],
                      [dict(loop, count=65), self.status], [dict(loop, count=False), self.status],
                      [dict(loop, steps=1.0), self.status]]:
            with self.subTest(steps=steps), self.assertRaises(ValueError):
                self.validate(*steps)
