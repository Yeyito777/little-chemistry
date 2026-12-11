package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every invention's progression data in this process's catalog, resolved and indexed for the hot paths (a villager
 * opening its trades, a loot roll, an inventory change). Rebuilt when the catalog snapshot is replaced, so adding or
 * deleting content changes everything at once.
 */
public final class ProgressionIndex {
	public static final String INVENTED_PREFIX = "lc:";

	public record TradeEntry(String key, String owner, DynamicTrade trade, String professionKey) {
	}

	public record LootEntry(String owner, DynamicLoot loot) {
	}

	public record AdvancementEntry(Identifier id, String owner, DynamicAdvancement advancement, @Nullable Identifier parent) {
	}

	public record QuestEntry(String key, String owner, DynamicQuest quest, List<String> requires) {
	}

	/** One counted objective: an advancement trigger ({@code quest == null}) or quest objective {@code index}. */
	public record Listener(String owner, DynamicObjective objective, @Nullable AdvancementEntry advancement,
			@Nullable QuestEntry quest, int index) {
	}

	private static final ProgressionIndex EMPTY = new ProgressionIndex(List.of());
	private static volatile ProgressionIndex current = EMPTY;
	private static volatile Runnable changeListener = () -> { };

	final List<DynamicContentDefinition> source;
	private final Map<String, List<TradeEntry>> tradesByProfession = new HashMap<>();
	private final Map<String, DynamicProfession> professions = new LinkedHashMap<>();
	private final Map<String, List<String>> professionsByWorkstation = new HashMap<>();
	private final Map<String, List<LootEntry>> exactLoot = new HashMap<>();
	private final List<LootEntry> prefixLoot = new ArrayList<>();
	private final Map<Identifier, AdvancementEntry> advancements = new LinkedHashMap<>();
	private final Map<String, QuestEntry> quests = new LinkedHashMap<>();
	private final EnumMap<DynamicObjectiveKind, List<Listener>> listeners = new EnumMap<>(DynamicObjectiveKind.class);
	private final List<String> obtainStarts = new ArrayList<>();
	private final boolean empty;

	ProgressionIndex(List<DynamicContentDefinition> definitions) {
		this.source = definitions;
		boolean any = false;
		for (DynamicContentDefinition definition : definitions) {
			DynamicProgressionSpec spec = definition.progression();
			if (spec == null) continue;
			any = true;
			String owner = definition.name();
			for (int index = 0; index < spec.trades().size(); index++) {
				DynamicTrade trade = spec.trades().get(index);
				String profession = professionKey(trade.profession(), owner);
				tradesByProfession.computeIfAbsent(profession, ignored -> new ArrayList<>())
						.add(new TradeEntry(tradeKey(owner, index, trade), owner, trade, profession));
			}
			if (spec.profession() != null) {
				professions.put(owner, spec.profession());
				String workstation = ProgressionRefs.contentName(spec.profession().workstation(), owner);
				professionsByWorkstation.computeIfAbsent(workstation, ignored -> new ArrayList<>()).add(owner);
			}
			for (DynamicLoot loot : spec.loot()) {
				LootEntry entry = new LootEntry(owner, loot);
				if (loot.table().endsWith("*")) prefixLoot.add(entry);
				else exactLoot.computeIfAbsent(loot.table(), ignored -> new ArrayList<>()).add(entry);
			}
			for (DynamicAdvancement advancement : spec.advancements()) {
				AdvancementEntry entry = new AdvancementEntry(advancementId(owner, advancement.id()), owner, advancement,
						advancement.tab() ? null : parentId(advancement.parent(), owner));
				advancements.put(entry.id(), entry);
				if (advancement.trigger() != null) listen(new Listener(owner, advancement.trigger(), entry, null, -1));
			}
			// Quests of a host without QUESTS (e.g. made before it turned them off) are ignored, not an error.
			boolean questsOffered = !spec.quests().isEmpty()
					&& com.yeyito.littlechemistry.host.LcRuntime.offers(com.yeyito.littlechemistry.host.Capability.QUESTS,
							definition.host());
			for (DynamicQuest quest : questsOffered ? spec.quests() : List.<DynamicQuest>of()) {
				List<String> requires = new ArrayList<>();
				for (String required : quest.requires()) requires.add(questKey(required, owner));
				QuestEntry entry = new QuestEntry(owner + "/" + quest.id(), owner, quest, List.copyOf(requires));
				quests.put(entry.key(), entry);
				if (quest.start() == DynamicQuestStart.OBTAIN) obtainStarts.add(entry.key());
				for (int index = 0; index < quest.objectives().size(); index++) {
					listen(new Listener(owner, quest.objectives().get(index), null, entry, index));
				}
			}
		}
		empty = !any;
	}

	private void listen(Listener listener) {
		listeners.computeIfAbsent(listener.objective().kind(), ignored -> new ArrayList<>()).add(listener);
	}

	public static ProgressionIndex current() {
		return current;
	}

	/** Called by the catalog whenever its snapshot changes (both on servers and clients). */
	public static void rebind(List<DynamicContentDefinition> definitions) {
		if (current.source == definitions) return;
		current = definitions.isEmpty() ? EMPTY : new ProgressionIndex(definitions);
		changeListener.run();
	}

	static void onChange(Runnable listener) {
		changeListener = listener;
	}

	public static String tradeKey(String owner, int index, DynamicTrade trade) {
		return owner + "/" + index + "/" + Integer.toHexString(trade.hashCode());
	}

	/** {@code minecraft:farmer}, {@code minecraft:wandering_trader}, or {@code lc:<owner>} for invented professions. */
	public static String professionKey(String reference, String owner) {
		String content = ProgressionRefs.contentName(reference, owner);
		return content != null ? INVENTED_PREFIX + content : reference;
	}

	public static Identifier advancementId(String owner, String id) {
		return Identifier.fromNamespaceAndPath(Engine.NAMESPACE, "invented/" + owner + "/" + id);
	}

	static @Nullable Identifier parentId(String parent, String owner) {
		if (ProgressionText.ID.matcher(parent).matches()) return advancementId(owner, parent);
		if (parent.startsWith("content:")) {
			String rest = parent.substring("content:".length());
			int slash = rest.indexOf('/');
			return advancementId(rest.substring(0, slash), rest.substring(slash + 1));
		}
		return Identifier.tryParse(parent);
	}

	public static String questKey(String reference, String owner) {
		if (reference.startsWith("content:")) return reference.substring("content:".length());
		return owner + "/" + reference;
	}

	public boolean isEmpty() {
		return empty;
	}

	public List<TradeEntry> trades(String professionKey) {
		return tradesByProfession.getOrDefault(professionKey, List.of());
	}

	public Map<String, DynamicProfession> professions() {
		return professions;
	}

	public List<String> professionsAt(String workstationContent) {
		return professionsByWorkstation.getOrDefault(workstationContent, List.of());
	}

	public boolean hasLoot() {
		return !exactLoot.isEmpty() || !prefixLoot.isEmpty();
	}

	/** Loot entries for a table id (exact matches, then prefixes). */
	public List<LootEntry> loot(String tableId) {
		List<LootEntry> exact = exactLoot.get(tableId);
		if (prefixLoot.isEmpty()) return exact == null ? List.of() : exact;
		List<LootEntry> result = exact == null ? new ArrayList<>() : new ArrayList<>(exact);
		for (LootEntry entry : prefixLoot) if (entry.loot().matches(tableId)) result.add(entry);
		return result;
	}

	public Map<Identifier, AdvancementEntry> advancements() {
		return advancements;
	}

	public Map<String, QuestEntry> quests() {
		return quests;
	}

	public List<Listener> listeners(DynamicObjectiveKind kind) {
		return listeners.getOrDefault(kind, List.of());
	}

	public List<String> obtainStarts() {
		return obtainStarts;
	}
}
