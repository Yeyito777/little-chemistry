package com.yeyito.littlechemistry.weather;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry weather}: list running and available invented weather, start an event everywhere or in a
 * zone around the caller, stop it, and show what it costs. Operators only.
 */
final class WeatherCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(Engine.id("command.settings"));
	private static final SuggestionProvider<CommandSourceStack> CONTENT = (context, builder) ->
			SharedSuggestionProvider.suggest(DynamicContentCatalog.definitions().stream()
					.filter(definition -> DynamicWeatherAccess.spec(definition) != null
							&& !DynamicWeatherAccess.spec(definition).events().isEmpty())
					.map(DynamicContentDefinition::name), builder);
	private static final SuggestionProvider<CommandSourceStack> EVENT = (context, builder) -> {
		DynamicWeatherSpec spec = DynamicWeatherAccess.spec(DynamicContentCatalog.find(
				StringArgumentType.getString(context, "content")));
		return SharedSuggestionProvider.suggest(spec == null ? List.of()
				: spec.events().stream().map(DynamicWeatherEvent::id).toList(), builder);
	};

	private WeatherCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("weather")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("list").executes(WeatherCommands::list))
						.then(literal("events").executes(WeatherCommands::events))
						.then(literal("stats").executes(WeatherCommands::stats))
						.then(literal("start").then(argument("content", StringArgumentType.word()).suggests(CONTENT)
								.then(argument("event", StringArgumentType.word()).suggests(EVENT)
										.executes(context -> start(context, 0, 0))
										.then(argument("seconds", IntegerArgumentType.integer(-1, 720_000))
												.executes(context -> start(context,
														IntegerArgumentType.getInteger(context, "seconds"), 0))))))
						.then(literal("zone").then(argument("content", StringArgumentType.word()).suggests(CONTENT)
								.then(argument("event", StringArgumentType.word()).suggests(EVENT)
										.then(argument("radius", FloatArgumentType.floatArg(4, 256))
												.executes(context -> start(context, 0,
														FloatArgumentType.getFloat(context, "radius")))
												.then(argument("seconds", IntegerArgumentType.integer(-1, 720_000))
														.executes(context -> start(context,
																IntegerArgumentType.getInteger(context, "seconds"),
																FloatArgumentType.getFloat(context, "radius"))))))))
						.then(literal("stop")
								.then(literal("all").executes(WeatherCommands::stopAll))
								.then(argument("content", StringArgumentType.word()).suggests(CONTENT)
										.executes(context -> stop(context, null))
										.then(argument("event", StringArgumentType.word()).suggests(EVENT)
												.executes(context -> stop(context,
														StringArgumentType.getString(context, "event")))))))));
	}

	private static int start(CommandContext<CommandSourceStack> context, int seconds, float radius) {
		CommandSourceStack source = context.getSource();
		ServerLevel level = source.getLevel();
		String content = StringArgumentType.getString(context, "content");
		String event = StringArgumentType.getString(context, "event");
		DynamicWeatherSpec spec = DynamicWeatherAccess.spec(DynamicContentCatalog.find(content));
		if (spec == null || spec.event(event) == null) {
			source.sendFailure(Component.literal("No weather event " + content + "/" + event));
			return 0;
		}
		long uid = radius > 0
				? DynamicWeather.startAt(level, content, event, BlockPos.containing(source.getPosition()), radius, seconds)
				: DynamicWeather.start(level, content, event, seconds);
		if (uid < 0) {
			source.sendFailure(Component.literal(spec.event(event).displayName() + " cannot run in "
					+ level.dimension().identifier() + " (or too many events are running)"));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("Started " + spec.event(event).displayName()
				+ (radius > 0 ? " within " + radius + " blocks" : "") + " (#" + uid + ")"), true);
		return 1;
	}

	private static int stop(CommandContext<CommandSourceStack> context, String event) {
		String content = StringArgumentType.getString(context, "content");
		int stopped = DynamicWeather.stop(context.getSource().getLevel(), content, event);
		context.getSource().sendSuccess(() -> Component.literal("Stopping " + stopped + " weather event(s)"), true);
		return stopped;
	}

	private static int stopAll(CommandContext<CommandSourceStack> context) {
		int stopped = 0;
		for (ActiveWeather weather : DynamicWeather.active()) if (DynamicWeather.stop(weather.uid())) stopped++;
		int count = stopped;
		context.getSource().sendSuccess(() -> Component.literal("Stopping " + count + " weather event(s)"), true);
		return count;
	}

	private static int list(CommandContext<CommandSourceStack> context) {
		long now = context.getSource().getLevel().getGameTime();
		List<ActiveWeather> active = DynamicWeather.active();
		StringBuilder text = new StringBuilder(active.isEmpty() ? "No invented weather is running" : "Running weather:");
		for (ActiveWeather weather : active) {
			DynamicWeatherEvent event = DynamicWeather.event(weather);
			text.append(String.format(Locale.ROOT, "\n #%d %s/%s in %s%s, %s, intensity %.2f%s", weather.uid(),
					weather.content(), weather.event(), weather.dimension(),
					weather.zone() == null ? "" : String.format(Locale.ROOT, " zone r=%.0f at %.0f %.0f %.0f%s",
							weather.zone().radius(), weather.zone().x(), weather.zone().y(), weather.zone().z(),
							weather.zone().entity() == null ? "" : " (follows entity)"),
					weather.end() < 0 ? "until stopped" : ((weather.end() - now) / 20) + " s left",
					weather.intensity(now), weather.natural() ? ", natural" : "")
					+ (event == null ? " (missing)" : ""));
		}
		String message = text.toString();
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		return active.size();
	}

	private static int events(CommandContext<CommandSourceStack> context) {
		List<String> lines = new ArrayList<>();
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			DynamicWeatherSpec spec = DynamicWeatherAccess.spec(definition);
			if (spec == null) continue;
			for (DynamicWeatherEvent event : spec.events()) {
				lines.add(String.format(Locale.ROOT, " %s %s: %s, %d-%d s, %.0f%%/day%s", definition.name(), event.id(),
						event.displayName(), event.minSeconds(), event.maxSeconds(), event.chancePerDay() * 100,
						event.time() == DynamicWeatherEvent.Time.ANY ? "" : " at " + event.time().name().toLowerCase(Locale.ROOT)));
			}
			if (!spec.sky().isEmpty()) lines.add(" " + definition.name() + ": " + spec.sky().size() + " permanent sky object(s)");
		}
		String message = lines.isEmpty() ? "No content defines weather" : "Invented weather:\n" + String.join("\n", lines);
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		return lines.size();
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		String message = String.format(Locale.ROOT, "Weather server cost: %.2f us/tick over %d ticks, %d running",
				DynamicWeather.microsPerTick(), DynamicWeather.ticks, DynamicWeather.active().size());
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		return 1;
	}
}
