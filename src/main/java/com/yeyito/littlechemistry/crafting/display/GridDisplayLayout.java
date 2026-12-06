package com.yeyito.littlechemistry.crafting.display;

import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Where the items left in a crafting grid lie on top of their table: which slots form the grid, which face of the model is
 * the table top, and the spot, turn and size of each item. Pure geometry (block units relative to the block's own cell,
 * or the root cell of a multi-cell block) shared by the server (which slots to send) and the client (where to draw).
 */
public final class GridDisplayLayout {
	/** Margin kept free along each edge of the top. */
	static final double INSET = 1.0 / 16.0;
	/** Share of a grid cell an item covers. */
	static final double ITEM_FILL = 0.86;
	/** Largest item drawn, in blocks: a quarter of a block, like a crafting-table cell. */
	static final double MAX_ITEM = 0.25;
	/** Fewest input slots, and rows and columns, that make a workstation's inputs a crafting grid. */
	static final int MIN_GRID_INPUTS = 4;
	/** Lift above the top, so items never share a plane with it. */
	static final double LIFT = 0.004;
	/** Same top height within this many blocks (a quarter pixel). */
	private static final double SAME_HEIGHT = 1.0 / 64.0;

	/** The vanilla crafting table's 3x3 grid: slot i in column i % 3, row i / 3. */
	public static final Grid CRAFTING_TABLE = craftingTableGrid();
	/** The vanilla crafting table's top face. */
	public static final Surface CRAFTING_TABLE_TOP = new Surface(0, 0, 1, 1, 1);

	private GridDisplayLayout() {
	}

	/** Grid cells per slot; {@code slots[i]} sits at {@code columns[i]}, {@code rows[i]}. Row 0 is the far row. */
	public record Grid(int columnCount, int rowCount, int[] slots, int[] columns, int[] rows) {
		public int size() {
			return slots.length;
		}

		/** Position of {@code slot} in {@link #slots}, or -1. */
		public int indexOf(int slot) {
			for (int index = 0; index < slots.length; index++) if (slots[index] == slot) return index;
			return -1;
		}
	}

	/** An axis-aligned box in block units. */
	public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		double areaXZ() {
			return Math.max(0, maxX - minX) * Math.max(0, maxZ - minZ);
		}
	}

	/** A flat rectangle at height {@code y} that items can lie on. */
	public record Surface(double minX, double minZ, double maxX, double maxZ, double y) {
	}

	/** One item: its centre point on the surface, its turn about the vertical (degrees) and its size in blocks. */
	public record Placement(int slot, double x, double y, double z, float yaw, float size) {
	}

	private static Grid craftingTableGrid() {
		int[] slots = new int[9];
		int[] columns = new int[9];
		int[] rows = new int[9];
		for (int slot = 0; slot < 9; slot++) {
			slots[slot] = slot;
			columns[slot] = slot % 3;
			rows[slot] = slot / 3;
		}
		return new Grid(3, 3, slots, columns, rows);
	}

	/**
	 * The crafting grid of a workstation: its input slots laid out as on its screen, or null when they are no grid (fewer
	 * than four, or a single row or column, like a furnace's one input).
	 */
	public static @Nullable Grid workstationGrid(@Nullable DynamicWorkstationSpec workstation) {
		return workstation == null ? null : workstationGrid(workstation.slots());
	}

	static @Nullable Grid workstationGrid(List<DynamicWorkstationSlot> slots) {
		int count = 0;
		for (DynamicWorkstationSlot slot : slots) if (slot.role() == DynamicWorkstationSlotRole.INPUT) count++;
		if (count < MIN_GRID_INPUTS) return null;
		int[] indexes = new int[count];
		int[] x = new int[count];
		int[] y = new int[count];
		int next = 0;
		for (int index = 0; index < slots.size(); index++) {
			DynamicWorkstationSlot slot = slots.get(index);
			if (slot.role() != DynamicWorkstationSlotRole.INPUT) continue;
			indexes[next] = index;
			x[next] = slot.x();
			y[next] = slot.y();
			next++;
		}
		Grid grid = grid(indexes, x, y);
		return grid.columnCount() >= 2 && grid.rowCount() >= 2 ? grid : null;
	}

	/** Columns and rows from screen positions: each distinct x is a column, each distinct y a row, in order. */
	static Grid grid(int[] slots, int[] x, int[] y) {
		int[] columnValues = distinctSorted(x);
		int[] rowValues = distinctSorted(y);
		int[] columns = new int[slots.length];
		int[] rows = new int[slots.length];
		for (int index = 0; index < slots.length; index++) {
			columns[index] = Arrays.binarySearch(columnValues, x[index]);
			rows[index] = Arrays.binarySearch(rowValues, y[index]);
		}
		return new Grid(columnValues.length, rowValues.length, slots.clone(), columns, rows);
	}

	private static int[] distinctSorted(int[] values) {
		return Arrays.stream(values).distinct().sorted().toArray();
	}

	/**
	 * The table top of a model: the highest level whose faces cover a good part of the model's footprint as one
	 * rectangle, with nothing taller over much of it. Posts, handles and back panels that stand higher are passed over.
	 * Null when no level qualifies (a model with no sensible top).
	 */
	public static @Nullable Surface surface(List<Box> boxes, List<Box> obstacles) {
		if (boxes.isEmpty()) return null;
		double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (Box box : boxes) {
			minX = Math.min(minX, box.minX());
			minZ = Math.min(minZ, box.minZ());
			maxX = Math.max(maxX, box.maxX());
			maxZ = Math.max(maxZ, box.maxZ());
		}
		for (Box box : obstacles) {
			minX = Math.min(minX, box.minX());
			minZ = Math.min(minZ, box.minZ());
			maxX = Math.max(maxX, box.maxX());
			maxZ = Math.max(maxZ, box.maxZ());
		}
		double footprint = (maxX - minX) * (maxZ - minZ);
		if (footprint <= 0) return null;
		double[] heights = boxes.stream().mapToDouble(Box::maxY).sorted().toArray();
		double previous = Double.NaN;
		for (int index = heights.length - 1; index >= 0; index--) {
			double height = heights[index];
			if (!Double.isNaN(previous) && previous - height < SAME_HEIGHT) continue;
			previous = height;
			Surface candidate = level(boxes, obstacles, height, footprint);
			if (candidate != null) return candidate;
		}
		return null;
	}

	private static @Nullable Surface level(List<Box> boxes, List<Box> obstacles, double height, double footprint) {
		double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		double covered = 0;
		for (Box box : boxes) {
			if (Math.abs(box.maxY() - height) >= SAME_HEIGHT) continue;
			minX = Math.min(minX, box.minX());
			minZ = Math.min(minZ, box.minZ());
			maxX = Math.max(maxX, box.maxX());
			maxZ = Math.max(maxZ, box.maxZ());
			covered += box.areaXZ();
		}
		double width = maxX - minX;
		double depth = maxZ - minZ;
		if (width < 0.375 || depth < 0.375) return null;
		double area = width * depth;
		if (covered < 0.3 * footprint || covered < 0.6 * area) return null;
		double blocked = 0;
		for (List<Box> list : List.of(boxes, obstacles)) {
			for (Box box : list) {
				if (box.maxY() <= height + SAME_HEIGHT || box.minY() >= height + MAX_ITEM) continue;
				double overlapX = Math.min(maxX, box.maxX()) - Math.max(minX, box.minX());
				double overlapZ = Math.min(maxZ, box.maxZ()) - Math.max(minZ, box.minZ());
				if (overlapX > 0 && overlapZ > 0) blocked += overlapX * overlapZ;
			}
		}
		if (blocked > 0.15 * area) return null;
		return new Surface(minX, minZ, maxX, maxZ, height);
	}

	/**
	 * Lays {@code grid} on {@code surface}, as seen by someone standing on the {@code front} side of the block: row 0 is
	 * the far row and column 0 is on their left, and each item's top points away from them. A long grid on a top that
	 * runs the other way turns a quarter when that makes its items clearly bigger. Coordinates stay in the surface's
	 * space; see {@link #turn} to place a block's north-authored model into the world.
	 */
	public static Placement[] place(Grid grid, Surface surface, Direction front) {
		if (!front.getAxis().isHorizontal()) throw new IllegalArgumentException("A table front must be horizontal");
		Direction away = front.getOpposite();
		Direction right = away.getClockWise();
		double width = Math.max(0, surface.maxX() - surface.minX() - 2 * INSET);
		double depth = Math.max(0, surface.maxZ() - surface.minZ() - 2 * INSET);
		double along = right.getAxis() == Direction.Axis.X ? width : depth;
		double across = right.getAxis() == Direction.Axis.X ? depth : width;
		double cell = Math.min(along / grid.columnCount(), across / grid.rowCount());
		double turnedCell = Math.min(across / grid.columnCount(), along / grid.rowCount());
		if (turnedCell > cell * 1.25) {
			// Seen from the left side instead: the grid's columns now run along the old away direction.
			right = away;
			away = away.getCounterClockWise();
			cell = turnedCell;
		}
		double centerX = (surface.minX() + surface.maxX()) / 2;
		double centerZ = (surface.minZ() + surface.maxZ()) / 2;
		float size = (float) Math.min(cell * ITEM_FILL, MAX_ITEM);
		float yaw = yaw(away);
		Placement[] placements = new Placement[grid.size()];
		for (int index = 0; index < grid.size(); index++) {
			double u = (grid.columns()[index] + 0.5 - grid.columnCount() / 2.0) * cell;
			double v = (grid.rowCount() / 2.0 - grid.rows()[index] - 0.5) * cell;
			double x = centerX + right.getStepX() * u + away.getStepX() * v;
			double z = centerZ + right.getStepZ() * u + away.getStepZ() * v;
			placements[index] = new Placement(grid.slots()[index], x, surface.y() + LIFT, z, yaw, size);
		}
		return placements;
	}

	/**
	 * Turn (degrees about +Y) taking an item lying flat with its top toward north to its top toward {@code away}; the
	 * same sense as {@code Axis.YP.rotationDegrees}.
	 */
	static float yaw(Direction away) {
		return switch (away) {
			case SOUTH -> 180.0F;
			case EAST -> -90.0F;
			case WEST -> 90.0F;
			default -> 0.0F;
		};
	}

	/**
	 * Turns placements of a north-authored model (front to the north) about the root cell's vertical centre line so the
	 * model's north side points to {@code facing}, the way placed generated blocks and their assemblies turn.
	 */
	public static Placement[] turn(Placement[] placements, Direction facing) {
		if (facing == Direction.NORTH || !facing.getAxis().isHorizontal()) return placements;
		Placement[] turned = new Placement[placements.length];
		float extra = yaw(facing.getOpposite()) - 180.0F;
		for (int index = 0; index < placements.length; index++) {
			Placement placement = placements[index];
			double x = placement.x() - 0.5;
			double z = placement.z() - 0.5;
			double turnedX;
			double turnedZ;
			switch (facing) {
				case EAST -> {
					turnedX = -z;
					turnedZ = x;
				}
				case SOUTH -> {
					turnedX = -x;
					turnedZ = -z;
				}
				default -> {
					turnedX = z;
					turnedZ = -x;
				}
			}
			turned[index] = new Placement(placement.slot(), turnedX + 0.5, placement.y(), turnedZ + 0.5,
					placement.yaw() + extra, placement.size());
		}
		return turned;
	}
}
