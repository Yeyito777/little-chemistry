package com.yeyito.littlechemistry.client;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlainBlock;
import com.yeyito.littlechemistry.content.DynamicPlainFlicker;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.plain.PlainLooks;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flicker of plain block states at any scale: each flickering texture gets one extra atlas slot per phase group
 * ({@code <hash>~pf~<block>~<state>~<texture>~<group>}), placed blocks mesh against the slot of their group (by position),
 * and every client tick the slots whose brightness moved are rewritten, blended between the texture and its dark form
 * (the dark state's art, else black). Cost per tick: a few small texture writes per flickering texture, independent of
 * how many blocks show it; nothing re-meshes and the world's light never changes.
 */
final class PlainFlickerTextures {
	/** Brightness steps written: 32 levels look continuous and keep near-steady patterns from rewriting. */
	private static final int STEPS = 32;

	private record Entry(DynamicPlainFlicker flicker, int group, int[] on, int @Nullable [] dark) {
	}

	private record FlickerKey(DynamicContentDefinition definition, int state) {
		@Override public boolean equals(Object other) {
			return other instanceof FlickerKey key && key.definition == definition && key.state == state;
		}

		@Override public int hashCode() {
			return System.identityHashCode(definition) * 31 + state;
		}
	}

	private static volatile Map<String, Entry> entries = Map.of();
	private static final Map<String, Integer> SHOWN = new HashMap<>();
	private static final Map<FlickerKey, Set<String>> FLICKERING = new ConcurrentHashMap<>();
	private static int writesLastTick;

	private PlainFlickerTextures() {
	}

	static String key(String hash, String definition, String state, String baseTextureId, int group) {
		return hash + "~pf~" + definition + "~" + state + "~" + baseTextureId + "~" + group;
	}

	/**
	 * Base texture ids that flicker in a state: the listed ones, else those whose art differs from the dark state's, else
	 * every texture its faces use. Callable from meshing threads.
	 */
	static Set<String> flickering(DynamicContentDefinition definition, int stateIndex) {
		FlickerKey key = new FlickerKey(definition, stateIndex);
		Set<String> cached = FLICKERING.get(key);
		if (cached != null) return cached;
		Set<String> built = buildFlickering(definition, stateIndex);
		if (FLICKERING.size() > 4096) FLICKERING.clear();
		FLICKERING.put(key, built);
		return built;
	}

	private static Set<String> buildFlickering(DynamicContentDefinition definition, int stateIndex) {
		DynamicPlainBlock plain = definition.block() == null ? null : definition.block().plain();
		DynamicPlainState state = plain == null ? null : plain.state(stateIndex);
		DynamicBlockModel model = definition.blockModel();
		if (state == null || state.flicker() == null || model == null) return Set.of();
		DynamicPlainFlicker flicker = state.flicker();
		if (!flicker.textures().isEmpty()) return Set.copyOf(flicker.textures());
		Set<String> used = new LinkedHashSet<>(model.referencedTextureIds());
		if (state.elements() != null) {
			for (DynamicBlockModelElement element : state.elements()) {
				element.faces().values().forEach(face -> used.add(face.texture()));
			}
		}
		if (flicker.darkState() == null) return Set.copyOf(used);
		Set<String> differing = new LinkedHashSet<>();
		for (String id : used) {
			DynamicBlockTexture on = PlainLooks.texture(model, id, state.name());
			DynamicBlockTexture dark = PlainLooks.texture(model, id, flicker.darkState());
			if (on != null && dark != null && !on.hash().equals(dark.hash())) differing.add(id);
		}
		return Set.copyOf(differing);
	}

	/** Adds the phase copies of every flickering texture to the atlas's wanted slots (client thread, on sync). */
	static void collect(List<DynamicContentDefinition> catalog, Map<String, DynamicTextureSpec> wanted,
			Map<String, List<DynamicTextureSpec>> frames) {
		Map<String, Entry> next = new HashMap<>();
		FLICKERING.clear();
		for (DynamicContentDefinition definition : catalog) {
			DynamicPlainBlock plain = definition.block() == null ? null : definition.block().plain();
			DynamicBlockModel model = definition.blockModel();
			if (plain == null || model == null) continue;
			for (int index = 0; index < plain.states().size(); index++) {
				DynamicPlainState state = plain.states().get(index);
				DynamicPlainFlicker flicker = state.flicker();
				if (flicker == null) continue;
				for (String id : flickering(definition, index)) {
					DynamicBlockTexture on = PlainLooks.texture(model, id, state.name());
					if (on == null) continue;
					DynamicBlockTexture dark = flicker.darkState() == null ? null
							: PlainLooks.texture(model, id, flicker.darkState());
					DynamicTextureSpec onSpec = on.texture();
					DynamicTextureSpec darkSpec = dark == null || dark.texture().width() != onSpec.width()
							|| dark.texture().height() != onSpec.height() ? null : dark.texture();
					for (int group = 0; group < flicker.groups(); group++) {
						String key = key(on.hash(), definition.name(), state.name(), id, group);
						wanted.put(key, onSpec);
						if (darkSpec != null) frames.put(key, List.of(darkSpec));
						next.put(key, new Entry(flicker, group, onSpec.argb(), darkSpec == null ? null : darkSpec.argb()));
					}
				}
			}
		}
		entries = Map.copyOf(next);
		SHOWN.keySet().retainAll(next.keySet());
	}

	/** A slot was rewritten with its plain pixels: draw its current brightness again next tick. */
	static void forget(String key) {
		SHOWN.remove(key);
	}

	/** Client tick: rewrite the phase slots whose brightness step changed. Returns the writes made. */
	static int tick(Minecraft client, GpuTexture texture, BakedBlockAtlas.Pages pages) {
		Map<String, Entry> current = entries;
		writesLastTick = 0;
		if (current.isEmpty() || client.level == null) return 0;
		double time = client.level.getGameTime();
		for (Map.Entry<String, Entry> item : current.entrySet()) {
			BakedBlockAtlas.Slot slot = BakedBlockAtlas.slot(item.getKey());
			DynamicTextureSpec spec = BakedBlockAtlas.pixels(item.getKey());
			if (slot == null || spec == null) continue;
			Entry entry = item.getValue();
			int step = Math.round(entry.flicker().intensity(time, entry.group()) * STEPS);
			Integer shown = SHOWN.get(item.getKey());
			if (shown != null && shown == step) continue;
			BakedBlockAtlas.write(texture, pages, slot, blend(entry.on(), entry.dark(), step / (float) STEPS),
					spec.width(), spec.height());
			SHOWN.put(item.getKey(), step);
			writesLastTick++;
		}
		return writesLastTick;
	}

	/** {@code on} at brightness {@code amount}: blended toward {@code dark}, or its colour scaled toward black. */
	static int[] blend(int[] on, int @Nullable [] dark, float amount) {
		int[] result = new int[on.length];
		for (int index = 0; index < on.length; index++) {
			int a = on[index];
			if (dark == null) {
				int r = Math.round((a >> 16 & 0xFF) * amount);
				int g = Math.round((a >> 8 & 0xFF) * amount);
				int b = Math.round((a & 0xFF) * amount);
				result[index] = a & 0xFF000000 | r << 16 | g << 8 | b;
			} else {
				int d = dark[index];
				result[index] = mix(d >>> 24, a >>> 24, amount) << 24 | mix(d >> 16 & 0xFF, a >> 16 & 0xFF, amount) << 16
						| mix(d >> 8 & 0xFF, a >> 8 & 0xFF, amount) << 8 | mix(d & 0xFF, a & 0xFF, amount);
			}
		}
		return result;
	}

	private static int mix(int from, int to, float amount) {
		return Math.round(from + (to - from) * amount);
	}

	static int flickeringSlots() {
		return entries.size();
	}

	static int writesLastTick() {
		return writesLastTick;
	}
}
