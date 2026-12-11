package com.yeyito.littlechemistry.realism;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A vanilla shaped recipe that also needs tools lying anywhere else in the grid (recipe type
 * {@code little_chemistry:tooled_shaped}: the usual {@code key}/{@code pattern}/{@code result} plus {@code tools}, a
 * list of ingredients such as {@code "#little_chemistry:tools/saws"}). The pattern keeps its familiar shape; tools
 * are worn by their own crafting remainder. The recipe book and viewer show one concrete layout with the tools in
 * the pattern's free cells, so autofill places them too.
 */
public final class TooledShapedRecipe extends ShapedRecipe {
	static final int MAX_TOOLS = 4;
	/** {@code #little_chemistry:hand_tools}; here rather than in {@link HandTools} so matching needs no registered item. */
	static final TagKey<Item> HAND_TOOLS = TagKey.create(Registries.ITEM,
			Identifier.fromNamespaceAndPath("little_chemistry", "hand_tools"));

	public static final MapCodec<TooledShapedRecipe> MAP_CODEC = RecordCodecBuilder.<TooledShapedRecipe>mapCodec(
			i -> i.group(
							Recipe.CommonInfo.MAP_CODEC.forGetter(o -> o.commonInfo),
							CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(o -> o.bookInfo),
							ShapedRecipePattern.MAP_CODEC.forGetter(o -> o.shape),
							ItemStackTemplate.CODEC.fieldOf("result").forGetter(o -> o.output),
							Ingredient.CODEC.listOf(1, MAX_TOOLS).fieldOf("tools").forGetter(o -> o.tools))
					.apply(i, TooledShapedRecipe::new))
			.validate(TooledShapedRecipe::checkLayout);

	public static final StreamCodec<RegistryFriendlyByteBuf, TooledShapedRecipe> STREAM_CODEC = StreamCodec.composite(
			Recipe.CommonInfo.STREAM_CODEC, o -> o.commonInfo,
			CraftingRecipe.CraftingBookInfo.STREAM_CODEC, o -> o.bookInfo,
			ShapedRecipePattern.STREAM_CODEC, o -> o.shape,
			ItemStackTemplate.STREAM_CODEC, o -> o.output,
			Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list(MAX_TOOLS)), o -> o.tools,
			TooledShapedRecipe::new);

	public static final RecipeSerializer<TooledShapedRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

	private final ShapedRecipePattern shape;
	private final ItemStackTemplate output;
	private final List<Ingredient> tools;

	public TooledShapedRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo,
			ShapedRecipePattern shape, ItemStackTemplate result, List<Ingredient> tools) {
		super(commonInfo, bookInfo, layout(shape, tools).orElse(shape), result);
		this.shape = shape;
		this.output = result;
		this.tools = List.copyOf(tools);
	}

	/** The shape without its tools. */
	public ShapedRecipePattern shape() {
		return shape;
	}

	public List<Ingredient> tools() {
		return tools;
	}

	public ItemStackTemplate output() {
		return output;
	}

	@Override
	@SuppressWarnings({"unchecked", "rawtypes"})
	public RecipeSerializer<ShapedRecipe> getSerializer() {
		return (RecipeSerializer) SERIALIZER;
	}

	@Override
	public boolean matches(CraftingInput input, Level level) {
		return matchesGrid(input);
	}

	/**
	 * True when the grid holds the shape plus every tool (each a different stack) and nothing else but surplus hand
	 * tools: a knife and a mallet left lying beside a pickaxe that needs only the knife don't stop the craft.
	 */
	public boolean matchesGrid(CraftingInput input) {
		return match(input, tools) != null;
	}

	/**
	 * The tools' slots take one wear each; surplus hand tools come back as they were; anything else leaves its usual
	 * crafting remainder.
	 */
	@Override
	public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
		NonNullList<ItemStack> remaining = CraftingRecipe.defaultCraftingReminder(input);
		Use[] uses = match(input, tools);
		if (uses == null) return remaining;
		for (int slot = 0; slot < uses.length; slot++) {
			ItemStack stack = input.getItem(slot);
			if (uses[slot] == Use.TOOL) remaining.set(slot, ToolWear.worn(stack));
			else if (uses[slot] == Use.SURPLUS) remaining.set(slot, stack.copyWithCount(1));
		}
		return remaining;
	}

	/** True when the grid holds the shape and some (maybe none) of the tools, but not all: the tools it misses. */
	public List<Ingredient> missingTools(CraftingInput input) {
		if (matchesGrid(input)) return List.of();
		List<Ingredient> best = null;
		int subsets = 1 << tools.size();
		for (int mask = 0; mask < subsets - 1; mask++) {
			List<Ingredient> present = new ArrayList<>();
			List<Ingredient> missing = new ArrayList<>();
			for (int index = 0; index < tools.size(); index++) {
				((mask & (1 << index)) != 0 ? present : missing).add(tools.get(index));
			}
			if ((best == null || missing.size() < best.size()) && match(input, present) != null) best = missing;
		}
		return best == null ? List.of() : best;
	}

	/** What a grid slot is in a match. */
	enum Use { EMPTY, SHAPE, TOOL, SURPLUS }

	/**
	 * How the grid matches the shape plus {@code wanted} tools (each its own stack) plus any surplus hand tools, slot
	 * by slot; null when it doesn't.
	 */
	private Use @Nullable [] match(CraftingInput input, List<Ingredient> wanted) {
		Use[] uses = new Use[input.size()];
		for (int slot = 0; slot < uses.length; slot++) uses[slot] = input.getItem(slot).isEmpty() ? Use.EMPTY : Use.SHAPE;
		return assign(input, new ArrayList<>(input.items()), wanted, 0, uses) ? uses : null;
	}

	private boolean assign(CraftingInput input, List<ItemStack> grid, List<Ingredient> wanted, int tool, Use[] uses) {
		if (tool == wanted.size()) return dropSurplus(input, grid, uses);
		for (int slot = 0; slot < grid.size(); slot++) {
			ItemStack stack = grid.get(slot);
			if (stack.isEmpty() || !wanted.get(tool).test(stack)) continue;
			grid.set(slot, ItemStack.EMPTY);
			uses[slot] = Use.TOOL;
			boolean matched = assign(input, grid, wanted, tool + 1, uses);
			grid.set(slot, stack);
			if (matched) return true;
			uses[slot] = Use.SHAPE;
		}
		return false;
	}

	/** Tries the shape with as few of the remaining hand tools set aside as surplus as it takes. */
	private boolean dropSurplus(CraftingInput input, List<ItemStack> grid, Use[] uses) {
		List<Integer> loose = new ArrayList<>();
		for (int slot = 0; slot < grid.size(); slot++) {
			if (!grid.get(slot).isEmpty() && grid.get(slot).is(HAND_TOOLS)) loose.add(slot);
		}
		List<Integer> masks = new ArrayList<>();
		for (int mask = 0; mask < 1 << loose.size(); mask++) masks.add(mask);
		masks.sort(Comparator.comparingInt(Integer::bitCount));
		for (int mask : masks) {
			List<ItemStack> rest = new ArrayList<>(grid);
			for (int index = 0; index < loose.size(); index++) {
				if ((mask & (1 << index)) != 0) rest.set(loose.get(index), ItemStack.EMPTY);
			}
			if (!shape.matches(CraftingInput.of(input.width(), input.height(), rest))) continue;
			for (int index = 0; index < loose.size(); index++) {
				if ((mask & (1 << index)) != 0) uses[loose.get(index)] = Use.SURPLUS;
			}
			return true;
		}
		return false;
	}

	private static DataResult<TooledShapedRecipe> checkLayout(TooledShapedRecipe recipe) {
		return layout(recipe.shape, recipe.tools).isPresent() ? DataResult.success(recipe)
				: DataResult.error(() -> "Tooled recipe: the pattern leaves too few free cells for its "
						+ recipe.tools.size() + " tools in a 3x3 grid");
	}

	/**
	 * The shape placed top-left in the smallest grid (2x2 if it fits, else 3x3) with each tool in a free cell, filled
	 * from the bottom-right corner back, so tools sit away from the pattern.
	 */
	static Optional<ShapedRecipePattern> layout(ShapedRecipePattern shape, List<Ingredient> tools) {
		long filled = shape.ingredients().stream().filter(Optional::isPresent).count();
		int size = shape.width() <= 2 && shape.height() <= 2 && filled + tools.size() <= 4 ? 2 : 3;
		if (shape.width() > size || shape.height() > size) return Optional.empty();
		List<Optional<Ingredient>> cells = new ArrayList<>();
		for (int cell = 0; cell < size * size; cell++) cells.add(Optional.empty());
		for (int y = 0; y < shape.height(); y++) {
			for (int x = 0; x < shape.width(); x++) {
				cells.set(x + y * size, shape.ingredients().get(x + y * shape.width()));
			}
		}
		int next = 0;
		for (int cell = cells.size() - 1; cell >= 0 && next < tools.size(); cell--) {
			if (cells.get(cell).isEmpty()) cells.set(cell, Optional.of(tools.get(next++)));
		}
		if (next < tools.size()) return Optional.empty();
		return Optional.of(new ShapedRecipePattern(size, size, cells, Optional.empty()));
	}
}
