package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.DynamicEntityGoals;
import com.yeyito.littlechemistry.behavior.DynamicEntityState;
import com.yeyito.littlechemistry.behavior.DynamicGeneratedEntityContext;
import com.yeyito.littlechemistry.behavior.EntityGoalsBehavior;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.yeyito.littlechemistry.creature.CreatureEvents;
import com.yeyito.littlechemistry.creature.CreatureGoals;
import com.yeyito.littlechemistry.creature.CreatureInteractions;
import com.yeyito.littlechemistry.creature.CreatureRuntime;
import com.yeyito.littlechemistry.creature.DynamicCreatureSpec;
import com.yeyito.littlechemistry.creature.DynamicMountSpec;
import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import com.yeyito.littlechemistry.creature.MountPhysics;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Registered ground-mob carrier whose identity, mechanics, model, and behavior come from a runtime definition. It is a
 * {@link TamableAnimal} so that pets, breeding, babies, and vanilla's pet goals work when the definition's
 * {@link DynamicCreatureSpec} asks for them; without one it behaves as a plain pathfinding mob.
 */
public class DynamicCarrierEntity extends TamableAnimal {
	/** Item custom-data key for an entity carried as its item (named when only vehicles could be carried). */
	public static final String STACK_DATA = "LittleChemistryVehicle";
	private static final String SAVE_CONTENT = "LittleChemistryContent";
	private static final String SAVE_STATE = "LittleChemistryState";
	private static final String SAVE_INITIALIZED = "LittleChemistryInitialized";
	private static final String SAVE_DEFINITION_SEED = "LittleChemistryDefinitionSeed";
	private static final EntityDataAccessor<String> CONTENT_NAME = SynchedEntityData.defineId(
			DynamicCarrierEntity.class, EntityDataSerializers.STRING);
	/** Entity-state values its world displays read ({@code state:<key>}), mirrored from {@link #dynamicState()}. */
	private static final EntityDataAccessor<String> DISPLAY_STATE = SynchedEntityData.defineId(
			DynamicCarrierEntity.class, net.minecraft.network.syncher.EntityDataSerializers.STRING);
	/** Values of the rig's declared {@code state.<name>} animation variables, mirrored from {@link #dynamicState()}. */
	private static final EntityDataAccessor<String> RIG_STATES = SynchedEntityData.defineId(
			DynamicCarrierEntity.class, EntityDataSerializers.STRING);

	private final DynamicEntityState dynamicState = new DynamicEntityState();
	private boolean behaviorInitialized;
	private boolean deathCallbackFired;
	private DynamicContentDefinition appliedDefinition;
	private long definitionSeed;
	/** Assigned by {@link #registerGoals()}, which runs inside the Mob constructor: no field initializer here. */
	private EnumMap<DynamicEntityGoals.Default, Goal> defaultGoals;
	/** The behavior whose {@link EntityGoalsBehavior} shaped the current goals, or null for the defaults. */
	private @Nullable DynamicBehavior goalsOwner;
	private boolean goalsShaped;
	/** Last values written to {@link #RIG_STATES}; the string is rebuilt only when one changes. */
	private float @Nullable [] syncedRigValues;
	/** Creature mechanics this carrier's default goals and movement controls were built for. */
	private @Nullable DynamicCreatureSpec goalsCreature;
	private @Nullable DynamicMovementStyle appliedStyle;
	private @Nullable CreatureRuntime creatureRuntime;
	private static final EntityDataAccessor<Integer> CREATURE_PHASE = SynchedEntityData.defineId(
			DynamicCarrierEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> CREATURE_STAMINA = SynchedEntityData.defineId(
			DynamicCarrierEntity.class, EntityDataSerializers.FLOAT);
	/** Client-only bank angle for gliding and bird styles, degrees right-wing-down. */
	private float creatureRoll;
	private float creatureRollO;

	public DynamicCarrierEntity(EntityType<? extends DynamicCarrierEntity> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0)
				.add(Attributes.MOVEMENT_SPEED, 0.25)
				.add(Attributes.FLYING_SPEED, 0.4)
				.add(Attributes.ATTACK_DAMAGE, 2.0)
				.add(Attributes.ARMOR, 0.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.0)
				.add(Attributes.FOLLOW_RANGE, 32.0)
				.add(Attributes.TEMPT_RANGE, 10.0);
	}

	@Override
	protected void registerGoals() {
		defaultGoals = new EnumMap<>(DynamicEntityGoals.Default.class);
		addDefault(DynamicEntityGoals.Default.FLOAT, goalSelector, 0, new FloatGoal(this));
		addDefault(DynamicEntityGoals.Default.MELEE, goalSelector, 2, new MeleeAttackGoal(this, 1.0, true) {
			@Override public boolean canUse() { return canFight() && super.canUse(); }
			@Override public boolean canContinueToUse() { return canFight() && super.canContinueToUse(); }
		});
		addDefault(DynamicEntityGoals.Default.WANDER, goalSelector, 6, createWanderGoal());
		addDefault(DynamicEntityGoals.Default.LOOK_AT_PLAYER, goalSelector, 7,
				new LookAtPlayerGoal(this, Player.class, 8.0F));
		addDefault(DynamicEntityGoals.Default.LOOK_AROUND, goalSelector, 8, new RandomLookAroundGoal(this));
		addDefault(DynamicEntityGoals.Default.RETALIATE, targetSelector, 1, new HurtByTargetGoal(this) {
			@Override public boolean canUse() { return canRetaliate() && super.canUse(); }
		});
		addDefault(DynamicEntityGoals.Default.HUNT_PLAYERS, targetSelector, 2,
				new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
						(target, level) -> isHostile() && !isTame()));
		DynamicContentDefinition definition = level() == null ? null : definition();
		goalsCreature = definition == null ? null : definition.entity().creature();
		if (goalsCreature != null) CreatureGoals.addDefaults(this, goalsCreature, this::addDefault, goalSelector, targetSelector);
	}

	void addDefault(DynamicEntityGoals.Default key, GoalSelector selector, int priority, Goal goal) {
		defaultGoals.put(key, goal);
		selector.addGoal(priority, goal);
	}

	protected Goal createWanderGoal() {
		return new WaterAvoidingRandomStrollGoal(this, 1.0);
	}

	/** The definition's movement style, or this carrier family's default before a definition is bound. */
	public DynamicMovementStyle movementStyle() {
		DynamicContentDefinition definition = level() == null ? null : definition();
		return definition != null ? definition.entity().style() : defaultStyle();
	}

	protected DynamicMovementStyle defaultStyle() {
		return DynamicMovementStyle.WALK;
	}

	/** Installs the move control and navigation for {@code style}; families with styles override it. */
	protected void applyMovementStyle(DynamicMovementStyle style) {
	}

	/** The swappable movement members, for movement families outside this package. */
	protected final void installMovement(net.minecraft.world.entity.ai.control.MoveControl<?> control,
			net.minecraft.world.entity.ai.navigation.PathNavigation pathNavigation) {
		this.moveControl = control;
		this.navigation = pathNavigation;
	}

	public @Nullable DynamicCreatureSpec creatureSpec() {
		DynamicContentDefinition definition = definition();
		return definition == null ? null : definition.entity().creature();
	}

	/** Server-side boss, pet, and mount state; created on first use. */
	public CreatureRuntime creature() {
		if (creatureRuntime == null) creatureRuntime = new CreatureRuntime(this);
		return creatureRuntime;
	}

	public GoalSelector goals() {
		return goalSelector;
	}

	public GoalSelector targetGoals() {
		return targetSelector;
	}

	/**
	 * Lets an {@link EntityGoalsBehavior} shape this carrier's AI, starting from the defaults each time the loaded
	 * behavior changes (spawn, load, repair, or a failure switching it off).
	 */
	private void shapeGoals(ServerLevel level, DynamicContentDefinition definition) {
		DynamicBehavior loaded = DynamicBehaviorRegistry.behavior(definition.name());
		DynamicBehavior owner = loaded instanceof EntityGoalsBehavior ? loaded : null;
		DynamicMovementStyle style = definition.entity().style();
		if (appliedStyle != style) {
			appliedStyle = style;
			applyMovementStyle(style);
			goalsCreature = null;
			goalsShaped = false;
		}
		boolean creatureChanged = !java.util.Objects.equals(goalsCreature, definition.entity().creature());
		if (goalsShaped && owner == goalsOwner && !creatureChanged) return;
		boolean hadCustomGoals = goalsOwner != null;
		goalsShaped = true;
		goalsOwner = owner;
		if (defaultGoals == null || (!hadCustomGoals && owner == null && !creatureChanged)) return;
		goalSelector.removeAllGoals(goal -> true);
		targetSelector.removeAllGoals(goal -> true);
		registerGoals();
		if (owner != null) {
			Map<DynamicEntityGoals.Default, Goal> defaults = Map.copyOf(defaultGoals);
			DynamicBehaviorRegistry.entityGoals(definition, new DynamicEntityGoals(
					new DynamicGeneratedEntityContext(level, this, definition, dynamicState),
					goalSelector, targetSelector, defaults, owner));
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(CONTENT_NAME, "");
		builder.define(RIG_STATES, "");
		builder.define(CREATURE_PHASE, 0);
		builder.define(CREATURE_STAMINA, 1.0F);
		builder.define(DISPLAY_STATE, "");
	}

	public void setDefinition(DynamicContentDefinition definition) {
		if (definition == null || definition.type() != DynamicContentType.ENTITY) {
			throw new IllegalArgumentException("Carrier entities require an entity definition");
		}
		if (!DynamicEntityObjects.matches(this, definition.entity())) {
			throw new IllegalArgumentException("Entity definition does not match this fixed carrier family");
		}
		entityData.set(CONTENT_NAME, definition.name());
		definitionSeed = definition.textureSeed();
		appliedDefinition = definition;
		applyDefinition(definition, true);
	}

	public String contentName() {
		return entityData.get(CONTENT_NAME);
	}

	public @Nullable Identifier contentId() {
		String name = contentName();
		return name.isEmpty() ? null : LittleChemistry.id(name);
	}

	public @Nullable DynamicContentDefinition definition() {
		DynamicContentDefinition definition = DynamicContentCatalog.find(contentName());
		return definition != null && definition.type() == DynamicContentType.ENTITY ? definition : null;
	}

	public DynamicEntityState dynamicState() {
		return dynamicState;
	}

	/** Marks a newly spawned carrier initialized and invokes the generated spawn callback exactly once. */
	public void initializeBehavior() {
		if (behaviorInitialized || !(level() instanceof ServerLevel serverLevel)) return;
		DynamicContentDefinition definition = reconcileDefinition(false);
		if (definition == null) return;
		behaviorInitialized = true;
		DynamicBehaviorRegistry.entitySpawned(definition, serverLevel, this, dynamicState);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (CONTENT_NAME.equals(accessor)) {
			appliedDefinition = null;
			reconcileDefinition(false);
			refreshDimensions();
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			updateCreatureRoll();
			return;
		}
		if (!(level() instanceof ServerLevel serverLevel)) return;
		DynamicContentDefinition definition = reconcileDefinition(false);
		if (definition == null) {
			DynamicContentManager manager = DynamicContentManager.active();
			if (!contentName().isEmpty() && manager != null && manager.belongsTo(serverLevel.getServer())) discard();
			return;
		}
		if (definition.entity().disposition() == DynamicEntityDisposition.HOSTILE
				&& serverLevel.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
			discard();
			return;
		}
		if (!behaviorInitialized) initializeBehavior();
		shapeGoals(serverLevel, definition);
		if (definition.entity().creature() != null || creatureRuntime != null) {
			creature().serverTick(serverLevel, definition);
			if (isRemoved()) return;
		}
		if (DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.ENTITY_TICK)) {
			DynamicBehaviorRegistry.entityTick(definition, serverLevel, this, dynamicState);
		}
		syncRigStates(definition);
		if (definition.screens() != null && !definition.screens().displays().isEmpty() && tickCount % 5 == 0) {
			String displayState = com.yeyito.littlechemistry.screen.ScreenServer.entityDisplayState(this, definition);
			if (!displayState.equals(entityData.get(DISPLAY_STATE))) entityData.set(DISPLAY_STATE, displayState);
		}
	}

	/** Client: a {@code state:} value this entity's displays read, or null. */
	public @Nullable String displayState(String key) {
		return com.yeyito.littlechemistry.screen.ScreenServer.decodeState(entityData.get(DISPLAY_STATE), key);
	}

	/**
	 * Behaviors drive rig animations by writing the declared state keys (numbers or booleans) into the entity state;
	 * only those keys are synchronized, and only when a value changes.
	 */
	protected void syncRigStates(DynamicContentDefinition definition) {
		java.util.List<String> names = syncedStateNames(definition);
		if (names.isEmpty()) return;
		if (syncedRigValues == null || syncedRigValues.length != names.size()) {
			syncedRigValues = new float[names.size()];
			java.util.Arrays.fill(syncedRigValues, Float.NaN);
		}
		boolean changed = false;
		for (int index = 0; index < names.size(); index++) {
			float value = (float) rigStateValue(names.get(index));
			if (Float.compare(value, syncedRigValues[index]) != 0) {
				syncedRigValues[index] = value;
				changed = true;
			}
		}
		if (!changed) return;
		StringBuilder next = new StringBuilder();
		for (float value : syncedRigValues) {
			if (!next.isEmpty()) next.append(',');
			next.append(value == (int) value ? Integer.toString((int) value) : Float.toString(value));
		}
		String encoded = next.toString();
		if (!encoded.equals(entityData.get(RIG_STATES))) entityData.set(RIG_STATES, encoded);
	}

	private double rigStateValue(String name) {
		String raw = dynamicState.getString(name, "0");
		if (raw.equalsIgnoreCase("true")) return 1;
		if (raw.equalsIgnoreCase("false")) return 0;
		try {
			double value = Double.parseDouble(raw);
			return Double.isFinite(value) ? value : 0;
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}

	/** Rig states in declaration order, then the states glow layers and a state-driven light read that the rig lacks. */
	public static java.util.List<String> syncedStateNames(DynamicContentDefinition definition) {
		DynamicEntityModel model = definition.entityModel();
		java.util.List<String> rigStates = model == null || !model.usesRig() ? java.util.List.<String>of() : model.rig().states();
		java.util.List<String> glowStates = definition.renderFx().stateNames();
		var light = definition.fx().light();
		String lightState = light == null ? null : light.state();
		if (glowStates.isEmpty() && (lightState == null || rigStates.contains(lightState))) return rigStates;
		java.util.List<String> names = new java.util.ArrayList<>(rigStates);
		for (String name : glowStates) if (!names.contains(name)) names.add(name);
		if (lightState != null && !names.contains(lightState)) names.add(lightState);
		return names;
	}

	/** Client: the synchronized value of {@code name} (a rig or glow state), 0 when unknown. */
	public double syncedState(String name) {
		DynamicContentDefinition definition = definition();
		if (definition == null) return 0;
		int index = syncedStateNames(definition).indexOf(name);
		if (index < 0) return 0;
		String encoded = entityData.get(RIG_STATES);
		if (encoded.isEmpty()) return 0;
		String[] values = encoded.split(",", -1);
		if (index >= values.length) return 0;
		try {
			return Float.parseFloat(values[index]);
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}

	/** Client: writes declared rig state values into {@code target} starting at {@code offset}, in declaration order. */
	public void copyRigStates(double[] target, int offset) {
		DynamicContentDefinition definition = definition();
		if (definition == null || definition.entityModel() == null || !definition.entityModel().usesRig()) return;
		String encoded = entityData.get(RIG_STATES);
		if (encoded.isEmpty()) return;
		String[] values = encoded.split(",", -1);
		int count = Math.min(values.length, definition.entityModel().rig().states().size());
		for (int index = 0; index < count && offset + index < target.length; index++) {
			try {
				target[offset + index] = Float.parseFloat(values[index]);
			} catch (NumberFormatException ignored) {
				target[offset + index] = 0;
			}
		}
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		DynamicContentDefinition definition = definition();
		if (definition != null && player instanceof ServerPlayer serverPlayer
				&& level() instanceof ServerLevel serverLevel) {
			InteractionResult result = DynamicBehaviorRegistry.entityInteract(
					definition, serverLevel, this, dynamicState, serverPlayer, hand, player.getItemInHand(hand));
			if (result != InteractionResult.PASS) return result;
			InteractionResult screen = com.yeyito.littlechemistry.screen.ScreenServer.interactEntity(this, serverPlayer, definition);
			if (screen != null) return screen;
		} else if (definition != null && level().isClientSide() && definition.screens() != null
				&& definition.screens().useScreen() != null && !player.isSecondaryUseActive()) {
			return InteractionResult.SUCCESS;
		}
		// A talking creature: an empty hand talks, except on a mount (right-click rides; the Talk key still talks);
		// an item in hand feeds, tames or saddles first.
		boolean emptyHand = player.getItemInHand(hand).isEmpty();
		boolean talkFirst = emptyHand && (definition == null || definition.entity() == null
				|| definition.entity().creature() == null || definition.entity().creature().mount() == null);
		if (talkFirst && com.yeyito.littlechemistry.npc.NpcInteraction.talk(player, hand, this, definition)) {
			return InteractionResult.SUCCESS;
		}
		if (definition != null && definition.entity().creature() != null) {
			InteractionResult result = CreatureInteractions.interact(this, definition.entity().creature(), player, hand);
			if (result != InteractionResult.PASS) return result;
		}
		if (!talkFirst && com.yeyito.littlechemistry.npc.NpcInteraction.talk(player, hand, this, definition)) {
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (creatureRuntime != null || creatureSpec() != null) {
			if (creature().ignores(level, source)) return false;
		}
		amount = incomingDamage(level, source, amount);
		if (!(amount > 0)) return false;
		boolean accepted = super.hurtServer(level, source, amount);
		DynamicContentDefinition definition = definition();
		if (accepted && definition != null) {
			DynamicBehaviorRegistry.entityHurt(definition, level, this, dynamicState, source, amount);
		}
		return accepted;
	}

	/** The damage after the behavior's {@code EntityDamageBehavior}; 0 or less means none is taken. */
	protected float incomingDamage(ServerLevel level, DamageSource source, float amount) {
		DynamicContentDefinition definition = definition();
		if (definition == null || isRemoved()
				|| !DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.ENTITY_DAMAGE)) {
			return amount;
		}
		return DynamicBehaviorRegistry.entityDamage(definition, level, this, dynamicState, source, amount);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean accepted = super.doHurtTarget(level, target);
		DynamicContentDefinition definition = definition();
		if (accepted && definition != null) {
			DynamicBehaviorRegistry.entityAttack(definition, level, this, dynamicState, target);
		}
		return accepted;
	}

	@Override
	public void die(DamageSource source) {
		fireDeathCallback(source);
		super.die(source);
	}

	/** Runs the generated death callback at most once. */
	protected void fireDeathCallback(DamageSource source) {
		DynamicContentDefinition definition = definition();
		if (!deathCallbackFired && definition != null && level() instanceof ServerLevel serverLevel) {
			deathCallbackFired = true;
			DynamicBehaviorRegistry.entityDeath(definition, serverLevel, this, dynamicState, source);
		}
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
		super.dropCustomDeathLoot(level, source, recentlyHit);
		DynamicContentDefinition definition = definition();
		if (definition == null) return;
		for (DynamicEntityDrop drop : definition.entity().drops()) {
			if (random.nextDouble() > drop.chance()) continue;
			ItemStack template = drop.createStack();
			if (template.isEmpty()) continue;
			int count = drop.minimum() + (drop.maximum() == drop.minimum()
					? 0 : random.nextInt(drop.maximum() - drop.minimum() + 1));
			while (count > 0) {
				int size = Math.min(count, template.getMaxStackSize());
				spawnAtLocation(level, template.copyWithCount(size));
				count -= size;
			}
		}
	}

	@Override
	protected SoundEvent getAmbientSound() {
		SoundEvent custom = com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.ENTITY_AMBIENT);
		if (custom != null) return custom;
		return sound(definition() == null ? null : definition().entity().ambientSound(), super.getAmbientSound());
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		SoundEvent custom = com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.ENTITY_HURT);
		if (custom != null) return custom;
		return sound(definition() == null ? null : definition().entity().hurtSound(), super.getHurtSound(source));
	}

	@Override
	protected SoundEvent getDeathSound() {
		SoundEvent custom = com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.ENTITY_DEATH);
		if (custom != null) return custom;
		return sound(definition() == null ? null : definition().entity().deathSound(), super.getDeathSound());
	}

	@Override
	protected void playStepSound(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
		SoundEvent custom = com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.ENTITY_STEP);
		if (custom != null) {
			playSound(custom, 0.4F, 1.0F);
			return;
		}
		super.playStepSound(pos, state);
	}

	@Override
	protected EntityDimensions getDefaultDimensions(Pose pose) {
		DynamicContentDefinition definition = definition();
		return definition == null ? super.getDefaultDimensions(pose) : EntityDimensions.scalable(
				definition.entity().width(), definition.entity().height()).withEyeHeight(definition.entity().eyeHeight())
				.scale(getAgeScale());
	}

	@Override
	public boolean fireImmune() {
		DynamicContentDefinition definition = definition();
		return definition != null ? definition.entity().fireImmune() : super.fireImmune();
	}

	@Override
	public boolean canAttack(net.minecraft.world.entity.LivingEntity target) {
		DynamicContentDefinition definition = definition();
		return definition != null && definition.entity().disposition() != DynamicEntityDisposition.PASSIVE
				&& super.canAttack(target);
	}

	// ---- Creature mechanics: pets, breeding, bosses, mounts, movement styles (see DynamicCreatureSpec) ----

	@Override
	public boolean isFood(ItemStack stack) {
		DynamicCreatureSpec creature = creatureSpec();
		return creature != null && creature.breeding() != null
				&& com.yeyito.littlechemistry.creature.DynamicItemMatcher.any(creature.breeding().items(), stack);
	}

	@Override
	protected boolean canBeABaby() {
		DynamicCreatureSpec creature = level() == null ? null : creatureSpec();
		return creature != null && creature.breeding() != null;
	}

	@Override
	protected int getBabyStartAge() {
		DynamicCreatureSpec creature = creatureSpec();
		return creature == null || creature.breeding() == null ? super.getBabyStartAge()
				: -creature.breeding().growSeconds() * 20;
	}

	@Override
	public float getAgeScale() {
		if (!isBaby()) return 1.0F;
		DynamicCreatureSpec creature = creatureSpec();
		return creature == null || creature.breeding() == null ? 0.5F : (float) creature.breeding().babyScale();
	}

	@Override
	public boolean canMate(net.minecraft.world.entity.animal.Animal partner) {
		return partner != this && partner instanceof DynamicCarrierEntity other && !contentName().isEmpty()
				&& contentName().equals(other.contentName()) && isInLove() && partner.isInLove();
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		DynamicContentDefinition definition = definition();
		if (definition == null) return null;
		DynamicCarrierEntity baby = DynamicEntityObjects.carrier(definition.entity().movement(),
				definition.entity().disposition()).create(level, EntitySpawnReason.BREEDING);
		if (baby == null) return null;
		baby.setDefinition(definition);
		if (isTame() && getOwnerReference() != null) {
			baby.setOwnerReference(getOwnerReference());
			baby.setTame(true, false);
		}
		return baby;
	}

	@Override
	public void spawnChildFromBreeding(ServerLevel level, net.minecraft.world.entity.animal.Animal partner) {
		DynamicCreatureSpec creature = creatureSpec();
		int litter = creature == null || creature.breeding() == null ? 1 : creature.breeding().litter();
		AgeableMob first = null;
		for (int index = 0; index < litter; index++) {
			AgeableMob offspring = getBreedOffspring(level, partner);
			if (offspring == null) break;
			offspring.setBaby(true);
			offspring.snapTo(getX() + (index == 0 ? 0 : random.nextDouble() - 0.5), getY(),
					getZ() + (index == 0 ? 0 : random.nextDouble() - 0.5), random.nextFloat() * 360.0F, 0.0F);
			if (first == null) first = offspring;
			level.addFreshEntityWithPassengers(offspring);
			if (offspring instanceof DynamicCarrierEntity baby) {
				baby.initializeBehavior();
				CreatureEvents.fire(level, baby, com.yeyito.littlechemistry.behavior.DynamicCreatureEvent.bred(
						this, partner instanceof DynamicCarrierEntity other ? other : null, getLoveCause()));
			}
		}
		if (first != null) finalizeSpawnChildFromBreeding(level, partner, first);
	}

	@Override
	public void finalizeSpawnChildFromBreeding(ServerLevel level, net.minecraft.world.entity.animal.Animal partner,
			@Nullable AgeableMob offspring) {
		super.finalizeSpawnChildFromBreeding(level, partner, offspring);
		DynamicCreatureSpec creature = creatureSpec();
		int cooldown = creature == null || creature.breeding() == null ? 6000 : creature.breeding().cooldownSeconds() * 20;
		setAge(cooldown);
		partner.setAge(cooldown);
	}

	@Override
	protected void ageBoundaryReached() {
		super.ageBoundaryReached();
		refreshDimensions();
		if (!isBaby() && level() instanceof ServerLevel level) {
			CreatureEvents.fire(level, this, com.yeyito.littlechemistry.behavior.DynamicCreatureEvent.of(
					com.yeyito.littlechemistry.behavior.DynamicCreatureEvent.Kind.GREW_UP));
		}
	}

	@Override
	public net.minecraft.world.entity.@Nullable SpawnGroupData finalizeSpawn(
			net.minecraft.world.level.ServerLevelAccessor level, net.minecraft.world.DifficultyInstance difficulty,
			EntitySpawnReason reason, net.minecraft.world.entity.@Nullable SpawnGroupData groupData) {
		// Only breeding inventions spawn babies in natural groups; the rest never come out as babies.
		if (!(groupData instanceof AgeableMobGroupData)) groupData = new AgeableMobGroupData(canBeABaby());
		return super.finalizeSpawn(level, difficulty, reason, groupData);
	}

	/** Plain pathfinding mobs have no grass preference (Animal would add one). */
	@Override
	public float getWalkTargetValue(net.minecraft.core.BlockPos pos, net.minecraft.world.level.LevelReader level) {
		return 0.0F;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 80;
	}

	/** The definition's experience, as for any mob (Animal would replace it with 1-3). */
	@Override
	protected int getBaseExperienceReward(ServerLevel level) {
		return isBaby() ? 0 : xpReward;
	}

	@Override
	public boolean canBeLeashed() {
		DynamicCreatureSpec creature = creatureSpec();
		return creature == null || creature.boss() == null;
	}

	@Override
	protected boolean canFlyToOwner() {
		return movementStyle().flies();
	}

	@Override
	public boolean wantsToAttack(LivingEntity target, LivingEntity owner) {
		return CreatureInteractions.petMayAttack(this, target, owner);
	}

	@Override
	public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
		if (super.isInvulnerableTo(level, source)) return true;
		return (creatureRuntime != null || creatureSpec() != null) && creature().immune(source);
	}

	@Override
	public boolean canBreatheUnderwater() {
		return movementStyle().swims() || super.canBreatheUnderwater();
	}

	@Override
	public boolean isPushedByFluid() {
		return !movementStyle().swims() && super.isPushedByFluid();
	}

	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		DynamicCreatureSpec creature = creatureSpec();
		return (creature == null || creature.boss() == null) && super.canUsePortal(ignorePassenger);
	}

	@Override
	protected boolean considersEntityAsAlly(Entity other) {
		return super.considersEntityAsAlly(other) || creatureRuntime != null && creatureRuntime.isMinionOrBoss(other);
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		if (creatureRuntime != null) creatureRuntime.stopSeenBy(player);
	}

	@Override
	public void remove(RemovalReason reason) {
		if (creatureRuntime != null) creatureRuntime.removed();
		super.remove(reason);
	}

	/** Boss phase index, synchronized for the rig's {@code boss_phase}. */
	public int creaturePhase() {
		return entityData.get(CREATURE_PHASE);
	}

	public void setCreaturePhase(int phase) {
		entityData.set(CREATURE_PHASE, phase);
	}

	/** Mount stamina 0..1, synchronized so the rider's client knows when the mount is spent. */
	public float creatureStamina() {
		return entityData.get(CREATURE_STAMINA);
	}

	public void setCreatureStamina(float value) {
		float clamped = Float.isFinite(value) ? Math.max(0.0F, Math.min(1.0F, value)) : 1.0F;
		if (clamped != entityData.get(CREATURE_STAMINA)) entityData.set(CREATURE_STAMINA, clamped);
	}

	public float creatureRoll(float partialTick) {
		return net.minecraft.util.Mth.lerp(partialTick, creatureRollO, creatureRoll);
	}

	private void updateCreatureRoll() {
		creatureRollO = creatureRoll;
		DynamicMovementStyle style = movementStyle();
		float target = 0.0F;
		if ((style == DynamicMovementStyle.GLIDE || style == DynamicMovementStyle.BIRD) && !onGround()) {
			target = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(getYRot() - yRotO) * 6.0F, -45.0F, 45.0F);
		}
		creatureRoll += (target - creatureRoll) * 0.2F;
	}

	public @Nullable DynamicMountSpec mountSpec() {
		DynamicCreatureSpec creature = creatureSpec();
		return creature == null ? null : creature.mount();
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		DynamicMountSpec mount = mountSpec();
		if (mount == null || !(getFirstPassenger() instanceof Player rider)) return super.getControllingPassenger();
		if (mount.saddle() && !isSaddled()) return null;
		if (mount.ownerOnly() && !isOwnedBy(rider)) return null;
		return rider;
	}

	@Override
	public boolean isSaddled() {
		return !getItemBySlot(net.minecraft.world.entity.EquipmentSlot.SADDLE).isEmpty();
	}

	@Override
	public boolean canUseSlot(net.minecraft.world.entity.EquipmentSlot slot) {
		if (slot == net.minecraft.world.entity.EquipmentSlot.SADDLE) {
			DynamicMountSpec mount = mountSpec();
			return mount != null && mount.saddle() && isAlive() && !isBaby();
		}
		return super.canUseSlot(slot);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		DynamicMountSpec mount = mountSpec();
		return mount == null ? super.canAddPassenger(passenger) : getPassengers().size() < mount.seats().size();
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		DynamicMountSpec mount = mountSpec();
		if (mount == null) return super.getPassengerAttachmentPoint(passenger, dimensions, scale);
		int index = Math.max(0, getPassengers().indexOf(passenger));
		DynamicVehicleSeat seat = mount.seats().get(Math.min(index, mount.seats().size() - 1));
		return new Vec3(-seat.x(), seat.y(), seat.z()).scale(getAgeScale()).yRot(-yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD);
	}

	@Override
	protected void tickRidden(Player rider, Vec3 input) {
		super.tickRidden(rider, input);
		if (mountSpec() == null) return;
		setRot(rider.getYRot(), rider.getXRot() * 0.5F);
		yRotO = yBodyRot = yHeadRot = getYRot();
	}

	@Override
	protected Vec3 getRiddenInput(Player rider, Vec3 selfInput) {
		DynamicMountSpec mount = mountSpec();
		if (mount == null) return super.getRiddenInput(rider, selfInput);
		VehicleInputs controls = mountControls(rider);
		return new Vec3(-controls.strafe() * 0.6, 0.0, controls.forward() < 0 ? controls.forward() * 0.35 : controls.forward());
	}

	@Override
	protected float getRiddenSpeed(Player rider) {
		DynamicMountSpec mount = mountSpec();
		if (mount == null) return super.getRiddenSpeed(rider);
		return (float) MountPhysics.walkAttribute(mount, mountControls(rider).down() && creatureStamina() > 0.0F);
	}

	/** The rider's keys: the local player's own on their client, the last sent ones on the server. */
	private VehicleInputs mountControls(Player rider) {
		com.yeyito.littlechemistry.behavior.VehicleInput input = level().isClientSide()
				? DynamicVehicleEntity.localInput(rider)
				: rider instanceof ServerPlayer serverRider
						? com.yeyito.littlechemistry.behavior.VehicleInput.of(serverRider.getLastClientInput(), false, false)
						: com.yeyito.littlechemistry.behavior.VehicleInput.NONE;
		return new VehicleInputs(input.forward(), input.strafe(), input.jump(), input.down());
	}

	private record VehicleInputs(float forward, float strafe, boolean jump, boolean down) {
	}

	@Override
	public void travel(Vec3 input) {
		DynamicMountSpec mount = mountSpec();
		if (mount != null && getControllingPassenger() instanceof Player rider) {
			VehicleInputs controls = mountControls(rider);
			boolean fresh = creatureStamina() > 0.0F;
			MountPhysics.Mode mode = MountPhysics.mode(mount, onGround(), isInWater(), controls.jump());
			if (mode == MountPhysics.Mode.WALK) {
				setNoGravity(movementStyle().flies() && movementStyle() != DynamicMovementStyle.BIRD);
				if (controls.jump() && onGround() && mount.jump() > 0.0 && fresh) {
					Vec3 velocity = getDeltaMovement();
					setDeltaMovement(velocity.x, MountPhysics.jumpVelocity(mount.jump()), velocity.z);
					needsSync = true;
				}
				super.travel(input);
				return;
			}
			setNoGravity(true);
			MountPhysics.Motion motion = new MountPhysics.Motion(getDeltaMovement().x, getDeltaMovement().y,
					getDeltaMovement().z);
			MountPhysics.steer(mount, mode, controls.forward(), controls.strafe(), controls.jump(), controls.down(),
					fresh, rider.getYRot(), rider.getXRot(), motion);
			setDeltaMovement(motion.vx, motion.vy, motion.vz);
			move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
			return;
		}
		if (mount != null && movementStyle().flies() == false && isNoGravity() && !movementStyle().swims()) {
			setNoGravity(false);
		}
		super.travel(input);
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float damageModifier, DamageSource damageSource) {
		DynamicMountSpec mount = mountSpec();
		if (movementStyle().flies() || mount != null && mount.fly()) return false;
		return super.causeFallDamage(fallDistance, damageModifier, damageSource);
	}

	@Override
	public void setTarget(@Nullable LivingEntity target) {
		if (target != null && !canFight()) return;
		super.setTarget(target);
	}

	@Override
	public boolean requiresCustomPersistence() {
		return true;
	}

	@Override
	public boolean removeWhenFarAway(double distanceToClosestPlayer) {
		return false;
	}

	@Override
	public Component getName() {
		DynamicContentDefinition definition = definition();
		return definition == null ? Component.literal("Unresolved Little Chemistry Entity")
				: Component.literal(definition.displayName()).withStyle(definition.rarityTier().color());
	}

	/**
	 * This entity as its own item, carrying its {@link DynamicEntityState} (and a vehicle's fuel) so that placing the
	 * item again restores it.
	 */
	public ItemStack toItem() {
		DynamicContentDefinition definition = definition();
		if (definition == null) return ItemStack.EMPTY;
		ItemStack stack = DynamicContentObjects.createStack(definition);
		CompoundTag saved = new CompoundTag();
		writeItemData(saved);
		if (!saved.isEmpty()) {
			CompoundTag tag = new CompoundTag();
			tag.put(STACK_DATA, saved);
			stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		}
		return stack;
	}

	/**
	 * Server: drops {@link #toItem()} where the entity stands and removes it without dying (no death callback, loot,
	 * or experience). Use it for "pack up", "pick up", or "take down" interactions.
	 */
	public void packUp() {
		if (isRemoved() || !(level() instanceof ServerLevel level)) return;
		ItemStack stack = toItem();
		if (!stack.isEmpty()) spawnAtLocation(level, stack);
		ejectPassengers();
		discard();
	}

	protected void writeItemData(CompoundTag saved) {
		if (!dynamicState.snapshot().isEmpty()) saved.putString("state", dynamicState.encode());
	}

	/** Restores what {@link #toItem()} kept; called before the spawn callback when the item is placed. */
	public void restoreFrom(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		CompoundTag saved = data == null ? new CompoundTag() : data.copyTag().getCompoundOrEmpty(STACK_DATA);
		readItemData(saved);
	}

	protected void readItemData(CompoundTag saved) {
		String state = saved.getStringOr("state", "");
		if (state.isEmpty()) return;
		try {
			dynamicState.decode(state);
		} catch (RuntimeException corrupt) {
			LittleChemistry.LOGGER.warn("Ignored corrupt generated-entity state on an item", corrupt);
		}
	}

	@Override
	public ItemStack getPickResult() {
		DynamicContentDefinition definition = definition();
		return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString(SAVE_CONTENT, contentName());
		output.putString(SAVE_STATE, dynamicState.encode());
		output.putBoolean(SAVE_INITIALIZED, behaviorInitialized);
		output.putLong(SAVE_DEFINITION_SEED, definitionSeed);
		if (creatureRuntime != null) creatureRuntime.save(output);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		String savedName = input.getStringOr(SAVE_CONTENT, "");
		String name = validContentName(savedName) ? savedName : "";
		entityData.set(CONTENT_NAME, name);
		try {
			dynamicState.decode(input.getStringOr(SAVE_STATE, ""));
		} catch (RuntimeException corrupt) {
			LittleChemistry.LOGGER.warn("Discarded corrupt generated-entity state for '{}'", name, corrupt);
			dynamicState.decode("");
		}
		behaviorInitialized = input.getBooleanOr(SAVE_INITIALIZED, !name.isEmpty());
		definitionSeed = input.getLongOr(SAVE_DEFINITION_SEED, 0L);
		appliedDefinition = null;
		reconcileDefinition(false);
		// AgeableMob read the age before the definition (and so breeding) was known.
		if (canBeABaby()) {
			setAge(input.getIntOr("Age", 0));
			forcedAge = input.getIntOr("ForcedAge", 0);
		}
		if (CreatureRuntime.hasSaved(input)) creature().load(input);
		refreshDimensions();
	}

	private boolean isHostile() {
		DynamicContentDefinition definition = definition();
		return definition != null && definition.entity().disposition() == DynamicEntityDisposition.HOSTILE;
	}

	private boolean canRetaliate() {
		DynamicContentDefinition definition = definition();
		return definition != null && definition.entity().disposition() != DynamicEntityDisposition.PASSIVE;
	}

	private boolean canFight() {
		return canRetaliate();
	}

	private @Nullable DynamicContentDefinition reconcileDefinition(boolean restoreHealth) {
		DynamicContentDefinition definition = definition();
		if (definition == null) return null;
		if (!level().isClientSide() && definitionSeed != 0L && definitionSeed != definition.textureSeed()) {
			LittleChemistry.LOGGER.warn("Discarding stale generated entity '{}' after its definition name was reused",
					definition.name());
			discard();
			return null;
		}
		if (!DynamicEntityObjects.matches(this, definition.entity())) {
			if (!level().isClientSide()) {
				LittleChemistry.LOGGER.error("Discarding generated entity '{}' bound to an incompatible carrier type",
						definition.name());
				discard();
			}
			return null;
		}
		if (appliedDefinition != definition) {
			applyDefinition(definition, restoreHealth);
			appliedDefinition = definition;
			if (definition.entity().disposition() == DynamicEntityDisposition.PASSIVE) super.setTarget(null);
		}
		return definition;
	}

	private void applyDefinition(DynamicContentDefinition definition, boolean restoreHealth) {
		DynamicEntityProperties properties = definition.entity();
		setAttribute(Attributes.MAX_HEALTH, properties.maxHealth());
		setAttribute(Attributes.MOVEMENT_SPEED, properties.movementSpeed());
		setAttribute(Attributes.FLYING_SPEED, properties.movementSpeed());
		setAttribute(Attributes.ATTACK_DAMAGE, properties.attackDamage());
		setAttribute(Attributes.ARMOR, properties.armor());
		setAttribute(Attributes.KNOCKBACK_RESISTANCE, properties.knockbackResistance());
		setAttribute(Attributes.FOLLOW_RANGE, properties.followRange());
		xpReward = properties.experienceReward();
		if (restoreHealth) setHealth(getMaxHealth());
		refreshDimensions();
	}

	private void setAttribute(Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
		AttributeInstance instance = getAttribute(attribute);
		if (instance != null) instance.setBaseValue(value);
	}

	private static SoundEvent sound(@Nullable Identifier id, @Nullable SoundEvent fallback) {
		if (id == null) return fallback;
		return BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(fallback);
	}

	private static boolean validContentName(String name) {
		return name != null && name.matches("[a-z0-9_]{1,64}");
	}
}
