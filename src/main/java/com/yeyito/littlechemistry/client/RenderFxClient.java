package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicGlowLayer;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.DynamicRigExpression;
import com.yeyito.littlechemistry.content.DynamicTextureAnimation;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Client half of {@link DynamicRenderFx}: registers each glow layer as its own runtime texture, evaluates glow
 * intensities for the renderers, and plays texture animations by writing the current frame into the animated texture
 * once per tick (vanilla animated textures advance per tick too). Nothing is reloaded or re-meshed: every content
 * texture is its own GPU texture, so a frame is one small upload.
 */
public final class RenderFxClient {
	private static final Map<String, Entry> ENTRIES = new HashMap<>();
	/**
	 * Client tick at which each animated texture (by hash) was last drawn. Animations of textures nobody drew in the
	 * last {@link #IDLE_TICKS} ticks skip their uploads; worn-armor sheets are drawn by name, so they always animate.
	 */
	private static final Map<String, long[]> DRAWN = new HashMap<>();
	private static final int IDLE_TICKS = 40;
	private static long ticks;
	private static List<DynamicContentDefinition> seenCatalog = List.of();
	private static int nextTextureId;
	/** Frame uploads during the last tick, for {@code /littlechemistry renderfx} style diagnostics and tests. */
	static int uploadsLastTick;

	private RenderFxClient() {
	}

	public static void initialize() {
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
			tick(client);
			RenderFxBeams.tick(client);
		});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
				com.yeyito.littlechemistry.renderfx.RenderFxPayload.TYPE,
				(payload, context) -> RenderFxBeams.accept(payload));
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(RenderFxBeams::render);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
				(handler, client) -> RenderFxBeams.clear());
	}

	/** Client tick: follow catalog changes and advance animations. */
	public static void tick(Minecraft client) {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog != seenCatalog) {
			seenCatalog = catalog;
			rebuild(client, catalog);
		}
		uploadsLastTick = 0;
		long started = RenderFxStats.ENABLED ? System.nanoTime() : 0;
		ticks++;
		if (!ENTRIES.isEmpty()) {
			long time = client.level == null ? 0 : client.level.getGameTime();
			for (Entry entry : ENTRIES.values()) {
				for (Animation animation : entry.animations) {
					long[] drawn = DRAWN.get(animation.spec.target());
					if (drawn != null && ticks - drawn[0] > IDLE_TICKS
							&& RuntimeTextureStore.loadedArmorTextures(animation.spec.target()) == null) continue;
					uploadsLastTick += animation.advance(client, time) ? 1 : 0;
				}
			}
		}
		if (RenderFxStats.ENABLED) RenderFxStats.tick(client, uploadsLastTick, System.nanoTime() - started);
	}

	public static void clear(Minecraft client) {
		for (Entry entry : ENTRIES.values()) entry.close(client, false);
		ENTRIES.clear();
		DRAWN.clear();
		seenCatalog = List.of();
	}

	private static void rebuild(Minecraft client, List<DynamicContentDefinition> catalog) {
		Map<String, Entry> next = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) {
			if (definition.renderFx().isEmpty()) continue;
			Entry existing = ENTRIES.remove(definition.name());
			if (existing != null && existing.fx.equals(definition.renderFx())) {
				existing.definition = definition;
				next.put(definition.name(), existing);
				continue;
			}
			if (existing != null) existing.close(client, true);
			try {
				next.put(definition.name(), new Entry(client, definition));
			} catch (RuntimeException error) {
				LittleChemistry.LOGGER.warn("Could not prepare render effects of {}", definition.name(), error);
			}
		}
		for (Entry removed : ENTRIES.values()) removed.close(client, true);
		ENTRIES.clear();
		ENTRIES.putAll(next);
		DRAWN.clear();
		for (Entry entry : ENTRIES.values()) {
			for (Animation animation : entry.animations) {
				DRAWN.put(animation.spec.target(), new long[] {Long.MIN_VALUE / 2});
			}
		}
	}

	static @Nullable Entry entry(@Nullable DynamicContentDefinition definition) {
		if (definition == null || definition.renderFx().isEmpty()) return null;
		Entry entry = ENTRIES.get(definition.name());
		return entry == null || entry.definition != definition && !entry.fx.equals(definition.renderFx()) ? null : entry;
	}

	/** The glow layer over {@code textureHash} of this content, ready to draw, or null. */
	public static @Nullable Glow glow(@Nullable DynamicContentDefinition definition, @Nullable String textureHash) {
		Entry entry = entry(definition);
		Glow glow = entry == null || textureHash == null ? null : entry.glows.get(textureHash);
		if (glow != null) drawn(glow.hash);
		return glow;
	}

	/** Called whenever a renderer looks a content texture up; keeps that texture's animation running. */
	static void drawn(String hash) {
		if (DRAWN.isEmpty()) return;
		long[] drawn = DRAWN.get(hash);
		if (drawn != null) drawn[0] = ticks;
	}

	/** True when this content's look changes over time by itself, so cached GUI icons must redraw each frame. */
	public static boolean animates(@Nullable DynamicContentDefinition definition) {
		return definition != null && !definition.renderFx().isEmpty() && definition.renderFx().animatesOverTime();
	}

	/** Seconds of game time, continuous between ticks. */
	public static double time() {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) return 0;
		return (client.level.getGameTime() + client.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 20.0;
	}

	/** 0..1 through the day, 0 at noon and 0.5 at midnight. */
	public static double dayTime() {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) return 0;
		return Math.floorMod(client.level.getOverworldClockTime() - 6000L, 24000L) / 24000.0;
	}

	/** One glow layer as the renderers draw it. */
	public static final class Glow {
		final DynamicGlowLayer layer;
		final Identifier texture;
		final String hash;
		private final DynamicRigExpression intensity;
		private final List<String> states;
		private final double constant;
		private final double[] sources;

		private Glow(DynamicGlowLayer layer, Identifier texture, String hash) {
			this.layer = layer;
			this.texture = texture;
			this.hash = hash;
			this.states = List.copyOf(layer.stateNames());
			this.intensity = DynamicGlowLayer.parse(layer.intensity(), layer.stateNames());
			this.sources = new double[DynamicGlowLayer.SOURCE_COUNT + states.size()];
			this.constant = intensity.isConstant() ? Math.clamp(intensity.evaluate(sources), 0.0, 1.0) : -1;
		}

		/** Opacity 0..1 now; {@code state} answers {@code state.<name>} (null reads 0). */
		public float intensity(double seed, @Nullable ToDoubleFunction<String> state) {
			if (constant >= 0) return (float) constant;
			sources[0] = time();
			sources[1] = dayTime();
			sources[2] = seed;
			for (int index = 0; index < states.size(); index++) {
				sources[DynamicGlowLayer.SOURCE_COUNT + index] = state == null ? 0 : state.applyAsDouble(states.get(index));
			}
			return (float) Math.clamp(intensity.evaluate(sources), 0.0, 1.0);
		}

		public Identifier texture() {
			return texture;
		}

		/** Full-bright and blended; vertex alpha carries the intensity. */
		public RenderType renderType() {
			return RenderTypes.entityTranslucentEmissive(texture);
		}

		public List<String> states() {
			return states;
		}
	}

	/** A content's prepared glows and animations. */
	static final class Entry {
		DynamicContentDefinition definition;
		final DynamicRenderFx fx;
		final Map<String, Glow> glows = new HashMap<>();
		final List<Animation> animations = new ArrayList<>();
		private final List<Identifier> registered = new ArrayList<>();

		Entry(Minecraft client, DynamicContentDefinition definition) {
			this.definition = definition;
			this.fx = definition.renderFx();
			Map<String, DynamicTexture> glowTextures = new HashMap<>();
			for (DynamicGlowLayer layer : fx.glows()) {
				Identifier id = LittleChemistry.id("renderfx/glow_" + nextTextureId++);
				DynamicTexture texture = new DynamicTexture(() -> "Little Chemistry glow " + definition.name(),
						image(layer.texture()));
				client.getTextureManager().register(id, texture);
				registered.add(id);
				String glowHash = hash(layer.texture());
				glows.put(layer.target(), new Glow(layer, id, glowHash));
				glowTextures.put(glowHash, texture);
			}
			for (DynamicTextureAnimation animation : fx.animations()) {
				animations.add(new Animation(animation, glowTextures.get(animation.target())));
			}
		}

		void close(Minecraft client, boolean restore) {
			if (restore) for (Animation animation : animations) animation.restore(client);
			for (Identifier id : registered) {
				try {
					client.getTextureManager().release(id);
				} catch (RuntimeException ignored) {
					// Already released with the texture manager.
				}
			}
			registered.clear();
		}
	}

	/** Writes one animation's current frame into its target texture(s) when the frame changes. */
	static final class Animation {
		final DynamicTextureAnimation spec;
		private final int[][] frames;
		private final @Nullable DynamicTexture ownTexture;
		private final boolean translucent;
		private int shownFrame = -1;
		private double shownBlend = -1;
		private @Nullable AbstractTexture boundTo;
		private int @Nullable [] original;

		Animation(DynamicTextureAnimation spec, @Nullable DynamicTexture ownTexture) {
			this.spec = spec;
			this.ownTexture = ownTexture;
			this.frames = new int[spec.frames().size()][];
			boolean anyTranslucent = false;
			for (int index = 0; index < frames.length; index++) {
				DynamicTextureSpec frame = spec.frames().get(index);
				frames[index] = frame.argb();
				anyTranslucent |= frame.translucent();
			}
			this.translucent = anyTranslucent;
		}

		/** Pixels of the frame at {@code time} ticks: exact frames are shared, blends are fresh arrays. */
		int[] pixels(double time) {
			double[] sample = spec.sample(time);
			int frame = (int) sample[0];
			double blend = sample[2];
			if (blend <= 0) return frames[frame];
			return blend(frames[frame], frames[(int) sample[1]], blend);
		}

		boolean advance(Minecraft client, long time) {
			double[] sample = spec.sample(time);
			int frame = (int) sample[0];
			double blend = sample[2];
			// Interpolated frames change every tick; exact frames only when the index moves.
			if (frame == shownFrame && Math.abs(blend - shownBlend) < 1e-6 && boundTo != null && boundTo == current(client)) {
				return false;
			}
			int[] pixels = blend <= 0 ? frames[frame] : blend(frames[frame], frames[(int) sample[1]], blend);
			if (!write(client, pixels)) return false;
			shownFrame = frame;
			shownBlend = blend;
			return true;
		}

		private @Nullable AbstractTexture current(Minecraft client) {
			if (ownTexture != null) return ownTexture;
			Identifier id = RuntimeTextureStore.loadedTexture(spec.target());
			if (id == null) {
				List<Identifier> armor = RuntimeTextureStore.loadedArmorTextures(spec.target());
				id = armor == null ? null : armor.getFirst();
			}
			return id == null ? null : client.getTextureManager().getTexture(id);
		}

		private boolean write(Minecraft client, int[] pixels) {
			int width = spec.width();
			int height = spec.height();
			if (ownTexture != null) {
				boundTo = ownTexture;
				return upload(ownTexture, pixels, width, height);
			}
			boolean wrote = false;
			Identifier id = RuntimeTextureStore.loadedTexture(spec.target());
			if (id != null && client.getTextureManager().getTexture(id) instanceof DynamicTexture texture) {
				if (boundTo != texture) {
					boundTo = texture;
					original = snapshot(texture);
				}
				wrote = upload(texture, pixels, width, height);
				if (translucent) DynamicTranslucency.markTranslucent(spec.target());
			}
			List<Identifier> armor = RuntimeTextureStore.loadedArmorTextures(spec.target());
			if (armor != null && armor.size() == 3) {
				for (int index = 0; index < 2; index++) {
					if (client.getTextureManager().getTexture(armor.get(index)) instanceof DynamicTexture texture) {
						if (index == 0 && boundTo != texture) {
							boundTo = texture;
							original = snapshot(texture);
						}
						wrote |= upload(texture, pixels, width, height);
					}
				}
				if (client.getTextureManager().getTexture(armor.get(2)) instanceof DynamicTexture baby) {
					try (NativeImage adult = new NativeImage(NativeImage.Format.RGBA, width, height, false);
							NativeImage remapped = remap(adult, pixels, width, height)) {
						NativeImage target = baby.getPixels();
						if (target != null && target.getWidth() == remapped.getWidth()
								&& target.getHeight() == remapped.getHeight()) {
							target.copyFrom(remapped);
							baby.upload();
						}
					}
				}
			}
			return wrote;
		}

		private static NativeImage remap(NativeImage adult, int[] pixels, int width, int height) {
			for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) adult.setPixel(x, y, pixels[y * width + x]);
			return RuntimeTextureStore.babyArmor(adult);
		}

		void restore(Minecraft client) {
			if (ownTexture != null || original == null || boundTo == null) return;
			if (boundTo == current(client) && boundTo instanceof DynamicTexture texture) {
				write(client, original);
			}
			original = null;
			boundTo = null;
		}

		private int @Nullable [] snapshot(DynamicTexture texture) {
			NativeImage image = texture.getPixels();
			if (image == null) return null;
			int[] pixels = new int[image.getWidth() * image.getHeight()];
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) pixels[y * image.getWidth() + x] = image.getPixel(x, y);
			}
			return pixels;
		}
	}

	private static boolean upload(DynamicTexture texture, int[] pixels, int width, int height) {
		NativeImage image = texture.getPixels();
		if (image == null || image.getWidth() != width || image.getHeight() != height) return false;
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, pixels[y * width + x]);
		texture.upload();
		return true;
	}

	/** Linear blend of two ARGB frames, alpha included. */
	static int[] blend(int[] from, int[] to, double amount) {
		int[] result = new int[from.length];
		int t = (int) Math.round(Math.clamp(amount, 0.0, 1.0) * 256);
		for (int index = 0; index < from.length; index++) {
			int a = from[index];
			int b = to[index];
			int alpha = ((a >>> 24) * (256 - t) + (b >>> 24) * t) >> 8;
			int red = ((a >> 16 & 0xFF) * (256 - t) + (b >> 16 & 0xFF) * t) >> 8;
			int green = ((a >> 8 & 0xFF) * (256 - t) + (b >> 8 & 0xFF) * t) >> 8;
			int blue = ((a & 0xFF) * (256 - t) + (b & 0xFF) * t) >> 8;
			result[index] = alpha << 24 | red << 16 | green << 8 | blue;
		}
		return result;
	}

	private static NativeImage image(DynamicTextureSpec texture) {
		int width = texture.width();
		int height = texture.height();
		int[] pixels = texture.argb();
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, pixels[y * width + x]);
		return image;
	}

	private static String hash(DynamicTextureSpec texture) {
		try {
			return com.yeyito.littlechemistry.content.DynamicTextureAsset.sha256(texture.renderPng());
		} catch (java.io.IOException error) {
			throw new IllegalStateException(error);
		}
	}
}
