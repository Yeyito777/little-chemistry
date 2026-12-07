package com.yeyito.littlechemistry.client.ambience;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.ambience.AtmosphereLook;
import com.yeyito.littlechemistry.ambience.Atmospheres;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

import java.util.SplittableRandom;

/** Under the HUD: the look's film grain and a transition's colour fade. One textured quad each, only when active. */
final class AtmosphereHud {
	private static final Identifier GRAIN = Identifier.fromNamespaceAndPath(Atmospheres.NAMESPACE, "atmosphere/grain");
	private static final int GRAIN_SIZE = 128;
	private static final SplittableRandom random = new SplittableRandom(7);
	private static boolean grainReady;

	private AtmosphereHud() {
	}

	static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		long started = System.nanoTime();
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		AtmosphereLook look = AtmosphereClient.look();
		float weight = AtmosphereClient.lookWeight();
		if (weight > 0 && look.grain() > 0) {
			Minecraft client = Minecraft.getInstance();
			ensureGrain(client);
			float alpha = Math.min(1, look.grain() * weight * 0.45F);
			// Tiles of a random window into the noise texture, re-picked every frame, shimmer like film grain.
			int scale = Math.max(1, client.getWindow().getWidth() / Math.max(1, width));
			int src = GRAIN_SIZE / 2;
			int tile = Math.max(8, src / scale);
			int color = ARGB.white(alpha);
			for (int y = 0; y < height; y += tile) {
				for (int x = 0; x < width; x += tile) {
					graphics.blit(RenderPipelines.GUI_TEXTURED, GRAIN, x, y, random.nextInt(src), random.nextInt(src), tile,
							tile, src, src, GRAIN_SIZE, GRAIN_SIZE, color);
				}
			}
		}
		int color = AtmosphereClient.transitionColor();
		if ((color >>> 24) > 0) graphics.fill(0, 0, width, height, color);
		AtmosphereClient.countFrame(System.nanoTime() - started);
	}

	/** Mid-grey noise with alpha, so it both lightens and darkens a little. */
	private static void ensureGrain(Minecraft client) {
		if (grainReady) return;
		NativeImage image = new NativeImage(GRAIN_SIZE, GRAIN_SIZE, false);
		SplittableRandom noise = new SplittableRandom(1234);
		for (int y = 0; y < GRAIN_SIZE; y++) {
			for (int x = 0; x < GRAIN_SIZE; x++) {
				int grey = noise.nextInt(256);
				int alpha = Math.abs(grey - 128) * 2;
				image.setPixel(x, y, Math.min(255, alpha) << 24 | grey << 16 | grey << 8 | grey);
			}
		}
		client.getTextureManager().register(GRAIN, new DynamicTexture(() -> "Atmosphere grain", image));
		grainReady = true;
	}
}
