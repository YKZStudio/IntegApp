"""Validate the actual bundled projects with the same packer used by authors."""
import json
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import pack


MAIN = Path(__file__).resolve().parents[1] / "app" / "src" / "main"
PROJECTS = MAIN / "assets" / "starters"
LANGUAGES = {"en": "values", "zh": "values-zh"}
APPS = {"note", "text", "counter"}


class StarterPackageTest(unittest.TestCase):
    def test_every_project_packs_offline_and_matches_its_listing(self):
        self.assertEqual(set(LANGUAGES), {path.name for path in PROJECTS.iterdir()})
        with tempfile.TemporaryDirectory() as tmp:
            for language, values in LANGUAGES.items():
                folder = PROJECTS / language
                strings = ET.parse(MAIN / "res" / values / "starter_strings.xml")
                labels = {s.get("name"): s.text for s in strings.findall("string")}
                self.assertEqual(language, labels["starter_asset_language"])
                self.assertEqual(APPS, {path.name for path in folder.iterdir()})
                for name in APPS:
                    with self.subTest(language=language, app=name):
                        output = Path(tmp) / f"{language}-{name}.integapp"
                        pack.pack(folder / name, output)
                        with zipfile.ZipFile(output) as archive:
                            self.assertIsNone(archive.testzip())
                            manifest = json.loads(archive.read("manifest.json"))
                            layout = json.loads(archive.read(manifest["entry"]))
                            self.assertEqual(f"io.integapp.starter.{name}", manifest["id"])
                            self.assertEqual(labels[f"starter_{name}_title"], manifest["name"])
                            self.assertEqual(labels[f"starter_{name}_description"], manifest["description"])
                            self.assertEqual([], manifest["permissions"])
                            self.assertFalse(manifest.get("downloads"))
                            self.assertEqual(manifest["name"], layout["widgets"][0]["text"])
                            self.check_actions(name, archive, layout)

    def check_actions(self, name, archive, layout):
        buttons = [w for w in layout["widgets"] if w["type"] == "button"]
        stored = {w["id"]: w["storageKey"] for w in layout["widgets"] if "storageKey" in w}
        if name == "note":
            self.assertEqual({"note": "note"}, stored)
            self.assertCountEqual(["storage.save", "storage.load"], [b["action"] for b in buttons])
            self.assertTrue(all(b["target"] == "note" for b in buttons))
        else:
            self.assertEqual({"count": "count"} if name == "counter" else {}, stored)
            scripts = json.loads(archive.read(layout["scripts"]))["scripts"]
            self.assertTrue(all(b["action"] == "script.run" for b in buttons))
            self.assertCountEqual(scripts.keys(), [b["script"] for b in buttons])

    def test_translations_keep_the_same_widget_ids_actions_and_scripts(self):
        for name in APPS:
            with self.subTest(app=name):
                def structure(language):
                    folder = PROJECTS / language / name
                    layout = pack.read_json(folder / "layout.json")
                    for widget in layout["widgets"]:
                        widget.pop("label", None)
                        widget.pop("text", None)
                    if "scripts" in layout:
                        layout["scripts"] = pack.read_json(folder / layout["scripts"])
                    return layout

                self.assertEqual(structure("en"), structure("zh"))
