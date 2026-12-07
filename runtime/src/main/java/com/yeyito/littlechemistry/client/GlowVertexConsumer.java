package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Re-emits geometry written for a lit texture as a glow pass: every vertex is full-bright and its alpha is scaled by
 * the glow's intensity, so the same geometry code draws the emissive layer exactly over the base.
 */
record GlowVertexConsumer(VertexConsumer delegate, int alpha) implements VertexConsumer {
	static final int FULL_BRIGHT = 0xF000F0;

	static GlowVertexConsumer of(VertexConsumer delegate, float intensity) {
		return new GlowVertexConsumer(delegate, Math.round(Math.clamp(intensity, 0.0F, 1.0F) * 255.0F));
	}

	@Override public VertexConsumer addVertex(float x, float y, float z) {
		delegate.addVertex(x, y, z);
		return this;
	}

	@Override public VertexConsumer setColor(int red, int green, int blue, int a) {
		delegate.setColor(red, green, blue, a * alpha / 255);
		return this;
	}

	@Override public VertexConsumer setColor(int color) {
		int a = (color >>> 24) * alpha / 255;
		delegate.setColor(a << 24 | color & 0xFFFFFF);
		return this;
	}

	@Override public VertexConsumer setUv(float u, float v) {
		delegate.setUv(u, v);
		return this;
	}

	@Override public VertexConsumer setUv1(int u, int v) {
		delegate.setUv1(u, v);
		return this;
	}

	@Override public VertexConsumer setUv2(int u, int v) {
		delegate.setUv2(FULL_BRIGHT & 0xFFFF, FULL_BRIGHT >> 16 & 0xFFFF);
		return this;
	}

	@Override public VertexConsumer setUv3(float u, float v) {
		delegate.setUv3(u, v);
		return this;
	}

	@Override public VertexConsumer setNormal(float x, float y, float z) {
		delegate.setNormal(x, y, z);
		return this;
	}

	@Override public VertexConsumer setLineWidth(float width) {
		delegate.setLineWidth(width);
		return this;
	}
}
