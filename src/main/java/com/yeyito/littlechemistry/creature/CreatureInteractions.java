package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.behavior.DynamicCreatureEvent;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Right-click rules of creature mechanics: taming, feeding a pet, saddling, owner commands, and mounting. */
public final class CreatureInteractions {
	private CreatureInteractions() {
	}

	public static InteractionResult interact(DynamicCarrierEntity entity, DynamicCreatureSpec spec, Player player,
			InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		boolean client = entity.level().isClientSide();
		DynamicTamingSpec taming = spec.taming();
		DynamicMountSpec mount = spec.mount();
		boolean tamingItem = taming != null && DynamicItemMatcher.any(taming.items(), stack);
		if (taming != null && !entity.isTame() && tamingItem) {
			if (client) return InteractionResult.SUCCESS;
			stack.consume(1, player);
			ServerLevel level = (ServerLevel) entity.level();
			if (entity.getRandom().nextDouble() < taming.chance()) {
				entity.tame(player);
				entity.getNavigation().stop();
				entity.setTarget(null);
				entity.creature().setPetMode(CreatureRuntime.PetMode.FOLLOW);
				entity.setPersistenceRequired();
				level.broadcastEntityEvent(entity, (byte) 7);
				CreatureEvents.fire(level, entity, DynamicCreatureEvent.of(DynamicCreatureEvent.Kind.TAMED, player));
			} else {
				level.broadcastEntityEvent(entity, (byte) 6);
				CreatureEvents.fire(level, entity, DynamicCreatureEvent.of(DynamicCreatureEvent.Kind.TAME_FAILED, player));
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		boolean owner = entity.isTame() && entity.isOwnedBy(player);
		if (owner && tamingItem && !entity.isFood(stack) && entity.getHealth() < entity.getMaxHealth()) {
			if (client) return InteractionResult.SUCCESS;
			stack.consume(1, player);
			entity.heal(Math.max(2.0F, entity.getMaxHealth() * 0.2F));
			entity.playSound(SoundEvents.GENERIC_EAT.value(), 0.6F, 1.2F);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (mount != null && mount.saddle() && !entity.isSaddled() && stack.is(Items.SADDLE) && !entity.isBaby()) {
			if (mount.ownerOnly() && !owner) return InteractionResult.PASS;
			if (client) return InteractionResult.SUCCESS;
			entity.setItemSlot(EquipmentSlot.SADDLE, stack.split(1));
			entity.setGuaranteedDrop(EquipmentSlot.SADDLE);
			entity.playSound(SoundEvents.HORSE_SADDLE.value(), 1.0F, 1.0F);
			CreatureEvents.fire((ServerLevel) entity.level(), entity,
					DynamicCreatureEvent.of(DynamicCreatureEvent.Kind.SADDLED, player));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (entity.isFood(stack)) return InteractionResult.PASS; // Breeding and growing babies: vanilla Animal.
		boolean commands = owner && taming != null && (taming.sits() || taming.guards());
		if (commands && (mount == null || player.isSecondaryUseActive())) {
			if (client) return InteractionResult.SUCCESS;
			CreatureRuntime.PetMode next = nextMode(entity.creature().petMode(), taming);
			entity.creature().setPetMode(next);
			String name = next.name().toLowerCase(java.util.Locale.ROOT);
			player.sendOverlayMessage(Component.empty().append(entity.getDisplayName()).append(switch (next) {
				case FOLLOW -> ": following";
				case SIT -> ": sitting";
				case GUARD -> ": guarding here";
			}));
			CreatureEvents.fire((ServerLevel) entity.level(), entity,
					new DynamicCreatureEvent(DynamicCreatureEvent.Kind.COMMAND, player, null, 0, name));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (mount != null && !player.isSecondaryUseActive() && !entity.isBaby()) {
			if (mount.ownerOnly() && !owner && entity.getPassengers().isEmpty()) return InteractionResult.PASS;
			if (mount.saddle() && !entity.isSaddled()) return InteractionResult.PASS;
			if (entity.getPassengers().size() >= mount.seats().size() || entity.hasPassenger(player)) {
				return InteractionResult.PASS;
			}
			if (client) return InteractionResult.SUCCESS;
			boolean first = entity.getPassengers().isEmpty();
			if (!player.startRiding(entity)) return InteractionResult.PASS;
			if (first) {
				entity.getNavigation().stop();
				entity.setTarget(null);
				if (entity.isOrderedToSit()) entity.creature().setPetMode(CreatureRuntime.PetMode.FOLLOW);
			}
			CreatureEvents.fire((ServerLevel) entity.level(), entity,
					DynamicCreatureEvent.of(DynamicCreatureEvent.Kind.MOUNTED, player));
			return InteractionResult.SUCCESS_SERVER;
		}
		return InteractionResult.PASS;
	}

	static CreatureRuntime.PetMode nextMode(CreatureRuntime.PetMode current, DynamicTamingSpec taming) {
		CreatureRuntime.PetMode next = current;
		for (int step = 0; step < 3; step++) {
			next = CreatureRuntime.PetMode.values()[(next.ordinal() + 1) % 3];
			if (next == CreatureRuntime.PetMode.SIT && !taming.sits()) continue;
			if (next == CreatureRuntime.PetMode.GUARD && !taming.guards()) continue;
			return next;
		}
		return CreatureRuntime.PetMode.FOLLOW;
	}

	/** Pets never turn on their owner, the owner's other pets, creepers, or players the owner may not hurt. */
	public static boolean petMayAttack(DynamicCarrierEntity pet, LivingEntity target, LivingEntity owner) {
		if (target == owner || target instanceof Creeper) return false;
		if (target instanceof OwnableEntity ownable && ownable.getOwner() == owner) return false;
		return !(target instanceof Player victim && owner instanceof ServerPlayer player && !player.canHarmPlayer(victim));
	}
}
