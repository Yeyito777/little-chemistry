package com.yeyito.littlechemistry.progression;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One player's quest log and counted advancement progress, saved with the player (so per world) and copied on death.
 * Quest keys are {@code <content>/<quest id>}; advancement counters are keyed by the advancement id.
 */
public final class PlayerProgress {
	public static final class Quest {
		static final Codec<Quest> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.BOOL.optionalFieldOf("complete", false).forGetter(quest -> quest.complete),
				Codec.INT.listOf().optionalFieldOf("counts", List.of()).forGetter(Quest::countList))
				.apply(instance, Quest::new));

		boolean complete;
		int[] counts;

		Quest(boolean complete, List<Integer> counts) {
			this.complete = complete;
			this.counts = counts.stream().mapToInt(Integer::intValue).toArray();
		}

		Quest(int objectives) {
			this.counts = new int[objectives];
		}

		private List<Integer> countList() {
			List<Integer> list = new ArrayList<>();
			for (int count : counts) list.add(count);
			return list;
		}

		/** The count of objective {@code index}, tolerating a quest whose objectives changed size. */
		int count(int index) {
			return index < counts.length ? counts[index] : 0;
		}

		void set(int index, int value) {
			if (index >= counts.length) counts = java.util.Arrays.copyOf(counts, index + 1);
			counts[index] = value;
		}

		public boolean complete() {
			return complete;
		}

		public int[] counts() {
			return counts.clone();
		}
	}

	public static final Codec<PlayerProgress> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Quest.CODEC).optionalFieldOf("quests", Map.of()).forGetter(progress -> progress.quests),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("counters", Map.of()).forGetter(progress -> progress.counters),
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("personal", Map.of()).forGetter(progress -> progress.personal))
			.apply(instance, PlayerProgress::new));

	final Map<String, Quest> quests;
	final Map<String, Integer> counters;
	/** Quests given to this player alone (not from the catalog), as {@link PersonalQuest} JSON by quest key. */
	final Map<String, String> personal;
	transient boolean dirty = true;
	/** Decoded {@link #personal}, rebuilt when it changes; see {@link PersonalQuests}. */
	transient Map<String, PersonalQuest> personalCache;
	/** Engine listeners of the personal quests' objectives by kind, rebuilt with {@link #personalCache}. */
	transient java.util.EnumMap<DynamicObjectiveKind, List<ProgressionIndex.Listener>> personalListeners;
	/** Personal quests the player was told are ready to turn in (not saved: told again after a restart). */
	final transient java.util.Set<String> readyNotified = new java.util.HashSet<>();

	public PlayerProgress() {
		this(Map.of(), Map.of(), Map.of());
	}

	private PlayerProgress(Map<String, Quest> quests, Map<String, Integer> counters, Map<String, String> personal) {
		this.quests = new LinkedHashMap<>(quests);
		this.counters = new LinkedHashMap<>(counters);
		this.personal = new LinkedHashMap<>(personal);
	}

	public Map<String, Quest> quests() {
		return quests;
	}
}
