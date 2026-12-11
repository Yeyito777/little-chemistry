#!/usr/bin/env python3
"""Paints the nine hand-tool item sprites (16x16, vanilla ramps) into
src/main/resources/assets/little_chemistry/textures/item/. Shapes are laid out in diagonal coordinates like vanilla
tools: a = x + y runs across the tool (low = its top-left, lit side), e = x - y runs along it (high = the tip, top
right). Usage: tools/realism/tool_sprites.py [OUT_DIR]"""
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "src/main/resources/assets/little_chemistry/textures/item")

# Ramps borrowed from vanilla sprites, dark -> light; index 0 is the outline.
RAMPS = {
    "wood": ["#281e0b", "#493615", "#684e1e", "#896727"],            # stick / tool handles
    "log": ["#382b18", "#4c3d26", "#5f4a2b", "#745a36", "#917142", "#af8f55"],  # oak log
    "flint": ["#0e0e0e", "#222020", "#2e2d2d", "#3d3c3c", "#565656", "#7f7f7f", "#a8a8a8"],
    "iron": ["#181818", "#444444", "#969696", "#c1c1c1", "#d8d8d8", "#ffffff"],
    "string": ["#7d7d7d", "#c4c4c4", "#dbdbdb", "#f7f7f7"],
    "stone": ["#3a3a3a", "#525252", "#616161", "#6e6d6d", "#888788", "#a6a6a6", "#b5b5b5"],  # cobblestone
}


class Sprite:
    def __init__(self):
        self.px = {}  # (x, y) -> (ramp, shade index)

    def paint(self, ramp, shade_of, test):
        for y in range(16):
            for x in range(16):
                a, e = x + y, x - y
                if test(a, e, x, y):
                    shade = shade_of(a, e, x, y)
                    if shade is not None:
                        self.px[(x, y)] = (ramp, max(0, min(len(RAMPS[ramp]) - 1, shade)))

    def clear(self, test):
        for key in [k for k in self.px if test(k[0] + k[1], k[0] - k[1], k[0], k[1])]:
            del self.px[key]

    def outline(self, ramps, lit=0):
        """Darkens silhouette pixels of the given materials: bottom/right edges to the outline shade, top/left
        edges (lit from the top left) to shade {@code lit}."""
        edge = {}
        for (x, y), (ramp, _) in self.px.items():
            if ramp not in ramps:
                continue
            if (x + 1, y) not in self.px or (x, y + 1) not in self.px:
                edge[(x, y)] = 0
            elif (x - 1, y) not in self.px or (x, y - 1) not in self.px:
                edge[(x, y)] = lit
        for key, shade in edge.items():
            ramp, _ = self.px[key]
            self.px[key] = (ramp, shade)

    def save(self, name):
        im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        for (x, y), (ramp, shade) in self.px.items():
            c = RAMPS[ramp][shade]
            im.putpixel((x, y), (int(c[1:3], 16), int(c[3:5], 16), int(c[5:7], 16), 255))
        im.save(os.path.join(OUT, name + ".png"))


def handle(s, e_lo, e_hi, ramp="wood"):
    """A stick-like handle along the main diagonal (a = 15..17), from e_lo to e_hi, ending in a dark butt."""
    shades = {15: 1, 16: 3, 17: 0}
    s.paint(ramp, lambda a, e, x, y: shades[a] if not (e == e_lo and a == 16) else 2,
            lambda a, e, x, y: 15 <= a <= 17 and e_lo <= e <= e_hi)
    s.paint(ramp, lambda a, e, x, y: 0, lambda a, e, x, y: a == 16 and e == e_lo - 1)


def lashing(s, e_lo, e_hi):
    s.paint("string", lambda a, e, x, y: 1 + (e % 2) + (1 if a == 15 else 0),
            lambda a, e, x, y: 14 <= a <= 18 and e_lo <= e <= e_hi)


def flint_knife():
    s = Sprite()
    handle(s, -11, -1)
    # leaf blade: widest in the middle, tip at e = 11
    s.paint("flint", lambda a, e, x, y: {14: 6, 15: 5, 16: 4, 17: 3, 18: 2}.get(a),
            lambda a, e, x, y: 1 <= e <= 11 and abs(a - 16) <= (2 if e < 9 else 1 if e < 11 else 0))
    s.outline({"flint"}, 3)
    s.paint("flint", lambda a, e, x, y: 6 if a == 15 else None, lambda a, e, x, y: 3 <= e <= 8 and a == 15)
    lashing(s, -1, 1)
    return s


def flint_saw():
    s = Sprite()
    handle(s, -11, -3)
    # wooden back on the lit side, flint blade below it, teeth on the far edge
    s.paint("wood", lambda a, e, x, y: 0 if a == 12 else 2,
            lambda a, e, x, y: -3 <= e <= 12 and 12 <= a <= 14)
    s.paint("flint", lambda a, e, x, y: {15: 5, 16: 4, 17: 3, 18: 2}[a],
            lambda a, e, x, y: -1 <= e <= 12 and 15 <= a <= 18)
    s.paint("flint", lambda a, e, x, y: 1, lambda a, e, x, y: -1 <= e <= 12 and a == 19 and e % 3 != 0)
    s.paint("flint", lambda a, e, x, y: 0, lambda a, e, x, y: -1 <= e <= 12 and a == 20 and e % 3 == 1)
    s.clear(lambda a, e, x, y: e == 12 and a > 16)
    s.paint("wood", lambda a, e, x, y: 3 if a == 13 else 1, lambda a, e, x, y: -2 <= e <= 11 and a == 13)
    return s


def wooden_mallet():
    s = Sprite()
    handle(s, -11, 4)
    # log head across the handle's top end, bark sides and a pale end-grain face toward the viewer
    s.paint("log", lambda a, e, x, y: 4 if a <= 9 else 3 if a <= 11 else 2 if a <= 14 else 1,
            lambda a, e, x, y: 5 <= e <= 9 and 10 <= a <= 23)
    s.outline({"log"}, 1)
    s.paint("log", lambda a, e, x, y: 5 if (a + e) % 4 else 4, lambda a, e, x, y: e == 9 and 11 <= a <= 22)
    return s


def iron_hammer():
    s = Sprite()
    handle(s, -11, 5)
    # iron head across the top: striking face on the left (low a), tapered peen on the right
    s.paint("iron", lambda a, e, x, y: 4 if a <= 13 else 3 if a <= 17 else 2,
            lambda a, e, x, y: 5 <= e <= 9 and 10 <= a <= 23 and not (a >= 21 and e in (5, 9)))
    s.outline({"iron"}, 2)
    s.paint("iron", lambda a, e, x, y: 5, lambda a, e, x, y: e == 8 and a in (11, 12))
    return s


def chisel():
    s = Sprite()
    handle(s, -11, -2)
    s.paint("iron", lambda a, e, x, y: 1, lambda a, e, x, y: 14 <= a <= 18 and -1 <= e <= 0)  # ferrule
    s.paint("iron", lambda a, e, x, y: {15: 4, 16: 3, 17: 1}[a], lambda a, e, x, y: 15 <= a <= 17 and 1 <= e <= 10)
    s.paint("iron", lambda a, e, x, y: 5 if a == 15 else 2, lambda a, e, x, y: 15 <= a <= 17 and e == 11)  # edge
    s.paint("iron", lambda a, e, x, y: 0, lambda a, e, x, y: (a == 14 and 1 <= e <= 11) or (a == 18 and 1 <= e <= 11))
    return s


def file():
    s = Sprite()
    handle(s, -11, -4)
    s.paint("iron", lambda a, e, x, y: 1, lambda a, e, x, y: 14 <= a <= 18 and -3 <= e <= -2)
    # cut teeth: alternate shades along the blade
    s.paint("iron", lambda a, e, x, y: (3 if e % 2 else 2) + (1 if a == 15 else 0),
            lambda a, e, x, y: 15 <= a <= 17 and -1 <= e <= 12 and not (e == 12 and a != 16))
    s.paint("iron", lambda a, e, x, y: 0, lambda a, e, x, y: (a in (14, 18) and -1 <= e <= 11) or (e == 13 and a == 16))
    return s


def hacksaw():
    s = Sprite()
    # frame: back bar on the lit side, two arms down to the blade
    s.paint("iron", lambda a, e, x, y: 3 if a == 11 else 1,
            lambda a, e, x, y: 10 <= a <= 12 and -3 <= e <= 12)
    s.paint("iron", lambda a, e, x, y: 2, lambda a, e, x, y: 13 <= a <= 17 and (e in (-3, -2) or e in (11, 12)))
    # blade with teeth
    s.paint("iron", lambda a, e, x, y: 4 if a == 16 else 2, lambda a, e, x, y: 16 <= a <= 17 and -1 <= e <= 10)
    s.paint("iron", lambda a, e, x, y: 0, lambda a, e, x, y: a == 18 and -3 <= e <= 12 and e % 2 == 0)
    s.outline({"iron"}, 2)
    s.paint("iron", lambda a, e, x, y: 4, lambda a, e, x, y: a == 11 and 0 <= e <= 9)
    # pistol grip below the frame's near end
    s.paint("wood", lambda a, e, x, y: {12: 3, 13: 2, 14: 1, 15: 0}.get(a, 0),
            lambda a, e, x, y: 11 <= a <= 15 and -9 <= e <= -4)
    s.paint("wood", lambda a, e, x, y: 0, lambda a, e, x, y: (a == 11 and -9 <= e <= -4) or (e == -10 and 12 <= a <= 14))
    return s


def wrench():
    s = Sprite()
    s.paint("iron", lambda a, e, x, y: {15: 4, 16: 3, 17: 1}[a], lambda a, e, x, y: 15 <= a <= 17 and -11 <= e <= 4)
    # open jaw: a ring at the top end with a slot toward the tip
    cx, cy = 11.5, 3.5
    s.paint("iron", lambda a, e, x, y: 4 if x + y < 15 else 2,
            lambda a, e, x, y: 1.2 <= ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5 <= 4.3)
    s.clear(lambda a, e, x, y: e >= 8 and 15 <= a <= 17)
    s.outline({"iron"}, 2)
    s.paint("iron", lambda a, e, x, y: 0, lambda a, e, x, y: a == 16 and e == -12)
    return s


def hand_drill():
    s = Sprite()
    handle(s, -11, -6)
    # body: wooden barrel, iron gear wheel on the side, crank knob, bit to the tip
    s.paint("wood", lambda a, e, x, y: {14: 0, 15: 3, 16: 2, 17: 1, 18: 0}[a], lambda a, e, x, y: 14 <= a <= 18 and -5 <= e <= 0)
    cx, cy = 5.0, 6.0
    s.paint("iron", lambda a, e, x, y: 3 if x + y < 11 else 2 if x + y < 13 else 1,
            lambda a, e, x, y: ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5 <= 2.6)
    s.outline({"iron"}, 2)
    s.paint("iron", lambda a, e, x, y: 1, lambda a, e, x, y: (x, y) == (5, 6))
    s.paint("iron", lambda a, e, x, y: 2 if (e // 2) % 2 else 4, lambda a, e, x, y: 16 <= a <= 17 and 1 <= e <= 11)
    s.paint("iron", lambda a, e, x, y: 0, lambda a, e, x, y: (a == 15 and 1 <= e <= 11) or (a == 18 and 1 <= e <= 10)
            or (e == 12 and a == 16))
    s.paint("iron", lambda a, e, x, y: 1, lambda a, e, x, y: 14 <= a <= 18 and e == 1)
    return s


def loose_stone():
    """A lumpy fist-sized stone lying in the middle of the sheet, lit from the top left."""
    s = Sprite()
    cx, cy = 7.5, 8.5
    s.paint("stone", lambda a, e, x, y: 5 if x + y < 13 else 4 if x + y < 16 else 3 if x + y < 19 else 2,
            lambda a, e, x, y: ((x - cx) / 5.6) ** 2 + ((y - cy) / 4.4) ** 2 <= 1.0)
    s.outline({"stone"}, 5)
    for x, y, shade in ((5, 7, 6), (6, 6, 6), (9, 9, 3), (10, 8, 3), (4, 10, 3), (8, 11, 2), (11, 10, 2)):
        if (x, y) in s.px:
            s.px[(x, y)] = ("stone", shade)
    return s


def stone_blade():
    """A knapped flake held at its blunt back: leaf-shaped, tip to the top right, a notched far edge."""
    s = Sprite()
    width = lambda e: 1 if e < -8 else 2 if e < -5 else 3 if e < 5 else 2 if e < 8 else 1 if e < 10 else 0
    s.paint("stone", lambda a, e, x, y: {13: 6, 14: 5, 15: 5, 16: 4, 17: 4, 18: 3, 19: 2}.get(a, 2),
            lambda a, e, x, y: -11 <= e <= 11 and abs(a - 16) <= width(e))
    s.outline({"stone"}, 5)
    s.clear(lambda a, e, x, y: a == 19 and -4 <= e <= 4 and e % 3 == 0)  # notches along the far edge
    s.paint("stone", lambda a, e, x, y: 6, lambda a, e, x, y: a == 15 and -1 <= e <= 6 and e % 3 != 1)
    s.paint("stone", lambda a, e, x, y: 1, lambda a, e, x, y: 16 <= a <= 17 and -10 <= e <= -7)  # worn grip
    return s


SPRITES = {"loose_stone": loose_stone, "stone_blade": stone_blade, "flint_knife": flint_knife, "flint_saw": flint_saw, "wooden_mallet": wooden_mallet,
           "iron_hammer": iron_hammer, "chisel": chisel, "file": file, "hacksaw": hacksaw, "wrench": wrench,
           "hand_drill": hand_drill}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for name, draw in SPRITES.items():
        draw().save(name)
    print(f"{len(SPRITES)} sprites -> {OUT}")


def write_item_files():
    """Item definitions + handheld models (vanilla tools' pose) for every sprite."""
    import json
    assets = os.path.join(ROOT, "src/main/resources/assets/little_chemistry")
    for name in SPRITES:
        parent = "minecraft:item/generated" if name == "loose_stone" else "minecraft:item/handheld"
        for path, obj in ((f"models/item/{name}.json", {"parent": parent,
                                                         "textures": {"layer0": f"little_chemistry:item/{name}"}}),
                          (f"items/{name}.json", {"model": {"type": "minecraft:model",
                                                            "model": f"little_chemistry:item/{name}"}})):
            full = os.path.join(assets, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            with open(full, "w") as f:
                json.dump(obj, f, indent=2)
                f.write("\n")


if __name__ == "__main__" and len(sys.argv) == 1:
    write_item_files()
