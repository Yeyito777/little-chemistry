package com.yeyito.littlechemistry.levelgen;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The blocks one generator binding has used, by reference and by id (id 0: nothing written; 1: air). Thread-safe. */
final class LevelPalette {
	/** Resolves a reference string to what is written. Throws IllegalArgumentException with a readable message. */
	interface Resolver {
		Resolved resolve(String reference);
	}

	record Resolved(BlockState state, @Nullable String carrier, int color, int light) {
	}

	static final int UNSET = 0;
	static final int AIR = 1;
	private static final Rotation[] ROTATIONS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180,
			Rotation.COUNTERCLOCKWISE_90};

	private final Resolver resolver;
	private final Map<String, LevelBlock> byReference = new ConcurrentHashMap<>();
	private final Map<Long, LevelBlock> transformed = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> lights = new ConcurrentHashMap<>();
	private volatile LevelBlock[] byId;

	LevelPalette(Resolver resolver) {
		this.resolver = resolver;
		BlockState air = Blocks.AIR.defaultBlockState();
		LevelBlock unset = new LevelBlock(UNSET, "minecraft:air", air, null, 0, UNSET);
		LevelBlock explicit = new LevelBlock(AIR, "minecraft:air", air, null, 0, AIR);
		byId = new LevelBlock[] {unset, explicit};
		byReference.put("minecraft:air", explicit);
		byReference.put("air", explicit);
	}

	LevelBlock air() {
		return byId[AIR];
	}

	LevelBlock byId(int id) {
		return byId[id];
	}

	int size() {
		return byId.length;
	}

	LevelBlock[] all() {
		return byId;
	}

	/** Light of a block id (generated stand-ins carry their content's light). */
	int light(int id) {
		Integer light = lights.get(id);
		return light != null ? light : byId[id].state.getLightEmission();
	}

	LevelBlock intern(String reference) {
		if (reference == null) throw new IllegalArgumentException("A block reference is null");
		LevelBlock known = byReference.get(reference);
		if (known != null) return known;
		String normalized = reference.strip();
		known = byReference.get(normalized);
		if (known != null) {
			byReference.put(reference, known);
			return known;
		}
		synchronized (this) {
			known = byReference.get(normalized);
			if (known != null) return known;
			Resolved resolved = resolver.resolve(normalized);
			LevelBlock block = add(normalized, resolved.state(), resolved.carrier(), resolved.color(), -1);
			if (resolved.light() != resolved.state().getLightEmission()) lights.put(block.id, resolved.light());
			byReference.put(normalized, block);
			byReference.put(reference, block);
			return block;
		}
	}

	/** {@code block} mirrored along x (if {@code mirror}) then turned {@code rotation} quarter turns clockwise. */
	LevelBlock transformed(LevelBlock block, int rotation, boolean mirror) {
		rotation &= 3;
		if (rotation == 0 && !mirror || block.id <= AIR) return block;
		long key = (long) block.id << 3 | rotation | (mirror ? 4 : 0);
		LevelBlock known = transformed.get(key);
		if (known != null) return known;
		synchronized (this) {
			known = transformed.get(key);
			if (known != null) return known;
			BlockState state = block.state;
			if (mirror) state = state.mirror(Mirror.FRONT_BACK);
			state = state.rotate(ROTATIONS[rotation]);
			LevelBlock result = state == block.state ? block : add(block.reference, state, block.carrier, block.color, block.id);
			if (result != block && lights.containsKey(block.id)) lights.put(result.id, lights.get(block.id));
			transformed.put(key, result);
			return result;
		}
	}

	private LevelBlock add(String reference, BlockState state, @Nullable String carrier, int color, int base) {
		LevelBlock[] current = byId;
		if (current.length >= Short.MAX_VALUE) throw new IllegalArgumentException("A level uses at most 32766 block states");
		LevelBlock block = new LevelBlock(current.length, reference, state, carrier, color, base < 0 ? current.length : base);
		LevelBlock[] next = Arrays.copyOf(current, current.length + 1);
		next[block.id] = block;
		byId = next;
		return block;
	}
}
