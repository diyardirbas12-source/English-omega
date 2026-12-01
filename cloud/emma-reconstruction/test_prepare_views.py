import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from PIL import Image

SCRIPT = Path(__file__).with_name("prepare_views.py")


class PrepareViewsTest(unittest.TestCase):
    def run_split(self, image, out, *extra):
        source = out.parent / "contact.png"
        image.save(source)
        subprocess.run(
            [sys.executable, str(SCRIPT), "--input", str(source), "--output", str(out), *extra],
            check=True,
        )
        return json.loads((out / "transforms.json").read_text())

    def test_splits_equal_four_views_and_writes_camera_manifest(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            out = root / "out"
            image = Image.new("RGB", (400, 100))
            pixels = image.load()
            for x in range(400):
                for y in range(100):
                    pixels[x, y] = (x // 100 * 50, 20, 30)
            manifest = self.run_split(image, out)
            names = ["view00_azim000.png", "view01_azim035.png",
                     "view02_azim090.png", "view03_azim180.png"]
            for name in names:
                with Image.open(out / name) as crop:
                    self.assertEqual(crop.size, (100, 100))
            self.assertEqual(len(manifest["frames"]), 4)
            self.assertEqual(manifest["frames"][0]["file_path"], names[0])
            self.assertAlmostEqual(manifest["frames"][0]["transform_matrix"][0][3], 0.0, places=6)
            self.assertAlmostEqual(manifest["frames"][0]["transform_matrix"][1][3], -2.5, places=6)
            self.assertEqual(len(manifest["frames"][0]["transform_matrix"]), 4)

    def test_preserves_unequal_reference_panels(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            out = root / "out"
            image = Image.new("RGB", (1536, 40))
            pixels = image.load()
            edges = [0, 408, 802, 1174, 1536]
            for i, (left, right) in enumerate(zip(edges, edges[1:])):
                for x in range(left, right):
                    for y in range(40):
                        pixels[x, y] = (i * 50, 10, 20)
            manifest = self.run_split(image, out, "--panel-boundaries", "408,802,1174")
            expected = [(408, 40), (394, 40), (372, 40), (362, 40)]
            for name, size in zip(
                ["view00_azim000.png", "view01_azim035.png",
                 "view02_azim090.png", "view03_azim180.png"], expected
            ):
                with Image.open(out / name) as crop:
                    self.assertEqual(crop.size, size)
            self.assertEqual(manifest["panel_bounds_px"], [[0, 408], [408, 802], [802, 1174], [1174, 1536]])

    def test_rejects_non_increasing_panel_boundaries(self):
        with self.assertRaises(ValueError):
            from prepare_views import panel_bounds
            panel_bounds(100, [30, 30, 80])


if __name__ == "__main__":
    unittest.main()
