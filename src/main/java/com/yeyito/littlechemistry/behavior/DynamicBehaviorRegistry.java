package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class DynamicBehaviorRegistry {
	private static final Map<String, Loaded> LOADED = new HashMap<>();

	private DynamicBehaviorRegistry() {
	}

	public static synchronized void replace(Collection<DynamicContentDefinition> definitions) {
		long started = System.nanoTime();
		Map<String, Loaded> replacement = new HashMap<>();
		List<DynamicContentDefinition> ordered = List.copyOf(definitions);
		// Compile on worker threads (the compiler permits bound how many run at once); instantiate here, in order.
		ClassLoader context = Thread.currentThread().getContextClassLoader();
		ExecutorService workers = Executors.newFixedThreadPool(
				RuntimeCompilerSupport.MAX_CONCURRENT_COMPILATIONS, task -> {
			Thread thread = new Thread(task, "Little Chemistry behavior compiler");
			thread.setDaemon(true);
			thread.setContextClassLoader(context);
			return thread;
		});
		List<Future<DynamicBehaviorCompiler.Compiled>> compiles = new ArrayList<>();
		try {
			for (DynamicContentDefinition definition : ordered) {
				compiles.add(workers.submit(() -> DynamicBehaviorCompiler.compile(definition.behaviorSource())));
			}
		} finally {
			workers.shutdown();
		}
		for (int index = 0; index < ordered.size(); index++) {
			DynamicContentDefinition definition = ordered.get(index);
			try {
				DynamicBehaviorCompiler.Compiled compiled = compiled(compiles.get(index));
				replacement.put(definition.name(), new Loaded(compiled.instantiate(), compiled.classLoader()));
			} catch (RuntimeException error) {
				LittleChemistry.LOGGER.error("Could not load generated behavior for {}", definition.name(), error);
				com.yeyito.littlechemistry.live.FeatureFailures.report(definition.name(),
						"compiling GeneratedBehaviorImpl when the world loaded", error);
			}
		}
		LittleChemistry.LOGGER.info("Compiled {}/{} generated behaviors in {} ms", replacement.size(), ordered.size(),
				(System.nanoTime() - started) / 1_000_000);
		LOADED.clear();
		LOADED.putAll(replacement);
		syncLiveFeatures();
	}

	public static synchronized DynamicBehaviorCompiler.Compiled compile(String source) {
		return DynamicBehaviorCompiler.compile(source);
	}

	public static synchronized void install(String name, DynamicBehaviorCompiler.Compiled compiled,
			DynamicBehavior behavior) {
		LOADED.put(name, new Loaded(behavior, compiled.classLoader()));
		syncLiveFeatures();
	}

	public static synchronized void remove(Set<String> names) {
		names.forEach(LOADED::remove);
		syncLiveFeatures();
	}

	public static synchronized void clear() {
		LOADED.clear();
		syncLiveFeatures();
	}

	/** Server-side behaviors drive which generated live features run in this process. */
	private static void syncLiveFeatures() {
		java.util.Map<String, DynamicBehavior> behaviors = new java.util.LinkedHashMap<>();
		LOADED.forEach((name, loaded) -> behaviors.put(name, loaded.behavior()));
		com.yeyito.littlechemistry.live.LiveRuntime.reconcile(
				com.yeyito.littlechemistry.live.LiveRuntime.Side.SERVER, behaviors);
	}

	/** Returns the callback contracts implemented by the currently loaded singleton for a definition name. */
	public static synchronized Set<DynamicBehaviorCapability> capabilities(String name) {
		Loaded loaded = LOADED.get(name);
		return loaded == null ? Set.of() : loaded.capabilities;
	}

	public static boolean supports(DynamicContentDefinition definition, DynamicBehaviorCapability capability) {
		return capabilities(definition.name()).contains(capability);
	}

	public static InteractionResult useAir(DynamicContentDefinition definition, ServerLevel level,
			ServerPlayer player, InteractionHand hand, ItemStack stack) {
		return interaction(definition, player, UseAirBehavior.class, behavior -> behavior.useAir(
				new DynamicItemUseContext(level, player, hand, stack, definition)));
	}

	public static InteractionResult useOnBlock(DynamicContentDefinition definition, UseOnContext context,
			ServerLevel level, ServerPlayer player) {
		return interaction(definition, player, UseOnBlockBehavior.class,
				behavior -> behavior.useOnBlock(new DynamicBlockUseContext(
				level,
				player,
				context.getHand(),
				context.getItemInHand(),
				definition,
				context.getClickedPos(),
				context.getClickedFace(),
				context.getClickLocation()
		)));
	}

	public static InteractionResult interactLivingEntity(DynamicContentDefinition definition, ServerLevel level,
			ServerPlayer player, InteractionHand hand, ItemStack stack, LivingEntity target) {
		return interaction(definition, player, InteractLivingEntityBehavior.class,
				behavior -> behavior.interactLivingEntity(
				new DynamicEntityUseContext(level, player, hand, stack, target, definition)));
	}

	public static void inventoryTick(DynamicContentDefinition definition, ServerLevel level, Entity owner,
			@Nullable EquipmentSlot slot, ItemStack stack) {
		invoke(definition, owner instanceof ServerPlayer player ? player : null,
				InventoryTickBehavior.class, null, null, behavior -> {
			behavior.inventoryTick(level, owner, slot, stack, definition);
			return null;
		});
	}

	public static void postHurtEnemy(DynamicContentDefinition definition, ServerLevel level, LivingEntity attacker,
			LivingEntity target, ItemStack stack) {
		invoke(definition, attacker instanceof ServerPlayer player ? player : null,
				PostHurtEnemyBehavior.class, null, null, behavior -> {
			behavior.postHurtEnemy(level, attacker, target, stack, definition);
			return null;
		});
	}

	public static void mineBlock(DynamicContentDefinition definition, ServerLevel level, LivingEntity miner,
			BlockPos position, BlockState state, ItemStack stack) {
		invoke(definition, miner instanceof ServerPlayer player ? player : null,
				MineBlockBehavior.class, null, null, behavior -> {
			behavior.mineBlock(level, miner, position, state, stack, definition);
			return null;
		});
	}

	public static ItemStack finishUsing(DynamicContentDefinition definition, ServerLevel level,
			LivingEntity consumer, ItemStack originalStack, ItemStack resultStack) {
		ItemStack result = invoke(definition, consumer instanceof ServerPlayer player ? player : null,
				FinishUsingBehavior.class, resultStack, resultStack,
				behavior -> behavior.finishUsing(level, consumer, originalStack, resultStack, definition));
		return result == null ? resultStack : result;
	}

	public static void crafted(DynamicContentDefinition definition, ServerLevel level, ServerPlayer player,
			ItemStack stack) {
		invoke(definition, player, CraftedBehavior.class, null, null, behavior -> {
			behavior.crafted(level, player, stack, definition);
			return null;
		});
	}

	public static InteractionResult usePlacedBlock(DynamicContentDefinition definition, ServerLevel level,
			ServerPlayer player, @Nullable InteractionHand hand, ItemStack heldStack, BlockPos position,
			BlockState state, BlockHitResult hit) {
		return interaction(definition, player, UsePlacedBlockBehavior.class,
				behavior -> behavior.usePlacedBlock(
				new DynamicPlacedBlockUseContext(level, player, hand, heldStack, position, state, hit, definition)));
	}

	public static void attackPlacedBlock(DynamicContentDefinition definition, ServerLevel level,
			ServerPlayer player, BlockPos position, BlockState state) {
		invoke(definition, player, AttackPlacedBlockBehavior.class, null, null, behavior -> {
			behavior.attackPlacedBlock(level, player, position, state, definition);
			return null;
		});
	}

	public static void placedBlock(DynamicContentDefinition definition, ServerLevel level,
			@Nullable LivingEntity placer, BlockPos position, BlockState state, ItemStack placedFrom) {
		invoke(definition, placer instanceof ServerPlayer player ? player : null,
				PlacedBlockBehavior.class, null, null, behavior -> {
			behavior.placedBlock(level, placer, position, state, placedFrom, definition);
			return null;
		});
	}

	public static void brokenBlock(DynamicContentDefinition definition, ServerLevel level, ServerPlayer player,
			BlockPos position, BlockState state, ItemStack tool) {
		invoke(definition, player, BrokenBlockBehavior.class, null, null, behavior -> {
			behavior.brokenBlock(level, player, position, state, tool, definition);
			return null;
		});
	}

	public static void stepOnBlock(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state, Entity entity) {
		invoke(definition, entity instanceof ServerPlayer player ? player : null,
				StepOnBlockBehavior.class, null, null, behavior -> {
			behavior.stepOnBlock(level, position, state, entity, definition);
			return null;
		});
	}

	public static void fallOnBlock(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state, Entity entity, double fallDistance) {
		invoke(definition, entity instanceof ServerPlayer player ? player : null,
				FallOnBlockBehavior.class, null, null, behavior -> {
			behavior.fallOnBlock(level, position, state, entity, fallDistance, definition);
			return null;
		});
	}

	public static void entityInsideBlock(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state, Entity entity, InsideBlockEffectApplier effects, boolean isEntry) {
		invoke(definition, entity instanceof ServerPlayer player ? player : null,
				EntityInsideBlockBehavior.class, null, null, behavior -> {
			behavior.entityInsideBlock(level, position, state, entity, effects, isEntry, definition);
			return null;
		});
	}

	public static void randomTickBlock(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state, RandomSource random) {
		invoke(definition, null, RandomTickBlockBehavior.class, null, null, behavior -> {
			behavior.randomTickBlock(level, position, state, random, definition);
			return null;
		});
	}

	public static void scheduledTickBlock(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state, RandomSource random) {
		invoke(definition, null, ScheduledTickBlockBehavior.class, null, null, behavior -> {
			behavior.scheduledTickBlock(level, position, state, random, definition);
			return null;
		});
	}

	public static void neighborChangedBlock(DynamicContentDefinition definition, ServerLevel level,
			BlockPos position, BlockState state, Block neighbor, @Nullable Orientation orientation,
			boolean movedByPiston) {
		invoke(definition, null, NeighborChangedBlockBehavior.class, null, null, behavior -> {
			behavior.neighborChangedBlock(level, position, state, neighbor, orientation, movedByPiston, definition);
			return null;
		});
	}

	public static void projectileHitBlock(DynamicContentDefinition definition, ServerLevel level,
			BlockPos position, BlockState state, BlockHitResult hit, Projectile projectile) {
		invoke(definition, projectile.getOwner() instanceof ServerPlayer player ? player : null,
				ProjectileHitBlockBehavior.class, null, null, behavior -> {
			behavior.projectileHitBlock(level, position, state, hit, projectile, definition);
			return null;
		});
	}

	public static Projectile projectileCreated(DynamicContentDefinition definition, ServerLevel level,
			LivingEntity shooter, ItemStack weapon, ItemStack ammunition, Projectile vanillaProjectile,
			boolean critical) {
		DynamicProjectileContext context = new DynamicProjectileContext(
				level, shooter, weapon, ammunition, vanillaProjectile, critical, definition);
		Projectile result = invoke(definition, shooter instanceof ServerPlayer player ? player : null,
				ProjectileCreatedBehavior.class, vanillaProjectile, vanillaProjectile,
				behavior -> behavior.projectileCreated(context));
		if (result == null || result.level() != level) return vanillaProjectile;
		if (result.getOwner() == null) result.setOwner(shooter);
		return result;
	}

	public static void projectileImpact(DynamicContentDefinition definition, ServerLevel level,
			Projectile projectile, HitResult hit) {
		invoke(definition, projectile.getOwner() instanceof ServerPlayer player ? player : null,
				ProjectileImpactBehavior.class, null, null, behavior -> {
					behavior.projectileImpact(level, projectile, hit, definition);
					return null;
				});
	}

	public static boolean projectileWeaponRelease(DynamicContentDefinition definition,
			DynamicProjectileWeaponContext context) {
		return invoke(definition, context.shooter() instanceof ServerPlayer player ? player : null,
				ProjectileWeaponReleaseBehavior.class, false, false,
				behavior -> behavior.projectileWeaponRelease(context));
	}

	public static void projectileWeaponUseTick(DynamicContentDefinition definition,
			DynamicProjectileWeaponContext context) {
		invoke(definition, context.shooter() instanceof ServerPlayer player ? player : null,
				ProjectileWeaponUseTickBehavior.class, null, null, behavior -> {
					behavior.projectileWeaponUseTick(context);
					return null;
				});
	}

	/**
	 * Captures the generated recipe description for the current workstation inventory.
	 * A thrown callback disables this definition's shared behavior and is treated as no recipe.
	 */
	public static @Nullable WorkstationRecipeRequest createWorkstationRecipe(DynamicContentDefinition definition,
			DynamicWorkstationContext context, @Nullable ServerPlayer requester) {
		return invoke(definition, requester, WorkstationBehavior.class, null, null,
				behavior -> behavior.createWorkstationRecipe(context));
	}

	/** Runs the optional placed-workstation server tick under the normal disable-on-throw guard. */
	public static void workstationTick(DynamicContentDefinition definition, DynamicWorkstationContext context) {
		invoke(definition, null, WorkstationTickBehavior.class, null, null, behavior -> {
			behavior.workstationTick(context);
			return null;
		});
	}

	/**
	 * Applies an optional player slot override. A missing capability preserves the declarative rule; a throwing
	 * capability fails closed after disabling the generated behavior.
	 */
	public static boolean canUseWorkstationSlot(DynamicContentDefinition definition,
			DynamicWorkstationContext context, ServerPlayer player, String slotId, ItemStack stack,
			WorkstationSlotAction action, boolean declarativeDefault) {
		Boolean result = invoke(definition, player, WorkstationSlotBehavior.class,
				declarativeDefault, false,
				behavior -> behavior.canUseWorkstationSlot(context, player, slotId, stack.copy(), action));
		return Boolean.TRUE.equals(result);
	}

	/** Routes a custom button to generated code. The mandatory Make Recipe button is engine-owned. */
	public static boolean workstationButtonPressed(DynamicContentDefinition definition,
			DynamicWorkstationContext context, ServerPlayer player, String buttonId) {
		Boolean result = invoke(definition, player, WorkstationButtonBehavior.class, false, false,
				behavior -> behavior.workstationButtonPressed(context, player, buttonId));
		return Boolean.TRUE.equals(result);
	}

	/**
	 * Applies an optional sided-automation override. A missing capability preserves the declarative rule; a throwing
	 * capability fails closed after disabling the generated behavior.
	 */
	public static boolean canAutomateWorkstationSlot(DynamicContentDefinition definition,
			DynamicWorkstationContext context, String slotId, ItemStack stack, WorkstationSlotAction action,
			@Nullable Direction side, boolean declarativeDefault) {
		Boolean result = invoke(definition, null, WorkstationAutomationBehavior.class,
				declarativeDefault, false,
				behavior -> behavior.canAutomateWorkstationSlot(context, slotId, stack.copy(), action, side));
		return Boolean.TRUE.equals(result);
	}

	public static void entitySpawned(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state) {
		invoke(definition, null, EntitySpawnedBehavior.class, null, null, behavior -> {
			behavior.entitySpawned(entityContext(definition, level, entity, state));
			return null;
		});
	}

	public static void entityTick(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state) {
		invoke(definition, null, EntityTickBehavior.class, null, null, behavior -> {
			behavior.entityTick(entityContext(definition, level, entity, state));
			return null;
		});
	}

	public static InteractionResult entityInteract(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state, ServerPlayer player,
			InteractionHand hand, ItemStack heldStack) {
		return interaction(definition, player, EntityInteractBehavior.class,
				behavior -> behavior.entityInteract(entityContext(definition, level, entity, state),
						player, hand, heldStack));
	}

	public static void entityHurt(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state, DamageSource source, float amount) {
		invoke(definition, source.getEntity() instanceof ServerPlayer player ? player : null,
				EntityHurtBehavior.class, null, null, behavior -> {
					behavior.entityHurt(entityContext(definition, level, entity, state), source, amount);
					return null;
				});
	}

	public static void entityAttack(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state, Entity target) {
		invoke(definition, target instanceof ServerPlayer player ? player : null,
				EntityAttackBehavior.class, null, null, behavior -> {
					behavior.entityAttack(entityContext(definition, level, entity, state), target);
					return null;
				});
	}

	public static void entityDeath(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state, DamageSource source) {
		invoke(definition, source.getEntity() instanceof ServerPlayer player ? player : null,
				EntityDeathBehavior.class, null, null, behavior -> {
					behavior.entityDeath(entityContext(definition, level, entity, state), source);
					return null;
				});
	}

	public static void vehicleTick(DynamicContentDefinition definition, DynamicVehicleContext context) {
		invoke(definition, context.pilot(), VehicleBehavior.class, null, null, behavior -> {
			behavior.vehicleTick(context);
			return null;
		});
	}

	public static void fluidEntityInside(DynamicFluidContext fluid, Entity entity) {
		invoke(fluid.definition(), entity instanceof ServerPlayer player ? player : null,
				FluidEntityInsideBehavior.class, null, null, behavior -> {
					behavior.fluidEntityInside(fluid, entity);
					return null;
				});
	}

	public static BlockState fluidContact(DynamicFluidContext fluid, BlockPos otherPos,
			net.minecraft.world.level.material.FluidState other) {
		return invoke(fluid.definition(), null, FluidContactBehavior.class, null, null,
				behavior -> behavior.fluidContact(fluid, otherPos, other));
	}

	public static void fluidRandomTick(DynamicFluidContext fluid, RandomSource random) {
		invoke(fluid.definition(), null, FluidRandomTickBehavior.class, null, null, behavior -> {
			behavior.fluidRandomTick(fluid, random);
			return null;
		});
	}

	public static void enchantmentTick(DynamicEnchantmentContext enchantment) {
		invoke(enchantment.definition(), enchantment.owner() instanceof ServerPlayer player ? player : null,
				EnchantmentTickBehavior.class, null, null, behavior -> {
					behavior.enchantmentTick(enchantment);
					return null;
				});
	}

	public static void enchantmentAttack(DynamicEnchantmentContext enchantment, Entity victim, DamageSource source) {
		invoke(enchantment.definition(), enchantment.owner() instanceof ServerPlayer player ? player : null,
				EnchantmentAttackBehavior.class, null, null, behavior -> {
					behavior.enchantmentAttack(enchantment, victim, source);
					return null;
				});
	}

	public static void enchantmentHurt(DynamicEnchantmentContext enchantment, DamageSource source, float damage) {
		invoke(enchantment.definition(), enchantment.owner() instanceof ServerPlayer player ? player : null,
				EnchantmentHurtBehavior.class, null, null, behavior -> {
					behavior.enchantmentHurt(enchantment, source, damage);
					return null;
				});
	}

	public static void enchantmentBlockBroken(DynamicEnchantmentContext enchantment, BlockPos pos, BlockState state) {
		invoke(enchantment.definition(), enchantment.owner() instanceof ServerPlayer player ? player : null,
				EnchantmentBlockBrokenBehavior.class, null, null, behavior -> {
					behavior.enchantmentBlockBroken(enchantment, pos, state);
					return null;
				});
	}

	public static void enchantmentProjectileHit(DynamicEnchantmentContext enchantment, Projectile projectile,
			HitResult hit) {
		invoke(enchantment.definition(), enchantment.owner() instanceof ServerPlayer player ? player : null,
				EnchantmentProjectileHitBehavior.class, null, null, behavior -> {
					behavior.enchantmentProjectileHit(enchantment, projectile, hit);
					return null;
				});
	}

	/** Whether the loaded behavior of this definition implements a callback (cheap, for hot paths). */
	public static boolean implementsCallback(DynamicContentDefinition definition, Class<? extends DynamicBehavior> type) {
		Loaded loaded = loaded(definition.name());
		return loaded != null && type.isInstance(loaded.behavior);
	}

	private static DynamicGeneratedEntityContext entityContext(DynamicContentDefinition definition,
			ServerLevel level, DynamicCarrierEntity entity, DynamicEntityState state) {
		return new DynamicGeneratedEntityContext(level, entity, definition, state);
	}

	private static <B extends DynamicBehavior> InteractionResult interaction(
			DynamicContentDefinition definition, ServerPlayer player, Class<B> capability,
			BehaviorCall<B, InteractionResult> call) {
		InteractionResult result = invoke(definition, player, capability,
				InteractionResult.PASS, InteractionResult.FAIL, call);
		return result == null ? InteractionResult.PASS : result;
	}

	private static <B extends DynamicBehavior, T> T invoke(DynamicContentDefinition definition,
			@Nullable ServerPlayer player, Class<B> capability, T unhandledResult, T failureResult,
			BehaviorCall<B, T> call) {
		Loaded loaded = loaded(definition.name());
		if (loaded == null || !capability.isInstance(loaded.behavior)) return unhandledResult;
		try {
			return call.invoke(capability.cast(loaded.behavior));
		} catch (Throwable error) {
			disableAfterFailure(definition, loaded, player, error);
			return failureResult;
		}
	}

	private static synchronized Loaded loaded(String name) {
		return LOADED.get(name);
	}

	private static DynamicBehaviorCompiler.Compiled compiled(Future<DynamicBehaviorCompiler.Compiled> compile) {
		try {
			return compile.get();
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while compiling generated behaviors", interrupted);
		} catch (ExecutionException failed) {
			Throwable cause = failed.getCause();
			if (cause instanceof RuntimeException runtime) throw runtime;
			if (cause instanceof Error error) throw error;
			throw new IllegalStateException(cause);
		}
	}

	private static void disableAfterFailure(DynamicContentDefinition definition, Loaded failed,
			@Nullable ServerPlayer player, Throwable error) {
		synchronized (DynamicBehaviorRegistry.class) {
			if (LOADED.get(definition.name()) == failed) LOADED.remove(definition.name());
		}
		String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
		LittleChemistry.LOGGER.error("Disabled generated behavior for {} after a runtime failure", definition.name(), error);
		com.yeyito.littlechemistry.live.FeatureFailures.report(definition.name(), "content callback (the callback "
				+ "behavior was disabled until repaired)", error);
		if (player != null) {
			player.sendSystemMessage(Component.literal("[Little Chemistry] Disabled broken behavior for " +
					definition.displayName() + ": " + message).withStyle(ChatFormatting.RED));
		}
	}

	@FunctionalInterface
	private interface BehaviorCall<B extends DynamicBehavior, T> {
		T invoke(B behavior);
	}

	/** One shared, stateless generated behavior singleton per loaded content definition. */
	private record Loaded(DynamicBehavior behavior, ClassLoader classLoader,
			Set<DynamicBehaviorCapability> capabilities) {
		private Loaded(DynamicBehavior behavior, ClassLoader classLoader) {
			this(behavior, classLoader, DynamicBehaviorCapability.discover(behavior));
		}
	}
}
