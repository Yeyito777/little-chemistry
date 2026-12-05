package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockDrops;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockRig;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicMaterial;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicRigBuilder;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.GeneratedDefinitions;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** verify must build and check what the server-thread commit builds: market_parasol passed verify, then failed commit. */
final class CommitCheckTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void parasolCanopyAFractionOfAPixelPastTheLimitCommits() throws Exception {
		GeneratedContentSpec parasol = parasol(24.33F);
		float[] bounds = parasol.blockModel().rig().restElementBounds();
		assertEquals(-16.33F, bounds[0], 1e-3F, "the logged market_parasol overhang");
		assertEquals(32.33F, bounds[5], 1e-3F);
		DynamicContentDefinition definition = GeneratedDefinitions.check(DynamicContentType.BLOCK, null, "Market Parasol",
				parasol, List.of());
		assertEquals("market_parasol", definition.name());
		assertEquals(List.of(), WorkspaceGenerationVerifier.definitionProblems(DynamicContentType.BLOCK, null,
				"Market Parasol", parasol));
	}

	@Test
	void verifyReportsTheRigBoundTheCommitWouldHitWithTheSameMessage() throws Exception {
		GeneratedContentSpec tooWide = parasol(26F);
		IllegalArgumentException commit = assertThrows(IllegalArgumentException.class, () ->
				GeneratedDefinitions.check(DynamicContentType.BLOCK, null, "Market Parasol", tooWide, List.of()));
		assertTrue(commit.getMessage().contains("reserved cells plus one block"), commit.getMessage());
		List<String> problems = WorkspaceGenerationVerifier.definitionProblems(DynamicContentType.BLOCK, null,
				"Market Parasol", tooWide);
		assertEquals(List.of(commit.getMessage()), problems);
	}

	@Test
	void verifyChecksTheRequestedKindLikeTheCommit() throws Exception {
		List<String> problems = WorkspaceGenerationVerifier.definitionProblems(DynamicContentType.ITEM, null,
				"Market Parasol", parasol(24F));
		assertEquals(List.of("Generated properties do not match the requested content type"), problems);
	}

	@Test
	void verifyLeavesTheNameToTheCommit() throws Exception {
		GeneratedContentSpec parasol = parasol(24F);
		DynamicContentDefinition first = GeneratedDefinitions.check(DynamicContentType.BLOCK, null, "Market Parasol",
				parasol, List.of());
		DynamicContentDefinition again = GeneratedDefinitions.check(DynamicContentType.BLOCK, null, "Market Parasol",
				parasol, List.of(first));
		assertEquals(first.name(), again.name(), "verify never claims the name: crafting renames on collision");
	}

	/** A one-cell block whose rig canopy reaches {@code reach} rig pixels out along x and z at rest. */
	private static GeneratedContentSpec parasol(float reach) throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("canopy", null).pivot(0, -4, 0)
				.texOffs(0, 0).addBox(reach - 1, -1, -0.5F, 1, 1, 1)
				.texOffs(0, 0).addBox(-reach, -1, -0.5F, 1, 1, 1)
				.texOffs(0, 0).addBox(-0.5F, -1, reach - 1, 1, 1, 1)
				.texOffs(0, 0).addBox(-0.5F, -1, -reach, 1, 1, 1);
		DynamicBlockRig canopy = GeneratedContentApi.blockRig(rig.build(), solid(16, 0xFF802020));
		DynamicTextureSpec iron = solid(16, 0xFF303030);
		DynamicBlockTexture ironTexture = GeneratedContentApi.modelTexture("iron", iron);
		DynamicBlockModelElement base = new DynamicBlockModelElement(4, 0, 4, 12, 2, 12, true, faces("iron"));
		DynamicBlockModel model = new DynamicBlockModel(List.of(ironTexture), "iron", faces("iron"), List.of(base))
				.withRig(canopy);
		DynamicBlockProperties block = new DynamicBlockProperties(DynamicMaterial.METAL, 2.0F, DynamicTool.PICKAXE, false,
				DynamicBlockShape.CUSTOM, true, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT, null);
		return GeneratedContentBuilder.create().texture(iron).block(block).blockModel(model)
				.rarity(DynamicRarity.COMMON).description("A striped sun umbrella.")
				.build(DynamicBehaviorSource.completeLegacySource(null));
	}

	private static EnumMap<Direction, DynamicBlockModelFace> faces(String texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(texture, null));
		return faces;
	}

	private static DynamicTextureSpec solid(int size, int argb) {
		int[] pixels = new int[size * size];
		Arrays.fill(pixels, argb);
		return DynamicTextureSpec.fromArgb(size, size, pixels);
	}
}
