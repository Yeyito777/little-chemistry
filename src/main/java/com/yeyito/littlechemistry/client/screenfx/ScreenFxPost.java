package com.yeyito.littlechemistry.client.screenfx;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;

/**
 * The world-view half of screen effects: one post chain ({@code little_chemistry:screen_fx}: two box-blur passes and a
 * distortion/aberration/grade pass) requested only on frames that need it, fed through the {@code LcScreenFx} uniform
 * block (Grade = saturation, contrast, brightness, aberration; Wobble = distortion, speed, time, blur radius).
 */
public final class ScreenFxPost {
	public static final Identifier ID = LittleChemistry.id("screen_fx");
	public static final String UNIFORM_BLOCK = "LcScreenFx";
	public static final int UNIFORM_SIZE = 32;
	private static volatile ScreenFxMixer.Frame written = ScreenFxMixer.Frame.NEUTRAL;

	private ScreenFxPost() {
	}

	public static void request(GameRenderer renderer, ScreenFxMixer.Frame frame) {
		written = frame;
		if (frame.needsPost()) renderer.getRequestedPostEffects().add(ID);
	}

	public static void write(ByteBuffer buffer) {
		ScreenFxMixer.Frame frame = written;
		float time = (float) (ScreenFxClient.now() % 1000.0);
		Std140Builder.intoBuffer(buffer)
				.putVec4(frame.saturation(), frame.contrast(), frame.brightness(), frame.aberration())
				.putVec4(frame.distortion(), frame.distortionSpeed(), time, frame.blur());
	}
}
