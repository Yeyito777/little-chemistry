package com.yeyito.littlechemistry.content;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

public enum DynamicParticleType {
	CRIT("crit"),
	HAPPY_VILLAGER("happy_villager"),
	SMOKE("smoke"),
	FLAME("flame"),
	PORTAL("portal"),
	ENCHANT("enchant"),
	END_ROD("end_rod"),
	ELECTRIC_SPARK("electric_spark"),
	GLOW("glow");

	private final String serializedName;

	DynamicParticleType(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public ParticleOptions particle() {
		return switch (this) {
			case CRIT -> ParticleTypes.CRIT;
			case HAPPY_VILLAGER -> ParticleTypes.HAPPY_VILLAGER;
			case SMOKE -> ParticleTypes.SMOKE;
			case FLAME -> ParticleTypes.FLAME;
			case PORTAL -> ParticleTypes.PORTAL;
			case ENCHANT -> ParticleTypes.ENCHANT;
			case END_ROD -> ParticleTypes.END_ROD;
			case ELECTRIC_SPARK -> ParticleTypes.ELECTRIC_SPARK;
			case GLOW -> ParticleTypes.GLOW;
		};
	}

	/**
	 * Any vanilla particle that takes no options, by name ({@code lava}, {@code minecraft:splash}). The nine profiles
	 * above were once the only accepted names, and models kept reaching for lava, splash, cloud, and the like.
	 */
	public static ParticleOptions vanilla(String value) {
		for (DynamicParticleType type : values()) {
			if (type.serializedName.equals(value)) return type.particle();
		}
		Identifier id = value == null ? null : Identifier.tryParse(value.contains(":") ? value : "minecraft:" + value);
		if (id != null && BuiltInRegistries.PARTICLE_TYPE.getValue(id) instanceof SimpleParticleType simple) return simple;
		throw new IllegalArgumentException("Unknown particle '" + value + "': use a vanilla particle that takes no "
				+ "options (net.minecraft.core.particles.ParticleTypes, e.g. flame, lava, splash, cloud) or custom:<id>");
	}

	/** Validates a vanilla particle name; the nine profiles need no registry, so data records stay loadable offline. */
	public static void requireVanilla(String value) {
		for (DynamicParticleType type : values()) {
			if (type.serializedName.equals(value)) return;
		}
		vanilla(value);
	}

	public static DynamicParticleType parse(String value) {
		for (DynamicParticleType type : values()) {
			if (type.serializedName.equals(value)) {
				return type;
			}
		}
		throw new IllegalArgumentException("Unknown particle profile: " + value);
	}
}
