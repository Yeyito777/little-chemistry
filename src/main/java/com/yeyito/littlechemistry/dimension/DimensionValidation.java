package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec;
import com.yeyito.littlechemistry.worldgen.NaturalPool;
import com.yeyito.littlechemistry.worldgen.NaturalSlots;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code verify}'s checks of a realm against the running game: every block, fluid, particle, sound, entity, and
 * generated-content reference resolves (terrain blocks need a natural form), the dimension type and biomes decode with
 * the game's own codecs, and a realm carrier of the right kind is free. Problems are reported together.
 */
public final class DimensionValidation {
	private DimensionValidation() {
	}

	public static void validate(GeneratedContentSpec generated, DynamicContentType type,
			Collection<DynamicContentDefinition> catalog) {
		DynamicDimensionSpec spec = generated.dimension();
		if (spec == null) return;
		Map<String, DynamicContentDefinition> byName = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) byName.put(definition.name(), definition);
		DynamicRealmTerrain terrain = spec.terrain();
		String styleName = terrain.style().name();

		if (terrain.style().noise()) {
			terrainBlock(terrain.stone(), "Terrain stone", generated, type, byName);
			if (terrain.deep() != null) terrainBlock(terrain.deep(), "Terrain deep rock", generated, type, byName);
			fluid(terrain.fluid(), generated, byName);
			for (DynamicRealmBiome biome : spec.biomes()) {
				terrainBlock(biome.top(), "Biome " + biome.id() + " top", generated, type, byName);
				terrainBlock(biome.filler(), "Biome " + biome.id() + " filler", generated, type, byName);
			}
		} else {
			for (String layer : terrain.flatLayers()) {
				terrainBlock(DynamicRealmTerrain.layerBlock(layer), styleName + " layer", generated, type, byName);
			}
		}
		anyBlock(spec.platform(), "Arrival platform", generated, type, byName);
		for (DynamicRealmFeature feature : spec.features()) {
			anyBlock(feature.block(), "Realm feature", generated, type, byName);
			if (feature.ore() != null) blockList(feature.ore().replaces(), "Realm ore replaces");
			if (feature.patch() != null) blockList(feature.patch().on(), "Realm patch on");
		}
		for (DynamicRealmBiome biome : spec.biomes()) {
			particle(biome.particle(), "Biome " + biome.id() + " particle");
			sound(biome.ambientLoop(), "Biome " + biome.id() + " ambientLoop");
			sound(biome.music(), "Biome " + biome.id() + " music");
		}
		for (DynamicRealmMob mob : spec.mobs()) {
			if (!mob.generated()) continue;
			if (mob.entity().equals("self")) {
				if (type != DynamicContentType.ENTITY) ValidationProblems.report("Realm mob self: this result is not an entity");
			} else {
				DynamicContentDefinition target = byName.get(mob.entity().substring("content:".length()));
				if (target == null) ValidationProblems.report("Realm mob " + mob.entity() + ": no generated content by that name");
				else if (target.type() != DynamicContentType.ENTITY) ValidationProblems.report("Realm mob " + mob.entity() + " is not an entity");
			}
		}
		DynamicRealmPortal portal = spec.portal();
		if (portal != null) {
			anyBlock(portal.frame(), "Portal frame", generated, type, byName);
			if (portal.frame().startsWith("minecraft:")) {
				BlockState frame = vanilla(portal.frame(), "Portal frame");
				if (frame != null && (frame.isAir() || frame.canBeReplaced() || !frame.getFluidState().isEmpty())) {
					ValidationProblems.report("Portal frame " + portal.frame() + " must be a solid block");
				}
			}
			item(portal.activation(), "Portal activation", byName);
			particle(portal.particle(), "Portal particle");
			sound(portal.sound(), "Portal sound");
		}

		java.util.Set<String> biomeIds = new java.util.HashSet<>();
		for (DynamicRealmBiome biome : spec.biomes()) biomeIds.add(biome.id());
		com.yeyito.littlechemistry.ambience.AtmosphereValidation.validate(spec.atmosphere(), generated.sounds(),
				generated.fx(), biomeIds, byName);

		MinecraftServer server = DynamicDimensions.server();
		if (server != null) {
			var access = server.registryAccess();
			try {
				RealmBuilder.dimensionType(access, spec, spec.openSky() ? 0 : DynamicDimensionSpec.SKY_SLOTS);
			} catch (RuntimeException invalid) {
				ValidationProblems.report("Realm sky/dimension: " + invalid.getMessage());
			}
			for (DynamicRealmBiome biome : spec.biomes()) {
				try {
					RealmBuilder.biome(access, spec, biome, null, byName, null, false, ValidationProblems::report);
				} catch (RuntimeException invalid) {
					ValidationProblems.report("Biome " + biome.id() + ": " + invalid.getMessage());
				}
			}
			if (RealmSlots.choose(catalog, spec.openSky(), List.of()) < 0) ValidationProblems.report(RealmSlots.full(spec.openSky()));
		}
	}

	/** Terrain blocks are written into chunks: vanilla, or a generated full_cube block with a natural form. */
	private static void terrainBlock(String reference, String what, GeneratedContentSpec generated, DynamicContentType type,
			Map<String, DynamicContentDefinition> byName) {
		if (reference.equals("self")) {
			boolean ownStorage = generated.workstation() != null || generated.storage() != null;
			boolean natural = type == DynamicContentType.BLOCK && generated.worldgen() != null
					&& DynamicWorldgenSpec.poolFor(generated.block(), ownStorage) == NaturalPool.CUBE
					&& generated.worldgen().needsSlot(type, generated.block(), ownStorage);
			if (!natural) {
				ValidationProblems.report(what + ": self is used as terrain, so this result must be a full_cube block with "
						+ "a worldgen spec (an ore or patch rule gives it a natural form)");
			}
			return;
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = byName.get(reference.substring("content:".length()));
			if (target == null) {
				ValidationProblems.report(what + ": no generated content named " + reference.substring("content:".length()));
			} else if (target.fluid() == null && NaturalSlots.pool(target) != NaturalPool.CUBE) {
				ValidationProblems.report(what + ": " + reference + " has no natural form (terrain needs a full_cube block "
						+ "whose worldgen spec has an ore or patch rule)");
			}
			return;
		}
		vanilla(reference, what);
	}

	private static void anyBlock(String reference, String what, GeneratedContentSpec generated, DynamicContentType type,
			Map<String, DynamicContentDefinition> byName) {
		if (reference.equals("self")) {
			if (type != DynamicContentType.BLOCK || generated.block() == null) ValidationProblems.report(what + ": self is not a block");
			else if (generated.block().assembly() != null) ValidationProblems.report(what + ": a multi-block assembly cannot be placed");
			return;
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = byName.get(reference.substring("content:".length()));
			if (target == null) ValidationProblems.report(what + ": no generated content named " + reference.substring("content:".length()));
			else if (target.type() != DynamicContentType.BLOCK || target.block() == null) ValidationProblems.report(what + ": " + reference + " is not a block");
			else if (target.block().assembly() != null) ValidationProblems.report(what + ": " + reference + " is a multi-block assembly");
			return;
		}
		vanilla(reference, what);
	}

	private static void fluid(String reference, GeneratedContentSpec generated, Map<String, DynamicContentDefinition> byName) {
		if (reference.equals("minecraft:air")) return;
		if (reference.equals("self")) {
			if (generated.fluid() == null) ValidationProblems.report("Terrain fluid self: this result is not a fluid bucket");
			return;
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = byName.get(reference.substring("content:".length()));
			if (target == null || target.fluid() == null) {
				ValidationProblems.report("Terrain fluid " + reference + " is not a generated fluid");
			}
			return;
		}
		BlockState state = vanilla(reference, "Terrain fluid");
		if (state != null && state.getFluidState().isEmpty() && !state.isAir()) {
			// A solid "sea" (e.g. sand or ice) is allowed: the land fills below sea level with it.
			return;
		}
	}

	private static @Nullable BlockState vanilla(String reference, String what) {
		try {
			return WorldgenRefs.state(reference);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
			return null;
		}
	}

	private static void blockList(List<String> references, String what) {
		try {
			WorldgenRefs.blocks(references);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
		}
		for (String tag : WorldgenRefs.unknownBlockTags(references)) ValidationProblems.report(what + ": unknown block tag " + tag);
	}

	private static void item(String reference, String what, Map<String, DynamicContentDefinition> byName) {
		if (reference.equals("self")) return;
		if (reference.startsWith("content:")) {
			if (!byName.containsKey(reference.substring("content:".length()))) {
				ValidationProblems.report(what + ": no generated content named " + reference.substring("content:".length()));
			}
			return;
		}
		try {
			WorldgenRefs.item(reference);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
		}
	}

	private static void particle(@Nullable String id, String what) {
		if (id == null) return;
		Identifier parsed = Identifier.tryParse(id);
		var particle = parsed == null ? null : BuiltInRegistries.PARTICLE_TYPE.getValue(parsed);
		if (particle == null) ValidationProblems.report(what + ": unknown particle " + id);
		else if (!(particle instanceof SimpleParticleType)) {
			ValidationProblems.report(what + ": " + id + " needs options (block, colour, ...); use a simple particle such as "
					+ "minecraft:end_rod, minecraft:white_ash, minecraft:portal");
		}
	}

	private static void sound(@Nullable String id, String what) {
		if (id == null) return;
		Identifier parsed = Identifier.tryParse(id);
		if (parsed == null || !BuiltInRegistries.SOUND_EVENT.containsKey(parsed)) {
			ValidationProblems.report(what + ": unknown sound event " + id);
		}
	}
}
