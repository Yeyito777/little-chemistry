package com.yeyito.littlechemistry.live;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Everything a {@link com.yeyito.littlechemistry.behavior.LiveFeature} may change in the running game. Every
 * registration belongs to this feature and is undone automatically when the feature is disabled.
 *
 * <p>Single-player runs the client and the integrated server in one process, so {@code enable} runs once with both
 * {@link #isClient()} and {@link #isServer()} true; hooks are process-wide and fire on both the client and the server
 * thread for shared classes such as {@code Entity} (check {@code level().isClientSide()}). A dedicated server has no
 * client classes; a remote multiplayer client has no server.</p>
 */
public interface Live {
	/**
	 * The {@code Live} of generated content {@code name}, from any of its callbacks on the server (a block's
	 * {@code blockTick} or {@code usePlacedBlock}, an entity's or effect's tick, an item's use), whether or not its
	 * behavior is a {@link com.yeyito.littlechemistry.behavior.LiveFeature}: time fields, {@code schedule}, {@code data},
	 * {@code onDisable}, {@code log}, and the content helpers. Registrations (hooks, server ticks, commands,
	 * message handlers, stack and tooltip handlers, {@code client()}) still belong in {@code LiveFeature.enable}.
	 * Everything it made ends when the content is replaced or deleted. Throws on a process without a server.
	 */
	static Live of(String name) {
		return LiveRuntime.forContent(name);
	}

	/** {@link #of(String)} for the definition a callback receives. */
	static Live of(com.yeyito.littlechemistry.content.DynamicContentDefinition definition) {
		if (definition == null) throw new IllegalArgumentException("Live.of needs a definition");
		return LiveRuntime.forContent(definition.name());
	}

	/** Generated content name, for example {@code "spring_boots"}. */
	String name();

	/** Namespaced id of the generated content, {@code little_chemistry:<name>}. */
	Identifier contentId();

	/** True when this process renders the game (single-player or a multiplayer client). */
	boolean isClient();

	/** True when this process runs a server (single-player, LAN host, or dedicated server). */
	boolean isServer();

	/** The running server, or null on a remote multiplayer client. */
	@Nullable MinecraftServer server();

	/** Logs to the game log, prefixed with the feature name. */
	void log(String message);

	// ---- Hooks: change any Minecraft (or mod) method live ----

	/** Hooks every overload of {@code methodName} declared by the class (binary name, e.g. net.minecraft.world.entity.LivingEntity). */
	Hook hook(String className, String methodName);

	/** Hooks one overload, chosen by JVM descriptor such as {@code "(Lnet/minecraft/world/item/ItemStack;)Z"}. */
	Hook hook(String className, String methodName, String descriptor);

	/** Same as {@link #hook(String, String)} with a class literal. */
	Hook hook(Class<?> owner, String methodName);

	// ---- Server-side lifecycle ----

	/** Runs at the end of every server tick (20 per second) while enabled. */
	void onServerTick(Consumer<MinecraftServer> handler);

	/** Runs {@code task} on the server thread after {@code ticks} server ticks (0 = next tick). */
	void schedule(int ticks, Runnable task);

	/** Runs when the feature is disabled (content deleted, world closed, or replaced by a new version). */
	void onDisable(Runnable cleanup);

	/** Registers a server command; it is removed again when the feature is disabled. */
	void command(LiteralArgumentBuilder<CommandSourceStack> command);

	// ---- This feature's own content ----

	/** True when the stack is this generated content. */
	boolean is(ItemStack stack);

	/** A new stack of this generated content. */
	ItemStack createStack(int count);

	/** True when the entity has this content in any armor or body slot. */
	boolean isWearing(LivingEntity entity);

	/** True when the entity holds this content in either hand. */
	boolean isHolding(LivingEntity entity);

	/** True when the block at the position is a placed block of this generated content. */
	boolean isPlacedAt(BlockGetter level, BlockPos position);

	/**
	 * Runs every time a stack of this content is created (crafted, smelted, given, creative tab, recipe viewer, block
	 * drop), on the server and on every client, on whatever thread creates it. Set data components on the stack here
	 * (drink, use remainder, enchantments, custom data); do not touch the world.
	 */
	void onStackCreated(Consumer<ItemStack> handler);

	/**
	 * Adds lines to this content's tooltip, computed each time it is shown, so they can follow the stack's components
	 * or state ("Water: 2 / 3 buckets"). Runs where tooltips are drawn (clients and single-player).
	 */
	void tooltip(Tooltip tooltip);

	@FunctionalInterface
	interface Tooltip {
		/** {@code advanced} is true when the player turned on advanced tooltips (F3+H). */
		void lines(ItemStack stack, Consumer<net.minecraft.network.chat.Component> lines, boolean advanced);
	}

	// ---- Local time (server) ----

	/**
	 * Time in this box runs at {@code rate}: 0 freezes, 0.5 is half speed, 3 is triple speed (at most
	 * {@link TimeField#MAX_RATE}). Covers entities, block entities, random ticks and (paused only) scheduled ticks;
	 * players are left alone unless {@link TimeField#includePlayers}. Use this instead of hooking the game's tick
	 * methods. A single block: {@code timeArea(level, new AABB(pos), rate)}.
	 */
	TimeField timeArea(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.AABB area, double rate);

	/** A sphere that moves with {@code anchor} (the anchor itself keeps normal time). Ends when the anchor goes. */
	TimeField timeAround(net.minecraft.world.entity.Entity anchor, double radius, double rate);

	/** One entity (and its passengers) at {@code rate}, wherever it goes. Ends when it dies or unloads. */
	TimeField timeFor(net.minecraft.world.entity.Entity target, double rate);

	// ---- Persistent world data (server) ----

	/** This feature's persistent tag, saved with the world. Call {@link #markDirty()} after changing it. */
	CompoundTag data();

	void markDirty();

	// ---- Networking between this feature's server and client halves ----

	void sendToClient(ServerPlayer player, String channel, CompoundTag message);

	void sendToAllClients(String channel, CompoundTag message);

	/** Server-side receiver for {@code client().sendToServer(channel, …)} messages. */
	void onClientMessage(String channel, BiConsumer<ServerPlayer, CompoundTag> handler);

	/** Client-only facilities: ticks, keys, HUD drawing, and server messages. Throws on a dedicated server. */
	com.yeyito.littlechemistry.live.client.ClientLive client();
}
