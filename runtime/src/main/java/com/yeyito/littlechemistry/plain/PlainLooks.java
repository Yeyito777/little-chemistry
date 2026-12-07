package com.yeyito.littlechemistry.plain;

import com.mojang.math.OctahedralGroup;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockOrientation;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockStateSync;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.transport.ConnectionGeometry;
import com.yeyito.littlechemistry.transport.DynamicBlockConnections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** How a placed plain block looks and collides, from its bound definition and block state alone. */
public final class PlainLooks {
	private static final VoxelShape SLAB = Shapes.box(0, 0, 0, 1, 0.5, 1);
	private static final VoxelShape PLANT = Shapes.box(1.0 / 16.0, 0, 1.0 / 16.0, 15.0 / 16.0, 1, 15.0 / 16.0);
	private static final VoxelShape TORCH = Shapes.box(7.0 / 16.0, 0, 7.0 / 16.0, 9.0 / 16.0, 10.0 / 16.0, 9.0 / 16.0);
	private static final Map<Object, Integer> COLORS = new ConcurrentHashMap<>();

	private PlainLooks() {
	}

	/** The model's facing: the placed facing for blocks that turn toward the player, else north. */
	public static Direction facing(DynamicContentDefinition definition, BlockState state) {
		return definition.block().facesPlayer() ? state.getValue(PlainCarrierBlock.FACING) : Direction.NORTH;
	}

	public static OctahedralGroup orientation(DynamicContentDefinition definition, BlockState state) {
		return DynamicBlockOrientation.yaw(facing(definition, state));
	}

	/** Covered by fully opaque faces on every side in this state: occludes and stops light like stone. */
	static boolean opaque(@Nullable DynamicContentDefinition definition, BlockState state) {
		if (definition == null || definition.block() == null || definition.connections() != null) return false;
		DynamicPlainState plain = PlainBlocks.plainState(definition, state);
		if (plain == null || plain.elements() != null) return false;
		return DynamicBlockStateSync.opaque(definition, facing(definition, state));
	}

	/**
	 * The cuboids this placed block draws and collides with (model space), or null for preset shapes: the state's own,
	 * else the model's with the connection parts toward the neighbours it joins.
	 */
	public static @Nullable List<DynamicBlockModelElement> elements(DynamicContentDefinition definition,
			@Nullable DynamicPlainState plain, BlockGetter level, BlockPos position, BlockState state) {
		if (plain != null && plain.elements() != null) return plain.elements();
		DynamicBlockModel model = definition.blockModel();
		if (model == null) return null;
		if (definition.connections() != null) {
			int links = ConnectionGeometry.toLocal(links(definition, level, position, state), facing(definition, state));
			return ConnectionGeometry.elements(model.elements(), definition.connections(), links);
		}
		return definition.block().shape() == DynamicBlockShape.CUSTOM ? model.elements() : null;
	}

	/**
	 * World-direction mask of faces this block joins, read from the neighbours (no stored state): {@code same} joins the
	 * same plain block, {@code solid} sturdy faces, {@code tag:}/{@code block:} matching blocks.
	 */
	public static int links(DynamicContentDefinition definition, BlockGetter level, BlockPos position, BlockState state) {
		DynamicBlockConnections connections = definition.connections();
		if (connections == null) return 0;
		Direction facing = facing(definition, state);
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		int mask = 0;
		for (Direction world : Direction.values()) {
			Direction local = com.yeyito.littlechemistry.transport.DynamicPortSide.toLocal(world, facing);
			if (!connections.sides().allows(local)) continue;
			neighbor.setWithOffset(position, world);
			BlockState other = level.getBlockState(neighbor);
			for (String rule : connections.connectTo()) {
				if (joins(rule, state, other, level, neighbor, world)) {
					mask |= ConnectionGeometry.bit(world);
					break;
				}
			}
		}
		return mask;
	}

	private static boolean joins(String rule, BlockState self, BlockState other, BlockGetter level, BlockPos neighbor,
			Direction direction) {
		if (rule.equals("same")) return other.getBlock() == self.getBlock();
		if (rule.equals("solid")) return other.isFaceSturdy(level, neighbor, direction.getOpposite());
		if (rule.startsWith("tag:")) {
			Identifier id = Identifier.tryParse(rule.substring(4));
			return id != null && other.is(TagKey.create(Registries.BLOCK, id));
		}
		if (rule.startsWith("block:")) {
			Identifier id = Identifier.tryParse(rule.substring(6));
			return id != null && BuiltInRegistries.BLOCK.getKey(other.getBlock()).equals(id);
		}
		return false;
	}

	static VoxelShape shape(@Nullable DynamicContentDefinition definition, BlockState state, BlockGetter level,
			BlockPos position, boolean collision) {
		if (definition == null || definition.block() == null) return Shapes.block();
		DynamicPlainState plain = PlainBlocks.plainState(definition, state);
		if (collision && plain != null && plain.collision() == DynamicPlainState.Collision.NONE) return Shapes.empty();
		if (collision && plain != null && plain.collision() == DynamicPlainState.Collision.FULL) return Shapes.block();
		List<DynamicBlockModelElement> elements = elements(definition, plain, level, position, state);
		OctahedralGroup orientation = orientation(definition, state);
		if (elements != null) {
			VoxelShape shape = DynamicCarrierBlock.customShape(elements, collision, orientation);
			return !collision && shape.isEmpty() ? Shapes.block() : shape;
		}
		return switch (definition.block().shape()) {
			case FULL_CUBE -> Shapes.block();
			case NO_COLLISION -> collision ? Shapes.empty() : Shapes.block();
			case SLAB -> Shapes.rotate(SLAB, orientation);
			case STAR, CROSS -> collision ? Shapes.empty() : Shapes.rotate(PLANT, orientation);
			case TORCH -> collision ? Shapes.empty() : Shapes.rotate(TORCH, orientation);
			case FENCE, CUSTOM -> Shapes.block();
		};
	}

	/** The texture a face named {@code baseId} shows in state {@code state}: {@code <baseId>_<state>} if it exists. */
	public static @Nullable DynamicBlockTexture texture(DynamicBlockModel model, String baseId, @Nullable String state) {
		DynamicBlockTexture variant = state == null ? null : model.findTexture(baseId + "_" + state);
		return variant != null ? variant : model.findTexture(baseId);
	}

	/**
	 * Average colour (ARGB, opaque) of what the state shows from above: the top face, else the topmost cuboid's top,
	 * else the particle texture. 0 when nothing can be read.
	 */
	public static int topColor(DynamicContentDefinition definition, int index) {
		record Key(DynamicContentDefinition definition, int index) {
			@Override public boolean equals(Object other) {
				return other instanceof Key key && key.definition == definition && key.index == index;
			}

			@Override public int hashCode() {
				return System.identityHashCode(definition) * 31 + index;
			}
		}
		Key key = new Key(definition, index);
		Integer cached = COLORS.get(key);
		if (cached != null) return cached;
		int color = computeTopColor(definition, index);
		if (COLORS.size() > 4096) COLORS.clear();
		COLORS.put(key, color);
		return color;
	}

	private static int computeTopColor(DynamicContentDefinition definition, int index) {
		DynamicBlockModel model = definition.blockModel();
		if (model == null || definition.block() == null || definition.block().plain() == null) return 0;
		DynamicPlainState plain = definition.block().plain().state(index);
		String stateName = plain == null ? null : plain.name();
		String textureId = null;
		DynamicBlockModelFace top = model.faces() == null ? null : model.faces().get(Direction.UP);
		List<DynamicBlockModelElement> elements = plain != null && plain.elements() != null ? plain.elements() : model.elements();
		if (definition.block().shape() != DynamicBlockShape.CUSTOM && top != null) textureId = top.texture();
		else {
			float highest = -1;
			for (DynamicBlockModelElement element : elements) {
				DynamicBlockModelFace face = element.faces().get(Direction.UP);
				if (face != null && element.toY() > highest) {
					highest = element.toY();
					textureId = face.texture();
				}
			}
		}
		if (textureId == null) textureId = model.particleTexture();
		DynamicBlockTexture texture = texture(model, textureId, stateName);
		if (texture == null) return 0;
		long r = 0, g = 0, b = 0, count = 0;
		for (int pixel : texture.texture().argb()) {
			if ((pixel >>> 24) < 128) continue;
			r += pixel >> 16 & 0xFF;
			g += pixel >> 8 & 0xFF;
			b += pixel & 0xFF;
			count++;
		}
		if (count == 0) return 0;
		return 0xFF000000 | (int) (r / count) << 16 | (int) (g / count) << 8 | (int) (b / count);
	}
}
