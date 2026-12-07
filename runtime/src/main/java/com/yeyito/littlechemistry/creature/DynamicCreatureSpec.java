package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Optional creature mechanics of a generated mob, set through {@code DynamicEntityProperties.with...}: its movement
 * style, damage immunities, and boss, pet, breeding, and mount behavior. Null parts are off.
 *
 * @param immuneTo damage type ids ({@code minecraft:arrow}) or damage type tags ({@code #minecraft:is_projectile},
 *                 {@code #minecraft:is_fire}, {@code #minecraft:is_explosion}, {@code #minecraft:is_fall}) it ignores
 */
public record DynamicCreatureSpec(@Nullable DynamicMovementStyle style, List<String> immuneTo,
		@Nullable DynamicBossSpec boss, @Nullable DynamicTamingSpec taming, @Nullable DynamicBreedingSpec breeding,
		@Nullable DynamicMountSpec mount) {
	public static final DynamicCreatureSpec NONE = new DynamicCreatureSpec(null, List.of(), null, null, null, null);

	public DynamicCreatureSpec {
		immuneTo = List.copyOf(immuneTo == null ? List.of() : immuneTo);
		if (immuneTo.size() > 16) ValidationProblems.report("At most 16 damage immunities");
		for (String key : immuneTo) {
			String id = key == null ? "" : key.startsWith("#") ? key.substring(1) : key;
			if (Identifier.tryParse(id) == null || id.isEmpty()) {
				ValidationProblems.report("Invalid damage immunity '" + key + "' (use minecraft:arrow or #minecraft:is_fire)");
			}
		}
	}

	public boolean isEmpty() {
		return style == null && immuneTo.isEmpty() && boss == null && taming == null && breeding == null && mount == null;
	}

	public DynamicCreatureSpec withStyle(DynamicMovementStyle value) {
		return new DynamicCreatureSpec(value, immuneTo, boss, taming, breeding, mount);
	}

	public DynamicCreatureSpec withImmunities(List<String> value) {
		return new DynamicCreatureSpec(style, value, boss, taming, breeding, mount);
	}

	public DynamicCreatureSpec withBoss(DynamicBossSpec value) {
		return new DynamicCreatureSpec(style, immuneTo, value, taming, breeding, mount);
	}

	public DynamicCreatureSpec withTaming(DynamicTamingSpec value) {
		return new DynamicCreatureSpec(style, immuneTo, boss, value, breeding, mount);
	}

	public DynamicCreatureSpec withBreeding(DynamicBreedingSpec value) {
		return new DynamicCreatureSpec(style, immuneTo, boss, taming, value, mount);
	}

	public DynamicCreatureSpec withMount(DynamicMountSpec value) {
		return new DynamicCreatureSpec(style, immuneTo, boss, taming, breeding, value);
	}
}
