package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.WorkstationSlotAction;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.yeyito.littlechemistry.behavior.WorkstationSlotAction.EXTRACT;
import static com.yeyito.littlechemistry.behavior.WorkstationSlotAction.INSERT;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Hopper/pipe access to a workstation without its own automation rule follows the vanilla furnace. */
class WorkstationAutomationDefaultsTest {
	private static final Direction[] FACES = {Direction.UP, Direction.DOWN, Direction.NORTH, Direction.EAST, null};

	private static DynamicWorkstationSlot slot(String id, DynamicWorkstationSlotRole role) {
		return new DynamicWorkstationSlot(id, role, 0, 0, 64, null, null);
	}

	/** smelting_tower: charge, flux, fuel, output. */
	private static final List<DynamicWorkstationSlot> FURNACE_LIKE = List.of(
			slot("charge", DynamicWorkstationSlotRole.INPUT), slot("flux", DynamicWorkstationSlotRole.INPUT),
			slot("fuel", DynamicWorkstationSlotRole.FUEL), slot("output", DynamicWorkstationSlotRole.OUTPUT));
	/** stone_press: material, vessel, output, residue. */
	private static final List<DynamicWorkstationSlot> PRESS_LIKE = List.of(
			slot("material", DynamicWorkstationSlotRole.INPUT), slot("vessel", DynamicWorkstationSlotRole.INPUT),
			slot("output", DynamicWorkstationSlotRole.OUTPUT), slot("residue", DynamicWorkstationSlotRole.BYPRODUCT));

	private static String row(List<DynamicWorkstationSlot> slots, boolean bucket, boolean fuelLike,
			WorkstationSlotAction action) {
		StringBuilder out = new StringBuilder();
		for (Direction face : FACES) {
			out.append(face == null ? "none" : face.getName()).append(':');
			for (int index = 0; index < slots.size(); index++) {
				if (WorkstationAutomationDefaults.allows(slots, index, bucket, fuelLike, action, face)) {
					out.append(slots.get(index).id()).append(',');
				}
			}
			out.append(' ');
		}
		return out.toString().strip();
	}

	@Test
	void hoppersBelowTakeOnlyResultsNeverInputsOrFuel() {
		assertEquals("up:output, down:output, north:output, east:output, none:output,",
				row(FURNACE_LIKE, false, true, EXTRACT));
		assertEquals("up:output,residue, down:output,residue, north:output,residue, east:output,residue, "
				+ "none:output,residue,", row(PRESS_LIKE, false, true, EXTRACT));
	}

	@Test
	void anEmptyBucketLeftInTheFuelSlotLeavesThroughTheBottomLikeVanilla() {
		assertEquals("up:output, down:fuel,output, north:output, east:output, none:output,",
				row(FURNACE_LIKE, true, true, EXTRACT));
	}

	@Test
	void topFillsInputsAndSidesFillFuelLikeAFurnace() {
		assertEquals("up:charge,flux, down:fuel, north:fuel, east:fuel, none:charge,flux,fuel,",
				row(FURNACE_LIKE, false, true, INSERT));
	}

	@Test
	void whatDoesNotBurnNeverJamsTheFuelSlotFromTheSides() {
		assertEquals("up:charge,flux, down: north: east: none:charge,flux,fuel,",
				row(FURNACE_LIKE, false, false, INSERT));
	}

	@Test
	void stationsWithoutFuelTakeInputsFromEveryFace() {
		assertEquals("up:material,vessel, down:material,vessel, north:material,vessel, east:material,vessel, "
				+ "none:material,vessel,", row(PRESS_LIKE, false, true, INSERT));
		assertEquals(row(PRESS_LIKE, false, true, INSERT), row(PRESS_LIKE, false, false, INSERT));
	}

	@Test
	void aFuelOnlyStationIsStillFedFromAbove() {
		List<DynamicWorkstationSlot> generator = List.of(slot("coal", DynamicWorkstationSlotRole.FUEL),
				slot("output", DynamicWorkstationSlotRole.OUTPUT));
		assertEquals("up:coal, down:coal, north:coal, east:coal, none:coal,",
				row(generator, false, true, INSERT));
		assertEquals("up: down: north: east: none:coal,", row(generator, false, false, INSERT));
	}

	@Test
	void storageAndCatalystSlotsFollowTheirRoles() {
		List<DynamicWorkstationSlot> slots = List.of(slot("bait", DynamicWorkstationSlotRole.CATALYST),
				slot("buffer", DynamicWorkstationSlotRole.STORAGE), slot("output", DynamicWorkstationSlotRole.OUTPUT));
		assertEquals("up:bait,buffer, down:bait,buffer, north:bait,buffer, east:bait,buffer, none:bait,buffer,",
				row(slots, false, true, INSERT));
		assertEquals("up:buffer,output, down:buffer,output, north:buffer,output, east:buffer,output, "
				+ "none:buffer,output,", row(slots, false, true, EXTRACT));
	}
}
