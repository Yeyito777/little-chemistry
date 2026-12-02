package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.viewer.ViewerKeys;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Shared drawing helpers for the overlay and the recipe screen. */
final class ViewerRendering {
	static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");
	static final Identifier FLAME = Identifier.withDefaultNamespace("container/furnace/lit_progress");

	private ViewerRendering() {
	}

	static void stackTooltip(GuiGraphicsExtractor graphics, ItemStack stack, List<Component> extra, int mouseX, int mouseY) {
		Minecraft minecraft = Minecraft.getInstance();
		List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, stack));
		lines.addAll(extra);
		lines.add(Component.literal(IngredientList.modNameOf(stack))
				.withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
		graphics.setTooltipForNextFrame(minecraft.font, lines, stack.getTooltipImage(), mouseX, mouseY,
				stack.get(net.minecraft.core.component.DataComponents.TOOLTIP_STYLE), true);
	}

	/** Vanilla-style raised panel. */
	static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		graphics.fill(x + 1, y, x + width - 1, y + height, 0xFFC6C6C6);
		graphics.fill(x, y + 1, x + width, y + height - 1, 0xFFC6C6C6);
		graphics.fill(x + 1, y, x + width - 1, y + 1, 0xFF000000);
		graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, 0xFF000000);
		graphics.fill(x, y + 1, x + 1, y + height - 1, 0xFF000000);
		graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, 0xFF000000);
		graphics.fill(x + 1, y + 1, x + width - 2, y + 3, 0xFFFFFFFF);
		graphics.fill(x + 1, y + 1, x + 3, y + height - 2, 0xFFFFFFFF);
		graphics.fill(x + 3, y + height - 3, x + width - 1, y + height - 1, 0xFF555555);
		graphics.fill(x + width - 3, y + 3, x + width - 1, y + height - 1, 0xFF555555);
	}

	static void slotBackground(GuiGraphicsExtractor graphics, int x, int y) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT, x, y, 18, 18);
	}

	/** Vanilla-gray recipe arrow, 22×15, drawn inside a 24×16 cell. */
	static void arrow(GuiGraphicsExtractor graphics, int x, int y) {
		int color = 0xFF8B8B8B;
		graphics.fill(x + 1, y + 6, x + 15, y + 10, color);
		for (int column = 0; column < 8; column++) {
			graphics.fill(x + 15 + column, y + 1 + column, x + 16 + column, y + 15 - column, color);
		}
	}

	static void flame(GuiGraphicsExtractor graphics, int x, int y) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FLAME, x, y, 14, 14);
	}

	/**
	 * One alternative index shared by every slot of a recipe, so corresponding alternatives move together (a dye
	 * and the colour it produces). It follows the focused stack when a slot holds it, otherwise advances each second.
	 */
	static int cycleIndex(ViewerSnapshot.Recipe recipe, ItemStack focus) {
		if (focus != null && !focus.isEmpty()) {
			String key = ViewerKeys.key(focus);
			for (List<ViewerSnapshot.Slot> slots : List.of(recipe.inputs(), recipe.outputs())) {
				for (ViewerSnapshot.Slot slot : slots) {
					if (slot.stacks().size() < 2) continue;
					for (int index = 0; index < slot.stacks().size(); index++) {
						if (ViewerKeys.key(slot.stacks().get(index)).equals(key)) return index;
					}
				}
			}
		}
		return (int) (Util.getMillis() / 1000L);
	}

	/** The alternative shown now: the focused stack if the slot holds it, otherwise the shared cycle position. */
	static ItemStack shown(ViewerSnapshot.Slot slot, int cycle, ItemStack focus) {
		if (slot.isEmpty()) return ItemStack.EMPTY;
		if (focus != null && !focus.isEmpty()) {
			String key = ViewerKeys.key(focus);
			ItemStack atCycle = slot.stacks().get(Math.floorMod(cycle, slot.stacks().size()));
			if (ViewerKeys.key(atCycle).equals(key)) return atCycle;
			for (ItemStack stack : slot.stacks()) {
				if (ViewerKeys.key(stack).equals(key)) return stack;
			}
		}
		return slot.stacks().get(Math.floorMod(cycle, slot.stacks().size()));
	}

	static List<Component> useLines(ViewerSnapshot.Slot slot) {
		List<Component> lines = new ArrayList<>();
		switch (slot.use()) {
			case KEEP -> lines.add(Component.literal("Not consumed").withStyle(ChatFormatting.GREEN));
			case DAMAGE -> lines.add(Component.literal("Loses 1 durability").withStyle(ChatFormatting.GOLD));
			default -> {
			}
		}
		return lines;
	}

	static int useColor(ViewerSnapshot.Use use) {
		return switch (use) {
			case KEEP -> 0xFF55FF55;
			case DAMAGE -> 0xFFFFAA00;
			default -> 0;
		};
	}
}
