package com.yeyito.littlechemistry.content;

import net.minecraft.world.effect.MobEffectCategory;

/** Whether an invented status effect helps, harms, or does neither; drives HUD order, tooltip colour, and milk-free cures. */
public enum DynamicEffectCategory {
	BENEFICIAL("beneficial", MobEffectCategory.BENEFICIAL),
	HARMFUL("harmful", MobEffectCategory.HARMFUL),
	NEUTRAL("neutral", MobEffectCategory.NEUTRAL);

	private final String serializedName;
	private final MobEffectCategory vanilla;

	DynamicEffectCategory(String serializedName, MobEffectCategory vanilla) {
		this.serializedName = serializedName;
		this.vanilla = vanilla;
	}

	public String serializedName() {
		return serializedName;
	}

	public MobEffectCategory vanilla() {
		return vanilla;
	}

	public static DynamicEffectCategory parse(String value) {
		for (DynamicEffectCategory category : values()) {
			if (category.serializedName.equals(value)) return category;
		}
		throw new IllegalArgumentException("Unknown effect category '" + value + "': use beneficial, harmful, or neutral");
	}
}
