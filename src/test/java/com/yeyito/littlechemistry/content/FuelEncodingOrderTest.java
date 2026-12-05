package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FuelEncodingOrderTest {
	@Test
	void fuelItemsEncodeInOneOrderWhateverTheMapOrder() {
		Map<Identifier, Double> forward = new LinkedHashMap<>();
		forward.put(Identifier.parse("minecraft:coal_block"), 1440.0);
		forward.put(Identifier.parse("minecraft:charcoal"), 160.0);
		forward.put(Identifier.parse("little_chemistry:fuel_cell"), 50.0);
		Map<Identifier, Double> backward = new LinkedHashMap<>();
		List.copyOf(forward.keySet()).reversed().forEach(key -> backward.put(key, forward.get(key)));

		String encoded = DynamicContentJson.encodeFuelItems(forward).toString();
		assertEquals(encoded, DynamicContentJson.encodeFuelItems(backward).toString());
		assertEquals(encoded, DynamicContentJson.encodeFuelItems(Map.copyOf(forward)).toString());
		assertEquals("{\"minecraft:charcoal\":160.0,\"minecraft:coal_block\":1440.0,\"little_chemistry:fuel_cell\":50.0}",
				encoded);
	}
}
