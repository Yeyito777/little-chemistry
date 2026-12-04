package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.viewer.ViewerKeys;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Client lookup tables over the last synchronized recipe snapshot. */
public final class ClientRecipeIndex {
	private static volatile ClientRecipeIndex current = new ClientRecipeIndex(ViewerSnapshot.EMPTY);

	private final ViewerSnapshot snapshot;
	private final Map<String, Integer> categoryOrder = new HashMap<>();
	private final Map<String, List<ViewerSnapshot.Recipe>> byCategory = new HashMap<>();
	private final Map<String, List<ViewerSnapshot.Recipe>> byOutput = new HashMap<>();
	private final Map<String, List<ViewerSnapshot.Recipe>> byInput = new HashMap<>();
	private final Map<String, List<ViewerSnapshot.Recipe>> byOutputBase = new HashMap<>();
	private final Map<String, List<ViewerSnapshot.Recipe>> byInputBase = new HashMap<>();
	private final Map<String, List<String>> categoriesByCatalyst = new HashMap<>();

	ClientRecipeIndex(ViewerSnapshot snapshot) {
		this.snapshot = snapshot;
		for (int index = 0; index < snapshot.categories().size(); index++) {
			ViewerSnapshot.Category category = snapshot.categories().get(index);
			categoryOrder.put(category.id(), index);
			for (ItemStack catalyst : category.catalysts()) {
				categoriesByCatalyst.computeIfAbsent(ViewerKeys.baseKey(catalyst), key -> new ArrayList<>()).add(category.id());
			}
		}
		for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) {
			byCategory.computeIfAbsent(recipe.category(), key -> new ArrayList<>()).add(recipe);
			index(byOutput, recipe, recipe.outputs(), false);
			List<ViewerSnapshot.Slot> inputs = indexedInputs(recipe);
			index(byInput, recipe, inputs, false);
			index(byOutputBase, recipe, recipe.outputs(), true);
			index(byInputBase, recipe, inputs, true);
		}
	}

	/** Brewing fuel appears in every brewing recipe; it is listed under Fuel instead of flooding its uses. */
	private List<ViewerSnapshot.Slot> indexedInputs(ViewerSnapshot.Recipe recipe) {
		ViewerSnapshot.Category category = snapshot.category(recipe.category());
		if (category == null || category.layout() != ViewerSnapshot.Layout.BREWING) return recipe.inputs();
		return recipe.inputs().stream()
				.filter(slot -> !slot.slotId().equals(com.yeyito.littlechemistry.viewer.StationRecipeExport.BREWING_FUEL_SLOT))
				.toList();
	}

	private static void index(Map<String, List<ViewerSnapshot.Recipe>> map, ViewerSnapshot.Recipe recipe,
			List<ViewerSnapshot.Slot> slots, boolean base) {
		Set<String> seen = new HashSet<>();
		for (ViewerSnapshot.Slot slot : slots) {
			for (ItemStack stack : slot.stacks()) {
				String key = base ? ViewerKeys.baseKey(stack) : ViewerKeys.key(stack);
				if (seen.add(key)) map.computeIfAbsent(key, ignored -> new ArrayList<>()).add(recipe);
			}
		}
	}

	public static ClientRecipeIndex get() {
		return current;
	}

	/** Publishes an index built elsewhere (the viewer builds it off the render thread). */
	static void install(ClientRecipeIndex index) {
		current = index;
	}

	static void clear() {
		current = new ClientRecipeIndex(ViewerSnapshot.EMPTY);
	}

	public ViewerSnapshot snapshot() {
		return snapshot;
	}

	public long revision() {
		return snapshot.revision();
	}

	public ViewerSnapshot.Category category(String id) {
		return snapshot.category(id);
	}

	public List<ViewerSnapshot.Recipe> recipesIn(String categoryId) {
		return byCategory.getOrDefault(categoryId, List.of());
	}

	/**
	 * Recipes that produce the exact variant (a red leather helmet, a Sharpness III book), grouped by category in
	 * snapshot order. A variant no recipe makes exactly (a mixed dye colour, a renamed item) falls back to the
	 * recipes for its plain item.
	 */
	public List<Group> recipesFor(ItemStack focus) {
		return group(lookup(byOutput, byOutputBase, focus), List.of());
	}

	/** Recipes that consume the stack, preceded by every category it is a crafting station for. */
	public List<Group> usesOf(ItemStack focus) {
		String base = ViewerKeys.baseKey(focus);
		return group(lookup(byInput, byInputBase, focus), categoriesByCatalyst.getOrDefault(base, List.of()));
	}

	private static List<ViewerSnapshot.Recipe> lookup(Map<String, List<ViewerSnapshot.Recipe>> exact,
			Map<String, List<ViewerSnapshot.Recipe>> base, ItemStack focus) {
		List<ViewerSnapshot.Recipe> found = exact.get(ViewerKeys.key(focus));
		if (found != null && !found.isEmpty()) return found;
		return base.getOrDefault(ViewerKeys.baseKey(focus), List.of());
	}

	public boolean isCatalyst(ItemStack stack) {
		return categoriesByCatalyst.containsKey(ViewerKeys.baseKey(stack));
	}

	private List<Group> group(List<ViewerSnapshot.Recipe> recipes, List<String> stationCategories) {
		Map<String, List<ViewerSnapshot.Recipe>> grouped = new LinkedHashMap<>();
		for (String category : stationCategories) {
			List<ViewerSnapshot.Recipe> all = recipesIn(category);
			if (!all.isEmpty()) grouped.put(category, new ArrayList<>(all));
		}
		List<String> stationOrder = new ArrayList<>(grouped.keySet());
		for (ViewerSnapshot.Recipe recipe : recipes) {
			if (stationOrder.contains(recipe.category())) continue;
			grouped.computeIfAbsent(recipe.category(), key -> new ArrayList<>()).add(recipe);
		}
		List<Group> groups = new ArrayList<>(grouped.size());
		for (Map.Entry<String, List<ViewerSnapshot.Recipe>> entry : grouped.entrySet()) {
			ViewerSnapshot.Category category = snapshot.category(entry.getKey());
			if (category != null) groups.add(new Group(category, List.copyOf(entry.getValue())));
		}
		groups.sort((left, right) -> {
			boolean leftStation = stationOrder.contains(left.category().id());
			boolean rightStation = stationOrder.contains(right.category().id());
			if (leftStation != rightStation) return leftStation ? -1 : 1;
			return Integer.compare(categoryOrder.getOrDefault(left.category().id(), Integer.MAX_VALUE),
					categoryOrder.getOrDefault(right.category().id(), Integer.MAX_VALUE));
		});
		return groups;
	}

	/** One recipe-screen tab: a category with the recipes relevant to the current focus. */
	public record Group(ViewerSnapshot.Category category, List<ViewerSnapshot.Recipe> recipes) {
	}
}
