package com.yeyito.littlechemistry.ai.generation;

/**
 * {@code reference/contracts/traits.md}: shared traits (how inventions from different generations work together) and
 * redstone parts (wireless channels, sensors, logic, observers, pulses, timers).
 */
final class TraitsContract {
	static final String PATH = "reference/contracts/traits.md";
	private static volatile String digest;

	private static final String TEXT = """
			# Shared traits and redstone parts (optional, any result)

			## Traits

			Traits are the world's shared vocabulary of properties (`heat_source`, `magnetic`, `fuel`, `metal`, `toxic`,
			`magical`...). Later inventions never know yours by name; they react to its traits. Give every result the
			traits its concept really has, with values where the trait takes one, and write behavior that reacts to
			traits instead of to specific items, so it works with everything already invented and everything invented later.
			`existing/TRAITS.md` lists every trait in this world (built-in and coined), what its value means, and who has it.

			```java
			builder.component(DynamicTraits.COMPONENT, DynamicTraitSet.of("magnetic", "conductive")
			        .with("metal", "pyrite").with("heat_source", 3)            // text and number values
			        .coin("resonant", DynamicTraitType.NUMBER, "Rings when struck; value = pitch in Hz")
			        .with("resonant", 440));
			```

			`DynamicTraitSet` (immutable): `of(names...)`, `with(name)`, `with(name, number)`, `with(name, text)`,
			`without(name)`, `coin(name, type, description)` or `coin(DynamicTraitDefinition.of(...).distinctFrom(...))`,
			and readers `has(name)`, `value(name)`, `raw(name)`.

			- Reuse an existing trait whenever it fits; coin (at most 4 per result) only a property no trait expresses, with
			  a description that tells future inventions what it means and what its value is. `verify` rejects unknown
			  traits, wrong value types, and coins that look like an existing trait (`magnetized` vs `magnetic`, `hot` vs
			  `heat_source`); if it really means something else, `DynamicTraitDefinition.of(...).distinctFrom("magnetic")`.
			- Values: flags take none; numbers read 0 when absent and 1 when present without a value; text values are short
			  words. `fuel` needs its burn ticks.
			- Implied for you: `fuel` (fuelBurnTicks), `edible` (food), `sharp` (sword/axe/spear), `luminous` (block light),
			  `liquid`/`heat_source`/`cold` (fluid buckets by temperature), `magical` (enchantment tomes). Vanilla things have
			  defaults (lava `heat_source 15`, iron `metal(iron)` + `magnetic`, coal `fuel 1600`, wool `flammable`...).
			- Blocks, fluids, entities, and effects of a result have its traits (an invented effect has its content's traits).

			Asking, from any callback or live feature (all static on `DynamicTraits`):
			`has(stack|entity|effect holder, "trait")`, `value(...)`, `text(...)`, `of(...)` (the whole `DynamicTraitSet`),
			`has(level, pos, "trait")` and `of(level, pos)` (placed block plus any fluid in it), `of(fluidState)`,
			`ofContent("name")`, `describe("trait")`, `registry()`. A dropped item answers with its stack's traits.
			Giving at runtime: `set(stack, trait[, value])` (that one stack, even vanilla; saved and synced),
			`set(entity, ...)`, `set(level, pos, ...)` (generated blocks), and `remove(...)`. Traits given at runtime must
			exist in the vocabulary: coin them in this result's set.

			The engine honors common traits: any stack with `fuel` burns in furnaces for that many ticks; `heatAt(level,
			pos, radius)` / `coldAt(...)` give the strongest heat or cold felt there (level minus one per block, from
			blocks, fluids, mobs, dropped items); `pullMagnetic(level, center, radius, strength)` pulls every magnetic
			dropped item and entity toward a point (call each tick); `pull(...)` does the same for any trait;
			`entitiesWith` / `blocksWith` find things with a trait nearby.

			## Redstone parts

			For blocks with redstone behavior (also see `DynamicBlockState.setRedstone`, `BlockTickBehavior`). All are
			server-side statics in `com.yeyito.littlechemistry.redstone`; stateful ones save their memory in the block.

			- `Wireless`: channels (frequencies) shared server-wide, any distance and dimension. `sender(level, pos,
			  "channel")` transmits the redstone the block receives; `transmit(level, pos, "channel", power)` transmits a
			  power behavior chooses; `receiver(level, pos, "channel")` makes the block emit the channel's power on every
			  side (the engine then owns its redstone output); `power(level, "channel")`, `channelOf`, `roleOf`, `unbind`,
			  `channels`. Binding is idempotent: bind in `blockTick` (cheap) or on placement; a broken block unbinds
			  itself. Let players choose the channel (right-click cycles a number, or a held item's name) and show it.
			- `Sensors`: `entities(level, pos, radius, filter)`, `entityList`, `items` (dropped stack counts),
			  `fluids`, `traitCount`, `traitBlocks`, `traitEntities`, `traitItems`, `light`, `blockLight`, `skyLight`,
			  `weather` (0 clear, 1 rain, 2 thunder), `rainingAt`, `snowingAt`, `day`, `redstoneIn(level, pos[, from])`,
			  and `signal(amount, full)` (count to 0-15). Filters: `any`, `player`, `hostile`, `passive`, `living`, `item`,
			  ids (`minecraft:zombie`, `minecraft:diamond`, `minecraft:water`), inventions (`little_chemistry:<name>`),
			  `trait:<name>`. Scan with `RedstoneParts.every(level, pos, 10)` instead of every tick.
			- `RedstoneParts`: `and`, `or`, `xor`, `not`, `compare`, `subtract` on powers; `rising`/`falling` edges,
			  `toggle` (T flip-flop), `latch` (SR); `changed(level, pos, key, watchedPos)` (observer of any position) and
			  `changed(level, pos, key, value)`; `pulse(level, pos, power, ticks)` (on now, off by itself); `every`,
			  `clock(level, period, onTicks)`; `startTimer`, `timerRemaining`, `timerFinished`, `cancelTimer`. Keys are
			  `[a-z0-9_]`, one per independent part.

			```java
			public void blockTick(ServerLevel level, BlockPos pos, BlockState state, DynamicContentDefinition d) {
			    if (!RedstoneParts.every(level, pos, 5)) return;
			    int metal = Sensors.traitItems(level, pos, 4, "magnetic");                 // magnetic items nearby
			    Wireless.transmit(level, pos, DynamicBlockState.at(level, pos).getString("channel", "1"),
			            Sensors.signal(metal, 16));
			}
			```
			""";

	private TraitsContract() {
	}

	static GenerationContracts.Contract document() {
		String api = digest;
		if (api == null) {
			api = ApiDigest.digest("Trait and redstone-part API signatures", java.util.List.of(
					"com.yeyito.littlechemistry.trait.DynamicTraits", "com.yeyito.littlechemistry.trait.DynamicTraitSet",
					"com.yeyito.littlechemistry.trait.DynamicTraitDefinition",
					"com.yeyito.littlechemistry.trait.DynamicTraitType", "com.yeyito.littlechemistry.redstone.Wireless",
					"com.yeyito.littlechemistry.redstone.Sensors", "com.yeyito.littlechemistry.redstone.RedstoneParts"));
			digest = api;
		}
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + api + "\n");
	}
}
