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
        for name, value in (("time", "6000"), ("shaderpack", "complementary"),
                            ("shaderpack", "true"), ("broken_pack", "false")):
            with self.subTest(name=name, value=value):
                result = self.check_input(name, value)
                self.assertEqual(result.returncode, 0)
                self.assertEqual(result.stdout, value + "\n")

    def test_rejects_invalid_dispatch_values(self):
        for name, value in (("time", "dusk"), ("time", "1000000000"),
                            ("shaderpack", "custom"), ("broken_pack", "maybe")):
            with self.subTest(name=name, value=value):
                result = self.check_input(name, value)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stdout, "")

    def test_requires_clean_exit_and_new_screenshot(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "old.png").write_bytes(b"old")
            os.utime(root / "old.png", (1, 1))
            prefix = ["bash", TOOLS / "client-smoke.sh", root, root / "client.log",
                      "bash", "-c"]
            progress = "echo 'Autoshot 3-horizon-with-sky'"
            fresh = "printf 'new' > \"$1/new.png\""
            for code, script in ((1, progress), (1, fresh), (17, "exit 17"),
                                 (0, f"{progress}; {fresh}")):
                with self.subTest(script=script):
                    result = subprocess.run(prefix + [script, "_", root],
                                            text=True, capture_output=True)
                    self.assertEqual(result.returncode, code)
