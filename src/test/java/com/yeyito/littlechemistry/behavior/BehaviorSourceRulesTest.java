package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BehaviorSourceRulesTest {
	private static final String MINIMAL = """
			public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
			    public GeneratedBehaviorImpl() {}
			}
			""";

	@Test
	void aPackageLineGetsAnActionableError() {
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
				() -> DynamicBehaviorCompiler.compile("package items.c_fan;\n" + MINIMAL));
		assertTrue(failure.getMessage().contains("default package: remove `package items.c_fan;`"), failure.getMessage());
	}

	@Test
	void sourcesUpTo256kCharactersCompile() {
		String large = "// " + "x".repeat(150_000) + "\n" + MINIMAL;
		assertDoesNotThrow(() -> DynamicBehaviorCompiler.compile(large));

		String tooLarge = "// " + "x".repeat(DynamicBehaviorCompiler.MAX_SOURCE_CHARS) + "\n" + MINIMAL;
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
				() -> DynamicBehaviorCompiler.compile(tooLarge));
		assertTrue(failure.getMessage().contains("the limit is 262144"), failure.getMessage());
	}

	@Test
	void compileClassPathCarriesTheLibrariesBehaviorsUse() {
		Map<Path, String> classPath = DynamicBehaviorCompiler.compileClassPath();
		for (String library : new String[] {"fastutil", "gson", "jspecify"}) {
			assertTrue(classPath.keySet().stream().anyMatch(path -> path.toString().contains(library)),
					library + " missing from " + classPath.keySet());
		}
		assertDoesNotThrow(() -> DynamicBehaviorCompiler.compile("""
				import it.unimi.dsi.fastutil.ints.IntArrayList;
				import com.google.gson.JsonObject;
				import org.jspecify.annotations.Nullable;
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				    static @Nullable JsonObject note(IntArrayList values) { return values.isEmpty() ? null : new JsonObject(); }
				}
				"""));
	}
}
