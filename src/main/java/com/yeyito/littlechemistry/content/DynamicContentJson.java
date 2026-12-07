package com.yeyito.littlechemistry.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class DynamicContentJson {
	/** Formats 20 and 21 belonged to an abandoned development schema and must be restored from a format-19 backup. */
	public static final int CURRENT_FORMAT = 32; // 32: generated realm terrain (levelgen), realm atmosphere, plain blocks (block.plain), realm rules, arrival, links; 31: workstation recipesFrom (families)
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Gson COMPACT_GSON = new GsonBuilder().create();

	private DynamicContentJson() {
	}

	public static byte[] encode(UUID serverId, long revision, List<DynamicContentDefinition> definitions) {
		return encode(serverId, revision, definitions, false);
	}

	/** The same document without indentation: about half the bytes, for the client sync payload's size limit. */
	public static byte[] encodeCompact(UUID serverId, long revision, List<DynamicContentDefinition> definitions) {
		return encode(serverId, revision, definitions, true);
	}

	private static byte[] encode(UUID serverId, long revision, List<DynamicContentDefinition> definitions,
			boolean compact) {
		JsonObject root = new JsonObject();
		root.addProperty("format", CURRENT_FORMAT);
		root.addProperty("serverId", serverId.toString());
		root.addProperty("revision", revision);
		JsonArray entries = new JsonArray();
		definitions.stream().map(DynamicContentJson::encodeDefinition).forEach(entries::add);
		root.add("definitions", entries);
		return (compact ? COMPACT_GSON : GSON).toJson(root).getBytes(StandardCharsets.UTF_8);
	}

	/** Returns the complete canonical persisted representation of one generated definition. */
	public static JsonObject encodeDefinition(DynamicContentDefinition definition) {
		JsonObject entry = new JsonObject();
		entry.addProperty("type", definition.type().serializedName());
		entry.addProperty("name", definition.name());
		entry.addProperty("displayName", definition.displayName());
		entry.addProperty("description", definition.description());
		entry.addProperty("rarity", definition.rarityTier().serializedName());
		entry.addProperty("textureSeed", definition.textureSeed());
		entry.addProperty("textureHash", definition.textureHash());
		if (definition.texture() != null) entry.add("texture", encodeTexture(definition.texture()));
		if (definition.armorDisplayTexture() != null) {
			entry.addProperty("armorDisplayTextureHash", definition.armorDisplayTextureHash());
			entry.add("armorDisplayTexture", encodeArmorDisplayTexture(definition.armorDisplayTexture()));
		}
		if (definition.armorGeometry() != null) entry.add("armorGeometry", encodeArmorGeometry(definition.armorGeometry()));
		if (definition.blockModel() != null) entry.add("blockModel", encodeBlockModel(definition.blockModel()));
		if (definition.entityModel() != null) entry.add("entityModel", encodeEntityModel(definition.entityModel()));
		if (!definition.itemVisuals().states().isEmpty()) {
			entry.add("itemVisuals", encodeItemVisuals(definition.itemVisuals()));
		}
		if (definition.itemVisuals().heldModel() != null) {
			entry.add("heldModel", encodeHeldModel(definition.itemVisuals().heldModel()));
		}
		if (definition.storage() != null) {
			JsonObject storage = new JsonObject();
			storage.addProperty("rows", definition.storage().rows());
			storage.addProperty("acceptsContainerItems", definition.storage().acceptsContainerItems());
			entry.add("storage", storage);
		}
		if (definition.fluid() != null) entry.add("fluid", encodeFluid(definition.fluid()));
		if (definition.abilities() != null) {
			entry.add("abilities", com.yeyito.littlechemistry.ability.AbilityJson.encode(definition.abilities()));
		}
		if (!definition.components().isEmpty()) entry.add("components", definition.components().json());
		if (definition.alchemy() != null) entry.add("alchemy", DynamicAlchemyJson.encode(definition.alchemy()));
		if (definition.connections() != null) {
			entry.add("connections", com.yeyito.littlechemistry.transport.TransportJson.encodeConnections(definition.connections()));
		}
		if (definition.transport() != null) {
			entry.add("transport", com.yeyito.littlechemistry.transport.TransportJson.encodeTransport(definition.transport()));
		}
		if (!definition.sounds().isEmpty()) {
			JsonArray sounds = new JsonArray();
			definition.sounds().forEach(sound -> sounds.add(sound.encode()));
			entry.add("sounds", sounds);
		}
		if (definition.playerForm() != null) entry.add("playerForm", DynamicPlayerFormJson.encode(definition.playerForm()));
		if (definition.enchantment() != null) {
			entry.add("enchantment", DynamicEnchantmentJson.encode(definition.enchantment()));
		}
		if (definition.art() != null) entry.add("art", com.yeyito.littlechemistry.art.DynamicArtJson.encode(definition.art()));
		if (definition.worldgen() != null) {
			entry.add("worldgen", com.yeyito.littlechemistry.worldgen.DynamicWorldgenJson.encode(definition.worldgen()));
		}
		if (!definition.renderFx().isEmpty()) entry.add("renderFx", DynamicRenderFxJson.encode(definition.renderFx()));
		if (definition.dimension() != null) {
			entry.add("dimension", com.yeyito.littlechemistry.dimension.RealmJson.encode(definition.dimension()));
		}
		if (!definition.fx().isEmpty()) {
			entry.add("fx", com.yeyito.littlechemistry.screenfx.DynamicFxJson.encode(definition.fx()));
		}
		if (definition.progression() != null) {
			entry.add("progression", com.yeyito.littlechemistry.progression.ProgressionJson.encode(definition.progression()));
		}
		if (definition.weather() != null) {
			entry.add("weather", com.yeyito.littlechemistry.weather.DynamicWeatherJson.encode(definition.weather()));
		}
		if (definition.screens() != null) {
			entry.add("screens", com.yeyito.littlechemistry.screen.ScreenJson.encode(definition.screens()));
		}
		if (definition.npc() != null) entry.add("npc", com.yeyito.littlechemistry.npc.DynamicNpcJson.encode(definition.npc()));
		if (!definition.host().equals(com.yeyito.littlechemistry.runtime.Engine.NAMESPACE)) {
			entry.addProperty("host", definition.host());
		}
		entry.add("customParticles", encodeCustomParticles(definition.customParticles()));
		if (definition.workstation() != null) {
			entry.add("workstation", DynamicWorkstationJson.encode(definition.workstation()));
		}
		switch (definition.type()) {
			case BLOCK -> entry.add("block", encodeBlock(definition.block()));
			case ITEM -> entry.add("item", encodeItem(definition.item()));
			case ARMOR -> entry.add("armor", encodeArmor(definition.armor()));
			case ENTITY -> entry.add("entity", encodeEntity(definition.entity()));
		}
		entry.addProperty("behaviorSource", definition.behaviorSource());
		return entry;
	}

	public static Decoded decode(byte[] bytes) {
		return decode(bytes, true);
	}

	/**
	 * Decodes a catalog received from a server. It is validated exactly like a persisted one, but skips the recovery
	 * digests, which only matter to the world that owns the source workspace and cost two re-encodes per entry.
	 */
	public static Decoded decodeSynchronized(byte[] bytes) {
		return decode(bytes, false);
	}

	private static Decoded decode(byte[] bytes, boolean recoveryDigests) {
		JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
		int format = storedFormat(root);
		if (!isSupportedFormat(format)) {
			throw new IllegalArgumentException("Unsupported dynamic content format");
		}
		UUID serverId = UUID.fromString(root.get("serverId").getAsString());
		long revision = root.get("revision").getAsLong();
		JsonArray encodedDefinitions = root.getAsJsonArray("definitions");
		if (encodedDefinitions.size() > 100_000) {
			throw new IllegalArgumentException("Too many synchronized dynamic content definitions");
		}
		List<DynamicContentDefinition> definitions = new ArrayList<>();
		Map<String, Set<String>> recoveryDefinitionDigests = new HashMap<>();
		for (JsonElement element : encodedDefinitions) {
			JsonObject entry = element.getAsJsonObject();
			DynamicContentDefinition definition = decodeDefinition(entry, format);
			definitions.add(definition);
			if (!recoveryDigests) continue;
			String persistedDigest = digestDefinition(entry);
			JsonObject preNormalization = encodeDefinition(definition);
			preNormalization.addProperty("displayName", entry.get("displayName").getAsString());
			preNormalization.addProperty("description", format >= 11 && entry.has("description")
					? entry.get("description").getAsString() : "");
			String oldDigest = digestDefinition(preNormalization);
			String currentDigest = digestDefinition(encodeDefinition(definition));
			Set<String> compatibleDigests = new java.util.HashSet<>();
			if (!persistedDigest.equals(currentDigest)) compatibleDigests.add(persistedDigest);
			if (!oldDigest.equals(currentDigest)) compatibleDigests.add(oldDigest);
			if (!compatibleDigests.isEmpty()) {
				recoveryDefinitionDigests.put(definition.name(), Set.copyOf(compatibleDigests));
			}
		}
		validateUniqueNames(definitions);
		DynamicBlockDrops.validateCatalog(definitions);
		DynamicFluidSlots.validateCatalog(definitions);
		DynamicAlchemySlots.validateCatalog(definitions);
		com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots.validateCatalog(definitions);
		com.yeyito.littlechemistry.worldgen.NaturalSlots.validateCatalog(definitions);
		com.yeyito.littlechemistry.plain.PlainSlots.validateCatalog(definitions);
		com.yeyito.littlechemistry.dimension.RealmSlots.validateCatalog(definitions);
		com.yeyito.littlechemistry.art.DynamicArtSlots.validateCatalog(definitions);
		return new Decoded(format, serverId, revision, List.copyOf(definitions), Map.copyOf(recoveryDefinitionDigests));
	}

	private static DynamicContentDefinition decodeDefinition(JsonObject entry, int format) {
		DynamicContentType type = DynamicContentType.fromSerializedName(entry.get("type").getAsString());
		String name = entry.get("name").getAsString();
		if (!name.matches("[a-z0-9_]{1,64}")) {
			throw new IllegalArgumentException("Invalid dynamic content name in synchronized data");
		}
		String displayName = entry.get("displayName").getAsString();
		if (displayName.isBlank() || displayName.length() > 64
				|| displayName.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Invalid dynamic content display name in synchronized data");
		}
		String description = format >= 11 && entry.has("description")
				? entry.get("description").getAsString() : "";
		long textureSeed = entry.get("textureSeed").getAsLong();
		String textureHash;
		if (format >= 2) {
			textureHash = entry.get("textureHash").getAsString();
		} else {
			try {
				textureHash = DynamicTextureAsset.sha256(DynamicTextureAsset.generate(textureSeed));
			} catch (java.io.IOException error) {
				throw new IllegalArgumentException("Could not migrate a legacy dynamic texture", error);
			}
		}
		DynamicTextureSpec texture = format >= 3 && entry.has("texture")
				? decodeTexture(entry.getAsJsonObject("texture")) : null;
		String armorDisplayTextureHash = format >= 7 && entry.has("armorDisplayTextureHash")
				? entry.get("armorDisplayTextureHash").getAsString() : null;
		DynamicArmorDisplayTextureSpec armorDisplayTexture = format >= 7 && entry.has("armorDisplayTexture")
				? decodeArmorDisplayTexture(entry.getAsJsonObject("armorDisplayTexture")) : null;
		DynamicArmorGeometry armorGeometry = format >= 24 && entry.has("armorGeometry")
				? decodeArmorGeometry(entry.getAsJsonObject("armorGeometry")) : null;
		DynamicBlockProperties block = type == DynamicContentType.BLOCK
				? format >= 3 && entry.has("block") ? decodeBlock(entry.getAsJsonObject("block")) : DynamicBlockProperties.DEFAULT
				: null;
		DynamicItemProperties item = type == DynamicContentType.ITEM
				? format >= 3 && entry.has("item") ? decodeItem(entry.getAsJsonObject("item")) : DynamicItemProperties.DEFAULT
				: null;
		DynamicArmorProperties armor = type == DynamicContentType.ARMOR
				? format >= 6 && entry.has("armor") ? decodeArmor(entry.getAsJsonObject("armor")) : null
				: null;
		DynamicEntityProperties entity = type == DynamicContentType.ENTITY && entry.has("entity")
				? decodeEntity(entry.getAsJsonObject("entity"), format) : null;
		DynamicRarity rarityTier = format >= 12 && entry.has("rarity")
				? DynamicRarity.parse(entry.get("rarity").getAsString())
				: DynamicRarity.fromProperties(block, item, armor);
		DynamicBlockModel blockModel = type == DynamicContentType.BLOCK && format >= 10 && entry.has("blockModel")
				? decodeBlockModel(entry.getAsJsonObject("blockModel")) : null;
		DynamicEntityModel entityModel = type == DynamicContentType.ENTITY && entry.has("entityModel")
				? decodeCompatibleEntityModel(entry.getAsJsonObject("entityModel")) : null;
		List<DynamicParticleDefinition> customParticles = entry.has("customParticles")
				? decodeCustomParticles(entry.getAsJsonArray("customParticles")) : List.of();
			DynamicWorkstationSpec workstation = format >= 18 && entry.has("workstation")
					? DynamicWorkstationJson.decode(entry.getAsJsonObject("workstation")) : null;
				DynamicItemVisuals itemVisuals = format >= 22 && entry.has("itemVisuals")
						? decodeItemVisuals(entry.getAsJsonArray("itemVisuals")) : DynamicItemVisuals.NONE;
				if (format >= 29 && entry.has("heldModel")) {
					itemVisuals = itemVisuals.withHeldModel(decodeHeldModel(entry.getAsJsonObject("heldModel")));
				}
				DynamicStorageSpec storage = format >= 23 && entry.has("storage")
						? decodeStorage(entry.getAsJsonObject("storage")) : null;
		DynamicFluidSpec fluid = format >= 29 && entry.has("fluid") ? decodeFluid(entry.getAsJsonObject("fluid")) : null;
		com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen = format >= 30 && entry.has("worldgen")
				? com.yeyito.littlechemistry.worldgen.DynamicWorldgenJson.decode(entry.getAsJsonObject("worldgen")) : null;
		com.yeyito.littlechemistry.art.DynamicArtSpec art = format >= 30 && entry.has("art")
				? com.yeyito.littlechemistry.art.DynamicArtJson.decode(entry.getAsJsonObject("art")) : null;
		com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression = format >= 30 && entry.has("progression")
				? com.yeyito.littlechemistry.progression.ProgressionJson.decode(entry.getAsJsonObject("progression")) : null;
		com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather = format >= 30 && entry.has("weather")
				? com.yeyito.littlechemistry.weather.DynamicWeatherJson.decode(entry.getAsJsonObject("weather")) : null;
		DynamicItemComponents components = format >= 30 && entry.has("components")
				? DynamicItemComponents.fromJson(entry.getAsJsonObject("components")) : DynamicItemComponents.NONE;
		DynamicAlchemy alchemy = format >= 30 && entry.has("alchemy")
				? DynamicAlchemyJson.decode(entry.getAsJsonObject("alchemy")) : null;
		var connections = format >= 30 && entry.has("connections")
				? com.yeyito.littlechemistry.transport.TransportJson.decodeConnections(entry.getAsJsonObject("connections")) : null;
		var transport = format >= 30 && entry.has("transport")
				? com.yeyito.littlechemistry.transport.TransportJson.decodeTransport(entry.getAsJsonObject("transport")) : null;
		List<com.yeyito.littlechemistry.sound.DynamicSound> sounds = new ArrayList<>();
		if (format >= 30 && entry.has("sounds")) {
			for (JsonElement sound : entry.getAsJsonArray("sounds")) {
				sounds.add(com.yeyito.littlechemistry.sound.DynamicSound.decode(sound.getAsJsonObject()));
			}
		}
		DynamicPlayerForm playerForm = format >= 30 && entry.has("playerForm")
				? DynamicPlayerFormJson.decode(entry.getAsJsonObject("playerForm")) : null;
		com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities = format >= 30 && entry.has("abilities")
				? com.yeyito.littlechemistry.ability.AbilityJson.decode(entry.getAsJsonObject("abilities")) : null;
		DynamicEnchantmentSpec enchantment = format >= 30 && entry.has("enchantment")
				? DynamicEnchantmentJson.decode(entry.getAsJsonObject("enchantment")) : null;
		DynamicRenderFx renderFx = format >= 30 && entry.has("renderFx")
				? DynamicRenderFxJson.decode(entry.getAsJsonObject("renderFx")) : null;
		com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx = format >= 30 && entry.has("fx")
				? com.yeyito.littlechemistry.screenfx.DynamicFxJson.decode(entry.getAsJsonObject("fx")) : null;
		com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension = format >= 30 && entry.has("dimension")
				? com.yeyito.littlechemistry.dimension.RealmJson.decode(entry.getAsJsonObject("dimension")) : null;
		com.yeyito.littlechemistry.npc.DynamicNpcSpec npc = format >= 30 && entry.has("npc")
				? com.yeyito.littlechemistry.npc.DynamicNpcJson.decode(entry.getAsJsonObject("npc")) : null;
		String behaviorSource;
		if (format >= 9) {
			if (!entry.has("behaviorSource")) {
				throw new IllegalArgumentException("Dynamic content is missing required Java behavior source");
			}
			behaviorSource = entry.get("behaviorSource").getAsString();
		} else if (format == 8) {
			if (!entry.has("behaviorSource")) {
				throw new IllegalArgumentException("Dynamic content is missing required Java behavior source");
			}
			behaviorSource = DynamicBehaviorSource.migrateMonolithicSource(
					entry.get("behaviorSource").getAsString());
		} else {
			String legacySource = format >= 4 && entry.has("behaviorSource")
					? entry.get("behaviorSource").getAsString() : null;
			behaviorSource = DynamicBehaviorSource.completeLegacySource(legacySource);
		}
		return new DynamicContentDefinition(
				type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
					armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
					customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
					components, alchemy, sounds, playerForm, abilities, enchantment, worldgen,
					renderFx, connections, transport, fx, weather,
					format >= 30 && entry.has("screens")
							? com.yeyito.littlechemistry.screen.ScreenJson.decode(entry.getAsJsonObject("screens")) : null,
					progression, dimension,
					art, npc,
					entry.has("host") ? entry.get("host").getAsString() : null
			);
	}

	public static JsonObject encodeFluid(DynamicFluidSpec fluid) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("slot", fluid.slot());
		JsonArray still = new JsonArray();
		fluid.still().forEach(frame -> still.add(encodeTexture(frame)));
		encoded.add("still", still);
		JsonArray flowing = new JsonArray();
		fluid.flowing().forEach(frame -> flowing.add(encodeTexture(frame)));
		encoded.add("flowing", flowing);
		encoded.addProperty("frameTicks", fluid.frameTicks());
		encoded.addProperty("tint", String.format(java.util.Locale.ROOT, "%08X", fluid.tint()));
		encoded.addProperty("fogColor", String.format(java.util.Locale.ROOT, "%06X", fluid.fogColor()));
		encoded.addProperty("fogDistance", fluid.fogDistance());
		encoded.addProperty("lightLevel", fluid.lightLevel());
		encoded.addProperty("viscosity", fluid.viscosity());
		encoded.addProperty("density", fluid.density());
		encoded.addProperty("tickDelay", fluid.tickDelay());
		encoded.addProperty("dropOff", fluid.dropOff());
		encoded.addProperty("slopeFindDistance", fluid.slopeFindDistance());
		encoded.addProperty("infinite", fluid.infinite());
		encoded.addProperty("temperature", fluid.temperature().serializedName());
		encoded.addProperty("damage", fluid.damage());
		encoded.addProperty("drowns", fluid.drowns());
		encoded.addProperty("extinguishes", fluid.extinguishes());
		encoded.addProperty("sound", fluid.sound().serializedName());
		if (fluid.particle() != null) encoded.addProperty("particle", fluid.particle());
		JsonArray contacts = new JsonArray();
		for (DynamicFluidContact contact : fluid.contacts()) {
			JsonObject value = new JsonObject();
			value.addProperty("touching", contact.touching());
			if (contact.sourceBecomes() != null) value.addProperty("sourceBecomes", contact.sourceBecomes());
			if (contact.flowingBecomes() != null) value.addProperty("flowingBecomes", contact.flowingBecomes());
			contacts.add(value);
		}
		encoded.add("contacts", contacts);
		return encoded;
	}

	public static DynamicFluidSpec decodeFluid(JsonObject encoded) {
		List<DynamicTextureSpec> still = new ArrayList<>();
		encoded.getAsJsonArray("still").forEach(frame -> still.add(decodeTexture(frame.getAsJsonObject())));
		List<DynamicTextureSpec> flowing = new ArrayList<>();
		if (encoded.has("flowing")) {
			encoded.getAsJsonArray("flowing").forEach(frame -> flowing.add(decodeTexture(frame.getAsJsonObject())));
		}
		List<DynamicFluidContact> contacts = new ArrayList<>();
		if (encoded.has("contacts")) {
			for (JsonElement element : encoded.getAsJsonArray("contacts")) {
				JsonObject value = element.getAsJsonObject();
				contacts.add(new DynamicFluidContact(value.get("touching").getAsString(),
						value.has("sourceBecomes") ? value.get("sourceBecomes").getAsString() : null,
						value.has("flowingBecomes") ? value.get("flowingBecomes").getAsString() : null));
			}
		}
		return new DynamicFluidSpec(
				encoded.get("slot").getAsInt(), still, flowing,
				encoded.get("frameTicks").getAsInt(),
				(int) Long.parseLong(encoded.get("tint").getAsString(), 16),
				Integer.parseInt(encoded.get("fogColor").getAsString(), 16),
				encoded.get("fogDistance").getAsFloat(),
				encoded.get("lightLevel").getAsInt(),
				encoded.get("viscosity").getAsFloat(),
				encoded.get("density").getAsInt(),
				encoded.get("tickDelay").getAsInt(),
				encoded.get("dropOff").getAsInt(),
				encoded.get("slopeFindDistance").getAsInt(),
				encoded.get("infinite").getAsBoolean(),
				DynamicFluidTemperature.parse(encoded.get("temperature").getAsString()),
				encoded.get("damage").getAsFloat(),
				encoded.get("drowns").getAsBoolean(),
				encoded.get("extinguishes").getAsBoolean(),
				DynamicFluidSound.parse(encoded.get("sound").getAsString()),
				encoded.has("particle") ? encoded.get("particle").getAsString() : null,
				contacts);
	}

	/**
	 * One catalog change: the definitions added or replaced and the names removed between two consecutive revisions.
	 * The same compact document is the network delta and the server's crash journal entry.
	 */
	public static byte[] encodeDelta(UUID serverId, long baseRevision, long revision,
			List<DynamicContentDefinition> upserts, java.util.Collection<String> removals) {
		JsonObject root = new JsonObject();
		root.addProperty("format", CURRENT_FORMAT);
		root.addProperty("serverId", serverId.toString());
		root.addProperty("baseRevision", baseRevision);
		root.addProperty("revision", revision);
		JsonArray encodedUpserts = new JsonArray();
		upserts.stream().map(DynamicContentJson::encodeDefinition).forEach(encodedUpserts::add);
		root.add("upserts", encodedUpserts);
		JsonArray encodedRemovals = new JsonArray();
		removals.stream().sorted().forEach(encodedRemovals::add);
		root.add("removals", encodedRemovals);
		return COMPACT_GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
	}

	public static Delta decodeDelta(byte[] bytes) {
		JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
		int format = storedFormat(root);
		if (!isSupportedFormat(format)) throw new IllegalArgumentException("Unsupported dynamic content format");
		UUID serverId = UUID.fromString(root.get("serverId").getAsString());
		long baseRevision = root.get("baseRevision").getAsLong();
		long revision = root.get("revision").getAsLong();
		if (revision <= baseRevision) throw new IllegalArgumentException("Dynamic content delta does not advance");
		JsonArray encodedUpserts = root.getAsJsonArray("upserts");
		JsonArray encodedRemovals = root.getAsJsonArray("removals");
		if (encodedUpserts.size() > 100_000 || encodedRemovals.size() > 100_000) {
			throw new IllegalArgumentException("Too many synchronized dynamic content changes");
		}
		List<DynamicContentDefinition> upserts = new ArrayList<>(encodedUpserts.size());
		for (JsonElement element : encodedUpserts) upserts.add(decodeDefinition(element.getAsJsonObject(), format));
		validateUniqueNames(upserts);
		List<String> removals = new ArrayList<>(encodedRemovals.size());
		for (JsonElement element : encodedRemovals) {
			String name = element.getAsString();
			if (!name.matches("[a-z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid removed content name");
			removals.add(name);
		}
		return new Delta(serverId, baseRevision, revision, List.copyOf(upserts), List.copyOf(removals));
	}

	public record Delta(UUID serverId, long baseRevision, long revision, List<DynamicContentDefinition> upserts,
			List<String> removals) {
		/**
		 * The catalog after this change, ordered exactly as the server orders it: replaced entries keep their position,
		 * new ones are appended, removed ones drop out. Validated like a whole decoded catalog.
		 */
		public List<DynamicContentDefinition> applyTo(List<DynamicContentDefinition> base) {
			Set<String> removed = Set.copyOf(removals);
			Map<String, DynamicContentDefinition> replacing = new java.util.LinkedHashMap<>();
			for (DynamicContentDefinition upsert : upserts) {
				if (removed.contains(upsert.name())) {
					throw new IllegalArgumentException("A dynamic content delta both replaces and removes " + upsert.name());
				}
				replacing.put(upsert.name(), upsert);
			}
			List<DynamicContentDefinition> result = new ArrayList<>(base.size() + upserts.size());
			for (DynamicContentDefinition definition : base) {
				if (removed.contains(definition.name())) continue;
				DynamicContentDefinition replacement = replacing.remove(definition.name());
				result.add(replacement == null ? definition : replacement);
			}
			result.addAll(replacing.values());
			validateUniqueNames(result);
			DynamicBlockDrops.validateCatalog(result);
			DynamicFluidSlots.validateCatalog(result);
			DynamicAlchemySlots.validateCatalog(result);
			com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots.validateCatalog(result);
			com.yeyito.littlechemistry.worldgen.NaturalSlots.validateCatalog(result);
			com.yeyito.littlechemistry.plain.PlainSlots.validateCatalog(result);
			com.yeyito.littlechemistry.dimension.RealmSlots.validateCatalog(result);
			com.yeyito.littlechemistry.art.DynamicArtSlots.validateCatalog(result);
			return List.copyOf(result);
		}
	}

	private static DynamicStorageSpec decodeStorage(JsonObject encoded) {
		return new DynamicStorageSpec(encoded.get("rows").getAsInt(),
				encoded.has("acceptsContainerItems") && encoded.get("acceptsContainerItems").getAsBoolean());
	}

	static int storedFormat(byte[] bytes) {
		return storedFormat(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject());
	}

	static boolean isSupportedFormat(int format) {
		return format >= 1 && format <= 19 || format >= 22 && format <= CURRENT_FORMAT;
	}

	public static JsonObject encodeArmorGeometry(DynamicArmorGeometry geometry) {
		JsonObject encoded = new JsonObject();
		if (geometry.rig() != null) {
			encoded.addProperty("modelFormat", 2);
			encoded.add("rig", DynamicRigJson.encode(geometry.rig()));
			if (geometry.skin() != null) encoded.add("skin", encodeBlockTexture(geometry.skin()));
			return encoded;
		}
		JsonArray parts = new JsonArray();
		for (DynamicArmorGeometryPart part : geometry.parts()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", part.id());
			value.addProperty("anchor", part.anchor().serializedName());
			value.addProperty("textureU", part.textureU());
			value.addProperty("textureV", part.textureV());
			value.add("origin", coordinates(part.x(), part.y(), part.z()));
			value.add("size", coordinates(part.width(), part.height(), part.depth()));
			value.add("pivot", coordinates(part.pivotX(), part.pivotY(), part.pivotZ()));
			value.add("rotation", coordinates(part.pitch(), part.yaw(), part.roll()));
			value.addProperty("dilation", part.dilation());
			value.addProperty("mirror", part.mirror());
			parts.add(value);
		}
		encoded.add("parts", parts);
		return encoded;
	}

	private static DynamicArmorGeometry decodeArmorGeometry(JsonObject encoded) {
		if (encoded.has("rig")) {
			return DynamicArmorGeometry.rig(DynamicRigJson.decode(encoded.getAsJsonObject("rig")),
					encoded.has("skin") ? decodeBlockTexture(encoded.getAsJsonObject("skin")) : null);
		}
		List<DynamicArmorGeometryPart> parts = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("parts")) {
			JsonObject value = element.getAsJsonObject();
			float[] origin = decodeCoordinates(value.getAsJsonArray("origin"));
			float[] size = decodeCoordinates(value.getAsJsonArray("size"));
			float[] pivot = decodeCoordinates(value.getAsJsonArray("pivot"));
			float[] rotation = decodeCoordinates(value.getAsJsonArray("rotation"));
			parts.add(new DynamicArmorGeometryPart(
					value.get("id").getAsString(),
					DynamicArmorAnchor.parse(value.get("anchor").getAsString()),
					value.get("textureU").getAsInt(), value.get("textureV").getAsInt(),
					origin[0], origin[1], origin[2], size[0], size[1], size[2],
					pivot[0], pivot[1], pivot[2], rotation[0], rotation[1], rotation[2],
					value.get("dilation").getAsFloat(), value.get("mirror").getAsBoolean()));
		}
		return new DynamicArmorGeometry(parts);
	}

	private static String digestDefinition(JsonObject definition) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(definition.toString().getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	private static int storedFormat(JsonObject root) {
		if (root.get("format") == null || !root.get("format").isJsonPrimitive()
				|| !root.getAsJsonPrimitive("format").isNumber()) {
			throw new IllegalArgumentException("Dynamic content format is missing or invalid");
		}
		try {
			BigDecimal encoded = root.getAsJsonPrimitive("format").getAsBigDecimal();
			return encoded.intValueExact();
		} catch (ArithmeticException | NumberFormatException invalid) {
			throw new IllegalArgumentException("Dynamic content format must be an exact integer", invalid);
		}
	}

	static JsonObject encodeTexture(DynamicTextureSpec texture) {
		JsonObject encoded = new JsonObject();
		JsonArray palette = new JsonArray();
		texture.palette().forEach(palette::add);
		encoded.add("palette", palette);
		JsonArray rows = new JsonArray();
		texture.rows().forEach(rows::add);
		encoded.add("rows", rows);
		return encoded;
	}

	static DynamicTextureSpec decodeTexture(JsonObject encoded) {
		List<String> palette = new ArrayList<>();
		encoded.getAsJsonArray("palette").forEach(value -> palette.add(value.getAsString()));
		List<String> rows = new ArrayList<>();
		encoded.getAsJsonArray("rows").forEach(value -> rows.add(value.getAsString()));
		return new DynamicTextureSpec(palette, rows);
	}

	private static JsonArray encodeItemVisuals(DynamicItemVisuals visuals) {
		JsonArray encoded = new JsonArray();
		for (DynamicItemTexture state : visuals.states()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", state.id());
			value.addProperty("hash", state.hash());
			value.add("texture", encodeTexture(state.texture()));
			encoded.add(value);
		}
		return encoded;
	}

	public static JsonObject encodeHeldModel(DynamicHeldModel model) {
		JsonObject encoded = new JsonObject();
		encoded.add("rig", DynamicRigJson.encode(model.rig()));
		encoded.add("skin", encodeBlockTexture(model.skin()));
		if (!model.display().isEmpty()) {
			JsonObject display = new JsonObject();
			for (var entry : model.display().entrySet()) {
				DynamicHeldModel.Display value = entry.getValue();
				JsonObject transform = new JsonObject();
				transform.add("rotation", coordinates(value.rotationX(), value.rotationY(), value.rotationZ()));
				transform.add("translation", coordinates(value.translationX(), value.translationY(), value.translationZ()));
				transform.add("scale", coordinates(value.scaleX(), value.scaleY(), value.scaleZ()));
				display.add(entry.getKey().serializedName(), transform);
			}
			encoded.add("display", display);
		}
		if (model.guiModel()) encoded.addProperty("guiModel", true);
		if (!model.glowingBones().isEmpty()) {
			JsonArray glowing = new JsonArray();
			model.glowingBones().forEach(glowing::add);
			encoded.add("glowingBones", glowing);
		}
		return encoded;
	}

	public static DynamicHeldModel decodeHeldModel(JsonObject encoded) {
		java.util.Map<DynamicHeldView, DynamicHeldModel.Display> display = new java.util.EnumMap<>(DynamicHeldView.class);
		if (encoded.has("display")) {
			for (var entry : encoded.getAsJsonObject("display").entrySet()) {
				JsonObject value = entry.getValue().getAsJsonObject();
				float[] rotation = decodeCoordinates(value.getAsJsonArray("rotation"));
				float[] translation = decodeCoordinates(value.getAsJsonArray("translation"));
				float[] scale = decodeCoordinates(value.getAsJsonArray("scale"));
				display.put(DynamicHeldView.parse(entry.getKey()), new DynamicHeldModel.Display(rotation[0], rotation[1],
						rotation[2], translation[0], translation[1], translation[2], scale[0], scale[1], scale[2]));
			}
		}
		List<String> glowing = new ArrayList<>();
		if (encoded.has("glowingBones")) {
			for (JsonElement bone : encoded.getAsJsonArray("glowingBones")) glowing.add(bone.getAsString());
		}
		return new DynamicHeldModel(DynamicRigJson.decode(encoded.getAsJsonObject("rig")),
				decodeBlockTexture(encoded.getAsJsonObject("skin")), display,
				encoded.has("guiModel") && encoded.get("guiModel").getAsBoolean(), glowing);
	}

	private static DynamicItemVisuals decodeItemVisuals(JsonArray encoded) {
		List<DynamicItemTexture> states = new ArrayList<>();
		for (JsonElement element : encoded) {
			JsonObject value = element.getAsJsonObject();
			states.add(new DynamicItemTexture(value.get("id").getAsString(), value.get("hash").getAsString(),
					decodeTexture(value.getAsJsonObject("texture"))));
		}
		return new DynamicItemVisuals(states);
	}

	private static JsonArray encodeCustomParticles(List<DynamicParticleDefinition> particles) {
		JsonArray encoded = new JsonArray();
		for (DynamicParticleDefinition particle : particles) {
			JsonObject value = new JsonObject();
			value.addProperty("id", particle.id());
			JsonArray frames = new JsonArray();
			for (DynamicParticleFrame frame : particle.frames()) {
				JsonObject encodedFrame = new JsonObject();
				encodedFrame.addProperty("hash", frame.textureHash());
				encodedFrame.add("texture", encodeTexture(frame.texture()));
				frames.add(encodedFrame);
			}
			value.add("frames", frames);
			value.addProperty("frameTicks", particle.frameTicks());
			value.addProperty("loop", particle.loop());
			value.addProperty("lifetimeTicks", particle.lifetimeTicks());
			value.addProperty("startSize", particle.startSize());
			value.addProperty("endSize", particle.endSize());
			value.addProperty("startColor", particle.startColor());
			value.addProperty("endColor", particle.endColor());
			value.addProperty("gravity", particle.gravity());
			value.addProperty("friction", particle.friction());
			value.addProperty("collision", particle.collision());
			value.addProperty("emissive", particle.emissive());
			value.addProperty("spin", particle.spin());
			encoded.add(value);
		}
		return encoded;
	}

	private static List<DynamicParticleDefinition> decodeCustomParticles(JsonArray encoded) {
		List<DynamicParticleDefinition> particles = new ArrayList<>();
		for (JsonElement element : encoded) {
			JsonObject value = element.getAsJsonObject();
			List<DynamicParticleFrame> frames = new ArrayList<>();
			for (JsonElement frameElement : value.getAsJsonArray("frames")) {
				JsonObject frame = frameElement.getAsJsonObject();
				frames.add(new DynamicParticleFrame(
						frame.get("hash").getAsString(), decodeTexture(frame.getAsJsonObject("texture"))));
			}
			particles.add(new DynamicParticleDefinition(
					value.get("id").getAsString(),
					frames,
					value.get("frameTicks").getAsInt(),
					value.get("loop").getAsBoolean(),
					value.get("lifetimeTicks").getAsInt(),
					value.get("startSize").getAsFloat(),
					value.get("endSize").getAsFloat(),
					value.get("startColor").getAsString(),
					value.get("endColor").getAsString(),
					value.get("gravity").getAsFloat(),
					value.get("friction").getAsFloat(),
					value.get("collision").getAsBoolean(),
					value.get("emissive").getAsBoolean(),
					value.get("spin").getAsFloat()
			));
		}
		return List.copyOf(particles);
	}

	private static JsonObject encodeBlockModel(DynamicBlockModel model) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("particleTexture", model.particleTexture());
		JsonArray textures = new JsonArray();
		for (DynamicBlockTexture texture : model.textures()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", texture.id());
			value.addProperty("hash", texture.hash());
			value.add("texture", encodeTexture(texture.texture()));
			textures.add(value);
		}
		encoded.add("textures", textures);
		encoded.add("faces", encodeBlockFaces(model.faces()));
		JsonArray elements = new JsonArray();
		for (DynamicBlockModelElement element : model.elements()) elements.add(encodeBlockModelElement(element));
		encoded.add("elements", elements);
		if (model.rig() != null) encoded.add("rig", encodeBlockRig(model.rig()));
		return encoded;
	}

	/** Format 30: the rig, its skin's texture ID, eased states and glowing bones; the skin's pixels are a model texture. */
	private static JsonObject encodeBlockRig(DynamicBlockRig rig) {
		JsonObject encoded = new JsonObject();
		encoded.add("rig", DynamicRigJson.encode(rig.rig()));
		encoded.addProperty("skin", rig.skin().id());
		if (!rig.ease().isEmpty()) {
			JsonObject ease = new JsonObject();
			rig.ease().forEach(ease::addProperty);
			encoded.add("ease", ease);
		}
		if (!rig.glowingBones().isEmpty()) {
			JsonArray glowing = new JsonArray();
			rig.glowingBones().forEach(glowing::add);
			encoded.add("glowingBones", glowing);
		}
		return encoded;
	}

	private static DynamicBlockRig decodeBlockRig(JsonObject encoded, List<DynamicBlockTexture> textures) {
		String skinId = encoded.get("skin").getAsString();
		DynamicBlockTexture skin = null;
		for (DynamicBlockTexture texture : textures) if (texture.id().equals(skinId)) skin = texture;
		if (skin == null) throw new IllegalArgumentException("Block rig skin '" + skinId + "' is not a model texture");
		java.util.Map<String, Float> ease = new java.util.LinkedHashMap<>();
		if (encoded.has("ease")) {
			for (var entry : encoded.getAsJsonObject("ease").entrySet()) ease.put(entry.getKey(), entry.getValue().getAsFloat());
		}
		List<String> glowing = new ArrayList<>();
		if (encoded.has("glowingBones")) {
			for (JsonElement element : encoded.getAsJsonArray("glowingBones")) glowing.add(element.getAsString());
		}
		return new DynamicBlockRig(DynamicRigJson.decode(encoded.getAsJsonObject("rig")), skin, ease, glowing);
	}

	public static JsonObject encodeBlockModelElement(DynamicBlockModelElement element) {
		JsonObject encoded = new JsonObject();
		encoded.add("from", coordinates(element.fromX(), element.fromY(), element.fromZ()));
		encoded.add("to", coordinates(element.toX(), element.toY(), element.toZ()));
		encoded.addProperty("collision", element.collision());
		encoded.add("faces", encodeBlockFaces(element.faces()));
		DynamicBlockElementRotation rotation = element.rotation();
		if (rotation != null) {
			JsonObject value = new JsonObject();
			value.add("origin", coordinates(rotation.originX(), rotation.originY(), rotation.originZ()));
			value.add("angles", coordinates(rotation.x(), rotation.y(), rotation.z()));
			if (rotation.rescale()) value.addProperty("rescale", true);
			encoded.add("rotation", value);
		}
		return encoded;
	}

	static JsonObject encodeEntityModel(DynamicEntityModel model) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("profile", model.profile().serializedName());
		if (model.usesRig()) {
			encoded.addProperty("modelFormat", 2);
			encoded.add("texture", encodeBlockTexture(model.vanillaTexture()));
			encoded.add("rig", DynamicRigJson.encode(model.rig()));
		} else if (model.usesVanillaModel()) {
			encoded.add("texture", encodeBlockTexture(model.vanillaTexture()));
		} else {
			encoded.add("geometry", encodeBlockModel(model.geometry()));
		}
		return encoded;
	}

	/** Format 14 entity branches stored the raw cuboid model; tagged profiles were introduced afterward. */
	static DynamicEntityModel decodeCompatibleEntityModel(JsonObject encoded) {
		return encoded.has("profile")
				? decodeEntityModel(encoded)
				: new DynamicEntityModel(decodeBlockModel(encoded));
	}

	private static DynamicEntityModel decodeEntityModel(JsonObject encoded) {
		DynamicEntityVisualProfile profile = DynamicEntityVisualProfile.parse(encoded.get("profile").getAsString());
		if (profile == DynamicEntityVisualProfile.RIG) {
			if (!encoded.has("rig") || !encoded.has("texture") || encoded.has("geometry")) {
				throw new IllegalArgumentException("Rig entity model data is malformed");
			}
			return DynamicEntityModel.rig(DynamicRigJson.decode(encoded.getAsJsonObject("rig")),
					decodeBlockTexture(encoded.getAsJsonObject("texture")));
		}
		if (profile == DynamicEntityVisualProfile.CUSTOM) {
			if (!encoded.has("geometry") || encoded.has("texture")) {
				throw new IllegalArgumentException("Custom entity model data is malformed");
			}
			return new DynamicEntityModel(decodeBlockModel(encoded.getAsJsonObject("geometry")));
		}
		if (!encoded.has("texture") || encoded.has("geometry")) {
			throw new IllegalArgumentException("Vanilla-profile entity model data is malformed");
		}
		return DynamicEntityModel.vanilla(profile, decodeBlockTexture(encoded.getAsJsonObject("texture")));
	}

	static JsonObject encodeBlockTexture(DynamicBlockTexture texture) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("id", texture.id());
		encoded.addProperty("hash", texture.hash());
		encoded.add("texture", encodeTexture(texture.texture()));
		return encoded;
	}

	static DynamicBlockTexture decodeBlockTexture(JsonObject encoded) {
		return new DynamicBlockTexture(encoded.get("id").getAsString(), encoded.get("hash").getAsString(),
				decodeTexture(encoded.getAsJsonObject("texture")));
	}

	private static DynamicBlockModel decodeBlockModel(JsonObject encoded) {
		List<DynamicBlockTexture> textures = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("textures")) {
			JsonObject value = element.getAsJsonObject();
			textures.add(new DynamicBlockTexture(value.get("id").getAsString(), value.get("hash").getAsString(),
					decodeTexture(value.getAsJsonObject("texture"))));
		}
		List<DynamicBlockModelElement> elements = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("elements")) {
			elements.add(decodeBlockModelElement(element.getAsJsonObject()));
		}
		DynamicBlockRig rig = encoded.has("rig") ? decodeBlockRig(encoded.getAsJsonObject("rig"), textures) : null;
		return new DynamicBlockModel(textures, encoded.get("particleTexture").getAsString(),
				decodeBlockFaces(encoded.getAsJsonObject("faces")), elements, rig);
	}

	public static DynamicBlockModelElement decodeBlockModelElement(JsonObject encoded) {
		float[] from = decodeCoordinates(encoded.getAsJsonArray("from"));
		float[] to = decodeCoordinates(encoded.getAsJsonArray("to"));
		DynamicBlockElementRotation rotation = null;
		if (encoded.has("rotation")) {
			JsonObject value = encoded.getAsJsonObject("rotation");
			float[] origin = decodeCoordinates(value.getAsJsonArray("origin"));
			float[] angles = decodeCoordinates(value.getAsJsonArray("angles"));
			rotation = new DynamicBlockElementRotation(origin[0], origin[1], origin[2], angles[0], angles[1], angles[2],
					value.has("rescale") && value.get("rescale").getAsBoolean());
		}
		return new DynamicBlockModelElement(from[0], from[1], from[2], to[0], to[1], to[2],
				encoded.get("collision").getAsBoolean(), decodeBlockFaces(encoded.getAsJsonObject("faces")), rotation);
	}

	private static JsonObject encodeBlockFaces(java.util.Map<net.minecraft.core.Direction, DynamicBlockModelFace> faces) {
		JsonObject encoded = new JsonObject();
		for (var entry : faces.entrySet()) {
			JsonObject face = new JsonObject();
			face.addProperty("texture", entry.getValue().texture());
			if (entry.getValue().uv() != null) {
				DynamicBlockUv uv = entry.getValue().uv();
				JsonArray coordinates = new JsonArray();
				coordinates.add(uv.u0()); coordinates.add(uv.v0()); coordinates.add(uv.u1()); coordinates.add(uv.v1());
				face.add("uv", coordinates);
			}
			encoded.add(entry.getKey().getSerializedName(), face);
		}
		return encoded;
	}

	private static java.util.Map<net.minecraft.core.Direction, DynamicBlockModelFace> decodeBlockFaces(JsonObject encoded) {
		java.util.EnumMap<net.minecraft.core.Direction, DynamicBlockModelFace> faces =
				new java.util.EnumMap<>(net.minecraft.core.Direction.class);
		for (var entry : encoded.entrySet()) {
			net.minecraft.core.Direction direction = net.minecraft.core.Direction.byName(entry.getKey());
			if (direction == null) throw new IllegalArgumentException("Unknown block model face: " + entry.getKey());
			JsonObject face = entry.getValue().getAsJsonObject();
			DynamicBlockUv uv = null;
			if (face.has("uv")) {
				float[] values = decodeCoordinates(face.getAsJsonArray("uv"), 4);
				uv = new DynamicBlockUv(values[0], values[1], values[2], values[3]);
			}
			faces.put(direction, new DynamicBlockModelFace(face.get("texture").getAsString(), uv));
		}
		return faces;
	}

	private static JsonArray coordinates(float... values) {
		JsonArray encoded = new JsonArray();
		for (float value : values) encoded.add(value);
		return encoded;
	}

	private static float[] decodeCoordinates(JsonArray encoded) {
		return decodeCoordinates(encoded, 3);
	}

	private static float[] decodeCoordinates(JsonArray encoded, int expected) {
		if (encoded.size() != expected) throw new IllegalArgumentException("Invalid block model coordinate count");
		float[] values = new float[expected];
		for (int index = 0; index < expected; index++) values[index] = encoded.get(index).getAsFloat();
		return values;
	}

	private static JsonObject encodeArmorDisplayTexture(DynamicArmorDisplayTextureSpec texture) {
		JsonObject encoded = new JsonObject();
		JsonArray palette = new JsonArray();
		texture.palette().forEach(palette::add);
		encoded.add("palette", palette);
		JsonArray rows = new JsonArray();
		texture.rows().forEach(rows::add);
		encoded.add("rows", rows);
		if (!texture.states().isEmpty()) {
			JsonArray states = new JsonArray();
			for (DynamicArmorDisplayTextureSpec.State state : texture.states()) {
				JsonObject encodedState = encodeArmorDisplayTexture(state.sheet());
				encodedState.addProperty("state", state.name());
				encodedState.addProperty("hash", state.hash());
				states.add(encodedState);
			}
			encoded.add("states", states);
		}
		return encoded;
	}

	private static DynamicArmorDisplayTextureSpec decodeArmorDisplayTexture(JsonObject encoded) {
		List<String> palette = new ArrayList<>();
		encoded.getAsJsonArray("palette").forEach(value -> palette.add(value.getAsString()));
		List<String> rows = new ArrayList<>();
		encoded.getAsJsonArray("rows").forEach(value -> rows.add(value.getAsString()));
		List<DynamicArmorDisplayTextureSpec.State> states = new ArrayList<>();
		if (encoded.has("states")) {
			for (var value : encoded.getAsJsonArray("states")) {
				JsonObject state = value.getAsJsonObject();
				states.add(new DynamicArmorDisplayTextureSpec.State(state.get("state").getAsString(),
						state.has("hash") ? state.get("hash").getAsString() : null, decodeArmorDisplayTexture(state)));
			}
		}
		return new DynamicArmorDisplayTextureSpec(palette, rows, states);
	}

	private static JsonObject encodeBlock(DynamicBlockProperties block) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("material", block.material().getSerializedName());
		encoded.addProperty("hardness", block.hardness());
		encoded.addProperty("preferredTool", block.preferredTool().serializedName());
		encoded.addProperty("requiresCorrectTool", block.requiresCorrectTool());
		encoded.addProperty("shape", block.shape().serializedName());
		encoded.addProperty("directional", block.directional());
		encoded.addProperty("rarity", block.rarity().getSerializedName());
		encoded.addProperty("redstonePower", block.redstonePower());
		encoded.addProperty("comparatorPower", block.comparatorPower());
		encoded.addProperty("lightLevel", block.lightLevel());
		encoded.addProperty("visuallyEmissive", block.visuallyEmissive());
		encoded.add("drops", encodeBlockDrops(block.drops()));
		if (block.assembly() != null) encoded.add("assembly", encodeBlockAssembly(block.assembly()));
		if (block.hasBlastResistance()) encoded.addProperty("blastResistance", block.blastResistance());
		if (block.climbable()) encoded.addProperty("climbable", true);
		DynamicBlockRules.encodeInto(encoded, block.rules());
		JsonArray particles = new JsonArray();
		for (DynamicParticleEmitter emitter : block.particles()) {
			JsonObject particle = new JsonObject();
			particle.addProperty("particle", emitter.particle());
			particle.addProperty("chancePerTick", emitter.chancePerTick());
			particle.addProperty("count", emitter.count());
			particle.addProperty("velocity", emitter.velocity());
			particle.addProperty("region", emitter.topSurface() ? "top" : "all");
			particles.add(particle);
		}
		encoded.add("particles", particles);
		return encoded;
	}

	private static JsonObject encodeBlockAssembly(DynamicBlockAssembly assembly) {
		JsonObject encoded = new JsonObject();
		JsonArray variants = new JsonArray();
		for (DynamicBlockAssemblyVariant variant : assembly.variants()) {
			JsonObject encodedVariant = new JsonObject();
			encodedVariant.addProperty("id", variant.id());
			JsonArray cells = new JsonArray();
			for (DynamicBlockAssemblyCell cell : variant.cells()) {
				JsonObject encodedCell = new JsonObject();
				encodedCell.add("offset", coordinates(cell.offsetX(), cell.offsetY(), cell.offsetZ()));
				JsonArray elements = new JsonArray();
				for (DynamicBlockModelElement element : cell.elements()) elements.add(encodeBlockModelElement(element));
				encodedCell.add("elements", elements);
				cells.add(encodedCell);
			}
			encodedVariant.add("cells", cells);
			variants.add(encodedVariant);
		}
		encoded.add("variants", variants);
		return encoded;
	}

	private static DynamicBlockAssembly decodeBlockAssembly(JsonObject encoded) {
		JsonArray encodedVariants = encoded.getAsJsonArray("variants");
		if (encodedVariants == null) throw new IllegalArgumentException("Dynamic block assembly is missing variants");
		List<DynamicBlockAssemblyVariant> variants = new ArrayList<>();
		for (JsonElement variantElement : encodedVariants) {
			JsonObject encodedVariant = variantElement.getAsJsonObject();
			JsonArray encodedCells = encodedVariant.getAsJsonArray("cells");
			if (encodedCells == null) throw new IllegalArgumentException("Dynamic block assembly variant is missing cells");
			List<DynamicBlockAssemblyCell> cells = new ArrayList<>();
			for (JsonElement cellElement : encodedCells) {
				JsonObject encodedCell = cellElement.getAsJsonObject();
				float[] offset = decodeCoordinates(encodedCell.getAsJsonArray("offset"));
				if (offset[0] != Math.rint(offset[0]) || offset[1] != Math.rint(offset[1])
						|| offset[2] != Math.rint(offset[2])) {
					throw new IllegalArgumentException("Dynamic block assembly offsets must be integers");
				}
				JsonArray encodedElements = encodedCell.getAsJsonArray("elements");
				if (encodedElements == null) throw new IllegalArgumentException("Dynamic block assembly cell is missing elements");
				List<DynamicBlockModelElement> elements = new ArrayList<>();
				for (JsonElement element : encodedElements) elements.add(decodeBlockModelElement(element.getAsJsonObject()));
				cells.add(new DynamicBlockAssemblyCell((int) offset[0], (int) offset[1], (int) offset[2], elements));
			}
			variants.add(new DynamicBlockAssemblyVariant(encodedVariant.get("id").getAsString(), cells));
		}
		return new DynamicBlockAssembly(variants);
	}

	private static JsonObject encodeBlockDrops(DynamicBlockDrops drops) {
		JsonObject encoded = new JsonObject();
		JsonArray entries = new JsonArray();
		for (DynamicDropEntry entry : drops.entries()) {
			JsonObject value = new JsonObject();
			value.addProperty("targetKind", entry.targetKind().serializedName());
			value.addProperty("target", entry.target());
			value.addProperty("minCount", entry.minCount());
			value.addProperty("maxCount", entry.maxCount());
			value.addProperty("chance", entry.chance());
			value.addProperty("fortune", entry.fortune().serializedName());
			entries.add(value);
		}
		encoded.add("entries", entries);
		encoded.addProperty("silkTouchDropsSelf", drops.silkTouchDropsSelf());
		encoded.addProperty("explosionDecay", drops.explosionDecay());
		return encoded;
	}

	private static DynamicBlockDrops decodeBlockDrops(JsonObject encoded) {
		JsonArray encodedEntries = encoded.getAsJsonArray("entries");
		if (encodedEntries == null) throw new IllegalArgumentException("Dynamic block drops are missing entries");
		List<DynamicDropEntry> entries = new ArrayList<>();
		for (JsonElement element : encodedEntries) {
			JsonObject value = element.getAsJsonObject();
			entries.add(new DynamicDropEntry(
					DynamicDropTargetKind.parse(value.get("targetKind").getAsString()),
					value.get("target").getAsString(),
					value.get("minCount").getAsInt(),
					value.get("maxCount").getAsInt(),
					value.get("chance").getAsDouble(),
					DynamicFortuneMode.parse(value.get("fortune").getAsString())
			));
		}
		return new DynamicBlockDrops(
				entries,
				encoded.has("silkTouchDropsSelf") && encoded.get("silkTouchDropsSelf").getAsBoolean(),
				encoded.has("explosionDecay") && encoded.get("explosionDecay").getAsBoolean()
		);
	}

	private static DynamicBlockProperties decodeBlock(JsonObject encoded) {
		List<DynamicParticleEmitter> particles = new ArrayList<>();
		JsonArray encodedParticles = encoded.getAsJsonArray("particles");
		if (encodedParticles != null) {
			for (JsonElement element : encodedParticles) {
				JsonObject particle = element.getAsJsonObject();
				particles.add(new DynamicParticleEmitter(
						particle.has("particle") ? particle.get("particle").getAsString()
								: particle.get("type").getAsString(),
						particle.get("chancePerTick").getAsDouble(),
						particle.get("count").getAsInt(),
						particle.get("velocity").getAsDouble(),
						"top".equals(particle.get("region").getAsString())
				));
			}
		}
		return new DynamicBlockProperties(
				DynamicMaterial.parse(encoded.get("material").getAsString()),
				encoded.get("hardness").getAsFloat(),
				DynamicTool.parse(encoded.get("preferredTool").getAsString()),
				encoded.get("requiresCorrectTool").getAsBoolean(),
				encoded.has("shape") ? DynamicBlockShape.parse(encoded.get("shape").getAsString()) : DynamicBlockShape.FULL_CUBE,
				encoded.has("directional") && encoded.get("directional").getAsBoolean(),
				encoded.has("rarity")
						? Rarity.valueOf(encoded.get("rarity").getAsString().toUpperCase(Locale.ROOT))
						: Rarity.COMMON,
				encoded.has("redstonePower") ? encoded.get("redstonePower").getAsInt() : 0,
				encoded.has("comparatorPower") ? encoded.get("comparatorPower").getAsInt() : 0,
				encoded.get("lightLevel").getAsInt(),
				encoded.get("visuallyEmissive").getAsBoolean(),
				particles,
				encoded.get("drops") instanceof JsonObject drops ? decodeBlockDrops(drops) : DynamicBlockDrops.DEFAULT,
				encoded.get("assembly") instanceof JsonObject assembly ? decodeBlockAssembly(assembly) : null,
				encoded.has("blastResistance") ? encoded.get("blastResistance").getAsFloat() : -1.0F,
				encoded.has("climbable") && encoded.get("climbable").getAsBoolean(),
				DynamicBlockRules.decode(encoded)
		);
	}

	private static JsonObject encodeItem(DynamicItemProperties item) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("itemType", item.itemType().serializedName());
		encoded.addProperty("heldType", item.heldType().serializedName());
		encoded.addProperty("maxStack", item.maxStack());
		encoded.addProperty("rarity", item.rarity().getSerializedName());
		encoded.addProperty("foil", item.foil());
		encoded.addProperty("enchantability", item.enchantability());
		encoded.addProperty("tool", item.tool().serializedName());
		encoded.addProperty("breakingPower", item.breakingPower().serializedName());
		encoded.addProperty("breakingSpeed", item.breakingSpeed());
		encoded.addProperty("reach", item.reach());
		encoded.addProperty("craftingUse", item.craftingUse().serializedName());
		encoded.addProperty("fuelBurnTicks", item.fuelBurnTicks());
		if (item.projectileWeapon() != null) {
			DynamicProjectileWeaponSpec weapon = item.projectileWeapon();
			JsonObject projectile = new JsonObject();
			projectile.addProperty("mechanics", weapon.mechanics().serializedName());
			projectile.addProperty("startUsing", weapon.startUsing());
			projectile.addProperty("useDurationTicks", weapon.useDurationTicks());
			projectile.addProperty("useAnimation", weapon.useAnimation().getSerializedName());
			projectile.addProperty("useOnRelease", weapon.useOnRelease());
			JsonArray ammunition = new JsonArray();
			weapon.ammunition().forEach(ammunition::add);
			projectile.add("ammunition", ammunition);
			if (weapon.creativeDefaultAmmunition() != null) {
				projectile.addProperty("creativeDefaultAmmunition", weapon.creativeDefaultAmmunition());
			}
			projectile.addProperty("durability", weapon.durability());
			encoded.add("projectileWeapon", projectile);
		}
		if (item.itemType() != DynamicItemType.TOOL && item.durability() > 0) {
			encoded.addProperty("durability", item.durability());
		}
		if (item.itemType() == DynamicItemType.TOOL) {
			encoded.addProperty("attackDamage", item.attackDamage());
			encoded.addProperty("attackSpeed", item.attackSpeed());
			encoded.addProperty("durability", item.durability());
			encoded.addProperty("damagePerBlock", item.damagePerBlock());
			encoded.addProperty("damagePerAttack", item.damagePerAttack());
		}
		if (item.food() != null) {
			JsonObject food = new JsonObject();
			food.addProperty("hunger", item.food().hunger());
			food.addProperty("saturation", item.food().saturation());
			food.addProperty("consumeSeconds", item.food().consumeSeconds());
			food.addProperty("alwaysEdible", item.food().alwaysEdible());
			JsonArray effects = new JsonArray();
			for (DynamicFoodEffect effect : item.food().effects()) {
				JsonObject encodedEffect = new JsonObject();
				encodedEffect.addProperty("effect", effect.effect().toString());
				encodedEffect.addProperty("durationSeconds", effect.durationSeconds());
				encodedEffect.addProperty("amplifier", effect.amplifier());
				encodedEffect.addProperty("probability", effect.probability());
				encodedEffect.addProperty("ambient", effect.ambient());
				encodedEffect.addProperty("showParticles", effect.showParticles());
				encodedEffect.addProperty("showIcon", effect.showIcon());
				effects.add(encodedEffect);
			}
			food.add("effects", effects);
			encoded.add("food", food);
		}
		if (item.placement() != null) {
			JsonObject placement = new JsonObject();
			placement.addProperty("shape", item.placement().shape().serializedName());
			JsonArray supports = new JsonArray();
			item.placement().supports().forEach(supports::add);
			placement.add("supports", supports);
			placement.addProperty("lightLevel", item.placement().lightLevel());
			placement.addProperty("visuallyEmissive", item.placement().visuallyEmissive());
			encoded.add("placement", placement);
		}
		return encoded;
	}

	private static DynamicItemProperties decodeItem(JsonObject encoded) {
		DynamicItemProperties defaults = DynamicItemProperties.DEFAULT;
		int maxStack = encoded.get("maxStack").getAsInt();
		Rarity rarity = Rarity.valueOf(encoded.get("rarity").getAsString().toUpperCase(Locale.ROOT));
		boolean foil = encoded.get("foil").getAsBoolean();
		int enchantability = encoded.has("enchantability") ? encoded.get("enchantability").getAsInt() : 0;
		double reach = encoded.has("reach") ? encoded.get("reach").getAsDouble() : defaults.reach();
		DynamicTool tool = encoded.has("tool") ? DynamicTool.parse(encoded.get("tool").getAsString()) : defaults.tool();
		DynamicItemType itemType = encoded.has("itemType")
				? DynamicItemType.parse(encoded.get("itemType").getAsString())
				: tool == DynamicTool.NONE ? DynamicItemType.ITEM : DynamicItemType.TOOL;
		DynamicHeldType heldType = encoded.has("heldType")
				? DynamicHeldType.parse(encoded.get("heldType").getAsString())
				: DynamicHeldType.legacyDefaultFor(itemType);
		DynamicCraftingUse craftingUse = encoded.has("craftingUse")
				? DynamicCraftingUse.parse(encoded.get("craftingUse").getAsString())
				: DynamicCraftingUse.CONSUME;
		int fuelBurnTicks = encoded.has("fuelBurnTicks") ? encoded.get("fuelBurnTicks").getAsInt() : 0;
		DynamicProjectileWeaponSpec projectileWeapon = encoded.get("projectileWeapon") instanceof JsonObject projectile
				? decodeProjectileWeapon(projectile) : null;
		JsonObject encodedFood = encoded.get("food") instanceof JsonObject value ? value
				: encoded.get("consumable") instanceof JsonObject legacy ? legacy : null;
		if (itemType == DynamicItemType.ITEM && encodedFood != null) itemType = DynamicItemType.FOOD;
		if (itemType != DynamicItemType.TOOL) {
			DynamicFoodProperties food = null;
			if (encodedFood != null) {
				List<DynamicFoodEffect> effects = new ArrayList<>();
				if (encodedFood.get("effects") instanceof JsonArray encodedEffects) {
					for (JsonElement element : encodedEffects) {
						JsonObject effect = element.getAsJsonObject();
						effects.add(new DynamicFoodEffect(
								Identifier.parse(effect.get("effect").getAsString()),
								effect.get("durationSeconds").getAsFloat(), effect.get("amplifier").getAsInt(),
								effect.has("probability") ? effect.get("probability").getAsFloat() : 1.0F,
								effect.has("ambient") && effect.get("ambient").getAsBoolean(),
								!effect.has("showParticles") || effect.get("showParticles").getAsBoolean(),
								!effect.has("showIcon") || effect.get("showIcon").getAsBoolean()
						));
					}
				}
				food = new DynamicFoodProperties(
						encodedFood.has("hunger") ? encodedFood.get("hunger").getAsInt() : encodedFood.get("nutrition").getAsInt(),
						encodedFood.get("saturation").getAsFloat(), encodedFood.get("consumeSeconds").getAsFloat(),
						encodedFood.get("alwaysEdible").getAsBoolean(), effects);
			}
			DynamicPlacementProperties placement = null;
			if (itemType == DynamicItemType.ITEM && encoded.get("placement") instanceof JsonObject value) {
				List<String> supports = new ArrayList<>();
				value.getAsJsonArray("supports").forEach(support -> supports.add(support.getAsString()));
				placement = new DynamicPlacementProperties(
						DynamicPlacedShape.parse(value.get("shape").getAsString()), supports,
						value.has("lightLevel") ? value.get("lightLevel").getAsInt() : 0,
						value.has("visuallyEmissive") && value.get("visuallyEmissive").getAsBoolean());
			}
			return new DynamicItemProperties(itemType, heldType, maxStack, rarity, foil, enchantability, reach,
					DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0,
					encoded.has("durability") ? encoded.get("durability").getAsInt() : 0, 0, 0,
					food, placement, craftingUse, fuelBurnTicks, projectileWeapon);
		}
		return new DynamicItemProperties(
				DynamicItemType.TOOL, heldType, 1, rarity, foil, enchantability, reach,
				tool,
				encoded.has("breakingPower") ? DynamicBreakingPower.parse(encoded.get("breakingPower").getAsString()) : DynamicBreakingPower.WOOD,
				encoded.has("breakingSpeed") ? encoded.get("breakingSpeed").getAsFloat() : 2.0F,
				encoded.has("attackDamage") ? encoded.get("attackDamage").getAsDouble() : 1.0,
				encoded.has("attackSpeed") ? encoded.get("attackSpeed").getAsDouble() : 1.2,
				encoded.has("durability") ? encoded.get("durability").getAsInt() : 250,
				encoded.has("damagePerBlock") ? encoded.get("damagePerBlock").getAsInt() : 1,
				encoded.has("damagePerAttack") ? encoded.get("damagePerAttack").getAsInt() : 2,
				null,
				null,
					craftingUse,
					fuelBurnTicks,
					projectileWeapon
		);
	}

	private static DynamicProjectileWeaponSpec decodeProjectileWeapon(JsonObject encoded) {
		List<String> ammunition = new ArrayList<>();
		if (encoded.get("ammunition") instanceof JsonArray values) values.forEach(value -> ammunition.add(value.getAsString()));
		String animationName = encoded.has("useAnimation") ? encoded.get("useAnimation").getAsString() : "bow";
		ItemUseAnimation animation = null;
		for (ItemUseAnimation candidate : ItemUseAnimation.values()) {
			if (candidate.getSerializedName().equals(animationName)) animation = candidate;
		}
		if (animation == null) throw new IllegalArgumentException("Unknown projectile use animation: " + animationName);
		return new DynamicProjectileWeaponSpec(
				DynamicProjectileMechanics.parse(encoded.get("mechanics").getAsString()),
				!encoded.has("startUsing") || encoded.get("startUsing").getAsBoolean(),
				encoded.has("useDurationTicks") ? encoded.get("useDurationTicks").getAsInt() : 72_000,
				animation,
				encoded.has("useOnRelease") && encoded.get("useOnRelease").getAsBoolean(),
				ammunition,
				encoded.has("creativeDefaultAmmunition")
						? encoded.get("creativeDefaultAmmunition").getAsString() : null,
				encoded.has("durability") ? encoded.get("durability").getAsInt() : 0);
	}

	private static JsonObject encodeArmor(DynamicArmorProperties armor) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("slot", armor.slot().serializedName());
		encoded.addProperty("rarity", armor.rarity().getSerializedName());
		encoded.addProperty("foil", armor.foil());
		encoded.addProperty("enchantability", armor.enchantability());
		encoded.addProperty("defense", armor.defense());
		encoded.addProperty("toughness", armor.toughness());
		encoded.addProperty("knockbackResistance", armor.knockbackResistance());
		encoded.addProperty("durability", armor.durability());
		return encoded;
	}

	private static DynamicArmorProperties decodeArmor(JsonObject encoded) {
		return new DynamicArmorProperties(
				DynamicArmorSlot.parse(encoded.get("slot").getAsString()),
				Rarity.valueOf(encoded.get("rarity").getAsString().toUpperCase(Locale.ROOT)),
				encoded.get("foil").getAsBoolean(),
				encoded.get("enchantability").getAsInt(),
				encoded.get("defense").getAsDouble(),
				encoded.get("toughness").getAsDouble(),
				encoded.get("knockbackResistance").getAsDouble(),
				encoded.get("durability").getAsInt()
		);
	}

	private static JsonObject encodeEntity(DynamicEntityProperties entity) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("movement", entity.movement().serializedName());
		encoded.addProperty("disposition", entity.disposition().serializedName());
		encoded.addProperty("width", entity.width());
		encoded.addProperty("height", entity.height());
		encoded.addProperty("eyeHeight", entity.eyeHeight());
		encoded.addProperty("maxHealth", entity.maxHealth());
		encoded.addProperty("movementSpeed", entity.movementSpeed());
		encoded.addProperty("attackDamage", entity.attackDamage());
		encoded.addProperty("armor", entity.armor());
		encoded.addProperty("knockbackResistance", entity.knockbackResistance());
		encoded.addProperty("followRange", entity.followRange());
		encoded.addProperty("experienceReward", entity.experienceReward());
		encoded.addProperty("fireImmune", entity.fireImmune());
		encoded.addProperty("ambientSound", entity.ambientSound().toString());
		encoded.addProperty("hurtSound", entity.hurtSound().toString());
		encoded.addProperty("deathSound", entity.deathSound().toString());
		JsonArray drops = new JsonArray();
		for (DynamicEntityDrop drop : entity.drops()) {
			JsonObject value = new JsonObject();
			value.addProperty("item", drop.item().toString());
			value.addProperty("minimum", drop.minimum());
			value.addProperty("maximum", drop.maximum());
			value.addProperty("chance", drop.chance());
			drops.add(value);
		}
		encoded.add("drops", drops);
		if (entity.vehicle() != null) encoded.add("vehicle", encodeVehicle(entity.vehicle()));
		if (entity.creature() != null) {
			encoded.add("creature", com.yeyito.littlechemistry.creature.DynamicCreatureJson.encode(entity.creature()));
		}
		return encoded;
	}

	public static JsonObject encodeVehicle(DynamicVehicleSpec vehicle) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("mode", vehicle.mode().serializedName());
		encoded.addProperty("topSpeed", vehicle.topSpeed());
		encoded.addProperty("acceleration", vehicle.acceleration());
		encoded.addProperty("turnRate", vehicle.turnRate());
		encoded.addProperty("climbRate", vehicle.climbRate());
		encoded.addProperty("stallSpeed", vehicle.stallSpeed());
		encoded.addProperty("stepHeight", vehicle.stepHeight());
		encoded.addProperty("grip", vehicle.grip());
		encoded.addProperty("floats", vehicle.floats());
		encoded.addProperty("rocket", vehicle.rocket());
		JsonArray seats = new JsonArray();
		for (DynamicVehicleSeat seat : vehicle.seats()) {
			JsonArray value = new JsonArray();
			value.add(seat.x());
			value.add(seat.y());
			value.add(seat.z());
			seats.add(value);
		}
		encoded.add("seats", seats);
		if (vehicle.fuel() != null) {
			JsonObject fuel = new JsonObject();
			fuel.addProperty("capacity", vehicle.fuel().capacity());
			fuel.addProperty("burnPerSecond", vehicle.fuel().burnPerSecond());
			JsonObject items = encodeFuelItems(vehicle.fuel().items());
			new java.util.TreeMap<>(vehicle.fuel().tags()).forEach((tag, energy) -> items.addProperty("#" + tag, energy));
			fuel.add("items", items);
			encoded.add("fuel", fuel);
		}
		return encoded;
	}

	/**
	 * Sorted by item: the fuel record's map has no stable order, and an encoding that changed between runs made every
	 * server start rewrite the whole catalog.
	 */
	static JsonObject encodeFuelItems(Map<Identifier, Double> fuelItems) {
		JsonObject items = new JsonObject();
		new java.util.TreeMap<>(fuelItems).forEach((item, energy) -> items.addProperty(item.toString(), energy));
		return items;
	}

	private static DynamicVehicleSpec decodeVehicle(JsonObject encoded) {
		List<DynamicVehicleSeat> seats = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("seats")) {
			JsonArray value = element.getAsJsonArray();
			seats.add(new DynamicVehicleSeat(value.get(0).getAsDouble(), value.get(1).getAsDouble(),
					value.get(2).getAsDouble()));
		}
		DynamicVehicleFuel fuel = null;
		if (encoded.has("fuel")) {
			JsonObject value = encoded.getAsJsonObject("fuel");
			Map<Identifier, Double> items = new java.util.LinkedHashMap<>();
			Map<Identifier, Double> tags = new java.util.LinkedHashMap<>();
			for (var item : value.getAsJsonObject("items").entrySet()) {
				if (item.getKey().startsWith("#")) {
					tags.put(Identifier.parse(item.getKey().substring(1)), item.getValue().getAsDouble());
				} else {
					items.put(Identifier.parse(item.getKey()), item.getValue().getAsDouble());
				}
			}
			fuel = new DynamicVehicleFuel(value.get("capacity").getAsDouble(),
					value.get("burnPerSecond").getAsDouble(), items, tags);
		}
		return new DynamicVehicleSpec(
				DynamicVehicleMode.parse(encoded.get("mode").getAsString()),
				encoded.get("topSpeed").getAsDouble(),
				encoded.get("acceleration").getAsDouble(),
				encoded.get("turnRate").getAsDouble(),
				encoded.get("climbRate").getAsDouble(),
				encoded.get("stallSpeed").getAsDouble(),
				encoded.get("stepHeight").getAsFloat(),
				encoded.get("grip").getAsDouble(),
				encoded.get("floats").getAsBoolean(),
				encoded.get("rocket").getAsBoolean(),
				seats,
				fuel);
	}

	private static DynamicEntityProperties decodeEntity(JsonObject encoded, int format) {
		List<DynamicEntityDrop> drops = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("drops")) {
			JsonObject value = element.getAsJsonObject();
			drops.add(new DynamicEntityDrop(
					Identifier.parse(value.get("item").getAsString()),
					value.get("minimum").getAsInt(),
					value.get("maximum").getAsInt(),
					value.get("chance").getAsDouble()));
		}
		double maxHealth = encoded.get("maxHealth").getAsDouble();
		double armor = encoded.get("armor").getAsDouble();
		// The standalone entity branch briefly persisted values above Minecraft 26.2's effective
		// attribute limits in formats 14 and 15. Clamp those development-world definitions instead
		// of making the entire world catalog unloadable after the schema was corrected.
		if (format <= 15) {
			maxHealth = Math.min(maxHealth, 1024.0);
			armor = Math.min(armor, 30.0);
		}
		return new DynamicEntityProperties(
				DynamicEntityMovement.parse(encoded.get("movement").getAsString()),
				DynamicEntityDisposition.parse(encoded.get("disposition").getAsString()),
				encoded.get("width").getAsFloat(),
				encoded.get("height").getAsFloat(),
				encoded.get("eyeHeight").getAsFloat(),
				maxHealth,
				encoded.get("movementSpeed").getAsDouble(),
				encoded.get("attackDamage").getAsDouble(),
				armor,
				encoded.get("knockbackResistance").getAsDouble(),
				encoded.get("followRange").getAsDouble(),
				encoded.get("experienceReward").getAsInt(),
				encoded.get("fireImmune").getAsBoolean(),
				Identifier.parse(encoded.get("ambientSound").getAsString()),
				Identifier.parse(encoded.get("hurtSound").getAsString()),
				Identifier.parse(encoded.get("deathSound").getAsString()),
				drops,
				encoded.has("vehicle") ? decodeVehicle(encoded.getAsJsonObject("vehicle")) : null,
				encoded.has("creature") ? com.yeyito.littlechemistry.creature.DynamicCreatureJson.decode(
						encoded.getAsJsonObject("creature")) : null);
	}

	private static void validateUniqueNames(List<DynamicContentDefinition> definitions) {
		java.util.Set<String> names = new java.util.HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			if (!names.add(definition.name())) {
				throw new IllegalArgumentException("Duplicate dynamic content name");
			}
		}
	}

	public record Decoded(int format, UUID serverId, long revision, List<DynamicContentDefinition> definitions,
			Map<String, Set<String>> recoveryDefinitionDigests) {
	}
}
