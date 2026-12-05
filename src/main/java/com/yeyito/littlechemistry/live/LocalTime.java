package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.network.LocalTimePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local time ({@link TimeField}): areas and targets whose entities, block entities, random and scheduled ticks run
 * faster, slower or not at all. The tick paths ask this class through small mixins; with no field in a world it costs
 * one array-length check per tick call.
 *
 * <p>The server owns the fields and sends them to every client after any change, so the client's own entity and
 * block-entity ticking (animation, interpolation) follows the server. The client never changes its own player.</p>
 */
public final class LocalTime {
	public static final int MAX_FIELDS = 256;

	static final int AREA = 0;
	static final int AROUND = 1;
	static final int TARGET = 2;

	private static final int ALL = (1 << TimeField.Affects.values().length) - 1;
	private static final AtomicInteger NEXT_ID = new AtomicInteger(1);

	/** Server-side fields (also the integrated server's). */
	private static volatile Field[] server = new Field[0];
	/** Fields the server last sent to this client. */
	private static volatile Field[] client = new Field[0];
	private static volatile boolean dirty;
	/** Server thread: set while a scaled random tick runs its extra ticks, so they are not scaled again. */
	private static boolean nested;

	private LocalTime() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(LocalTimePayload.TYPE, LocalTimePayload.CODEC,
				LocalTimePayload.MAX_BYTES);
		ServerTickEvents.END_SERVER_TICK.register(LocalTime::endServerTick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, minecraft) ->
				ServerPlayNetworking.send(handler.player, snapshot()));
		ServerLifecycleEvents.SERVER_STOPPED.register(minecraft -> {
			server = new Field[0];
			dirty = false;
		});
	}

	// ---- Creating fields (server thread) ----

	static TimeField area(Object owner, ServerLevel level, AABB area, double rate) {
		if (level == null || area == null) throw new IllegalArgumentException("timeArea needs a level and an area");
		Field field = new Field(owner, level.dimension(), AREA, rate);
		field.box = area;
		return add(field);
	}

	static TimeField around(Object owner, Entity anchor, double radius, double rate) {
		if (anchor == null || !(anchor.level() instanceof ServerLevel level)) {
			throw new IllegalArgumentException("timeAround needs a server-side entity");
		}
		Field field = new Field(owner, level.dimension(), AROUND, rate);
		field.anchor = anchor;
		field.anchorId = anchor.getId();
		field.radius = checkRadius(radius);
		field.exempt = Set.of(anchor.getUUID());
		return add(field);
	}

	static TimeField target(Object owner, Entity target, double rate) {
		if (target == null || !(target.level() instanceof ServerLevel level)) {
			throw new IllegalArgumentException("timeFor needs a server-side entity");
		}
		Field field = new Field(owner, level.dimension(), TARGET, rate);
		field.anchor = target;
		field.anchorId = target.getId();
		field.target = target.getUUID();
		field.players = true;
		return add(field);
	}

	static synchronized TimeField add(Field field) {
		Field[] current = server;
		if (current.length >= MAX_FIELDS) {
			throw new IllegalStateException("At most " + MAX_FIELDS + " time fields may exist at once; close() old ones");
		}
		Field[] next = Arrays.copyOf(current, current.length + 1);
		next[current.length] = field;
		server = next;
		dirty = true;
		return field;
	}

	private static synchronized void remove(Field field) {
		Field[] current = server;
		List<Field> next = new ArrayList<>(current.length);
		for (Field each : current) {
			if (each != field) next.add(each);
		}
		if (next.size() != current.length) {
			server = next.toArray(Field[]::new);
			dirty = true;
		}
	}

	/** Ends every field a feature made (on disable). */
	static synchronized void closeAll(Object owner) {
		for (Field field : server) {
			if (field.owner == owner) field.close();
		}
	}

	private static double checkRadius(double radius) {
		if (!Double.isFinite(radius) || radius <= 0 || radius > 512) {
			throw new IllegalArgumentException("Time field radius must be above 0 and at most 512 blocks, got " + radius);
		}
		return radius;
	}

	static float clampRate(double rate) {
		if (Double.isNaN(rate)) throw new IllegalArgumentException("Time rate is NaN");
		return (float) Math.max(0.0, Math.min(TimeField.MAX_RATE, rate));
	}

	// ---- Asked by the tick mixins ----

	/** How many times this entity ticks this game tick: usually 1, 0 when frozen or skipped, more when sped up. */
	public static int entityTicks(Level level, Entity entity) {
		Field[] fields = level.isClientSide() ? client : server;
		if (fields.length == 0) return 1;
		if (level.isClientSide() && entity.isLocalInstanceAuthoritative()) return 1;
		double rate = rate(fields, level, entity.getX(), entity.getY(), entity.getZ(), entity,
				TimeField.Affects.ENTITIES);
		return rate == 1.0 ? 1 : ticks(rate, level.getGameTime());
	}

	public static int blockEntityTicks(@Nullable Level level, BlockPos position) {
		if (level == null) return 1;
		Field[] fields = level.isClientSide() ? client : server;
		if (fields.length == 0) return 1;
		double rate = rate(fields, level, position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5, null,
				TimeField.Affects.BLOCK_ENTITIES);
		return rate == 1.0 ? 1 : ticks(rate, level.getGameTime());
	}

	/** Random ticks: the rate is a chance per extra tick (2.5 = two ticks plus a third half the time). */
	public static int randomTicks(ServerLevel level, BlockPos position, RandomSource random) {
		Field[] fields = server;
		if (fields.length == 0 || nested) return 1;
		double rate = rate(fields, level, position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5, null,
				TimeField.Affects.RANDOM_TICKS);
		if (rate == 1.0) return 1;
		int whole = (int) rate;
		return whole + (random.nextDouble() < rate - whole ? 1 : 0);
	}

	/** Whether a scheduled tick here waits (a field with rate 0 that affects scheduled ticks). */
	public static boolean scheduledTickPaused(ServerLevel level, BlockPos position) {
		Field[] fields = server;
		if (fields.length == 0) return false;
		return rate(fields, level, position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5, null,
				TimeField.Affects.SCHEDULED_TICKS) == 0.0;
	}

	/** Runs extra random ticks without scaling them again. */
	public static void unscaled(Runnable tick) {
		boolean was = nested;
		nested = true;
		try {
			tick.run();
		} finally {
			nested = was;
		}
	}

	/** Client: a skipped entity holds still on screen instead of swinging between its last two positions. */
	public static void holdStill(Entity entity) {
		entity.setOldPosAndRot();
		if (entity instanceof LivingEntity living) {
			living.yBodyRotO = living.yBodyRot;
			living.yHeadRotO = living.yHeadRot;
		}
	}

	/** Ticks to run at {@code rate} on game tick {@code time}: spread evenly, so 0.5 ticks every other game tick. */
	static int ticks(double rate, long time) {
		if (rate <= 0.0) return 0;
		return (int) (Math.floor((time + 1) * rate) - Math.floor(time * rate));
	}

	static double rate(Field[] fields, Level level, double x, double y, double z, @Nullable Entity entity,
			TimeField.Affects affects) {
		return rate(fields, level.dimension(), level, x, y, z, entity, affects);
	}

	static double rate(Field[] fields, ResourceKey<Level> dimension, @Nullable Level level, double x, double y,
			double z, @Nullable Entity entity, TimeField.Affects affects) {
		double rate = 1.0;
		for (Field field : fields) {
			if (!field.dimension.equals(dimension)) continue;
			if (!field.matches(level, x, y, z, entity, affects)) continue;
			rate *= field.rate;
			if (rate == 0.0) return 0.0;
		}
		return Math.min(TimeField.MAX_RATE, rate);
	}

	// ---- Upkeep and sync ----

	private static void endServerTick(MinecraftServer minecraft) {
		Field[] fields = server;
		for (Field field : fields) {
			Entity anchor = field.anchor;
			if (anchor != null && anchor.isRemoved()) field.close();
		}
		if (!dirty) return;
		dirty = false;
		LocalTimePayload payload = snapshot();
		for (var player : minecraft.getPlayerList().getPlayers()) ServerPlayNetworking.send(player, payload);
	}

	static LocalTimePayload snapshot() {
		Field[] fields = server;
		List<LocalTimePayload.Entry> entries = new ArrayList<>(fields.length);
		for (Field field : fields) {
			AABB box = field.box == null ? new AABB(0, 0, 0, 0, 0, 0) : field.box;
			entries.add(new LocalTimePayload.Entry(field.id, field.dimension.identifier(), field.mode, box.minX,
					box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, field.radius, field.anchorId, field.target,
					field.rate, field.affects, field.players, List.copyOf(field.exempt)));
		}
		return new LocalTimePayload(entries);
	}

	/** Client: replaces this client's fields with the server's. */
	public static void accept(LocalTimePayload payload) {
		List<Field> fields = new ArrayList<>(payload.entries().size());
		for (LocalTimePayload.Entry entry : payload.entries()) {
			Field field = new Field(null, ResourceKey.create(Registries.DIMENSION, entry.dimension()), entry.mode(),
					entry.rate());
			field.box = new AABB(entry.minX(), entry.minY(), entry.minZ(), entry.maxX(), entry.maxY(), entry.maxZ());
			field.radius = entry.radius();
			field.anchorId = entry.anchor();
			field.target = entry.target();
			field.affects = entry.affects();
			field.players = entry.players();
			field.exempt = Set.copyOf(entry.exempt());
			fields.add(field);
		}
		client = fields.toArray(Field[]::new);
	}

	public static void clearClient() {
		client = new Field[0];
	}

	static int serverFieldCount() {
		return server.length;
	}

	static Field[] serverFields() {
		return server;
	}

	static final class Field implements TimeField {
		final int id = NEXT_ID.getAndIncrement();
		final @Nullable Object owner;
		final ResourceKey<Level> dimension;
		final int mode;
		volatile float rate;
		volatile int affects = ALL;
		volatile boolean players;
		volatile Set<UUID> exempt = Set.of();
		volatile @Nullable AABB box;
		volatile double radius;
		volatile int anchorId = -1;
		volatile @Nullable UUID target;
		/** Server side: the anchor or target entity. */
		volatile @Nullable Entity anchor;
		private volatile boolean closed;

		Field(@Nullable Object owner, ResourceKey<Level> dimension, int mode, double rate) {
			this.owner = owner;
			this.dimension = dimension;
			this.mode = mode;
			this.rate = clampRate(rate);
		}

		boolean matches(@Nullable Level level, double x, double y, double z, @Nullable Entity entity,
				TimeField.Affects kind) {
			if ((affects & (1 << kind.ordinal())) == 0) return false;
			if (entity != null) {
				if (entity instanceof Player && !players) return false;
				if (!exempt.isEmpty() && exempt.contains(entity.getUUID())) return false;
			}
			return switch (mode) {
				case AREA -> {
					AABB area = box;
					yield area != null && area.contains(x, y, z);
				}
				case AROUND -> {
					Entity center = anchor != null ? anchor : level == null ? null : level.getEntity(anchorId);
					if (center == null) yield false;
					double dx = x - center.getX();
					double dy = y - center.getY();
					double dz = z - center.getZ();
					yield dx * dx + dy * dy + dz * dz <= radius * radius;
				}
				case TARGET -> entity != null && (entity == anchor || entity.getUUID().equals(target));
				default -> false;
			};
		}

		@Override
		public double rate() {
			return rate;
		}

		@Override
		public TimeField rate(double rate) {
			float next = clampRate(rate);
			if (next != this.rate) {
				this.rate = next;
				changed();
			}
			return this;
		}

		@Override
		public TimeField only(Affects... affects) {
			if (affects == null || affects.length == 0) throw new IllegalArgumentException("only() needs at least one kind");
			int mask = 0;
			for (Affects each : affects) mask |= 1 << each.ordinal();
			this.affects = mask;
			changed();
			return this;
		}

		@Override
		public TimeField includePlayers(boolean include) {
			players = include;
			changed();
			return this;
		}

		@Override
		public TimeField exempt(Entity entity) {
			if (entity == null) throw new IllegalArgumentException("exempt() entity is null");
			if (exempt.contains(entity.getUUID())) return this;
			java.util.HashSet<UUID> next = new java.util.HashSet<>(exempt);
			next.add(entity.getUUID());
			exempt = Set.copyOf(next);
			changed();
			return this;
		}

		@Override
		public TimeField area(AABB area) {
			if (mode != AREA) throw new IllegalStateException("area() is for timeArea fields; use radius() for timeAround");
			if (area == null) throw new IllegalArgumentException("area is null");
			if (!area.equals(box)) {
				box = area;
				changed();
			}
			return this;
		}

		@Override
		public TimeField radius(double radius) {
			if (mode != AROUND) throw new IllegalStateException("radius() is for timeAround fields");
			double next = checkRadius(radius);
			if (next != this.radius) {
				this.radius = next;
				changed();
			}
			return this;
		}

		@Override
		public void close() {
			if (closed) return;
			closed = true;
			anchor = null;
			remove(this);
		}

		@Override
		public boolean isClosed() {
			return closed;
		}

		private void changed() {
			if (!closed) dirty = true;
		}
	}

	/** An inert field for validation runs. */
	static TimeField inert(double rate) {
		Field field = new Field(null, ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")),
				AREA, rate);
		field.closed = true;
		return field;
	}
}
