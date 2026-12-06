package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.WorkstationSlotAction;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.yeyito.littlechemistry.behavior.WorkstationSlotAction.EXTRACT;
import static com.yeyito.littlechemistry.behavior.WorkstationSlotAction.INSERT;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Hopper/pipe access to a workstation without its own automation rule follows the vanilla furnace. */
class WorkstationAutomationDefaultsTest {
	private static final Direction[] FACES = {Direction.UP, Direction.DOWN, Direction.NORTH, Direction.EAST, null};

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.COBBLESTONE, Items.BUCKET, Items.COAL)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
	}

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

	private static String row(List<DynamicWorkstationSlot> slots, ItemStack stack, WorkstationSlotAction action) {
		StringBuilder out = new StringBuilder();
		for (Direction face : FACES) {
			out.append(face == null ? "none" : face.getName()).append(':');
			for (int index = 0; index < slots.size(); index++) {
				if (WorkstationAutomationDefaults.allows(slots, index, stack, action, face)) {
					out.append(slots.get(index).id()).append(',');
				}
			}
			out.append(' ');
		}
		return out.toString().strip();
	}

	@Test
	void hoppersBelowTakeOnlyResultsNeverInputsOrFuel() {
		ItemStack ore = new ItemStack(Items.COBBLESTONE);
		assertEquals("up:output, down:output, north:output, east:output, none:output,",
				row(FURNACE_LIKE, ore, EXTRACT));
		assertEquals("up:output,residue, down:output,residue, north:output,residue, east:output,residue, "
				+ "none:output,residue,", row(PRESS_LIKE, ore, EXTRACT));
	}

	@Test
	void anEmptyBucketLeftInTheFuelSlotLeavesThroughTheBottomLikeVanilla() {
		assertEquals("up:output, down:fuel,output, north:output, east:output, none:output,",
				row(FURNACE_LIKE, new ItemStack(Items.BUCKET), EXTRACT));
	}

	@Test
	void topFillsInputsAndSidesFillFuelLikeAFurnace() {
		assertEquals("up:charge,flux, down:fuel, north:fuel, east:fuel, none:charge,flux,fuel,",
				row(FURNACE_LIKE, new ItemStack(Items.COAL), INSERT));
	}

	@Test
	void stationsWithoutFuelTakeInputsFromEveryFace() {
		assertEquals("up:material,vessel, down:material,vessel, north:material,vessel, east:material,vessel, "
				+ "none:material,vessel,", row(PRESS_LIKE, new ItemStack(Items.COBBLESTONE), INSERT));
	}

	@Test
	void aFuelOnlyStationIsStillFedFromAbove() {
		List<DynamicWorkstationSlot> generator = List.of(slot("coal", DynamicWorkstationSlotRole.FUEL),
				slot("output", DynamicWorkstationSlotRole.OUTPUT));
		assertEquals("up:coal, down:coal, north:coal, east:coal, none:coal,",
				row(generator, new ItemStack(Items.COAL), INSERT));
	}

	@Test
	void storageAndCatalystSlotsFollowTheirRoles() {
		List<DynamicWorkstationSlot> slots = List.of(slot("bait", DynamicWorkstationSlotRole.CATALYST),
				slot("buffer", DynamicWorkstationSlotRole.STORAGE), slot("output", DynamicWorkstationSlotRole.OUTPUT));
		ItemStack stack = new ItemStack(Items.COBBLESTONE);
		assertEquals("up:bait,buffer, down:bait,buffer, north:bait,buffer, east:bait,buffer, none:bait,buffer,",
				row(slots, stack, INSERT));
		assertEquals("up:buffer,output, down:buffer,output, north:buffer,output, east:buffer,output, "
				+ "none:buffer,output,", row(slots, stack, EXTRACT));
	}
}
