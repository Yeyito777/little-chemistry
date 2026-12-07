package com.yeyito.littlechemistry.content;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether a definition's behavior drives redstone at runtime, so dust can bend toward it on both sides of the
 * connection (the client never sees runtime outputs). Behavior that uses {@code DynamicBlockState.setRedstone*}, or
 * that predates it and hooks the carrier's signal methods live, counts.
 */
final class DynamicRedstone {
	private static final int MAX_CACHED = 1024;
	private static final Map<Key, Boolean> EMITS = new ConcurrentHashMap<>();

	private DynamicRedstone() {
	}

	static boolean emitsAtRuntime(DynamicContentDefinition definition) {
		String source = definition.behaviorSource();
		if (source == null || source.isEmpty()) return false;
		Key key = new Key(source);
		Boolean known = EMITS.get(key);
		if (known != null) return known;
		boolean emits = source.contains("setRedstone(") || source.contains("setStrongRedstone(")
				|| source.contains("\"getSignal\"") || source.contains("\"getDirectSignal\"")
				|| source.contains("Wireless.receiver(") || source.contains("RedstoneParts.pulse(");
		if (EMITS.size() >= MAX_CACHED) EMITS.clear();
		EMITS.put(key, emits);
		return emits;
	}

	/** Behavior sources are immutable and shared by one catalog revision's definition, so identity is the key. */
	private record Key(String source) {
		@Override public boolean equals(Object other) {
			return other instanceof Key key && key.source == source;
		}

		@Override public int hashCode() {
			return System.identityHashCode(source);
		}
	}
}
