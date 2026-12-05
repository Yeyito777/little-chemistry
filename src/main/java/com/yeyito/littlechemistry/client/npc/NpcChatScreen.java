package com.yeyito.littlechemistry.client.npc;

import com.yeyito.littlechemistry.network.NpcChatActionPayload;
import com.yeyito.littlechemistry.network.NpcChatPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The conversation with one NPC: scrollable history, a typing indicator while it answers, the trades it offered with
 * accept buttons, and a text box. Closing the screen ends the conversation.
 */
public final class NpcChatScreen extends Screen {
	private static final int PANEL_COLOR = 0xE0101418;
	private static final int BORDER_COLOR = 0xFF5A4A2A;
	private static final int NPC_COLOR = 0xFFFFD27A;
	private static final int PLAYER_COLOR = 0xFFB8E0FF;
	private static final int GAME_COLOR = 0xFF9AA0A6;
	private static final int OFFER_ROW = 22;
	private static final int MAX_OFFER_ROWS = 3;

	private NpcChatPayload state;
	private EditBox input;
	private Button send;
	private final List<Button> acceptButtons = new ArrayList<>();
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private int scroll;
	private boolean closedByServer;
	private boolean sentClose;

	public NpcChatScreen(NpcChatPayload state) {
		super(Component.literal(state.name()));
		this.state = state;
	}

	public int entityId() {
		return state.entityId();
	}

	@Override
	protected void init() {
		panelWidth = Math.min(380, width - 16);
		panelHeight = Math.min(260, height - 16);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		String draft = input == null ? "" : input.getValue();
		input = addRenderableWidget(new EditBox(font, left + 8, top + panelHeight - 26, panelWidth - 70, 18,
				Component.literal("Message")));
		input.setMaxLength(NpcChatActionPayload.MAX_TEXT);
		input.setValue(draft);
		send = addRenderableWidget(Button.builder(Component.literal(closedByServer ? "Close" : "Send"),
				button -> sendOrClose()).bounds(left + panelWidth - 58, top + panelHeight - 27, 50, 20).build());
		rebuildOffers();
		updateWidgets();
		setInitialFocus(input);
	}

	/** A newer state from the server. */
	public void update(NpcChatPayload next) {
		boolean grew = next.lines().size() != state.lines().size();
		state = next;
		if (next.closed()) closedByServer = true;
		if (grew) scroll = 0;
		rebuildOffers();
		updateWidgets();
		if (input != null && (getFocused() == null || !children().contains(getFocused()))) setFocused(input);
	}

	private void rebuildOffers() {
		acceptButtons.forEach(this::removeWidget);
		acceptButtons.clear();
		if (closedByServer) return;
		List<NpcChatPayload.Offer> offers = state.offers();
		for (int index = 0; index < Math.min(MAX_OFFER_ROWS, offers.size()); index++) {
			NpcChatPayload.Offer offer = offers.get(index);
			Button accept = Button.builder(Component.literal("Trade"), button -> {
						ClientPlayNetworking.send(
								new NpcChatActionPayload(NpcChatActionPayload.TRADE, state.entityId(), offer.id()));
						// Typing goes on in the text box; the offer rows are rebuilt when the server answers.
						setFocused(input);
					})
					.bounds(left + panelWidth - 58, offerTop() + index * OFFER_ROW + 1, 50, 20).build();
			accept.active = offer.affordable();
			acceptButtons.add(addRenderableWidget(accept));
		}
	}

	private void updateWidgets() {
		if (input == null) return;
		input.setEditable(!closedByServer);
		input.active = !closedByServer;
		send.setMessage(Component.literal(closedByServer ? "Close" : "Send"));
		send.active = closedByServer || !state.typing();
	}

	private int offerRows() {
		return closedByServer ? 0 : Math.min(MAX_OFFER_ROWS, state.offers().size());
	}

	private int offerTop() {
		return top + panelHeight - 32 - offerRows() * OFFER_ROW;
	}

	private void sendOrClose() {
		if (closedByServer) {
			onClose();
			return;
		}
		String text = input.getValue().strip();
		if (text.isEmpty() || state.typing()) return;
		ClientPlayNetworking.send(new NpcChatActionPayload(NpcChatActionPayload.SAY, state.entityId(), text));
		input.setValue("");
		scroll = 0;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && input.isFocused()) {
			sendOrClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		scroll = Math.max(0, scroll + (int) Math.signum(vertical) * 3);
		return true;
	}

	@Override
	public void onClose() {
		if (!sentClose && !closedByServer) {
			sentClose = true;
			ClientPlayNetworking.send(new NpcChatActionPayload(NpcChatActionPayload.CLOSE, state.entityId(), ""));
		}
		super.onClose();
	}

	@Override
	public void removed() {
		if (!sentClose && !closedByServer && minecraft != null && minecraft.getConnection() != null) {
			sentClose = true;
			ClientPlayNetworking.send(new NpcChatActionPayload(NpcChatActionPayload.CLOSE, state.entityId(), ""));
		}
		super.removed();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(left - 1, top - 1, left + panelWidth + 1, top + panelHeight + 1, BORDER_COLOR);
		graphics.fill(left, top, left + panelWidth, top + panelHeight, PANEL_COLOR);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.text(font, Component.literal(state.name()).withStyle(ChatFormatting.BOLD), left + 8, top + 7, NPC_COLOR);
		int nameWidth = font.width(Component.literal(state.name()).withStyle(ChatFormatting.BOLD));
		graphics.text(font, state.role(), left + 14 + nameWidth, top + 7, GAME_COLOR);
		graphics.fill(left + 6, top + 19, left + panelWidth - 6, top + 20, BORDER_COLOR);

		int historyTop = top + 24;
		int historyBottom = offerTop() - 14;
		List<Row> rows = rows(panelWidth - 20);
		int visible = Math.max(1, (historyBottom - historyTop) / font.lineHeight);
		int maxScroll = Math.max(0, rows.size() - visible);
		scroll = Math.min(scroll, maxScroll);
		int first = Math.max(0, rows.size() - visible - scroll);
		graphics.enableScissor(left + 4, historyTop, left + panelWidth - 4, historyBottom);
		int y = historyTop;
		for (int index = first; index < Math.min(rows.size(), first + visible); index++) {
			Row row = rows.get(index);
			graphics.text(font, row.text(), left + 10 + row.indent(), y, row.color());
			y += font.lineHeight;
		}
		graphics.disableScissor();
		if (scroll > 0) graphics.text(font, "▼", left + panelWidth - 14, historyBottom - font.lineHeight, GAME_COLOR);

		int statusY = historyBottom + 3;
		if (state.typing()) {
			int dots = (int) (Util.getMillis() / 350 % 4);
			graphics.text(font, state.name() + " is typing" + ".".repeat(dots), left + 10, statusY, GAME_COLOR);
		} else if (closedByServer && !state.note().isEmpty()) {
			graphics.text(font, state.note(), left + 10, statusY, GAME_COLOR);
		}

		for (int index = 0; index < offerRows(); index++) {
			NpcChatPayload.Offer offer = state.offers().get(index);
			int rowY = offerTop() + index * OFFER_ROW;
			graphics.fill(left + 6, rowY, left + panelWidth - 6, rowY + OFFER_ROW - 1, 0x40FFFFFF);
			int x = left + 10;
			x = stacks(graphics, offer.wants(), x, rowY + 3, mouseX, mouseY);
			graphics.text(font, "→", x + 2, rowY + 7, offer.affordable() ? 0xFFFFFFFF : GAME_COLOR);
			stacks(graphics, offer.gives(), x + 14, rowY + 3, mouseX, mouseY);
		}
	}

	private int stacks(GuiGraphicsExtractor graphics, List<ItemStack> stacks, int x, int y, int mouseX, int mouseY) {
		for (ItemStack stack : stacks) {
			graphics.item(stack, x, y);
			graphics.itemDecorations(font, stack, x, y);
			if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) {
				graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			}
			x += 18;
		}
		return x;
	}

	private record Row(FormattedCharSequence text, int color, int indent) {
	}

	private List<Row> rows(int width) {
		List<Row> rows = new ArrayList<>();
		for (NpcChatPayload.Line line : state.lines()) {
			int color;
			Component text;
			switch (line.speaker()) {
				case NpcChatPayload.Line.NPC -> {
					color = NPC_COLOR;
					text = Component.literal(state.name() + ": ").withStyle(ChatFormatting.BOLD)
							.append(Component.literal(line.text()).withStyle(style -> style.withBold(false)
									.withColor(0xF2EEE6)));
				}
				case NpcChatPayload.Line.PLAYER -> {
					color = PLAYER_COLOR;
					text = Component.literal("You: ").withStyle(ChatFormatting.BOLD)
							.append(Component.literal(line.text()).withStyle(style -> style.withBold(false)));
				}
				default -> {
					color = GAME_COLOR;
					text = Component.literal(line.text()).withStyle(ChatFormatting.ITALIC);
				}
			}
			boolean firstRow = true;
			for (FormattedCharSequence wrapped : font.split(text, width - 6)) {
				rows.add(new Row(wrapped, color, firstRow ? 0 : 6));
				firstRow = false;
			}
			rows.add(new Row(FormattedCharSequence.EMPTY, color, 0));
		}
		if (!rows.isEmpty()) rows.removeLast();
		return rows;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}
}
