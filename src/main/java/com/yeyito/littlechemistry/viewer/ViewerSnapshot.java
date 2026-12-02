package com.yeyito.littlechemistry.viewer;

import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Objects;

/**
 * Viewer-ready copy of every recipe the server knows, sent to clients because 26.3 clients no
 * longer receive the server's recipes. Stacks are display copies; nothing here is authoritative.
 */
public record ViewerSnapshot(long revision, List<Category> categories, List<Recipe> recipes) {
	public static final ViewerSnapshot EMPTY = new ViewerSnapshot(-1, List.of(), List.of());

	public ViewerSnapshot {
		categories = List.copyOf(categories);
		recipes = List.copyOf(recipes);
	}

	public Category category(String id) {
		for (Category category : categories) {
			if (category.id().equals(id)) return category;
		}
		return null;
	}

	/**
	 * How the client lays out a category's recipes. Input slot order per layout: CRAFTING is the grid in row order
	 * (zero width = shapeless); COOKING, SINGLE and FUEL take one input; SMITHING is [template, base, addition];
	 * BREWING is [reagent, base] plus an optional [fuel]; ANVIL is [input, addition] with the level cost in
	 * {@code duration}; GRINDSTONE is [top, bottom]. Every layout shows the first output slot as the result.
	 * Any category may use any layout, so non-vanilla stations can reuse them.
	 */
	public enum Layout {
		CRAFTING,
		COOKING,
		SINGLE,
		SMITHING,
		FUEL,
		WORKSTATION,
		BREWING,
		ANVIL,
		GRINDSTONE
	}

	/**
	 * One recipe tab. {@code workstation} names the generated workstation content for workstation
	 * categories and is empty otherwise.
	 */
	public record Category(String id, String title, Layout layout, ItemStack icon, List<ItemStack> catalysts,
			String workstation) {
		public Category {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(title, "title");
			Objects.requireNonNull(layout, "layout");
			icon = icon == null ? ItemStack.EMPTY : icon;
			catalysts = List.copyOf(catalysts);
			workstation = workstation == null ? "" : workstation;
		}
	}

	/**
	 * One displayable recipe. Crafting recipes use {@code width}×{@code height} input slots in row order;
	 * a zero width means shapeless. Cooking and fuel recipes carry their duration in ticks.
	 */
	public record Recipe(String id, String category, int width, int height, List<Slot> inputs, List<Slot> outputs,
			int duration, float experience, String process) {
		public Recipe {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(category, "category");
			inputs = List.copyOf(inputs);
			outputs = List.copyOf(outputs);
			process = process == null ? "" : process;
		}

		public boolean shapeless() {
			return width == 0;
		}
	}

	/**
	 * One recipe slot: its alternatives (cycled on screen), the required or produced count, how a
	 * Little Chemistry recipe treats the ingredient, and the workstation slot it belongs to.
	 */
	public record Slot(String slotId, List<ItemStack> stacks, int count, Use use) {
		public static final Slot EMPTY = new Slot("", List.of(), 0, Use.DEFAULT);

		public Slot {
			slotId = slotId == null ? "" : slotId;
			stacks = List.copyOf(stacks);
			use = use == null ? Use.DEFAULT : use;
		}

		public static Slot of(List<ItemStack> stacks) {
			if (stacks.isEmpty()) return EMPTY;
			return new Slot("", stacks, Math.max(1, stacks.getFirst().getCount()), Use.DEFAULT);
		}

		public boolean isEmpty() {
			return stacks.isEmpty();
		}
	}

	public enum Use {
		DEFAULT,
		CONSUME,
		KEEP,
		DAMAGE
	}
}
