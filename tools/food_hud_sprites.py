#!/usr/bin/env python3
"""Draws the gold saturation outlines for the food tooltip and HUD (four sprites: a quarter more outline each).

The outline traces the edge of the hunger bar's 9x9 shank so it sits exactly on vanilla's icon. Pixels are revealed
in order around the shank starting at the bone tip, so a partial outline reads as a partly spent icon.
"""
import math
import pathlib

from PIL import Image

# Silhouette of the hunger shank icon (9x9); '#' is inside.
SHANK = [
    "..##.....",
    ".####....",
    "######...",
    "#######..",
    ".######..",
    "..#####..",
    "...######",
    "......###",
    "......##.",
]
LIGHT = (255, 221, 77, 255)
DARK = (199, 142, 18, 255)
OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/little_chemistry/textures/gui/sprites/hud"


def inside(x, y):
    return 0 <= x < 9 and 0 <= y < 9 and SHANK[y][x] == "#"


def outline():
    edge = []
    for y in range(9):
        for x in range(9):
            if inside(x, y) and any(not inside(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                edge.append((x, y))
    cx = sum(x for x, _ in edge) / len(edge)
    cy = sum(y for _, y in edge) / len(edge)
    start = math.atan2(8 - cy, 7 - cx)  # the bone tip, bottom right
    # Counter-clockwise on screen (y grows downward): up the right side first, over the top, back down the left.
    return sorted(edge, key=lambda p: (start - math.atan2(p[1] - cy, p[0] - cx)) % (2 * math.pi))


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    edge = outline()
    for quarters in range(1, 5):
        image = Image.new("RGBA", (9, 9), (0, 0, 0, 0))
        for x, y in edge[:math.ceil(len(edge) * quarters / 4)]:
            # Lower and right edges in the darker gold, like vanilla's shaded pixel art.
            lit = not inside(x, y - 1) or not inside(x - 1, y)
            image.putpixel((x, y), LIGHT if lit else DARK)
        image.save(OUT / f"saturation_{quarters}.png")


if __name__ == "__main__":
    main()
