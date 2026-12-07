package com.yeyito.littlechemistry.progression;

/** When a quest appears in a player's log (its {@code requires} quests must be complete in every case). */
public enum DynamicQuestStart {
	/** As soon as its required quests are complete (immediately when it requires none): chain steps. */
	AUTO,
	/** When the player first holds this content's item in the inventory. */
	OBTAIN,
	/** Only when behavior code calls {@code Progression.startQuest}: a quest giver. */
	CODE
}
