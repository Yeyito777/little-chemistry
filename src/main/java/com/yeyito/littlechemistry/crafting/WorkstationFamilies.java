package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicWorkstationParent;
import com.yeyito.littlechemistry.content.DynamicWorkstationRecipeDataSchema;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import net.minecraft.world.item.ItemStack;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Workstation families: a workstation that declares {@code recipesFrom} another (an electric mortar from the stone
 * mortar) shares every recipe cached for it, transitively. Recipes match by the captured ingredients translated to the
 * ancestor's slots (item, components, and required count per slot); process ids and cache discriminators are each
 * station's own and are not compared.
 */
public final class WorkstationFamilies {
	/**
	 * Which recipe a family member runs for some inputs. A working recipe of its own (cached before it joined the
	 * family, or invented for inputs its ancestors lacked) keeps its result, so linking stations never changes what a
	 * station already makes; inputs it makes nothing from (none cached, or a rejection) use what an ancestor makes.
	 *
	 * @param own          the member's own recipe or alternate for these inputs, or null
	 * @param ownWorks     whether {@code own} makes something (not a rejection, output still exists)
	 * @param inherited    the recipe an ancestor has for these inputs, or null; only asked when {@code own} doesn't work
	 */
	public static <R> R runs(R own, boolean ownWorks, Supplier<R> inherited) {
		if (own != null && ownWorks) return own;
		R shared = inherited.get();
		return shared != null ? shared : own;
	}

	/** Ancestors are followed at most this many links up. */
	public static final int MAX_DEPTH = 4;

	private WorkstationFamilies() {
	}

	/** One ancestor of a workstation and how the workstation's input slots map onto the ancestor's. */
	public record Link(DynamicContentDefinition ancestor, Map<String, String> childToAncestor) {
	}

	/** Checks a new or relinked workstation's {@code recipesFrom} against the catalog; throws with a model-facing reason. */
	public static void validate(String childName, DynamicWorkstationSpec spec,
			Function<String, DynamicContentDefinition> lookup) {
		if (spec == null) return;
		for (DynamicWorkstationParent parent : spec.recipesFrom()) {
			if (parent.workstation().equals(childName)) {
				throw new IllegalArgumentException("A workstation cannot share recipes with itself");
			}
			DynamicContentDefinition definition = lookup.apply(parent.workstation());
			if (definition == null || definition.workstation() == null) {
				throw new IllegalArgumentException("recipesFrom names `" + parent.workstation() + "`, which is not a "
						+ "workstation in this world (workstations are under existing/blocks/ with a workstation spec)");
			}
			for (Map.Entry<String, String> entry : parent.slots().entrySet()) {
				DynamicWorkstationSlot target = definition.workstation().slot(entry.getValue());
				if (target == null || !target.role().capturesRecipeInput()) {
					throw new IllegalArgumentException("recipesFrom " + parent.workstation() + " maps '" + entry.getKey()
							+ "' to '" + entry.getValue() + "', which is not one of its recipe-input slots");
				}
			}
			if (reaches(parent.workstation(), childName, lookup)) {
				throw new IllegalArgumentException("recipesFrom " + parent.workstation() + " would make a loop: it already "
						+ "shares recipes from " + childName);
			}
		}
	}

	/** Whether following recipesFrom links up from {@code start} reaches {@code target}. */
	static boolean reaches(String start, String target, Function<String, DynamicContentDefinition> lookup) {
		ArrayDeque<String> queue = new ArrayDeque<>(List.of(start));
		Set<String> seen = new HashSet<>();
		while (!queue.isEmpty()) {
			String name = queue.removeFirst();
			if (name.equals(target)) return true;
			if (!seen.add(name)) continue;
			DynamicContentDefinition definition = lookup.apply(name);
			if (definition == null || definition.workstation() == null) continue;
			for (DynamicWorkstationParent parent : definition.workstation().recipesFrom()) queue.add(parent.workstation());
		}
		return false;
	}

	/**
	 * Every ancestor of {@code child} (parents first), each with the child-to-ancestor input slot map. Missing ancestors,
	 * loops, and ancestors whose slots cannot all be reached are skipped.
	 */
	public static List<Link> ancestors(DynamicContentDefinition child, Function<String, DynamicContentDefinition> lookup) {
		List<Link> result = new ArrayList<>();
		if (child == null || child.workstation() == null || child.workstation().recipesFrom().isEmpty()) return result;
		record Pending(DynamicContentDefinition definition, Map<String, String> map, int depth) {
		}
		ArrayDeque<Pending> queue = new ArrayDeque<>();
		Map<String, String> identity = new LinkedHashMap<>();
		for (DynamicWorkstationSlot slot : child.workstation().slots()) {
			if (slot.role().capturesRecipeInput()) identity.put(slot.id(), slot.id());
		}
		queue.add(new Pending(child, identity, 0));
		Set<String> seen = new HashSet<>(List.of(child.name()));
		while (!queue.isEmpty()) {
			Pending current = queue.removeFirst();
			if (current.depth() >= MAX_DEPTH) continue;
			for (DynamicWorkstationParent parent : current.definition().workstation().recipesFrom()) {
				DynamicContentDefinition ancestor = lookup.apply(parent.workstation());
				if (ancestor == null || ancestor.workstation() == null || !seen.add(ancestor.name())) continue;
				Map<String, String> step = slotMap(current.definition().workstation(), ancestor.workstation(),
						parent.slots());
				Map<String, String> composed = new LinkedHashMap<>();
				for (Map.Entry<String, String> entry : current.map().entrySet()) {
					String mapped = step.get(entry.getValue());
					if (mapped != null) composed.put(entry.getKey(), mapped);
				}
				result.add(new Link(ancestor, Map.copyOf(composed)));
				queue.add(new Pending(ancestor, composed, current.depth() + 1));
			}
		}
		return result;
	}

	/**
	 * Maps a workstation's recipe-input slots onto its parent's: explicit pairs first, then equal ids, then the remaining
	 * slots of each role in declaration order. Slots with no counterpart are left out.
	 */
	public static Map<String, String> slotMap(DynamicWorkstationSpec child, DynamicWorkstationSpec parent,
			Map<String, String> explicit) {
		Map<String, String> map = new LinkedHashMap<>();
		Set<String> used = new HashSet<>();
		List<DynamicWorkstationSlot> childInputs = child.slots().stream()
				.filter(slot -> slot.role().capturesRecipeInput()).toList();
		List<DynamicWorkstationSlot> parentInputs = parent.slots().stream()
				.filter(slot -> slot.role().capturesRecipeInput()).toList();
		for (DynamicWorkstationSlot slot : childInputs) {
			String target = explicit.get(slot.id());
			if (target != null && parent.slot(target) != null && used.add(target)) map.put(slot.id(), target);
		}
		for (DynamicWorkstationSlot slot : childInputs) {
			if (map.containsKey(slot.id())) continue;
			DynamicWorkstationSlot same = parent.slot(slot.id());
			if (same != null && same.role().capturesRecipeInput() && !explicit.containsValue(slot.id())
					&& used.add(slot.id())) {
				map.put(slot.id(), slot.id());
			}
		}
		for (DynamicWorkstationSlot slot : childInputs) {
			if (map.containsKey(slot.id())) continue;
			for (DynamicWorkstationSlot candidate : parentInputs) {
				if (candidate.role() == slot.role() && !used.contains(candidate.id())) {
					used.add(candidate.id());
					map.put(slot.id(), candidate.id());
					break;
				}
			}
		}
		return map;
	}

	/** Workstations that share recipes from {@code name}, directly or through others. */
	public static List<DynamicContentDefinition> descendants(String name, Collection<DynamicContentDefinition> catalog,
			Function<String, DynamicContentDefinition> lookup) {
		List<DynamicContentDefinition> result = new ArrayList<>();
		for (DynamicContentDefinition definition : catalog) {
			if (definition.workstation() == null || definition.name().equals(name)) continue;
			for (Link link : ancestors(definition, lookup)) {
				if (link.ancestor().name().equals(name)) {
					result.add(definition);
					break;
				}
			}
		}
		return result;
	}

	/** Recipe identity across a family: each captured slot (translated), its exact item, and its required count. */
	public static final class Key {
		private final List<String> slots;
		private final List<ItemStack> stacks;
		private final List<Integer> counts;
		private final int hash;

		private Key(List<String> slots, List<ItemStack> stacks, List<Integer> counts) {
			this.slots = slots;
			this.stacks = stacks;
			this.counts = counts;
			int value = slots.hashCode() * 31 + counts.hashCode();
			for (ItemStack stack : stacks) value = value * 31 + RecipeIngredient.hash(stack);
			this.hash = value;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) return true;
			if (!(other instanceof Key key) || hash != key.hash || !slots.equals(key.slots)
					|| !counts.equals(key.counts)) return false;
			for (int index = 0; index < stacks.size(); index++) {
				if (!RecipeIngredient.same(stacks.get(index), key.stacks.get(index))) return false;
			}
			return true;
		}

		@Override
		public int hashCode() {
			return hash;
		}
	}

	/**
	 * The family key of captured ingredients after translating their slots through {@code slotMap} (null: keep ids), or
	 * null when a captured slot has no counterpart.
	 */
	public static Key key(List<WorkstationRecipeSignature.Ingredient> ingredients, Map<String, String> slotMap) {
		record Entry(String slot, ItemStack stack, int count) {
		}
		List<Entry> entries = new ArrayList<>(ingredients.size());
		Set<String> slots = new HashSet<>();
		for (WorkstationRecipeSignature.Ingredient ingredient : ingredients) {
			String slot = slotMap == null ? ingredient.slotId() : slotMap.get(ingredient.slotId());
			if (slot == null || !slots.add(slot)) return null;
			entries.add(new Entry(slot, ingredient.stack(), ingredient.count()));
		}
		entries.sort(Comparator.comparing(Entry::slot));
		return new Key(entries.stream().map(Entry::slot).toList(), entries.stream().map(Entry::stack).toList(),
				entries.stream().map(Entry::count).toList());
	}

	/** Inverts a child-to-ancestor slot map. */
	public static Map<String, String> invert(Map<String, String> childToAncestor) {
		Map<String, String> inverse = new LinkedHashMap<>();
		childToAncestor.forEach((child, ancestor) -> inverse.putIfAbsent(ancestor, child));
		return inverse;
	}

	/**
	 * The ancestor's recipe data made to fit the child's schema: kept whole when it already fits; otherwise each of the
	 * child's properties takes the ancestor's value of the same name when that value fits, else the schema's natural
	 * default (first enum value, the middle of a numeric range, false, an empty array, a short filler string).
	 */
	public static JsonObject adaptRecipeData(DynamicWorkstationRecipeDataSchema childSchema, JsonObject ancestorData) {
		JsonObject data = ancestorData == null ? new JsonObject() : ancestorData;
		try {
			childSchema.validateValue(data);
			return data.deepCopy();
		} catch (IllegalArgumentException misfit) {
			JsonElement adapted = adapt(childSchema.schema(), data, childSchema);
			return adapted instanceof JsonObject object ? object : new JsonObject();
		}
	}

	private static JsonElement adapt(JsonObject schema, JsonElement candidate, DynamicWorkstationRecipeDataSchema root) {
		String type = schema.has("type") ? schema.get("type").getAsString() : "object";
		if (type.equals("object")) {
			JsonObject source = candidate instanceof JsonObject object ? object : new JsonObject();
			JsonObject result = new JsonObject();
			JsonObject properties = schema.get("properties") instanceof JsonObject value ? value : new JsonObject();
			Set<String> required = new HashSet<>();
			if (schema.get("required") instanceof JsonArray array) array.forEach(name -> required.add(name.getAsString()));
			for (Map.Entry<String, JsonElement> property : properties.entrySet()) {
				JsonObject propertySchema = property.getValue().getAsJsonObject();
				JsonElement value = source.get(property.getKey());
				if (value != null && fits(propertySchema, value)) result.add(property.getKey(), value.deepCopy());
				else if (required.contains(property.getKey()) || value != null) {
					result.add(property.getKey(), adapt(propertySchema, value, root));
				}
			}
			return result;
		}
		if (candidate != null && fits(schema, candidate)) return candidate.deepCopy();
		if (schema.get("enum") instanceof JsonArray values && !values.isEmpty()) return values.get(0).deepCopy();
		return switch (type) {
			case "boolean" -> new JsonPrimitive(false);
			case "integer", "number" -> {
				BigDecimal minimum = schema.has("minimum") ? schema.get("minimum").getAsBigDecimal() : null;
				BigDecimal maximum = schema.has("maximum") ? schema.get("maximum").getAsBigDecimal() : null;
				BigDecimal value = minimum != null && maximum != null
						? minimum.add(maximum).divide(BigDecimal.valueOf(2))
						: minimum != null ? minimum : maximum != null ? maximum.min(BigDecimal.ZERO) : BigDecimal.ZERO;
				if (type.equals("integer")) {
					value = value.setScale(0, java.math.RoundingMode.HALF_UP);
					if (minimum != null && value.compareTo(minimum) < 0) value = value.add(BigDecimal.ONE);
					if (maximum != null && value.compareTo(maximum) > 0) value = value.subtract(BigDecimal.ONE);
					yield new JsonPrimitive(value.toBigInteger());
				}
				yield new JsonPrimitive(value);
			}
			case "array" -> {
				JsonArray array = new JsonArray();
				int minimum = schema.has("minItems") ? schema.get("minItems").getAsInt() : 0;
				JsonObject items = schema.getAsJsonObject("items");
				for (int index = 0; index < minimum; index++) array.add(adapt(items, null, root));
				yield array;
			}
			default -> {
				int minimum = schema.has("minLength") ? schema.get("minLength").getAsInt() : 0;
				yield new JsonPrimitive("x".repeat(minimum));
			}
		};
	}

	private static boolean fits(JsonObject schema, JsonElement value) {
		JsonObject wrapperSchema = new JsonObject();
		wrapperSchema.addProperty("type", "object");
		JsonObject properties = new JsonObject();
		properties.add("value", schema.deepCopy());
		wrapperSchema.add("properties", properties);
		JsonArray required = new JsonArray();
		required.add("value");
		wrapperSchema.add("required", required);
		JsonObject wrapper = new JsonObject();
		wrapper.add("value", value.deepCopy());
		try {
			new DynamicWorkstationRecipeDataSchema(wrapperSchema).validateValue(wrapper);
			return true;
		} catch (IllegalArgumentException misfit) {
			return false;
		}
	}

	/** {@code "rock=material additive=flux"} (commas or spaces) -> child slot to parent slot. */
	public static Map<String, String> parseSlots(String text) {
		Map<String, String> slots = new LinkedHashMap<>();
		if (text == null || text.isBlank()) return slots;
		for (String pair : text.trim().split("[,\\s]+")) {
			String[] parts = pair.split("=", -1);
			if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
				throw new IllegalArgumentException("Slots are childSlot=parentSlot pairs, e.g. rock=material");
			}
			slots.put(parts[0], parts[1]);
		}
		return slots;
	}
}
