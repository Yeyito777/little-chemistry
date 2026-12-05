package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicWorldgenAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Natural form of a generated full-cube block (ores, rocks): a real terrain block meshed with the chunk, whose sprites
 * the client fills with the bound definition's artwork. It mines and drops exactly like the generated block.
 */
public final class NaturalCubeBlock extends Block {
	public static final EnumProperty<NaturalBase> BASE = EnumProperty.create("base", NaturalBase.class);
	private final int slot;

	public NaturalCubeBlock(int slot, Properties properties) {
		super(properties);
		this.slot = slot;
		registerDefaultState(stateDefinition.any().setValue(BASE, NaturalBase.STONE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BASE);
	}

	public int slot() {
		return slot;
	}

	public @Nullable DynamicContentDefinition definition() {
		return NaturalWorldgen.definition(NaturalPool.CUBE, slot);
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos position) {
		return NaturalBlockRules.destroyProgress(definition(), state, player);
	}

	@Override
	protected SoundType getSoundType(BlockState state) {
		SoundType sound = NaturalBlockRules.sound(definition());
		return sound == null ? super.getSoundType(state) : sound;
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		DynamicContentDefinition definition = definition();
		return definition == null ? List.of() : DynamicWorldgenAccess.drops(definition, params);
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos position, BlockState state,
			@Nullable BlockEntity blockEntity, ItemStack destroyedWith) {
		DynamicContentDefinition definition = definition();
		if (NaturalBlockRules.harvests(definition, destroyedWith)) {
			super.playerDestroy(level, player, position, state, blockEntity, destroyedWith);
		} else {
			player.awardStat(Stats.BLOCK_MINED.get(this));
			player.causeFoodExhaustion(0.005F);
		}
		NaturalBlockRules.broken(definition, level, player, position, state, destroyedWith);
	}

	@Override
	protected void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos position, ItemStack tool, boolean dropExperience) {
		super.spawnAfterBreak(state, level, position, tool, dropExperience);
		DynamicContentDefinition definition = definition();
		if (!dropExperience || definition == null || definition.worldgen() == null
				|| definition.worldgen().maxExperience() <= 0) return;
		tryDropExperience(level, position, tool,
				UniformInt.of(definition.worldgen().minExperience(), definition.worldgen().maxExperience()));
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos position, BlockState state, boolean includeData) {
		DynamicContentDefinition definition = definition();
		return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
	}
}
