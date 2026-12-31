import os
import re
import socket
import threading
from pathlib import Path
import subprocess
import tempfile
import unittest

import rcon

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


class DaylightFreezeTests(unittest.TestCase):
    def run_freeze(self, version, responses):
        workflow = (TOOLS.parent / ".github/workflows/fabric-remote.yml").read_text()
        match = re.search(
            rf"^          - mc: '{re.escape(version)}'\n(.*?)(?=^          - mc:|^    steps:)",
            workflow, re.M | re.S)
        self.assertIsNotNone(match)
        rule_match = re.search(r"daylight_rule: (\w+)", match.group(1))
        rule = rule_match.group(1) if rule_match else "doDaylightCycle"
        # Exercise the actual shell command from the workflow, not a separate
        # implementation. The fake server speaks the real RCON protocol.
        line = next(line.strip() for line in workflow.splitlines()
                    if 'tools/freeze-daylight.sh 25575' in line)
        with socket.socket() as server:
            server.bind(("127.0.0.1", 0))
            server.listen()
            server.settimeout(5)
            seen = []
            def serve():
                with server.accept()[0] as conn:
                    conn.settimeout(5)
                    auth, password = rcon.rd(conn)
                    seen.append((auth, password))
                    rcon.pkt(conn, 1, 2, "")
                    for response in responses:
                        try:
                            request, command = rcon.rd(conn)
                        except EOFError:
                            break
                        seen.append((request, command))
                        if response is None:
                            break
                        rcon.pkt(conn, request[0], 0, response)
            worker = threading.Thread(target=serve, daemon=True)
            worker.start()
            command = line.replace("25575", str(server.getsockname()[1])).replace(
                "${{ matrix.daylight_rule || 'doDaylightCycle' }}", rule)
            result = subprocess.run(["bash", "-e", "-c", command],
                                    cwd=TOOLS.parent, text=True, capture_output=True, timeout=10)
            worker.join(5)
            self.assertFalse(worker.is_alive())
            self.assertEqual(seen[0], ((1, 3), "ci"))
            return result, [command for _, command in seen[1:]]

    def test_requires_confirmed_freeze_on_supported_versions(self):
        versions = ("1.16.5", "1.17.1", "1.18.2", "1.19.4", "1.20.1", "1.21.1",
                    "1.21.11", "26.1.2", "26.2", "26.3")
        for index, version in enumerate(versions):
            rule = "doDaylightCycle" if index < 6 else "advance_time"
            answer = (f"Gamerule {rule} is now set to: false" if index < 9
                      else f"Game rule {rule} is now set to false")
            with self.subTest(version=version):
                result, received = self.run_freeze(version, [answer])
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(received, [f"gamerule {rule} false"])

    def test_rejects_failed_or_unconfirmed_freeze(self):
        for response in ("Unknown or incomplete command", "Unexpected reply",
                         "Gamerule doDaylightCycle is now set to: true", None):
            with self.subTest(response=response):
                result, _ = self.run_freeze("1.20.1", [response, response])
                self.assertNotEqual(result.returncode, 0)
