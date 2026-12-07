package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.OctahedralGroup;
import com.yeyito.littlechemistry.content.DynamicBlockElementRotation;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BakedBlocksTest {
	private static final int ATLAS = 4096;
	private static final BakedBlocks.Plan ALL = new BakedBlocks.Plan(true, false, Set.of());

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		BakedBlockAtlas.pagesForTest(ATLAS, ATLAS, new int[] {0, 1024, 2048, 3072}, new int[] {16, 16, 16, 16});
	}

	@Test
	void buddyPagesNeverOverlapAndMergeBack() {
		BakedBlockAtlas.Buddy buddy = new BakedBlockAtlas.Buddy(1024, 16);
		Random random = new Random(7);
		List<int[]> placed = new ArrayList<>();
		while (true) {
			int size = 16 << random.nextInt(4);
			int[] place = buddy.allocate(size);
			if (place == null) {
				if (buddy.allocate(16) == null) break;
				continue;
			}
			assertEquals(0, place[0] % size);
			assertEquals(0, place[1] % size);
			for (int[] other : placed) {
				boolean apart = place[0] + size <= other[0] || other[0] + other[2] <= place[0]
						|| place[1] + size <= other[1] || other[1] + other[2] <= place[1];
				assertTrue(apart, "slots overlap");
			}
			placed.add(new int[] {place[0], place[1], size});
		}
		// The page is full; free everything (the 16s grabbed while probing included) and it merges into one block.
		BakedBlockAtlas.Buddy fresh = new BakedBlockAtlas.Buddy(1024, 16);
		List<int[]> all = new ArrayList<>();
		for (int index = 0; index < 300; index++) {
			int size = 16 << random.nextInt(3);
			int[] place = fresh.allocate(size);
			if (place != null) all.add(new int[] {place[0], place[1], size});
		}
		Collections.shuffle(all, random);
		for (int[] slot : all) fresh.free(slot[0], slot[1], slot[2]);
		assertEquals(1024 * 1024, fresh.freePixels());
		assertNotNull(fresh.allocate(1024));
		assertNull(fresh.allocate(16));
	}

	@Test
	void slotsFitTexturesAndPickTheLayerLikeTheRenderer() {
		assertEquals(16, BakedBlockAtlas.slotSize(spec(16, 16, "FFFFFFFF")));
		assertEquals(16, BakedBlockAtlas.slotSize(spec(8, 8, "FFFFFFFF")));
		assertEquals(2, BakedBlockAtlas.scale(spec(8, 8, "FFFFFFFF")));
		assertEquals(64, BakedBlockAtlas.slotSize(spec(48, 48, "FFFFFFFF")));
		assertEquals(256, BakedBlockAtlas.slotSize(spec(256, 200, "FFFFFFFF")));
		assertEquals(16, BakedBlockAtlas.slotSize(spec(16, 2, "FFFFFFFF")));
		assertEquals(ChunkSectionLayer.SOLID, BakedBlockAtlas.layer(spec(4, 4, "102030FF"), null));
		assertEquals(ChunkSectionLayer.CUTOUT, BakedBlockAtlas.layer(spec(4, 4, "10203000"), null));
		assertEquals(ChunkSectionLayer.TRANSLUCENT, BakedBlockAtlas.layer(spec(4, 4, "10203080"), null));
		// A translucent animation frame makes the whole texture translucent.
		assertEquals(ChunkSectionLayer.TRANSLUCENT,
				BakedBlockAtlas.layer(spec(4, 4, "102030FF"), List.of(spec(4, 4, "10203080"))));

		BakedBlockAtlas.Slot slot = new BakedBlockAtlas.Slot(0, 0, 0, 16, 16, 4, 1, ChunkSectionLayer.SOLID);
		int[] argb = new int[16 * 2];
		for (int index = 0; index < argb.length; index++) argb[index] = 0xFF000000 | index;
		int[] pixels = BakedBlockAtlas.slotPixels(slot, argb, 16, 2);
		assertEquals(argb[5], pixels[5]);
		assertEquals(argb[16 + 5], pixels[16 + 5]);
		// Rows past the texture repeat its last row.
		assertEquals(argb[16 + 5], pixels[15 * 16 + 5]);
	}

	@Test
	void turningMatchesTheRendererPose() {
		Random random = new Random(3);
		float[] turned = new float[3];
		for (OctahedralGroup orientation : OctahedralGroup.values()) {
			// Block orientations are rotations; mirrored group members have no quaternion for the renderer to use.
			if (orientation.transformation().determinant() < 0) continue;
			PoseStack pose = new PoseStack();
			pose.rotateAround(DynamicBlockOverhang.rotation(orientation), 0.5F, 0.5F, 0.5F);
			for (int sample = 0; sample < 50; sample++) {
				float x = random.nextFloat() * 2 - 0.5F;
				float y = random.nextFloat() * 2 - 0.5F;
				float z = random.nextFloat() * 2 - 0.5F;
				Vector3f expected = pose.last().pose().transformPosition(x, y, z, new Vector3f());
				BakedBlockModel.turn(orientation, x, y, z, turned, 0);
				assertEquals(expected.x, turned[0], 1.0E-5F, orientation.toString());
				assertEquals(expected.y, turned[1], 1.0E-5F, orientation.toString());
				assertEquals(expected.z, turned[2], 1.0E-5F, orientation.toString());
			}
			// Sides turn the way the renderer's culling and the block's shapes turn them.
			for (Direction side : Direction.values()) {
				Vector3f normal = pose.last().pose().transformDirection(side.getStepX(), side.getStepY(), side.getStepZ(),
						new Vector3f());
				assertEquals(orientation.rotate(side), Direction.getApproximateNearest(normal.x, normal.y, normal.z));
			}
		}
	}

	@Test
	void emitsTheRendererMeshInAtlasSpace() {
		DynamicBlockModel model = model(List.of(
				element(0, 0, 0, 16, 2, 16, "base", "top"),
				element(2, 2, 2, 14, 12, 4, "top", "side"),
				element(7, 2, 7, 9, 15, 9, "side", "side").rotated(new DynamicBlockElementRotation(8, 8, 8, 0, 30, 12, false))));
		sync(model);
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(DynamicBlockShape.CUSTOM, model, null,
				false, false, false, false);
		float[] turned = new float[3];
		for (OctahedralGroup facing : OctahedralGroup.values()) {
			List<Quad> quads = emit(model, mesh, facing, ALL, new Level(Map.of()));
			assertEquals(quadCount(mesh), quads.size(), facing.toString());
			int index = 0;
			for (DynamicBlockMeshes.Group group : mesh.groups()) {
				DynamicBlockTexture texture = model.texture(group.textureId());
				BakedBlockAtlas.Slot slot = BakedBlockAtlas.slot(texture.hash());
				float[] data = group.vertices();
				for (int start = 0; start < data.length; start += DynamicBlockMeshes.STRIDE * 4, index++) {
					Quad quad = quads.get(index);
					assertEquals(slot.layer(), quad.layer);
					for (int corner = 0; corner < 4; corner++) {
						int vertex = start + corner * DynamicBlockMeshes.STRIDE;
						BakedBlockModel.turn(facing, data[vertex], data[vertex + 1], data[vertex + 2], turned, 0);
						assertEquals(turned[0], quad.positions[corner * 3], 1e-6F);
						assertEquals(turned[1], quad.positions[corner * 3 + 1], 1e-6F);
						assertEquals(turned[2], quad.positions[corner * 3 + 2], 1e-6F);
						// Back from atlas UVs to the texture's own 0..1 UVs.
						float u = (quad.uvs[corner * 2] * ATLAS - 1024 * slot.page() - slot.x()) / slot.width();
						float v = (quad.uvs[corner * 2 + 1] * ATLAS - 16 - slot.y()) / slot.height();
						assertEquals(data[vertex + 3], u, 1e-4F);
						assertEquals(data[vertex + 4], v, 1e-4F);
					}
				}
			}
		}
	}

	@Test
	void texturesUnderGlowLayersStayWithTheRenderer() {
		DynamicBlockModel model = model(List.of(element(0, 0, 0, 16, 16, 16, "top", "side")));
		sync(model);
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(DynamicBlockShape.CUSTOM, model, null,
				false, false, false, false);
		String top = model.texture("top").hash();
		List<Quad> quads = emit(model, mesh, OctahedralGroup.IDENTITY, new BakedBlocks.Plan(true, true, Set.of(top)),
				new Level(Map.of()));
		assertEquals(4, quads.size());
		assertEquals(6, emit(model, mesh, OctahedralGroup.IDENTITY, ALL, new Level(Map.of())).size());
	}

	@Test
	void crackCoversTheChunkMeshAndTheRendererTexturesBetweenThem() {
		DynamicBlockModel model = model(List.of(
				element(0, 0, 0, 16, 2, 16, "base", "top"),
				element(2, 2, 2, 14, 12, 14, "top", "side")));
		sync(model);
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(DynamicBlockShape.CUSTOM, model, null,
				false, false, false, false);
		DynamicBlockRenderState state = new DynamicBlockRenderState();
		state.model = model;
		state.shape = DynamicBlockShape.CUSTOM;
		state.plan = ALL;
		// Wholly baked: the crumbling pass cracks the chunk model, the renderer adds nothing.
		assertEquals(List.of(), DynamicBlockEntityRenderer.crackedTextureIds(state));
		// A glow over "top": the renderer draws and cracks that texture; the chunk mesh holds (and cracks) the rest.
		state.plan = new BakedBlocks.Plan(true, true, Set.of(model.texture("top").hash()));
		List<String> cracked = DynamicBlockEntityRenderer.crackedTextureIds(state);
		assertEquals(List.of("top"), cracked);
		int byRenderer = 0;
		for (DynamicBlockMeshes.Group group : mesh.groups()) {
			if (cracked.contains(group.textureId())) byRenderer += group.vertices().length / (DynamicBlockMeshes.STRIDE * 4);
		}
		assertTrue(byRenderer > 0);
		assertEquals(quadCount(mesh), byRenderer
				+ emit(model, mesh, OctahedralGroup.IDENTITY, state.plan, new Level(Map.of())).size());
	}

	@Test
	void visualStateFamiliesOfGlowingTexturesStayWithTheRenderer() {
		// Like hearthstone_thermopile: "side" has no glow but its "active" and "hot" states do; "front" glows in
		// every state; "back" and "bottom" never glow; "sidebar" only shares the start of its name.
		List<DynamicBlockTexture> textures = new ArrayList<>();
		String[] ids = {"front", "front_active", "side", "side_active", "side_hot", "back", "bottom", "sidebar"};
		Map<String, String> hash = new HashMap<>();
		for (int index = 0; index < ids.length; index++) {
			hash.put(ids[index], Integer.toHexString(index + 1).repeat(64));
			textures.add(new DynamicBlockTexture(ids[index], hash.get(ids[index]), spec(16, 16, "808080FF")));
		}
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("side", null));
		DynamicBlockModel model = new DynamicBlockModel(textures, "side", faces, List.of());
		Set<String> drawn = BakedBlocks.rendererTextures(model,
				Set.of(hash.get("front"), hash.get("front_active"), hash.get("side_active"), hash.get("side_hot")));
		for (String id : List.of("front", "front_active", "side", "side_active", "side_hot")) {
			assertTrue(drawn.contains(hash.get(id)), id);
		}
		for (String id : List.of("back", "bottom", "sidebar")) assertFalse(drawn.contains(hash.get(id)), id);
		// The face's texture in every state is drawn by one side only, so a state change never moves it.
		BakedBlocks.Plan plan = new BakedBlocks.Plan(true, true, drawn);
		for (String state : new String[] {null, "active", "hot"}) {
			assertFalse(plan.bakesTexture(DynamicBlockEntityRenderer.textureForState(model, "side", state).hash()));
			assertTrue(plan.bakesTexture(DynamicBlockEntityRenderer.textureForState(model, "back", state).hash()));
		}
		assertEquals(Set.of(), BakedBlocks.rendererTextures(model, Set.of()));
	}

	@Test
	void cullsQuadsHiddenBySolidAndPartialNeighbours() {
		DynamicBlockModel model = model(List.of(
				element(0, 0, 0, 16, 16, 16, "base", "base"),
				element(4, 0, 0, 12, 8, 16, "top", "top"),
				element(6, 4, 6, 10, 12, 10, "side", "side")));
		sync(model);
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(DynamicBlockShape.CUSTOM, model, null,
				false, false, false, false);
		Map<BlockPos, BlockState> stone = new HashMap<>();
		for (Direction direction : Direction.values()) stone.put(BlockPos.ZERO.relative(direction), Blocks.STONE.defaultBlockState());
		// Surrounded by stone only quads off the block's sides are left: the floating element's six, and the top, west and
		// east of the half-height element.
		assertEquals(9, emit(model, mesh, OctahedralGroup.IDENTITY, ALL, new Level(stone)).size());

		// A bottom slab to the north covers the lower half of that side: the 8-high element's north quad goes, the full
		// cube's north quad stays.
		Map<BlockPos, BlockState> slab = Map.of(BlockPos.ZERO.north(), Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
		List<Quad> open = emit(model, mesh, OctahedralGroup.IDENTITY, ALL, new Level(Map.of()));
		List<Quad> beside = emit(model, mesh, OctahedralGroup.IDENTITY, ALL, new Level(slab));
		assertEquals(open.size() - 1, beside.size());
		boolean fullNorth = false;
		for (Quad quad : beside) {
			if (quad.side != Direction.NORTH) continue;
			float top = Math.max(Math.max(quad.positions[1], quad.positions[4]), Math.max(quad.positions[7], quad.positions[10]));
			assertEquals(1.0F, top, 1e-6F);
			fullNorth = true;
		}
		assertTrue(fullNorth);

		// Turned to face east, the model's north side is on the east, so the slab must move with it.
		Map<BlockPos, BlockState> east = Map.of(BlockPos.ZERO.east(), Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
		OctahedralGroup toEast = com.yeyito.littlechemistry.content.DynamicBlockOrientation.of(
				com.yeyito.littlechemistry.content.DynamicBlockRotation.FACING,
				net.minecraft.world.level.block.state.properties.AttachFace.WALL, Direction.EAST);
		assertEquals(Direction.EAST, toEast.rotate(Direction.NORTH));
		assertEquals(open.size() - 1, emit(model, mesh, toEast, ALL, new Level(east)).size());
		assertEquals(open.size(), emit(model, mesh, OctahedralGroup.IDENTITY, ALL, new Level(east)).size());
	}

	@Test
	void everyLiveCatalogBlockEmitsItsWholeMesh() throws Exception {
		Path catalog = Path.of(System.getProperty("user.home"),
				"Workspace/servers/little-chemistry/world/little-chemistry/dynamic-content.json");
		// Opt-in: the live catalog changes as players invent (e.g. tag-based rules unit tests cannot resolve).
		if (!"1".equals(System.getenv("LC_LIVE_CATALOG_TESTS")) || !Files.isReadable(catalog)) return;
		List<DynamicContentDefinition> definitions = DynamicContentJson.decode(Files.readAllBytes(catalog)).definitions();
		BakedBlockAtlas.clear();
		BakedBlockAtlas.sync(definitions);
		assertEquals(0, BakedBlockAtlas.failedAllocations());
		int blocks = 0;
		for (DynamicContentDefinition definition : definitions) {
			if (definition.block() == null || definition.blockModel() == null) continue;
			blocks++;
			DynamicBlockModel model = definition.blockModel();
			for (DynamicBlockTexture texture : model.textures()) assertNotNull(BakedBlockAtlas.slot(texture.hash()));
			var assembly = definition.block().assembly();
			List<DynamicBlockModelElement> cell = assembly == null ? null
					: assembly.variants().getFirst().cells().getFirst().elements();
			DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(definition.block().shape(), model, cell,
					false, false, false, false);
			for (OctahedralGroup facing : OctahedralGroup.values()) {
				List<Quad> quads = emit(model, mesh, facing, ALL, new Level(Map.of()));
				assertEquals(quadCount(mesh), quads.size(), definition.name());
				for (Quad quad : quads) {
					for (float uv : quad.uvs) assertTrue(uv >= 0 && uv <= 1, definition.name());
				}
			}
		}
		assertTrue(blocks > 0);
		assertTrue(BakedBlockAtlas.usedPixels() <= BakedBlockAtlas.PAGES * BakedBlockAtlas.PAGE_SIZE * BakedBlockAtlas.PAGE_SIZE);
		// Freeing the catalog returns every slot.
		assertFalse(BakedBlockAtlas.sync(List.of()).isEmpty());
		assertEquals(0, BakedBlockAtlas.slots());
	}

	private record Quad(float[] positions, float[] uvs, ChunkSectionLayer layer, Direction side) {
	}

	private static List<Quad> emit(DynamicBlockModel model, DynamicBlockMeshes.Mesh mesh, OctahedralGroup facing,
			BakedBlocks.Plan plan, BlockGetter level) {
		List<Quad> quads = new ArrayList<>();
		BakedBlocks.Look look = new BakedBlocks.Look(null, model, mesh, facing, null, false);
		BakedBlockModel.emit((positions, uvs, layer, emissive, axisAligned, side) ->
				quads.add(new Quad(positions.clone(), uvs.clone(), layer, side)), look, plan, level, BlockPos.ZERO,
				Blocks.AIR.defaultBlockState());
		return quads;
	}

	private static int quadCount(DynamicBlockMeshes.Mesh mesh) {
		int quads = 0;
		for (DynamicBlockMeshes.Group group : mesh.groups()) quads += group.vertices().length / (DynamicBlockMeshes.STRIDE * 4);
		return quads;
	}

	private static void sync(DynamicBlockModel model) {
		Map<String, DynamicTextureSpec> wanted = new LinkedHashMap<>();
		for (DynamicBlockTexture texture : model.textures()) wanted.put(texture.hash(), texture.texture());
		BakedBlockAtlas.sync(wanted, Map.of(), Map.of());
	}

	private static DynamicTextureSpec spec(int width, int height, String color) {
		return new DynamicTextureSpec(List.of(color), Collections.nCopies(height, "0".repeat(width)));
	}

	private static DynamicBlockModel model(List<DynamicBlockModelElement> elements) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			faces.put(direction, new DynamicBlockModelFace(direction.getAxis().isVertical() ? "top" : "side", null));
		}
		return new DynamicBlockModel(List.of(texture("base", "0"), texture("top", "1"), texture("side", "2")),
				"side", faces, elements);
	}

	private static DynamicBlockModelElement element(float x0, float y0, float z0, float x1, float y1, float z1,
			String vertical, String horizontal) {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			faces.put(direction, new DynamicBlockModelFace(direction.getAxis().isVertical() ? vertical : horizontal, null));
		}
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, true, faces);
	}

	private static DynamicBlockTexture texture(String id, String key) {
		return new DynamicBlockTexture(id, Integer.toString(Integer.parseInt(key) + 4).repeat(64), new DynamicTextureSpec(
				List.of("101010FF", "808080FF", "F0F0F0FF"), Collections.nCopies(16, key.repeat(16))));
	}

	/** Blocks by position, air elsewhere. */
	private record Level(Map<BlockPos, BlockState> states) implements BlockGetter {
		@Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
		@Override public BlockState getBlockState(BlockPos pos) {
			return states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
		}
		@Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
		@Override public int getHeight() { return 384; }
		@Override public int getMinY() { return -64; }
	}
}
