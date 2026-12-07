package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicBlockOcclusionTest {
	private static final float SOURCE_HEIGHT = 8.0F / 9.0F;
	private static final DynamicTextureSpec OPAQUE = texture("405060FF", "405060FF");
	private static final DynamicTextureSpec CUTOUT = texture("405060FF", "00000000");
	private static final DynamicTextureSpec TRANSLUCENT = texture("405060FF", "8090A080");

	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void opaqueFullCubeHidesFluidLikeStone() {
		DynamicContentDefinition cube = block(DynamicBlockShape.FULL_CUBE, false, cubeModel("a", OPAQUE));

		for (Direction side : Direction.Plane.HORIZONTAL) assertTrue(hides(cube, Direction.NORTH, side, SOURCE_HEIGHT));
		assertTrue(hides(cube, Direction.NORTH, Direction.UP, SOURCE_HEIGHT), "water resting on the block");
		assertFalse(hides(cube, Direction.NORTH, Direction.DOWN, SOURCE_HEIGHT),
				"a lowered water surface below the block stays visible, as under stone");
		assertTrue(hides(cube, Direction.NORTH, Direction.DOWN, 1.0F));
		assertFalse(DynamicBlockOcclusion.seeThrough(cube));
	}

	@Test
	void cutOutOrTranslucentTexturesLetFluidShowLikeGlass() {
		DynamicContentDefinition cutout = block(DynamicBlockShape.FULL_CUBE, false, cubeModel("b", CUTOUT));
		DynamicContentDefinition glass = block(DynamicBlockShape.FULL_CUBE, false, cubeModel("c", TRANSLUCENT));

		for (DynamicContentDefinition definition : List.of(cutout, glass)) {
			for (Direction side : Direction.values()) {
				assertFalse(hides(definition, Direction.NORTH, side, 1.0F));
			}
			assertTrue(DynamicBlockOcclusion.seeThrough(definition));
		}
	}

	@Test
	void slabHidesOnlyTheFaceItCovers() {
		DynamicContentDefinition slab = block(DynamicBlockShape.SLAB, false, cubeModel("d", OPAQUE));

		assertFalse(hides(slab, Direction.NORTH, Direction.EAST, SOURCE_HEIGHT));
		assertFalse(hides(slab, Direction.NORTH, Direction.UP, SOURCE_HEIGHT));
		assertTrue(hides(slab, Direction.NORTH, Direction.DOWN, 1.0F));
	}

	@Test
	void customModelsOccludeWithOpaqueElementsTouchingTheSideAndTurnWithFacing() {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("e", null));
		DynamicBlockModelElement northHalf = new DynamicBlockModelElement(0, 0, 0, 16, 16, 8, true, faces);
		DynamicBlockModel model = cubeModel("e", OPAQUE);
		model = new DynamicBlockModel(model.textures(), model.particleTexture(), model.faces(), List.of(northHalf));
		DynamicContentDefinition custom = block(DynamicBlockShape.CUSTOM, true, model);

		assertTrue(hides(custom, Direction.NORTH, Direction.NORTH, SOURCE_HEIGHT));
		assertFalse(hides(custom, Direction.NORTH, Direction.SOUTH, SOURCE_HEIGHT));
		assertTrue(hides(custom, Direction.EAST, Direction.EAST, SOURCE_HEIGHT));
		assertFalse(hides(custom, Direction.EAST, Direction.NORTH, SOURCE_HEIGHT));
	}

	@Test
	void anElementOnlyHidesFluidBehindAnOpaqueFace() {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			faces.put(direction, new DynamicBlockModelFace(direction == Direction.WEST ? "window" : "f", null));
		}
		DynamicBlockModel model = new DynamicBlockModel(List.of(
				new DynamicBlockTexture("f", hash('f'), OPAQUE),
				new DynamicBlockTexture("window", hash('1'), TRANSLUCENT)),
				"f", faces, List.of(new DynamicBlockModelElement(0, 0, 0, 16, 16, 16, true, faces)));
		DynamicContentDefinition custom = block(DynamicBlockShape.CUSTOM, false, model);

		assertTrue(hides(custom, Direction.NORTH, Direction.EAST, SOURCE_HEIGHT));
		assertFalse(hides(custom, Direction.NORTH, Direction.WEST, SOURCE_HEIGHT));
		assertTrue(DynamicBlockOcclusion.seeThrough(custom));
	}

	@Test
	void plantsAndStateVariantsFollowTheirTextures() {
		DynamicContentDefinition cross = block(DynamicBlockShape.CROSS, false, cubeModel("g", OPAQUE));
		assertFalse(hides(cross, Direction.NORTH, Direction.NORTH, 1.0F));
		assertFalse(DynamicBlockOcclusion.seeThrough(cross));

		DynamicBlockModel cube = cubeModel("h", OPAQUE);
		DynamicBlockModel withOpenState = new DynamicBlockModel(Stream.concat(cube.textures().stream(),
				Stream.of(new DynamicBlockTexture("h_open", hash('2'), CUTOUT))).toList(),
				"h", cube.faces(), List.of());
		assertFalse(hides(block(DynamicBlockShape.FULL_CUBE, false, withOpenState),
				Direction.NORTH, Direction.NORTH, 1.0F), "the open state shows holes in the same face");
	}

	/** Whether fluid on {@code side} of the block, facing it, has its face hidden. */
	private static boolean hides(DynamicContentDefinition definition, Direction facing, Direction side, float height) {
		VoxelShape occluder = DynamicBlockOcclusion.occluder(definition, facing, side);
		return DynamicBlockOcclusion.occludes(occluder, side.getOpposite(), height);
	}

	private static DynamicBlockModel cubeModel(String id, DynamicTextureSpec texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(id, null));
		return new DynamicBlockModel(List.of(new DynamicBlockTexture(id, hash(id.charAt(0)), texture)), id, faces,
				List.of());
	}

	private static DynamicContentDefinition block(DynamicBlockShape shape, boolean directional, DynamicBlockModel model) {
		DynamicBlockProperties properties = new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.NONE,
				false, shape, directional, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT);
		return new DynamicContentDefinition(
				DynamicContentType.BLOCK, "probe", "Probe", "", DynamicRarity.COMMON, 0L, model.particleTextureAsset().hash(),
				model.particleTextureAsset().texture(), null, null, properties, null, null, DynamicBehaviorSource.completeLegacySource(null),
				model, List.of(), null);
	}

	/** A 16x16 texture whose bottom row uses the second colour. */
	private static DynamicTextureSpec texture(String main, String edge) {
		return new DynamicTextureSpec(List.of(main, edge), Stream.concat(
				Stream.generate(() -> "0".repeat(16)).limit(15), Stream.of("1".repeat(16))).toList());
	}

	/** Texture hashes key the opacity cache, so every distinct test texture needs its own. */
	private static String hash(char seed) {
		return String.format("%064x", (int) seed);
	}
}
