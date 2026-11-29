"""Locale/format contract for the emergency controls; no device or network access."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET


class Phase4ResourcesTest(unittest.TestCase):
    def test_emergency_labels_cover_existing_locales_and_preserve_placeholders(self):
        resources = Path(__file__).resolve().parents[2] / "app/src/main/res"
        default = ET.parse(resources / "values/strings.xml").getroot()
        labels = {
            item.attrib["name"]: "".join(item.itertext()) for item in default.findall("string")
            if item.attrib["name"].startswith(("sos_", "rescue_", "research_"))
            or item.attrib["name"] == "emergency_close"
        }
        self.assertEqual(19, len(labels))
        placeholders = re.compile(r"%(?:\d+\$)?[sdf]")
        for directory in sorted(resources.glob("values-*")):
            if not (directory / "strings.xml").exists():
                continue
            with self.subTest(locale=directory.name):
                localized = ET.parse(directory / "phase4_strings.xml").getroot()
                translated = {item.attrib["name"]: "".join(item.itertext()) for item in localized.findall("string")}
                self.assertEqual(set(labels), set(translated))
                self.assertEqual(len(labels), len(localized.findall("string")))
                for key, source in labels.items():
                    self.assertTrue(translated[key].strip(), key)
                    self.assertEqual(placeholders.findall(source), placeholders.findall(translated[key]), key)


if __name__ == "__main__":
    unittest.main()
