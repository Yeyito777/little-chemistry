package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/** Buckets on generated tanks: a full bucket (water, lava, any generated fluid) empties in, an empty one fills. */
public final class TankBuckets {
	private TankBuckets() {
	}

	/** The interaction result, or null when the held item is not a bucket or the block has no tank. */
	public static @Nullable InteractionResult use(@Nullable DynamicContentDefinition definition, Level level,
			BlockPos position, Player player, @Nullable InteractionHand hand, ItemStack held) {
		if (definition == null || definition.transport() == null || definition.transport().tank() == null
				|| hand == null || held.isEmpty()) return null;
		Fluid content = TransportFluids.bucketContent(held);
		boolean empty = held.is(Items.BUCKET);
		if (content == null && !empty) return null;
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity)) return null;
		TransportBlockState state = blockEntity.transport();
		long bucket = TransportUnits.toDroplets(TransportUnits.BUCKET_MB);
		if (content != null) {
			String name = TransportFluids.name(content);
			if (name == null || !TransportFluids.accepts(definition.transport().tank(), name)) return InteractionResult.FAIL;
			if (state.tankDroplets() > 0 && state.tankFluid() != content) return InteractionResult.FAIL;
			if (state.tankCapacityDroplets() - state.tankDroplets() < bucket) return InteractionResult.FAIL;
			if (level.isClientSide()) return InteractionResult.SUCCESS;
			state.fill(content, bucket);
			level.playSound(null, position, content == Fluids.LAVA ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_EMPTY,
					SoundSource.BLOCKS, 1.0F, 1.0F);
			ItemStack result = player.hasInfiniteMaterials() ? held : new ItemStack(Items.BUCKET);
			return InteractionResult.SUCCESS.heldItemTransformedTo(ItemUtils.createFilledResult(held, player, result));
		}
		Fluid stored = state.tankFluid();
		if (stored == null || state.tankDroplets() < bucket) return InteractionResult.FAIL;
		ItemStack filled = TransportFluids.filledBucket(stored);
		if (filled.isEmpty()) return InteractionResult.FAIL;
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		state.drain(bucket);
		level.playSound(null, position, stored == Fluids.LAVA ? SoundEvents.BUCKET_FILL_LAVA : SoundEvents.BUCKET_FILL,
				SoundSource.BLOCKS, 1.0F, 1.0F);
		return InteractionResult.SUCCESS.heldItemTransformedTo(ItemUtils.createFilledResult(held, player, filled));
	}
}
