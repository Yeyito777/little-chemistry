package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/quests.md}: optional quests and quest chains, on top of progression.md. */
final class QuestsContract {
	static final String PATH = "reference/contracts/quests.md";

	private static final String TEXT = """
			# Optional quests contract

			A result may come with quests players follow in the Quest Log (key Y): a quest giver and its chain, a bounty, a
			delivery. Quests live in the result's progression (`reference/contracts/progression.md` explains references,
			objectives, and rewards); deleting the result removes them.

			```java
			builder.progression(DynamicProgressionSpec.create()
			        .quest(DynamicQuest.of("apprentice", "The Apprentice", "Bring the gemcutter four amethyst shards.")
			                .startsWhen(DynamicQuestStart.CODE).objective(DynamicObjective.obtain("minecraft:amethyst_shard", 4))
			                .consumesItems().withReward("minecraft:emerald", 3))
			        .quest(DynamicQuest.of("journeyman", "Journeyman", "Cut your first garnet.").requires("apprentice")
			                .objective(DynamicObjective.craft("content:cut_garnet", 1)).withXp(30).withAdvancement("first_cut")));
			```

			- `DynamicQuest.of(id, title, description)`, 1-6 objectives (`DynamicObjective`; `withLabel(text)` replaces
			  its quest-log line), up to 16 quests. `startsWhen(AUTO)` (default: as soon as its `requires(...)` are
			  complete; chain steps), `OBTAIN` (when the player first holds this item), `CODE` (a quest giver starts it).
			- On completion: `withReward(item, n)`, `withXp(n)`, `withAdvancement(own id)`, `consumesItems()` (takes the
			  obtain items: a delivery), and quests requiring it start. Progress is per player and saved with the world.

			Behavior code (server side), with `"<content>/<id>"` names or the definition:
			`Progression.startQuest(player, context.definition(), "apprentice")`, `completeQuest`, `isQuestActive`,
			`isQuestComplete`, `openQuestLog(player)`. A quest-giver item's `UseAirBehavior` typically starts the next
			quest the player has not done and opens the log.

			`verify` checks requirements and chains; `preview` adds `progression-quests.png`, the Quest Log page of every
			quest.
			""";

	private QuestsContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.quests() + "\n");
	}
}
