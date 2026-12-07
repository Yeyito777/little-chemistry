package com.yeyito.littlechemistry.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Native Minecraft data components a generated definition puts on every stack it makes, persisted as the vanilla
 * {@link DataComponentPatch} JSON (e.g. {@code "minecraft:glider": {}}). This is how an invention says anything 26.3
 * items express as components (drink animation and sound, bowl remainders, fire immunity, gliding, shields, attribute
 * modifiers, repair materials, cooldown groups, death protection, equippable non-armor) without hooking the game.
 *
 * <p>Holds JSON rather than decoded values: data-driven registry entries exist only once a world is loaded and differ
 * between the server and a client, so the patch is decoded lazily per registry set.</p>
 */
public final class DynamicItemComponents {
	public static final DynamicItemComponents NONE = new DynamicItemComponents(new JsonObject());
	public static final int MAX_COMPONENTS = 32;
	public static final int MAX_JSON_CHARS = 65_536;
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("little_chemistry");

	private final JsonObject json;
	private volatile Decoded decoded;

	private record Decoded(HolderLookup.Provider registries, DataComponentPatch patch) {
	}

	private DynamicItemComponents(JsonObject json) {
		this.json = json;
	}

	/** Restores persisted or synchronized JSON; it is decoded only when a stack needs it. */
	public static DynamicItemComponents fromJson(JsonObject json) {
		if (json == null || json.isEmpty()) return NONE;
		if (json.size() > MAX_COMPONENTS || json.toString().length() > MAX_JSON_CHARS) {
			throw new IllegalArgumentException("Generated item components exceed " + MAX_COMPONENTS
					+ " components or " + MAX_JSON_CHARS + " characters");
		}
		return new DynamicItemComponents(json.deepCopy());
	}

	/**
	 * Encodes a patch for persistence, rejecting what cannot be saved, synchronized, or does not belong to a
	 * generated definition. Messages are written for the model that authored the patch.
	 */
	public static DynamicItemComponents encode(DataComponentPatch patch, HolderLookup.Provider registries) {
		if (patch == null || patch.isEmpty()) return NONE;
		List<String> problems = problems(patch);
		if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
		if (registries == null) throw new IllegalStateException("Item components need a loaded world to encode");
		DataResult<JsonElement> result = DataComponentPatch.CODEC.encodeStart(
				registries.createSerializationContext(JsonOps.INSTANCE), patch);
		JsonElement encoded = result.getOrThrow(message -> new IllegalArgumentException(
				"Item components could not be saved: " + message));
		if (!encoded.isJsonObject()) throw new IllegalArgumentException("Item components did not encode as an object");
		DynamicItemComponents components = fromJson(encoded.getAsJsonObject());
		DataComponentPatch roundTrip = components.decode(registries);
		if (!roundTrip.equals(patch)) {
			throw new IllegalArgumentException("Item components do not survive a save and reload unchanged: "
					+ components.componentIds());
		}
		components.decoded = new Decoded(registries, roundTrip);
		return components;
	}

	/** Problems with a patch independent of registries (engine-owned and unsaveable components). */
	public static List<String> problems(DataComponentPatch patch) {
		List<String> problems = new ArrayList<>();
		if (patch.size() > MAX_COMPONENTS) problems.add("At most " + MAX_COMPONENTS + " item components");
		Set<String> owned = new TreeSet<>();
		Set<String> transientTypes = new TreeSet<>();
		DataComponentPatch.SplitResult split = patch.split();
		Set<DataComponentType<?>> types = new java.util.HashSet<>(split.added().keySet());
		types.addAll(split.removed());
		for (DataComponentType<?> type : types) {
			String id = String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type));
			String owner = EngineOwned.ENGINE_OWNED.get(type);
			if (owner == null && isEngineIdentity(type)) owner = "the engine";
			if (owner != null) owned.add(id + " (set it through " + owner + ")");
			else if (type.isTransient()) transientTypes.add(id);
		}
		if (!owned.isEmpty()) problems.add("Item components owned by the engine: " + String.join(", ", owned));
		if (!transientTypes.isEmpty()) {
			problems.add("Item components that are not saved with stacks cannot be part of a definition: "
					+ String.join(", ", transientTypes));
		}
		return problems;
	}

	private static boolean isEngineIdentity(DataComponentType<?> type) {
		return type == DynamicContentObjects.CONTENT_ID || type == DynamicContentObjects.STORAGE_ID;
	}

	public boolean isEmpty() {
		return json.isEmpty();
	}

	/** A copy of the persisted JSON. */
	public JsonObject json() {
		return json.deepCopy();
	}

	/** Component IDs this definition sets ({@code !id} for removals), sorted, for descriptions and diagnostics. */
	public List<String> componentIds() {
		return List.copyOf(new TreeSet<>(json.keySet()));
	}

	/** The patch for stacks built against {@code registries}; empty when it cannot be decoded there. */
	public DataComponentPatch patch(HolderLookup.Provider registries) {
		if (json.isEmpty() || registries == null) return DataComponentPatch.EMPTY;
		Decoded current = decoded;
		if (current != null && current.registries == registries) return current.patch;
		DataComponentPatch patch;
		try {
			patch = decode(registries);
		} catch (RuntimeException failure) {
			LOGGER.warn("Generated item components {} could not be decoded; stacks will omit them: {}",
					componentIds(), failure.getMessage());
			patch = DataComponentPatch.EMPTY;
		}
		decoded = new Decoded(registries, patch);
		return patch;
	}

	private DataComponentPatch decode(HolderLookup.Provider registries) {
		return DataComponentPatch.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), json)
				.getOrThrow(IllegalArgumentException::new);
	}

	/** True when the patch sets (not removes) {@code type}; reads JSON keys, so it needs no registries. */
	public boolean sets(DataComponentType<?> type) {
		Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
		return id != null && (json.has(id.toString()) || json.has(id.getPath()) && id.getNamespace().equals("minecraft"));
	}


	/** Loaded on first use so that holding an empty component set never initializes Minecraft's registries. */
	private static final class EngineOwned {
		/** Components the definition owns through typed properties, or that would break identity, storage, or naming. */
		static final Map<DataComponentType<?>, String> ENGINE_OWNED = Map.ofEntries(
				Map.entry(DataComponents.MAX_STACK_SIZE, "maxStack in the item properties"),
				Map.entry(DataComponents.MAX_DAMAGE, "durability in the item or armor properties"),
				Map.entry(DataComponents.DAMAGE, "durability in the item or armor properties (stacks start undamaged)"),
				Map.entry(DataComponents.RARITY, "GeneratedContentBuilder.rarity"),
				Map.entry(DataComponents.ENCHANTABLE, "enchantability in the item or armor properties"),
				Map.entry(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, "foil in the item or armor properties"),
				Map.entry(DataComponents.ITEM_NAME, "the display name"),
				Map.entry(DataComponents.CUSTOM_NAME, "the display name"),
				Map.entry(DataComponents.ITEM_MODEL, "the generated icon and visuals"),
				Map.entry(DataComponents.CONTAINER, "DynamicStorageSpec"),
				Map.entry(DataComponents.BLOCK_ENTITY_DATA, "block behavior and persistent state"),
				Map.entry(DataComponents.BLOCK_STATE, "block behavior and persistent state"),
				Map.entry(DataComponents.ENTITY_DATA, "entity behavior"),
				Map.entry(DataComponents.CREATIVE_SLOT_LOCK, "nothing (engine use only)")
		);
	}

	@Override
	public boolean equals(Object other) {
		return this == other || other instanceof DynamicItemComponents components && json.equals(components.json);
	}

	@Override
	public int hashCode() {
		return json.hashCode();
	}

	@Override
	public String toString() {
		return "DynamicItemComponents" + componentIds();
	}
}
