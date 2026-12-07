package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.screen.ScreenBinding;
import com.yeyito.littlechemistry.screen.ScreenHost;
import com.yeyito.littlechemistry.screen.Screens;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * One event of a generated screen for {@link ScreenBehavior#screenAction}. {@link #action()} is {@code open},
 * {@code close}, {@code click} (button), {@code change} (slider: {@link #number()}; toggle: 1 or 0), {@code submit}
 * (text field: {@link #text()}), or {@code select} (list: row index in {@link #number()}, row text in {@link #text()}).
 * {@code get*}/{@code set*} read and write the host's {@code state:} values, which every widget and display bound to
 * them shows at once.
 */
public final class DynamicScreenContext {
	private final ScreenHost host;
	private final ServerPlayer player;
	private final String screen;
	private final String widget;
	private final String action;
	private final double number;
	private final String text;

	public DynamicScreenContext(ScreenHost host, ServerPlayer player, String screen, String widget, String action,
			double number, String text) {
		this.host = host;
		this.player = player;
		this.screen = screen;
		this.widget = widget;
		this.action = action;
		this.number = number;
		this.text = text == null ? "" : text;
	}

	public ServerLevel level() { return host.level(); }
	public ServerPlayer player() { return player; }
	public DynamicContentDefinition definition() { return host.definition(); }
	/** The screen id ({@code workstation} for a workstation's own screen). */
	public String screen() { return screen; }
	/** The widget id, or "" for open/close. */
	public String widget() { return widget; }
	public String action() { return action; }
	public double number() { return number; }
	public String text() { return text; }

	/** The placed block the screen is open on, or null. */
	public @Nullable BlockPos blockPos() {
		return host instanceof ScreenHost.Block block ? block.position() : null;
	}

	/** The entity the screen is open on, or null. */
	public @Nullable Entity entity() {
		return host instanceof ScreenHost.EntityHost entity ? entity.entity() : null;
	}

	/** The stack the screen is open on (item use), or empty. */
	public ItemStack stack() {
		return host instanceof ScreenHost.Item item ? item.stack() : ItemStack.EMPTY;
	}

	public @Nullable InteractionHand hand() {
		return host instanceof ScreenHost.Item item ? item.hand() : null;
	}

	/** The workstation's context when this is a workstation's own screen or a screen on a workstation block. */
	public @Nullable DynamicWorkstationContext workstation() {
		if (host instanceof ScreenHost.Block block
				&& block.level().getBlockEntity(block.position()) instanceof DynamicBlockEntity entity
				&& entity.isWorkstation()) {
			return entity.workstationContext();
		}
		return null;
	}

	public String getString(String key, String fallback) {
		String value = host.state(key);
		return value == null ? fallback : value;
	}

	public double getDouble(String key, double fallback) {
		double value = ScreenBinding.number(host.state(key));
		return Double.isNaN(value) ? fallback : value;
	}

	public int getInt(String key, int fallback) {
		double value = ScreenBinding.number(host.state(key));
		return Double.isNaN(value) ? fallback : (int) Math.round(value);
	}

	public boolean getBoolean(String key, boolean fallback) {
		String value = host.state(key);
		return value == null ? fallback : ScreenBinding.truthy(value);
	}

	public void setString(String key, String value) { host.setState(key, value); }
	public void setDouble(String key, double value) { host.setState(key, ScreenBinding.raw(value)); }
	public void setInt(String key, int value) { host.setState(key, Integer.toString(value)); }
	public void setBoolean(String key, boolean value) { host.setState(key, value ? "1" : "0"); }

	/** Closes the screen for this player. */
	public void close() {
		player.closeContainer();
	}

	/** Replaces the open screen with another of this content's screens on the same host. */
	public void open(String screenId) {
		Screens.openOn(player, host, screenId);
	}
}
