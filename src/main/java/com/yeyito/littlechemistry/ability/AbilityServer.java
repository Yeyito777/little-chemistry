package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicAbilityContext;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.network.AbilityInputPayload;
import com.yeyito.littlechemistry.network.AbilityKeyPayload;
import com.yeyito.littlechemistry.network.AbilityStatePayload;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server side of abilities and meters: the persistent per-player state (a Fabric attachment saved with the player),
 * regeneration and expiry each tick (one pass over the declared meters per online player), activation from key
 * presses and item use, and syncing each player's state to their own client when it changes.
 */
public final class AbilityServer {
	/** Regeneration-only changes reach the client this often; it predicts the values in between. */
	static final int REGEN_SYNC_TICKS = 5;
	private static volatile long now;
	public static final AttachmentType<AbilityPlayerState> STATE = AttachmentRegistry.<AbilityPlayerState>builder()
			.persistent(AbilityPlayerState.codec(() -> now))
			.copyOnDeath()
			.initializer(AbilityPlayerState::new)
			.buildAndRegister(LittleChemistry.id("abilities"));
	private static AbilityIndex prunedFor;

	private AbilityServer() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(AbilityKeyPayload.TYPE, AbilityKeyPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(AbilityInputPayload.TYPE, AbilityInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(AbilityStatePayload.TYPE, AbilityStatePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(AbilityKeyPayload.TYPE,
				(payload, context) -> key(context.player(), payload.slot(), payload.down()));
		ServerPlayNetworking.registerGlobalReceiver(AbilityInputPayload.TYPE,
				(payload, context) -> input(context.player(), payload));
		ServerTickEvents.START_SERVER_TICK.register(server -> now = server.getTickCount());
		ServerTickEvents.END_SERVER_TICK.register(AbilityServer::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			AbilityPlayerState state = state(handler.getPlayer());
			state.releaseKeys();
			state.legacyKeys = false;
			state.dirty = true;
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> respawned(newPlayer, alive));
	}

	static long now() {
		return now;
	}

	public static AbilityPlayerState state(ServerPlayer player) {
		return player.getAttachedOrCreate(STATE);
	}

	private static void tick(MinecraftServer server) {
		AbilityIndex index = AbilityIndex.current();
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		boolean prune = prunedFor != index;
		prunedFor = index;
		boolean regenFlush = now % REGEN_SYNC_TICKS == 0;
		for (ServerPlayer player : players) {
			if (index.isEmpty() && !prune) continue;
			AbilityPlayerState state = state(player);
			if (prune) state.prune(name -> index.owner(name) != null);
			state.regenerate(index.meters(), now);
			if ((now & 15) == 0) state.expire(now);
			if (state.dirty || state.regenDirty && regenFlush) sync(player, state, index);
		}
	}

	private static void respawned(ServerPlayer player, boolean alive) {
		AbilityPlayerState state = state(player);
		state.releaseKeys();
		if (!alive) {
			for (AbilityIndex.MeterEntry entry : AbilityIndex.current().meters()) {
				if (entry.meter().resetOnDeath()) {
					state.meters.remove(entry.key());
					state.regenPausedUntil.remove(entry.key());
				}
			}
		}
		state.dirty = true;
	}

	static void sync(ServerPlayer player, AbilityPlayerState state, AbilityIndex index) {
		state.dirty = false;
		state.regenDirty = false;
		if (!ServerPlayNetworking.canSend(player, AbilityStatePayload.TYPE)) return;
		ServerPlayNetworking.send(player, toPayload(state, index, now));
	}

	/** The client's view of {@code state}: only entries whose content still exists. */
	static AbilityStatePayload toPayload(AbilityPlayerState state, AbilityIndex index, long now) {
		List<AbilityStatePayload.Meter> meters = new ArrayList<>();
		for (AbilityIndex.MeterEntry entry : index.meters()) {
			meters.add(new AbilityStatePayload.Meter(entry.key(), state.meter(entry.key(), entry.meter()),
					state.pauseRemaining(entry.key(), now)));
		}
		List<AbilityStatePayload.Timed> cooldowns = new ArrayList<>();
		state.cooldowns.forEach((key, cooldown) -> {
			int remaining = state.cooldownRemaining(key, now);
			if (remaining > 0 && index.ability(key) != null) {
				cooldowns.add(new AbilityStatePayload.Timed(key, remaining, (int) cooldown[1]));
			}
		});
		List<AbilityStatePayload.Timed> grants = new ArrayList<>();
		state.grants.forEach((key, until) -> {
			int remaining = state.grantRemaining(key, now);
			if (remaining != 0 && index.ability(key) != null) grants.add(new AbilityStatePayload.Timed(key, remaining, 0));
		});
		Map<String, Double> values = new LinkedHashMap<>();
		state.values.forEach((key, value) -> {
			if (ownerExists(index, key)) values.put(key, value);
		});
		Map<String, String> texts = new LinkedHashMap<>();
		state.texts.forEach((key, value) -> {
			if (ownerExists(index, key)) texts.put(key, value);
		});
		List<AbilityStatePayload.Timed> timers = new ArrayList<>();
		state.timers.forEach((key, timer) -> {
			int remaining = state.timerRemaining(key, now);
			if (remaining > 0 && ownerExists(index, key)) {
				timers.add(new AbilityStatePayload.Timed(key, remaining, (int) timer[1]));
			}
		});
		return new AbilityStatePayload(meters, cooldowns, grants, values, texts, timers);
	}

	private static boolean ownerExists(AbilityIndex index, String key) {
		int colon = key.indexOf(':');
		return colon > 0 && index.owner(key.substring(0, colon)) != null;
	}

	/** A 6.1.0-style slot key: every ability on that slot is a candidate, as before per-ability keys. */
	private static void key(ServerPlayer player, int slot, boolean down) {
		if (slot < 1 || slot > DynamicAbility.KEY_SLOTS) return;
		AbilityPlayerState state = state(player);
		state.legacyKeys = true;
		boolean was = state.keys[slot];
		state.keys[slot] = down;
		if (down && !was) activateKey(player, slot);
	}

	/** Per-ability input: a slot's held state only, or one named ability's key. */
	private static void input(ServerPlayer player, AbilityInputPayload payload) {
		AbilityPlayerState state = state(player);
		if (payload.ability().isEmpty()) {
			if (payload.slot() >= 1 && payload.slot() <= DynamicAbility.KEY_SLOTS) state.keys[payload.slot()] = payload.down();
			return;
		}
		if (!payload.down()) {
			state.heldAbilities.remove(payload.ability());
			return;
		}
		AbilityIndex index = AbilityIndex.current();
		AbilityIndex.AbilityEntry entry = index.ability(payload.ability());
		if (entry == null || !bindable(entry.ability())) return;
		if (!state.heldAbilities.add(entry.key())) return;
		AbilityPresence presence = AbilityPresence.of(player);
		if (!active(entry, presence, state, now)) return;
		List<AbilityIndex.AbilityEntry> candidates = new ArrayList<>(1);
		candidates.add(entry);
		run(player, candidates, presence, entry.ability().key(), null);
	}

	/** Whether players may put {@code ability} on a key: it has a default key or fires on use. */
	public static boolean bindable(DynamicAbility ability) {
		return ability.key() > 0 || ability.onUse();
	}

	/** Slot key {@code slot} is held, or the own key of an ability whose default is that slot. */
	static boolean slotDown(AbilityPlayerState state, int slot) {
		if (state.keyDown(slot)) return true;
		if (state.heldAbilities.isEmpty()) return false;
		AbilityIndex index = AbilityIndex.current();
		for (String held : state.heldAbilities) {
			AbilityIndex.AbilityEntry entry = index.ability(held);
			if (entry != null && entry.ability().key() == slot) return true;
		}
		return false;
	}

	/** The ability's own key is held (for 6.1.0 clients: its slot key). */
	static boolean abilityDown(AbilityPlayerState state, AbilityIndex.AbilityEntry entry) {
		if (state.abilityHeld(entry.key())) return true;
		return state.legacyKeys && entry.ability().key() > 0 && state.keyDown(entry.ability().key());
	}

	/** Whether {@code entry} is usable by {@code player} now (present in its scope, or granted). */
	public static boolean active(AbilityIndex.AbilityEntry entry, AbilityPresence presence, AbilityPlayerState state, long now) {
		return presence.has(entry.owner().name(), entry.scope()) || state.granted(entry.key(), now);
	}

	/** The scope priority used to pick between several abilities on one key: hands first, grants last. */
	public static int priority(AbilityIndex.AbilityEntry entry, AbilityPresence presence) {
		String owner = entry.owner().name();
		if (owner.equals(presence.mainHand()) && entry.scope() == DynamicAbilityScope.HELD) return 0;
		return switch (entry.scope()) {
			case HELD -> 1;
			case WORN -> 2;
			case RIDING -> 3;
			case CARRIED -> 4;
			case ALWAYS -> 5;
			default -> 6;
		};
	}

	private static void activateKey(ServerPlayer player, int slot) {
		AbilityIndex index = AbilityIndex.current();
		if (index.isEmpty()) return;
		AbilityPresence presence = AbilityPresence.of(player);
		AbilityPlayerState state = state(player);
		List<AbilityIndex.AbilityEntry> candidates = new ArrayList<>();
		for (AbilityIndex.AbilityEntry entry : index.abilities()) {
			if (entry.ability().key() == slot && active(entry, presence, state, now)) candidates.add(entry);
		}
		run(player, candidates, presence, slot, null);
	}

	/** Right-click with an item whose spec has use-triggered abilities. */
	public static InteractionResult use(ServerPlayer player, InteractionHand hand, DynamicContentDefinition definition) {
		AbilityIndex index = AbilityIndex.current();
		List<AbilityIndex.AbilityEntry> candidates = new ArrayList<>();
		for (AbilityIndex.AbilityEntry entry : index.abilities()) {
			if (entry.owner().name().equals(definition.name()) && entry.ability().onUse()) candidates.add(entry);
		}
		if (candidates.isEmpty()) return InteractionResult.PASS;
		return run(player, candidates, AbilityPresence.of(player), 0, hand) ? InteractionResult.SUCCESS_SERVER
				: InteractionResult.FAIL;
	}

	private static boolean run(ServerPlayer player, List<AbilityIndex.AbilityEntry> candidates, AbilityPresence presence,
			int key, InteractionHand useHand) {
		if (candidates.isEmpty()) return false;
		candidates.sort(Comparator.comparingInt(entry -> priority(entry, presence)));
		String firstProblem = null;
		for (AbilityIndex.AbilityEntry entry : candidates) {
			String problem = blocked(player, entry);
			if (problem != null) {
				if (firstProblem == null) firstProblem = problem;
				continue;
			}
			if (fire(player, entry, presence, key, useHand)) return true;
		}
		if (firstProblem != null) {
			player.sendOverlayMessage(Component.literal(firstProblem).withStyle(ChatFormatting.RED));
		}
		return false;
	}

	/** Why {@code entry} cannot fire now (cooldown, missing or short meter), or null when it can. */
	static String blocked(ServerPlayer player, AbilityIndex.AbilityEntry entry) {
		AbilityPlayerState state = state(player);
		int cooldown = state.cooldownRemaining(entry.key(), now);
		if (cooldown > 0) {
			return entry.ability().name() + " recharging (" + HudBinding.format(cooldown / 20.0, 1) + "s)";
		}
		AbilityIndex index = AbilityIndex.current();
		for (var cost : entry.ability().costs().entrySet()) {
			String meterKey = DynamicAbilitySpec.qualify(entry.owner().name(), cost.getKey());
			AbilityIndex.MeterEntry meter = index.meter(meterKey);
			if (meter == null) return entry.ability().name() + " needs " + meterKey + ", which no longer exists";
			double value = state.meter(meterKey, meter.meter());
			if (value + 1.0E-9 < cost.getValue()) {
				return "Not enough " + meter.meter().label() + " for " + entry.ability().name() + " ("
						+ HudBinding.format(value, -1) + "/" + HudBinding.format(cost.getValue(), -1) + ")";
			}
		}
		return null;
	}

	/** Calls the behavior; on success pays the costs and starts the cooldown. */
	static boolean fire(ServerPlayer player, AbilityIndex.AbilityEntry entry, AbilityPresence presence, int key,
			InteractionHand useHand) {
		AbilityPlayerState state = state(player);
		String owner = entry.owner().name();
		boolean present = presence.has(owner, entry.scope());
		DynamicAbilityScope source = present ? entry.scope() : DynamicAbilityScope.GRANTED;
		ItemStack stack = ItemStack.EMPTY;
		InteractionHand hand = useHand;
		if (present && source != DynamicAbilityScope.ALWAYS && source != DynamicAbilityScope.RIDING) {
			stack = useHand != null ? player.getItemInHand(useHand) : AbilityPresence.sourceStack(player, owner);
			if (hand == null) hand = AbilityPresence.handOf(player, owner);
		}
		DynamicAbilityContext context = new DynamicAbilityContext((ServerLevel) player.level(), player, entry.owner(),
				entry.ability().id(), source, stack, hand, key);
		if (!DynamicBehaviorRegistry.activateAbility(context)) return false;
		AbilityIndex index = AbilityIndex.current();
		for (var cost : entry.ability().costs().entrySet()) {
			String meterKey = DynamicAbilitySpec.qualify(owner, cost.getKey());
			AbilityIndex.MeterEntry meter = index.meter(meterKey);
			if (meter != null && cost.getValue() > 0) {
				state.setMeter(meterKey, meter.meter(), state.meter(meterKey, meter.meter()) - cost.getValue(), now);
			}
		}
		if (entry.ability().cooldownTicks() > 0) state.setCooldown(entry.key(), entry.ability().cooldownTicks(), now);
		state.dirty = true;
		return true;
	}

	/** Programmatic activation from behavior: cooldown and costs apply, scope does not. */
	static boolean activate(ServerPlayer player, AbilityIndex.AbilityEntry entry) {
		String problem = blocked(player, entry);
		if (problem != null) {
			player.sendOverlayMessage(Component.literal(problem).withStyle(ChatFormatting.RED));
			return false;
		}
		return fire(player, entry, AbilityPresence.of(player), 0, null);
	}
}
