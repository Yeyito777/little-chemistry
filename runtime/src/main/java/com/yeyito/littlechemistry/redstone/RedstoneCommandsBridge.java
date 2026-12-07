package com.yeyito.littlechemistry.redstone;

/** Text for {@code /littlechemistry wireless}. */
public final class RedstoneCommandsBridge {
	private RedstoneCommandsBridge() {
	}

	public static String describe() {
		RedstoneNetwork network = RedstoneNetwork.current();
		if (network == null) return "Wireless redstone is not running";
		var lines = RedstoneNetwork.describe(network);
		StringBuilder text = new StringBuilder("Wireless channels " + network.channels() + ", " + lines.size() + " blocks:");
		for (String line : lines) text.append("\n ").append(line);
		return text.toString();
	}
}
