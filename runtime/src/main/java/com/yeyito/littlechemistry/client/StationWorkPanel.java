package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.station.StationWork;
import com.yeyito.littlechemistry.station.StationWorkMenu;
import com.yeyito.littlechemistry.station.StationWorkMode;
import com.yeyito.littlechemistry.station.StationWorkStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A plain work strip for any {@link StationWorkMenu} screen: a progress bar, one status line, and for a MANUAL station
 * a crank to hold. Hosts with their own screen art draw their own and only reuse {@link #pressCrank}/{@link #releaseCrank}.
 */
public final class StationWorkPanel {
	public static final int WIDTH = 74;
	public static final int HEIGHT = 30;
	private final int containerId;
	private boolean cranking;
	private int x;
	private int y;
	private float spin;

	public StationWorkPanel(int containerId) {
		this.containerId = containerId;
	}

	public void render(GuiGraphicsExtractor graphics, Font font, @Nullable StationWorkStatus status, int left, int top,
			int mouseX, int mouseY) {
		x = left;
		y = top;
		if (status == null || status.state() == StationWork.State.IDLE && status.total() == 0) return;
		graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xC0101010);
		graphics.outline(x, y, WIDTH, HEIGHT, 0xFF505050);
		int barX = x + (manual(status) ? 22 : 3);
		int barWidth = x + WIDTH - 3 - barX;
		graphics.fill(barX, y + 4, barX + barWidth, y + 10, 0xFF303030);
		int filled = Math.round(barWidth * status.fraction());
		int color = switch (status.state()) {
			case DONE -> 0xFF5FD35F;
			case NO_POWER, OVER_CAP -> 0xFFD35F5F;
			default -> 0xFFE0B040;
		};
		if (filled > 0) graphics.fill(barX, y + 4, barX + filled, y + 10, color);
		graphics.text(font, Component.literal(line(status)), barX, y + 14, 0xFFE0E0E0, false);
		if (manual(status)) {
			boolean hover = overCrank(mouseX, mouseY);
			graphics.fill(x + 3, y + 3, x + 19, y + 19, cranking ? 0xFF8A6A30 : hover ? 0xFF6A5A40 : 0xFF4A4030);
			if (cranking) spin += 0.35f;
			int cx = x + 11;
			int cy = y + 11;
			int dx = Math.round((float) Math.cos(spin) * 6);
			int dy = Math.round((float) Math.sin(spin) * 6);
			graphics.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFFFFFF);
			graphics.fill(Math.min(cx, cx + dx) , Math.min(cy, cy + dy), Math.max(cx, cx + dx) + 1,
					Math.max(cy, cy + dy) + 1, 0xFFD0D0D0);
			graphics.fill(cx + dx - 1, cy + dy - 1, cx + dx + 2, cy + dy + 2, 0xFFFFE080);
		}
	}

	private static boolean manual(StationWorkStatus status) {
		return status.mode() == StationWorkMode.MANUAL && status.state() != StationWork.State.OVER_CAP;
	}

	static String line(StationWorkStatus status) {
		int percent = Math.round(status.fraction() * 100);
		return switch (status.state()) {
			case IDLE -> "";
			case WAITING_FOR_WORK -> "Hold to crank " + percent + "%";
			case WORKING -> "Working " + percent + "%";
			case NO_POWER -> "No power " + percent + "%";
			case DONE -> "Ready";
			case OVER_CAP -> status.requiredTier() >= 0 ? "Needs tier " + status.requiredTier() : "Too deep";
		};
	}

	private boolean overCrank(double mouseX, double mouseY) {
		return mouseX >= x + 3 && mouseX < x + 19 && mouseY >= y + 3 && mouseY < y + 19;
	}

	/** Mouse down: starts cranking when over the crank of a MANUAL station. */
	public boolean mouseClicked(double mouseX, double mouseY, @Nullable StationWorkStatus status) {
		if (status == null || !manual(status) || !overCrank(mouseX, mouseY)) return false;
		pressCrank();
		return true;
	}

	public boolean mouseReleased() {
		if (!cranking) return false;
		releaseCrank();
		return true;
	}

	public void pressCrank() {
		cranking = true;
		send(StationWorkMenu.CRANK_START_BUTTON);
	}

	public void releaseCrank() {
		if (!cranking) return;
		cranking = false;
		send(StationWorkMenu.CRANK_STOP_BUTTON);
	}

	private void send(int button) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(containerId, button);
	}
}
