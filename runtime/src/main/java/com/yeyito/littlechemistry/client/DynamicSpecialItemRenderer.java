package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.function.Consumer;

public final class DynamicSpecialItemRenderer implements SpecialModelRenderer<DynamicSpecialItemRenderer.Argument> {
	private final String textureState;

	public DynamicSpecialItemRenderer() {
		this("base");
	}

	private DynamicSpecialItemRenderer(String textureState) {
		this.textureState = textureState;
	}

	@Override
	public void submit(Argument argument, PoseStack poseStack, SubmitNodeCollector nodes, int light, int overlay,
			boolean hasFoil, int outlineColor) {
		if (argument == null) {
			return;
		}
		boolean[] opaquePixels = RuntimeTextureStore.opaquePixels(argument.textureHash());
		// 26.3 fuses the enchantment glint into the item pipelines, so foil selects the glint variant of each pass.
		if (argument.block() && argument.blockModel() != null) {
			int order = 0;
			for (var texture : argument.blockModel().textures()) {
				String textureId = texture.id();
				Identifier location = RuntimeTextureStore.texture(texture.hash());
				boolean translucent = DynamicTranslucency.isTranslucent(texture.hash());
				nodes.order(order++).submitCustomGeometry(poseStack,
						translucent ? (hasFoil ? RenderTypes.itemTranslucentGlintSpecial(location)
								: RenderTypes.entityTranslucent(location))
								: hasFoil ? RenderTypes.itemCutoutGlintSpecial(location) : RenderTypes.entityCutout(location),
						(pose, vertices) -> renderBlockModel(argument, textureId, pose, vertices, light, overlay));
				RenderFxClient.Glow glow = RenderFxClient.glow(argument.definition(), texture.hash());
				if (glow != null) RenderFxDraw.submit(nodes, order++, poseStack, glow,
						glow.intensity(0, argument.stateValues()),
						(pose, vertices) -> renderBlockModel(argument, textureId, pose, vertices, light, overlay));
			}
		} else {
			Identifier texture = RuntimeTextureStore.texture(argument.textureHash());
			// Semi-transparent pixels (glass, liquids) need a blended pipeline; everything else keeps cutout.
			var baseRenderType = DynamicTranslucency.isTranslucent(argument.textureHash())
					? hasFoil ? RenderTypes.itemTranslucentGlintSpecial(texture)
							: argument.block() ? RenderTypes.entityTranslucent(texture) : RenderTypes.entityTranslucentCull(texture)
					: hasFoil ? RenderTypes.itemCutoutGlintSpecial(texture)
							: argument.block() ? RenderTypes.entityCutout(texture) : RenderTypes.entityCutoutCull(texture);
			nodes.order(0).submitCustomGeometry(poseStack, baseRenderType, (pose, vertices) -> {
				if (argument.block()) renderBlock(argument.blockShape(), pose, vertices, light, overlay);
				else DynamicGeometry.item(pose, vertices, light, overlay, opaquePixels);
			});
			RenderFxClient.Glow glow = RenderFxClient.glow(argument.definition(), argument.textureHash());
			if (glow != null) RenderFxDraw.submit(nodes, 1, poseStack, glow, glow.intensity(0, argument.stateValues()),
					(pose, vertices) -> {
						if (argument.block()) renderBlock(argument.blockShape(), pose, vertices, light, overlay);
						else DynamicGeometry.item(pose, vertices, light, overlay, opaquePixels);
					});
		}
	}

	private static void renderBlockModel(Argument argument, String textureFilter, PoseStack.Pose pose,
			com.mojang.blaze3d.vertex.VertexConsumer vertices, int light, int overlay) {
		DynamicBlockModelRenderer.render(argument.blockShape(), argument.blockModel(), textureFilter,
				pose, vertices, light, overlay, true, true, true, true);
	}

	private static void renderBlock(DynamicBlockShape shape, PoseStack.Pose pose,
			com.mojang.blaze3d.vertex.VertexConsumer vertices, int light, int overlay) {
		switch (shape) {
			case SLAB -> DynamicGeometry.slab(pose, vertices, light, overlay);
			case STAR -> DynamicGeometry.star(pose, vertices, light, overlay);
			case FENCE -> DynamicGeometry.fence(pose, vertices, light, overlay, true, true, true, true);
			default -> DynamicGeometry.cube(pose, vertices, light, overlay);
		}
	}

	@Override
	public void getExtents(Consumer<Vector3fc> output) {
		output.accept(new Vector3f(0, 0, 0));
		output.accept(new Vector3f(1, 1, 1));
	}

	@Override
	public Argument extractArgument(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null || !RuntimeTextureStore.areTexturesReady(definition.renderTextureHashes())) {
			// GUI items are rasterized into a model-identity cache. Returning no argument while the
			// runtime texture is loading prevents the missing texture from being cached permanently;
			// the real argument changes the identity and redraws the slot as soon as registration finishes.
			return null;
		}
		boolean block = stack.is(DynamicContentObjects.BLOCK_ITEM);
		String textureHash = selectedTextureHash(definition, textureState, block);
		if (!block && textureState.equals("base") && definition.item() != null
				&& !definition.item().heldType().isNativeProjectileWeapon()) {
			String stateHash = definition.itemVisuals().heldStateTextureHash(stack.get(DynamicContentObjects.HELD_STATE));
			if (stateHash != null) textureHash = stateHash;
		}
		boolean glows = !definition.renderFx().glows().isEmpty();
		return new Argument(textureHash, block,
				block && definition.block() != null ? definition.block().shape() : DynamicBlockShape.FULL_CUBE,
				block ? com.yeyito.littlechemistry.transport.ConnectionGeometry.itemModel(definition) : null,
				glows ? definition : null,
				glows ? stack.get(com.yeyito.littlechemistry.content.DynamicContentObjects.HELD_STATE) : null);
	}

	static String selectedTextureHash(DynamicContentDefinition definition, String textureState, boolean block) {
		if (block) return definition.textureHash();
		String fallback = textureState.equals(DynamicItemVisuals.CHARGED_FIREWORK)
				? definition.itemVisuals().textureHash(DynamicItemVisuals.CHARGED, definition.textureHash())
				: definition.textureHash();
		return definition.itemVisuals().textureHash(textureState, fallback);
	}

	/**
	 * {@code definition} and {@code heldState} are set only for content with glow layers: the glow pass needs them,
	 * and a state change must redraw a cached GUI icon.
	 */
	public record Argument(String textureHash, boolean block, DynamicBlockShape blockShape, DynamicBlockModel blockModel,
			DynamicContentDefinition definition, com.yeyito.littlechemistry.content.DynamicHeldState heldState) {
		public Argument(String textureHash, boolean block, DynamicBlockShape blockShape, DynamicBlockModel blockModel) {
			this(textureHash, block, blockShape, blockModel, null, null);
		}

		java.util.function.ToDoubleFunction<String> stateValues() {
			return name -> {
				Float value = heldState == null ? null : heldState.values().get(name);
				return value == null ? 0 : value;
			};
		}

		@Override
		public boolean equals(Object other) {
			return this == other || other instanceof Argument argument
					&& block == argument.block
					&& blockShape == argument.blockShape
					&& textureHash.equals(argument.textureHash)
					&& blockModel == argument.blockModel
					&& definition == argument.definition
					&& java.util.Objects.equals(heldState, argument.heldState);
		}

		@Override
		public int hashCode() {
			int result = textureHash.hashCode();
			result = 31 * result + Boolean.hashCode(block);
			result = 31 * result + blockShape.hashCode();
			result = 31 * result + System.identityHashCode(definition);
			result = 31 * result + java.util.Objects.hashCode(heldState);
			return 31 * result + System.identityHashCode(blockModel);
		}
	}

	public record Unbaked(String state) implements SpecialModelRenderer.Unbaked<Argument> {
		public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
				Codec.STRING.optionalFieldOf("state", "base").forGetter(Unbaked::state)
		).apply(instance, Unbaked::new));

		public Unbaked() {
			this("base");
		}

		@Override
		public DynamicSpecialItemRenderer bake(SpecialModelRenderer.BakingContext context) {
			return new DynamicSpecialItemRenderer(state);
		}

		@Override
		public MapCodec<? extends SpecialModelRenderer.Unbaked<Argument>> type() {
			return MAP_CODEC;
		}
	}
}
