package com.yeyito.littlechemistry.content;

import net.minecraft.world.phys.AABB;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a generated block's drawn model reaches, in its own cell's block units (0..1 is the cell). Models may reach up to
 * one block into each neighbour, like vanilla's -16..32 element space; such blocks need wider render and collision
 * bounds than their cell.
 */
public final class DynamicBlockModelBounds {
	private static final AABB CELL = new AABB(0, 0, 0, 1, 1, 1);
	private static final int MAX_CACHED = 2048;
	/** By identity: definitions are immutable records whose own hash walks every texture. */
	private static final Map<DynamicContentDefinition, AABB> BOUNDS = Collections.synchronizedMap(new IdentityHashMap<>());

	private DynamicBlockModelBounds() {
	}

	/** True when any element of the definition's model (or of any assembly cell or variant) leaves its cell. */
	public static boolean overhangs(DynamicContentDefinition definition) {
		AABB bounds = bounds(definition);
		return bounds != CELL;
	}

	/** Unrotated bounds of everything any cell of the block draws, at least the cell itself. */
	public static AABB bounds(DynamicContentDefinition definition) {
		if (definition == null || definition.block() == null || definition.blockModel() == null) return CELL;
		AABB cached = BOUNDS.get(definition);
		if (cached != null) return cached;
		AABB result = CELL;
		boolean overhang = false;
		DynamicBlockAssembly assembly = definition.block().assembly();
		if (assembly != null) {
			for (DynamicBlockAssemblyVariant variant : assembly.variants()) {
				for (DynamicBlockAssemblyCell cell : variant.cells()) {
					for (DynamicBlockModelElement element : cell.elements()) {
						if (!element.overhangs()) continue;
						overhang = true;
						result = result.minmax(elementBounds(element));
					}
				}
			}
		} else if (definition.block().shape() == DynamicBlockShape.CUSTOM) {
			for (DynamicBlockModelElement element : definition.blockModel().elements()) {
				if (!element.overhangs()) continue;
				overhang = true;
				result = result.minmax(elementBounds(element));
			}
		}
		if (!overhang) result = CELL;
		if (BOUNDS.size() >= MAX_CACHED) BOUNDS.clear();
		BOUNDS.put(definition, result);
		return result;
	}

	/** Element bounds in block units, rotated corners included. */
	static AABB elementBounds(DynamicBlockModelElement element) {
		if (element.rotation() == null) {
			return new AABB(element.fromX() / 16.0, element.fromY() / 16.0, element.fromZ() / 16.0,
					element.toX() / 16.0, element.toY() / 16.0, element.toZ() / 16.0);
		}
		org.joml.Matrix4f transform = element.rotation().transform();
		org.joml.Vector3f corner = new org.joml.Vector3f();
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (int index = 0; index < 8; index++) {
			corner.set((index & 1) == 0 ? element.fromX() : element.toX(), (index & 2) == 0 ? element.fromY() : element.toY(),
					(index & 4) == 0 ? element.fromZ() : element.toZ()).div(16.0F);
			transform.transformPosition(corner);
			minX = Math.min(minX, corner.x);
			minY = Math.min(minY, corner.y);
			minZ = Math.min(minZ, corner.z);
			maxX = Math.max(maxX, corner.x);
			maxY = Math.max(maxY, corner.y);
			maxZ = Math.max(maxZ, corner.z);
		}
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}

	/** {@code elements} reach outside the cell. */
	public static boolean overhangs(List<DynamicBlockModelElement> elements) {
		for (DynamicBlockModelElement element : elements) if (element.overhangs()) return true;
		return false;
	}
}
