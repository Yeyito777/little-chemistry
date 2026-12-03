package com.yeyito.littlechemistry.client.space;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.space.PlanetBake;
import com.yeyito.littlechemistry.space.PlanetMapData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Util;

import java.util.concurrent.CompletableFuture;

/**
 * The planet's GPU texture. Baked off-thread once per world (or once generically until the server's map arrives) and
 * uploaded on the render thread; never rebuilt per frame.
 */
public final class PlanetTexture {
	public record Baked(DynamicTexture texture, boolean fromWorld) {
	}

	private static final long GENERIC_SEED = 0x5EED_0F_5BACEL;
	private static Baked current;
	private static volatile Pending pending;
	private static int generation;
	private static boolean genericRequested;

	private record Pending(int generation, int[] pixels, boolean fromWorld) {
	}

	private PlanetTexture() {
	}

	/** Render thread: the texture to draw, starting a generic bake the first time one is needed. */
	public static Baked current() {
		Pending ready = pending;
		if (ready != null && ready.generation() == generation) {
			pending = null;
			upload(ready);
		}
		if (current == null && !genericRequested) {
			genericRequested = true;
			bake(null);
		}
		return current;
	}

	/** Client thread: the server sent this world's map. */
	public static void accept(PlanetMapData map) {
		bake(map);
	}

	/** Client thread: leaving a world forgets its map (the generic planet stays for the next world until replaced). */
	public static void clearWorld() {
		generation++;
		pending = null;
		if (current != null && current.fromWorld()) {
			current.texture().close();
			current = null;
			genericRequested = false;
		}
	}

	private static void bake(PlanetMapData map) {
		int requested = ++generation;
		CompletableFuture.supplyAsync(() -> PlanetBake.bake(map, GENERIC_SEED), Util.backgroundExecutor())
				.whenComplete((pixels, failure) -> {
					if (failure != null) {
						LittleChemistry.LOGGER.error("Could not bake the planet texture", failure);
					} else {
						pending = new Pending(requested, pixels, map != null);
					}
				});
	}

	private static void upload(Pending ready) {
		NativeImage image = new NativeImage(PlanetBake.WIDTH, PlanetBake.HALF * 2, false);
		int[] pixels = ready.pixels();
		for (int y = 0; y < PlanetBake.HALF * 2; y++) {
			for (int x = 0; x < PlanetBake.WIDTH; x++) image.setPixel(x, y, pixels[y * PlanetBake.WIDTH + x]);
		}
		DynamicTexture texture = new DynamicTexture(() -> "Little Chemistry planet", image);
		if (current != null) current.texture().close();
		current = new Baked(texture, ready.fromWorld());
	}
}
