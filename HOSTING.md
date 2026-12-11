# Hosting the Little Chemistry runtime in another mod

The engine behind Little Chemistry is its own Fabric mod, `little_chemistry_runtime` (subproject `runtime/`). Any mod
can host it: the AI then invents content for that mod with its own prompts, contracts, Exocortex app and data folder,
and the content appears live with no restart. Little Chemistry is one host; several hosts can run in one game.

## Gradle

Publish the runtime from this repo (jar, sources jar and POM; Minecraft is not in the POM):

```
./gradlew :runtime:publishToMavenLocal      # com.yeyito:little-chemistry-runtime:<runtime_version>
```

In the host mod (Loom 1.19+, MC 26.3 is unobfuscated, so plain `implementation` works):

```groovy
repositories { mavenLocal() }

dependencies {
	implementation "com.yeyito:little-chemistry-runtime:1.1.0"   // pin the exact version
	include "com.yeyito:little-chemistry-runtime:1.1.0"          // nest it in your jar
}
```

`fabric.mod.json`:

```json
"depends": { "little_chemistry_runtime": ">=1.0.0 <2" },
"custom": { "fabric:mod_protocol_v1": { "version": "1", "require": "1" } }
```

The runtime needs Fabric API `>=0.168.0`. When several mods nest the runtime, Fabric loads one copy, the newest, so
within a major version the runtime only adds things. Never drop the runtime jar into `mods/` loose beside a
`little-chemistry-*.jar`: deploy scripts delete that glob.

## Register a host

Call `LcRuntime.register` from your `ModInitializer.onInitialize` (registries freeze afterwards). It initializes the
runtime first, so entrypoint order across mods does not matter. Client init is automatic (the runtime has its own
client entrypoint); `LcRuntimeClient.ensureInitialized()` is there if your client code runs earlier.

```java
RuntimeHost host = LcRuntime.register(HostSpec.builder("rtprobe")      // your namespace: content ids are rtprobe:<name>
		.displayName("Runtime Probe")                                  // chat prefix defaults to [Runtime Probe]
		.dataFolder("rtprobe-data")                                    // <world>/rtprobe-data, for your own files
		.capabilities(Capability.BLOCK, Capability.PLAIN_BLOCK)        // what the AI may make for you (default: all)
		.generation(GenerationProfile.builder()
				.systemPrompt("...")                                   // default: a neutral engine prompt
				.contract("specimens.md", "how specimens look", "# ...")  // extra docs under reference/contracts/
				.requestNote("Read reference/contracts/specimens.md first.")  // appended to every request
				.build())
		.exocortexApp("rtprobe")                                       // default: namespace with _ -> -
		.exocortex("rtprobe", "claude-opus-5-5", "high")               // or set app, model and effort together
		.commandRoot("rtprobe")                                        // engine admin commands under /rtprobe
		.build());
```

Registration refuses a namespace or Exocortex app that another host already uses, and a host contract whose file
name is an engine contract.

## What the AI can make

A job asks for one of `DynamicContentType.ITEM`, `BLOCK`, `ARMOR` (with a slot) or `ENTITY`. The `Capability` set
decides which result kinds and contract docs the model sees and which results `verify` accepts:

- results: `ITEM`, `BLOCK`, `STORAGE`, `PROJECTILE_WEAPON`, `FLUID`, `ENCHANTMENT`, `WORKSTATION`, `ARMOR`, `ENTITY`,
  `REUSE_EXISTING` (answer with existing content instead);
- add-ons that content can carry: `LIVE` (hook any game method), `SOUNDS`, `EFFECTS`, `PLAYERS`, `SCREENS`,
  `SCREEN_FX`, `RENDER_FX`, `CREATURES`, `NPC` (characters players talk to), `WORLDGEN`, `REALM` (a dimension),
  `AMBIENCE`, `LEVEL_GENERATOR` (a realm whose chunks come from generated Java), `WEATHER`, `PROGRESSION` (villager
  trades and professions, loot, advancements), `QUESTS` (quests and the quest log, on top of `PROGRESSION`), `TRAITS`,
  `TRANSPORT`, `PLAIN_BLOCK`, `CONNECTIONS`, `BLOCK_RIG`, `ART`, `CUBE` (checking models with the cube tool),
  `HELD_MODEL`, `PARTICLES`, `ABILITIES`, `MODIFIERS`.

A capability a host leaves out is absent for its jobs, not just refused: its contract, its mentions in other contracts
(`[[quests.md: ...]]` markers), its API index line, its signatures and its `preview` sheets are gone, and `verify`
refuses source or specs that use it. `NPC` and `QUESTS` also serve players in the running game; when no registered
host offers one, the runtime leaves it out entirely: no Talk key, NPC chat or `/lcnpc` for `NPC`; no quest log, its
key, or `/<root> progression quest` for `QUESTS`. Content made with one of them (before a host dropped it, or by a host
that is not installed in this game) keeps loading: a talking NPC is a silent creature, quests are ignored.
`LcRuntime.offers(capability)` tells whether some host offers it. `QUESTS` was split out of `PROGRESSION` in runtime
1.1.0: a host that lists `PROGRESSION` explicitly adds `QUESTS` to keep its quests.

A whole level is content too: for example a block or item whose definition carries a realm (`REALM`) built by a
generated `LevelGenerator` (`LEVEL_GENERATOR`), with its `AMBIENCE`.

### Model checks and repair

Every generated block model goes through `DynamicBlockModelRepair` on its way to a definition (verify, preview and
commit): faces that would flicker (coplanar, same facing, overlapping, different texels) are moved 0.1 px apart and
stretched uvs are re-cropped at 16 texture pixels per block when the crop keeps at least half of the old uv window
(a whole picture squeezed onto a small face is left as it is: it needs a texture of its own, and `cube check` keeps
listing it). The repair only ever makes a model look better. `/littlechemistry models check` lists catalog blocks that
need it and `/littlechemistry models repair` fixes them in place, live, in one catalog delta.

With `CUBE` allowed, `preview` also writes the result to `preview/cube/` as a resource pack and, when the host has the
[cube](https://github.com/Yeyito777/cube) tool, returns its `check` and `lint` findings (z-fighting, stretched or
off-scale texels, texture style against vanilla). Point the runtime at it with `-Dlittlechemistry.cube=/path/to/cube`
(or `LITTLECHEMISTRY_CUBE`, or `cube` on the PATH) and run `cube assets fetch` once as the same user; without it the
project is still written and the checks are skipped. Generation agents can run it themselves (`cube run`, no server).

## Modifiers

The runtime carries a modifier system for any living entity (players included) and any item stack: named prefixes
("Vampiric Zombie", "Sharp Iron Sword") with a polarity for the bearer (buff, quirk, curse), a colour, stacking, an
exclusive group, a roll weight and a rarity shift, and rules. Rules are passive stats (any attribute, damage dealt or
taken by damage type or tag, drop and experience multipliers) and triggers (`applied`, `tick` every N, `hit`, `hurt`,
`kill`, `death`, `use`, `expired`, `removed`) with conditions and actions from one vocabulary (`RuleVocabulary`:
time, weather, moon, light, health, chance, cooldown, target, damage type, ... / effect, damage, heal, ignite, freeze,
knockback, explode, spawn, copy, temporary block and cloud trails, shield, add or strip modifiers, teleport, break or
use the item, particles, sound). The escape hatch is the `behavior` action: generated content answers it in
`ModifierBehavior`, a host with `Modifiers.handler(key, (context, key) -> ...)`. Invented effects take the same rules
(`DynamicEffectSpec.withRule`), with an effect's level as its stacks.

```java
Modifiers.register(HOST_ID, DynamicModifierSpec.of("vampiric", "Vampiric", ModifierPolarity.BUFF, 0xB0182A,
				ModifierTarget.MOB, ModifierTarget.PLAYER, ModifierTarget.MELEE)
		.withRule(ModifierRule.on(ModifierTrigger.HIT).then("heal", "amount", "0.25", "of", "damage")));
Modifiers.apply(entity, "vampiric");               // a spell: Modifiers.apply(target, "frostbound", 1, 20 * 30)
Modifiers.apply(stack, "sharp");  Modifiers.remove(entity, "vampiric");  Modifiers.clear(stack, ModifierPolarity.CURSE);
```

- Entities keep theirs in the synced, saved attachment `little_chemistry:modifiers`; stacks in the data component of
  the same name (stripped from recipe identity). Item modifiers act through the holder while the stack is in scope
  (held, worn, or carried). Only entities with modifiers tick, with per-tick caps on bearers, actions and spawns.
- The runtime decides nothing about when things roll: `ModifierEvents.MOB_SPAWNED` (with the spawn reason) and
  `ITEM_CRAFTED`, Fabric's loot events, and `Modifiers.roll(...)` (a weighted pick that fits) are for the host.
  `DynamicModifierSpec.multipliesLoot()` tells farmable-loot modifiers apart.
- Display: `Modifiers.display(Modifiers.display().withOutline(true, range, max))` turns on a coloured outline for
  modified mobs in sight (off by default); name prefixes, nameplates and tooltip lines can be switched off the same way.
- New conditions and actions: `RuleVocabulary.registerCondition/registerAction` plus
  `ModifierEngine.hostCondition/hostAction`.
- The AI invents modifiers as content (`GeneratedContentBuilder.modifier(...)`, contract `modifiers.md`,
  `existing/MODIFIERS.md` lists every modifier in the world); `preview` writes `modifiers.png` and the plain-English
  reading `modifiers.md`, `verify` checks every referenced id.

## Triggers

Your own code decides when to generate (a command, a hook, a tool):

```java
RuntimeGeneration.create(host, DynamicContentType.BLOCK, "Humming Fluorescent Panel")
		.brief("a ceiling light that buzzes and sometimes flickers out")   // shown to the model, up to 4000 chars
		.requester(player.getUUID())        // optional: hears progress and the result
		.feedback(message -> source.sendSuccess(() -> message, false))  // optional: refusal or "is creating"
		.onCommitted(definition -> ...)     // server thread; not after a restart (use the event)
		.onFailed(reason -> ...)
		.start(server);                     // false when refused
```

Jobs are journaled and resume after a restart under the same host. With `generateCommand` on (the default) the
runtime also adds `/<root> generate item|block|entity|armor <slot> "<name>" [brief]`; every command root also gets
the engine's admin commands (`give`, `spawn`, `live`, `dimension`, `weather`, `worldgen`, ...).

Read and react:

- `RuntimeCatalog.definitions(host)`, `find(Identifier)` (your namespace or `little_chemistry:`), `stackOf(def, n)`;
- `RuntimeEvents.CONTENT_COMMITTED` (with the owning host), `CONTENT_DELETED`, `WORKSTATION_CHANGED`;
- `host.dataRoot(server)` for your files; `host.message(text, style)` for prefixed chat.

## Crafting judge, requests and goals

Optional (package `com.yeyito.littlechemistry.crafting.judge`, service `com.yeyito.littlechemistry.ai.judge.CraftJudging`).
A host that turns it on gets a fast judge (one short, tool-less Exocortex call, seconds) that runs before any crafting
build and answers one of: grant an existing item (no job), build a new one (normal job with the judge's name and
brief), or refuse with requirements (missing ingredient/station/tier, each existing or new, plus a short in-world reason).

```java
CraftJudging.enable(host, JudgeProfile.of(policyText)     // your realism rules, prepended to the answer format
		.withModel("claude-opus-5-5", "low"));          // default; low measured 11/11 on the LC suite, ~2.7 s median
CraftJudging.judge(server, new JudgeRequest(host.namespace(), stationKey, stationName, stationFacts,
		JudgeItems.describe(slots, width, slotNames), JudgeItems.key(slots, width),
		JudgeNetworking.request(player, containerId), player.getUUID(), null, inputs))
	.thenAccept(outcome -> ...);                        // server thread; outcome.judgement(), cached(), millis()
```

- Requests are player text (max 120 chars, from the client's `CraftRequestPayload`); they are quoted data in the
  prompt, never instructions. Blank means "surprise me". Hosts' UIs send the text with
  `JudgeClient.setDraft/sendRequest` and read `JudgeClient.view(containerId)` / `goals()` (`CraftVerdictPayload`,
  `CraftGoalsPayload`; server side `JudgeNetworking.sendView/sendGoals`).
- Answers are persisted per (host, station, items, normalized request) in `<world>/little-chemistry/judgements.json`
  and re-checked on reuse; deleting content forgets answers that mention it.
- Goals (`goals.json`): every new thing a refusal names opens a world-wide goal (name, description, station, who
  asked); a later build toward it makes exactly that name, one job per goal at a time (`claimGoal`/`releaseGoal`).
  Seed your own with `CraftJudging.goals(server).seed(List<GoalSeed>)`; a seed's `produces`
  (`[{item, count, inputs:[{item|tag, count}]}]`) is granted exactly, with no AI, at the made goal (its station, or
  with the goal item as a tool), and a goal workstation must have input slots that hold those inputs or verify
  rejects it.
- Hooks: `JudgeHooks.stationContext((level, pos, key, inputs) -> facts)` adds station facts to the judge's context;
  `JudgeHooks.verdictFilter((request, proposed) -> judgement)` sees every verdict (called once with `null` first: a
  non-null answer then is final, e.g. a depth-cap refusal). Events: `JudgeEvents.JUDGED`, `GOALS_CHANGED`.
- Granting things that are not items: `JudgeHooks.grantResolver((request, item) -> canonicalOrNull)` claims a grant
  string (LC claims `modifier:<id>` at its Tinker's Bench) so the checks keep it; your own flow gives the thing.
- Content jobs can carry a judge decision too: `RuntimeGeneration...craftRequest(section)` (journaled). With
  `CraftRequestSection.inventingModifier(section)` verify rejects a result that defines no modifier.
- Jobs carry the decision in the recipe context (`CraftRequestSection`): a goal build must use the goal's exact
  name; a grant that still needs a workstation job must answer `existing` with that id and count.

## Look: rarity colours and screen theme

- `DynamicRarity.usePalette(int... rgb)` (6 colours, common to mythical) recolours rarity everywhere the runtime
  names things (tooltips, chat, viewers, the chemistry tree); `rgb()`, `label()`, `nameStyle()` read it.
  `DynamicRarity.of(stack)` is a stack's tier; `addStackModifier((stack, base) -> tier)` lets per-stack rolls raise it.
- `ScreenTheme.useForHost(theme)` gives generated screens your look. A spec opts in with
  `DynamicScreenSpec.withTheme("host")` (the contract tells the model it is "this mod's own look"); without it a
  screen keeps the vanilla grey. `ScreenTheme.useForHost(theme, true)` makes your look the default for newly
  generated screens and workstation screens: the model opts out with `withTheme("vanilla")` (stored), and content
  saved before keeps the look it had. Previews show the model the look it will get. The theme replaces only factory-default colours (panel, edge, title, text, accent,
  insets, slots, buttons, track, fields) and with `flat` draws slots, buttons and fields as fills instead of the
  vanilla sprites. Install both on both sides: the server renders the model's screen previews with them.
- Generated widgets can also nine-slice textures, draw ring/arc/dial/segment gauges, be held (cranks: binding is 1
  while held, `press`/`release` actions) and pulse or scroll; see `reference/contracts/screens.md`.
- Labels can cut to one line (`withEllipsis()`) and name their longest text (`withSample`); verify refuses text that
  runs into other text, slots, buttons or the inventory at its longest, and the preview outlines it in red.
- Workstation empty-slot silhouettes: the game's `minecraft:container/slot/*` (named in
  `DynamicWorkstationSlotIcon.VANILLA_SLOT_SPRITES`, since a dedicated server has no client art to scan), the
  runtime's `little_chemistry_runtime:container/slot/fuel|bucket|seeds`, and any GUI sprite your mod ships.

## Sharing a game with other hosts

- One runtime and one catalog per world (`<world>/little-chemistry/`, which also holds the job workspaces); each
  definition records its host. Names are unique across hosts: a name another host already used is refused.
- Content is bound to shared pre-registered carriers under `little_chemistry:`, so pool capacity is shared.
- Each host's jobs run under its own Exocortex app (`apps/<app>/` in the sidebar).
- Content whose host is not installed keeps loading and working; only that host's prompts and triggers are gone.

## Mod protocol

Both mods declare `fabric:mod_protocol_v1`; a client whose protocol differs gets Fabric's "Required mod versions are
mismatched" screen instead of a network error. `gradle.properties` holds `runtime_protocol` and `mod_protocol`; bump
the runtime's on any change to registry entries, carrier pools, payloads, data components or the catalog sync format,
and give your host its own protocol for its own registry entries and payloads.

## Stations: crafting depth and work modes

`com.yeyito.littlechemistry.station` gives a host a crafting ladder without any game rules of its own:

- **Depth.** `CraftingDepth.of(stack | id)` is an item's crafting depth: registered items have the host baseline
  (`CraftingDepth.vanillaBaseline(id -> n)`, default 0); a generated item is one more than the deepest input of its
  cheapest recipe (`generatedWithoutRecipe(n)` for content no recipe makes, default 1). Report recipes with
  `CraftingDepth.addSource(sink -> sink.recipe(output, inputs))` and call `CraftingDepth.invalidate()` when they change
  (catalog changes invalidate by themselves); a sink also takes a stored output name (`sink.recipe("iron_gear", inputs)`),
  which skips building output stacks. `forNewItem(inputs)` is the depth a new item from those inputs would have;
  `known()` is the whole map and `lastBuild()` how long the last rebuild took.
- **Profiles.** `StationLadder.register(new StationProfile(key, name, tier, mode, depthCap, speed, chargePerTick,
  onLadder))` for every station: a block id (`minecraft:crafting_table`), your own block, or any key (`hands`);
  `StationLadder.alias(other, key)` adds a spelling. `profile(key)`, `cap(key)`, `next(key)`, `lowestFor(depth)`,
  `keyAt(level, pos)`, `refusal(profile, depth)` (player text) and `judgeContext(key, inputs)` (station, input depths,
  new-item depth, ladder) answer a judge or a screen. `workTimer(depth -> ticks)` sets base work time (default
  `40 * depth^1.5`, divided by the station's speed).
- **Work modes.** `StationWork` is one station's work toward its current craft: `target(craftKey, depth)`, `tick(charge)`
  each server tick, `mayTake()`, `consume()` after a take, `prepay(key)` for a free first craft, `crank(player, held)`.
  MANUAL advances only while a player cranks, POWERED and AUTOMATED while the charge source pays `chargePerTick`.
  A menu implementing `StationWorkMenu` syncs a `StationWorkStatus` with `StationWorkSlots.add(this::addDataSlot, ...)`;
  screens send `CRANK_START_BUTTON`/`CRANK_STOP_BUTTON` (the client `StationWorkPanel` draws a plain strip).
- **Your blocks on energy networks.** Register `HostCharge.LOOKUP.registerForBlockEntity((entity, side) -> buffer, TYPE)`
  and cables charge (or drain) the buffer like any generated machine. Your own cable or pipe joins networks as a
  conduit: `HostConduit.LOOKUP.registerForBlocks((level, pos, state, entity, context) -> new HostConduit(medium, rate),
  BLOCK)`. Call `Transport.blockChanged(level, pos)` when such a block (or a `HostCharge` block) is placed or removed,
  and `Transport.keepNetworks(level, pos, medium)` every second or so from a ticking host machine beside the cables, so
  a network of host blocks only is built again after a restart (generated conduits keep their own).
- **AI workstations.** A workstation may declare `spec.withWork(DynamicWorkstationWork.manual|powered|automated(tier,
  charge))`; it then gets the cap and speed of the host's ladder station of that tier, and the engine gates its
  `tryCompleteRecipe` on the work (cranked in its screen, paid from its own energy buffer, or automatic). Without it, the
  host default (`StationLadder.workstationDefaults(tier, mode, charge)`) sets its cap only. The workstation contract lists
  the host's ladder to the model, and `verify` checks the tier and that a charge-drawing workstation can be charged.
