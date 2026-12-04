package com.yeyito.littlechemistry.content;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicRigExpressionTest {
	private static final DynamicRig.SourceTable SOURCES =
			new DynamicRig.SourceTable(DynamicRigSource.ENTITY, List.of("engine_on", "throttle"));

	private static double eval(String expression, double... assignments) {
		double[] values = new double[DynamicRigSource.COUNT + 2];
		for (int index = 0; index + 1 < assignments.length; index += 2) values[(int) assignments[index]] = assignments[index + 1];
		return SOURCES.parse(expression).evaluate(values);
	}

	@Test
	void arithmeticPrecedenceAndFolding() {
		assertEquals(7, eval("1 + 2 * 3"));
		assertEquals(9, eval("(1 + 2) * 3"));
		assertEquals(-4, eval("-2 * 2"));
		assertEquals(1, eval("7 % 3"));
		assertEquals(2, eval("-1 % 3"), "modulo wraps like Molang's positive remainder");
		assertEquals(0, eval("1 / 0"), "division by zero is 0, not infinity");
		assertTrue(SOURCES.parse("sin(90) * 2 + max(1, 3)").isConstant());
	}

	@Test
	void trigonometryUsesDegreesLikeMolang() {
		assertEquals(1, eval("sin(90)"), 1e-9);
		assertEquals(-1, eval("cos(180)"), 1e-9);
		int time = DynamicRigSource.TIME.slot();
		assertEquals(0, eval("sin(time * 360)", time, 1.0), 1e-9);
		assertEquals(1, eval("sin(time * 360)", time, 0.25), 1e-9);
	}

	@Test
	void sourcesStatesComparisonsAndTernary() {
		int speed = DynamicRigSource.SPEED.slot();
		int throttle = DynamicRigSource.COUNT + 1;
		assertEquals(1, eval("speed > 0.5", speed, 2));
		assertEquals(30, eval("state.throttle > 0 ? 30 : -5", throttle, 0.1));
		assertEquals(-5, eval("state.throttle > 0 ? 30 : -5"));
		assertEquals(1, eval("!state.engine_on"));
		assertEquals(0, eval("speed > 1 && state.engine_on", speed, 2));
		assertEquals(0.5, eval("clamp(speed / 10, 0, 1)", speed, 5));
		assertEquals(5, eval("lerp(0, 10, 0.5)"));
		assertEquals(1, eval("pulse(1, 0.25, time)", DynamicRigSource.TIME.slot(), 3.1));
		assertEquals(0, eval("pulse(1, 0.25, time)", DynamicRigSource.TIME.slot(), 3.5));
	}

	@Test
	void errorsNameThePositionAndTheValidSources() {
		var unknown = assertThrows(IllegalArgumentException.class, () -> SOURCES.parse("sin(tme * 360)"));
		assertTrue(unknown.getMessage().contains("unknown source 'tme'"), unknown.getMessage());
		assertTrue(unknown.getMessage().contains("column 5"), unknown.getMessage());
		assertTrue(unknown.getMessage().contains("walk_amount"), unknown.getMessage());
		assertTrue(unknown.getMessage().contains("state.engine_on"), unknown.getMessage());
		var function = assertThrows(IllegalArgumentException.class, () -> SOURCES.parse("wobble(time)"));
		assertTrue(function.getMessage().contains("functions: sin(deg)"), function.getMessage());
		var arity = assertThrows(IllegalArgumentException.class, () -> SOURCES.parse("clamp(time, 1)"));
		assertTrue(arity.getMessage().contains("clamp takes 3 arguments"), arity.getMessage());
		assertThrows(IllegalArgumentException.class, () -> SOURCES.parse("1 +"));
		assertThrows(IllegalArgumentException.class, () -> SOURCES.parse("(1"));
		var armorOnly = new DynamicRig.SourceTable(EnumSet.of(DynamicRigSource.TIME), List.of());
		assertThrows(IllegalArgumentException.class, () -> armorOnly.parse("speed"));
	}

	@Test
	void nonFiniteResultsCollapseToZero() {
		assertEquals(0, eval("sqrt(-1)"));
		assertEquals(0, eval("1e308 * 1e308 * time", DynamicRigSource.TIME.slot(), 1));
	}
}
