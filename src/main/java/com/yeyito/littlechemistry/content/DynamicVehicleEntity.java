package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicVehicleContext;
import com.yeyito.littlechemistry.behavior.VehicleInput;
import com.yeyito.littlechemistry.network.VehicleImpulsePayload;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import com.yeyito.littlechemistry.vehicle.VehiclePhysics;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Ridden carrier for generated vehicles. Handling comes from the definition's {@link DynamicVehicleSpec}: the pilot's
 * client simulates it (as vanilla does for boats and horses), so driving never rubber-bands, and other players see the
 * server's interpolated copy. It has no AI, no ambient sound, no knockback, never despawns, and breaks like a boat,
 * dropping its own item with its fuel and state kept on it.
 */
public final class DynamicVehicleEntity extends DynamicCarrierEntity {
	/** Below the build top the server rejects vehicles moving more than 10 blocks sideways per tick. */
	static final double HORIZONTAL_LIMIT = 7.0;
	/** Boat-style punch wear: four quick punches break it, and wear heals one point per tick. */
	private static final double BREAK_WEAR = 40.0;
	public static final String STACK_DATA = "LittleChemistryVehicle";
	private static final String SAVE_ENERGY = "LittleChemistryVehicleEnergy";
	private static final String SAVE_POWER = "LittleChemistryVehiclePower";
	private static final String SAVE_HUD = "LittleChemistryVehicleHud";
	private static final int MAX_HUD = 64;
	private static final EntityDataAccessor<Float> ENERGY = SynchedEntityData.defineId(
			DynamicVehicleEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> POWER = SynchedEntityData.defineId(
			DynamicVehicleEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<String> HUD = SynchedEntityData.defineId(
			DynamicVehicleEntity.class, EntityDataSerializers.STRING);

	/** The local pilot's keys; installed by the client entrypoint so this class never touches client classes. */
	public interface LocalControls {
		VehicleInput input(Player pilot);
	}

	private static volatile LocalControls localControls;

	private float throttle;
	private boolean action1;
	private boolean action2;
	/** A press and its release can land in one server tick; the press still counts for that tick. */
	private boolean tapped1;
	private boolean tapped2;
	private VehicleInput input = VehicleInput.NONE;
	private VehicleInput previousInput = VehicleInput.NONE;
	private Vec3 observedVelocity = Vec3.ZERO;
	/** The pilot's moves can land two to a server tick, so speed is read over a few ticks. */
	private final Vec3[] recentPositions = new Vec3[4];
	private int recentCount;
	private double wear;
	private float roll;
	private float rollO;

	public DynamicVehicleEntity(EntityType<? extends DynamicVehicleEntity> type, Level level) {
		super(type, level);
	}

	public static void setLocalControls(LocalControls controls) {
		localControls = controls;
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ENERGY, 0.0F);
		builder.define(POWER, 1.0F);
		builder.define(HUD, "");
	}

	public @Nullable DynamicVehicleSpec spec() {
		DynamicContentDefinition definition = definition();
		return definition == null ? null : definition.entity().vehicle();
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return spec() != null && getFirstPassenger() instanceof Player pilot ? pilot : null;
	}

	public @Nullable ServerPlayer pilot() {
		return getControllingPassenger() instanceof ServerPlayer pilot ? pilot : null;
	}

	public VehicleInput input() {
		return input;
	}

	public VehicleInput previousInput() {
		return previousInput;
	}

	public float throttle() {
		return throttle;
	}

	public Vec3 observedVelocity() {
		return observedVelocity;
	}

	/**
	 * Remote clients smooth the pilot's moves over three ticks like boats: they reach the server unevenly (two in one
	 * tick, none the next), and the living-entity default of one step per update shows that as stutter.
	 */
	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return level().isClientSide() ? LinearInterpolationHandler.create(this, 3) : super.createInterpolationHandler();
	}

	/** New vehicles start full; a placed item's saved tank overrides this in {@link #restoreFrom}. */
	@Override
	public void setDefinition(DynamicContentDefinition definition) {
		super.setDefinition(definition);
		setEnergy(energyCapacity());
	}

	/** Called for the pilot's {@code VehicleControlPayload}. */
	public void acceptControls(float throttle, boolean action1, boolean action2) {
		this.throttle = Float.isFinite(throttle) ? Mth.clamp(throttle, 0.0F, 1.0F) : 0.0F;
		this.action1 = action1;
		this.action2 = action2;
		tapped1 |= action1;
		tapped2 |= action2;
	}

	public double energy() {
		return entityData.get(ENERGY);
	}

	public double energyCapacity() {
		DynamicVehicleSpec spec = spec();
		return spec == null || spec.fuel() == null ? 0.0 : spec.fuel().capacity();
	}

	public void setEnergy(double value) {
		double clamped = Double.isFinite(value) ? Mth.clamp(value, 0.0, energyCapacity()) : 0.0;
		entityData.set(ENERGY, (float) clamped);
	}

	public float power() {
		return entityData.get(POWER);
	}

	public void setPower(float value) {
		entityData.set(POWER, Float.isFinite(value) ? Mth.clamp(value, 0.0F, 8.0F) : 0.0F);
	}

	/** Power the handling actually gets: none once a fuelled vehicle runs dry. */
	public double effectivePower() {
		return energyCapacity() > 0.0 && energy() <= 0.0 ? 0.0 : power();
	}

	public String hud() {
		return entityData.get(HUD);
	}

	public void setHud(@Nullable String text) {
		String value = text == null ? "" : text.replaceAll("[\\p{Cntrl}]", " ").strip();
		entityData.set(HUD, value.length() > MAX_HUD ? value.substring(0, MAX_HUD) : value);
	}

	/** Visual bank angle in degrees, positive leaning right; computed on each client from the turn rate. */
	public float roll(float partialTick) {
		return Mth.lerp(partialTick, rollO, roll);
	}

	/** Adds velocity in blocks per tick; a piloted vehicle's movement lives on its pilot's client, so it goes there. */
	public void pushVehicle(Vec3 velocity) {
		if (!Double.isFinite(velocity.lengthSqr())) return;
		ServerPlayer pilot = pilot();
		if (pilot != null) {
			ServerPlayNetworking.send(pilot, new VehicleImpulsePayload(getId(), velocity.x, velocity.y, velocity.z));
		} else {
			setDeltaMovement(getDeltaMovement().add(velocity));
			needsSync = true;
		}
	}

	/** Applies an impulse the server sent to this client's pilot. */
	public void receiveImpulse(Vec3 velocity) {
		setDeltaMovement(getDeltaMovement().add(velocity));
	}

	@Override
	public void tick() {
		super.tick();
		if (isRemoved()) return;
		DynamicVehicleSpec spec = spec();
		if (spec == null) return;
		if (level().isClientSide()) {
			updateRoll(spec);
			return;
		}
		if (!(level() instanceof ServerLevel level)) return;
		Vec3 position = position();
		int slot = recentCount % recentPositions.length;
		Vec3 oldest = recentCount >= recentPositions.length ? recentPositions[slot] : recentPositions[0];
		int span = Math.min(recentCount, recentPositions.length);
		recentPositions[slot] = position;
		recentCount++;
		observedVelocity = span == 0 ? Vec3.ZERO : position.subtract(oldest).scale(1.0 / span);
		if (wear > 0.0) wear = Math.max(0.0, wear - 1.0);

		ServerPlayer pilot = pilot();
		previousInput = input;
		if (pilot == null) {
			throttle = 0.0F;
			action1 = false;
			action2 = false;
			input = VehicleInput.NONE;
		} else {
			input = VehicleInput.of(pilot.getLastClientInput(), action1 || tapped1, action2 || tapped2);
		}
		tapped1 = false;
		tapped2 = false;
		double demand = pilot == null ? 0.0
				: VehiclePhysics.demand(spec, input, throttle, !onGround() && !isInWater());
		if (spec.fuel() != null && demand > 0.0 && energy() > 0.0) {
			setEnergy(energy() - spec.fuel().burnPerSecond() / VehiclePhysics.TICKS_PER_SECOND * demand * power());
		}
		if (demand > 0.05 && effectivePower() > 0.0 && tickCount % 16 == 0
				&& com.yeyito.littlechemistry.sound.DynamicSoundEvents.role(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.VEHICLE_ENGINE) == null) {
			SoundEvent engine = BuiltInRegistries.SOUND_EVENT.getOptional(definition().entity().ambientSound())
					.orElse(null);
			if (engine != null) {
				float pace = (float) Math.min(1.0, observedVelocity.length() * 20.0 / spec.topSpeed());
				playSound(engine, 0.4F + 0.4F * (float) demand, 0.8F + 0.5F * pace);
			}
		}
		DynamicContentDefinition definition = definition();
		if (definition != null && DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.VEHICLE_TICK)) {
			DynamicBehaviorRegistry.vehicleTick(definition, new DynamicVehicleContext(level, this, definition));
			syncRigStates(definition);
		}
	}

	/** Runs on whichever side owns the movement: the pilot's client, or the server when nobody drives. */
	@Override
	public void travel(Vec3 ignored) {
		DynamicVehicleSpec spec = spec();
		if (spec == null) {
			super.travel(ignored);
			return;
		}
		Player pilot = getControllingPassenger() instanceof Player player ? player : null;
		VehicleInput controls = VehicleInput.NONE;
		if (pilot != null) {
			LocalControls local = localControls;
			controls = !level().isClientSide() ? input : local == null ? VehicleInput.NONE : local.input(pilot);
		}
		VehiclePhysics.Motion motion = new VehiclePhysics.Motion();
		Vec3 velocity = getDeltaMovement();
		motion.vx = velocity.x;
		motion.vy = velocity.y;
		motion.vz = velocity.z;
		motion.yaw = getYRot();
		motion.pitch = getXRot();
		motion.throttle = throttle;
		VehiclePhysics.step(spec, controls, effectivePower(), environment(), motion,
				pilot == null ? getYRot() : pilot.getYRot(), pilot == null ? getXRot() : pilot.getXRot(), pilot != null);
		throttle = motion.throttle;
		setYRot(motion.yaw);
		setXRot(Mth.clamp(motion.pitch, -90.0F, 90.0F));
		yBodyRot = motion.yaw;
		yHeadRot = motion.yaw;
		setDeltaMovement(motion.vx, motion.vy, motion.vz);
		move(MoverType.SELF, getDeltaMovement());
	}

	private VehiclePhysics.Environment environment() {
		double y = getY();
		double limit = y > SpaceAltitude.ATMOSPHERE_START_Y ? VehiclePhysics.MAX_STEP : HORIZONTAL_LIMIT;
		return new VehiclePhysics.Environment(onGround(), Math.max(0.0, getFluidHeight(FluidTags.WATER)),
				getBbHeight(), SpaceAltitude.airDensity(y), limit);
	}

	private void updateRoll(DynamicVehicleSpec spec) {
		rollO = roll;
		float yawRate = getYRot() - yRotO;
		float target = switch (spec.mode()) {
			case PLANE -> onGround() ? 0.0F : Mth.clamp(yawRate * 8.0F, -50.0F, 50.0F);
			case HOVER -> Mth.clamp(yawRate * 2.0F, -15.0F, 15.0F);
			case BOAT, SUBMARINE -> Mth.clamp(yawRate * 1.5F, -8.0F, 8.0F);
			case GROUND -> 0.0F;
		};
		roll += (target - roll) * 0.25F;
	}

	@Override
	protected void tickHeadTurn(float yBodyRotT) {
		if (spec() == null) {
			super.tickHeadTurn(yBodyRotT);
			return;
		}
		yBodyRot = getYRot();
		yHeadRot = getYRot();
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		InteractionResult generated = super.mobInteract(player, hand);
		DynamicVehicleSpec spec = spec();
		if (generated != InteractionResult.PASS || spec == null) return generated;
		ItemStack held = player.getItemInHand(hand);
		Double fuel = fuelValue(spec, held);
		if (fuel != null) {
			if (energy() >= energyCapacity() - 1.0E-6) return InteractionResult.PASS;
			if (level().isClientSide()) return InteractionResult.SUCCESS;
			setEnergy(energy() + fuel);
			if (!player.getAbilities().instabuild) held.shrink(1);
			playSound(SoundEvents.BUCKET_EMPTY, 0.8F, 1.2F);
			return InteractionResult.SUCCESS;
		}
		if (player.isSecondaryUseActive() || getPassengers().size() >= spec.seats().size()) {
			return InteractionResult.PASS;
		}
		if (level().isClientSide()) return InteractionResult.SUCCESS;
		return player.startRiding(this) ? InteractionResult.SUCCESS : InteractionResult.PASS;
	}

	private static @Nullable Double fuelValue(DynamicVehicleSpec spec, ItemStack stack) {
		if (spec.fuel() == null || stack.isEmpty()) return null;
		return spec.fuel().items().get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		DynamicVehicleSpec spec = spec();
		return spec == null ? super.canAddPassenger(passenger) : getPassengers().size() < spec.seats().size();
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		DynamicVehicleSpec spec = spec();
		if (spec == null) return super.getPassengerAttachmentPoint(passenger, dimensions, scale);
		int index = Math.max(0, getPassengers().indexOf(passenger));
		DynamicVehicleSeat seat = spec.seats().get(Math.min(index, spec.seats().size() - 1));
		// Vehicle frame (+x right, +y up, +z forward) into the world: Minecraft's local +x is left.
		return new Vec3(-seat.x(), seat.y(), seat.z())
				.xRot(-getXRot() * Mth.DEG_TO_RAD)
				.yRot(-getYRot() * Mth.DEG_TO_RAD);
	}

	@Override
	protected void positionRider(Entity passenger, MoveFunction moveFunction) {
		super.positionRider(passenger, moveFunction);
		DynamicVehicleSpec spec = spec();
		if (spec == null) return;
		passenger.resetFallDistance();
		// Riders turn with the hull, except an aircraft pilot, whose view is what steers it.
		boolean steersByView = spec.mode().flies() && passenger == getControllingPassenger();
		float turned = getYRot() - yRotO;
		if (!steersByView && turned != 0.0F && Math.abs(turned) < 90.0F) {
			passenger.setYRot(passenger.getYRot() + turned);
			passenger.setYHeadRot(passenger.getYHeadRot() + turned);
		}
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		if (spec() == null) return super.getDismountLocationForPassenger(passenger);
		for (float side : new float[] {90.0F, -90.0F, 180.0F, 0.0F}) {
			Vec3 direction = getCollisionHorizontalEscapeVector(getBbWidth(), passenger.getBbWidth(),
					getYRot() + side);
			Vec3 location = dismountLocation(direction, passenger);
			if (location != null) return location;
		}
		return super.getDismountLocationForPassenger(passenger);
	}

	private @Nullable Vec3 dismountLocation(Vec3 direction, LivingEntity passenger) {
		double x = getX() + direction.x;
		double z = getZ() + direction.z;
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		double limit = getBoundingBox().maxY + 0.75;
		for (Pose pose : passenger.getDismountPoses()) {
			position.set(x, getBoundingBox().minY - 1.0, z);
			do {
				double floor = level().getBlockFloorHeight(position);
				if (position.getY() + floor > limit) break;
				if (DismountHelper.isBlockFloorValid(floor)) {
					AABB box = passenger.getLocalBoundsForPose(pose);
					Vec3 location = new Vec3(x, position.getY() + floor, z);
					if (DismountHelper.canDismountTo(level(), passenger, box.move(location))) {
						passenger.setPose(pose);
						return location;
					}
				}
				position.move(net.minecraft.core.Direction.UP);
			} while (position.getY() < limit);
		}
		return null;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (spec() == null) return super.hurtServer(level, source, amount);
		if (isRemoved() || isInvulnerableTo(level, source)) return false;
		if (source.getEntity() instanceof Player player && source.getDirectEntity() == player) {
			if (hasPassenger(player)) return false;
			DynamicContentDefinition definition = definition();
			if (definition != null) {
				DynamicBehaviorRegistry.entityHurt(definition, level, this, dynamicState(), source, amount);
			}
			if (player.getAbilities().instabuild) {
				destroy(level, source, false);
				return true;
			}
			wear += Math.max(10.0, amount * 10.0);
			level.broadcastDamageEvent(this, source);
			playHurtSound(source);
			if (wear > BREAK_WEAR) destroy(level, source, true);
			return true;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
		if (spec() != null && (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN)
				|| source.is(DamageTypes.CRAMMING) || source.is(DamageTypeTags.IS_FALL)
				|| source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.FREEZE))) {
			return true;
		}
		return super.isInvulnerableTo(level, source);
	}

	@Override
	public void die(DamageSource source) {
		if (spec() == null || !(level() instanceof ServerLevel level)) {
			super.die(source);
			return;
		}
		boolean creative = source.getEntity() instanceof Player player && player.getAbilities().instabuild;
		destroy(level, source, !creative);
	}

	private void destroy(ServerLevel level, DamageSource source, boolean drop) {
		if (isRemoved()) return;
		fireDeathCallback(source);
		if (drop && level.getGameRules().get(GameRules.ENTITY_DROPS)) spawnAtLocation(level, droppedStack());
		SoundEvent breakSound = getDeathSound();
		if (breakSound != null) playSound(breakSound, 1.0F, 1.0F);
		ejectPassengers();
		discard();
	}

	/** Its own item, carrying the remaining fuel and saved state so placing it again restores both. */
	private ItemStack droppedStack() {
		DynamicContentDefinition definition = definition();
		if (definition == null) return ItemStack.EMPTY;
		ItemStack stack = DynamicContentObjects.createStack(definition);
		CompoundTag saved = new CompoundTag();
		if (energyCapacity() > 0.0) saved.putDouble("energy", energy());
		if (!dynamicState().snapshot().isEmpty()) saved.putString("state", dynamicState().encode());
		if (!saved.isEmpty()) {
			CompoundTag tag = new CompoundTag();
			tag.put(STACK_DATA, saved);
			stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		}
		return stack;
	}

	/** Restores what {@link #droppedStack()} kept; a fresh vehicle starts with a full tank. */
	public void restoreFrom(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		CompoundTag saved = data == null ? null : data.copyTag().getCompoundOrEmpty(STACK_DATA);
		if (saved == null || saved.isEmpty()) {
			setEnergy(energyCapacity());
			return;
		}
		setEnergy(saved.getDoubleOr("energy", energyCapacity()));
		String state = saved.getStringOr("state", "");
		if (!state.isEmpty()) {
			try {
				dynamicState().decode(state);
			} catch (RuntimeException corrupt) {
				LittleChemistry.LOGGER.warn("Ignored corrupt vehicle state on an item", corrupt);
			}
		}
	}

	/** Fuel and state lines for the vehicle item's tooltip, or empty. */
	public static List<String> describeStack(ItemStack stack, DynamicVehicleSpec spec) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (spec.fuel() == null) return List.of();
		CompoundTag saved = data == null ? new CompoundTag() : data.copyTag().getCompoundOrEmpty(STACK_DATA);
		double energy = saved.getDoubleOr("energy", spec.fuel().capacity());
		return List.of("Fuel " + Math.round(100.0 * energy / spec.fuel().capacity()) + "%");
	}

	@Override
	public void knockback(double power, double xd, double zd, DamageSource source, float damage,
			boolean comesFromEffect) {
		if (spec() == null) super.knockback(power, xd, zd, source, damage, comesFromEffect);
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float damageModifier, DamageSource damageSource) {
		return spec() == null && super.causeFallDamage(fallDistance, damageModifier, damageSource);
	}

	@Override
	public boolean canBreatheUnderwater() {
		return spec() != null || super.canBreatheUnderwater();
	}

	@Override
	public boolean canFreeze() {
		return spec() == null && super.canFreeze();
	}

	@Override
	public float maxUpStep() {
		DynamicVehicleSpec spec = spec();
		return spec == null ? super.maxUpStep() : spec.stepHeight();
	}

	@Override
	public boolean isFlyingVehicle() {
		DynamicVehicleSpec spec = spec();
		return spec != null && spec.mode().flies();
	}

	@Override
	public boolean isPushable() {
		return spec() == null && super.isPushable();
	}

	/** Solid like a boat: players can stand on it and other vehicles bump into it. */
	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return spec() != null ? isAlive() : super.canBeCollidedWith(other);
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState blockState) {
		if (spec() == null) super.playStepSound(pos, blockState);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return spec() == null ? super.getAmbientSound() : null;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat(SAVE_ENERGY, entityData.get(ENERGY));
		output.putFloat(SAVE_POWER, power());
		output.putString(SAVE_HUD, hud());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		entityData.set(ENERGY, Math.max(0.0F, input.getFloatOr(SAVE_ENERGY, 0.0F)));
		setPower(input.getFloatOr(SAVE_POWER, 1.0F));
		setHud(input.getStringOr(SAVE_HUD, ""));
	}
}
