package com.yeyito.littlechemistry.npc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What each talking NPC remembers about each player, per world ({@code little-chemistry/npc-memory.json}): its own
 * notes written when a conversation ends, and the day counters that cap gifts and trades. Keyed by the NPC's content
 * name, so every copy of a character shares one memory; a player's entry is only ever shown to that player's
 * conversations. Server thread only.
 */
public final class NpcMemoryStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** One NPC's memory of one player. */
	public static final class Entry {
		public String notes = "";
		public long day = -1;
		public Map<String, Integer> gifts = new HashMap<>();
		public Map<String, Integer> trades = new HashMap<>();
		public int conversations;
		public long lastTalk;

		/** Resets the day counters when the in-game day changed. */
		void onDay(long today) {
			if (day == today) return;
			day = today;
			gifts.clear();
			trades.clear();
		}
	}

	private final Path file;
	private final Map<String, Map<UUID, Entry>> entries = new HashMap<>();
	private boolean dirty;

	public NpcMemoryStore(Path file) {
		this.file = file;
		load();
	}

	public Entry entry(String npc, UUID player, long today) {
		Entry entry = entries.computeIfAbsent(npc, ignored -> new HashMap<>()).computeIfAbsent(player,
				ignored -> new Entry());
		entry.onDay(today);
		return entry;
	}

	/** The notes, or empty when this NPC has never met the player. */
	public String notes(String npc, UUID player) {
		Map<UUID, Entry> players = entries.get(npc);
		Entry entry = players == null ? null : players.get(player);
		return entry == null ? "" : entry.notes;
	}

	public void setNotes(String npc, UUID player, String notes, long today, long now) {
		Entry entry = entry(npc, player, today);
		entry.notes = notes == null ? "" : notes;
		entry.conversations++;
		entry.lastTalk = now;
		dirty = true;
	}

	public void markDirty() {
		dirty = true;
	}

	/** Forgets one player (null: everyone) for one NPC (null: every NPC); returns how many entries went. */
	public int forget(String npc, UUID player) {
		int removed = 0;
		for (var iterator = entries.entrySet().iterator(); iterator.hasNext(); ) {
			var byNpc = iterator.next();
			if (npc != null && !npc.equals(byNpc.getKey())) continue;
			if (player == null) {
				removed += byNpc.getValue().size();
				iterator.remove();
			} else if (byNpc.getValue().remove(player) != null) {
				removed++;
			}
		}
		if (removed > 0) dirty = true;
		return removed;
	}

	/** Drops every NPC no longer in {@code existing} (its invention was deleted); returns the dropped names. */
	public Set<String> retainOnly(Collection<String> existing) {
		Set<String> dropped = new HashSet<>();
		for (String name : Set.copyOf(entries.keySet())) {
			if (!existing.contains(name)) {
				entries.remove(name);
				dropped.add(name);
			}
		}
		if (!dropped.isEmpty()) dirty = true;
		return dropped;
	}

	public int size() {
		return entries.values().stream().mapToInt(Map::size).sum();
	}

	private void load() {
		if (file == null || !Files.isRegularFile(file)) return;
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!(parsed instanceof JsonObject root)) return;
			for (String npc : root.keySet()) {
				if (!(root.get(npc) instanceof JsonObject players)) continue;
				Map<UUID, Entry> byPlayer = new HashMap<>();
				for (String player : players.keySet()) {
					try {
						Entry entry = GSON.fromJson(players.get(player), Entry.class);
						if (entry != null) {
							if (entry.notes == null) entry.notes = "";
							if (entry.gifts == null) entry.gifts = new HashMap<>();
							if (entry.trades == null) entry.trades = new HashMap<>();
							byPlayer.put(UUID.fromString(player), entry);
						}
					} catch (RuntimeException skipped) {
						// One unreadable entry does not lose the rest.
					}
				}
				entries.put(npc, byPlayer);
			}
		} catch (IOException | RuntimeException unreadable) {
			// Starts empty; the next save replaces the unreadable file.
		}
	}

	/** Writes the file when anything changed. */
	public void save() {
		if (!dirty || file == null) return;
		JsonObject root = new JsonObject();
		entries.forEach((npc, players) -> {
			JsonObject byPlayer = new JsonObject();
			players.forEach((player, entry) -> byPlayer.add(player.toString(), GSON.toJsonTree(entry)));
			root.add(npc, byPlayer);
		});
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, GSON.toJson(root) + "\n", StandardCharsets.UTF_8);
			try {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException ignored) {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			}
			dirty = false;
		} catch (IOException failure) {
			org.slf4j.LoggerFactory.getLogger("little_chemistry/npc").warn("Could not save NPC memory: {}",
					failure.getMessage());
		}
	}
}
