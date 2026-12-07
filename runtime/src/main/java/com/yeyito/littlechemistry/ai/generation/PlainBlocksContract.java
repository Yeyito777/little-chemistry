package com.yeyito.littlechemistry.ai.generation;

import java.util.List;

/** {@code reference/contracts/plain-blocks.md}: generated blocks placed by the thousand, with named states. */
final class PlainBlocksContract {
	static final String PATH = "reference/contracts/plain-blocks.md";

	private static final String TEXT = """
			# Plain block contract (building blocks at any scale, named states, flickering lights)

			An ordinary generated block keeps a block entity per placed block, which is fine for a machine or an ornament
			but not for what players or level generators place by the thousand: bricks, planks, tiles, carpet, wallpaper,
			plaster, ceiling panels, glass, railings, light fixtures. Add `.withPlain(...)` to the block's
			`DynamicBlockProperties` and it is placed as a plain block instead: just a block state, like stone, so millions
			cost what vanilla blocks cost (chunk-meshed, no per-block data, no per-frame work). Prefer it for every block
			that needs nothing below; a plain block keeps its textures, model (full cube, slab, cross, torch, custom
			cuboids up to 256 inside its own cell), connections, drops, hardness, tool, sound, light, emissive look,
			blast resistance, flammability, redstone power, texture animations, and worldgen.

			```java
			DynamicBlockProperties block = new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.PICKAXE, true,
			        DynamicBlockShape.FULL_CUBE, false, Rarity.COMMON, 0, 0, 0, false, List.of(),
			        GeneratedContentApi.selfDrops(), null)
			        .withPlain(DynamicPlainBlock.single());
			```

			Named states (up to 8; the first is the default and what the item places): each may change light 0-15,
			full-bright look, collision (MODEL, NONE walk-through, FULL invisible wall), hardness (-1 unbreakable), sound,
			and its own cuboids (shape custom; textures from the model). Its art is the model's textures with the state
			suffix: a face texture `panel` shows `panel_on` in state `on` when the model has a texture with that id, else
			`panel`. Put every state texture in the model's texture list.

			```java
			.withPlain(DynamicPlainBlock.of(
			        DynamicPlainState.of("on").light(15).emissive(true)
			                .flicker(DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.FLICKER).towards("off")),
			        DynamicPlainState.of("off").light(0).emissive(false),
			        DynamicPlainState.of("broken").light(0).emissive(false).hardness(0.3F).sound(DynamicMaterial.GLASS)
			                .elements(List.of(/* the dangling panel */))))
			```

			Flicker is drawn by the client, not the light engine: the state's textures are redrawn each tick between
			their full art and a dark form (another state's art via `towards("off")`, which also limits flicker to the
			textures that differ, e.g. the tube but not the housing; else toward black, no darker than
			`withMinBrightness(0-1)`). Patterns: FLICKER (a fluorescent tube's random drop-outs), BUZZ (fast shallow
			jitter), DYING (mostly dark, sputtering), STROBE, PULSE (breathing). `withSpeed(0.1-10)`, `withGroups(1-8)`
			independent phases picked per block (1 = every placed block in sync), `withRegion(1-64)` blocks in one cube of
			that size share a phase (a room's lights fail together), `onlyTextures(ids...)`. The light the block casts stays
			the state's `light`; real light changes come from switching states. Use an emissive state for something that
			glows; glow layers and beams are not available here.

			Behavior code switches states with `PlainBlocks.set(level, pos, "off")` and reads them with
			`PlainBlocks.get(level, pos)` (null when the block is gone; class `com.yeyito.littlechemistry.plain.PlainBlocks`);
			`PlainBlocks.state(definition, "on")` is the `BlockState` to place with `level.setBlock`. A switch that changes the light level is rate-limited per level
			and tick (it may land a tick or more later; the last request wins), so do not toggle hundreds of lights every
			tick. Like any block change, a switch re-meshes its chunk section (and relights when the light changes): fine
			for events, but for constant shimmer across thousands of blocks use flicker or a texture animation, not
			random-tick switches. Callbacks that need no per-block data work: use, attack, placed, broken, step on, fall on, entity inside,
			random and scheduled ticks, neighbor changed, projectile hit. Not available: `blockTick`, `persistentState()`,
			`DynamicBlockState`, `blockDrops`, keep-contents, a workstation, storage, transport, a rig, glow layers,
			beams, ambient particle emitters, an assembly, attach/support placement rules (it faces the player when
			`directional`, else north), comparator output, shape fence (use custom cuboids with connections; plain
			connections accept the rules `same`, `solid`, `tag:<id>`, `block:<id>`), or cuboids outside the cell.
			Behavior code still does most of what those would: spawn drips, sparks or smoke with `level.sendParticles`
			from `randomTick`, and break a block that lost what it rests on from `neighborChanged` (as a carpet or torch
			pops off). Keep a block an ordinary block only for per-block data or one of the parts above. Level generators
			place plain blocks as `content:<name>[state=on,facing=east]`.

			`preview` adds `plain-states.png` (each state as placed, from above and below, labelled with its light, glow,
			collision, hardness and flicker) and `plain-flicker-<state>.png` (the brightness frames and a 10-second trace
			per phase group). `verify` rejects what a plain block cannot do with the reason, and fails when the world's %d plain carriers are all used.
			""";

	private PlainBlocksContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT.formatted(com.yeyito.littlechemistry.plain.PlainBlocks.SLOTS)
				+ "\n" + ApiDigest.digest("Plain block API signatures", List.of(
						"com.yeyito.littlechemistry.content.DynamicPlainBlock",
						"com.yeyito.littlechemistry.content.DynamicPlainState",
						"com.yeyito.littlechemistry.content.DynamicPlainFlicker",
						"com.yeyito.littlechemistry.plain.PlainBlocks")) + "\n");
	}
}
