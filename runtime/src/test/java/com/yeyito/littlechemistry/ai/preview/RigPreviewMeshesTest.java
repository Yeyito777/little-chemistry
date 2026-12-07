package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicRigBuilder;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class RigPreviewMeshesTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void rigEntityUsesEntityModelSpaceAtTrueSizeWithBoxUvInTexels() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("head", null).pivot(0, 16, 0).texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8);
		rig.rotate("head", null, "head_yaw", null);
		DynamicEntityModel model = GeneratedContentApi.rigModel(rig.build(), skin(64, 32));

		// A tiny hitbox must not shrink the model.
		PreviewMesh rest = ContentPreviewMeshes.entity(model, 0.1F, 0.1F);
		assertEquals(6, rest.quads().size());
		float[] bounds = bounds(rest);
		// Model y 8..16 (y down, ground at 24) is 8..16 above the feet; x is mirrored like LivingEntityRenderer.
		assertArrayEquals(new float[] {-4, 8, -4, 4, 16, 4}, bounds, 1.0E-4F);
		float maxU = 0;
		for (PreviewQuad quad : rest.quads()) for (int i = 0; i < 8; i += 2) maxU = Math.max(maxU, quad.uv()[i]);
		assertEquals(32, maxU, 1.0E-4F, "box UV spans 2*(d+w) texels");

		PreviewMesh moving = ContentPreviewMeshes.entity(model, 0.1F, 0.1F, true);
		assertNotEquals(rest.quads().getFirst().xyz()[0], moving.quads().getFirst().xyz()[0], 1.0E-3F,
				"the moving sheet evaluates head_yaw");
	}

	@Test
	void armorRigHangsFromHumanoidAnchors() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("pad", "right_arm").texOffs(0, 0).addBox(-1, -1, -1, 2, 2, 2);
		PreviewMesh mesh = ContentPreviewMeshes.armor(DynamicArmorSlot.CHEST, sheet(),
				GeneratedContentApi.armorRig(rig.build(), null));
		List<PreviewQuad> armor = mesh.quads().stream().filter(quad -> quad.texture().equals("armor")).toList();
		assertEquals(6, armor.size());
		// right_arm pivots at model (-5, 2, 0): x mirrors to +5, y to 24 - 2 = 22.
		assertArrayEquals(new float[] {4, 21, -1, 6, 23, 1}, bounds(armor), 1.0E-4F);
	}

	@Test
	void rotatedBlockElementTurnsAboutItsOrigin() throws Exception {
		var texture = GeneratedContentApi.modelTexture("t", skin(16, 16));
		DynamicBlockModelElement element = GeneratedContentApi.rotate(
				new DynamicBlockModelElement(0, 0, 7, 16, 2, 9, true, GeneratedContentApi.uniformFaces("t")),
				8, 0, 8, 0, 90, 0);
		DynamicBlockModel model = new DynamicBlockModel(List.of(texture), "t", GeneratedContentApi.uniformFaces("t"),
				List.of(element));
		PreviewMesh mesh = ContentPreviewMeshes.block(DynamicBlockShape.CUSTOM, model, null, null);
		// A 16-long east-west bar turned 90 degrees about the block centre now runs north-south.
		assertArrayEquals(new float[] {7, 0, 0, 9, 2, 16}, bounds(mesh.quads()), 1.0E-4F);
	}

	private static float[] bounds(PreviewMesh mesh) {
		return bounds(mesh.quads());
	}

	private static float[] bounds(List<PreviewQuad> quads) {
		float[] result = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE,
				-Float.MAX_VALUE};
		for (PreviewQuad quad : quads) {
			for (int i = 0; i < 12; i++) {
				result[i % 3] = Math.min(result[i % 3], quad.xyz()[i]);
				result[3 + i % 3] = Math.max(result[3 + i % 3], quad.xyz()[i]);
			}
		}
		return result;
	}

	private static DynamicTextureSpec skin(int width, int height) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < height; y++) rows.add("01".repeat(width / 2));
		return new DynamicTextureSpec(List.of("C0C0C0FF", "404040FF"), rows);
	}

	private static DynamicArmorDisplayTextureSpec sheet() {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < DynamicArmorDisplayTextureSpec.HEIGHT; y++) {
			rows.add("0".repeat(DynamicArmorDisplayTextureSpec.WIDTH));
		}
		return new DynamicArmorDisplayTextureSpec(List.of("808080FF"), rows);
	}
}
