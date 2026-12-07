package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Meters, abilities, and HUD values from generated behavior (any content, any callback or live feature). Ids are a
 * content's local ids resolved against {@code definition} ({@code "mana"}) or another content's qualified id
 * ({@code "mana_staff:mana"}; pass {@code definition} null with a qualified id). Writes are server-side and sync to
 * that player's client; reads also work on the client for the local player (synced values).
 */
public final class Abilities {
	private Abilities() {
	}

	/** The meter's value (its initial value if the player never had one; NaN if no such meter exists). */
	public static double meter(Player player, DynamicContentDefinition definition, String meter) {
		String key = key(definition, meter);
		AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(key);
		if (entry == null) return Double.NaN;
		if (player instanceof ServerPlayer server) return AbilityServer.state(server).meter(key, entry.meter());
		return AbilityClientState.meter(key, entry.meter());
	}

	public static double meterMax(DynamicContentDefinition definition, String meter) {
		AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(key(definition, meter));
		return entry == null ? Double.NaN : entry.meter().max();
	}

	public static double meterMin(DynamicContentDefinition definition, String meter) {
		AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(key(definition, meter));
		return entry == null ? Double.NaN : entry.meter().min();
	}

	/** Sets the meter (clamped to its range) and returns the stored value. */
	public static double setMeter(ServerPlayer player, DynamicContentDefinition definition, String meter, double value) {
		String key = key(definition, meter);
		AbilityIndex.MeterEntry entry = requireMeter(key);
		return AbilityServer.state(player).setMeter(key, entry.meter(), value, AbilityServer.now());
	}

	/** Adds {@code amount} (negative removes), clamped; returns the new value. */
	public static double addMeter(ServerPlayer player, DynamicContentDefinition definition, String meter, double amount) {
		String key = key(definition, meter);
		AbilityIndex.MeterEntry entry = requireMeter(key);
		AbilityPlayerState state = AbilityServer.state(player);
		return state.setMeter(key, entry.meter(), state.meter(key, entry.meter()) + amount, AbilityServer.now());
	}

	/** Removes {@code amount} only if the player has that much; returns whether it was spent. */
	public static boolean spend(ServerPlayer player, DynamicContentDefinition definition, String meter, double amount) {
		String key = key(definition, meter);
		AbilityIndex.MeterEntry entry = requireMeter(key);
		AbilityPlayerState state = AbilityServer.state(player);
		double value = state.meter(key, entry.meter());
		if (value + 1.0E-9 < amount) return false;
		state.setMeter(key, entry.meter(), value - amount, AbilityServer.now());
		return true;
	}

	/** Fires an ability from behavior (cooldown and costs apply; the player need not hold it). */
	public static boolean activate(ServerPlayer player, DynamicContentDefinition definition, String ability) {
		AbilityIndex.AbilityEntry entry = requireAbility(key(definition, ability));
		return AbilityServer.activate(player, entry);
	}

	/** Ticks until the ability is ready (0 = ready). */
	public static int cooldown(Player player, DynamicContentDefinition definition, String ability) {
		String key = key(definition, ability);
		if (player instanceof ServerPlayer server) return AbilityServer.state(server).cooldownRemaining(key, AbilityServer.now());
		return AbilityClientState.cooldown(key);
	}

	/** Starts (or with 0 clears) an ability's cooldown. */
	public static void setCooldown(ServerPlayer player, DynamicContentDefinition definition, String ability, int ticks) {
		String key = key(definition, ability);
		requireAbility(key);
		AbilityServer.state(player).setCooldown(key, Math.min(ticks, DynamicAbility.MAX_COOLDOWN_TICKS), AbilityServer.now());
	}

	/**
	 * Lets the player use an ability for {@code ticks} (0 = until revoked) wherever its content is, e.g. from food, a
	 * potion, an effect, or a transformation. Saved with the player.
	 */
	public static void grant(ServerPlayer player, DynamicContentDefinition definition, String ability, int ticks) {
		String key = key(definition, ability);
		requireAbility(key);
		AbilityServer.state(player).grant(key, ticks, AbilityServer.now());
	}

	public static void revoke(ServerPlayer player, DynamicContentDefinition definition, String ability) {
		AbilityServer.state(player).revoke(key(definition, ability));
	}

	/** Whether the ability is usable now (in scope or granted), ignoring cooldown and costs. */
	public static boolean isActive(ServerPlayer player, DynamicContentDefinition definition, String ability) {
		AbilityIndex.AbilityEntry entry = AbilityIndex.current().ability(key(definition, ability));
		return entry != null && AbilityServer.active(entry, AbilityPresence.of(player), AbilityServer.state(player),
				AbilityServer.now());
	}

	/**
	 * Whether Little Chemistry ability key {@code slot} (1-4) is held down right now: the slot key itself, or the key
	 * the player bound to an ability whose default is that slot.
	 */
	public static boolean isKeyDown(Player player, int slot) {
		if (player instanceof ServerPlayer server) return AbilityServer.slotDown(AbilityServer.state(server), slot);
		return AbilityClientState.slotDown(slot);
	}

	/** Whether the key the player bound to this ability is held down right now (hold-to-charge, thrust while held). */
	public static boolean isKeyDown(Player player, DynamicContentDefinition definition, String ability) {
		AbilityIndex.AbilityEntry entry = AbilityIndex.current().ability(key(definition, ability));
		if (entry == null) return false;
		if (player instanceof ServerPlayer server) return AbilityServer.abilityDown(AbilityServer.state(server), entry);
		return AbilityClientState.abilityHeld(entry.key());
	}

	/** A number HUD pieces show through {@code value:<name>} (and compasses through {@code point:<prefix>}). */
	public static void setValue(ServerPlayer player, DynamicContentDefinition definition, String name, double value) {
		AbilityServer.state(player).setValue(key(definition, name), value);
	}

	public static double value(Player player, DynamicContentDefinition definition, String name) {
		String key = key(definition, name);
		if (player instanceof ServerPlayer server) return AbilityServer.state(server).value(key);
		return AbilityClientState.value(key);
	}

	/** A short string (up to 64 characters) HUD text shows through {@code {text:<name>}}. */
	public static void setText(ServerPlayer player, DynamicContentDefinition definition, String name, String text) {
		AbilityServer.state(player).setText(key(definition, name), text);
	}

	/** Starts a countdown HUD pieces show through {@code timer:<name>}; 0 clears it. */
	public static void setTimer(ServerPlayer player, DynamicContentDefinition definition, String name, int ticks) {
		AbilityServer.state(player).setTimer(key(definition, name), ticks, AbilityServer.now());
	}

	public static int timer(Player player, DynamicContentDefinition definition, String name) {
		String key = key(definition, name);
		if (player instanceof ServerPlayer server) return AbilityServer.state(server).timerRemaining(key, AbilityServer.now());
		return AbilityClientState.timer(key);
	}

	static String key(DynamicContentDefinition definition, String id) {
		if (id == null || id.isBlank()) throw new IllegalArgumentException("An ability, meter, or value id is required");
		if (id.indexOf(':') > 0) return id;
		if (definition == null) throw new IllegalArgumentException("'" + id + "' needs its content's definition or a "
				+ "qualified content:id");
		return definition.name() + ":" + id;
	}

	private static AbilityIndex.MeterEntry requireMeter(String key) {
		AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(key);
		if (entry == null) throw new IllegalArgumentException("No meter " + key + " exists");
		return entry;
	}

	private static AbilityIndex.AbilityEntry requireAbility(String key) {
		AbilityIndex.AbilityEntry entry = AbilityIndex.current().ability(key);
		if (entry == null) throw new IllegalArgumentException("No ability " + key + " exists");
		return entry;
	}
}
