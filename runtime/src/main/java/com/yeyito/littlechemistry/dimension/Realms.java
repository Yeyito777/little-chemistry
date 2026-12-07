package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The realm API for host code, commands, and behaviors: standalone realms (no invention needed), travel by arrival
 * rule or link, links between any levels, and rules for any level. Server side; mutations on the server thread.
 *
 * <p>Levels are named by id: a realm's id ({@code crystal_halls}, {@code content:crystal_halls} or
 * {@code little_chemistry:crystal_halls}) or any dimension id ({@code minecraft:overworld}). A realm created here gets
 * its level at the next safe point (immediately from a command, by the end of the tick from a behavior).
 */
public final class Realms {
	private Realms() {
	}

	// ---- standalone realms

	/** Creates (or replaces) a standalone realm {@code id} ([a-z0-9_]{1,64}); throws with every problem found. */
	public static void create(MinecraftServer server, String id, DynamicDimensionSpec spec) {
		create(server, id, null, spec, null);
	}

	/**
	 * Creates (or replaces) a standalone realm. {@code owner} names a generated content the realm goes away with
	 * (null: it stays until {@link #delete}). Replacing keeps the realm's carrier; a change to its shape (terrain,
	 * biomes, sky, setSpawn) reloads the level, other changes (rules, links, arrival, portal) apply live.
	 */
	public static void create(MinecraftServer server, String id, @Nullable String displayName, DynamicDimensionSpec spec,
			@Nullable String owner) {
		createAll(server, List.of(new RealmStore.Entry(id, displayName, spec, owner)));
	}

	/** Creates many standalone realms with one save, one sync, and one bind. */
	public static void createAll(MinecraftServer server, List<RealmStore.Entry> entries) {
		for (RealmStore.Entry entry : entries) check(entry.spec());
		RealmStore.putAll(server, entries);
		DynamicDimensions.recompute();
	}

	/** Checks a standalone realm against the running game; throws with every problem found. */
	public static void check(DynamicDimensionSpec spec) {
		ValidationProblems.Outcome<Object> outcome = ValidationProblems.collect(() -> {
			DimensionValidation.validateStandalone(spec, DynamicContentCatalog.definitions());
			return null;
		});
		List<String> problems = new ArrayList<>(outcome.problems());
		if (outcome.failure() != null) problems.add(String.valueOf(outcome.failure().getMessage()));
		if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
	}

	/**
	 * Deletes a standalone realm: players inside go back where they came from, its files are archived, its carrier is
	 * freed. Returns false when there is no such standalone realm (an invented realm goes with its content).
	 */
	public static boolean delete(MinecraftServer server, String id) {
		boolean removed = RealmStore.remove(server, bare(id));
		if (removed) DynamicDimensions.recompute();
		return removed;
	}

	/** Deletes many standalone realms with one bind; returns how many existed. */
	public static int deleteAll(MinecraftServer server, List<String> ids) {
		int removed = 0;
		for (String id : ids) if (RealmStore.remove(server, bare(id))) removed++;
		if (removed > 0) DynamicDimensions.recompute();
		return removed;
	}

	/** Whether a realm (standalone or invented) by this id exists. */
	public static boolean exists(String id) {
		return spec(id) != null;
	}

	public static boolean isStandalone(String id) {
		return RealmStore.get(bare(id)) != null;
	}

	/** Ids of every realm (invented and standalone). */
	public static List<String> ids() {
		List<String> ids = new ArrayList<>();
		for (DynamicContentDefinition definition : DynamicDimensions.realms()) ids.add(definition.name());
		return ids;
	}

	/** Ids of the standalone realms. */
	public static List<String> standaloneIds() {
		List<String> ids = new ArrayList<>();
		for (RealmStore.Entry entry : RealmStore.entries()) ids.add(entry.id());
		return ids;
	}

	public static @Nullable DynamicDimensionSpec spec(String id) {
		String name = bare(id);
		for (DynamicContentDefinition definition : DynamicDimensions.realms()) {
			if (definition.name().equals(name)) return definition.dimension();
		}
		return null;
	}

	/** The live level by realm id or dimension id, or null. */
	public static @Nullable ServerLevel level(MinecraftServer server, String id) {
		return server.getLevel(levelKey(id));
	}

	/** The level key for a realm id or dimension id. */
	public static ResourceKey<Level> levelKey(String id) {
		String level = RealmLink.level(id, "level");
		return ResourceKey.create(Registries.DIMENSION, Identifier.parse(level));
	}

	// ---- travel

	/** Sends {@code entity} to a level by an arrival rule; false when the level does not exist (yet). */
	public static boolean travel(Entity entity, String level, DynamicRealmArrival arrival) {
		if (!(entity.level() instanceof ServerLevel from)) return false;
		ServerLevel to = level(from.getServer(), level);
		return to != null && RealmTravel.travel(entity, to, arrival) != null;
	}

	/** Sends {@code entity} to a level by that level's own arrival rule (safe ground for non-realms). */
	public static boolean travel(Entity entity, String level) {
		DynamicDimensionSpec spec = spec(level);
		return travel(entity, level, spec == null ? DynamicRealmArrival.safe() : spec.arrival());
	}

	/** Uses link {@code linkId} (append {@code #back} for a two-way link's way back), conditions included. */
	public static boolean travelLink(Entity entity, String linkId) {
		return RealmLinks.travel(entity, linkId);
	}

	/** Back to where the entity entered its current realm from (or its spawn). */
	public static boolean returnHome(Entity entity) {
		return DynamicDimensions.returnHome(entity);
	}

	// ---- links

	/** Adds or replaces a world link between two levels (saved with the world). */
	public static void link(MinecraftServer server, RealmLink link) {
		RealmLinks.put(server, link);
	}

	public static boolean unlink(MinecraftServer server, String id) {
		return RealmLinks.remove(server, id);
	}

	/** Links added with {@link #link}. */
	public static List<RealmLink> worldLinks(MinecraftServer server) {
		return RealmLinks.hostLinks(server);
	}

	/** Every live link: world links and realms' own links ({@code <realm>/<id>}). */
	public static List<RealmLink> links(MinecraftServer server) {
		return RealmLinks.all(server);
	}

	/** Registers a named condition links can require ({@link RealmCondition#withCheck}). */
	public static void registerCondition(String name, BiPredicate<Entity, RealmLink> condition) {
		RealmLinks.registerCondition(name, condition);
	}

	// ---- rules

	/**
	 * Sets the rules of a level (saved with the world). For a standalone realm this replaces the rules in its spec;
	 * for an invented realm it fails (its rules are its content's); any other level gets host rules. Null clears.
	 */
	public static void setRules(MinecraftServer server, String level, @Nullable DynamicRealmRules rules) {
		RealmStore.Entry standalone = RealmStore.get(bare(level));
		DynamicRealmRules value = rules == null ? DynamicRealmRules.VANILLA : rules;
		if (standalone != null) {
			create(server, standalone.id(), standalone.displayName(), standalone.spec().withRules(value), standalone.owner());
			return;
		}
		if (spec(level) != null) throw new IllegalArgumentException(bare(level) + " is an invented realm; its rules are its content's");
		for (String problem : RealmRulesEngine.problems(value)) throw new IllegalArgumentException(problem);
		RealmRulesEngine.setHostRules(RealmLink.level(level, "level"), value);
	}

	/** The rules in force in a level, or null for vanilla. */
	public static @Nullable DynamicRealmRules rules(Level level) {
		return RealmRulesEngine.rules(level);
	}

	// ---- generators

	/** Lets a generator answer {@link DynamicRealmArrival#point} arrivals for the levels it knows. */
	public static void registerArrivalPoints(Function<ServerLevel, @Nullable RealmArrivalPoints> provider) {
		RealmArrival.registerPoints(provider);
	}

	private static String bare(String id) {
		String level = RealmLink.level(id, "level");
		return level.startsWith(RealmFiles.NAMESPACE + ":") ? level.substring(RealmFiles.NAMESPACE.length() + 1) : level;
	}
}
