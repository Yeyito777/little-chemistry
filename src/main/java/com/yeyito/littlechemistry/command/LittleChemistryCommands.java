package com.yeyito.littlechemistry.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.LittleChemistrySettings;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;
import com.yeyito.littlechemistry.ai.generation.ContentGenerationService;
import com.yeyito.littlechemistry.ai.generation.GenerationModel;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import java.util.ArrayList;
import java.util.List;
import com.yeyito.littlechemistry.content.DynamicEntitySpawner;
import com.yeyito.littlechemistry.crafting.CraftingGenerationTestHarness;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class LittleChemistryCommands {
	private static final int MAX_QUESTION_LENGTH = 8_000;
	private static final int MAX_RESPONSE_LENGTH = 16_000;
	private static final int CHAT_CHUNK_LENGTH = 900;
	private static final PermissionNode<Boolean> AUTH_PERMISSION = PermissionNode.of(
			LittleChemistry.id("command.auth")
	);
	private static final PermissionNode<Boolean> CREATE_PERMISSION = PermissionNode.of(
			LittleChemistry.id("command.create")
	);
	private static final PermissionNode<Boolean> SETTINGS_PERMISSION = PermissionNode.of(
			LittleChemistry.id("command.settings")
	);
	private static final Predicate<CommandSourceStack> CREATE_PREDICATE =
			PermissionPredicates.require(CREATE_PERMISSION, PermissionLevel.ADMINS);
	private static final ExecutorService AI_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
	private static final Map<UUID, CompletableFuture<String>> ACTIVE_REQUESTS = new ConcurrentHashMap<>();
	private static final String QUESTION_SYSTEM_PROMPT = "You answer a Minecraft player's question inside the game. "
			+ "Reply in plain text (no Markdown), briefly and accurately; the game is Minecraft Java 26.3 with the Little "
			+ "Chemistry mod, where crafting unknown recipes invents new content.";

	private LittleChemistryCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				literal("littlechemistry")
						.then(literal("llm")
								.then(argument("question", StringArgumentType.greedyString())
										.executes(LittleChemistryCommands::askLlm)))
						.then(literal("give")
								.requires(CREATE_PREDICATE)
								.then(argument("targets", net.minecraft.commands.arguments.EntityArgument.players())
										.then(argument("name", StringArgumentType.word())
												.executes(context -> giveDynamicContent(context, 1))
												.then(argument("count", IntegerArgumentType.integer(1, 64))
														.executes(context -> giveDynamicContent(context,
																IntegerArgumentType.getInteger(context, "count")))))))
						.then(literal("live")
								.requires(PermissionPredicates.require(SETTINGS_PERMISSION, PermissionLevel.ADMINS))
								.executes(LittleChemistryCommands::showLiveFeatures)
								.then(literal("check").executes(LittleChemistryCommands::checkBehaviors))
								.then(literal("restore").then(argument("name", StringArgumentType.word())
										.executes(LittleChemistryCommands::restoreBehaviors))))
							.then(literal("item")
									.requires(CREATE_PREDICATE)
								.then(literal("create")
										.then(argument("name", StringArgumentType.greedyString())
												.executes(context -> createDynamicContent(context, DynamicContentType.ITEM)))))
							.then(literal("block")
									.requires(CREATE_PREDICATE)
								.then(literal("create")
										.then(argument("name", StringArgumentType.greedyString())
												.executes(context -> createDynamicContent(context, DynamicContentType.BLOCK, null)))))
							.then(literal("entity")
									.requires(CREATE_PREDICATE)
									.then(literal("create")
											.then(argument("name", StringArgumentType.greedyString())
													.executes(context -> createDynamicContent(context, DynamicContentType.ENTITY, null))))
									.then(literal("spawn")
											.then(argument("name", StringArgumentType.word())
													.executes(LittleChemistryCommands::spawnDynamicEntity))))
						.then(literal("armor")
									.requires(CREATE_PREDICATE)
									.then(literal("head").then(literal("create")
											.then(argument("name", StringArgumentType.greedyString())
													.executes(context -> createDynamicContent(context, DynamicContentType.ARMOR, DynamicArmorSlot.HEAD)))))
									.then(literal("chest").then(literal("create")
											.then(argument("name", StringArgumentType.greedyString())
													.executes(context -> createDynamicContent(context, DynamicContentType.ARMOR, DynamicArmorSlot.CHEST)))))
									.then(literal("leggings").then(literal("create")
											.then(argument("name", StringArgumentType.greedyString())
													.executes(context -> createDynamicContent(context, DynamicContentType.ARMOR, DynamicArmorSlot.LEGGINGS)))))
									.then(literal("boots").then(literal("create")
											.then(argument("name", StringArgumentType.greedyString())
												.executes(context -> createDynamicContent(context, DynamicContentType.ARMOR, DynamicArmorSlot.BOOTS))))))
						.then(literal("test")
								.requires(CREATE_PREDICATE)
								.then(argument("suite", IntegerArgumentType.integer(1))
										.executes(LittleChemistryCommands::runGenerationTest)))
		));
	}

	public static void createFromWand(ServerPlayer player, DynamicContentType type, GenerationModel generationModel,
			String name) {
		CommandSourceStack source = player.createCommandSourceStack();
		if (!CREATE_PREDICATE.test(source)) {
			player.sendSystemMessage(error("You do not have permission to create dynamic content."));
			return;
		}
		ContentGenerationService.request(player, type, null, name, generationModel);
	}

	public static void deleteFromWand(ServerPlayer player, java.util.List<String> names) {
		if (!CREATE_PREDICATE.test(player.createCommandSourceStack())) {
			player.sendSystemMessage(error("You do not have permission to delete dynamic content."));
			return;
		}
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			player.sendSystemMessage(error("Dynamic content is not available yet."));
			return;
		}
		try {
			int deleted = manager.delete(names);
			player.sendSystemMessage(Component.literal("Deleted " + deleted + " Little Chemistry " +
					(deleted == 1 ? "definition." : "definitions.")).withStyle(ChatFormatting.GREEN));
		} catch (Exception error) {
			player.sendSystemMessage(LittleChemistryCommands.error(rootMessage(error)));
			LittleChemistry.LOGGER.warn("Could not delete Little Chemistry content for {}: {}", player.getUUID(), rootMessage(error));
		}
	}

	private static int createDynamicContent(CommandContext<CommandSourceStack> context, DynamicContentType type) {
		return createDynamicContent(context, type, null);
	}

	private static int createDynamicContent(CommandContext<CommandSourceStack> context, DynamicContentType type,
			DynamicArmorSlot armorSlot) {
		return createDynamicContent(context.getSource(), type, armorSlot, StringArgumentType.getString(context, "name"));
	}

	private static int createDynamicContent(CommandSourceStack source, DynamicContentType type,
			DynamicArmorSlot armorSlot, String name) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(error("AI content generation must be started by a player."));
			return 0;
		}
		return ContentGenerationService.request(player, type, armorSlot, name) ? 1 : 0;
	}

	private static int giveDynamicContent(CommandContext<CommandSourceStack> context, int count)
			throws CommandSyntaxException {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			context.getSource().sendFailure(error("Dynamic content is not available yet."));
			return 0;
		}
		String name = DynamicContentManager.normalizeIdentifier(StringArgumentType.getString(context, "name"));
		var definition = manager.findDefinition(LittleChemistry.id(name));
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

	private static int spawnDynamicEntity(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			context.getSource().sendFailure(error("Dynamic content is not available yet."));
			return 0;
		}
		String name = DynamicContentManager.normalizeIdentifier(StringArgumentType.getString(context, "name"));
		var definition = manager.findDefinition(LittleChemistry.id(name));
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

	private static int runGenerationTest(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		int suite = IntegerArgumentType.getInteger(context, "suite");
		try {
			CraftingGenerationTestHarness.RunResult result = CraftingGenerationTestHarness.run(player, suite);
			long started = result.startedCount();
			int skipped = result.placedCount() - (int) started;
			context.getSource().sendSuccess(() -> Component.literal("Little Chemistry test " + result.suiteNumber()
					+ " placed " + result.placedCount() + " crafting tables and started " + started
					+ " invention jobs" + (skipped == 0 ? "." : "; " + skipped
					+ " grids were left populated but already had a recipe or could not start."))
					.withStyle(started > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);
			return (int) started;
		} catch (IOException | IllegalArgumentException error) {
			context.getSource().sendFailure(error(rootMessage(error)));
			return 0;
		}
	}

	private static int askLlm(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		String question = normalizeQuestion(StringArgumentType.getString(context, "question"));
		if (question.isBlank()) {
			player.sendSystemMessage(error("Please provide a question."));
			return 0;
		}
		if (question.length() > MAX_QUESTION_LENGTH) {
			player.sendSystemMessage(error("That question is too long (maximum " + MAX_QUESTION_LENGTH + " characters)."));
			return 0;
		}

		UUID playerId = player.getUUID();
		if (ACTIVE_REQUESTS.containsKey(playerId)) {
			player.sendSystemMessage(error("Your previous AI request is still running."));
			return 0;
		}

		MinecraftServer server = context.getSource().getServer();
		player.sendSystemMessage(Component.literal("[Little Chemistry] ").withStyle(ChatFormatting.AQUA)
				.append(Component.literal("Thinking with " + ExocortexAgent.MODEL_DISPLAY_NAME + "…").withStyle(ChatFormatting.GRAY)));

		CompletableFuture<String> request = CompletableFuture.supplyAsync(() -> {
			try {
				return ExocortexAgent.ask(QUESTION_SYSTEM_PROMPT, question, "medium");
			} catch (IOException | InterruptedException error) {
				if (error instanceof InterruptedException) {
					Thread.currentThread().interrupt();
				}
				throw new RuntimeException(error);
			}
		}, AI_EXECUTOR);
		ACTIVE_REQUESTS.put(playerId, request);
		request.whenComplete((answer, throwable) -> server.execute(() -> {
			ACTIVE_REQUESTS.remove(playerId, request);
			ServerPlayer recipient = server.getPlayerList().getPlayer(playerId);
			if (recipient == null) {
				return;
			}
			if (throwable != null) {
				String message = rootMessage(throwable);
				recipient.sendSystemMessage(error(message));
				LittleChemistry.LOGGER.warn("AI request for player {} failed: {}", playerId, message);
				return;
			}
			sendPrivateResponse(recipient, answer);
		}));

		return 1;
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
		Thread.ofVirtual().name("Little Chemistry behavior check").start(() -> {
			List<String> failures = new ArrayList<>();
			for (DynamicContentDefinition definition : definitions) {
				try {
					com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler.compile(definition.behaviorSource());
				} catch (RuntimeException | LinkageError error) {
					String message = error.getMessage() == null ? error.toString() : error.getMessage();
					String[] lines = message.strip().split("\n");
					failures.add(definition.name() + ": " + (lines.length > 1 ? lines[1] : lines[0]).strip());
					LittleChemistry.LOGGER.warn("Behavior check: {} does not compile: {}", definition.name(), message);
				}
			}
			LittleChemistry.LOGGER.info("Behavior check: {} compiled, {} failed", definitions.size(), failures.size());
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
		Thread.ofVirtual().name("Little Chemistry behavior restore").start(() -> {
			for (java.nio.file.Path file : files) {
				String name = file.getFileName().toString().replaceFirst("\\.java$", "");
				String line;
				boolean ok = false;
				try {
					String before = manager.findDefinition(LittleChemistry.id(name)) == null ? null
							: manager.findDefinition(LittleChemistry.id(name)).behaviorSource();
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
				LittleChemistry.LOGGER.info("Behavior restore: {}", line);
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

	private static void sendPrivateResponse(ServerPlayer player, String response) {
		String normalized = response.length() <= MAX_RESPONSE_LENGTH
				? response
				: response.substring(0, MAX_RESPONSE_LENGTH) + "\n[Response truncated]";
		player.sendSystemMessage(Component.literal("[Little Chemistry · " + ExocortexAgent.MODEL_DISPLAY_NAME + "]")
				.withStyle(ChatFormatting.AQUA));

		for (String paragraph : normalized.split("\\R", -1)) {
			if (paragraph.isEmpty()) {
				player.sendSystemMessage(Component.literal(" "));
				continue;
			}
			for (int start = 0; start < paragraph.length(); start += CHAT_CHUNK_LENGTH) {
				int end = Math.min(paragraph.length(), start + CHAT_CHUNK_LENGTH);
				player.sendSystemMessage(Component.literal(paragraph.substring(start, end)).withStyle(ChatFormatting.WHITE));
			}
		}
	}

	private static String normalizeQuestion(String raw) {
		String value = raw.trim();
		if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
			value = value.substring(1, value.length() - 1)
					.replace("\\\"", "\"")
					.replace("\\\\", "\\");
		}
		return value.trim();
	}

	private static Component error(String message) {
		return Component.literal("[Little Chemistry] " + message).withStyle(ChatFormatting.RED);
	}

	private static String rootMessage(Throwable throwable) {
		Throwable current = throwable;
		while (current.getCause() != null) {
			current = current.getCause();
		}
		String message = current.getMessage();
		if (message == null || message.isBlank()) {
			return current.getClass().getSimpleName();
		}
		String safe = message.replaceAll("[\\r\\n]+", " ").trim();
		return safe.length() <= 500 ? safe : safe.substring(0, 500) + "…";
	}
}
