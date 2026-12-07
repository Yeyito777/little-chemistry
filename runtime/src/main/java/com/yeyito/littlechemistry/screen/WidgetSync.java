package com.yeyito.littlechemistry.screen;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The live values of one open screen's bindings. The server resolves every binding each tick and sends only the ones
 * that changed; the client keeps the last values it received for drawing.
 */
public final class WidgetSync {
	private final List<String> bindings;
	private final Map<String, Integer> indexes = new HashMap<>();
	private final String[] values;
	private boolean primed;

	public WidgetSync(List<String> bindings) {
		this.bindings = List.copyOf(bindings);
		this.values = new String[this.bindings.size()];
		for (int i = 0; i < this.bindings.size(); i++) indexes.put(this.bindings.get(i), i);
	}

	public List<String> bindings() {
		return bindings;
	}

	/** Server: resolves every binding and sends the changed ones. */
	public void serverTick(ServerPlayer player, int containerId, ScreenValues.Context context) {
		int changed = 0;
		int[] changedIndexes = null;
		String[] changedValues = null;
		for (int i = 0; i < values.length; i++) {
			String value = ScreenValues.resolve(bindings.get(i), context);
			String normalized = value == null ? "" : value;
			if (!primed || !normalized.equals(values[i])) {
				if (changedIndexes == null) {
					changedIndexes = new int[values.length];
					changedValues = new String[values.length];
				}
				values[i] = normalized;
				changedIndexes[changed] = i;
				changedValues[changed++] = normalized;
			}
		}
		primed = true;
		if (changed == 0) return;
		ServerPlayNetworking.send(player, new ScreenValuesPayload(containerId,
				Arrays.copyOf(changedIndexes, changed), Arrays.copyOf(changedValues, changed)));
	}

	/** Client: applies a server update. */
	public void accept(ScreenValuesPayload payload) {
		for (int i = 0; i < payload.indexes().length; i++) {
			int index = payload.indexes()[i];
			if (index >= 0 && index < values.length) values[index] = payload.values()[i];
		}
	}

	/** The last value of {@code binding} ("" before the first update or when it has none). */
	public String value(String binding) {
		Integer index = binding == null ? null : indexes.get(binding);
		if (index == null) return "";
		String value = values[index];
		return value == null ? "" : value;
	}

	/** Sets a value locally (client prediction for sliders, toggles, and text the player just changed). */
	public void predict(String binding, String value) {
		Integer index = binding == null ? null : indexes.get(binding);
		if (index != null) values[index] = value;
	}

	public String expand(String template) {
		return ScreenBinding.expand(template, this::value);
	}
}
