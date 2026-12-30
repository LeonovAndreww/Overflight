from pathlib import Path
import sys
import tempfile
import unittest
import unittest.mock

from PIL import Image, ImageDraw

import check_fabric_remote as checker

SKY = (120, 165, 255)
CLOUD = (175, 185, 205)
SMOKE = (110, 155, 240)
LATEST = """\tSky
\t- iris 1.8.14-beta.1+mc1.21.1
\t- sodium 0.8.13+mc1.21.1
Airspace request received: 3 flight(s)
Airspace request received: 1 flight(s)
Autoshot armed
Autoshot 0-control-before
Autoshot 1-with-world
Sky hook seen: true
Shader pack in use: false
Sky quads: 6870
Autoshot 2-with-sky
Autoshot 2-control-after
Sky quads: 15639
Autoshot 3-horizon-with-sky
Autoshot 3-horizon-with-world
Stopping!
"""


def draw_sky(cloud_x, trail_x=None, brightness=30):
    """A cloud with its left edge at cloud_x, and the convoy's trail starting at trail_x on top of the picture."""
    image = Image.new("RGB", (854, 480), SKY)
    draw = ImageDraw.Draw(image)
    draw.rectangle((cloud_x, 60, cloud_x + 90, 140), fill=CLOUD)
    if trail_x is not None:
        draw.line((trail_x, 0, trail_x + 282, 432), fill=tuple(min(c + brightness, 255) for c in SKY), width=12)
    return image


def draw_horizon(cloud_x, smoke):
    """The smoke is a line from the top to the middle of the picture, in the given colour."""
    image = draw_sky(cloud_x)
    ImageDraw.Draw(image).line((427, 0, 427, 300), fill=smoke, width=3)
    return image


class CheckFabricRemoteTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        (self.root / "shots").mkdir()
        (self.root / "crashes").mkdir()
        self.write_logs()
        self.write_shots()

    def write_logs(self, latest=LATEST, client="[  OK  ] Terminated: 0\n", server="Replayed 1 airspace request(s)\n"):
        (self.root / "latest.log").write_text(latest)
        (self.root / "client.log").write_text(client)
        (self.root / "server.log").write_text(server)

    def write_shots(self, world=-4, sky=-2, brightness=30, smoke=(SMOKE, SMOKE)):
        shots = (draw_sky(200), draw_sky(203, world, brightness), draw_sky(208, sky, brightness), draw_sky(211),
                 draw_horizon(500, smoke[0]), draw_horizon(503, smoke[1]))
        for name, shot in zip(("12.35.17", "12.35.17_1", "12.35.19", "12.35.20", "12.35.24", "12.35.26"), shots):
            shot.save(self.root / "shots" / f"2026-12-29_{name}.png")

    def check(self, shaderpack="off", weather="clear"):
        return checker.check(self.root, shaderpack, weather)

    def test_accepts_a_good_run(self):
        self.assertEqual(self.check(), [])

    def test_accepts_faint_trails(self):
        self.write_shots(brightness=3)
        self.assertEqual(self.check(), [])

    def test_a_moving_cloud_is_not_a_trail(self):
        self.write_shots(world=None, sky=None)
        self.assertEqual(len([problem for problem in self.check() if "no trail" in problem]), 2)

    def test_reports_trails_missing_from_one_shot(self):
        self.write_shots(world=None)
        self.assertEqual(self.check(), ["no trail in its place on the shot drawn after the world"])
        self.write_shots(sky=None)
        self.assertEqual(self.check(), ["no trail in its place on the shot drawn with the sky"])

    def test_reports_a_trail_out_of_place(self):
        self.write_shots(world=110)
        self.assertEqual(self.check(), ["no trail in its place on the shot drawn after the world"])

    def test_does_not_look_for_the_convoy_in_rain(self):
        self.write_shots(world=None, sky=None)
        self.assertEqual(self.check(weather="rain"), [])

    def test_reports_smoke_that_shines_or_is_missing(self):
        for weather in ("clear", "rain"):
            self.write_shots(smoke=(SKY, SMOKE))
            self.assertEqual(self.check(weather=weather), ["no black smoke on the horizon shot drawn with the sky"])
            self.write_shots(smoke=(SMOKE, (150, 190, 255)))
            self.assertEqual(self.check(weather=weather), ["no black smoke on the horizon shot drawn after the world"])

    def test_does_not_look_for_smoke_behind_the_clouds_of_a_pack(self):
        self.write_logs(latest="Using shaderpack: bsl.zip\n" + LATEST.replace("in use: false", "in use: true"))
        self.write_shots(smoke=(CLOUD, CLOUD))
        self.assertEqual(self.check(shaderpack="bsl"), [])
        self.assertEqual(len(self.check(shaderpack="bsl", weather="rain")), 2)

    def test_does_not_look_for_smoke_at_night(self):
        night = {name: tuple(channel // 8 for channel in getattr(sys.modules[__name__], name)) for name in ("SKY", "CLOUD")}
        with unittest.mock.patch.multiple(sys.modules[__name__], **night):
            self.write_shots(smoke=(night["SKY"], night["SKY"]))
        self.assertEqual(self.check(), [])

    def test_requires_iris_and_sodium_only_when_they_were_added(self):
        without = LATEST.replace("\t- iris 1.8.14-beta.1+mc1.21.1\n", "")
        self.write_logs(latest=without)
        self.assertEqual(len(self.check()), 1)
        self.assertEqual(self.check(shaderpack="none"), [])

    def test_requires_the_pack_to_be_in_use(self):
        self.assertEqual(self.check(shaderpack="bsl"), ["not in the log: Shader pack in use: true"])

    def test_requires_the_requested_pack_name(self):
        logs = LATEST.replace("in use: false", "in use: true")
        for name in ("complementary", "unbound", "bsl", "solas", "bliss", "photon"):
            with self.subTest(name=name):
                self.write_logs(latest=f"Using shaderpack: {name}.zip\n" + logs)
                self.assertEqual(self.check(shaderpack=name), [])
        self.write_logs(latest=logs)
        self.assertEqual(self.check(shaderpack="bsl"), ["shader pack name missing from log: bsl.zip"])
        self.write_logs(latest="Using shaderpack: complementary.zip\n" + logs)
        self.assertEqual(self.check(shaderpack="bsl"), ["shader pack in log: complementary.zip, expected bsl.zip"])
        self.write_logs(latest="Using shaderpack: bsl.zip\nUsing shaderpack: complementary.zip\n" + logs)
        self.assertEqual(self.check(shaderpack="bsl"), ["shader pack in log: complementary.zip, expected bsl.zip"])
        self.write_logs(latest="Using shaderpack: complementary.zip\nUsing shaderpack: bsl.zip\n" + logs)
        self.assertEqual(self.check(shaderpack="bsl"), ["shader pack in log: complementary.zip, expected bsl.zip"])

    def test_rejects_a_client_that_did_not_end_well(self):
        self.write_logs(client="Terminated: 255\n")
        self.assertEqual(len(self.check()), 1)
        self.write_logs(latest=LATEST.replace("Stopping!\n", ""))
        self.assertEqual(len(self.check()), 1)
        self.write_logs()
        (self.root / "crashes" / "hs_err_pid42.log").write_text("SIGSEGV")
        self.assertEqual(self.check(), ["crash report: hs_err_pid42.log"])

    def test_rejects_degenerate_screenshots(self):
        for path in (self.root / "shots").glob("*.png"):
            Image.new("RGB", (1, 1), SKY).save(path)
        self.assertTrue(self.check())
        self.assertTrue(self.check(weather="rain"))

    def test_rejects_empty_trail_measurement_region(self):
        image = Image.new("RGB", (2, 1), SKY)
        image.putpixel((1, 0), CLOUD)
        for path in (self.root / "shots").glob("*.png"):
            image.save(path)
        self.assertEqual(self.check(), ["screenshots are too small to measure the trail",
                                        "screenshots are too small to measure the smoke"])

    def test_rejects_a_blank_horizon(self):
        path = self.root / "shots" / "2026-12-29_12.35.24.png"
        Image.new("RGB", (854, 480), "black").save(path)
        self.assertTrue(self.check())
        self.assertTrue(self.check(weather="rain"))

    def test_rejects_mismatched_screenshot_size(self):
        path = self.root / "shots" / "2026-12-29_12.35.24.png"
        with Image.open(path) as image:
            resized = image.resize((853, 480))
        resized.save(path)
        self.assertTrue(self.check())

    def test_rejects_undecodable_horizon(self):
        path = self.root / "shots" / "2026-12-29_12.35.24.png"
        path.write_bytes(b"not a PNG")
        self.assertTrue(self.check())
        self.assertTrue(self.check(weather="rain"))

    def test_rejects_an_empty_sky_and_missing_shots(self):
        self.write_logs(latest=LATEST.replace("quads: 6870", "quads: 0"))
        self.assertEqual(self.check(), ["the sky was empty"])
        self.write_logs()
        (self.root / "shots" / "2026-12-29_12.35.24.png").unlink()
        self.assertEqual(self.check(), ["5 screenshots instead of 6"])


if __name__ == "__main__":
    unittest.main()
