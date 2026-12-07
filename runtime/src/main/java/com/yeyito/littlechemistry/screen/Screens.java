package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * Opens generated screens from behavior code (server side). A screen opened on a block, entity, or held stack reads
 * and writes that host's {@code state:} values; one opened on the player alone (from an ability, a key, a live
 * feature) uses the player's own per-content values. Returns false when the content has no such screen.
 */
public final class Screens {
	private Screens() {
	}

	/** Opens {@code screenId} of {@code definition} on the player alone. */
	public static boolean open(ServerPlayer player, DynamicContentDefinition definition, String screenId) {
		return openOn(player, new ScreenHost.PlayerHost(player, definition), screenId);
	}

	/** Opens a screen of the generated block at {@code position}. */
	public static boolean openOnBlock(ServerPlayer player, String screenId, BlockPos position) {
		ServerLevel level = (ServerLevel) player.level();
		DynamicContentDefinition definition = ScreenHost.blockDefinition(level, position);
		return definition != null && openOn(player, new ScreenHost.Block(level, position, definition), screenId);
	}

	/** Opens a screen of a generated entity. */
	public static boolean openOnEntity(ServerPlayer player, String screenId, Entity entity) {
		if (!(entity instanceof DynamicCarrierEntity carrier) || carrier.definition() == null) return false;
		return openOn(player, new ScreenHost.EntityHost(entity, carrier.definition()), screenId);
	}

	/** Opens a screen of the generated stack in {@code hand}. */
	public static boolean openOnItem(ServerPlayer player, String screenId, InteractionHand hand) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(player.getItemInHand(hand));
		return definition != null && openOn(player, new ScreenHost.Item(player, hand, definition), screenId);
	}

	public static void close(ServerPlayer player) {
		if (player.containerMenu instanceof DynamicScreenMenu) player.closeContainer();
	}

	/** Opens the written book of the generated stack in {@code hand} (books open on use by themselves). */
	public static boolean openBook(ServerPlayer player, InteractionHand hand) {
		return ScreenServer.openBook(player, hand);
	}

	/** Opens {@code screenId} of the host's content on that host. */
	public static boolean openOn(ServerPlayer player, ScreenHost host, String screenId) {
		DynamicContentDefinition definition = host.definition();
		DynamicScreen screen = definition == null || definition.screens() == null ? null
				: definition.screens().screen(screenId);
		if (screen == null || !host.stillValid(player)) return false;
		int containerSize = host.container() == null ? 0 : host.container().getContainerSize();
		ScreenOpenData data = new ScreenOpenData(definition.name(), screen.id(), host.kind(), host.locator(), containerSize);
		var opened = player.openMenu(new ExtendedMenuProvider<ScreenOpenData>() {
			@Override
			public ScreenOpenData getScreenOpeningData(ServerPlayer target) {
				return data;
			}

			@Override
			public Component getDisplayName() {
				return Component.literal(screen.title());
			}

			@Override
			public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player target) {
				return new DynamicScreenMenu(containerId, inventory, data, screen, host);
			}
		});
		if (opened.isEmpty()) return false;
		WidgetActions.event(host, player, screen.id(), "", "open", 0, "");
		return true;
	}
}
