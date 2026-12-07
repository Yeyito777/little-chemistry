package com.yeyito.littlechemistry.live;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class TickGuardTest {
	private static IllegalArgumentException thrownAt(String className, String method) {
		IllegalArgumentException failure = new IllegalArgumentException("Unknown workstation UI channel: heat");
		failure.setStackTrace(new StackTraceElement[] {
				new StackTraceElement(className, method, "X.java", 1),
				new StackTraceElement("net.minecraft.server.level.ServerPlayer", "tick", "ServerPlayer.java", 672)});
		return failure;
	}

	@Test
	void ownFailuresAreSkippedAndForeignOnesStillCrash() {
		IllegalArgumentException own = thrownAt("com.yeyito.littlechemistry.content.DynamicBlockEntity", "uiState");
		assertNotNull(TickGuard.ownFrame(own));
		assertDoesNotThrow(() -> TickGuard.handle(own, "entity"));

		IllegalStateException generated = new IllegalStateException("boom");
		generated.setStackTrace(new StackTraceElement[] {new StackTraceElement("GeneratedBehaviorImpl", "lambda$2", null, 9)});
		assertDoesNotThrow(() -> TickGuard.handle(new RuntimeException("wrapped", generated), "block entity"));

		IllegalArgumentException mixin = thrownAt("net.minecraft.world.entity.LivingEntity",
				"handler$zgm000$little_chemistry$thinAir");
		assertNotNull(TickGuard.ownFrame(mixin));

		IllegalArgumentException foreign = thrownAt("net.minecraft.world.entity.monster.Zombie", "tick");
		assertNull(TickGuard.ownFrame(foreign));
		assertSame(foreign, assertThrows(IllegalArgumentException.class, () -> TickGuard.handle(foreign, "entity")));
	}
}
