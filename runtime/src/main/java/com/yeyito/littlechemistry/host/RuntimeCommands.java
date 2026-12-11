package com.yeyito.littlechemistry.host;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntitySpawner;
import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * Where the runtime's commands live: every host's command roots ({@link HostSpec#commandRoots}) get the engine's admin
 * subtrees ({@code give}, {@code spawn}, {@code live}, {@code dimension}, {@code weather}, ...); with no root declared by
 * any host they go under {@code /littlechemistry}. A host with {@link HostSpec#generateCommand} also gets
 * {@code generate <kind> "<name>" [brief]}, which makes content for that host.
 */
public final class RuntimeCommands {
	/** The root every engine command uses when no host declares one. */
	public static final String DEFAULT_ROOT = "littlechemistry";
	private static final PermissionNode<Boolean> CREATE_PERMISSION = PermissionNode.of(Engine.id("command.create"));
	private static final PermissionNode<Boolean> SETTINGS_PERMISSION = PermissionNode.of(Engine.id("command.settings"));
	private static final Predicate<CommandSourceStack> CREATE_PREDICATE =
			PermissionPredicates.require(CREATE_PERMISSION, PermissionLevel.ADMINS);
	private static final Predicate<CommandSourceStack> SETTINGS_PREDICATE =
			PermissionPredicates.require(SETTINGS_PERMISSION, PermissionLevel.ADMINS);

	private RuntimeCommands() {
	}

	/** Every command root engine commands attach to. */
	public static Set<String> roots() {
		Set<String> roots = new LinkedHashSet<>();
		for (RuntimeHost host : LcRuntime.hosts()) roots.addAll(host.spec().commandRoots());
		if (roots.isEmpty()) roots.add(DEFAULT_ROOT);
		return roots;
	}

	/** Registers {@code tree.apply(root)} once per command root: how every engine command class attaches. */
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
			Function<String, LiteralArgumentBuilder<CommandSourceStack>> tree) {
		for (String root : roots()) dispatcher.register(tree.apply(root));
	}

	/** The runtime's own subtrees plus each host's {@code generate}. Called once by the runtime bootstrap. */
	public static void initialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> {
			register(dispatcher, root -> literal(root)
					.then(literal("give")
							.requires(CREATE_PREDICATE)
							.then(argument("targets", net.minecraft.commands.arguments.EntityArgument.players())
									.then(argument("name", StringArgumentType.word())
											.executes(context -> give(context, 1))
											.then(argument("count", IntegerArgumentType.integer(1, 64))
													.executes(context -> give(context,
															IntegerArgumentType.getInteger(context, "count")))))))
					.then(literal("spawn")
							.requires(CREATE_PREDICATE)
							.then(argument("name", StringArgumentType.word())
									.executes(RuntimeCommands::spawnEntity)))
					.then(literal("models")
							.requires(SETTINGS_PREDICATE)
							.then(literal("check").executes(context -> repairModels(context, false)))
							.then(literal("repair").executes(context -> repairModels(context, true))))
					.then(literal("live")
							.requires(SETTINGS_PREDICATE)
							.executes(RuntimeCommands::showLiveFeatures)
							.then(literal("check").executes(RuntimeCommands::checkBehaviors))
							.then(literal("restore").then(argument("name", StringArgumentType.word())
									.executes(RuntimeCommands::restoreBehaviors)))));
			for (RuntimeHost host : LcRuntime.hosts()) {
				if (!host.spec().generateCommand()) continue;
				for (String root : host.spec().commandRoots()) dispatcher.register(literal(root).then(generate(host)));
			}
		});
	}

	/** {@code generate item|block|entity|<slot> armor "<name>" [brief]} for one host. */
	private static LiteralArgumentBuilder<CommandSourceStack> generate(RuntimeHost host) {
		LiteralArgumentBuilder<CommandSourceStack> generate = literal("generate");
		generate.requires(CREATE_PREDICATE);
		for (DynamicContentType type : List.of(DynamicContentType.ITEM, DynamicContentType.BLOCK, DynamicContentType.ENTITY)) {
			generate.then(literal(type.serializedName()).then(named(host, type, null)));
		}
		LiteralArgumentBuilder<CommandSourceStack> armor = literal("armor");
		for (DynamicArmorSlot slot : DynamicArmorSlot.values()) {
			armor.then(literal(slot.serializedName()).then(named(host, DynamicContentType.ARMOR, slot)));
		}
		return generate.then(armor);
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> named(RuntimeHost host,
			DynamicContentType type, DynamicArmorSlot slot) {
		return argument("name", StringArgumentType.string())
				.executes(context -> generate(context, host, type, slot, ""))
				.then(argument("brief", StringArgumentType.greedyString())
						.executes(context -> generate(context, host, type, slot,
								StringArgumentType.getString(context, "brief"))));
	}

	private static int generate(CommandContext<CommandSourceStack> context, RuntimeHost host, DynamicContentType type,
			DynamicArmorSlot slot, String brief) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		// A refusal already reached feedback; onFailed then only reports jobs that started and failed later.
		java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean();
		boolean started = RuntimeGeneration.create(host, type, StringArgumentType.getString(context, "name"))
				.armorSlot(slot)
				.brief(brief)
				.requester(player == null ? null : player.getUUID())
				.feedback(message -> source.sendSuccess(() -> message, true))
				.onCommitted(player != null ? null : definition -> source.sendSuccess(() -> host.message(
						"Created " + definition.hostId() + ".", ChatFormatting.GREEN), true))
				.onFailed(player != null ? null : reason -> {
					if (running.get()) source.sendFailure(host.message(reason, ChatFormatting.RED));
				})
				.start(source.getServer());
		running.set(started);
		return started ? 1 : 0;
	}

	private static Component error(String message) {
		return LcRuntime.message(message, ChatFormatting.RED);
	}

	private static int give(CommandContext<CommandSourceStack> context, int count)
			throws CommandSyntaxException {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			context.getSource().sendFailure(error("Dynamic content is not available yet."));
			return 0;
		}
		String name = DynamicContentManager.normalizeIdentifier(StringArgumentType.getString(context, "name"));
		var definition = manager.findDefinition(Engine.id(name));
		if (definition == null) {
			context.getSource().sendFailure(error("No generated content named '" + name + "' exists."));
			return 0;
		}
		int given = 0;
		for (ServerPlayer target : net.minecraft.commands.arguments.EntityArgument.getPlayers(context, "targets")) {
			var stack = com.yeyito.littlechemistry.content.DynamicContentObjects.createStack(definition);
			stack.setCount(Math.min(count, stack.getMaxStackSize()));
			if (!target.getInventory().add(stack)) target.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
			given++;
		}
		int players = given;
		context.getSource().sendSuccess(() -> Component.literal("Gave " + definition.displayName() + " to " + players
				+ " player(s)").withStyle(ChatFormatting.GREEN), false);
		return given;
	}

	public static int spawnEntity(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			context.getSource().sendFailure(error("Dynamic content is not available yet."));
			return 0;
		}
		String name = DynamicContentManager.normalizeIdentifier(StringArgumentType.getString(context, "name"));
		var definition = manager.findDefinition(Engine.id(name));
		if (definition == null || definition.type() != DynamicContentType.ENTITY) {
			context.getSource().sendFailure(error("No generated entity named '" + name + "' exists."));
			return 0;
		}
		var position = Vec3.atBottomCenterOf(
				player.blockPosition().relative(player.getDirection()));
		var spawned = DynamicEntitySpawner.spawn(
				player.level(), definition, position, player.getYRot(), player, EntitySpawnReason.COMMAND);
		if (spawned == null) {
			context.getSource().sendFailure(error("The entity cannot be spawned at that position."));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.literal("Spawned ")
				.append(spawned.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
		return 1;
	}

	/**
	 * {@code models check|repair}: lists (or fixes in place, live) the catalog block models with flickering coplanar faces
	 * or stretched uvs; see {@link com.yeyito.littlechemistry.content.DynamicBlockModelRepair}.
	 */
	private static int repairModels(CommandContext<CommandSourceStack> context, boolean apply) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) return 0;
		CommandSourceStack source = context.getSource();
		java.util.Map<String, com.yeyito.littlechemistry.content.DynamicBlockModelRepair.Report> reports;
		try {
			reports = manager.repairBlockModels(apply);
		} catch (java.io.IOException | RuntimeException failure) {
			source.sendFailure(Component.literal("Model repair failed: " + failure.getMessage()));
			return 0;
		}
		int pairs = reports.values().stream().mapToInt(report -> report.zFightPairs()).sum();
		int faces = reports.values().stream().mapToInt(report -> report.stretchedFaces()).sum();
		Engine.LOGGER.info("Model {}: {} definitions, {} flickering faces, {} stretched faces", apply ? "repair" : "check",
				reports.size(), pairs, faces);
		reports.forEach((name, report) -> Engine.LOGGER.info("  {}: {}", name, String.join("; ", report.notes())));
		source.sendSuccess(() -> Component.literal((apply ? "Repaired " : "Would repair ") + reports.size()
				+ " block models: " + pairs + " flickering faces, " + faces + " stretched faces")
				.withStyle(reports.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.YELLOW), true);
		reports.keySet().stream().limit(12).forEach(name -> source.sendSuccess(
				() -> Component.literal("  " + name).withStyle(ChatFormatting.GRAY), false));
		return reports.size();
	}

	/** Recompiles every generated behavior with this runtime, off the server thread, and reports failures. */
	private static int checkBehaviors(CommandContext<CommandSourceStack> context) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) return 0;
		List<DynamicContentDefinition> definitions = manager.definitions().stream()
				.filter(definition -> definition.behaviorSource() != null && !definition.behaviorSource().isBlank())
				.toList();
		CommandSourceStack source = context.getSource();
		MinecraftServer server = source.getServer();
		Thread.ofVirtual().name("Runtime behavior check").start(() -> {
			List<String> failures = new ArrayList<>();
			for (DynamicContentDefinition definition : definitions) {
				try {
					com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler.compile(definition.behaviorSource());
				} catch (RuntimeException | LinkageError error) {
					String message = error.getMessage() == null ? error.toString() : error.getMessage();
					String[] lines = message.strip().split("\n");
					failures.add(definition.name() + ": " + (lines.length > 1 ? lines[1] : lines[0]).strip());
					Engine.LOGGER.warn("Behavior check: {} does not compile: {}", definition.name(), message);
				}
			}
			Engine.LOGGER.info("Behavior check: {} compiled, {} failed", definitions.size(), failures.size());
			server.execute(() -> {
				source.sendSuccess(() -> Component.literal("Compiled " + definitions.size() + " behaviors; "
						+ failures.size() + " failed").withStyle(failures.isEmpty() ? ChatFormatting.GREEN
						: ChatFormatting.RED), false);
				failures.stream().limit(10).forEach(line -> source.sendSuccess(
						() -> Component.literal("  " + line).withStyle(ChatFormatting.GRAY), false));
			});
		});
		return definitions.size();
	}

	/**
	 * Republishes behavior from {@code <world>/little-chemistry/restore/<name>.java} (or every file there for
	 * {@code all}) through the repair publish path: compiled, validated, and applied live on the server and every
	 * client. Used to put back features that a bad repair removed. Results go to the caller and the server log.
	 */
	private static int restoreBehaviors(CommandContext<CommandSourceStack> context) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			context.getSource().sendFailure(error("Dynamic content is not loaded"));
			return 0;
		}
		String requested = StringArgumentType.getString(context, "name");
		java.nio.file.Path directory = manager.generationWorkspaceRoot().toAbsolutePath().normalize()
				.getParent().resolve("restore");
		List<java.nio.file.Path> files = new ArrayList<>();
		try {
			if (requested.equals("all")) {
				try (var listing = java.nio.file.Files.list(directory)) {
					listing.filter(path -> path.getFileName().toString().endsWith(".java")).sorted().forEach(files::add);
				}
			} else {
				files.add(directory.resolve(requested + ".java"));
			}
		} catch (IOException failure) {
			context.getSource().sendFailure(error("Cannot read " + directory + ": " + failure.getMessage()));
			return 0;
		}
		CommandSourceStack source = context.getSource();
		MinecraftServer server = source.getServer();
		Thread.ofVirtual().name("Runtime behavior restore").start(() -> {
			for (java.nio.file.Path file : files) {
				String name = file.getFileName().toString().replaceFirst("\\.java$", "");
				String line;
				boolean ok = false;
				try {
					String before = manager.findDefinition(Engine.id(name)) == null ? null
							: manager.findDefinition(Engine.id(name)).behaviorSource();
					DynamicContentDefinition restored = com.yeyito.littlechemistry.ai.generation.LiveRepairService
							.republish(server, name, java.nio.file.Files.readString(file));
					ok = true;
					line = restored.behaviorSource().equals(before) ? name + ": already this source"
							: name + ": restored (" + restored.behaviorSource().length() + " chars, live now)";
				} catch (Exception | LinkageError failure) {
					Throwable cause = failure instanceof java.util.concurrent.ExecutionException && failure.getCause() != null
							? failure.getCause() : failure;
					String message = cause.getMessage() == null ? cause.toString() : cause.getMessage();
					line = name + ": NOT restored: " + message.strip().replace('\n', ' ');
				}
				Engine.LOGGER.info("Behavior restore: {}", line);
				String text = line;
				boolean success = ok;
				server.execute(() -> source.sendSuccess(() -> Component.literal(text.length() > 400
						? text.substring(0, 399) + "…" : text)
						.withStyle(success ? ChatFormatting.GREEN : ChatFormatting.RED), true));
			}
		});
		return files.size();
	}

	private static int showLiveFeatures(CommandContext<CommandSourceStack> context) {
		java.util.Map<String, String> status = com.yeyito.littlechemistry.live.LiveRuntime.status();
		boolean attached = com.yeyito.littlechemistry.live.LiveInstrumentation.available();
		context.getSource().sendSuccess(() -> Component.literal("Live hooks " + (attached ? "attached" : "UNAVAILABLE")
				+ "; " + status.size() + " live feature(s)").withStyle(attached ? ChatFormatting.GREEN : ChatFormatting.RED),
				false);
		status.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry ->
				context.getSource().sendSuccess(() -> Component.literal("  " + entry.getKey() + ": " + entry.getValue())
						.withStyle(entry.getValue().equals("failed") ? ChatFormatting.RED : ChatFormatting.GRAY), false));
		return status.size();
	}
}
