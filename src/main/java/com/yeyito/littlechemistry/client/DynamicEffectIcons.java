package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.effect.DynamicEffects;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/**
 * Invented effect icons live in reserved GUI-atlas sprites ({@code little_chemistry:mob_effect/effect_<n>}, stitched
 * from blank 18x18 images in {@code textures/mob_effect/}), exactly where vanilla's HUD and inventory look up a carrier
 * effect's icon. Binding an effect writes its icon into its slot's sprite, so a new effect's icon appears with no
 * resource reload, and drawing it costs nothing beyond vanilla's own effect icons. An unbound slot is cleared.
 */
public final class DynamicEffectIcons {
	private static final DynamicEffectSpec[] SHOWN = new DynamicEffectSpec[DynamicEffectSpec.SLOTS];
	private static final boolean[] WRITTEN = new boolean[DynamicEffectSpec.SLOTS];
	private static volatile boolean atlasReady;
	private static volatile boolean atlasReloaded;

	private DynamicEffectIcons() {
	}

	public static void initialize() {
		ClientTickEvents.END_CLIENT_TICK.register(DynamicEffectIcons::tick);
	}

	public static Identifier sprite(int slot) {
		return LittleChemistry.id("mob_effect/effect_" + slot);
	}

	/** The GUI atlas was (re)built from the blank images: every bound icon must be written again. */
	public static void atlasReloaded() {
		atlasReady = true;
		atlasReloaded = true;
	}

	static void tick(Minecraft client) {
		if (!atlasReady) return;
		TextureAtlas atlas;
		GpuTexture texture;
		try {
			atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.GUI);
			texture = atlas.getTexture();
		} catch (RuntimeException notReady) {
			return;
		}
		if (texture == null || texture.isClosed()) return;
		boolean rewriteAll = atlasReloaded;
		atlasReloaded = false;
		if (rewriteAll) java.util.Arrays.fill(WRITTEN, false);
		for (int slot = 0; slot < SHOWN.length; slot++) {
			DynamicEffects.EffectBinding binding = DynamicEffects.effectBinding(slot);
			DynamicEffectSpec spec = binding == null ? null : binding.spec();
			if (spec == SHOWN[slot] && (WRITTEN[slot] || spec == null)) continue;
			upload(atlas, texture, sprite(slot), spec == null ? new int[DynamicEffectSpec.ICON_SIZE * DynamicEffectSpec.ICON_SIZE]
					: spec.iconPixels());
			SHOWN[slot] = spec;
			WRITTEN[slot] = spec != null;
		}
	}

	/** Writes an 18x18 icon into its sprite (edge pixels repeated into any padding) at every mip level. */
	private static void upload(TextureAtlas atlas, GpuTexture texture, Identifier spriteId, int[] argb) {
		int size = DynamicEffectSpec.ICON_SIZE;
		TextureAtlasSprite sprite = atlas.getSprite(spriteId);
		if (sprite == atlas.missingSprite() || sprite.contents().width() != size || sprite.contents().height() != size) {
			return;
		}
		int atlasWidth = texture.getWidth(0);
		int padding = Math.max(0, Math.round(sprite.getU0() * atlasWidth) - sprite.getX());
		int padded = size + 2 * padding;
		int[] level = new int[padded * padded];
		for (int y = 0; y < padded; y++) {
			int sourceY = Math.clamp(y - padding, 0, size - 1);
			for (int x = 0; x < padded; x++) level[y * padded + x] = argb[sourceY * size + Math.clamp(x - padding, 0, size - 1)];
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
