package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyCell;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyVariant;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockRig;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.minecraft.client.Minecraft;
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
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Item model type {@code little_chemistry:block_rig}: a generated block whose model has moving parts shows them as an
 * item too, with its static elements (every cell of an assembly), the whole scaled down to one block when it is
 * larger. In hands, on the ground and in frames the rig animates by {@code time}/{@code day_time} (other block sources
 * read their resting values); in the inventory it rests, so slots stay cached. Blocks without a rig defer to the
 * wrapped model unchanged.
 */
public final class DynamicBlockRigItemModel implements ItemModel {
	private static final Renderer RENDERER = new Renderer();
	private static final Vector3fc[] UNIT_CUBE = {
			new Vector3f(0, 0, 0), new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(1, 1, 0),
			new Vector3f(0, 0, 1), new Vector3f(1, 0, 1), new Vector3f(0, 1, 1), new Vector3f(1, 1, 1)};
	private final ItemModel wrapped;
	private final ModelRenderProperties properties;

	private DynamicBlockRigItemModel(ItemModel wrapped, ModelRenderProperties properties) {
		this.wrapped = wrapped;
		this.properties = properties;
	}

	@Override
	public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver,
			ItemDisplayContext context, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicBlockModel model = definition == null || definition.type() != DynamicContentType.BLOCK
				|| definition.block() == null ? null : definition.blockModel();
		DynamicBlockRig rig = model == null ? null : model.rig();
		if (rig == null || context == ItemDisplayContext.NONE
				|| !RuntimeTextureStore.areTexturesReady(definition.renderTextureHashes())) {
			wrapped.update(output, stack, resolver, context, level, owner, seed);
			return;
		}
		DynamicBlockRigs.Model rigModel = DynamicBlockRigs.model(definition.name(), rig);
		output.appendModelIdentityElement(this);
		ItemStackRenderState.LayerRenderState layer = output.newLayer();
		if (stack.hasFoil()) {
			layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
			output.setAnimated();
			output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
		}
		properties.applyToLayer(layer, context);
		layer.setExtents(() -> UNIT_CUBE);
		float[] pose = null;
		if (rigModel.animated && context != ItemDisplayContext.GUI) {
			double[] sources = rigModel.newSources();
			Minecraft minecraft = Minecraft.getInstance();
			ClientLevel world = level != null ? level : minecraft.level;
			float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			sources[DynamicRigSource.TIME.slot()] = world != null ? (world.getGameTime() + partial) / 20.0
					: net.minecraft.util.Util.getMillis() / 1000.0;
			sources[DynamicRigSource.PLAYER_DISTANCE.slot()] = DynamicBlockRigs.FAR_PLAYER;
			pose = rigModel.parts.pose.newPose();
			rigModel.parts.pose.evaluate(sources, pose);
			output.setAnimated();
		}
		var assembly = definition.block().assembly() == null ? null : definition.block().assembly().initialVariant();
		Argument argument = new Argument(rigModel, model, definition.block().shape(), assembly, pose);
		layer.setupSpecialModel(RENDERER, argument);
		output.appendModelIdentityElement(argument);
	}

	/** One draw: static model, the rig's pose (null = rest) and the whole-model fit into the item's block. */
	record Argument(DynamicBlockRigs.Model rig, DynamicBlockModel model, DynamicBlockShape shape,
			@Nullable DynamicBlockAssemblyVariant assembly, float @Nullable [] pose) {
		@Override
		public boolean equals(Object other) {
			return this == other || other instanceof Argument argument && rig == argument.rig && model == argument.model
					&& shape == argument.shape && assembly == argument.assembly && Arrays.equals(pose, argument.pose);
		}

		@Override
		public int hashCode() {
			return 31 * (31 * System.identityHashCode(rig) + System.identityHashCode(model)) + Arrays.hashCode(pose);
		}

		/** Textures the static part draws: the model's faces, or every cell's element faces for an assembly. */
		List<String> staticTextureIds() {
			if (assembly == null) return model.referencedTextureIds().stream().sorted().toList();
			List<String> ids = new ArrayList<>();
			for (DynamicBlockAssemblyCell cell : assembly.cells()) {
				for (var element : cell.elements()) {
					for (var face : element.faces().values()) if (!ids.contains(face.texture())) ids.add(face.texture());
				}
			}
			return ids;
		}

		/** Element-pixel bounds of the static cells and the rig at rest: min x, y, z, max x, y, z. */
		float[] bounds() {
			float[] bounds = rig.restElementBounds.clone();
			if (assembly == null) {
				include(bounds, 0, 0, 0);
			} else {
				for (DynamicBlockAssemblyCell cell : assembly.cells()) include(bounds, cell.offsetX(), cell.offsetY(), cell.offsetZ());
			}
			return bounds;
		}

		private static void include(float[] bounds, int x, int y, int z) {
			bounds[0] = Math.min(bounds[0], x * 16);
			bounds[1] = Math.min(bounds[1], y * 16);
			bounds[2] = Math.min(bounds[2], z * 16);
			bounds[3] = Math.max(bounds[3], x * 16 + 16);
			bounds[4] = Math.max(bounds[4], y * 16 + 16);
			bounds[5] = Math.max(bounds[5], z * 16 + 16);
		}
	}

	static final class Renderer implements SpecialModelRenderer<Argument> {
		@Override
		public void submit(Argument argument, PoseStack poseStack, SubmitNodeCollector nodes, int light, int overlay,
				boolean hasFoil, int outlineColor) {
			if (argument == null) return;
			poseStack.pushPose();
			fit(argument.bounds(), poseStack);
			int order = 0;
			for (String textureId : argument.staticTextureIds()) {
				DynamicBlockTexture texture = argument.model().texture(textureId);
				nodes.order(order++).submitCustomGeometry(poseStack, type(texture.hash(), hasFoil),
						(pose, vertices) -> drawStatic(argument, textureId, pose, vertices, light, overlay));
			}
			poseStack.translate(0.5F, 1.0F, 0.5F);
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			RenderType rigType = type(argument.rig().rig.skin().hash(), hasFoil);
			nodes.order(order++).submitCustomGeometry(poseStack, rigType,
					(pose, vertices) -> argument.rig().draw(pose, vertices, argument.pose(), light, overlay, false));
			if (argument.rig().glows()) {
				nodes.order(order).submitCustomGeometry(poseStack, rigType,
						(pose, vertices) -> argument.rig().draw(pose, vertices, argument.pose(), light, overlay, true));
			}
			poseStack.popPose();
		}

		/** Scales a model larger than one block down into the item's 0..1 cube, centred on it; smaller ones stay. */
		static void fit(float[] bounds, PoseStack poseStack) {
			float extent = Math.max(bounds[3] - bounds[0], Math.max(bounds[4] - bounds[1], bounds[5] - bounds[2])) / 16F;
			if (extent <= 1.001F) return;
			float scale = 1 / extent;
			poseStack.translate(0.5F, 0.5F, 0.5F);
			poseStack.scale(scale, scale, scale);
			poseStack.translate(-(bounds[0] + bounds[3]) / 32F, -(bounds[1] + bounds[4]) / 32F, -(bounds[2] + bounds[5]) / 32F);
		}

		private static RenderType type(String hash, boolean hasFoil) {
			Identifier location = RuntimeTextureStore.texture(hash);
			return DynamicTranslucency.isTranslucent(hash)
					? hasFoil ? RenderTypes.itemTranslucentGlintSpecial(location) : RenderTypes.entityTranslucent(location)
					: hasFoil ? RenderTypes.itemCutoutGlintSpecial(location) : RenderTypes.entityCutout(location);
		}

		private static void drawStatic(Argument argument, String textureId, PoseStack.Pose pose, VertexConsumer vertices,
				int light, int overlay) {
			if (argument.assembly() == null) {
				DynamicBlockModelRenderer.render(argument.shape(), argument.model(), textureId, pose, vertices, light, overlay,
						true, true, true, true);
				return;
			}
			int[] faceLight = new int[6];
			Arrays.fill(faceLight, light);
			PoseStack cell = new PoseStack();
			for (DynamicBlockAssemblyCell member : argument.assembly().cells()) {
				cell.last().set(pose);
				cell.translate(member.offsetX(), member.offsetY(), member.offsetZ());
				DynamicBlockModelRenderer.renderElements(argument.model(), member.elements(), textureId, cell.last(),
						vertices, faceLight, overlay);
			}
		}

		@Override
		public void getExtents(Consumer<Vector3fc> output) {
		}

		@Override
		public @Nullable Argument extractArgument(ItemStack stack) {
			return null;
		}
	}

	public record Unbaked(Identifier base, ItemModel.Unbaked wrapped) implements ItemModel.Unbaked {
		public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
				Identifier.CODEC.fieldOf("base").forGetter(Unbaked::base),
				ItemModels.CODEC.fieldOf("wrapped").forGetter(Unbaked::wrapped)
		).apply(instance, Unbaked::new));

		@Override
		public void resolveDependencies(ResolvableModel.Resolver resolver) {
			resolver.markDependency(base);
			wrapped.resolveDependencies(resolver);
		}

		@Override
		public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
			ModelBaker baker = context.blockModelBaker();
			ResolvedModel resolved = baker.getModel(base);
			ModelRenderProperties properties = ModelRenderProperties.fromResolvedModel(baker, resolved,
					resolved.getTopTextureSlots());
			return new DynamicBlockRigItemModel(wrapped.bake(context, transformation), properties);
		}

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}
	}
}
