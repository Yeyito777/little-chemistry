package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicBeamStyle;
import com.yeyito.littlechemistry.content.DynamicGlowLayer;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderFxVerifierTest {
	private static final String ZAP = """
			DynamicBeams.beam(level, definition, "zap", top, BeamEndpoint.at(mob), 8);
			DynamicBeams . trail(serverLevel, live.name(), "spark", entity, BeamEndpoint.Anchor.CENTER, 20);
			""";

	@Test
	void declaredStylesAndOwnTexturesPass() {
		DynamicTextureSpec icon = solid(0xFF808080);
		GeneratedContentSpec spec = item(icon, DynamicRenderFx.glows(DynamicGlowLayer.over(icon, dot()))
				.withBeam(DynamicBeamStyle.arc("zap", 0xFF80E0FF, 0.1F))
				.withBeam(DynamicBeamStyle.beam("spark", 0xFFFFFF00, 0.1F)));
		assertDoesNotThrow(() -> WorkspaceGenerationVerifier.validateRenderFx(spec, ZAP));
	}

	@Test
	void reportsEveryUndeclaredStyleAndForeignTarget() {
		DynamicTextureSpec icon = solid(0xFF808080);
		DynamicTextureSpec other = solid(0xFF101010);
		GeneratedContentSpec spec = item(icon, DynamicRenderFx.glows(DynamicGlowLayer.over(other, dot()))
				.withBeam(DynamicBeamStyle.arc("zap", 0xFF80E0FF, 0.1F)));
		var outcome = ValidationProblems.collect(() -> {
			WorkspaceGenerationVerifier.validateRenderFx(spec, ZAP);
			return null;
		});
		List<String> problems = outcome.problems();
		assertEquals(2, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("does not draw"), problems.get(0));
		assertTrue(problems.get(1).contains("'spark'") && problems.get(1).contains("[zap]"), problems.get(1));
	}

	private static GeneratedContentSpec item(DynamicTextureSpec icon, DynamicRenderFx fx) {
		return GeneratedContentBuilder.create().texture(icon)
				.item(com.yeyito.littlechemistry.content.DynamicItemProperties.DEFAULT).rarity(DynamicRarity.COMMON).description("A test rod.")
				.renderFx(fx).build("public final class GeneratedBehaviorImpl {}");
	}

	private static DynamicTextureSpec solid(int argb) {
		int[] pixels = new int[256];
		Arrays.fill(pixels, argb);
		return DynamicTextureSpec.fromArgb(16, 16, pixels);
	}

	private static DynamicTextureSpec dot() {
		int[] pixels = new int[256];
		pixels[5] = 0xFF00FFFF;
		return DynamicTextureSpec.fromArgb(16, 16, pixels);
	}
}
