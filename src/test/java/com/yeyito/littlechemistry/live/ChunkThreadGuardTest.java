package com.yeyito.littlechemistry.live;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChunkThreadGuardTest {
	/**
	 * Why ChunkMapUnsavedGuardMixin defers marks made during the eager-save walk: ChunkMap walks its eager-save set
	 * with an iterator and removes each saved chunk; a chunk added while the walk sits on the last entry (a chunk load
	 * nested inside the save) leaves the set with no tail, and the next add throws exactly the server crash.
	 */
	@Test
	void addingDuringTheSaveWalkBreaksTheEagerSaveSet() {
		LongLinkedOpenHashSet chunksToEagerlySave = new LongLinkedOpenHashSet();
		chunksToEagerlySave.add(1L);
		LongIterator walk = chunksToEagerlySave.iterator();
		walk.nextLong();
		chunksToEagerlySave.add(2L);
		walk.remove();
		ArrayIndexOutOfBoundsException crash = assertThrows(ArrayIndexOutOfBoundsException.class,
				() -> chunksToEagerlySave.add(3L));
		assertEquals("Index -1 out of bounds for length 33", crash.getMessage()); // crash-2026-12-05_04.35.58
	}

	private static StackTraceElement frame(String type, String method, int line) {
		return new StackTraceElement(type, method, type + ".java", line);
	}

	@Test
	void numberedThreadsOfOnePoolShareASite() {
		StackTraceElement[] frames = {
				frame(ChunkThreadGuard.class.getName(), "report", 10),
				frame("net.minecraft.world.level.chunk.LevelChunk", "littleChemistry$reportOffThread", 1),
				frame("net.minecraft.world.level.chunk.LevelChunk", "markUnsaved", 175),
				frame("GeneratedBehaviorImpl", "onTick", 42)};
		assertEquals(ChunkThreadGuard.siteKey("k", "Worker-Main-3", frames),
				ChunkThreadGuard.siteKey("k", "Worker-Main-11", frames));
	}

	@Test
	void callerIsTheFirstOwnFrameBelowTheGuard() {
		StackTraceElement generated = frame("GeneratedBehaviorImpl", "onTick", 42);
		StackTraceElement[] frames = {
				frame(ChunkThreadGuard.class.getName(), "report", 10),
				frame("net.minecraft.world.level.chunk.LevelChunk", "handler$a$little_chemistry$littleChemistry$reportOffThread", 1),
				frame("net.minecraft.world.level.chunk.LevelChunk", "markUnsaved", 175),
				generated};
		assertEquals(generated, ChunkThreadGuard.callerFrame(frames));
		assertEquals(null, ChunkThreadGuard.callerFrame(new StackTraceElement[] {
				frame("net.minecraft.server.level.ThreadedLevelLightEngine", "lightChunk", 1)}));
	}

	@Test
	void guardFramesAreLeftOutAndCallersSeparateSites() {
		StackTraceElement[] first = {
				frame(ChunkThreadGuard.class.getName(), "offThread", 1),
				frame("net.minecraft.world.level.chunk.LevelChunk", "markUnsaved", 175),
				frame("a.Caller", "run", 1)};
		StackTraceElement[] second = {
				frame(ChunkThreadGuard.class.getName(), "offThread", 1),
				frame("net.minecraft.world.level.chunk.LevelChunk", "markUnsaved", 175),
				frame("b.Caller", "run", 1)};
		String key = ChunkThreadGuard.siteKey("k", "t", first);
		assertFalse(key.contains(ChunkThreadGuard.class.getName()));
		assertNotEquals(key, ChunkThreadGuard.siteKey("k", "t", second));
	}
}
