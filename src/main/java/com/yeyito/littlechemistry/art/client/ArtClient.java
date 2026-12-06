package com.yeyito.littlechemistry.art.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.art.ArtSheets;
import com.yeyito.littlechemistry.art.DynamicArt;
import com.yeyito.littlechemistry.art.DynamicBannerPatternSpec;
import com.yeyito.littlechemistry.art.DynamicPaintingSpec;
import com.yeyito.littlechemistry.enchantment.DynamicEnchantments;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.RegistryAccess;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Client side of invented art. Painting fronts are runtime textures at the painting's exact resolution, one per bound
 * carrier, built from the synchronized catalog; banner and shield patterns are written into their carrier's reserved
 * atlas sprites ({@code little_chemistry:entity/banner|shield/pattern_<n>}, stitched from blank 128x128 images), where
 * vanilla's banner, shield, and loom renderers look them up. All of it changes only when the catalog does: a client
 * tick compares 192 references and does nothing else, and drawing costs what vanilla's own paintings and banners cost.
 */
public final class ArtClient {
	private static final DynamicPaintingSpec[] SHOWN_PAINTINGS = new DynamicPaintingSpec[DynamicPaintingSpec.SLOTS];
	private static final Identifier[] PAINTING_TEXTURES = new Identifier[DynamicPaintingSpec.SLOTS];
	private static final DynamicBannerPatternSpec[] SHOWN_PATTERNS = new DynamicBannerPatternSpec[DynamicBannerPatternSpec.SLOTS];
	private static final boolean[] WRITTEN_PATTERNS = new boolean[DynamicBannerPatternSpec.SLOTS];
	private static volatile boolean bannerAtlasReloaded;
	private static volatile boolean shieldAtlasReloaded;
	private static int serial;

	private ArtClient() {
	}

	public static void initialize() {
		DynamicArt.setClientTarget(new DynamicEnchantments.ClientTarget() {
			@Override
			public @Nullable RegistryAccess registryAccess() {
				var connection = Minecraft.getInstance().getConnection();
				return connection == null ? null : connection.registryAccess();
			}

			@Override
			public boolean isSameThread() {
				return Minecraft.getInstance().isSameThread();
			}

			@Override
			public void execute(Runnable task) {
				Minecraft.getInstance().execute(task);
			}
		});
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			DynamicArt.clientDisconnected();
			client.execute(() -> releasePaintings(client));
		});
		ClientTickEvents.END_CLIENT_TICK.register(ArtClient::tick);
	}

	public static Identifier bannerSprite(int slot) {
		return LittleChemistry.id("entity/banner/" + DynamicArt.PATTERN_PREFIX + slot);
	}

	public static Identifier shieldSprite(int slot) {
		return LittleChemistry.id("entity/shield/" + DynamicArt.PATTERN_PREFIX + slot);
	}

	/** A rebuilt banner or shield atlas starts from the blank images: every bound pattern is written again. */
	public static void atlasReloaded(Identifier atlas) {
		if (atlas.equals(net.minecraft.client.renderer.Sheets.BANNER_SHEET)) bannerAtlasReloaded = true;
		if (atlas.equals(net.minecraft.client.renderer.Sheets.SHIELD_SHEET)) shieldAtlasReloaded = true;
	}

	/** The front texture of a bound painting carrier, or null while unbound (it then shows bare canvas). */
	public static @Nullable Identifier paintingTexture(int slot) {
		if (slot < 0 || slot >= PAINTING_TEXTURES.length) return null;
		var binding = DynamicArt.painting(slot);
		if (binding == null) return null;
		if (SHOWN_PAINTINGS[slot] != binding.spec()) updatePainting(Minecraft.getInstance(), slot, binding.spec());
		return PAINTING_TEXTURES[slot];
	}

	static void tick(Minecraft client) {
		for (int slot = 0; slot < SHOWN_PAINTINGS.length; slot++) {
			var binding = DynamicArt.painting(slot);
			DynamicPaintingSpec spec = binding == null ? null : binding.spec();
			if (spec != SHOWN_PAINTINGS[slot]) updatePainting(client, slot, spec);
		}
		writePatterns(client);
	}

	private static void updatePainting(Minecraft client, int slot, @Nullable DynamicPaintingSpec spec) {
		if (PAINTING_TEXTURES[slot] != null) {
			client.getTextureManager().release(PAINTING_TEXTURES[slot]);
			PAINTING_TEXTURES[slot] = null;
		}
		SHOWN_PAINTINGS[slot] = spec;
		if (spec == null) return;
		int width = spec.texture().width();
		int height = spec.texture().height();
		int[] argb = spec.texture().argb();
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, argb[y * width + x]);
		Identifier id = LittleChemistry.id("art/painting_" + slot + "_" + serial++);
		client.getTextureManager().register(id, new DynamicTexture(() -> "Little Chemistry painting " + spec.id(), image));
		PAINTING_TEXTURES[slot] = id;
	}

	private static void releasePaintings(Minecraft client) {
		for (int slot = 0; slot < PAINTING_TEXTURES.length; slot++) {
			if (PAINTING_TEXTURES[slot] != null) client.getTextureManager().release(PAINTING_TEXTURES[slot]);
			PAINTING_TEXTURES[slot] = null;
			SHOWN_PAINTINGS[slot] = null;
		}
	}

	private static void writePatterns(Minecraft client) {
		TextureAtlas banners;
		TextureAtlas shields;
		GpuTexture bannerTexture;
		GpuTexture shieldTexture;
		try {
			// Before the first resource load completes the atlases (or their GPU textures) do not exist yet.
			banners = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BANNER_PATTERNS);
			shields = client.getAtlasManager().getAtlasOrThrow(AtlasIds.SHIELD_PATTERNS);
			bannerTexture = banners.getTexture();
			shieldTexture = shields.getTexture();
		} catch (RuntimeException notReady) {
			return;
		}
		if (bannerTexture == null || bannerTexture.isClosed() || shieldTexture == null || shieldTexture.isClosed()) return;
		if (bannerAtlasReloaded || shieldAtlasReloaded) {
			bannerAtlasReloaded = false;
			shieldAtlasReloaded = false;
			java.util.Arrays.fill(WRITTEN_PATTERNS, false);
		}
		for (int slot = 0; slot < SHOWN_PATTERNS.length; slot++) {
			var binding = DynamicArt.pattern(slot);
			DynamicBannerPatternSpec spec = binding == null ? null : binding.spec();
			if (spec == SHOWN_PATTERNS[slot] && (WRITTEN_PATTERNS[slot] || spec == null)) continue;
			int[] banner = spec == null ? new int[ArtSheets.SHEET * ArtSheets.SHEET] : ArtSheets.bannerSheet(spec);
			int[] shield = spec == null ? new int[ArtSheets.SHEET * ArtSheets.SHEET] : ArtSheets.shieldSheet(spec);
			boolean written = upload(banners, bannerTexture, bannerSprite(slot), banner)
					& upload(shields, shieldTexture, shieldSprite(slot), shield);
			SHOWN_PATTERNS[slot] = spec;
			WRITTEN_PATTERNS[slot] = spec != null && written;
		}
	}

	/** Writes a square image into its sprite (edge pixels repeated into any padding) at every mip level. */
	private static boolean upload(TextureAtlas atlas, GpuTexture texture, Identifier spriteId, int[] argb) {
		int size = ArtSheets.SHEET;
		TextureAtlasSprite sprite = atlas.getSprite(spriteId);
		if (sprite == atlas.missingSprite() || sprite.contents().width() != size || sprite.contents().height() != size) {
			return false;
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
			level = downsample(level, width);
			width /= 2;
		}
		return true;
	}

	private static int[] downsample(int[] argb, int width) {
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
