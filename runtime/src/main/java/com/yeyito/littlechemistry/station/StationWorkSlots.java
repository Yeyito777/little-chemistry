package com.yeyito.littlechemistry.station;

import net.minecraft.world.inventory.DataSlot;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Menu data slots carrying a {@link StationWorkStatus}. The server side reads {@code source} once per sync pass; the
 * client side keeps the last values received. Add them in the same order on both sides (menu constructors do).
 */
public final class StationWorkSlots {
	private final Supplier<@Nullable StationWorkStatus> source;
	private final int[] received = new int[StationWorkStatus.SLOTS];
	private int[] sent = new int[StationWorkStatus.SLOTS];
	private long sentAt = -1;
	private @Nullable StationWorkStatus decoded;
	private boolean decodedValid;

	private StationWorkSlots(Supplier<@Nullable StationWorkStatus> source) {
		this.source = source;
	}

	/** Adds the slots through the menu's {@code addDataSlot}; {@code source} may be null on the client. */
	public static StationWorkSlots add(Consumer<DataSlot> addDataSlot, @Nullable Supplier<@Nullable StationWorkStatus> source) {
		StationWorkSlots slots = new StationWorkSlots(source == null ? () -> null : source);
		for (int index = 0; index < StationWorkStatus.SLOTS; index++) {
			int slot = index;
			addDataSlot.accept(new DataSlot() {
				@Override
				public int get() {
					return slots.serverValue(slot);
				}

				@Override
				public void set(int value) {
					slots.received[slot] = value;
					slots.decodedValid = false;
				}
			});
		}
		return slots;
	}

	private int serverValue(int slot) {
		// Encode once per broadcast pass (slot 0 is read first).
		if (slot == 0 || sentAt < 0) {
			sent = StationWorkStatus.encode(source.get());
			sentAt = 0;
		}
		return sent[slot];
	}

	/** The status as the client last received it. */
	public @Nullable StationWorkStatus received() {
		if (!decodedValid) {
			decoded = StationWorkStatus.decode(received);
			decodedValid = true;
		}
		return decoded;
	}
}
