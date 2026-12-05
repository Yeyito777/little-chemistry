package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/progression.md}: optional trades, professions, loot, advancements, and quests. */
final class ProgressionContract {
	static final String PATH = "reference/contracts/progression.md";

	private static final String TEXT = """
			# Optional progression contract (trades, professions, loot, advancements, quests)

			Any result may plug into Minecraft's progression and economy when its concept earns it: a trade good villagers
			would buy or sell, a craft station with its own villager (a gem-cutting table and its Gemcutter), treasure that
			should turn up in dungeon chests, fishing, archaeology, or mob drops, a milestone worth an advancement, or a
			quest giver and its chain. Everything is data applied live (no reload): committing makes it real for every
			player; deleting the result removes its offers, loot, advancement nodes, and quests.

			```java
			builder.progression(DynamicProgressionSpec.create()
			        .profession(DynamicProfession.of("Gemcutter").withColors(0x2E4A7A, 0xD8C27A))   // this block is the job site
			        .trade(DynamicTrade.buy("self", 1, "minecraft:amethyst_shard", 8, 1))            // villager buys 8 for 1 emerald
			        .trade(DynamicTrade.sell("self", 2, "content:cut_garnet", 1, 6).withMaxUses(8)) // sells 1 for 6 emeralds
			        .trade(DynamicTrade.of("minecraft:toolsmith", 3, "minecraft:diamond", 1, "self", 1).withSecondCost("minecraft:emerald", 10))
			        .loot(DynamicLoot.of("minecraft:chests/village/*", "self", 1, 2, 0.15F))
			        .loot(DynamicLoot.weighted("minecraft:gameplay/fishing", "self", 1, 1, 2))
			        .advancement(DynamicAdvancement.of("first_cut", "First Cut", "Craft a Gem Cutting Table")
			                .withParent("minecraft:story/mine_diamond").withFrame(DynamicAdvancementFrame.GOAL)
			                .when(DynamicObjective.craft("self", 1)).withXp(50))
			        .quest(DynamicQuest.of("apprentice", "The Apprentice", "Bring the gemcutter four amethyst shards.")
			                .startsWhen(DynamicQuestStart.CODE).objective(DynamicObjective.obtain("minecraft:amethyst_shard", 4))
			                .consumesItems().withReward("minecraft:emerald", 3))
			        .quest(DynamicQuest.of("journeyman", "Journeyman", "Cut your first garnet.").requires("apprentice")
			                .objective(DynamicObjective.craft("content:cut_garnet", 1)).withXp(30).withAdvancement("first_cut")));
			```

			References: items are `self` (this result's stack), `content:<name>` (another invention; `existing/` lists them),
			or a vanilla id; objectives also take `#tags`. Up to 16 trades, 12 loot entries, 12 advancements, 16 quests.

			- Trades (`DynamicTrade.of(profession, level, cost, n, result, n)`, `.sell(...)`, `.buy(...)`): profession is
			  a vanilla one (`minecraft:farmer`, `minecraft:librarian`, `minecraft:toolsmith`, ...), `minecraft:wandering_trader`
			  (`withChance(p)`: each trader rolls it once), `self` (this result's invented profession), or `content:<name>`.
			  Level 1-5 unlocks as the villager levels. Offers appear the next time a player opens the villager (existing
			  villagers included) and keep vanilla restocking, demand, and discounts. `withSecondCost`, `withMaxUses`
			  (default 12, buys 16), `withXp` (default 2/10/20/30/30), `withPriceMultiplier` (0.05, tools 0.2). Vanilla
			  prices: a novice buys 20 wheat or 10 coal for 1 emerald, sells 6 bread for 1; an iron pickaxe costs ~7, a
			  diamond axe ~17, a master's best ~30-64.
			- Profession (`DynamicProfession.of(name)`, blocks only unless `withWorkstation("content:<block>")`): unemployed
			  adult villagers within 16 blocks of a placed job site take the job, wear a robe in `withColors(robe, trim)`
			  (0xRRGGBB), show `name` on their trade screen, and offer the `self` trades (at least one level-1 trade). A
			  novice who never traded loses the job when the site is broken, like vanilla.
			- Loot (`DynamicLoot.of(table, item, min, max, chance)`): table ids like `minecraft:chests/simple_dungeon`,
			  `minecraft:chests/ancient_city`, `minecraft:entities/zombie`, `minecraft:archaeology/desert_pyramid`, or a
			  prefix ending in `*`. Chests and mob drops add min-max with that chance per roll (a dungeon has ~8 stacks;
			  0.05-0.25 is typical). Single-pick tables (fishing, archaeology, piglin bartering, cat/hero gifts) give one
			  thing, so the item replaces the roll: `DynamicLoot.weighted(...)` against the table's own weights (fishing
			  fish 85, junk 10, treasure 5). Conditions: `byPlayer()`, `withLootingBonus(n)`, `inBiomes(ids or #tags)`.
			- Advancements (`DynamicAdvancement.of(id, title, description)`): a real node in the Advancements screen
			  with toast and chat line. `withParent(vanilla id | own id | content:<name>/<id>)` (default
			  `minecraft:story/root`), or `asTab("minecraft:block/<texture>")` for a new tab (one tab per invention at most,
			  only for a real progression line). `withFrame(TASK|GOAL|CHALLENGE)`, `withIcon(item)` (default self),
			  `when(objective)` (else only code grants it), `withXp`, `withReward(item, n)`, `hidden()`.
			- Objectives (`DynamicObjective`): `obtain(item, n)` (holds n at once), `craft(item, n)`, `kill(entity, n)`,
			  `use(item, n)` (right-clicks), `place(block, n)`, `visitStructure("minecraft:village_plains")`,
			  `visitBiome(id or #tag)`, `visitDimension("minecraft:the_nether")`, `trade(item or "any", n)`,
			  `custom(id, n)` (only code advances it); `withLabel(text)` replaces the quest-log line.
			- Quests (`DynamicQuest.of(id, title, description)`, 1-6 objectives): players open the Quest Log with U.
			  `startsWhen(AUTO)` (default: as soon as its `requires(...)` are complete; chain steps), `OBTAIN` (when the
			  player first holds this item), `CODE` (a quest giver starts it). On completion: `withReward(item, n)`,
			  `withXp(n)`, `withAdvancement(own id)`, `consumesItems()` (takes the obtain items: a delivery), and quests
			  requiring it start. Progress is per player and saved with the world.

			Behavior code (any callback or live feature, server side), with `"<content>/<id>"` names or the definition:
			`Progression.startQuest(player, context.definition(), "apprentice")`, `completeQuest`, `isQuestActive`,
			`isQuestComplete`, `progress(player, "<custom id>", n)`, `award(player, context.definition(), "first_cut")`,
			`hasAdvancement`, `openQuestLog(player)`. A quest-giver item's `UseAirBehavior` typically starts the next
			quest the player has not done and opens the log.

			`verify` checks every reference (items, entities, professions, loot tables, advancement parents, structures,
			biomes, other inventions' professions, quests, and advancements), chains, and limits. `preview` adds
			`progression.png`: trade rows as the merchant screen shows them, the advancement toast and its place in the
			tab, the quest log page, and a loot summary. Read it before finishing.
			""";

	private ProgressionContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.progression() + "\n");
	}
}
