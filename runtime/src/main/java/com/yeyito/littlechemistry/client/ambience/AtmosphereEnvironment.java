package com.yeyito.littlechemistry.client.ambience;

import com.yeyito.littlechemistry.ambience.AtmosphereLook;
import com.yeyito.littlechemistry.ambience.AtmosphereMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.sounds.Music;
import net.minecraft.world.attribute.BackgroundMusic;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Bends the main camera's environment attributes and the lightmap by the dimension's look, weighted by its fade, and
 * picks the music. Every vanilla consumer (sky, fog, clouds, stars, lightmap, music manager) follows without patches.
 */
public final class AtmosphereEnvironment {
	private AtmosphereEnvironment() {
	}

	@SuppressWarnings("unchecked")
	public static <V> V modify(EnvironmentAttributeProbe probe, EnvironmentAttribute<V> attribute, V value) {
		if (value == null) return null;
		boolean musicAttribute = attribute == EnvironmentAttributes.BACKGROUND_MUSIC
				|| attribute == EnvironmentAttributes.MUSIC_VOLUME;
		float weight = AtmosphereClient.lookWeight();
		if (weight <= 0 && !musicAttribute) return value;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameRenderer == null || minecraft.gameRenderer.mainCamera().attributeProbe() != probe) return value;
		AtmosphereLook look = AtmosphereClient.look();
		if (attribute == EnvironmentAttributes.BACKGROUND_MUSIC) {
			AtmosphereMusic music = AtmosphereClient.music();
			if (music == null) return value;
			if (music.silent()) return (V) BackgroundMusic.EMPTY;
			Music own = AtmosphereClient.musicOverride();
			return own == null ? value : (V) new BackgroundMusic(own);
		}
		if (attribute == EnvironmentAttributes.MUSIC_VOLUME && value instanceof Float volume) {
			AtmosphereMusic music = AtmosphereClient.music();
			float scale = music == null ? 1 : music.volume();
			float duck = AtmosphereClient.duck();
			if (scale == 1 && duck <= 0) return value;
			return (V) Float.valueOf(volume * scale * (1 - 0.7F * duck));
		}
		if (attribute == EnvironmentAttributes.FOG_COLOR && value instanceof Vector3fc color && look.fogColor() >= 0) {
			return (V) lerp(new Vector3f(color), look.fogColor(), weight);
		}
		if (look.fogEnd() > 0 && value instanceof Float distance) {
			float target = Float.NaN;
			if (attribute == EnvironmentAttributes.FOG_END_DISTANCE) target = Math.min(distance, look.fogEnd());
			else if (attribute == EnvironmentAttributes.FOG_START_DISTANCE) target = Math.min(distance, look.fogStart());
			else if (attribute == EnvironmentAttributes.CLOUD_FOG_END_DISTANCE) target = Math.min(distance, look.fogEnd() * 1.5F);
			else if (attribute == EnvironmentAttributes.SKY_FOG_END_DISTANCE) {
				target = Math.min(distance, look.sky() == AtmosphereLook.Sky.FOG ? 0 : look.fogEnd() * 1.5F);
			}
			if (!Float.isNaN(target)) return (V) Float.valueOf(distance + (target - distance) * weight);
		}
		if (attribute == EnvironmentAttributes.SKY_COLOR && value instanceof Vector3fc color) {
			int rgb = switch (look.sky()) {
				case FOG -> look.fogColor() >= 0 ? look.fogColor() : rgb(probe.getValue(EnvironmentAttributes.FOG_COLOR, 1));
				case COLOR -> look.skyColor();
				case VANILLA -> look.skyColor();
			};
			return rgb < 0 ? value : (V) lerp(new Vector3f(color), rgb, weight);
		}
		boolean bodiesHidden = look.sky() != AtmosphereLook.Sky.VANILLA;
		if (attribute == EnvironmentAttributes.CLOUD_COLOR && value instanceof Vector4fc color && !look.clouds()) {
			return (V) new Vector4f(color.x(), color.y(), color.z(), color.w() * (1 - weight));
		}
		if (attribute == EnvironmentAttributes.SUNRISE_SUNSET_COLOR && value instanceof Vector4fc color && bodiesHidden) {
			return (V) new Vector4f(color.x(), color.y(), color.z(), color.w() * (1 - weight));
		}
		if (attribute == EnvironmentAttributes.STAR_BRIGHTNESS && value instanceof Float stars && bodiesHidden) {
			return (V) Float.valueOf(stars * (1 - weight));
		}
		if (attribute == EnvironmentAttributes.SKY_LIGHT_FACTOR && value instanceof Float factor && look.skyLight() != 1) {
			return (V) Float.valueOf(factor * (1 + (look.skyLight() - 1) * weight));
		}
		if (attribute == EnvironmentAttributes.AMBIENT_LIGHT_COLOR && value instanceof Vector3fc color && look.ambient() >= 0) {
			float a = look.ambient();
			return (V) new Vector3f(color.x() + (a - color.x()) * weight, color.y() + (a - color.y()) * weight,
					color.z() + (a - color.z()) * weight);
		}
		return value;
	}

	/** Whether the biome's own ambient loop, mood, and additions should play here. */
	public static boolean vanillaAmbience() {
		return AtmosphereClient.vanillaAmbience();
	}

	/** Sun and moon visibility multiplier (1 = vanilla). */
	public static float celestialAlpha() {
		float weight = AtmosphereClient.lookWeight();
		if (weight <= 0 || AtmosphereClient.look().sky() == AtmosphereLook.Sky.VANILLA) return 1;
		return 1 - weight;
	}

	/** After vanilla filled the lightmap inputs: block light, crushed blacks, and the Brightness clamp. */
	public static void lightmap(LightmapRenderState state) {
		float weight = AtmosphereClient.lookWeight();
		if (weight <= 0 || !state.needsUpdate) return;
		AtmosphereLook look = AtmosphereClient.look();
		if (look.blockLight() != 1) state.blockFactor *= 1 + (look.blockLight() - 1) * weight;
		if (look.crush() > 0) state.darknessEffectScale += look.crush() * weight;
		if (look.gammaMin() > 0 || look.gammaMax() < 1) {
			float clamped = Math.max(look.gammaMin(), Math.min(look.gammaMax(), state.brightness));
			state.brightness += (clamped - state.brightness) * weight;
		}
	}

	private static Vector3f lerp(Vector3f color, int rgb, float weight) {
		return color.lerp(new Vector3f(((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F), weight);
	}

	private static int rgb(Vector3fc color) {
		return Math.round(Math.clamp(color.x(), 0, 1) * 255) << 16 | Math.round(Math.clamp(color.y(), 0, 1) * 255) << 8
				| Math.round(Math.clamp(color.z(), 0, 1) * 255);
	}
}
