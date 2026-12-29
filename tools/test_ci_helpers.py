import os
from pathlib import Path
import subprocess
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parent


class CiHelperTests(unittest.TestCase):
    def check_input(self, name, value):
        return subprocess.run(["bash", TOOLS / "dispatch-input.sh", name, value],
                              text=True, capture_output=True)

    def test_accepts_supported_dispatch_values(self):
        for name, value in (("time", "6000"), ("weather", "rain"), ("shaderpack", "complementary"),
                            ("shaderpack", "true"), ("shaderpack", "unbound"), ("shaderpack", "off"), ("shaderpack", "photon"), ("broken_pack", "false")):
            with self.subTest(name=name, value=value):
                result = self.check_input(name, value)
                self.assertEqual(result.returncode, 0)
                self.assertEqual(result.stdout, value + "\n")

    def test_rejects_invalid_dispatch_values(self):
        for name, value in (("time", "dusk"), ("time", "1000000000"), ("weather", "hail"),
                            ("shaderpack", "custom"), ("broken_pack", "maybe")):
            with self.subTest(name=name, value=value):
                result = self.check_input(name, value)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stdout, "")

    def test_requires_clean_exit_and_new_screenshot(self):
        progress = "echo 'Autoshot 3-horizon-with-sky'"
        fresh = 'printf new > "$1/new.png"'
        overwrite = 'printf replacement > "$1/old.png"'
        for code, script in ((1, progress), (1, fresh), (17, "exit 17"),
                             (1, f"{progress}; {overwrite}"),
                             (0, f"{progress}; {fresh}")):
            with self.subTest(script=script), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                (root / "old.png").write_bytes(b"old")
                os.utime(root / "old.png", (1, 1))
                result = subprocess.run(
                    ["bash", TOOLS / "client-smoke.sh", root, root / "client.log",
                     "bash", "-c", script, "_", root], text=True, capture_output=True)
                self.assertEqual(result.returncode, code, result.stderr)

    def test_accepts_a_new_screenshot_even_with_an_old_timestamp(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            # Test for a new filename rather than relying on filesystem timestamp precision.
            result = subprocess.run(
                ["bash", TOOLS / "client-smoke.sh", root, root / "client.log",
                 "bash", "-c",
                 """printf screenshot > "$1/new shot.png"
                 touch -t 200001010000 "$1/new shot.png"
                 echo 'Autoshot 3-horizon-with-sky'""", "_", root],
                text=True, capture_output=True)
            self.assertEqual(result.returncode, 0, result.stderr)
