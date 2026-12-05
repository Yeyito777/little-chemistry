#!/usr/bin/env python3
"""Generates the natural-form block pools' resources: blockstates, models, blank sprites and worldgen data.

Every natural ore (natural_cube_N) and natural plant (natural_plant_N) slot reserves its own block-atlas sprites; the
client overwrites them with the bound invention's artwork at runtime (NaturalBlockTextures). The blanks decide the
chunk render layer when models bake: opaque cubes render solid, plants (with transparent pixels) render cutout.
Run from the repository root after changing SLOTS, STAGES or NaturalBase.
"""
import json
import os
import struct
import zlib

SLOTS = 48
STAGES = 8
BASES = ["stone", "deepslate", "tuff", "netherrack", "blackstone", "basalt", "end_stone", "dirt", "sand", "gravel", "air"]
DEEP = {"deepslate", "tuff"}
PHASES = {
    "underground_structures": "underground_structures",
    "surface_structures": "surface_structures",
    "ores": "ores",
    "underground_decoration": "underground_decoration",
    "vegetal_decoration": "vegetal_decoration",
}
ROOT = "src/main/resources"
ASSETS = f"{ROOT}/assets/little_chemistry"
DATA = f"{ROOT}/data/little_chemistry"


def write(path, value):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as out:
        if isinstance(value, str):
            out.write(value)
        else:
            json.dump(value, out, indent=2)
            out.write("\n")


def png(path, pixels):
    """16x16 RGBA PNG from a function (x, y) -> (r, g, b, a)."""
    raw = b"".join(b"\0" + b"".join(bytes(pixels(x, y)) for x in range(16)) for y in range(16))

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)

    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0))
    data += chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as out:
        out.write(data)


def cube_blank(x, y):
    return (128, 128, 128, 255)


def plant_blank(x, y):
    # Transparent with one opaque pixel: the sprite bakes as cutout, never translucent.
    return (128, 128, 128, 255) if (x, y) == (8, 15) else (0, 0, 0, 0)


def main():
    textures = f"{ASSETS}/textures/natural"
    for slot in range(SLOTS):
        for face in ("top", "side", "bottom", "deep"):
            png(f"{textures}/cube_{slot}_{face}.png", cube_blank)
        for stage in range(STAGES):
            png(f"{textures}/plant_{slot}_{stage}.png", plant_blank)

        model = f"little_chemistry:block/natural/cube_{slot}"
        write(f"{ASSETS}/models/block/natural/cube_{slot}.json", {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {
                "top": f"little_chemistry:natural/cube_{slot}_top",
                "side": f"little_chemistry:natural/cube_{slot}_side",
                "bottom": f"little_chemistry:natural/cube_{slot}_bottom",
                "particle": f"little_chemistry:natural/cube_{slot}_side",
            },
        })
        write(f"{ASSETS}/models/block/natural/cube_{slot}_deep.json", {
            "parent": "minecraft:block/cube_all",
            "textures": {"all": f"little_chemistry:natural/cube_{slot}_deep"},
        })
        write(f"{ASSETS}/blockstates/natural_cube_{slot}.json", {"variants": {
            f"base={base}": {"model": model + ("_deep" if base in DEEP else "")} for base in BASES}})

        for stage in range(STAGES):
            write(f"{ASSETS}/models/block/natural/plant_{slot}_{stage}.json", {
                "parent": "minecraft:block/cross",
                "textures": {"cross": f"little_chemistry:natural/plant_{slot}_{stage}"},
            })
        write(f"{ASSETS}/blockstates/natural_plant_{slot}.json", {"variants": {
            f"stage={stage}": {"model": f"little_chemistry:block/natural/plant_{slot}_{stage}"} for stage in range(STAGES)}})

    for name, phase in PHASES.items():
        write(f"{DATA}/worldgen/feature/invented_{name}.json", {"type": "little_chemistry:invented", "phase": phase})
        write(f"{DATA}/worldgen/placed_feature/invented_{name}.json",
              {"feature": f"little_chemistry:invented_{name}", "placement": []})


if __name__ == "__main__":
    main()
