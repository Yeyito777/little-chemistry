package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Server wiring: menu type, payloads, opening on use, books, and entity display-state mirroring. */
public final class ScreenServer {
	private static final int ACTIONS_PER_SECOND = 40;
	private static final Map<ServerPlayer, long[]> RATE = new WeakHashMap<>();

	private ScreenServer() {
	}

	public static void register() {
		DynamicScreenMenu.register();
		PayloadTypeRegistry.clientboundPlay().register(ScreenValuesPayload.TYPE, ScreenValuesPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ScreenActionPayload.TYPE, ScreenActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ScreenActionPayload.TYPE, (payload, context) -> action(context.player(), payload));
	}

	private static void action(ServerPlayer player, ScreenActionPayload payload) {
		if (player.containerMenu.containerId != payload.containerId()
				|| !(player.containerMenu instanceof WidgetMenu menu)) return;
		long second = player.level().getGameTime() / 20;
		long[] rate = RATE.computeIfAbsent(player, ignored -> new long[2]);
		if (rate[0] != second) {
			rate[0] = second;
			rate[1] = 0;
		}
		if (++rate[1] > ACTIONS_PER_SECOND) return;
		menu.widgetAction(player, payload.widget(), payload.number(), payload.text());
	}

	/** Item use: a book opens its reader, an open-on-use screen opens on the stack. Null when neither applies. */
	public static InteractionResult useItem(Level level, Player player, InteractionHand hand, DynamicContentDefinition definition) {
		DynamicScreenSpec spec = definition == null ? null : definition.screens();
		if (spec == null || (spec.book() == null && spec.useScreen() == null)) return null;
		if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
		if (spec.book() != null) return openBook(serverPlayer, hand) ? InteractionResult.CONSUME : InteractionResult.FAIL;
		return Screens.openOnItem(serverPlayer, spec.useScreen().id(), hand) ? InteractionResult.CONSUME : InteractionResult.FAIL;
	}

	/** Placed-block use when the block's content has an open-on-use screen; null otherwise. */
	public static InteractionResult useBlock(Level level, BlockPos position, Player player, DynamicContentDefinition definition) {
		DynamicScreen screen = definition == null || definition.screens() == null ? null : definition.screens().useScreen();
		if (screen == null) return null;
		if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		return Screens.openOn(serverPlayer, new ScreenHost.Block(serverLevel, position, definition), screen.id())
				? InteractionResult.CONSUME : InteractionResult.FAIL;
	}

	/** Entity interaction when its content has an open-on-use screen (and the player is not sneaking); null otherwise. */
	public static InteractionResult interactEntity(DynamicCarrierEntity entity, ServerPlayer player, DynamicContentDefinition definition) {
		DynamicScreen screen = definition == null || definition.screens() == null ? null : definition.screens().useScreen();
		if (screen == null || player.isSecondaryUseActive()) return null;
		return Screens.openOn(player, new ScreenHost.EntityHost(entity, definition), screen.id())
				? InteractionResult.CONSUME : null;
	}

	static boolean openBook(ServerPlayer player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null || definition.screens() == null || definition.screens().book() == null) return false;
		applyBook(definition, stack);
		player.openItemGui(stack, hand);
		return true;
	}

	/** Puts the definition's book pages on a stack (new stacks, and stacks made before the book changed). */
	public static void applyBook(DynamicContentDefinition definition, ItemStack stack) {
		if (definition.screens() == null || definition.screens().book() == null) return;
		WrittenBookContent content = bookContent(definition.screens().book());
		if (!content.equals(stack.get(DataComponents.WRITTEN_BOOK_CONTENT))) {
			stack.set(DataComponents.WRITTEN_BOOK_CONTENT, content);
		}
	}

	static WrittenBookContent bookContent(DynamicBook book) {
		List<Filterable<Component>> pages = new ArrayList<>(book.pages().size());
		for (String page : book.pages()) pages.add(Filterable.passThrough(Component.literal(page)));
		return new WrittenBookContent(Filterable.passThrough(book.title()), book.author(), 0, pages, true);
	}

	/**
	 * The entity-state keys a definition's displays read through {@code state:}, encoded for the entity's synced
	 * display data ("" when it shows none). Called from the entity tick only for content with displays.
	 */
	public static String entityDisplayState(DynamicCarrierEntity entity, DynamicContentDefinition definition) {
		List<String> keys = DisplayKeys.stateKeys(definition);
		if (keys.isEmpty()) return "";
		StringBuilder encoded = new StringBuilder();
		for (String key : keys) {
			String value = entity.dynamicState().getString(key, null);
			if (value == null) continue;
			if (!encoded.isEmpty()) encoded.append('\u0001');
			encoded.append(key).append('\u0002').append(value.length() > 256 ? value.substring(0, 256) : value);
		}
		return encoded.toString();
	}

	/** Decodes {@link #entityDisplayState}. */
	public static String decodeState(String encoded, String key) {
		if (encoded == null || encoded.isEmpty()) return null;
		int at = 0;
		while (at < encoded.length()) {
			int end = encoded.indexOf('\u0001', at);
			if (end < 0) end = encoded.length();
			int split = encoded.indexOf('\u0002', at);
			if (split > at && split < end && encoded.regionMatches(at, key, 0, key.length()) && split - at == key.length()) {
				return encoded.substring(split + 1, end);
			}
			at = end + 1;
		}
		return null;
	}
}
