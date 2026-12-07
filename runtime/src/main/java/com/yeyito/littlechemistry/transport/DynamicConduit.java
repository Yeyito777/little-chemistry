package com.yeyito.littlechemistry.transport;

/**
 * Makes a block a segment of a transport line. Segments of the same medium join into one network whatever invention
 * they came from. {@code rate}: a cable's charge per tick, a fluid pipe's millibuckets per tick, an item pipe's items
 * per second (the slowest segment limits its network). {@code extract}: a pipe segment that also pulls from adjacent
 * inventories or tanks with no declared ports (vanilla chests, furnaces, cauldrons). {@code speed}: a belt's blocks
 * per second.
 */
public record DynamicConduit(DynamicTransportMedium medium, DynamicConduitKind kind, int rate, boolean extract,
		float speed) {
	public static final int MAX_ENERGY_RATE = 1_000_000;
	public static final int MAX_FLUID_RATE_MB = 10_000;
	public static final int MAX_ITEM_RATE = 64;

	public DynamicConduit {
		if (medium == null || kind == null) throw new IllegalArgumentException("A conduit needs a medium and a kind");
		switch (kind) {
			case CABLE -> {
				if (medium != DynamicTransportMedium.ENERGY) throw new IllegalArgumentException("A CABLE carries energy");
				if (rate < 1 || rate > MAX_ENERGY_RATE) {
					throw new IllegalArgumentException("Cable rate must be 1-" + MAX_ENERGY_RATE + " charge per tick");
				}
				if (extract) throw new IllegalArgumentException("Cables do not extract; generators push through OUT ports");
			}
			case PIPE -> {
				if (medium == DynamicTransportMedium.ENERGY) throw new IllegalArgumentException("Energy travels in a CABLE");
				int max = medium == DynamicTransportMedium.FLUID ? MAX_FLUID_RATE_MB : MAX_ITEM_RATE;
				if (rate < 1 || rate > max) {
					throw new IllegalArgumentException(medium == DynamicTransportMedium.FLUID
							? "Fluid pipe rate must be 1-" + max + " millibuckets per tick"
							: "Item pipe rate must be 1-" + max + " items per second");
				}
			}
			case BELT -> {
				if (medium != DynamicTransportMedium.ITEM) throw new IllegalArgumentException("A BELT carries items");
				if (!Float.isFinite(speed) || speed < 0.25F || speed > 8.0F) {
					throw new IllegalArgumentException("Belt speed must be 0.25-8 blocks per second");
				}
				if (extract) throw new IllegalArgumentException("Belts do not extract; feed them with a pipe or hopper");
			}
		}
		if (kind != DynamicConduitKind.BELT) speed = 0;
		else rate = 0;
	}

	/** An energy cable moving up to {@code chargePerTick}. */
	public static DynamicConduit cable(int chargePerTick) {
		return new DynamicConduit(DynamicTransportMedium.ENERGY, DynamicConduitKind.CABLE, chargePerTick, false, 0);
	}

	/** A fluid pipe moving up to {@code mbPerTick}; {@code extract} also drains adjacent port-less tanks. */
	public static DynamicConduit fluidPipe(int mbPerTick, boolean extract) {
		return new DynamicConduit(DynamicTransportMedium.FLUID, DynamicConduitKind.PIPE, mbPerTick, extract, 0);
	}

	/** An item pipe moving up to {@code itemsPerSecond}; {@code extract} also pulls from adjacent port-less inventories. */
	public static DynamicConduit itemPipe(int itemsPerSecond, boolean extract) {
		return new DynamicConduit(DynamicTransportMedium.ITEM, DynamicConduitKind.PIPE, itemsPerSecond, extract, 0);
	}

	/** A conveyor belt moving items (and anything standing on it) toward its front at {@code blocksPerSecond}. */
	public static DynamicConduit belt(float blocksPerSecond) {
		return new DynamicConduit(DynamicTransportMedium.ITEM, DynamicConduitKind.BELT, 0, false, blocksPerSecond);
	}

	public boolean networked() {
		return kind != DynamicConduitKind.BELT;
	}
}
