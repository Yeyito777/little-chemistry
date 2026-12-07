package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/** One drop of a placed generated block: where, why, its state, and the mutable list of stacks it will drop. */
public final class DynamicBlockDrops {
	private final ServerLevel level;
	private final BlockPos position;
	private final BlockState blockState;
	private final @Nullable DynamicBlockEntity blockEntity;
	private final @Nullable Entity breaker;
	private final ItemStack tool;
	private final boolean exploded;
	private final Map<String, String> state;
	private final List<ItemStack> drops;
	private final DynamicContentDefinition definition;

	public DynamicBlockDrops(ServerLevel level, BlockPos position, BlockState blockState,
			@Nullable DynamicBlockEntity blockEntity, @Nullable Entity breaker, ItemStack tool, boolean exploded,
			Map<String, String> state, List<ItemStack> drops, DynamicContentDefinition definition) {
		this.level = level;
		this.position = position.immutable();
		this.blockState = blockState;
		this.blockEntity = blockEntity;
		this.breaker = breaker;
		this.tool = tool == null ? ItemStack.EMPTY : tool;
		this.exploded = exploded;
		this.state = Map.copyOf(state);
		this.drops = drops;
		this.definition = definition;
	}

	public ServerLevel level() { return level; }
	public BlockPos position() { return position; }
	public BlockState blockState() { return blockState; }
	/** The removed block's entity (items, workstation state); it is no longer in the world. Null when unknown. */
	public @Nullable DynamicBlockEntity blockEntity() { return blockEntity; }
	/** The player or mob that broke it, or null (explosion, water, support removed). */
	public @Nullable Entity breaker() { return breaker; }
	/** The tool used, or an empty stack. */
	public ItemStack tool() { return tool; }
	public boolean exploded() { return exploded; }
	/** The block's {@code DynamicBlockState} values as they were when it was removed. */
	public Map<String, String> state() { return state; }
	public String getString(String key, String fallback) { return state.getOrDefault(key, fallback); }
	public int getInt(String key, int fallback) {
		try { return Integer.parseInt(state.getOrDefault(key, Integer.toString(fallback))); }
		catch (NumberFormatException ignored) { return fallback; }
	}
	/** The stacks this block will drop; edit it in place. */
	public List<ItemStack> drops() { return drops; }
	public DynamicContentDefinition definition() { return definition; }
}
