package com.yeyito.littlechemistry.worldgen;

import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Thread-safe counters of what natural generation placed since the server started (or the last reset). */
public final class WorldgenStats {
	private final Map<String, LongAdder> placed = new ConcurrentHashMap<>();
	private final Map<InventedFeature.Phase, LongAdder> chunks = new EnumMap<>(InventedFeature.Phase.class);
	private final Map<InventedFeature.Phase, LongAdder> nanos = new EnumMap<>(InventedFeature.Phase.class);
	private final Map<String, Deque<BlockPos>> located = new ConcurrentHashMap<>();

	WorldgenStats() {
		for (InventedFeature.Phase phase : InventedFeature.Phase.values()) {
			chunks.put(phase, new LongAdder());
			nanos.put(phase, new LongAdder());
		}
	}

	void count(String kind, String name, int amount) {
		placed.computeIfAbsent(kind + " " + name, ignored -> new LongAdder()).add(amount);
	}

	void chunk(InventedFeature.Phase phase, long elapsedNanos) {
		chunks.get(phase).increment();
		nanos.get(phase).add(elapsedNanos);
	}

	void located(String key, BlockPos position) {
		Deque<BlockPos> recent = located.computeIfAbsent(key, ignored -> new ArrayDeque<>());
		synchronized (recent) {
			recent.addFirst(position.immutable());
			while (recent.size() > 8) recent.removeLast();
		}
	}

	public long chunks(InventedFeature.Phase phase) {
		return chunks.get(phase).sum();
	}

	/** Mean microseconds one chunk spent in a phase. */
	public double microsPerChunk(InventedFeature.Phase phase) {
		long count = chunks.get(phase).sum();
		return count == 0 ? 0 : nanos.get(phase).sum() / 1000.0 / count;
	}

	public Map<String, Long> placed() {
		Map<String, Long> result = new TreeMap<>();
		placed.forEach((key, value) -> result.put(key, value.sum()));
		return result;
	}

	public Map<String, List<BlockPos>> located() {
		Map<String, List<BlockPos>> result = new TreeMap<>();
		located.forEach((key, value) -> {
			synchronized (value) {
				result.put(key, List.copyOf(value));
			}
		});
		return result;
	}

	public void reset() {
		placed.clear();
		located.clear();
		chunks.values().forEach(LongAdder::reset);
		nanos.values().forEach(LongAdder::reset);
	}
}
