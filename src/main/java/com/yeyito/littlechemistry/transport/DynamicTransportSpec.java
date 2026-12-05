package com.yeyito.littlechemistry.transport;

import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Shared energy, fluid, and item transport for a generated block. A block may be a conduit segment (cable, pipe,
 * belt), hold a charge buffer and/or a fluid tank, and declare ports through which networks reach those buffers or the
 * block's storage/workstation inventory. Behavior reads and writes the buffers with {@code TransportTickBehavior}.
 */
public record DynamicTransportSpec(
		@Nullable DynamicConduit conduit,
		@Nullable DynamicEnergyBuffer energy,
		@Nullable DynamicFluidTank tank,
		List<DynamicTransportPort> ports
) {
	public static final int MAX_PORTS = 12;

	public DynamicTransportSpec {
		ports = ports == null ? List.of() : List.copyOf(ports);
		if (ports.size() > MAX_PORTS) throw new IllegalArgumentException("A block may declare at most " + MAX_PORTS + " ports");
		if (conduit == null && energy == null && tank == null && ports.isEmpty()) {
			throw new IllegalArgumentException("A transport spec needs a conduit, a buffer, or ports");
		}
		if (conduit != null && (energy != null || tank != null || !ports.isEmpty())) {
			throw new IllegalArgumentException("A conduit segment carries its medium; put buffers and ports on the "
					+ "machines it connects");
		}
		for (DynamicTransportPort port : ports) {
			if (port.medium() == DynamicTransportMedium.ENERGY && energy == null) {
				throw new IllegalArgumentException("An energy port needs an energy buffer (DynamicEnergyBuffer)");
			}
			if (port.medium() == DynamicTransportMedium.FLUID && tank == null) {
				throw new IllegalArgumentException("A fluid port needs a tank (DynamicFluidTank)");
			}
		}
	}

	public static DynamicTransportSpec conduit(DynamicConduit conduit) {
		return new DynamicTransportSpec(conduit, null, null, List.of());
	}

	public static DynamicTransportSpec machine(@Nullable DynamicEnergyBuffer energy, @Nullable DynamicFluidTank tank,
			DynamicTransportPort... ports) {
		return new DynamicTransportSpec(null, energy, tank, List.of(ports));
	}

	public boolean hasItemPorts() {
		for (DynamicTransportPort port : ports) if (port.medium() == DynamicTransportMedium.ITEM) return true;
		return false;
	}

	/** The port of this medium on a world face, or null. When several cover a face, the first wins. */
	public @Nullable DynamicTransportPort port(DynamicTransportMedium medium, Direction world, Direction facing) {
		for (DynamicTransportPort port : ports) {
			if (port.medium() == medium && port.covers(world, facing)) return port;
		}
		return null;
	}

	public boolean isConduit(DynamicTransportMedium medium) {
		return conduit != null && conduit.medium() == medium;
	}

	public boolean isNetworkedConduit(DynamicTransportMedium medium) {
		return conduit != null && conduit.medium() == medium && conduit.networked();
	}
}
