package com.yeyito.littlechemistry.npc;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player and server-wide message limits for NPC chat: a cooldown between one player's messages, a sliding hourly
 * cap per player and for the whole server, and a cap on replies running at once. Times are milliseconds from the
 * caller's clock, so tests drive it directly. Not thread-safe: the server thread owns it.
 */
public final class NpcLimits {
	private static final long HOUR = 3_600_000L;
	private final Map<UUID, Deque<Long>> perPlayer = new HashMap<>();
	private final Deque<Long> global = new ArrayDeque<>();
	private int running;

	/** Why a message may not be sent now, or null when it may (and is then counted). */
	public String tryAcquire(UUID player, long now, NpcConfig config) {
		Deque<Long> mine = perPlayer.computeIfAbsent(player, ignored -> new ArrayDeque<>());
		prune(mine, now);
		prune(global, now);
		if (!mine.isEmpty() && now - mine.peekLast() < config.playerCooldownSeconds() * 1000) {
			return "Slow down a little.";
		}
		if (mine.size() >= config.playerMessagesPerHour()) {
			return "You have talked a lot this hour; try again in " + minutesUntil(mine.peekFirst(), now) + " min.";
		}
		if (global.size() >= config.globalMessagesPerHour()) {
			return "Everyone has talked a lot this hour; try again in " + minutesUntil(global.peekFirst(), now) + " min.";
		}
		if (running >= config.maxConcurrentReplies()) return "Too many conversations at once; try again in a moment.";
		mine.addLast(now);
		global.addLast(now);
		running++;
		return null;
	}

	/** A reply finished (or failed). */
	public void release() {
		if (running > 0) running--;
	}

	public int running() {
		return running;
	}

	public int sentLastHour(long now) {
		prune(global, now);
		return global.size();
	}

	private static void prune(Deque<Long> times, long now) {
		while (!times.isEmpty() && now - times.peekFirst() >= HOUR) times.removeFirst();
	}

	private static long minutesUntil(long oldest, long now) {
		return Math.max(1, (oldest + HOUR - now + 59_999) / 60_000);
	}
}
