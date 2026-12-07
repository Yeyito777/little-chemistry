package com.yeyito.littlechemistry.redstone;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * Wireless redstone: placed generated blocks bound to a named channel (a frequency). Channels are server-wide, across
 * dimensions and any distance. A channel's power is the strongest power any of its senders transmits. Bindings persist
 * with the world and drop by themselves when the block is broken or its invention is deleted. Binding is idempotent and
 * cheap, so calling it from {@code blockTick} or on placement are both fine; bind a block to one channel at a time.
 *
 * <pre>{@code
 * Wireless.sender(level, pos, "gate_7");    // transmits the redstone this block receives (dust, levers, buttons)
 * Wireless.receiver(level, pos, "gate_7");  // emits the channel's power out of every side, like a redstone block
 * Wireless.transmit(level, pos, "alarm", 15); // transmits a power behavior decides (a sensor's reading)
 * }</pre>
 */
public final class Wireless {
	public static final int MAX_CHANNEL = 32;

	private Wireless() {
	}

	/** This block transmits the redstone power it receives from its neighbours on {@code channel}. */
	public static void sender(ServerLevel level, BlockPos position, String channel) {
		RedstoneNetwork.require(level).bind(level, position, channel(channel), RedstoneNetwork.Role.SENDER, 0);
	}

	/** This block transmits {@code power} (0-15) on {@code channel} until called again or unbound. */
	public static void transmit(ServerLevel level, BlockPos position, String channel, int power) {
		if (power < 0 || power > 15) throw new IllegalArgumentException("Redstone power must be between 0 and 15");
		RedstoneNetwork.require(level).bind(level, position, channel(channel), RedstoneNetwork.Role.TRANSMITTER, power);
	}

	/**
	 * This block emits the channel's power out of every side (weak power, like a redstone block) and keeps following
	 * it. The engine owns this block's redstone output while bound; read {@link #power} instead for custom outputs.
	 */
	public static void receiver(ServerLevel level, BlockPos position, String channel) {
		RedstoneNetwork.require(level).bind(level, position, channel(channel), RedstoneNetwork.Role.RECEIVER, 0);
	}

	/** Removes this block from its channel (a receiver goes dark). */
	public static void unbind(ServerLevel level, BlockPos position) {
		RedstoneNetwork.require(level).unbind(level, position);
	}

	/** The channel's current power (0-15): the strongest of its senders, 0 when nothing transmits. */
	public static int power(ServerLevel level, String channel) {
		return RedstoneNetwork.require(level).power(channel(channel));
	}

	/** The channel this block is bound to, or null. */
	public static @Nullable String channelOf(ServerLevel level, BlockPos position) {
		RedstoneNetwork.Binding binding = RedstoneNetwork.require(level).binding(level, position);
		return binding == null ? null : binding.channel;
	}

	/** Whether this block sends ("sender", "transmitter"), receives ("receiver"), or is unbound (null). */
	public static @Nullable String roleOf(ServerLevel level, BlockPos position) {
		RedstoneNetwork.Binding binding = RedstoneNetwork.require(level).binding(level, position);
		return binding == null ? null : binding.role.name().toLowerCase(java.util.Locale.ROOT);
	}

	/** Every channel in use with its current power. */
	public static Map<String, Integer> channels(ServerLevel level) {
		return RedstoneNetwork.require(level).channels();
	}

	static String channel(String channel) {
		if (channel == null || channel.isBlank() || channel.length() > MAX_CHANNEL) {
			throw new IllegalArgumentException("Wireless channels are 1-" + MAX_CHANNEL + " characters");
		}
		for (int index = 0; index < channel.length(); index++) {
			if (Character.isISOControl(channel.charAt(index))) {
				throw new IllegalArgumentException("Wireless channel names cannot contain control characters");
			}
		}
		return channel;
	}
}
