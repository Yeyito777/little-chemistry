package com.yeyito.littlechemistry.client.screenfx;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicHeldState;
import com.yeyito.littlechemistry.screenfx.DynamicLightField;
import com.yeyito.littlechemistry.screenfx.DynamicLightSpec;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;

import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * Moving light from carried generated content, LambDynamicLights-style but self-contained. Each client tick it collects
 * every light source near the camera (held, worn, dropped, thrown, framed items and glowing generated entities) into
 * an immutable {@link DynamicLightField}; block meshing and entity lighting read that field through two hooks on
 * vanilla's light lookups. When a source enters a new block, changes level or disappears, the chunk sections its
 * light touches (before and after) are re-meshed, a bounded number per tick in arrival order.
 */
public final class DynamicLights {
	/** Most sources tracked at once (the nearest win). */
	public static final int MAX_SOURCES = 256;
	/** Sections re-meshed per tick at most; the rest wait for later ticks. */
	public static final int MAX_DIRTY_SECTIONS_PER_TICK = 96;
	private static final double MAX_DISTANCE = 128;
	/** How strongly a coloured light tints the blocks it dominates. */
	private static final float TINT_AMOUNT = 0.85F;
	private static volatile DynamicLightField field = DynamicLightField.EMPTY;
	private static volatile int skyDarken;
	private static Int2LongOpenHashMap previous = new Int2LongOpenHashMap();
	private static final LongOpenHashSet pendingSet = new LongOpenHashSet();
	private static final LongArrayFIFOQueue pending = new LongArrayFIFOQueue();
	private static ClientLevel trackedLevel;
	/** Nanoseconds spent in the last tick's collection (for the frame-cost measurement). */
	private static volatile long lastTickNanos;
	private static double[][] published = {new double[0], new double[0], new double[0]};
	private static int[] publishedLevels = new int[0], publishedColors = new int[0];
	/** {@code -Dlittlechemistry.lightStats=true} logs collection cost, source count and frame rate every 5 s. */
	private static final boolean STATS = Boolean.getBoolean("littlechemistry.lightStats");
	private static long statsNanos, statsMaxNanos, statsDirty;
	private static int statsTicks;

	private DynamicLights() {
	}

	public static void initialize() {
		ClientTickEvents.END_CLIENT_TICK.register(DynamicLights::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(DynamicLights::clear));
	}

	public static DynamicLightField field() {
		return field;
	}

	public static long lastTickNanos() {
		return lastTickNanos;
	}

	/** Raises a packed light value's block light to the moving light at {@code pos}. Any thread. */
	public static int apply(int packed, BlockPos pos) {
		DynamicLightField current = field;
		if (current.isEmpty()) return packed;
		int level = current.level(pos.getX(), pos.getY(), pos.getZ());
		return level > LightCoordsUtil.block(packed) ? LightCoordsUtil.withBlock(packed, level) : packed;
	}

	/**
	 * Tint for a meshed quad at {@code pos}: the coloured share of the moving light there, weakened where daylight or
	 * the block's own light already outshine it. 0 when untinted.
	 */
	public static int quadTint(BlockAndTintGetter level, BlockPos pos) {
		DynamicLightField current = field;
		if (!current.anyTinted()) return 0;
		int tint = current.tint(pos.getX(), pos.getY(), pos.getZ());
		if (tint == 0) return 0;
		int dynamic = current.level(pos.getX(), pos.getY(), pos.getZ());
		int block = level.getBrightness(LightLayer.BLOCK, pos);
		int sky = Math.max(0, level.getBrightness(LightLayer.SKY, pos) - skyDarken);
		float dominance = Math.max(0, Math.min(1, (dynamic - Math.max(block, sky)) / 4.0F));
		int strength = Math.round((tint >>> 24) * dominance * TINT_AMOUNT);
		return strength <= 0 ? 0 : strength << 24 | tint & 0xFFFFFF;
	}

	private static void tick(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null || client.player == null) {
			if (trackedLevel != null) clear();
			return;
		}
		if (level != trackedLevel) {
			clear();
			trackedLevel = level;
		}
		long started = System.nanoTime();
		skyDarken = level.getSkyDarken();
		Entity camera = client.getCameraEntity() == null ? client.player : client.getCameraEntity();
		Vec3 eye = camera.getEyePosition();
		int capacity = 32;
		double[] xs = new double[capacity], ys = new double[capacity], zs = new double[capacity], distances = new double[capacity];
		int[] levels = new int[capacity], colors = new int[capacity], ids = new int[capacity];
		int count = 0;
		double maxSquared = MAX_DISTANCE * MAX_DISTANCE;
		for (Entity entity : level.entitiesForRendering()) {
			double squared = entity.distanceToSqr(eye);
			if (squared > maxSquared || entity.isRemoved()) continue;
			DynamicLightSpec light = lightOf(entity);
			if (light == null) continue;
			if (count == capacity) {
				capacity *= 2;
				xs = Arrays.copyOf(xs, capacity);
				ys = Arrays.copyOf(ys, capacity);
				zs = Arrays.copyOf(zs, capacity);
				distances = Arrays.copyOf(distances, capacity);
				levels = Arrays.copyOf(levels, capacity);
				colors = Arrays.copyOf(colors, capacity);
				ids = Arrays.copyOf(ids, capacity);
			}
			Vec3 position = entity.position();
			xs[count] = position.x;
			ys[count] = position.y + Math.min(1.5, entity.getBbHeight() * 0.6);
			zs[count] = position.z;
			distances[count] = squared;
			levels[count] = light.level();
			colors[count] = light.color();
			ids[count] = entity.getId();
			count++;
		}
		if (count > MAX_SOURCES) {
			Integer[] order = new Integer[count];
			for (int index = 0; index < count; index++) order[index] = index;
			double[] byDistance = distances;
			Arrays.sort(order, (a, b) -> Double.compare(byDistance[a], byDistance[b]));
			double[] nx = new double[MAX_SOURCES], ny = new double[MAX_SOURCES], nz = new double[MAX_SOURCES];
			int[] nl = new int[MAX_SOURCES], nc = new int[MAX_SOURCES], ni = new int[MAX_SOURCES];
			for (int index = 0; index < MAX_SOURCES; index++) {
				int from = order[index];
				nx[index] = xs[from];
				ny[index] = ys[from];
				nz[index] = zs[from];
				nl[index] = levels[from];
				nc[index] = colors[from];
				ni[index] = ids[from];
			}
			xs = nx;
			ys = ny;
			zs = nz;
			levels = nl;
			colors = nc;
			ids = ni;
			count = MAX_SOURCES;
		}
		Int2LongOpenHashMap current = new Int2LongOpenHashMap(count);
		boolean changed = count != previous.size();
		for (int index = 0; index < count; index++) {
			long state = state(xs[index], ys[index], zs[index], levels[index], colors[index]);
			current.put(ids[index], state);
			long before = previous.getOrDefault(ids[index], Long.MIN_VALUE);
			if (before == state) continue;
			changed = true;
			if (before != Long.MIN_VALUE) markAround(before);
			markAround(state);
		}
		for (var entry : previous.int2LongEntrySet()) {
			if (!current.containsKey(entry.getIntKey())) {
				changed = true;
				markAround(entry.getLongValue());
			}
		}
		previous = current;
		// Republished whenever any source moved at all, so entity lighting follows exact positions; meshes only
		// rebuild on block changes. Still sources (dropped items, idle mobs) cost no rebuild.
		if (changed || moved(xs, ys, zs, levels, colors, count)) {
			field = count == 0 ? DynamicLightField.EMPTY : new DynamicLightField(xs, ys, zs, levels, colors, count);
			published = new double[][] {Arrays.copyOf(xs, count), Arrays.copyOf(ys, count), Arrays.copyOf(zs, count)};
			publishedLevels = Arrays.copyOf(levels, count);
			publishedColors = Arrays.copyOf(colors, count);
		}
		int flushed = flushDirty(client);
		lastTickNanos = System.nanoTime() - started;
		if (STATS) stats(client, count, flushed);
	}

	private static boolean moved(double[] xs, double[] ys, double[] zs, int[] levels, int[] colors, int count) {
		if (publishedLevels.length != count) return true;
		double[] px = published[0], py = published[1], pz = published[2];
		for (int index = 0; index < count; index++) {
			if (xs[index] != px[index] || ys[index] != py[index] || zs[index] != pz[index]
					|| levels[index] != publishedLevels[index] || colors[index] != publishedColors[index]) {
				return true;
			}
		}
		return false;
	}

	private static void stats(Minecraft client, int sources, int flushed) {
		statsNanos += lastTickNanos;
		statsMaxNanos = Math.max(statsMaxNanos, lastTickNanos);
		statsDirty += flushed;
		if (++statsTicks < 100) return;
		LittleChemistry.LOGGER.info("[lightStats] sources={} tick avg={}us max={}us remeshed={} sections/5s fps={}",
				sources, statsNanos / statsTicks / 1000, statsMaxNanos / 1000, statsDirty, client.getFps());
		statsNanos = statsMaxNanos = statsDirty = 0;
		statsTicks = 0;
	}

	/** The light an entity casts: its own (generated entities) or the brightest carried stack's. */
	static DynamicLightSpec lightOf(Entity entity) {
		if (entity instanceof DynamicCarrierEntity carrier) {
			DynamicContentDefinition definition = carrier.definition();
			DynamicLightSpec own = definition == null ? null : definition.fx().light();
			if (own != null && own.shines(DynamicLightSpec.When.SELF)) {
				return own.stateDriven() ? own.at(carrier.syncedState(own.state())) : own;
			}
		}
		if (entity instanceof LivingEntity living) {
			DynamicLightSpec best = brighter(null, stackLight(living.getMainHandItem(), DynamicLightSpec.When.HELD));
			best = brighter(best, stackLight(living.getOffhandItem(), DynamicLightSpec.When.HELD));
			best = brighter(best, stackLight(living.getItemBySlot(EquipmentSlot.HEAD), DynamicLightSpec.When.WORN));
			best = brighter(best, stackLight(living.getItemBySlot(EquipmentSlot.CHEST), DynamicLightSpec.When.WORN));
			best = brighter(best, stackLight(living.getItemBySlot(EquipmentSlot.LEGS), DynamicLightSpec.When.WORN));
			best = brighter(best, stackLight(living.getItemBySlot(EquipmentSlot.FEET), DynamicLightSpec.When.WORN));
			return best;
		}
		if (entity instanceof ItemEntity item) return stackLight(item.getItem(), DynamicLightSpec.When.DROPPED);
		if (entity instanceof ItemFrame frame) return stackLight(frame.getItem(), DynamicLightSpec.When.DROPPED);
		if (entity instanceof ItemSupplier supplier) return stackLight(supplier.getItem(), DynamicLightSpec.When.DROPPED);
		return null;
	}

	private static DynamicLightSpec stackLight(ItemStack stack, DynamicLightSpec.When situation) {
		if (stack.isEmpty() || !stack.has(DynamicContentObjects.CONTENT_ID)) return null;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicLightSpec light = definition == null ? null : definition.fx().light();
		if (light == null || !light.shines(situation)) return null;
		return light.stateDriven() ? light.at(DynamicHeldState.get(stack, light.state())) : light;
	}

	private static DynamicLightSpec brighter(DynamicLightSpec a, DynamicLightSpec b) {
		if (a == null) return b;
		if (b == null) return a;
		return b.level() > a.level() ? b : a;
	}

	/** Block position, level and colour hash packed so an unchanged source compares equal. */
	static long state(double x, double y, double z, int level, int color) {
		long bx = (long) Math.floor(x) & 0x3FFFFF, by = (long) Math.floor(y) & 0xFFF, bz = (long) Math.floor(z) & 0x3FFFFF;
		long hash = (level & 15L) << 4 | (color * 31L >>> 7 & 15L);
		return bx << 42 | by << 30 | bz << 8 | hash;
	}

	private static void markAround(long state) {
		int x = signExtend((int) (state >>> 42) & 0x3FFFFF, 22);
		int y = signExtend((int) (state >>> 30) & 0xFFF, 12);
		int z = signExtend((int) (state >>> 8) & 0x3FFFFF, 22);
		int reach = (int) (state >>> 4 & 15L);
		for (int sx = (x - reach) >> 4; sx <= (x + reach) >> 4; sx++) {
			for (int sy = (y - reach) >> 4; sy <= (y + reach) >> 4; sy++) {
				for (int sz = (z - reach) >> 4; sz <= (z + reach) >> 4; sz++) {
					long key = DynamicLightField.sectionKey(sx, sy, sz);
					if (pendingSet.add(key)) pending.enqueue(key);
				}
			}
		}
	}

	private static int signExtend(int value, int bits) {
		int shift = 32 - bits;
		return value << shift >> shift;
	}

	private static int flushDirty(Minecraft client) {
		int budget = MAX_DIRTY_SECTIONS_PER_TICK;
		int flushed = 0;
		while (budget-- > 0 && !pending.isEmpty()) {
			flushed++;
			long key = pending.dequeueLong();
			pendingSet.remove(key);
			int sx = signExtend((int) (key >>> 42) & 0x3FFFFF, 22);
			int sy = signExtend((int) (key >>> 22) & 0xFFFFF, 20);
			int sz = signExtend((int) key & 0x3FFFFF, 22);
			client.levelExtractor.setSectionDirty(sx, sy, sz);
		}
		return flushed;
	}

	public static void clear() {
		field = DynamicLightField.EMPTY;
		previous = new Int2LongOpenHashMap();
		published = new double[][] {new double[0], new double[0], new double[0]};
		publishedLevels = new int[0];
		publishedColors = new int[0];
		pending.clear();
		pendingSet.clear();
		trackedLevel = null;
	}
}
