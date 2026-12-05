package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds the element list a connecting block draws and collides with for one set of connected faces. Masks are
 * model-local: bit {@code Direction.ordinal()} set when that face connects. Lists are cached by definition identity and
 * mask, so renderers and collision see stable list instances (the carrier block caches shapes by list identity).
 */
public final class ConnectionGeometry {
	private static final Map<Key, List<DynamicBlockModelElement>> CACHE = new ConcurrentHashMap<>();
	private static final int MAX_CACHED = 8192;
	private static final int HORIZONTAL_NS = bit(Direction.NORTH) | bit(Direction.SOUTH);
	private static final int HORIZONTAL_EW = bit(Direction.EAST) | bit(Direction.WEST);
	private static final int VERTICAL = bit(Direction.UP) | bit(Direction.DOWN);

	private ConnectionGeometry() {
	}

	public static int bit(Direction direction) {
		return 1 << direction.ordinal();
	}

	/** Every face the connection sides allow, as a model-local mask (preview, item icons). */
	public static int allAllowed(DynamicConnectionSides sides) {
		int mask = 0;
		for (Direction direction : Direction.values()) if (sides.allows(direction)) mask |= bit(direction);
		return mask;
	}

	public static List<DynamicBlockModelElement> elements(List<DynamicBlockModelElement> core,
			DynamicBlockConnections connections, int localMask) {
		Key key = new Key(System.identityHashCode(core), System.identityHashCode(connections), core, connections, localMask);
		List<DynamicBlockModelElement> cached = CACHE.get(key);
		if (cached != null) return cached;
		List<DynamicBlockModelElement> built = build(core, connections, localMask);
		if (CACHE.size() >= MAX_CACHED) CACHE.clear();
		CACHE.put(key, built);
		return built;
	}

	static List<DynamicBlockModelElement> build(List<DynamicBlockModelElement> core,
			DynamicBlockConnections connections, int mask) {
		List<DynamicBlockModelElement> result = new ArrayList<>();
		List<DynamicBlockModelElement> straight = connections.straight();
		if (straight != null && mask == HORIZONTAL_NS) result.addAll(straight);
		else if (straight != null && mask == HORIZONTAL_EW) {
			for (DynamicBlockModelElement element : straight) result.add(turn(element, Direction.EAST));
		} else if (straight != null && mask == VERTICAL) {
			for (DynamicBlockModelElement element : straight) result.add(turn(element, Direction.UP));
		} else result.addAll(core);
		for (Direction direction : Direction.values()) {
			boolean connected = (mask & bit(direction)) != 0;
			if (connected) {
				List<DynamicBlockModelElement> explicit = direction == Direction.UP ? connections.armUp()
						: direction == Direction.DOWN ? connections.armDown() : null;
				if (explicit != null) result.addAll(explicit);
				else for (DynamicBlockModelElement element : connections.arm()) result.add(turn(element, direction));
			} else if (connections.sides().allows(direction)) {
				for (DynamicBlockModelElement element : connections.cap()) result.add(turn(element, direction));
			}
		}
		if (connections.mergeFaces() && mask != 0) {
			List<DynamicBlockModelElement> merged = new ArrayList<>(result.size());
			for (DynamicBlockModelElement element : result) {
				DynamicBlockModelElement kept = withoutBoundaryFaces(element, mask);
				if (kept != null) merged.add(kept);
			}
			result = merged;
		}
		return List.copyOf(result);
	}

	/** Turns a north-authored element to face {@code target} (any of the six directions). */
	public static DynamicBlockModelElement turn(DynamicBlockModelElement element, Direction target) {
		return switch (target) {
			case NORTH -> element;
			case EAST -> yQuarter(element, 1);
			case SOUTH -> yQuarter(element, 2);
			case WEST -> yQuarter(element, 3);
			case UP -> transform(element, Direction.UP);
			case DOWN -> transform(element, Direction.DOWN);
		};
	}

	private static DynamicBlockModelElement yQuarter(DynamicBlockModelElement element, int turns) {
		DynamicBlockModelElement current = element;
		for (int turn = 0; turn < turns; turn++) {
			// Clockwise from above: (x, z) -> (16 - z, x); north faces become east.
			float fromX = 16 - current.toZ();
			float toX = 16 - current.fromZ();
			float fromZ = current.fromX();
			float toZ = current.toX();
			EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
			current.faces().forEach((direction, face) -> faces.put(
					direction.getAxis().isVertical() ? direction : direction.getClockWise(), face));
			current = new DynamicBlockModelElement(fromX, current.fromY(), fromZ, toX, current.toY(), toZ,
					current.collision(), faces);
		}
		return current;
	}

	private static DynamicBlockModelElement transform(DynamicBlockModelElement element, Direction target) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		if (target == Direction.UP) {
			// (x, y, z) -> (x, 16 - z, y): the north end rises to the top.
			element.faces().forEach((direction, face) -> faces.put(switch (direction) {
				case NORTH -> Direction.UP;
				case UP -> Direction.SOUTH;
				case SOUTH -> Direction.DOWN;
				case DOWN -> Direction.NORTH;
				default -> direction;
			}, face));
			return new DynamicBlockModelElement(element.fromX(), 16 - element.toZ(), element.fromY(),
					element.toX(), 16 - element.fromZ(), element.toY(), element.collision(), faces);
		}
		// (x, y, z) -> (x, z, 16 - y): the north end sinks to the bottom.
		element.faces().forEach((direction, face) -> faces.put(switch (direction) {
			case NORTH -> Direction.DOWN;
			case DOWN -> Direction.SOUTH;
			case SOUTH -> Direction.UP;
			case UP -> Direction.NORTH;
			default -> direction;
		}, face));
		return new DynamicBlockModelElement(element.fromX(), element.fromZ(), 16 - element.toY(),
				element.toX(), element.toZ(), 16 - element.fromY(), element.collision(), faces);
	}

	private static DynamicBlockModelElement withoutBoundaryFaces(DynamicBlockModelElement element, int mask) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		boolean removed = false;
		for (var entry : element.faces().entrySet()) {
			Direction direction = entry.getKey();
			if ((mask & bit(direction)) != 0 && onBoundary(element, direction)) removed = true;
			else faces.put(direction, entry.getValue());
		}
		if (!removed) return element;
		if (faces.isEmpty()) return null;
		return new DynamicBlockModelElement(element.fromX(), element.fromY(), element.fromZ(),
				element.toX(), element.toY(), element.toZ(), element.collision(), faces, element.rotation());
	}

	private static boolean onBoundary(DynamicBlockModelElement element, Direction direction) {
		return switch (direction) {
			case NORTH -> element.fromZ() == 0;
			case SOUTH -> element.toZ() == 16;
			case WEST -> element.fromX() == 0;
			case EAST -> element.toX() == 16;
			case DOWN -> element.fromY() == 0;
			case UP -> element.toY() == 16;
		};
	}

	private static final Map<DynamicBlockConnections, com.yeyito.littlechemistry.content.DynamicBlockModel> ITEM_MODELS =
			java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	/** The block model an item icon or preview draws: the block joined on two opposite faces. */
	public static com.yeyito.littlechemistry.content.DynamicBlockModel itemModel(
			com.yeyito.littlechemistry.content.DynamicContentDefinition definition) {
		com.yeyito.littlechemistry.content.DynamicBlockModel model = definition.blockModel();
		DynamicBlockConnections connections = definition.connections();
		if (model == null || connections == null) return model;
		synchronized (ITEM_MODELS) {
			com.yeyito.littlechemistry.content.DynamicBlockModel cached = ITEM_MODELS.get(connections);
			if (cached != null && cached.textures() == model.textures()) return cached;
			int mask = connections.sides() == DynamicConnectionSides.VERTICAL
					? bit(Direction.UP) | bit(Direction.DOWN) : HORIZONTAL_NS;
			cached = new com.yeyito.littlechemistry.content.DynamicBlockModel(model.textures(), model.particleTexture(),
					model.faces(), elements(model.elements(), connections, mask), model.rig());
			ITEM_MODELS.put(connections, cached);
			return cached;
		}
	}

	/** Model-local mask from a world mask for a model whose north faces {@code facing}. */
	public static int toLocal(int worldMask, Direction facing) {
		if (facing == Direction.NORTH) return worldMask;
		int local = 0;
		for (Direction direction : Direction.values()) {
			Direction world = com.yeyito.littlechemistry.content.DynamicCarrierBlock.orientFromNorth(direction, facing);
			if ((worldMask & bit(world)) != 0) local |= bit(direction);
		}
		return local;
	}

	private record Key(int coreHash, int connectionsHash, List<DynamicBlockModelElement> core,
			DynamicBlockConnections connections, int mask) {
		@Override
		public boolean equals(Object other) {
			return other instanceof Key key && key.core == core && key.connections == connections && key.mask == mask;
		}

		@Override
		public int hashCode() {
			return (coreHash * 31 + connectionsHash) * 64 + mask;
		}
	}
}
