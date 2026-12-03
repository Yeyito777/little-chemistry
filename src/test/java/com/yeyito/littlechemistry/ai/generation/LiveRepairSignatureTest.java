package com.yeyito.littlechemistry.ai.generation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

final class LiveRepairSignatureTest {
	@Test
	void sameExceptionAtOtherCoordinatesMatches() {
		String first = "Reported by remote client x\nWhere: live hook\nThread: server thread\n"
				+ "java.lang.IndexOutOfBoundsException: Index 12 out of bounds for length 3\n\tat Foo.bar(Foo.java:10)\n";
		String second = "Where: live hook\nThread: server thread\n"
				+ "java.lang.IndexOutOfBoundsException: Index 40 out of bounds for length 7\n\tat Foo.bar(Foo.java:11)\n";
		assertEquals(LiveRepairService.signature(first), LiveRepairService.signature(second));
	}

	@Test
	void differentExceptionsDiffer() {
		String npe = "Where: tick\nThread: server thread\njava.lang.NullPointerException: level is null\n";
		String cce = "Where: tick\nThread: server thread\njava.lang.ClassCastException: A cannot be cast to B\n";
		assertNotEquals(LiveRepairService.signature(npe), LiveRepairService.signature(cce));
	}
}
