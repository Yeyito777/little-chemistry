package com.yeyito.littlechemistry.content;

import java.util.List;
import java.util.Set;

/**
 * An entity's look. Exactly one form: {@code rig} (format 2, bones on one skin), legacy {@code custom} cuboid
 * {@code geometry} (format 1), or a skin ({@code vanillaTexture}) on one of the fixed animated vanilla profiles.
 */
public record DynamicEntityModel(
		DynamicEntityVisualProfile profile,
		DynamicBlockModel geometry,
		DynamicBlockTexture vanillaTexture,
		DynamicRig rig
) {
	public DynamicEntityModel {
		if (profile == null) throw new IllegalArgumentException("Entity visual profile is required");
		if (profile == DynamicEntityVisualProfile.RIG) {
			if (rig == null || vanillaTexture == null || geometry != null) {
				throw new IllegalArgumentException("A rig entity model requires a rig and its skin only");
			}
			rig.validateForEntity(vanillaTexture.texture().width(), vanillaTexture.texture().height());
		} else if (rig != null) {
			throw new IllegalArgumentException("Only the rig profile takes a rig");
		} else if (profile == DynamicEntityVisualProfile.CUSTOM) {
			if (geometry == null || vanillaTexture != null) {
				throw new IllegalArgumentException("A custom entity model requires cuboid geometry only");
			}
			geometry.validateFor(DynamicBlockShape.CUSTOM);
		} else {
			if (geometry != null || vanillaTexture == null) {
				throw new IllegalArgumentException("A vanilla entity model profile requires one compatible skin only");
			}
			vanillaTexture.texture().requireDimensions(profile.textureWidth(), profile.textureHeight());
		}
	}

	public DynamicEntityModel(DynamicEntityVisualProfile profile, DynamicBlockModel geometry,
			DynamicBlockTexture vanillaTexture) {
		this(profile, geometry, vanillaTexture, null);
	}

	/** Compatibility constructor for the original generated-cuboid entity format. */
	public DynamicEntityModel(DynamicBlockModel geometry) {
		this(DynamicEntityVisualProfile.CUSTOM, geometry, null, null);
	}

	public static DynamicEntityModel vanilla(DynamicEntityVisualProfile profile, DynamicBlockTexture texture) {
		if (profile == DynamicEntityVisualProfile.CUSTOM || profile == DynamicEntityVisualProfile.RIG) {
			throw new IllegalArgumentException("The " + profile.serializedName() + " profile is not a vanilla model");
		}
		return new DynamicEntityModel(profile, null, texture, null);
	}

	/** Format 2: a bone rig on one skin. */
	public static DynamicEntityModel rig(DynamicRig rig, DynamicBlockTexture skin) {
		return new DynamicEntityModel(DynamicEntityVisualProfile.RIG, null, skin, rig);
	}

	public boolean usesVanillaModel() {
		return profile.usesVanillaModel();
	}

	public boolean usesRig() {
		return rig != null;
	}

	public List<DynamicBlockTexture> textures() {
		return geometry == null ? List.of(vanillaTexture) : geometry.textures();
	}

	public List<DynamicBlockModelElement> elements() {
		return geometry == null ? List.of() : geometry.elements();
	}

	public String particleTexture() {
		return geometry == null ? vanillaTexture.id() : geometry.particleTexture();
	}

	public DynamicBlockTexture primaryTexture() {
		return geometry == null ? vanillaTexture : geometry.particleTextureAsset();
	}

	public Set<String> textureHashes() {
		return geometry == null ? Set.of(vanillaTexture.hash()) : geometry.textureHashes();
	}
}
