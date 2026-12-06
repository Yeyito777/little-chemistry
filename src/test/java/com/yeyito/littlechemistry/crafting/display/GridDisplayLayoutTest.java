package com.yeyito.littlechemistry.crafting.display;

import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout.Box;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout.Grid;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout.Placement;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout.Surface;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GridDisplayLayoutTest {
	private static final double EPSILON = 1e-9;

	@Test
	void craftingTableTopRowIsNorthAndLeftIsWest() {
		Placement[] placed = GridDisplayLayout.place(GridDisplayLayout.CRAFTING_TABLE,
				GridDisplayLayout.CRAFTING_TABLE_TOP, Direction.SOUTH);
		assertEquals(9, placed.length);
		double cell = (1 - 2 * GridDisplayLayout.INSET) / 3;
		for (Placement placement : placed) {
			int column = placement.slot() % 3;
			int row = placement.slot() / 3;
			assertEquals(0.5 + (column - 1) * cell, placement.x(), EPSILON, "slot " + placement.slot() + " x");
			assertEquals(0.5 + (row - 1) * cell, placement.z(), EPSILON, "slot " + placement.slot() + " z");
			assertEquals(1 + GridDisplayLayout.LIFT, placement.y(), EPSILON);
			assertEquals(0.0F, placement.yaw());
			assertEquals(0.25F, placement.size(), 1e-6F);
		}
		// Slot 0 is the north-west corner, slot 8 the south-east one.
		assertTrue(placed[0].x() < 0.5 && placed[0].z() < 0.5);
		assertTrue(placed[8].x() > 0.5 && placed[8].z() > 0.5);
	}

	@Test
	void itemsStayInsideTheTopWithoutTouching() {
		Placement[] placed = GridDisplayLayout.place(GridDisplayLayout.CRAFTING_TABLE,
				GridDisplayLayout.CRAFTING_TABLE_TOP, Direction.SOUTH);
		for (Placement a : placed) {
			assertTrue(a.x() - a.size() / 2 >= GridDisplayLayout.INSET - EPSILON);
			assertTrue(a.x() + a.size() / 2 <= 1 - GridDisplayLayout.INSET + EPSILON);
			for (Placement b : placed) {
				if (a == b) continue;
				double gap = Math.max(Math.abs(a.x() - b.x()), Math.abs(a.z() - b.z()));
				assertTrue(gap >= a.size() - EPSILON, "items " + a.slot() + " and " + b.slot() + " overlap");
			}
		}
	}

	@Test
	void workstationGridFollowsScreenPositionsOfInputsOnly() {
		List<DynamicWorkstationSlot> slots = new ArrayList<>();
		slots.add(slot("fuel", DynamicWorkstationSlotRole.FUEL, 0, 0));
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 3; column++) {
				slots.add(slot("in_" + row + "_" + column, DynamicWorkstationSlotRole.INPUT, 30 + column * 18, 17 + row * 18));
			}
		}
		slots.add(slot("out", DynamicWorkstationSlotRole.OUTPUT, 124, 35));
		Grid grid = GridDisplayLayout.workstationGrid(slots);
		assertNotNull(grid);
		assertEquals(3, grid.columnCount());
		assertEquals(3, grid.rowCount());
		assertEquals(9, grid.size());
		assertEquals(-1, grid.indexOf(0), "fuel is not part of the grid");
		assertEquals(-1, grid.indexOf(10), "output is not part of the grid");
		int index = grid.indexOf(1 + 5);
		assertEquals(2, grid.columns()[index]);
		assertEquals(1, grid.rows()[index]);
	}

	@Test
	void furnaceLikeInputsAreNoGrid() {
		assertNull(GridDisplayLayout.workstationGrid(List.of(
				slot("ore", DynamicWorkstationSlotRole.INPUT, 56, 17),
				slot("fuel", DynamicWorkstationSlotRole.FUEL, 56, 53),
				slot("out", DynamicWorkstationSlotRole.OUTPUT, 116, 35))));
		List<DynamicWorkstationSlot> row = new ArrayList<>();
		for (int column = 0; column < 5; column++) {
			row.add(slot("in" + column, DynamicWorkstationSlotRole.INPUT, 20 + column * 18, 30));
		}
		assertNull(GridDisplayLayout.workstationGrid(row), "a single row of inputs is no grid");
	}

	@Test
	void fullCubeTopIsItsTopFace() {
		Surface top = GridDisplayLayout.surface(List.of(new Box(0, 0, 0, 1, 1, 1)), List.of());
		assertEquals(new Surface(0, 0, 1, 1, 1), top);
	}

	@Test
	void tallCornerPostsAreSkippedForTheTabletop() {
		List<Box> boxes = new ArrayList<>();
		boxes.add(new Box(0, 0.75, 0, 1, 0.875, 1));
		boxes.add(new Box(0, 0, 0, 0.125, 1.0, 0.125));
		boxes.add(new Box(0.875, 0, 0.875, 1, 1.0, 1));
		Surface top = GridDisplayLayout.surface(boxes, List.of());
		assertNotNull(top);
		assertEquals(0.875, top.y(), EPSILON);
		assertEquals(0, top.minX(), EPSILON);
		assertEquals(1, top.maxZ(), EPSILON);
	}

	@Test
	void coveredTopIsRejectedAndThinModelsHaveNone() {
		// A table under a lid: the top level is the lid, a thin plate; with the lid there is no free table top below.
		List<Box> lidded = List.of(new Box(0, 0, 0, 1, 0.5, 1), new Box(0, 0.6, 0, 1, 0.65, 1));
		assertEquals(0.65, GridDisplayLayout.surface(lidded, List.of()).y(), EPSILON);
		assertNull(GridDisplayLayout.surface(List.of(new Box(0.4, 0, 0.4, 0.6, 1, 0.6)), List.of()),
				"a pole has no top to lay a grid on");
		assertNull(GridDisplayLayout.surface(List.of(new Box(0, 0, 0, 1, 0.5, 1)),
				List.of(new Box(0, 0.4, 0, 1, 0.9, 0.5))), "a slanted cover over half the top blocks it");
	}

	@Test
	void multiCellTopSpansEveryCellAtTheSameHeight() {
		List<Box> boxes = new ArrayList<>();
		for (int x = 0; x < 2; x++) {
			for (int z = 0; z < 2; z++) boxes.add(new Box(x, 0.8125, z, x + 1, 0.9375, z + 1));
		}
		boxes.add(new Box(0.1, 0, 0.1, 0.3, 0.8125, 0.3));
		Surface top = GridDisplayLayout.surface(boxes, List.of());
		assertEquals(new Surface(0, 0, 2, 2, 0.9375), top);
		Grid sixBySix = grid(6, 6);
		Placement[] placed = GridDisplayLayout.place(sixBySix, top, Direction.NORTH);
		double cell = (2 - 2 * GridDisplayLayout.INSET) / 6;
		assertEquals((float) Math.min(cell * GridDisplayLayout.ITEM_FILL, GridDisplayLayout.MAX_ITEM), placed[0].size(), 1e-6);
		// Seen from the north front: row 0 is the south (far) row and column 0 is on the viewer's left, the east.
		assertEquals(2 - GridDisplayLayout.INSET - cell / 2, placed[0].x(), EPSILON);
		assertEquals(2 - GridDisplayLayout.INSET - cell / 2, placed[0].z(), EPSILON);
		assertEquals(180.0F, placed[0].yaw());
	}

	@Test
	void longGridTurnsToFitALongTop() {
		Surface longTop = new Surface(0, -1, 1, 1, 1);
		Placement[] placed = GridDisplayLayout.place(grid(6, 2), longTop, Direction.NORTH);
		double spanZ = 0;
		double spanX = 0;
		for (Placement a : placed) {
			for (Placement b : placed) {
				spanZ = Math.max(spanZ, Math.abs(a.z() - b.z()));
				spanX = Math.max(spanX, Math.abs(a.x() - b.x()));
			}
		}
		assertTrue(spanZ > spanX, "six columns run along the long north-south top");
	}

	@Test
	void turningFollowsAssemblyCellRotation() {
		Placement[] north = {new Placement(0, 0.5, 1, -0.5, 180.0F, 0.25F)};
		Placement east = GridDisplayLayout.turn(north, Direction.EAST)[0];
		// A point one block north of the root turns to one block east, like DynamicBlockAssemblyRuntime.rotateOffset.
		assertEquals(1.5, east.x(), EPSILON);
		assertEquals(0.5, east.z(), EPSILON);
		assertEquals(90.0F, Math.floorMod((int) east.yaw(), 360));
		Placement south = GridDisplayLayout.turn(north, Direction.SOUTH)[0];
		assertEquals(0.5, south.x(), EPSILON);
		assertEquals(1.5, south.z(), EPSILON);
		assertEquals(0, Math.floorMod((int) south.yaw(), 360));
		Placement west = GridDisplayLayout.turn(north, Direction.WEST)[0];
		assertEquals(-0.5, west.x(), EPSILON);
		assertEquals(0.5, west.z(), EPSILON);
		assertEquals(270, Math.floorMod((int) west.yaw(), 360));
	}

	@Test
	void yawPointsTheItemTopAway() {
		for (Direction away : new Direction[] {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
			double radians = Math.toRadians(GridDisplayLayout.yaw(away));
			// Rotation about +Y (Axis.YP) of the north vector (0, 0, -1).
			double x = -Math.sin(radians);
			double z = -Math.cos(radians);
			assertEquals(away.getStepX(), x, 1e-6, away + " x");
			assertEquals(away.getStepZ(), z, 1e-6, away + " z");
		}
	}

	private static Grid grid(int columns, int rows) {
		int[] slots = new int[columns * rows];
		int[] x = new int[slots.length];
		int[] y = new int[slots.length];
		for (int index = 0; index < slots.length; index++) {
			slots[index] = index;
			x[index] = index % columns * 18;
			y[index] = index / columns * 18;
		}
		return GridDisplayLayout.grid(slots, x, y);
	}

	private static DynamicWorkstationSlot slot(String id, DynamicWorkstationSlotRole role, int x, int y) {
		return new DynamicWorkstationSlot(id, role, x, y, 64, null, null);
	}
}
