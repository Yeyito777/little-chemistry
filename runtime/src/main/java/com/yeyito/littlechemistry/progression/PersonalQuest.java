package com.yeyito.littlechemistry.progression;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * A quest given to one player at runtime rather than defined by an invention (a villager's errand, for example). It
 * lives in that player's {@link PlayerProgress} next to its progress, shows in their quest log, and is counted by the
 * same engine. Its last objective is usually {@link PersonalQuests#RETURN}: only {@link PersonalQuests#turnIn} meets
 * it, so the quest completes where it was given.
 *
 * @param quest      the quest (vanilla ids or {@code content:<name>} references; never {@code self})
 * @param giver      who gave it, as shown to the player ("Alma the Toolsmith")
 * @param giverId    the giver's identity for code (an entity UUID), may be empty
 * @param givenDay   in-game day it was given
 * @param expiresDay in-game day after which an unfinished quest is dropped (0: never)
 * @param doneDay    in-game day it was completed (-1 while open)
 */
public record PersonalQuest(DynamicQuest quest, String giver, String giverId, long givenDay, long expiresDay, long doneDay) {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	public PersonalQuest {
		if (quest == null) throw new IllegalArgumentException("Personal quest is missing its quest");
		giver = giver == null ? "" : giver.strip();
		giverId = giverId == null ? "" : giverId.strip();
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	public static PersonalQuest fromJson(String json) {
		return GSON.fromJson(json, PersonalQuest.class);
	}

	PersonalQuest done(long day) {
		return new PersonalQuest(quest, giver, giverId, givenDay, expiresDay, day);
	}
}
