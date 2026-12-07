package com.yeyito.littlechemistry.plain;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry plain}: carrier use and the light-switch queue ({@code stats}), and large fills for testing
 * at scale ({@code fill}, {@code level}, {@code toggle}). Blocks are {@code content:<name>[state=on,facing=east]} or
 * any vanilla block state, so the same fill compares plain blocks with vanilla ones. Operators only.
 */
final class PlainCommands {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("little_chemistry/plain");
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(net.minecraft.resources.Identifier.fromNamespaceAndPath(PlainBlocks.NAMESPACE, "command.settings"));
	private static final int MAX_FILL = 4_194_304;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private PlainCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("plain")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("stats").executes(context -> {
							context.getSource().sendSuccess(() -> Component.literal(PlainBlocks.stats()), false);
							return 1;
						}))
						.then(literal("fill").then(argument("from", BlockPosArgument.blockPos())
								.then(argument("to", BlockPosArgument.blockPos())
										.then(argument("block", StringArgumentType.greedyString()).executes(PlainCommands::fill)))))
						.then(literal("level").then(argument("corner", BlockPosArgument.blockPos())
								.then(argument("size", IntegerArgumentType.integer(8, 1024))
										.then(argument("floor", StringArgumentType.string())
												.then(argument("wall", StringArgumentType.string())
														.then(argument("ceiling", StringArgumentType.string())
																.then(argument("light", StringArgumentType.string())
																		.executes(PlainCommands::level))))))))
						.then(literal("toggle").then(argument("from", BlockPosArgument.blockPos())
								.then(argument("to", BlockPosArgument.blockPos())
										.then(argument("a", StringArgumentType.word())
												.then(argument("b", StringArgumentType.word()).executes(PlainCommands::toggle)))))))));
	}

	/** {@code content:<name>[props]} through {@link PlainBlocks#state}, anything else as a vanilla block state. */
	static BlockState parse(CommandSourceStack source, String text) throws CommandSyntaxException {
		String value = text.strip();
		if (value.startsWith("content:")) {
			String body = value.substring(8);
			String name = body;
			Map<String, String> properties = new HashMap<>();
			int bracket = body.indexOf('[');
			if (bracket >= 0) {
				if (!body.endsWith("]")) throw error("Missing ] in " + value);
				name = body.substring(0, bracket);
				for (String pair : body.substring(bracket + 1, body.length() - 1).split(",")) {
					if (pair.isBlank()) continue;
					String[] parts = pair.split("=", 2);
					if (parts.length != 2) throw error("Expected prop=value in " + value);
					properties.put(parts[0].strip(), parts[1].strip());
				}
			}
			DynamicContentDefinition definition = DynamicContentCatalog.find(name);
			if (definition == null) throw error("No generated content named " + name);
			try {
				BlockState state = PlainBlocks.state(definition, properties);
				if (state == null) throw error(name + " is not a plain block");
				return state;
			} catch (IllegalArgumentException invalid) {
				throw error(invalid.getMessage());
			}
		}
		return BlockStateParser.parseForBlock(source.getServer().registryAccess().lookupOrThrow(Registries.BLOCK), value, false)
				.blockState();
	}

	private static CommandSyntaxException error(String message) {
		return new SimpleCommandExceptionType(Component.literal(message)).create();
	}

	private static int fill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		BlockPos from = BlockPosArgument.getBlockPos(context, "from");
		BlockPos to = BlockPosArgument.getBlockPos(context, "to");
		BlockState state = parse(source, StringArgumentType.getString(context, "block"));
		long volume = (long) (Math.abs(to.getX() - from.getX()) + 1) * (Math.abs(to.getY() - from.getY()) + 1)
				* (Math.abs(to.getZ() - from.getZ()) + 1);
		if (volume > MAX_FILL) throw error("At most " + MAX_FILL + " blocks per fill, got " + volume);
		ServerLevel level = source.getLevel();
		long started = System.nanoTime();
		int placed = 0;
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (int x = Math.min(from.getX(), to.getX()); x <= Math.max(from.getX(), to.getX()); x++) {
			for (int z = Math.min(from.getZ(), to.getZ()); z <= Math.max(from.getZ(), to.getZ()); z++) {
				for (int y = Math.min(from.getY(), to.getY()); y <= Math.max(from.getY(), to.getY()); y++) {
					position.set(x, y, z);
					if (level.setBlock(position, state, FLAGS)) placed++;
				}
			}
		}
		report(source, "filled", placed, started);
		return placed;
	}

	/**
	 * A test level {@code size} x {@code size}: floor at the corner's y, 3-high walls on an 8-block room grid with
	 * doorways, a ceiling at y+4 with a light every 4 blocks (hung under it when the light is modelled in the top of
	 * its cell).
	 */
	private static int level(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		BlockPos corner = BlockPosArgument.getBlockPos(context, "corner");
		int size = IntegerArgumentType.getInteger(context, "size");
		BlockState floor = parse(source, StringArgumentType.getString(context, "floor"));
		BlockState wall = parse(source, StringArgumentType.getString(context, "wall"));
		BlockState ceiling = parse(source, StringArgumentType.getString(context, "ceiling"));
		BlockState light = parse(source, StringArgumentType.getString(context, "light"));
		BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		ServerLevel level = source.getLevel();
		// A fixture modelled in the top of its cell (a strip light) hangs under the ceiling; a cube or panel sits in it.
		net.minecraft.world.phys.shapes.VoxelShape lightShape = light.getShape(level, corner);
		boolean hanging = !lightShape.isEmpty() && lightShape.min(net.minecraft.core.Direction.Axis.Y) >= 0.5;
		long started = System.nanoTime();
		int placed = 0;
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (int dx = 0; dx < size; dx++) {
			for (int dz = 0; dz < size; dz++) {
				int x = corner.getX() + dx;
				int z = corner.getZ() + dz;
				int rx = Math.floorMod(dx, 8);
				int rz = Math.floorMod(dz, 8);
				boolean isWall = rx == 0 && rz != 3 && rz != 4 || rz == 0 && rx != 3 && rx != 4;
				placed += set(level, position.set(x, corner.getY(), z), floor);
				boolean isLight = Math.floorMod(dx, 4) == 2 && Math.floorMod(dz, 4) == 2;
				for (int dy = 1; dy <= 3; dy++) {
					BlockState inside = isWall ? wall : dy == 3 && isLight && hanging ? light : air;
					placed += set(level, position.set(x, corner.getY() + dy, z), inside);
				}
				placed += set(level, position.set(x, corner.getY() + 4, z), isLight && !hanging ? light : ceiling);
			}
		}
		report(source, "built a test level of", placed, started);
		return placed;
	}

	private static int set(ServerLevel level, BlockPos position, BlockState state) {
		return level.setBlock(position, state, FLAGS) ? 1 : 0;
	}

	/** Switches every plain block in the box between two of its states (through the rate-limited path). */
	private static int toggle(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		BlockPos from = BlockPosArgument.getBlockPos(context, "from");
		BlockPos to = BlockPosArgument.getBlockPos(context, "to");
		String a = StringArgumentType.getString(context, "a");
		String b = StringArgumentType.getString(context, "b");
		ServerLevel level = source.getLevel();
		long started = System.nanoTime();
		int now = 0;
		int deferred = 0;
		for (BlockPos position : BlockPos.betweenClosed(from, to)) {
			String current = PlainBlocks.get(level, position);
			if (current == null || !current.equals(a) && !current.equals(b)) continue;
			try {
				if (PlainBlocks.set(level, position, current.equals(a) ? b : a)) now++;
				else deferred++;
			} catch (IllegalArgumentException missing) {
				// A block without both states stays.
			}
		}
		int applied = now;
		int waiting = deferred;
		double millis = (System.nanoTime() - started) / 1e6;
		source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
				"Switched %d plain blocks now and queued %d (light budget %d/tick) in %.1f ms", applied, waiting,
				PlainBlocks.LIGHT_CHANGES_PER_TICK, millis)), true);
		return applied + waiting;
	}

	private static void report(CommandSourceStack source, String verb, int placed, long started) {
		double millis = (System.nanoTime() - started) / 1e6;
		String message = String.format(Locale.ROOT, "Plain: %s %d blocks in %.1f ms", verb, placed, millis);
		LOGGER.info(message);
		source.sendSuccess(() -> Component.literal(message), true);
	}
}
