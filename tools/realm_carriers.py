#!/usr/bin/env python3
"""Generates the realm (AI-invented dimension) carrier pool's resources.

Dimension types, biomes, world clocks and timelines are data-driven registries synced to clients when they join, so a
dimension invented while the server runs cannot add entries. Instead every world ships a fixed pool of carriers that
the mod rebinds at runtime (RealmCarriers): per slot a dimension type `little_chemistry:realm_N`, BIOMES placeholder
biomes `little_chemistry:realm_N_B`, its own clock `little_chemistry:realm_N` (paused for a fixed time, rate for day
length) and copies of the vanilla day and moon timelines driven by that clock.

Slots below SKY_SLOTS have skylight; the rest are enclosed (no skylight, a ceiling). Skylight decides a client's light
engine when its level is created, which can happen before the catalog arrives (a player logging in inside a realm), so
it is fixed per carrier. All carriers share one vertical range for the same reason.

Placeholder biomes declare every environment attribute a realm biome may set: a client builds its positional
attribute layers from the attributes biomes declare when a level is created, and reads values live afterwards.

Run from the repository root with the Minecraft 26.3 jar (for the vanilla timelines):
    python3 tools/realm_carriers.py ~/.gradle/caches/fabric-loom/26.3/minecraft-client.jar
"""
import json
import math
import os
import struct
import sys
import zipfile
import zlib

SLOTS = 32
SKY_SLOTS = 24
BIOMES = 4
MIN_Y = -64
HEIGHT = 384
ROOT = "src/main/resources"
ASSETS = f"{ROOT}/assets/little_chemistry"
DATA = f"{ROOT}/data/little_chemistry"
PORTAL_FRAMES = 16


def write(path, value):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as out:
        json.dump(value, out, indent=2, sort_keys=True)
        out.write("\n")


def dimension_type(slot):
    sky = slot < SKY_SLOTS
    never = {"can_set_spawn": "never", "can_sleep": "never", "error_message": {"translate": "block.minecraft.bed.no_sleep"}}
    return {
        "ambient_light": 0.0 if sky else 0.1,
        "attributes": {
            "minecraft:gameplay/bed_rule": never,
            "minecraft:gameplay/straw_bed_rule": never,
            "minecraft:gameplay/respawn_anchor_works": False,
            "minecraft:gameplay/can_start_raid": False,
            "minecraft:gameplay/nether_portal_spawns_piglin": False,
        },
        "coordinate_scale": 1.0,
        "default_clock": f"little_chemistry:realm_{slot}",
        "has_ceiling": not sky,
        "has_ender_dragon_fight": False,
        "has_skylight": sky,
        "height": HEIGHT,
        "infiniburn": "#minecraft:infiniburn_overworld",
        "logical_height": HEIGHT,
        "min_y": MIN_Y,
        "monster_spawn_block_light_limit": 0,
        "monster_spawn_light_level": {"type": "minecraft:uniform", "max_inclusive": 7, "min_inclusive": 0},
        "skybox": "overworld" if sky else "none",
        "timelines": [f"little_chemistry:realm_{slot}_day", f"little_chemistry:realm_{slot}_moon"],
    }


def placeholder_biome():
    return {
        "attributes": {
            "minecraft:visual/sky_color": "#78a7ff",
            "minecraft:visual/fog_color": "#c0d8ff",
            "minecraft:visual/water_fog_color": "#050533",
            "minecraft:visual/cloud_color": "#ccffffff",
            "minecraft:visual/cloud_height": 192.33,
            "minecraft:visual/sky_light_color": "#ffffff",
            "minecraft:visual/ambient_light_color": "#0a0a0a",
            "minecraft:visual/fog_start_distance": 0.0,
            "minecraft:visual/fog_end_distance": 1024.0,
            "minecraft:visual/ambient_particles": [],
            "minecraft:audio/ambient_sounds": {},
            "minecraft:gameplay/natural_mob_spawns": {"argument": {"spawn_costs": {}, "spawns_by_category": {}},
                                                      "modifier": "overlay"},
        },
        "carvers": [],
        "downfall": 0.0,
        "effects": {"water_color": "#3f76e4"},
        "features": [[] for _ in range(11)],
        "has_precipitation": False,
        "temperature": 0.8,
    }


def timelines(jar_path):
    with zipfile.ZipFile(jar_path) as jar:
        day = json.loads(jar.read("data/minecraft/timeline/day.json"))
        moon = json.loads(jar.read("data/minecraft/timeline/moon.json"))
    return day, moon


def png(width, height, rgba_rows):
    raw = b"".join(b"\x00" + bytes(row) for row in rgba_rows)

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def portal_texture():
    """An original grey swirl, PORTAL_FRAMES frames stacked vertically; the block tint gives each realm its colour."""
    rows = []
    for frame in range(PORTAL_FRAMES):
        phase = frame / PORTAL_FRAMES * math.tau
        for y in range(16):
            row = []
            for x in range(16):
                dx, dy = x - 7.5, y - 7.5
                radius = math.hypot(dx, dy)
                angle = math.atan2(dy, dx)
                swirl = 0.5 + 0.5 * math.sin(angle * 3 + radius * 0.9 - phase * 2)
                ripple = 0.5 + 0.5 * math.sin(radius * 1.3 - phase * 3)
                value = 0.45 + 0.4 * swirl * ripple + 0.15 * math.sin((x * 7 + y * 13 + frame * 5) % 11)
                grey = max(90, min(255, int(value * 255)))
                row += [grey, grey, grey, 180]
            rows.append(row)
    return png(16, 16 * PORTAL_FRAMES, rows)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    day, moon = timelines(os.path.expanduser(sys.argv[1]))
    for slot in range(SLOTS):
        write(f"{DATA}/dimension_type/realm_{slot}.json", dimension_type(slot))
        write(f"{DATA}/world_clock/realm_{slot}.json", {})
        for name, timeline in (("day", day), ("moon", moon)):
            copy = dict(timeline)
            copy["clock"] = f"little_chemistry:realm_{slot}"
            copy.pop("time_markers", None)
            write(f"{DATA}/timeline/realm_{slot}_{name}.json", copy)
        for biome in range(BIOMES):
            write(f"{DATA}/worldgen/biome/realm_{slot}_{biome}.json", placeholder_biome())
    write(f"{ASSETS}/blockstates/realm_portal.json", {"variants": {
        "axis=x": {"model": "little_chemistry:block/realm_portal_ns"},
        "axis=z": {"model": "little_chemistry:block/realm_portal_ew"},
    }})
    for name, faces, box in (("ns", ("north", "south"), ([0, 0, 6], [16, 16, 10])),
                             ("ew", ("east", "west"), ([6, 0, 0], [10, 16, 16]))):
        write(f"{ASSETS}/models/block/realm_portal_{name}.json", {
            "textures": {"particle": "little_chemistry:block/realm_portal", "portal": "little_chemistry:block/realm_portal"},
            "elements": [{"from": box[0], "to": box[1], "faces": {
                face: {"uv": [0, 0, 16, 16], "texture": "#portal", "tintindex": 0} for face in faces}}],
        })
    os.makedirs(f"{ASSETS}/textures/block", exist_ok=True)
    with open(f"{ASSETS}/textures/block/realm_portal.png", "wb") as out:
        out.write(portal_texture())
    write(f"{ASSETS}/textures/block/realm_portal.png.mcmeta", {"animation": {"frametime": 2, "interpolate": True}})


if __name__ == "__main__":
    main()
