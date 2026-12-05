package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.transport.DynamicFluidTank;
import com.yeyito.littlechemistry.transport.TransportBlockState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/** Draws a generated tank's contents as a tinted fluid box filled from the bottom of its contents box. */
public final class TransportTankRenderer {
	private TransportTankRenderer() {
	}

	public record Contents(TextureAtlasSprite sprite, int color, float[] box, float fill, boolean glow) {
	}

	static @Nullable Contents extract(DynamicBlockEntity blockEntity, @Nullable DynamicContentDefinition definition) {
		if (definition == null || definition.transport() == null || definition.transport().tank() == null) return null;
		DynamicFluidTank tank = definition.transport().tank();
		if (!tank.showContents()) return null;
		TransportBlockState state = blockEntity.transport();
		Fluid fluid = state.tankFluid();
		long capacity = state.tankCapacityDroplets();
		if (fluid == null || capacity <= 0) return null;
		var model = net.minecraft.client.Minecraft.getInstance().getModelManager().getFluidStateModelSet()
				.get(fluid.defaultFluidState());
		TextureAtlasSprite sprite = model.stillMaterial().sprite();
		if (sprite == null) return null;
		int color = -1;
		if (model.tintSource() != null && blockEntity.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel level) {
			color = model.tintSource().colorInWorld(fluid.defaultFluidState().createLegacyBlock(), level,
					blockEntity.getBlockPos());
		}
		float fill = (float) Math.min(1.0, (double) state.tankDroplets() / capacity);
		boolean glow = fluid.defaultFluidState().createLegacyBlock().getLightEmission() > 0;
		return new Contents(sprite, color, tank.contentsBox(), Math.max(fill, 0.02F), glow);
	}

	static void submit(Contents contents, PoseStack poseStack, SubmitNodeCollector nodes, int order, int light) {
		int packedLight = contents.glow() ? net.minecraft.util.LightCoordsUtil.FULL_BRIGHT : light;
		nodes.order(order).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(contents.sprite().atlasLocation()),
				(pose, vertices) -> box(contents, pose, vertices, packedLight));
	}

	private static void box(Contents contents, PoseStack.Pose pose, VertexConsumer vertices, int light) {
		float[] b = contents.box();
		float x0 = b[0] / 16, y0 = b[1] / 16, z0 = b[2] / 16, x1 = b[3] / 16, z1 = b[5] / 16;
		float y1 = y0 + (b[4] / 16 - y0) * contents.fill();
		TextureAtlasSprite sprite = contents.sprite();
		int argb = contents.color();
		int r = argb >> 16 & 255, g = argb >> 8 & 255, bl = argb & 255;
		int a = Math.max(200, argb >>> 24 == 0 ? 255 : argb >>> 24);
		// top, bottom, and four sides; UVs span the sprite scaled to the face size
		quad(pose, vertices, sprite, r, g, bl, a, light, 0, 1, 0,
				x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x1 - x0, z1 - z0);
		quad(pose, vertices, sprite, r, g, bl, a, light, 0, -1, 0,
				x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, x1 - x0, z1 - z0);
		quad(pose, vertices, sprite, r, g, bl, a, light, 0, 0, -1,
				x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1 - x0, y1 - y0);
		quad(pose, vertices, sprite, r, g, bl, a, light, 0, 0, 1,
				x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x1 - x0, y1 - y0);
		quad(pose, vertices, sprite, r, g, bl, a, light, -1, 0, 0,
				x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, z1 - z0, y1 - y0);
		quad(pose, vertices, sprite, r, g, bl, a, light, 1, 0, 0,
				x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, z1 - z0, y1 - y0);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer vertices, TextureAtlasSprite sprite,
			int r, int g, int b, int a, int light, float nx, float ny, float nz,
			float ax, float ay, float az, float bx, float by, float bz,
			float cx, float cy, float cz, float dx, float dy, float dz, float width, float height) {
		float u0 = sprite.getU0();
		float v0 = sprite.getV0();
		float u1 = sprite.getU(Math.min(1, width));
		float v1 = sprite.getV(Math.min(1, height));
		vertex(pose, vertices, ax, ay, az, u0, v0, r, g, b, a, light, nx, ny, nz);
		vertex(pose, vertices, bx, by, bz, u0, v1, r, g, b, a, light, nx, ny, nz);
		vertex(pose, vertices, cx, cy, cz, u1, v1, r, g, b, a, light, nx, ny, nz);
		vertex(pose, vertices, dx, dy, dz, u1, v0, r, g, b, a, light, nx, ny, nz);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, float x, float y, float z, float u, float v,
			int r, int g, int b, int a, int light, float nx, float ny, float nz) {
		vertices.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light).setNormal(pose, nx, ny, nz);
	}
}
