package com.yeyito.littlechemistry.worldgen;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry worldgen}: what natural generation placed (stats, reset), where recent structures are, and a
 * count of natural blocks around the caller. Operators only.
 */
final class WorldgenCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(Engine.id("command.settings"));

	private WorldgenCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("worldgen")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("stats").executes(WorldgenCommands::stats)
								.then(literal("reset").executes(context -> {
									NaturalWorldgen.STATS.reset();
									context.getSource().sendSuccess(() -> Component.literal("Natural generation stats reset"), false);
									return 1;
								})))
						.then(literal("where").executes(WorldgenCommands::where))
						.then(literal("count").then(argument("radius", IntegerArgumentType.integer(0, 32))
								.executes(WorldgenCommands::count))))));
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		WorldgenStats stats = NaturalWorldgen.STATS;
		StringBuilder text = new StringBuilder("Natural generation since start/reset:");
		for (InventedFeature.Phase phase : InventedFeature.Phase.values()) {
			text.append(String.format(java.util.Locale.ROOT, "\n %s: %d chunks, %.1f us/chunk", phase.getSerializedName(),
					stats.chunks(phase), stats.microsPerChunk(phase)));
		}
		stats.placed().forEach((key, value) -> text.append("\n ").append(key).append(": ").append(value));
		String message = text.toString();
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		Engine.LOGGER.info(message);
		return 1;
	}

	private static int where(CommandContext<CommandSourceStack> context) {
		StringBuilder text = new StringBuilder("Recent natural structures:");
		for (Map.Entry<String, List<BlockPos>> entry : NaturalWorldgen.STATS.located().entrySet()) {
			text.append("\n ").append(entry.getKey()).append(':');
			for (BlockPos position : entry.getValue()) text.append(' ').append(position.toShortString().replace(", ", ","));
		}
		String message = text.toString();
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		Engine.LOGGER.info(message);
		return 1;
	}

	/** Natural blocks per invention in loaded chunks within {@code radius} chunks of the caller. */
	private static int count(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerLevel level = source.getLevel();
		int radius = IntegerArgumentType.getInteger(context, "radius");
		ChunkPos center = ChunkPos.containing(BlockPos.containing(source.getPosition()));
		Map<String, Integer> counts = new TreeMap<>();
		Map<String, BlockPos> nearest = new TreeMap<>();
		BlockPos origin = BlockPos.containing(source.getPosition());
		int chunks = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(center.x() + dx, center.z() + dz);
				if (chunk == null) continue;
				chunks++;
				LevelChunkSection[] sections = chunk.getSections();
				for (int index = 0; index < sections.length; index++) {
					LevelChunkSection section = sections[index];
					if (section == null || section.hasOnlyAir() || !section.maybeHas(WorldgenCommands::natural)) continue;
					int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
					for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
						BlockState state = section.getBlockState(x, y, z);
						String name = name(state);
						if (name == null) continue;
						counts.merge(name, 1, Integer::sum);
						BlockPos position = new BlockPos(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
						nearest.merge(name, position, (old, next) -> next.distSqr(origin) < old.distSqr(origin) ? next : old);
					}
				}
			}
		}
		StringBuilder text = new StringBuilder("Natural blocks in " + chunks + " loaded chunks (radius " + radius + "):");
		if (counts.isEmpty()) text.append(" none");
		final int loaded = chunks;
		counts.forEach((name, value) -> text.append(String.format(java.util.Locale.ROOT, "\n %s: %d (%.2f per chunk), nearest %s",
				name, value, loaded == 0 ? 0.0 : value / (double) loaded, nearest.get(name).toShortString().replace(", ", ","))));
		String message = text.toString();
		source.sendSuccess(() -> Component.literal(message), false);
		Engine.LOGGER.info(message);
		return counts.values().stream().mapToInt(Integer::intValue).sum();
	}

	private static boolean natural(BlockState state) {
		return state.getBlock() instanceof NaturalCubeBlock || state.getBlock() instanceof NaturalPlantBlock
				|| state.getBlock() instanceof NaturalLeavesBlock;
	}

	private static String name(BlockState state) {
		DynamicContentDefinition definition = state.getBlock() instanceof NaturalCubeBlock cube ? cube.definition()
				: state.getBlock() instanceof NaturalPlantBlock plant ? plant.definition()
				: state.getBlock() instanceof NaturalLeavesBlock leaves ? leaves.definition() : null;
		if (definition == null) return natural(state) ? "(unbound)" : null;
		if (state.getBlock() instanceof NaturalLeavesBlock) {
			int fruit = state.getValue(NaturalLeavesBlock.FRUIT);
			return definition.name() + " leaves" + (fruit == 0 ? "" : fruit == DynamicFruitSpec.RIPE ? " ripe" : " fruit " + fruit);
		}
		if (state.getBlock() instanceof NaturalPlantBlock) {
			return definition.name() + " stage " + state.getValue(NaturalPlantBlock.STAGE);
		}
		return definition.name();
	}
}
