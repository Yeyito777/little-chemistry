package com.yeyito.littlechemistry.player;

import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PlayerFormDataTest {
	@Test
	void grantsAndStatesReplaceAndRoundTrip() {
		PlayerFormData data = PlayerFormData.EMPTY
				.withGrant("slime_potion", 10, 610)
				.withGrant("halo", 20, -1)
				.withGrant("slime_potion", 100, 700)
				.withState("halo", "glow", 0.5)
				.withFlyGranted(true);
		assertEquals(2, data.grants().size());
		assertEquals(new PlayerFormData.Grant("slime_potion", 100, 700), data.grant("slime_potion"));
		assertTrue(data.grant("halo").permanent());
		assertEquals(0.5, data.state("halo", "glow"));
		assertEquals(0, data.state("halo", "missing"));
		assertEquals(0, data.withState("halo", "glow", 0).states().size(), "zero clears a state");

		var encoded = PlayerFormData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
		assertEquals(data, PlayerFormData.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow());

		PlayerFormData revoked = data.withoutGrants(grant -> grant.content().equals("halo"))
				.withoutStatesOf(content -> content.equals("halo"));
		assertNull(revoked.grant("halo"));
		assertTrue(revoked.states().isEmpty());
		assertSame(revoked, revoked.withoutGrants(grant -> false));
		assertFalse(revoked.isEmpty());
		assertTrue(PlayerFormData.EMPTY.isEmpty());
	}
}
