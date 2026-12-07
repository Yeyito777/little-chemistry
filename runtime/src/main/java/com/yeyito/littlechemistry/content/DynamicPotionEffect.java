package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;

/**
 * One effect a generated potion gives. {@code effect} is an invented effect's id ({@code quicksilver_poisoning} or
 * {@code little_chemistry:quicksilver_poisoning}, from this content or any existing one) or a vanilla/modded effect by
 * full id ({@code minecraft:speed}). Splash potions keep the duration, lingering clouds and tipped arrows scale it like
 * vanilla (1/4 and 1/8). Instant effects ignore the duration.
 */
public record DynamicPotionEffect(String effect, int durationTicks, int amplifier) {
	public static final int MAX_DURATION_TICKS = 20 * 60 * 60 * 8;

	public DynamicPotionEffect {
		effect = normalize(effect);
		if (durationTicks < 1 || durationTicks > MAX_DURATION_TICKS) {
			throw new IllegalArgumentException("Potion effect duration must be 1-" + MAX_DURATION_TICKS + " ticks");
		}
		if (amplifier < 0 || amplifier > 255) throw new IllegalArgumentException("Potion effect amplifier must be 0-255");
	}

	/** {@code id} -> {@code little_chemistry:id}; namespaced ids stay as given. */
	static String normalize(String value) {
		if (value == null || value.isBlank()) throw new IllegalArgumentException("Potion effect needs an effect id");
		value = value.strip();
		if (!value.contains(":")) value = "little_chemistry:" + value;
		if (Identifier.tryParse(value) == null) throw new IllegalArgumentException("Invalid effect id: " + value);
		return value;
	}

	public Identifier effectId() {
		return Identifier.parse(effect);
	}
}
