package com.yeyito.littlechemistry.client.screen;

import com.yeyito.littlechemistry.screen.DynamicScreen;
import com.yeyito.littlechemistry.screen.DynamicScreenMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** The one client screen for every generated GUI: frame and widgets through the shared painter, plus real slots. */
public final class DynamicScreenScreen extends AbstractContainerScreen<DynamicScreenMenu> {
	private final DynamicScreen screen;
	private final WidgetView view;

	public DynamicScreenScreen(DynamicScreenMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, menu.screen().width(), menu.screen().height());
		this.screen = menu.screen();
		this.view = new WidgetView(menu, menu.containerId, this::tabChanged);
	}

	private void tabChanged(String ignored) {
		if (view == null) return;
		for (Slot slot : menu.slots) {
			if (slot instanceof DynamicScreenMenu.HostSlot host) {
				host.activeTab = host.tab() == null ? null
						: view.activeTabs().contains(host.tab()) ? host.tab() : "";
			}
		}
	}

	@Override
	protected void init() {
		super.init();
		tabChanged(null);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(graphics, mouseX, mouseY, partialTick);
		view.renderFrame(graphics, font, leftPos, topPos, screen);
		view.render(graphics, font, leftPos, topPos, mouseX, mouseY);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		// The painter draws the title; generated screens have no fixed inventory label.
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		view.tick();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (view.mouseClicked(event.x(), event.y(), event.button(), leftPos, topPos)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (view.mouseDragged(event.x(), leftPos)) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (view.mouseReleased()) return true;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (view.mouseScrolled(x, y, scrollY, leftPos, topPos)) return true;
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (view.typing()) return view.keyPressed(event.key(), event.isPaste());
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (view.charTyped(event.codepointAsString())) return true;
		return super.charTyped(event);
	}

	@Override
	public void removed() {
		view.close();
		super.removed();
	}
}
