package com.yeyito.littlechemistry.ai.generation;

/** The optional cross-cutting render-effects contract; its exact signatures are appended when written. */
final class RenderFxContract {
	static final String PATH = "reference/contracts/renderfx.md";

	static final String CONTENT = """
			# Optional render-effects contract

			Any item, block, workstation, armor piece, entity, or vehicle may add `DynamicRenderFx` through
			`builder.renderFx(...)`: glow layers that light parts of its textures, animated textures, and beams, arcs, ropes,
			and trails. Use them when the concept shines, moves, or shoots light (glowing eyes, lit runes, machine lights, a
			rippling hide, a tesla coil arcing to mobs, a sword leaving a slash); plain content needs none. Everything works for
			every player at once with no reload.

			```java
			DynamicTextureSpec hide = DynamicTextureSpec.fromPng("textures/<id>/skin.png");     // the entity's skin
			DynamicGlowLayer eyes = DynamicGlowLayer.over(hide, DynamicTextureSpec.fromPng("textures/<id>/skin_glow.png"))
			        .pulsing(2.5, 0.55)                // breathe between 55% and full every 2.5 s
			        .whenState("angry");              // only while state.angry is non-zero
			builder.renderFx(DynamicRenderFx.of(
			        List.of(eyes),
			        List.of(DynamicTextureAnimation.strip(hide, DynamicTextureSpec.fromPng("textures/<id>/skin_strip.png"), 4)
			                .withInterpolation(true)),
			        List.of(DynamicBeamStyle.arc("zap", 0xFF9FE8FF, 0.12F).withDuration(8),
			                DynamicBeamStyle.trail("slash", 0xE0FFFFFF, 0.6F, DynamicTrailTrigger.SWING).withTrailTicks(6))));
			```

			## Glow layers
			`DynamicGlowLayer.over(base, glow)`: `base` is the exact texture object the content draws (the icon passed to
			`builder.texture`, a block face or entity skin given to `modelTexture`/`rigModel`, a held-model or armor-rig skin, or
			the `DynamicArmorDisplayTextureSpec` worn sheet); `glow` is the same size, opaque only where it glows. Those pixels are
			painted over the base at full brightness wherever the base is drawn: icon in the inventory, hand, ground and item
			frames; placed block faces (including `_state` variant textures: glow over the variant to light only that state);
			entity models of every kind (cuboids, vanilla profiles, rigs, vehicles); worn armor; held models. Paint glowing pixels
			in their lit colour (bright, saturated), not the base colour. Up to 8 layers, one per texture.

			Intensity (0..1, scales the layer's opacity) is an expression in the rig expression language (`sin` takes degrees):
			sources `time` (s), `day_time` (0..1, 0 noon, 0.5 midnight), `seed` (0..1, fixed per entity/block so copies do not
			pulse together) and `state.<name>`. `.pulsing(periodSeconds, minimum)`, `.whenState(name)`, or
			`.withIntensity("clamp(1 - abs(day_time - 0.5) * 4, 0, 1)")` (glows only at night). State comes from the content's own
			state store, set by behavior on the server and synced to every client: items and armor
			`DynamicHeldState.set(stack, name, value)`; placed blocks `DynamicBlockState` (`context.persistentState()` or
			`DynamicBlockState.at(level, pos)`) `setBoolean/setDouble(name, …)`; entities `DynamicEntityState`
			`setBoolean/setDouble(name, …)` (the state parameter of entity callbacks). At most 8 distinct states.

			## Animated textures
			`DynamicTextureAnimation.of(base, frames, frameTicks)` or `.strip(base, verticalStripPng, frameTicks)` (frames stacked
			top to bottom, each the base's size, like vanilla `.mcmeta`); `.withInterpolation(true)` blends each frame into the next;
			`.withFrameTimes(List.of(…))` gives each frame its own ticks. `base` is any texture as above, a worn armor sheet, or a
			glow layer (`DynamicTextureAnimation.of(glowLayer, frames, ticks)` flickers the glow alone). Make frame 0 the base
			itself. Frames replace the pixels only: geometry and the cut-out outline come from the base, so keep the silhouette and
			keep translucent pixels translucent. 2-32 frames, 1-200 ticks each. Glow layers, frames, and beam textures share
			262,144 pixels.

			## Beams, arcs, ropes, trails
			Declare styles (up to 8, distinct ids) and start them from behavior on the server with `DynamicBeams`:
			- `DynamicBeamStyle.beam(id, argb, width)` straight band (laser, tractor beam); `.withWobble(blocks, speed)` wavers it.
			- `DynamicBeamStyle.arc(id, argb, width)` forking electricity; `wobble` is its jaggedness, `wobbleSpeed` re-forks a second.
			- `DynamicBeamStyle.rope(id, argb, width)` sagging line (`.withSag(blocks)`), lit like the world; tethers, chains, vines.
			- `DynamicBeamStyle.trail(id, argb, width, trigger)` ribbon fading behind a moving anchor over `trailTicks`.
			  `SWING`: an item's blade sweep while its holder swings it (width = band across the blade); an entity's while it
			  attacks. `MOVING`/`ALWAYS`: dropped/thrown items, entities, armor on its wearer (boots at the feet, helmet at the
			  head), held items at the hand. `NONE`: only `DynamicBeams.trail`.
			Refine with `withColors(start, end)` (ARGB; alpha is the top byte; a trail's end colour is its tail),
			`withWidths(start, end)`, `withTexture(strip)` (u along the line, v across; up to 64x64), `withScroll(blocksPerSecond)`,
			`withGlow(false)` (lit by the world; glow draws full-bright with a halo), `withSegments(n)`, `withDuration(ticks)`
			(0 = until stopped), `withFade(ticks)`, `withTrailTicks(ticks)`, `withTrigger(...)`.

			```java
			// in a callback with a ServerLevel and this content's definition (e.g. a workstation or block tick):
			BeamEndpoint top = BeamEndpoint.at(pos).offset(0, 0.9, 0);   // block centre + offset
			for (Monster mob : level.getEntitiesOfClass(Monster.class, new AABB(pos).inflate(6))) {
			    DynamicBeams.beam(level, definition, "zap", top, BeamEndpoint.at(mob, BeamEndpoint.Anchor.CENTER), 8);
			}
			int tether = DynamicBeams.beam(level, definition, "leash", BeamEndpoint.at(player, BeamEndpoint.Anchor.HAND),
			        BeamEndpoint.at(mob), 0);          // until DynamicBeams.stop(level, tether) or either entity is gone
			DynamicBeams.trail(level, definition, "comet", projectile, BeamEndpoint.Anchor.CENTER, 60);
			```
			Endpoints: `BeamEndpoint.at(Vec3 | x,y,z | BlockPos | Entity [, Anchor])`, `.offset(dx, dy, dz)`; anchors `CENTER`,
			`EYES`, `FEET`, `HEAD`, `HAND`. Entity endpoints follow the entity smoothly; a beam ends when its time is up, when
			stopped, or when an endpoint entity is gone. Players up to 96 blocks away see it, including late arrivals. A live
			feature may pass its content name (`live.name()`) instead of the definition. Starting an undeclared id throws.

			`preview` adds `renderfx.png` (each glow at night next to the base, its intensity over time, animation frames),
			`renderfx-night.png` (the model at night with its glows lit) and `beams.png` (each style drawn as it looks, trails
			along a curve, swing trails as the sweep). `verify` checks every target, size, id, and limit.
			""";

	private RenderFxContract() {
	}
}
