package com.yeyito.littlechemistry.content;

import com.mojang.math.OctahedralGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a placed generated block hides from fluid beside it. One carrier block state serves every generated block, so
 * the state cannot occlude (the carrier is {@code noOcclusion}); fluid meshing asks here per position instead. Parts
 * whose face toward the fluid is drawn with a fully opaque texture hide the fluid's face exactly like a vanilla block
 * of that shape. Blocks with see-through textures let it through like glass. Called from chunk-meshing threads.
 */
public final class DynamicBlockOcclusion {
	private static final VoxelShape SLAB = Shapes.box(0, 0, 0, 1, 0.5, 1);
	private static final int MAX_CACHED = 4096;
	private static final Map<String, Boolean> OPAQUE_TEXTURES = new ConcurrentHashMap<>();
	private static final Map<ElementKey, VoxelShape> ELEMENT_OCCLUDERS = new ConcurrentHashMap<>();

	private DynamicBlockOcclusion() {
	}

	/**
	 * Vanilla's fluid face test against this block: true when the face of a fluid of {@code fluidHeight}, lying on the
	 * side of the generated block at {@code position} opposite {@code towardBlock}, is hidden.
	 */
	public static boolean hidesFluidFace(BlockGetter level, BlockPos position, BlockState state, Direction towardBlock,
			float fluidHeight) {
		return occludes(occluder(level, position, state, towardBlock.getOpposite()), towardBlock, fluidHeight);
	}

	/** True when the fluid's side face against this block should use the fluid's overlay sprite, as against glass. */
	public static boolean seeThrough(BlockGetter level, BlockPos position) {
		return seeThrough(DynamicCarrierBlock.definition(level, position));
	}

	static boolean seeThrough(DynamicContentDefinition definition) {
		if (!isBlock(definition)) return false;
		DynamicBlockShape shape = definition.block().shape();
		if (definition.block().assembly() == null
				&& (shape == DynamicBlockShape.STAR || shape == DynamicBlockShape.CROSS || shape == DynamicBlockShape.TORCH)) {
			return false;
		}
		DynamicBlockModel model = definition.blockModel();
		if (model == null) return !opaque(definition.textureHash(), definition.texture());
		for (String id : model.referencedTextureIds()) {
			if (!opaque(model, id)) return true;
		}
		return false;
	}

	/** Mirrors {@code FluidRenderer.isFaceOccludedByState} for an occluder in block space. */
	static boolean occludes(VoxelShape occluder, Direction towardBlock, float fluidHeight) {
		if (occluder.isEmpty()) return false;
		if (occluder == Shapes.block()) return towardBlock != Direction.UP || fluidHeight == 1.0F;
		return Shapes.blockOccludes(Shapes.box(0, 0, 0, 1, fluidHeight, 1),
				occluder.getFaceShape(towardBlock.getOpposite()), towardBlock);
	}

	/** The parts of the block at {@code position} that hide what lies past its world-space {@code side}. */
	public static VoxelShape occluder(BlockGetter level, BlockPos position, BlockState state, Direction side) {
		DynamicContentDefinition definition = DynamicCarrierBlock.definition(level, position);
		if (!isBlock(definition)) return Shapes.empty();
		OctahedralGroup orientation = DynamicCarrierBlock.modelOrientation(definition, state);
		DynamicBlockModel model = definition.blockModel();
		if (definition.block().assembly() != null) {
			return model == null ? Shapes.empty() : elementOccluder(model,
					DynamicCarrierBlock.assemblyElements(definition, state, level, position),
					DynamicBlockOrientation.toModel(orientation, side), orientation);
		}
		if (definition.block().shape() == DynamicBlockShape.FENCE) {
			return opaqueFace(definition, model, DynamicBlockOrientation.toModel(orientation, side))
					? DynamicCarrierBlock.fenceShape(level, position, 1.0) : Shapes.empty();
		}
		return occluder(definition, orientation, side);
	}

	/** {@link #occluder(DynamicContentDefinition, OctahedralGroup, Direction)} for a block turned only to {@code facing}. */
	static VoxelShape occluder(DynamicContentDefinition definition, Direction facing, Direction side) {
		return occluder(definition, DynamicBlockOrientation.yaw(facing), side);
	}

	/** {@link #occluder(BlockGetter, BlockPos, BlockState, Direction)} for shapes that do not depend on neighbours. */
	static VoxelShape occluder(DynamicContentDefinition definition, OctahedralGroup orientation, Direction side) {
		if (!isBlock(definition)) return Shapes.empty();
		DynamicBlockModel model = definition.blockModel();
		Direction modelSide = DynamicBlockOrientation.toModel(orientation, side);
		return switch (definition.block().shape()) {
			case STAR, CROSS, TORCH, FENCE -> Shapes.empty();
			case CUSTOM -> model == null ? Shapes.empty() : elementOccluder(model, model.elements(), modelSide, orientation);
			case FULL_CUBE, NO_COLLISION -> opaqueFace(definition, model, modelSide) ? Shapes.block() : Shapes.empty();
			case SLAB -> opaqueFace(definition, model, modelSide) ? Shapes.rotate(SLAB, orientation) : Shapes.empty();
		};
	}

	private static boolean isBlock(DynamicContentDefinition definition) {
		return definition != null && definition.block() != null
				&& (definition.item() == null || definition.item().placement() == null);
	}

	/** The model-space direction that {@code facing} turns into the world-space {@code side}. */
	static Direction modelDirection(Direction side, Direction facing) {
		for (Direction direction : Direction.values()) {
			if (DynamicCarrierBlock.orientFromNorth(direction, facing) == side) return direction;
		}
		return side;
	}

	private static boolean opaqueFace(DynamicContentDefinition definition, DynamicBlockModel model, Direction modelSide) {
		if (model == null) return opaque(definition.textureHash(), definition.texture());
		DynamicBlockModelFace face = model.faces().get(modelSide);
		return face != null && opaque(model, face.texture());
	}

	/** Unrotated elements whose face toward {@code modelSide} is drawn with an opaque texture, in world space. */
	private static VoxelShape elementOccluder(DynamicBlockModel model, List<DynamicBlockModelElement> elements,
			Direction modelSide, OctahedralGroup orientation) {
		ElementKey key = new ElementKey(elements, modelSide, orientation);
		VoxelShape cached = ELEMENT_OCCLUDERS.get(key);
		if (cached != null) return cached;
		VoxelShape result = Shapes.empty();
		for (DynamicBlockModelElement element : elements) {
			if (element.rotation() != null) continue;
			DynamicBlockModelFace face = element.faces().get(modelSide);
			if (face == null || !opaque(model, face.texture())) continue;
			result = Shapes.joinUnoptimized(result, Shapes.box(
					element.fromX() / 16.0, element.fromY() / 16.0, element.fromZ() / 16.0,
					element.toX() / 16.0, element.toY() / 16.0, element.toZ() / 16.0), BooleanOp.OR);
		}
		// Only what lies in the block's own cell hides anything; parts reaching into neighbours do not.
		result = Shapes.rotate(Shapes.join(result, Shapes.block(), BooleanOp.AND), orientation);
		if (ELEMENT_OCCLUDERS.size() >= MAX_CACHED) ELEMENT_OCCLUDERS.clear();
		ELEMENT_OCCLUDERS.put(key, result);
		return result;
	}

	/** A named texture is opaque when it and every state variant drawn in its place ({@code id_state}) are. */
	static boolean opaque(DynamicBlockModel model, String textureId) {
		boolean found = false;
		for (DynamicBlockTexture texture : model.textures()) {
			String id = texture.id();
			if (!id.equals(textureId) && !id.startsWith(textureId + "_")) continue;
			found = true;
			if (!opaque(texture.hash(), texture.texture())) return false;
		}
		return found;
	}

	private static boolean opaque(String hash, DynamicTextureSpec texture) {
		if (texture == null) return false;
		if (hash == null) return opaquePixels(texture);
		Boolean known = OPAQUE_TEXTURES.get(hash);
		if (known != null) return known;
		boolean opaque = opaquePixels(texture);
		if (OPAQUE_TEXTURES.size() >= MAX_CACHED * 4) OPAQUE_TEXTURES.clear();
		OPAQUE_TEXTURES.put(hash, opaque);
		return opaque;
	}

	private static boolean opaquePixels(DynamicTextureSpec texture) {
		for (int pixel : texture.argb()) {
			if (pixel >>> 24 != 0xFF) return false;
		}
		return true;
	}

	/** Element lists are immutable and owned by one catalog revision's model, so identity is the right key. */
	private record ElementKey(List<DynamicBlockModelElement> elements, Direction side, OctahedralGroup orientation) {
		@Override public boolean equals(Object other) {
			return other instanceof ElementKey key && key.elements == elements && key.side == side
					&& key.orientation == orientation;
		}

		@Override public int hashCode() {
			return (System.identityHashCode(elements) * 31 + side.ordinal()) * 31 + orientation.ordinal();
		}
	}
}
