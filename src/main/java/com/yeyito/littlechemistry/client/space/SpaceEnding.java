package com.yeyito.littlechemistry.client.space;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.network.SpaceEndingPayload;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import com.yeyito.littlechemistry.space.SpaceCredits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;

import java.util.List;

/**
 * The ending, played once when a player first reaches space: the HUD and hand step aside for the whole ending, "Space"
 * fades in over the planet, the view settles toward it, then credits roll up the right side to original ambient music.
 * The player keeps control throughout (moving the view hands the camera back at once) and opening the pause menu skips
 * it; either way the HUD comes back when it ends.
 */
public final class SpaceEnding {
	public static final SoundEvent MUSIC = SoundEvent.createVariableRangeEvent(LittleChemistry.id("music.space"));
	private static final double MUSIC_AT = 0.8;
	private static final double TITLE_IN = 1.2, TITLE_HOLD = 4.5, TITLE_OUT = 7.5;
	private static final double CREDITS_AT = 8.0;
	private static final double CREDITS_SPEED = 13.0; // GUI pixels per second
	private static final double SETTLE_SECONDS = 7.0;
	private static final float SETTLE_PITCH = 38.0F;

	private static boolean active;
	private static long startMillis;
	private static List<SpaceCredits.Line> lines = List.of();
	private static int creditsHeight;
	private static boolean hidHud;
	private static boolean cameraFree;
	private static float lastPitch;
	private static Music music;
	private static double endAt;

	private SpaceEnding() {
	}

	public static boolean active() {
		return active;
	}

	public static void start(Minecraft minecraft, SpaceEndingPayload payload) {
		if (active) stop(minecraft);
		active = true;
		startMillis = Util.getMillis();
		lines = SpaceCredits.lines(payload.inventions(), payload.totalInventions());
		creditsHeight = 0;
		for (SpaceCredits.Line line : lines) creditsHeight += lineHeight(line.style());
		hidHud = false;
		if (!minecraft.gui.hud.isHidden()) {
			minecraft.gui.hud.toggle();
			hidHud = true;
		}
		cameraFree = minecraft.player == null || !SpaceAltitude.inSpace(minecraft.player.getY());
		lastPitch = minecraft.player == null ? 0 : minecraft.player.getXRot();
		minecraft.getMusicManager().stopPlaying();
		music = null;
		endAt = Double.MAX_VALUE;
	}

	private static double elapsed() {
		return (Util.getMillis() - startMillis) / 1000.0;
	}

	public static void tick(Minecraft minecraft) {
		if (!active) return;
		if (minecraft.player == null || minecraft.level == null || minecraft.gui.screen() instanceof PauseScreen) {
			stop(minecraft);
			return;
		}
		double time = elapsed();
		if (music == null && time >= MUSIC_AT) {
			music = new Music();
			minecraft.getSoundManager().play(music);
		}
		if (!cameraFree) settleCamera(minecraft, time);
		double creditsEnd = CREDITS_AT + (creditsHeight + minecraft.getWindow().getGuiScaledHeight()) / CREDITS_SPEED;
		if (endAt == Double.MAX_VALUE && time >= creditsEnd) endAt = time;
		// The panel fades for three seconds after the last line leaves; the HUD returns once it is gone.
		if (time >= creditsEnd + 3.5) stop(minecraft);
	}

	/** Eases the view down toward the planet; any mouse movement by the player ends it. */
	private static void settleCamera(Minecraft minecraft, double time) {
		var player = minecraft.player;
		if (Math.abs(player.getXRot() - lastPitch) > 0.05F || time > SETTLE_SECONDS) {
			cameraFree = true;
			return;
		}
		double progress = time / SETTLE_SECONDS;
		float ease = (float) (0.02 + 0.05 * Math.sin(Math.PI * progress));
		float pitch = Mth.lerp(ease, player.getXRot(), SETTLE_PITCH);
		player.setXRot(pitch);
		lastPitch = pitch;
	}

	private static void restoreHud(Minecraft minecraft) {
		if (hidHud && minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
		hidHud = false;
	}

	public static void stop(Minecraft minecraft) {
		if (!active) return;
		active = false;
		restoreHud(minecraft);
		if (music != null) music.fadeOut();
		music = null;
	}

	public static void draw(GuiGraphicsExtractor graphics) {
		if (!active) return;
		Minecraft minecraft = Minecraft.getInstance();
		double time = elapsed();
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();

		float title = (float) (time < TITLE_IN ? 0 : time < TITLE_IN + 2.0 ? (time - TITLE_IN) / 2.0
				: time < TITLE_OUT ? 1 : Math.max(0, 1 - (time - TITLE_OUT) / 2.0));
		if (time < TITLE_OUT + 2.0) drawTitle(graphics, minecraft, width, height, smooth(title));

		if (time < CREDITS_AT) return;
		double scroll = (time - CREDITS_AT) * CREDITS_SPEED;
		float panel = (float) Math.min(1.0, (time - CREDITS_AT) / 3.0);
		if (endAt != Double.MAX_VALUE) panel *= (float) Math.max(0.0, 1.0 - (time - endAt) / 3.0);
		int columnCenter = width - Math.min(150, width / 4);
		drawPanel(graphics, width, height, columnCenter, panel);
		double y = height - scroll;
		for (SpaceCredits.Line line : lines) {
			int lineHeight = lineHeight(line.style());
			int top = (int) Math.round(y);
			y += lineHeight;
			if (line.style() == SpaceCredits.Style.GAP || top > height || top + lineHeight < 0) continue;
			float edge = (float) Math.min(1.0, Math.min((top - 12) / 40.0, (height - 12 - top) / 40.0));
			if (edge <= 0) continue;
			drawLine(graphics, minecraft, line, columnCenter, top, edge);
		}
	}

	private static void drawTitle(GuiGraphicsExtractor graphics, Minecraft minecraft, int width, int height, float alpha) {
		if (alpha <= 0.01F) return;
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(width / 2.0F, height * 0.30F);
		pose.scale(4.0F, 4.0F);
		graphics.text(minecraft.font, "Space", -minecraft.font.width("Space") / 2, -4, argb(alpha, 0xFFFFFF), false);
		pose.popMatrix();
	}

	/** A soft darkening behind the credits so they read over a bright planet. */
	private static void drawPanel(GuiGraphicsExtractor graphics, int width, int height, int columnCenter, float alpha) {
		if (alpha <= 0.01F) return;
		int start = Math.max(0, columnCenter - 150);
		int ramp = Math.max(1, (int) ((width - start) * 0.45));
		// One column per GUI pixel along the ramp, so the edge has no visible steps.
		for (int x = start; x < start + ramp; x++) {
			float shade = (float) Math.sin(Math.PI * 0.5 * (x - start + 0.5) / ramp);
			graphics.fill(x, 0, x + 1, height, argb(alpha * shade * 0.38F, 0x000000));
		}
		graphics.fill(start + ramp, 0, width, height, argb(alpha * 0.38F, 0x000000));
	}

	private static void drawLine(GuiGraphicsExtractor graphics, Minecraft minecraft, SpaceCredits.Line line,
			int centerX, int top, float alpha) {
		var font = minecraft.font;
		switch (line.style()) {
			case TITLE -> {
				var pose = graphics.pose();
				pose.pushMatrix();
				pose.translate(centerX, top);
				pose.scale(2.0F, 2.0F);
				graphics.centeredText(font, line.text(), 0, 0, argb(alpha, 0xFFF2D8));
				pose.popMatrix();
			}
			case SUBTITLE -> graphics.centeredText(font, line.text(), centerX, top, argb(alpha, 0xC9CFE0));
			case HEADER -> graphics.centeredText(font, line.text(), centerX, top, argb(alpha * 0.85F, 0x9AA6C8));
			case NAME -> graphics.centeredText(font, line.text(), centerX, top, argb(alpha, 0xFFFFFF));
			case INVENTOR, NOTE -> graphics.centeredText(font, line.text(), centerX, top, argb(alpha * 0.8F, 0x8F9AB5));
			case GAP -> {
			}
		}
	}

	private static int lineHeight(SpaceCredits.Style style) {
		return switch (style) {
			case TITLE -> 24;
			case SUBTITLE -> 14;
			case HEADER -> 14;
			case NAME -> 11;
			case INVENTOR -> 15;
			case NOTE -> 12;
			case GAP -> 16;
		};
	}

	private static float smooth(float x) {
		x = Math.clamp(x, 0.0F, 1.0F);
		return x * x * (3 - 2 * x);
	}

	private static int argb(float alpha, int rgb) {
		return ((int) (Math.clamp(alpha, 0.0F, 1.0F) * 255) << 24) | rgb;
	}

	/** The ending's music, as music volume, centred on the listener, with a gentle fade out when skipped or done. */
	private static final class Music extends AbstractTickableSoundInstance {
		private int fadeTicks = -1;

		Music() {
			super(MUSIC, SoundSource.MUSIC, RandomSource.create());
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
			this.looping = false;
			this.volume = 1.0F;
		}

		void fadeOut() {
			if (fadeTicks < 0) fadeTicks = 40;
		}

		@Override
		public void tick() {
			if (fadeTicks < 0) return;
			fadeTicks--;
			volume = Math.max(0.0F, fadeTicks / 40.0F);
			if (fadeTicks <= 0) stop();
		}
	}
}
