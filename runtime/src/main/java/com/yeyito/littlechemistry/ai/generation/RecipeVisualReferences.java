package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Collects the artwork of every recipe ingredient: written into the job workspace as PNG files the model Reads, and
 * digested (as indexed palette/rows text, unchanged since 5.4) into the recipe's cache identity.
 */
public final class RecipeVisualReferences {
	private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String DIGEST_FIELD = "visualReferenceDigest";
	public static final String FAMILY_RECIPES_FIELD = "familyRecipes";
	private static final ConcurrentHashMap<StaticIngredient, JsonObject> STATIC_INGREDIENTS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Identifier, JsonArray> NATIVE_ENTITY_PROFILES = new ConcurrentHashMap<>();

	private RecipeVisualReferences() {
	}

	static Bundle forRequest(JsonObject recipeContext) {
		Set<IngredientReference> ingredients = new LinkedHashSet<>();
		collectIngredientReferences(ingredientContext(recipeContext), ingredients);
		Bundle bundle = build(ingredients);
		if (recipeContext != null && recipeContext.has(DIGEST_FIELD)) {
			String advertised = recipeContext.get(DIGEST_FIELD).getAsString();
			if (!bundle.digest().equals(advertised)) {
				throw new IllegalArgumentException("Recipe visual-reference digest no longer matches installed ingredient artwork");
			}
		}
		return bundle;
	}

	/**
	 * The part of a recipe request that names this recipe's own ingredients. Context added for the model alone, such as
	 * a workstation family's existing recipes, mentions other items and must not count as this recipe's artwork.
	 */
	static JsonObject ingredientContext(JsonObject recipeContext) {
		if (recipeContext == null || !recipeContext.has(FAMILY_RECIPES_FIELD)) return recipeContext;
		JsonObject own = recipeContext.deepCopy();
		own.remove(FAMILY_RECIPES_FIELD);
		return own;
	}

	/** Returns the cache identity of the references that the listed ingredient stacks will supply. */
	public static String digestForStacks(List<ItemStack> stacks) {
		Set<IngredientReference> references = ingredientReferences(stacks);
		// Every crafting lookup keys on this digest, and building it reads artwork (milliseconds for a full grid):
		// remember it per ingredient set while the catalog (generated artwork) stays the same.
		Object catalog = DynamicContentCatalog.definitions();
		Set<IngredientReference> key = Set.copyOf(references);
		synchronized (DIGESTS) {
			if (digestsCatalog != catalog) {
				DIGESTS.clear();
				digestsCatalog = catalog;
			}
			String known = DIGESTS.get(key);
			if (known != null) return known;
		}
		String digest = build(references, true, true).digest();
		synchronized (DIGESTS) {
			if (digestsCatalog == catalog) DIGESTS.put(key, digest);
		}
		return digest;
	}

	private static final java.util.Map<Set<IngredientReference>, String> DIGESTS = new java.util.LinkedHashMap<>(256,
			0.75f, true) {
		@Override
		protected boolean removeEldestEntry(java.util.Map.Entry<Set<IngredientReference>, String> eldest) {
			return size() > 4096;
		}
	};
	private static Object digestsCatalog;

	/**
	 * The digest a saved recipe is keyed by after loading: always the current one. A stored digest only records the
	 * artwork the recipe was invented from; installed or generated artwork drifting since (a game or mod update, a
	 * different runtime layout) must never make an invented recipe unreachable or get it pruned from the world.
	 */
	public static String migrateCompatibleDigestForStacks(List<ItemStack> stacks, String storedDigest) {
		return digestForStacks(stacks);
	}

	private static Set<IngredientReference> ingredientReferences(List<ItemStack> stacks) {
		Set<IngredientReference> ingredients = new LinkedHashSet<>();
		for (ItemStack stack : stacks) {
			if (stack == null || stack.isEmpty()) continue;
			Identifier itemId = stack.getItem().builtInRegistryHolder().unwrapKey()
					.map(key -> key.identifier()).orElseGet(() -> Identifier.fromNamespaceAndPath(
							Engine.NAMESPACE, "unregistered_" + Integer.toUnsignedString(
									System.identityHashCode(stack.getItem()), 16)));
			Identifier dynamicId = DynamicContentObjects.CONTENT_ID == null
					? null : stack.get(DynamicContentObjects.CONTENT_ID);
			var equippable = stack.get(DataComponents.EQUIPPABLE);
			Identifier equipmentAssetId = equippable != null && equippable.assetId().isPresent()
					? equippable.assetId().get().identifier() : null;
			Identifier itemModelId = stack.get(DataComponents.ITEM_MODEL);
			ingredients.add(new IngredientReference(itemId, dynamicId, equipmentAssetId, itemModelId));
		}
		return ingredients;
	}

	private static Bundle build(Set<IngredientReference> ingredientSet) {
		return build(ingredientSet, true, true);
	}

	private static Bundle build(Set<IngredientReference> ingredientSet, boolean includeWorldCarriers,
			boolean includeEntityProfiles) {
		List<IngredientReference> ingredients = ingredientSet.stream()
				.sorted(Comparator.comparing(IngredientReference::cacheIdentity)).toList();
		JsonObject root = new JsonObject();
		root.addProperty("representation", "text-only indexed textures: RRGGBBAA palette plus hexadecimal rows");
		JsonArray entries = new JsonArray();
		for (IngredientReference ingredient : ingredients) {
			entries.add(encodeIngredient(ingredient, includeWorldCarriers));
		}
		root.add("ingredients", entries);
		JsonArray entityProfileIdentities = includeEntityProfiles
				? nativeEntityProfileIdentities(ingredients) : new JsonArray();
		JsonArray entityProfiles = includeEntityProfiles ? nativeEntityProfiles(ingredients) : new JsonArray();
		JsonObject canonical = root.deepCopy();
		// Cache identity uses declarative profile coordinates, never optional client-class decompilation output. This keeps
		// integrated and dedicated servers bit-identical while still staging any materialized model bundle that is available.
		if (!entityProfileIdentities.isEmpty()) canonical.add("nativeEntityProfiles", entityProfileIdentities);
		return new Bundle(root, digest(canonical.toString()), entityProfiles);
	}

	private static JsonArray nativeEntityProfileIdentities(List<IngredientReference> ingredients) {
		JsonArray result = new JsonArray();
		Set<String> seen = new java.util.TreeSet<>();
		for (IngredientReference ingredient : ingredients) {
			for (MinecraftReferenceExporter.NativeEntityProfile profile
					: MinecraftReferenceExporter.nativeEntityProfiles(ingredient.itemId())) {
				String key = profile.texturePath() + "|" + profile.modelClass() + "|" + profile.factoryMethod();
				if (!seen.add(key)) continue;
				JsonObject encoded = new JsonObject();
				encoded.addProperty("texturePath", profile.texturePath());
				encoded.addProperty("modelClass", profile.modelClass());
				encoded.addProperty("factoryMethod", profile.factoryMethod());
				result.add(encoded);
			}
		}
		return result;
	}

	private static JsonArray nativeEntityProfiles(List<IngredientReference> ingredients) {
		JsonArray result = new JsonArray();
		Set<String> seen = new java.util.HashSet<>();
		for (IngredientReference ingredient : ingredients) {
			JsonArray profiles = NATIVE_ENTITY_PROFILES.computeIfAbsent(
					ingredient.itemId(), RecipeVisualReferences::loadNativeEntityProfiles);
			for (JsonElement element : profiles) {
				JsonObject profile = element.getAsJsonObject();
				String key = profile.get("texturePath").getAsString() + "|"
						+ profile.getAsJsonObject("nativeModel").get("modelClass").getAsString() + "|"
						+ profile.getAsJsonObject("nativeModel").get("factoryMethod").getAsString();
				if (seen.add(key)) result.add(profile.deepCopy());
			}
		}
		return result;
	}

	private static JsonArray loadNativeEntityProfiles(Identifier itemId) {
		JsonArray result = new JsonArray();
		for (MinecraftReferenceExporter.NativeEntityProfile profile
				: MinecraftReferenceExporter.nativeEntityProfiles(itemId)) {
			try {
				result.add(MinecraftReferenceExporter.materializeNativeEntityProfile(profile));
			} catch (Exception | LinkageError ignored) {
				// Dedicated or unusual mod runtimes may omit a client model class. The texture remains available and the
				// model can pair another indexed entity texture/source explicitly with read_entity_reference.
			}
		}
		return result;
	}

	private static JsonObject encodeIngredient(IngredientReference ingredient, boolean includeWorldCarriers) {
		if (ingredient.dynamicId() == null) {
			StaticIngredient installed = new StaticIngredient(
					ingredient.itemId(), ingredient.equipmentAssetId(), ingredient.itemModelId());
			return (includeWorldCarriers
					? STATIC_INGREDIENTS.computeIfAbsent(installed, RecipeVisualReferences::encodeInstalledIngredient)
					: encodeInstalledIngredient(installed, false)).deepCopy();
		}
		JsonObject output = new JsonObject();
		output.addProperty("ingredient", ingredient.identity());
		if (ingredient.equipmentAssetId() != null) {
			output.addProperty("equipmentAssetId", ingredient.equipmentAssetId().toString());
		}
		if (ingredient.itemModelId() != null) output.addProperty("itemModelId", ingredient.itemModelId().toString());
		JsonArray references = new JsonArray();
		if (ingredient.dynamicId() != null && Engine.NAMESPACE.equals(ingredient.dynamicId().getNamespace())) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(ingredient.dynamicId().getPath());
			if (definition != null) appendDynamicReferences(references, definition);
		}
		// Dynamic identity supplies its authored definition, while exact per-stack ITEM_MODEL/EQUIPPABLE overrides may add
		// installed layers of their own. Supplying both keeps exact-component recipe visuals composable.
		appendInstalledReferences(references, ingredient.itemId(), ingredient.equipmentAssetId(), ingredient.itemModelId(),
				includeWorldCarriers);
		output.add("textures", references);
		if (references.isEmpty()) {
			output.addProperty("note", "No conventional installed texture resource was available for this ingredient.");
		}
		return output;
	}

	private static JsonObject encodeInstalledIngredient(StaticIngredient ingredient) {
		return encodeInstalledIngredient(ingredient, true);
	}

	private static JsonObject encodeInstalledIngredient(StaticIngredient ingredient, boolean includeWorldCarriers) {
		JsonObject output = new JsonObject();
		output.addProperty("ingredient", ingredient.itemId().toString());
		if (ingredient.equipmentAssetId() != null) {
			output.addProperty("equipmentAssetId", ingredient.equipmentAssetId().toString());
		}
		if (ingredient.itemModelId() != null) output.addProperty("itemModelId", ingredient.itemModelId().toString());
		JsonArray references = new JsonArray();
		appendInstalledReferences(references, ingredient.itemId(), ingredient.equipmentAssetId(), ingredient.itemModelId(),
				includeWorldCarriers);
		output.add("textures", references);
		if (references.isEmpty()) {
			output.addProperty("note", "No conventional installed texture resource was available for this ingredient.");
		}
		return output;
	}

	private static void appendInstalledReferences(JsonArray references, Identifier itemId,
			Identifier equipmentAssetId, Identifier itemModelId, boolean includeWorldCarriers) {
		List<String> paths = includeWorldCarriers
				? MinecraftReferenceExporter.referencesForItem(itemId, equipmentAssetId, itemModelId)
				: MinecraftReferenceExporter.referencesForItemWithoutWorldCarriers(
						itemId, equipmentAssetId, itemModelId);
		for (String path : paths) {
			try {
				JsonObject reference = JsonParser.parseString(MinecraftReferenceExporter.materialize(path)).getAsJsonObject();
				reference.addProperty("referencePath", "reference/vanilla/" + path);
				references.add(reference);
			} catch (Exception ignored) {
				// Missing/broken optional mod resources are omitted; a raster fallback is deliberately impossible.
			}
		}
	}

	private static void appendDynamicReferences(JsonArray references, DynamicContentDefinition definition) {
		addTexture(references, "generated base/inventory texture", definition.texture());
		definition.itemVisuals().states().forEach(state ->
				addTexture(references, "generated item state " + state.id(), state.texture()));
		if (definition.itemVisuals().heldModel() != null) {
			addTexture(references, "generated held-model skin", definition.itemVisuals().heldModel().skin().texture());
		}
		if (definition.armorDisplayTexture() != null) {
			JsonObject equipped = addTexture(references, "generated equipped armor texture", definition.armorDisplayTexture());
			if (definition.armorGeometry() != null) {
				equipped.add("authoredGeometry", DynamicContentJson.encodeArmorGeometry(definition.armorGeometry()));
			}
		}
		if (definition.blockModel() != null) definition.blockModel().textures().forEach(texture ->
				addTexture(references, "generated block model texture " + texture.id(), texture.texture()));
		if (definition.entityModel() != null) definition.entityModel().textures().forEach(texture -> {
			JsonObject reference = addTexture(references, "generated entity model texture " + texture.id(), texture.texture());
			if (definition.entityModel().rig() != null) {
				reference.add("authoredRig", com.yeyito.littlechemistry.content.DynamicRigJson.encode(definition.entityModel().rig()));
			}
		});
	}

	private static JsonObject addTexture(JsonArray references, String role, DynamicTextureSpec texture) {
		return addTexture(references, role, texture.width(), texture.height(), texture.palette(), texture.rows());
	}

	private static JsonObject addTexture(JsonArray references, String role, DynamicArmorDisplayTextureSpec texture) {
		return addTexture(references, role, 64, 32, texture.palette(), texture.rows());
	}

	private static JsonObject addTexture(JsonArray references, String role, int width, int height,
			List<String> paletteValues, List<String> rowValues) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("role", role);
		encoded.addProperty("width", width);
		encoded.addProperty("height", height);
		JsonArray palette = new JsonArray();
		paletteValues.forEach(palette::add);
		encoded.add("palette", palette);
		JsonArray rows = new JsonArray();
		rowValues.forEach(rows::add);
		encoded.add("rows", rows);
		references.add(encoded);
		return encoded;
	}

	private static void collectIngredientReferences(JsonElement element, Set<IngredientReference> result) {
		if (element == null || element.isJsonNull()) return;
		if (element instanceof JsonArray array) {
			for (JsonElement child : array) collectIngredientReferences(child, result);
			return;
		}
		if (!(element instanceof JsonObject object)) return;
		if (object.has("itemId") && object.get("itemId").isJsonPrimitive()) {
			try {
				Identifier itemId = Identifier.parse(object.get("itemId").getAsString());
				Identifier dynamicId = object.has("dynamicContentId")
						? Identifier.parse(object.get("dynamicContentId").getAsString()) : null;
				Identifier equipmentAssetId = object.has("equipmentAssetId")
						? Identifier.parse(object.get("equipmentAssetId").getAsString()) : null;
				Identifier itemModelId = object.has("itemModelId")
						? Identifier.parse(object.get("itemModelId").getAsString()) : null;
				result.add(new IngredientReference(itemId, dynamicId, equipmentAssetId, itemModelId));
			} catch (RuntimeException ignored) {
				// Request validation owns malformed recipe values; visual collection only handles valid resource IDs.
			}
		}
		for (var entry : object.entrySet()) collectIngredientReferences(entry.getValue(), result);
	}

	private static String digest(String canonical) {
		try {
			return java.util.HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	/**
	 * The references of one request. {@code references} keeps the indexed text that the cache digest covers; the model
	 * sees the same textures as PNG files written into its workspace.
	 */
	static record Bundle(JsonObject references, String digest, JsonArray entityProfiles) {
		/** Writes every ingredient texture as a PNG under {@code workspace} and returns the prompt section naming them. */
		String promptSection(java.nio.file.Path workspace) throws java.io.IOException {
			StringBuilder lines = new StringBuilder();
			for (JsonElement element : references.getAsJsonArray("ingredients")) {
				JsonObject ingredient = element.getAsJsonObject();
				String identity = ingredient.get("ingredient").getAsString();
				for (JsonElement textureElement : ingredient.getAsJsonArray("textures")) {
					JsonObject texture = textureElement.getAsJsonObject();
					String written = writePng(workspace, identity, texture);
					if (written != null) lines.append("- ").append(identity).append(": ").append(written).append('\n');
				}
			}
			if (lines.isEmpty()) return "";
			return """

					## Recipe ingredient artwork
					Read these PNG files before designing: enlarged copies, with the exact-size original beside each (same
					name without the @Nx suffix). They show what the ingredients look like; draw the result as new artwork
					that follows from them rather than tracing or recolouring one.
					""" + lines + "\n";
		}

		/**
		 * Native entity references with their texture as a PNG path instead of indexed rows; the cuboid/UV translation
		 * stays textual. Empty when the ingredients have no paired native model.
		 */
		String entityReferenceSection(java.nio.file.Path workspace) throws java.io.IOException {
			if (entityProfiles.isEmpty()) return "";
			JsonArray profiles = new JsonArray();
			for (JsonElement element : entityProfiles) {
				JsonObject profile = element.getAsJsonObject().deepCopy();
				String path = profile.get("texturePath").getAsString();
				profile.remove("texture");
				java.awt.image.BufferedImage image = MinecraftReferenceExporter.image(
						path.substring("reference/vanilla/".length()));
				profile.addProperty("texturePng", ReferencePngs.write(workspace,
						path.substring(0, path.length() - ".json".length()), image.getWidth(), image.getHeight(),
						ReferencePngs.argb(image)));
				profiles.add(profile);
			}
			return """

					## Focused native entity texture/UV references
					Native bones and boxes in DynamicRigBuilder's rig format (pivots, rotations, texOffs, per-face skin rectangles)
					on the texture in `texturePng` (Read it). Source material, not a design to clone.

					""" + PRETTY_GSON.toJson(profiles) + "\n";
		}

		private static String writePng(java.nio.file.Path workspace, String identity, JsonObject texture)
				throws java.io.IOException {
			if (texture.has("referencePath")) {
				String path = texture.get("referencePath").getAsString();
				java.awt.image.BufferedImage image;
				try {
					image = MinecraftReferenceExporter.image(path.substring("reference/vanilla/".length()));
				} catch (java.io.IOException | RuntimeException missing) {
					return null;
				}
				String view = ReferencePngs.write(workspace, path.substring(0, path.length() - ".json".length()),
						image.getWidth(), image.getHeight(), ReferencePngs.argb(image));
				return view + " (" + path.substring("reference/vanilla/".length(), path.length() - ".json".length())
						+ ", " + image.getWidth() + "x" + image.getHeight() + ")";
			}
			List<String> palette = new java.util.ArrayList<>();
			texture.getAsJsonArray("palette").forEach(value -> palette.add(value.getAsString()));
			List<String> rows = new java.util.ArrayList<>();
			texture.getAsJsonArray("rows").forEach(value -> rows.add(value.getAsString()));
			DynamicTextureSpec decoded = new DynamicTextureSpec(palette, rows);
			String role = texture.get("role").getAsString();
			String slug = role.replaceFirst("^generated ", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
			String base = "reference/recipe/" + identity.replace(':', '/') + "/" + slug;
			String view = ReferencePngs.write(workspace, base, decoded.width(), decoded.height(), decoded.argb());
			return view + " (" + role + ", " + decoded.width() + "x" + decoded.height() + ")";
		}
	}

	private record IngredientReference(Identifier itemId, Identifier dynamicId, Identifier equipmentAssetId,
			Identifier itemModelId) {
		private IngredientReference {
			if (itemId == null) throw new IllegalArgumentException("Ingredient item ID is required");
		}

		String identity() {
			return (dynamicId == null ? itemId : dynamicId).toString().toLowerCase(Locale.ROOT);
		}

		String cacheIdentity() {
			return identity() + (equipmentAssetId == null ? "" : "|equipment=" + equipmentAssetId)
					+ (itemModelId == null ? "" : "|model=" + itemModelId);
		}

		@Override public boolean equals(Object other) {
			return other instanceof IngredientReference reference && cacheIdentity().equals(reference.cacheIdentity());
		}

		@Override public int hashCode() {
			return cacheIdentity().hashCode();
		}
	}

	private record StaticIngredient(Identifier itemId, Identifier equipmentAssetId, Identifier itemModelId) {
	}
}
