#!/usr/bin/env python3
"""Paints the carpenter's workbench look of the vanilla crafting table and writes its block model.

The crafting table keeps its full-block footprint and collision; the model only sets the tool box back RECESS px
between four 2 px corner legs under a 4 px bench top, so the bench reads in 3D while the outline stays a full cube.
Every face picture is painted as the player sees that face (left to right, top to bottom); the model takes each
element's uv from where it sits on the face, so the legs, top edge and box line up across elements.

Writes:
  assets/little_chemistry/textures/block/workbench_{top,front,side}.png
  assets/minecraft/models/block/crafting_table.json   (override of the vanilla model; blockstate and item unchanged)
Usage: tools/realism/table_textures.py [RESOURCES_DIR]"""
import json
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "src/main/resources")
TEX = os.path.join(RES, "assets/little_chemistry/textures/block")
MODEL = os.path.join(RES, "assets/minecraft/models/block/crafting_table.json")

RECESS = 1   # px the tool box sits behind the legs and the bench top
TOP = 4      # bench top thickness, px
LEG = 2      # leg width, px

# Colours borrowed from vanilla's crafting table, oak planks and the iron item ramp.
PAL = {
    "K": "#19140c",  # post outline
    "D": "#382116",  # leg dark
    "L": "#4b2b18",  # leg
    "R": "#733920",  # bench top, dark
    "r": "#9e5932",  # bench top, mid
    "o": "#ae693c",  # bench top
    "b": "#bc9862",  # end grain / worn edge
    "d": "#553824",  # grid groove
    "1": "#c29d62",  # box boards, light
    "2": "#b8945f",
    "3": "#af8f55",
    "4": "#9f844d",
    "5": "#967441",
    "6": "#7e6237",  # board seam
    "7": "#67502c",
    "h": "#281e0b",  # tool handle, dark
    "H": "#493615",  # tool handle
    "j": "#684e1e",  # tool handle, lit
    "w": "#ffffff",  # iron ramp
    "i": "#d8d8d8",
    "s": "#b5b5b5",
    "g": "#969696",
    "G": "#444444",
}

class Face:
    """A 16x16 face picture painted in layers from the palette letters above."""

    def __init__(self, fill):
        self.px = [[fill] * 16 for _ in range(16)]

    def put(self, x, y, ch):
        if ch != ".":
            self.px[y][x] = ch

    def rows(self, x, y, rows):
        """Stamps a small picture; '.' keeps what is underneath."""
        for dy, row in enumerate(rows):
            for dx, ch in enumerate(row):
                self.put(x + dx, y + dy, ch)

    def rect(self, x0, y0, x1, y1, ch):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.put(x, y, ch)

    def lines(self):
        return ["".join(r) for r in self.px]


def bench_edge(f):
    """The bench top's 4 px edge: a thick board with a worn top arris and a dark underside."""
    f.rows(0, 0, ["obooooooooooboob",
                  "oorrroooooorrroo",
                  "ooooooorrrrooooo",
                  "RRRRRRRRRRRRRRRR"])


def legs(f):
    for lx in (0, 14):
        f.rect(lx, TOP, lx, 15, "R")
        f.rect(lx + 1, TOP, lx + 1, 15, "L")
    f.put(1, 9, "D"), f.put(15, 6, "D"), f.put(14, 12, "L"), f.put(0, 13, "L")


def boards(f, x0, x1, y0, y1):
    """Horizontal boards 4 px tall, a seam under each, a few grain dashes."""
    shades = ["2", "3", "1", "2"]
    for i, y in enumerate(range(y0, y1 + 1, 4)):
        f.rect(x0, y, x1, min(y + 2, y1), shades[i % 4])
        if y + 3 <= y1:
            f.rect(x0, y + 3, x1, y + 3, "6")
    for x, y in ((4, 5), (5, 5), (10, 9), (11, 9), (3, 13), (8, 13), (9, 13), (12, 6)):
        if x0 <= x <= x1 and y0 <= y <= y1:
            f.put(x, y, "4")


def top_face():
    f = Face("o")
    f.rect(0, 0, 15, 0, "R"), f.rect(0, 15, 15, 15, "R"), f.rect(0, 0, 0, 15, "R"), f.rect(15, 0, 15, 15, "R")
    for x, y in ((0, 0), (15, 0), (0, 15), (15, 15)):
        f.put(x, y, "b")
    for x, y in ((2, 1), (3, 1), (7, 2), (12, 1), (13, 1), (1, 6), (14, 9), (1, 11), (5, 14), (6, 14), (11, 13)):
        f.put(x, y, "r")
    for v in (3, 6, 9, 12):   # the 3x3 layout grid, scored like vanilla's
        f.rect(3, v, 12, v, "d"), f.rect(v, 3, v, 12, "d")
    for x, y in ((4, 4), (8, 7), (11, 10), (5, 11), (10, 5), (7, 4), (4, 8), (10, 8), (8, 10), (2, 4), (2, 5),
                 (13, 6), (13, 7), (2, 10), (9, 1), (10, 1), (5, 2), (4, 13), (9, 14), (10, 14), (13, 12), (6, 1)):
        f.put(x, y, "r")
    for x, y in ((5, 5), (11, 7), (7, 11), (2, 8), (13, 3)):
        f.put(x, y, "b")
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):   # bolt heads holding the top to the legs
        f.put(x, y, "s")
    return f.lines()


def front_face():
    f = Face("2")
    boards(f, LEG, 15 - LEG, TOP, 15)
    bench_edge(f), legs(f)
    f.rect(LEG, TOP, 15 - LEG, TOP, "7")          # shadowed rail the tools hang from
    # a hand saw along the upper board: tapered blade, teeth along its lower edge, open grip on the right
    f.rows(2, 5, ["...iiiiwjjjH",
                  "iiiiiiisj..H",
                  "GsGsGsGsjHHh"])
    # below it a C-clamp (dark iron frame, bright screw and T handle) and a combination wrench
    f.rows(2, 9, ["GGGG",
                  "G..G",
                  "G.s.",
                  "G.s.",
                  "GGsG",
                  ".iss"])
    f.rows(7, 10, ["is.....",
                   ".iiiiis",
                   "isgggg."])
    return f.lines()


def side_face():
    f = Face("2")
    bench_edge(f), legs(f)
    # upper: three small bins for bolts and nuts, each with a little pull; lower: the deep drawer for the saws
    f.rect(LEG, TOP, 15 - LEG, 8, "7")
    for x0 in (LEG, LEG + 4, LEG + 8):
        f.rect(x0 + 1, 5, x0 + 2, 7, "1")
        f.rect(x0 + 1, 7, x0 + 2, 7, "3")
        f.put(x0 + 3, 5, "2"), f.put(x0 + 3, 6, "3"), f.put(x0 + 3, 7, "4")
        f.put(x0 + 2, 6, "s")
    f.rect(LEG, 9, 15 - LEG, 15, "7")
    f.rect(LEG + 1, 10, 14 - LEG, 14, "3")
    f.rect(LEG + 1, 10, 14 - LEG, 10, "2")
    f.put(4, 12, "4"), f.put(10, 14, "4"), f.put(11, 11, "4")
    f.rows(6, 12, ["Gssg"])
    return f.lines()


TOP_ROWS = top_face()
FRONT_ROWS = front_face()
SIDE_ROWS = side_face()


def paint(rows, name):
    assert len(rows) == 16, name
    im = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        assert len(row) == 16, f"{name} row {y}: {len(row)}"
        for x, ch in enumerate(row):
            c = PAL[ch]
            im.putpixel((x, y), (int(c[1:3], 16), int(c[3:5], 16), int(c[5:7], 16), 255))
    im.save(os.path.join(TEX, name + ".png"))


# --- model --------------------------------------------------------------------------------------------------------
# Face picture coordinates: s runs left to right as the viewer sees the face, t top to bottom (t = 16 - y).
#   north: s = 16 - x   south: s = x   east: s = 16 - z   west: s = z   up: (x, z)   down: (x, 16 - z)
FACE_TEX = {"north": "#front", "west": "#front", "south": "#side", "east": "#side", "up": "#top", "down": "#bottom"}


def uv(face, frm, to):
    x0, y0, z0 = frm
    x1, y1, z1 = to
    t0, t1 = 16 - y1, 16 - y0
    if face == "north":
        return [16 - x1, t0, 16 - x0, t1]
    if face == "south":
        return [x0, t0, x1, t1]
    if face == "east":
        return [16 - z1, t0, 16 - z0, t1]
    if face == "west":
        return [z0, t0, z1, t1]
    if face == "up":
        return [x0, z0, x1, z1]
    return [x0, 16 - z1, x1, 16 - z0]


def on_boundary(face, frm, to):
    return {"north": frm[2] == 0, "south": to[2] == 16, "west": frm[0] == 0, "east": to[0] == 16,
            "up": to[1] == 16, "down": frm[1] == 0}[face]


def element(name, frm, to, faces, inner_uv=None):
    out = {}
    for face in faces:
        f = {"uv": uv(face, frm, to), "texture": FACE_TEX[face]}
        if inner_uv and face in inner_uv:
            f["uv"] = inner_uv[face]
        if on_boundary(face, frm, to):
            f["cullface"] = face
        out[face] = f
    return {"name": name, "from": list(frm), "to": list(to), "faces": out}


def model():
    h = 16 - TOP
    els = [element("bench top", (0, h, 0), (16, 16, 16), ["north", "south", "east", "west", "up", "down"]),
           element("tool box", (RECESS, 0, RECESS), (16 - RECESS, h, 16 - RECESS),
                   ["north", "south", "east", "west", "down"])]
    # A leg's two faces toward the box show the leg's own columns (0..LEG of the face picture, the same on both
    # textures), so they read as the same post, not as a strip of whatever is painted beside it.
    leg_uv = [0, TOP, LEG, 16]
    for lx in (0, 16 - LEG):
        for lz in (0, 16 - LEG):
            faces = ["north", "south", "east", "west", "down"]
            inner = {"east" if lx == 0 else "west": leg_uv, "south" if lz == 0 else "north": leg_uv}
            els.append(element("leg", (lx, 0, lz), (lx + LEG, h, lz + LEG), faces, inner))
    return {
        "parent": "minecraft:block/block",
        "textures": {
            "particle": "little_chemistry:block/workbench_front",
            "top": "little_chemistry:block/workbench_top",
            "front": "little_chemistry:block/workbench_front",
            "side": "little_chemistry:block/workbench_side",
            "bottom": "minecraft:block/oak_planks",
        },
        "elements": els,
    }


def main():
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(os.path.dirname(MODEL), exist_ok=True)
    paint(TOP_ROWS, "workbench_top")
    paint(FRONT_ROWS, "workbench_front")
    paint(SIDE_ROWS, "workbench_side")
    with open(MODEL, "w") as f:
        json.dump(model(), f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
