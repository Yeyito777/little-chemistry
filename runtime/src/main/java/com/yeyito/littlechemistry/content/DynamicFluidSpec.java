package com.yeyito.littlechemistry.content;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A real placeable fluid carried by a generated bucket item. The engine binds it to one of a fixed pool of
 * pre-registered fluid carriers ({@link #slot()}), so it flows, renders, and is picked back up like water or lava with no
 * resource reload.
 *
 * <p>Textures: {@code still} is 1-32 animation frames of 16x16 (the surface at rest, sampled once per block face);
 * {@code flowing} is 0-32 frames of 32x32 drawn on moving and falling fluid like vanilla {@code water_flow}. Leave
 * {@code flowing} empty to derive it by scrolling the first still frame. Pixel alpha is real translucency; {@code tint}
 * multiplies every pixel (0xFFFFFFFF keeps them).</p>
 *
 * <p>Start from {@link #water(List)} or {@link #lava(List)} and refine with the {@code with...} methods.</p>
 *
 * @param slot          engine-assigned carrier slot; -1 in generated source (the engine assigns one when it commits)
 * @param still         1-32 frames, each 16x16
 * @param flowing       0-32 frames, each 32x32; empty derives a scrolling flow from {@code still}
 * @param frameTicks    game ticks per animation frame (1-40)
 * @param tint          ARGB multiplier applied to every frame
 * @param fogColor      RGB of the fog and screen overlay while the camera is inside
 * @param fogDistance   blocks visible while submerged (0.25-96; water ~96 with effects, lava 1)
 * @param lightLevel    block light emitted (0-15)
 * @param viscosity     0 moves like water, 0.6 like lava, 1 nearly stops movement; also slows the current
 * @param density       kg/m3 (water 1000, lava 3100, mercury 13500, oil 850): entities lighter than it float at its
 *                      surface; a lighter fluid spreads over a denser one instead of sinking into it, and a denser one
 *                      falling onto it replaces it
 * @param tickDelay     ticks per spreading step (water 5, lava 30; 1-200)
 * @param dropOff       level lost per block of sideways flow: 1 runs 7 blocks (water), 2 runs 3 (lava), 3 runs 2, 4 runs 1
 * @param slopeFindDistance how far (1-8) it searches for a way down (water 4, lava 2)
 * @param infinite      two sources make a new source between them (water)
 * @param temperature   HOT ignites entities and nearby flammables, COLD freezes entities, NORMAL neither
 * @param damage        damage per hit (every half second) to entities inside, 0-20
 * @param drowns        whether entities with their eyes inside use up air
 * @param extinguishes  whether it puts out burning entities
 * @param sound         vanilla bucket and ambient sound family
 * @param particle      option-free vanilla particle occasionally emitted from the surface (e.g. {@code lava},
 *                      {@code bubble_pop}, {@code smoke}), or null
 * @param contacts      up to 6 rules for turning into a block when touching water, lava, or another generated fluid
 */
public record DynamicFluidSpec(
		int slot,
		List<DynamicTextureSpec> still,
		List<DynamicTextureSpec> flowing,
		int frameTicks,
		int tint,
		int fogColor,
		float fogDistance,
		int lightLevel,
		float viscosity,
		int density,
		int tickDelay,
		int dropOff,
		int slopeFindDistance,
		boolean infinite,
		DynamicFluidTemperature temperature,
		float damage,
		boolean drowns,
		boolean extinguishes,
		DynamicFluidSound sound,
		@Nullable String particle,
		List<DynamicFluidContact> contacts
) {
	/** Fixed number of pre-registered fluid carriers; a world holds at most this many generated fluids at once. */
	public static final int SLOTS = 64;
	public static final int STILL_SIZE = 16;
	public static final int FLOW_SIZE = 32;
	public static final int MAX_FRAMES = 32;
	public static final int WATER_DENSITY = 1000;
	public static final int LAVA_DENSITY = 3100;
	/** Frames of the derived scrolling flow (32 px / 2 px per frame). */
	static final int DERIVED_FLOW_FRAMES = 16;

	public DynamicFluidSpec {
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Fluid slot must be -1 (unassigned) or 0-" + (SLOTS - 1));
		still = List.copyOf(still == null ? List.of() : still);
		flowing = List.copyOf(flowing == null ? List.of() : flowing);
		if (still.isEmpty()) throw new IllegalArgumentException("A fluid needs at least one 16x16 still frame");
		if (still.size() > MAX_FRAMES) ValidationProblems.report("A fluid has at most " + MAX_FRAMES + " still frames");
		for (DynamicTextureSpec frame : still) frame.requireDimensions(STILL_SIZE, STILL_SIZE);
		if (flowing.size() > MAX_FRAMES) ValidationProblems.report("A fluid has at most " + MAX_FRAMES + " flowing frames");
		for (DynamicTextureSpec frame : flowing) frame.requireDimensions(FLOW_SIZE, FLOW_SIZE);
		if (frameTicks < 1 || frameTicks > 40) ValidationProblems.report("Fluid frameTicks must be 1-40");
		fogColor &= 0xFFFFFF;
		if (!Float.isFinite(fogDistance) || fogDistance < 0.25F || fogDistance > 96.0F) {
			ValidationProblems.report("Fluid fogDistance must be 0.25-96 blocks");
		}
		if (lightLevel < 0 || lightLevel > 15) ValidationProblems.report("Fluid lightLevel must be 0-15");
		if (!Float.isFinite(viscosity) || viscosity < 0.0F || viscosity > 1.0F) {
			ValidationProblems.report("Fluid viscosity must be 0-1");
		}
		if (density < 1 || density > 25_000) ValidationProblems.report("Fluid density must be 1-25000 kg/m3");
		if (tickDelay < 1 || tickDelay > 200) ValidationProblems.report("Fluid tickDelay must be 1-200 ticks");
		if (dropOff < 1 || dropOff > 4) ValidationProblems.report("Fluid dropOff must be 1-4");
		if (slopeFindDistance < 1 || slopeFindDistance > 8) ValidationProblems.report("Fluid slopeFindDistance must be 1-8");
		if (temperature == null) temperature = DynamicFluidTemperature.NORMAL;
		if (!Float.isFinite(damage) || damage < 0.0F || damage > 20.0F) ValidationProblems.report("Fluid damage must be 0-20");
		if (sound == null) sound = DynamicFluidSound.WATER;
		if (particle != null && particle.isBlank()) particle = null;
		if (particle != null) {
			particle = DynamicParticleEmitter.normalizeParticle(particle);
			if (particle.startsWith("custom:")) {
				ValidationProblems.report("Fluid particles are vanilla particle names; emit custom particles from behavior");
			}
		}
		contacts = List.copyOf(contacts == null ? List.of() : contacts);
		if (contacts.size() > 6) ValidationProblems.report("A fluid has at most 6 contact rules");
		java.util.Set<String> touched = new java.util.HashSet<>();
		for (DynamicFluidContact contact : contacts) {
			if (!touched.add(contact.touching())) {
				ValidationProblems.report("Two fluid contact rules touch " + contact.touching());
			}
		}
	}

	/** Water-like defaults: clear, fast, infinite, 7-block runs, drownable. */
	public static DynamicFluidSpec water(List<DynamicTextureSpec> still) {
		return new DynamicFluidSpec(-1, still, List.of(), 2, 0xFFFFFFFF, 0x3F76E4, 48.0F, 0, 0.0F, WATER_DENSITY,
				5, 1, 4, true, DynamicFluidTemperature.NORMAL, 0.0F, true, true, DynamicFluidSound.WATER, null, List.of());
	}

	/** Lava-like defaults: bright, slow, finite, 3-block runs, hot, 4 damage per hit, very dense. */
	public static DynamicFluidSpec lava(List<DynamicTextureSpec> still) {
		return new DynamicFluidSpec(-1, still, List.of(), 3, 0xFFFFFFFF, 0x991A00, 1.0F, 15, 0.6F, LAVA_DENSITY,
				30, 2, 2, false, DynamicFluidTemperature.HOT, 4.0F, true, false, DynamicFluidSound.LAVA, "lava", List.of());
	}

	public DynamicFluidSpec withSlot(int value) {
		return new DynamicFluidSpec(value, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				particle, contacts);
	}

	public DynamicFluidSpec withFlowing(List<DynamicTextureSpec> value) {
		return new DynamicFluidSpec(slot, still, value, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				particle, contacts);
	}

	public DynamicFluidSpec withAnimation(int ticksPerFrame) {
		return new DynamicFluidSpec(slot, still, flowing, ticksPerFrame, tint, fogColor, fogDistance, lightLevel,
				viscosity, density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns,
				extinguishes, sound, particle, contacts);
	}

	public DynamicFluidSpec withTint(int argb) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, argb, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				particle, contacts);
	}

	public DynamicFluidSpec withFog(int rgb, float distance) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, rgb, distance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				particle, contacts);
	}

	public DynamicFluidSpec withLight(int level) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, level, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				particle, contacts);
	}

	public DynamicFluidSpec withPhysics(float newViscosity, int newDensity) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel,
				newViscosity, newDensity, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns,
				extinguishes, sound, particle, contacts);
	}

	public DynamicFluidSpec withFlow(int newTickDelay, int newDropOff, int newSlopeFindDistance, boolean newInfinite) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, newTickDelay, newDropOff, newSlopeFindDistance, newInfinite, temperature, damage, drowns,
				extinguishes, sound, particle, contacts);
	}

	public DynamicFluidSpec withEffects(DynamicFluidTemperature newTemperature, float newDamage, boolean newDrowns,
			boolean newExtinguishes) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, newTemperature, newDamage, newDrowns,
				newExtinguishes, sound, particle, contacts);
	}

	public DynamicFluidSpec withSound(DynamicFluidSound value) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, value,
				particle, contacts);
	}

	public DynamicFluidSpec withParticle(@Nullable String value) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				value, contacts);
	}

	public DynamicFluidSpec withContacts(DynamicFluidContact... value) {
		return new DynamicFluidSpec(slot, still, flowing, frameTicks, tint, fogColor, fogDistance, lightLevel, viscosity,
				density, tickDelay, dropOff, slopeFindDistance, infinite, temperature, damage, drowns, extinguishes, sound,
				particle, List.of(value));
	}

	public @Nullable DynamicFluidContact contact(String touching) {
		for (DynamicFluidContact contact : contacts) {
			if (contact.touching().equals(touching)) return contact;
		}
		return null;
	}

	/** Blocks of sideways flow on flat ground from a source. */
	public int flowDistance() {
		return (7 + dropOff) / dropOff - 1;
	}

	/** Tinted ARGB still frames, each {@link #STILL_SIZE} squared. */
	public List<int[]> stillPixels() {
		List<int[]> frames = new ArrayList<>(still.size());
		for (DynamicTextureSpec frame : still) frames.add(tinted(frame.argb()));
		return frames;
	}

	/** Tinted ARGB flowing frames, each {@link #FLOW_SIZE} squared; derived by scrolling the first still frame if none. */
	public List<int[]> flowPixels() {
		List<int[]> frames = new ArrayList<>();
		if (!flowing.isEmpty()) {
			for (DynamicTextureSpec frame : flowing) frames.add(tinted(frame.argb()));
			return frames;
		}
		int[] base = tinted(still.getFirst().argb());
		int shift = FLOW_SIZE / DERIVED_FLOW_FRAMES;
		for (int frame = 0; frame < DERIVED_FLOW_FRAMES; frame++) {
			int[] pixels = new int[FLOW_SIZE * FLOW_SIZE];
			for (int y = 0; y < FLOW_SIZE; y++) {
				int sourceY = Math.floorMod(y - frame * shift, FLOW_SIZE) % STILL_SIZE;
				for (int x = 0; x < FLOW_SIZE; x++) pixels[y * FLOW_SIZE + x] = base[sourceY * STILL_SIZE + x % STILL_SIZE];
			}
			frames.add(pixels);
		}
		return frames;
	}

	/** Ticks per flowing frame: authored frames share {@link #frameTicks()}; the derived scroll slows with viscosity. */
	public int flowFrameTicks() {
		return flowing.isEmpty() ? 1 + Math.round(viscosity * 4.0F) : frameTicks;
	}

	private int[] tinted(int[] argb) {
		if (tint == 0xFFFFFFFF) return argb.clone();
		int[] result = new int[argb.length];
		int ta = tint >>> 24;
		int tr = tint >> 16 & 0xFF;
		int tg = tint >> 8 & 0xFF;
		int tb = tint & 0xFF;
		for (int index = 0; index < argb.length; index++) {
			int pixel = argb[index];
			int a = (pixel >>> 24) * ta / 255;
			int r = (pixel >> 16 & 0xFF) * tr / 255;
			int g = (pixel >> 8 & 0xFF) * tg / 255;
			int b = (pixel & 0xFF) * tb / 255;
			result[index] = a << 24 | r << 16 | g << 8 | b;
		}
		return result;
	}
}
