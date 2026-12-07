package com.yeyito.littlechemistry.ability.layout;

import java.util.List;

/**
 * Snapping for the HUD editor. A dragged box's left edge, centre and right edge snap (within a threshold) to the
 * screen's edges (inset by {@link #EDGE}), its centre line, and other elements' edges and centres, or sit next to them
 * with a {@link #GAP}; vertically the same with top/centre/bottom. Without a snap on an axis, the optional grid rounds
 * the position.
 */
public final class HudSnap {
	public static final int EDGE = 4;
	public static final int GAP = 2;
	public static final int THRESHOLD = 4;
	/** No guide line on that axis. */
	public static final int NONE = Integer.MIN_VALUE;

	private HudSnap() {
	}

	/**
	 * Snapped top-left, the guide line (x of a vertical line, y of a horizontal line) each axis snapped to, and the
	 * index in {@code others} of the element each axis snapped to (-1: the screen, the grid, or nothing).
	 */
	public record Result(int x, int y, int guideX, int guideY, int otherX, int otherY) {
	}

	public static Result move(HudRect box, int width, int height, List<HudRect> others, int threshold, int grid) {
		int[] x = axis(box.x(), box.w(), width, others, threshold, true);
		int[] y = axis(box.y(), box.h(), height, others, threshold, false);
		int left = x[1] == NONE ? gridded(box.x(), grid) : x[0];
		int top = y[1] == NONE ? gridded(box.y(), grid) : y[0];
		left = HudPlacement.clamp(left, box.w(), width);
		top = HudPlacement.clamp(top, box.h(), height);
		return new Result(left, top, x[1], y[1], x[2], y[2]);
	}

	private static int gridded(int value, int grid) {
		return grid > 1 ? Math.round(value / (float) grid) * grid : value;
	}

	/** {snapped start, guide line or NONE, index of the element snapped to or -1}. */
	private static int[] axis(int start, int length, int size, List<HudRect> others, int threshold, boolean horizontal) {
		int best = threshold + 1;
		int snapped = start;
		int guide = NONE;
		int other = -1;
		// Each candidate: the line, and which part of the box goes on it (0 start, 1 centre, 2 end).
		int[][] targets = new int[6 + others.size() * 5][];
		int n = 0;
		targets[n++] = new int[] {EDGE, 0};
		targets[n++] = new int[] {size - EDGE, 2};
		targets[n++] = new int[] {size / 2, 1};
		for (HudRect rect : others) {
			int from = horizontal ? rect.x() : rect.y();
			int to = horizontal ? rect.right() : rect.bottom();
			targets[n++] = new int[] {from, 0};
			targets[n++] = new int[] {to, 2};
			targets[n++] = new int[] {(from + to) / 2, 1};
			targets[n++] = new int[] {to + GAP, 0};
			targets[n++] = new int[] {from - GAP, 2};
		}
		for (int i = 0; i < n; i++) {
			int line = targets[i][0];
			int candidate = switch (targets[i][1]) {
				case 0 -> line;
				case 1 -> line - length / 2;
				default -> line - length;
			};
			int distance = Math.abs(candidate - start);
			if (distance < best) {
				best = distance;
				snapped = candidate;
				guide = line;
				other = i < 3 ? -1 : (i - 3) / 5;
			}
		}
		return new int[] {snapped, guide, other};
	}

	/** A dragged scale: steps of 0.05, pulled to exactly 1 when close, within the allowed range. */
	public static float scale(float raw) {
		float clamped = HudPlacement.clampScale(raw);
		if (Math.abs(clamped - 1.0F) < 0.06F) return 1.0F;
		return HudPlacement.clampScale(Math.round(clamped * 20.0F) / 20.0F);
	}

	/**
	 * Moves a default-stacked box along its anchor's growth direction (up when {@code growsUp}) until it clears every
	 * box the player placed; unchanged when clearing them would push it off the screen.
	 */
	public static HudRect clear(HudRect box, boolean growsUp, List<HudRect> taken, int height) {
		if (taken.isEmpty()) return box;
		HudRect moved = box;
		for (int guard = 0; guard <= taken.size(); guard++) {
			HudRect hit = null;
			for (HudRect other : taken) {
				if (moved.overlaps(other, 0)) {
					hit = other;
					break;
				}
			}
			if (hit == null) {
				return moved.y() < 0 || moved.bottom() > height ? box : moved;
			}
			moved = moved.at(moved.x(), growsUp ? hit.y() - GAP - moved.h() : hit.bottom() + GAP);
		}
		return box;
	}
}
