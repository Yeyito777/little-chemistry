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

	static final String API_INDEX = """
			# Generated Java API index

			Choose the result before studying implementation details: write `.littlechemistry/result.json`, then call
			`contract` once. It writes the source skeleton and returns its paths and the signatures of the types that kind uses.

			The factory implements `GeneratedContentFactory.create(String behaviorSource)`, usually via `GeneratedContentBuilder`.
			`GeneratedBehaviorImpl` has no `package` line (up to 262144 chars). Shared code goes in `helpers/<id>/` (package
			`helpers.<id>`); import your own or an ingredient's (`existing/helpers/`) and it ships with you. Descriptions: at
			most 200 chars, say how to use it. Texture IDs: `[a-z][a-z0-9_]{0,31}`. `verify` lists every problem at once.
			Decompile with `class_source` (names in `reference/classes/INDEX.txt`) instead of guessing. Keep scratch files in
			`.littlechemistry/`: tools may write only inside this workspace. 26.3 changes:

			| Older | 26.3 |
			|---|---|
			| `hurtMarked = true` | `needsSync = true` |
			| `invulnerableTime` | `get/setInvulnerableTime` |
			| `drop(stack, false)` | `drop(stack, false, Prediction.SERVER_ONLY)`, `spawnAtLocation(level, stack)` |
			| `swing(hand[, true])` | `swing(hand, SwingAnimation.DEFAULT, true)` |
			| `displayClientMessage` | `sendOverlayMessage` / `sendSystemMessage` |
			| `knockback(d, x, z)` | `knockback(d, x, z, DamageSource, float)` |
			| `WHITE_WOOL`, `RED_CARPET` | `WOOL.white()`, `CARPET.pick(DyeColor.RED)` |
			| `COPPER_BLOCK` | `COPPER_BLOCK.weathering().oxidized()` |
			| `CHICKEN_AMBIENT` | `CHICKEN_SOUNDS` variant map; many sounds are `Holder<SoundEvent>` |
			| `FarmBlock`, `AxeItem` | `FarmlandBlock`; axes are plain `Item`s |

			Native `Rarity` must equal `DynamicRarity.vanillaRarity()`. Any result's stacks may carry native item components
			(`builder.component(DataComponents.X, value)`, see `item.md`).

			Textures: draw PNG files under `textures/<id>/` and load them with `DynamicTextureSpec.fromPng("textures/<id>/x.png")`
			(`DynamicArmorDisplayTextureSpec.fromPng` for armor sheets); `fromArgb` and palette/rows text also work. Up to 256
			colours and 256x256 pixels; one model's textures share a 65,536-pixel budget. Icons are 16x16 and equipped armor
			is 64x32. Use the hash-producing `GeneratedContentApi` helpers or `DynamicTextureAsset.sha256(texture.renderPng())`
			so persisted hashes are exact. Pixels with partial alpha (0 < a < 255) render translucent on blocks, entities, worn
			armor, and items (glass, liquids, flames). `preview` renders what the factory builds into PNGs to Read.

			Focused contracts are under `reference/contracts/`: `item.md`, `block.md`, `armor.md`, `entity.md`,
			`workstation.md`, `projectile-weapon.md`, `storage.md`, and `fluid.md`. `particles.md` and `effects.md` (invented status effects and potions) are optional cross-cutting contracts.
			`live.md` is the cross-cutting contract for changing the game itself: any result's behavior may also implement
			`LiveFeature` and hook any Minecraft method live.
			""";

	private static final Contract ITEM = new Contract("reference/contracts/item.md", """
			# Ordinary item contract

			Implement the complete native item properties and behavior implied by the recipe. The process and each ingredient
			must materially influence identity, pixels, properties, and gameplay. Draw an original icon whose silhouette,
			materials, and colours come from the concept and its ingredients.

			This `ordinary` capability is for an item whose primary gameplay remains in a hand or inventory without native storage
			or bow/crossbow mechanics. Do not substitute an unrelated passive or particle effect for the interaction naturally
			promised by the recipe. An item with real depth in hand may add a 3D model: `reference/contracts/held-model.md`.
			Food, drinks, and brewing ingredients whose effect no vanilla status effect expresses invent it (and its potions):
			`reference/contracts/effects.md`.

			A weapon that does not mine (dagger, club, whip, scythe) is an ordinary maxStack-1 item with attack damage/speed
			(per-attack wear needs durability); only mining tools take a tool category. Generated tools enchant like vanilla
			ones, and axes/shovels/hoes strip, flatten, and till.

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
			- `ITEM_TAGS`, `DynamicItemTags.of(ItemTags.PIGLIN_LOVED, ...)`: vanilla item-tag membership.
			- `CRAFT_REMAINDER`, `new ItemStackTemplate(Items.GLASS_BOTTLE)`: left in the grid when a recipe consumes it.
			Size, durability, rarity, name, enchantability, and glint come from the properties; `verify` names what it rejects.

			Icon states: up to 8 `itemVisuals` textures named after held states; the icon shows the first whose
			`DynamicHeldState` value is non-zero (lit, full, charged); behavior sets it on the server.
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

			Use an ordinary block for a placed object whose primary behavior is neither an independent entity nor a recipe
			workstation. Define native block properties, drops, shape/model, and meaningful placed behavior from the recipe.
			Do not describe a machine or crafting bench as functional unless the result kind is `workstation` and that contract
			is implemented.

				Placed callbacks may use `DynamicPlacedBlockUseContext.persistentState()`. Setting state key `visual` to `foo`
				selects an authored model texture named `<baseTextureId>_foo`, with base fallback. Do not promise opening, processing,
				or a visual transition unless native capability, state mutation, and matching model variants implement it. When the
				intended object occupies multiple cells or changes physical shape, use an optional `DynamicBlockAssembly`: every named
				variant reserves the same face-connected footprint and supplies cell-local rendered cuboids whose `collision` flags are
				also the live collision shape. The engine places/removes the footprint atomically; state key `geometry` selects its named
				physical variant, independently of the texture-only `visual` state.
				Read the three assembly record sources before authoring one; this is a general geometry option, not a door preset.
				An assembly requires `shape` CUSTOM and `directional` true.
				Custom models take up to 256 elements and 64 textures. `GeneratedContentApi.rotate(element, ox, oy, oz, x, y, z)`
				rotates an element by any degrees about an origin like a vanilla element (collision keeps the unrotated box).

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
			       .connections(DynamicBlockConnections.to("same", "tag:minecraft:fences", "solid").traits("wooden_fence")
			               .arm(rail, low));
			```

			Rules (`to(...)`, any match connects): `same` (this block), `trait:<id>` (a generated block declaring that trait
			with `.traits(...)`, so your hedge joins another invention's hedge), `solid` (a sturdy neighbour face),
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
			`head_yaw`, `head_pitch`, `sneaking`, `gliding`. Baby humanoids fall back to the wrapped shell, and trims are
			omitted for authored geometry.

			Native item components work on armor as on items (`builder.component`, see `item.md`): `GLIDER` on a chestplate
			glides like elytra, `ATTRIBUTE_MODIFIERS` in the armor's slot group add movement speed, step height, safe fall,
			oxygen, or scale while worn, `DAMAGE_RESISTANT` survives lava, `DynamicContentObjects.ITEM_TAGS` with
			`ItemTags.PIGLIN_SAFE_ARMOR` or `FREEZE_IMMUNE_WEARABLES` joins those vanilla rules, and `EQUIPPABLE` changes the
			equip sound or camera overlay (slot and worn artwork stay the armor's).
			""");

	private static final Contract ENTITY = new Contract("reference/contracts/entity.md", """
			# Generated entity/world-object contract

			Use an entity for an independently placed world object, creature, vehicle, or mount whose primary gameplay happens
			in the world. Its inventory carrier is a native spawner item that creates `DynamicCarrierEntity`; do not substitute
			an ordinary held item that merely manipulates a pre-existing entity. Define dimensions, movement/disposition, a
			complete `DynamicEntityModel`, and actual interaction/lifecycle behavior such as mounting where the concept requires it.
			One behavior instance serves every entity: keep per-entity state in `DynamicEntityState`, and declare only static
			final primitive/String constants as fields.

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
			""");

	private static final Contract WORKSTATION = new Contract("reference/contracts/workstation.md", """
			# Generated workstation contract

			A workstation is a functional generated block with a non-null `DynamicWorkstationSpec`, never a decorative furnace or
			bench. Attach it through `GeneratedContentBuilder.workstation(...)`. Define at least one recipe-input slot, exactly one
			primary `OUTPUT`, and a `DynamicWorkstationUi` with exactly one `MAKE_RECIPE` button. Slot `emptySlotIcon` values are
			GUI-atlas sprite IDs such as `minecraft:container/slot/lapis_lazuli` from
				`reference/vanilla/GUI_SPRITES.txt`, or null when none fits.
				Use `DynamicWorkstationSlot`'s shorter constructor for ordinary slots: input/fuel/catalyst items remain extractable,
				outputs reject insertion, and the engine's temporary invention lock still freezes the relevant recipe slots. Choose the
				full boolean constructor only for an intentional permanent slot rule, never to imitate processing lock behavior.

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
				fullness; `context.state()` drives redstone like any block (`reference/contracts/block.md`). A workstation whose
				footprint or collision truly changes may also use the general `DynamicBlockAssembly`; inspect its three record sources.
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
				`reference/contracts/held-model.md`.
				""");

	private static final Contract STORAGE = new Contract("reference/contracts/storage.md", """
			# Native generated-storage contract

			Attach `new DynamicStorageSpec(rows)` through `GeneratedContentBuilder.storage(...)` to an ordinary block or a
			regular-held, max-stack-one item. Select storage when opening/carrying or accessing an inventory is the concept's primary
			interaction; do not replace it with an unrelated passive effect. The engine supplies persistence, native chest menus,
			nesting protection, drops, presentation, and a storage tooltip, so generated behavior must not hand-roll a menu.

			`new DynamicStorageSpec(rows)` gently rejects container-bearing items at the slot boundary. Use the explicit immutable
				constructor `new DynamicStorageSpec(rows, true)` only when intentional nesting is coherent and safe. A storage block must
				author a distinct `<baseTextureId>_open` model texture; the engine selects `open` while viewed. Do not fake opening with
				sounds. A `UsePlacedBlockBehavior` runs before the inventory opens (waxing, dials, sneak actions); PASS opens it.
				If opening changes physical geometry or the object spans cells, block storage may use the general
				`DynamicBlockAssembly`; inspect its three record sources. A storage item may add a 3D model in hand:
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
			empowers what bathes in it may invent that status effect: `reference/contracts/effects.md`.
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
			vanilla effect (`minecraft:poison`, `minecraft:speed`) when one already fits.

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
			networking) skip them, because world access there deadlocks the server. Add `.anyThread()` before
			registering only for handlers that never touch the world, or that must change world generation itself. Handler exceptions are caught and
			logged; a feature that keeps failing is switched off, so write defensive code instead of relying on that. A value
			whose type does not fit the method (`cancel`, `setReturnValue`, `setArg`) is dropped and reported the same way.

			Choose real authority: change server state on the server (`ServerPlayer`, `ServerLevel`) and let vanilla sync it;
			client-predicted things such as the local player's own movement must change on the client (`LocalPlayer`, or the
			shared `LivingEntity`/`Player` method running client-side) because the server accepts the client's movement. Use
			`client().sendToServer(channel, tag)` with `live.onClientMessage(channel, (player, tag) -> …)` for client-detected
			input that needs server authority, and `sendToClient`/`sendToAllClients` with `client().onServerMessage` for the
			reverse.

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
		return List.of(ITEM, HELD_MODEL, BLOCK, CONNECTIONS, TRANSPORT, ARMOR, ENTITY, WORKSTATION, PROJECTILE, STORAGE,
				FLUID, PARTICLES, EFFECTS, LIVE, REJECTION);
	}

	static Contract contractForResult(GenerationRequest request, String encoded) {
		WorkspaceGenerationVerifier.ContractChoice selection =
				WorkspaceGenerationVerifier.validateContractSelection(request, encoded);
		if (selection.kind().equals("rejection")) return REJECTION;
		return switch (selection.kind() + ":" + selection.capability()) {
			case "item:ordinary" -> ITEM;
			case "item:storage", "block:storage" -> STORAGE;
			case "item:projectile_weapon" -> PROJECTILE;
			case "item:fluid" -> FLUID;
			case "block:ordinary" -> BLOCK;
			case "workstation:workstation" -> WORKSTATION;
			case "helmet:armor", "chestplate:armor", "leggings:armor", "boots:armor" -> ARMOR;
			case "entity:entity" -> ENTITY;
			default -> throw new IllegalArgumentException("No focused contract exists for validated result kind/capability: "
					+ selection.kind() + "/" + selection.capability());
		};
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
