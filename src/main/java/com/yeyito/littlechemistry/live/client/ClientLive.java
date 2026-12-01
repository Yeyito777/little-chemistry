package com.yeyito.littlechemistry.live.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.CompoundTag;

import java.util.function.Consumer;

/** Client-side registrations of a live feature; all are removed when the feature is disabled. */
public interface ClientLive {
	/** Runs at the end of every client tick. */
	void onTick(Consumer<Minecraft> handler);

	/**
	 * Runs once each time the key goes down while the player is in the world with no screen open.
	 * Minecraft 26.3 reads keys through SDL: use {@code com.mojang.blaze3d.platform.InputConstants.KEY_*} constants
	 * (SDL scancodes, for example {@code InputConstants.KEY_R}), never GLFW key codes.
	 */
	void onKeyPress(int key, Runnable handler);

	/** True while the key is held (and no screen is open). Same {@code InputConstants.KEY_*} codes. */
	boolean isKeyDown(int key);

	/** Draws on the HUD every frame, after the vanilla HUD. */
	void hud(HudDrawer drawer);

	/** Sends to this feature's {@code Live.onClientMessage(channel, …)} handler on the server. */
	void sendToServer(String channel, CompoundTag message);

	/** Receives {@code Live.sendToClient}/{@code sendToAllClients} messages for this feature. */
	void onServerMessage(String channel, Consumer<CompoundTag> handler);

	@FunctionalInterface
	interface HudDrawer {
		void draw(GuiGraphicsExtractor graphics, DeltaTracker delta);
	}
}
