package com.yeyito.littlechemistry.enchantment;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** {@code verify} checks of a generated enchantment against the running game's registries. */
public final class DynamicEnchantmentVerification {
	private DynamicEnchantmentVerification() {
	}

	public static boolean usesCallbacks(String behaviorSource) {
		for (DynamicBehaviorCapability capability : DynamicBehaviorCapability.values()) {
			if (capability.name().startsWith("ENCHANTMENT_") && DynamicBehaviorSource.supports(behaviorSource, capability)) {
				return true;
			}
		}
		return false;
	}

	public static void validate(GeneratedContentSpec generated, int outputCount) {
		DynamicEnchantmentSpec spec = generated.enchantment();
		List<String> problems = new ArrayList<>();
		if (outputCount != 1) problems.add("A tome's outputCount must be 1");
		if (DynamicContentManager.active() != null && DynamicEnchantmentSlots.free(DynamicContentCatalog.definitions()) <= 0) {
			problems.add("This world already holds " + DynamicEnchantmentSpec.SLOTS
					+ " generated enchantments; no enchantment carrier is free");
		}
		String name = spec.name().toLowerCase(Locale.ROOT);
		for (var definition : DynamicContentCatalog.definitions()) {
			if (definition.enchantment() != null && definition.enchantment().name().toLowerCase(Locale.ROOT).equals(name)) {
				problems.add("This world already has an enchantment named " + spec.name() + " (tome "
						+ definition.name() + "); choose a distinct name");
			}
		}
		RegistryAccess access = DynamicEnchantments.serverRegistries();
		if (access != null) {
			access.lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(vanilla -> {
				if (DynamicEnchantments.slotOf(vanilla) < 0
						&& vanilla.value().description().getString().toLowerCase(Locale.ROOT).equals(name)) {
					problems.add("A vanilla enchantment is already named " + spec.name() + " ("
							+ vanilla.key().identifier() + "); choose a distinct name");
				}
			});
			DynamicEnchantments.build(access, spec, DynamicEnchantments.catalogSlots(), problems::add);
		}
		if (!problems.isEmpty()) throw new IllegalArgumentException("Enchantment: " + String.join("; ", problems));
	}
}
