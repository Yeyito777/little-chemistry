package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.ambience.DynamicAtmosphere;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A whole new dimension (a <em>realm</em>) that a generated content opens (see {@code reference/contracts/dimension.md}).
 * The realm's id is {@code little_chemistry:<content id>}; it is created live when the content is committed, saved with
 * the world, and its players are sent home safely when the content is deleted.
 *
 * @param slot     engine-assigned realm carrier; -1 in generated source
 * @param terrain  shape and blocks of the land
 * @param biomes   1-4 biomes sharing the land by weight
 * @param sky      sky, time, and light
 * @param gravity  gravity multiplier for living things (0.1-3; 1 = vanilla, the moon about 0.17)
 * @param mobs     up to 8 naturally spawning mobs (vanilla or generated)
 * @param features up to 6 ore/patch rules of any block
 * @param portal   a portal frame that leads here, or null (travel by behavior code with {@link DynamicDimensions})
 * @param platform block of the platform built where a traveller would otherwise arrive over void, fluid, or inside
 *                 rock
 * @param rules    rules inside the realm (vanilla by default)
 * @param arrival  where travellers land when no link or call says otherwise
 * @param links    up to {@link #MAX_LINKS} ways into or out of the realm (see {@link RealmLink})
 * @param atmosphere sound bed, stingers, look, music, and transitions ({@code atmosphere.md}); NONE is vanilla
 */
public record DynamicDimensionSpec(int slot, DynamicRealmTerrain terrain, List<DynamicRealmBiome> biomes,
		DynamicRealmSky sky, float gravity, List<DynamicRealmMob> mobs, List<DynamicRealmFeature> features,
		@Nullable DynamicRealmPortal portal, String platform, DynamicRealmRules rules, DynamicRealmArrival arrival,
		List<RealmLink> links, DynamicAtmosphere atmosphere) {
	/**
	 * Most realms a world can hold at once, of any kind (carriers beyond the data pack's are added at runtime, see
	 * {@link RealmCarrierPool}).
	 */
	public static final int SLOTS = 1024;
	public static final int BIOMES = 4;
	public static final int MAX_LINKS = 64;

	/** Compatibility constructor for specs before rules, arrivals, and links. */
	public DynamicDimensionSpec(int slot, DynamicRealmTerrain terrain, List<DynamicRealmBiome> biomes,
			DynamicRealmSky sky, float gravity, List<DynamicRealmMob> mobs, List<DynamicRealmFeature> features,
			@Nullable DynamicRealmPortal portal, String platform) {
		this(slot, terrain, biomes, sky, gravity, mobs, features, portal, platform, null, null, null, null);
	}

	/** Compatibility constructor for specs with an atmosphere but no rules, arrivals, or links. */
	public DynamicDimensionSpec(int slot, DynamicRealmTerrain terrain, List<DynamicRealmBiome> biomes,
			DynamicRealmSky sky, float gravity, List<DynamicRealmMob> mobs, List<DynamicRealmFeature> features,
			@Nullable DynamicRealmPortal portal, String platform, @Nullable DynamicAtmosphere atmosphere) {
		this(slot, terrain, biomes, sky, gravity, mobs, features, portal, platform, null, null, null, atmosphere);
	}

	public DynamicDimensionSpec {
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Realm slot must be -1 (unassigned) or 0-" + (SLOTS - 1));
		if (terrain == null) {
			ValidationProblems.report("A realm needs a terrain");
			terrain = DynamicRealmTerrain.normal();
		}
		if (sky == null) sky = terrain.style().enclosed() ? DynamicRealmSky.enclosed(0.1F) : DynamicRealmSky.open();
		biomes = List.copyOf(biomes == null ? List.of() : biomes);
		mobs = List.copyOf(mobs == null ? List.of() : mobs);
		features = List.copyOf(features == null ? List.of() : features);
		platform = RealmText.block(platform == null ? terrain.stone() : platform, "arrival platform");
		if (biomes.size() > BIOMES) ValidationProblems.report("A realm has at most " + BIOMES + " biomes");
		Set<String> ids = new HashSet<>();
		for (DynamicRealmBiome biome : biomes) {
			if (!ids.add(biome.id())) ValidationProblems.report("Two realm biomes share the id " + biome.id());
		}
		if (mobs.size() > 8) ValidationProblems.report("A realm spawns at most 8 kinds of mobs");
		if (features.size() > 6) ValidationProblems.report("A realm has at most 6 ore/patch features");
		if (!(gravity >= 0.1F && gravity <= 3F)) ValidationProblems.report("Realm gravity must be 0.1-3");
		if (terrain.style().enclosed() && sky.skylight()) {
			ValidationProblems.report(terrain.style() + " terrain is enclosed by rock; use DynamicRealmSky.enclosed(...)");
		}
		if (atmosphere == null) atmosphere = DynamicAtmosphere.NONE;
		if (rules == null) rules = DynamicRealmRules.VANILLA;
		if (arrival == null) arrival = DynamicRealmArrival.safe();
		if (arrival.kind() == DynamicRealmArrival.Kind.RETURN || arrival.kind() == DynamicRealmArrival.Kind.RELATIVE) {
			ValidationProblems.report("A realm's own arrival is a place in it (safe, point, fixed, random, spawn)");
		}
		links = List.copyOf(links == null ? List.of() : links);
		if (links.size() > MAX_LINKS) ValidationProblems.report("A realm declares at most " + MAX_LINKS + " links");
		Set<String> linkIds = new HashSet<>();
		for (RealmLink link : links) {
			if (!linkIds.add(link.id())) ValidationProblems.report("Two realm links share the id " + link.id());
			if (!link.from().equals("self") && !link.to().equals("self")) {
				ValidationProblems.report("Realm link " + link.id() + " must start or end in self");
			}
		}
	}

	/** A realm of this terrain; add 1-4 biomes, sky, mobs, features, portal with the {@code with...} methods. */
	public static DynamicDimensionSpec realm(DynamicRealmTerrain terrain) {
		return new DynamicDimensionSpec(-1, terrain, List.of(), null, 1F, List.of(), List.of(), null, null, null, null, null,
				null);
	}

	/** Adds biomes (a realm needs 1-4). */
	public DynamicDimensionSpec withBiome(DynamicRealmBiome... value) {
		return new DynamicDimensionSpec(slot, terrain, append(biomes, value), sky, gravity, mobs, features, portal, platform, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withSky(DynamicRealmSky value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, value, gravity, mobs, features, portal, platform, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withGravity(float value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, value, mobs, features, portal, platform, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withMob(DynamicRealmMob... value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, append(mobs, value), features, portal, platform, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withFeature(DynamicRealmFeature... value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, append(features, value), portal, platform, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withPortal(DynamicRealmPortal value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, value, platform, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withPlatform(String block) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, portal, block, rules, arrival, links, atmosphere);
	}

	public DynamicDimensionSpec withSlot(int value) {
		return new DynamicDimensionSpec(value, terrain, biomes, sky, gravity, mobs, features, portal, platform, rules, arrival, links, atmosphere);
	}

	/** Rules inside the realm (block breaking/placing, game mode, respawn, weather, game rules ...). */
	public DynamicDimensionSpec withRules(DynamicRealmRules value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, portal, platform, value, arrival, links, atmosphere);
	}

	/** Where travellers land when nothing else says (default: safe ground near x/z 0). */
	public DynamicDimensionSpec withArrival(DynamicRealmArrival value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, portal, platform, rules, value, links, atmosphere);
	}

	/** The realm's atmosphere: sound bed, stingers, fog/light/screen look, music, transitions (atmosphere.md). */
	public DynamicDimensionSpec withAtmosphere(DynamicAtmosphere value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, portal, platform, rules, arrival, links, value);
	}

	/** Ways into or out of this realm ({@code self} names it). */
	public DynamicDimensionSpec withLink(RealmLink... value) {
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, portal, platform, rules,
				arrival, append(links, value), atmosphere);
	}

	/** Checks what only a finished realm must have (the builder chain starts without biomes). */
	public void requireComplete() {
		if (biomes.isEmpty()) ValidationProblems.report("A realm needs at least one biome (withBiome)");
	}

	/**
	 * The parts of the spec its carrier values and level depend on: rules, arrival, links, portal, platform, and atmosphere can
	 * change on a live realm without rebinding or reloading it.
	 */
	public DynamicDimensionSpec levelShape() {
		DynamicRealmRules shapeRules = rules.setSpawn() == null ? null : DynamicRealmRules.VANILLA.withSetSpawn(rules.setSpawn());
		return new DynamicDimensionSpec(slot, terrain, biomes, sky, gravity, mobs, features, null, terrain.stone(),
				shapeRules, null, null, null);
	}

	/** Whether the realm has a sky (realms of either kind share one carrier pool). */
	public boolean openSky() {
		return sky.skylight();
	}

	/** Every block reference (terrain, biome surfaces, features, platform, portal frame). */
	public List<String> blockReferences() {
		List<String> result = new ArrayList<>(terrain.blockReferences());
		for (DynamicRealmBiome biome : biomes) {
			if (terrain.style().noise()) {
				result.add(biome.top());
				result.add(biome.filler());
			}
		}
		for (DynamicRealmFeature feature : features) result.add(feature.block());
		result.add(platform);
		if (portal != null) result.add(portal.frame());
		for (RealmLink link : links) {
			if (link.exit().portal() != null) result.add(link.exit().portal().frame());
		}
		return result;
	}

	private static <T> List<T> append(List<T> base, T[] more) {
		List<T> result = new ArrayList<>(base);
		result.addAll(List.of(more));
		return result;
	}
}
