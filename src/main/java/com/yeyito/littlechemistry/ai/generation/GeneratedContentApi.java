package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicArmorGeometry;
import com.yeyito.littlechemistry.content.DynamicBlockDrops;
import com.yeyito.littlechemistry.content.DynamicBlockElementRotation;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicBlockRig;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigBuilder;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicBlockUv;
import com.yeyito.littlechemistry.content.DynamicParticleFrame;
import com.yeyito.littlechemistry.content.DynamicPlayerShape;
import com.yeyito.littlechemistry.content.DynamicItemTexture;
import com.yeyito.littlechemistry.content.DynamicTextureAsset;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationParticleEffect;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Small, general-purpose source helpers for generated factories; all runtime records remain directly available. */
public final class GeneratedContentApi {
	private GeneratedContentApi() {
	}

	public static DynamicTextureSpec texture(List<String> palette, String... rows) {
		return new DynamicTextureSpec(palette, List.of(rows));
	}

	public static DynamicBlockTexture modelTexture(String id, DynamicTextureSpec texture) throws IOException {
		return new DynamicBlockTexture(id, DynamicTextureAsset.sha256(texture.renderPng()), texture);
	}

	public static DynamicItemTexture itemTexture(String id, DynamicTextureSpec texture) throws IOException {
		return new DynamicItemTexture(id, DynamicTextureAsset.sha256(texture.renderPng()), texture);
	}

	public static DynamicParticleFrame particleFrame(DynamicTextureSpec texture) throws IOException {
		return new DynamicParticleFrame(DynamicTextureAsset.sha256(texture.renderPng()), texture);
	}

	/** Standard AI-crafting-table motion profile with an authored vanilla or {@code custom:<id>} particle. */
	public static DynamicWorkstationParticleEffect workstationParticle(String particle) {
		return new DynamicWorkstationParticleEffect(particle, 2, 0.32, 0.08, 0.04);
	}

	public static DynamicBlockModelFace face(String textureId) {
		return new DynamicBlockModelFace(textureId, null);
	}

	/** Explicit face crop in Minecraft's normalized 0-16 model UV space. */
	public static DynamicBlockModelFace face(String textureId, float u0, float v0, float u1, float v1) {
		return new DynamicBlockModelFace(textureId, new DynamicBlockUv(u0, v0, u1, v1));
	}

	/** Maps the complete authored texture to one face rather than taking the cuboid-coordinate default crop. */
	public static DynamicBlockModelFace fullFace(String textureId) {
		return face(textureId, 0, 0, 16, 16);
	}

	public static Map<Direction, DynamicBlockModelFace> uniformFaces(String textureId) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, face(textureId));
		return faces;
	}

	/** Maps the complete authored texture independently onto every cuboid face. */
	public static Map<Direction, DynamicBlockModelFace> fullFaces(String textureId) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, fullFace(textureId));
		return faces;
	}

	public static DynamicBlockModel presetModel(DynamicBlockTexture texture) {
		return new DynamicBlockModel(List.of(texture), texture.id(), uniformFaces(texture.id()), List.of());
	}

	/** Starts a vanilla-style bone rig (entity models, armor rigs); see {@link DynamicRigBuilder}. */
	public static DynamicRigBuilder rig() {
		return new DynamicRigBuilder();
	}

	/** Format-2 entity model: a rig on one skin whose size sets the box-UV texture size. */
	public static DynamicEntityModel rigModel(DynamicRig rig, DynamicTextureSpec skin) throws IOException {
		return DynamicEntityModel.rig(rig, modelTexture("skin", skin));
	}

	/** Format-2 armor geometry on its own skin; pass a null skin to sample the 64x32 equipped sheet. */
	public static DynamicArmorGeometry armorRig(DynamicRig rig, DynamicTextureSpec skin) throws IOException {
		return DynamicArmorGeometry.rig(rig, skin == null ? null : modelTexture("skin", skin));
	}

	/** The skin of a player form's body add-ons ({@code DynamicPlayerForm.withAddOns(rig, addOnSkin(png))}). */
	public static DynamicBlockTexture addOnSkin(DynamicTextureSpec skin) throws IOException {
		return modelTexture("addons", skin);
	}

	/** A transformation into an invented body: a rig on its own skin, with its hitbox width and height in blocks. */
	public static DynamicPlayerShape playerShape(DynamicRig rig, DynamicTextureSpec skin, float width, float height)
			throws IOException {
		return DynamicPlayerShape.model(DynamicEntityModel.rig(rig, modelTexture("shape", skin)), width, height);
	}

	/**
	 * A 3D model for an item in hands, on the ground and in frames: a rig on one skin (box UV in its texels), in the
	 * icon's pixel grid (x column, y row downward, icon plane at z 7.5..8.5, lower z toward the inventory's view).
	 * Attach with {@code GeneratedContentBuilder.heldModel(...)}; see {@code reference/contracts/held-model.md}.
	 */
	public static DynamicHeldModel heldModel(DynamicRig rig, DynamicTextureSpec skin) throws IOException {
		return new DynamicHeldModel(rig, modelTexture("held", skin));
	}

	/**
	 * Moving parts for a placed block: a rig on its own skin texture {@code "rig"}, in the cell's rig space (x -8..8 with
	 * +x west, y 0..16 downward from the top, z -8..8 with -z the front; element point = (8 - x, 16 - y, 8 + z)).
	 * Attach with {@code model.withRig(...)}; see {@code reference/contracts/block-rig.md}.
	 */
	public static DynamicBlockRig blockRig(DynamicRig rig, DynamicTextureSpec skin) throws IOException {
		return new DynamicBlockRig(rig, modelTexture(DynamicBlockRig.DEFAULT_SKIN_ID, skin));
	}

	/** One view's placement: rotation degrees X/Y/Z, translation in pixels, uniform scale (Minecraft display terms). */
	public static DynamicHeldModel.Display display(float rotationX, float rotationY, float rotationZ,
			float translationX, float translationY, float translationZ, float scale) {
		return new DynamicHeldModel.Display(rotationX, rotationY, rotationZ, translationX, translationY, translationZ,
				scale);
	}

	/** Block element rotated like a vanilla element: Euler degrees (X, then Y, then Z) about an origin in 0-16 space. */
	public static DynamicBlockModelElement rotate(DynamicBlockModelElement element, float originX, float originY,
			float originZ, float x, float y, float z) {
		return element.rotated(new DynamicBlockElementRotation(originX, originY, originZ, x, y, z, false));
	}

	public static DynamicBlockDrops selfDrops() {
		return DynamicBlockDrops.DEFAULT;
	}

	public static Identifier id(String value) {
		return Identifier.parse(value);
	}

	public static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}
}
