package com.yeyito.littlechemistry.art.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla's painting geometry with the front drawn from an invented painting's own texture (exact pixels at 16 or 32
 * per block) and the back and edges from the paintings atlas as usual. A carrier whose invention was deleted shows bare
 * canvas (the back texture) until it removes itself.
 */
public final class PaintingArtRenderer {
	private static final float HALF_DEPTH = 0.03125F;

	private PaintingArtRenderer() {
	}

	public static void render(PoseStack poseStack, SubmitNodeCollector nodes, RenderType backType, int[] light,
			int width, int height, TextureAtlasSprite back, @Nullable Identifier front) {
		if (front == null) {
			nodes.submitCustomGeometry(poseStack, backType, (pose, buffer) -> front(pose, buffer, light, width, height,
					back.getU0(), back.getU1(), back.getV0(), back.getV1(), true));
		} else {
			nodes.submitCustomGeometry(poseStack, RenderTypes.entitySolidZOffsetForward(front),
					(pose, buffer) -> front(pose, buffer, light, width, height, 0, 1, 0, 1, false));
		}
		nodes.submitCustomGeometry(poseStack, backType, (pose, buffer) -> backAndEdges(pose, buffer, light, width, height, back));
	}

	/** Front quads; {@code tilePerBlock} repeats the UV rectangle on every block (canvas) instead of spanning it. */
	private static void front(PoseStack.Pose pose, VertexConsumer buffer, int[] light, int width, int height,
			float u0, float u1, float v0, float v1, boolean tilePerBlock) {
		float offsetX = -width / 2.0F;
		float offsetY = -height / 2.0F;
		for (int segmentX = 0; segmentX < width; segmentX++) {
			for (int segmentY = 0; segmentY < height; segmentY++) {
				float x0 = offsetX + (segmentX + 1);
				float x1 = offsetX + segmentX;
				float y0 = offsetY + (segmentY + 1);
				float y1 = offsetY + segmentY;
				int lightCoords = light[segmentX + segmentY * width];
				float fu0;
				float fu1;
				float fv0;
				float fv1;
				if (tilePerBlock) {
					fu0 = u1;
					fu1 = u0;
					fv0 = v1;
					fv1 = v0;
				} else {
					fu0 = u0 + (u1 - u0) * (width - segmentX) / width;
					fu1 = u0 + (u1 - u0) * (width - (segmentX + 1)) / width;
					fv0 = v0 + (v1 - v0) * (height - segmentY) / height;
					fv1 = v0 + (v1 - v0) * (height - (segmentY + 1)) / height;
				}
				vertex(pose, buffer, x0, y1, fu1, fv0, -HALF_DEPTH, 0, 0, -1, lightCoords);
				vertex(pose, buffer, x1, y1, fu0, fv0, -HALF_DEPTH, 0, 0, -1, lightCoords);
				vertex(pose, buffer, x1, y0, fu0, fv1, -HALF_DEPTH, 0, 0, -1, lightCoords);
				vertex(pose, buffer, x0, y0, fu1, fv1, -HALF_DEPTH, 0, 0, -1, lightCoords);
			}
		}
	}

	private static void backAndEdges(PoseStack.Pose pose, VertexConsumer buffer, int[] light, int width, int height,
			TextureAtlasSprite back) {
		float offsetX = -width / 2.0F;
		float offsetY = -height / 2.0F;
		float backU0 = back.getU0();
		float backU1 = back.getU1();
		float backV0 = back.getV0();
		float backV1 = back.getV1();
		float topBottomV1 = back.getV(0.0625F);
		float leftRightU1 = back.getU(0.0625F);
		for (int segmentX = 0; segmentX < width; segmentX++) {
			for (int segmentY = 0; segmentY < height; segmentY++) {
				float x0 = offsetX + (segmentX + 1);
				float x1 = offsetX + segmentX;
				float y0 = offsetY + (segmentY + 1);
				float y1 = offsetY + segmentY;
				int lightCoords = light[segmentX + segmentY * width];
				vertex(pose, buffer, x0, y0, backU1, backV0, HALF_DEPTH, 0, 0, 1, lightCoords);
				vertex(pose, buffer, x1, y0, backU0, backV0, HALF_DEPTH, 0, 0, 1, lightCoords);
				vertex(pose, buffer, x1, y1, backU0, backV1, HALF_DEPTH, 0, 0, 1, lightCoords);
				vertex(pose, buffer, x0, y1, backU1, backV1, HALF_DEPTH, 0, 0, 1, lightCoords);
				if (segmentY == height - 1) {
					vertex(pose, buffer, x0, y0, backU0, backV0, -HALF_DEPTH, 0, 1, 0, lightCoords);
					vertex(pose, buffer, x1, y0, backU1, backV0, -HALF_DEPTH, 0, 1, 0, lightCoords);
					vertex(pose, buffer, x1, y0, backU1, topBottomV1, HALF_DEPTH, 0, 1, 0, lightCoords);
					vertex(pose, buffer, x0, y0, backU0, topBottomV1, HALF_DEPTH, 0, 1, 0, lightCoords);
				}
				if (segmentY == 0) {
					vertex(pose, buffer, x0, y1, backU0, backV0, HALF_DEPTH, 0, -1, 0, lightCoords);
					vertex(pose, buffer, x1, y1, backU1, backV0, HALF_DEPTH, 0, -1, 0, lightCoords);
					vertex(pose, buffer, x1, y1, backU1, topBottomV1, -HALF_DEPTH, 0, -1, 0, lightCoords);
					vertex(pose, buffer, x0, y1, backU0, topBottomV1, -HALF_DEPTH, 0, -1, 0, lightCoords);
				}
				if (segmentX == width - 1) {
					vertex(pose, buffer, x0, y0, leftRightU1, backV0, HALF_DEPTH, -1, 0, 0, lightCoords);
					vertex(pose, buffer, x0, y1, leftRightU1, backV1, HALF_DEPTH, -1, 0, 0, lightCoords);
					vertex(pose, buffer, x0, y1, backU0, backV1, -HALF_DEPTH, -1, 0, 0, lightCoords);
					vertex(pose, buffer, x0, y0, backU0, backV0, -HALF_DEPTH, -1, 0, 0, lightCoords);
				}
				if (segmentX == 0) {
					vertex(pose, buffer, x1, y0, leftRightU1, backV0, -HALF_DEPTH, 1, 0, 0, lightCoords);
					vertex(pose, buffer, x1, y1, leftRightU1, backV1, -HALF_DEPTH, 1, 0, 0, lightCoords);
					vertex(pose, buffer, x1, y1, backU0, backV1, HALF_DEPTH, 1, 0, 0, lightCoords);
					vertex(pose, buffer, x1, y0, backU0, backV0, HALF_DEPTH, 1, 0, 0, lightCoords);
				}
			}
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float u, float v, float z,
			int nx, int ny, int nz, int light) {
		buffer.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(pose, nx, ny, nz);
	}
}
