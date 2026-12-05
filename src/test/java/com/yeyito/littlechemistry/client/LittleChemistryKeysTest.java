package com.yeyito.littlechemistry.client;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class LittleChemistryKeysTest {
	/**
	 * Vanilla 26.3's plain-key defaults (SDL scancodes) from {@code Options}' key mappings: forward 26 (W), left 4 (A),
	 * back 22 (S), right 7 (D), jump 44, sneak 225, sprint 224, inventory 8 (E), swapOffhand 9 (F), drop 20 (Q),
	 * chat 23 (T), playerlist 43 (Tab), command 56 (/), friends 18 (O), socialInteractions 19 (P), screenshot 59,
	 * togglePerspective 62, fullscreen 68, advancements 15 (L), quickActions 10 (G), toggleGui 58,
	 * toggleSpectatorShaderEffects 61, hotbar 30-38, saveToolbarActivator 6 (C), loadToolbarActivator 27 (X). Debug
	 * mappings act only with F3 held.
	 */
	private static final Map<Integer, String> VANILLA = new HashMap<>();

	static {
		List<Object[]> defaults = List.of(new Object[] {26, "forward"}, new Object[] {4, "left"},
				new Object[] {22, "back"}, new Object[] {7, "right"}, new Object[] {44, "jump"},
				new Object[] {225, "sneak"}, new Object[] {224, "sprint"}, new Object[] {8, "inventory"},
				new Object[] {9, "swapOffhand"}, new Object[] {20, "drop"}, new Object[] {23, "chat"},
				new Object[] {43, "playerlist"}, new Object[] {56, "command"}, new Object[] {18, "friends"},
				new Object[] {19, "socialInteractions"}, new Object[] {59, "screenshot"},
				new Object[] {62, "togglePerspective"}, new Object[] {68, "fullscreen"},
				new Object[] {15, "advancements"}, new Object[] {10, "quickActions"}, new Object[] {58, "toggleGui"},
				new Object[] {61, "toggleSpectatorShaderEffects"}, new Object[] {6, "saveToolbarActivator"},
				new Object[] {27, "loadToolbarActivator"});
		for (Object[] entry : defaults) VANILLA.put((Integer) entry[0], (String) entry[1]);
		for (int slot = 1; slot <= 9; slot++) VANILLA.put(29 + slot, "hotbar." + slot);
	}

	@Test
	void defaultsClashWithNeitherVanillaNorEachOther() {
		Map<Integer, String> seen = new HashMap<>();
		Map<String, Integer> keys = LittleChemistryKeys.all();
		assertEquals(13, keys.size());
		for (Map.Entry<String, Integer> entry : keys.entrySet()) {
			int key = entry.getValue();
			if (key < 0) continue;
			assertNull(VANILLA.get(key), entry.getKey() + " clashes with vanilla key." + VANILLA.get(key));
			String previous = seen.put(key, entry.getKey());
			assertNull(previous, entry.getKey() + " clashes with " + previous);
		}
	}

	@Test
	void documentedDefaults() {
		Map<String, Integer> keys = LittleChemistryKeys.all();
		assertEquals(21, keys.get("key.little_chemistry.show_recipes"));
		assertEquals(24, keys.get("key.little_chemistry.show_uses"));
		assertEquals(12, keys.get("key.little_chemistry.toggle_ingredients"));
		assertEquals(28, keys.get("key.little_chemistry.quest_log"));
		assertEquals(17, keys.get("key.little_chemistry.npc_talk"));
		assertEquals(List.of(29, 11, 13, 14), List.of(keys.get("key.little_chemistry.ability_1"),
				keys.get("key.little_chemistry.ability_2"), keys.get("key.little_chemistry.ability_3"),
				keys.get("key.little_chemistry.ability_4")));
	}
}
