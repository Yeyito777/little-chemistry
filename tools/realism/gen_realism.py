#!/usr/bin/env python3
"""Generates the realism data (REALISM.md): hand-tool recipes and tags, vanilla recipe overrides that need tools,
vanilla recipes moved behind not-yet-invented goals, the goal seeds, and the description/name lang entries.

Usage: tools/realism/gen_realism.py VANILLA_DATA_DIR
  VANILLA_DATA_DIR = data/ extracted from the 26.3 client/common jar (holds minecraft/recipe/*.json).
Rewrites only the files it owns (listed in src/main/resources/data/little_chemistry/realism/generated.txt).
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "src/main/resources")
DATA = os.path.join(RES, "data")
LANG = os.path.join(RES, "assets/little_chemistry/lang/en_us.json")
MANIFEST = os.path.join(DATA, "little_chemistry/realism/generated.txt")

LC = "little_chemistry"
KNIVES, SAWS, HAMMERS = f"#{LC}:tools/knives", f"#{LC}:tools/saws", f"#{LC}:tools/hammers"
SMITH, CHISELS, FILES = f"#{LC}:tools/smithing_hammers", f"#{LC}:tools/chisels", f"#{LC}:tools/files"
WRENCHES, DRILLS = f"#{LC}:tools/wrenches", f"#{LC}:tools/drills"

# --- hand tools -------------------------------------------------------------------------------------------------
TOOLS = {  # id: (name, roles, shapeless ingredients, description)
    "stone_blade": ("Stone Blade", ["knives", "saws"], [f"{LC}:loose_stone", f"{LC}:loose_stone"],
                    "A sharp flake knapped from one loose stone with another. Cuts like a knife and its notched "
                    "edge saws like a saw, but it dulls fast: flint makes far better tools."),
    "flint_knife": ("Flint Knife", ["knives"], ["minecraft:flint", "minecraft:stick"],
                    "A sharp flint flake lashed to a stick. Cuts, whittles and carves: wooden tools, bows, arrows "
                    "and anything with string or cloth need a knife in the grid."),
    "flint_saw": ("Flint Saw", ["saws"], ["minecraft:flint", "minecraft:flint", "minecraft:stick", KNIVES],
                  "Serrated flint blades set in a wooden back. Cuts a log into 4 planks (2 by hand) and is needed "
                  "for the crafting table, doors, fences, chests and other woodwork."),
    "wooden_mallet": ("Wooden Mallet", ["hammers"], ["#minecraft:logs", "minecraft:stick", KNIVES],
                      "A heavy log head on a stick. Knocks joints and pegs home: the crafting table, furnace and "
                      "stone tools need a hammer or mallet in the grid."),
    "iron_hammer": ("Iron Hammer", ["hammers", "smithing_hammers"],
                    ["minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:stick", HAMMERS],
                    "A forged iron hammer. Smiths metal: iron tools, armor, buckets, anvils, clocks and every other "
                    "iron piece need it in the grid. Also does a mallet's work."),
    "chisel": ("Chisel", ["chisels"], ["minecraft:iron_ingot", "minecraft:stick", HAMMERS],
               "A tempered iron chisel. Cuts stone and carves fine parts: stonecutters, grindstones and enchanting "
               "tables need one."),
    "file": ("File", ["files"], ["minecraft:iron_ingot", SMITH, CHISELS],
             "A hardened iron file. Trues up metal edges, teeth and gears: anvils, smithing tables, crossbows, "
             "clocks, compasses, hacksaws and wrenches need one."),
    "hacksaw": ("Hacksaw", ["saws"], ["minecraft:iron_ingot", "minecraft:stick", FILES, SMITH],
                "A fine-toothed blade in an iron frame. Cuts metal as well as wood, so it does a saw's work and "
                "lasts far longer than flint."),
    "wrench": ("Wrench", ["wrenches"], ["minecraft:iron_ingot", "minecraft:iron_ingot", SMITH, FILES],
               "An iron spanner for nuts and bolts. Bolts machines together: blast furnaces, minecarts, stonecutters "
               "and powered stations need one."),
    "hand_drill": ("Hand Drill", ["drills"], ["minecraft:iron_ingot", "minecraft:stick", "minecraft:string", FILES],
                   "A brace with an iron bit. Bores clean holes for axles, funnels and fittings: hoppers, lecterns "
                   "and grindstones need one."),
}

def goal_where(g):
    """'at a Rolling Mill', 'at an Arc Furnace', 'with a Glassblower's Pipe'."""
    article = "an" if g["name"][0].lower() in "aeiou" else "a"
    return f"{'with' if g['kind'] == 'item' else 'at'} {article} {g['name']}"


# --- vanilla recipes that now need tools (tools lie anywhere in the grid) ----------------------------------------
WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar",
         "crimson", "warped"]
TOOLED = {}
for w in WOODS:
    TOOLED[f"{w}_planks"] = [SAWS]
    TOOLED[f"{w}_door"] = [SAWS, HAMMERS]
    TOOLED[f"{w}_trapdoor"] = [SAWS]
    TOOLED[f"{w}_fence"] = [SAWS]
    TOOLED[f"{w}_fence_gate"] = [SAWS, HAMMERS]
    TOOLED[f"{w}_slab"] = [SAWS]
    TOOLED[f"{w}_stairs"] = [SAWS]
    TOOLED[f"{w}_sign"] = [KNIVES]
    if w not in ("crimson", "warped"):
        TOOLED[f"{w}_boat"] = [SAWS, HAMMERS]
for m in ["pickaxe", "axe", "shovel", "hoe", "sword", "spear"]:
    TOOLED[f"wooden_{m}"] = [KNIVES]
    TOOLED[f"stone_{m}"] = [HAMMERS]
    TOOLED[f"copper_{m}"] = [HAMMERS]
    TOOLED[f"golden_{m}"] = [HAMMERS]
    TOOLED[f"iron_{m}"] = [SMITH]
for a in ["helmet", "chestplate", "leggings", "boots"]:
    TOOLED[f"copper_{a}"] = [HAMMERS]
    TOOLED[f"golden_{a}"] = [HAMMERS]
    TOOLED[f"iron_{a}"] = [SMITH]
    TOOLED[f"diamond_{a}"] = [SMITH]
TOOLED.update({
    # wood and stone age
    "chest": [SAWS], "barrel": [SAWS], "ladder": [SAWS], "composter": [SAWS], "bowl": [KNIVES],
    "bow": [KNIVES], "arrow": [KNIVES], "fishing_rod": [KNIVES], "shield": [HAMMERS],
    "furnace": [HAMMERS], "smoker": [SAWS], "loom": [KNIVES, SAWS], "cartography_table": [KNIVES],
    "fletching_table": [KNIVES], "lectern": [SAWS, DRILLS],
    # iron age
    "smithing_table": [SMITH, FILES], "anvil": [SMITH, FILES], "grindstone": [CHISELS, DRILLS],
    "stonecutter": [CHISELS, WRENCHES], "enchanting_table": [CHISELS], "crossbow": [KNIVES, FILES],
    "bucket": [SMITH], "shears": [SMITH], "iron_door": [SMITH], "iron_trapdoor": [SMITH], "iron_bars": [SMITH],
    "cauldron": [SMITH], "hopper": [SMITH, DRILLS], "minecart": [SMITH, WRENCHES],
    "clock": [SMITH, FILES], "compass": [SMITH, FILES],
})

# Written from scratch rather than from vanilla's file.
CUSTOM = {
    "crafting_table": {
        "type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": ["#minecraft:logs", "#minecraft:logs", SAWS, HAMMERS],
        "result": {"id": "minecraft:crafting_table"}, "show_notification": False},
    "blast_furnace": {
        "type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": ["minecraft:furnace", "minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:iron_ingot",
                        "minecraft:bricks", "minecraft:bricks", "minecraft:bricks", WRENCHES, SMITH],
        "result": {"id": "minecraft:blast_furnace"}},
}

# --- vanilla items moved behind things nobody has invented yet: their goals -------------------------------------
GOALS = [
    {"id": "arc_furnace", "name": "Arc Furnace", "kind": "workstation", "station": "Powered Workbench",
     "description": "An electric furnace: an arc between carbon electrodes melts what no coal fire can, like "
                    "netherite alloy and steel.",
     "neededFor": ["minecraft:netherite_ingot"],
     "hint": "At the Arc Furnace: 4 netherite scrap + 4 gold ingots -> 1 netherite ingot (vanilla's ratio)."},
    {"id": "rolling_mill", "name": "Rolling Mill", "kind": "workstation", "station": "Powered Workbench",
     "description": "Powered steel rollers that press hot iron into rails, sheet and bar.",
     "neededFor": ["minecraft:rail", "minecraft:powered_rail", "minecraft:detector_rail", "minecraft:activator_rail"],
     "hint": "At the Rolling Mill, vanilla's rail ingredients: 6 iron ingots + 1 stick -> 16 rails; 6 gold ingots + "
             "stick + redstone -> 6 powered rails; detector/activator rails as vanilla."},
    {"id": "lapidary_wheel", "name": "Lapidary Wheel", "kind": "workstation", "station": "Crafting Table",
     "description": "A grinding wheel dressed with diamond grit that shapes and sets gemstones; hammers only "
                    "shatter diamond.",
     "neededFor": ["minecraft:diamond_pickaxe", "minecraft:diamond_axe", "minecraft:diamond_shovel",
                   "minecraft:diamond_hoe", "minecraft:diamond_sword", "minecraft:diamond_spear"],
     "hint": "At the Lapidary Wheel, vanilla's ingredients (diamonds + sticks) give the vanilla diamond tool."},
    {"id": "glassblowers_pipe", "name": "Glassblower's Pipe", "kind": "item", "station": "Crafting Table",
     "description": "A long iron blowpipe for gathering molten glass and blowing it into bottles and flasks.",
     "neededFor": ["minecraft:glass_bottle"],
     "hint": "3 glass + the pipe in the grid (kept, worn) -> 3 glass bottles."},
    {"id": "lens_grinder", "name": "Lens Grinder", "kind": "workstation", "station": "Crafting Table",
     "description": "A turning lap with abrasive that grinds crystal into true lenses.",
     "neededFor": ["minecraft:spyglass"],
     "hint": "At the Lens Grinder: 1 amethyst shard + 2 copper ingots -> 1 spyglass."},
]
GATED = {item.split(":")[1]: g for g in GOALS for item in g["neededFor"] if item.startswith("minecraft:")}

# --- descriptions (lang key description.little_chemistry.<ns>.<path>) --------------------------------------------
DESCRIPTIONS = {
    "minecraft:crafting_table": "A carpenter's workbench with its multitool box: saws, mallets, clamps, bolts and "
                                "wrenches. The 3x3 grid for real work; put the tools a recipe needs anywhere in the "
                                "grid and they wear a little each craft.",
    "minecraft:furnace": "A stone furnace built with a hammer. Smelts ores, cooks food and fires clay, sand and stone "
                         "with any fuel. Iron starts here.",
    "minecraft:smoker": "A furnace boxed in logs to hold the smoke. Cooks food twice as fast and nothing else.",
    "minecraft:blast_furnace": "A furnace lined with fire brick and bolted into an iron shell. Smelts ores and metal "
                               "gear twice as fast and nothing else.",
    "minecraft:anvil": "A forged block of iron. Repairs, renames and combines enchanted gear for experience. Cracks "
                       "with use.",
    "minecraft:chipped_anvil": "A forged block of iron, cracked from use. Repairs, renames and combines enchanted gear "
                               "for experience.",
    "minecraft:damaged_anvil": "A forged block of iron, badly cracked; it will break soon. Repairs, renames and "
                               "combines enchanted gear for experience.",
    "minecraft:smithing_table": "A smith's bench with hammers and files. Upgrades diamond gear to netherite and "
                                "applies armor trims from templates.",
    "minecraft:stonecutter": "A bolted iron blade on a stone base. Cuts one stone block into stairs, slabs, walls or "
                             "bricks with no waste.",
    "minecraft:grindstone": "A stone wheel on a wooden axle. Grinds enchantments off gear for a little experience and "
                            "repairs two of the same item into one.",
    "minecraft:loom": "A weaving frame. Puts dyes and patterns on banners.",
    "minecraft:cartography_table": "A mapmaker's desk. Copies, enlarges and locks maps.",
    "minecraft:fletching_table": "A fletcher's bench and a villager's workplace. Arrows themselves need a knife at any "
                                 "grid.",
    "minecraft:lectern": "A reading stand. Holds a book open for everyone; a comparator reads its page.",
    "minecraft:composter": "A slatted wooden bin. Turns plant scraps into bone meal.",
    "minecraft:barrel": "A coopered barrel. Stores 27 stacks and opens even with a block on top.",
    "minecraft:brewing_stand": "A blaze-heated stand for three bottles. Brews potions from water bottles, nether wart "
                               "and reagents.",
    "minecraft:enchanting_table": "A chiselled obsidian table with a diamond-set book. Spends experience and lapis to "
                                  "enchant gear; bookshelves around it raise the levels.",
    "minecraft:cauldron": "A big iron pot. Holds water, lava or powder snow; washes dye off leather and banners.",
    "minecraft:campfire": "Logs burning on coal. Cooks four foods slowly with no fuel and sends up smoke.",
    "minecraft:soul_campfire": "Logs burning on soul soil. Cooks four foods slowly with no fuel; its blue fire keeps "
                               "piglins away.",
    "minecraft:crafter": "A redstone-driven crafting grid. Crafts its recipe on each pulse; tools it uses come out "
                         "worn beside the result, ready for a hopper to feed back.",
}
for item, g in GATED.items():
    where = goal_where(g)
    DESCRIPTIONS[f"minecraft:{item}"] = f"No longer made by hand: it is made {where}."
for tool, (_, _, _, text) in TOOLS.items():
    DESCRIPTIONS[f"{LC}:{tool}"] = text
DESCRIPTIONS[f"{LC}:loose_stone"] = ("A fist-sized stone turned up now and then when digging grass, dirt or sand. "
                                     "Two knapped together make a stone blade.")


def vanilla(data_dir, name):
    with open(os.path.join(data_dir, "minecraft/recipe", name + ".json")) as f:
        return json.load(f)


def produces(recipe):
    """{item, count, inputs: [{item|tag, count}]} for a vanilla crafting recipe, at vanilla's ratio."""
    if recipe["type"] == "minecraft:crafting_shaped":
        cells = [recipe["key"][c] for row in recipe["pattern"] for c in row if c != " "]
    else:
        cells = list(recipe["ingredients"])
    counts = {}
    for cell in cells:
        if not isinstance(cell, str):
            sys.exit(f"unsupported ingredient {cell!r}")
        counts[cell] = counts.get(cell, 0) + 1
    inputs = [({"tag": key[1:]} if key.startswith("#") else {"item": key}) | {"count": n} for key, n in counts.items()]
    return {"item": recipe["result"]["id"], "count": recipe["result"].get("count", 1), "inputs": inputs}


def tooled(recipe, tools, name):
    if recipe["type"] == "minecraft:crafting_shaped":
        out = dict(recipe)
        out["type"] = f"{LC}:tooled_shaped"
        out["tools"] = tools
        filled = sum(1 for row in recipe["pattern"] for c in row if c != " ")
        width, height = max(len(r) for r in recipe["pattern"]), len(recipe["pattern"])
        size = 2 if width <= 2 and height <= 2 and filled + len(tools) <= 4 else 3
        if filled + len(tools) > size * size:
            sys.exit(f"{name}: pattern + tools do not fit a 3x3 grid")
        return out
    if recipe["type"] == "minecraft:crafting_shapeless":
        out = dict(recipe)
        out["ingredients"] = list(recipe["ingredients"]) + tools
        if len(out["ingredients"]) > 9:
            sys.exit(f"{name}: too many ingredients")
        return out
    sys.exit(f"{name}: unsupported vanilla type {recipe['type']}")


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    data_dir = sys.argv[1]
    files = {}

    def put(path, obj):
        files[path] = obj

    # tags
    roles = {}
    for tool, (_, tool_roles, _, _) in TOOLS.items():
        for role in tool_roles:
            roles.setdefault(role, []).append(f"{LC}:{tool}")
    put(f"{LC}/tags/item/hand_tools.json", {"values": [f"{LC}:{t}" for t in TOOLS]})
    for role in ["knives", "saws", "hammers", "smithing_hammers", "chisels", "files", "wrenches", "drills"]:
        put(f"{LC}/tags/item/tools/{role}.json", {"values": roles[role]})

    # hand tool recipes, flint from gravel, planks by hand
    for tool, (_, _, ingredients, _) in TOOLS.items():
        put(f"{LC}/recipe/realism/{tool}.json", {"type": "minecraft:crafting_shapeless", "category": "equipment",
                                                  "group": "hand_tools", "ingredients": ingredients,
                                                  "result": {"id": f"{LC}:{tool}"}})
    put(f"{LC}/recipe/realism/flint_from_gravel.json", {
        "type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": ["minecraft:gravel", "minecraft:gravel", "minecraft:gravel"],
        "result": {"id": "minecraft:flint"}})
    for w in WOODS:
        base = vanilla(data_dir, f"{w}_planks")
        put(f"{LC}/recipe/realism/{w}_planks_by_hand.json", {
            "type": "minecraft:crafting_shapeless", "category": "building", "group": "planks_by_hand",
            "ingredients": base["ingredients"], "result": {"id": f"minecraft:{w}_planks", "count": 2}})

    # vanilla overrides
    for name, tools in sorted(TOOLED.items()):
        put(f"minecraft/recipe/{name}.json", tooled(vanilla(data_dir, name), tools, name))
    for name, recipe in CUSTOM.items():
        put(f"minecraft/recipe/{name}.json", recipe)
    for name in sorted(GATED):
        g = GATED[name]
        where = goal_where(g)
        put(f"minecraft/recipe/{name}.json", {"type": f"{LC}:gated", "recipe": vanilla(data_dir, name),
                                              "where": where, "goal": g["id"]})

    goals = []
    for g in GOALS:
        goal = dict(g)
        goal["produces"] = [produces(vanilla(data_dir, item.split(":")[1])) for item in g["neededFor"]]
        goals.append(goal)
    put(f"{LC}/craft_goals/realism.json", {"goals": goals})

    # write, removing files a previous run owned but this one does not
    old = set()
    if os.path.exists(MANIFEST):
        with open(MANIFEST) as f:
            old = {line.strip() for line in f if line.strip()}
    for path in sorted(old - set(files)):
        full = os.path.join(DATA, path)
        if os.path.exists(full):
            os.remove(full)
    for path, obj in files.items():
        full = os.path.join(DATA, path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, "w") as f:
            json.dump(obj, f, indent=2, ensure_ascii=False)
            f.write("\n")
    os.makedirs(os.path.dirname(MANIFEST), exist_ok=True)
    with open(MANIFEST, "w") as f:
        f.write("\n".join(sorted(files)) + "\n")

    # lang: tool names + descriptions (other keys untouched)
    with open(LANG) as f:
        lang = json.load(f)
    # descriptions it writes are set; other lanes' description keys (e.g. the Tinker's Bench) are left alone
    for tool, (name, _, _, _) in TOOLS.items():
        lang[f"item.{LC}.{tool}"] = name
    lang[f"item.{LC}.loose_stone"] = "Loose Stone"
    for item, text in sorted(DESCRIPTIONS.items()):
        ns, path = item.split(":")
        lang[f"description.{LC}.{ns}.{path}"] = text
    with open(LANG, "w") as f:
        json.dump(lang, f, indent=2, ensure_ascii=False)
        f.write("\n")
    print(f"{len(files)} data files, {len(DESCRIPTIONS)} descriptions")


if __name__ == "__main__":
    main()
