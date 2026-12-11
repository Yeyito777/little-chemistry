package com.yeyito.littlechemistry.modifier;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.content.DynamicParticleType;
import com.yeyito.littlechemistry.effect.DynamicEffects;
import com.yeyito.littlechemistry.modifier.mixin.AreaEffectCloudAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Evaluates rule conditions and runs rule actions on the server. */
final class RuleExecutors {
	/** Most entities one nearby-targeted action touches. */
	static final int MAX_NEARBY = 16;

	private RuleExecutors() {
	}

	// ---- conditions -------------------------------------------------------------------------------------------------

	static boolean holds(RuleCondition condition, ModifierContext context, ModifierEngine.BearerState state, String ruleKey) {
		RuleArgs args = condition.read();
		LivingEntity bearer = context.bearer();
		ServerLevel level = context.level();
		return switch (condition.type()) {
			case "time" -> args.text("is").equals("day") == level.isBrightOutside();
			case "weather" -> switch (args.text("is")) {
				case "clear" -> !level.isRainingAt(bearer.blockPosition().above()) && !level.isThundering();
				case "rain" -> level.isRainingAt(bearer.blockPosition().above());
				default -> level.isThundering() && level.isRainingAt(bearer.blockPosition().above());
			};
			case "dimension" -> level.dimension().identifier().toString().equals(full(args.text("id")));
			case "moon" -> moon(level, bearer, args.text("is"));
			case "light" -> {
				int light = level.getMaxLocalRawBrightness(bearer.blockPosition());
				yield light < args.number("below") && light > args.number("above");
			}
			case "state" -> args.bool("not") != state(bearer, args.text("is"));
			case "health" -> {
				Entity whose = args.text("of").equals("other") ? context.other() : bearer;
				if (!(whose instanceof LivingEntity living) || living.getMaxHealth() <= 0) yield false;
				double fraction = living.getHealth() / living.getMaxHealth();
				yield fraction < args.number("below") && fraction > args.number("above");
			}
			case "chance" -> bearer.getRandom().nextDouble() < args.number("p");
			case "cooldown" -> ModifierEngine.now() >= state.cooldowns.getOrDefault(ruleKey, Long.MIN_VALUE);
			case "target" -> {
				Entity other = context.other();
				yield other != null && args.bool("not") != entityIs(other, args.text("is"));
			}
			case "damage" -> {
				DamageSource source = context.damageSource();
				yield source != null && args.bool("not") != damageIs(source, args.text("is"));
			}
			case "has_effect" -> {
				Entity whose = args.text("of").equals("other") ? context.other() : bearer;
				boolean has = whose instanceof LivingEntity living && hasEffect(living, args.text("id"));
				yield args.bool("not") != has;
			}
			case "has_modifier" -> {
				Entity whose = args.text("of").equals("other") ? context.other() : bearer;
				boolean has = whose != null && Modifiers.has(whose, args.text("id"));
				yield args.bool("not") != has;
			}
			case "height" -> bearer.getY() < args.number("below") && bearer.getY() > args.number("above");
			case "biome" -> {
				Holder<Biome> biome = level.getBiome(bearer.blockPosition());
				String is = args.text("is");
				if (is.startsWith("#")) {
					yield biome.is(TagKey.create(Registries.BIOME, Identifier.parse(full(is.substring(1)))));
				}
				yield biome.unwrapKey().map(key -> key.identifier().toString().equals(full(is))).orElse(false);
			}
			default -> {
				ModifierEngine.HostCondition host = ModifierEngine.hostCondition(condition.type());
				yield host != null && host.test(context, args);
			}
		};
	}

	private static boolean moon(ServerLevel level, LivingEntity bearer, String is) {
		MoonPhase phase = level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, bearer.position());
		return switch (is) {
			case "full" -> phase == MoonPhase.FULL_MOON;
			case "new" -> phase == MoonPhase.NEW_MOON;
			case "waxing" -> phase.index() >= 5;
			default -> phase.index() >= 1 && phase.index() <= 3;
		};
	}

	private static boolean state(LivingEntity bearer, String is) {
		return switch (is) {
			case "in_water" -> bearer.isInWater();
			case "underwater" -> bearer.isUnderWater();
			case "on_fire" -> bearer.isOnFire();
			case "on_ground" -> bearer.onGround();
			case "airborne" -> !bearer.onGround() && !bearer.isInWater();
			case "sneaking" -> bearer.isShiftKeyDown();
			case "sprinting" -> bearer.isSprinting();
			case "aggressive" -> bearer instanceof Mob mob && mob.getTarget() != null;
			default -> false;
		};
	}

	static boolean entityIs(Entity entity, String is) {
		if (is.startsWith("#")) {
			return entity.is(TagKey.create(Registries.ENTITY_TYPE, Identifier.parse(full(is.substring(1)))));
		}
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(full(is));
	}

	static boolean damageIs(DamageSource source, String is) {
		if (is.isEmpty()) return true;
		if (is.startsWith("#")) return source.is(TagKey.create(Registries.DAMAGE_TYPE, Identifier.parse(full(is.substring(1)))));
		return source.is(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(full(is))));
	}

	private static boolean hasEffect(LivingEntity entity, String id) {
		Optional<Holder<MobEffect>> effect = DynamicEffects.effect(id);
		return effect.isPresent() && entity.hasEffect(effect.get());
	}

	static String full(String id) {
		return id.contains(":") ? id : "minecraft:" + id;
	}

	// ---- actions ----------------------------------------------------------------------------------------------------

	static void run(RuleAction action, ModifierContext context, ModifierEngine.BearerState state) {
		RuleArgs args = action.read();
		LivingEntity bearer = context.bearer();
		ServerLevel level = context.level();
		switch (action.type()) {
			case "effect" -> {
				int ticks = Math.max(1, (int) Math.round(args.number("seconds") * 20));
				for (LivingEntity target : targets(args, context)) {
					DynamicEffects.apply(target, args.text("id"), ticks, args.integer("level") - 1, bearer);
				}
			}
			case "damage" -> {
				DamageSource source = damageSource(level, args.text("type"), bearer);
				for (LivingEntity target : targets(args, context)) {
					float amount = amount(args, context, target) * context.stacks();
					if (amount > 0) target.hurtServer(level, source, amount);
				}
			}
			case "heal" -> {
				for (LivingEntity target : targets(args, context)) {
					float amount = amount(args, context, target) * context.stacks();
					if (amount > 0) target.heal(amount);
				}
			}
			case "ignite" -> {
				for (LivingEntity target : targets(args, context)) target.igniteForSeconds((float) args.number("seconds"));
			}
			case "freeze" -> {
				int ticks = Math.max(1, (int) Math.round(args.number("seconds") * 20));
				for (LivingEntity target : targets(args, context)) {
					target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze()));
					target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 9, false, false, true), bearer);
					target.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, ticks, 128, false, false, false), bearer);
					target.setDeltaMovement(Vec3.ZERO);
					target.needsSync = true;
				}
			}
			case "knockback" -> {
				for (LivingEntity target : targets(args, context)) {
					Vec3 away = target == bearer && context.other() != null
							? bearer.position().subtract(context.other().position())
							: target.position().subtract(bearer.position());
					if (target == bearer && context.other() == null) away = bearer.getLookAngle().scale(-1);
					push(target, away, args.number("strength"), args.number("lift"));
				}
			}
			case "pull" -> {
				for (LivingEntity target : targets(args, context)) {
					push(target, bearer.position().subtract(target.position()), args.number("strength"), 0.1);
				}
			}
			case "launch" -> {
				for (LivingEntity target : targets(args, context)) {
					target.setDeltaMovement(target.getDeltaMovement().add(0, args.number("strength"), 0));
					target.needsSync = true;
				}
			}
			case "explode" -> {
				Level.ExplosionInteraction interaction = args.bool("breaks_blocks")
						? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE;
				ExplosionDamageCalculator spare = new ExplosionDamageCalculator() {
					@Override
					public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
						return entity != bearer && super.shouldDamageEntity(explosion, entity);
					}
				};
				level.explode(bearer, null, spare, bearer.getX(), bearer.getY(0.5), bearer.getZ(),
						(float) args.number("power"), args.bool("fire"), interaction);
			}
			case "lightning" -> {
				Entity at = args.text("on").equals("self") ? bearer : context.other();
				if (at == null) return;
				LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
				if (bolt == null) return;
				bolt.snapTo(at.position());
				bolt.setVisualOnly(args.bool("harmless"));
				level.addFreshEntity(bolt);
			}
			case "spawn" -> {
				EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(full(args.text("entity"))))
						.orElse(null);
				if (type == null) return;
				for (int index = 0; index < args.integer("count"); index++) {
					if (!ModifierEngine.spendSpawn()) return;
					Entity spawned = type.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (spawned == null) return;
					spawned.snapTo(bearer.getX() + (bearer.getRandom().nextDouble() - 0.5),
							bearer.getY(), bearer.getZ() + (bearer.getRandom().nextDouble() - 0.5),
							bearer.getRandom().nextFloat() * 360, 0);
					level.addFreshEntity(spawned);
				}
			}
			case "copy" -> copy(level, bearer, args.integer("count"), (float) args.number("health"));
			case "drop" -> {
				Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(full(args.text("item")))).orElse(null);
				if (item == null) return;
				ItemEntity dropped = new ItemEntity(level, bearer.getX(), bearer.getY(0.5), bearer.getZ(),
						new ItemStack(item, args.integer("count")));
				dropped.setDefaultPickUpDelay();
				level.addFreshEntity(dropped);
			}
			case "trail_block" -> {
				Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(full(args.text("block")))).orElse(null);
				if (block == null) return;
				BlockPos pos = bearer.blockPosition();
				if (pos.equals(state.lastTrail)) return;
				state.lastTrail = pos;
				TemporaryBlocks.place(level, pos, block.defaultBlockState(),
						(int) Math.round(args.number("seconds") * 20));
			}
			case "trail_cloud" -> {
				BlockPos pos = bearer.blockPosition();
				if (pos.equals(state.lastTrail) || !bearer.onGround()) return;
				state.lastTrail = pos;
				Holder<MobEffect> effect = DynamicEffects.effect(args.text("effect")).orElse(null);
				if (effect == null || !ModifierEngine.spendSpawn()) return;
				AreaEffectCloud cloud = new AreaEffectCloud(level, bearer.getX(), bearer.getY(), bearer.getZ());
				cloud.setOwner(bearer);
				cloud.setRadius((float) args.number("radius"));
				cloud.setRadiusPerTick(0);
				cloud.setWaitTime(10);
				cloud.setDuration((int) Math.round(args.number("lifetime") * 20));
				int color = args.text("color").isEmpty() ? effect.value().getColor()
						: Integer.parseInt(args.text("color").replace("#", ""), 16);
				cloud.setPotionContents(new PotionContents(Optional.empty(), Optional.of(color),
						List.of(new MobEffectInstance(effect, (int) Math.round(args.number("seconds") * 20),
								args.integer("level") - 1)), Optional.empty()));
				((AreaEffectCloudAccess) cloud).littleChemistry$victims().put(bearer, Integer.MAX_VALUE);
				level.addFreshEntity(cloud);
			}
			case "shield" -> state.shieldUntil = Math.max(state.shieldUntil,
					ModifierEngine.now() + Math.round(args.number("seconds") * 20));
			case "add_modifier" -> {
				int ticks = (int) Math.round(args.number("seconds") * 20);
				for (LivingEntity target : targets(args, context)) {
					Modifiers.apply(target, args.text("id"), args.integer("stacks"), ticks > 0 ? ticks : 0);
				}
			}
			case "remove_modifiers" -> {
				String id = args.text("id");
				for (LivingEntity target : targets(args, context)) {
					if (!id.isEmpty()) Modifiers.remove(target, id);
					else Modifiers.clear(target, args.text("polarity").equals("all") ? null
							: ModifierPolarity.parse(args.text("polarity")));
				}
			}
			case "teleport" -> {
				Entity who = args.text("on").equals("self") ? bearer : context.other();
				if (who instanceof LivingEntity living) teleport(level, living, args.number("radius"));
			}
			case "particles" -> {
				Entity at = args.text("on").equals("other") && context.other() != null ? context.other() : bearer;
				ParticleOptions particle;
				try {
					particle = DynamicParticleType.vanilla(args.text("particle").replace("minecraft:", ""));
				} catch (IllegalArgumentException unknown) {
					return;
				}
				level.sendParticles(particle, at.getX(), at.getY(0.5), at.getZ(), args.integer("count"),
						at.getBbWidth() / 2, at.getBbHeight() / 3, at.getBbWidth() / 2, 0.02);
			}
			case "sound" -> {
				Holder<SoundEvent> sound = BuiltInRegistries.SOUND_EVENT.get(Identifier.parse(full(args.text("sound"))))
						.map(holder -> (Holder<SoundEvent>) holder).orElse(null);
				if (sound == null) return;
				level.playSound(null, bearer.getX(), bearer.getY(), bearer.getZ(), sound,
						bearer instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE,
						(float) args.number("volume"), (float) args.number("pitch"));
			}
			case "break_item" -> {
				ItemStack stack = context.stack();
				if (stack == null || stack.isEmpty()) return;
				level.playSound(null, bearer.getX(), bearer.getY(), bearer.getZ(),
						net.minecraft.sounds.SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8F, 1.0F);
				stack.setCount(0);
			}
			case "use_item" -> {
				ItemStack stack = context.stack();
				if (stack == null || stack.isEmpty() || !(bearer instanceof Player player)) return;
				ModifierEngine.useCarried(level, player, stack);
			}
			case "behavior" -> {
				String key = args.text("key");
				if (context.owner() != null) {
					DynamicBehaviorRegistry.modifierAction(context.owner(), context, key);
					return;
				}
				ModifierHandler handler = ModifierRegistry.handler(key);
				if (handler != null) handler.run(context, key);
			}
			default -> {
				ModifierEngine.HostAction host = ModifierEngine.hostAction(action.type());
				if (host != null) host.run(context, args);
			}
		}
	}

	private static float amount(RuleArgs args, ModifierContext context, LivingEntity target) {
		double amount = args.number("amount");
		return (float) switch (args.text("of")) {
			case "damage" -> amount * context.damage();
			case "max_health" -> amount * target.getMaxHealth();
			case "health" -> amount * target.getHealth();
			case "missing_health" -> amount * Math.max(0, target.getMaxHealth() - target.getHealth());
			default -> amount;
		};
	}

	private static DamageSource damageSource(ServerLevel level, String type, LivingEntity bearer) {
		return switch (type) {
			case "generic" -> level.damageSources().generic();
			case "fire" -> level.damageSources().onFire();
			case "freeze" -> level.damageSources().freeze();
			case "lightning" -> level.damageSources().lightningBolt();
			case "thorns" -> level.damageSources().thorns(bearer);
			case "wither" -> level.damageSources().wither();
			case "sonic" -> level.damageSources().sonicBoom(bearer);
			default -> level.damageSources().indirectMagic(bearer, bearer);
		};
	}

	/** Who an action with {@code on}/{@code radius}/{@code who} lands on. */
	static List<LivingEntity> targets(RuleArgs args, ModifierContext context) {
		LivingEntity bearer = context.bearer();
		return switch (args.text("on")) {
			case "self" -> List.of(bearer);
			case "other" -> context.other() instanceof LivingEntity living && living.isAlive() ? List.of(living) : List.of();
			default -> {
				double radius = args.number("radius");
				String who = args.text("who");
				AABB box = bearer.getBoundingBox().inflate(radius);
				List<LivingEntity> found = context.level().getEntitiesOfClass(LivingEntity.class, box, entity ->
						entity != bearer && entity.isAlive() && !entity.isSpectator() && entity.distanceToSqr(bearer) <= radius * radius
								&& switch (who) {
									case "players" -> entity instanceof Player;
									case "mobs" -> !(entity instanceof Player);
									case "hostile" -> entity instanceof Enemy;
									case "same_kind" -> entity.getType() == bearer.getType();
									default -> true;
								});
				if (found.size() > MAX_NEARBY) found = new ArrayList<>(found.subList(0, MAX_NEARBY));
				yield found;
			}
		};
	}

	private static void push(LivingEntity target, Vec3 direction, double strength, double lift) {
		Vec3 flat = new Vec3(direction.x, 0, direction.z);
		if (flat.lengthSqr() < 1.0E-6) flat = new Vec3(1, 0, 0);
		Vec3 push = flat.normalize().scale(strength * (1 - target.getAttributeValue(
				net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)));
		target.setDeltaMovement(target.getDeltaMovement().add(push.x, lift, push.z));
		target.needsSync = true;
	}

	private static void teleport(ServerLevel level, LivingEntity who, double radius) {
		for (int attempt = 0; attempt < 16; attempt++) {
			double x = who.getX() + (who.getRandom().nextDouble() - 0.5) * 2 * radius;
			double y = Mth.clamp(who.getY() + (who.getRandom().nextInt(16) - 8), level.getMinY(),
					level.getMinY() + level.getLogicalHeight() - 1);
			double z = who.getZ() + (who.getRandom().nextDouble() - 0.5) * 2 * radius;
			if (who.isPassenger()) who.stopRiding();
			if (who.randomTeleport(x, y, z, true, BlockTags.CONSUMABLE_DOES_NOT_TELEPORT_TO)) return;
		}
	}

	private static void copy(ServerLevel level, LivingEntity bearer, int count, float health) {
		if (bearer instanceof Player || ModifierEngine.isCopy(bearer)) return;
		float share = Math.max(1, bearer.getHealth() * health);
		for (int index = 0; index < count; index++) {
			if (!ModifierEngine.spendSpawn()) break;
			Entity created = bearer.getType().create(level, EntitySpawnReason.MOB_SUMMONED);
			if (!(created instanceof LivingEntity copy)) return;
			copy.snapTo(bearer.getX() + (bearer.getRandom().nextDouble() - 0.5), bearer.getY(),
					bearer.getZ() + (bearer.getRandom().nextDouble() - 0.5), bearer.getYRot(), bearer.getXRot());
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				ItemStack worn = bearer.getItemBySlot(slot);
				if (!worn.isEmpty()) copy.setItemSlot(slot, worn.copy());
			}
			ModifierEngine.markCopy(copy);
			copy.setHealth(Math.min(copy.getMaxHealth(), share));
			level.addFreshEntity(copy);
		}
		bearer.setHealth(share);
	}
}
