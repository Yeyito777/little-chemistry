package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicBlockUv;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * The 16x16 pictures a natural block shows, taken from its definition: cube faces (forced opaque, so ore chunks stay on
 * the solid layer) and plant stages (binary alpha, cut-out). Shared by the client's sprite writer and previews.
 */
public final class NaturalArt {
	public static final int SIZE = 16;
	/** Behind see-through pixels of a cube face: stone grey. */
	private static final int BACKDROP = 0xFF7D7D7D;

	private NaturalArt() {
	}

	/** Top, side, bottom, and deepslate-variant faces of a natural cube. */
	public static int[][] cube(DynamicContentDefinition definition) {
		return cube(definition.blockModel(), definition.worldgen());
	}

	public static int[][] cube(DynamicBlockModel model, @Nullable DynamicWorldgenSpec spec) {
		int[] top = opaque(face(model, Direction.UP));
		int[] side = opaque(face(model, Direction.NORTH));
		int[] bottom = opaque(face(model, Direction.DOWN));
		DynamicTextureSpec deep = spec == null ? null : spec.deepslateTexture();
		int[] deepFace = deep == null ? darker(side) : opaque(deep.argb());
		return new int[][] {top, side, bottom, deepFace};
	}

	/**
	 * The eight stage pictures of a natural plant: a growing plant's young stages, then its own cross texture as the
	 * mature stage (repeated for unused stages); other plants show their cross texture at every stage.
	 */
	public static int[][] plant(DynamicContentDefinition definition) {
		return plant(definition.blockModel(), definition.worldgen());
	}

	public static int[][] plant(DynamicBlockModel model, @Nullable DynamicWorldgenSpec spec) {
		int[] mature = cutout(face(model, Direction.SOUTH));
		DynamicGrowthSpec growth = spec == null ? null : spec.growth();
		int[][] stages = new int[NaturalPlantBlock.STAGES][];
		for (int stage = 0; stage < stages.length; stage++) {
			stages[stage] = growth != null && stage < growth.stages().size() ? cutout(growth.stages().get(stage).argb()) : mature;
		}
		return stages;
	}

	/**
	 * The four pictures of a tree's leaves, one per fruit stage (0 bare, 1-3 ripening): the leaves texture cut out, with
	 * the stage's fruit overlay drawn over it. Null when the definition declares no tree.
	 */
	public static int @Nullable [][] leaves(@Nullable DynamicWorldgenSpec spec) {
		DynamicTreeSpec tree = spec == null || spec.growth() == null ? null : spec.growth().tree();
		if (tree == null) return null;
		int[] bare = cutout(tree.leaves().argb());
		int[][] stages = new int[DynamicFruitSpec.RIPE + 1][];
		for (int stage = 0; stage < stages.length; stage++) {
			int overlay = tree.fruit() == null ? -1 : tree.fruit().overlayIndex(stage);
			stages[stage] = overlay < 0 ? bare : withFruit(bare, tree.fruit().stages().get(overlay).argb());
		}
		return stages;
	}

	private static int[] withFruit(int[] leaves, int[] fruit) {
		int[] result = leaves.clone();
		for (int index = 0; index < result.length; index++) {
			if ((fruit[index] >>> 24) >= 128) result[index] = fruit[index] | 0xFF000000;
		}
		return result;
	}

	/** One model face resampled (nearest) over its UV rectangle to 16x16. */
	public static int[] face(DynamicBlockModel model, Direction direction) {
		DynamicBlockModelFace face = model.faces().get(direction);
		DynamicBlockTexture asset = model.findTexture(face.texture());
		if (asset == null) asset = model.particleTextureAsset();
		DynamicTextureSpec texture = asset.texture();
		int width = texture.width();
		int height = texture.height();
		int[] source = texture.argb();
		DynamicBlockUv uv = face.uv() == null ? new DynamicBlockUv(0, 0, 16, 16) : face.uv();
		int[] result = new int[SIZE * SIZE];
		for (int y = 0; y < SIZE; y++) {
			float v = uv.v0() + (y + 0.5F) / SIZE * (uv.v1() - uv.v0());
			int sy = Math.clamp((int) Math.floor(v / 16 * height), 0, height - 1);
			for (int x = 0; x < SIZE; x++) {
				float u = uv.u0() + (x + 0.5F) / SIZE * (uv.u1() - uv.u0());
				int sx = Math.clamp((int) Math.floor(u / 16 * width), 0, width - 1);
				result[y * SIZE + x] = source[sy * width + sx];
			}
		}
		return result;
	}

	public static int[] opaque(int[] argb) {
		int[] result = new int[argb.length];
		for (int index = 0; index < argb.length; index++) result[index] = over(argb[index], BACKDROP);
		return result;
	}

	public static int[] cutout(int[] argb) {
		int[] result = new int[argb.length];
		for (int index = 0; index < argb.length; index++) {
			int pixel = argb[index];
			result[index] = (pixel >>> 24) >= 128 ? pixel | 0xFF000000 : 0;
		}
		return result;
	}

	/** The side face over a deepslate tone: a darker, cooler copy for veins in deepslate without their own art. */
	static int[] darker(int[] argb) {
		int[] result = new int[argb.length];
		for (int index = 0; index < argb.length; index++) {
			int pixel = argb[index];
			int r = (pixel >> 16 & 0xFF) * 3 / 5;
			int g = (pixel >> 8 & 0xFF) * 3 / 5;
			int b = Math.min(255, (pixel & 0xFF) * 3 / 5 + 8);
			result[index] = 0xFF000000 | r << 16 | g << 8 | b;
		}
		return result;
	}

	private static int over(int pixel, int backdrop) {
		int alpha = pixel >>> 24;
		if (alpha == 255) return pixel;
		int r = ((pixel >> 16 & 0xFF) * alpha + (backdrop >> 16 & 0xFF) * (255 - alpha)) / 255;
		int g = ((pixel >> 8 & 0xFF) * alpha + (backdrop >> 8 & 0xFF) * (255 - alpha)) / 255;
		int b = ((pixel & 0xFF) * alpha + (backdrop & 0xFF) * (255 - alpha)) / 255;
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}
