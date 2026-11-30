import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from PIL import Image


SCRIPT = Path(__file__).with_name("prepare_views.py")


class PrepareViewsTest(unittest.TestCase):
    def test_splits_four_views_and_writes_camera_manifest(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "contact.png"
            out = root / "out"
            image = Image.new("RGB", (400, 100))
            pixels = image.load()
            for x in range(400):
                for y in range(100):
                    pixels[x, y] = (x // 100 * 50, 20, 30)
            image.save(source)

            subprocess.run(
                [sys.executable, str(SCRIPT), "--input", str(source), "--output", str(out)],
                check=True,
            )

            names = [
                "view00_azim000.png",
                "view01_azim035.png",
                "view02_azim090.png",
                "view03_azim180.png",
            ]
            for name in names:
                with Image.open(out / name) as crop:
                    self.assertEqual(crop.size, (100, 100))

            manifest = json.loads((out / "transforms.json").read_text())
            self.assertEqual(len(manifest["frames"]), 4)
            self.assertEqual(manifest["frames"][0]["file_path"], names[0])
            self.assertAlmostEqual(manifest["frames"][0]["transform_matrix"][0][3], 0.0, places=6)
            self.assertAlmostEqual(manifest["frames"][0]["transform_matrix"][1][3], -2.5, places=6)
            self.assertEqual(len(manifest["frames"][0]["transform_matrix"]), 4)


if __name__ == "__main__":
    unittest.main()
