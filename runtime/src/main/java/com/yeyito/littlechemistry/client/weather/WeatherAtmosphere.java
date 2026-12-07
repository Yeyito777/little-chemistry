package com.yeyito.littlechemistry.client.weather;

import com.yeyito.littlechemistry.weather.DynamicSkyTint;
import net.minecraft.client.Minecraft;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Bends the main camera's environment attributes by every running weather event's sky tint, weighted by how strongly
 * it reaches the camera: sky, fog colour and distance, clouds, stars, daylight, and the colour of sky light. Every
 * vanilla consumer (sky disc, fog, clouds, lightmap) follows without its own patch.
 */
public final class WeatherAtmosphere {
	private WeatherAtmosphere() {
	}

	@SuppressWarnings("unchecked")
	public static <V> V modify(EnvironmentAttributeProbe probe, EnvironmentAttribute<V> attribute, V value) {
		if (value == null) return null;
		WeatherClient.Frame frame = WeatherClient.frame();
		if (frame.layers().isEmpty() && frame.flash() <= 0) return value;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameRenderer == null || minecraft.gameRenderer.mainCamera().attributeProbe() != probe) return value;
		if (attribute == EnvironmentAttributes.SKY_COLOR && value instanceof Vector3fc color) {
			Vector3f result = new Vector3f(color);
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky != null) lerp(result, sky.skyColor(), layer.weight() * sky.skyStrength());
			}
			if (frame.flash() > 0) lerp(result, frame.flashColor(), frame.flash() * 0.7F);
			return (V) result;
		}
		if (attribute == EnvironmentAttributes.FOG_COLOR && value instanceof Vector3fc color) {
			Vector3f result = new Vector3f(color);
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky != null) lerp(result, sky.fogColor(), layer.weight() * sky.fogStrength());
			}
			if (frame.flash() > 0) lerp(result, frame.flashColor(), frame.flash() * 0.4F);
			return (V) result;
		}
		if ((attribute == EnvironmentAttributes.FOG_END_DISTANCE || attribute == EnvironmentAttributes.FOG_START_DISTANCE
				|| attribute == EnvironmentAttributes.SKY_FOG_END_DISTANCE
				|| attribute == EnvironmentAttributes.CLOUD_FOG_END_DISTANCE) && value instanceof Float distance) {
			float result = distance;
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky == null || sky.fogDistance() <= 0) continue;
				float target;
				if (attribute == EnvironmentAttributes.FOG_START_DISTANCE) target = Math.min(result, sky.fogDistance() * 0.1F);
				else if (attribute == EnvironmentAttributes.FOG_END_DISTANCE) target = Math.min(result, sky.fogDistance());
				else target = Math.min(result, sky.fogDistance() * 1.5F);
				result += (target - result) * layer.weight();
			}
			return (V) Float.valueOf(result);
		}
		if (attribute == EnvironmentAttributes.CLOUD_COLOR && value instanceof Vector4fc color) {
			Vector3f rgb = new Vector3f(color.x(), color.y(), color.z());
			float alpha = color.w();
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky == null) continue;
				lerp(rgb, sky.cloudColor(), layer.weight() * sky.cloudStrength());
				alpha *= 1 + (sky.cloudOpacity() - 1) * layer.weight();
			}
			return (V) new Vector4f(rgb, alpha);
		}
		if (attribute == EnvironmentAttributes.STAR_BRIGHTNESS && value instanceof Float brightness) {
			float result = brightness;
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky != null && sky.stars() >= 0) result += (sky.stars() - result) * layer.weight();
			}
			return (V) Float.valueOf(result);
		}
		if (attribute == EnvironmentAttributes.SKY_LIGHT_FACTOR && value instanceof Float factor) {
			float result = factor;
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky != null) result *= 1 + (sky.light() - 1) * layer.weight();
			}
			if (frame.flash() > 0) result = Math.max(result, frame.flash());
			return (V) Float.valueOf(Math.clamp(result, 0F, 1F));
		}
		if (attribute == EnvironmentAttributes.SKY_LIGHT_COLOR && value instanceof Vector3fc color) {
			Vector3f result = new Vector3f(color);
			for (WeatherClient.Layer layer : frame.layers()) {
				DynamicSkyTint sky = layer.event().sky();
				if (sky != null) lerp(result, sky.lightColor(), layer.weight() * sky.lightStrength());
			}
			return (V) result;
		}
		return value;
	}

	/** Product of every layer's star tint. */
	public static Vector4f starTint() {
		Vector4f tint = new Vector4f(1, 1, 1, 1);
		for (WeatherClient.Layer layer : WeatherClient.frame().layers()) {
			DynamicSkyTint sky = layer.event().sky();
			if (sky != null) multiply(tint, sky.starColor(), layer.weight());
		}
		return tint;
	}

	/** Sun tint (rgb) and visibility (w). */
	public static Vector4f sunTint() {
		Vector4f tint = new Vector4f(1, 1, 1, 1);
		for (WeatherClient.Layer layer : WeatherClient.frame().layers()) {
			DynamicSkyTint sky = layer.event().sky();
			if (sky == null) continue;
			multiply(tint, sky.sunColor(), layer.weight());
			tint.w *= 1 + (sky.sunAlpha() - 1) * layer.weight();
		}
		return tint;
	}

	/** Moon tint (rgb) and visibility (w). */
	public static Vector4f moonTint() {
		Vector4f tint = new Vector4f(1, 1, 1, 1);
		for (WeatherClient.Layer layer : WeatherClient.frame().layers()) {
			DynamicSkyTint sky = layer.event().sky();
			if (sky == null) continue;
			multiply(tint, sky.moonColor(), layer.weight());
			tint.w *= 1 + (sky.moonAlpha() - 1) * layer.weight();
		}
		return tint;
	}

	public static float moonScale() {
		float scale = 1;
		for (WeatherClient.Layer layer : WeatherClient.frame().layers()) {
			DynamicSkyTint sky = layer.event().sky();
			if (sky != null) scale *= 1 + (sky.moonScale() - 1) * layer.weight();
		}
		return scale;
	}

	static void lerp(Vector3f color, int rgb, float t) {
		if (t <= 0) return;
		t = Math.min(1, t);
		color.x += (((rgb >> 16) & 255) / 255F - color.x) * t;
		color.y += (((rgb >> 8) & 255) / 255F - color.y) * t;
		color.z += ((rgb & 255) / 255F - color.z) * t;
	}

	private static void multiply(Vector4f tint, int rgb, float t) {
		t = Math.clamp(t, 0, 1);
		tint.x *= 1 + (((rgb >> 16) & 255) / 255F - 1) * t;
		tint.y *= 1 + (((rgb >> 8) & 255) / 255F - 1) * t;
		tint.z *= 1 + ((rgb & 255) / 255F - 1) * t;
	}
}
