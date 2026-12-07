package com.yeyito.littlechemistry.worldgen;

import net.minecraft.server.level.FullChunkStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A deletion sweeps only chunks that are ready to send. A border chunk loaded at that moment gets no load event when a
 * player later walks up to it, so it is re-checked when it starts ticking.
 */
final class NaturalWorldgenSweepTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void aBorderChunkIsRecheckedWhenItStartsTicking() {
		assertTrue(NaturalWorldgen.startsTicking(FullChunkStatus.FULL, FullChunkStatus.BLOCK_TICKING));
		assertTrue(NaturalWorldgen.startsTicking(FullChunkStatus.FULL, FullChunkStatus.ENTITY_TICKING));
		assertTrue(NaturalWorldgen.startsTicking(FullChunkStatus.INACCESSIBLE, FullChunkStatus.ENTITY_TICKING));
	}

	@Test
	void chunksThatStayTickingOrStopTickingAreNotRechecked() {
		assertFalse(NaturalWorldgen.startsTicking(FullChunkStatus.BLOCK_TICKING, FullChunkStatus.ENTITY_TICKING));
		assertFalse(NaturalWorldgen.startsTicking(FullChunkStatus.ENTITY_TICKING, FullChunkStatus.BLOCK_TICKING));
		assertFalse(NaturalWorldgen.startsTicking(FullChunkStatus.ENTITY_TICKING, FullChunkStatus.FULL));
		assertFalse(NaturalWorldgen.startsTicking(FullChunkStatus.INACCESSIBLE, FullChunkStatus.FULL));
	}
}
