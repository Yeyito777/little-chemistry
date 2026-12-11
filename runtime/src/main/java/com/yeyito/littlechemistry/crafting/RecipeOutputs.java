package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * What an invented recipe produces. A recipe's stored output is either a generated content name ({@code dandelion_powder})
 * or, for a recipe that reuses an existing registered item, that item's full registry id ({@code minecraft:bone_meal}).
 * Content names never contain a colon, so the two never collide, and deleting generated content (which removes the
 * recipes whose output names it) never touches registry outputs.
 */
public final class RecipeOutputs {
	/** Operator-only items no recipe may hand out. */
	private static final Set<String> FORBIDDEN = Set.of(
			"minecraft:air", "minecraft:barrier", "minecraft:light", "minecraft:structure_void", "minecraft:debug_stick",
			"minecraft:knowledge_book", "minecraft:command_block_minecart");

	private RecipeOutputs() {
	}

	/** Whether {@code output} is a stored registry-item output rather than a generated content name. */
	public static boolean isRegistryOutput(String output) {
		return output != null && output.indexOf(':') > 0;
	}

	/** Whether a stored output string has a valid shape (it may still be unavailable now). */
	public static boolean isValidStoredOutput(String output) {
		if (output == null) return false;
		if (!isRegistryOutput(output)) return output.matches("[a-z0-9_]{1,64}");
		return output.length() <= 256 && Identifier.tryParse(output) != null;
	}

	/** The stack a recipe hands out, or empty when its output no longer exists or {@code count} does not fit. */
	public static ItemStack stack(String output, int count) {
		ItemStack stack = prototype(output);
		if (stack.isEmpty() || count > stack.getMaxStackSize()) return ItemStack.EMPTY;
		stack.setCount(count);
		return stack;
	}

	/** One of the output, or empty when it no longer exists. */
	public static ItemStack prototype(String output) {
		if (output == null) return ItemStack.EMPTY;
		if (isRegistryOutput(output)) {
			Identifier id = Identifier.tryParse(output);
			Item item = id == null ? null : registryItem(id);
			return item == null ? ItemStack.EMPTY : new ItemStack(item);
		}
		DynamicContentDefinition definition = DynamicContentCatalog.find(output);
		return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
	}

	/**
	 * Any registered item by id, including a host's own items no recipe may hand out (a station, a tool): for showing
	 * and naming what a refusal needs. Null when no such item exists.
	 */
	public static @org.jspecify.annotations.Nullable String registeredItem(String id) {
		Identifier parsed = id == null || !isRegistryOutput(id) ? null : Identifier.tryParse(id);
		Item item = parsed == null ? null : BuiltInRegistries.ITEM.getOptional(parsed).orElse(null);
		if (item == null || item == Items.AIR || DynamicContentObjects.isCarrierItem(item)) return null;
		return parsed.toString();
	}

	/** The stack to show for an output or a registered item ({@link #registeredItem}); empty for neither. */
	public static ItemStack displayStack(String id) {
		ItemStack stack = prototype(id);
		if (!stack.isEmpty()) return stack;
		String registered = registeredItem(id);
		return registered == null ? ItemStack.EMPTY
				: new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(registered)));
	}

	public static boolean available(String output) {
		return !prototype(output).isEmpty();
	}

	/** A recipe-key-safe path segment for an output ({@code minecraft:bone_meal} -> {@code minecraft/bone_meal}). */
	public static String pathSegment(String output) {
		return output == null ? "none" : output.replace(':', '/');
	}

	/** The identity used to compare an output with an ingredient: {@code namespace:path} for both kinds. */
	public static String identity(String output) {
		return isRegistryOutput(output) ? output : Engine.NAMESPACE + ":" + output;
	}

	/** The identity of an ingredient stack: its generated content id when it has one, else its registry id. */
	public static String identity(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return "";
		var content = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		if (content != null) return content.toString();
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/**
	 * Resolves the id an AI wrote for an existing result to the stored output: a generated content name for this world's
	 * inventions ({@code dandelion_powder}, {@code little_chemistry:dandelion_powder}) or a full registry id for every
	 * other registered item ({@code bone_meal} and {@code minecraft:bone_meal} both give {@code minecraft:bone_meal}).
	 *
	 * @throws IllegalArgumentException with a model-facing explanation when nothing usable has that id
	 */
	public static String resolveExisting(String requested, Function<String, DynamicContentDefinition> generated) {
		if (requested == null || requested.isBlank()) {
			throw new IllegalArgumentException("An existing result needs `id`: a registered item id such as "
					+ "minecraft:bone_meal or a generated content name from existing/ (see reference/ITEMS.txt)");
		}
		String trimmed = requested.trim().toLowerCase(java.util.Locale.ROOT);
		Identifier id = Identifier.tryParse(trimmed.indexOf(':') < 0 ? "minecraft:" + trimmed : trimmed);
		if (id == null) throw new IllegalArgumentException("Existing result id is not a valid id: " + requested);
		boolean explicitNamespace = trimmed.indexOf(':') >= 0;
		String path = id.getPath();
		if ((!explicitNamespace || Engine.NAMESPACE.equals(id.getNamespace())) && path.matches("[a-z0-9_]{1,64}")
				&& generated.apply(path) != null) {
			return path;
		}
		if (Engine.NAMESPACE.equals(id.getNamespace())) {
			Item item = registryItem(id);
			if (item == null) {
				throw new IllegalArgumentException("No generated content is named `" + path + "` (names are the "
						+ "directory names under existing/, see reference/ITEMS.txt)");
			}
			return id.toString();
		}
		Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		if (item == null || item == Items.AIR) {
			throw new IllegalArgumentException("No registered item has the id `" + id + "` (search reference/ITEMS.txt)");
		}
		if (registryItem(id) == null) {
			throw new IllegalArgumentException("`" + id + "` is an operator-only item and cannot be a recipe result");
		}
		return id.toString();
	}

	/** Whether a registered item may be a recipe's existing result. */
	public static boolean isGivable(Identifier id) {
		return registryItem(id) != null;
	}

	/** A registered item a recipe may hand out: never air, carrier infrastructure, wands, or operator blocks. */
	static Item registryItem(Identifier id) {
		Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		if (item == null || item == Items.AIR || FORBIDDEN.contains(id.toString())) return null;
		if (DynamicContentObjects.isCarrierItem(item)) return null;
		if (Engine.NAMESPACE.equals(id.getNamespace())
				&& !id.getPath().equals("crafting_table_on_a_stick")) return null;
		if (item instanceof BlockItem block && block.getBlock() instanceof net.minecraft.world.level.block.GameMasterBlock) {
			return null;
		}
		return item;
	}

	/**
	 * Why handing out {@code outputCount} of {@code output} for these ingredients would duplicate items, or null. A
	 * recipe may give back an item it uses (a repaired tool, three logs made into one) but never more of it than the
	 * recipe consumes: a kept catalyst or tool produced again, or two out for one in, is a duplication loop.
	 *
	 * @param consumed ingredient identity ({@link #identity}) -> how many of it one craft consumes
	 * @param present  identities of every ingredient the recipe uses, consumed or not
	 */
	public static String duplicationProblem(String output, int outputCount, Map<String, Integer> consumed,
			Set<String> present) {
		String identity = identity(output);
		if (!present.contains(identity)) return null;
		int spent = consumed.getOrDefault(identity, 0);
		if (outputCount <= spent) return null;
		return spent == 0
				? "The result `" + identity + "` is an ingredient this recipe keeps, so it would duplicate it. Choose a "
						+ "different result, or reuse it only when the recipe consumes at least as many as it gives."
				: "The result `" + identity + "` is also an ingredient: the recipe consumes " + spent + " but would give "
						+ outputCount + ", duplicating it. Give at most " + spent + " or choose a different result.";
	}
}
