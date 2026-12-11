package com.yeyito.littlechemistry.content;

import java.util.HashSet;
import java.util.List;

/**
 * Optional composable machine capability attached to a generated block definition.
 *
 * <p>{@code recipePolicy} is concise declarative guidance about the feel, balance, and gameplay properties of
 * resulting content. It is appended to workstation recipe user requests and is never used as API system
 * instructions. Input eligibility, consumption, processing, and timing belong in generated behavior and
 * {@code processDescription}; structured per-recipe metadata belongs in {@code recipeDataSchema}.</p>
 */
public record DynamicWorkstationSpec(
		List<DynamicWorkstationSlot> slots,
		DynamicWorkstationUi ui,
		String processDescription,
		String recipePolicy,
		DynamicWorkstationRecipeDataSchema recipeDataSchema,
		DynamicWorkstationParticles particles,
		List<DynamicWorkstationParent> recipesFrom,
		DynamicWorkstationWork work
) {
	public static final int MAX_SLOTS = 54;
	public static final int MAX_PROCESS_DESCRIPTION_LENGTH = 1_024;
	public static final int MAX_RECIPE_POLICY_LENGTH = 16_384;
	/** Legacy source-compatibility alias; workstation policy is never an API system prompt. */
	@Deprecated
	public static final int MAX_RECIPE_SYSTEM_PROMPT_LENGTH = MAX_RECIPE_POLICY_LENGTH;

	/** Source compatibility for factories authored before workstation lifecycle effects became explicit. */
	@Deprecated
	public DynamicWorkstationSpec(List<DynamicWorkstationSlot> slots, DynamicWorkstationUi ui,
			String processDescription, String recipePolicy,
			DynamicWorkstationRecipeDataSchema recipeDataSchema) {
		this(slots, ui, processDescription, recipePolicy, recipeDataSchema,
				DynamicWorkstationParticles.LEGACY_DEFAULTS);
	}

	public DynamicWorkstationSpec(List<DynamicWorkstationSlot> slots, DynamicWorkstationUi ui,
			String processDescription, String recipePolicy,
			DynamicWorkstationRecipeDataSchema recipeDataSchema, DynamicWorkstationParticles particles) {
		this(slots, ui, processDescription, recipePolicy, recipeDataSchema, particles, List.of());
	}

	public DynamicWorkstationSpec(List<DynamicWorkstationSlot> slots, DynamicWorkstationUi ui,
			String processDescription, String recipePolicy, DynamicWorkstationRecipeDataSchema recipeDataSchema,
			DynamicWorkstationParticles particles, List<DynamicWorkstationParent> recipesFrom) {
		this(slots, ui, processDescription, recipePolicy, recipeDataSchema, particles, recipesFrom, null);
	}

	/**
	 * The same workstation placed on the host's station ladder: its tier and work mode (see
	 * {@link DynamicWorkstationWork}). Without it the host's default tier and mode apply.
	 */
	public DynamicWorkstationSpec withWork(DynamicWorkstationWork newWork) {
		return new DynamicWorkstationSpec(slots, ui, processDescription, recipePolicy, recipeDataSchema, particles,
				recipesFrom, newWork);
	}

	/**
	 * The same workstation sharing the recipes of {@code parents} (e.g. an upgrade of a stone mortar shares the
	 * mortar's): see {@link DynamicWorkstationParent}.
	 */
	public DynamicWorkstationSpec withRecipesFrom(DynamicWorkstationParent... parents) {
		return withRecipesFrom(List.of(parents));
	}

	/** As {@link #withRecipesFrom(DynamicWorkstationParent...)}, by content names with slots matched automatically. */
	public DynamicWorkstationSpec withRecipesFrom(String... workstations) {
		return withRecipesFrom(java.util.Arrays.stream(workstations).map(DynamicWorkstationParent::of).toList());
	}

	public DynamicWorkstationSpec withRecipesFrom(List<DynamicWorkstationParent> parents) {
		return new DynamicWorkstationSpec(slots, ui, processDescription, recipePolicy, recipeDataSchema, particles,
				parents, work);
	}

	public DynamicWorkstationSpec {
		if (slots == null) throw new IllegalArgumentException("Workstation slot list is required");
		recipesFrom = recipesFrom == null ? List.of() : List.copyOf(recipesFrom);
		if (recipesFrom.size() > DynamicWorkstationParent.MAX_PARENTS) {
			throw new IllegalArgumentException("A workstation shares recipes with at most "
					+ DynamicWorkstationParent.MAX_PARENTS + " workstations");
		}
		if (recipesFrom.stream().map(DynamicWorkstationParent::workstation).distinct().count() != recipesFrom.size()) {
			throw new IllegalArgumentException("recipesFrom names a workstation twice");
		}
		slots = List.copyOf(slots);
		if (slots.size() < 2 || slots.size() > MAX_SLOTS) {
			throw new IllegalArgumentException("Workstations require 2-" + MAX_SLOTS + " slots");
		}
		if (ui == null) throw new IllegalArgumentException("Workstation UI is required");
		processDescription = DynamicWorkstationValidation.text(processDescription,
				"Workstation process description", MAX_PROCESS_DESCRIPTION_LENGTH, true);
		recipePolicy = DynamicWorkstationValidation.text(recipePolicy,
				"Workstation recipe policy", MAX_RECIPE_POLICY_LENGTH, true);
		if (recipeDataSchema == null) {
			throw new IllegalArgumentException("Workstation recipeData schema is required");
		}
		if (particles == null) {
			throw new IllegalArgumentException("Workstation invention lifecycle particles are required");
		}

		HashSet<String> ids = new HashSet<>();
		boolean hasInput = false;
		int primaryOutputs = 0;
		for (DynamicWorkstationSlot slot : slots) {
			if (!ids.add(slot.id())) throw new IllegalArgumentException("Duplicate workstation slot ID: " + slot.id());
			if (slot.role().capturesRecipeInput()) hasInput = true;
			if (slot.role() == DynamicWorkstationSlotRole.OUTPUT) primaryOutputs++;
			DynamicWorkstationValidation.rectangle("Workstation slot " + slot.id(),
					slot.x(), slot.y(), 18, 18, ui.width(), ui.height());
		}
		if (!hasInput) {
			throw new IllegalArgumentException("Workstations require a recipe input slot");
		}
		if (primaryOutputs != 1) {
			throw new IllegalArgumentException("Workstations require exactly one primary OUTPUT slot");
		}
		for (DynamicWorkstationParent parent : recipesFrom) {
			for (String slotId : parent.slots().keySet()) {
				DynamicWorkstationSlot slot = null;
				for (DynamicWorkstationSlot candidate : slots) if (candidate.id().equals(slotId)) slot = candidate;
				if (slot == null || !slot.role().capturesRecipeInput()) {
					throw new IllegalArgumentException("recipesFrom " + parent.workstation() + " maps '" + slotId
							+ "', which is not one of this workstation's recipe-input slots");
				}
			}
		}
		DynamicWorkstationJson.validateSerializedSize(
				slots, ui, processDescription, recipePolicy, recipeDataSchema, particles);
	}

	/**
	 * Legacy accessor retained for generated source and integrations compiled against older worlds.
	 * The value is declarative user-level output guidance, not system instructions.
	 */
	@Deprecated
	public String recipeSystemPrompt() {
		return recipePolicy;
	}

	public DynamicWorkstationSlot slot(String id) {
		for (DynamicWorkstationSlot slot : slots) {
			if (slot.id().equals(id)) return slot;
		}
		return null;
	}

	/** The single slot with the primary {@link DynamicWorkstationSlotRole#OUTPUT} role. */
	public DynamicWorkstationSlot primaryOutputSlot() {
		for (DynamicWorkstationSlot slot : slots) {
			if (slot.role() == DynamicWorkstationSlotRole.OUTPUT) return slot;
		}
		throw new IllegalStateException("Validated workstation has no primary OUTPUT slot");
	}
}
