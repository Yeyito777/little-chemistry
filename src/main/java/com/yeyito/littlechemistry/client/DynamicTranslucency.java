package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which loaded runtime textures have semi-transparent pixels. Those draw through translucent pipelines (glass, water,
 * smoke); fully opaque or cut-out textures keep the cheaper cutout pipelines, so existing content renders unchanged.
 * Same rule as {@code DynamicTextureSpec.translucent()}, applied to the uploaded pixels so it holds for every source.
 */
public final class DynamicTranslucency {
	private static final Map<String, Boolean> TRANSLUCENT = new ConcurrentHashMap<>();

	private DynamicTranslucency() {
	}

	private static final Map<String, Boolean> TRANSLUCENT_ARMOR = new ConcurrentHashMap<>();

	/** Worn 64x32 sheets are keyed apart: a legacy armor piece uses its icon hash for both. */
	static void scanArmor(String hash, NativeImage image) {
		TRANSLUCENT_ARMOR.put(hash, hasPartialAlpha(image));
	}

	public static boolean isTranslucentArmor(String hash) {
		return hash != null && TRANSLUCENT_ARMOR.getOrDefault(hash, false);
	}

	private static boolean hasPartialAlpha(NativeImage image) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int alpha = (image.getPixel(x, y) >>> 24) & 0xFF;
				if (alpha != 0 && alpha != 0xFF) return true;
			}
		}
		return false;
	}

	static void scan(String hash, NativeImage image) {
		boolean translucent = false;
		for (int y = 0; y < image.getHeight() && !translucent; y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int alpha = (image.getPixel(x, y) >>> 24) & 0xFF;
				if (alpha != 0 && alpha != 0xFF) {
					translucent = true;
					break;
				}
			}
		}
		TRANSLUCENT.put(hash, translucent);
	}

	/** An animation frame of this texture has semi-transparent pixels, so it needs the translucent pipelines too. */
	static void markTranslucent(String hash) {
		TRANSLUCENT.put(hash, true);
	}

	public static boolean isTranslucent(String hash) {
		return hash != null && TRANSLUCENT.getOrDefault(hash, false);
	}

	/** World/entity geometry: block models, legacy cuboid entities. */
	static RenderType entity(String hash, Identifier texture) {
		return isTranslucent(hash) ? RenderTypes.entityTranslucent(texture) : RenderTypes.entityCutout(texture);
	}

	static void clear() {
		TRANSLUCENT.clear();
		TRANSLUCENT_ARMOR.clear();
	}
}
