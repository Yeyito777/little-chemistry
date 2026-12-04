package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityVisualProfile;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class PreviewRendererTest {
	private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, WHITE = 0xFFFFFFFF;
	private static final String HASH = "a".repeat(64);

	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void frontQuadSamplesNearestTexelsWithCutoutAndShade() {
		PreviewTexture texture = new PreviewTexture("t", 2, 2, new int[] {RED, GREEN, BLUE, 0x10FFFFFF});
		PreviewMesh mesh = new PreviewMesh(List.of(new PreviewQuad(
				new float[] {16, 0, 0, 0, 0, 0, 0, 16, 0, 16, 16, 0}, new float[] {0, 2, 2, 2, 2, 0, 0, 0}, "t", true)),
				Map.of("t", texture));
		PreviewImage image = PreviewRenderer.render(mesh, new PreviewRenderer.View("front", 0, 0), 100, 100, 5, -8, 8);
		// Facing the camera the quad's +X edge is on screen left; the -Z face is shaded 0.8.
		assertEquals(0xFFCC0000, image.get(40, 30), "top-left texel");
		assertEquals(0xFF00CC00, image.get(60, 30), "top-right texel");
		assertEquals(0xFF0000CC, image.get(40, 70), "bottom-left texel");
		assertEquals(PreviewImage.BACKGROUND, image.get(60, 70), "alpha below 0.1 is cut out");
		assertEquals(PreviewImage.BACKGROUND, image.get(5, 50), "outside the quad");
	}

	@Test
	void depthTestKeepsTheNearestSurfaceRegardlessOfOrder() {
		Map<String, PreviewTexture> textures = Map.of("r", solid("r", RED), "g", solid("g", GREEN));
		PreviewQuad near = new PreviewQuad(new float[] {8, -8, -2, -8, -8, -2, -8, 8, -2, 8, 8, -2},
				new float[] {0, 1, 1, 1, 1, 0, 0, 0}, "r", false);
		PreviewQuad far = new PreviewQuad(new float[] {8, -8, 2, -8, -8, 2, -8, 8, 2, 8, 8, 2},
				new float[] {0, 1, 1, 1, 1, 0, 0, 0}, "g", false);
		PreviewRenderer.View front = new PreviewRenderer.View("front", 0, 0);
		assertEquals(RED, PreviewRenderer.render(new PreviewMesh(List.of(near, far), textures), front, 64, 64, 2, 0, 0)
				.get(32, 32));
		assertEquals(RED, PreviewRenderer.render(new PreviewMesh(List.of(far, near), textures), front, 64, 64, 2, 0, 0)
				.get(32, 32));
		PreviewRenderer.View back = new PreviewRenderer.View("back", 180, 0);
		assertEquals(GREEN, PreviewRenderer.render(new PreviewMesh(List.of(near, far), textures), back, 64, 64, 2, 0, 0)
				.get(32, 32));
	}

	@Test
	void blockViewsShowEachNamedFaceWhereMinecraftWouldDrawIt() throws Exception {
		DynamicBlockModel model = faceColoredCube();
		PreviewMesh mesh = ContentPreviewMeshes.block(DynamicBlockShape.FULL_CUBE, model, null, null);
		PreviewImage image = render(mesh, new PreviewRenderer.View("ne", 45, 30), 200, 6);
		// From north-east above: east face on the left, north face on the right, up face on top.
		assertEquals("east", dominant(image, 70, 120));
		assertEquals("north", dominant(image, 130, 120));
		assertEquals("up", dominant(image, 100, 62));
		PreviewImage below = render(mesh, new PreviewRenderer.View("below", 45, -35), 200, 6);
		assertEquals("down", dominant(below, 100, 140));
	}

	@Test
	void inventoryViewMatchesMinecraftsBlockItemAngle() {
		// In-game, vanilla stairs (tall half on east) show the tall half back-left: north face left, west face right.
		PreviewMesh mesh = ContentPreviewMeshes.block(DynamicBlockShape.FULL_CUBE, faceColoredCube(), null, null);
		PreviewImage image = render(mesh, PreviewRenderer.BLOCK_GUI_VIEW, 200, 6);
		assertEquals("north", dominant(image, 70, 120));
		assertEquals("west", dominant(image, 130, 120));
		assertEquals("up", dominant(image, 100, 62));
	}

	@Test
	void blockPreviewSheetsShowTheBlockItemAsTheInventoryDrawsIt(@org.junit.jupiter.api.io.TempDir Path directory)
			throws Exception {
		DynamicBlockModel model = faceColoredCube();
		var content = com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder.create()
				.texture(model.texture("north").texture())
				.block(com.yeyito.littlechemistry.content.DynamicBlockProperties.DEFAULT)
				.blockModel(model)
				.rarity(com.yeyito.littlechemistry.content.DynamicRarity.COMMON)
				.description("A test cube.")
				.build("public final class GeneratedBehaviorImpl {}");

		var sheets = ContentPreview.write(content, directory);

		assertEquals(List.of("item.png", "block.png"), sheets.stream().map(ContentPreview.Sheet::file).toList());
		var item = javax.imageio.ImageIO.read(directory.resolve("item.png").toFile());
		// Enlarged inventory icon: north (red, shade 0.8) left, west (magenta, 0.6) right, up (green) on top.
		assertEquals(0xFFCC0000, item.getRGB(80, 170));
		assertEquals(0xFF990099, item.getRGB(200, 170));
		assertEquals(0xFF00FF00, item.getRGB(144, 70));
	}

	@Test
	void entityFrontIsTheDirectionTheEntityWalks() {
		int[] skin = new int[64 * 64];
		java.util.Arrays.fill(skin, 0xFF808080);
		for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) skin[y * 64 + x] = 0; // transparent hat layer
		for (int y = 8; y < 16; y++) for (int x = 8; x < 16; x++) skin[y * 64 + x] = RED; // head front (north) face
		for (int y = 8; y < 16; y++) for (int x = 24; x < 32; x++) skin[y * 64 + x] = BLUE; // head back face
		DynamicEntityModel model = DynamicEntityModel.vanilla(DynamicEntityVisualProfile.ZOMBIE,
				new DynamicBlockTexture("skin", HASH, DynamicTextureSpec.fromArgb(64, 64, skin)));
		PreviewMesh mesh = ContentPreviewMeshes.entity(model, 0.6F, 1.95F);
		PreviewImage front = PreviewRenderer.sheet(mesh, List.of(PreviewRenderer.ENTITY_VIEWS.getFirst()), 320, 1);
		PreviewImage back = PreviewRenderer.sheet(mesh, List.of(PreviewRenderer.ENTITY_VIEWS.get(2)), 320, 1);
		try {
			Path out = Path.of(System.getProperty("java.io.tmpdir"), "lc-preview-test");
			PreviewRenderer.sheet(mesh, PreviewRenderer.ENTITY_VIEWS, 320, 2).writePng(out.resolve("zombie.png"));
		} catch (java.io.IOException ignored) {
		}
		assertTrue(columnHas(front, 160, 30, 90, 0xFFCC0000), "front view shows the head's front face");
		assertTrue(columnHas(back, 160, 30, 90, 0xFF0000CC), "back view shows the head's back face");
	}

	@Test
	void customEntityModelsFaceNorthLikeTheirRenderer() {
		DynamicBlockModel cube = faceColoredCube();
		DynamicEntityModel model = new DynamicEntityModel(new DynamicBlockModel(cube.textures(), "north", cube.faces(),
				List.of(new DynamicBlockModelElement(4, 0, 4, 12, 8, 12, true, cube.faces()))));
		PreviewMesh mesh = ContentPreviewMeshes.entity(model, 1, 1);
		PreviewImage front = PreviewRenderer.render(mesh, new PreviewRenderer.View("front", 0, 0), 100, 100, 4, 0, 4);
		assertEquals("north", dominant(front, 50, 50));
	}

	@Test
	void vanillaHelmetCoversTheMannequinHead() {
		DynamicArmorDisplayTextureSpec sheet = DynamicArmorDisplayTextureSpec.of(
				DynamicTextureSpec.fromArgb(64, 32, filled(64 * 32, GREEN)));
		PreviewMesh mesh = ContentPreviewMeshes.armor(DynamicArmorSlot.HEAD, sheet, null);
		PreviewImage front = PreviewRenderer.sheet(mesh, List.of(PreviewRenderer.ENTITY_VIEWS.getFirst()), 320, 1);
		assertTrue(columnHas(front, 160, 30, 90, 0xFF00CC00));
		assertFalse(columnHas(front, 160, 200, 300, 0xFF00CC00), "a helmet does not cover the legs");
	}

	@Test
	void rendersDeterministicallyAndFast() throws Exception {
		DynamicBlockModel cube = faceColoredCube();
		List<DynamicBlockModelElement> elements = new ArrayList<>();
		for (int index = 0; index < 24; index++) {
			elements.add(new DynamicBlockModelElement(index % 12, index / 2F % 8, 0, index % 12 + 4, index / 2F % 8 + 3,
					16, true, cube.faces()));
		}
		DynamicBlockModel model = new DynamicBlockModel(cube.textures(), "north", cube.faces(), elements);
		PreviewMesh mesh = ContentPreviewMeshes.block(DynamicBlockShape.CUSTOM, model, null, null);
		PreviewRenderer.sheet(mesh, PreviewRenderer.BLOCK_VIEWS, 320, 2);
		long start = System.nanoTime();
		PreviewImage first = PreviewRenderer.sheet(mesh, PreviewRenderer.BLOCK_VIEWS, 320, 2);
		long elapsed = (System.nanoTime() - start) / 1_000_000;
		PreviewImage second = PreviewRenderer.sheet(mesh, PreviewRenderer.BLOCK_VIEWS, 320, 2);
		assertArrayEquals(first.pixels(), second.pixels());
		assertTrue(elapsed < 1000, "sheet took " + elapsed + " ms");
		Path out = Path.of(System.getProperty("java.io.tmpdir"), "lc-preview-test");
		Files.createDirectories(out);
		first.writePng(out.resolve("custom-block.png"));
	}

	private static DynamicBlockModel faceColoredCube() {
		Map<String, Integer> colors = Map.of("north", RED, "south", 0xFFFFFF00, "east", BLUE, "west", 0xFFFF00FF,
				"up", GREEN, "down", WHITE);
		List<DynamicBlockTexture> textures = new ArrayList<>();
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			String id = direction.getSerializedName();
			textures.add(new DynamicBlockTexture(id, HASH, DynamicTextureSpec.fromArgb(4, 4, filled(16, colors.get(id)))));
			faces.put(direction, new DynamicBlockModelFace(id, null));
		}
		return new DynamicBlockModel(textures, "north", faces, List.of());
	}

	private static String dominant(PreviewImage image, int x, int y) {
		int rgb = image.get(x, y);
		int red = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
		if (red > 100 && green > 100 && blue > 100) return "down";
		if (red > 100 && green > 100) return "south";
		if (red > 100 && blue > 100) return "west";
		if (red > 100) return "north";
		if (green > 100) return "up";
		if (blue > 100) return "east";
		return "background " + Integer.toHexString(rgb);
	}

	/** Renders with the block-space point (8, 8, 8) at the image centre. */
	private static PreviewImage render(PreviewMesh mesh, PreviewRenderer.View view, int size, float scale) {
		float[][] camera = PreviewRenderer.camera(view);
		return PreviewRenderer.render(mesh, view, size, size, scale, 8 * (camera[0][0] + camera[0][1] + camera[0][2]),
				8 * (camera[1][0] + camera[1][1] + camera[1][2]));
	}

	private static boolean columnHas(PreviewImage image, int x, int fromY, int toY, int rgb) {
		for (int y = fromY; y < toY; y++) if (image.get(x, y) == rgb) return true;
		return false;
	}

	private static PreviewTexture solid(String id, int argb) {
		return new PreviewTexture(id, 1, 1, new int[] {argb});
	}

	private static int[] filled(int length, int argb) {
		int[] pixels = new int[length];
		java.util.Arrays.fill(pixels, argb);
		return pixels;
	}
}
