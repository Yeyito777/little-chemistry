package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicGlowLayer;
import com.yeyito.littlechemistry.content.DynamicHeldState;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

/** The glow passes the content renderers add after drawing a texture that has a glow layer. */
public final class RenderFxDraw {
	private RenderFxDraw() {
	}

	/** Current intensity of every glow layer of {@code definition} by target hash, or null when it has none. */
	static @Nullable Map<String, Float> intensities(@Nullable DynamicContentDefinition definition, double seed,
			@Nullable ToDoubleFunction<String> state) {
		if (definition == null || definition.renderFx().glows().isEmpty()) return null;
		Map<String, Float> result = new HashMap<>();
		for (DynamicGlowLayer layer : definition.renderFx().glows()) {
			RenderFxClient.Glow glow = RenderFxClient.glow(definition, layer.target());
			if (glow == null) continue;
			float intensity = glow.intensity(seed, state);
			if (intensity > 0.004F) result.put(layer.target(), intensity);
		}
		return result.isEmpty() ? null : result;
	}

	/** A stack's {@code state.<name>} values (its held-state component). */
	static ToDoubleFunction<String> stackState(ItemStack stack) {
		DynamicHeldState state = stack.get(DynamicContentObjects.HELD_STATE);
		if (state == null) return name -> 0;
		return name -> {
			Float value = state.values().get(name);
			return value == null ? 0 : value;
		};
	}

	/** A 0..1 phase that differs between copies, from any stable number (entity id, block position). */
	static double seed(long value) {
		long mixed = value * 0x9E3779B97F4A7C15L;
		mixed ^= mixed >>> 29;
		return (mixed >>> 11) / (double) (1L << 53);
	}

	/** Draws {@code geometry} again over the base with the glow texture, full-bright at {@code intensity}. */
	static void submit(SubmitNodeCollector nodes, int order, PoseStack poseStack, RenderFxClient.Glow glow,
			float intensity, BiConsumer<PoseStack.Pose, VertexConsumer> geometry) {
		nodes.order(order).submitCustomGeometry(poseStack, glow.renderType(), (pose, vertices) -> {
			long started = RenderFxStats.ENABLED ? System.nanoTime() : 0;
			geometry.accept(pose, GlowVertexConsumer.of(vertices, intensity));
			if (RenderFxStats.ENABLED) RenderFxStats.glow(System.nanoTime() - started);
		});
	}

	/** Same for a vanilla-model draw (entity profiles, rigs, worn armor). */
	static <S> void submitModel(SubmitNodeCollector nodes, int order, Model<? super S> model, S state,
			PoseStack poseStack, RenderFxClient.Glow glow, float intensity, int outlineColor) {
		if (RenderFxStats.ENABLED) RenderFxStats.glow(0);
		nodes.order(order).submitModel(model, state, poseStack, glow.renderType(), GlowVertexConsumer.FULL_BRIGHT,
				OverlayTexture.NO_OVERLAY, ARGB.color(Math.round(intensity * 255.0F), 0xFFFFFF), null, outlineColor);
	}

	/**
	 * Worn armor: glows over the piece's sheet (or its rig's own skin) on the model just drawn. Baby humanoids use a
	 * remapped sheet the layer does not match, so they keep only the base.
	 */
	public static <S> void armor(Model<? super S> model, S state, ItemStack stack, PoseStack poseStack,
			SubmitNodeCollector nodes, int outlineColor) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null || definition.renderFx().glows().isEmpty()) return;
		String skin = DynamicArmorModels.skinHash(stack);
		String target = skin != null ? skin : definition.armorDisplayTextureHash();
		RenderFxClient.Glow glow = RenderFxClient.glow(definition, target);
		if (glow == null) return;
		float intensity = glow.intensity(0, stackState(stack));
		if (intensity <= 0.004F) return;
		submitModel(nodes, 3, model, state, poseStack, glow, intensity, outlineColor);
	}
}
