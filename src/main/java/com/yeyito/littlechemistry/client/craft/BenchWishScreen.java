package com.yeyito.littlechemistry.client.craft;

import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.gameplay.modifiers.TinkersBenchBlock;
import com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * The Tinker's Bench wish: type the modifier you want; what you hold is the offering. Deliberately vanilla-looking;
 * the UI lane may restyle it.
 */
public final class BenchWishScreen extends Screen {
	private static final Component TITLE = Component.literal("Tinker's Bench");
	private static final Component OFFERING = Component.literal("Offering (what you hold):");
	private static final Component NOTHING = Component.literal("nothing: the bench only says what it would take");
	private final BlockPos pos;
	private EditBox wish;
	private Button send;
	private int left;
	private int top;

	private BenchWishScreen(BlockPos pos) {
		super(TITLE);
		this.pos = pos;
	}

	public static void register() {
		TinkersBenchBlock.openWish = pos -> Minecraft.getInstance().execute(() ->
				Minecraft.getInstance().gui.setScreen(new BenchWishScreen(pos)));
	}

	@Override
	protected void init() {
		this.left = this.width / 2 - 120;
		this.top = Math.max(16, this.height / 2 - 60);
		this.wish = this.addRenderableWidget(new EditBox(this.font, this.left, this.top + 20, 240, 20, TITLE));
		this.wish.setMaxLength(JudgeText.MAX_REQUEST);
		this.wish.setHint(Component.literal("Wish for a modifier (e.g. lifesteal)"));
		this.wish.setResponder(value -> this.send.active = !value.isBlank());
		this.send = this.addRenderableWidget(Button.builder(Component.literal("Wish"), button -> this.onSend())
				.bounds(this.left, this.top + 90, 116, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("Cancel"), button -> this.onClose())
				.bounds(this.left + 124, this.top + 90, 116, 20).build());
		this.send.active = false;
	}

	@Override
	protected void setInitialFocus() {
		this.setInitialFocus(this.wish);
	}

	private void onSend() {
		String text = this.wish.getValue().strip();
		if (text.isEmpty()) return;
		ClientPlayNetworking.send(new BenchWishPayload(this.pos, text));
		this.onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && this.send.active) {
			this.onSend();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(this.font, this.title, this.width / 2, this.top + 4, -1);
		graphics.text(this.font, OFFERING, this.left, this.top + 50, -6250336);
		int x = this.left;
		boolean any = false;
		if (this.minecraft != null && this.minecraft.player != null) {
			for (InteractionHand hand : InteractionHand.values()) {
				ItemStack held = this.minecraft.player.getItemInHand(hand);
				if (held.isEmpty()) continue;
				any = true;
				graphics.item(held, x, this.top + 62);
				graphics.itemDecorations(this.font, held, x, this.top + 62);
				x += 20;
			}
		}
		if (!any) graphics.text(this.font, NOTHING, this.left, this.top + 66, -8355712);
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
