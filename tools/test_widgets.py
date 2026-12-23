"""Runtime wire constraints checked by the release packer."""
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import pack


class WidgetPackageTest(unittest.TestCase):
    def validate(self, widgets, **extras):
        with tempfile.TemporaryDirectory() as folder:
            layout = Path(folder) / "layout.json"
            layout.write_text(json.dumps(dict(widgets=widgets, **extras)), encoding="utf-8")
            pack.validate_layout(layout, [], {})

    def test_showcase_includes_runnable_scripts(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "demo.integapp"
            pack.pack(Path(__file__).resolve().parents[1] / "examples" / "showcase", output)
            with zipfile.ZipFile(output) as archive:
                manifest = json.loads(archive.read("manifest.json"))
                layout = json.loads(archive.read(manifest["entry"]))
                self.assertTrue(layout["bottomNavigation"])
                self.assertIn("append", json.loads(archive.read(layout["scripts"]))["scripts"])
                self.assertIsNone(archive.testzip())

    def test_card_references_and_permissions_checked_globally(self):
        field = dict(type="slider", id="x", label="x", storageKey="x")
        card = dict(type="card", label="group", widgets=[field])
        save = dict(type="button", action="storage.save", label="save", target="x")
        self.validate([save, card])
        for invalid in ([card, field], [dict(card, widgets=[card])], [dict(card, widgets=[dict(field, page="x")])],
                        [dict(card, widgets=[dict(save, action="camera.preview")])], [dict(field, onChange="unknown")]):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                self.validate(invalid)

    def test_limits_and_translation_variants(self):
        self.validate([])
        self.validate([dict(type="markdown", text={"default": "# Garden\n- Soil", "zh": "花园"})])
        for invalid in (
            dict(type="input", label={"zh": "无默认值"}),
            dict(type="input", label={"default": "OK", "fr": "hidden\u202e"}),
            dict(type="time", initial="24:00"), dict(type="date", initial="2025-02-29"),
            dict(type="date", initial="2026-01-01", page="missing"),
            dict(type="slider", initial="1", min=0, max=0), dict(type="slider", min=False),
            dict(type="checkbox", initial=True), dict(type="dropdown", options=[dict(value="x", label="x")] * 2),
            dict(type="markdown", text={"default": "ok", "de": "😀" * 4097}),
        ):
            with self.subTest(invalid=invalid["type"]), self.assertRaises(ValueError):
                self.validate([{"id": "a", "label": "test", **invalid}])
