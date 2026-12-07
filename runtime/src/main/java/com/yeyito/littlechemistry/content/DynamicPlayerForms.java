package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.player.ActiveForm;
import com.yeyito.littlechemistry.player.PlayerFormData;
import com.yeyito.littlechemistry.player.PlayerFormRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Behavior-side control of player forms ({@link DynamicPlayerForm}). Grants and states are saved with the player and
 * synced to every client watching them; call the mutators on the server. {@code content} is the definition's name
 * ({@code context.definition().name()}, {@code live.name()}).
 */
public final class DynamicPlayerForms {
	private DynamicPlayerForms() {
	}

	/**
	 * Puts {@code content}'s form (trigger {@code granted}) on the player for {@code ticks} (20 per second), or until
	 * {@link #revoke} when {@code ticks <= 0}. Granting again restarts it, and its {@code form_time}.
	 */
	public static void grant(ServerPlayer player, String content, int ticks) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(content);
		if (definition == null || definition.playerForm() == null) {
			throw new IllegalArgumentException("No player form is defined by content '" + content + "'");
		}
		if (!definition.playerForm().triggers().contains(DynamicPlayerTrigger.GRANTED)) {
			throw new IllegalArgumentException("The player form of '" + content + "' has no granted trigger");
		}
		long now = player.level().getGameTime();
		PlayerFormData data = PlayerFormRuntime.data(player);
		player.setAttached(PlayerFormData.TYPE, data.withGrant(content, now, ticks <= 0 ? -1 : now + ticks));
	}

	public static void grant(ServerPlayer player, DynamicContentDefinition definition, int ticks) {
		grant(player, definition.name(), ticks);
	}

	/** Ends a grant; true when there was one. Equipment-triggered forms end when the equipment does. */
	public static boolean revoke(ServerPlayer player, String content) {
		PlayerFormData data = PlayerFormRuntime.data(player);
		PlayerFormData next = data.withoutGrants(grant -> grant.content().equals(content));
		if (next == data) return false;
		player.setAttached(PlayerFormData.TYPE, next);
		return true;
	}

	/** Ends every grant on the player. */
	public static void revokeAll(ServerPlayer player) {
		PlayerFormData data = PlayerFormRuntime.data(player);
		if (!data.grants().isEmpty()) player.setAttached(PlayerFormData.TYPE, data.withoutGrants(grant -> true));
	}

	/** Whether {@code content}'s form is on the player now (granted or by equipment), on either side. */
	public static boolean isActive(Player player, String content) {
		for (ActiveForm form : PlayerFormRuntime.state(player).active()) if (form.name().equals(content)) return true;
		return false;
	}

	/** Ticks left on a grant: -1 until revoked, 0 when not granted. */
	public static long grantTicksLeft(Player player, String content) {
		PlayerFormData.Grant grant = PlayerFormRuntime.data(player).grant(content);
		if (grant == null) return 0;
		if (grant.permanent()) return -1;
		return Math.max(0, grant.until() - player.level().getGameTime());
	}

	/** Sets {@code state.<name>} for {@code content}'s pose and add-ons on this player (0 when never set). */
	public static void setState(ServerPlayer player, String content, String name, double value) {
		if (!Double.isFinite(value)) throw new IllegalArgumentException("Player form state values must be finite");
		PlayerFormData data = PlayerFormRuntime.data(player);
		if (data.state(content, name) == value) return;
		player.setAttached(PlayerFormData.TYPE, data.withState(content, name, value));
	}

	public static void setBoolean(ServerPlayer player, String content, String name, boolean value) {
		setState(player, content, name, value ? 1 : 0);
	}

	public static double getState(Player player, String content, String name) {
		return PlayerFormRuntime.data(player).state(content, name);
	}
}
