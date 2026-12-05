package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.InputConstants;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Default keys of every Little Chemistry key mapping, in one place so they can be checked against vanilla 26.3's
 * defaults and each other ({@code LittleChemistryKeysTest}). Values are SDL scancodes; -1 is unbound.
 *
 * <p>Vanilla 26.3 plain-key defaults: W A S D, Space, Shift, Ctrl, E (inventory), F (offhand), Q (drop), T (chat),
 * Tab, / (command), O (social), P (social interactions), L (advancements), G (quick actions), C and X (toolbars),
 * 1-9, F1 F2 F4 F5 F11. F3 combinations (F3+B, F3+H, F3+V...) only act while F3 is held and are not counted.</p>
 */
public final class LittleChemistryKeys {
	public static final int SHOW_RECIPES = InputConstants.KEY_R;
	public static final int SHOW_USES = InputConstants.KEY_U;
	public static final int RECIPE_BACK = InputConstants.KEY_BACKSPACE;
	/** Pressed with Ctrl in container screens. Was O, which is vanilla's social (friends) key in 26.3. */
	public static final int TOGGLE_INGREDIENTS = InputConstants.KEY_I;
	public static final int CHEMISTRY_TREE = InputConstants.UNKNOWN.getValue();
	public static final int VEHICLE_ACTION_1 = InputConstants.KEY_V;
	public static final int VEHICLE_ACTION_2 = InputConstants.KEY_B;
	public static final int QUEST_LOG = InputConstants.KEY_Y;
	/** Was G, which is vanilla's Quick Actions key in 26.3. */
	public static final int NPC_TALK = InputConstants.KEY_N;
	public static final int[] ABILITIES = {InputConstants.KEY_Z, InputConstants.KEY_H, InputConstants.KEY_J,
			InputConstants.KEY_K};

	private LittleChemistryKeys() {
	}

	/** Every mapping's translation key and default. */
	public static Map<String, Integer> all() {
		Map<String, Integer> keys = new LinkedHashMap<>();
		keys.put("key.little_chemistry.show_recipes", SHOW_RECIPES);
		keys.put("key.little_chemistry.show_uses", SHOW_USES);
		keys.put("key.little_chemistry.recipe_back", RECIPE_BACK);
		keys.put("key.little_chemistry.toggle_ingredients", TOGGLE_INGREDIENTS);
		keys.put("key.little_chemistry.chemistry_tree", CHEMISTRY_TREE);
		keys.put("key.little_chemistry.vehicle_action_1", VEHICLE_ACTION_1);
		keys.put("key.little_chemistry.vehicle_action_2", VEHICLE_ACTION_2);
		keys.put("key.little_chemistry.quest_log", QUEST_LOG);
		keys.put("key.little_chemistry.npc_talk", NPC_TALK);
		for (int index = 0; index < ABILITIES.length; index++) {
			keys.put("key.little_chemistry.ability_" + (index + 1), ABILITIES[index]);
		}
		return keys;
	}
}
