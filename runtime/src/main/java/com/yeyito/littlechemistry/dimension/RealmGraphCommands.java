package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry realm}: build realm graphs without the AI. Operators only. Level arguments take a realm id
 * or a quoted dimension id ({@code "minecraft:overworld"}); JSON arguments use the shapes {@link RealmJson} writes.
 * <ul>
 * <li>{@code create <id> <style> [light] [time]}: a standalone realm (light 0-1 encloses it; time -1 = day cycle)</li>
 * <li>{@code bulk <prefix> <count>}: {@code count} realms of mixed styles, ids {@code <prefix>_<n>}</li>
 * <li>{@code import <id> <spec json>} / {@code export <id>}; {@code delete <id>}; {@code deleteall <prefix>}</li>
 * <li>{@code rules <level> [json|clear]}; {@code arrival <id> <json>}</li>
 * <li>{@code link add <json>} / {@code link remove <id>} / {@code link list}</li>
 * <li>{@code go <level> [arrival json]}; {@code use <link id>}; {@code list}</li>
 * </ul>
 */
final class RealmGraphCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(RealmFiles.id("command.settings"));
	private static final List<String> STYLES = List.of("normal", "amplified", "floating_islands", "caves", "caverns", "ocean",
			"void_islands", "void", "flat");

	private RealmGraphCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(tree())));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> tree() {
		return literal("realm").requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
				.then(literal("list").executes(RealmGraphCommands::list))
				.then(literal("create").then(argument("id", StringArgumentType.word())
						.then(argument("style", StringArgumentType.word())
								.suggests((context, builder) -> {
									STYLES.forEach(builder::suggest);
									return builder.buildFuture();
								})
								.executes(context -> create(context, -1F, -1))
								.then(argument("light", FloatArgumentType.floatArg(-1F, 1F))
										.executes(context -> create(context, FloatArgumentType.getFloat(context, "light"), -1))
										.then(argument("time", IntegerArgumentType.integer(-1, 23999))
												.executes(context -> create(context, FloatArgumentType.getFloat(context, "light"),
														IntegerArgumentType.getInteger(context, "time"))))))))
				.then(literal("bulk").then(argument("prefix", StringArgumentType.word())
						.then(argument("count", IntegerArgumentType.integer(1, DynamicDimensionSpec.SLOTS))
								.executes(RealmGraphCommands::bulk))))
				.then(literal("import").then(argument("id", StringArgumentType.word())
						.then(argument("json", StringArgumentType.greedyString()).executes(RealmGraphCommands::importSpec))))
				.then(literal("export").then(argument("id", StringArgumentType.word()).executes(RealmGraphCommands::export)))
				.then(literal("delete").then(argument("id", StringArgumentType.word()).executes(RealmGraphCommands::delete)))
				.then(literal("deleteall").then(argument("prefix", StringArgumentType.word()).executes(RealmGraphCommands::deleteAll)))
				.then(literal("rules").then(argument("level", StringArgumentType.string())
						.executes(RealmGraphCommands::showRules)
						.then(argument("json", StringArgumentType.greedyString()).executes(RealmGraphCommands::setRules))))
				.then(literal("arrival").then(argument("id", StringArgumentType.word())
						.then(argument("json", StringArgumentType.greedyString()).executes(RealmGraphCommands::arrival))))
				.then(literal("link")
						.then(literal("add").then(argument("json", StringArgumentType.greedyString()).executes(RealmGraphCommands::linkAdd)))
						.then(literal("remove").then(argument("id", StringArgumentType.word()).executes(RealmGraphCommands::linkRemove)))
						.then(literal("list").executes(RealmGraphCommands::linkList)))
				.then(literal("go").then(argument("level", StringArgumentType.string())
						.executes(context -> go(context, null))
						.then(argument("json", StringArgumentType.greedyString())
								.executes(context -> go(context, StringArgumentType.getString(context, "json"))))))
				.then(literal("use").then(argument("link", StringArgumentType.greedyString()).executes(RealmGraphCommands::use)));
	}

	// ---- helpers

	private static void reply(CommandContext<CommandSourceStack> context, String message) {
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		RealmFiles.LOGGER.info(message);
	}

	private static int fail(CommandContext<CommandSourceStack> context, String message) {
		context.getSource().sendFailure(Component.literal(message));
		RealmFiles.LOGGER.info("Realm command failed: {}", message);
		return 0;
	}

	private interface Action {
		int run() throws Exception;
	}

	private static int attempt(CommandContext<CommandSourceStack> context, Action action) {
		try {
			return action.run();
		} catch (CommandSyntaxException syntax) {
			return fail(context, syntax.getMessage());
		} catch (Exception failure) {
			return fail(context, String.valueOf(failure.getMessage()));
		}
	}

	private static JsonObject json(CommandContext<CommandSourceStack> context) {
		return JsonParser.parseString(StringArgumentType.getString(context, "json")).getAsJsonObject();
	}

	/** A plain standalone realm of a terrain style (one biome); {@code light} >= 0 encloses it. */
	static DynamicDimensionSpec preset(String style, float light, int time) {
		DynamicRealmTerrain terrain = switch (style.toLowerCase(Locale.ROOT)) {
			case "normal" -> DynamicRealmTerrain.normal();
			case "amplified" -> DynamicRealmTerrain.amplified();
			case "floating_islands" -> DynamicRealmTerrain.floatingIslands();
			case "caves" -> DynamicRealmTerrain.caves();
			case "caverns" -> DynamicRealmTerrain.caverns();
			case "ocean" -> DynamicRealmTerrain.ocean();
			case "void_islands" -> DynamicRealmTerrain.voidIslands();
			case "void" -> DynamicRealmTerrain.voidWorld();
			case "flat" -> DynamicRealmTerrain.flat("minecraft:bedrock", "minecraft:dirt*3", "minecraft:grass_block");
			default -> throw new IllegalArgumentException("Style must be one of " + String.join(", ", STYLES));
		};
		boolean enclosed = terrain.style().enclosed() || light >= 0;
		DynamicRealmSky sky = enclosed ? DynamicRealmSky.enclosed(Math.max(0F, light)) : DynamicRealmSky.open();
		if (time >= 0) sky = sky.withFixedTime(time);
		return DynamicDimensionSpec.realm(terrain).withBiome(DynamicRealmBiome.of("land")).withSky(sky);
	}

	// ---- realms

	private static int list(CommandContext<CommandSourceStack> context) {
		MinecraftServer server = context.getSource().getServer();
		List<String> ids = Realms.ids();
		StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "%d realms (%d standalone), %d carriers, %d world links:",
				ids.size(), Realms.standaloneIds().size(), RealmSlots.poolSize(), Realms.worldLinks(server).size()));
		for (String id : ids) {
			DynamicDimensionSpec spec = Realms.spec(id);
			ServerLevel level = Realms.level(server, id);
			text.append(String.format(Locale.ROOT, "\n %s%s: %s, carrier %d, %s, %d links%s", id, Realms.isStandalone(id) ? "" : " (invented)",
					spec.terrain().style().name().toLowerCase(Locale.ROOT), spec.slot(),
					level == null ? "not loaded" : level.players().size() + " players", spec.links().size(),
					spec.rules().isVanilla() ? "" : ", rules"));
		}
		reply(context, text.toString());
		return ids.size();
	}

	private static int create(CommandContext<CommandSourceStack> context, float light, int time) {
		return attempt(context, () -> {
			String id = StringArgumentType.getString(context, "id");
			long started = System.nanoTime();
			Realms.create(context.getSource().getServer(), id, preset(StringArgumentType.getString(context, "style"), light, time));
			reply(context, String.format(Locale.ROOT, "Created realm %s (%.1f ms)", id, (System.nanoTime() - started) / 1e6));
			return 1;
		});
	}

	private static int bulk(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			String prefix = StringArgumentType.getString(context, "prefix");
			int count = IntegerArgumentType.getInteger(context, "count");
			List<RealmStore.Entry> entries = new ArrayList<>();
			for (int index = 0; index < count; index++) {
				String style = STYLES.get(index % STYLES.size());
				float light = index % 3 == 1 ? 0.2F + (index % 7) / 10F : -1F;
				int time = index % 4 == 2 ? (index * 1700) % 24000 : -1;
				entries.add(new RealmStore.Entry(prefix + "_" + index, null, preset(style, light, time), null));
			}
			long started = System.nanoTime();
			Realms.createAll(context.getSource().getServer(), entries);
			reply(context, String.format(Locale.ROOT, "Created %d realms %s_0..%s_%d (%.1f ms; %d carriers)", count, prefix, prefix,
					count - 1, (System.nanoTime() - started) / 1e6, RealmSlots.poolSize()));
			return count;
		});
	}

	private static int importSpec(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			String id = StringArgumentType.getString(context, "id");
			Realms.create(context.getSource().getServer(), id, RealmJson.decode(json(context)).withSlot(-1));
			reply(context, "Imported realm " + id);
			return 1;
		});
	}

	private static int export(CommandContext<CommandSourceStack> context) {
		String id = StringArgumentType.getString(context, "id");
		DynamicDimensionSpec spec = Realms.spec(id);
		if (spec == null) return fail(context, "No realm " + id);
		reply(context, RealmJson.encode(spec).toString());
		return 1;
	}

	private static int delete(CommandContext<CommandSourceStack> context) {
		String id = StringArgumentType.getString(context, "id");
		if (!Realms.delete(context.getSource().getServer(), id)) {
			return fail(context, Realms.exists(id) ? id + " is an invented realm; /littlechemistry dimension delete " + id
					: "No standalone realm " + id);
		}
		reply(context, "Deleted realm " + id);
		return 1;
	}

	private static int deleteAll(CommandContext<CommandSourceStack> context) {
		String prefix = StringArgumentType.getString(context, "prefix") + "_";
		List<String> ids = new ArrayList<>();
		for (String id : Realms.standaloneIds()) if (id.startsWith(prefix)) ids.add(id);
		long started = System.nanoTime();
		int removed = Realms.deleteAll(context.getSource().getServer(), ids);
		reply(context, String.format(Locale.ROOT, "Deleted %d realms (%.1f ms)", removed, (System.nanoTime() - started) / 1e6));
		return removed;
	}

	// ---- rules, arrival

	private static int showRules(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			String level = StringArgumentType.getString(context, "level");
			ServerLevel live = Realms.level(context.getSource().getServer(), level);
			if (live == null) return fail(context, "No live level " + level);
			DynamicRealmRules rules = Realms.rules(live);
			reply(context, level + " rules: " + (rules == null ? "vanilla" : RealmJson.encodeRules(rules).toString()));
			return 1;
		});
	}

	private static int setRules(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			String level = StringArgumentType.getString(context, "level");
			String raw = StringArgumentType.getString(context, "json").strip();
			DynamicRealmRules rules = raw.equals("clear") ? null : RealmJson.decodeRules(json(context));
			Realms.setRules(context.getSource().getServer(), level, rules);
			reply(context, "Rules of " + level + ": " + (rules == null ? "vanilla" : RealmJson.encodeRules(rules).toString()));
			return 1;
		});
	}

	private static int arrival(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			String id = StringArgumentType.getString(context, "id");
			RealmStore.Entry entry = RealmStore.get(id);
			if (entry == null) return fail(context, "No standalone realm " + id);
			Realms.create(context.getSource().getServer(), entry.id(), entry.displayName(),
					entry.spec().withArrival(RealmJson.decodeArrival(json(context))), entry.owner());
			reply(context, "Arrival of " + id + " set");
			return 1;
		});
	}

	// ---- links

	private static int linkAdd(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			RealmLink link = RealmJson.decodeLink(json(context));
			MinecraftServer server = context.getSource().getServer();
			for (String level : List.of(link.from(), link.to())) {
				if (Realms.level(server, level) == null && !Realms.exists(level)) return fail(context, "No level " + level);
			}
			Realms.link(server, link);
			reply(context, "Linked " + link.id() + ": " + link.from() + " -> " + link.to() + (link.twoWay() ? " (both ways)" : ""));
			return 1;
		});
	}

	private static int linkRemove(CommandContext<CommandSourceStack> context) {
		String id = StringArgumentType.getString(context, "id");
		if (!Realms.unlink(context.getSource().getServer(), id)) return fail(context, "No world link " + id);
		reply(context, "Removed link " + id);
		return 1;
	}

	private static int linkList(CommandContext<CommandSourceStack> context) {
		List<RealmLink> links = Realms.links(context.getSource().getServer());
		StringBuilder text = new StringBuilder(links.size() + " links:");
		for (RealmLink link : links) {
			text.append(String.format(Locale.ROOT, "\n %s: %s -[%s]-> %s by %s%s", link.id(), link.from(),
					link.exit().kind().serialized(), link.to(), link.arrival().kind().serialized(), link.twoWay() ? ", two-way" : ""));
		}
		reply(context, text.toString());
		return links.size();
	}

	// ---- travel

	private static int go(CommandContext<CommandSourceStack> context, String arrivalJson) {
		return attempt(context, () -> {
			ServerPlayer player = context.getSource().getPlayerOrException();
			String level = StringArgumentType.getString(context, "level");
			boolean moved = arrivalJson == null ? Realms.travel(player, level)
					: Realms.travel(player, level, RealmJson.decodeArrival(JsonParser.parseString(arrivalJson).getAsJsonObject()));
			if (!moved) return fail(context, "No live level " + level);
			reply(context, String.format(Locale.ROOT, "Travelled to %s at %.1f %.1f %.1f", level, player.getX(), player.getY(), player.getZ()));
			return 1;
		});
	}

	private static int use(CommandContext<CommandSourceStack> context) {
		return attempt(context, () -> {
			ServerPlayer player = context.getSource().getPlayerOrException();
			String link = StringArgumentType.getString(context, "link");
			if (!Realms.travelLink(player, link)) return fail(context, "Link " + link + " did not take you (missing, wrong level, or condition)");
			reply(context, "Took link " + link);
			return 1;
		});
	}
}
