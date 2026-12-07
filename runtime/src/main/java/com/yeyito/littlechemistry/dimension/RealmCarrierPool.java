package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.dimension.mixin.RealmClockManagerAccessor;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.timeline.Timeline;
import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The realm carrier pool. The data pack ships {@link #DATA_SLOTS} carriers (slot {@code N}: dimension type, world clock,
 * day and moon timelines {@code little_chemistry:realm_N[_day|_moon]}, and {@link DynamicDimensionSpec#BIOMES} biomes
 * {@code realm_N_B}); slots above them are registered into the already frozen registries at runtime, only when a realm
 * needs one, on the server and, in the same slot order, on every client. Both sides therefore hold the same entries
 * under the same network ids: a client joining later receives them in the registry sync, a connected client registers
 * the missing ones (in order) before it binds the catalog that names them.
 *
 * <p>Carriers are synced with their bound values (never as "known pack" placeholders), so any realm may use any slot
 * with any skylight and height: a client creating a level of it at login already has the right dimension type.
 * Runtime clocks are kept out of {@code world_clocks.dat} (their state lives in {@code little-chemistry/realm-clocks.json})
 * so a world never references a carrier its registries may not have yet.</p>
 */
public final class RealmCarrierPool {
	/** Carriers the data pack ships (tools/realm_carriers.py). */
	public static final int DATA_SLOTS = 32;
	/** Runtime carriers are added this many at a time, so registries change rarely. */
	public static final int GROW_STEP = 16;
	/** Biome registry size the chunk-packet global palette is sized for on both sides (see RealmPaletteMixin). */
	public static final int BIOME_ID_SPACE = DynamicDimensionSpec.SLOTS * DynamicDimensionSpec.BIOMES + 2048;

	private static final MethodHandle BIND_VALUE;
	private static final MethodHandle BIND_TAGS;
	private static final Field FROZEN;
	private static final Field REGISTRATION_INFOS;
	private static final Field BY_KEY;
	private static final Field BY_LOCATION;

	static {
		try {
			var reference = MethodHandles.privateLookupIn(Holder.Reference.class, MethodHandles.lookup());
			BIND_VALUE = reference.findVirtual(Holder.Reference.class, "bindValue", MethodType.methodType(void.class, Object.class));
			BIND_TAGS = reference.findVirtual(Holder.Reference.class, "bindTags", MethodType.methodType(void.class, Collection.class));
			FROZEN = MappedRegistry.class.getDeclaredField("frozen");
			REGISTRATION_INFOS = MappedRegistry.class.getDeclaredField("registrationInfos");
			BY_KEY = MappedRegistry.class.getDeclaredField("byKey");
			BY_LOCATION = MappedRegistry.class.getDeclaredField("byLocation");
			for (Field field : List.of(FROZEN, REGISTRATION_INFOS, BY_KEY, BY_LOCATION)) field.setAccessible(true);
		} catch (ReflectiveOperationException missing) {
			throw new ExceptionInInitializerError(missing);
		}
	}

	private RealmCarrierPool() {
	}

	/** How many consecutive carrier slots {@code access} holds. */
	public static int size(RegistryAccess access) {
		Registry<DimensionType> types = access.lookupOrThrow(Registries.DIMENSION_TYPE);
		int size = 0;
		while (size < DynamicDimensionSpec.SLOTS && types.containsKey(RealmBuilder.dimensionTypeKey(size))) size++;
		return size;
	}

	/**
	 * Makes sure {@code access} holds carriers for every slot below {@code slots} (rounded up to {@link #GROW_STEP} on
	 * the server, which then tells every client the new size; a client mirrors exactly what it is told). Registers missing slots in order. Returns the new size.
	 */
	public static synchronized int ensure(RegistryAccess access, int slots, @Nullable MinecraftServer server) {
		int size = size(access);
		if (size < DATA_SLOTS) {
			if (size == 0) return 0; // no data pack: realms are unavailable (RealmCarriers logs it)
		}
		int wanted = Math.min(DynamicDimensionSpec.SLOTS, server != null ? roundUp(slots) : slots);
		if (wanted <= size) return size;
		long started = System.nanoTime();
		prepare(access);
		for (int slot = size; slot < wanted; slot++) register(access, slot, server);
		RealmFiles.LOGGER.info("Realm carriers {} -> {} on the {} in {} ms", size, wanted,
				server != null ? "server" : "client", (System.nanoTime() - started) / 1_000_000);
		if (server != null) RealmStore.broadcastPool(server, wanted);
		return wanted;
	}

	private static int roundUp(int slots) {
		return (slots + GROW_STEP - 1) / GROW_STEP * GROW_STEP;
	}

	/**
	 * Server: marks the data-pack carriers as built-in so the registry sync sends their bound values (not "known pack"
	 * placeholders) to joining clients. Idempotent.
	 */
	public static void syncBoundValues(RegistryAccess access) {
		Registry<DimensionType> types = access.lookupOrThrow(Registries.DIMENSION_TYPE);
		Registry<Biome> biomes = access.lookupOrThrow(Registries.BIOME);
		int size = Math.min(size(access), DATA_SLOTS);
		for (int slot = 0; slot < size; slot++) {
			builtIn(types, RealmBuilder.dimensionTypeKey(slot));
			for (int biome = 0; biome < DynamicDimensionSpec.BIOMES; biome++) builtIn(biomes, RealmBuilder.biomeKey(slot, biome));
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> void builtIn(Registry<T> registry, ResourceKey<T> key) {
		if (!(registry instanceof MappedRegistry<T> mapped) || !registry.containsKey(key)) return;
		try {
			Map<ResourceKey<T>, RegistrationInfo> infos = (Map<ResourceKey<T>, RegistrationInfo>) REGISTRATION_INFOS.get(mapped);
			infos.put(key, RegistrationInfo.BUILT_IN);
		} catch (IllegalAccessException error) {
			throw new IllegalStateException(error);
		}
	}

	/**
	 * Lets lookups by key/id run safely on worker threads while the server thread adds entries: the key maps become
	 * concurrent ones (once per registry).
	 */
	@SuppressWarnings("unchecked")
	private static void prepare(RegistryAccess access) {
		for (var key : List.of(Registries.BIOME, Registries.DIMENSION_TYPE, Registries.WORLD_CLOCK, Registries.TIMELINE)) {
			Registry<?> registry = access.lookupOrThrow(key);
			if (!(registry instanceof MappedRegistry<?> mapped)) continue;
			try {
				for (Field field : List.of(BY_KEY, BY_LOCATION)) {
					Object current = field.get(mapped);
					if (!(current instanceof ConcurrentHashMap<?, ?>)) {
						ConcurrentHashMap<Object, Object> copy = new ConcurrentHashMap<>(Math.max(64, ((Map<?, ?>) current).size() * 2));
						copy.putAll((Map<Object, Object>) current);
						field.set(mapped, copy);
					}
				}
			} catch (IllegalAccessException error) {
				throw new IllegalStateException(error);
			}
		}
	}

	private static void register(RegistryAccess access, int slot, @Nullable MinecraftServer server) {
		boolean client = server == null;
		Registry<WorldClock> clocks = access.lookupOrThrow(Registries.WORLD_CLOCK);
		Registry<Timeline> timelines = access.lookupOrThrow(Registries.TIMELINE);
		Registry<DimensionType> types = access.lookupOrThrow(Registries.DIMENSION_TYPE);
		Registry<Biome> biomes = access.lookupOrThrow(Registries.BIOME);
		Holder.Reference<WorldClock> clock = add(clocks, RealmBuilder.clockKey(slot), new WorldClock());
		for (String name : List.of("day", "moon")) {
			Timeline template = timelines.getValueOrThrow(timelineKey(0, name));
			add(timelines, timelineKey(slot, name), timeline(access, template, slot, client));
		}
		add(types, RealmBuilder.dimensionTypeKey(slot), RealmBuilder.dimensionType(access, PLACEHOLDER, slot));
		Biome template = biomes.getValueOrThrow(RealmBuilder.biomeKey(0, 0));
		for (int biome = 0; biome < DynamicDimensionSpec.BIOMES; biome++) {
			Biome copy = new Biome.BiomeBuilder().hasPrecipitation(false).temperature(template.getBaseTemperature())
					.downfall(0F).specialEffects(template.getSpecialEffects()).putAttributes(template.getAttributes())
					.generationSettings(template.getGenerationSettings()).build();
			add(biomes, RealmBuilder.biomeKey(slot, biome), copy);
		}
		if (server != null) {
			ServerClockManager manager = server.clockManager();
			ServerClockManager.ServerClockInstance instance = new ServerClockManager.ServerClockInstance();
			((RealmClockManagerAccessor) manager).littlechemistry$clocks().put(clock, instance);
			RealmClocks.restore(server, slot, clock);
		}
	}

	static ResourceKey<Timeline> timelineKey(int slot, String name) {
		return ResourceKey.create(Registries.TIMELINE, RealmFiles.id("realm_" + slot + "_" + name));
	}

	private static Timeline timeline(RegistryAccess access, Timeline template, int slot, boolean client) {
		RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
		var codec = client ? Timeline.NETWORK_CODEC : Timeline.DIRECT_CODEC;
		JsonObject json = codec.encodeStart(ops, template).getOrThrow().getAsJsonObject();
		json.addProperty("clock", RealmBuilder.clockKey(slot).identifier().toString());
		return codec.parse(ops, json).getOrThrow(message -> new IllegalStateException("realm timeline: " + message));
	}

	/** Adds one entry to a frozen registry: registered, value and empty tags bound, synced in full. */
	private static <T> Holder.Reference<T> add(Registry<T> registry, ResourceKey<T> key, T value) {
		if (!(registry instanceof MappedRegistry<T> mapped)) throw new IllegalStateException(registry + " is not mutable");
		Optional<Holder.Reference<T>> existing = registry.get(key);
		if (existing.isPresent()) return existing.get();
		try {
			boolean frozen = FROZEN.getBoolean(mapped);
			FROZEN.setBoolean(mapped, false);
			Holder.Reference<T> holder;
			try {
				holder = mapped.register(key, value, RegistrationInfo.BUILT_IN);
			} finally {
				FROZEN.setBoolean(mapped, frozen);
			}
			BIND_VALUE.invoke(holder, (Object) value);
			BIND_TAGS.invoke(holder, (Collection<?>) List.of());
			return holder;
		} catch (Throwable error) {
			throw new IllegalStateException("Could not add realm carrier " + key.identifier(), error);
		}
	}

	private static final DynamicDimensionSpec PLACEHOLDER = DynamicDimensionSpec.realm(DynamicRealmTerrain.normal())
			.withBiome(DynamicRealmBiome.of("placeholder"));
}
