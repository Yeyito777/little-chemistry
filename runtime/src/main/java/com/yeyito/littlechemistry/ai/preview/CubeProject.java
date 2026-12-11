package com.yeyito.littlechemistry.ai.preview;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicBlockAssembly;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyCell;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyVariant;
import com.yeyito.littlechemistry.content.DynamicBlockElementRotation;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicBlockUv;
import com.yeyito.littlechemistry.content.DynamicElementPlates;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Writes what a generated spec draws as a Minecraft resource pack the cube tool reads (model JSON, PNG textures,
 * blockstates, items, lang), so {@code cube check}, {@code zfight}, {@code lint} and renders work on generated content.
 * Element numbers in the model files are the spec's own element order, so cube's "element 12" is the 13th element the
 * factory added. Each {@code visual} state becomes a {@code visual=} blockstate variant; each assembly cell its own model
 * and blockstate ({@code <id>_<variant>_c<cell>}) plus a scene file that places the cells together.
 */
public final class CubeProject {
	public static final String NAMESPACE = "little_chemistry";

	private CubeProject() {
	}

	/** What was written: block/item ids (namespaced) and scene files, relative to the project root. */
	public record Written(List<String> blocks, List<String> items, List<String> scenes) {
		public boolean isEmpty() {
			return blocks.isEmpty() && items.isEmpty();
		}
	}

	/** Replaces {@code root} with the project for {@code content} named {@code id} (a lowercase identifier). */
	public static Written write(GeneratedContentSpec content, String id, String displayName, Path root) throws IOException {
		deleteTree(root);
		Path assets = root.resolve("assets").resolve(NAMESPACE);
		List<String> blocks = new ArrayList<>(), items = new ArrayList<>(), scenes = new ArrayList<>();
		JsonObject lang = new JsonObject();
		DynamicBlockModel model = content.blockModel();
		if (content.block() != null && model != null) {
			writeBlockResult(assets, root, id, displayName, content.block().shape(), model, content.block().assembly(),
					lang, blocks, scenes);
		} else if (content.texture() != null) {
			Path png = assets.resolve("textures/item").resolve(id + ".png");
			Files.createDirectories(png.getParent());
			Files.write(png, content.texture().renderPng());
			JsonObject itemModel = new JsonObject();
			itemModel.addProperty("parent", content.item() != null
					&& content.item().heldType() == com.yeyito.littlechemistry.content.DynamicHeldType.TOOL ? "minecraft:item/handheld"
					: "minecraft:item/generated");
			JsonObject layers = new JsonObject();
			layers.addProperty("layer0", NAMESPACE + ":item/" + id);
			itemModel.add("textures", layers);
			write(assets.resolve("models/item").resolve(id + ".json"), itemModel);
			JsonObject item = new JsonObject();
			item.add("model", modelReference(NAMESPACE + ":item/" + id));
			write(assets.resolve("items").resolve(id + ".json"), item);
			items.add(NAMESPACE + ":" + id);
			lang.addProperty("item." + NAMESPACE + "." + id, displayName);
		}
		if (lang.size() > 0) write(assets.resolve("lang/en_us.json"), lang);
		return new Written(List.copyOf(blocks), List.copyOf(items), List.copyOf(scenes));
	}

	/** Writes a block (shape, model, optional assembly); use {@link #write} for a whole spec. */
	public static Written writeBlock(Path root, String id, String displayName, DynamicBlockShape shape,
			DynamicBlockModel model, DynamicBlockAssembly assembly) throws IOException {
		deleteTree(root);
		Path assets = root.resolve("assets").resolve(NAMESPACE);
		List<String> blocks = new ArrayList<>(), scenes = new ArrayList<>();
		JsonObject lang = new JsonObject();
		writeBlockResult(assets, root, id, displayName, shape, model, assembly, lang, blocks, scenes);
		if (lang.size() > 0) write(assets.resolve("lang/en_us.json"), lang);
		return new Written(List.copyOf(blocks), List.of(), List.copyOf(scenes));
	}

	private static void writeBlockResult(Path assets, Path root, String id, String displayName, DynamicBlockShape shape,
			DynamicBlockModel model, DynamicBlockAssembly assembly, JsonObject lang, List<String> blocks,
			List<String> scenes) throws IOException {
		Map<String, String> textureIds = writeBlockTextures(model, id, assets);
		// Preset shapes other than the full cube (slab, cross, torch...) are drawn by code cube does not have.
		List<DynamicBlockModelElement> elements = shape == DynamicBlockShape.CUSTOM ? model.elements()
				: shape == DynamicBlockShape.FULL_CUBE ? fullCube(model) : List.of();
		if (!elements.isEmpty()) {
			writeBlock(assets, id, elements, model, textureIds);
			blocks.add(NAMESPACE + ":" + id);
			lang.addProperty("block." + NAMESPACE + "." + id, displayName);
			JsonObject item = new JsonObject();
			item.add("model", modelReference(NAMESPACE + ":block/" + id));
			write(assets.resolve("items").resolve(id + ".json"), item);
		}
		if (assembly != null) {
			for (DynamicBlockAssemblyVariant variant : assembly.variants()) {
				StringBuilder scene = new StringBuilder();
				for (int index = 0; index < variant.cells().size(); index++) {
					DynamicBlockAssemblyCell cell = variant.cells().get(index);
					if (cell.elements().isEmpty()) continue;
					String cellId = id + "_" + variant.id() + "_c" + index;
					writeBlock(assets, cellId, cell.elements(), model, textureIds);
					blocks.add(NAMESPACE + ":" + cellId);
					lang.addProperty("block." + NAMESPACE + "." + cellId, displayName + " (" + variant.id() + " cell "
							+ index + ")");
					scene.append("add ").append(cell.offsetX()).append(' ').append(cell.offsetY()).append(' ')
							.append(cell.offsetZ()).append(" block ").append(NAMESPACE).append(':').append(cellId)
							.append('\n');
				}
				String file = "scene_" + id + "_" + variant.id() + ".txt";
				Files.writeString(root.resolve(file), scene.toString(), StandardCharsets.UTF_8);
				scenes.add(file);
			}
		}
	}

	/** A non-custom shape drawn as its six default faces on one full cube (what cube can check of it). */
	private static List<DynamicBlockModelElement> fullCube(DynamicBlockModel model) {
		return List.of(new DynamicBlockModelElement(0, 0, 0, 16, 16, 16, true, model.faces()));
	}

	private static Map<String, String> writeBlockTextures(DynamicBlockModel model, String id, Path assets)
			throws IOException {
		Map<String, String> ids = new LinkedHashMap<>();
		for (DynamicBlockTexture texture : model.textures()) {
			// A rig's skin is box-UV mapped by the rig, not drawn by faces
			if (model.rig() != null && model.rig().skin().id().equals(texture.id())) continue;
			Path png = assets.resolve("textures/block").resolve(id).resolve(texture.id() + ".png");
			Files.createDirectories(png.getParent());
			Files.write(png, texture.texture().renderPng());
			ids.put(texture.id(), NAMESPACE + ":block/" + id + "/" + texture.id());
		}
		return ids;
	}

	/** The model, its {@code visual} variants (textures named {@code <texture>_<visual>}) and the blockstate. */
	private static void writeBlock(Path assets, String id, List<DynamicBlockModelElement> elements,
			DynamicBlockModel model, Map<String, String> textureIds) throws IOException {
		TreeSet<String> used = new TreeSet<>();
		for (DynamicBlockModelElement element : elements) {
			for (DynamicBlockModelFace face : element.faces().values()) used.add(face.texture());
		}
		TreeSet<String> visuals = new TreeSet<>();
		for (String texture : textureIds.keySet()) {
			if (used.contains(texture)) continue; // drawn by a face itself (log_end beside log), not a state variant
			for (String base : used) {
				if (texture.startsWith(base + "_") && texture.length() > base.length() + 1) {
					visuals.add(texture.substring(base.length() + 1));
				}
			}
		}
		JsonObject variants = new JsonObject();
		write(assets.resolve("models/block").resolve(id + ".json"),
				model(elements, used, textureIds, model.particleTexture(), null));
		JsonObject base = new JsonObject();
		base.addProperty("model", NAMESPACE + ":block/" + id);
		if (visuals.isEmpty()) {
			variants.add("", base);
		} else {
			variants.add("visual=base", base);
			for (String visual : visuals) {
				String variantId = id + "_" + visual;
				write(assets.resolve("models/block").resolve(variantId + ".json"),
						model(elements, used, textureIds, model.particleTexture(), visual));
				JsonObject entry = new JsonObject();
				entry.addProperty("model", NAMESPACE + ":block/" + variantId);
				variants.add("visual=" + visual, entry);
			}
		}
		JsonObject blockstate = new JsonObject();
		blockstate.add("variants", variants);
		write(assets.resolve("blockstates").resolve(id + ".json"), blockstate);
	}

	private static JsonObject model(List<DynamicBlockModelElement> elements, TreeSet<String> used,
			Map<String, String> textureIds, String particle, String visual) {
		JsonObject textures = new JsonObject();
		for (String texture : used) textures.addProperty(texture, textureIds.get(visualTexture(texture, visual, textureIds)));
		textures.addProperty("particle", textureIds.get(visualTexture(particle, visual, textureIds)));
		JsonArray encoded = new JsonArray();
		for (DynamicBlockModelElement element : elements) encoded.add(element(element));
		JsonObject model = new JsonObject();
		model.add("textures", textures);
		model.add("elements", encoded);
		return model;
	}

	private static String visualTexture(String texture, String visual, Map<String, String> textureIds) {
		if (visual == null) return texture;
		String swapped = texture + "_" + visual;
		return textureIds.containsKey(swapped) ? swapped : texture;
	}

	static JsonObject element(DynamicBlockModelElement element) {
		JsonObject encoded = new JsonObject();
		encoded.add("from", vector(element.fromX(), element.fromY(), element.fromZ()));
		encoded.add("to", vector(element.toX(), element.toY(), element.toZ()));
		DynamicBlockElementRotation rotation = element.rotation();
		if (rotation != null) {
			JsonObject rotated = new JsonObject();
			rotated.add("origin", vector(rotation.originX(), rotation.originY(), rotation.originZ()));
			rotated.addProperty("x", rotation.x());
			rotated.addProperty("y", rotation.y());
			rotated.addProperty("z", rotation.z());
			if (rotation.rescale()) rotated.addProperty("rescale", true);
			encoded.add("rotation", rotated);
		}
		JsonObject faces = new JsonObject();
		element.faces().entrySet().stream().sorted(Comparator.comparingInt(entry -> entry.getKey().ordinal()))
				.forEach(entry -> {
					DynamicBlockModelFace face = entry.getValue();
					// Little Chemistry's default crop differs from vanilla's past the cell: always write the uv drawn.
					DynamicBlockUv uv = face.uv() != null ? face.uv() : DynamicElementPlates.autoUv(entry.getKey(),
							element.fromX(), element.fromY(), element.fromZ(), element.toX(), element.toY(), element.toZ());
					JsonObject value = new JsonObject();
					value.add("uv", vector(uv.u0(), uv.v0(), uv.u1(), uv.v1()));
					value.addProperty("texture", "#" + face.texture());
					faces.add(entry.getKey().getSerializedName(), value);
				});
		encoded.add("faces", faces);
		return encoded;
	}

	private static JsonArray vector(float... values) {
		JsonArray array = new JsonArray();
		for (float value : values) array.add(Math.round(value * 10000) / 10000.0);
		return array;
	}

	private static JsonObject modelReference(String model) {
		JsonObject reference = new JsonObject();
		reference.addProperty("type", "minecraft:model");
		reference.addProperty("model", model);
		return reference;
	}

	private static void write(Path file, JsonObject json) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json),
				StandardCharsets.UTF_8);
	}

	private static void deleteTree(Path root) throws IOException {
		if (!Files.exists(root)) return;
		try (var walk = Files.walk(root)) {
			for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
		}
	}
}
