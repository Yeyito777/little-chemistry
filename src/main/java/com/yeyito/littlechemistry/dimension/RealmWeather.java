package com.yeyito.littlechemistry.dimension;

import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.level.ServerLevel;

/**
 * Weather of realm levels. A realm never advances the shared weather clock (vanilla would let every open-sky level
 * count the overworld's rain timers down once more per tick); it follows the overworld's weather, or holds its own
 * fixed weather ({@link DynamicRealmRules#weather}), which any level with rules may also have.
 */
public final class RealmWeather {
	private static final float STEP = 0.01F;

	private RealmWeather() {
	}

	/** Runs instead of the vanilla weather cycle for realms and fixed-weather levels; false leaves vanilla to it. */
	public static boolean tick(ServerLevel level) {
		int fixed = RealmRulesEngine.fixedWeather(level);
		boolean realm = DynamicDimensions.isRealm(level);
		if (fixed < 0 && !realm) return false;
		if (!level.canHaveWeather()) return true;
		float rainTarget;
		float thunderTarget;
		if (fixed >= 0) {
			rainTarget = fixed >= 1 ? 1F : 0F;
			thunderTarget = fixed == 2 ? 1F : 0F;
		} else {
			var weather = level.getServer().getWeatherData();
			rainTarget = weather.isRaining() ? 1F : 0F;
			thunderTarget = weather.isThundering() ? 1F : 0F;
		}
		boolean wasRaining = level.isRaining();
		float rain = level.getRainLevel(1F);
		float thunder = level.getThunderLevel(1F);
		float nextRain = approach(rain, rainTarget);
		float nextThunder = approach(thunder, thunderTarget);
		var players = level.getServer().getPlayerList();
		if (nextRain != rain) {
			level.setRainLevel(nextRain);
			players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, nextRain), level.dimension());
		}
		if (nextThunder != thunder) {
			level.setThunderLevel(nextThunder);
			players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, nextThunder), level.dimension());
		}
		if (wasRaining != level.isRaining()) {
			players.broadcastAll(new ClientboundGameEventPacket(wasRaining ? ClientboundGameEventPacket.STOP_RAINING
					: ClientboundGameEventPacket.START_RAINING, 0F), level.dimension());
		}
		return true;
	}

	private static float approach(float value, float target) {
		if (value < target) return Math.min(target, value + STEP);
		if (value > target) return Math.max(target, value - STEP);
		return value;
	}
}
