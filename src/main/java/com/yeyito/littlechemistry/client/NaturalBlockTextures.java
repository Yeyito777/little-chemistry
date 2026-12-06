package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec;
import com.yeyito.littlechemistry.worldgen.NaturalArt;
import com.yeyito.littlechemistry.worldgen.NaturalPlantBlock;
import com.yeyito.littlechemistry.worldgen.NaturalPool;
import com.yeyito.littlechemistry.worldgen.NaturalWorldgen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/**
 * Natural ores and plants are real chunk-meshed blocks whose models point at reserved block-atlas sprites
 * ({@code little_chemistry:natural/cube_<n>_top|side|bottom|deep}, {@code natural/plant_<n>_<stage>},
 * {@code natural/leaves_<n>_<fruit>} for the tree plant n grows into), stitched from
 * blank images. Binding an invention to a slot writes its artwork into those sprites, as the fluid slots do, so a new
 * invention shows in already-meshed chunks with no resource reload and no per-frame cost.
 */
public final class NaturalBlockTextures {
	private static final String[] CUBE_FACES = {"top", "side", "bottom", "deep"};
	private static final DynamicContentDefinition[] CUBES = new DynamicContentDefinition[DynamicWorldgenSpec.SLOTS];
	private static final DynamicContentDefinition[] PLANTS = new DynamicContentDefinition[DynamicWorldgenSpec.SLOTS];
	private static volatile boolean atlasReady;
	private static volatile boolean atlasReloaded;

	private NaturalBlockTextures() {
	}

	/** The block atlas was (re)built from the blanks: every bound slot is written again. */
	public static void atlasReloaded() {
		atlasReady = true;
		atlasReloaded = true;
	}

	public static void tick(Minecraft client) {
		if (!atlasReady) return;
		TextureAtlas atlas;
		GpuTexture texture;
		try {
			atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
			texture = atlas.getTexture();
		} catch (RuntimeException notReady) {
			return;
		}
		if (texture == null || texture.isClosed()) return;
		boolean rewriteAll = atlasReloaded;
		atlasReloaded = false;
		for (int slot = 0; slot < DynamicWorldgenSpec.SLOTS; slot++) {
			DynamicContentDefinition cube = NaturalWorldgen.definition(NaturalPool.CUBE, slot);
			if (cube != CUBES[slot] || rewriteAll && cube != null) {
				CUBES[slot] = cube;
				if (cube != null) writeCube(atlas, texture, slot, cube);
			}
			DynamicContentDefinition plant = NaturalWorldgen.definition(NaturalPool.PLANT, slot);
			if (plant != PLANTS[slot] || rewriteAll && plant != null) {
				PLANTS[slot] = plant;
				if (plant != null) {
					writePlant(atlas, texture, slot, plant);
					writeLeaves(atlas, texture, slot, plant);
				}
			}
		}
	}

	private static void writeCube(TextureAtlas atlas, GpuTexture texture, int slot, DynamicContentDefinition definition) {
		int[][] faces;
		try {
			faces = NaturalArt.cube(definition);
		} catch (RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not draw natural ore {}", definition.name(), failure);
			return;
		}
		for (int face = 0; face < CUBE_FACES.length; face++) {
			upload(atlas, texture, LittleChemistry.id("natural/cube_" + slot + "_" + CUBE_FACES[face]), faces[face], true);
		}
	}

	private static void writePlant(TextureAtlas atlas, GpuTexture texture, int slot, DynamicContentDefinition definition) {
		int[][] stages;
		try {
			stages = NaturalArt.plant(definition);
		} catch (RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not draw natural plant {}", definition.name(), failure);
			return;
		}
		for (int stage = 0; stage < NaturalPlantBlock.STAGES; stage++) {
			upload(atlas, texture, LittleChemistry.id("natural/plant_" + slot + "_" + stage), stages[stage], false);
		}
	}

	private static void writeLeaves(TextureAtlas atlas, GpuTexture texture, int slot, DynamicContentDefinition definition) {
		int[][] stages;
		try {
			stages = NaturalArt.leaves(definition.worldgen());
		} catch (RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not draw the leaves of {}", definition.name(), failure);
			return;
		}
		if (stages == null) return;
		for (int stage = 0; stage < stages.length; stage++) {
			upload(atlas, texture, LittleChemistry.id("natural/leaves_" + slot + "_" + stage), stages[stage], true);
		}
	}

	/** Writes a 16x16 picture into a sprite's padded region at every mip level; padding wraps (cubes) or clamps. */
	private static void upload(TextureAtlas atlas, GpuTexture texture, Identifier spriteId, int[] argb, boolean wrap) {
		int size = NaturalArt.SIZE;
		TextureAtlasSprite sprite = atlas.getSprite(spriteId);
		if (sprite == atlas.missingSprite() || sprite.contents().width() != size || sprite.contents().height() != size) return;
		int atlasWidth = texture.getWidth(0);
		int padding = Math.round(sprite.getU0() * atlasWidth) - sprite.getX();
		int padded = size + 2 * padding;
		int[] level = new int[padded * padded];
		for (int y = 0; y < padded; y++) {
			int sourceY = wrap ? Math.floorMod(y - padding, size) : Math.clamp(y - padding, 0, size - 1);
			for (int x = 0; x < padded; x++) {
				int sourceX = wrap ? Math.floorMod(x - padding, size) : Math.clamp(x - padding, 0, size - 1);
				level[y * padded + x] = argb[sourceY * size + sourceX];
			}
		}
		int width = padded;
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		for (int mip = 0; mip < texture.getMipLevels() && width >= 1; mip++) {
			try (NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, width, false)) {
				for (int y = 0; y < width; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, level[y * width + x]);
				encoder.writeToTexture(texture, image, mip, 0, sprite.getX() >> mip, sprite.getY() >> mip);
			}
			if (width == 1) break;
			level = DynamicFluidTextures.downsample(level, width);
			width /= 2;
		}
	}
}
