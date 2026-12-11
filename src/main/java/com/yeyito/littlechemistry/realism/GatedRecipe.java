package com.yeyito.littlechemistry.realism;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * A vanilla crafting recipe taken out of the hand grid (recipe type {@code little_chemistry:gated}): it never
 * crafts, but a grid laid out like {@code recipe} is recognised so the player is told where the item is made now
 * ({@code where}, e.g. "at a Rolling Mill", usually a goal in {@code craft_goals}) instead of spending an AI request.
 */
public final class GatedRecipe implements CraftingRecipe {
	public static final MapCodec<GatedRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
					Recipe.DIRECT_CODEC.comapFlatMap(GatedRecipe::crafting, recipe -> recipe)
							.fieldOf("recipe").forGetter(GatedRecipe::recipe),
					Codec.STRING.fieldOf("where").forGetter(GatedRecipe::where),
					Codec.STRING.optionalFieldOf("goal", "").forGetter(GatedRecipe::goal))
			.apply(i, GatedRecipe::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, GatedRecipe> STREAM_CODEC = StreamCodec.composite(
			Recipe.STREAM_CODEC.map(recipe -> (CraftingRecipe) recipe, recipe -> recipe), GatedRecipe::recipe,
			ByteBufCodecs.STRING_UTF8, GatedRecipe::where,
			ByteBufCodecs.STRING_UTF8, GatedRecipe::goal,
			GatedRecipe::new);

	public static final RecipeSerializer<GatedRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

	private final CraftingRecipe recipe;
	private final String where;
	private final String goal;

	public GatedRecipe(CraftingRecipe recipe, String where, String goal) {
		this.recipe = recipe;
		this.where = where;
		this.goal = goal;
	}

	private static DataResult<CraftingRecipe> crafting(Recipe<?> recipe) {
		return recipe instanceof CraftingRecipe crafting ? DataResult.success(crafting)
				: DataResult.error(() -> "A gated recipe wraps a crafting recipe");
	}

	/** The vanilla recipe as it was. */
	public CraftingRecipe recipe() {
		return recipe;
	}

	/** Where the item is made now, e.g. "at a Rolling Mill". */
	public String where() {
		return where;
	}

	/** The craft goal id it waits on, or "". */
	public String goal() {
		return goal;
	}

	/** True when the grid is laid out like the old hand recipe. */
	public boolean recognises(CraftingInput input, Level level) {
		return recipe.matches(input, level);
	}

	@Override
	public boolean matches(CraftingInput input, Level level) {
		return false;
	}

	@Override
	public ItemStack assemble(CraftingInput input) {
		return ItemStack.EMPTY;
	}

	/** Special: no recipe-book entry, and vanilla doesn't warn that it "can't be placed due to empty ingredients". */
	@Override
	public boolean isSpecial() {
		return true;
	}

	@Override
	public boolean showNotification() {
		return false;
	}

	@Override
	public String group() {
		return "";
	}

	@Override
	public RecipeSerializer<GatedRecipe> getSerializer() {
		return SERIALIZER;
	}

	@Override
	public CraftingBookCategory category() {
		return CraftingBookCategory.MISC;
	}

	@Override
	public PlacementInfo placementInfo() {
		return PlacementInfo.NOT_PLACEABLE;
	}
}
