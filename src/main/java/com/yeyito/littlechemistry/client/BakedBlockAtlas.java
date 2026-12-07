package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureAnimation;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generated block textures inside the vanilla block atlas, so chunk meshes can draw generated blocks. The atlas
 * reserves {@link #PAGES} blank sprites ({@code little_chemistry:bake/page_<n>}, stitched from one transparent image
 * at resource load); every block texture hash of the catalog gets a power-of-two square slot in one of them (a buddy
 * allocator, 16-pixel minimum). Slots sit on their own size's alignment and the pages on the atlas's mip alignment, so
 * each slot's mip levels are its own texture's and never bleed into a neighbour's. A slot keeps its place while its
 * hash stays in the catalog, so a catalog change only re-meshes blocks whose definitions changed; texture animations
 * write their current frame into the slot, like vanilla animated sprites, with no re-mesh.
 *
 * Slots are assigned on the client thread; meshing threads read them (and the page positions) without locks.
 */
public final class BakedBlockAtlas {
	public static final int PAGES = 4;
	public static final int PAGE_SIZE = 1024;
	static final int MIN_SLOT = 16;

	/** One texture's place: page, slot origin and size in page pixels, and the drawn area (scaled) inside it. */
	public record Slot(int page, int x, int y, int size, int width, int height, int scale, ChunkSectionLayer layer) {
	}

	private static final Map<String, Slot> SLOTS = new ConcurrentHashMap<>();
	private static final Map<String, DynamicTextureSpec> PIXELS = new HashMap<>();
	private static final Set<String> PENDING = new LinkedHashSet<>();
	private static final Map<String, Animated> ANIMATED = new HashMap<>();
	private static final Buddy[] ALLOCATORS = new Buddy[PAGES];
	/** Atlas-pixel origin of each page's content, and the atlas size; null before the atlas has been stitched. */
	private static volatile Pages pages;
	private static volatile boolean reuploadAll;
	private static int uploadsLastTick;
	private static int failedAllocations;

	static {
		for (int page = 0; page < PAGES; page++) ALLOCATORS[page] = new Buddy(PAGE_SIZE, MIN_SLOT);
	}

	record Pages(int[] x, int[] y, int atlasWidth, int atlasHeight) {
	}

	private BakedBlockAtlas() {
	}

	public static Identifier pageSprite(int page) {
		return LittleChemistry.id("bake/page_" + page);
	}

	static @Nullable DynamicTextureSpec pixels(String hash) {
		return PIXELS.get(hash);
	}

	/** The slot of a texture hash, or null when it has none (not a block texture of the catalog, or pages full). */
	public static @Nullable Slot slot(@Nullable String hash) {
		return hash == null ? null : SLOTS.get(hash);
	}

	/** True once the page sprites have been found in a stitched block atlas: atlas UVs exist. */
	public static boolean ready() {
		return pages != null;
	}

	/** Atlas U of {@code u} (0..1 across the texture) in {@code slot}; requires {@link #ready()}. */
	public static float u(Slot slot, float u) {
		Pages current = pages;
		return (current.x[slot.page] + slot.x + u * slot.width) / current.atlasWidth;
	}

	public static float v(Slot slot, float v) {
		Pages current = pages;
		return (current.y[slot.page] + slot.y + v * slot.height) / current.atlasHeight;
	}

	/** The block atlas was (re)stitched from blank pages: find the pages again and write every slot again. */
	public static void atlasReloaded(TextureAtlas atlas) {
		int[] x = new int[PAGES];
		int[] y = new int[PAGES];
		int width = 0;
		int height = 0;
		for (int page = 0; page < PAGES; page++) {
			TextureAtlasSprite sprite = atlas.getSprite(pageSprite(page));
			if (sprite == atlas.missingSprite() || sprite.contents().width() != PAGE_SIZE
					|| sprite.contents().height() != PAGE_SIZE) {
				LittleChemistry.LOGGER.warn("Block atlas has no {}x{} page {}: generated blocks keep their block-entity "
						+ "renderer", PAGE_SIZE, PAGE_SIZE, pageSprite(page));
				pages = null;
				return;
			}
			// Content size over the UV span is the atlas size; it is exact for power-of-two atlases.
			width = Math.round(PAGE_SIZE / (sprite.getU1() - sprite.getU0()));
			height = Math.round(PAGE_SIZE / (sprite.getV1() - sprite.getV0()));
			x[page] = Math.round(sprite.getU0() * width);
			y[page] = Math.round(sprite.getV0() * height);
		}
		pages = new Pages(x, y, width, height);
		reuploadAll = true;
	}

	/**
	 * Gives every block texture of {@code catalog} a slot (keeping existing ones) and frees the rest. Returns the
	 * hashes whose slot appeared, moved or vanished, so callers can re-mesh what used them.
	 */
	static Set<String> sync(List<DynamicContentDefinition> catalog) {
		Map<String, DynamicTextureSpec> wanted = new LinkedHashMap<>();
		Map<String, List<DynamicTextureSpec>> frames = new HashMap<>();
		Map<String, DynamicTextureAnimation> animations = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) {
			if (definition.block() == null || definition.blockModel() == null) continue;
			for (DynamicBlockTexture texture : definition.blockModel().textures()) {
				wanted.putIfAbsent(texture.hash(), texture.texture());
			}
		}
		for (DynamicContentDefinition definition : catalog) {
			if (definition.block() == null || definition.renderFx().isEmpty()) continue;
			for (DynamicTextureAnimation animation : definition.renderFx().animations()) {
				DynamicTextureSpec base = wanted.get(animation.target());
				if (base == null || animation.frames().isEmpty()) continue;
				boolean sameSize = true;
				for (DynamicTextureSpec frame : animation.frames()) {
					sameSize &= frame.width() == base.width() && frame.height() == base.height();
				}
				if (!sameSize) continue;
				animations.putIfAbsent(animation.target(), animation);
				frames.put(animation.target(), animation.frames());
			}
		}
		PlainFlickerTextures.collect(catalog, wanted, frames);
		return sync(wanted, frames, animations);
	}

	/** {@link #sync(List)} over textures directly: hash to pixels, and the animations over them. */
	static Set<String> sync(Map<String, DynamicTextureSpec> wanted, Map<String, List<DynamicTextureSpec>> frames,
			Map<String, DynamicTextureAnimation> animations) {
		Set<String> changed = new HashSet<>();
		for (var iterator = SLOTS.entrySet().iterator(); iterator.hasNext(); ) {
			var entry = iterator.next();
			Slot slot = entry.getValue();
			DynamicTextureSpec spec = wanted.get(entry.getKey());
			if (spec != null && slot.layer == layer(spec, frames.get(entry.getKey()))) continue;
			ALLOCATORS[slot.page].free(slot.x, slot.y, slot.size);
			iterator.remove();
			PIXELS.remove(entry.getKey());
			PENDING.remove(entry.getKey());
			changed.add(entry.getKey());
		}
		List<Map.Entry<String, DynamicTextureSpec>> missing = new ArrayList<>();
		for (var entry : wanted.entrySet()) if (!SLOTS.containsKey(entry.getKey())) missing.add(entry);
		// Largest first keeps the buddy pages tight.
		missing.sort(Comparator.comparingInt((Map.Entry<String, DynamicTextureSpec> entry) ->
				slotSize(entry.getValue())).reversed().thenComparing(Map.Entry::getKey));
		int failed = 0;
		for (var entry : missing) {
			DynamicTextureSpec spec = entry.getValue();
			int size = slotSize(spec);
			Slot slot = null;
			for (int page = 0; page < PAGES && slot == null; page++) {
				int[] place = ALLOCATORS[page].allocate(size);
				if (place == null) continue;
				int scale = scale(spec);
				slot = new Slot(page, place[0], place[1], size, spec.width() * scale, spec.height() * scale, scale,
						layer(spec, frames.get(entry.getKey())));
			}
			if (slot == null) {
				failed++;
				continue;
			}
			SLOTS.put(entry.getKey(), slot);
			PIXELS.put(entry.getKey(), spec);
			PENDING.add(entry.getKey());
			changed.add(entry.getKey());
		}
		if (failed > 0 && failed != failedAllocations) {
			LittleChemistry.LOGGER.warn("Baked block atlas pages are full: {} generated block textures keep the "
					+ "block-entity renderer", failed);
		}
		failedAllocations = failed;
		ANIMATED.keySet().retainAll(animations.keySet());
		for (var entry : animations.entrySet()) {
			Animated existing = ANIMATED.get(entry.getKey());
			if (existing == null || existing.spec != entry.getValue()) {
				ANIMATED.put(entry.getKey(), new Animated(entry.getValue()));
			}
		}
		return changed;
	}

	static void clear() {
		SLOTS.clear();
		PIXELS.clear();
		PENDING.clear();
		ANIMATED.clear();
		for (int page = 0; page < PAGES; page++) ALLOCATORS[page] = new Buddy(PAGE_SIZE, MIN_SLOT);
	}

	/** Places the pages as a stitched atlas would, for tests. */
	static void pagesForTest(int atlasWidth, int atlasHeight, int[] x, int[] y) {
		pages = new Pages(x.clone(), y.clone(), atlasWidth, atlasHeight);
	}

	/** Client tick: write new slots and the frames of animated textures into the atlas. */
	static void tick(Minecraft client) {
		uploadsLastTick = 0;
		Pages current = pages;
		if (current == null) return;
		GpuTexture texture;
		try {
			TextureAtlas atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
			texture = atlas.getTexture();
		} catch (RuntimeException notReady) {
			return;
		}
		if (texture == null || texture.isClosed()) return;
		if (reuploadAll) {
			reuploadAll = false;
			PENDING.addAll(SLOTS.keySet());
			for (Animated animated : ANIMATED.values()) animated.shownFrame = -1;
		}
		long time = client.level == null ? 0 : client.level.getGameTime();
		for (var iterator = PENDING.iterator(); iterator.hasNext(); ) {
			String hash = iterator.next();
			iterator.remove();
			Slot slot = SLOTS.get(hash);
			DynamicTextureSpec spec = PIXELS.get(hash);
			if (slot == null || spec == null) continue;
			Animated animated = ANIMATED.get(hash);
			int[] argb = animated == null ? spec.argb() : animated.pixels(time);
			write(texture, current, slot, argb, spec.width(), spec.height());
			PlainFlickerTextures.forget(hash);
			uploadsLastTick++;
		}
		uploadsLastTick += PlainFlickerTextures.tick(client, texture, current);
		for (var entry : ANIMATED.entrySet()) {
			Slot slot = SLOTS.get(entry.getKey());
			DynamicTextureSpec spec = PIXELS.get(entry.getKey());
			if (slot == null || spec == null) continue;
			int[] frame = entry.getValue().advance(time);
			if (frame == null) continue;
			write(texture, current, slot, frame, spec.width(), spec.height());
			uploadsLastTick++;
		}
	}

	static int slots() {
		return SLOTS.size();
	}

	static int usedPixels() {
		int used = 0;
		for (Slot slot : SLOTS.values()) used += slot.size * slot.size;
		return used;
	}

	static int uploadsLastTick() {
		return uploadsLastTick;
	}

	static int failedAllocations() {
		return failedAllocations;
	}

	/** Upscale for textures smaller than a slot, so tiny textures still have mip levels of their own. */
	static int scale(DynamicTextureSpec spec) {
		int largest = Math.max(spec.width(), spec.height());
		return largest >= MIN_SLOT ? 1 : Math.max(1, MIN_SLOT / largest);
	}

	static int slotSize(DynamicTextureSpec spec) {
		int scale = scale(spec);
		int largest = Math.max(spec.width(), spec.height()) * scale;
		return Math.max(MIN_SLOT, Integer.highestOneBit(largest - 1) << 1);
	}

	/**
	 * Same rule as the block-entity renderer ({@link DynamicTranslucency}): semi-transparent pixels in any frame draw
	 * translucent, clear pixels cut out, and fully opaque textures use the solid layer.
	 */
	static ChunkSectionLayer layer(DynamicTextureSpec spec, @Nullable List<DynamicTextureSpec> frames) {
		ChunkSectionLayer layer = layer(spec.argb());
		if (frames != null) {
			for (DynamicTextureSpec frame : frames) {
				ChunkSectionLayer next = layer(frame.argb());
				if (next.ordinal() > layer.ordinal()) layer = next;
			}
		}
		return layer;
	}

	private static ChunkSectionLayer layer(int[] argb) {
		boolean clear = false;
		for (int pixel : argb) {
			int alpha = pixel >>> 24;
			if (alpha != 0 && alpha != 0xFF) return ChunkSectionLayer.TRANSLUCENT;
			clear |= alpha == 0;
		}
		return clear ? ChunkSectionLayer.CUTOUT : ChunkSectionLayer.SOLID;
	}

	/**
	 * The slot's square image: the texture scaled up by the slot's integer scale at the top left, the rest repeating
	 * its last column and row so lower mip levels near the edges stay the texture's own colours.
	 */
	static int[] slotPixels(Slot slot, int[] argb, int width, int height) {
		int size = slot.size;
		int[] result = new int[size * size];
		for (int y = 0; y < size; y++) {
			int sourceY = Math.min(y / slot.scale, height - 1);
			for (int x = 0; x < size; x++) {
				int sourceX = Math.min(x / slot.scale, width - 1);
				result[y * size + x] = argb[sourceY * width + sourceX];
			}
		}
		return result;
	}

	static void write(GpuTexture texture, Pages current, Slot slot, int[] argb, int width, int height) {
		int[] level = slotPixels(slot, argb, width, height);
		int size = slot.size;
		int originX = current.x[slot.page] + slot.x;
		int originY = current.y[slot.page] + slot.y;
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		for (int mip = 0; mip < texture.getMipLevels() && size >= 1; mip++) {
			try (NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false)) {
				for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) image.setPixel(x, y, level[y * size + x]);
				encoder.writeToTexture(texture, image, mip, 0, originX >> mip, originY >> mip);
			}
			if (size == 1) break;
			level = DynamicFluidTextures.downsample(level, size);
			size /= 2;
		}
	}

	/** An animation over a block texture, and which frame its slot holds. */
	private static final class Animated {
		final DynamicTextureAnimation spec;
		final int[][] frames;
		int shownFrame = -1;
		double shownBlend = -1;

		Animated(DynamicTextureAnimation spec) {
			this.spec = spec;
			this.frames = new int[spec.frames().size()][];
			for (int index = 0; index < frames.length; index++) frames[index] = spec.frames().get(index).argb();
		}

		int[] pixels(long time) {
			double[] sample = spec.sample(time);
			int frame = (int) sample[0];
			double blend = sample[2];
			shownFrame = frame;
			shownBlend = blend;
			return blend <= 0 ? frames[frame] : RenderFxClient.blend(frames[frame], frames[(int) sample[1]], blend);
		}

		/** The next pixels to write, or null when the slot already shows this tick's frame. */
		int @Nullable [] advance(long time) {
			double[] sample = spec.sample(time);
			int frame = (int) sample[0];
			double blend = sample[2];
			if (frame == shownFrame && Math.abs(blend - shownBlend) < 1e-6) return null;
			return pixels(time);
		}
	}

	/**
	 * Square power-of-two buddy allocator over one page. Free blocks are kept per size level in sorted sets (by
	 * position), so allocation is deterministic and freed buddies merge back.
	 */
	static final class Buddy {
		private final int size;
		private final int minimum;
		private final List<TreeSet<Long>> free = new ArrayList<>();

		Buddy(int size, int minimum) {
			this.size = size;
			this.minimum = minimum;
			for (int block = size; block >= minimum; block /= 2) free.add(new TreeSet<>());
			free.getFirst().add(key(0, 0));
		}

		private int level(int block) {
			return Integer.numberOfTrailingZeros(size) - Integer.numberOfTrailingZeros(block);
		}

		/** Top-left corner of a free block of {@code block} pixels, or null when none is left. */
		int @Nullable [] allocate(int block) {
			if (block > size || block < minimum || Integer.bitCount(block) != 1) return null;
			int want = level(block);
			int found = want;
			while (found >= 0 && free.get(found).isEmpty()) found--;
			if (found < 0) return null;
			long chosen = free.get(found).pollFirst();
			int x = (int) (chosen >> 32);
			int y = (int) chosen;
			for (int level = found; level < want; level++) {
				int half = size >> (level + 1);
				free.get(level + 1).add(key(x + half, y));
				free.get(level + 1).add(key(x, y + half));
				free.get(level + 1).add(key(x + half, y + half));
			}
			return new int[] {x, y};
		}

		void free(int x, int y, int block) {
			int level = level(block);
			while (level > 0) {
				int parentSize = block * 2;
				int parentX = x - Math.floorMod(x, parentSize);
				int parentY = y - Math.floorMod(y, parentSize);
				TreeSet<Long> siblings = free.get(level);
				long a = key(parentX, parentY);
				long b = key(parentX + block, parentY);
				long c = key(parentX, parentY + block);
				long d = key(parentX + block, parentY + block);
				long self = key(x, y);
				boolean allFree = true;
				for (long other : new long[] {a, b, c, d}) if (other != self && !siblings.contains(other)) allFree = false;
				if (!allFree) break;
				for (long other : new long[] {a, b, c, d}) siblings.remove(other);
				x = parentX;
				y = parentY;
				block = parentSize;
				level--;
			}
			free.get(level).add(key(x, y));
		}

		int freePixels() {
			int total = 0;
			for (int level = 0; level < free.size(); level++) {
				int block = size >> level;
				total += free.get(level).size() * block * block;
			}
			return total;
		}

		private static long key(int x, int y) {
			return (long) x << 32 | (y & 0xFFFFFFFFL);
		}
	}
}
