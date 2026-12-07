package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicBlockTraitsTest {
	private static final DynamicTextureSpec OPAQUE = texture("405060FF", "405060FF");
	private static final DynamicTextureSpec CUTOUT = texture("405060FF", "00000000");

	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void onlyBlocksCoveredByOpaqueFacesOnEverySideBlockLight() {
		assertTrue(DynamicBlockStateSync.opaque(block(DynamicBlockShape.FULL_CUBE, false, cube("a", OPAQUE)), Direction.NORTH));
		assertFalse(DynamicBlockStateSync.opaque(block(DynamicBlockShape.FULL_CUBE, false, cube("b", CUTOUT)), Direction.NORTH),
				"see-through pixels let light through like glass or leaves");
		assertFalse(DynamicBlockStateSync.opaque(block(DynamicBlockShape.SLAB, false, cube("c", OPAQUE)), Direction.NORTH));
		assertFalse(DynamicBlockStateSync.opaque(block(DynamicBlockShape.CROSS, false, cube("d", OPAQUE)), Direction.NORTH));

		DynamicBlockModel base = cube("e", OPAQUE);
		DynamicBlockModel full = new DynamicBlockModel(base.textures(), "e", base.faces(),
				List.of(element(0, 0, 0, 16, 16, 16, "e")));
		DynamicBlockModel table = new DynamicBlockModel(base.textures(), "e", base.faces(),
				List.of(element(0, 12, 0, 16, 16, 16, "e"), element(1, 0, 1, 3, 12, 3, "e")));
		assertTrue(DynamicBlockStateSync.opaque(block(DynamicBlockShape.CUSTOM, true, full), Direction.EAST));
		assertFalse(DynamicBlockStateSync.opaque(block(DynamicBlockShape.CUSTOM, true, table), Direction.EAST));
	}

	@Test
	void blastResistanceAndClimbingSurviveTheCatalogAndDefaultToStone() {
		DynamicBlockProperties plain = properties();
		assertFalse(plain.hasBlastResistance());
		assertEquals(DynamicBlockProperties.DEFAULT_BLAST_RESISTANCE, plain.effectiveBlastResistance());
		assertFalse(plain.climbable());

		DynamicBlockProperties vault = plain.withBlastResistance(1200).withClimbable(true);
		DynamicContentDefinition decoded = roundTrip(block(DynamicBlockShape.FULL_CUBE, false, cube("f", OPAQUE), vault));
		assertEquals(1200.0F, decoded.block().effectiveBlastResistance());
		assertTrue(decoded.block().climbable());
		DynamicContentDefinition legacy = roundTrip(block(DynamicBlockShape.FULL_CUBE, false, cube("g", OPAQUE), plain));
		assertFalse(legacy.block().hasBlastResistance());
		assertFalse(legacy.block().climbable());

		assertThrows(IllegalArgumentException.class, () -> plain.withBlastResistance(5000));
		assertThrows(IllegalArgumentException.class, () -> plain.withBlastResistance(Float.NaN));
		assertEquals(0.3F, plain.withBlastResistance(0.3F).effectiveBlastResistance());
	}

	@Test
	void aZeroRotationIsDroppedInsteadOfRejected() {
		DynamicBlockModelElement element = element(0, 0, 0, 16, 2, 16, "a")
				.rotated(new DynamicBlockElementRotation(8, 8, 8, 0, 0, 0, false));
		assertNull(element.rotation());
	}

	@Test
	void upToFourParticleEmittersAreAllowed() {
		DynamicParticleEmitter smoke = new DynamicParticleEmitter("smoke", 0.1, 1, 0.01, false);
		new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.NONE, false, DynamicBlockShape.FULL_CUBE,
				false, Rarity.COMMON, 0, 0, 0, false, List.of(smoke, smoke, smoke, smoke), DynamicBlockDrops.DEFAULT);
		assertThrows(IllegalArgumentException.class, () -> new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F,
				DynamicTool.NONE, false, DynamicBlockShape.FULL_CUBE, false, Rarity.COMMON, 0, 0, 0, false,
				List.of(smoke, smoke, smoke, smoke, smoke), DynamicBlockDrops.DEFAULT));
	}

	@Test
	void dustBendsTowardBlocksWhoseBehaviorDrivesRedstone() {
		assertTrue(DynamicRedstone.emitsAtRuntime(withSource("state.setRedstone(15);")));
		assertTrue(DynamicRedstone.emitsAtRuntime(withSource("live.hook(CARRIER, \"getSignal\").before(c -> {});")));
		assertFalse(DynamicRedstone.emitsAtRuntime(withSource("level.hasNeighborSignal(pos);")));
	}

	private static DynamicContentDefinition withSource(String body) {
		DynamicContentDefinition definition = block(DynamicBlockShape.FULL_CUBE, false, cube("h", OPAQUE));
		String source = "public final class GeneratedBehaviorImpl { void run() { " + body + " } }";
		return new DynamicContentDefinition(definition.type(), definition.name(), definition.displayName(),
				definition.description(), DynamicRarity.COMMON, 0L, definition.textureHash(), definition.texture(), null,
				null, definition.block(), null, null, source, definition.blockModel(), List.of(), null);
	}

	private static DynamicContentDefinition roundTrip(DynamicContentDefinition definition) {
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1L, List.of(definition));
		return DynamicContentJson.decode(encoded).definitions().getFirst();
	}

	private static DynamicBlockProperties properties() {
		return new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.NONE, false,
				DynamicBlockShape.FULL_CUBE, false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT);
	}

	private static DynamicBlockModelElement element(float x0, float y0, float z0, float x1, float y1, float z1, String id) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(id, null));
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, true, faces);
	}

	private static DynamicBlockModel cube(String id, DynamicTextureSpec texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(id, null));
		return new DynamicBlockModel(List.of(new DynamicBlockTexture(id, String.format("%064x", (int) id.charAt(0) + 500),
				texture)), id, faces, List.of());
	}

	private static DynamicContentDefinition block(DynamicBlockShape shape, boolean directional, DynamicBlockModel model) {
		return block(shape, directional, model, new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.NONE,
				false, shape, directional, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT));
	}

	private static DynamicContentDefinition block(DynamicBlockShape shape, boolean directional, DynamicBlockModel model,
			DynamicBlockProperties properties) {
		DynamicBlockProperties shaped = new DynamicBlockProperties(properties.material(), properties.hardness(),
				properties.preferredTool(), properties.requiresCorrectTool(), shape, directional, properties.rarity(),
				properties.redstonePower(), properties.comparatorPower(), properties.lightLevel(),
				properties.visuallyEmissive(), properties.particles(), properties.drops(), properties.assembly(),
				properties.blastResistance(), properties.climbable());
		return new DynamicContentDefinition(
				DynamicContentType.BLOCK, "probe_" + model.particleTexture(), "Probe", "", DynamicRarity.COMMON, 0L,
				model.particleTextureAsset().hash(), model.particleTextureAsset().texture(), null, null, shaped, null, null,
				DynamicBehaviorSource.completeLegacySource(null), model, List.of(), null);
	}

	private static DynamicTextureSpec texture(String main, String edge) {
		return new DynamicTextureSpec(List.of(main, edge), Stream.concat(
				Stream.generate(() -> "0".repeat(16)).limit(15), Stream.of("1".repeat(16))).toList());
	}
}
