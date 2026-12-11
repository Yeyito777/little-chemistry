package com.yeyito.littlechemistry.content;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.function.Consumer;

/** Dynamic inventory carrier that spawns the logical generated entity stored in its content component. */
public final class DynamicEntitySpawnerItem extends Item {
	public DynamicEntitySpawnerItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		ItemStack stack = context.getItemInHand();
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null || definition.type() != DynamicContentType.ENTITY) return InteractionResult.FAIL;
		if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
		if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.FAIL;

		var position = DynamicEntitySpawner.placementPosition(
				context.getClickedPos(), context.getClickedFace(), definition.entity());
		// Vehicles point where the player looks, like boats; anything else faces the player, like an armor stand.
		float facing = definition.entity().vehicle() != null ? context.getRotation()
				: Mth.wrapDegrees(context.getRotation() + 180.0F);
		DynamicCarrierEntity entity = DynamicEntitySpawner.spawn(level, definition, position, facing,
				context.getPlayer(), EntitySpawnReason.SPAWN_ITEM_USE, stack);
		if (entity == null) return InteractionResult.FAIL;
		if (context.getPlayer() == null || !context.getPlayer().isCreative()) stack.shrink(1);
		return InteractionResult.SUCCESS;
	}

	/** Floating vehicles are launched onto water like boats, where block clicks cannot reach. */
	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicVehicleSpec vehicle = definition == null || definition.type() != DynamicContentType.ENTITY
				? null : definition.entity().vehicle();
		if (vehicle == null || !vehicle.floats()) return InteractionResult.PASS;
		BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
		if (hit.getType() != HitResult.Type.BLOCK || !level.getFluidState(hit.getBlockPos()).is(
				net.minecraft.tags.FluidTags.WATER)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.FAIL;
		var position = hit.getLocation();
		DynamicCarrierEntity entity = DynamicEntitySpawner.spawn(serverLevel, definition, position,
				player.getYRot(), player, EntitySpawnReason.SPAWN_ITEM_USE, stack);
		if (entity == null) return InteractionResult.FAIL;
		if (!player.isCreative()) stack.shrink(1);
		return InteractionResult.SUCCESS;
	}

	@Override
	public Component getName(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition == null ? Component.literal("Unresolved Little Chemistry Entity")
				: Component.literal(definition.displayName()).withStyle(definition.rarityTier().nameStyle());
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> builder, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, builder, flag);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) {
			if (!definition.description().isBlank()) {
				DynamicTooltipText.appendWrapped(builder, definition.description(), ChatFormatting.GRAY);
			}
			DynamicVehicleSpec vehicle = definition.type() == DynamicContentType.ENTITY ? definition.entity().vehicle() : null;
			if (vehicle != null) {
				for (String line : DynamicVehicleEntity.describeStack(stack, vehicle)) {
					builder.accept(Component.literal(line).withStyle(ChatFormatting.GRAY));
				}
			}
			builder.accept(Component.literal(vehicle != null && vehicle.floats() ? "Use on a block or water to place"
					: "Use on a block to spawn").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
