package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * {@link DynamicPlateExtrusion} for block-style model elements (custom blocks, custom-geometry entities, assembly
 * cells). Faces use exactly {@code DynamicBlockModelRenderer.cuboid}'s corners and default UV crops; each face samples
 * its own named texture, looked up by its base ID.
 */
public final class DynamicElementPlates {
	private DynamicElementPlates() {
	}

	/** The element as {@link DynamicBoxShaping} draws it, or null when it draws as an ordinary cuboid. */
	public static DynamicPlateExtrusion.Plate<Direction> plate(DynamicBlockModelElement element,
			Function<String, DynamicTextureSpec> textures) {
		Map<String, DynamicPlateExtrusion.Texels> decoded = new HashMap<>();
		List<DynamicPlateExtrusion.Face<Direction>> faces = new ArrayList<>(6);
		for (Direction direction : Direction.values()) {
			DynamicBlockModelFace face = element.faces().get(direction);
			if (face == null) continue;
			DynamicTextureSpec texture = textures.apply(face.texture());
			if (texture == null) return null;
			DynamicPlateExtrusion.Texels texels = decoded.computeIfAbsent(face.texture(),
					ignored -> DynamicPlateExtrusion.Texels.of(texture));
			float[] positions = corners(direction, element.fromX(), element.fromY(), element.fromZ(),
					element.toX(), element.toY(), element.toZ());
			DynamicBlockUv uv = face.uv() == null
					? autoUv(direction, element.fromX(), element.fromY(), element.fromZ(),
							element.toX(), element.toY(), element.toZ())
					: face.uv();
			float su = texels.width() / 16.0F;
			float sv = texels.height() / 16.0F;
			float u0 = uv.u0() * su, v0 = uv.v0() * sv, u1 = uv.u1() * su, v1 = uv.v1() * sv;
			faces.add(new DynamicPlateExtrusion.Face<>(positions, new float[] {u0, v1, u1, v1, u1, v0, u0, v0},
					texels, direction));
		}
		return DynamicBoxShaping.shape(faces);
	}

	/** Corner order of {@code DynamicBlockModelRenderer.cuboid}, in 0..16 model pixels. */
	public static float[] corners(Direction direction, float minX, float minY, float minZ,
			float maxX, float maxY, float maxZ) {
		return switch (direction) {
			case SOUTH -> new float[] {minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ};
			case NORTH -> new float[] {maxX, minY, minZ, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ};
			case EAST -> new float[] {maxX, minY, maxZ, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ};
			case WEST -> new float[] {minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ};
			case UP -> new float[] {minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, minX, maxY, minZ};
			case DOWN -> new float[] {minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ};
		};
	}

	/** Vanilla-style UV crop of a face from the element's own coordinates ({@link DynamicBlockUv#auto} past the cell). */
	public static DynamicBlockUv autoUv(Direction direction, float minX, float minY, float minZ,
			float maxX, float maxY, float maxZ) {
		return switch (direction) {
			case SOUTH -> DynamicBlockUv.auto(minX, 16 - maxY, maxX, 16 - minY);
			case NORTH -> DynamicBlockUv.auto(16 - maxX, 16 - maxY, 16 - minX, 16 - minY);
			case EAST -> DynamicBlockUv.auto(16 - maxZ, 16 - maxY, 16 - minZ, 16 - minY);
			case WEST -> DynamicBlockUv.auto(minZ, 16 - maxY, maxZ, 16 - minY);
			case UP -> DynamicBlockUv.auto(minX, minZ, maxX, maxZ);
			case DOWN -> DynamicBlockUv.auto(minX, 16 - maxZ, maxX, 16 - minZ);
		};
	}
}
