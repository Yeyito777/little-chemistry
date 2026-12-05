package com.yeyito.littlechemistry.client.screenfx;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.screenfx.DynamicFxOverlay;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

import java.util.IdentityHashMap;
import java.util.Map;

/** Draws the frame's tints/flashes, coloured vignettes and overlay pictures under the HUD. */
final class ScreenFxHud {
	private static final Identifier VIGNETTE = LittleChemistry.id("screen_fx/vignette");
	private static final int VIGNETTE_SIZE = 128;
	private static final Map<DynamicTextureSpec, Identifier> overlayTextures = new IdentityHashMap<>();
	private static boolean vignetteReady;
	private static int nextOverlay;

	private ScreenFxHud() {
	}

	static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		ScreenFxMixer.Frame frame = ScreenFxClient.frame();
		if (frame.tints().isEmpty() && frame.vignettes().isEmpty() && frame.overlays().isEmpty()) return;
		Minecraft client = Minecraft.getInstance();
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		boolean firstPerson = client.options.getCameraType().isFirstPerson();
		if (firstPerson) {
			for (ScreenFxMixer.Overlay overlay : frame.overlays()) {
				Identifier texture = overlayTexture(client, overlay.content(), overlay.overlay());
				if (texture == null) continue;
				graphics.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, width, height, width, height,
						ARGB.white(Math.max(0, Math.min(1, overlay.alpha()))));
			}
		}
		if (!frame.vignettes().isEmpty()) {
			ensureVignette(client);
			for (ScreenFxMixer.Vignette vignette : frame.vignettes()) {
				int alpha = Math.round(Math.max(0, Math.min(1, vignette.strength())) * 255);
				graphics.blit(RenderPipelines.GUI_TEXTURED, VIGNETTE, 0, 0, 0.0F, 0.0F, width, height, width, height,
						alpha << 24 | vignette.rgb() & 0xFFFFFF);
			}
		}
		for (int tint : frame.tints()) graphics.fill(0, 0, width, height, tint);
	}

	private static Identifier overlayTexture(Minecraft client, String content, String overlayId) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(content);
		DynamicFxOverlay overlay = definition == null ? null : definition.fx().overlay(overlayId);
		if (overlay == null) return null;
		Identifier existing = overlayTextures.get(overlay.texture());
		if (existing != null) return existing;
		if (overlayTextures.size() >= 64) clearTextures();
		DynamicTextureSpec spec = overlay.texture();
		int[] argb = spec.argb();
		NativeImage image = new NativeImage(spec.width(), spec.height(), false);
		for (int y = 0; y < spec.height(); y++) {
			for (int x = 0; x < spec.width(); x++) image.setPixel(x, y, argb[y * spec.width() + x]);
		}
		Identifier id = LittleChemistry.id("screen_fx/overlay_" + nextOverlay++);
		client.getTextureManager().register(id, new DynamicTexture(() -> "Little Chemistry overlay " + content, image));
		overlayTextures.put(spec, id);
		return id;
	}

	/** A white square whose alpha rises from clear in the middle to opaque at the corners. */
	private static void ensureVignette(Minecraft client) {
		if (vignetteReady) return;
		NativeImage image = new NativeImage(VIGNETTE_SIZE, VIGNETTE_SIZE, false);
		float half = VIGNETTE_SIZE / 2.0F;
		for (int y = 0; y < VIGNETTE_SIZE; y++) {
			for (int x = 0; x < VIGNETTE_SIZE; x++) {
				float dx = (x + 0.5F - half) / half, dy = (y + 0.5F - half) / half;
				float radius = (float) Math.sqrt(dx * dx + dy * dy) / (float) Math.sqrt(2);
				float alpha = ScreenFxMixer.smooth((radius - 0.35F) / 0.65F);
				image.setPixel(x, y, Math.round(alpha * 255) << 24 | 0xFFFFFF);
			}
		}
		client.getTextureManager().register(VIGNETTE, new DynamicTexture(() -> "Little Chemistry vignette", image));
		vignetteReady = true;
	}

	static void clearTextures() {
		Minecraft client = Minecraft.getInstance();
		for (Identifier id : overlayTextures.values()) client.getTextureManager().release(id);
		overlayTextures.clear();
	}
}
