package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicCreatureEvent;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntitySpawner;
import com.yeyito.littlechemistry.sound.DynamicSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-side state of one carrier's creature mechanics: its boss bar, phase, arena and minions, its pet command and
 * guard post, and its mount stamina. Costs nothing for carriers without a {@link DynamicCreatureSpec}; bosses do a
 * player range check every 10 ticks.
 */
public final class CreatureRuntime {
	public enum PetMode { FOLLOW, SIT, GUARD }

	private static final String SAVE = "LittleChemistryCreature";
	public static final String MINION_TAG = "little_chemistry.minion.";
	private static final String NATURAL_TAG = "little_chemistry.natural";

	private final DynamicCarrierEntity entity;
	private @Nullable ServerBossEvent bar;
	private int phase = -1;
	private int shieldTicks;
	private @Nullable BlockPos home;
	private PetMode mode = PetMode.FOLLOW;
	private @Nullable BlockPos guardPost;
	private double stamina = -1.0;
	private boolean exhausted;

	public CreatureRuntime(DynamicCarrierEntity entity) {
		this.entity = entity;
	}

	public PetMode petMode() {
		return mode;
	}

	public @Nullable BlockPos guardPost() {
		return guardPost;
	}

	public void setPetMode(PetMode value) {
		mode = value;
		entity.setOrderedToSit(value == PetMode.SIT);
		entity.setInSittingPose(value == PetMode.SIT && entity.onGround());
		guardPost = value == PetMode.GUARD ? entity.blockPosition() : null;
		entity.getNavigation().stop();
		entity.setTarget(null);
	}

	public int phase() {
		return Math.max(0, phase);
	}

	public void serverTick(ServerLevel level, DynamicContentDefinition definition) {
		DynamicCreatureSpec spec = definition.entity().creature();
		// A boss removed earlier this tick (death animation over, /kill) must not raise its bar again.
		if (spec == null || spec.boss() == null || entity.isRemoved()) removeBar();
		if (entity.isRemoved()) return;
		if (spec == null) return;
		if (spec.boss() != null) bossTick(level, definition, spec.boss());
		if (spec.mount() != null) mountTick(spec.mount());
		if (entity.isTame()) petTick();
		if (entity.getControllingPassenger() instanceof Player) {
			entity.getNavigation().stop();
			if (entity.getTarget() != null) entity.setTarget(null);
		}
	}

	// ---- bosses ----

	private void bossTick(ServerLevel level, DynamicContentDefinition definition, DynamicBossSpec boss) {
		if (home == null) home = entity.blockPosition();
		if (boss.arenaRadius() > 0.0 && entity.getHomeRadius() != (int) boss.arenaRadius()) {
			entity.setHomeTo(home, (int) boss.arenaRadius());
		}
		if (bar == null) {
			bar = new ServerBossEvent(entity.getUUID(), entity.getDisplayName(), DynamicBossSpec.color(boss.color()),
					DynamicBossSpec.overlay(boss.overlay()));
			bar.setDarkenScreen(boss.darkenSky());
			bar.setCreateWorldFog(boss.fog());
			if (phase >= 0) applyPhaseLook(boss, phase);
		}
		bar.setProgress(entity.getMaxHealth() <= 0 ? 0 : entity.getHealth() / entity.getMaxHealth());
		if (entity.tickCount % 20 == 0) bar.setName(entity.getDisplayName());
		if (shieldTicks > 0) shieldTicks--;
		boolean watched = !bar.getPlayers().isEmpty();
		if (entity.tickCount % 10 == 0) {
			double range = boss.barRange();
			List<ServerPlayer> inRange = new ArrayList<>();
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(entity) <= range * range) {
					inRange.add(player);
				}
			}
			for (ServerPlayer player : List.copyOf(bar.getPlayers())) {
				if (!inRange.contains(player)) bar.removePlayer(player);
			}
			for (ServerPlayer player : inRange) bar.addPlayer(player);
			watched = !inRange.isEmpty();
		}
		if (entity.isDeadOrDying()) return;
		int next = boss.phases().isEmpty() ? 0 : boss.phaseFor(entity.getHealth() / entity.getMaxHealth());
		if (watched && (phase < 0 || next > phase)) {
			for (int index = Math.max(0, phase + 1); index <= next; index++) enterPhase(level, boss, index);
		}
		DynamicBossPhase current = boss.phase(phase);
		if (watched && current != null && current.minions() != null && current.minions().everySeconds() > 0
				&& entity.tickCount % (current.minions().everySeconds() * 20) == 0) {
			if (minionsAlive(level) < current.minions().maxAlive()) summon(level, current.minions(), 1);
		}
		if (boss.arenaRadius() > 0.0) keepInArena(boss.arenaRadius());
		if (watched && entity.tickCount % 20 == 0) {
			String music = current != null && current.music() != null ? current.music() : boss.music();
			bar.setPlayBossMusic(DynamicBossSpec.VANILLA_MUSIC.equals(music));
			if (music != null && !DynamicBossSpec.VANILLA_MUSIC.equals(music)) {
				DynamicSounds.loop(entity, definition, music, (float) Math.min(4.0, boss.barRange() / 16.0), 1.0F);
			}
		}
	}

	private void enterPhase(ServerLevel level, DynamicBossSpec boss, int index) {
		phase = index;
		entity.setCreaturePhase(index);
		DynamicBossPhase entered = boss.phase(index);
		if (entered == null) return;
		applyPhaseLook(boss, index);
		applyPhaseStats(entered);
		shieldTicks = entered.shieldSeconds() * 20;
		if (entered.minions() != null && entered.minions().count() > 0) {
			int room = entered.minions().maxAlive() - minionsAlive(level);
			summon(level, entered.minions(), Math.min(room, entered.minions().count()));
		}
		CreatureEvents.fire(level, entity, new DynamicCreatureEvent(DynamicCreatureEvent.Kind.BOSS_PHASE, null, null,
				index, entered.name()));
	}

	private void applyPhaseLook(DynamicBossSpec boss, int index) {
		DynamicBossPhase current = boss.phase(index);
		if (bar != null) {
			bar.setColor(DynamicBossSpec.color(current != null && current.color() != null ? current.color() : boss.color()));
		}
	}

	private static final Identifier SPEED_MODIFIER = LittleChemistry.id("boss_phase_speed");
	private static final Identifier DAMAGE_MODIFIER = LittleChemistry.id("boss_phase_damage");

	private void applyPhaseStats(DynamicBossPhase current) {
		setMultiplier(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, SPEED_MODIFIER,
				current.speedMultiplier());
		setMultiplier(net.minecraft.world.entity.ai.attributes.Attributes.FLYING_SPEED, SPEED_MODIFIER,
				current.speedMultiplier());
		setMultiplier(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, DAMAGE_MODIFIER,
				current.damageMultiplier());
	}

	private void setMultiplier(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
			Identifier id, double multiplier) {
		var instance = entity.getAttribute(attribute);
		if (instance == null) return;
		instance.removeModifier(id);
		if (multiplier != 1.0) {
			instance.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(id,
					multiplier - 1.0, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	private void keepInArena(double radius) {
		if (home == null) return;
		Vec3 center = Vec3.atBottomCenterOf(home);
		LivingEntity target = entity.getTarget();
		if (target != null && target.position().distanceToSqr(center) > (radius + 8.0) * (radius + 8.0)) {
			entity.setTarget(null);
		}
		double distance = entity.position().distanceTo(center);
		if (distance > radius * 1.5 + 8.0) {
			entity.teleportTo(center.x, center.y, center.z);
			entity.getNavigation().stop();
		} else if (distance > radius && entity.getTarget() == null && entity.tickCount % 20 == 0) {
			entity.getNavigation().moveTo(center.x, center.y, center.z, 1.0);
		}
	}

	private int minionsAlive(ServerLevel level) {
		String tag = MINION_TAG + entity.getStringUUID();
		return level.getEntities(entity, entity.getBoundingBox().inflate(64.0),
				candidate -> candidate.isAlive() && candidate.entityTags().contains(tag)).size();
	}

	private void summon(ServerLevel level, DynamicMinions minions, int count) {
		for (int index = 0; index < count; index++) {
			Entity minion = createMinion(level, minions.entity());
			if (minion == null) return;
			minion.addTag(MINION_TAG + entity.getStringUUID());
			if (minion instanceof Mob mob && entity.getTarget() != null) mob.setTarget(entity.getTarget());
			CreatureEvents.fire(level, entity, new DynamicCreatureEvent(DynamicCreatureEvent.Kind.MINION_SUMMONED,
					null, minion, phase(), ""));
		}
	}

	private @Nullable Entity createMinion(ServerLevel level, Identifier id) {
		for (int attempt = 0; attempt < 8; attempt++) {
			double angle = entity.getRandom().nextDouble() * Math.PI * 2.0;
			double reach = entity.getBbWidth() * 0.5 + 1.5 + entity.getRandom().nextDouble() * 2.0;
			Vec3 at = new Vec3(entity.getX() + Math.cos(angle) * reach, entity.getY(),
					entity.getZ() + Math.sin(angle) * reach);
			if (LittleChemistry.MOD_ID.equals(id.getNamespace())) {
				DynamicContentDefinition definition = DynamicContentCatalog.find(id.getPath());
				if (definition == null || definition.type() != DynamicContentType.ENTITY) return null;
				if (definition.entity().creature() != null && definition.entity().creature().boss() != null) return null;
				Entity spawned = DynamicEntitySpawner.spawn(level, definition, at, entity.getRandom().nextFloat() * 360F,
						entity, EntitySpawnReason.MOB_SUMMONED);
				if (spawned != null) return spawned;
				continue;
			}
			var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			if (type == null) return null;
			Entity created = type.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (created == null) return null;
			created.snapTo(at.x, at.y, at.z, entity.getRandom().nextFloat() * 360.0F, 0.0F);
			if (!level.noCollision(created)) {
				created.discard();
				continue;
			}
			if (created instanceof Mob mob) {
				mob.finalizeSpawn(level, level.getCurrentDifficultyAt(created.blockPosition()),
						EntitySpawnReason.MOB_SUMMONED, null);
			}
			if (level.addFreshEntity(created)) return created;
		}
		return null;
	}

	/** Allies: this boss's minions, or the boss of a minion. */
	public boolean isMinionOrBoss(Entity other) {
		return other.entityTags().contains(MINION_TAG + entity.getStringUUID())
				|| entity.entityTags().contains(MINION_TAG + other.getStringUUID());
	}

	public void stopSeenBy(ServerPlayer player) {
		if (bar != null) bar.removePlayer(player);
	}

	public void removed() {
		removeBar();
	}

	private void removeBar() {
		if (bar == null) return;
		bar.removeAllPlayers();
		bar = null;
	}

	// ---- damage rules ----

	/** Declared immunities, boss immunities (suffocation, cramming, drowning), and a phase shield. */
	public boolean immune(DamageSource source) {
		DynamicCreatureSpec spec = entity.creatureSpec();
		if (spec == null) return false;
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		if (spec.boss() != null) {
			if (shieldTicks > 0 || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)
					|| source.is(DamageTypes.DROWN)) return true;
		}
		for (String key : spec.immuneTo()) {
			boolean tag = key.startsWith("#");
			Identifier id = Identifier.tryParse(tag ? key.substring(1) : key);
			if (id == null) continue;
			if (tag ? source.is(TagKey.create(Registries.DAMAGE_TYPE, id))
					: source.is(ResourceKey.create(Registries.DAMAGE_TYPE, id))) return true;
		}
		return false;
	}

	/** Hits the creature shrugs off without reacting: its owner's (unless sneaking) and its own minions'. */
	public boolean ignores(ServerLevel level, DamageSource source) {
		Entity attacker = source.getEntity();
		if (attacker == null) return false;
		if (entity.isTame() && attacker instanceof LivingEntity living && entity.isOwnedBy(living)
				&& !attacker.isShiftKeyDown()) return true;
		return isMinionOrBoss(attacker);
	}

	// ---- pets ----

	private void petTick() {
		if (entity.entityTags().contains(NATURAL_TAG)) {
			entity.removeTag(NATURAL_TAG);
			entity.setPersistenceRequired();
		}
		if (mode == PetMode.GUARD && guardPost != null && entity.getTarget() == null && entity.tickCount % 20 == 0
				&& !entity.isPassenger() && entity.distanceToSqr(Vec3.atBottomCenterOf(guardPost)) > 36.0) {
			entity.getNavigation().moveTo(guardPost.getX() + 0.5, guardPost.getY(), guardPost.getZ() + 0.5, 1.0);
		}
	}

	// ---- mounts ----

	private void mountTick(DynamicMountSpec mount) {
		if (mount.stamina() <= 0.0) {
			entity.setCreatureStamina(1.0F);
			return;
		}
		if (stamina < 0.0) stamina = mount.stamina();
		ServerPlayer rider = entity.getControllingPassenger() instanceof ServerPlayer player ? player : null;
		boolean draining = false;
		if (rider != null) {
			var keys = rider.getLastClientInput();
			boolean moving = keys.forward() || keys.backward() || keys.left() || keys.right();
			draining = !exhausted && (keys.sprint() && moving
					|| mount.fly() && keys.jump() && !entity.onGround() && !entity.isInWater());
		}
		if (draining) {
			stamina = Math.max(0.0, stamina - 0.05);
			if (stamina <= 0.0) exhausted = true;
		} else {
			stamina = Math.min(mount.stamina(), stamina + (rider == null ? 0.05 : 0.025));
			if (exhausted && stamina >= mount.stamina() * 0.25) exhausted = false;
		}
		entity.setCreatureStamina(exhausted ? 0.0F : (float) (stamina / mount.stamina()));
		if (rider != null && entity.tickCount % 5 == 0 && stamina < mount.stamina()) {
			rider.sendOverlayMessage(Component.literal(MountPhysics.staminaBar(stamina / mount.stamina(), exhausted)));
		}
	}

	// ---- saving ----

	public static boolean hasSaved(ValueInput input) {
		return input.getBooleanOr(SAVE, false);
	}

	public void save(ValueOutput output) {
		output.putBoolean(SAVE, true);
		output.putInt(SAVE + "Phase", phase);
		output.putInt(SAVE + "Shield", shieldTicks);
		if (home != null) output.putLong(SAVE + "Home", home.asLong());
		output.putString(SAVE + "Mode", mode.name());
		if (guardPost != null) output.putLong(SAVE + "Post", guardPost.asLong());
		output.putDouble(SAVE + "Stamina", stamina);
		output.putBoolean(SAVE + "Exhausted", exhausted);
	}

	public void load(ValueInput input) {
		phase = input.getIntOr(SAVE + "Phase", -1);
		shieldTicks = input.getIntOr(SAVE + "Shield", 0);
		long homeValue = input.getLongOr(SAVE + "Home", Long.MIN_VALUE);
		home = homeValue == Long.MIN_VALUE ? null : BlockPos.of(homeValue);
		try {
			mode = PetMode.valueOf(input.getStringOr(SAVE + "Mode", "FOLLOW"));
		} catch (IllegalArgumentException unknown) {
			mode = PetMode.FOLLOW;
		}
		long post = input.getLongOr(SAVE + "Post", Long.MIN_VALUE);
		guardPost = post == Long.MIN_VALUE ? null : BlockPos.of(post);
		stamina = input.getDoubleOr(SAVE + "Stamina", -1.0);
		exhausted = input.getBooleanOr(SAVE + "Exhausted", false);
		entity.setCreaturePhase(Math.max(0, phase));
		DynamicCreatureSpec spec = entity.creatureSpec();
		if (spec != null && spec.boss() != null && phase >= 0) {
			DynamicBossPhase current = spec.boss().phase(phase);
			if (current != null) applyPhaseStats(current);
		}
	}
}
