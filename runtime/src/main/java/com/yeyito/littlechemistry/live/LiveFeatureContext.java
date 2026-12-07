package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.live.client.ClientLive;
import com.yeyito.littlechemistry.network.LiveMessagePayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/** One enabled live feature: its {@link Live} view plus everything it registered, so disabling undoes it all. */
public final class LiveFeatureContext implements Live, HookOwner {
	private static final int FAILURE_LIMIT = 40;
	private static final long FAILURE_WINDOW_NANOS = 10_000_000_000L;
	private static final int LOGGED_FAILURES = 5;

	private final String name;
	private final boolean validationOnly;
	private final boolean ambient;
	private volatile boolean enabled;
	private final List<Consumer<MinecraftServer>> serverTicks = new CopyOnWriteArrayList<>();
	private final PriorityQueue<Scheduled> scheduled = new PriorityQueue<>();
	private final List<Runnable> disableCallbacks = new CopyOnWriteArrayList<>();
	private final List<String> commands = new CopyOnWriteArrayList<>();
	private final Map<String, BiConsumer<ServerPlayer, CompoundTag>> clientMessages = new ConcurrentHashMap<>();
	private final List<Consumer<ItemStack>> stackCreated = new CopyOnWriteArrayList<>();
	private final List<Tooltip> tooltips = new CopyOnWriteArrayList<>();
	private final Deque<Long> recentFailures = new ArrayDeque<>();
	private int loggedFailures;
	private long tick;
	private long scheduleSequence;
	private CompoundTag data;
	private boolean dataDirty;
	private Object clientPart;
	private int hookCount;

	LiveFeatureContext(String name, boolean validationOnly) {
		this(name, validationOnly, false);
	}

	/**
	 * @param ambient a context handed to content that is not a {@link com.yeyito.littlechemistry.behavior.LiveFeature}
	 *                ({@link Live#of}): it may use the live facilities but not register hooks or handlers, which
	 *                belong in {@code enable}
	 */
	LiveFeatureContext(String name, boolean validationOnly, boolean ambient) {
		this.name = name;
		this.validationOnly = validationOnly;
		this.ambient = ambient;
		this.enabled = true;
	}

	private void requireRegistrable(String what) {
		if (ambient) {
			throw new IllegalStateException(what + " is a registration: implement LiveFeature and call it once in "
					+ "enable(live); Live.of(...) gives callbacks time fields, schedule, data, messages, and helpers");
		}
	}

	boolean ambient() {
		return ambient;
	}

	@Override
	public String name() {
		return name;
	}

	@Override
	public Identifier contentId() {
		return Identifier.fromNamespaceAndPath("little_chemistry", name);
	}

	@Override
	public boolean isClient() {
		return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
	}

	@Override
	public boolean isServer() {
		return server() != null;
	}

	@Override
	public @Nullable MinecraftServer server() {
		return LiveRuntime.server();
	}

	@Override
	public void log(String message) {
		LiveLog.LOGGER.info("[live {}] {}", name, message);
	}

	@Override
	public boolean enabled() {
		return enabled;
	}

	int hookCount() {
		return hookCount;
	}

	// ---- Hooks ----

	@Override
	public Hook hook(String className, String methodName) {
		return hook(className, methodName, null);
	}

	@Override
	public Hook hook(Class<?> owner, String methodName) {
		return hook(owner.getName(), methodName, null);
	}

	@Override
	public Hook hook(String className, String methodName, String descriptor) {
		requireRegistrable("hook(...)");
		if (isClientOnly(className) && !isClient() && !HookManager.classExists(className)) {
			log("skipping client-only hook " + className + "." + methodName + " on a dedicated server");
			return new FeatureHook(List.of());
		}
		List<HookTarget> targets = HookManager.resolve(className, methodName, descriptor);
		return new FeatureHook(targets);
	}

	private static boolean isClientOnly(String className) {
		return className.startsWith("net.minecraft.client.") || className.startsWith("com.mojang.blaze3d.")
				|| className.startsWith("com.yeyito.littlechemistry.client.");
	}

	private final class FeatureHook implements Hook {
		private final List<HookTarget> targets;
		private boolean anyThread;

		FeatureHook(List<HookTarget> targets) {
			this.targets = targets;
		}

		@Override
		public Hook before(HookHandler handler) {
			register(true, handler);
			return this;
		}

		@Override
		public Hook after(HookHandler handler) {
			register(false, handler);
			return this;
		}

		@Override
		public Hook replace(Function<HookCall, Object> body) {
			return before(call -> call.cancel(body.apply(call)));
		}

		@Override
		public Hook anyThread() {
			anyThread = true;
			return this;
		}

		@Override
		public List<HookTarget> targets() {
			return targets;
		}

		private void register(boolean before, HookHandler handler) {
			if (handler == null) throw new IllegalArgumentException("Hook handler is null");
			hookCount += targets.size();
			if (validationOnly) return;
			for (HookTarget target : targets) HookManager.attach(target, before, LiveFeatureContext.this, handler, anyThread);
		}
	}

	// ---- Failures ----

	@Override
	public void reportFailure(HookTarget target, Throwable failure) {
		reportFailure(target == null ? "callback" : target.toString(), failure);
	}

	void reportFailure(String where, Throwable failure) {
		if (!enabled || validationOnly) return;
		FeatureFailures.report(name, "live feature " + where, failure);
		boolean disable;
		synchronized (recentFailures) {
			long now = System.nanoTime();
			recentFailures.addLast(now);
			while (!recentFailures.isEmpty() && now - recentFailures.peekFirst() > FAILURE_WINDOW_NANOS) {
				recentFailures.removeFirst();
			}
			if (loggedFailures < LOGGED_FAILURES) {
				loggedFailures++;
				// Bounded trace: a StackOverflowError otherwise logs a thousand identical frames per failure.
				LiveLog.LOGGER.warn("Live feature {} failed in {}\n{}", name, where, FeatureFailures.stackTrace(failure));
			}
			disable = recentFailures.size() >= FAILURE_LIMIT;
		}
		if (disable) {
			enabled = false;
			String message = "Disabled live feature " + name + " after repeated errors: " + failure;
			LiveLog.LOGGER.error(message);
			LiveRuntime.notifyOperators(message);
			LiveRuntime.requestDisable(name);
		}
	}

	// ---- Server lifecycle ----

	@Override
	public void onServerTick(Consumer<MinecraftServer> handler) {
		requireRegistrable("onServerTick(...)");
		if (handler == null) throw new IllegalArgumentException("Tick handler is null");
		if (!validationOnly) serverTicks.add(handler);
	}

	@Override
	public void schedule(int ticks, Runnable task) {
		if (task == null) throw new IllegalArgumentException("Scheduled task is null");
		if (validationOnly) return;
		synchronized (scheduled) {
			scheduled.add(new Scheduled(tick + Math.max(0, ticks), scheduleSequence++, task));
		}
	}

	@Override
	public void onDisable(Runnable cleanup) {
		if (cleanup != null && !validationOnly) disableCallbacks.add(cleanup);
	}

	@Override
	public void command(LiteralArgumentBuilder<CommandSourceStack> command) {
		requireRegistrable("command(...)");
		if (command == null) throw new IllegalArgumentException("Command is null");
		MinecraftServer server = server();
		if (validationOnly || server == null) return;
		server.getCommands().getDispatcher().register(command);
		commands.add(command.getLiteral());
		server.getPlayerList().getPlayers().forEach(player -> server.getCommands().sendCommands(player));
	}

	void serverTick(MinecraftServer server) {
		if (!enabled) return;
		tick++;
		for (Consumer<MinecraftServer> handler : serverTicks) {
			try {
				handler.accept(server);
			} catch (Throwable failure) {
				reportFailure("server tick", failure);
			}
		}
		List<Runnable> due = new ArrayList<>();
		synchronized (scheduled) {
			while (!scheduled.isEmpty() && scheduled.peek().tick <= tick) due.add(scheduled.poll().task);
		}
		for (Runnable task : due) {
			try {
				task.run();
			} catch (Throwable failure) {
				reportFailure("scheduled task", failure);
			}
		}
		if (dataDirty && tick % 100 == 0) saveData();
	}

	private record Scheduled(long tick, long sequence, Runnable task) implements Comparable<Scheduled> {
		@Override
		public int compareTo(Scheduled other) {
			int byTick = Long.compare(tick, other.tick);
			return byTick != 0 ? byTick : Long.compare(sequence, other.sequence);
		}
	}

	// ---- Own content ----

	@Override
	public boolean is(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return false;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition != null && definition.name().equals(name);
	}

	@Override
	public ItemStack createStack(int count) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(name);
		if (definition == null) return ItemStack.EMPTY;
		ItemStack stack = DynamicContentObjects.createStack(definition);
		stack.setCount(Math.max(1, Math.min(count, stack.getMaxStackSize())));
		return stack;
	}

	@Override
	public boolean isWearing(LivingEntity entity) {
		if (entity == null) return false;
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot.getType() == EquipmentSlot.Type.HAND) continue;
			if (is(entity.getItemBySlot(slot))) return true;
		}
		return false;
	}

	@Override
	public boolean isHolding(LivingEntity entity) {
		return entity != null && (is(entity.getMainHandItem()) || is(entity.getOffhandItem()));
	}

	@Override
	public boolean isPlacedAt(BlockGetter level, BlockPos position) {
		return level != null && position != null && level.getBlockEntity(position) instanceof DynamicBlockEntity block
				&& contentId().equals(block.contentId());
	}

	@Override
	public void onStackCreated(Consumer<ItemStack> handler) {
		requireRegistrable("onStackCreated(...)");
		if (handler == null) throw new IllegalArgumentException("Stack handler is null");
		if (validationOnly) return;
		stackCreated.add(handler);
		LiveContentHooks.register(this);
	}

	@Override
	public void tooltip(Tooltip tooltip) {
		requireRegistrable("tooltip(...)");
		if (tooltip == null) throw new IllegalArgumentException("Tooltip is null");
		if (validationOnly) return;
		tooltips.add(tooltip);
		LiveContentHooks.register(this);
	}

	@Override
	public TimeField timeArea(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.AABB area,
			double rate) {
		if (validationOnly) return LocalTime.inert(rate);
		return LocalTime.area(this, level, area, rate);
	}

	@Override
	public TimeField timeAround(net.minecraft.world.entity.Entity anchor, double radius, double rate) {
		if (validationOnly) return LocalTime.inert(rate);
		return LocalTime.around(this, anchor, radius, rate);
	}

	@Override
	public TimeField timeFor(net.minecraft.world.entity.Entity target, double rate) {
		if (validationOnly) return LocalTime.inert(rate);
		return LocalTime.target(this, target, rate);
	}

	void stackCreated(ItemStack stack) {
		if (!enabled) return;
		for (Consumer<ItemStack> handler : stackCreated) {
			try {
				handler.accept(stack);
			} catch (Throwable failure) {
				reportFailure("stack created", failure);
			}
		}
	}

	void appendTooltip(ItemStack stack, Consumer<net.minecraft.network.chat.Component> lines, boolean advanced) {
		if (!enabled) return;
		for (Tooltip tooltip : tooltips) {
			try {
				tooltip.lines(stack, lines, advanced);
			} catch (Throwable failure) {
				reportFailure("tooltip", failure);
			}
		}
	}

	// ---- Persistent data ----

	@Override
	public synchronized CompoundTag data() {
		if (data != null) return data;
		data = new CompoundTag();
		Path file = dataFile();
		if (file != null && Files.isRegularFile(file)) {
			try {
				data = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			} catch (IOException error) {
				LiveLog.LOGGER.warn("Could not read live data for {}", name, error);
			}
		}
		return data;
	}

	@Override
	public synchronized void markDirty() {
		dataDirty = true;
	}

	synchronized void saveData() {
		if (!dataDirty || data == null || validationOnly) return;
		Path file = dataFile();
		if (file == null) return;
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			NbtIo.writeCompressed(data, temporary);
			Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
					java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			dataDirty = false;
		} catch (IOException error) {
			LiveLog.LOGGER.warn("Could not save live data for {}", name, error);
		}
	}

	private Path dataFile() {
		MinecraftServer server = server();
		return server == null ? null : RuntimeStorage.worldRoot(server).resolve("live-data").resolve(name + ".nbt");
	}

	// ---- Networking ----

	@Override
	public void sendToClient(ServerPlayer player, String channel, CompoundTag message) {
		if (validationOnly || player == null) return;
		ServerPlayNetworking.send(player, new LiveMessagePayload(name, channel, message == null ? new CompoundTag() : message));
	}

	@Override
	public void sendToAllClients(String channel, CompoundTag message) {
		MinecraftServer server = server();
		if (validationOnly || server == null) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) sendToClient(player, channel, message);
	}

	@Override
	public void onClientMessage(String channel, BiConsumer<ServerPlayer, CompoundTag> handler) {
		requireRegistrable("onClientMessage(...)");
		if (handler == null) throw new IllegalArgumentException("Message handler is null");
		if (!validationOnly) clientMessages.put(channel, handler);
	}

	void receiveFromClient(ServerPlayer player, String channel, CompoundTag message) {
		BiConsumer<ServerPlayer, CompoundTag> handler = clientMessages.get(channel);
		if (handler == null || !enabled) return;
		try {
			handler.accept(player, message);
		} catch (Throwable failure) {
			reportFailure("client message " + channel, failure);
		}
	}

	// ---- Client ----

	@Override
	public ClientLive client() {
		requireRegistrable("client()");
		if (!isClient()) throw new IllegalStateException("Live.client() is unavailable on a dedicated server; check isClient()");
		if (clientPart == null) clientPart = LiveRuntime.clientBridge().create(this, validationOnly);
		return (ClientLive) clientPart;
	}

	Object clientPart() {
		return clientPart;
	}

	// ---- Disable ----

	void disable() {
		enabled = false;
		HookManager.detach(this);
		LiveContentHooks.unregister(this);
		stackCreated.clear();
		tooltips.clear();
		LocalTime.closeAll(this);
		for (Runnable cleanup : disableCallbacks) {
			try {
				cleanup.run();
			} catch (Throwable failure) {
				LiveLog.LOGGER.warn("Live feature {} cleanup failed", name, failure);
			}
		}
		MinecraftServer server = server();
		if (server != null && !commands.isEmpty()) {
			CommandNode<CommandSourceStack> root = server.getCommands().getDispatcher().getRoot();
			for (String literal : commands) removeChild(root, literal);
			server.getPlayerList().getPlayers().forEach(player -> server.getCommands().sendCommands(player));
		}
		saveData();
		serverTicks.clear();
		synchronized (scheduled) {
			scheduled.clear();
		}
		clientMessages.clear();
		commands.clear();
	}

	@SuppressWarnings("unchecked")
	private static void removeChild(CommandNode<?> root, String literal) {
		for (String fieldName : new String[] {"children", "literals", "arguments"}) {
			try {
				Field field = CommandNode.class.getDeclaredField(fieldName);
				field.setAccessible(true);
				((Map<String, ?>) field.get(root)).remove(literal);
			} catch (ReflectiveOperationException | RuntimeException ignored) {
				// Brigadier internals differ; the stale command then remains until restart, which is harmless.
			}
		}
	}

	static void notifyAll(Collection<ServerPlayer> players, String message) {
		Component text = Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + message).withStyle(ChatFormatting.RED);
		players.forEach(player -> player.sendSystemMessage(text));
	}
}
