#!/usr/bin/env python3
"""Checks what a fabric-remote run left behind: the logs, how the client ended, and the trails on the shots.

    check_fabric_remote.py <directory> <shaderpack> <weather>

The directory holds latest.log, client.log, server.log, shots/ and crashes/. The screenshot hook takes five shots:
the sky without trails, with trails drawn after the world, with trails drawn with the sky, without them again, and
the horizon. The camera is still and the time of day is stopped for the first four, so whatever leaves the range
between the two shots without trails is a trail. A cloud on the move does not: its edge lies between the two.
"""
from pathlib import Path
import re
import sys

import numpy as np
from PIL import Image

SHOTS = ("0-control-before", "1-with-world", "2-with-sky", "2-control-after", "3-horizon-with-sky")
# The convoy sent before the client joined leaves its trail along this line, as shares of the width and the height.
# The top left of the sky is looked at, clear of the toasts, the hand, the crosshair and the chat.
LINE = ((-0.005, 0.0), (0.325, 0.9))
REGION = (0.4, 0.7)
# How far from the line the trail reaches, and from where on the sky is anything but the trail.
TRAIL_REACH = 0.035
AROUND_REACH = 0.055
# A colour channel one step outside the range of the controls counts: a trail at sunset is hardly more. How much more of
# the line than of the sky around it must change, though: a cloud on the move changes both. In 160 shots a trail came
# to 9 points and up, the least with BSL's clouds over it, and an empty line to 1.
MIN_DIFFERENCE = 1
MIN_LEAD = 0.05


def pixels(path):
    return np.asarray(Image.open(path).convert("RGB")).astype(int)


def outside(shot, before, after):
    """The pixels of the shot outside the range of the two controls."""
    above = shot - np.maximum(before, after)
    below = np.minimum(before, after) - shot
    return np.maximum(above, below).max(axis=2) >= MIN_DIFFERENCE


def line_and_around(height, width):
    """Two masks: where the trail must be, and the rest of the region."""
    y, x = np.mgrid[:height, :width]
    x, y = x / width, y / height
    (x0, y0), (x1, y1) = LINE
    distance = np.abs(x - x0 - (x1 - x0) * (y - y0) / (y1 - y0))
    region = (x < REGION[0]) & (y < REGION[1])
    return region & (distance < TRAIL_REACH), region & (distance > AROUND_REACH)


def trail_problems(images):
    before, world, sky, after = images[:4]
    line, around = line_and_around(*before.shape[:2])
    if not line.any() or not around.any():
        return ["screenshots are too small to measure the trail"]
    problems = []
    for name, shot in (("after the world", world), ("with the sky", sky)):
        changed = outside(shot, before, after)
        on_line, elsewhere = float(changed[line].mean()), float(changed[around].mean())
        print(f"Drawn {name}: {on_line:.1%} changed where the trail must be, {elsewhere:.1%} around it")
        if on_line - elsewhere < MIN_LEAD:
            problems.append(f"no trail in its place on the shot drawn {name}")
    return problems


def log_problems(root, shaderpack):
    latest, client, server = ((root / name).read_text(errors="replace") if (root / name).exists() else ""
                              for name in ("latest.log", "client.log", "server.log"))
    pack = shaderpack not in ("none", "off")
    expected = [
        (latest, r"Sky hook seen: true"),
        # A pack that does not compile leaves the plain game on the shots.
        (latest, f"Shader pack in use: {str(pack).lower()}"),
        (latest, r"Airspace request received: 3 flight"),
        (latest, r"Airspace request received: 1 flight"),
        (server, r"Replayed 1 airspace request"),
        # The game was told to stop, and did. portablemc itself ends with 0 whatever the game does.
        (latest, r"Stopping!"),
        (client, r"Terminated: 0\b"),
    ]
    if shaderpack != "none":
        # The loader's list of mods, not a mention by some other mod.
        expected += [(latest, rf"(?m)^\s*- {mod} \d") for mod in ("iris", "sodium")]
    problems = [f"not in the log: {pattern}" for text, pattern in expected if not re.search(pattern, text)]
    # Counted before both shots drawn with the sky; a zero is an empty sky.
    if len(re.findall(r"Sky quads: [1-9]", latest)) != 2:
        problems.append("the sky was empty")
    shots = tuple(re.findall(r"Autoshot (\d-[\w-]+)", latest))
    if shots != SHOTS:
        problems.append(f"shots taken: {shots}")
    # A signal reaches portablemc as 0 too, but the JVM leaves a report.
    problems += [f"crash report: {path.name}" for path in sorted((root / "crashes").glob("*"))]
    return problems


def check(root, shaderpack, weather):
    problems = log_problems(root, shaderpack)
    # Named by the second they were taken in, with _1 and so on after the first of a second.
    paths = sorted((root / "shots").glob("*.png"), key=lambda path: path.stem)
    if len(paths) != len(SHOTS):
        problems.append(f"{len(paths)} screenshots instead of {len(SHOTS)}")
        return problems
    images = []
    for path in paths:
        try:
            shot = pixels(path)
        except (OSError, ValueError) as error:
            problems.append(f"cannot read screenshot {path.name}: {error}")
            return problems
        if images and shot.shape != images[0].shape:
            problems.append(f"screenshot size changed: {path.name}")
            return problems
        if not np.any(shot != shot[0, 0]):
            problems.append(f"blank screenshot: {path.name}")
            return problems
        images.append(shot)
    if weather == "clear":
        # In rain the convoy is above the clouds and the drops cross the region.
        problems += trail_problems(images)
    return problems


if __name__ == "__main__":
    found = check(Path(sys.argv[1]), sys.argv[2], sys.argv[3])
    for problem in found:
        print(f"::error::{problem}")
    sys.exit(1 if found else 0)
