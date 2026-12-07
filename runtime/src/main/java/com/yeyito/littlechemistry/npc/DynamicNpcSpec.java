package com.yeyito.littlechemistry.npc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Makes a generated entity a character players talk to. Players right-click it (or press the Talk key) to open a chat
 * screen; a language model plays the persona, and its replies can only use the safe actions below, each checked on
 * the server. Attach with {@code GeneratedContentBuilder.npc(...)}; see {@code reference/contracts/npc.md}.
 *
 * @param name           the character's name, shown in chat and above its head (1..32 chars)
 * @param role           who or what it is, in a few words ("grumpy dwarf blacksmith")
 * @param greeting       its first line when a player opens the chat (said without a model call)
 * @param returningGreeting optional first line for a player it has met and kept notes on (no model call either);
 *                       empty means {@code greeting}
 * @param personality    temperament, quirks, likes and dislikes
 * @param speakingStyle  how it talks: dialect, sentence length, catchphrases
 * @param knowledge      what it knows: its history, the place, rumours, secrets it shares only when earned
 * @param goals          what it wants from players or the world
 * @param worldKnowledge whether it also reads a compact summary of the world's invented things
 * @param follow         whether it may follow a player and stay put on request
 * @param trades         trades it may propose (at most {@link #MAX_TRADES})
 * @param gifts          items it may hand out for free, capped per player and day (at most {@link #MAX_GIFTS})
 */
public record DynamicNpcSpec(String name, String role, String greeting, String returningGreeting, String personality,
		String speakingStyle, String knowledge, String goals, boolean worldKnowledge, boolean follow,
		List<DynamicNpcTrade> trades, List<DynamicNpcGift> gifts) {
	public static final int MAX_TRADES = 8;
	public static final int MAX_GIFTS = 8;
	public static final int MAX_NAME = 32;
	public static final int MAX_ROLE = 60;
	public static final int MAX_GREETING = 200;
	public static final int MAX_PERSONALITY = 600;
	public static final int MAX_STYLE = 300;
	public static final int MAX_KNOWLEDGE = 1500;
	public static final int MAX_GOALS = 400;

	public DynamicNpcSpec {
		name = text(name, "name", MAX_NAME, true);
		role = text(role, "role", MAX_ROLE, true);
		greeting = text(greeting, "greeting", MAX_GREETING, true);
		returningGreeting = text(returningGreeting, "returningGreeting", MAX_GREETING, false);
		personality = text(personality, "personality", MAX_PERSONALITY, false);
		speakingStyle = text(speakingStyle, "speakingStyle", MAX_STYLE, false);
		knowledge = text(knowledge, "knowledge", MAX_KNOWLEDGE, false);
		goals = text(goals, "goals", MAX_GOALS, false);
		trades = trades == null ? List.of() : List.copyOf(trades);
		gifts = gifts == null ? List.of() : List.copyOf(gifts);
		if (trades.size() > MAX_TRADES) throw new IllegalArgumentException("At most " + MAX_TRADES + " NPC trades");
		if (gifts.size() > MAX_GIFTS) throw new IllegalArgumentException("At most " + MAX_GIFTS + " NPC gifts");
		Set<String> ids = new HashSet<>();
		for (DynamicNpcTrade trade : trades) {
			if (!ids.add(trade.id())) throw new IllegalArgumentException("Duplicate NPC trade id '" + trade.id() + "'");
		}
		Set<String> giftItems = new HashSet<>();
		for (DynamicNpcGift gift : gifts) {
			if (!giftItems.add(gift.item())) throw new IllegalArgumentException("Duplicate NPC gift " + gift.item());
		}
	}

	private static String text(String value, String field, int limit, boolean required) {
		String cleaned = value == null ? "" : value.replaceAll("\u00A7.?", "").replaceAll("[\\p{Cntrl}&&[^\n]]", " ").strip();
		if (required && cleaned.isEmpty()) throw new IllegalArgumentException("NPC " + field + " is required");
		if (cleaned.length() > limit) {
			throw new IllegalArgumentException("NPC " + field + " is " + cleaned.length() + " chars; at most " + limit);
		}
		return cleaned;
	}

	/** A character with a name, a role, and the line it greets players with. */
	public static DynamicNpcSpec of(String name, String role, String greeting) {
		return new DynamicNpcSpec(name, role, greeting, "", "", "", "", "", false, false, List.of(), List.of());
	}

	/** The line it opens with for a player it already knows (it has notes on them): "Back again, smith?". */
	public DynamicNpcSpec withReturningGreeting(String value) {
		return new DynamicNpcSpec(name, role, greeting, value, personality, speakingStyle, knowledge, goals,
				worldKnowledge, follow, trades, gifts);
	}

	/** The greeting for a player: the returning line when it has notes on them and one is written. */
	public String greetingFor(boolean known) {
		return known && !returningGreeting.isEmpty() ? returningGreeting : greeting;
	}

	public DynamicNpcSpec withPersonality(String value) {
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, value, speakingStyle, knowledge, goals,
				worldKnowledge, follow, trades, gifts);
	}

	public DynamicNpcSpec withSpeakingStyle(String value) {
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, value, knowledge, goals,
				worldKnowledge, follow, trades, gifts);
	}

	public DynamicNpcSpec withKnowledge(String value) {
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, speakingStyle, value, goals,
				worldKnowledge, follow, trades, gifts);
	}

	public DynamicNpcSpec withGoals(String value) {
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, speakingStyle, knowledge, value,
				worldKnowledge, follow, trades, gifts);
	}

	/** Lets it read a compact summary of the world's invented things (names, kinds, one-line descriptions). */
	public DynamicNpcSpec withWorldKnowledge(boolean value) {
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, speakingStyle, knowledge, goals,
				value, follow, trades, gifts);
	}

	/** Lets it follow the player it talks to, and stay when asked. */
	public DynamicNpcSpec withFollow(boolean value) {
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, speakingStyle, knowledge, goals,
				worldKnowledge, value, trades, gifts);
	}

	public DynamicNpcSpec withTrade(DynamicNpcTrade trade) {
		List<DynamicNpcTrade> next = new ArrayList<>(trades);
		next.add(trade);
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, speakingStyle, knowledge, goals,
				worldKnowledge, follow, next, gifts);
	}

	public DynamicNpcSpec withGift(DynamicNpcGift gift) {
		List<DynamicNpcGift> next = new ArrayList<>(gifts);
		next.add(gift);
		return new DynamicNpcSpec(name, role, greeting, returningGreeting, personality, speakingStyle, knowledge, goals,
				worldKnowledge, follow, trades, next);
	}

	public DynamicNpcTrade trade(String id) {
		for (DynamicNpcTrade trade : trades) if (trade.id().equals(id)) return trade;
		return null;
	}

	public DynamicNpcGift gift(String item) {
		if (item == null) return null;
		String normalized = item.contains(":") ? item : "minecraft:" + item;
		for (DynamicNpcGift gift : gifts) if (gift.item().equals(normalized)) return gift;
		return null;
	}

	/** Every item id its trades and gifts name, for verification. */
	public List<String> itemIds() {
		List<String> ids = new ArrayList<>();
		for (DynamicNpcTrade trade : trades) {
			trade.wants().forEach(stack -> ids.add(stack.item()));
			trade.gives().forEach(stack -> ids.add(stack.item()));
		}
		gifts.forEach(gift -> ids.add(gift.item()));
		return ids;
	}
}
