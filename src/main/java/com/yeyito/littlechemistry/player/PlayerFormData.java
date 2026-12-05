package com.yeyito.littlechemistry.player;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.LittleChemistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A player's granted forms and form states, saved with the player and synced to every client tracking them (Fabric
 * data attachment {@code little_chemistry:player_forms}). Equipment-triggered forms are derived, not stored. Not copied
 * on death: a transformation potion's effect ends when its drinker dies.
 *
 * @param grants     granted forms, oldest first; {@code until} is the overworld game time it ends at, or -1
 * @param states     {@code <content>/<state>} to value
 * @param flyGranted a form switched flight on and must switch it off again (survives relog)
 */
public record PlayerFormData(List<Grant> grants, Map<String, Double> states, boolean flyGranted) {
	public static final int MAX_GRANTS = 32;
	public static final int MAX_STATES = 128;
	public static final PlayerFormData EMPTY = new PlayerFormData(List.of(), Map.of(), false);

	public record Grant(String content, long since, long until) {
		static final Codec<Grant> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("content").forGetter(Grant::content),
				Codec.LONG.fieldOf("since").forGetter(Grant::since),
				Codec.LONG.fieldOf("until").forGetter(Grant::until)
		).apply(instance, Grant::new));

		public boolean permanent() {
			return until < 0;
		}
	}

	public static final Codec<PlayerFormData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Grant.CODEC.listOf().optionalFieldOf("grants", List.of()).forGetter(PlayerFormData::grants),
			Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("states", Map.of()).forGetter(PlayerFormData::states),
			Codec.BOOL.optionalFieldOf("flyGranted", false).forGetter(PlayerFormData::flyGranted)
	).apply(instance, PlayerFormData::new));

	public static AttachmentType<PlayerFormData> TYPE;

	public PlayerFormData {
		grants = List.copyOf(grants == null ? List.of() : grants);
		states = Map.copyOf(states == null ? Map.of() : states);
	}

	public static void register() {
		TYPE = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(LittleChemistry.MOD_ID, "player_forms"),
				builder -> builder.persistent(CODEC)
						.syncWith(ByteBufCodecs.fromCodecWithRegistries(CODEC), AttachmentSyncPredicate.all()));
	}

	public Grant grant(String content) {
		for (Grant grant : grants) if (grant.content().equals(content)) return grant;
		return null;
	}

	/** This data with {@code content} granted until {@code until} (replacing any earlier grant of it). */
	public PlayerFormData withGrant(String content, long since, long until) {
		List<Grant> next = new ArrayList<>(grants.size() + 1);
		for (Grant grant : grants) if (!grant.content().equals(content)) next.add(grant);
		next.add(new Grant(content, since, until));
		while (next.size() > MAX_GRANTS) next.removeFirst();
		return new PlayerFormData(next, states, flyGranted);
	}

	public PlayerFormData withoutGrants(java.util.function.Predicate<Grant> remove) {
		List<Grant> next = new ArrayList<>(grants.size());
		for (Grant grant : grants) if (!remove.test(grant)) next.add(grant);
		return next.size() == grants.size() ? this : new PlayerFormData(next, states, flyGranted);
	}

	public PlayerFormData withState(String content, String state, double value) {
		Map<String, Double> next = new LinkedHashMap<>(states);
		if (value == 0) next.remove(content + "/" + state);
		else next.put(content + "/" + state, value);
		if (next.size() > MAX_STATES) throw new IllegalStateException("Too many player form states");
		return new PlayerFormData(grants, next, flyGranted);
	}

	public PlayerFormData withoutStatesOf(java.util.function.Predicate<String> content) {
		Map<String, Double> next = new LinkedHashMap<>(states);
		next.keySet().removeIf(key -> content.test(key.substring(0, Math.max(0, key.indexOf('/')))));
		return next.size() == states.size() ? this : new PlayerFormData(grants, next, flyGranted);
	}

	public PlayerFormData withFlyGranted(boolean value) {
		return value == flyGranted ? this : new PlayerFormData(grants, states, value);
	}

	public double state(String content, String state) {
		Double value = states.get(content + "/" + state);
		return value == null ? 0 : value;
	}

	public boolean isEmpty() {
		return grants.isEmpty() && states.isEmpty() && !flyGranted;
	}
}
