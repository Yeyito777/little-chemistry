package com.yeyito.littlechemistry.ai.generation;

import java.util.List;

/**
 * Focused authoring contracts delivered only after the model has selected a result kind.
 *
 * <p>Keep shared prompts and {@link #API_INDEX} small. Capability-specific details belong in exactly one contract
 * here; duplicating them into the system prompt or initial query dilutes the recipe and its visual references.</p>
 */
final class GenerationContracts {
	static final String OPTIONAL_PARTICLES_DIRECTION = "If the selected interaction genuinely warrants distinct particle "
			+ "artwork, read `reference/contracts/particles.md`; otherwise use an appropriate vanilla particle or none.";

	static final String LIVE_CONTRACT_PATH = "reference/contracts/live.md";
	static final String SOUNDS_CONTRACT_PATH = "reference/contracts/sounds.md";
	static final String ABILITIES_CONTRACT_PATH = "reference/contracts/abilities.md";

	/** The API index up to its contract list; {@link HostCapabilities#apiIndex} adds a host's own list. */
	static final String API_HEAD = """
			# Generated Java API index

			Choose the result first: write `.littlechemistry/result.json`, then call `contract` once; it writes the source
			skeleton and returns your kind's contract and signatures. The factory implements
			`GeneratedContentFactory.create(String behaviorSource)`, usually via `GeneratedContentBuilder`;
			`GeneratedBehaviorImpl` has no `package` line. Shared code: `helpers/<id>/` (package `helpers.<id>`), yours or an
			ingredient's (`existing/helpers/`). Descriptions: at most 200 chars, say how to use it. Texture IDs:
			`[a-z][a-z0-9_]{0,31}`. Use private game members directly. Scratch files: `.littlechemistry/`. `verify` lists
			every problem at once.

			26.3: `hurtMarked`->`needsSync`; `invulnerableTime`->`get/setInvulnerableTime`; `drop(stack, false)`->`drop(stack,
			false, Prediction.SERVER_ONLY)`/`spawnAtLocation(level, stack)`; `swing(hand, SwingAnimation.DEFAULT, true)`;
			`displayClientMessage`->`sendOverlayMessage`/`sendSystemMessage`; `knockback(d, x, z, DamageSource, float)`;
			`WOOL.white()`, `CARPET.pick(DyeColor.RED)`, `COPPER_BLOCK.weathering().oxidized()`; `CHICKEN_SOUNDS` variant maps,
			many sounds are `Holder<SoundEvent>`; `FarmlandBlock`; axes are plain `Item`s. Native `Rarity` must equal
			`DynamicRarity.vanillaRarity()`. Stacks may carry native components (`builder.component(DataComponents.X, value)`,
			see `item.md`).

			Textures: PNGs under `textures/<id>/` loaded with `DynamicTextureSpec.fromPng("textures/<id>/x.png")`. Up to 256
			colours and 256x256 pixels; a model's textures share a 65,536-pixel budget. Icons 16x16, worn armor 64x32. Hash with the
			`GeneratedContentApi` helpers or `DynamicTextureAsset.sha256(texture.renderPng())`. Partial alpha renders
			translucent.

			## Contracts (`reference/contracts/`)
			""";
	/** The index's paragraph on result kinds, for a host offering every kind. */
	static final String API_KINDS = """
			Kinds (`contract` returns yours): `item.md`, `block.md`, `armor.md`, `entity.md`, `workstation.md`,
			`projectile-weapon.md`, `storage.md`, `fluid.md` (a liquid's bucket), `enchantment.md` (its tome), `existing.md`
			(reuse an existing item: bone -> bone meal). Optional ones
			add a capability to ANY result, often several to one: read each whose use fits before coding.
			""";
	static final String API_INDEX = API_HEAD + API_KINDS + CapabilityMap.indexLines();

	private static final Contract ITEM = new Contract("reference/contracts/item.md", """
			# Ordinary item contract

			For a recipe whose natural result already exists in the game or this world (a bone ground in a mortar gives bone
			meal, not a new "bone dust"), do not invent a near-copy: rewrite result.json as `{"kind":"existing",...}` and
			follow `existing.md` (`reference/ITEMS.txt` lists every id).

			Implement the complete native item properties and behavior implied by the recipe. The process and each ingredient
			must materially influence identity, pixels, properties, and gameplay. Draw an original icon whose silhouette,
			materials, and colours come from the concept and its ingredients.

			This `ordinary` capability is for an item whose primary gameplay remains in a hand or inventory without native storage
			or bow/crossbow mechanics. Do not substitute an unrelated passive or particle effect for the interaction naturally
			promised by the recipe. An item with real depth in hand may add a 3D model: `reference/contracts/held-model.md`.
			Food, drinks, and brewing ingredients whose effect no vanilla status effect expresses invent it (and its potions):
			`reference/contracts/effects.md`.
			Holding, using, or consuming it may pose or transform its player: `reference/contracts/players.md`.

			A weapon that does not mine (dagger, club, whip, scythe) is an ordinary maxStack-1 item with attack damage/speed
			(per-attack wear needs durability); only mining tools take a tool category. Generated tools enchant like vanilla
			ones, and axes/shovels/hoes strip, flatten, and till. A tool that changes what blocks drop (auto-smelting, extra
			or rarer drops, fortune-like bonuses) implements `ToolDropsBehavior` (`context.smeltAll()`,
			`awardExperience`) rather than hooking `Block.getDrops`. Generated items of one kind share a carrier item, so
			`a.getItem() == b.getItem()` and `a.is(b.getItem())` match ANY two inventions (is this tool still held?); tell
			stacks apart with `DynamicContentObjects.sameItem(a, b)` or `ItemStack.isSameItem`.

			Native components: `builder.component(DataComponents.X, value)` puts any saved vanilla data component on every
			stack, so express what 26.3 expresses as components instead of hooking or patching stacks: a drink
			(`CONSUMABLE` from `Consumables.defaultDrink()`, its sound and effects; it overrides food's eating), `USE_REMAINDER`
			(empty bowl or bottle), `DAMAGE_RESISTANT` (fireproof), `ATTRIBUTE_MODIFIERS` (speed, step height, safe fall,
			mining speed...; added to the engine's attack/reach ones), `EQUIPPABLE` (hats, masks, wearable non-armor),
			`GLIDER` (glides like elytra while worn), `BLOCKS_ATTACKS` (shield), `KINETIC_WEAPON`, `REPAIRABLE`,
			`USE_COOLDOWN`, `DEATH_PROTECTION`, `TOOL` (custom mining rules), `BLOCK_TRANSFORMER`. Read a component's record
			with `class_source`. Little Chemistry adds four (`DynamicContentObjects.X`):
			- `USE`, `DynamicItemUse.hold(ItemUseAnimation.BOW)` or `.timed(animation, seconds)`: holding use uses the item
			  without consuming it (beams, charge-ups, horns). `ItemUseTickBehavior` runs every server tick of use,
			  `ItemReleaseBehavior` on an early release, `FinishUsingBehavior` when a timed use completes.
			- `ITEM_BAR`, `new DynamicItemBar(state, max, rgb)`: the slot bar shows `DynamicHeldState` value `state` out of
			  `max` (fuel, heat, charge) instead of durability.
			- `ITEM_TAGS`, `DynamicItemTags.of(ItemTags.PIGLIN_LOVED, ...)`: vanilla item-tag membership, also in vanilla
			  recipes' tag ingredients (`ItemTags.PLANKS` crafts sticks and chests, `ItemTags.COALS` torches).
			- `CRAFT_REMAINDER`, `new ItemStackTemplate(Items.GLASS_BOTTLE)`: left behind when a recipe, workstation,
			  furnace (burnt as fuel), or brewing stand consumes it.
			Shared traits (`DynamicTraits.COMPONENT`: magnetic, metal, fuel, heat_source...) let other inventions react to
			this one, and behavior react to any invention's traits: `reference/contracts/traits.md`.
			Size, durability, rarity, name, enchantability, and glint come from the properties; `verify` names what it rejects.

			A painting or a banner pattern item: `reference/contracts/art.md`.

			Icon states: up to 8 `itemVisuals` textures named after held states; the icon shows the first whose
			`DynamicHeldState` value is non-zero (lit, full, charged); behavior sets it on the server.

			Light it casts while carried (a magma pick, a lantern sword), and effects on the player's view:
			`reference/contracts/screen-fx.md`. Its own synthesized sounds where a vanilla one would sound borrowed (a
			coilgun's charge and crack, an electric blade's zap, an instrument): `reference/contracts/sounds.md`.
			Villager trades, chest/fishing/mob loot, and advancements for it: `reference/contracts/progression.md`.
			[[quests.md: Quests built around it: `reference/contracts/quests.md`.]]
			""");

	private static final Contract SCREEN_FX = new Contract("reference/contracts/screen-fx.md", """
			# Optional screen-fx contract: carried light and camera/screen effects

			Any result may cast real light around it while it is carried and may change how a player sees: camera shake,
			FOV zoom or pulse, roll, a colour tint or flash, a coloured vignette, a full-screen overlay picture (a helmet
			visor, frost creeping in, goggle lenses), blur, heat-haze distortion, a colour grade, chromatic aberration, and
			fog. Use them when the concept is about light or sight (a lantern sword or a red-hot magma pick lighting caves,
			a flashbang, night-vision goggles); do not decorate content whose concept never touches either. The types are in package
			`com.yeyito.littlechemistry.screenfx` (`DynamicFxSpec`, `DynamicLightSpec`, `DynamicScreenEffect`,
			`DynamicFxOverlay`, `DynamicFxTrigger`, `DynamicScreenFx`).

			```java
			builder.fx(DynamicFxSpec.light(DynamicLightSpec.of(13, 0xFFC46B))      // held, worn and dropped
			        .withOverlay(new DynamicFxOverlay("visor", DynamicTextureSpec.fromPng("textures/<id>/visor.png")))
			        .withEffect(DynamicScreenEffect.of("visor").whileWorn().envelope(0.3F, 0, 0.3F)
			                .overlay("visor", 0.9F).grade(0.2F, 1.2F, 0.15F).tint(0x3022FF44))
			        .withEffect(DynamicScreenEffect.of("blast").envelope(0.02F, 0.15F, 1.2F)
			                .shake(0.9F, 18).flash(0xFFFFFF, 0.8F).fov(1.12F).blur(4)));
			// behavior, server side:
			DynamicScreenFx.playAround(level, context.definition(), "blast", x, y, z, 14);
			```

			Light (`DynamicLightSpec`): `of(level 1..15[, 0xRRGGBB colour])` shines held (either hand of any player, mob, or
			armor stand), worn, and dropped (item entities, thrown item projectiles, item frames); `.withWhen(When.HELD, ...)`
			narrows that. A generated entity glows itself with `new DynamicLightSpec(level, colour, Set.of(When.SELF))`.
			Torches are 14, lanterns 15. Light falls off one level per block from the carrier and follows it as it moves; it
			passes walls like other moving-light mods. A colour tints the blocks it dominates (in daylight or next to brighter
			lamps it fades); keep `0xFFFFFF` for plain light.

			Light that follows the item's own state (a pick that is banked or blazing, a lantern you open and shut, a wand that
			glows while charged): `.whileState("key")` shines only while the stack's held state `key` is above 0, at the level
			times the value (clamped 0..1), and `.dimColor(0xRRGGBB)` is its colour at low values, blending to the main colour
			at 1. Behavior sets the value on the server with `DynamicHeldState.set(stack, "key", value)`; it is per stack,
			saves with it, and reaches every client with it. A generated entity's `When.SELF` light reads its entity state key
			the same way (`state.setDouble("key", value)`). For example a searing greatpick that is banked embers until struck
			and blazes after each block it breaks:

			```java
			builder.fx(DynamicFxSpec.light(DynamicLightSpec.of(14, 0xFFB040).withWhen(When.HELD, When.DROPPED)
			        .whileState("heat").dimColor(0xC02800)));            // 0 dark, 0.3 dull red level 4, 1 orange level 14
			// behavior: after mining, blaze; once a second (inventory tick, gameTime % 20 == 0) cool towards banked embers
			DynamicHeldState.set(stack, "heat", 1);
			DynamicHeldState.set(stack, "heat", Math.max(0.3, DynamicHeldState.get(stack, "heat") - 0.1));
			```

			Screen effects (`DynamicScreenEffect.of("id")`, then chain; each call returns a new effect):
			- `envelope(attack 0..10, hold 0..60, release 0..10)` seconds (default 0.1, 0.5, 0.5); `pulse(hz 0..3, depth 0..1)`
			- `shake(strength 0..1, frequency 0.5..25 Hz)`, `fov(multiplier 0.5..1.6)` (below 1 zooms in), `roll(degrees -25..25)`
			- `tint(0xAARRGGBB)` with alpha at most `0xD9`, `flash(0xRRGGBB, strength 0..0.85)`, `vignette(0xRRGGBB, 0..1)`
			- `overlay("overlayId", alpha 0..1)`: one of this content's overlays, stretched over the screen in first person
			- world view only (the HUD stays sharp): `blur(radius 0..10)`, `distortion(amount 0..1, speed 0.05..4)`,
			  `grade(saturation 0..2, contrast 0.5..2, brightness -0.5..0.5)`, `aberration(0..1)`
			- `fog(0xRRGGBB, start, end)` in blocks (end 1..512); it only ever brings fog nearer

			Triggers. By default an effect is played by behavior: `DynamicScreenFx.play(serverPlayer, definition, "id"[,
			intensity 0..1])`, `DynamicScreenFx.playAround(serverLevel, definition, "id", x, y, z, radius 1..128)` (full
			strength at the point, nothing at the radius), `DynamicScreenFx.stop(serverPlayer, definition, "id")` (fades out
			over release), and `DynamicScreenFx.playLocal(live.name(), "id", intensity)` from a live feature's client half.
			Pass the context's definition and a literal id. A state trigger instead runs on each viewer's own client with no
			code, fading in over attack while the state holds and out over release: `whileHeld()`, `whileInMainHand()`,
			`whileUsing()` (drawing, eating, holding use), `whileWorn()` (armor), `whileInFluid()` (camera inside this
			bucket's fluid), `whileEffect("minecraft:night_vision")` (any mob effect id).

			Overlays: `new DynamicFxOverlay(id, texture)`, 16x16 up to 256x256, stretched to the screen (draw for 16:9, e.g.
			256x144); transparent pixels show the world and partial alpha blends. Paint the visor/frost/crack shapes at the
			edges and keep the centre clear enough to play.

			Limits: 8 effects and 4 overlays per content. Running effects stack (shake and roll add, FOV multiplies, the
			strongest blur and distortion win, tints and overlays layer) and expire by themselves. Players' Distortion
			Effects and FOV Effects settings scale motion, distortion and zoom; more than 3 strong flashes a second are
			dimmed; a player takes at most 8 plays of one effect per second. `preview` writes `screen-fx.png` (each effect on
			a sample view through its envelope, with its curve) and `light.png` (the lit area around the carrier, top-down
			and on a cave wall, beside a torch); `verify` checks every range, id, overlay reference, that each trigger fits
			the content kind, and every literal id passed to `DynamicScreenFx`.
			""");

	private static final Contract HELD_MODEL = new Contract("reference/contracts/held-model.md", """
			# Optional held-model contract

			An item may carry a 3D model drawn wherever it is held or placed: both hands in first and third person (local and
			other players, mobs, armor stands), on the ground, in item frames, on heads, and on shelves. The inventory keeps the
			flat 16x16 icon unless the model opts in. Add one only when depth is part of the concept (a drill with a spinning bit,
			a staff with a lantern, a pocket watch whose hand ticks); a flat tool or ingot reads better as its icon.

			```java
			var rig = GeneratedContentApi.rig();
			rig.bone("grip", null).pivot(4, 12, 8).texOffs(0, 0).addBox(-1, -1, -1, 2, 6, 2);
			rig.bone("bit", "grip").pivot(10, 6, 8).texOffs(8, 0).addBox(-1.5F, -6, -1.5F, 3, 6, 3);
			rig.rotate("bit", null, "time * 360 * (0.3 + 2 * using + 2 * state.overdrive)", null).state("overdrive");
			builder.heldModel(GeneratedContentApi.heldModel(rig.build(), DynamicTextureSpec.fromPng("textures/<id>/held.png"))
			        .withDisplay(DynamicHeldView.FIRST_PERSON, GeneratedContentApi.display(0, -90, 25, 1, 3, 1, 0.8F))
			        .withGlowingBones("bit"));
			```

			Space is the icon's: x is the icon column (0..16, right), y the row (0..16, down), z the depth (lower z faces the
			inventory viewer), and the flat icon occupies z 7.5..8.5. A box covering an icon pixel at z 7.5..8.5 lands exactly on
			that pixel in every view, so keep the silhouette where the icon draws it (a handle at the bottom left grips like a
			sword's) and add depth around z 8. Bones, pivots, degree rotations, box UV, `face`, `mirror`, `inflate`, and the
			expression language are the entity rig's (`entity.md` is not needed: `DynamicRigBuilder` source is). Thin boxes whose
			skin has transparent pixels are cut out per pixel, and translucent pixels render translucent, as on entities.

			Animation sources: `time` (s), `speed` and `vertical_speed` (holder, blocks/s), `on_ground`, `in_water`, `sneaking`,
			`attack` (swing 0..1), `using` (1 while this stack is being used), `use_time` (s), `pull` (bow/crossbow draw 0..1),
			`charged` (crossbow: 1 arrow, 2 firework), `day_time` (0..1, 0 = noon), `in_hand`, `first_person`, and
			`state.<name>` for each `rig.state(name)`. Behavior sets a state on the server with
			`DynamicHeldState.set(stack, name, value)` / `setBoolean`; it is a stack component, so it saves, syncs to every
			client, and changing it does not re-play the equip bob or reset block breaking. Up to 16 states.

			Views (`DynamicHeldView`): `FIRST_PERSON`, `THIRD_PERSON`, `GROUND`, `ITEM_FRAME`, `HEAD`, `GUI`, `SHELF`. Each
			defaults to the vanilla transform for the item's held type (generated, handheld tool, rod, bow, crossbow, mace,
			spear), left hands mirrored. `withDisplay(view, GeneratedContentApi.display(rotX, rotY, rotZ, tX, tY, tZ, scale))`
			overrides one view for both hands (degrees, icon pixels, scale; or the per-axis `DynamicHeldModel.Display`).
			`withGuiModel(true)` draws the model in the inventory too (default turn 20/-30/0 at 0.8). `withGlowingBones(...)` draws
			those bones full-bright (cores, lenses, flames). Bow pulling/charged visuals and other icon states still apply to
			the flat icon; read `pull`, `charged`, and `using` to animate the model.

			Limits: 32 bones, 128 cubes, 128 channels; the skin is at most 128x128 and shares the model's pixel budget; the
			rest pose must stay within -24..40 pixels on every axis; display rotations within 360, translations within 80
			pixels, scales in (0, 4]. `preview` draws it in first person, in the inventory, held from the front and side, on the
			ground, and in an item frame, plus a second sheet mid-use when it animates (the model's animation only: the hand
			keeps its rest pose there, without vanilla's bow-draw, eating, or swing motion); `verify` checks every limit above.
			""");

	private static final Contract BLOCK = new Contract("reference/contracts/block.md", """
			# Ordinary block contract

			For a recipe whose natural result already exists in the game or this world (a bone ground in a mortar gives bone
			meal, not a new "bone dust"), do not invent a near-copy: rewrite result.json as `{"kind":"existing",...}` and
			follow `existing.md` (`reference/ITEMS.txt` lists every id).

			Use an ordinary block for a placed object whose primary behavior is neither an independent entity nor a recipe
			workstation. Define native block properties, drops, shape/model, and meaningful placed behavior from the recipe.
			Do not describe a machine or crafting bench as functional unless the result kind is `workstation` and that contract
			is implemented.

			Placed callbacks may use `DynamicPlacedBlockUseContext.persistentState()` (up to 256 keys, 8192 characters per
			value, 32768 in all; a write past that throws with the numbers). `BlockDropsBehavior.blockDrops` edits the drop list
			from the block's state when it breaks, and `KeepContentsBehavior` keeps its items and state in the dropped block
			item, shulker-box style. Setting state key `visual` to `foo`
			selects an authored model texture named `<baseTextureId>_foo`, with base fallback. Do not promise opening, processing,
			or a visual transition unless native capability, state mutation, and matching model variants implement it. When the
			intended object occupies multiple cells or changes physical shape, use an optional `DynamicBlockAssembly`: every named
			variant reserves the same face-connected footprint and supplies cell-local rendered cuboids whose `collision` flags are
			also the live collision shape. The engine places/removes the footprint atomically; state key `geometry` selects its named
			physical variant, independently of the texture-only `visual` state.
			Read the three assembly record sources before authoring one; this is a general geometry option, not a door preset.
			An assembly requires `shape` CUSTOM; it turns to face the player when `directional`, else it is placed facing north.
			Custom models take up to 256 elements and 64 textures. `GeneratedContentApi.rotate(element, ox, oy, oz, x, y, z)`
			rotates an element by any degrees about an origin like a vanilla element (collision keeps the unrotated box).
			Like vanilla, elements may reach one block past their cell (coordinates -16..32): a statue or a wide canopy on one
			cell. Collision and the outline follow them; the default UV crop of a face past the cell is shifted back into the
			texture and faces over 16 px stretch it, so give such faces explicit UVs. `preview` adds `block-overhang.png`.
			[[cube.md: `preview` also checks the model with cube (flickering faces, stretched or off-scale texels): `cube.md`.]]
			Parts that move (spin, open, sway, bob, slide): `reference/contracts/block-rig.md`. A machine's running hum, a
			bell, chime, or instrument, its own rather than a vanilla stand-in: `reference/contracts/sounds.md`.

			World rules are data on `DynamicBlockProperties`; do not hook `FireBlock`, `BlockItem`, or `getPlacementState` for
			them. `withFlammability(ignite, burn)` uses vanilla's fire odds (planks 5/20, wool 30/60, hay 60/20) and lava sets
			it alight; blocks are fireproof by default, and a storage block or workstation made flammable drops its contents when
			it burns. `withMiningTier(DynamicBreakingPower.IRON)` needs that tier of `preferredTool` or better for drops (with
			`requiresCorrectTool`). `withPlacement(DynamicBlockPlacement.on(DynamicBlockAttach.FLOOR, ...))` sets where it attaches
			(FLOOR, WALL, CEILING), `withSupports(...)` what the block it attaches to must be (`sturdy` like torches, `center`
			like lanterns hanging from chains and fences, `any`, `self` so ropes and vines hang from each other, a block id, or
			`#minecraft:dirt`-style tags; `#minecraft:dirt` means any soil, grass included); it breaks and drops when that goes. `withRotation(DynamicBlockRotation.X)`: FACING
			(front toward the player), AXIS (laid along the clicked face like a log), ATTACHED (bottom onto the support like a
			button; upside down under ceilings; on walls the front points up). `withReplaceable(true)` lets other placements
			replace it like grass. Models are authored standing with the front to the north; `preview` adds
			`block-placement.png` with each face. Examples: lantern `on(FLOOR, CEILING).withSupports("center")`; vine
			`on(WALL).withSupports("sturdy", "self").withRotation(ATTACHED)`; flower `on(FLOOR).withSupports("#minecraft:dirt")`;
			pillar `on(FLOOR).withRotation(AXIS)`.

			Redstone, light, and physical traits are native; do not hook the carrier block for them. `redstonePower` (weak, every
			side, like a redstone block), `comparatorPower`, and `lightLevel` are placement defaults. At runtime
			`DynamicBlockState` drives redstone persistently and updates neighbours: `setRedstone(power)`, `setRedstone(toward,
			power)`, `setStrongRedstone(toward, power)` (also powers through the block it reaches, like a lever), and
			`setComparator(n)`/`clearComparator()`; storage and workstations otherwise read their fullness like a chest. Change light
			with `level.setBlock(pos, state.setValue(DynamicCarrierBlock.LIGHT_LEVEL, n), 3)`. A block whose every side is fully
			covered by opaque faces blocks light and casts shadows like stone; see-through pixels or gaps let light through.
			`blastResistance` -1 means stone's 6 (wood 3, glass 0.3, obsidian 1200); `climbable` makes it a ladder, vine, or
			scaffold for bodies inside it, so give it a non-full collision. Blocks with a non-full collision placed in water stay
			waterlogged like stairs or chests. `BlockTickBehavior.blockTick` runs every server tick
			per placed block, like a hopper or furnace (return early when idle); scheduled and random ticks remain for slower work.
			Any block callback may use the live facilities through `Live.of(definition)` (`reference/contracts/live.md`).
			A filter, sorter, or matcher compares stacks with `DynamicContentObjects.sameItem(a, b)` or `ItemStack.isSameItem`:
			generated items of one kind share a carrier item, so `a.getItem() == b.getItem()` and `a.is(b.getItem())` match ANY
			two inventions (a filter set to scoria would take pumice).
			A natural material, plant, or ruin may also generate in the world, and a seed, crop, mushroom, or sapling (`cross`)
			grows through stages, into a tree with its own fruit-bearing leaves, with a growth callback:
			`reference/contracts/worldgen.md`.
			A job site for its own villager profession, trades, loot, advancements: `reference/contracts/progression.md`.
			[[quests.md: Quests built around it: `reference/contracts/quests.md`.]]
			Shared traits other inventions react to, wireless channels, sensors, logic, observers, pulses, and timers:
			`reference/contracts/traits.md`.

			A building block placed by the thousand (bricks, planks, tiles, carpet, wallpaper, ceiling panels, glass, a light
			fixture), anything that needs no per-block data, rig, or glow layer, should be a plain block: one line,
			`withPlain(...)`, and named states (on/off/broken) with their own light and flicker:
			`reference/contracts/plain-blocks.md`.
			A block that joins its neighbours (fence, wall, pane, rail, hedge, pipe) reads `reference/contracts/connections.md`;
			one that generates, stores, carries, or uses energy, fluids, or items reads `reference/contracts/transport.md`.
			""");

	private static final Contract CONNECTIONS = new Contract("reference/contracts/connections.md", """
			# Optional block connections contract

			`GeneratedContentBuilder.connections(DynamicBlockConnections)` makes a `shape` CUSTOM block join its neighbours.
			Its `blockModel` elements are the core (a post, a pipe joint); for each connected face the engine adds the `arm`
			elements, authored on the NORTH face (z = 0 side) and turned to east/south/west/up/down. Connected faces are
			recomputed on the server when a neighbour changes and synced, and element `collision` flags make the live
			collision shape, so a fence arm blocks and a rail does not. Directional blocks turn the whole result.

			```java
			var post = new DynamicBlockModelElement(6, 0, 6, 10, 16, 10, true, GeneratedContentApi.uniformFaces("wood"));
			var rail = new DynamicBlockModelElement(7, 12, 0, 9, 15, 6, true, GeneratedContentApi.uniformFaces("wood"));
			var low = new DynamicBlockModelElement(7, 6, 0, 9, 9, 6, true, GeneratedContentApi.uniformFaces("wood"));
			builder.blockModel(new DynamicBlockModel(textures, "wood", GeneratedContentApi.uniformFaces("wood"), List.of(post)))
			       .connections(DynamicBlockConnections.to("same", "tag:minecraft:fences", "trait:fence", "solid")
			               .arm(rail, low))
			       .component(DynamicTraits.COMPONENT, DynamicTraitSet.of("flammable", "organic")
			               .coin("fence", DynamicTraitType.FLAG, "A fence or railing other fences join"));
			```

			Rules (`to(...)`, any match connects): `same` (this block), `trait:<id>` (any neighbour with that shared trait,
			see `reference/contracts/traits.md`: declared, implied, given at runtime, or a vanilla default, so `trait:fence`
			joins another invention's fence and `trait:conductive` joins every metal block), `solid` (a sturdy neighbour face),
			`tag:<namespace:path>` (vanilla block tags such as `minecraft:fences`, `minecraft:walls`, `minecraft:logs`),
			`block:<namespace:path>`, and `energy`/`fluid`/`item`/`port` (a conduit or port of that medium facing this block; for
			fluid/item also any vanilla tank or inventory). `.sides(DynamicConnectionSides.HORIZONTAL | ALL | VERTICAL)` picks the
			faces that may join (default horizontal; pipes use ALL).

			Optional parts: `.armUp(...)`/`.armDown(...)` replace the turned arm vertically; `.straight(...)` replaces the core
			when exactly two opposite faces join (authored north-south: a wall loses its post, a pipe its joint; turned for
			east-west and up-down); `.cap(...)` is drawn on each allowed face that does NOT join (authored north: pipe flanges,
			fence end knobs); `.mergeFaces(true)` hides element faces lying on a joined side of the block, so glass, hedges,
			and pipes read as one continuous piece. Parts are unrotated cuboids (up to 16 elements each, 32 for `straight`)
			using the model's textures; a face without an explicit UV takes the UV of its position. `preview` draws the block
			alone, in a straight run, and at a junction. Connections cannot be combined with an assembly. Do not animate here.
			""");

	private static final Contract TRANSPORT = new Contract("reference/contracts/transport.md", """
			# Optional transport contract (energy, fluids, items)

			Inventions from different recipes work together through one shared transport system:
			`GeneratedContentBuilder.transport(DynamicTransportSpec)`. Energy is one unit, **charge**; fluids are counted in
			millibuckets (1000 = a bucket); items are real stacks. Any cable joins any other cable, any fluid pipe any fluid
			pipe, any item pipe any item pipe, whoever invented them, and networks reach every block whose port faces them.

			A block is either a **conduit segment** or a **machine**:
			- Conduits: `DynamicTransportSpec.conduit(DynamicConduit.cable(chargePerTick))`,
			  `DynamicConduit.fluidPipe(mbPerTick, extract)`, `DynamicConduit.itemPipe(itemsPerSecond, extract)`,
			  `DynamicConduit.belt(blocksPerSecond)`. The slowest segment limits a network. A cable or pipe needs `connections`
			  (see `connections.md`; it always joins its own medium, so `.sides(ALL)` plus an `arm` is enough). An `extract`
			  pipe also pulls from adjacent tanks/inventories that declare no ports (vanilla chests, furnaces, hoppers, cauldrons,
			  generated storage); every pipe pushes into such neighbours. A belt is a low `directional` CUSTOM block (about 2-5
			  pixels high): whatever lies or stands on it (dropped items, mobs, players) rides toward its front, items hop onto the
			  next belt, and the last belt hands items into the inventory ahead; pipes and hoppers drop items onto it.
			- Machines: `DynamicTransportSpec.machine(energyOrNull, tankOrNull, ports...)` with
			  `DynamicEnergyBuffer.of(capacity, maxInput, maxOutput)` (per tick, through ports) and/or
			  `DynamicFluidTank.of(capacityMb)` (`.accepting("water", "molten_iron")` limits fluids by name: `water`, `lava`,
			  a generated fluid's bucket content name, or a registry id; `.contentsBox(...)` sets where the contents render,
			  `.hiddenContents()` hides them), and ports
			  `DynamicTransportPort.of(DynamicTransportMedium.ENERGY|FLUID|ITEM, DynamicPortSide.FRONT|BACK|LEFT|RIGHT|UP|DOWN|SIDES|ALL,
			  DynamicPortMode.IN|OUT|BOTH)`. FRONT is the model's north face (z = 0), LEFT x = 0, RIGHT x = 16; sides turn with a
			  directional block. OUT = generator/producer, IN = consumer, BOTH = storage (battery, tank). Networks feed IN from OUT
			  first, put surplus into BOTH, and draw BOTH for IN; nothing flows between two storages. ITEM ports expose the block's
			  storage or workstation inventory on those faces only (workstation slot rules still apply).

			Behavior: implement `TransportTickBehavior.transportTick(DynamicTransportContext ctx)`, called every server tick:
			`ctx.energy()` (`stored`, `capacity`, `add(n)` generates, `use(n)` takes exactly n or nothing, `take`, `set`,
			`fraction`), `ctx.tank()` (`fluid()`, `amountMb`, `capacityMb`, `fill(name, mb)`, `drain(mb)`, `use(name, mb)`),
			`ctx.setLightLevel(0-15)`, `ctx.persistentState()` (`visual` selects `<texture>_<visual>` variants),
			`ctx.inventory()`, `ctx.facing()`, `ctx.level()`, `ctx.position()`. Any other callback (a workstation tick, a use)
			reaches the same buffers with `DynamicTransportContext.at(level, pos)`. Buckets (water, lava, generated fluids) empty
			into and fill from tanks by right-click.

			Conduits have no `transportTick`, but any of their behaviors (use, scheduled or random tick, placed) can call
			`Transport.network(level, pos, medium)` for a `NetworkInfo` (`conduits`, `sources`, `consumers`, `stores`, `rate`,
			`lastMoved`, `active` = something moved in the last second), `Transport.conduits(...)` for its segment positions,
			and `Transport.setExtracting(level, pos, open)` / `isExtracting` for a per-segment valve: an open segment drains
			whatever it touches, two-way tanks included, into the rest of the network (a pump or valve). Changing only a
			block's look, light, or contents never rebuilds a network; do not reach into engine internals by reflection.

			```java
			// generator: makes charge while water flows beside it
			builder.transport(DynamicTransportSpec.machine(DynamicEnergyBuffer.of(4000, 0, 40), null,
			        DynamicTransportPort.of(DynamicTransportMedium.ENERGY, DynamicPortSide.ALL, DynamicPortMode.OUT)));
			public void transportTick(DynamicTransportContext ctx) { if (waterBeside(ctx)) ctx.energy().add(20); }
			// lamp: glows while it can draw 4 charge per tick
			... DynamicEnergyBuffer.of(200, 20, 0), null, DynamicTransportPort.of(ENERGY, ALL, IN)
			public void transportTick(DynamicTransportContext ctx) { ctx.setLightLevel(ctx.energy().use(4) ? 15 : 0); }
			```

			Pick rates and capacities that fit the concept and each other (a hand-cranked dynamo makes ~5 charge/tick, a big
			turbine ~200; a copper wire carries ~64/tick). `preview` draws conduits joined and tanks part full; `verify` checks
			that ports have buffers, item ports have an inventory, cables/pipes have connections, belts are directional, and
			`TransportTickBehavior` has a buffer. A block's transport and connections show in later recipes' ingredient data, so
			new inventions can be built to plug into old ones.
			""");

	private static final Contract BLOCK_RIG = new Contract("reference/contracts/block-rig.md", """
			# Optional block-rig contract (moving parts)

			A placed block (also storage, workstation, and assembly blocks) may add a rig whose bones animate: a spinning
			wheel, gear, fan, or clock hand, a lid or door that opens, a piston, swaying leaves, a bobbing crystal. Keep
			whatever does not move as ordinary elements (they also give collision); put only moving parts in the rig.

			```java
			var rig = GeneratedContentApi.rig();
			rig.bone("wheel", null).pivot(0, 8, 0).texOffs(0, 0).addBox(-7, -7, -1, 14, 14, 2);
			rig.bone("lid", null).pivot(0, 4, 7).texOffs(0, 16).addBox(-7, -2, -14, 14, 2, 14);
			rig.rotate("wheel", null, null, "time * 90 + spin.flow * 360").state("flow");
			rig.rotate("lid", "state.open * -80", null, null).state("open");
			model = model.withRig(GeneratedContentApi.blockRig(rig.build(), DynamicTextureSpec.fromPng("textures/<id>/rig.png"))
			        .withEase("open", 0.4F).withEase("flow", 1.5F).withGlowingBones("wheel"));
			```

			Rig space is the entity rig's, standing in the cell and facing the block's front (north as authored): x -8..8
			with +x to the west, y 0..16 measured downward from the cell's top (16 is the floor), z -8..8 with -z the front.
			A rig point (x, y, z) is element point (8 - x, 16 - y, 8 + z); a pivot at (0, 8, 0) is the cell's centre. Bones,
			pivots, degree rotations, box UV, `face`, `mirror`, `inflate`, and the expression language are
			`DynamicRigBuilder`'s; the skin is one model texture (id `rig`, up to 128x128, sharing the model's pixel
			budget; a `rig_<visual>` texture of the same size swaps in with the `visual` state). Assemblies anchor the rig
			at the root cell and draw it once; the block's item shows the static model and the rig together (scaled into
			one block when larger), animating by `time` in hand and resting in the inventory.

			Sources: `time` (s), `day_time` (0..1, 0 = noon), `powered` (0/1), `signal` (0..15) at the root cell,
			`player_distance` (blocks to the nearest player, 64 when none), `seed` (fixed 0..1 per position, to
			desynchronize neighbours), `opened` (1 while the block's `visual` is `open`, e.g. a storage block being viewed),
			`state.<name>` for each `rig.state(name)`: the block's persistent state of that name as a number (true = 1), set
			by behavior with `DynamicBlockState.at(level, pos).setDouble/setBoolean(name, ...)` (`persistentState()` on use,
			`context.state()` on workstations), saved and synced to every client. `withEase(name, seconds)` makes every
			client glide to a new value (smoothstep) instead of snapping. `spin.<name>` is the running integral of
			`state.<name>` over seconds, so `spin.speed * 360` turns one revolution per second at speed 1 and speeds up or
			stops smoothly. Up to 16 states.

			Limits: 32 bones, 128 cubes, 128 channels; the rest pose must stay over the reserved cells plus one block on each
			side. `preview` adds the rig to `block.png` at rest, `block-moving.png` mid-animation, `block-motion.png` at four
			times, and the item; `verify` checks every limit above.
			""");

	private static final Contract ARMOR = new Contract("reference/contracts/armor.md", """
			# Armor contract

			Author both the 16x16 inventory icon and the 64x32 `DynamicArmorDisplayTextureSpec` on Minecraft's real armor UV
			layout (`read_texture` an `entity/equipment/humanoid/` sheet to see it), designed for this armor rather than a recoloured
			vanilla set; `preview` shows it worn. Choose the display route from the intended spatial shape, not from concept-name rules.

			Leave `armorGeometry` null for close-fitting Minecraft armor. On the vanilla outer-head cube, top is
			x=40..47,y=0..7; side faces right/front/left/back are x=32..39/40..47/48..55/56..63 at y=8..15. Side row y=8
			is the top-of-head edge and y=15 is the chin/neck edge; never infer those directions from flat rows.

			For an open, thin, protruding, moving, or displaced silhouette (glider wings, jetpack, crown), attach
			`GeneratedContentApi.armorRig(rig, skin)` built with the entity contract's `DynamicRigBuilder`. Top-level bones
			name the anchor they follow as parent: `head`; `body`, `right_arm`, `left_arm` for chests; `body`, `right_leg`,
			`left_leg` for leggings; legs for boots. Anchor-local pixels are vanilla's: the head box spans (-4,-8,-4)..(4,0,4),
			the torso (-4,0,-2)..(4,12,2), arms pivot at (+/-5,2,0), legs at (+/-1.9,12,0). `skin` carries the rig's UVs (null
			samples the 64x32 sheet). Animations may read `time`, `walk`, `walk_amount`, `idle`, `in_water`, `attack`, `hurt`,
			`head_yaw`, `head_pitch`, `sneaking`, `gliding`, and `state.<name>` for each `rig.state(name)`: the worn stack's
			`DynamicHeldState`, which behavior sets on the server (flames only while a jetpack is on, a visor that swings
			open). Baby humanoids fall back to the wrapped shell, and trims are omitted for authored geometry. Wearing it may
			also pose the player, add animated body parts, or let them glide or fly: `reference/contracts/players.md`.

			Sheet states, for any armor: `sheet.withState("open", DynamicArmorDisplayTextureSpec.fromPng(...))` (up to 8)
			wears that 64x32 sheet while held state `open` is non-zero (the first set state wins), e.g. a visor drawn raised.
			`preview` draws each as `armor-state-<name>.png`.

			Native item components work on armor as on items (`builder.component`, see `item.md`): `GLIDER` on a chestplate
			glides like elytra, `ATTRIBUTE_MODIFIERS` in the armor's slot group add movement speed, step height, safe fall,
			oxygen, or scale while worn, `DAMAGE_RESISTANT` survives lava, `DynamicContentObjects.ITEM_TAGS` with
			`ItemTags.PIGLIN_SAFE_ARMOR` or `FREEZE_IMMUNE_WEARABLES` joins those vanilla rules, and `EQUIPPABLE` changes the
			equip sound or camera overlay (slot and worn artwork stay the armor's).

			Light it casts while worn, and effects on the wearer's view (visors, goggles, tinted lenses):
			`reference/contracts/screen-fx.md`.
			""");

	private static final Contract ENTITY = new Contract("reference/contracts/entity.md", """
			# Generated entity/world-object contract

			Use an entity for an independently placed world object, creature, vehicle, or mount whose primary gameplay happens
			in the world. Its inventory carrier is a native spawner item that creates `DynamicCarrierEntity`; do not substitute
			an ordinary held item that merely manipulates a pre-existing entity. Define dimensions, movement/disposition, a
			complete `DynamicEntityModel`, and actual interaction/lifecycle behavior such as mounting where the concept requires it.
			Shared traits (a fiery mob's `heat_source`, a robot's `metal`/`magnetic`): `reference/contracts/traits.md`.
			One behavior instance serves every entity: keep per-entity state in `DynamicEntityState`, and declare only static
			final primitive/String constants as fields. `EntityDamageBehavior.entityDamage` returns the damage actually taken:
			resist, amplify, or return 0 to ignore a hit (or handle it yourself, e.g. drop parts, `discard()`, return 0).

			Mobs start with default goals (float, melee, wander, look at players, look around; targets: retaliate, hunt
			players for hostiles). `EntityGoalsBehavior.entityGoals(DynamicEntityGoals goals)` reshapes them on every spawn
			and load: `goals.remove(Default.WANDER, ...)` or `removeDefaults()`, then `add`/`addTarget(priority, goal)` any
			vanilla goal (`TemptGoal`, `PanicGoal`, `AvoidEntityGoal`, `FollowMobGoal`, `NearestAttackableTargetGoal<>(
			goals.entity(), Monster.class, true)`) or your own `Goal` subclass (per entity, so it may hold fields): guards,
			pets that follow an owner kept in state, ranged attackers, machines that stand still. Drops are
			`new DynamicEntityDrop(Identifier.parse(id), min, max, chance)`, where `id` may be `little_chemistry:<name>` of
			generated content or the entity's own id. `entity.toItem()` is its spawner item carrying its state, and
			`entity.packUp()` drops that and removes it (no death): placing the item restores the state before
			`entitySpawned`.

			Build the model as a vanilla-style rig: `GeneratedContentApi.rig()` returns a `DynamicRigBuilder` shaped like
			`PartDefinition`/`CubeListBuilder`, and `GeneratedContentApi.rigModel(rig.build(), skin)` puts it on one skin
			(any size up to the texture limit; that size is the UV space). Units are vanilla entity-model pixels: 16 = 1 block,
			+Y down, y=24 is the ground, the front faces -Z, +X is the model's left. The model renders at true size, so the
			hitbox is just the physical box. `bone(id, parent)` (null parent = root) takes `pivot` and a degree `rotation`;
			`texOffs(u,v).addBox(x,y,z,w,h,d)` unwraps vanilla box UV (`2*(d+w)` by `d+h` pixels, nets must not overlap),
			`mirror()`/`inflate(f)` act as in vanilla, and `face(DynamicRigFace.FRONT,u0,v0,u1,v1)` overrides one face of the
			next box. Caps: 64 bones, 256 cubes, 128 channels, 16 states.

			Animate with `rotate`/`move`/`scale(bone, x, y, z)`: each axis is an expression or null. Rotation adds degrees,
			move adds pixels to the pivot, scale multiplies (0 hides the bone and its children). Expressions use numbers,
			`+ - * / %`, comparisons, `&& || !`, `c ? a : b`, and `sin cos` (degrees) `abs min max clamp lerp sqrt floor ceil
			round sign step smoothstep pulse(period,duty,x)`. Sources: `time` (s), `walk`, `walk_amount`, `idle`, `speed`,
			`vertical_speed` (blocks/s), `on_ground`, `in_water`, `ridden`, `attack`, `hurt`, `dying`, `head_yaw`,
			`head_pitch`, `aggressive` (1 while fighting), `day_time` (0..1, 0 at noon, 0.5 at midnight), and
			`state.<name>` for each `rig.state(name)`; behavior sets it with `state.setBoolean/setDouble` on the entity state
			and it syncs to clients.

			```java
			var rig = GeneratedContentApi.rig();
			rig.bone("body", null).pivot(0, 14, 0).texOffs(0, 0).addBox(-5, -4, -9, 10, 8, 18);
			rig.bone("head", "body").pivot(0, -3, -9).texOffs(0, 26).addBox(-3, -3, -6, 6, 6, 6);
			rig.bone("leg_fl", null).pivot(3, 18, -6).texOffs(40, 0).addBox(-1, 0, -1, 2, 6, 2);
			rig.bone("rotor", "body").pivot(0, -4, 0).texOffs(0, 40).addBox(-12, -1, -1, 24, 1, 2);
			rig.rotate("leg_fl", "cos(walk*38)*40*walk_amount", null, null)
			   .rotate("head", "head_pitch", "head_yaw", null)
			   .rotate("rotor", null, "state.engine_on * time * 1080", null).state("engine_on");
			DynamicEntityModel model = GeneratedContentApi.rigModel(rig.build(), skin);
			```

			`read_entity_reference` and any supplied native entity bundle list vanilla bones and boxes in exactly these terms;
			copy, adapt, or ignore them. `DynamicEntityModel.vanilla(profile, skin)` still reskins one of the nine animated
			vanilla profiles when that body plan fits as-is.

			## Vehicles

			Anything a player drives uses `DynamicEntityProperties.vehicle(width, height, health, armor, fireImmune, engineSound,
			hurtSound, breakSound, handling)`, not Live hooks. Handling is data, speeds in blocks/s and turns in degrees/s:
			`DynamicVehicleSpec.ground|boat(top, accel, turn)`, `submarine|hover(top, accel, turn, climb)`, or
			`plane(top, accel, turn, stallSpeed)`. Chain `withSeats(new DynamicVehicleSeat(right, up, forward), ...)` (the first seat
			pilots), `withFuel(capacity, burnPerSecond, Map.of(itemId, energyPerItem))` (ids may be `little_chemistry:<name>`
			generated fuels), `withRocket(true)` (thrust ignores thin air
			and reaches space), `withStepHeight`, `withGrip`, or `withFloats`. Mounting, sneak to dismount, smooth driving, breaking
			into its item with fuel kept, and the speed/fuel HUD are built in. WASD, jump, and sprint (down) drive; planes take W/S as
			throttle and steer by view. Extra behavior implements `com.yeyito.littlechemistry.behavior.VehicleBehavior`, whose server-side
			`vehicleTick(DynamicVehicleContext v)` runs every tick, piloted or parked (`pilot()` is null then), reads
			`input()` (V/B are `action1`/`action2`) and `throttle()`/`speed()`, and acts
			through `useEnergy(n)`, `setPower(0..8)`, `push(vec)`, `hud(text)`, and `state()`, whose values drive the rig's
			`state.<name>` animations (props, wheels, flaps). The model pitches and banks with the vehicle on its own.

			```java
			DynamicVehicleSpec.plane(45, 14, 100, 15).withFuel(400, 2, Map.of("minecraft:blaze_powder", 100.0))
			rig.rotate("prop", null, null, "state.prop").state("prop");
			// afterburner on V; the prop angle accumulates, so throttle changes never make it jump:
			public void vehicleTick(DynamicVehicleContext jet) {
			    jet.setPower(jet.input().action1() && jet.useEnergy(0.4) ? 2F : 1F);
			    jet.state().setDouble("prop", (jet.state().getDouble("prop", 0) + jet.throttle() * 50) % 360);
			}
			```

			A creature that belongs in the wild may spawn naturally or come with a lair: `reference/contracts/worldgen.md`.
			Swimming and flying styles, bosses, pets, breeding, and mounts (rideable creatures): `reference/contracts/creatures.md`.
			[[npc.md: A character players talk to (merchant, sage, guard): `reference/contracts/npc.md`.]]
			""");

	private static final Contract WORKSTATION = new Contract("reference/contracts/workstation.md", """
			# Generated workstation contract

			A workstation is a functional generated block with a non-null `DynamicWorkstationSpec`, never a decorative furnace or
			bench. Attach it through `GeneratedContentBuilder.workstation(...)`. Define at least one recipe-input slot, exactly one
			primary `OUTPUT`, and a `DynamicWorkstationUi` with exactly one `MAKE_RECIPE` button. Slot `emptySlotIcon` is the grey
			silhouette an empty slot shows: `minecraft:container/slot/<name>` (ingot, potion, brewing_fuel, redstone_dust,
			lapis_lazuli, quartz, diamond, emerald, amethyst_shard, dye, sword, pickaxe, axe, shovel, hoe, helmet,
			chestplate, leggings, boots, shield, saddle, banner, banner_pattern, ...), this engine's
			`little_chemistry_runtime:container/slot/fuel`, `bucket`, or `seeds`, any ID in
			`reference/vanilla/GUI_SPRITES.txt`, or null when none fits.
			Use `DynamicWorkstationSlot`'s shorter constructor for ordinary slots: input/fuel/catalyst items remain extractable,
			outputs reject insertion, and the engine's temporary invention lock still freezes the relevant recipe slots. Choose the
			full boolean constructor only for an intentional permanent slot rule, never to imitate processing lock behavior.
			Hoppers and pipes follow the vanilla furnace by default: the top fills non-fuel slots, sides and bottom fill FUEL
			slots with what burns or more of what they hold (all inputs when there are none), and extraction takes only
			OUTPUT/BYPRODUCT/STORAGE slots. Implement
			`WorkstationAutomationBehavior` only for a different rule (`side` is the face touched: UP for a hopper above),
			and never let a hopper below drain inputs or fuel.
			A station that suggests a trade (a gem-cutting table and its Gemcutter) can also be a villager job site with its own
			profession and trades (`progression.md`).

			A workstation that is an upgrade or variant of an existing one (crafted from it: an electric mortar from a stone
			mortar) shares that station's recipes: `spec.withRecipesFrom("stone_mortar")` with the parent's content name
			from existing/. Input slots match by id, then by role in order; when ids differ, map them explicitly with
			`withRecipesFrom(DynamicWorkstationParent.of("stone_mortar", Map.of("hopper", "material")))` (this slot -> the
			parent's). Every recipe the parent has (and gets later) then works here with the same result and no AI call, the
			recipe viewer lists them here, and recipes invented here see the parent's for consistency; new inputs still get
			their own recipes, and a recipe this station already has keeps its result. Keep slot ids and recipeData field names the same as the parent's where the process is alike.

			Implement deterministic capture/ingredient use in `WorkstationBehavior.createWorkstationRecipe` and placement-local
			processing, progress, fuel, and state in `WorkstationTickBehavior.workstationTick`; the behavior entry implements both.
			One behavior instance serves every placed workstation: keep state in the context, and declare only static final
			primitive/String constants as fields. State timing in Minecraft ticks in `processDescription` (it must contain
			"ticks"), third-person declarative output character/balance in `recipePolicy`,
			and bounded recipe fields in the closed `recipeDataSchema`. Future recipe `aiContext` is descriptive and excluded from
			cache identity: every contextual value that can affect output identity, count, recipe data, visuals, properties, or
			behavior must be represented in deterministic `cacheDiscriminator`; the engine supplies `visualReferenceDigest` for
			automatic ingredient artwork. Read `DynamicWorkstationSpec`, its slot/UI records, `WorkstationBehavior`,
			`WorkstationTickBehavior`, `DynamicWorkstationContext`, and `WorkstationRecipeRequest` source.

			Explicitly provide `DynamicWorkstationParticles` with separate inventing and ready-to-take effects. Each uses any option-free
			vanilla particle name (`flame`, `lava`, `soul_fire_flame`, ...) or `custom:<id>` from the generated particle library; the engine emits them at native AI-table
			cadence. `GeneratedContentApi.workstationParticle(...)` supplies the standard motion profile.

			Author a visibly distinct `<baseTextureId>_active` model texture. The engine selects `active` while inventory or
			processing is present; behavior may use `DynamicWorkstationContext.state()` for additional synchronized state. The engine
			already supplies persistent inventory, the generic screen, recipe locking/cache and transactions, opening, automation,
			and the `AI Workstation` tooltip marker—use those native capabilities rather than imitating them. Comparators read its
			fullness; `context.state()` drives redstone like any block, and fire, placement, and mining-tier rules are the
			block ones (`reference/contracts/block.md`; fireproof unless it opts in, then burning drops its contents). A workstation whose
			footprint or collision truly changes may also use the general `DynamicBlockAssembly`; inspect its three record sources.
			Moving parts: `reference/contracts/block-rig.md`. Its own working sound (a grinder's motor, a press's thud, a
			bubbling still) when vanilla's would sound borrowed: `reference/contracts/sounds.md`. Sliders, toggles, readouts,
			lists, and pictures on its screen:
			`DynamicWorkstationUi.withWidgets` (`reference/contracts/screens.md`).
			A workstation that runs on charge, takes or outputs fluids, or is fed by pipes and belts reads
			`reference/contracts/transport.md`.
			""");

	private static final Contract PROJECTILE = new Contract("reference/contracts/projectile-weapon.md", """
			# Projectile-weapon contract

			Use ordinary item kind with held type `BOW` or `CROSSBOW`. Look at the matching vanilla state family with `read_texture`
			for its animation progression, then draw this weapon's own frames.
			Attach `DynamicItemVisuals`; bows provide distinct `pulling_0..2`, and crossbows additionally provide `charged` and
			`charged_firework` when those states can occur.

			Choose mechanics rather than assuming them. A null projectile spec preserves legacy vanilla behavior;
			`DynamicProjectileWeaponSpec.nativeBow/nativeCrossbow` is the good native default, with optional synchronized item/tag/
			dynamic-content ammunition overrides. Native mechanics may still transform shots through `ProjectileCreatedBehavior`
			using helpers such as `context.replacement(...)` or `context.firework(...)`, and react through
			`ProjectileImpactBehavior`. Select `CUSTOM` when the concept should own use, charge/release, ammunition,
			consumption, durability, sounds, or firing. `UseAirBehavior`, `ProjectileWeaponUseTickBehavior`, and
			`ProjectileWeaponReleaseBehavior` receive live server context with explicit consume, damage, mark, and launch helpers;
			ordinary Minecraft APIs remain available. Defaults are conveniences, not restrictions—implement the interaction naturally
			promised by the recipe. A 3D model in hand may read `pull`, `charged`, and `using`:
			`reference/contracts/held-model.md`. Scope zoom, recoil shake, impact flashes: `reference/contracts/screen-fx.md`.
			A weapon that is not a plain bow (a coilgun, a blowgun, a harpoon) may sound like itself when it charges and
			fires: `reference/contracts/sounds.md`.
			""");

	private static final Contract STORAGE = new Contract("reference/contracts/storage.md", """
			# Native generated-storage contract

			Attach `new DynamicStorageSpec(rows)` through `GeneratedContentBuilder.storage(...)` to an ordinary block or a
			regular-held, max-stack-one item. Select storage when opening/carrying or accessing an inventory is the concept's primary
			interaction; do not replace it with an unrelated passive effect. The engine supplies persistence, native chest menus,
			nesting protection, drops, presentation, and a storage tooltip, so generated behavior must not hand-roll a menu.

			`new DynamicStorageSpec(rows)` gently rejects container-bearing items at the slot boundary. Use the explicit immutable
			constructor `new DynamicStorageSpec(rows, true)` only when intentional nesting is coherent and safe. A storage block that
			keeps its items when mined (shulker box) implements `KeepContentsBehavior`; the engine also drops it packed when a
			creative player breaks it and keeps packed ones out of shulker boxes and bundles. A storage block must
			author a distinct `<baseTextureId>_open` model texture; the engine selects `open` while viewed. Do not fake opening with
			sounds. A `UsePlacedBlockBehavior` runs before the inventory opens (waxing, dials, sneak actions); PASS opens it.
			Filters and sorters compare stacks with `DynamicContentObjects.sameItem(a, b)` or `ItemStack.isSameItem`, never
			`a.getItem() == b.getItem()`/`a.is(b.getItem())`, which match any two inventions sharing a carrier item.
			Block storage is fireproof unless it opts into `withFlammability` (then burning drops its contents); fire,
			placement, and mining-tier rules are in `reference/contracts/block.md`.
			If opening changes physical geometry or the object spans cells, block storage may use the general
			`DynamicBlockAssembly`; inspect its three record sources. A lid that opens can be a rig reading `opened`:
			`reference/contracts/block-rig.md`. A storage item may add a 3D model in hand:
			`reference/contracts/held-model.md`.
			""");

	private static final Contract FLUID = new Contract("reference/contracts/fluid.md", """
			# Fluid contract

			A real liquid: the result is its bucket (an ordinary item with maxStack 1, e.g. "Bucket of Molten Iron"), and
			`GeneratedContentBuilder.fluid(DynamicFluidSpec)` makes using it place a source that spreads and flows like water or
			lava, that an empty vanilla bucket picks back up, that entities swim in, and that renders with its own animated
			artwork, fog, and light. The engine binds it to one of a fixed pool of fluid carriers: no `slot`, registry, or
			client code is yours to write. The 16x16 bucket icon is the item texture; draw it from `read_texture`'s
			`item/water_bucket` or `item/lava_bucket` with this liquid in it.

			Build the spec from `DynamicFluidSpec.water(stillFrames)` or `.lava(stillFrames)` and refine with `with...`:
			- Artwork: `still` is 1-32 frames of 16x16, the surface seen from above, tiled once per block; animate it (ripples,
			  glow pulses, slow churn) with `withAnimation(ticksPerFrame)`. `withFlowing(frames)` takes 32x32 frames drawn on
			  moving and falling liquid with the flow running down the image (like `block/water_flow`); leave it empty to
			  scroll the first still frame. Alpha is real translucency (water ~180, lava opaque); `withTint(argb)` multiplies
			  every frame. Read `block/water_still`, `block/lava_still`, and their `_flow` textures before drawing.
			- `withFog(rgb, blocks)`: colour and visibility while the camera is inside (water 48+, murky 8, lava 1).
			- `withLight(0-15)`.
			- `withPhysics(viscosity 0-1, density kg/m3)`: viscosity is drag (water 0, honey 0.8); density decides floating:
			  bodies (~1060) float at the surface of denser fluids and sink in lighter ones, a lighter fluid spreads over a
			  denser one instead of sinking into it, and a denser one falling onto it replaces it (water 1000, lava 3100).
			- `withFlow(tickDelay, dropOff, slopeFindDistance, infinite)`: water is (5, 1, 4, true) and runs 7 blocks; lava
			  (30, 2, 2, false) runs 3; dropOff 3 runs 2 and 4 runs 1.
			- `withEffects(temperature, damage, drowns, extinguishes)`: `HOT` sets entities on fire, lights flammable blocks
			  nearby, and its damage is lava damage (fire resistance protects); `COLD` freezes like powder snow; `damage` is
			  per hit every half second.
			- `withSound(WATER|LAVA)` for bucket and ambient sounds; `withParticle("lava")` for an occasional surface particle.
			- `withContacts(new DynamicFluidContact("water", "minecraft:obsidian", "minecraft:cobblestone"), ...)`: what this
			  fluid's source and flowing blocks turn into when water, lava, or another generated fluid (its bucket's content
			  name) touches them from above or beside, or when this fluid flows down into that one.

			Use behavior for what data cannot say (`DynamicFluidContext` gives the level, position, fluid state, definition,
			and `setBlock`): `FluidEntityInsideBehavior.fluidEntityInside` runs once per tick per entity inside (effects,
			buoyancy tricks, dissolving dropped items), `FluidContactBehavior.fluidContact` decides a reaction with any other
			fluid that no contact rule covers (return the block this fluid becomes, or null), and
			`FluidRandomTickBehavior.fluidRandomTick` drives slow change such as cooling into a solid or evaporating. Emptying
			and filling the bucket are engine-owned; do not implement `UseAirBehavior` or `UseOnBlockBehavior`. `preview`
			draws a small pool with a stream falling off its edge, and the still and flowing frames. A liquid that afflicts or
			empowers what bathes in it may invent that status effect: `reference/contracts/effects.md`. How the view looks from
			inside it beyond fog colour and distance (blur, distortion, an overlay): `reference/contracts/screen-fx.md`.
			""");

	static final String EFFECTS_CONTRACT_PATH = "reference/contracts/effects.md";

	private static final Contract EFFECTS = new Contract(EFFECTS_CONTRACT_PATH, """
			# Invented status effects and potions (cross-cutting)

			Any result (food, drink, fluid bucket, armor, weapon, block, workstation, entity, brewing ingredient) may own up to 4
			new status effects and 8 potion types, when no vanilla effect says what the concept does ("Quicksilver
			Poisoning", "Clockwork Haste", "Featherweight"). They are real Minecraft effects and potions: an icon in the HUD
			and inventory, particles, `/effect give @s little_chemistry:<id>`, milk cures them, they save with the entity,
			and its potions brew in a real brewing stand as drinkable, splash, and lingering bottles and tipped arrows. The
			engine binds each to a pre-registered carrier: no slot, registry, or client code is yours to write. Prefer a
			vanilla effect (`minecraft:poison`, `minecraft:speed`) when one already fits.[[modifiers.md:  An effect that should
			act (on hit, when hurt, every few seconds: heal, freeze, explode, ...) or a lasting named trait on a mob, player,
			or item ("Vampiric", "Sharp") reads `reference/contracts/modifiers.md`.]]

			Effects: `builder.effect(DynamicEffectSpec.harmful|beneficial|neutral(id, "Display Name", 0xRRGGBB, icon))` and
			refine with `with...`:
			- `id` is `[a-z][a-z0-9_]{0,47}`, unique in the world (`existing/` lists ids already taken). Other content and
			  commands name it `little_chemistry:<id>`.
			- `icon` is an 18x18 status icon (`DynamicTextureSpec.fromPng("textures/<id>/effect.png")`; a 9x9 one is drawn
			  doubled). Vanilla's are a bold single symbol with a dark 1-px outline on a transparent background, centred,
			  readable at 18 px (speed: a running boot; poison: a green drop); the HUD draws it in a small grey square.
			- `color` tints the swirl particles and, blended over the effects, the potion liquid. `withParticle("flame")` or
			  `withParticle("custom:<id>")` (this content's particles) replaces the swirl.
			- `withAttribute(attribute, amount, operation)`: any registered attribute while active, amount x (amplifier + 1):
			  `scale` (add_multiplied_base -0.5 halves size), `gravity` (base 0.08; add_multiplied_base -0.5 floats),
			  `movement_speed` (add_multiplied_total 0.2 = +20%/level), `attack_damage`, `attack_speed`, `armor`,
			  `armor_toughness`, `max_health`, `jump_strength`, `step_height`, `safe_fall_distance`, `fall_damage_multiplier`,
			  `knockback_resistance`, `block_interaction_range`, `entity_interaction_range`, `block_break_speed`,
			  `mining_efficiency`, `oxygen_bonus`, `water_movement_efficiency`, `burning_time`, `luck`, ...
			- `withPulse(health, lethal)` + `withTickInterval(ticks)`: health change every interval, x (amplifier + 1); positive
			  heals, negative is magic damage (poison is -1 every 25 ticks; it stops at half a heart unless `lethal`).
			- `asInstant()`: no duration, applies once when drunk or splashed (like Instant Health).
			Behavior hooks (implement on `GeneratedBehaviorImpl`; `effect.id()` says which effect): `EffectTickBehavior`
			(`boolean effectTick(DynamicEffectContext)`, every tick interval; return false to end it), `EffectStartedBehavior`,
			`EffectEndedBehavior` (expired, cured, or `died`), `EffectHurtBehavior` (`float effectHurt(effect, source, damage)`:
			return the damage the affected entity takes) and `EffectAttackBehavior` (`float effectAttack(effect, target, source,
			damage)`: return the damage it deals). For anything wider (flight, blocks reacting, AI targeting), add a live feature
			that checks `DynamicEffects.has(entity, "<id>")`.

			Applying effects: food lists them like vanilla ones, `new DynamicFoodEffect(Identifier.parse(
			"little_chemistry:<id>"), seconds, amplifier, probability, false, true, true)`. From any behavior (fluid inside,
			armor inventoryTick, weapon postHurtEnemy, workstation, entity): `DynamicEffects.apply(living, "<id>", ticks,
			amplifier)`; also `has`, `amplifier`, `duration`, `remove`, `instance`, `potionStack(id, Items.SPLASH_POTION)`.

			Potions: `builder.potion(DynamicPotionSpec.of(id, "Clockwork Haste", new DynamicPotionEffect("<effect id>" or
			"minecraft:speed", ticks, amplifier), ...).brewedFrom("minecraft:awkward", "little_chemistry:<this content's
			name>"))`. Bottles read "Potion of <name>", "Splash Potion of <name>", "Lingering Potion of <name>", "Arrow of
			<name>". `brewedFrom(base, reagent)`: base is a potion id (`minecraft:awkward`, `minecraft:water`,
			`minecraft:mundane`, `minecraft:thick`, any vanilla potion, or another invented potion's id) and the reagent an
			item id or `little_chemistry:<content name>`; it works for all three bottle kinds, and gunpowder / dragon's breath
			convert invented potions like vanilla's. Add longer or stronger versions as separate potions with the same name
			brewed from this one with `minecraft:redstone` / `minecraft:glowstone_dust` (vanilla: 3:00 -> 8:00, level I ->
			II at half duration). Colour blends the effects' colours; `withColor(rgb)` overrides it. A brewing ingredient that
			exists to make a potion is an ordinary item that declares the potion with itself as the reagent.

			`preview` writes `effects.png`: each icon at real size and enlarged, the HUD square and inventory row, and each
			potion's drinkable, splash, and lingering bottles and arrow in its colour. `verify` checks ids, icons, attributes,
			particles, effect and potion references, recipe bases and reagents, and free carriers.
			""");

	private static final Contract ENCHANTMENT = new Contract("reference/contracts/enchantment.md", """
			# Enchantment contract

			A real enchantment: the result is its tome (an ordinary item with maxStack 1, e.g. "Tome of Magnetism"), and
			`GeneratedContentBuilder.enchantment(DynamicEnchantmentSpec)` defines the enchantment itself. The engine binds it to
			one of a fixed pool of enchantment carriers (no `slot`, registry, datapack, or client code is yours to write), so
			at once and for every player it is offered by the enchanting table, appears on librarian enchanted books and
			random loot, combines on anvils, and shows "<name> <level>" in tooltips. The tome works exactly like an enchanted
			book holding the enchantment at `bookLevel` (anvil it onto an item or a book; it glints). The 16x16 icon is the
			tome's; draw a book (`read_texture` `item/enchanted_book`, `item/book`) themed to the enchantment.

			Build the spec with `DynamicEnchantmentSpec.of(name, maxLevel, supportedItems, slots)` and refine with `with...`:
			- `name` is the enchantment's own name ("Magnetism"), no level or "Tome of". `maxLevel` 1-10.
			- Item targets (strings): vanilla item tags `#minecraft:enchantable/sword|sharp_weapon|weapon|melee_weapon|mining|
			  mining_loot|durability|armor|head_armor|chest_armor|leg_armor|foot_armor|bow|crossbow|trident|mace|fishing|
			  vanishing|equippable` or any vanilla item tag (`#minecraft:swords`, `#minecraft:foot_armor`); generated items answer
			  vanilla tags themselves (generated swords, tools, bows, crossbows, and armor, plus tags an item declares in
			  `ITEM_TAGS`), vanilla items `minecraft:shears`, or one generated item `little_chemistry:<content name>`.
			  `supportedItems` is where anvils may put it; `withPrimaryItems(...)` narrows what the table offers it for.
			- `slots`: equipment slot groups where its effects and hooks are live: `mainhand`, `offhand`, `hand`, `head`,
			  `chest`, `legs`, `feet`, `armor`, `body`, `any`. Weapons and tools use `mainhand`; armor uses its piece or `armor`.
			- Rarity: `withWeight(w)`: vanilla common 10 (Sharpness), uncommon 5 (Fire Aspect), rare 2 (Infinity), very rare 1.
			- Enchanting power: `withCosts(minBase, minPerLevel, maxBase, maxPerLevel)`: level L rolls when the table's
			  modified power is between minBase+minPer*(L-1) and maxBase+maxPer*(L-1). A level-30 table gives power about 26-43
			  for iron tools (26-36 for books), a level-1 option about 2-9. Sharpness is (1,11,21,11), Fire Aspect (10,20,60,20), Mending (25,25,75,25).
			  Defaults: (5,10,55,10). `withAnvilCost(n)`: vanilla 1 (common) to 8 (very rare).
			- Availability: by default offered by the table, librarians, and random loot. `asTreasure()` keeps it out of the
			  table (loot, librarians, and the tome only; double trade price) like Mending. `asCurse()` makes it a curse: red
			  name, the grindstone keeps it; vanilla curses are `asCurse().asTreasure()` with weight 1. `withAvailability(table,
			  librarianTrades, loot)` sets the three directly. `withTags(...)` joins other existing enchantment tags (e.g.
			  `minecraft:smelts_loot`, `minecraft:prevents_ice_melting`, `minecraft:exclusive_set/damage`).
			- `withExclusive(...)`: enchantments it cannot share an item with: vanilla ids (`minecraft:mending`), tags
			  (`#minecraft:exclusive_set/damage`, `/armor`, `/mining`, `/bow`, `/crossbow`, `/riptide`, `/boots`), or another
			  generated tome (`little_chemistry:<its content name>`).
			- `withBookLevel(n)`: the level stored in this tome (default 1).
			- Effects: `withEffects(json)` takes the vanilla datapack `effects` object, exactly as in
			  `data/minecraft/enchantment/*.json`; every vanilla enchantment is written as JSON under
			  `reference/enchantments/` when you call `contract`: read similar ones first. Components: `damage`,
			  `damage_protection`, `damage_immunity`, `smash_damage_per_fallen_block`, `knockback`, `armor_effectiveness`,
			  `post_attack` (with `enchanted`/`affected`: attacker|victim|damaging_entity), `post_piercing_attack`,
			  `hit_block`, `item_damage`, `equipment_drops`, `location_changed`, `tick`, `ammo_use`, `projectile_piercing`,
			  `projectile_spawned`, `projectile_spread`, `projectile_count`, `trident_return_acceleration`,
			  `fishing_time_reduction`, `fishing_luck_bonus`, `block_experience`, `mob_experience`, `repair_with_xp`,
			  `attributes` (modifier ids must be unique, e.g. `little_chemistry:enchantment.<content name>`),
			  `crossbow_charge_time`, `crossbow_charging_sounds`, `trident_sound`, `prevent_equipment_drop`,
			  `prevent_armor_change`, `trident_spin_attack_strength`. Entity effects include `apply_mob_effect`,
			  `damage_entity`, `ignite`, `explode`, `apply_impulse`, `apply_exhaustion`, `play_sound`, `replace_block`,
			  `replace_disk`, `set_block_properties`, `spawn_particles`, `summon_entity`, `change_item_damage`, `all_of`;
			  values use level-based amounts (`{"type":"minecraft:linear","base":1,"per_level_above_first":0.5}`) and
			  conditions are loot predicates (`requirements`). Prefer these: they are vanilla-exact and cost nothing extra.

			Use behavior for what effect components cannot say. `DynamicEnchantmentContext` gives the level, the enchanted
			stack, its enchantment level, the slot, the owner (holder/wearer), the tome definition, and `damageItem(n)`:
			- `EnchantmentTickBehavior.enchantmentTick`: every server tick while an entity has it in one of its slots
			  (pulling items, auras, regeneration; keep it cheap, e.g. act every 5-20 ticks with `level.getGameTime()`).
			- `EnchantmentAttackBehavior.enchantmentAttack(ctx, victim, source)`: after a melee hit with it.
			- `EnchantmentHurtBehavior.enchantmentHurt(ctx, source, damage)`: after its wearer/holder takes damage.
			- `EnchantmentBlockBrokenBehavior.enchantmentBlockBroken(ctx, pos, state)`: after a player breaks a block with it.
			- `EnchantmentProjectileHitBehavior.enchantmentProjectileHit(ctx, projectile, hit)`: when an arrow, bolt, or
			  trident fired from the enchanted weapon hits an entity or block.
			These callbacks receive the enchanted item, not the tome; the tome's own item callbacks are unusual. Effects and
			hooks scale with `ctx.enchantmentLevel()`; keep every level meaningful up to `maxLevel`.

			`preview` draws the tome with its glint, the tome's and an enchanted target's tooltips, and a table of which
			enchanting-table levels can roll each level. `verify` decodes the effects with the game's own codecs and checks
			every item target, tag, and exclusive entry.
			""");

	private static final Contract PARTICLES = new Contract("reference/contracts/particles.md", """
			# Optional custom-particle contract

			Particles support a real interaction; they never replace the gameplay the recipe promises. Prefer an appropriate
			vanilla particle when one already communicates the effect. Define custom particles only when distinct authored pixel
			art or animation materially expresses the concept.

			Attach the bounded library through `GeneratedContentBuilder.particles(List<DynamicParticleDefinition>)`. Author each
			`DynamicParticleFrame` from a texture like any other (e.g. `DynamicTextureSpec.fromPng`);
			`GeneratedContentApi.particleFrame(...)` computes the exact hash. Read `DynamicParticleDefinition` and
			`DynamicParticleFrame` source for the current limits and motion/render fields.

			Emit custom particles only from server behavior through the budgeted `DynamicParticles.spawn(...)` API, passing the
			live context definition and a literal local particle ID declared by the generated content. Choose bounded event-driven
			bursts or restrained cadence; do not hand-roll particle packets or substitute ambient spam for meaningful behavior.
			Blocks may also reference `custom:<id>` from `DynamicParticleEmitter`, and workstation lifecycle effects may reference
			`custom:<id>` from `DynamicWorkstationParticles`.
			""");


	private static final Contract SOUNDS = new Contract(SOUNDS_CONTRACT_PATH, """
			# Optional custom-sound contract

			Give a result its own sounds when they express it: a machine's running loop, a creature's calls, an
			instrument's or music box's melody, a disc's song, an engine, a weapon's or tool's signature action (a
			coilgun's charge whine and crack, an electric blade's zap). Vanilla sounds (`minecraft:...`) stay right for
			anything ordinary (a pickaxe, a crate, an ingot) and wherever one already is the thing's sound. Each sound is a synthesis recipe in `sounds/<id>/<name>.json`; every client renders it to audio
			in the background (no resource files) and plays it through Minecraft's sound engine: positional, attenuated by
			distance, under its volume slider, with a subtitle. Attach the library with
			`builder.sounds(DynamicSound.fromJson("sounds/<id>/hum.json"), ...)`: up to 12 sounds, 360 s in total.
			`preview` renders every sound to `preview/sound_<name>.wav` plus a `.png` (waveform, spectrogram with the pitch
			track, onsets) and a numeric report (loudness over time, attack, spectrum bands, the pitches heard as note names,
			loop seam); Read the PNG and report and fix what is off. `verify` renders each recipe and checks length, size,
			and CPU cost.

			## File
			```json
			{"id": "running", "subtitle": "Steam engine chugs", "category": "block", "range": 20,
			 "roles": ["block.loop"], "when": "running",
			 "duration": 1.2, "loop": true, "seed": 1, "peak": 0.9,
			 "voices": [
			   {"comment": "exhaust chuffs", "wave": "pink", "gain": 2.0,
			    "filter": {"type": "lowpass", "cutoff": [[0, 2500], [0.18, 400]], "q": 1.2},
			    "env": {"attack": 0.008, "decay": 0.17, "sustain": 0, "release": 0.05},
			    "repeat": {"every": 0.3, "count": 4, "gainJitter": 0.25, "jitter": 0.01}},
			   {"comment": "boiler rumble", "wave": "saw", "freq": 55, "gain": 0.12,
			    "filter": {"type": "lowpass", "cutoff": 180}, "tremolo": {"rate": 3.33, "depth": 0.5}},
			   {"comment": "piston clank", "wave": "sine", "freq": 620, "gain": 0.22,
			    "fm": {"ratio": 2.76, "index": [[0, 4], [0.08, 0.5]]},
			    "env": {"attack": 0.001, "decay": 0.12, "sustain": 0},
			    "repeat": {"every": 0.6, "count": 2, "pitchJitter": 0.3}}],
			 "reverb": {"room": 0.3, "damp": 0.5, "mix": 0.15}}
			```
			- `id` `[a-z][a-z0-9_]{0,31}`; `subtitle` up to 60 chars; `category` block|hostile|neutral|player|ambient|
			  weather|record|music|voice (which volume slider; default block, jukebox songs record); `range` in blocks
			  (default 16, jukebox 64).
			- `duration` seconds: up to 30, or 180 for music/record categories and jukebox songs. `loop: true` renders a
			  seamless loop: tails wrap around, and voices that span the whole loop (no `at`, `length`, `repeat`, `notes`)
			  are drones whose frequency, FM, vibrato and tremolo rates are fitted to whole cycles (their `env` is ignored).
			- `peak` (0.05-1, default 0.9) is the final normalized peak; voice gains are relative to each other.
			- `echo` {delay s, feedback 0-0.95, mix} and `reverb` {room, damp, mix 0-1} act on the mix.

			## Voices (up to 32, summed)
			- `wave`: sine, triangle, saw, square, pulse (`width` 0.01-0.99), harmonics (`harmonics`: up to 32 partial
			  amplitudes -1..1, partial n at n times freq), noise (white), pink, brown, crackle (random clicks, `freq` = clicks
			  per second, default 40).
			- `freq` Hz (tonal voices need it or `notes`); `pitch` semitone offset; `vibrato` {rate Hz, depth semitones};
			  `fm` {ratio, index, wave}: phase modulation by a modulator at ratio x freq (bells, metal, growls); `tremolo`
			  {rate Hz, depth 0-1}; `drive` 0-1 soft clipping.
			- `at` start (s, default 0); `length` (s, default to the end, or one `every` when repeating).
			- `env` {attack, decay, sustain 0-1, release} (default 0.005/0/1/0.03) or a gain curve `[[t, v], ...]`; with
			  sustain 0 the voice ends after attack + decay.
			- `gain` (default 0.5); `filter` {type lowpass|highpass|bandpass|notch, cutoff Hz, q (default 0.707)}.
			- Any of `freq`, `pitch`, `gain`, `width`, `fm.index`, `filter.cutoff` may be a curve `[[t, v], ...]`:
			  piecewise linear over each play's own time in seconds, holding the last value (glides, sweeps, swells).
			- `repeat` {every s, count, jitter s, pitchJitter semitones, gainJitter 0-1}: replays the voice (footsteps,
			  chuffs, ticks, rain); jitters are seeded by `seed`, so the result is identical everywhere.
			- `notes` plays a melody instead of `freq`: tokens `PITCH[:BEATS][@VELOCITY]` separated by spaces, e.g.
			  `"E5:0.5 G5:0.5 C6:1@0.8 r:0.5 C4+E4+G4:2 | ..."`. Note names have octaves (C4 is middle C, `F#5`, `Bb3`),
			  `+` makes a chord, `r` rests, BEATS are quarter notes (`0.5`, `1/3`, default 1), `|` is ignored. With `tempo`
			  (BPM, default 120), `legato` (0.05-1 of each note sounding, default 0.9), and `transpose` (semitones). `env`
			  shapes every note; give each instrument its own voice (melody, bass, percussion via noise voices with notes).
			Craft with intent: pitched voices for calls and melodies, filtered noise for steam, wind, fire and impacts, FM
			for bells and metal, slow LFOs and curves for life. Keep one-shots short and loops 1-4 s unless music.

			## Roles: sounds the engine plays by itself
			A sound with `roles` replaces the vanilla sound the engine would use for that event; each role is filled by
			at most one sound. Loop roles need `"loop": true` and fade in and out as they start and stop.
			%ROLES%
			`when` (loop roles only) limits a loop: on a block, a generated-state key that is true or non-zero (`"running"`)
			or `"key=value"`, set from behavior with `DynamicBlockEntity.setGeneratedState(key, value)` (a workstation with
			`_active` textures has `visual=active` while it works); on an entity, a rig state that is non-zero; on an item,
			`"using"`. Without it the loop always plays.

			## Playing from behavior
			`com.yeyito.littlechemistry.sound.DynamicSounds`, on the server (all nearby players hear it) or the client
			(only that player): `play(level, x, y, z, definition, "clank", volume, pitch)`, `play(level, pos, ...)`,
			`play(entity, definition, "roar", volume, pitch)` (follows the entity), and sustained sounds
			`loop(entity|level+pos, definition, "hum", volume, pitch)` / `stopLoop(...)`. Call `loop` again each tick or at
			least every second to keep it going and to change its volume or pitch; it stops by itself about 1.5 s after the
			last call or when the entity or block is gone. A sound is this result's id (`"hum"`), another result's
			(`"steam_engine/hum"`), or for one-shots any registered sound (`"minecraft:block.anvil.land"`). Volume 0-4
			(above 1 only widens the range), pitch 0.5-2. `exists(definition, "hum")` checks one; missing sounds are
			skipped with one warning.
			""".replace("%ROLES%", soundRoles()));

	private static String soundRoles() {
		StringBuilder roles = new StringBuilder();
		for (com.yeyito.littlechemistry.sound.DynamicSoundRole role
				: com.yeyito.littlechemistry.sound.DynamicSoundRole.values()) {
			roles.append("- `").append(role.serializedName()).append("` (").append(role.kinds())
					.append(role.requiresLoop() ? ", loop" : "").append("): ").append(role.description()).append('\n');
		}
		return roles.toString().stripTrailing();
	}

	private static final Contract LIVE = new Contract(LIVE_CONTRACT_PATH, """
			# Live features: change the game itself

			Content callbacks only fire for this content's own stack, block, or entity. When the concept naturally changes how
			the game works (movement, physics, combat, mobs, world generation, rendering, HUD, controls, other blocks and items,
			rules, events), make `GeneratedBehaviorImpl` also implement `com.yeyito.littlechemistry.behavior.LiveFeature`:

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

			`enable` runs once per game process while the content exists in the world: in single-player on the integrated
			host (client and server share one process, so both `live.isClient()` and `live.isServer()` are true), on a
			dedicated server, and on every remote multiplayer client (where `live.server()` is null). It runs immediately when
			the content is invented, with no restart or loading screen, and everything it registers is removed automatically
			when the content is deleted or replaced. Only register in `enable`; change the world inside callbacks. The behavior
			object is a shared singleton: keep per-player/per-entity state in maps keyed by UUID, in entities/stacks, or in
			`live.data()`.

			Hooks (`live.hook(className, methodName[, jvmDescriptor])` or `live.hook(Class, methodName)`) patch the real method
			body in the running JVM. All overloads with that name are hooked unless a descriptor such as
			`"(Lnet/minecraft/world/item/ItemStack;)Z"` selects one. The method must be declared (with a body) by that exact
			class: to change an inherited method, hook the class that declares it and test `call.self()`'s type; overrides in
			subclasses that do not call super are separate bodies. Handlers receive a `HookCall`:
			`self()`, `arg(i)`/`setArg(i, v)` (boxed primitives), `cancel(value)`/`cancel()` to skip the original body,
			`returnValue()`/`setReturnValue(v)` in `after`. `replace(call -> value)` swaps the body. Hooks are process-wide: a
			shared class such as `Entity` runs on both the client and server threads in single-player, so check
			`level().isClientSide()` (or `self instanceof ServerPlayer`) to act on the right side. Keep handlers on hot paths
			(ticks, rendering, movement) cheap and return early when they do not apply. Handlers run only on the server
			thread and the client render thread; calls from background threads (chunk generation, saving, lighting,
			networking) skip them, because world access there deadlocks the server; so do calls made while chunks unload or save. Add `.anyThread()` before
			registering only for handlers that never touch the world, or that must change world generation itself. Handler exceptions are caught and
			logged; a feature that keeps failing is switched off, so write defensive code instead of relying on that. A value
			whose type does not fit the method (`cancel`, `setReturnValue`, `setArg`) is dropped and reported the same way.

			Choose real authority: change server state on the server (`ServerPlayer`, `ServerLevel`) and let vanilla sync it;
			client-predicted things such as the local player's own movement must change on the client (`LocalPlayer`, or the
			shared `LivingEntity`/`Player` method running client-side) because the server accepts the client's movement. Use
			`client().sendToServer(channel, tag)` with `live.onClientMessage(channel, (player, tag) -> …)` for client-detected
			input that needs server authority, and `sendToClient`/`sendToAllClients` with `client().onServerMessage` for the
			reverse.

			For this content's own stacks use `live.onStackCreated(stack -> stack.set(…))` (every new stack, both sides) and
			`live.tooltip((stack, lines, advanced) -> lines.accept(…))` (tooltip lines computed from the stack each time it
			shows) rather than hooking Little Chemistry's classes. Private and protected game members can be used directly.

			Time effects (freeze, slow, haste) use local time, never hooks on the game's tick methods:
			`live.timeArea(level, aabb, rate)`, `live.timeAround(entity, radius, rate)` (moves with it, the anchor is
			exempt) or `live.timeFor(entity, rate)` return a `TimeField`; rate 0 freezes, 0.5 halves, up to 10 speeds up.
			It covers entities, block entities and random ticks (scheduled ticks only pause), skips players unless
			`includePlayers(true)`, syncs to clients, and lasts until `close()`, the feature's disable, or the entity's end.

			Content that is not a live feature (a block, entity, effect, or item with only ordinary callbacks) reaches the
			same `Live` from any server-side callback with `Live.of(definition)` (or `Live.of("name")`): time fields,
			`schedule`, `data()`/`markDirty()`, `onDisable`, `log`, and the helpers above, all ended when the content is
			replaced or deleted. Keep what it returns (a `TimeField` per block position, closed when the block breaks)
			instead of making a new one every tick. Registrations (`hook`, `onServerTick`, `command`, `onClientMessage`,
			`onStackCreated`, `tooltip`, `client()`) throw there: implement `LiveFeature` and make them once in `enable`.

			Other registrations: `live.onServerTick(server -> …)`, `live.schedule(ticks, task)`, `live.command(Commands.literal(…))`,
			`live.onDisable(cleanup)`, `live.data()` + `live.markDirty()` for persistent world state, and on clients
			`live.client()`: `onTick`, `onKeyPress(key, …)`/`isKeyDown(key)` with SDL scancodes from
			`com.mojang.blaze3d.platform.InputConstants.KEY_*` (26.3 uses SDL, never GLFW codes), and
			`hud((GuiGraphicsExtractor graphics, DeltaTracker delta) -> …)`. Guard client registrations with
			`if (live.isClient())`. A dedicated server has no client classes (`net.minecraft.client.*`, `com.mojang.blaze3d.*`)
			yet loads `GeneratedBehaviorImpl`, so call client code from that branch into a nested class (`static final class
			Client { static void register(Live live) {…} }`); its code, signatures, and lambdas may use client types freely. Helpers for this content: `is(stack)`, `createStack(n)`,
			`isWearing(entity)`, `isHolding(entity)`, `isPlacedAt(level, pos)`, `name()`, `contentId()`, `log(message)`.

			Exact `Live`, `Hook`, `HookCall`, and `ClientLive` signatures end this file. Read the exact Minecraft method you
			hook first: decompile its class with `class_source` and
			Grep for callers to find the right body. `verify` dry-runs `enable` and resolves every hook target, so misspelled
			classes/methods are reported before anything is attached. The item, block, or entity still has to be a real,
			coherent result of the recipe; the live feature is how that result changes the world.
			""");

	private static final Contract ABILITIES = new Contract(ABILITIES_CONTRACT_PATH, """
			# Abilities, meters, keybinds, and HUD (optional, any result)

			Any item, armor piece, block, or entity may give players named abilities, per-player meters, and built-in HUD
			pieces when its concept has an active power or a resource worth watching (a staff that casts, armor that heats
			up, a compass gadget, a mount that breathes fire, food that grants a temporary power). The engine owns keys,
			cooldowns, costs, saving, syncing, and drawing; you declare data and write one callback:

			```java
			var mana = DynamicMeter.of("mana", "Mana", 0, 100).withInitial(100).withRegen(6).withRegenDelay(30);
			builder.abilities(DynamicAbilitySpec.create()
			        .meter(mana)
			        .ability(DynamicAbility.of("fireball", "Fireball").withKey(1).withUse().withCooldown(30).withCost("mana", 25))
			        .ability(DynamicAbility.of("blink", "Blink").withKey(2).withCooldown(100).withCost("mana", 40))
			        .hud(DynamicHudElement.bar("meter:mana").withColor(0xFF3A7BFF).withLabel("Mana {meter:mana}")
			                .withIcon(DynamicTextureSpec.fromPng("textures/<id>/mana.png"))));
			// GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.AbilityBehavior:
			public boolean activateAbility(DynamicAbilityContext c) {
			    if (c.ability().equals("fireball")) { /* spawn it from c.eyePosition() along c.look() */ return true; }
			    return blinkTo(c);   // false = nothing happened: no cost paid, no cooldown
			}
			```

			Abilities (`DynamicAbility.of(id, name)`; ids `[a-z][a-z0-9_]{0,31}`): `withKey(1..4)` picks the ability's
			default key (slot 1-4: Z, H, J, K); every player can rebind or unbind each ability on its own (Ability Keys
			screen) and the ability bar shows their key, so text never names a key letter;
			`withUse()` fires on right-click (ordinary items only, then no `UseAirBehavior`); with neither, behavior fires it
			with `Abilities.activate(player, definition, id)`. `withCooldown(ticks)`, `withCost(meter, amount)` (all costs
			must be affordable; paid only when the callback returns true), `withDescription`, `withIcon(texture <= 32x32)`
			(default: the content's icon), `withScope(...)`. Scopes (`DynamicAbilityScope`): `NATURAL` (default: items
			`HELD`, armor `WORN`, blocks `CARRIED`, entities `RIDING`), `HELD`, `WORN`, `CARRIED`, `RIDING`, `GRANTED`, `ALWAYS`.
			`Abilities.grant(player, definition, id, ticks)` (0 = until `revoke`) makes any ability usable regardless of scope:
			the way food, potions, effects, and transformations give powers. Usable abilities appear as icons right of the
			hotbar with their key and a cooldown sweep; the server checks everything and tells the player why one failed.

			Meters (`DynamicMeter.of(id, label, min, max)` starts at min): `withInitial`, `withRegen(perSecond)` (positive
			refills toward max, negative drains toward min: heat cooling, charge leaking), `withRegenDelay(ticks)` (pause
			after the value moves away from that bound), `withResetOnDeath(true)`. Values save with the player and sync to
			their client. Read and write from any callback or live feature with `Abilities.meter/setMeter/addMeter/spend`
			(or the context's `meter/addMeter/setMeter`). Another invention's meter is `"<content>:<id>"` (a ring that
			refills `mana_staff:mana`); `existing/` holds every content's source to find them.

			Held keys, server side (hold-to-charge, thrust while held): `Abilities.isKeyDown(player, definition, id)` (that
			ability's key, wherever the player bound it); keys without an ability: `Abilities.isKeyDown(player, slot)`.
			HUD values: `Abilities.setValue(player, definition, name, number)`, `setText(..., string)`,
			`setTimer(..., ticks)` (counts down on its own).

			HUD pieces (`DynamicHudElement`), at most 12: `bar(binding)`, `gauge(binding)` (270-degree dial),
			`compass(target)` (round dial, or a heading strip when `withSize` is at least twice as wide as tall),
			`radar(rangeBlocks, filters)`, `timer(binding)` (clock with seconds), `text(template)`, `icon(texture, binding)`.
			Bindings: `meter:<m>`, `meter_max:<m>`, `meter_min:<m>`, `cooldown:<ability>`, `value:<n>`, `timer:<n>`,
			`held:<DynamicHeldState name>`, `item:durability|damage|max_damage|count` (this content's stack in hand or
			worn), `player:health|max_health|food|saturation|air|armor|level|xp|x|y|z|speed|light|time`; any may name
			another content as `<content>:<id>`. Labels are templates: `"Heat {meter:heat}%"`, `"{value:charge|1}"`
			(decimals), `"{text:mode}"`. Compass targets: `north`, `spawn`, `death`, `point:<p>` (values `<p>_x`, `<p>_z`
			you set), `nearest:<filter>`. Radar filters: `hostile`, `passive`, `player`, `item`, `any`, or entity ids
			(`minecraft:creeper`, `little_chemistry:<entity content>`). Refine with `at(DynamicHudAnchor, dx, dy)`
			(`HOTBAR` default, centred above health/food; `HOTBAR_LEFT`, `HOTBAR_RIGHT`, `CROSSHAIR`, `TOP_LEFT`, `TOP`,
			`TOP_RIGHT`, `LEFT`, `RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`; pieces on one anchor stack without overlapping),
			`withSize(w, h)` (GUI pixels; bars default 81x5, dials 32, radar 48, dials at most 96), `withColor`,
			`withBackground`, `withBorder` (ARGB, 0 = none), `withTexture` (bar fill stretched and cropped to the value, or a
			dial face; up to 128x128), `withIcon`, `withLabel`, `withSegments(n)`, `withVertical(true)`, `withRange(min,
			max)` (for values and held states, else 0..1), `withRange(blocks)`, `withWhen(scope)` (who sees it; default the
			content's natural scope, and always while one of its abilities is granted), `withHideAtRest(true)` (hide a full
			mana bar, a cold heat gauge, a ready cooldown). Players can move, scale, and hide each piece in their HUD Layout
			editor, remembered by its position in this list: when editing an invention, keep existing pieces in order and
			append new ones. Draw icon PNGs like any texture and Read `preview/hud.png`: the
			pieces and ability bar on a game screen with sample values. `verify` checks ids, keys, costs, bindings,
			references to other content, scopes, and textures.
			""");

	static final String SCREENS_CONTRACT_PATH = "reference/contracts/screens.md";

	private static final Contract SCREENS = new Contract(SCREENS_CONTRACT_PATH, """
			# Screens, world displays, and books (optional, any result)

			Any result may have its own GUI screens, text and pictures floating on or above it in the world, or (items) be a
			written book. The engine draws, syncs, and saves everything from data; actions run on the server in one callback:

			```java
			builder.screens(DynamicScreenSpec.create()
			        .texture("logo", DynamicTextureSpec.fromPng("textures/<id>/logo.png"))
			        .screen(DynamicScreen.of("main", "Reactor Terminal", 200, 120).withOpenOnUse().widgets(
			                DynamicWidget.image(8, 18, 32, 32, "logo"),
			                DynamicWidget.label(46, 20, "Core {state:heat}°C / output {state:power|1} kW"),
			                DynamicWidget.progress(46, 32, 140, 8, "state:heat").withRange(0, 1000).withColor(0xFFE05020),
			                DynamicWidget.slider("rods", 46, 46, 140, "state:rods", 0, 10).withStep(1),
			                DynamicWidget.toggle("auto", 46, 64, "state:auto", "Auto-scram"),
			                DynamicWidget.button("scram", 46, 86, 70, 20, "SCRAM")))
			        .display(DynamicDisplay.text("{state:heat}°C").at(0, 1.1, 0).billboard().withGlow(true)));
			// GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.ScreenBehavior (blocks, items,
			// entities and armor alike: an entity's dialogue buttons arrive here too):
			public void screenAction(DynamicScreenContext c) {
			    if (c.action().equals("click") && c.widget().equals("scram")) c.setInt("rods", 10);
			}
			```

			Screens (`DynamicScreen.of(id, title, width 64-400, height 40-300)`, at most 8, ids `[a-z][a-z0-9_]{0,31}`):
			`withOpenOnUse()` (one per result) opens it on block use, item right-click, or entity interact (not sneaking);
			otherwise open from any callback with `Screens.open(player, definition, id)` (values on the player; e.g. from an
			ability), `Screens.openOnBlock(player, id, pos)`, `openOnEntity(player, id, entity)`, `openOnItem(player, id,
			hand)`, `Screens.close(player)`. `withBackground(argb)`, `withBackgroundTexture(id)`, `withTitleColor`,
			`withPlayerInventory(x, y)` (the player's 36 slots, 162x76; needed with slot widgets). Coordinates are GUI pixels
			from the screen's top-left; the title sits at 8,6 (empty title = none). At most 96 widgets, drawn in order.

			Widgets (`DynamicWidget`): `panel(x,y,w,h)` (`withBackground`, `withBorder`), `label(x,y,template)` (wraps at
			`withWidth`, or with `withEllipsis()` stays one line cut with "..."; `withScale(1-4)`, `withAlign`,
			`withShadow`; `withSample("Banked fire, 3 cells")` is the longest text it really shows), `button(id,x,y,w,h,label)`, `slider(id,x,y,w,binding,
			min,max)` (`withStep`), `toggle(id,x,y,binding,label)`, `textField(id,x,y,w,binding)` (`withMaxLength(1-256)`),
			`slot(x,y,index)` (the host block's storage or workstation slot), `progress(x,y,w,h,binding)` (`withRange`,
			default 0..100; `withDirection(BOTTOM_TO_TOP` etc.), `withTexture` fill), `image(x,y,w,h,texture)` (`withFrames(
			ticksPerFrame, ids...)` animates), `list(id,x,y,w,h,binding)` (rows = the value's lines; scrolls; a click
			selects a row), `tabs(id,x,y,"id:Label",...)` with `withTab(tabId)` on the widgets each tab shows, `item(x,y,
			itemId or content name)` (or `withBinding` to a value holding one). All: `withWhen(binding)` (shown while
			truthy: non-zero, non-empty, not "false"), `withEnabledWhen`, `withTooltip`, `withColor`, `withSize`.

			Look and motion: screens (and a workstation's screen) draw in this mod's own look unless you choose:
			`preview/screens.png` shows which. `DynamicScreenSpec.withTheme("host")` is the mod's look (in this mod: dark
			flat panels, slots, buttons and fields, its accent and text colours), `withTheme("vanilla")` the game's grey
			containers; pick vanilla only on purpose. Widgets keep any colour you set yourself, so leave colours unset to
			match; on a workstation, background `"C6C6C6FF"` and label colour `"404040FF"` are the defaults that follow the
			look.
			`withNineSlice(border)` draws a panel/button/image/progress texture with its outer `border` texture pixels kept
			at size and only the middle stretched: one small frame texture (e.g. 16x16, border 4) fits any widget.
			Progress gauges: `withGauge(Gauge.RING)` (circle, fills clockwise from the top), `ARC` (270-degree speedometer),
			`DIAL` (arc track with a needle), `SEGMENTS` (`withSegments(2-32)` cells along `withDirection`); ring/arc/dial
			want a square box of 24+ pixels; `withText` labels them; `withBackground` is the track. Gauges glide between
			synced values. `withAnimation(Animation.PULSE)` breathes any widget (warning lights, with `withWhen`);
			`SCROLL_X`/`SCROLL_Y` scroll its texture (belts, flowing liquid; `withFrames` ticks set the pace). A button
			`withHold()` is pressed and held (cranks, bellows, charge-ups): its writable binding reads 1 while held and 0
			after (no code needed), and `screenAction` gets `press` and `release`; closing the screen releases it.

			Bindings name a value: `state:<key>` (the host's own saved state: a block's `context.state()`, an entity's
			state, the held stack's state, or the player's for `Screens.open`), `channel:<id>` (workstation state channel),
			`meter:<m>`/`meter_max:`/`meter_min:`, `value:<n>`, `text:<n>`, `timer:<n>`, `cooldown:<ability>` (the viewing
			player's, as in `abilities.md`), `player:health|max_health|food|saturation|air|armor|level|xp|x|y|z`,
			`world:time|day|raining|thundering`, `host:x|y|z|redstone|health|max_health`. Labels and display text are
			templates: `"{state:mode}"`, `"{meter:mana|1}"` (decimals 0-3). Sliders, toggles, and text fields write their
			binding on the server (`state:`, `channel:`, `value:`, `text:`, `meter:` only), so the common case needs no
			code; buttons and list rows need `ScreenBehavior`. `screenAction` gets every action: `open`, `close`, `click`,
			`press`/`release` (held buttons),
			`change` (slider/toggle, after the write), `submit` (text field), `select` (list row in `number()`); read and
			write host state with `getString/getInt/getDouble/getBoolean/set...`, reach `blockPos()`, `entity()`,
			`stack()`, `workstation()`, and `open(otherScreen)` / `close()`. Values sync to viewers only when they change.

			Workstations: add the same widgets to the generic workstation screen with `DynamicWorkstationUi.withWidgets(
			...)` (no slot widgets; bind `channel:<id>`; their image textures go in `builder.screens(DynamicScreenSpec
			.create().texture(...))`); `screenAction` receives them with screen `workstation`.

			World displays (`DynamicDisplay`, at most 8, blocks and entities and placeable items): `text(template)` or
			`image(textureIds...)` (frames, `withFrameTicks`; up to 128x128 pixels each, `withSize(w, h)` in blocks).
			`at(dx, dy, dz)` in blocks from the block's centre or the entity's feet, turned with the host (+z = the front
			the player faced when placing; |dx|,|dz| <= 4, dy -2..8). Facing: `billboard()` (default, faces the viewer),
			`vertical()` (turns about y only), `fixed(yaw, pitch)` (a sign or monitor face: `fixed(0, 0)` at `at(0, 0,
			0.51)` lies on the front face). `withScale` (1 = vanilla text-display size: 40 text pixels per block),
			`withLineWidth`, `withColor`, `withBackground(argb)` (0 = none), `withGlow(true)` (full bright),
			`withSeeThrough`, `withRange(4-128)`, `withWhen`. Text re-lays out only when its values change. Displays read
			`state:` from the block or entity, which every nearby player sees; `value:`/`meter:` read the viewer's own.

			Books (items only): `.book(DynamicBook.of(title, author).page(text).page(text))`, 1-64 pages of up to 1024
			characters; using the item opens the vanilla book reader (no other use action). A page shows 14 lines of about
			19 characters; `\\n` breaks a line.

			Draw textures like any other (`DynamicTextureSpec`, at most 32, 262144 pixels in all) and Read
			`preview/screens.png`, `preview/displays.png`, and `preview/book.png`. `verify` checks layout, ids, bindings,
			channels, meters, slots, textures, use conflicts, nine-slice borders, gauge sizes, that buttons have a
			callback, and that no text runs into other text, slots, buttons or the inventory at its longest: the preview
			draws each label with its sample, else every value at its widest (range ends; text it cannot know as 16
			W's), and outlines collisions in red. Give changing text a `withWidth` and a `withSample`.
			""");

	static final String PLAYERS_CONTRACT_PATH = "reference/contracts/players.md";

	private static final Contract PLAYERS = new Contract(PLAYERS_CONTRACT_PATH, """
			# Player forms: poses, body add-ons, transformations

			Any result may change how the player who has it looks and moves: `builder.playerForm(form)`. A form is on while
			one of its triggers holds, on every client (other players see it too):

			| Trigger | On while | For |
			|---|---|---|
			| `HELD` | in either hand | item, block |
			| `MAIN_HAND` | in the main hand | item, block |
			| `USING` | being used (held right-click, drinking, drawing) | item |
			| `WORN` | equipped in its armor slot | armor |
			| `GRANTED` | behavior called `DynamicPlayerForms.grant(player, name, ticks)` (potions, food, blocks, mobs) | any |

			```java
			var pose = DynamicPlayerPose.builder()
			        .rotate("right_arm", "-80 + 10 * sin(time * 4)", null, "-20").override("right_arm")
			        .rotate("right_hand", "-10", "20 * using", null)
			        .blend("min(1, form_time * 4)").build();
			var wings = GeneratedContentApi.rig();
			wings.bone("left_wing", "body").pivot(2, 2, 2).texOffs(0, 0).addBox(0, -2, 0, 14, 12, 1);
			wings.rotate("left_wing", null, "-70 + 60 * gliding - 8 * sin(time * (2 + 10 * gliding))", null);
			builder.playerForm(DynamicPlayerForm.when(DynamicPlayerTrigger.WORN)
			        .withPose(pose)
			        .withAddOns(wings.build(), GeneratedContentApi.addOnSkin(DynamicTextureSpec.fromPng("textures/<id>/wings.png")))
			        .withGlowingBones("left_wing")
			        .withGlide(true));
			```

			## Pose
			Channels on the player's six parts `head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`, layered on
			Minecraft's own animation every frame: `rotate` adds degrees, `move` adds pixels, `scale` multiplies, using the
			rig expression language. Space is the player model's: y points down, the head pivots at the neck (0,0,0), arms
			at (+/-5,2,0) (right is -x), legs at (+/-1.9,12,0). Rotation x -90 points an arm straight forward, -180 up;
			z rotates outward (right arm z positive away from the body, left arm negative); head x positive looks down.
			`override(parts...)` replaces vanilla's rotation of those parts instead of adding (a two-handed carry stays still
			while walking). `blend(expr)` fades the whole pose 0..1 (default 1), e.g. `using`, `sneaking`, `min(1, form_time*3)`.
			The pose also moves the player's worn armor and add-ons.

			First person: `right_hand` and `left_hand` move each whole hand (arm and held item) on screen through the hand:
			`move` pixels (x right, y up, z toward the viewer), `rotate` degrees about those axes. Sources there see
			`first_person` = 1. `firstPersonArms(BOTH)` also draws the empty off-hand arm (two-handed grips), `HIDDEN` draws no
			bare arms (transformations hide them by default).

			## Body add-ons
			Wings, tails, horns, backpacks, halos: a rig (entity contract's `DynamicRigBuilder`, as on armor rigs) whose
			top-level bones name a player part as parent: `head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`.
			Anchor-local pixels are vanilla's (head box (-4,-8,-4)..(4,0,4), torso (-4,0,-2)..(4,12,2); +z is the back, so a
			tail starts near (0,10,2)). Bones follow the posed parts, draw with the player's light, hurt flash and invisibility,
			and take their own skin (`GeneratedContentApi.addOnSkin`, box UV, up to 128x128, partial alpha translucent).
			A bone's y rotation swings it about the vertical: a wing reaching sideways from the back folds against it at
			about +70 (right) / -70 (left). `withGlowingBones` draws bones full-bright. Up to 32 bones and 128 cubes.

			## Transformations
			`withShape(DynamicPlayerShape.entity("minecraft:slime"))` draws the player as that mob, animated by its own
			renderer from the player's motion; `"little_chemistry:<generated entity name>"` uses an invented mob, and
			`GeneratedContentApi.playerShape(rig, skin, width, height)` an inline rig (entity sources). The hitbox, eye height
			and camera become the shape's (`withSize(width, height, eyeHeight)` overrides them in blocks, 0 = the shape's own;
			the body is scaled to fit). `withScale(f)` (0.1..8) resizes the player or shape with its hitbox and camera.
			The newest active shape wins. Forms end when their trigger does, survive relog, and grants end on death.

			## Movement
			`withGlide(true)`: jump in mid-air to glide like an elytra, without an elytra (`gliding` source). `withFly(true,
			speed)`: double-jump to fly like creative (`flying` source; speed 0..1, 0 = vanilla 0.05). `withAttribute(
			"minecraft:movement_speed", Operation.ADD_MULTIPLIED_BASE, 0.3)` adds up to 8 attribute modifiers while on.

			## Sources and states
			Pose and add-on expressions read `time`, `walk`, `walk_amount`, `idle`, `speed`, `vertical_speed`, `on_ground`,
			`in_water`, `attack`, `hurt`, `head_yaw`, `head_pitch`, `sneaking`, `gliding`, `using`, `use_time`, `day_time`,
			`first_person`, `sprinting`, `swimming`, `flying`, `form_time` (seconds since this form came on), and
			`state.<name>` for each `pose...state(name)` / `rig.state(name)` (8 per form). Behavior sets them on the server with
			`DynamicPlayerForms.setState(player, name, "charge", 0.5)`; they save with the player and sync to everyone.

			## Behavior API
			`DynamicPlayerForms.grant(serverPlayer, context.definition().name(), 20 * 60)` (ticks; <= 0 until revoked),
			`revoke`, `isActive`, `grantTicksLeft`, `setState`/`setBoolean`/`getState`. For a potion or food, give the item a
			`GRANTED` form and grant it from `FinishUsingBehavior`. Admins: `/littlechemistry form grant|revoke|list`.

			`preview` draws the posed player with add-ons from four sides, mid-motion, the first-person hands, and the shape;
			`verify` checks parts, sources, anchors, limits, entity ids and attribute ids. Exact signatures end this file.
			""");

	private static final Contract RENDER_FX = new Contract(RenderFxContract.PATH, RenderFxContract.CONTENT);

	private static final Contract REJECTION = new Contract("reference/contracts/rejection.md", """
			# Workstation recipe rejection

			This is a terminal rejection. Do not create source. Call `verify` immediately and repair only result-file diagnostics.
			""");

	private GenerationContracts() {
	}

	static String liveContract() {
		return LIVE.content();
	}

	static List<Contract> documents() {
		// One contract per line (keeps parallel feature merges conflict-free); LIVE and REJECTION stay last.
		return List.of(
				ITEM,
				HELD_MODEL,
				SCREEN_FX,
				BLOCK,
				BLOCK_RIG,
				CONNECTIONS,
				TRANSPORT,
				ARMOR,
				ENTITY,
				workstationContract(),
				PROJECTILE,
				STORAGE,
				FLUID,
				ENCHANTMENT,
				PARTICLES,
				EFFECTS,
				SOUNDS,
				PLAYERS,
				ABILITIES,
				SCREENS,
				WorldgenContract.document(),
				PlainBlocksContract.document(),
				TraitsContract.document(),
				ModifiersContract.document(),
				CreaturesContract.document(),
				DimensionContract.document(),
				AtmosphereContract.document(),
				LevelgenContract.document(),
				NpcContract.document(),
				RENDER_FX,
				ProgressionContract.document(),
				QuestsContract.document(),
				WeatherContract.document(),
				ArtContract.document(),
				CubeContract.document(),
				ExistingResultContract.document(),
				AlternatesContract.document(),
				LIVE,
				REJECTION);
	}

	static Contract contractForResult(GenerationRequest request, String encoded) {
		WorkspaceGenerationVerifier.ContractChoice selection =
				WorkspaceGenerationVerifier.validateContractSelection(request, encoded);
		if (selection.kind().equals("rejection")) return REJECTION;
		if (selection.kind().equals(ExistingResult.KIND)) return ExistingResultContract.document();
		return switch (selection.kind() + ":" + selection.capability()) {
			case "item:ordinary" -> ITEM;
			case "item:storage", "block:storage" -> STORAGE;
			case "item:projectile_weapon" -> PROJECTILE;
			case "item:fluid" -> FLUID;
			case "item:enchantment" -> ENCHANTMENT;
			case "block:ordinary" -> BLOCK;
			case "workstation:workstation" -> workstationContract();
			case "helmet:armor", "chestplate:armor", "leggings:armor", "boots:armor" -> ARMOR;
			case "entity:entity" -> ENTITY;
			default -> throw new IllegalArgumentException("No focused contract exists for validated result kind/capability: "
					+ selection.kind() + "/" + selection.capability());
		};
	}

	/** The workstation contract with the host's station ladder (tier and work mode) appended when it has one. */
	static Contract workstationContract() {
		String ladder = com.yeyito.littlechemistry.station.StationVerifier.contractText();
		return ladder.isEmpty() ? WORKSTATION : new Contract(WORKSTATION.path(), WORKSTATION.content() + ladder);
	}

	static Contract fixedContract(GenerationRequest request) {
		return switch (request.fixedType()) {
			case ARMOR -> ARMOR;
			case ENTITY -> ENTITY;
			case ITEM, BLOCK -> null; // These select their concrete capability through result.json first.
		};
	}

	record Contract(String path, String content) {
	}
}
