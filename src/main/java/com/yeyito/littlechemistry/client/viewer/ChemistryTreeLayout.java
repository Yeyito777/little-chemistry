package com.yeyito.littlechemistry.client.viewer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Positions for a {@link ChemistryTree}: one column band per depth, left to right. A band taller than
 * {@link #rowLimit} wraps into several sub-columns (odd ones shifted half a row so edges slip between
 * nodes). Order inside a band comes from a few barycenter sweeps, which keeps most edges short and
 * uncrossed. Computed once per graph; the screen only transforms it.
 */
public final class ChemistryTreeLayout {
	public static final int NODE = 26;
	static final int CELL_WIDTH = 34;
	static final int CELL_HEIGHT = 32;
	static final int BAND_GAP = 44;
	private static final int SWEEPS = 6;

	private final int[] x;
	private final int[] y;
	private final List<int[]> bands;
	private final int rowLimit;
	private final int width;
	private final int height;

	public ChemistryTreeLayout(ChemistryTree tree) {
		int count = tree.nodes().size();
		x = new int[count];
		y = new int[count];
		rowLimit = rowLimit(count);
		List<List<Integer>> grouped = new ArrayList<>();
		for (int depth = 0; depth <= tree.maxDepth(); depth++) grouped.add(new ArrayList<>());
		for (int node = 0; node < count; node++) grouped.get(tree.nodes().get(node).depth()).add(node);
		bands = new ArrayList<>(grouped.size());
		for (List<Integer> band : grouped) {
			band.sort(Comparator.comparing(node -> tree.nodes().get(node).name()));
			bands.add(band.stream().mapToInt(Integer::intValue).toArray());
		}

		double[] position = new double[count];
		for (int[] band : bands) place(band, position);
		for (int sweep = 0; sweep < SWEEPS; sweep++) {
			for (int depth = 1; depth < bands.size(); depth++) order(tree, depth, position, true);
			for (int depth = bands.size() - 2; depth >= 0; depth--) order(tree, depth, position, false);
		}
		for (int depth = 1; depth < bands.size(); depth++) order(tree, depth, position, true);

		int tallest = 1;
		for (int[] band : bands) tallest = Math.max(tallest, rows(band.length));
		int left = 0;
		for (int[] band : bands) {
			int columns = columns(band.length);
			int rows = rows(band.length);
			int top = (tallest - rows) * CELL_HEIGHT / 2;
			for (int slot = 0; slot < band.length; slot++) {
				int node = band[slot];
				int column = slot % columns;
				x[node] = left + column * CELL_WIDTH;
				y[node] = top + slot / columns * CELL_HEIGHT + (column % 2 == 1 ? CELL_HEIGHT / 2 : 0);
			}
			left += Math.max(1, columns) * CELL_WIDTH + BAND_GAP;
		}
		width = count == 0 ? 0 : left - BAND_GAP - (CELL_WIDTH - NODE);
		height = count == 0 ? 0 : tallest * CELL_HEIGHT + CELL_HEIGHT / 2;
	}

	/** Roughly square overall: about 1.3·√n rows per band, kept between 8 and 48. */
	static int rowLimit(int count) {
		return Math.max(8, Math.min(48, (int) Math.round(Math.sqrt(count) * 1.3)));
	}

	private int columns(int size) {
		return Math.max(1, (size + rowLimit - 1) / rowLimit);
	}

	private int rows(int size) {
		int columns = columns(size);
		return Math.max(1, (size + columns - 1) / columns);
	}

	/** Vertical position (in rows, centred on 0) of each node in its band's current order. */
	private void place(int[] band, double[] position) {
		int columns = columns(band.length);
		int rows = rows(band.length);
		for (int slot = 0; slot < band.length; slot++) {
			double offset = (slot % columns) % 2 == 1 ? 0.5 : 0;
			position[band[slot]] = slot / columns + offset - (rows - 1) / 2.0;
		}
	}

	/** Sorts one band by the mean position of its neighbours in earlier (forward) or later bands. */
	private void order(ChemistryTree tree, int depth, double[] position, boolean forward) {
		int[] band = bands.get(depth);
		double[] key = new double[tree.nodes().size()];
		for (int node : band) {
			ChemistryTree.Node current = tree.nodes().get(node);
			int[] neighbours = forward ? current.ingredients() : current.products();
			double sum = 0;
			int used = 0;
			for (int neighbour : neighbours) {
				int other = tree.nodes().get(neighbour).depth();
				if (forward ? other < depth : other > depth) {
					sum += position[neighbour];
					used++;
				}
			}
			key[node] = used == 0 ? position[node] : sum / used;
		}
		Integer[] boxed = new Integer[band.length];
		for (int slot = 0; slot < band.length; slot++) boxed[slot] = band[slot];
		java.util.Arrays.sort(boxed, Comparator.comparingDouble(node -> key[node]));
		for (int slot = 0; slot < band.length; slot++) band[slot] = boxed[slot];
		place(band, position);
	}

	public int x(int node) {
		return x[node];
	}

	public int y(int node) {
		return y[node];
	}

	/** Width and height of the whole drawing in tree units. */
	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	int rowLimit() {
		return rowLimit;
	}
}
