package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.yeyito.littlechemistry.transport.TransportFixtures.box;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransportSpecTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static final String TICK_BEHAVIOR = "public final class GeneratedBehaviorImpl implements "
			+ "com.yeyito.littlechemistry.behavior.TransportTickBehavior {\n"
			+ "    public GeneratedBehaviorImpl() {}\n"
			+ "    @Override public void transportTick(com.yeyito.littlechemistry.behavior.DynamicTransportContext context) {}\n"
			+ "}";

	@Test
	void catalogRoundTripKeepsConnectionsAndTransport() {
		DynamicBlockConnections connections = TransportFixtures.pipeConnections().traits("brass").cap(box(5, 5, 4, 11, 11, 5))
				.straight(box(6, 6, 0, 10, 10, 16)).mergeFaces(true);
		DynamicContentDefinition pipe = TransportFixtures.definition("brass_pipe",
				TransportFixtures.model(box(5, 5, 5, 11, 11, 11)),
				TransportFixtures.block(DynamicBlockShape.CUSTOM, false), connections,
				DynamicTransportSpec.conduit(DynamicConduit.fluidPipe(250, true)), null);
		DynamicContentDefinition tank = TransportFixtures.definition("iron_tank",
				TransportFixtures.model(box(1, 0, 1, 15, 16, 15)),
				TransportFixtures.block(DynamicBlockShape.CUSTOM, true), null,
				DynamicTransportSpec.machine(DynamicEnergyBuffer.of(1000, 10, 0),
						DynamicFluidTank.of(8000).accepting("water", "molten_iron").contentsBox(2, 1, 2, 14, 15, 14),
						DynamicTransportPort.of(DynamicTransportMedium.FLUID, DynamicPortSide.UP, DynamicPortMode.IN),
						DynamicTransportPort.of(DynamicTransportMedium.FLUID, DynamicPortSide.FRONT, DynamicPortMode.OUT),
						DynamicTransportPort.of(DynamicTransportMedium.ENERGY, DynamicPortSide.ALL, DynamicPortMode.IN)),
				TICK_BEHAVIOR);
		List<DynamicContentDefinition> decoded = DynamicContentJson.decode(
				DynamicContentJson.encode(UUID.randomUUID(), 3, List.of(pipe, tank))).definitions();
		DynamicContentDefinition pipeBack = decoded.stream().filter(d -> d.name().equals("brass_pipe")).findFirst().orElseThrow();
		DynamicContentDefinition tankBack = decoded.stream().filter(d -> d.name().equals("iron_tank")).findFirst().orElseThrow();
		assertEquals(connections.connectTo(), pipeBack.connections().connectTo());
		assertEquals(connections.traits(), pipeBack.connections().traits());
		assertEquals(connections.sides(), pipeBack.connections().sides());
		assertEquals(connections.arm(), pipeBack.connections().arm());
		assertEquals(connections.straight(), pipeBack.connections().straight());
		assertEquals(connections.cap(), pipeBack.connections().cap());
		assertTrue(pipeBack.connections().mergeFaces());
		assertNull(pipeBack.connections().armUp());
		assertEquals(pipe.transport(), pipeBack.transport());
		assertEquals(tank.transport().energy(), tankBack.transport().energy());
		assertEquals(tank.transport().ports(), tankBack.transport().ports());
		assertEquals(tank.transport().tank(), tankBack.transport().tank());
		assertArrayEquals(new float[] {2, 1, 2, 14, 15, 14}, tankBack.transport().tank().contentsBox());
	}

	@Test
	void definitionsRejectIncoherentTransport() {
		var model = TransportFixtures.model(box(5, 5, 5, 11, 11, 11));
		var custom = TransportFixtures.block(DynamicBlockShape.CUSTOM, false);
		// a cable without visible connections
		assertThrows(IllegalArgumentException.class, () -> TransportFixtures.definition("bare_cable", model, custom, null,
				DynamicTransportSpec.conduit(DynamicConduit.cable(64)), null));
		// item ports without an inventory
		assertThrows(IllegalArgumentException.class, () -> TransportFixtures.definition("hollow", model, custom, null,
				DynamicTransportSpec.machine(null, null,
						DynamicTransportPort.of(DynamicTransportMedium.ITEM, DynamicPortSide.ALL, DynamicPortMode.IN)), null));
		// a belt that is not directional
		assertThrows(IllegalArgumentException.class, () -> TransportFixtures.definition("belt", model, custom, null,
				DynamicTransportSpec.conduit(DynamicConduit.belt(2)), null));
		// connections need a custom model
		assertThrows(IllegalArgumentException.class, () -> TransportFixtures.definition("cube_fence", model,
				TransportFixtures.block(DynamicBlockShape.FULL_CUBE, false), TransportFixtures.pipeConnections(), null, null));
		// tick behavior without a buffer
		assertThrows(IllegalArgumentException.class, () -> TransportFixtures.definition("idle", model, custom, null, null,
				TICK_BEHAVIOR));
		// ports need their buffer
		assertThrows(IllegalArgumentException.class, () -> DynamicTransportSpec.machine(null, null,
				DynamicTransportPort.of(DynamicTransportMedium.ENERGY, DynamicPortSide.ALL, DynamicPortMode.OUT)));
		// conduits carry their medium only
		assertThrows(IllegalArgumentException.class, () -> new DynamicConduit(DynamicTransportMedium.FLUID,
				DynamicConduitKind.CABLE, 10, false, 0));
		assertThrows(IllegalArgumentException.class, () -> DynamicConduit.belt(20));
	}

	@Test
	void portSidesTurnWithFacing() {
		assertTrue(DynamicPortSide.FRONT.covers(net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.EAST));
		assertTrue(DynamicPortSide.BACK.covers(net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.EAST));
		assertTrue(DynamicPortSide.UP.covers(net.minecraft.core.Direction.UP, net.minecraft.core.Direction.SOUTH));
		assertTrue(DynamicPortSide.SIDES.covers(net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.WEST));
		assertTrue(!DynamicPortSide.SIDES.covers(net.minecraft.core.Direction.DOWN, net.minecraft.core.Direction.WEST));
	}

	@Test
	void fluidNamesResolveVanillaAndRejectUnknown() {
		assertEquals("water", TransportFluids.name(net.minecraft.world.level.material.Fluids.WATER));
		assertEquals("lava", TransportFluids.name(net.minecraft.world.level.material.Fluids.FLOWING_LAVA));
		assertEquals(net.minecraft.world.level.material.Fluids.WATER, TransportFluids.resolve("water"));
		assertNull(TransportFluids.resolve("deleted_goo"));
		assertTrue(TransportFluids.accepts(DynamicFluidTank.of(1000), "anything"));
		assertTrue(TransportFluids.accepts(DynamicFluidTank.of(1000).accepting("minecraft:water"), "water"));
		assertTrue(!TransportFluids.accepts(DynamicFluidTank.of(1000).accepting("lava"), "water"));
		assertEquals(DynamicContentType.BLOCK, DynamicContentType.BLOCK);
	}
}
