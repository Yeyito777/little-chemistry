package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.util.List;

/** A container menu that shows generated widgets: generated screens and workstation screens. */
public interface WidgetMenu {
	List<DynamicWidget> widgets();

	WidgetSync widgetSync();

	/** The content whose screen spec supplies the widgets' textures (client: from the synced catalog). */
	DynamicContentDefinition widgetOwner();

	/** Server: a validated client action on widget {@code index}. */
	void widgetAction(net.minecraft.server.level.ServerPlayer player, int index, double number, String text);

	/** The screen's background colour (ARGB), so default-coloured text stays readable on dark screens. */
	default int backdrop() {
		return WidgetPainter.LIGHT_BACKDROP;
	}
}
