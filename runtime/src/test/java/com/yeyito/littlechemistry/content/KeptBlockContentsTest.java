package com.yeyito.littlechemistry.content;

import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class KeptBlockContentsTest {
	@Test
	void keptStateRoundTripsThroughItsCodec() {
		KeptBlockContents.State state = new KeptBlockContents.State(Map.of("fuel", "900", "visual", "lit"),
				Map.of("progress", 42L));
		var encoded = KeptBlockContents.State.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow();
		assertEquals(state, KeptBlockContents.State.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow());
		var empty = KeptBlockContents.State.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).getOrThrow();
		assertEquals(Map.of(), empty.generated());
	}
}
