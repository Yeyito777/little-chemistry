package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

public final class DynamicCarrierItem extends Item implements DynamicItemCarrier {

	/** Held-model state changes are visual only: no re-equip bob, no reset of block breaking. */
	@Override public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack,
			ItemStack newStack) {
		return !DynamicHeldState.onlyStateDiffers(oldStack, newStack);
	}

	@Override public boolean allowContinuingBlockBreaking(Player player, ItemStack oldStack, ItemStack newStack) {
		return DynamicHeldState.onlyStateDiffers(oldStack, newStack);
	}
	public DynamicCarrierItem(Properties properties) {
		super(properties);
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
	public InteractionResult useOn(UseOnContext context) {
		ItemStack stack = context.getItemInHand();
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		InteractionResult jukebox = insertIntoJukebox(context, definition, stack);
		if (jukebox != null) return jukebox;
		InteractionResult painting = com.yeyito.littlechemistry.art.DynamicArt.useOn(context, definition, stack);
		if (painting != null) return painting;
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.USE_ON_BLOCK)) {
			if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
			if (context.getLevel() instanceof ServerLevel serverLevel
					&& context.getPlayer() instanceof ServerPlayer serverPlayer) {
				InteractionResult behaviorResult = DynamicBehaviorRegistry.useOnBlock(
						definition, context, serverLevel, serverPlayer);
				if (behaviorResult != InteractionResult.PASS) {
					playUseSound(serverLevel, serverPlayer, definition, behaviorResult);
					return behaviorResult;
				}
			}
		}
		DynamicPlacementProperties placement = definition == null || definition.item() == null
				? null : definition.item().placement();
		if (placement == null) return super.useOn(context);

		BlockPlaceContext placeContext = new BlockPlaceContext(context);
		Level level = context.getLevel();
		BlockPos position = placeContext.getClickedPos();
		BlockPos supportPosition = position.below();
		BlockState support = level.getBlockState(supportPosition);
		if (!placeContext.canPlace() || !placement.canPlaceOn(support, level, supportPosition)) {
			return InteractionResult.FAIL;
		}

		BlockState state = DynamicContentObjects.BLOCK.defaultBlockState()
				.setValue(DynamicCarrierBlock.LIGHT_LEVEL, placement.lightLevel())
				.setValue(DynamicCarrierBlock.MATERIAL,
						placement.shape() == DynamicPlacedShape.TORCH ? DynamicMaterial.WOOD : DynamicMaterial.ORGANIC);
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (!level.setBlock(position, state, 11)) return InteractionResult.FAIL;

		BlockEntity blockEntity = level.getBlockEntity(position);
		if (blockEntity != null) {
			blockEntity.applyComponentsFromItemStack(stack);
			blockEntity.setChanged();
			level.sendBlockUpdated(position, state, state, 3);
		}
		if (level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.placedBlock(
					definition, serverLevel, context.getPlayer(), position, state, stack);
		}
		com.yeyito.littlechemistry.sound.DynamicBlockSounds.enter(definition,
				com.yeyito.littlechemistry.sound.DynamicSoundRole.BLOCK_PLACE);
		SoundType sound;
		try {
			sound = state.getSoundType();
		} finally {
			com.yeyito.littlechemistry.sound.DynamicBlockSounds.exit();
		}
		level.playSound(context.getPlayer(), position, sound.getPlaceSound(), SoundSource.BLOCKS,
				(sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
		level.gameEvent(GameEvent.BLOCK_PLACE, position, GameEvent.Context.of(context.getPlayer(), state));
		stack.consume(1, context.getPlayer());
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && definition.fluid() != null) {
			return com.yeyito.littlechemistry.fluid.DynamicFluidBucket.use(level, player, stack, definition,
					getPlayerPOVHitResult(level, player, net.minecraft.world.level.ClipContext.Fluid.NONE));
		}
		if (definition != null && definition.storage() != null) {
			if (level.isClientSide()) return InteractionResult.SUCCESS;
			if (player instanceof ServerPlayer serverPlayer) {
				DynamicStorageSpec storage = definition.storage();
				int inventorySlot = hand == InteractionHand.OFF_HAND
						? net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND
						: serverPlayer.getInventory().getSelectedSlot();
					UUID storageId = uniqueStorageId(serverPlayer, stack);
					DynamicItemStorageContainer container = new DynamicItemStorageContainer(
							serverPlayer, storageId, inventorySlot, storage);
				serverPlayer.openMenu(new SimpleMenuProvider(
						(id, inventory, ignored) -> new DynamicItemStorageMenu(menuType(storage.rows()), id,
								inventory, container, storage.rows(), inventorySlot),
						DynamicContentObjects.displayName(definition)));
				return InteractionResult.CONSUME;
			}
		}
		InteractionResult screenResult = com.yeyito.littlechemistry.screen.ScreenServer.useItem(level, player, hand, definition);
		if (screenResult != null) return screenResult;
		if (definition != null && definition.abilities() != null
				&& definition.abilities().abilities().stream().anyMatch(com.yeyito.littlechemistry.ability.DynamicAbility::onUse)) {
			if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
			return com.yeyito.littlechemistry.ability.AbilityServer.use(serverPlayer, hand, definition);
		}
		if (definition != null && stack.has(DynamicContentObjects.USE)) {
			// Hold-to-use: both sides start using so the animation, slowdown, and release reach the server.
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.USE_AIR)) {
			if (level.isClientSide()) return InteractionResult.SUCCESS;
			if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
				InteractionResult behaviorResult = DynamicBehaviorRegistry.useAir(
						definition, serverLevel, serverPlayer, hand, stack);
				if (behaviorResult != InteractionResult.PASS) {
					playUseSound(serverLevel, serverPlayer, definition, behaviorResult);
					return behaviorResult;
				}
			}
		}
		InteractionResult result = super.use(level, player, hand);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			playUseSound(serverLevel, player, definition, result);
		}
		return result;
	}

	/** Plays the content's {@code item.use} sound (heard by everyone, the user included) for a use that acted. */
	private static void playUseSound(ServerLevel level, Player player, DynamicContentDefinition definition,
			InteractionResult result) {
		if (!result.consumesAction()) return;
		com.yeyito.littlechemistry.sound.DynamicSoundEvents.Resolved sound = com.yeyito.littlechemistry.sound
				.DynamicSoundEvents.role(definition, com.yeyito.littlechemistry.sound.DynamicSoundRole.ITEM_USE);
		if (sound == null) return;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), sound.holder(), sound.source(), 1.0F, 1.0F);
	}

	/**
	 * Content with a {@code jukebox} sound goes into an empty jukebox like a music disc and plays its own track there
	 * (vanilla's song player only knows registered songs). Null when this click is not such an insertion.
	 */
	private static @Nullable InteractionResult insertIntoJukebox(UseOnContext context,
			@Nullable DynamicContentDefinition definition, ItemStack stack) {
		if (definition == null) return null;
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		BlockState state = level.getBlockState(pos);
		if (!state.is(net.minecraft.world.level.block.Blocks.JUKEBOX)
				|| state.getValue(net.minecraft.world.level.block.JukeboxBlock.HAS_RECORD)) return null;
		com.yeyito.littlechemistry.sound.DynamicSoundEvents.Resolved song = com.yeyito.littlechemistry.sound
				.DynamicSoundEvents.role(definition, com.yeyito.littlechemistry.sound.DynamicSoundRole.JUKEBOX);
		if (song == null) return null;
		if (level instanceof ServerLevel serverLevel
				&& level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.JukeboxBlockEntity jukebox) {
			Player player = context.getPlayer();
			jukebox.setTheItem(stack.consumeAndReturn(1, player));
			level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, state));
			if (player != null) player.awardStat(net.minecraft.stats.Stats.PLAY_RECORD);
			com.yeyito.littlechemistry.sound.DynamicSoundLoops.startJukebox(serverLevel, pos, song);
		}
		return InteractionResult.SUCCESS;
	}

	private static UUID uniqueStorageId(ServerPlayer player, ItemStack carrier) {
		UUID id = carrier.get(DynamicContentObjects.STORAGE_ID);
		if (id != null && countStorageId(player, id) == 1) return id;
		do id = UUID.randomUUID(); while (countStorageId(player, id) != 0);
		carrier.set(DynamicContentObjects.STORAGE_ID, id);
		player.getInventory().setChanged();
		return id;
	}

	private static int countStorageId(ServerPlayer player, UUID id) {
		int count = 0;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			if (id.equals(player.getInventory().getItem(slot).get(DynamicContentObjects.STORAGE_ID))) count++;
		}
		return count;
	}

	private static MenuType<ChestMenu> menuType(int rows) {
		return switch (rows) {
			case 1 -> MenuType.GENERIC_9x1;
			case 2 -> MenuType.GENERIC_9x2;
			case 3 -> MenuType.GENERIC_9x3;
			case 4 -> MenuType.GENERIC_9x4;
			case 5 -> MenuType.GENERIC_9x5;
			case 6 -> MenuType.GENERIC_9x6;
			default -> throw new IllegalArgumentException("Unsupported storage row count");
		};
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
	public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) {
		DynamicItemUse use = stack.get(DynamicContentObjects.USE);
		return use != null ? use.animation() : super.getUseAnimation(stack);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		DynamicItemUse use = stack.get(DynamicContentObjects.USE);
		return use != null ? use.ticks() : super.getUseDuration(stack, user);
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int ticksRemaining) {
		super.onUseTick(level, user, stack, ticksRemaining);
		DynamicItemUse use = stack.get(DynamicContentObjects.USE);
		if (use == null || !(level instanceof ServerLevel serverLevel)) return;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null) return;
		com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry.itemUseTick(definition,
				new com.yeyito.littlechemistry.behavior.DynamicItemUsingContext(serverLevel, user, stack, definition,
						Math.max(0, use.ticks() - ticksRemaining)));
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int ticksRemaining) {
		DynamicItemUse use = stack.get(DynamicContentObjects.USE);
		if (use == null) return super.releaseUsing(stack, level, user, ticksRemaining);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry.itemReleased(definition,
					new com.yeyito.littlechemistry.behavior.DynamicItemUsingContext(serverLevel, user, stack, definition,
							Math.max(0, use.ticks() - ticksRemaining)));
		}
		return true;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		DynamicItemBar bar = stack.get(DynamicContentObjects.ITEM_BAR);
		return bar != null ? bar.visible(stack) : super.isBarVisible(stack);
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		DynamicItemBar bar = stack.get(DynamicContentObjects.ITEM_BAR);
		return bar != null ? bar.width(stack) : super.getBarWidth(stack);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		DynamicItemBar bar = stack.get(DynamicContentObjects.ITEM_BAR);
		return bar != null ? bar.color(stack) : super.getBarColor(stack);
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

	@Override
	public Component getName(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition == null ? Component.literal("Unresolved Little Chemistry Item")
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
			if (definition != null && definition.item() != null) {
				if (definition.storage() != null) {
					builder.accept(Component.literal("Storage: " + definition.storage().slots() + " slots")
							.withStyle(ChatFormatting.DARK_GRAY));
				}
			switch (definition.item().craftingUse()) {
				case KEEP -> builder.accept(Component.literal("Not consumed when used in crafting")
						.withStyle(ChatFormatting.DARK_GRAY));
				case DAMAGE -> builder.accept(Component.literal("Costs 1 durability when used in crafting")
						.withStyle(ChatFormatting.DARK_GRAY));
				case CONSUME -> {
				}
			}
			if (definition.item().fuelBurnTicks() > 0) {
				builder.accept(Component.translatable("tooltip.little_chemistry.furnace_fuel",
						formatDecimal(definition.item().fuelBurnTicks() / 20.0),
						formatDecimal(definition.item().fuelBurnTicks() / 200.0))
						.withStyle(ChatFormatting.DARK_GRAY));
			}
		}
	}

	private static String formatDecimal(double value) {
		String formatted = String.format(Locale.ROOT, "%.2f", value);
		return formatted.replaceFirst("\\.?0+$", "");
	}
}
