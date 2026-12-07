package com.yeyito.littlechemistry.transport;

import java.util.List;

/**
 * A block's fluid tank in millibuckets (1000 = one bucket). {@code accepts} lists fluid names it may hold
 * ({@code water}, {@code lava}, a generated fluid's bucket content name, or a registry id such as
 * {@code minecraft:water}); empty accepts any fluid. With {@code showContents} the contents render inside
 * {@code contentsBox} (model pixels 0..16, filled from the bottom by level).
 */
public record DynamicFluidTank(long capacityMb, List<String> accepts, boolean showContents, float[] contentsBox) {
	public static final long MAX_CAPACITY_MB = 1_000_000L;
	public static final int MAX_ACCEPTS = 16;

	public DynamicFluidTank {
		if (capacityMb < 1 || capacityMb > MAX_CAPACITY_MB) {
			throw new IllegalArgumentException("Tank capacityMb must be 1-" + MAX_CAPACITY_MB);
		}
		accepts = accepts == null ? List.of() : List.copyOf(accepts);
		if (accepts.size() > MAX_ACCEPTS) throw new IllegalArgumentException("A tank may name at most 16 accepted fluids");
		for (String name : accepts) {
			if (name == null || !name.matches("[a-z0-9_.-]+(:[a-z0-9_./-]+)?")) {
				throw new IllegalArgumentException("Tank accepted fluid name is invalid: " + name);
			}
		}
		contentsBox = contentsBox == null ? new float[] {1, 1, 1, 15, 15, 15} : contentsBox.clone();
		if (contentsBox.length != 6) throw new IllegalArgumentException("Tank contentsBox needs six coordinates");
		for (float value : contentsBox) {
			if (!Float.isFinite(value) || value < 0 || value > 16) {
				throw new IllegalArgumentException("Tank contentsBox coordinates must be between 0 and 16");
			}
		}
		if (contentsBox[0] >= contentsBox[3] || contentsBox[1] >= contentsBox[4] || contentsBox[2] >= contentsBox[5]) {
			throw new IllegalArgumentException("Tank contentsBox must run from smaller to larger coordinates");
		}
	}

	/** Any fluid, contents drawn just inside the block faces. */
	public static DynamicFluidTank of(long capacityMb) {
		return new DynamicFluidTank(capacityMb, List.of(), true, null);
	}

	public DynamicFluidTank accepting(String... fluids) {
		return new DynamicFluidTank(capacityMb, List.of(fluids), showContents, contentsBox);
	}

	public DynamicFluidTank hiddenContents() {
		return new DynamicFluidTank(capacityMb, accepts, false, contentsBox);
	}

	public DynamicFluidTank contentsBox(float fromX, float fromY, float fromZ, float toX, float toY, float toZ) {
		return new DynamicFluidTank(capacityMb, accepts, true, new float[] {fromX, fromY, fromZ, toX, toY, toZ});
	}

	public long capacityDroplets() {
		return capacityMb * TransportUnits.DROPLETS_PER_MB;
	}

	@Override
	public float[] contentsBox() {
		return contentsBox.clone();
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof DynamicFluidTank tank && tank.capacityMb == capacityMb && tank.accepts.equals(accepts)
				&& tank.showContents == showContents && java.util.Arrays.equals(tank.contentsBox, contentsBox);
	}

	@Override
	public int hashCode() {
		return java.util.Objects.hash(capacityMb, accepts, showContents, java.util.Arrays.hashCode(contentsBox));
	}
}
