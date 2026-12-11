package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verify feedback, contract skeletons, compile hints, and signature digests from the creation audit. */
final class CreationFeedbackTest {
	/** Digests read static constants, which initializes game classes: bootstrap first, whatever ran before. */
	@org.junit.jupiter.api.BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@TempDir
	Path temporaryDirectory;

	@Test
	void verifyReportsEveryCheapProblemAtOnceWithCompileErrorsFirst() throws Exception {
		Path job = temporaryDirectory.resolve("job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("world"), job)) {
			GenerationWorkspace.writeSkeleton(job, DynamicContentType.ITEM, "prismatic_dust");
			Path item = job.resolve("items/prismatic_dust");
			Files.writeString(item.resolve("GeneratedBehaviorImpl.java"), """
					import net.minecraft.world.item.Items;

					public final class GeneratedBehaviorImpl implements
					        com.yeyito.littlechemistry.behavior.DynamicBehavior {
					    public GeneratedBehaviorImpl() {}
					    static Object wool() { return Items.WHITE_WOOL; }
					}
					""");
			Files.writeString(item.resolve("C_prismatic_dust_Content.java"), """
					package items.c_prismatic_dust;

					import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
					import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
					import com.yeyito.littlechemistry.ai.generation.GeneratedContentFactory;
					import com.yeyito.littlechemistry.content.DynamicItemProperties;
					import com.yeyito.littlechemistry.content.DynamicRarity;
					import com.yeyito.littlechemistry.content.GeneratedContentSpec;
					import net.minecraft.world.item.Rarity;
					import java.util.List;

					public final class C_prismatic_dust_Content implements GeneratedContentFactory {
					    public C_prismatic_dust_Content() {}
					    public GeneratedContentSpec create(String behaviorSource) {
					        var icon = GeneratedContentApi.texture(List.of("00000000", "202040FF"), %s);
					        return GeneratedContentBuilder.create()
					                .texture(icon)
					                .item(DynamicItemProperties.ordinary(64, Rarity.COMMON, false, 0, 0.0))
					                .rarity(DynamicRarity.COMMON)
					                .description("%s")
					                .build(behaviorSource);
					    }
					}
					""".formatted(rows(), "word ".repeat(50).strip()));
			Files.createDirectories(job.resolve(".littlechemistry"));
			Files.writeString(job.resolve(".littlechemistry/result.json"), "{\"kind\":\"item\",\"capability\":\"ordinary\"}");

			IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
					() -> WorkspaceGenerationVerifier.verify(workspace,
							GenerationRequest.fixed(DynamicContentType.ITEM, null, "Prismatic Dust", 1, null)));

			String message = failure.getMessage();
			assertTrue(message.startsWith("2 problems"), message);
			assertTrue(message.indexOf("1. Behavior:") < message.indexOf("2. Description is 249 characters"), message);
			assertTrue(message.contains("In this game: Items has no field WHITE_WOOL; closest:"), message);
			assertTrue(message.contains("WOOL (ColorCollection"), message);
		}
	}

	@Test
	void skeletonIsWrittenOnceAtTheExactPathsTheContractReturns() throws Exception {
		Path job = temporaryDirectory.resolve("job");
		List<String> paths = GenerationWorkspace.writeSkeleton(job, DynamicContentType.BLOCK, "oak_press");

		assertEquals(List.of("blocks/oak_press/C_oak_press_Content.java", "blocks/oak_press/GeneratedBehaviorImpl.java"),
				paths);
		assertTrue(Files.readString(job.resolve(paths.get(0))).startsWith("package blocks.c_oak_press;"));
		assertFalse(Files.readString(job.resolve(paths.get(1))).contains("\npackage "));
		assertTrue(Files.isDirectory(job.resolve("helpers/oak_press")));
		Files.writeString(job.resolve(paths.get(1)), "kept");
		GenerationWorkspace.writeSkeleton(job, DynamicContentType.BLOCK, "oak_press");
		assertEquals("kept", Files.readString(job.resolve(paths.get(1))));
	}

	@Test
	void compileHintsNameTheReal263Members() {
		String source = """
				import net.minecraft.world.entity.LivingEntity;
				import net.minecraft.world.InteractionHand;
				""";
		List<String> swing = CompileHints.hints("Line 4, column 3: error: The method swing(InteractionHand) in the type "
				+ "LivingEntity is not applicable for the arguments (InteractionHand, boolean)", source);
		assertEquals(1, swing.size(), swing.toString());
		assertTrue(swing.getFirst().contains("SwingAnimation"), swing.toString());

		List<String> invulnerable = CompileHints.hints(
				"error: The field net.minecraft.world.entity.Entity.invulnerableTime is not visible", source);
		assertTrue(invulnerable.getFirst().contains("setInvulnerableTime(int)"), invulnerable.toString());
		assertEquals(List.of("needsSync"), CompileHints.closest(List.of("needsSync", "tickCount", "noPhysics"),
				"needSync"));
	}

	@Test
	void contractSignaturesDescribeTheChosenKindOnly() {
		String item = ApiDigest.forResult("item", "ordinary", DynamicContentType.ITEM);
		assertTrue(item.contains("record DynamicItemProperties("), item);
		assertTrue(item.contains("enum DynamicItemType {"), item);
		assertTrue(item.contains("interface UseAirBehavior"), item);
		assertFalse(item.contains("DynamicWorkstationSpec("), item);
		assertFalse(item.contains("EntityTickBehavior"), item);
		assertTrue(item.contains("record DynamicHeldModel("), item);
		assertTrue(item.contains("record DynamicHeldState("), item);
		assertTrue(item.contains("enum DynamicHeldView {"), item);
		assertFalse(item.contains("(truncated;"), "the held-model types fit the item digest");
		assertFalse(ApiDigest.forResult("block", "ordinary", DynamicContentType.BLOCK).contains("DynamicHeldState"));
		assertTrue(GenerationContracts.documents().stream()
				.anyMatch(contract -> contract.path().equals("reference/contracts/held-model.md")));

		String workstation = ApiDigest.forResult("workstation", "workstation", DynamicContentType.BLOCK);
		assertTrue(workstation.contains("record DynamicWorkstationSpec("), workstation);
		assertTrue(workstation.contains("class WorkstationRecipeRequest"), "callback return types are followed");
		assertTrue(ApiDigest.live().contains("interface Live {"));
	}

	@Test
	void behaviorsBundleTheirOwnAndIngredientHelpersTransitively() throws Exception {
		Path job = temporaryDirectory.resolve("job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("world"), job)) {
			Path own = job.resolve("helpers/iron_buckler");
			Files.createDirectories(own);
			Files.writeString(own.resolve("Guard.java"), """
					package helpers.iron_buckler;
					public final class Guard { public static double cut(double d) { return helpers.oak_buckler.ShieldMath.reduce(d); } }
					""");
			Path ingredient = workspace.existingRoot().resolve("helpers/oak_buckler");
			Files.createDirectories(ingredient);
			Files.writeString(ingredient.resolve("ShieldMath.java"), """
					package helpers.oak_buckler;
					public final class ShieldMath { public static double reduce(double d) { return d / 2; } }
					""");
			String behavior = """
					import helpers.iron_buckler.Guard;
					public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
					    public GeneratedBehaviorImpl() {}
					    static double block(double d) { return Guard.cut(d); }
					}
					""";

			String bundled = workspace.bundleHelpers(behavior, job);

			assertEquals(List.of("helpers/iron_buckler/Guard.java", "helpers/oak_buckler/ShieldMath.java"),
					com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.helperUnits(bundled).stream()
							.map(com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.HelperUnit::path).toList());
			workspace.compileBehavior(bundled);
			String plain = behavior.replace("import helpers.iron_buckler.Guard;", "").replace("Guard.cut(d)", "d");
			assertEquals(plain, workspace.bundleHelpers(plain, job));
		}
	}

	private static String rows() {
		return java.util.stream.IntStream.range(0, 16)
				.mapToObj(y -> y < 2 ? "\"0111111111111110\"" : "\"0000000000000000\"")
				.collect(java.util.stream.Collectors.joining(", "));
	}
}
