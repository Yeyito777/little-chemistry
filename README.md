# Little Chemistry

Little Chemistry is an experimental Fabric mod about using AI to make everything craftable and smeltable in Minecraft.

The goal is simple: when a player tries to craft or furnace-smelt something whose recipe does not exist—or whose generated recipe has not yet been cached for the current server—the mod asks AI to invent a fitting result, including how many items the recipe produces, and makes it appear. Recipe snapshots resolve generated ingredients to their complete native gameplay properties, implemented callbacks, and the path of their full Java source in the job workspace, so the model reasons about the logical item, block, armor piece, or entity spawner instead of its shared carrier registry entry. Ingredients are described and cached by what they really are: custom names, lore, and book text never reach the model or a recipe's identity. Once generated, the server caches the recipe and its output count so everyone can reuse it without another AI request. Crafting tables and normal furnaces expose the same **Make Recipe** workflow; furnace recipes use Minecraft's native fuel, 200-tick cooking cycle, result stacking, and experience handling.

Version 5 lets an invention change the game itself. An invented item, block, armor piece, entity, or workstation can
carry a **live feature**: Java that hooks any Minecraft method in the running game (movement, physics, combat, mob
spawning, rendering, HUD, controls, rules) the moment the recipe is invented, with no restart, resource reload, or loading
screen. Generation runs on Opus 5.5 at high effort through the local Exocortex daemon.

The mod provides:

- A dedicated **Little Chemistry** creative-mode tab.
- Three utility items: the creation and deletion wands plus `little_chemistry:crafting_table_on_a_stick`.
- A blue/purple wand based on Minecraft's stick texture.
- Right-clicking the wand opens an in-game creation screen for naming a new item, block, armor piece, or entity.
- A red-orange **Wand of Deletion** opens a multi-select menu for removing generated definitions.
- A portable **Crafting Table on a Stick** opens a full 3×3 crafting grid with Little Chemistry's **Make Recipe** action.
- AI-defined generated blocks can become persistent **custom workstations** with their own slots, UI, process prompt,
  generated Java mechanics, and server-wide runtime recipe cache.
- Image-generated chemistry artwork for the mod and Prism instance branding.
- Server-owned dynamic items, blocks, armor, and entities, including synchronized generated textures, cuboid models, and animated vanilla entity-model profiles.
- Native vehicles: cars, boats, submarines, planes, and hovercraft whose handling, seats, and fuel are data, driven
  smoothly by the pilot's client, with V/B action keys for behavior-defined extras.
- A server-wide recipe book: every data-pack recipe is unlocked for every player, and invented Little Chemistry recipes appear for everyone with their exact runtime ingredients and outputs.
- A built-in JEI-style recipe viewer covering vanilla recipes, every generated item, and every AI crafting, smelting, and workstation recipe (see below).
- Live features: generated behavior may implement `LiveFeature` and hook any method of the running game (see below).
- A private in-game AI command answered by Opus 5.5 through Exocortex:

  ```mcfunction
  /littlechemistry llm "How do brewing stands work?"
  ```

Only the invoking player receives the answer. Requests offer the model no tools and use medium reasoning.

## Crafting Table on a Stick

Place one crafting table diagonally above one stick in any crafting grid to make a **Crafting Table on a Stick**. Use it to open a portable 3×3 crafting table without placing a block. Each individual stick keeps its own grid when closed, moved, stored, or reloaded. The portable grid supports vanilla recipes, cached Little Chemistry recipes, and the same **Make Recipe** action used to ask AI to invent a result for an otherwise invalid ingredient layout. While its request is running, that specific stick turns gray and reopens to the locked ingredients and the **Making Recipe…** state. It turns green when the invented output is ready to collect; taking the output clears the ready state.

## AI backend: Exocortex

Little Chemistry talks to the Exocortex daemon on the same machine as the server (single-player: the player's machine)
through its app API (`docs/app-api.md` in Exocortex): it connects to `$EXOCORTEX_SOCKET` or the socket `exocortexd
socket` prints. Exocortex supplies the model, accounts, usage-limit handling, and API-credit fallback; Little Chemistry
stores no keys. Every invention is a saved app conversation on `claude-opus-5-5` at `high` effort, filed in the Exocortex
sidebar under `apps/little-chemistry/` (muted), so every job can be read or continued like any conversation. The
conversation runs in the job's workspace directory with Claude Code's own `Bash`, `Read`, `Write`, `Edit`, `Glob`, and
`Grep` tools, plus six tools the game answers itself: `contract`, `class_source`, `read_texture`,
`read_entity_reference`, `preview`, and `verify`. `Read` shows PNG files as images: ingredient and vanilla textures are
written into the workspace as PNGs (with enlarged copies), the model may paint its own textures as PNGs, and `preview`
renders the content headlessly (icon, block from four angles, entity and worn armor from front/side/back/three-quarter)
into `preview/*.png` for it to look at before `verify`. A dropped connection or daemon restart is resumed through the
app session. Jobs also survive a server restart: each in-flight job (recipe, wand or command creation, repair) is
journaled in `<world>/little-chemistry/generation-jobs/`; a stop suspends it without aborting its turn, and the next start
reconnects with its session, relocks its tables, furnaces, and workstations, picks up the turn (also one that ended
while the server was down), and commits as usual, or starts it over on the same request when its conversation is gone. A copied or moved world never carries on the jobs of the world it came from (their records are set aside as `.foreign`), and job-workspace links are dropped before a dedicated server opens its world and relinked to the current world when a job resumes. The conversation's tools run in Exocortex's app sandbox: writes only inside the job workspace (`reference/`,
`existing/` and `request.json` stay read-only), no network, and `~/.ssh`-style secrets hidden, because prompts carry
player-chosen text such as renamed ingredients. Exocortex older than Dec 3 2026 ignores the sandbox;
`-Dlittlechemistry.generationSandbox=false` turns it off on a host that cannot run one (no `bwrap`).
A generation or repair job that runs longer than 30 minutes is aborted and its player told;
`-Dlittlechemistry.generationTimeLimitMinutes=N` changes the limit (0: none).

## Live features

Any generated `GeneratedBehaviorImpl` may also implement `com.yeyito.littlechemistry.behavior.LiveFeature`:

```java
public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.LiveFeature {
    public GeneratedBehaviorImpl() {}
    @Override public void enable(com.yeyito.littlechemistry.live.Live live) {
        live.hook("net.minecraft.world.entity.LivingEntity", "jumpFromGround").after(call -> {
            net.minecraft.world.entity.LivingEntity self = call.self();
            if (live.isWearing(self)) self.setDeltaMovement(self.getDeltaMovement().add(0, 0.4, 0));
        });
    }
}
```

`Live.hook(class, method[, descriptor])` attaches `before`, `after`, or `replace` handlers to the real method body.
Handlers read and replace arguments (`HookCall.arg`/`setArg`), skip the original body (`cancel(value)`), or change the
result (`setReturnValue`). The same `Live` adds server ticks, scheduled tasks, commands, persistent per-world data
(`little-chemistry/live-data/<name>.nbt`), client ticks, key presses, HUD drawing, and messages between a feature's client
and server halves (`little_chemistry:live_message`). Everything a feature registers is removed when its content is
deleted, replaced, or the world closes.

How it works: at startup the mod extracts a tiny agent JAR and attaches it to the game's own JVM through a short child
`java` process (Mojang's bundled Java 25 runtime includes `jdk.attach` and `java.instrument`, so no launcher flags are
needed; the JVM prints a one-line warning about the dynamically loaded agent). Hooking a method rewrites only that
method's body with standard HotSpot retransformation, which every JVM supports live; classes not loaded yet are patched
as they load. Methods no feature hooks any more get their original bytecode back. Minecraft 26.3 is unobfuscated, so
hook names are the Mojang names generated code reads in decompiled source.

A feature's `enable` runs once per game process: on the server or single-player host when the world loads or the content
is invented, and on each remote multiplayer client, which compiles the definition's behavior source it already receives.
A client compiles in parallel and keeps the compiled classes in `.little-chemistry/client-behaviors/` (keyed by source,
loaded mods and versions, and Java), so later joins load unchanged features from disk in well under a second; features
arriving together are patched into the game in one pass.
`verify` dry-runs `enable` and resolves every hook target before anything is attached. `/littlechemistry live` lists
live features and whether the hook agent is attached.

### Self-repair

Generated content repairs itself the moment it fails. Any exception in a live hook, tick, key, HUD, or message handler,
a failing `enable`, a content callback that throws, or behavior source that no longer compiles is caught (the game keeps
running), batched for 1.5 seconds into one report with its stack trace, and handed to the server; a remote multiplayer
client sends its report to the server (`little_chemistry:live_failure`). The server reopens the Exocortex conversation
that invented the content (recorded in `generation-workspace/.conversations.json`, recreating its job directory as a
repair workspace with the published source) and sends the error. Opus fixes `GeneratedBehaviorImpl.java` and calls
`verify`, which compiles it, dry-runs any live feature, and publishes the new behavior in place: same content id,
stacks, blocks, and entities, replaced on the server and every client without a reload. Players with operator rights
see "is repairing it…" and "the fix is live". If the original conversation is gone, a new one does the repair. One repair
runs per content at a time. When a fix is followed by another failure, the same conversation hears that its fix did not
hold and keeps going as long as the error changes; it stops only after three fixes in a row leave the same error (up
to ten repairs per content per hour). A fix that held for 30 minutes counts as working. A remote client that cannot
compile a feature the server already verified only logs it and tells its player; that is never sent for repair.
Failures are triaged before any agent runs: a report whose compiler could not see Little Chemistry or Minecraft classes
at all is a broken install on that machine, so its player is told and nothing is repaired. Client reports carry the hash
of the behavior source they ran, and reports from a version that has since been replaced are dropped. The repair agent
may end with `not_a_source_bug` (the content stays as it is, and that failure is not repaired again for an hour), and
its `verify` refuses a fix that drops a callback or live feature the published content had. Until it is fixed, a
feature failing 40 times in 10 seconds is switched off.

`/littlechemistry live restore <name>` (or `all`) republishes behavior from `<world>/little-chemistry/restore/<name>.java`
through the same checks and in-place publish as a repair, live on the server and every client; the server log records
each result.

Runtime compilation reads copies of the mod JARs taken at startup (`.little-chemistry/compile-jars/<pid>/`), so
replacing a JAR in `mods/` while the game runs cannot hide the mod's own classes from the compiler.
`/littlechemistry live check` recompiles every generated behavior with the current runtime and reports failures.

## Vanilla workstations

Beyond crafting tables and furnaces, **Make Recipe** works in the brewing stand, anvil, smithing table, grindstone, loom,
cartography table, stonecutter, enchanting table, blast furnace, and smoker. Any item can be placed in their input slots by
hand (shift-click keeps vanilla's routing), and the button appears beside the screen whenever vanilla has no result for the
current inputs. Vanilla recipes always win. Inputs are never locked: closing the menu returns them as vanilla does while the
AI keeps working, and the invented result appears whenever the same inputs are present again.

- **Brewing stand:** each bottle slot is its own recipe with the reagent; invented recipes use normal blaze fuel and brewing
  time and transform the base, one result each.
- **Anvil:** the input with the optional addition; one experience level. Anvils only rename name tags: the server
  refuses any other new name, so a renamed item can never pose as a different ingredient. Repairs, enchantment combining,
  and clearing an existing custom name work as usual.
- **Enchanting table:** the item with any catalyst. A known recipe turns the button into **Enchant**, which spends one
  catalyst and one level and replaces the item.
- **Blast furnace and smoker:** their own recipes, separate from the furnace's, at 100 ticks.

Taking a result spends one of each input and leaves crafting remainders such as buckets. Recipes live in
`little-chemistry/station-recipes.json`; like every invented recipe they are server-wide, shown in the recipe viewer, and
removed when their result or a generated ingredient is deleted.

## Custom workstations

Whenever the content AI creates a block, it must explicitly classify the block as ordinary or as a workstation. Recipe
results use the distinct `workstation` result kind, and verification rejects either a workstation classification without a
`DynamicWorkstationSpec` or an ordinary-block classification that secretly contains one. A workstation remains a normal
runtime Little Chemistry block, but its definition additionally owns a persistent process
description, a declarative output policy for every recipe invented inside it, a closed schema for process-specific
recipe data, named inventory slots, and a complete declarative screen layout. The AI controls slot roles and positions,
title and player-inventory placement, colors, labels, gauges, state channels, the **Make Recipe** control, and optional
custom buttons. One fixed client screen renders every validated layout; clients never compile Java received from a
server. A non-null workstation spec makes the item tooltip show only the aqua **AI Workstation** marker; internal process
descriptions and output policies remain in machine/AI data rather than cluttering the player tooltip. Generated code does not imitate the marker manually.

The workstation's generated `GeneratedBehaviorImpl` supplies the mechanics. Its pure recipe callback captures exact
named slots and decides required counts plus consume, retain, or damage semantics. Its server-tick callback
can implement instant assembly, timed pressure or heat, fuel, redstone gates, environmental checks, probabilistic
stages, custom particles, and arbitrary Minecraft-side effects. Optional generated capabilities control player slots,
sided automation, and custom buttons. Generated behavior objects are shared definition singletons, so placement-local
values live in the engine's bounded persistent state and synchronized UI channels rather than Java fields.

For an uncached valid input capture, the screen offers **Make Recipe** and locks only the captured slots while the AI
works. Output selection uses the workstation's declarative output policy and recipe-data schema, then the ordinary content
compiler creates the resulting item, block, armor, or entity spawner with native properties, textures, particles, and Java behavior.
The exact recipe is cached server-wide by workstation identity, process ID, normalized item components, required counts,
uses, and an optional bounded discriminator, so every placement can reuse it. Descriptive AI context is not part of that
identity; generated behavior must put every output-affecting machine mode or environmental value in the discriminator.
Normal completion uses an atomic engine
transaction that revalidates inputs, verifies output capacity, applies ingredient uses, and inserts the result without
partial consumption.

Placed workstation inventories, process state, and UI state are saved in the block entity and survive menu closure,
chunk unload, and server restart. Workstations support vanilla hoppers and Fabric item-transfer automation through the
same generated slot rules. In-flight AI locks are deliberately not persisted, so an interrupted server unlocks the
items on restart. Cached workstation recipes are stored beside the existing AI crafting and smelting recipes and are
removed when their workstation, result, or a dynamic ingredient is deleted.

## Recipe viewer

Little Chemistry includes a built-in recipe viewer in the style of Just Enough Items; no other mod is needed.

- **Ingredient list.** Every inventory and container screen (player inventory, creative inventory, crafting tables,
  the Crafting Table on a Stick, furnaces, chests, and generated workstations) shows a paged grid of every item to its
  right, including every generated item, block, armor piece, and entity spawner. The search box at the bottom matches
  names; `@mod` filters by mod (`@little` shows only Little Chemistry content), `#text` searches tooltips and generated
  descriptions, `-word` excludes, and `|` separates alternatives. Right-click the box to clear it; scroll or use the
  arrows to page.
- **Recipes and uses.** Hover any stack in the list, any container slot (chests, anvils, brewing stands, furnaces,
  generated workstations), a recipe-book entry, or a stack in the recipe screen and press **R** to see how it is made
  or **U** to see what it is used in. Clicking works the same way: left click shows recipes and right click shows uses,
  for list items, recipe inputs and outputs, and the crafting-station icons beside the panel; on a category tab, left
  click selects it and right click lists everything its station makes. Plain clicks on real container slots keep their
  normal inventory behaviour. **Backspace** goes back, **Escape** returns to the container, and **Ctrl+I** hides the
  list. Every key can be rebound under *Little Chemistry Recipes* in Controls.
- **Exact variants.** Lookups follow the components that make a distinct item: potion, stored and applied
  enchantments, dye colour, firework rocket and star, banner patterns, pot sherds, suspicious-stew effects, and goat
  horn. **R** on a red leather cap shows the dye recipe that makes it, **R** on a Lingering Potion of Healing shows its
  brews, and the plain item keeps only its own recipes. A variant no recipe makes exactly falls back to the recipes for
  its plain item.
- **Recipe screen.** Each category is a tab: Crafting, AI Crafting, Smelting, AI Smelting, Blasting, Smoking, Campfire
  Cooking, Stonecutting, Smithing, Brewing, Anvil, Grindstone, Fuel, and one tab per generated or AI-enabled station,
  with its crafting stations listed beside the panel. Crafting recipes use the 3×3 grid; cooking recipes show time and
  experience; brewing shows the reagent above the bottle with the brewing fuel; anvil recipes show the enchantment
  cost; tag ingredients cycle through their alternatives, and corresponding alternatives move together (a dye and the
  colour it gives). Workstation recipes are drawn in the workstation's own slot layout and colours with required
  counts, kept (green corner) or damaged (orange corner) ingredients, and slot descriptions. Generated content also
  gets an Information tab with its rarity, kind, description, and the recipes or workstations that invented it.
- **Special recipes.** Recipes Minecraft only computes in code (armour and wolf-armour dyeing, tipped arrows, firework
  rockets, stars and fades, banner copying, shield decoration, decorated pots, book cloning, map extending, and item
  repair) are shown from samples the server runs through the recipes' own matching and crafting, so every result is
  the real one. Fuel lists every furnace fuel with its burn time and the brewing-stand fuel with its number of brews.
- **Cheat mode.** Creative players and operators get a small toggle beside the search box. While it is on, the list
  turns red, left click gives a full stack and right click gives one item; **R** and **U** still show recipes. The
  server checks permission on every request and only gives real items and existing generated content.

Since 1.21.2 clients no longer receive the server's recipes, so the server sends a viewer snapshot
(`little_chemistry:recipe_viewer_v1`): every recipe display from the RecipeManager, the data-driven brewing recipes,
anvil and grindstone recipes computed by the vanilla menus, the sampled special recipes, every native and generated
fuel, and every invented recipe, with distinct stacks written once and the whole body deflated (about 72 KB for the
26.3 recipe set). It is sent on join, after `/reload`, and again whenever an invented recipe is saved or generated
content changes. Single-player uses the same path through the integrated server.

## Recipe transfer

Opened from a station screen (crafting table or the 2x2 grid, furnaces, brewing stand, smithing, anvil, grindstone,
stonecutter, loom, and generated workstations), each recipe that fits the open station gets a **+** button. Clicking moves
one craft's ingredients from the inventory into the station's inputs in the recipe's layout, returning whatever was there
first; shift-click moves as many crafts as fit. The button is red, with the missing slots marked, when ingredients are
short. The server resolves the recipe from its own snapshot and moves the items (`little_chemistry:recipe_transfer`),
committing only a complete plan; invented recipes transfer like vanilla ones.

## Chemistry Tree

A pause-menu button (and an unbound key in the recipe viewer's controls category) opens the tree of everything invented
in the world, built client-side from the synced recipe snapshot. Columns are depths: 0 is made only from vanilla
things, otherwise one more than the deepest invented ingredient of its shallowest recipe. Drag pans, the wheel zooms,
hovering lights a node's ingredients and products, left click opens its recipes and right click its uses.

## Space

The sky changes with altitude from the build limit up: blue deepens to black, clouds fall away, stars show by day, and
a planet built from the world's own biomes (sampled once on the server, cached in `little-chemistry/planet-map.bin`)
replaces the terrain below. At y = 1,000,000 in the overworld the server grants **Reach Space**, the end goal of a
playthrough; the first time, the HUD hides and credits roll over the planet with the world's inventions and their
discoverers (`inventions.json`) to an original track (`tools/space_music.py`). Esc skips; `/littlechemistry space credits`
replays it. Above y = 320 air drag fades and the server's movement checks allow fast vertical flight.

## HUD info

Durability shows on every damageable item without advanced tooltips. Food tooltips show the hunger and saturation an
item restores; while holding food the hunger, saturation, and health it would restore flash on the bars, and the hunger
bar always shows current saturation and exhaustion (synced by `little_chemistry:food_stats`).

## Inventory tweaks

Mouse Tweaks-style handling in every container screen except the creative inventory. Each tweak is a run of ordinary
container clicks, so it behaves like doing the clicks by hand and works on any server:

- Right-drag holding a stack: one item into each slot the cursor enters.
- Left-drag holding a stack, onto a stack of the same item: gathers every matching stack the cursor passes onto the
  cursor (with shift held, moves them to the other inventory instead). Dragging over empty slots first keeps vanilla's
  even split.
- Shift + left-drag with an empty cursor: shift-clicks every slot the cursor enters.
- Mouse wheel over a stack: down moves one item to the other inventory (a matching stack first, then a free slot), up
  pulls one matching item from it. In the player inventory screen the other inventory is the hotbar or main inventory.

A tweak stands down when an installed client mod already does it, so a drag never clicks each slot twice: Mouse Tweaks
and Item Scroller take over the drags and the wheel, Mouse Wheelie the wheel.

A sort button sits at the top-right of each storage section (chests, barrels, shulker boxes, portable storage, and the
player's main inventory; the hotbar keeps its layout). It merges equal stacks and orders them by item. Sorting runs on
the server (`little_chemistry:sort_inventory`), so the button only appears on servers with this version.

## Dynamic server content

Server administrators can create content while the server is running:

```mcfunction
/littlechemistry item create cobalt dust
/littlechemistry block create quantum stone
/littlechemistry armor head create stellar crown
/littlechemistry armor chest create cobalt cuirass
/littlechemistry armor leggings create mercury greaves
/littlechemistry armor boots create cloud boots
/littlechemistry entity create crystal golem
/littlechemistry entity spawn crystal_golem
```

Generation test suites can replay a recorded batch of crafting inventions through the ordinary physical-table workflow:

```mcfunction
/littlechemistry test 1
```

Suite `1` contains the ten-recipe V4 manual run (phantom boat, wildflower crown, door barricade, both custom crossbows, lapis crafting table, twin and magma furnaces, and gilded nautilus armor) plus a backpack regression grid with a chest in the center, string above it, and leather in the other seven surrounding slots. The command requires a player with creation permission and a clear eleven-block row four blocks ahead. It places and preloads all eleven shared crafting tables, then submits each unknown grid through the same ordinary `AiCraftingManager.requestRecipe` path as player crafts, with no test-only logging behavior. Recipes already known in the current world remain populated but are not regenerated; run the suite in a fresh test world for a full eleven-job replay. Additional suites are data files under `data/little_chemistry/generation_test/`. Suite `6` mixes grids that plainly make an existing item (a snow or clay block alone) with clearly inventive ones, suite `7` holds a fire-fed pick whose light follows its own state and fruit-tree saplings, and suite `8` holds tool-like grids whose material players would expect to vary, for recipe alternates. Suite `9` holds grids whose natural result opens a whole generated level (an endless office, a labyrinth, catacombs), scored for `levelgen`. Suite `12` holds realm-opening grids named for a mood, whose realms should carry an atmosphere, scored for `atmosphere`.

Capability discovery is benchmarked by `tools/discover/discover.py`: it sends short plain requests (`battery.json`, plus a held-out `holdout.json` never used for tuning) as real generations on a test server and scores which optional capabilities each result used. `discover.py suite 4` (and `5`) does the same for player-style crafting grids from generation test suites 4 and 5, where the model names the result itself; suite 5's plain controls (an ingot, a crate) count any optional capability bolted on. The model finds those capabilities through `CapabilityMap`: one line per optional contract in `reference/API.md` saying when it applies, pointers in each kind's contract, the `contract` tool naming the contracts the request's words and ingredient names point to, and `preview` pointing out what the result's own name and description name but its source lacks, plus a sound for a weapon, power, machine, or creature heard only through vanilla sounds and carried light for a hot or glowing item that lights nothing.

The Wand of Creation provides the same operation without typing a command: hold it, right-click, enter a name, choose **Item**, **Block**, **Armor**, or **Entity**, and press **Done**. For armor, the selected model infers the equipment slot from the name instead of asking for a separate slot. **Cancel** or Escape closes the screen without creating anything. Creation still uses the server's `little_chemistry:command.create` permission (administrator level by default), and the server validates that the requester is holding the wand.

Creation runs asynchronously as an Exocortex conversation on Opus 5.5 at high effort. Each world owns a real source tree at `little-chemistry/generation-workspace/`, organized into `blocks/`, `armors/`, `items/`, `entities/`, `particles/`, `sounds/`, `textures/`, `workstations/`, and `helpers/`. Concurrent requests work in isolated job branches, stage only their content-specific source directories after verification, and publish that immutable source snapshot only after the runtime definition commits on the server thread. Pending source is bound to the exact canonical definition digest and recovered after an interrupted commit; recipe/content pairs use a second journal that either recognizes the persisted recipe or rolls back orphan content at startup. Existing definitions are exported there as complete canonical JSON and untruncated behavior Java, so future generations can grep and read the world's actual mod history instead of querying a special inspection tool.

The model works with Claude Code's own `Bash`, `Read`, `Write`, `Edit`, `Glob`, and `Grep` tools in the job workspace, the game-answered `contract`, `class_source`, `read_texture`, `read_entity_reference`, and `preview` tools—plus one final `verify` build boundary. There are no content-property setter tools, no in-memory draft, no `choose_output` handoff, and no `submit` tool. The model-facing user turn is a natural content request rather than an instruction to open workspace metadata: fixed requests ask it to generate and code the named Minecraft item/block/armor/entity, while recipe requests present the complete recipe directly and ask it to infer the natural content kind. Recipe ingredients' textures are written into the workspace as PNG files (exact size plus an enlarged copy) that the prompt lists for the model to Read as inspiration rather than templates; `read_texture` does the same for any other installed texture. Wand requests provide a fixed factory path; recipe and workstation requests choose their output in a small source-controlled `result.json` and author the result in the same agent pass. Generated factories are ordinary multi-file Java implementing the tiny `GeneratedContentFactory` contract. They may directly use every public Minecraft, Fabric, and Little Chemistry class, existing world helpers, or the optional composable builder utilities. Textures, models, particles, workstation policies, and native properties are all constructed in that code. A texture is an indexed RRGGBBAA palette with hexadecimal rows (one key character per pixel up to 16 colours, two up to 256; at most 256×256), usually loaded from a workspace PNG with `DynamicTextureSpec.fromPng`; textures of 16 colours or fewer keep the original format byte for byte.

Every AI job is a saved Exocortex conversation (`apps/little-chemistry/` in the sidebar) holding the request, every tool call and result, and the final verification.

The workspace exposes a searchable runtime class index (`reference/classes/INDEX.txt`). The `class_source` tool writes `reference/classes/net/minecraft/.../SomeClass.java`, reconstructing the installed class-file family with embedded Vineflower, including method bodies; Little Chemistry and Fabric classes work the same way. A second indexed virtual tree (`reference/vanilla/TEXTURES.txt`) lists installed vanilla item, block, armor-equipment, and entity source textures; `read_texture` writes one as a PNG (its indexed palette/row text on request). It also indexes valid GUI-atlas sprite IDs for workstation empty-slot artwork. Final verification uses the runtime-aware in-process Eclipse compiler, compiles the separate self-contained `GeneratedBehaviorImpl`, executes the factory, and enforces request type/count, the world catalog's room for the new definition, workstation recipe-data schema and output capacity, callback applicability, model/texture hashes and budgets, texture visibility/contrast and armor UV coverage, projectile visual-state completeness, particle references, and all record-level gameplay requirements. Diagnostics go back to the same coding loop until the build passes. A job's time limit (30 minutes by default) counts only time the server was running; a server shutdown suspends active work, which resumes at the next start.

Generated entities use a fixed bootstrap-time carrier matrix for ground/flying movement and creature/monster semantics, so logical entity definitions remain compatible with registry freeze, networking, saves, and existing worlds. An entity definition supplies dimensions, health, speed, attack, armor, knockback resistance, follow range, passive/neutral/hostile targeting, sounds, experience, fire immunity, drops, and a 16×16 spawner icon. For its world appearance the AI can either author an original rigid model of up to 24 cuboids and 12 textures, or read a complete indexed vanilla entity UV sheet from the workspace artwork mirror, recolor or edit it, and reuse a compatible animated zombie, skeleton, enderman, cow, pig, spider, creeper, blaze, or cod model profile. Reused profiles retain Minecraft's articulated walk/look animation but do not inherit the reference mob's gameplay, equipment, emissive eyes, overlays, or other special render layers. Entity spawner items appear in the creative tab and can also be generated as recipe outputs; use one on a block to spawn its logical entity. Each instance persists its content ID and a bounded per-instance key/value state container. Generated Java can opt into spawn, server-tick, player-interaction, hurt, attack, and death callbacks. Additional model families and generated projectiles remain future carrier extensions.

Every generated definition receives a rarity from Common through Epic, Legendary, and Mythical that colors its name in item tooltips, chat announcements, and the deletion menu, plus a short AI-authored tooltip description. Generated blocks currently support material sound profiles, logical hardness (including instant breaking), preferred mining tools, correct-tool drop requirements, full-cube/slab/no-collision physical profiles, transparent star and cross meshes, upright torches, connecting fences with fence-height collision, and custom models composed from up to 256 cuboids (rotatable) with element-level collision. Model elements may reach one cell past the block (-16..32) with collision and culling to match, and multi-cell assemblies may face a fixed direction. Optional block rules set fire ignite/burn odds and lava ignition (workstations and storage stay fireproof unless opted in, and drop their contents when burnt), the faces a block attaches to (floor, wall, ceiling), the support it needs to stay, log-like axis or attached rotation, grass-like replaceability, and a minimum mining tier. Every generated block also has a declarative drop table with one primary drop, an optional distinct bonus, fixed or ranged counts, bounded chances, optional ore-like Fortune multiplication, an optional Silk Touch self-drop override, and optional Minecraft-style explosion decay. Drop targets may be the block itself, registered vanilla/mod items, or existing generated content; rules are validated and persisted with the world, evaluated without an AI request when the block breaks, and summarized in the block tooltip. Preset and custom cuboids automatically derive vanilla-style cropped UVs from their dimensions unless the model supplies an explicit 0–16 UV rectangle. Every direction can select a different named texture, and each of up to 64 textures may independently range from 1×1 through 256×256 within a 65,536-pixel per-model budget. Blocks also support constant redstone and comparator output, true light levels from 0–15, optional full-bright rendering, and up to four budgeted particle emitters. Every generated item, block, armor, or entity definition may additionally own up to four reusable AI-authored particles, each with one to four independently synchronized indexed animation frames, lifetime, linear size and RGBA transitions, gravity, friction, collision, emissive lighting, and spin. Block ambience can mix those custom visuals with the existing vanilla particle profiles, while generated server-side Java can emit custom particles during any supported callback through the stable, rate-budgeted `DynamicParticles` API and Minecraft's native particle packets. Generated content declared as an ordinary item supports stack size, rarity, foil, enchantability, optional reach, and optional food behavior with nutrition, saturation, consumption time, and always-edible control. Generated items can be consumed normally, returned unchanged, or returned with one durability damage when used as AI-recipe ingredients, enabling reusable catalysts, molds, cutters, and hammers. Content declared as a tool additionally requires a pickaxe/axe/shovel/hoe/sword category, vanilla-style breaking power and speed, attack damage and speed, durability, and per-block/per-attack durability costs. The model chooses a vanilla-derived handheld form: regular flat item, generic tool, reversed rod, bow, crossbow, mace/heavy weapon, or spear/lance. Regular, rod, mace, and spear choices affect first- and third-person positioning only; bow and crossbow deliberately select native projectile-weapon mechanics and animations. Generated armor requires a head/chest/leggings/boots slot and uses Minecraft's native equipping, dispenser, durability-on-hit, defense, toughness, knockback-resistance, rarity, foil, and enchantability mechanics. Its separately generated 64×32 equipment UV sheet drives a content-addressed runtime humanoid armor layer without a resource reload; Minecraft's separate baby-humanoid UV layout is derived by remapping the authored cuboid faces rather than stretching the icon. Canonical indexed textures are persisted alongside their content-addressed PNGs, so assets can be reconstructed without another AI request. Existing worlds with pre-upgrade armor and single-texture blocks remain loadable through legacy fallbacks, while newly generated content uses the expanded assets.

Any generated item, block, workstation, armor piece, entity, or vehicle may also carry render effects (`DynamicRenderFx`, contract `reference/contracts/renderfx.md`). Glow layers paint chosen pixels of any of its textures full-bright over the base wherever the texture is drawn (inventory, hand, ground, item frames, placed blocks, every entity model kind, worn armor, held models), with an intensity expression over time, day time, a per-copy seed, and up to eight synced states from the content's own state store, so they can pulse, glow only at night, or switch on from behavior. Animated textures play frame strips with per-frame timing and optional interpolation by uploading frames into the existing runtime textures each tick (no atlas, no resource reload), and can also flicker a glow layer alone. Beam styles declare lasers, forking arcs, sagging ropes, and ribbon trails (colour and width ramps, optional strip texture with scroll, wobble, segments, sag, duration, fade); server behavior starts them with `DynamicBeams.beam/trail` between points, blocks, or entity anchors that the client follows smoothly, players within 96 blocks see them including late arrivals, and trails can also run on their own while an item is swung, moving, worn, or thrown. `preview` draws `renderfx.png`, `renderfx-night.png`, and `beams.png`, and `verify` rejects glows or animations aimed at textures the content does not draw and beam ids the behavior starts without declaring.

Generated items may be ordinary materials, food, tools, or placeable decorations. Items with the bow or crossbow held type use native Minecraft drawing, charging, ammunition, firing, sound, enchantment, durability, and charged-projectile mechanics while retaining their generated identity, texture, tooltip, and optional behavior callbacks. New bows must include three distinct AI-authored pulling frames; new crossbows add distinct charged-arrow and charged-firework frames. The native use/charge/loaded predicates select these synchronized, content-addressed textures, while older world definitions without state artwork remain loadable with their original static texture. The content AI also decides whether each item is valid furnace fuel and, when it is, its exact burn duration in Minecraft ticks. Fuel behavior is stack-specific despite the shared carrier registry item, works through normal furnace slots and automation, persists with the world, and is summarized in the item tooltip as seconds and standard 200-tick smelts.

Any generated item may also carry an optional 3D held model: a rig in the same format as generated entities (bones, cubes, box UV, per-face UVs, mirror/inflate, animation channels over expressions, and `state.<name>` variables) on its own skin of up to 128×128. One custom item-model type, `little_chemistry:held`, wraps every carrier item's flat model and draws the rig in each display context, so it appears in both hands in first and third person for the local player, other players, mobs, and armor stands, on the ground, in item frames, on heads, and on shelves. Each view defaults to the vanilla display transform of the item's held type (generated, handheld tool, rod, bow, crossbow, mace, spear) with left hands mirrored, and the content may override any view's rotation, translation, and scale. The inventory keeps the flat 16×16 icon unless the model opts into a 3D GUI view. Model coordinates are the icon's own pixels (the flat icon spans depth 7.5–8.5), so a model that follows its icon's silhouette grips naturally in every held type. Animations may read `time`, the holder's `speed`/`vertical_speed`, `on_ground`, `in_water`, `sneaking`, the swing (`attack`), `using`, `use_time`, bow/crossbow `pull`, crossbow `charged`, `day_time`, `in_hand`, and `first_person`; generated server behavior sets `state.<name>` values with `DynamicHeldState.set(stack, name, value)`, stored in the persistent, synchronized `little_chemistry:held_state` stack component, and changing only that component neither replays the equip animation nor resets block breaking. Selected bones can render full-bright. The rig is drawn through Minecraft's own model parts with the same plate extrusion and box shaping as generated entities and armor, under cutout or translucent render types (with enchantment glint for foil items), on runtime-registered textures without any resource reload; posed parts are cached per definition and static models skip animation work entirely. The AI reads the optional `held-model.md` contract; `preview` draws the model in first person, held from the front and side, on the ground, in an item frame, and in the inventory slot, plus a mid-use sheet when it animates (the model's own animation at the rest hand pose; vanilla's bow-draw, eating, and swing arm motion is not drawn), using the same transforms as the game; `verify` enforces 32 bones, 128 cubes, the rig's channel/state caps, a rest pose within −24..40 pixels, display ranges, the skin's hash and the shared model-texture budget. Catalog format 29 adds the held model; older worlds load unchanged.

Any generated content may also change the player who has it (a *player form*): an item held, held in the main hand, or being used, armor worn, or a grant that behavior Java makes with `DynamicPlayerForms.grant(player, content, ticks)` (potions, food, blocks, mobs). A form can pose the player's own body, layered on vanilla's animation (channels on head, body, arms, and legs that add or, for overridden parts, replace vanilla's rotation, with an optional blend expression) plus the first-person hands (each hand's arm and item moved through the hand; bare arms vanilla, both, or hidden); attach animated body add-ons (wings, tails, horns, backpacks, halos) as a rig whose top-level bones hang from the player's parts, on their own skin with optional full-bright bones; transform the player into a vanilla mob, an invented entity, or an inline rig, with that shape's hitbox, eye height, and camera; resize the player; grant elytra-free gliding or creative-style flight; and add attribute modifiers. Pose and add-on expressions read the entity rig sources plus `sprinting`, `swimming`, `flying`, `using`, `use_time`, `day_time`, `first_person`, `form_time`, and `state.<name>` values that behavior sets with `DynamicPlayerForms.setState`. Active forms are derived on both sides from synchronized equipment and a persistent, synchronized player attachment (`little_chemistry:player_forms`: grants with their end time and form states), so every watching client draws the same thing, forms survive relog, and grants end on death. Poses are applied after `PlayerModel.setupAnim`, so worn armor and add-ons follow them; transformed players are drawn by the shape's own renderer through a client-only puppet entity that copies the player's motion. Hitboxes change through `Avatar.getDefaultDimensions` and size through a transient `minecraft:scale` modifier. Admins can test forms with `/littlechemistry form grant|revoke|list`. The AI reads the optional `players.md` contract (with generated signatures); `preview` draws the posed player with add-ons from four sides at rest and mid-motion, the first-person hands, and the shape; `verify` checks parts, sources, anchors, limits, shape entity and attribute ids, and skin hashes. Catalog format 30 adds player forms; older worlds load unchanged.

Generated items may also be buckets of an AI-invented liquid (capability `fluid`, e.g. molten iron, swamp tar, liquid starlight). The bucket places a real fluid that spreads, falls, and settles like water or lava with the definition's own flow distance (drop-off), speed (tick delay), slope search, and whether two sources make a new one. Viscosity and density drive movement inside it (drag, swim speed, sinking or floating; a denser fluid floats bodies and lighter fluids layer over heavier ones), and it can glow, burn (lava-style ignition and fire spread), freeze, extinguish, deal damage, and drown. An empty bucket picks a source back up. Fluids render their own tinted, optionally animated still and flowing frames, and show their fog colour and distance plus a tinted overlay when the camera is inside. Declarative contact rules turn a fluid into a block where it meets water, lava, or another generated fluid (like lava making obsidian), and behavior Java can hook `fluidEntityInside`, `fluidContact`, and `fluidRandomTick`. The `preview` tool draws a small pool with a stream and falls plus the frames; `verify` validates the spec.

Any generated item, armor piece, block, or entity may also declare abilities, per-player meters, and HUD pieces (`DynamicAbilitySpec`, optional `abilities.md` contract). An ability has a name, an optional 16×16 icon, a cooldown, meter costs, and a trigger: its own key or, for plain items, right-click. The AI picks a default slot (Ability Slot 1-4 in the vanilla controls, Z, H, J, K); each player can rebind or unbind every ability separately to any key or mouse button with optional Shift/Ctrl/Alt in the **Ability Keys** screen (from Key Binds or the pause menu), which lists the world's abilities by invention, the ones available now first, with clash stripes (red when two abilities the player has right now share a key). Bindings are saved per server in `config/little-chemistry/ability-binds.json` and dropped when the content is deleted; the ability bar shows each ability's own key. A press fires exactly one available ability: the most specific binding (Shift+Z over Z), then main hand, offhand, worn, riding, carried, always, granted, then catalog order, and the first of those that is ready. Abilities are active while their content is held, worn, carried, or ridden (or granted by behavior code, e.g. by a food for a while); the client sends the pressed ability by name (6.1.0 clients' slot packets are still accepted; against a 6.1.0 server slot keys work as before and a rebound ability sends its default slot), and the server checks scope, cooldown, and costs, calls the behavior's `activateAbility`, and then charges the costs. Meters (mana, heat, charge...) have a range, a starting value, a regeneration or decay rate with an optional delay after spending, and optional reset on death; they are saved per player (`little_chemistry:abilities` attachment, kept across death and restarts as remaining time) and synced to the owner, and any behavior can read or change any content's meters, cooldowns, grants, held keys, and HUD values through `Abilities`. HUD pieces are bars, gauges, compasses (north, spawn, last death, a set point, or the nearest matching mob), radars, timers, text readouts with `{binding}` placeholders, and icons, bound to meters, cooldowns, values, timers, the stack's held state or durability, or player stats, and placed at screen anchors; a compact ability bar with cooldown sweeps sits right of the hotbar. Each player can rearrange all of it in the pause menu's **HUD Layout** editor (client-side, over the live game): drag to move (snapping to screen edges, centre lines, other elements, the hotbar, and an optional grid), drag a corner or scroll to scale, hide/show and reset each element, or reset all; a hovered or selected element shows its invention's icon and name. Layouts are saved per server in `config/little-chemistry/hud-layout.json`, keyed by content and the piece's place in its HUD list, anchored to the nearest screen edge or centre line so they survive window and GUI-scale changes, and dropped when the content is deleted; elements not shown right now keep their spot, and unplaced pieces stack at their AI anchor around placed ones. Pieces show while their content is present and can hide at rest. The client works out the visible pieces once per tick and a frame only draws; the server syncs only on change (regeneration every 5 ticks). `preview` writes `hud.png` (the HUD over a mock screen, full and drained); `verify` checks the spec, references to other content's meters, the behavior callback, scopes, keys, and icons. Catalog format 30 adds abilities; older worlds load unchanged, and deleting content drops its saved meter state.

Any generated content may also have its own screens, world displays, or (items) be a written book (`DynamicScreenSpec`, optional `screens.md` contract). A screen is declarative: panels, labels, buttons, sliders, toggles, text fields, item slots (the host block's storage), progress bars, AI-drawn images and animations, scrolling lists, tabs, and item icons, laid out in GUI pixels, opened by using the block, item, or entity or from any callback (`Screens.open...`, e.g. from an ability). Widgets bind to values (`state:` saved on the host block, entity, stack, or player; workstation `channel:`s; meters, HUD values, player and world stats); the server resolves them and syncs only changes to viewers, sliders, toggles, and text fields write their binding on the server with no code, and buttons, list rows, and open/close reach the behavior's `screenAction` (`ScreenBehavior`). Workstation screens take the same widgets (`DynamicWorkstationUi.withWidgets`). Displays put live text (templates over the same bindings) or pixel-art images up to 128x128 (optionally animated) on or above placed blocks and generated entities, billboarded, turning about y, or fixed like a sign or monitor, optionally full-bright; text layouts are cached by their resolved text, so a display redraws its lines only when a value changes. Books open the vanilla reader with up to 64 AI-written pages. `preview` writes `screens.png` (every screen and tab with sample values), `displays.png`, and `book.png`; `verify` checks layout, ids, bindings, channels, meters, slots, textures, use conflicts, and callbacks. Catalog format 30 carries screens; older worlds load unchanged.

Fluids reuse vanilla fluid meshing through a fixed pool of 64 pre-registered fluid carriers (each a source fluid, a flowing fluid, and a liquid block) and 128 reserved block-atlas sprites. Committing a fluid binds its definition to a free carrier; clients write its frames into that carrier's reserved sprites (every mip level), so a new fluid appears live with no resource reload or re-mesh, and animation costs one small texture write when a frame changes, like vanilla water. A world therefore holds at most 64 generated fluids at once. Deleting a fluid frees its carrier and removes its loaded blocks; blocks in unloaded chunks remove themselves when next ticked, and freed carriers are reused oldest-first (`little-chemistry/fluid-slots.txt`) to keep that window wide.

Any generated content may also invent status effects and potions (contract `effects.md`). An effect has a name, a beneficial/harmful/neutral category, a colour, its own 18x18 icon (or 9x9, drawn doubled) shown in the HUD and the inventory's effect list, the vanilla swirl or any particle, attribute modifiers on any registered attribute (scale, gravity, movement speed, attack damage, armor, ...) scaled by level like vanilla's, an optional heal/damage pulse, and optional instant form. Behavior Java can hook `effectTick`, `effectStarted`, `effectEnded`, `effectHurt` (damage taken while active), and `effectAttack` (damage dealt while active), and any content's code applies an effect with `DynamicEffects.apply(entity, id, ticks, amplifier)`; food lists it as `little_chemistry:<id>`, and `/effect give @s little_chemistry:<id>` works. A potion names its effects (invented or vanilla), an optional colour, and brewing-stand recipes (base potion + reagent, where the reagent may be a vanilla item or generated content); every invented potion also takes gunpowder (splash), dragon's breath (lingering), and makes tipped arrows by the vanilla recipe, with vanilla names, colours, and tooltips. `preview` draws each icon enlarged, at real size in the HUD square, and in the inventory row, plus each potion's bottles and arrow; `verify` checks icons, attributes, particle and effect references, recipe bases and reagents, duplicate ids, and recipes vanilla already owns.

Effects and potions bind to fixed pools of 128 pre-registered effect carriers (`little_chemistry:effect_<n>`) and 128 potion carriers (`little_chemistry:potion_<n>`), so they sync at join like any registry entry and new ones appear live; clients write each icon into its carrier's reserved GUI-atlas sprite. Saves keep carrier ids. Deleting the content ends its effects on loaded entities at once (running end callbacks); entities loaded later drop a deleted effect on their next tick, and freed carriers are reused oldest-first (`little-chemistry/effect-slots.txt`, `potion-slots.txt`). Catalog format 30 adds effects and potions; older worlds load unchanged.

Any generated content may also own up to 12 AI-authored sounds (360 s in total). A sound is a deterministic synthesis recipe in `sounds/<id>/<name>.json`: voices of sine, triangle, saw, square, pulse, additive harmonics, white/pink/brown noise, or crackle, with FM, vibrato, tremolo, ADSR or curve envelopes, state-variable filters, drive, pitch/gain/cutoff curves, seeded repeats with jitter, and a small note format for melodies and chords (`E5:0.5 G5:0.5 C4+E4+G4:2`), mixed through echo and reverb and peak-normalized. One-shots last up to 30 s and music up to 3 minutes; loops render seamlessly. Each client renders a recipe on one low-priority background thread (cached by recipe hash; sounds of 12 s or less are pre-rendered when the catalog changes) and plays it through Minecraft's own sound engine: content sounds resolve as `little_chemistry:dyn/<content>/<sound>` from the synchronized catalog and their PCM is handed to the buffer library, so positional attenuation, volume categories, subtitles, and the channel budget are vanilla's, with no resource files or reload. Roles let the engine use a content's sounds by itself: block place/break/step/hit and a running loop (optionally only while a generated block state holds), entity ambient/hurt/death/step and a loop, a vehicle engine whose pitch and volume follow its speed, item use and a held loop, fluid fill/empty/ambient, and `jukebox`, which lets the item go into a jukebox like a music disc and play its song there. Behavior Java plays any sound with `DynamicSounds.play` at a position or following an entity and keeps loops alive with `DynamicSounds.loop`/`stopLoop` (server loops reach players through a small tracked channel and fade out when they stop). `preview` writes each sound as a WAV plus a waveform/spectrogram PNG and a numeric report (loudness over time, spectrum, the pitches heard as note names, onsets, loop seam), and `verify` renders every recipe within its CPU budget and checks the sound ids behavior names. Catalog format 30 adds sounds; older worlds load unchanged.

Flat icons (items, armor icons, spawners, and every icon state) may be 16x16, 32x32, or 64x64; every size fills the same slot, hand, item frame, tooltip, and recipe-viewer box, so a 32x32 icon doubles the detail without changing the item's size, and one world mixes sizes freely (each icon is its own runtime texture). Items may also carry AI-painted painting variants and banner patterns (optional `art.md` contract). A painting is 1-4 blocks wide and tall at 16 or 32 pixels per block with a title and optional author; the item places it on a wall like a painting (the largest that fits), breaking it gives the item back, and placeable ones join vanilla's random pick for a plain painting. A banner pattern is a 20x40 (or 40x80) dye mask with an optional 12x22 (24x44) shield face; its item is the loom's pattern item for it, and its layers copy onto shields. Both are synced data registries, so 128 painting-variant carriers (`little_chemistry:art_<n>`) and 64 banner-pattern carriers (`little_chemistry:pattern_<n>`) ship as datapack entries: binding a painting swaps its carrier's registry value for the invention's size, title, and author (and its `#minecraft:placeable` membership) on the server and every client, and clients draw the front from the painting's own texture at its exact resolution; a pattern's mask is written into its carrier's reserved banner and shield atlas sprites (128x128, twice vanilla's), so vanilla's banner, shield, and loom renderers draw it. Nothing reloads. Deleting the content drops loaded paintings of it as plain paintings (later-loaded ones remove themselves) and frees the carriers oldest-first (`painting-slots.txt`, `pattern-slots.txt`); banner layers of a deleted pattern draw nothing until its slot is reused. `preview` writes each painting enlarged and hung on a wall, and each pattern dyed on five banner colour pairs and shields; `verify` rejects upscaled higher-resolution art, paintings without palette or contrast, and coloured, speckled, nearly empty, or full banner masks. Catalog format 30 adds art; older worlds load unchanged.

Generated items may also be the tome of an AI-invented enchantment (capability `enchantment`, e.g. Magnetism, Ender Arrows, Curse of Leaden Feet). The definition sets the name, max level, which items it applies to (vanilla item tags or items, which generated tools, bows, and armor answer too, or one generated item by name), which of those the enchanting table offers it for, weight, cost windows, anvil cost, active equipment slots, treasure-only, curse, incompatibilities, and whether it appears in the enchanting table, librarian trades, and random loot. Effects are vanilla enchantment effect components (attributes, damage, post-attack effects, projectile and block effects, and so on) plus optional behavior Java hooks `enchantmentTick`, `enchantmentAttack`, `enchantmentHurt`, `enchantmentBlockBroken`, and `enchantmentProjectileHit`. The tome holds the enchantment like an enchanted book: anvil it onto an item or a book, and books combine as usual. The `preview` tool draws the glinting tome, the tooltip lines, and which table levels roll which levels; `verify` validates the spec and its effects.

Enchantments are a synced data registry, so Little Chemistry ships 128 pre-registered enchantment carriers (`little_chemistry:generated_0`..`127`, inert until bound). Committing an enchantment binds its definition to a free carrier on the server and on every client: the carrier's value is swapped and its enchantment tags (`in_enchanting_table`, `tradeable`, `on_random_loot`, `curse`, ...) are rebound in place, so it joins the table pool, trades, and loot live with no reload. Deleting one restores the inert carrier, strips it from players, dropped items, mob equipment, and containers in loaded chunks, and hides it from tooltips anywhere else. Freed carriers are reused oldest-first (`little-chemistry/enchantment-slots.txt`) so a stack left in an unloaded chunk is unlikely to meet a new enchantment on its old carrier.

Generated blocks can join their neighbours (contract `connections.md`): a block declares which neighbours it connects to (the same block, a shared trait, a block tag or id, any solid face, or a transport port) and per-direction model parts (arms, up/down arms, a straight piece, caps, merged faces), so fences, walls, panes, rails, hedges, cables, and pipes all draw themselves from one rule set. Blocks can also move energy, fluids, and items (contract `transport.md`). Energy has one unit, charge: blocks declare a buffer and side ports, cables carry it, and generators, batteries, and consumers are ordinary blocks whose `transportTick` behavior reads and writes their buffer. Tanks hold any vanilla or generated fluid, fill and empty with buckets, and render their contents; fluid pipes and item pipes move between ports and any Fabric Transfer API storage (vanilla chests, hoppers, other mods), and conveyor belts carry real item entities into the inventory ahead. Each conduit network is built once, cached per level, and rebuilt only when a block in or next to it changes or the catalog changes; buffers and tanks save with their block entity. Deleting an invention drops its ports from every network and empties tanks of a deleted fluid. `/lctransport stats|inspect|place|bench` (administrators) report network counts and tick cost.

The Wand of Deletion lists every generated item, block, armor piece, and entity, preserves selections across pages, and supports deleting any selected set at once. Confirmation atomically updates the world catalog and connected clients, removes unreferenced server assets, clears matching stacks from online/open inventories, loaded entity equipment, and loaded item entities, removes matching generated blocks that are currently loaded, and discards matching loaded entity carriers. A generated drop target cannot be deleted while a retained block still references it; selecting the dependent blocks in the same deletion keeps the catalog valid.

Definitions are saved in the current world's `little-chemistry/dynamic-content.json`. Created entries appear in the **Little Chemistry** creative tab and are represented by virtual content IDs carried in synchronized item components, block entities, and carrier-entity tracked data. There is no fixed number of logical item, block, armor, or entity definitions.

Every definition retains a server-side `GeneratedBehaviorImpl` loaded in its own class loader. `DynamicBehavior` is an empty marker, while separate one-callback capability interfaces expose item, placed-block, workstation, and entity events with direct access to the relevant server-side Minecraft objects and the definition. Capability interfaces have no inherited implementations: the generated class opts into and implements only the callbacks it chooses. The broader factory and helper source remains in the per-world mod workspace for inspection and reuse, while the self-contained behavior source remains in the canonical catalog so it can be recompiled after restart. Compilation is transactional, a failed verification never enters the catalog, and a callback that throws fails only that call and is sent for repair (40 failures within 10 seconds switch the content's callbacks off until the fix lands). There is no sandbox: the model's tools run with the user's authority on the server machine, and AI-authored Java, including live hooks, runs with the game's authority. Little Chemistry is built for maximal capability on a trusted machine.

The server first synchronizes lightweight definitions, deflated for clients that accept the compressed catalog packet (older clients get the plain packet while the catalog fits its 8 MiB limit). Clients reconstruct every content-addressed texture directly from those canonical definitions when possible, verify each SHA-256 hash, decode them off-thread, and publish a catalog revision after all reconstructable GPU textures are registered. Inventory rendering withholds a newly synchronized item or block model until every texture it needs is ready, preventing Minecraft's GUI item atlas from permanently caching a transient missing texture. Network asset requests remain as a compatibility fallback, and received textures are decoded immediately while caching happens independently under `config/little-chemistry/cache/<server-id>/assets/`. This does not install a resource pack, stitch Minecraft's texture atlases, or trigger a global texture, particle, shader, sound, or language reload. One fixed generic particle carrier is registered at bootstrap; logical AI-authored particles remain world-owned runtime definitions rather than registry entries.

Minecraft's built-in item, block, and entity registries remain immutable after bootstrap. Little Chemistry registers only a small fixed set of carrier items, one carrier block, four movement/disposition carrier entity types, one generic particle type, 64 fluid carriers, and 128 enchantment carriers as engine infrastructure; arbitrary logical content is created in the server-owned virtual registry at runtime.

## Modifiers

Mobs and gear can carry modifiers: a coloured prefix on the name ("Vampiric Zombie", "Sharp Iron Sword"), tooltip
lines in green (buff), gold (quirk) or red (curse), and a coloured outline on modified mobs in sight. Mobs roll them
as they spawn, more often on harder difficulty, in harder regions, under a full moon, in the Nether, the End and
invented realms, and deep underground; spawners roll half as often, and spawn eggs, commands, breeding and bosses
never. Passive animals only get harmless quirks. Crafted gear sometimes comes out with a buff or quirk; chest loot,
fishing treasure and drops of modified mobs roll more often and may be cursed, but every curse on gear trades
something for something (Dull is weaker but quicker, Temporal is strong for a day and then gone).

Killing a modified mob sometimes drops an Essence of one of its modifiers. At a Tinker's Bench (smithing table,
iron, amethyst and lapis), use the bench with gear in one hand and an Essence in the other to work the modifier in
(3 levels), or with lapis to reroll the gear (2 lapis, 2 levels). The grindstone grinds modifiers off.

The starter set (30 modifiers) and every rate live in `data/little_chemistry/modifiers/starter.json` and
`rolls.json`; a server overrides either by putting its own copy in `config/little_chemistry/modifiers/`. Invented
content can add modifiers of its own (contract `modifiers.md`), and they roll like the starter set.

## Natural generation

A generated block or entity may also occur in the world on its own (`DynamicWorldgenSpec`, contract
`reference/contracts/worldgen.md`): ore veins, scattered patches, plants that grow through stages (random ticks and bone
meal; a sapling may grow into a structure), small palette-and-layers structures with loot, and natural mob spawning, each
with dimension and biome filters. Five fixed features in every biome (`little_chemistry:invented_*`) read a live index
rebuilt on every catalog change, so an invention appears in chunks generated after it is committed, with no data pack
reload; terrain generated before is untouched, and a deleted invention simply stops. Full-cube and cross blocks generate
as real chunk-meshed blocks from two pools of 48 pre-registered natural blocks (`natural_cube_<n>`, `natural_plant_<n>`)
whose atlas sprites the client rewrites at runtime, so thousands cost nothing per frame; when their invention is deleted
they turn back into the stone (or air) they replaced as their chunks load. Other shapes are placed as generated blocks; static ones bake into chunk meshes, so their patches may add up to 48 model elements (at most 12 blocks) per chunk, while blocks drawn or ticked every frame (rigs, glow layers, visible tanks, overhanging models, `blockTick` behaviors) stay at 3.
`/littlechemistry worldgen stats [reset]` prints what was placed and the microseconds each phase costs per chunk,
`worldgen where` lists recent structures, and `worldgen count <radius>` counts natural blocks in loaded chunks.

Inventions can also plug into progression (the optional `progression.md` contract): villager trades added to vanilla
professions at chosen levels or to the wandering trader (priced in emeralds or any items, generated ones included), one
invented profession whose job site is a generated block (one registered profession, `little_chemistry:invented`, whose
owner, name, and robe colors come from a synced villager attachment), extra entries in vanilla loot tables (chests, mob
drops, fishing, archaeology, bartering) with counts, chances, weights, and conditions, advancements with a toast, frame,
parent, and rewards, and a per-player quest log (key Y) with collect, craft, kill, use, place, visit, trade, and custom
objectives, rewards, and chains. Loot is added when a table rolls, advancements are swapped into the live tree and
resent, merchants reconcile their offers when opened, and quest progress lives in a saved, synced player attachment, so
all of it applies at once and a deleted invention's trades, loot, advancements, and quests go away with it. Behavior Java
drives quests and advancements through `Progression` (`startQuest`, `progress`, `completeQuest`, `award`, `openQuestLog`).
## Plain blocks

Generated blocks meant to be placed by the thousand (walls, tiles, carpet, ceiling panels, light fixtures) declare
`.withPlain(...)` (`DynamicPlainBlock`, contract `reference/contracts/plain-blocks.md`) and are placed as plain block
states with no block entity, chunk-meshed through the same baked path as other generated blocks. A pool of
`PlainBlocks.SLOTS` (1024; `-Dlittlechemistry.plainSlots=N`, server and client must match) pre-registered carriers
`little_chemistry:plain_<n>` (properties `variant` 0-7 and `facing`) is bound to definitions at runtime; each invention's slot is saved in the world's catalog (freed ones in
`plain-slots.txt` beside it), a regenerated invention keeps its slot, a deleted one frees it (reused oldest-first,
after never-used ones), and placed blocks of a deleted invention turn to air as their chunks load. Up to
8 named states per block each set light, full-bright look, collision (model, none, full), hardness or unbreakable,
sound, and cuboids; art per state is the model's `<texture>_<state>`. Light and hardness are written into the carrier's
cached block-state fields when it binds, so they cost what vanilla light and hardness cost. Emissive states may flicker
(flicker, buzz, dying, strobe, pulse; phase groups by position or region): the client rewrites a few atlas copies of the
texture each tick, so any number of placed lights flicker without re-meshing or relighting; real light changes come from
switching states (`PlainBlocks.set`), rate-limited to 128 light changes per level per tick
(`-Dlittlechemistry.plainLightChangesPerTick`). Level generators place them as `content:<name>[state=on,facing=east]`
or through `PlainBlocks.state(definition, Map)`, which is thread-safe and maps back with `PlainBlocks.placed(state)`.
`/littlechemistry plain stats|fill|level|toggle` print the pool and light queue, fill a box, build a test level of
rooms (floor, walls with doorways, ceiling with a light every 4 blocks), and switch states over a box.
The pool's measured cost (Dec 7, whale): registering 1024 carriers takes 50-100 ms and adds 32,768 block states
(125,403 in the game with them, still under 2^17, so chunk data keeps its 17-bit global palette; 4096 carriers would
cross to 18 bits), and about 12 MB of server heap (4096: about 40 MB). Every carrier state shares one wrapped model.
On a 256x256 test level (165k blocks: floor, walls, ceiling, 4096 lights) plain blocks fill as fast as vanilla blocks
(65k in 310-490 ms against 320-380 ms) and, with ticks frozen, draw as fast (0.84 ms mean frame against 1.08 ms for
the same level in vanilla blocks); 4096 flickering lights cost 31 atlas copies and about 10 texture rewrites a
tick, and 800 light switches drain at the budget with the server tick near 8.5 ms.
Not available to plain blocks: block entities' features (`blockTick`, persistent state, storage, workstation, transport,
rigs, glow layers, beams, particle emitters, assemblies, comparator output), attach placement rules, fence shape, and
waterlogging; break particles use the generic texture. Generation suite 11 (`generation_test/11.json`) covers them.

## Shared traits and redstone parts

Inventions from different generations work together through **traits**: a world-wide vocabulary of properties such as
`heat_source(level)`, `cold`, `fuel(burn ticks)`, `flammable`, `explosive(power)`, `conductive`, `magnetic`,
`metal(type)`, `gem`, `sharp`, `edible`, `organic`, `toxic`, `radioactive(level)`, `holy`, `cursed`, `magical(mana)`,
`luminous`, `liquid`, `heavy`, `insulating`, and `electric`. Any result declares its traits with the
`little_chemistry:traits` component (`builder.component(DynamicTraits.COMPONENT, DynamicTraitSet.of("magnetic")
.with("metal", "pyrite"))`), and its stacks, placed blocks, fluids, entities, and effects all answer them; native
properties imply some (fuel burn time, food, blades, light, hot or cold fluids), and vanilla things have defaults (lava
`heat_source 15`, iron `metal(iron)` + `magnetic`, wool `flammable`, coal `fuel 1600`). The AI may coin a new trait
(name, value type, description) when none fits; coined traits join the world's registry, which every generation reads
as `existing/TRAITS.md` with who has each trait. Behavior asks `DynamicTraits.has/value/text` of anything and can give
one stack, entity, or block a trait at runtime. The engine honors common traits: furnaces burn any stack with `fuel`,
`DynamicTraits.heatAt/coldAt` measure heat and cold felt at a spot, and `pullMagnetic` pulls magnetic items and
entities. Stack tooltips list an invention's traits (vanilla defaults with F3+H). `verify` rejects unknown traits,
wrong value types, trait names in behavior code that do not exist, and coins that look like an existing trait
(`magnetized` vs `magnetic`) unless declared `distinctFrom`; `preview` writes `traits.png` with a report of which
existing inventions already react to or share those traits.

Redstone parts for generated blocks (`com.yeyito.littlechemistry.redstone`): `Wireless` channels (senders transmit the
redstone they receive or a chosen power, receivers emit the channel's power; server-wide, any distance, saved in
`little-chemistry/redstone-parts.json`, unbound automatically when the block is gone), `Sensors` (entities, dropped
items, fluids, traits, light, weather, time, incoming redstone in an area), and `RedstoneParts` (logic, edges, T and SR
latches, observer-style change detection of any position, self-ending pulses, clocks, timers). The AI reads
`reference/contracts/traits.md`. `/littlechemistry traits [held|block|heat <r>|give <trait> [value]]` and
`/littlechemistry wireless` inspect them.

## Invented weather and sky

Any generated content may bring weather events and sky objects (`DynamicWeatherSpec`, contract
`reference/contracts/weather.md`): precipitation (tinted rain/snow columns or a custom strip texture, wind, falling and
ground particles), sky, fog, cloud, star, sun, moon and daylight tints with sky flashes, looping and random sounds, and
procedural sky objects drawn by one shader (moons, suns, banded or ringed planets, aurora curtains, comets, meteor
showers), either during an event or permanently. Events start naturally (chance per day, day/night window, vanilla
weather condition, dimension and biome filter), from `/littlechemistry weather start|zone|stop`, or from behavior code
(`DynamicWeather.start`, `startAt` for a local zone around a block, `startAround` for one that follows an entity); its
`WeatherTickBehavior`/`WeatherExposureBehavior` callbacks change the world (`randomSurface` picks exposed blocks near
players). The server owns running events, syncs them to every client, and keeps them in
`<world>/little-chemistry/weather.json`; deleting the content ends them. Sky and fog go through the camera's
environment attributes, so screen effects layer on top. `/littlechemistry weather stats` prints the server cost;
`-Dlittlechemistry.weatherStats=true` logs the client's per-frame and per-tick cost every 10 s.

## Invented dimensions

Any generated result may open a realm (`DynamicDimensionSpec`, contract `reference/contracts/dimension.md`): a new
dimension `little_chemistry:<result id>` with a terrain style from the vanilla noise presets (normal, amplified, floating
islands, caves, caverns, ocean, End-like void islands, flat, void), its own stone, deep rock, fluid, and sea level
(generated full-cube blocks and fluids allowed), 1-4 biomes with sky, fog, water, plant and cloud colours, ambient
particles, sounds and music, an open or enclosed sky with a fixed time or its own day length, ambient light, gravity,
spawning mobs (vanilla or generated), ore/patch features from the natural-generation engine, and optionally an
AI-designed portal (any frame block, any activation item, tint, particles, sound). A realm may also carry an arrival
rule, per-level rules, and links (below). Behaviors travel with `DynamicDimensions.travel/teleport/returnHome` and
`Realms.travel/travelLink`.

It goes live with no restart or reload. Each realm sits on a carrier: a dimension type `realm_N` with its own world
clock and day/moon timelines, and 4 placeholder biomes. The data pack ships 32 (`tools/realm_carriers.py`); past those
the server grows the pool at runtime, 16 at a time up to `DynamicDimensionSpec.SLOTS` (1024), by registering entries
into the frozen registries (`RealmCarrierPool`), and every client registers the same slots in the same order, so network
ids agree. Bound carriers sync their real values when a player joins (they are marked built-in, so the registry sync
sends their data), so any carrier takes any sky, light, and height. Clocks of grown carriers are saved in
`little-chemistry/realm-clocks.json` (vanilla's `world_clocks.dat` cannot hold keys a data pack does not declare), and
the biome palette's network width is fixed for the whole id space so it does not change as biomes are added.
Committing a realm binds a free carrier by swapping its dimension type and biome values in place on the server and, from
the synced catalog, on every client; the server then adds a `ServerLevel` for the realm between ticks. The level is
saved under `dimensions/little_chemistry/<id>/` and recreated from the catalog on start. Arrivals find safe ground or
build a small platform; portals build a return portal on the realm side and remember where each traveller came from
(`little-chemistry/realm-returns.json`, `realm-portals.json`). Deleting the result sends everyone inside home, saves and
unloads the level, removes its portals, and moves its region files to `little-chemistry/archived-realms/`.
`/littlechemistry dimension list|tp <realm>|home|stats|bench <realm> <chunks>` (operators); `bench` times new-chunk
generation in a realm against the overworld.

A realm may also carry an atmosphere (`DynamicAtmosphere`, contract `reference/contracts/atmosphere.md`, package
`ambience`): up to 8 looping sound-bed layers (synthesized or vanilla, spread over panning emitters, faded in and out by
conditions), up to 16 stingers (random intervals, chance, placement around/behind/above/below the player or at a nearby
block, conditions on light, height, being alone, moving or still, time in the realm, biome, nearby blocks, sky, day
time and per-player values; cooldowns, never-repeat, ducking, echoes), a look (nearer fog, hidden or recoloured sky, no
clouds, sky/block light scales, an ambient floor and crush, a clamp on the Brightness slider, tint, vignette, grain,
grade), music (replaced, quieter or silent), muted vanilla biome ambience, and entry/exit transitions (a fade from a
colour, a sound, a screen effect). It all runs on each client and is vanilla when absent. `Atmospheres.setValue`,
`stinger` and `transition` drive it from behaviors; `/littlechemistry atmosphere value <key> <v>|stinger <id>|transition
[id]` (operators) tests it on yourself. `preview` renders 40 s of the mix to `atmosphere.wav` with a stinger timeline and
draws the look. `-Dlittlechemistry.ambienceStats=true` logs the client mixer state and its cost every 10 s.

Standalone realms exist without an invention: host code and behaviors call `Realms.create(server, id, spec)` /
`Realms.delete(server, id)` (or `createAll`/`deleteAll` for many at once); they live in `little-chemistry/realms.json`,
reach clients in a `little_chemistry:realms` payload, and share the carrier pool. Deleting one with players inside sends
them back where they came from.

Links (`RealmLink`) join any two levels: exits are a portal frame, walking into a box, touching a solid surface, using a
block, falling below / rising above a y, a timer, or only code (`Realms.travelLink`); each is one-way or two-way, with
conditions (sneaking, held item consumed or not, scoreboard tag, chance, cooldown, mobs too through box exits, a host-registered check).
Arrivals (`DynamicRealmArrival`) are generator arrival points, safe ground, fixed, relative (scaled x/z), random in a
radius, the way back, or spawn, with a sound and an effect name passed to `RealmTravelEvents.ARRIVED`. A realm's own
links (`spec.links`, one end `self`) come and go with it; world links (`Realms.link`) are kept in
`little-chemistry/realm-links.json`. Rules (`DynamicRealmRules`, all optional) restrict breaking and placing (or allow
only listed blocks), set a game mode on entry (restored on leaving), choose the respawn target, fix the weather, forbid
beds and anchors, scale fall damage, stop hunger, and override any game rule (keep inventory, mob griefing, PvP,
natural regeneration ...) in that level only; `Realms.setRules` gives any level (also vanilla ones) rules, kept in
`little-chemistry/realm-rules.json`. `/littlechemistry realm create|bulk|import|export|delete|deleteall|rules|arrival|
link add|remove|list|go|use|list` builds realm graphs by hand (operators).

## Talking characters

A generated entity can be a character players talk to (`GeneratedContentBuilder.npc(DynamicNpcSpec...)`; the AI reads
`reference/contracts/npc.md`). The generating AI writes its persona (name, role, greeting and an optional welcome-back line for players it has met, personality, speaking style,
knowledge, goals, whether it hears a summary of the world's inventions) and what it may do: up to 8 trades, up to 8
free gifts capped per player and day, and following a player. Players right-click it with an empty hand (or press
**Talk**, N by default) to open a chat screen with the history, a typing indicator, and the offered trades with Trade
buttons; nearby players see its lines in chat and as a speech bubble. A model (Sonnet at low effort by default) plays the character through
Exocortex in a sandboxed conversation with no tools; its replies can only ask for the declared actions, and the server
checks each one (trade stock in the player's inventory, per-player limits, gift caps). Player text is cleaned and fenced
as untrusted. Each character keeps short private notes about each player between conversations
(`<world>/little-chemistry/npc-memory.json`); deleting the invention ends its conversations and forgets the notes.

`config/little-chemistry/npcs.json` (written with defaults on first start) sets the model (`claude-sonnet-5-5`, effort
`low`), reply and message length, turns per conversation, idle timeout, talk distance, per-player cooldown and hourly
limit, a global hourly limit, concurrent replies, open conversations, chat range, bubbles, memory size, and the world
summary size. `/lcnpc talk|say <text>|trade <id>|end` work without the screen; operators have `/lcnpc
stats|list|reload|forget <player>|forget all`.

Vanilla villagers and wandering traders talk too (Talk key or `/lcnpc talk`; right-click still trades), through the
same chat, model, limits, and memory (one memory per villager). Each has a stable persona from its name (a stable
generated one when it has no name tag), profession, level, and village type, and has heard of the world's
inventions that fit its trade. A villager can give the player a task: one or more collect, craft, kill, use, place,
visit, or trade goals naming vanilla ids or existing inventions, checked by the server (things that exist and can be
obtained, no protected or boss creatures, bounded counts) and paid with real items worth no more than the work and the
villager's level allow (emeralds count). The task goes into the quest log (Y) with its giver and is turned in by talking
to that villager again, which pays the reward and takes delivered items. `config/little-chemistry/villagers.json` turns
this on or off and sets open quests per player (3), quests per villager per player per day (2), and how many in-game
days an unfinished one lasts (7); a dead villager forgets its players and drops its open quests.

## Requirements

- Minecraft 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API 0.168.0+26.3
- Java 25 or newer with `jdk.attach` (Mojang's bundled runtime qualifies)
- Exocortex with the app API (v1), running on the server machine; macOS or Linux

## Build

```bash
./gradlew build
```

The production JAR is written to `build/libs/little-chemistry-5.2.2.jar`.

### Optional automatic Prism installation

Copy `local.properties.example` to `local.properties` and set `prism_mods_dir` to a Prism instance's `mods` directory. `local.properties` is intentionally ignored because it contains a machine-specific path. With that setting present, every successful `build` also installs the JAR into the configured instance.

You can alternatively supply the path for one build:

```bash
./gradlew build -Pprism_mods_dir=/path/to/PrismLauncher/instances/LittleChemistry/.minecraft/mods
```

## License

The project's original code and assets are available under the [MIT License](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the recolored Minecraft stick texture.
