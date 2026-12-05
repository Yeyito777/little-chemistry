package com.yeyito.littlechemistry.trait;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Writes the world's trait vocabulary into each generation workspace ({@code existing/TRAITS.md}). */
public final class TraitWorkspace {
	public static final String FILE = "TRAITS.md";

	private TraitWorkspace() {
	}

	public static void write(Path existingDirectory) throws IOException {
		Files.createDirectories(existingDirectory);
		Files.writeString(existingDirectory.resolve(FILE), document(), StandardCharsets.UTF_8);
	}

	/** {@code TRAITS.md} for the current catalog; never throws (an unreadable catalog lists the built-ins only). */
	public static String document() {
		try {
			return render();
		} catch (RuntimeException | LinkageError error) {
			return "# Traits in this world\n\nSee `reference/contracts/traits.md` for the built-in traits.\n";
		}
	}

	static String render() {
		StringBuilder text = new StringBuilder("""
				# Traits in this world

				Shared properties any invention can have and any behavior can ask about (`DynamicTraits.has/value/text`).
				Reuse these names so your invention works with everything already made; coin a new trait only for a
				property none of these express (`reference/contracts/traits.md`).

				| trait | value | meaning | coined by | inventions with it |
				|---|---|---|---|---|
				""");
		for (DynamicTraitDefinition definition : DynamicTraitRegistry.all()) {
			String coinedBy = DynamicTraitRegistry.coinedBy(definition.name());
			List<String> holders = DynamicTraitRegistry.holders(definition.name());
			text.append("| `").append(definition.name()).append("` | ").append(definition.type().serializedName())
					.append(" | ").append(definition.description().replace("|", "/")).append(" | ")
					.append(coinedBy == null ? "built-in" : "`" + coinedBy + "`").append(" | ")
					.append(holders.isEmpty() ? "" : String.join(", ", holders.stream().limit(24).toList())
							+ (holders.size() > 24 ? ", ..." : ""))
					.append(" |\n");
		}
		Map<String, DynamicTraitSet> declared = DynamicTraitRegistry.declaredByDefinition();
		if (!declared.isEmpty()) {
			text.append("\n## Each invention's declared traits\n\n");
			declared.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
				if (!entry.getValue().values().isEmpty()) {
					text.append("- `").append(entry.getKey()).append("`: ").append(entry.getValue()).append('\n');
				}
			});
		}
		text.append("""

				## Vanilla defaults (examples)

				Lava, fire, magma, lit furnaces and campfires, torches, blaze rods, blazes: `heat_source` (lava 15, fire 12,
				campfire 8, torch 4). Ice, snow, powder snow, strays, snow golems: `cold`. Iron items and blocks, buckets,
				minecarts, anvils, rails, iron golems: `metal(iron)` + `magnetic` + `conductive`; gold and copper things are
				`metal` + `conductive`; netherite is `metal(netherite)`. Diamond, emerald, amethyst, quartz, lapis: `gem`.
				Every furnace fuel: `fuel(burn ticks)`; wood, wool, paper and other things lava ignites: `flammable`.
				Food and drinks: `edible`; plants, wood, meat, wool, and living mobs: `organic`. Swords, axes, shears,
				arrows, cactus: `sharp`. TNT, gunpowder, creepers, end crystals: `explosive`. Undead mobs, wither roses,
				soul sand: `cursed`; golden apples, totems, beacons: `holy`. Enchanted items (5 mana per level), ender
				pearls, books, nether stars: `magical`. Poisonous food, pufferfish, cave spiders: `toxic`. Light-emitting
				blocks: `luminous(level)`. Water: `liquid` + `conductive`.
				""");
		return text.toString();
	}
}
