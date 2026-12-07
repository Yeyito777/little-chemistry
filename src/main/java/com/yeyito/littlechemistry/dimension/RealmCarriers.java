package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Binds realm definitions to the pre-registered carriers in one side's registries: each bound slot's dimension type and
 * biome carriers get values built from the definition (swapped into the existing holders, so ids, tags, and network
 * ids never change); unbound slots get their data-pack placeholders back. Only slots whose definition changed are
 * touched, and a slot is only rebound while no level of it exists (the server unloads a realm before freeing its slot).
 */
final class RealmCarriers {
	private static final MethodHandle BIND_VALUE;
	private static final MethodHandle BY_VALUE;
	private static final MethodHandle TO_ID;

	static {
		try {
			var reference = MethodHandles.privateLookupIn(Holder.Reference.class, MethodHandles.lookup());
			BIND_VALUE = reference.findVirtual(Holder.Reference.class, "bindValue", MethodType.methodType(void.class, Object.class));
			var registry = MethodHandles.privateLookupIn(MappedRegistry.class, MethodHandles.lookup());
			BY_VALUE = registry.findGetter(MappedRegistry.class, "byValue", Map.class);
			TO_ID = registry.findGetter(MappedRegistry.class, "toId", Reference2IntMap.class);
		} catch (ReflectiveOperationException missing) {
			throw new ExceptionInInitializerError(missing);
		}
	}

	private final String name;
	private final boolean client;
	private @Nullable Registry<DimensionType> types;
	private @Nullable Registry<Biome> biomes;
	private final DimensionType[] originalTypes = new DimensionType[DynamicDimensionSpec.SLOTS];
	private final Biome[][] originalBiomes = new Biome[DynamicDimensionSpec.SLOTS][DynamicDimensionSpec.BIOMES];
	/** The definition each slot is bound to (by name and spec), or null. */
	private final Object[] boundFrom = new Object[DynamicDimensionSpec.SLOTS];
	/** Slots whose binding failed to build (logged once; the realm stays unavailable). */
	private final boolean[] broken = new boolean[DynamicDimensionSpec.SLOTS];
	private boolean warnedMissing;

	RealmCarriers(String name, boolean client) {
		this.name = name;
		this.client = client;
	}

	synchronized void reset() {
		types = null;
		biomes = null;
		Arrays.fill(originalTypes, null);
		for (Biome[] row : originalBiomes) Arrays.fill(row, null);
		Arrays.fill(boundFrom, null);
		Arrays.fill(broken, false);
	}

	synchronized boolean isBound(int slot, DynamicContentDefinition definition) {
		return slot >= 0 && slot < DynamicDimensionSpec.SLOTS && !broken[slot] && Objects.equals(boundFrom[slot], key(definition));
	}

	synchronized boolean isBroken(int slot) {
		return slot < 0 || slot >= DynamicDimensionSpec.SLOTS || broken[slot];
	}

	/**
	 * Binds {@code realms} (definitions with a realm) into {@code access}; slots in {@code locked} (a level of them is
	 * still loaded) are left as they are. Returns the slots whose values changed.
	 */
	synchronized List<Integer> apply(RegistryAccess access, List<DynamicContentDefinition> realms, List<Integer> locked,
			net.minecraft.server.@Nullable MinecraftServer server) {
		Registry<DimensionType> currentTypes = access.lookupOrThrow(Registries.DIMENSION_TYPE);
		Registry<Biome> currentBiomes = access.lookupOrThrow(Registries.BIOME);
		if (currentTypes != types || currentBiomes != biomes) {
			reset();
			types = currentTypes;
			biomes = currentBiomes;
			if (!currentTypes.containsKey(RealmBuilder.dimensionTypeKey(0))) {
				if (!warnedMissing) {
					warnedMissing = true;
					RealmFiles.LOGGER.error("The {} registries have no Little Chemistry realm carriers; invented "
							+ "dimensions are unavailable (is the mod's datapack disabled?)", name);
				}
				return List.of();
			}
			if (server != null) RealmCarrierPool.syncBoundValues(access);
		}
		if (!currentTypes.containsKey(RealmBuilder.dimensionTypeKey(0))) return List.of();
		int highest = -1;
		for (DynamicContentDefinition definition : realms) highest = Math.max(highest, definition.dimension().slot());
		int size = RealmCarrierPool.ensure(access, highest + 1, server);
		if (server != null) RealmSlots.setPoolSize(size);
		for (int slot = 0; slot < size; slot++) {
			if (originalTypes[slot] != null) continue;
			originalTypes[slot] = currentTypes.getValue(RealmBuilder.dimensionTypeKey(slot));
			for (int biome = 0; biome < DynamicDimensionSpec.BIOMES; biome++) {
				originalBiomes[slot][biome] = currentBiomes.getValue(RealmBuilder.biomeKey(slot, biome));
			}
		}
		DynamicContentDefinition[] next = new DynamicContentDefinition[size];
		for (DynamicContentDefinition definition : realms) {
			int slot = definition.dimension().slot();
			if (slot >= size) {
				RealmFiles.LOGGER.error("Realm {} names carrier {} beyond the {} pool ({})", definition.name(), slot, name, size);
				continue;
			}
			next[slot] = definition;
		}
		Map<String, DynamicContentDefinition> fullCatalog = DynamicDimensions.catalogByName();
		List<Integer> changed = new ArrayList<>();
		for (int slot = 0; slot < size; slot++) {
			Object wanted = next[slot] == null ? null : key(next[slot]);
			if (Objects.equals(boundFrom[slot], wanted) || locked.contains(slot)) continue;
			if (next[slot] == null) {
				restore(slot);
			} else {
				try {
					bind(access, slot, next[slot], fullCatalog);
					broken[slot] = false;
				} catch (RuntimeException failure) {
					restore(slot);
					broken[slot] = true;
					RealmFiles.LOGGER.error("Realm {} could not be bound on the {}: {}", next[slot].name(), name,
							failure.getMessage());
				}
			}
			boundFrom[slot] = wanted;
			changed.add(slot);
		}
		if (!changed.isEmpty()) RealmFiles.LOGGER.info("Bound {} realms on the {} ({} carriers changed)", realms.size(), name, changed.size());
		return changed;
	}

	private void bind(RegistryAccess access, int slot, DynamicContentDefinition definition,
			Map<String, DynamicContentDefinition> catalog) {
		DynamicDimensionSpec spec = definition.dimension();
		DimensionType type = RealmBuilder.dimensionType(access, spec, slot);
		Biome[] built = new Biome[spec.biomes().size()];
		for (int index = 0; index < built.length; index++) {
			built[index] = RealmBuilder.biome(access, spec, spec.biomes().get(index), definition, catalog,
					originalBiomes[slot][index], client, problem -> RealmFiles.LOGGER.warn("Realm {}: {}",
							definition.name(), problem));
		}
		swap(types, types.get(RealmBuilder.dimensionTypeKey(slot)).orElseThrow(), type);
		for (int index = 0; index < DynamicDimensionSpec.BIOMES; index++) {
			Biome value = index < built.length ? built[index] : originalBiomes[slot][index];
			swap(biomes, biomes.get(RealmBuilder.biomeKey(slot, index)).orElseThrow(), value);
		}
	}

	private void restore(int slot) {
		swap(types, types.get(RealmBuilder.dimensionTypeKey(slot)).orElseThrow(), originalTypes[slot]);
		for (int index = 0; index < DynamicDimensionSpec.BIOMES; index++) {
			swap(biomes, biomes.get(RealmBuilder.biomeKey(slot, index)).orElseThrow(), originalBiomes[slot][index]);
		}
		broken[slot] = false;
	}

	private static List<Object> key(DynamicContentDefinition definition) {
		return List.of(definition.name(), definition.dimension().levelShape());
	}

	/** Points a carrier holder at a new value and keeps the registry's value-to-key and value-to-id maps right. */
	@SuppressWarnings("unchecked")
	static <T> void swap(Registry<T> registry, Holder.Reference<T> holder, T next) {
		T old = holder.value();
		if (old == next) return;
		try {
			BIND_VALUE.invoke(holder, (Object) next);
			Map<Object, Object> byValue = (Map<Object, Object>) BY_VALUE.invoke((MappedRegistry<T>) registry);
			byValue.remove(old);
			byValue.put(next, holder);
			Reference2IntMap<Object> toId = (Reference2IntMap<Object>) TO_ID.invoke((MappedRegistry<T>) registry);
			int id = toId.removeInt(old);
			if (id >= 0) toId.put(next, id);
		} catch (Throwable error) {
			throw new IllegalStateException("Could not rebind " + holder.key(), error);
		}
	}
}
