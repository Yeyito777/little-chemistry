package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.ability.Abilities;
import com.yeyito.littlechemistry.ability.AbilityClientState;
import com.yeyito.littlechemistry.ability.AbilityServer;
import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicWorkstationStateChannel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Resolves bindings to raw strings (numbers written plainly) on either side. Screens resolve on the server for the
 * player who opened them; world displays resolve on each client for its own player from synced state.
 */
public final class ScreenValues {
	private ScreenValues() {
	}

	/** Where {@code state:}, {@code channel:}, and {@code host:} values come from. */
	public interface Context {
		DynamicContentDefinition definition();

		Player player();

		Level level();

		String state(String key);

		/** A workstation channel value, or NaN. */
		double channel(String id);

		double host(String field);
	}

	/** Raw value of {@code binding}, or null when it has none (unknown content, unset state). */
	public static String resolve(String binding, Context context) {
		ScreenBinding parsed;
		try {
			parsed = ScreenBinding.parse(binding);
		} catch (IllegalArgumentException invalid) {
			return null;
		}
		try {
			return switch (parsed.source()) {
				case STATE -> context.state(parsed.argument());
				case CHANNEL -> number(context.channel(parsed.argument()));
				case HOST -> number(context.host(parsed.argument()));
				case WORLD -> world(context.level(), parsed.argument());
				case PLAYER -> context.player() == null ? null : number(player(context.player(), parsed.argument()));
				case METER -> number(Abilities.meter(context.player(), context.definition(), parsed.argument()));
				case METER_MAX -> number(Abilities.meterMax(context.definition(), parsed.argument()));
				case METER_MIN -> number(Abilities.meterMin(context.definition(), parsed.argument()));
				case VALUE -> context.player() == null ? null
						: number(Abilities.value(context.player(), context.definition(), parsed.argument()));
				case TEXT -> context.player() == null ? null : text(context.player(), context.definition(), parsed.argument());
				case TIMER -> context.player() == null ? null
						: number(Abilities.timer(context.player(), context.definition(), parsed.argument()) / 20.0);
				case COOLDOWN -> context.player() == null ? null
						: number(Abilities.cooldown(context.player(), context.definition(), parsed.argument()) / 20.0);
			};
		} catch (RuntimeException missing) {
			return null;
		}
	}

	/** Writes a slider, toggle, or text-field value through a writable binding on the server. */
	public static void write(String binding, String value, ScreenHost host, ServerPlayer player) {
		ScreenBinding parsed = ScreenBinding.parse(binding);
		DynamicContentDefinition definition = host.definition();
		double number = ScreenBinding.number(value);
		switch (parsed.source()) {
			case STATE -> host.setState(parsed.argument(), value);
			case CHANNEL -> {
				if (host instanceof ScreenHost.Block block && block.entity() != null && block.entity().isWorkstation()
						&& !Double.isNaN(number)) {
					DynamicWorkstationStateChannel channel = block.entity().currentWorkstationSpec() == null ? null
							: block.entity().currentWorkstationSpec().ui().stateChannel(parsed.argument());
					if (channel != null) {
						int clamped = (int) Math.max(channel.minimum(), Math.min(channel.maximum(), Math.round(number)));
						block.entity().setUiState(parsed.argument(), clamped);
					}
				}
			}
			case VALUE -> {
				if (!Double.isNaN(number)) Abilities.setValue(player, definition, parsed.argument(), number);
			}
			case TEXT -> Abilities.setText(player, definition, parsed.argument(), value == null ? "" : value);
			case METER -> {
				if (!Double.isNaN(number)) Abilities.setMeter(player, definition, parsed.argument(), number);
			}
			default -> throw new IllegalArgumentException("Binding " + binding + " is read-only");
		}
	}

	/** The server context of an open screen. */
	public static Context server(ScreenHost host, ServerPlayer player) {
		return new Context() {
			@Override public DynamicContentDefinition definition() { return host.definition(); }
			@Override public Player player() { return player; }
			@Override public Level level() { return host.level(); }
			@Override public String state(String key) { return host.state(key); }
			@Override public double channel(String id) {
				if (host instanceof ScreenHost.Block block) {
					DynamicBlockEntity entity = block.entity();
					if (entity != null && entity.isWorkstation()) return entity.uiStateOr(id, 0);
				}
				return Double.NaN;
			}
			@Override public double host(String field) { return host.hostValue(field); }
		};
	}

	private static String text(Player player, DynamicContentDefinition definition, String reference) {
		String key = reference.indexOf(':') > 0 ? reference : DynamicAbilitySpec.qualify(definition.name(), reference);
		if (player instanceof ServerPlayer server) return AbilityServer.state(server).text(key);
		return AbilityClientState.state().text(key);
	}

	private static String world(Level level, String field) {
		if (level == null) return null;
		long time = level.getOverworldClockTime();
		return switch (field) {
			case "time" -> Long.toString(Math.floorMod(time, 24000L));
			case "day" -> Long.toString(Math.floorDiv(time, 24000L));
			case "raining" -> level.isRaining() ? "1" : "0";
			case "thundering" -> level.isThundering() ? "1" : "0";
			default -> null;
		};
	}

	private static double player(Player player, String field) {
		return switch (field) {
			case "health" -> player.getHealth();
			case "max_health" -> player.getMaxHealth();
			case "food" -> player.getFoodData().getFoodLevel();
			case "saturation" -> player.getFoodData().getSaturationLevel();
			case "air" -> player.getAirSupply();
			case "armor" -> player.getArmorValue();
			case "level" -> player.experienceLevel;
			case "xp" -> player.experienceProgress;
			case "x" -> player.getX();
			case "y" -> player.getY();
			case "z" -> player.getZ();
			default -> Double.NaN;
		};
	}

	private static String number(double value) {
		return Double.isNaN(value) ? null : ScreenBinding.raw(value);
	}
}
