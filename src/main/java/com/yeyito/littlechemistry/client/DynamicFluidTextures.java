package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Generated fluid artwork lives in reserved block-atlas sprites ({@code little_chemistry:fluid_slot/<n>_still} and
 * {@code _flow}, stitched from blank images at resource load). Binding a fluid writes its frames into its slot's
 * sprites, and animation writes the next frame when it changes, exactly like vanilla's animated water: chunk meshes
 * reference the sprites, so a new or changed fluid needs no re-mesh, no resource reload, and costs nothing per frame
 * beyond vanilla fluid rendering. An unbound slot is written fully transparent.
 */
public final class DynamicFluidTextures {
	private static final Slot[] SLOTS = new Slot[DynamicFluidSpec.SLOTS];
	/** Set once the block atlas has been uploaded at least once; its GPU texture does not exist before that. */
	private static volatile boolean atlasReady;
	private static volatile boolean atlasReloaded;

	private DynamicFluidTextures() {
	}

	public static Identifier stillSprite(int slot) {
		return LittleChemistry.id("fluid_slot/" + slot + "_still");
	}

	public static Identifier flowSprite(int slot) {
		return LittleChemistry.id("fluid_slot/" + slot + "_flow");
	}

	/** The block atlas was (re)built: every bound slot's pixels must be written again. */
	public static void atlasReloaded() {
		atlasReady = true;
		atlasReloaded = true;
	}

	/** Client tick: bind changed definitions and advance animations. */
	public static void tick(Minecraft client) {
		if (!atlasReady || client.level == null && !atlasReloaded) return;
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
		long time = client.level == null ? 0 : client.level.getGameTime();
		for (int index = 0; index < SLOTS.length; index++) {
			DynamicContentDefinition definition = DynamicFluids.definition(index);
			DynamicFluidSpec spec = definition == null ? null : definition.fluid();
			Slot slot = SLOTS[index];
			if (slot == null && spec == null) continue; // Still the blank image the atlas was stitched from.
			if (slot == null || slot.spec != spec) {
				slot = new Slot(spec);
				SLOTS[index] = spec == null ? null : slot;
				slot.write(atlas, texture, index, time, true);
				continue;
			}
			slot.write(atlas, texture, index, time, rewriteAll);
		}
	}

	/** Prepared pixel frames of one bound slot, and which frames the atlas currently holds. */
	private static final class Slot {
		private final DynamicFluidSpec spec;
		private final List<int[]> still;
		private final List<int[]> flow;
		private int stillShown = -1;
		private int flowShown = -1;

		Slot(DynamicFluidSpec spec) {
			this.spec = spec;
			if (spec == null) {
				still = List.of(new int[DynamicFluidSpec.STILL_SIZE * DynamicFluidSpec.STILL_SIZE]);
				flow = List.of(new int[DynamicFluidSpec.FLOW_SIZE * DynamicFluidSpec.FLOW_SIZE]);
			} else {
				still = spec.stillPixels();
				flow = spec.flowPixels();
			}
		}

		void write(TextureAtlas atlas, GpuTexture texture, int index, long time, boolean force) {
			int stillFrame = spec == null ? 0 : (int) (time / spec.frameTicks() % still.size());
			int flowFrame = spec == null ? 0 : (int) (time / spec.flowFrameTicks() % flow.size());
			if (force || stillFrame != stillShown) {
				upload(atlas, texture, stillSprite(index), still.get(stillFrame), DynamicFluidSpec.STILL_SIZE);
				stillShown = stillFrame;
			}
			if (force || flowFrame != flowShown) {
				upload(atlas, texture, flowSprite(index), flow.get(flowFrame), DynamicFluidSpec.FLOW_SIZE);
				flowShown = flowFrame;
			}
		}
	}

	/**
	 * Writes one frame into a sprite's padded atlas region at every mip level. Padding repeats the frame's opposite edge,
	 * since fluid faces tile.
	 */
	private static void upload(TextureAtlas atlas, GpuTexture texture, Identifier spriteId, int[] argb, int size) {
		TextureAtlasSprite sprite = atlas.getSprite(spriteId);
		if (sprite == atlas.missingSprite() || sprite.contents().width() != size || sprite.contents().height() != size) {
			return;
		}
		int atlasWidth = texture.getWidth(0);
		int padding = Math.round(sprite.getU0() * atlasWidth) - sprite.getX();
		int padded = size + 2 * padding;
		int[] level = new int[padded * padded];
		for (int y = 0; y < padded; y++) {
			int sourceY = Math.floorMod(y - padding, size);
			for (int x = 0; x < padded; x++) level[y * padded + x] = argb[sourceY * size + Math.floorMod(x - padding, size)];
		}
		int width = padded;
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		for (int mip = 0; mip < texture.getMipLevels() && width >= 1; mip++) {
			try (NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, width, false)) {
				for (int y = 0; y < width; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, level[y * width + x]);
				encoder.writeToTexture(texture, image, mip, 0, sprite.getX() >> mip, sprite.getY() >> mip);
			}
			if (width == 1) break;
			level = downsample(level, width);
			width /= 2;
		}
	}

	/** Box-filtered half-size image; colour is weighted by alpha so clear pixels do not darken edges. */
	static int[] downsample(int[] argb, int width) {
		int half = width / 2;
		int[] result = new int[half * half];
		for (int y = 0; y < half; y++) {
			for (int x = 0; x < half; x++) {
				int a = 0;
				int r = 0;
				int g = 0;
				int b = 0;
				for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) {
					int pixel = argb[(y * 2 + dy) * width + x * 2 + dx];
					int alpha = pixel >>> 24;
					a += alpha;
					r += (pixel >> 16 & 0xFF) * alpha;
					g += (pixel >> 8 & 0xFF) * alpha;
					b += (pixel & 0xFF) * alpha;
				}
				result[y * half + x] = a == 0 ? 0 : (a / 4) << 24 | (r / a) << 16 | (g / a) << 8 | b / a;
			}
		}
		return result;
	}
}
