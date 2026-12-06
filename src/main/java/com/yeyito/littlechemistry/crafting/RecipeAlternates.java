package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Other input sets that make the same result as a recipe the AI just wrote ({@code "alternates"} in result.json): the
 * same pattern in other wood, stone or metal, or an equivalent ingredient. Each is cached as an ordinary recipe for the
 * same result. Crafting alternates are a full grid or variants of some original slots; workstation alternates swap the
 * items in some captured slots and keep the counts, uses and recipeData.
 *
 * @param entries the alternate input sets, already expanded (tags) and deduplicated
 * @param notes   what was left out while expanding, for the model
 */
public record RecipeAlternates(List<Alternate> entries, List<String> notes) {
	public static final RecipeAlternates NONE = new RecipeAlternates(List.of(), List.of());
	public static final String CONTRACT_PATH = "reference/contracts/alternates.md";
	/** Entries the model may declare. */
	public static final int MAX_DECLARED = 8;
	/** Recipes those entries may expand to (a tag of every wood is about a dozen). */
	public static final int MAX_RECIPES = 24;

	public RecipeAlternates {
		entries = entries == null ? List.of() : List.copyOf(entries);
		notes = notes == null ? List.of() : List.copyOf(notes);
	}

	public boolean isEmpty() {
		return entries.isEmpty();
	}

	/**
	 * One alternate input set. Crafting: either {@code grid} (width x height stored ids, "" for empty) or
	 * {@code replace} (original slot index as text -> stored id). Workstation: {@code replace} (slot id -> stored id).
	 * Stored ids are what {@link RecipeOutputs} stores: generated content names or full registry ids.
	 */
	public record Alternate(int width, int height, List<String> grid, Map<String, String> replace, int outputCount) {
		public Alternate {
			grid = grid == null ? null : List.copyOf(grid);
			replace = replace == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(replace));
			if (outputCount < 1 || outputCount > 64) throw new IllegalArgumentException("outputCount must be 1-64");
		}

		/** Text form used to drop duplicate alternates. */
		String canonical() {
			return grid != null ? width + "x" + height + grid : new java.util.TreeMap<>(replace).toString();
		}
	}

	/**
	 * Parses and checks {@code "alternates"} against the request's recipe context. Throws with a model-facing reason
	 * for anything malformed; quietly skips (with a note) entries that only repeat the original or each other.
	 *
	 * @param output the stored result when it already exists (an existing-item result), else null; used to refuse
	 *               alternates that would turn the result into more of itself
	 */
	public static RecipeAlternates parse(JsonElement value, JsonObject context, int defaultCount, int capacity,
			List<CraftingIngredientUse> originalUses, String output, Function<String, DynamicContentDefinition> generated,
			Function<String, List<String>> tags) {
		if (value == null || value.isJsonNull()) return NONE;
		if (!(value instanceof JsonArray declared)) {
			throw new IllegalArgumentException("alternates must be an array (see " + CONTRACT_PATH + ")");
		}
		if (declared.isEmpty()) return NONE;
		if (declared.size() > MAX_DECLARED) {
			throw new IllegalArgumentException("At most " + MAX_DECLARED + " alternates entries; use variants with a tag "
					+ "for many materials (see " + CONTRACT_PATH + ")");
		}
		String type = context == null || !context.has("recipeType") ? "" : context.get("recipeType").getAsString();
		boolean workstation = type.equals("workstation");
		if (!workstation && !(type.equals("crafting") && context.get("grid") instanceof JsonArray)) {
			throw new IllegalArgumentException("alternates are only for crafting and workstation recipes; remove the field");
		}
		Original original = workstation ? Original.workstation(context) : Original.crafting(context);
		List<Alternate> entries = new ArrayList<>();
		List<String> notes = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (int index = 0; index < declared.size(); index++) {
			String where = "alternates[" + index + "]";
			if (!(declared.get(index) instanceof JsonObject entry)) {
				throw new IllegalArgumentException(where + " must be an object (see " + CONTRACT_PATH + ")");
			}
			int count = count(entry, where, defaultCount, capacity);
			List<Alternate> expanded = workstation ? workstationEntry(entry, where, count, original, generated, tags)
					: craftingEntry(entry, where, count, original, generated, tags);
			for (Alternate alternate : expanded) {
				if (original.sameAs(alternate) || !seen.add(alternate.canonical())) continue;
				String duplication = duplication(alternate, original, originalUses, output);
				if (duplication != null) throw new IllegalArgumentException(where + ": " + duplication);
				if (entries.size() == MAX_RECIPES) {
					notes.add("Only the first " + MAX_RECIPES + " alternate recipes are kept.");
					return new RecipeAlternates(entries, notes);
				}
				entries.add(alternate);
			}
		}
		return new RecipeAlternates(entries, notes);
	}

	private static int count(JsonObject entry, String where, int defaultCount, int capacity) {
		if (!entry.has("outputCount")) return defaultCount;
		double raw;
		try {
			raw = entry.get("outputCount").getAsDouble();
		} catch (RuntimeException invalid) {
			throw new IllegalArgumentException(where + ".outputCount must be an integer", invalid);
		}
		if (!Double.isFinite(raw) || raw != Math.rint(raw) || raw < 1 || raw > 64) {
			throw new IllegalArgumentException(where + ".outputCount must be an integer from 1 to 64");
		}
		if (raw > capacity) {
			throw new IllegalArgumentException(where + ".outputCount " + (int) raw + " exceeds output capacity " + capacity);
		}
		return (int) raw;
	}

	private static List<Alternate> craftingEntry(JsonObject entry, String where, int count, Original original,
			Function<String, DynamicContentDefinition> generated, Function<String, List<String>> tags) {
		if (entry.has("grid")) {
			only(entry, where, Set.of("width", "height", "grid", "outputCount"));
			int width = dimension(entry, "width", where);
			int height = dimension(entry, "height", where);
			if (!(entry.get("grid") instanceof JsonArray cells) || cells.size() != width * height) {
				throw new IllegalArgumentException(where + ".grid must list width x height ids (null for empty)");
			}
			List<String> grid = new ArrayList<>();
			boolean any = false;
			for (JsonElement cell : cells) {
				if (cell == null || cell.isJsonNull() || cell instanceof JsonPrimitive text && text.getAsString().isBlank()) {
					grid.add("");
					continue;
				}
				grid.add(input(string(cell, where + ".grid"), where, generated));
				any = true;
			}
			if (!any) throw new IllegalArgumentException(where + ".grid is empty");
			return List.of(new Alternate(width, height, grid, null, count));
		}
		only(entry, where, Set.of("slot", "slots", "variants", "outputCount"));
		List<String> slots = new ArrayList<>();
		for (JsonElement slot : slotList(entry, where)) {
			int index;
			try {
				index = slot.getAsInt();
			} catch (RuntimeException invalid) {
				throw new IllegalArgumentException(where + ": crafting slots are grid indexes (0-based)", invalid);
			}
			if (index < 0 || index >= original.grid().size() || original.grid().get(index).isEmpty()) {
				throw new IllegalArgumentException(where + ": slot " + index + " is not an ingredient of this recipe");
			}
			slots.add(Integer.toString(index));
		}
		return variants(entry, where, count, slots, original, generated, tags);
	}

	private static List<Alternate> workstationEntry(JsonObject entry, String where, int count, Original original,
			Function<String, DynamicContentDefinition> generated, Function<String, List<String>> tags) {
		if (entry.has("inputs")) {
			only(entry, where, Set.of("inputs", "outputCount"));
			if (!(entry.get("inputs") instanceof JsonObject inputs) || inputs.isEmpty()) {
				throw new IllegalArgumentException(where + ".inputs must map slot ids to item ids");
			}
			Map<String, String> replace = new LinkedHashMap<>();
			for (Map.Entry<String, JsonElement> input : inputs.entrySet()) {
				requireSlot(input.getKey(), original, where);
				replace.put(input.getKey(), input(string(input.getValue(), where + ".inputs"), where, generated));
			}
			return List.of(new Alternate(0, 0, null, replace, count));
		}
		only(entry, where, Set.of("slot", "slots", "variants", "outputCount"));
		List<String> slots = new ArrayList<>();
		for (JsonElement slot : slotList(entry, where)) {
			String id = string(slot, where + ".slot");
			requireSlot(id, original, where);
			slots.add(id);
		}
		return variants(entry, where, count, slots, original, generated, tags);
	}

	private static List<Alternate> variants(JsonObject entry, String where, int count, List<String> slots,
			Original original, Function<String, DynamicContentDefinition> generated, Function<String, List<String>> tags) {
		if (!(entry.get("variants") instanceof JsonArray variants) || variants.isEmpty()) {
			throw new IllegalArgumentException(where + " needs a variants array of item ids or #tags");
		}
		Set<String> items = new LinkedHashSet<>();
		for (JsonElement variant : variants) {
			String text = string(variant, where + ".variants").trim();
			if (text.startsWith("#")) {
				List<String> members = tags.apply(text.substring(1));
				if (members == null || members.isEmpty()) {
					throw new IllegalArgumentException(where + ": " + text + " is not a known item tag");
				}
				for (String member : members) {
					try {
						items.add(RecipeOutputs.resolveExisting(member, generated));
					} catch (IllegalArgumentException unusable) {
						// Tags can hold operator or technical items; they are just not alternates.
					}
				}
			} else {
				items.add(input(text, where, generated));
			}
		}
		List<Alternate> result = new ArrayList<>();
		for (String item : items) {
			Map<String, String> replace = new LinkedHashMap<>();
			for (String slot : slots) replace.put(slot, item);
			result.add(new Alternate(0, 0, null, replace, count));
		}
		return result;
	}

	private static List<JsonElement> slotList(JsonObject entry, String where) {
		if (entry.has("slot") == entry.has("slots")) {
			throw new IllegalArgumentException(where + " needs exactly one of slot or slots");
		}
		if (entry.has("slot")) return List.of(entry.get("slot"));
		if (!(entry.get("slots") instanceof JsonArray slots) || slots.isEmpty()) {
			throw new IllegalArgumentException(where + ".slots must be a non-empty array");
		}
		return slots.asList();
	}

	private static void requireSlot(String slot, Original original, String where) {
		if (!original.workstationSlots().containsKey(slot)) {
			throw new IllegalArgumentException(where + ": " + slot + " is not a filled input slot of this recipe (slots: "
					+ String.join(", ", original.workstationSlots().keySet()) + ")");
		}
	}

	private static String input(String id, String where, Function<String, DynamicContentDefinition> generated) {
		try {
			return RecipeOutputs.resolveExisting(id, generated);
		} catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException(where + ": " + invalid.getMessage(), invalid);
		}
	}

	private static int dimension(JsonObject entry, String name, String where) {
		try {
			int value = entry.get(name).getAsInt();
			if (value >= 1 && value <= 3) return value;
		} catch (RuntimeException ignored) {
			// reported below
		}
		throw new IllegalArgumentException(where + "." + name + " must be 1, 2, or 3");
	}

	private static String string(JsonElement value, String where) {
		if (!(value instanceof JsonPrimitive primitive) || !primitive.isString()) {
			throw new IllegalArgumentException(where + " entries must be strings");
		}
		return primitive.getAsString();
	}

	private static void only(JsonObject entry, String where, Set<String> allowed) {
		for (String key : entry.keySet()) {
			if (!allowed.contains(key)) {
				throw new IllegalArgumentException(where + ": unknown field " + key + " (allowed: "
						+ String.join(", ", new java.util.TreeSet<>(allowed)) + "; see " + CONTRACT_PATH + ")");
			}
		}
	}

	/** Refuses an alternate that gives back more of an ingredient than it consumes (existing results only). */
	private static String duplication(Alternate alternate, Original original, List<CraftingIngredientUse> originalUses,
			String output) {
		if (output == null) return null;
		Map<String, Integer> consumed = new HashMap<>();
		Set<String> present = new HashSet<>();
		if (original.workstationSlots().isEmpty()) {
			List<String> grid = alternate.grid() != null ? alternate.grid() : original.withReplacements(alternate.replace());
			boolean sameLayout = alternate.grid() == null
					|| alternate.width() == original.width() && alternate.height() == original.height();
			for (int slot = 0; slot < grid.size(); slot++) {
				String item = grid.get(slot);
				if (item.isEmpty()) continue;
				String identity = RecipeOutputs.identity(item);
				present.add(identity);
				CraftingIngredientUse use = sameLayout && slot < originalUses.size() ? originalUses.get(slot)
						: CraftingIngredientUse.DEFAULT;
				if (use != CraftingIngredientUse.KEEP && use != CraftingIngredientUse.DAMAGE) {
					consumed.merge(identity, 1, Integer::sum);
				}
			}
		} else {
			for (Map.Entry<String, OriginalInput> slot : original.workstationSlots().entrySet()) {
				String item = alternate.replace().getOrDefault(slot.getKey(), slot.getValue().item());
				String identity = RecipeOutputs.identity(item);
				present.add(identity);
				if (slot.getValue().consumed()) consumed.merge(identity, slot.getValue().count(), Integer::sum);
			}
		}
		return RecipeOutputs.duplicationProblem(output, alternate.outputCount(), consumed, present);
	}

	/** The recipe's own inputs as stored ids, read from the request context the model saw. */
	record Original(int width, int height, List<String> grid, Map<String, OriginalInput> workstationSlots) {
		static Original crafting(JsonObject context) {
			JsonArray cells = context.getAsJsonArray("grid");
			int width = context.has("width") ? context.get("width").getAsInt() : 3;
			int height = context.has("height") ? context.get("height").getAsInt() : cells.size() / Math.max(1, width);
			List<String> grid = new ArrayList<>();
			for (JsonElement cell : cells) {
				grid.add(cell instanceof JsonObject object && !object.has("empty") ? stored(object) : "");
			}
			return new Original(width, height, grid, Map.of());
		}

		static Original workstation(JsonObject context) {
			Map<String, OriginalInput> slots = new LinkedHashMap<>();
			if (context.get("ingredients") instanceof JsonArray ingredients) {
				for (JsonElement element : ingredients) {
					if (!(element instanceof JsonObject ingredient) || ingredient.has("empty") || !ingredient.has("slot")) continue;
					int count = ingredient.has("requiredCount") ? ingredient.get("requiredCount").getAsInt() : 1;
					String use = ingredient.has("use") ? ingredient.get("use").getAsString() : "consume";
					slots.put(ingredient.get("slot").getAsString(),
							new OriginalInput(stored(ingredient), count, use.equals("consume")));
				}
			}
			return new Original(0, 0, List.of(), slots);
		}

		private static String stored(JsonObject ingredient) {
			if (ingredient.has("dynamicContentId")) {
				String id = ingredient.get("dynamicContentId").getAsString();
				String prefix = LittleChemistry.MOD_ID + ":";
				return id.startsWith(prefix) ? id.substring(prefix.length()) : id;
			}
			return ingredient.has("itemId") ? ingredient.get("itemId").getAsString() : "";
		}

		List<String> withReplacements(Map<String, String> replace) {
			List<String> result = new ArrayList<>(grid);
			replace.forEach((slot, item) -> result.set(Integer.parseInt(slot), item));
			return result;
		}

		/** Whether an alternate only repeats the original inputs. */
		boolean sameAs(Alternate alternate) {
			if (alternate.grid() != null) {
				return alternate.width() == width && alternate.height() == height && alternate.grid().equals(grid);
			}
			for (Map.Entry<String, String> slot : alternate.replace().entrySet()) {
				String before = workstationSlots.isEmpty() ? grid.get(Integer.parseInt(slot.getKey()))
						: workstationSlots.get(slot.getKey()).item();
				if (!before.equals(slot.getValue())) return false;
			}
			return true;
		}
	}

	record OriginalInput(String item, int count, boolean consumed) {
	}

	/** The item ids in an item tag, from the game's loaded tags (empty when unknown). */
	public static List<String> registryTag(String tag) {
		Identifier id = Identifier.tryParse(tag);
		if (id == null) return List.of();
		return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, id))
				.map(set -> set.stream().map(holder -> BuiltInRegistries.ITEM.getKey(holder.value()).toString()).toList())
				.orElse(List.of());
	}

	// ---- Building the cached recipes (server thread) ----

	/**
	 * The crafting signature of an alternate: a full grid, or the original stacks with some slots swapped. Null when an
	 * item no longer exists.
	 */
	public static RecipeSignature craftingSignature(Alternate alternate, RecipeSignature original) {
		List<ItemStack> stacks;
		int width;
		int height;
		if (alternate.grid() != null) {
			width = alternate.width();
			height = alternate.height();
			stacks = new ArrayList<>();
			for (String item : alternate.grid()) {
				ItemStack stack = item.isEmpty() ? ItemStack.EMPTY : RecipeOutputs.prototype(item);
				if (!item.isEmpty() && stack.isEmpty()) return null;
				stacks.add(stack);
			}
		} else {
			width = original.width();
			height = original.height();
			stacks = new ArrayList<>(original.ingredients());
			for (Map.Entry<String, String> slot : alternate.replace().entrySet()) {
				int index = Integer.parseInt(slot.getKey());
				if (index >= stacks.size()) return null;
				ItemStack stack = RecipeOutputs.prototype(slot.getValue());
				if (stack.isEmpty()) return null;
				stacks.set(index, stack);
			}
		}
		return RecipeSignature.fromInput(CraftingInput.of(width, height, stacks));
	}

	/** The original's ingredient uses when the alternate keeps its layout; otherwise every item's default. */
	public static List<CraftingIngredientUse> craftingUses(Alternate alternate, RecipeSignature original,
			RecipeSignature signature, List<CraftingIngredientUse> originalUses) {
		boolean sameLayout = signature.width() == original.width() && signature.height() == original.height();
		return sameLayout ? originalUses : List.of();
	}

	/** The workstation inputs of an alternate: the original captures with some slots' items swapped. Null if gone. */
	public static WorkstationRecipeSignature workstationSignature(Alternate alternate, WorkstationRecipeSignature original) {
		List<WorkstationRecipeSignature.Ingredient> ingredients = new ArrayList<>();
		for (WorkstationRecipeSignature.Ingredient ingredient : original.ingredients()) {
			String swap = alternate.replace().get(ingredient.slotId());
			if (swap == null) {
				ingredients.add(ingredient);
				continue;
			}
			ItemStack stack = RecipeOutputs.prototype(swap);
			if (stack.isEmpty()) return null;
			ingredients.add(new WorkstationRecipeSignature.Ingredient(ingredient.slotId(), stack, ingredient.count(),
					ingredient.use()));
		}
		return new WorkstationRecipeSignature(original.workstationName(), original.processId(), original.discriminator(),
				ingredients);
	}
}
