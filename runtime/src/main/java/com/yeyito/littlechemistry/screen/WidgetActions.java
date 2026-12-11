package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicScreenContext;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Applies a player's widget action on the server: re-checks visibility and enablement from server values, clamps and
 * snaps numbers, trims text, writes the widget's binding, then tells the behavior.
 */
public final class WidgetActions {
	private WidgetActions() {
	}

	public static void apply(List<DynamicWidget> widgets, int index, double number, String text, ScreenHost host,
			ServerPlayer player, String screenId) {
		if (index < 0 || index >= widgets.size()) return;
		DynamicWidget widget = widgets.get(index);
		if (!widget.kind().interactive() || widget.kind() == DynamicWidget.Kind.TABS) return;
		ScreenValues.Context context = ScreenValues.server(host, player);
		if (widget.when() != null && !ScreenBinding.truthy(ScreenValues.resolve(widget.when(), context))) return;
		if (widget.enabledWhen() != null && !ScreenBinding.truthy(ScreenValues.resolve(widget.enabledWhen(), context))) return;
		String action;
		double eventNumber = 0;
		String eventText = "";
		switch (widget.kind()) {
			case BUTTON -> {
				if (widget.hold()) {
					boolean down = number > 0.5;
					if (widget.binding() != null) ScreenValues.write(widget.binding(), down ? "1" : "0", host, player);
					action = down ? "press" : "release";
					eventNumber = down ? 1 : 0;
				} else {
					action = "click";
				}
			}
			case SLIDER -> {
				if (!Double.isFinite(number)) return;
				double value = Math.max(widget.min(), Math.min(widget.max(), number));
				if (widget.step() > 0) {
					value = widget.min() + Math.round((value - widget.min()) / widget.step()) * widget.step();
					value = Math.max(widget.min(), Math.min(widget.max(), value));
				}
				ScreenValues.write(widget.binding(), ScreenBinding.raw(value), host, player);
				action = "change";
				eventNumber = value;
			}
			case TOGGLE -> {
				boolean next = !ScreenBinding.truthy(ScreenValues.resolve(widget.binding(), context));
				ScreenValues.write(widget.binding(), next ? "1" : "0", host, player);
				action = "change";
				eventNumber = next ? 1 : 0;
			}
			case TEXT_FIELD -> {
				String value = text == null ? "" : text.replaceAll("\\p{Cntrl}", "");
				if (value.length() > (int) widget.max()) value = value.substring(0, (int) widget.max());
				ScreenValues.write(widget.binding(), value, host, player);
				action = "submit";
				eventText = value;
			}
			case LIST -> {
				String rows = ScreenValues.resolve(widget.binding(), context);
				String[] lines = rows == null || rows.isEmpty() ? new String[0] : rows.split("\n", -1);
				int row = (int) number;
				if (row < 0 || row >= lines.length || row != number) return;
				action = "select";
				eventNumber = row;
				eventText = lines[row];
			}
			default -> {
				return;
			}
		}
		event(host, player, screenId, widget.id(), action, eventNumber, eventText);
	}

	/** Server, when the screen closes: held buttons let go (binding back to 0, "release" to the behavior). */
	public static void releaseHeld(List<DynamicWidget> widgets, ScreenHost host, ServerPlayer player, String screenId) {
		if (host == null) return;
		ScreenValues.Context context = null;
		for (DynamicWidget widget : widgets) {
			if (!widget.hold() || widget.binding() == null) continue;
			if (context == null) context = ScreenValues.server(host, player);
			if (!ScreenBinding.truthy(ScreenValues.resolve(widget.binding(), context))) continue;
			ScreenValues.write(widget.binding(), "0", host, player);
			event(host, player, screenId, widget.id(), "release", 0, "");
		}
	}

	public static void event(ScreenHost host, ServerPlayer player, String screenId, String widget, String action,
			double number, String text) {
		DynamicBehaviorRegistry.screenAction(new DynamicScreenContext(host, player, screenId, widget == null ? "" : widget,
				action, number, text));
	}
}
