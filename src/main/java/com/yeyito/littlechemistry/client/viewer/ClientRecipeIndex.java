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
	private final Map<String, List<String>> categoriesByCatalyst = new HashMap<>();

	ClientRecipeIndex(ViewerSnapshot snapshot) {
		this.snapshot = snapshot;
		for (int index = 0; index < snapshot.categories().size(); index++) {
			ViewerSnapshot.Category category = snapshot.categories().get(index);
			categoryOrder.put(category.id(), index);
			for (ItemStack catalyst : category.catalysts()) {
				categoriesByCatalyst.computeIfAbsent(ViewerKeys.key(catalyst), key -> new ArrayList<>()).add(category.id());
			}
		}
		for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) {
			byCategory.computeIfAbsent(recipe.category(), key -> new ArrayList<>()).add(recipe);
			index(byOutput, recipe, recipe.outputs());
			index(byInput, recipe, recipe.inputs());
		}
	}

	private static void index(Map<String, List<ViewerSnapshot.Recipe>> map, ViewerSnapshot.Recipe recipe,
			List<ViewerSnapshot.Slot> slots) {
		Set<String> seen = new HashSet<>();
		for (ViewerSnapshot.Slot slot : slots) {
			for (ItemStack stack : slot.stacks()) {
				String key = ViewerKeys.key(stack);
				if (seen.add(key)) map.computeIfAbsent(key, ignored -> new ArrayList<>()).add(recipe);
			}
		}
	}

	public static ClientRecipeIndex get() {
		return current;
	}

	static void replace(ViewerSnapshot snapshot) {
		current = new ClientRecipeIndex(snapshot);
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

	/** Recipes that produce the stack, grouped by category in snapshot order. */
	public List<Group> recipesFor(ItemStack focus) {
		return group(byOutput.getOrDefault(ViewerKeys.key(focus), List.of()), List.of());
	}

	/** Recipes that consume the stack, preceded by every category it is a crafting station for. */
	public List<Group> usesOf(ItemStack focus) {
		String key = ViewerKeys.key(focus);
		return group(byInput.getOrDefault(key, List.of()), categoriesByCatalyst.getOrDefault(key, List.of()));
	}

	public boolean isCatalyst(ItemStack stack) {
		return categoriesByCatalyst.containsKey(ViewerKeys.key(stack));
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
