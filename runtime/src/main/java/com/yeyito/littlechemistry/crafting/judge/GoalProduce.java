package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An exact recipe a goal exists for: once the goal is made, putting exactly {@code inputs} in it (a made station), or
 * beside it in a grid (a made tool), gives {@code count} of {@code item} at once, with no AI. Inputs are item ids or
 * item tags with counts (slots of one item add up).
 */
public record GoalProduce(String item, int count, List<Input> inputs) {
	public GoalProduce {
		if (item == null || item.isBlank()) throw new IllegalArgumentException("A produce names its item");
		count = Math.max(1, Math.min(64, count));
		inputs = inputs == null ? List.of() : List.copyOf(inputs);
		if (inputs.isEmpty()) throw new IllegalArgumentException("A produce lists its inputs");
	}

	public record Input(String item, String tag, int count) {
		public Input {
			if ((item == null || item.isBlank()) == (tag == null || tag.isBlank())) {
				throw new IllegalArgumentException("A produce input is an item or a tag");
			}
			count = Math.max(1, count);
		}

		boolean accepts(ItemStack stack) {
			if (item != null) return JudgeItems.id(stack).equals(item);
			Identifier id = Identifier.tryParse(tag.startsWith("#") ? tag.substring(1) : tag);
			return id != null && stack.is(TagKey.create(Registries.ITEM, id));
		}

		JsonObject toJson() {
			JsonObject json = new JsonObject();
			if (item != null) json.addProperty("item", item);
			else json.addProperty("tag", tag);
			json.addProperty("count", count);
			return json;
		}
	}

	/**
	 * Whether {@code stacks} are exactly these inputs: every stack is claimed by an input of its kind and every input
	 * gets exactly its count (stack counts add up). Stacks {@code ignored} accepts (the goal tool itself) are skipped.
	 */
	public boolean matches(List<ItemStack> stacks, java.util.function.Predicate<ItemStack> ignored) {
		Map<Integer, Integer> filled = new HashMap<>();
		for (ItemStack stack : stacks) {
			if (stack == null || stack.isEmpty() || ignored.test(stack)) continue;
			int claimed = -1;
			for (int index = 0; index < inputs.size(); index++) {
				if (inputs.get(index).accepts(stack)) {
					claimed = index;
					break;
				}
			}
			if (claimed < 0) return false;
			filled.merge(claimed, stack.getCount(), Integer::sum);
		}
		for (int index = 0; index < inputs.size(); index++) {
			if (filled.getOrDefault(index, 0) != inputs.get(index).count()) return false;
		}
		return true;
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("item", item);
		json.addProperty("count", count);
		JsonArray encoded = new JsonArray();
		inputs.forEach(input -> encoded.add(input.toJson()));
		json.add("inputs", encoded);
		return json;
	}

	/** Reads a list; entries that are not valid are skipped. */
	public static List<GoalProduce> listFromJson(JsonElement element) {
		List<GoalProduce> produces = new ArrayList<>();
		if (!(element instanceof JsonArray array)) return produces;
		for (JsonElement entry : array) {
			if (!(entry instanceof JsonObject json)) continue;
			try {
				List<Input> inputs = new ArrayList<>();
				if (json.get("inputs") instanceof JsonArray encoded) {
					for (JsonElement value : encoded) {
						JsonObject input = value.getAsJsonObject();
						inputs.add(new Input(JudgeText.string(input, "item"), JudgeText.string(input, "tag"),
								JudgeText.integer(input, "count", 1)));
					}
				}
				produces.add(new GoalProduce(JudgeText.string(json, "item"), JudgeText.integer(json, "count", 1), inputs));
			} catch (RuntimeException skipped) {
				// One bad entry must not drop the goal.
			}
		}
		return produces;
	}

	public static JsonArray listToJson(List<GoalProduce> produces) {
		JsonArray array = new JsonArray();
		produces.forEach(produce -> array.add(produce.toJson()));
		return array;
	}
}
