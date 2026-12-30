#!/usr/bin/env python3
"""Checks what a fabric-remote run left behind: the logs, how the client ended, and the trails on the shots.

    check_fabric_remote.py <directory> <shaderpack> <weather>

The directory holds latest.log, client.log, server.log, shots/ and crashes/. The screenshot hook takes six shots:
the sky without trails, with trails drawn after the world, with trails drawn with the sky, without them again, and
the horizon with trails drawn in either way. The camera is still and the time of day is stopped for the first four, so
whatever leaves the range between the two shots without trails is a trail. A cloud on the move does not: its edge lies
between the two. On the horizon the smoking aircraft has come from straight ahead, so its smoke stands in the middle.
"""
from pathlib import Path
import re
import sys

import numpy as np
from PIL import Image

SHOTS = ("0-control-before", "1-with-world", "2-with-sky", "2-control-after", "3-horizon-with-sky",
         "3-horizon-with-world")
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
# Where the smoke stands on the horizon shots, as shares of the height: in rain it is lower, sent in below the cloud, and
# clear of the crosshair.
SMOKE_ROWS = {"clear": (0.2, 0.3), "rain": (0.53, 0.6)}
# How much darker than the sky on either side of it the smoke must be, and how much brighter none of it may be, in steps of
# brightness out of 255. Over more than a hundred shots black smoke came to 2 darker and up, the least behind rain, and to
# 1 brighter at the most; smoke that shone was 6 brighter and up. By night there is nothing darker than the sky.
MIN_SMOKE = 1.5
MAX_SHINE = 3
MIN_SKY = 50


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


def smoke_problems(images, weather):
    height, width = images[4].shape[:2]
    top, bottom = (int(share * height) for share in SMOKE_ROWS[weather])
    middle, near, far = (int(share * width) for share in (0.5, 0.012, 0.024))
    if top == bottom or not near:
        return ["screenshots are too small to measure the smoke"]
    problems = []
    for name, shot in (("with the sky", images[4]), ("after the world", images[5])):
        # The median, since a raindrop crosses a column only here and there.
        row = np.median(shot[top:bottom].mean(axis=2), axis=0)
        sides = np.concatenate((row[middle - far:middle - near], row[middle + near:middle + far]))
        smoke = row[middle - near // 2:middle + near // 2 + 1]
        sky = np.median(sides)
        # Against the brightest on either side, which may be the edge of a cloud.
        darker, shine = sky - smoke.min(), smoke.max() - sides.max()
        print(f"Smoke drawn {name}: {darker:.1f} darker, {shine:.1f} brighter, against a sky of {sky:.0f}")
        if sky >= MIN_SKY and (darker < MIN_SMOKE or shine > MAX_SHINE):
            problems.append(f"no black smoke on the horizon shot drawn {name}")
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
    # The CI installs each selected pack under its input name, not the upstream
    # archive name. Iris being active alone does not identify the pack on the shots.
    if pack and "Shader pack in use: true" in latest:
        wanted = f"{shaderpack}.zip"
        names = [name.strip() for name in re.findall(r"(?i)\bUsing shaderpack: ([^\r\n]+)", latest)]
        if not names:
            problems.append(f"shader pack name missing from log: {wanted}")
        elif any(name != wanted for name in names):
            unexpected = next(name for name in names if name != wanted)
            problems.append(f"shader pack in log: {unexpected}, expected {wanted}")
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
    if weather == "rain" or shaderpack in ("none", "off"):
        # On a clear day a pack's clouds stand in front of the smoke.
        problems += smoke_problems(images, weather)
    return problems


if __name__ == "__main__":
    found = check(Path(sys.argv[1]), sys.argv[2], sys.argv[3])
    for problem in found:
        print(f"::error::{problem}")
    sys.exit(1 if found else 0)
