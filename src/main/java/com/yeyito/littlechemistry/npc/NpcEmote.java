package com.yeyito.littlechemistry.npc;

import java.util.Locale;

/**
 * Gestures an NPC reply may make. Each plays particles and a swing, and sets the rig state {@code emote} to
 * {@link #code()} for about two seconds, so a rig that declares {@code rig.state("emote")} can animate it.
 */
public enum NpcEmote {
	NONE, WAVE, NOD, SHAKE_HEAD, LAUGH, ANGRY, BOW, THINK, CHEER, SAD, SURPRISED;

	public int code() {
		return ordinal();
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static NpcEmote parse(String value) {
		if (value == null) return NONE;
		String key = value.strip().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
		for (NpcEmote emote : values()) if (emote.name().equals(key)) return emote;
		return NONE;
	}

	public static String ids() {
		StringBuilder ids = new StringBuilder();
		for (NpcEmote emote : values()) {
			if (emote == NONE) continue;
			if (!ids.isEmpty()) ids.append(", ");
			ids.append(emote.id());
		}
		return ids.toString();
	}
}
