"""Validate the standalone release projects with the same packer used by authors."""
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import pack


ROOT = Path(__file__).resolve().parents[1]
PROJECTS = ROOT / "examples" / "starters"
LANGUAGES = {"en", "zh"}
APPS = {"note", "text", "counter"}


class StarterPackageTest(unittest.TestCase):
    def test_starters_are_separate_from_apk(self):
        self.assertFalse((ROOT / "app/src/main/assets/starters").exists())

    def test_every_project_packs_offline(self):
        self.assertEqual(set(LANGUAGES), {path.name for path in PROJECTS.iterdir()})
        with tempfile.TemporaryDirectory() as tmp:
            for language in LANGUAGES:
                folder = PROJECTS / language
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
                            self.assertEqual("1.0.0", manifest["version"])
                            self.assertEqual(set(archive.namelist()), {f.name for f in (folder / name).iterdir()})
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
