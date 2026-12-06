package com.yeyito.littlechemistry.content;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Another workstation whose recipes this one shares (an electric mortar shares the stone mortar's): every recipe
 * cached for {@code workstation} also works here with no AI call, and this workstation's AI sees them for consistency.
 *
 * @param workstation the generated workstation's content name ({@code stone_mortar})
 * @param slots       this workstation's input slot id -> the parent's input slot id, for slots whose ids differ. Slots
 *                    left out map to the parent slot with the same id, else to the parent's input slot in the same
 *                    position among input slots.
 */
public record DynamicWorkstationParent(String workstation, Map<String, String> slots) {
	public static final int MAX_PARENTS = 4;
	private static final String SLOT_ID = "[a-z][a-z0-9_]{0,63}";

	public DynamicWorkstationParent {
		if (workstation != null && workstation.startsWith("little_chemistry:")) {
			workstation = workstation.substring("little_chemistry:".length());
		}
		if (workstation == null || !workstation.matches("[a-z0-9_]{1,64}")) {
			throw new IllegalArgumentException("recipesFrom needs a generated workstation content name such as "
					+ "stone_mortar, not: " + workstation);
		}
		Map<String, String> copied = new LinkedHashMap<>();
		if (slots != null) {
			if (slots.size() > DynamicWorkstationSpec.MAX_SLOTS) {
				throw new IllegalArgumentException("recipesFrom slot map is too large");
			}
			for (Map.Entry<String, String> entry : slots.entrySet()) {
				if (entry.getKey() == null || !entry.getKey().matches(SLOT_ID)
						|| entry.getValue() == null || !entry.getValue().matches(SLOT_ID)) {
					throw new IllegalArgumentException("recipesFrom slot map entries must be slot ids: "
							+ entry.getKey() + " -> " + entry.getValue());
				}
				copied.put(entry.getKey(), entry.getValue());
			}
		}
		if (copied.values().stream().distinct().count() != copied.size()) {
			throw new IllegalArgumentException("recipesFrom maps two slots onto the same parent slot");
		}
		slots = java.util.Collections.unmodifiableMap(copied);
	}

	/** Shares {@code workstation}'s recipes with slots matched by id, else by position. */
	public static DynamicWorkstationParent of(String workstation) {
		return new DynamicWorkstationParent(workstation, Map.of());
	}

	/** Shares {@code workstation}'s recipes with explicit {@code thisSlot -> parentSlot} pairs. */
	public static DynamicWorkstationParent of(String workstation, Map<String, String> slots) {
		return new DynamicWorkstationParent(workstation, slots);
	}
}
