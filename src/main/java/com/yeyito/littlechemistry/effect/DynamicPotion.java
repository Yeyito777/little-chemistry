package com.yeyito.littlechemistry.effect;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.alchemy.Potion;

import java.util.List;

/**
 * One registered potion carrier. Its effects, name, and colour come from the invented potion bound to its slot, so
 * drinkable, splash, and lingering bottles and tipped arrows of it work through vanilla code. Unbound, it has no
 * effects and is hidden from the creative tabs and commands.
 */
public final class DynamicPotion extends Potion {
	private final int slot;

	DynamicPotion(int slot) {
		super("little_chemistry_potion_" + slot);
		this.slot = slot;
	}

	public int slot() {
		return slot;
	}

	@Override
	public List<MobEffectInstance> getEffects() {
		DynamicEffects.PotionBinding binding = DynamicEffects.potionBinding(slot);
		return binding == null ? List.of() : binding.effects();
	}

	@Override
	public String name() {
		DynamicEffects.PotionBinding binding = DynamicEffects.potionBinding(slot);
		return binding == null ? "empty" : binding.spec().id();
	}

	@Override
	public boolean hasInstantEffects() {
		for (MobEffectInstance effect : getEffects()) {
			if (effect.getEffect().value().isInstantaneous()) return true;
		}
		return false;
	}

	@Override
	public boolean isEnabled(FeatureFlagSet enabledFeatures) {
		return DynamicEffects.potionBinding(slot) != null && super.isEnabled(enabledFeatures);
	}
}
