package com.yeyito.littlechemistry.fluid;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicFluidSound;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Emptying a generated fluid's bucket, as vanilla {@code BucketItem} empties water or lava. */
public final class DynamicFluidBucket {
	private DynamicFluidBucket() {
	}

	public static InteractionResult use(Level level, Player player, ItemStack stack, DynamicContentDefinition definition,
			BlockHitResult hit) {
		if (hit.getType() != HitResult.Type.BLOCK) return InteractionResult.PASS;
		BlockPos pos = hit.getBlockPos();
		Direction direction = hit.getDirection();
		BlockPos offset = pos.relative(direction);
		if (!level.mayInteract(player, pos) || !player.mayUseItemAt(offset, direction, stack)) return InteractionResult.FAIL;
		Fluid fluid = DynamicFluids.source(definition.fluid().slot());
		if (!empty(player, level, offset, hit, fluid, definition.fluid())) return InteractionResult.FAIL;
		if (player instanceof ServerPlayer serverPlayer) CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, offset, stack);
		player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
		ItemStack emptied = player.hasInfiniteMaterials() ? stack : new ItemStack(Items.BUCKET);
		return InteractionResult.SUCCESS.heldItemTransformedTo(ItemUtils.createFilledResult(stack, player, emptied));
	}

	private static boolean empty(Player player, Level level, BlockPos pos, @Nullable BlockHitResult hit, Fluid fluid,
			DynamicFluidSpec spec) {
		BlockState state = level.getBlockState(pos);
		Block block = state.getBlock();
		boolean mayReplace = state.canBeReplaced(fluid);
		boolean placeInside = mayReplace || block instanceof LiquidBlockContainer container
				&& container.canPlaceLiquid(player, level, pos, state, fluid);
		boolean canPlace = state.isAir() || placeInside && (!player.isShiftKeyDown() || hit == null);
		if (!canPlace) {
			return hit != null && empty(player, level, hit.getBlockPos().relative(hit.getDirection()), null, fluid, spec);
		}
		if (!level.isClientSide() && mayReplace && !state.liquid()) level.destroyBlock(pos, true);
		if (!level.setBlock(pos, fluid.defaultFluidState().createLegacyBlock(), Block.UPDATE_ALL_IMMEDIATE)
				&& !state.getFluidState().isSource()) {
			return false;
		}
		SoundEvent custom = fluid instanceof DynamicFluid dynamic
				? com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(dynamic.definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.FLUID_EMPTY) : null;
		level.playSound(player, pos, custom != null ? custom : spec.sound() == DynamicFluidSound.LAVA
				? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.gameEvent(player, GameEvent.FLUID_PLACE, pos);
		return true;
	}
}
