package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** The {@code state:} keys a definition's world displays read, cached per spec instance. */
public final class DisplayKeys {
	private static final Map<DynamicScreenSpec, List<String>> CACHE = Collections.synchronizedMap(new IdentityHashMap<>());

	private DisplayKeys() {
	}

	public static List<String> stateKeys(DynamicContentDefinition definition) {
		DynamicScreenSpec spec = definition == null ? null : definition.screens();
		if (spec == null || spec.displays().isEmpty()) return List.of();
		List<String> cached = CACHE.get(spec);
		if (cached != null) return cached;
		LinkedHashSet<String> keys = new LinkedHashSet<>();
		for (DynamicDisplay display : spec.displays()) {
			for (String binding : display.bindings()) {
				ScreenBinding parsed = ScreenBinding.parse(binding);
				if (parsed.source() == ScreenBinding.Source.STATE) keys.add(parsed.argument());
			}
		}
		List<String> result = List.copyOf(new ArrayList<>(keys));
		if (CACHE.size() > 512) CACHE.clear();
		CACHE.put(spec, result);
		return result;
	}
}
