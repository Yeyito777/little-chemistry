package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

public final class DynamicCarrierBlockItem extends BlockItem {
	public DynamicCarrierBlockItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public InteractionResult place(BlockPlaceContext context) {
		com.yeyito.littlechemistry.sound.DynamicBlockSounds.enter(DynamicContentObjects.definition(context.getItemInHand()),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.BLOCK_PLACE);
		try {
			InteractionResult result = super.place(context);
			resendRefusedAssembly(context, result);
			return result;
		} finally {
			com.yeyito.littlechemistry.sound.DynamicBlockSounds.exit();
		}
	}

	/**
	 * A client that predicted an assembly placement the server refused (an older client checked fewer cells) has
	 * already taken the item out of its hand, and vanilla never resends an unchanged slot: resend the inventory.
	 */
	private static void resendRefusedAssembly(BlockPlaceContext context, InteractionResult result) {
		if (result.consumesAction() || !(context.getPlayer() instanceof ServerPlayer player)) return;
		DynamicContentDefinition definition = DynamicContentObjects.definition(context.getItemInHand());
		if (definition != null && definition.block() != null && definition.block().assembly() != null) {
			player.containerMenu.sendAllDataToRemote();
		}
	}

	@Override
	public Component getName(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition == null ? Component.literal("Unresolved Little Chemistry Block")
				: Component.literal(definition.displayName()).withStyle(definition.rarityTier().nameStyle());
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> builder, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, builder, flag);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && !definition.description().isBlank()) {
			DynamicTooltipText.appendWrapped(builder, definition.description(), ChatFormatting.GRAY);
		}
		if (definition != null && definition.workstation() != null) {
			builder.accept(Component.translatable("tooltip.little_chemistry.workstation")
					.withStyle(ChatFormatting.AQUA));
		}
		if (definition != null && definition.storage() != null) {
			builder.accept(Component.literal("Storage: " + definition.storage().slots() + " slots")
					.withStyle(ChatFormatting.DARK_GRAY));
		}
		if (definition != null && definition.block() != null) {
			for (int index = 0; index < definition.block().drops().entries().size(); index++) {
				DynamicDropEntry entry = definition.block().drops().entries().get(index);
				builder.accept(Component.translatable(index == 0
						? "tooltip.little_chemistry.block_drop.primary"
						: "tooltip.little_chemistry.block_drop.bonus", describeDrop(entry))
						.withStyle(ChatFormatting.DARK_GRAY));
			}
			if (definition.block().drops().silkTouchDropsSelf()) {
				builder.accept(Component.translatable("tooltip.little_chemistry.block_drop.silk_touch")
						.withStyle(ChatFormatting.DARK_GRAY));
			}
			if (definition.block().drops().explosionDecay()) {
				builder.accept(Component.translatable("tooltip.little_chemistry.block_drop.explosion_decay")
						.withStyle(ChatFormatting.DARK_GRAY));
			}
			if (definition.block().miningTier() != DynamicBreakingPower.NONE) {
				builder.accept(Component.literal("Needs a " + definition.block().miningTier().serializedName() + " "
						+ definition.block().preferredTool().serializedName() + " or better")
						.withStyle(ChatFormatting.DARK_GRAY));
			}
			if (definition.block().flammable()) {
				builder.accept(Component.literal("Flammable").withStyle(ChatFormatting.DARK_GRAY));
			}
		}
	}

	private static Component describeDrop(DynamicDropEntry entry) {
		var description = Component.empty();
		if (entry.chance() < 1.0) {
			description.append(Component.translatable("tooltip.little_chemistry.block_drop.chance",
					formatPercentage(entry.chance())));
		}
		if (entry.minCount() == entry.maxCount()) {
			if (entry.minCount() != 1) {
				description.append(Component.translatable("tooltip.little_chemistry.block_drop.count",
						entry.minCount()));
			}
		} else {
			description.append(Component.translatable("tooltip.little_chemistry.block_drop.count_range",
					entry.minCount(), entry.maxCount()));
		}
		description.append(dropTargetName(entry));
		if (entry.fortune() != DynamicFortuneMode.NONE && supportsFortune(entry)) {
			description.append(Component.translatable("tooltip.little_chemistry.block_drop.fortune"));
		}
		return description;
	}

	private static Component dropTargetName(DynamicDropEntry entry) {
		if (entry.isSelf()) return Component.translatable("tooltip.little_chemistry.block_drop.self");
		var id = entry.targetId();
		if (entry.targetKind() == DynamicDropTargetKind.DYNAMIC_CONTENT) {
			DynamicContentDefinition generated = DynamicContentCatalog.find(id);
			return generated == null ? Component.literal(entry.target()) : Component.literal(generated.displayName());
		}
		return BuiltInRegistries.ITEM.getOptional(id)
				.filter(item -> !DynamicContentObjects.isCarrierItem(item))
				.<Component>map(item -> new ItemStack(item).getHoverName())
				.orElseGet(() -> Component.literal(entry.target()));
	}

	private static boolean supportsFortune(DynamicDropEntry entry) {
		if (entry.isSelf()) return false;
		var id = entry.targetId();
		if (entry.targetKind() == DynamicDropTargetKind.DYNAMIC_CONTENT) {
			DynamicContentDefinition generated = DynamicContentCatalog.find(id);
			return generated != null && switch (generated.type()) {
				case BLOCK, ENTITY -> true;
				case ITEM -> generated.item().maxStack() > 1;
				case ARMOR -> false;
			};
		}
		return BuiltInRegistries.ITEM.getOptional(id)
				.filter(item -> !DynamicContentObjects.isCarrierItem(item))
				.map(item -> new ItemStack(item).getMaxStackSize() > 1)
				.orElse(false);
	}

	private static String formatPercentage(double chance) {
		double percentage = chance * 100.0;
		return percentage == Math.rint(percentage)
				? Long.toString(Math.round(percentage))
				: String.format(Locale.ROOT, "%.1f", percentage);
	}

	@Override
	protected @Nullable BlockState getPlacementState(BlockPlaceContext context) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(context.getItemInHand());
		BlockState planted = com.yeyito.littlechemistry.worldgen.NaturalWorldgen.plantingState(definition, context);
		if (planted != null) return planted;
		BlockState plain = com.yeyito.littlechemistry.plain.PlainBlocks.placementState(definition, context);
		if (plain != null) return plain;
		BlockState state = super.getPlacementState(context);
		if (state == null || definition == null || definition.block() == null) {
			return state;
		}
		state = state
				.setValue(DynamicCarrierBlock.LIGHT_LEVEL, definition.block().lightLevel())
				.setValue(DynamicCarrierBlock.ASSEMBLY_VARIANT, 0)
				.setValue(DynamicCarrierBlock.MATERIAL, definition.block().material());
		state = DynamicBlockPlacementRules.placementState(definition, context, state);
		if (state == null) return null;
		state = state.setValue(DynamicCarrierBlock.OPAQUE, DynamicBlockStateSync.opaque(definition, state));
		state = state.setValue(DynamicCarrierBlock.WATERLOGGED, inWaterSource(context.getLevel(), context.getClickedPos())
				&& DynamicCarrierBlock.waterloggable(definition, state, context.getLevel(), context.getClickedPos()));
		// Only now is the facing final (placement rules turn the block to face the player): check every cell with it.
		DynamicBlockAssembly assembly = definition.block().assembly();
		if (assembly != null && !assemblyFits(context, assembly, state)) return null;
		return state;
	}

	private static boolean inWaterSource(net.minecraft.world.level.LevelReader level, BlockPos position) {
		var fluid = level.getFluidState(position);
		return fluid.is(net.minecraft.world.level.material.Fluids.WATER) && fluid.isSource();
	}

	@Override
	protected boolean canPlace(BlockPlaceContext context, BlockState stateForPlacement) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(context.getItemInHand());
		if (definition == null || definition.block() == null || !(stateForPlacement.getBlock() instanceof DynamicCarrierBlock)) {
			return super.canPlace(context, stateForPlacement);
		}
		BlockPos position = context.getClickedPos();
		// Vanilla asks this before the placement rules set the real facing; assemblies are checked against the final
		// state in getPlacementState and again right before their cells are placed.
		if (definition.block().assembly() != null) return true;
		return stateForPlacement.canSurvive(context.getLevel(), position)
				&& context.getLevel().isUnobstructed(null,
						DynamicCarrierBlock.collisionShape(
								definition, stateForPlacement, context.getLevel(), position).move(position));
	}

	/** Every cell, at the position and with the shape it gets for {@code state}'s facing, is free to take. */
	private static boolean assemblyFits(BlockPlaceContext context, DynamicBlockAssembly assembly, BlockState state) {
		var level = context.getLevel();
		var player = context.getPlayer();
		var facing = state.getValue(DynamicCarrierBlock.FACING);
		return DynamicBlockAssemblyRuntime.fits(assembly.initialVariant(), context.getClickedPos(), facing,
				(cell, member) -> level.isInWorldBounds(member) && level.getWorldBorder().isWithinBounds(member)
						&& level.getBlockEntity(member) == null && level.getBlockState(member).canBeReplaced()
						&& (player == null || player.mayUseItemAt(member, context.getClickedFace(), context.getItemInHand()))
						&& level.isUnobstructed(null,
								DynamicCarrierBlock.customShape(cell.elements(), true, facing).move(member)));
	}

	/** Clients + immediate + known shape: place a cell without neighbour or shape updates. */
	private static final int CELL_RESERVE_FLAGS = 2 | 8 | 16;

	@Override
	protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(context.getItemInHand());
		DynamicBlockAssembly assembly = definition == null || definition.block() == null
				? null : definition.block().assembly();
		if (assembly == null) return super.placeBlock(context, state);
		var level = context.getLevel();
		BlockPos root = context.getClickedPos();
		var facing = state.getValue(DynamicCarrierBlock.FACING);
		var contentId = context.getItemInHand().get(DynamicContentObjects.CONTENT_ID);
		if (contentId == null) return false;
		if (!assemblyFits(context, assembly, state)) return false;
		List<DynamicBlockAssemblyCell> cells = new ArrayList<>(assembly.initialVariant().cells());
		cells.sort(Comparator.comparing(cell -> !cell.offset().equals(BlockPos.ZERO)));
		List<BlockPos> placed = new ArrayList<>();
		List<BlockState> replaced = new ArrayList<>();
		try {
			for (DynamicBlockAssemblyCell cell : cells) {
				BlockPos member = DynamicBlockAssemblyRuntime.worldPosition(root, cell.offset(), facing);
				replaced.add(level.getBlockState(member));
				BlockState memberState = state.setValue(DynamicCarrierBlock.WATERLOGGED, inWaterSource(level, member)
						&& !net.minecraft.world.level.block.Block.isShapeFullBlock(
								DynamicCarrierBlock.customShape(cell.elements(), true, facing)));
				// No neighbour or shape updates yet: a half-built assembly would look broken to its own cells (a
				// behaviour that drops the block when its partner cell is missing would fire on the root).
				if (!level.setBlock(member, memberState, CELL_RESERVE_FLAGS)) {
					throw new IllegalStateException("Could not reserve assembly cell");
				}
				placed.add(member);
				if (!(level.getBlockEntity(member) instanceof DynamicBlockEntity blockEntity)) {
					throw new IllegalStateException("Assembly cell did not create its carrier block entity");
				}
				blockEntity.initializeAssembly(contentId, cell.offset());
				level.sendBlockUpdated(member, memberState, memberState, 3);
			}
		} catch (RuntimeException failure) {
			for (int index = placed.size() - 1; index >= 0; index--) {
				level.setBlock(placed.get(index), replaced.get(index), CELL_RESERVE_FLAGS);
			}
			return false;
		}
		// Every cell now knows its assembly: tell the neighbours, as setBlock with flag 11 would have.
		for (int index = 0; index < placed.size(); index++) {
			BlockPos member = placed.get(index);
			BlockState placedState = level.getBlockState(member);
			level.updateNeighborsAt(member, replaced.get(index).getBlock());
			if (!level.isClientSide() && placedState.hasAnalogOutputSignal()) {
				level.updateNeighbourForOutputSignal(member, placedState.getBlock());
			}
			replaced.get(index).updateIndirectNeighbourShapes(level, member, 10, 511);
			placedState.updateNeighbourShapes(level, member, 10, 511);
			placedState.updateIndirectNeighbourShapes(level, member, 10, 511);
		}
		return true;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(context.getItemInHand());
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.USE_ON_BLOCK)) {
			if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
			if (context.getLevel() instanceof ServerLevel serverLevel
					&& context.getPlayer() instanceof ServerPlayer serverPlayer) {
				InteractionResult behaviorResult = DynamicBehaviorRegistry.useOnBlock(
						definition, context, serverLevel, serverPlayer);
				if (behaviorResult != InteractionResult.PASS) return behaviorResult;
			}
		}
		return super.useOn(context);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.USE_AIR)) {
			if (level.isClientSide()) return InteractionResult.SUCCESS;
			if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
				InteractionResult behaviorResult = DynamicBehaviorRegistry.useAir(
						definition, serverLevel, serverPlayer, hand, stack);
				if (behaviorResult != InteractionResult.PASS) return behaviorResult;
			}
		}
		return super.use(level, player, hand);
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
			InteractionHand hand) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.INTERACT_LIVING_ENTITY)) {
			if (player.level().isClientSide()) return InteractionResult.SUCCESS;
			if (player instanceof ServerPlayer serverPlayer && player.level() instanceof ServerLevel serverLevel) {
				InteractionResult result = DynamicBehaviorRegistry.interactLivingEntity(
						definition, serverLevel, serverPlayer, hand, stack, target);
				if (result != InteractionResult.PASS) return result;
			}
		}
		return super.interactLivingEntity(stack, player, target, hand);
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
		super.inventoryTick(stack, level, owner, slot);
		DynamicContentObjects.refreshDynamicAttributes(stack);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) {
			DynamicBehaviorRegistry.inventoryTick(definition, level, owner, slot, stack);
		}
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.postHurtEnemy(stack, target, attacker);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && attacker.level() instanceof ServerLevel level) {
			DynamicBehaviorRegistry.postHurtEnemy(definition, level, attacker, target, stack);
		}
	}

	@Override
	public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos position, LivingEntity miner) {
		boolean result = super.mineBlock(stack, level, state, position, miner);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.mineBlock(definition, serverLevel, miner, position, state, stack);
		}
		return result;
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity consumer) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		ItemStack original = stack.copy();
		ItemStack result = super.finishUsingItem(stack, level, consumer);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			return DynamicBehaviorRegistry.finishUsing(definition, serverLevel, consumer, original, result);
		}
		return result;
	}

	@Override
	public void onCraftedBy(ItemStack stack, Player player) {
		super.onCraftedBy(stack, player);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && player instanceof ServerPlayer serverPlayer
				&& player.level() instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.crafted(definition, serverLevel, serverPlayer, stack);
		}
	}
}
