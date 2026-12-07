package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CompiledBehaviorCacheTest {
	private static final String SOURCE = """
			public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.LiveFeature {
			    public GeneratedBehaviorImpl() {}
			    @Override public void enable(com.yeyito.littlechemistry.live.Live live) { Helper.count++; }
			    public int helperValue() { return new Helper().value(); }
			    static final class Helper {
			        static int count;
			        int value() { return 42; }
			    }
			}
			""";

	@Test
	void anUnchangedBehaviorLoadsFromDiskWithoutTheCompiler(@TempDir Path directory) throws Exception {
		CompiledBehaviorCache cache = new CompiledBehaviorCache(directory, "minecraft@26.3\nlittle_chemistry@5.5.4");
		assertNull(cache.load(SOURCE));
		DynamicBehaviorCompiler.Compiled compiled = cache.compile(SOURCE);
		assertTrue(Files.isRegularFile(cache.entry(SOURCE)));
		assertTrue(compiled.classFiles().size() >= 2, "the helper class is cached with the behavior");

		DynamicBehaviorCompiler.Compiled loaded = new CompiledBehaviorCache(directory,
				"minecraft@26.3\nlittle_chemistry@5.5.4").load(SOURCE);
		assertNotNull(loaded);
		assertNotSame(compiled.classLoader(), loaded.classLoader());
		Object behavior = loaded.instantiate();
		assertTrue(behavior instanceof LiveFeature);
		assertEquals(42, behavior.getClass().getMethod("helperValue").invoke(behavior));
	}

	@Test
	void anotherEnvironmentOrSourceMisses(@TempDir Path directory) {
		new CompiledBehaviorCache(directory, "little_chemistry@5.5.4").compile(SOURCE);
		assertNull(new CompiledBehaviorCache(directory, "little_chemistry@5.5.5").load(SOURCE));
		assertNull(new CompiledBehaviorCache(directory, "little_chemistry@5.5.4").load(SOURCE + "\n// changed\n"));
	}

	@Test
	void aDamagedEntryIsDiscardedAndRecompiled(@TempDir Path directory) throws Exception {
		CompiledBehaviorCache cache = new CompiledBehaviorCache(directory, "env");
		cache.compile(SOURCE);
		Path entry = cache.entry(SOURCE);
		byte[] bytes = Files.readAllBytes(entry);
		Files.write(entry, java.util.Arrays.copyOf(bytes, bytes.length / 2));

		assertNull(cache.load(SOURCE));
		assertFalse(Files.exists(entry));
		assertNotNull(cache.compile(SOURCE));
		assertNotNull(cache.load(SOURCE));
	}

	@Test
	void pruneDeletesEntriesUnusedForTheGivenTime(@TempDir Path directory) throws Exception {
		CompiledBehaviorCache cache = new CompiledBehaviorCache(directory, "env");
		cache.compile(SOURCE);
		Path entry = cache.entry(SOURCE);
		cache.prune(Duration.ofDays(30));
		assertTrue(Files.exists(entry));
		Files.setLastModifiedTime(entry, FileTime.from(Instant.now().minus(Duration.ofDays(31))));
		cache.prune(Duration.ofDays(30));
		assertFalse(Files.exists(entry));
	}
}
