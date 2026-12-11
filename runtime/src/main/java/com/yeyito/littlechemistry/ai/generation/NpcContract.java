package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/npc.md}: optional talking-NPC persona for a generated entity. */
final class NpcContract {
	static final String PATH = "reference/contracts/npc.md";

	private static final String TEXT = """
			# Optional talking-NPC contract

			A generated entity may be a character players talk to: right-click it (or press Talk, G) and a chat screen
			opens; a language model plays the persona you write here and answers live. Use it when the concept is a
			person or a thinking creature with something to say (a smith, a hermit, an oracle, a merchant, a ghost); an
			animal, a machine or a monster should stay silent. Everything is data:

			```java
			builder.npc(DynamicNpcSpec.of("Borin Ashbeard", "grumpy dwarf blacksmith", "Hmph. Mind the anvil. What d'ye want?")
			        .withPersonality("Gruff, proud of his craft, secretly kind to anyone who respects good steel.")
			        .withSpeakingStyle("Short sentences, Scots-tinged dwarf dialect, grumbles before helping.")
			        .withKnowledge("Forged in the Deepholt mines. Knows ores, tools, which caves hold iron.")
			        .withGoals("Wants coal and iron to keep his forge hot; dislikes elves and waste.")
			        .withWorldKnowledge(true)                                  // may hear of the world's inventions
			        .withTrade(DynamicNpcTrade.of("sword", "minecraft:iron_ingot", 3, "minecraft:iron_sword", 1).withLimit(2))
			        .withTrade(DynamicNpcTrade.of("ore", "minecraft:coal", 8, "little_chemistry:<an existing generated item>", 1))
			        .withGift(DynamicNpcGift.of("minecraft:bread", 1, 2)));    // up to 1 at once, 2 per player per day
			```

			Persona (`DynamicNpcSpec`): `name` (<= 32 chars), `role` (<= 60), `greeting` (<= 200, said without a model
			call), optional `withReturningGreeting(...)` (<= 200, said instead to a player it has met before), `personality` (<= 600), `speakingStyle` (<= 300), `knowledge` (<= 1500: history, the place, rumours,
			secrets it shares only when earned), `goals` (<= 400). The chat model reads them as its character sheet.
			Personality and speaking style are required, and knowledge or goals. `withWorldKnowledge(true)` also gives it a compact list of the world's invented things
			(names, kinds, one-line descriptions); `withFollow(true)` lets it follow the player it talks to and stay when
			asked.

			What the NPC can do is only what you declare; the server checks every request:
			- trades (up to 8): `DynamicNpcTrade.of(id, wantItem, wantCount, giveItem, giveCount)`, then `alsoWants`,
			  `alsoGives` (3 stacks per side) and `withLimit(timesPerPlayerPerDay)`. The NPC proposes one (or shows them
			  all, a shop); the player presses Trade and the server exchanges the items if they have them.
			- gifts (up to 8): `DynamicNpcGift.of(item, maxPerGift 1..16, perPlayerPerDay)`; it gives one when it decides to.
			[[quests.md: - quests: declare them in this result's progression (`reference/contracts/quests.md`) with start
			  `CODE`; the NPC hands one out in conversation (it lands in the player's quest log, the game tracks the
			  objectives and pays the rewards) and hears each quest's state for that player (not given, in progress,
			  complete) so it can react when they return.]]
			- follow/stay (with `withFollow(true)`), emotes, and ending the conversation are always safe.
			It cannot run commands, change blocks, spawn things or give anything unlisted, so promise only what it has.
			Item ids are vanilla (`minecraft:iron_ingot`) or `little_chemistry:<name>` of existing generated content (or
			this result's own id, e.g. selling its own spawn egg).

			Animation: while speaking the rig state `talking` is 1, and `emote` holds a gesture code for about two
			seconds: 1 wave, 2 nod, 3 shake_head, 4 laugh, 5 angry, 6 bow, 7 think, 8 cheer, 9 sad, 10 surprised. Declare
			`rig.state("talking")` / `rig.state("emote")` to use them, e.g. a jaw `rotate("jaw", "state.talking *
			abs(sin(time*720))*12", null, null)` and an arm `rotate("arm_r", "state.emote == 1 ? -150 + sin(time*900)*20 :
			0", null, null)`. During a conversation the NPC stops wandering and faces the player; behavior code keeps
			working (an `EntityInteractBehavior` that returns anything but PASS takes the right-click first; sneak-right-click
			always goes to it). On a creature, an item in hand feeds, tames or saddles first, and a rideable creature is
			ridden on right-click; players talk to it with the Talk key.

			Players see a chat screen with the history, a typing indicator and the offered trades; nearby players hear
			its lines in chat and as a speech bubble. Each NPC remembers each player across conversations (its own notes).
			Server owners set the model, rate limits and conversation length (`config/little-chemistry/npcs.json`).

			`preview` writes `npc.png` (persona card with the entity, trades and gifts, and a mock chat screen) and
			`npc-prompt.txt` (the exact character sheet the chat model will get). `verify` checks the limits, that every
			item id exists, and that the persona has enough to talk about.
			""";

	private NpcContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.npc() + "\n");
	}
}
