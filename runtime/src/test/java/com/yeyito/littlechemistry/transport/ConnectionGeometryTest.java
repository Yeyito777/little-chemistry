package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.yeyito.littlechemistry.transport.TransportFixtures.box;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionGeometryTest {
	@org.junit.jupiter.api.BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static final DynamicBlockModelElement NORTH_ARM = box(6, 6, 0, 10, 10, 6);

	private static void assertBox(DynamicBlockModelElement element, float... bounds) {
		assertEquals(bounds[0], element.fromX());
		assertEquals(bounds[1], element.fromY());
		assertEquals(bounds[2], element.fromZ());
		assertEquals(bounds[3], element.toX());
		assertEquals(bounds[4], element.toY());
		assertEquals(bounds[5], element.toZ());
	}

	@Test
	void northArmTurnsToEveryFace() {
		assertBox(ConnectionGeometry.turn(NORTH_ARM, Direction.EAST), 10, 6, 6, 16, 10, 10);
		assertBox(ConnectionGeometry.turn(NORTH_ARM, Direction.SOUTH), 6, 6, 10, 10, 10, 16);
		assertBox(ConnectionGeometry.turn(NORTH_ARM, Direction.WEST), 0, 6, 6, 6, 10, 10);
		assertBox(ConnectionGeometry.turn(NORTH_ARM, Direction.UP), 6, 10, 6, 10, 16, 10);
		assertBox(ConnectionGeometry.turn(NORTH_ARM, Direction.DOWN), 6, 0, 6, 10, 6, 10);
	}

	@Test
	void turnedFacesFollowTheirSides() {
		DynamicBlockModelElement onlyNorthFace = new DynamicBlockModelElement(6, 6, 0, 10, 10, 6, true,
				java.util.Map.of(Direction.NORTH, new com.yeyito.littlechemistry.content.DynamicBlockModelFace("metal", null)));
		assertTrue(ConnectionGeometry.turn(onlyNorthFace, Direction.EAST).faces().containsKey(Direction.EAST));
		assertTrue(ConnectionGeometry.turn(onlyNorthFace, Direction.UP).faces().containsKey(Direction.UP));
		assertTrue(ConnectionGeometry.turn(onlyNorthFace, Direction.DOWN).faces().containsKey(Direction.DOWN));
	}

	@Test
	void armsCapsStraightAndMergedFaces() {
		DynamicBlockModelElement core = box(5, 5, 5, 11, 11, 11);
		DynamicBlockModelElement straight = box(6, 6, 0, 10, 10, 16);
		DynamicBlockModelElement flange = box(5, 5, 4, 11, 11, 5);
		DynamicBlockConnections connections = TransportFixtures.pipeConnections().straight(straight).cap(flange)
				.mergeFaces(true);
		int ns = ConnectionGeometry.bit(Direction.NORTH) | ConnectionGeometry.bit(Direction.SOUTH);
		List<DynamicBlockModelElement> run = ConnectionGeometry.build(List.of(core), connections, ns);
		// straight core + two arms + four caps on the unconnected faces
		assertEquals(1 + 2 + 4, run.size());
		assertFalse(run.getFirst().faces().containsKey(Direction.NORTH), "merged face on a joined side is hidden");
		assertFalse(run.getFirst().faces().containsKey(Direction.SOUTH));
		int ew = ConnectionGeometry.bit(Direction.EAST) | ConnectionGeometry.bit(Direction.WEST);
		assertBox(ConnectionGeometry.build(List.of(core), connections, ew).getFirst(), 0, 6, 6, 16, 10, 10);
		List<DynamicBlockModelElement> alone = ConnectionGeometry.build(List.of(core), connections, 0);
		assertEquals(1 + 6, alone.size());
	}

	@Test
	void elementListsAreCachedByIdentity() {
		List<DynamicBlockModelElement> core = List.of(box(5, 5, 5, 11, 11, 11));
		DynamicBlockConnections connections = TransportFixtures.pipeConnections();
		assertSame(ConnectionGeometry.elements(core, connections, 3), ConnectionGeometry.elements(core, connections, 3));
	}

	@Test
	void worldMasksTurnWithFacing() {
		int east = ConnectionGeometry.bit(Direction.EAST);
		assertEquals(ConnectionGeometry.bit(Direction.NORTH), ConnectionGeometry.toLocal(east, Direction.EAST));
		assertEquals(ConnectionGeometry.bit(Direction.UP), ConnectionGeometry.toLocal(ConnectionGeometry.bit(Direction.UP),
				Direction.SOUTH));
	}

	@Test
	void rulesAndPartsAreValidated() {
		assertThrows(IllegalArgumentException.class, () -> DynamicBlockConnections.to("sometimes"));
		assertThrows(IllegalArgumentException.class, () -> DynamicBlockConnections.to("tag:Fences"));
		DynamicBlockConnections.to("same", "solid", "trait:hedge", "tag:minecraft:fences", "block:minecraft:chest");
		DynamicBlockConnections.to("energy", "fluid", "item", "port");
		assertThrows(IllegalArgumentException.class, () -> DynamicBlockConnections.to(
				"same", "solid", "energy", "fluid", "item", "port", "trait:a", "trait:b", "trait:c"));
		DynamicBlockModelElement rotated = NORTH_ARM.rotated(
				new com.yeyito.littlechemistry.content.DynamicBlockElementRotation(8, 8, 8, 0, 45, 0, false));
		assertThrows(IllegalArgumentException.class, () -> DynamicBlockConnections.to("same").arm(rotated));
	}
}
