package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.HostSpec;
import com.yeyito.littlechemistry.host.LcRuntime;
import com.yeyito.littlechemistry.host.RuntimeTestHosts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A talking NPC no host offers loads as a silent creature: its persona is kept but never used. */
class NpcCapabilityGateTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@AfterEach
	void forgetHosts() {
		RuntimeTestHosts.reset();
	}

	private static HostSpec without(String namespace, Capability... left) {
		EnumSet<Capability> capabilities = EnumSet.allOf(Capability.class);
		for (Capability capability : left) capabilities.remove(capability);
		return HostSpec.builder(namespace).capabilities(capabilities).build();
	}

	@Test
	void personaIsUsedOnlyWhileItsHostOffersNpcs() {
		DynamicContentDefinition smith = DynamicNpcSpecTest.withNpc(DynamicNpcSpecTest.entity(null), DynamicNpcSpecTest.blacksmith())
				.withHost("little_chemistry");
		// No host registered (tools, tests): everything is offered, like the fallback host.
		assertTrue(LcRuntime.offers(Capability.NPC));
		assertNotNull(NpcDefinitions.npc(smith));

		RuntimeTestHosts.register(without("little_chemistry", Capability.NPC, Capability.QUESTS));
		assertFalse(LcRuntime.offers(Capability.NPC));
		assertFalse(LcRuntime.offers(Capability.QUESTS));
		assertTrue(LcRuntime.offers(Capability.PROGRESSION));
		assertNull(NpcDefinitions.npc(smith));
		assertNotNull(smith.npc(), "the persona stays in the catalog");
		// Orphaned content (its host is not installed) follows what installed hosts offer.
		assertNull(NpcDefinitions.npc(smith.withHost("backrooms")));

		RuntimeTestHosts.register(without("backrooms"));
		assertTrue(LcRuntime.offers(Capability.NPC));
		assertNull(NpcDefinitions.npc(smith), "its own host still leaves NPCs out");
		assertNotNull(NpcDefinitions.npc(smith.withHost("backrooms")));
	}
}
