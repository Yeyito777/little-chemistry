package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Item model type {@code little_chemistry:held}: draws an item's authored 3D {@link DynamicHeldModel} in hands, on the
 * ground, in frames, on shelves and heads (and in the GUI when the model opts in), and otherwise defers to the wrapped
 * flat model, so icons, bow/crossbow state textures and items without a held model render exactly as before. The
 * display context is only known here, which is why this wraps the carrier's model rather than living in the special
 * renderer. {@code base} supplies the particle sprite and GUI light like a special model's base.
 */
public final class DynamicHeldItemModel implements ItemModel {
	private static final Renderer RENDERER = new Renderer();
	private final ItemModel flat;
	private final ModelRenderProperties properties;

	private DynamicHeldItemModel(ItemModel flat, ModelRenderProperties properties) {
		this.flat = flat;
		this.properties = properties;
	}

	@Override
	public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver,
			ItemDisplayContext context, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicHeldModel model = definition == null || definition.type() != DynamicContentType.ITEM
				|| definition.item() == null ? null : definition.itemVisuals().heldModel();
		if (model == null || context == ItemDisplayContext.NONE
				|| context == ItemDisplayContext.GUI && !model.guiModel()
				|| !RuntimeTextureStore.areTexturesReady(definition.renderTextureHashes())) {
			flat.update(output, stack, resolver, context, level, owner, seed);
			// Pulsing glows and animated icons change without a new stack: the GUI must not cache them.
			if (RenderFxClient.animates(definition)) output.setAnimated();
			return;
		}
		DynamicHeldModels.Entry entry = DynamicHeldModels.find(definition.name(), model, definition.item().heldType());
		output.appendModelIdentityElement(this);
		ItemStackRenderState.LayerRenderState layer = output.newLayer();
		if (stack.hasFoil()) {
			layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
			output.setAnimated();
			output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
		}
		properties.applyToLayer(layer, context);
		layer.setItemTransform(entry.transform(context));
		if (context == ItemDisplayContext.GUI) layer.setUsesBlockLight(true);
		layer.setExtents(entry.extents);
		double[] sources = null;
		if (entry.animated) {
			sources = entry.newSources();
			DynamicHeldModels.fillSources(sources, model, stack, context, level, owner);
			output.setAnimated();
		}
		RenderFxClient.Glow glow = RenderFxClient.glow(definition, model.skin().hash());
		float glowIntensity = glow == null ? 0 : glow.intensity(0, RenderFxDraw.stackState(stack));
		if (RenderFxClient.animates(definition)) output.setAnimated();
		Argument argument = new Argument(entry, model.skin().hash(), sources, glowIntensity > 0.004F ? glow : null,
				glowIntensity);
		layer.setupSpecialModel(RENDERER, argument);
		output.appendModelIdentityElement(argument);
	}

	/** One frame's draw: the cached model and, for animated models, the inputs to pose it with. */
	record Argument(DynamicHeldModels.Entry entry, String skinHash, double[] sources, RenderFxClient.Glow glow,
			float glowIntensity) {
		@Override
		public boolean equals(Object other) {
			return this == other || other instanceof Argument argument && entry == argument.entry
					&& Arrays.equals(sources, argument.sources) && glow == argument.glow
					&& glowIntensity == argument.glowIntensity;
		}

		@Override
		public int hashCode() {
			return 31 * (31 * System.identityHashCode(entry) + Arrays.hashCode(sources)) + Float.hashCode(glowIntensity);
		}
	}

	static final class Renderer implements SpecialModelRenderer<Argument> {
		@Override
		public void submit(Argument argument, PoseStack poseStack, SubmitNodeCollector nodes, int light, int overlay,
				boolean hasFoil, int outlineColor) {
			if (argument == null) return;
			Identifier texture = RuntimeTextureStore.texture(argument.skinHash());
			boolean translucent = DynamicTranslucency.isTranslucent(argument.skinHash());
			RenderType type = translucent
					? hasFoil ? RenderTypes.itemTranslucentGlintSpecial(texture) : RenderTypes.entityTranslucent(texture)
					: hasFoil ? RenderTypes.itemCutoutGlintSpecial(texture) : RenderTypes.entityCutout(texture);
			DynamicHeldModels.Entry entry = argument.entry();
			double[] sources = argument.sources();
			poseStack.pushPose();
			// Icon pixel space (y down, front at low z) to item space: a half turn about X through the box centre.
			poseStack.translate(0.0F, 1.0F, 1.0F);
			poseStack.rotateDegrees(Axis.XP, 180.0F);
			nodes.order(0).submitCustomGeometry(poseStack, type,
					(pose, vertices) -> entry.draw(pose, vertices, sources, light, overlay, false));
			if (entry.glows()) {
				nodes.order(1).submitCustomGeometry(poseStack, type,
						(pose, vertices) -> entry.draw(pose, vertices, sources, light, overlay, true));
			}
			if (argument.glow() != null) {
				RenderFxDraw.submit(nodes, 2, poseStack, argument.glow(), argument.glowIntensity(), (pose, vertices) -> {
					entry.draw(pose, vertices, sources, light, overlay, false);
					if (entry.glows()) entry.draw(pose, vertices, sources, light, overlay, true);
				});
			}
			poseStack.popPose();
		}

		@Override
		public void getExtents(Consumer<Vector3fc> output) {
		}

		@Override
		public @Nullable Argument extractArgument(ItemStack stack) {
			return null;
		}
	}

	public record Unbaked(Identifier base, ItemModel.Unbaked flat) implements ItemModel.Unbaked {
		public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
				Identifier.CODEC.fieldOf("base").forGetter(Unbaked::base),
				ItemModels.CODEC.fieldOf("flat").forGetter(Unbaked::flat)
		).apply(instance, Unbaked::new));

		@Override
		public void resolveDependencies(ResolvableModel.Resolver resolver) {
			resolver.markDependency(base);
			flat.resolveDependencies(resolver);
		}

		@Override
		public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
			ModelBaker baker = context.blockModelBaker();
			ResolvedModel model = baker.getModel(base);
			ModelRenderProperties properties = ModelRenderProperties.fromResolvedModel(baker, model,
					model.getTopTextureSlots());
			return new DynamicHeldItemModel(flat.bake(context, transformation), properties);
		}

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}
	}
}
