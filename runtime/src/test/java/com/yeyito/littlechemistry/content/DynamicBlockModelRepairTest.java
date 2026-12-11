package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicBlockModelRepairTest {
	private static final Function<String, int[]> SIXTEEN = id -> new int[] {16, 16};

	private static DynamicBlockModelElement box(float x0, float y0, float z0, float x1, float y1, float z1, String texture) {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(texture, null));
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, true, faces);
	}

	@Test
	void flushDetailIsMovedOutInFrontOfTheBody() {
		// a 4 px band sitting flush on the north face of a body, different texture: they flicker
		List<DynamicBlockModelElement> elements = List.of(box(2, 0, 2, 14, 12, 14, "body"),
				box(2, 4, 2, 14, 8, 3, "band"));
		assertEquals(1, DynamicBlockModelRepair.fights(elements, SIXTEEN).stream()
				.filter(f -> f.a().direction() == Direction.NORTH).count());
		var result = DynamicBlockModelRepair.repairElements(elements, SIXTEEN, "");
		assertTrue(result.report().zFightPairs() >= 1);
		assertEquals(List.of(), DynamicBlockModelRepair.fights(result.value(), SIXTEEN));
		DynamicBlockModelElement band = result.value().get(1);
		assertEquals(2 - DynamicBlockModelRepair.NUDGE, band.fromZ(), 1e-5);
		assertEquals(box(2, 0, 2, 14, 12, 14, "body"), result.value().get(0));
		// default crops stay default: they follow the element, so its texels stay put in the block
		assertNull(band.faces().get(Direction.NORTH).uv());
	}

	@Test
	void sameTexelsDoNotFight() {
		List<DynamicBlockModelElement> elements = List.of(box(0, 0, 0, 8, 8, 8, "stone"), box(0, 0, 0, 8, 4, 8, "stone"));
		// same texture, default crops: wherever both draw, they draw the same texel
		assertTrue(DynamicBlockModelRepair.fights(elements, SIXTEEN).isEmpty());
	}

	@Test
	void faceAtTheElementLimitIsSetBackInstead() {
		List<DynamicBlockModelElement> elements = List.of(box(-16, 0, 0, 0, 4, 16, "a"), box(-16, 0, 4, -8, 2, 8, "b"));
		var result = DynamicBlockModelRepair.repairElements(elements, SIXTEEN, "");
		assertEquals(List.of(), DynamicBlockModelRepair.fights(result.value(), SIXTEEN));
		// b's west face cannot move past -16, so a's west face went back
		assertEquals(-16 + DynamicBlockModelRepair.NUDGE, result.value().get(0).fromX(), 1e-5);
	}

	@Test
	void coplanarFacesOfDifferentlyRotatedElementsAreFound() {
		DynamicBlockModelElement left = box(2, 10, 0, 10, 11, 16, "roof").rotated(
				new DynamicBlockElementRotation(8, 10, 8, 0, 0, 30, false));
		DynamicBlockModelElement right = box(6, 10, 0, 14, 11, 16, "roof_dark").rotated(
				new DynamicBlockElementRotation(8, 10, 8, 0, 0, -30, false));
		// both north faces lie in z = 0 (a z rotation keeps them there) and cross near the ridge
		assertFalse(DynamicBlockModelRepair.fights(List.of(left, right), SIXTEEN).isEmpty());
		var result = DynamicBlockModelRepair.repairElements(List.of(left, right), SIXTEEN, "");
		assertEquals(List.of(), DynamicBlockModelRepair.fights(result.value(), SIXTEEN));
	}

	@Test
	void stretchedUvIsRecroppedAtSixteenPixelsPerBlock() {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		faces.put(Direction.NORTH, new DynamicBlockModelFace("flue", new DynamicBlockUv(0, 0, 8, 8)));
		// a 4 x 12 px face showing an 8x8 window: texels drawn 3x taller than wide
		DynamicBlockModelElement element = new DynamicBlockModelElement(6, 2, 6, 10, 14, 10, true, faces);
		DynamicBlockUv fixed = DynamicBlockModelRepair.unstretched(element, Direction.NORTH,
				faces.get(Direction.NORTH), new int[] {16, 16});
		assertNotNull(fixed);
		assertEquals(4, fixed.u1() - fixed.u0(), 1e-5);
		assertEquals(12, fixed.v1() - fixed.v0(), 1e-5);
		assertEquals(2, fixed.u0(), 1e-5); // centred, on whole texels
		assertEquals(0, fixed.v0(), 1e-5); // and inside the texture
		// a proportional uv is left alone, and so are thin bars
		assertNull(DynamicBlockModelRepair.unstretched(element, Direction.NORTH,
				new DynamicBlockModelFace("flue", new DynamicBlockUv(0, 0, 4, 12)), new int[] {16, 16}));
		DynamicBlockModelElement bar = new DynamicBlockModelElement(7, 0, 7, 9, 16, 9, true, faces);
		assertNull(DynamicBlockModelRepair.unstretched(bar, Direction.NORTH, faces.get(Direction.NORTH),
				new int[] {16, 16}));
	}

	@Test
	void cropThatWouldLoseMostOfThePictureIsLeftAlone() {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		// a lantern handle: a 6x16 ring texture on a 4 x 4 px face; at 16 px/block only a 4x4 piece of it would show
		faces.put(Direction.NORTH, new DynamicBlockModelFace("chain", new DynamicBlockUv(5, 0, 11, 16)));
		DynamicBlockModelElement handle = new DynamicBlockModelElement(6, 12, 7.5F, 10, 16, 8.5F, false, faces);
		assertNull(DynamicBlockModelRepair.unstretched(handle, Direction.NORTH, faces.get(Direction.NORTH),
				new int[] {16, 16}));
		var result = DynamicBlockModelRepair.repairElements(List.of(handle), SIXTEEN, "");
		assertFalse(result.report().changed());
		assertEquals(List.of(handle), result.value());
	}

	@Test
	void faceLargerThanItsTextureKeepsSquareTexels() {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		faces.put(Direction.UP, new DynamicBlockModelFace("top", new DynamicBlockUv(0, 0, 16, 16)));
		// 32 x 16 px top over two cells with one 16x16 texture: the best is 8 px/block, square
		DynamicBlockModelElement wide = new DynamicBlockModelElement(-8, 0, 0, 24, 1, 16, true, faces);
		DynamicBlockUv fixed = DynamicBlockModelRepair.unstretched(wide, Direction.UP, faces.get(Direction.UP),
				new int[] {16, 16});
		assertNotNull(fixed);
		assertEquals(16, fixed.u1() - fixed.u0(), 1e-5);
		assertEquals(8, fixed.v1() - fixed.v0(), 1e-5);
	}

	@Test
	void explicitUvOfASideFaceExtendsWithTheNudge() {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		faces.put(Direction.EAST, new DynamicBlockModelFace("trim", new DynamicBlockUv(4, 4, 8, 8)));
		faces.put(Direction.NORTH, new DynamicBlockModelFace("trim", new DynamicBlockUv(4, 4, 8, 8)));
		DynamicBlockModelElement element = new DynamicBlockModelElement(4, 4, 4, 8, 8, 8, false, faces);
		DynamicBlockModelElement moved = DynamicBlockModelRepair.move(element, Direction.NORTH, 0.1F);
		// the east face grew 0.1 px toward the north (its u runs north at 16 - z): u1 moves by 0.1
		DynamicBlockUv east = moved.faces().get(Direction.EAST).uv();
		assertEquals(4, east.u0(), 1e-4);
		assertEquals(8.1F, east.u1(), 1e-4);
		assertEquals(new DynamicBlockUv(4, 4, 8, 8), moved.faces().get(Direction.NORTH).uv());
	}

	@Test
	void repairIsIdempotent() {
		List<DynamicBlockModelElement> elements = List.of(box(2, 0, 2, 14, 12, 14, "body"),
				box(2, 4, 2, 14, 8, 3, "band"), box(13, 0, 2, 14, 12, 14, "trim"));
		var once = DynamicBlockModelRepair.repairElements(elements, SIXTEEN, "");
		var twice = DynamicBlockModelRepair.repairElements(once.value(), SIXTEEN, "");
		assertFalse(twice.report().changed());
		assertEquals(once.value(), twice.value());
	}
}
