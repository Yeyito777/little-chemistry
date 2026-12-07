package com.yeyito.littlechemistry.enchantment;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicEnchantmentContext;
import com.yeyito.littlechemistry.behavior.EnchantmentAttackBehavior;
import com.yeyito.littlechemistry.behavior.EnchantmentBlockBrokenBehavior;
import com.yeyito.littlechemistry.behavior.EnchantmentHurtBehavior;
import com.yeyito.littlechemistry.behavior.EnchantmentProjectileHitBehavior;
import com.yeyito.littlechemistry.behavior.EnchantmentTickBehavior;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Routes vanilla enchantment events to generated behaviors. Every path starts from a bound carrier only. */
public final class DynamicEnchantmentHooks {
	private DynamicEnchantmentHooks() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(DynamicEnchantments::serverStarting);
		ServerLifecycleEvents.SERVER_STOPPED.register(DynamicEnchantments::serverStopped);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(DynamicEnchantmentHooks::afterDamage);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!(level instanceof ServerLevel serverLevel)) return;
			EnchantmentHelper.runIterationOnItem(player.getMainHandItem(), EquipmentSlot.MAINHAND, player,
					(holder, enchantmentLevel, item) -> {
						var binding = DynamicEnchantments.binding(holder.value());
						if (binding == null || !DynamicBehaviorRegistry.implementsCallback(binding.definition(),
								EnchantmentBlockBrokenBehavior.class)) return;
						DynamicBehaviorRegistry.enchantmentBlockBroken(context(binding, serverLevel, enchantmentLevel, item),
								pos.immutable(), state);
					});
		});
	}

	public static void tick(DynamicEnchantments.Binding binding, ServerLevel level, int enchantmentLevel,
			EnchantedItemInUse item, Entity entity) {
		if (!DynamicBehaviorRegistry.implementsCallback(binding.definition(), EnchantmentTickBehavior.class)) return;
		DynamicBehaviorRegistry.enchantmentTick(context(binding, level, enchantmentLevel, item));
	}

	public static void postAttack(DynamicEnchantments.Binding binding, ServerLevel level, int enchantmentLevel,
			EnchantedItemInUse item, Entity victim, DamageSource source) {
		Entity direct = source.getDirectEntity();
		if (direct instanceof Projectile projectile && direct != item.owner()) {
			if (!DynamicBehaviorRegistry.implementsCallback(binding.definition(), EnchantmentProjectileHitBehavior.class)) return;
			DynamicBehaviorRegistry.enchantmentProjectileHit(context(binding, level, enchantmentLevel, item), projectile,
					new EntityHitResult(victim));
			return;
		}
		if (!DynamicBehaviorRegistry.implementsCallback(binding.definition(), EnchantmentAttackBehavior.class)) return;
		DynamicBehaviorRegistry.enchantmentAttack(context(binding, level, enchantmentLevel, item), victim, source);
	}

	public static void hitBlock(DynamicEnchantments.Binding binding, ServerLevel level, int enchantmentLevel,
			EnchantedItemInUse weapon, Entity entity, Vec3 position) {
		if (!(entity instanceof Projectile projectile)) return;
		if (!DynamicBehaviorRegistry.implementsCallback(binding.definition(), EnchantmentProjectileHitBehavior.class)) return;
		BlockPos pos = BlockPos.containing(position);
		BlockHitResult hit = new BlockHitResult(position, face(position, pos), pos, false);
		DynamicBehaviorRegistry.enchantmentProjectileHit(context(binding, level, enchantmentLevel, weapon), projectile, hit);
	}

	private static void afterDamage(LivingEntity entity, DamageSource source, float baseDamage, float damage,
			boolean blocked) {
		if (!(entity.level() instanceof ServerLevel level)) return;
		EnchantmentHelper.runIterationOnEquipment(entity, (holder, enchantmentLevel, item) -> {
			var binding = DynamicEnchantments.binding(holder.value());
			if (binding == null || !DynamicBehaviorRegistry.implementsCallback(binding.definition(),
					EnchantmentHurtBehavior.class)) return;
			DynamicBehaviorRegistry.enchantmentHurt(context(binding, level, enchantmentLevel, item), source, damage);
		});
	}

	private static DynamicEnchantmentContext context(DynamicEnchantments.Binding binding, ServerLevel level,
			int enchantmentLevel, EnchantedItemInUse item) {
		return new DynamicEnchantmentContext(level, binding.definition(), item.itemStack(), enchantmentLevel,
				item.inSlot(), item.owner());
	}

	/** The block face nearest to a hit position clamped inside the block. */
	static Direction face(Vec3 position, BlockPos pos) {
		double x = position.x - pos.getX();
		double y = position.y - pos.getY();
		double z = position.z - pos.getZ();
		Direction best = Direction.UP;
		double distance = 1.0 - y;
		if (y < distance) { best = Direction.DOWN; distance = y; }
		if (x < distance) { best = Direction.WEST; distance = x; }
		if (1.0 - x < distance) { best = Direction.EAST; distance = 1.0 - x; }
		if (z < distance) { best = Direction.NORTH; distance = z; }
		if (1.0 - z < distance) best = Direction.SOUTH;
		return best;
	}
}
