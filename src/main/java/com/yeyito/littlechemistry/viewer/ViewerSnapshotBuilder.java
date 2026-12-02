package com.yeyito.littlechemistry.viewer;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Collects categories (in display order) and recipes into an immutable {@link ViewerSnapshot}. */
public final class ViewerSnapshotBuilder {
	public static final int MAX_ALTERNATIVES = 256;

	public static final String CRAFTING = "minecraft:crafting";
	public static final String AI_CRAFTING = "little_chemistry:ai_crafting";
	public static final String SMELTING = "minecraft:smelting";
	public static final String AI_SMELTING = "little_chemistry:ai_smelting";
	public static final String BLASTING = "minecraft:blasting";
	public static final String SMOKING = "minecraft:smoking";
	public static final String CAMPFIRE = "minecraft:campfire_cooking";
	public static final String STONECUTTING = "minecraft:stonecutting";
	public static final String SMITHING = "minecraft:smithing";
	public static final String FUEL = "minecraft:fuel";
	/** Invented recipes of vanilla workstations: this prefix plus {@code VanillaStation.id()}. */
	public static final String AI_STATION_PREFIX = "little_chemistry:ai_station/";
	public static final String BREWING = "minecraft:brewing";
	public static final String ANVIL = "minecraft:anvil";
	public static final String GRINDSTONE = "minecraft:grindstone";
	public static final String WORKSTATION_PREFIX = "little_chemistry:workstation/";

	private final Map<String, CategoryBuilder> categories = new LinkedHashMap<>();
	private final List<ViewerSnapshot.Recipe> recipes = new ArrayList<>();

	public CategoryBuilder category(String id, String title, ViewerSnapshot.Layout layout, ItemStack icon) {
		return categories.computeIfAbsent(id, key -> new CategoryBuilder(id, title, layout, icon, ""));
	}

	public CategoryBuilder workstationCategory(String workstationName, String title, ItemStack icon) {
		String id = WORKSTATION_PREFIX + workstationName;
		return categories.computeIfAbsent(id, key -> {
			CategoryBuilder builder = new CategoryBuilder(id, title, ViewerSnapshot.Layout.WORKSTATION, icon, workstationName);
			builder.catalyst(icon);
			return builder;
		});
	}

	public boolean hasCategory(String id) {
		return categories.containsKey(id);
	}

	public int recipeCount() {
		return recipes.size();
	}

	public void recipe(ViewerSnapshot.Recipe recipe) {
		if (!categories.containsKey(recipe.category())) {
			throw new IllegalArgumentException("Unknown recipe viewer category " + recipe.category());
		}
		recipes.add(recipe);
	}

	public void addAll(ViewerSnapshot snapshot) {
		for (ViewerSnapshot.Category category : snapshot.categories()) {
			CategoryBuilder builder = categories.computeIfAbsent(category.id(), key -> new CategoryBuilder(
					category.id(), category.title(), category.layout(), category.icon(), category.workstation()));
			category.catalysts().forEach(builder::catalyst);
		}
		recipes.addAll(snapshot.recipes());
	}

	public ViewerSnapshot build(long revision) {
		List<ViewerSnapshot.Category> built = new ArrayList<>(categories.size());
		for (CategoryBuilder category : categories.values()) built.add(category.build());
		return new ViewerSnapshot(revision, built, recipes);
	}

	public static List<ItemStack> capped(List<ItemStack> stacks) {
		List<ItemStack> result = new ArrayList<>(Math.min(stacks.size(), MAX_ALTERNATIVES));
		for (ItemStack stack : stacks) {
			if (stack == null || stack.isEmpty()) continue;
			result.add(stack);
			if (result.size() >= MAX_ALTERNATIVES) break;
		}
		return result;
	}

	public static final class CategoryBuilder {
		private final String id;
		private final String title;
		private final ViewerSnapshot.Layout layout;
		private final ItemStack icon;
		private final String workstation;
		private final List<ItemStack> catalysts = new ArrayList<>();

		private CategoryBuilder(String id, String title, ViewerSnapshot.Layout layout, ItemStack icon, String workstation) {
			this.id = id;
			this.title = title;
			this.layout = layout;
			this.icon = icon == null ? ItemStack.EMPTY : icon.copyWithCount(1);
			this.workstation = workstation;
		}

		public CategoryBuilder catalyst(ItemStack stack) {
			if (stack == null || stack.isEmpty()) return this;
			for (ItemStack existing : catalysts) {
				if (ItemStack.isSameItemSameComponents(existing, stack)) return this;
			}
			catalysts.add(stack.copyWithCount(1));
			return this;
		}

		public CategoryBuilder catalysts(List<ItemStack> stacks) {
			stacks.forEach(this::catalyst);
			return this;
		}

		private ViewerSnapshot.Category build() {
			ItemStack shown = icon.isEmpty() && !catalysts.isEmpty() ? catalysts.getFirst() : icon;
			return new ViewerSnapshot.Category(id, title, layout, shown, catalysts, workstation);
		}
	}
}
