package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.worldgen.DynamicOreVein;
import com.yeyito.littlechemistry.worldgen.DynamicPlantPatch;
import org.jspecify.annotations.Nullable;

/**
 * Ore veins or scattered patches of any block in a realm, placed by the natural-generation engine (see the worldgen
 * contract for {@link DynamicOreVein} and {@link DynamicPlantPatch}); their biome filter is replaced by the realm.
 * An ore whose {@code replaces} is left at the default replaces the realm's stone and deep rock.
 *
 * @param block {@code minecraft:...} (with optional state), {@code self}, or {@code content:<name>} of a generated block
 * @param ore   vein rule, or null
 * @param patch patch rule, or null (exactly one of ore/patch)
 */
public record DynamicRealmFeature(String block, @Nullable DynamicOreVein ore, @Nullable DynamicPlantPatch patch) {
	public DynamicRealmFeature {
		block = RealmText.block(block, "realm feature block");
		if ((ore == null) == (patch == null)) ValidationProblems.report("A realm feature is exactly one ore or one patch");
	}

	public static DynamicRealmFeature ore(String block, DynamicOreVein vein) {
		return new DynamicRealmFeature(block, vein, null);
	}

	public static DynamicRealmFeature patch(String block, DynamicPlantPatch patch) {
		return new DynamicRealmFeature(block, null, patch);
	}
}
