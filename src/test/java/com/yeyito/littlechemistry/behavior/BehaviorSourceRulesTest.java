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
	@Test
	void bundledHelperClassesCompileWithTheBehaviorAndKeepItsCapabilities() {
		String behavior = """
				import helpers.oak_buckler.ShieldMath;
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				    static double block(double damage) { return ShieldMath.reduce(damage); }
				}
				""";
		String helper = """
				package helpers.oak_buckler;
				public final class ShieldMath implements com.yeyito.littlechemistry.behavior.UseAirBehavior {
				    public static double reduce(double damage) { return damage * 0.5; }
				    public net.minecraft.world.InteractionResult useAir(
				            com.yeyito.littlechemistry.behavior.DynamicItemUseContext context) { return null; }
				}
				""";
		String bundled = DynamicBehaviorSource.bundle(behavior,
				java.util.List.of(new DynamicBehaviorSource.HelperUnit("helpers/oak_buckler/ShieldMath.java", helper)));

		DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.compile(bundled);
		assertTrue(compiled.source().contains(DynamicBehaviorSource.HELPER_MARKER));
		assertTrue(DynamicBehaviorSource.capabilities(bundled).isEmpty(), "a helper's interfaces are not the behavior's");
		assertTrue(DynamicBehaviorSource.behaviorPart(bundled).strip().equals(behavior.strip()));

		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
				() -> DynamicBehaviorCompiler.compile(bundled.replace("damage * 0.5", "damage * missing")));
		assertTrue(failure.getMessage().contains("helpers/oak_buckler/ShieldMath.java Line"), failure.getMessage());
	}
}
