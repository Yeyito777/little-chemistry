package com.yeyito.littlechemistry.station;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicWorkstationWork;
import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The host's crafting stations: profiles by key, the ladder players climb, caps, and work time. Hosts register a
 * profile for each station they use (vanilla blocks by block id, their own blocks, or any key such as {@code hands});
 * AI workstations resolve to a profile from the tier and mode their definition declares, with the cap and speed of the
 * host's ladder station of that tier. Nothing here is game policy: a host without profiles gets no caps and no work.
 */
public final class StationLadder {
	/** Work time of one craft from its result's depth at a station; ticks before the station's speed. */
	@FunctionalInterface
	public interface WorkTimer {
		int baseTicks(int depth);
	}

	/** Default timer: 40 ticks for a first-generation item, growing with depth^1.5. */
	public static final WorkTimer DEFAULT_TIMER = depth -> depth <= 0 ? 0 : (int) Math.round(40 * Math.pow(depth, 1.5));

	private static final Map<String, StationProfile> PROFILES = new LinkedHashMap<>();
	private static final Map<String, String> ALIASES = new LinkedHashMap<>();
	private static volatile WorkTimer timer = DEFAULT_TIMER;
	private static volatile int defaultWorkstationTier = 1;
	private static volatile StationWorkMode defaultWorkstationMode = StationWorkMode.AUTOMATED;
	private static volatile long workstationChargePerTick;

	private StationLadder() {
	}

	/** Registers (or replaces) a station profile under its key. */
	public static synchronized void register(StationProfile profile) {
		PROFILES.put(profile.key(), profile);
	}

	/** Another key for the same station (e.g. a sibling's spelling of the hands grid). */
	public static synchronized void alias(String alias, String key) {
		ALIASES.put(alias, key);
	}

	public static synchronized void unregister(String key) {
		PROFILES.remove(key);
	}

	public static void workTimer(WorkTimer workTimer) {
		timer = workTimer == null ? DEFAULT_TIMER : workTimer;
	}

	/** The tier and mode an AI workstation gets when its definition declares none. */
	public static void workstationDefaults(int tier, StationWorkMode mode, long chargePerTick) {
		defaultWorkstationTier = Math.max(0, tier);
		defaultWorkstationMode = mode == null ? StationWorkMode.AUTOMATED : mode;
		workstationChargePerTick = Math.max(0, chargePerTick);
	}

	/** Every registered profile, lowest tier first. */
	public static synchronized List<StationProfile> all() {
		List<StationProfile> list = new ArrayList<>(PROFILES.values());
		list.sort(Comparator.comparingInt(StationProfile::tier).thenComparingInt(StationProfile::depthCap));
		return list;
	}

	/** The stations a player climbs, lowest tier first. */
	public static List<StationProfile> ladder() {
		return all().stream().filter(StationProfile::onLadder).toList();
	}

	/** A station by key: a registered profile, or an AI workstation by content id. */
	public static Optional<StationProfile> profile(String key) {
		if (key == null) return Optional.empty();
		StationProfile registered;
		synchronized (StationLadder.class) {
			registered = PROFILES.get(ALIASES.getOrDefault(key, key));
		}
		if (registered != null) return Optional.of(registered);
		DynamicContentDefinition definition = workstationDefinition(key);
		return definition == null ? Optional.empty() : Optional.of(workstationProfile(definition));
	}

	public static OptionalInt cap(String key) {
		return profile(key).map(StationProfile::cap).orElse(OptionalInt.empty());
	}

	/** The lowest ladder station that makes deeper things than {@code key} does. */
	public static Optional<StationProfile> next(String key) {
		int cap = profile(key).map(StationProfile::depthCap).orElse(0);
		if (cap == StationProfile.UNCAPPED) return Optional.empty();
		return ladder().stream().filter(profile -> profile.depthCap() > cap).findFirst();
	}

	/** The lowest ladder station whose cap allows {@code depth}. */
	public static Optional<StationProfile> lowestFor(int depth) {
		return ladder().stream().filter(profile -> profile.allows(depth)).findFirst();
	}

	/** The cap and speed of the ladder station of a tier (the nearest lower tier when none has exactly it). */
	public static Optional<StationProfile> tierProfile(int tier) {
		StationProfile best = null;
		for (StationProfile profile : ladder()) if (profile.tier() <= tier) best = profile;
		return Optional.ofNullable(best);
	}

	/** The station key of a placed block: an AI workstation's content id, else the block's id. */
	public static String keyAt(Level level, BlockPos position) {
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity generated && generated.contentId() != null) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(generated.contentId());
			if (definition != null && (definition.workstation() != null)) return Engine.NAMESPACE + ":" + definition.name();
		}
		return BuiltInRegistries.BLOCK.getKey(level.getBlockState(position).getBlock()).toString();
	}

	public static Optional<StationProfile> at(Level level, BlockPos position) {
		return profile(keyAt(level, position));
	}

	/** Ticks one craft of a result {@code depth} deep takes at {@code profile}. 0: instant. */
	public static int workTicks(StationProfile profile, int depth) {
		if (profile == null || depth <= 0) return 0;
		int base = Math.max(0, timer.baseTicks(depth));
		return base == 0 ? 0 : Math.max(1, (int) Math.ceil(base / profile.speed()));
	}

	/** Why {@code profile} may not make a result {@code depth} deep, or empty when it may. */
	public static Optional<String> refusal(StationProfile profile, int depth) {
		if (profile == null || profile.allows(depth)) return Optional.empty();
		String needed = lowestFor(depth).map(next -> "a " + next.name() + " (tier " + next.tier() + ")")
				.orElse("a better station");
		return Optional.of("That would be " + depth + " crafts deep; the " + profile.name() + " makes things up to "
				+ profile.depthCap() + " deep. It needs " + needed + ".");
	}

	/**
	 * What a judge needs about a craft: the station, each input's depth, the depth a new item would have, and the
	 * ladder, so a refusal can name the station a deeper craft needs.
	 */
	public static JsonObject judgeContext(String key, List<ItemStack> inputs) {
		JsonObject context = new JsonObject();
		Optional<StationProfile> profile = profile(key);
		JsonObject station = profile.map(StationProfile::toJson).orElseGet(() -> {
			JsonObject unknown = new JsonObject();
			unknown.addProperty("key", key);
			return unknown;
		});
		context.add("station", station);
		JsonArray inputDepths = new JsonArray();
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (ItemStack input : inputs) {
			if (input == null || input.isEmpty()) continue;
			String item = CraftingDepth.key(input);
			if (!seen.add(item)) continue;
			JsonObject entry = new JsonObject();
			entry.addProperty("item", item);
			entry.addProperty("name", input.getHoverName().getString());
			entry.addProperty("depth", CraftingDepth.of(input));
			inputDepths.add(entry);
		}
		context.add("inputs", inputDepths);
		int newDepth = CraftingDepth.forNewItem(inputs);
		context.addProperty("newItemDepth", newDepth);
		profile.ifPresent(found -> context.addProperty("newItemAllowedHere", found.allows(newDepth)));
		lowestFor(newDepth).ifPresent(needed -> context.addProperty("newItemNeeds", needed.name()));
		JsonArray ladder = new JsonArray();
		for (StationProfile rung : ladder()) ladder.add(rung.toJson());
		context.add("ladder", ladder);
		return context;
	}

	/** An AI workstation's profile: its declared tier and mode, the cap and speed of the host's station of that tier. */
	public static StationProfile workstationProfile(DynamicContentDefinition definition) {
		DynamicWorkstationWork work = definition.workstation() == null ? null : definition.workstation().work();
		int tier = work == null ? defaultWorkstationTier : work.tier();
		StationWorkMode mode = work == null ? defaultWorkstationMode : work.mode();
		long charge = work == null ? workstationChargePerTick : work.chargePerTick();
		StationProfile base = tierProfile(tier).orElse(null);
		int cap = base == null ? StationProfile.UNCAPPED : base.depthCap();
		double speed = base == null ? 1 : base.speed();
		return new StationProfile(Engine.NAMESPACE + ":" + definition.name(), definition.displayName(), tier, mode, cap,
				speed, charge, false);
	}

	private static @Nullable DynamicContentDefinition workstationDefinition(String key) {
		int colon = key.indexOf(':');
		if (colon < 0) return null;
		DynamicContentDefinition definition = DynamicContentCatalog.find(key.substring(colon + 1));
		if (definition == null || !(definition.workstation() != null)) return null;
		String namespace = key.substring(0, colon);
		return Engine.NAMESPACE.equals(namespace) || definition.host().equals(namespace) ? definition : null;
	}
}
