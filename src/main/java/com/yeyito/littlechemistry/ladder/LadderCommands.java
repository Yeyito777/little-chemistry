package com.yeyito.littlechemistry.ladder;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.SharedCraftingContainer;
import com.yeyito.littlechemistry.crafting.StationTableWork;
import com.yeyito.littlechemistry.station.CraftingDepth;
import com.yeyito.littlechemistry.station.StationLadder;
import com.yeyito.littlechemistry.station.StationProfile;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /lcstations}: the ladder, depths, a bench's charge, and a load bench that fills many stations with one grid
 * to measure tick cost. Administrators only.
 */
final class LadderCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(
			Identifier.fromNamespaceAndPath("little_chemistry", "command.stations"));

	private LadderCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				literal("lcstations")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("ladder").executes(LadderCommands::ladder))
						.then(literal("stats").executes(LadderCommands::stats))
						.then(literal("depth").executes(LadderCommands::depth))
						.then(literal("charge").then(argument("pos", BlockPosArgument.blockPos())
								.then(argument("amount", LongArgumentType.longArg(0))
										.executes(LadderCommands::charge))))
						.then(literal("fill").then(argument("pos", BlockPosArgument.blockPos())
								.then(argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
										.executes(LadderCommands::fill))))
						.then(literal("status").then(argument("pos", BlockPosArgument.blockPos())
								.executes(LadderCommands::status)))
						.then(literal("bench").then(argument("template", BlockPosArgument.blockPos())
								.then(argument("origin", BlockPosArgument.blockPos())
										.then(argument("count", IntegerArgumentType.integer(1, 4096))
												.executes(LadderCommands::bench)))))));
	}

	private static int ladder(CommandContext<CommandSourceStack> context) {
		StringBuilder text = new StringBuilder("Stations:");
		for (StationProfile profile : StationLadder.all()) {
			text.append("\n ").append(profile.onLadder() ? "* " : "  ").append(profile.name()).append(" [")
					.append(profile.key()).append("] tier ").append(profile.tier()).append(", ")
					.append(profile.mode().id()).append(", cap ")
					.append(profile.cap().isPresent() ? String.valueOf(profile.depthCap()) : "none")
					.append(", speed x").append(profile.speed());
			if (profile.chargePerTick() > 0) text.append(", ").append(profile.chargePerTick()).append(" charge/tick");
		}
		context.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
		return 1;
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		String text = StationTableWork.stats() + "; " + BenchBlockEntity.automationStats() + "; "
				+ CraftingDepth.lastBuild() + "; tables file write " + AiCraftingManager.lastTablesFlushNanos / 1000 + " us";
		context.getSource().sendSuccess(() -> Component.literal(text), false);
		return 1;
	}

	private static int depth(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		if (context.getSource().getPlayer() == null) return depthSummary(context);
		ItemStack held = context.getSource().getPlayerOrException().getMainHandItem();
		int depth = CraftingDepth.of(held);
		String text = held.getHoverName().getString() + " [" + CraftingDepth.key(held) + "] is " + depth
				+ " crafts deep" + StationLadder.lowestFor(depth).map(p -> "; first made at the " + p.name()).orElse("");
		context.getSource().sendSuccess(() -> Component.literal(text), false);
		return depth;
	}

	/** From the console: how many generated items sit at each depth, with a recipe for a few of them. */
	private static int depthSummary(CommandContext<CommandSourceStack> context) {
		CraftingDepth.invalidate();
		java.util.TreeMap<Integer, List<String>> byDepth = new java.util.TreeMap<>();
		CraftingDepth.known().forEach((key, depth) -> {
			if (key.startsWith("little_chemistry:")) byDepth.computeIfAbsent(depth, ignored -> new ArrayList<>()).add(key);
		});
		java.util.Map<String, String> recipes = new java.util.HashMap<>();
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager != null) manager.reportRecipes((output, inputs) -> {
			String key = CraftingDepth.key(output);
			if (recipes.containsKey(key)) return;
			StringBuilder text = new StringBuilder();
			for (ItemStack input : inputs) {
				if (input == null || input.isEmpty()) continue;
				if (!text.isEmpty()) text.append(" + ");
				text.append(CraftingDepth.key(input)).append('(').append(CraftingDepth.of(input)).append(')');
			}
			recipes.put(key, text.toString());
		});
		StringBuilder text = new StringBuilder("Generated items by crafting depth (" + CraftingDepth.lastBuild() + "):");
		byDepth.forEach((depth, keys) -> {
			keys.sort(null);
			text.append("\n depth ").append(depth).append(": ").append(keys.size());
			int shown = 0;
			for (String key : keys) {
				String recipe = recipes.get(key);
				if (recipe == null) continue;
				text.append("\n   ").append(key).append(" <- ").append(recipe);
				if (++shown == 3) break;
			}
		});
		context.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
		return byDepth.size();
	}

	/** Lays an AI recipe for a generated item into the table at pos (from nothing: an admin/test tool). */
	private static int fill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		BlockPos position = BlockPosArgument.getLoadedBlockPos(context, "pos");
		String key = "little_chemistry:" + com.mojang.brigadier.arguments.StringArgumentType.getString(context, "name");
		AiCraftingManager manager = AiCraftingManager.active();
		var signature = manager == null ? null
				: manager.craftingRecipeMaking(output -> CraftingDepth.key(output).equals(key));
		if (signature == null) {
			context.getSource().sendFailure(Component.literal("No crafting recipe makes " + key));
			return 0;
		}
		SharedCraftingContainer table = manager.table(context.getSource().getLevel(), position);
		for (int slot = 0; slot < table.getContainerSize(); slot++) table.setItem(slot, ItemStack.EMPTY);
		for (int row = 0; row < signature.height(); row++) {
			for (int column = 0; column < signature.width(); column++) {
				ItemStack stack = signature.ingredients().get(row * signature.width() + column);
				if (!stack.isEmpty()) table.setItem(row * 3 + column, stack.copyWithCount(1));
			}
		}
		context.getSource().sendSuccess(() -> Component.literal("Laid out " + key + ", " + CraftingDepth.of(
				Identifier.parse(key)) + " crafts deep"), false);
		return 1;
	}

	private static int charge(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		BlockPos position = BlockPosArgument.getLoadedBlockPos(context, "pos");
		if (!(context.getSource().getLevel().getBlockEntity(position) instanceof BenchBlockEntity bench)) {
			context.getSource().sendFailure(Component.literal("No bench there"));
			return 0;
		}
		bench.setCharge(LongArgumentType.getLong(context, "amount"));
		long now = bench.chargeStorage().charge();
		context.getSource().sendSuccess(() -> Component.literal("Charge " + now + "/" + bench.tier().capacity), false);
		return 1;
	}

	private static int status(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerLevel level = context.getSource().getLevel();
		BlockPos position = BlockPosArgument.getLoadedBlockPos(context, "pos");
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null) return 0;
		var status = StationTableWork.status(manager.table(level, position));
		String text = StationLadder.keyAt(level, position) + ": " + (status == null ? "no station" : status.toString());
		if (level.getBlockEntity(position) instanceof BenchBlockEntity bench && bench.tier().automated()) {
			context.getSource().sendSuccess(() -> Component.literal(text + ", output buffer " + bench.outputCount()), false);
		} else {
			context.getSource().sendSuccess(() -> Component.literal(text), false);
		}
		return 1;
	}

	/** Places {@code count} assemblers in rows from {@code origin}, each with the template grid's items x16, charged. */
	private static int bench(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerLevel level = context.getSource().getLevel();
		BlockPos template = BlockPosArgument.getLoadedBlockPos(context, "template");
		BlockPos origin = BlockPosArgument.getBlockPos(context, "origin");
		int count = IntegerArgumentType.getInteger(context, "count");
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null) return 0;
		SharedCraftingContainer source = manager.table(level, template);
		List<ItemStack> items = new ArrayList<>();
		for (int slot = 0; slot < 9; slot++) items.add(source.getItem(slot).copy());
		BenchBlock assembler = LadderBlocks.BLOCKS.get(LadderTier.ASSEMBLER);
		int side = (int) Math.ceil(Math.sqrt(count));
		for (int index = 0; index < count; index++) {
			BlockPos position = origin.offset((index % side) * 2, 0, (index / side) * 2);
			level.setBlock(position, assembler.defaultBlockState(), 3);
			SharedCraftingContainer grid = manager.table(level, position);
			for (int slot = 0; slot < 9; slot++) {
				ItemStack item = items.get(slot);
				grid.setItem(slot, item.isEmpty() ? ItemStack.EMPTY : item.copyWithCount(item.getMaxStackSize()));
			}
			if (level.getBlockEntity(position) instanceof BenchBlockEntity bench) {
				bench.clearContent();
				bench.setCharge(bench.tier().capacity);
			}
		}
		context.getSource().sendSuccess(() -> Component.literal("Placed " + count + " working assemblers"), false);
		return count;
	}
}
