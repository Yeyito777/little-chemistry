package com.yeyito.littlechemistry.client.craft;

import com.yeyito.littlechemistry.client.judge.JudgeClient;
import com.yeyito.littlechemistry.client.ui.CraftDock;
import com.yeyito.littlechemistry.client.ui.CraftPanel;
import com.yeyito.littlechemistry.client.ui.StationStyle;
import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import com.yeyito.littlechemistry.gameplay.modifiers.TinkersBenchBlock;
import com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishPayload;
import com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import static com.yeyito.littlechemistry.client.ui.StationStyle.*;

/**
 * The Tinker's Bench wish, in the station look: type the modifier you want (what you hold is the offering), Enter or
 * Wish asks the judge, and its answer shows on the card below. An answer that arrives after the screen closed goes to
 * chat instead.
 */
public final class BenchWishScreen extends Screen {
	private static final Component TITLE = Component.literal("Tinker's Bench");
	private static final int W = 230;
	private static final int H = 176;
	private static final int WISH_W = 42;
	private static JudgeView announced;

	private final BlockPos pos;
	private final CraftDock dock;
	private EditBox wish;
	private int left;
	private int top;

	private BenchWishScreen(BlockPos pos) {
		super(TITLE);
		this.pos = pos;
		this.dock = new CraftDock(this, () -> verdict());
	}

	public static void register() {
		TinkersBenchBlock.openWish = pos -> Minecraft.getInstance().execute(() ->
				Minecraft.getInstance().gui.setScreen(new BenchWishScreen(pos)));
		JudgeClient.onChange(BenchWishScreen::announceIfClosed);
	}

	private static CraftPanel.Verdict verdict() {
		JudgeView view = JudgeClient.view(BenchWishes.VIEW_ID);
		return view == null ? null : CraftPanel.fromJudge(view);
	}

	/** An answer (not "judging") the player has not seen on the screen goes to chat. */
	private static void announceIfClosed() {
		Minecraft minecraft = Minecraft.getInstance();
		JudgeView view = JudgeClient.view(BenchWishes.VIEW_ID);
		// READY (the priced offer) already comes as a server chat line with [Accept].
		if (view == null || view == announced || view.state() == JudgeView.State.JUDGING
				|| view.state() == JudgeView.State.READY) return;
		announced = view;
		if (minecraft.gui.screen() instanceof BenchWishScreen || minecraft.player == null) return;
		ChatFormatting color = switch (view.state()) {
			case GRANTED, READY -> ChatFormatting.GREEN;
			case REFUSED, FAILED -> ChatFormatting.RED;
			default -> ChatFormatting.GRAY;
		};
		minecraft.player.sendSystemMessage(Component.literal("[Tinker's Bench] ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(view.headline()).withStyle(color))
				.append(Component.literal(view.reason().isEmpty() ? "" : " " + view.reason()).withStyle(ChatFormatting.GRAY)));
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = Math.max(4, (height - H) / 2);
		String previous = wish == null ? "" : wish.getValue();
		wish = dock.request(left + 13, top + 23, W - 26 - WISH_W);
		wish.setMaxLength(JudgeText.MAX_REQUEST);
		wish.setHint(Component.literal("A modifier, e.g. lifesteal").withColor(FAINT));
		wish.setValue(previous);
		addRenderableWidget(wish);
	}

	@Override
	protected void setInitialFocus() {
		setInitialFocus(wish);
	}

	private boolean canWish() {
		JudgeView view = JudgeClient.view(BenchWishes.VIEW_ID);
		return !wish.getValue().isBlank() && (view == null || view.state() != JudgeView.State.JUDGING);
	}

	/** The bench priced this very wish: the button pays (takes only the cost shown) instead of asking again. */
	private boolean accepting() {
		JudgeView view = JudgeClient.view(BenchWishes.VIEW_ID);
		return view != null && view.state() == JudgeView.State.READY
				&& JudgeText.request(wish.getValue()).equals(view.request());
	}

	private void send() {
		if (!canWish()) return;
		announced = null;
		if (accepting()) {
			if (minecraft != null && minecraft.player != null) minecraft.player.connection.sendCommand("littlechemistry wish accept");
			return;
		}
		ClientPlayNetworking.send(new BenchWishPayload(pos, wish.getValue().strip()));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		dock.begin();
		panel(g, left, top, W, H);
		g.text(font, TITLE, left + 8, top + 7, TEXT, true);
		// The request row with Wish at its end.
		int bx = left + 8;
		int by = top + 19;
		int bw = W - 16;
		g.fill(bx, by, bx + bw, by + 15, SLOT_BG);
		hline(g, bx, bx + bw, by + 14, wish.isFocused() ? ACCENT : SLOT_RING);
		boolean able = canWish();
		int wx = bx + bw - WISH_W;
		boolean hovered = able && mouseX >= wx && mouseY >= by && mouseX < bx + bw && mouseY < by + 15;
		g.fill(wx, by, bx + bw, by + 15, able ? (hovered ? 0xFF2E8F80 : ACCENT_DARK) : TRACK);
		String label = accepting() ? "Accept" : "Wish";
		g.text(font, label, wx + (WISH_W - font.width(label)) / 2, by + 4, able ? TEXT : DIM, able);
		if (able) dock.hover(wx, by, WISH_W, 15, java.util.List.of(), this::send);
		// The offering: what the player holds.
		int oy = top + 42;
		g.text(font, "Offering", left + 8, oy + 5, DIM, false);
		int x = left + 8 + font.width("Offering") + 6;
		boolean any = false;
		if (minecraft != null && minecraft.player != null) {
			for (InteractionHand hand : InteractionHand.values()) {
				ItemStack held = minecraft.player.getItemInHand(hand);
				if (held.isEmpty()) continue;
				any = true;
				slot(g, x, oy, 18, SLOT_RING);
				g.item(held, x + 1, oy + 1);
				g.itemDecorations(font, held, x + 1, oy + 1);
				x += 20;
			}
		}
		if (!any) g.text(font, StationStyle.fit(font, "Nothing held", W - (x - left) - 8),
				x, oy + 5, FAINT, false);
		dock.drawCard(g, left + 8, top + 66, W - 16, H - 66 - 8, ItemStack.EMPTY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		JudgeView view = JudgeClient.view(BenchWishes.VIEW_ID);
		if (view != null && view.state() != JudgeView.State.JUDGING) announced = view;
		dock.tooltip(g, mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (dock.click(event.x(), event.y(), event.button())) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		return dock.scroll(x, y, scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation()) {
			send();
			return true;
		}
		return super.keyPressed(event);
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
