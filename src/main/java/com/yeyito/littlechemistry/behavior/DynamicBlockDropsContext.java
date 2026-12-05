package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A block's drops being rolled for a generated tool. {@code tool} is the copy vanilla rolled loot with; {@link #heldStack()}
 * is the breaker's live stack (write held state or wear there). {@code drops} is a mutable copy.
 */
public record DynamicBlockDropsContext(ServerLevel level, BlockPos position, BlockState state,
		@Nullable BlockEntity blockEntity, @Nullable Entity breaker, ItemStack tool, List<ItemStack> drops,
		DynamicContentDefinition definition) {
	/** The breaker's main-hand stack when it is this tool, else {@link #tool()}. */
	public ItemStack heldStack() {
		if (breaker instanceof LivingEntity living) {
			ItemStack held = living.getMainHandItem();
			if (ItemStack.isSameItemSameComponents(held, tool) || sameDefinition(held)) return held;
		}
		return tool;
	}

	private boolean sameDefinition(ItemStack held) {
		var contentId = held.get(com.yeyito.littlechemistry.content.DynamicContentObjects.CONTENT_ID);
		return contentId != null && contentId.getPath().equals(definition.name());
	}

	/** The furnace (smelting) result for the whole of {@code drop}, or EMPTY when it does not smelt. */
	public ItemStack smelted(ItemStack drop) {
		if (drop.isEmpty()) return ItemStack.EMPTY;
		var recipe = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(drop.copyWithCount(1)),
				level);
		if (recipe.isEmpty()) return ItemStack.EMPTY;
		ItemStack result = recipe.get().value().assemble(new SingleRecipeInput(drop.copyWithCount(1)));
		if (result.isEmpty()) return ItemStack.EMPTY;
		return result.copyWithCount(Math.min(result.getMaxStackSize(), result.getCount() * drop.getCount()));
	}

	/** Furnace experience for smelting {@code drop} (0 when it does not smelt), like taking it from a furnace. */
	public float smeltingExperience(ItemStack drop) {
		if (drop.isEmpty()) return 0;
		var recipe = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(drop.copyWithCount(1)),
				level);
		return recipe.map(holder -> holder.value().experience() * drop.getCount()).orElse(0F);
	}

	/** Every drop replaced by its smelting result where it has one; returns the total furnace experience. */
	public float smeltAll() {
		float experience = 0;
		for (int index = 0; index < drops.size(); index++) {
			ItemStack smelted = smelted(drops.get(index));
			if (smelted.isEmpty()) continue;
			experience += smeltingExperience(drops.get(index));
			drops.set(index, smelted);
		}
		return experience;
	}

	/** Spawns experience orbs worth {@code amount} (fractions round randomly) at the block. */
	public void awardExperience(float amount) {
		int whole = (int) amount;
		if (level.getRandom().nextFloat() < amount - whole) whole++;
		if (whole > 0) ExperienceOrb.award(level, Vec3.atCenterOf(position), whole);
	}
}
