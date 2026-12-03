package com.yeyito.littlechemistry.client.space;

import com.yeyito.littlechemistry.space.SkyPalette;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import net.minecraft.client.Minecraft;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Bends the camera's sky attributes with altitude (see {@link SkyPalette}): every vanilla consumer of sky colour, fog,
 * stars, sunset glow, and clouds follows the climb without its own patch. Only the main camera's probe is touched.
 */
public final class SpaceAtmosphere {
	private SpaceAtmosphere() {
	}

	@SuppressWarnings("unchecked")
	public static <V> V modify(EnvironmentAttributeProbe probe, EnvironmentAttribute<V> attribute, V value) {
		if (value == null) return null;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameRenderer == null || minecraft.gameRenderer.mainCamera().attributeProbe() != probe) return value;
		double y = SpaceSkyRenderer.cameraY();
		if (!(y > SpaceAltitude.ATMOSPHERE_START_Y)) return value;
		double t = SpaceAltitude.progress(y);
		if (attribute == EnvironmentAttributes.SKY_COLOR && value instanceof Vector3fc color) {
			float[] c = SkyPalette.sky(color.x(), color.y(), color.z(), t);
			return (V) new Vector3f(c[0], c[1], c[2]);
		}
		if (attribute == EnvironmentAttributes.FOG_COLOR && value instanceof Vector3fc color) {
			float[] c = SkyPalette.fog(color.x(), color.y(), color.z(), t);
			return (V) new Vector3f(c[0], c[1], c[2]);
		}
		if (attribute == EnvironmentAttributes.STAR_BRIGHTNESS && value instanceof Float brightness) {
			return (V) Float.valueOf(SkyPalette.starBrightness(brightness, t));
		}
		if (attribute == EnvironmentAttributes.SUNRISE_SUNSET_COLOR && value instanceof Vector4fc color) {
			return (V) new Vector4f(color.x(), color.y(), color.z(), SkyPalette.sunsetAlpha(color.w(), t));
		}
		if (attribute == EnvironmentAttributes.CLOUD_COLOR && value instanceof Vector4fc color) {
			return (V) new Vector4f(color.x(), color.y(), color.z(), SkyPalette.cloudAlpha(color.w(), y));
		}
		return value;
	}
}
