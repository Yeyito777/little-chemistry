package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.runtime.Engine;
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
		CompiledBehaviorCache cache = cache();
		java.util.concurrent.atomic.AtomicInteger fromCache = new java.util.concurrent.atomic.AtomicInteger();
		try {
			for (DynamicContentDefinition definition : ordered) {
				compiles.add(workers.submit(() -> {
					String source = definition.behaviorSource();
					if (cache == null) return DynamicBehaviorCompiler.compile(source);
					DynamicBehaviorCompiler.Compiled cached = cache.load(source);
					if (cached != null) {
						fromCache.incrementAndGet();
						return cached;
					}
					DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.compile(source);
					cache.store(source, compiled.classFiles());
					return compiled;
				}));
			}
		} finally {
			workers.shutdown();
		}
		for (int index = 0; index < ordered.size(); index++) {
			DynamicContentDefinition definition = ordered.get(index);
			try {
				DynamicBehaviorCompiler.Compiled compiled = compiled(compiles.get(index));
				replacement.put(definition.name(), new Loaded(compiled.instantiate(), compiled.classLoader()));
			} catch (RuntimeException | LinkageError | StackOverflowError error) {
				Engine.LOGGER.error("Could not load generated behavior for {}", definition.name(), error);
				com.yeyito.littlechemistry.live.FeatureFailures.report(definition.name(),
						"compiling GeneratedBehaviorImpl when the world loaded", error);
			}
		}
		Engine.LOGGER.info("Compiled {}/{} generated behaviors in {} ms ({} from the class cache)",
				replacement.size(), ordered.size(), (System.nanoTime() - started) / 1_000_000, fromCache.get());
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
		CompiledBehaviorCache.storeForServer(compiled.source(), compiled.classFiles());
	}

	/** Tests and tools without a Fabric loader run without the class cache. */
	private static CompiledBehaviorCache cache() {
		try {
			return CompiledBehaviorCache.forServer();
		} catch (RuntimeException | LinkageError noLoader) {
			return null;
		}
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
		InteractionResult result = interaction(definition, player, UseAirBehavior.class, behavior -> behavior.useAir(
				new DynamicItemUseContext(level, player, hand, stack, definition)));
		return keepHeldItem(result, player.getItemInHand(hand));
	}

	/**
	 * Behaviors replace the used item the natural way, with {@code player.setItemInHand}. Vanilla reads a plain
	 * SUCCESS from {@code Item.use} as "the hand still holds the used stack" (ItemStack.use) and empties the hand when
	 * that stack was used up, so a single bucket filled through {@code ItemUtils.createFilledResult} vanished. The
	 * result names whatever the behavior left in the hand instead.
	 */
	static InteractionResult keepHeldItem(InteractionResult result, ItemStack inHand) {
		if (result instanceof InteractionResult.Success success && success.heldItemTransformedTo() == null) {
			return success.heldItemTransformedTo(inHand);
		}
		return result;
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

	/** The drops a block broken with a generated tool leaves; {@code context.drops()} when unhandled or failing. */
	public static List<ItemStack> toolDrops(DynamicToolDropsContext context) {
		// A tool that re-rolls a block's loot (Block.getDrops with itself) gets the plain roll back, not its own hook
		// again: Dec 2026 a "re-cast the ore's loot" pickaxe recursed until the server thread stalled.
		List<ItemStack> result = invoke(context.definition(),
				context.breaker() instanceof ServerPlayer player ? player : null, ToolDropsBehavior.class,
				context.drops(), context.drops(), behavior -> behavior.toolDrops(context), 1);
		return result == null ? context.drops() : result;
	}

	public static ItemStack finishUsing(DynamicContentDefinition definition, ServerLevel level,
			LivingEntity consumer, ItemStack originalStack, ItemStack resultStack) {
		ItemStack result = invoke(definition, consumer instanceof ServerPlayer player ? player : null,
				FinishUsingBehavior.class, resultStack, resultStack,
				behavior -> behavior.finishUsing(level, consumer, originalStack, resultStack, definition));
		return result == null ? resultStack : result;
	}

	public static void itemUseTick(DynamicContentDefinition definition, DynamicItemUsingContext context) {
		invoke(definition, context.user() instanceof ServerPlayer player ? player : null, ItemUseTickBehavior.class,
				null, null, behavior -> {
					behavior.itemUseTick(context);
					return null;
				});
	}

	public static void itemReleased(DynamicContentDefinition definition, DynamicItemUsingContext context) {
		invoke(definition, context.user() instanceof ServerPlayer player ? player : null, ItemReleaseBehavior.class,
				null, null, behavior -> {
					behavior.itemReleased(context);
					return null;
				});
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

	/** True when the behavior handled this growth step itself; failures fall back to the default step. */
	public static boolean plantGrow(DynamicContentDefinition definition, com.yeyito.littlechemistry.worldgen.DynamicPlantGrowth growth) {
		Boolean handled = invoke(definition, growth.player(), PlantGrowthBehavior.class, false, false,
				behavior -> behavior.plantGrow(growth));
		return handled != null && handled;
	}

	public static void scheduledTickBlock(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state, RandomSource random) {
		invoke(definition, null, ScheduledTickBlockBehavior.class, null, null, behavior -> {
			behavior.scheduledTickBlock(level, position, state, random, definition);
			return null;
		});
	}

	public static void blockTick(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			BlockState state) {
		invoke(definition, null, BlockTickBehavior.class, null, null, behavior -> {
			behavior.blockTick(level, position, state, definition);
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
	 * A thrown callback is treated as no recipe and reported for repair.
	 */
	public static @Nullable WorkstationRecipeRequest createWorkstationRecipe(DynamicContentDefinition definition,
			DynamicWorkstationContext context, @Nullable ServerPlayer requester) {
		return invoke(definition, requester, WorkstationBehavior.class, null, null,
				behavior -> behavior.createWorkstationRecipe(context));
	}

	/** Runs a transport block's optional server tick under the normal disable-on-throw guard. */
	public static void transportTick(DynamicContentDefinition definition, DynamicTransportContext context) {
		invoke(definition, null, TransportTickBehavior.class, null, null, behavior -> {
			behavior.transportTick(context);
			return null;
		});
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
	 * capability fails closed for that call and is reported for repair.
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
	 * capability fails closed for that call and is reported for repair.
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

	/** The damage a generated entity takes after its {@link EntityDamageBehavior}; {@code amount} when it has none or fails. */
	public static float entityDamage(DynamicContentDefinition definition, ServerLevel level,
			DynamicCarrierEntity entity, DynamicEntityState state, DamageSource source, float amount) {
		Float result = invoke(definition, source.getEntity() instanceof ServerPlayer player ? player : null,
				EntityDamageBehavior.class, amount, amount,
				behavior -> behavior.entityDamage(entityContext(definition, level, entity, state), source, amount));
		return result == null || Float.isNaN(result) ? amount : result;
	}

	/** Lets the behavior edit a placed block's drop list in place. */
	public static void blockDrops(DynamicContentDefinition definition, DynamicBlockDrops drops) {
		invoke(definition, drops.breaker() instanceof ServerPlayer player ? player : null,
				BlockDropsBehavior.class, null, null, behavior -> {
					behavior.blockDrops(drops);
					return null;
				});
	}

	/** Whether a placed block about to be removed keeps its contents in its drop; false when it has no opinion or fails. */
	public static boolean keepContentsWhenMined(DynamicContentDefinition definition, ServerLevel level, BlockPos position,
			Map<String, String> state) {
		Boolean keep = invoke(definition, null, KeepContentsBehavior.class, false, false,
				behavior -> behavior.keepContentsWhenMined(level, position, Map.copyOf(state)));
		return Boolean.TRUE.equals(keep);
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

	/** The loaded behavior singleton for a definition, or null when it has none or it was disabled. */
	public static @Nullable DynamicBehavior behavior(String name) {
		Loaded loaded = loaded(name);
		return loaded == null ? null : loaded.behavior;
	}

	public static void creatureEvent(DynamicContentDefinition definition, ServerLevel level, DynamicCarrierEntity entity,
			DynamicEntityState state, DynamicCreatureEvent event) {
		invoke(definition, event.player() instanceof ServerPlayer player ? player : null, CreatureEventBehavior.class,
				null, null, behavior -> {
					behavior.creatureEvent(entityContext(definition, level, entity, state), event);
					return null;
				});
	}

	public static void entityGoals(DynamicContentDefinition definition, DynamicEntityGoals goals) {
		invoke(definition, null, EntityGoalsBehavior.class, null, null, behavior -> {
			behavior.entityGoals(goals);
			return null;
		});
	}

	/** A generated AI goal threw: that goal stops and it counts as a failing callback of the behavior that made it. */
	static void goalFailed(@Nullable DynamicContentDefinition definition, DynamicBehavior owner, Throwable error) {
		if (definition == null) return;
		Loaded loaded = loaded(definition.name());
		if (loaded != null && loaded.behavior == owner) failed(definition, loaded, EntityGoalsBehavior.class, null, error);
	}

	public static void vehicleTick(DynamicContentDefinition definition, DynamicVehicleContext context) {
		invoke(definition, context.pilot(), VehicleBehavior.class, null, null, behavior -> {
			behavior.vehicleTick(context);
			return null;
		});
	}

	/** Runs an ability; false when the behavior declined, is missing, or failed (nothing should be spent then). */
	public static boolean activateAbility(DynamicAbilityContext context) {
		Boolean used = invoke(context.definition(), context.player(), AbilityBehavior.class, false, false,
				behavior -> behavior.activateAbility(context));
		return Boolean.TRUE.equals(used);
	}

	public static void screenAction(DynamicScreenContext context) {
		invoke(context.definition(), context.player(), ScreenBehavior.class, null, null, behavior -> {
			behavior.screenAction(context);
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

	public static boolean effectTick(DynamicEffectContext effect) {
		Boolean keep = invoke(effect.definition(), effect.entity() instanceof ServerPlayer player ? player : null,
				EffectTickBehavior.class, true, true, behavior -> behavior.effectTick(effect));
		return keep == null || keep;
	}

	/** A modifier or effect rule's {@code behavior} action on the content that owns it. */
	public static void modifierAction(DynamicContentDefinition definition,
			com.yeyito.littlechemistry.modifier.ModifierContext context, String key) {
		invoke(definition, context.bearer() instanceof ServerPlayer player ? player : null, ModifierBehavior.class, null,
				null, behavior -> {
					behavior.modifierAction(context, key);
					return null;
				});
	}

	public static void effectStarted(DynamicEffectContext effect) {
		invoke(effect.definition(), effect.entity() instanceof ServerPlayer player ? player : null,
				EffectStartedBehavior.class, null, null, behavior -> {
					behavior.effectStarted(effect);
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

	public static void effectEnded(DynamicEffectContext effect, boolean died) {
		invoke(effect.definition(), effect.entity() instanceof ServerPlayer player ? player : null,
				EffectEndedBehavior.class, null, null, behavior -> {
					behavior.effectEnded(effect, died);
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

	public static float effectHurt(DynamicEffectContext effect, DamageSource source, float damage) {
		Float result = invoke(effect.definition(), effect.entity() instanceof ServerPlayer player ? player : null,
				EffectHurtBehavior.class, damage, damage, behavior -> behavior.effectHurt(effect, source, damage));
		return result == null || !Float.isFinite(result) ? damage : Math.max(0, result);
	}

	public static float effectAttack(DynamicEffectContext effect, LivingEntity target, DamageSource source,
			float damage) {
		Float result = invoke(effect.definition(), effect.entity() instanceof ServerPlayer player ? player : null,
				EffectAttackBehavior.class, damage, damage,
				behavior -> behavior.effectAttack(effect, target, source, damage));
		return result == null || !Float.isFinite(result) ? damage : Math.max(0, result);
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

	public static void weatherTick(DynamicWeatherContext weather) {
		invoke(weather.definition(), null, WeatherTickBehavior.class, null, null, behavior -> {
			behavior.weatherTick(weather);
			return null;
		});
	}

	public static void weatherStarted(DynamicWeatherContext weather) {
		invoke(weather.definition(), null, WeatherStartedBehavior.class, null, null, behavior -> {
			behavior.weatherStarted(weather);
			return null;
		});
	}

	public static void weatherEnded(DynamicWeatherContext weather) {
		invoke(weather.definition(), null, WeatherEndedBehavior.class, null, null, behavior -> {
			behavior.weatherEnded(weather);
			return null;
		});
	}

	public static void weatherExposed(DynamicWeatherContext weather, LivingEntity entity) {
		invoke(weather.definition(), entity instanceof ServerPlayer player ? player : null,
				WeatherExposureBehavior.class, null, null, behavior -> {
					behavior.weatherExposed(weather, entity);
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
		return invoke(definition, player, capability, unhandledResult, failureResult, call, MAX_REENTRY);
	}

	/**
	 * Calls one behavior callback. A callback that re-enters itself (same content and capability, same thread) deeper
	 * than {@code maxDepth} gets {@code unhandledResult}, as if the content did not handle it, so generated code that
	 * triggers its own hook cannot recurse into a stack overflow (each overflow caught per frame stalls the server).
	 */
	private static <B extends DynamicBehavior, T> T invoke(DynamicContentDefinition definition,
			@Nullable ServerPlayer player, Class<B> capability, T unhandledResult, T failureResult,
			BehaviorCall<B, T> call, int maxDepth) {
		Loaded loaded = loaded(definition.name());
		if (loaded == null || loaded.failures.disabled || !capability.isInstance(loaded.behavior)) return unhandledResult;
		Reentry reentry = REENTRY.get();
		String key = definition.name() + '|' + capability.getName();
		if (!reentry.enter(key, maxDepth)) {
			if (REENTRY_WARNED.add(key)) {
				Engine.LOGGER.warn("Generated behavior {} re-entered its own {} more than {} deep; the nested "
						+ "call is treated as unhandled", definition.name(), capability.getSimpleName(), maxDepth);
			}
			return unhandledResult;
		}
		try {
			return call.invoke(capability.cast(loaded.behavior));
		} catch (Throwable error) {
			failed(definition, loaded, capability, player, error);
			return failureResult;
		} finally {
			reentry.exit(key);
		}
	}

	/** How deep one content's callback may re-enter itself before the nested call is unhandled. */
	static final int MAX_REENTRY = 8;
	private static final ThreadLocal<Reentry> REENTRY = ThreadLocal.withInitial(Reentry::new);
	private static final java.util.Set<String> REENTRY_WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** Per-thread depth of each content callback currently running. */
	static final class Reentry {
		private final java.util.HashMap<String, Integer> depth = new java.util.HashMap<>();

		boolean enter(String key, int maxDepth) {
			int current = depth.getOrDefault(key, 0);
			if (current >= maxDepth) return false;
			depth.put(key, current + 1);
			return true;
		}

		void exit(String key) {
			int current = depth.getOrDefault(key, 0);
			if (current <= 1) depth.remove(key);
			else depth.put(key, current - 1);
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

	/**
	 * One failing call fails only that call and is reported for repair; the content keeps working for every case its
	 * code handles (Dec 2026: one villager without attack damage switched a glaive off until a repair landed). Only a
	 * burst of failures switches the content's callbacks off until a repair or restart installs new behavior.
	 */
	private static void failed(DynamicContentDefinition definition, Loaded loaded, Class<?> capability,
			@Nullable ServerPlayer player, Throwable error) {
		boolean disable = loaded.failures.record(System.nanoTime());
		int logged = loaded.failures.logged.getAndIncrement();
		if (logged < LOGGED_FAILURES) {
			Engine.LOGGER.error("Generated behavior {} failed in {}", definition.name(),
					capability.getSimpleName(), error);
		}
		com.yeyito.littlechemistry.live.FeatureFailures.report(definition.name(), "content callback "
				+ capability.getSimpleName() + (disable ? " (its callbacks were switched off after repeated failures "
				+ "until repaired)" : " (that call failed; the content keeps running)"), error);
		if (!disable) return;
		String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
		Engine.LOGGER.error("Switched off generated behavior for {} after {} failures in {} s",
				definition.name(), FAILURE_LIMIT, FAILURE_WINDOW_NANOS / 1_000_000_000L);
		if (player != null) {
			player.sendSystemMessage(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + "Switched off broken behavior for " +
					definition.displayName() + " until it is repaired: " + message).withStyle(ChatFormatting.RED));
		}
	}

	private static final int FAILURE_LIMIT = 40;
	private static final long FAILURE_WINDOW_NANOS = 10_000_000_000L;
	private static final int LOGGED_FAILURES = 5;

	/** Recent failures of one loaded behavior; the callbacks switch off at {@link #FAILURE_LIMIT} per window. */
	static final class Failures {
		private final java.util.ArrayDeque<Long> recent = new java.util.ArrayDeque<>();
		final java.util.concurrent.atomic.AtomicInteger logged = new java.util.concurrent.atomic.AtomicInteger();
		volatile boolean disabled;

		synchronized boolean record(long now) {
			recent.addLast(now);
			while (!recent.isEmpty() && now - recent.peekFirst() > FAILURE_WINDOW_NANOS) recent.removeFirst();
			if (!disabled && recent.size() >= FAILURE_LIMIT) {
				disabled = true;
				return true;
			}
			return false;
		}
	}

	@FunctionalInterface
	private interface BehaviorCall<B extends DynamicBehavior, T> {
		T invoke(B behavior);
	}

	/** One shared, stateless generated behavior singleton per loaded content definition. */
	private record Loaded(DynamicBehavior behavior, ClassLoader classLoader,
			Set<DynamicBehaviorCapability> capabilities, Failures failures) {
		private Loaded(DynamicBehavior behavior, ClassLoader classLoader) {
			this(behavior, classLoader, DynamicBehaviorCapability.discover(behavior), new Failures());
		}
	}
}
