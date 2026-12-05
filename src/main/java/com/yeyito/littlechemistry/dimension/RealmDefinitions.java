package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Small lookups between definitions and the realms they open. */
public final class RealmDefinitions {
	private RealmDefinitions() {
	}

	public static @Nullable DynamicDimensionSpec spec(@Nullable DynamicContentDefinition definition) {
		return definition == null ? null : definition.dimension();
	}

	/** The level key of a realm: {@code little_chemistry:<content id>}. */
	public static ResourceKey<Level> levelKey(String contentName) {
		return ResourceKey.create(Registries.DIMENSION, LittleChemistry.id(contentName));
	}

	/** The content id of a realm level key, or null for any other level. */
	public static @Nullable String contentName(ResourceKey<Level> key) {
		return key.identifier().getNamespace().equals(LittleChemistry.MOD_ID) ? key.identifier().getPath() : null;
	}

	/** Whether {@code dimensionId} is the level id of a realm in this process's catalog (for worldgen filters). */
	public static boolean knownRealm(String dimensionId) {
		for (DynamicContentDefinition definition : DynamicDimensions.realms()) {
			if (levelKey(definition.name()).identifier().toString().equals(dimensionId)) return true;
		}
		return false;
	}
}
