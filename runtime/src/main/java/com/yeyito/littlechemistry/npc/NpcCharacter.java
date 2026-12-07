package com.yeyito.littlechemistry.npc;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * A talking character that is not a generated NPC entity (a vanilla villager, for example): it supplies its persona
 * and may add facts, prompt lines, and actions of its own. {@link NpcConversations} runs the conversation exactly as
 * for generated NPCs (same screen, model, limits, memory). Providers are registered with {@link #register}; every
 * method runs on the server thread.
 */
public interface NpcCharacter {
	/** What a character's hooks may do to the conversation it is in. */
	interface Talk {
		ServerPlayer player();

		/** A grey game line in the player's chat screen. */
		void note(String text);

		/** A fact the model hears with the player's next message. */
		void outcome(String text);

		/** The current in-game day. */
		long today();

		/** A line the character says aloud now, after its last reply (the model does not see it; tell it with an outcome). */
		void say(String text);
	}

	/** Its memory key: what it remembers about players is stored under this name. */
	String key();

	Mob entity();

	/** Its persona now, or null once it can no longer talk. */
	DynamicNpcSpec spec();

	/** Extra lines for the "what you can do" list of its system prompt ("" for none). */
	default String promptActions(ServerPlayer player) {
		return "";
	}

	/** The conversation opened (after the greeting). */
	default void opened(Talk talk) {
	}

	/** The player sent a message; runs before the facts for the model are gathered. */
	default void beforeTurn(Talk talk) {
	}

	/** Adds game facts for the model's next turn. */
	default void facts(Talk talk, List<String> facts) {
	}

	/** Whether it handles this action kind itself (instead of the generated-NPC actions). */
	default boolean handles(String kind) {
		return false;
	}

	/** Does an action it {@link #handles}; returns the outcome the model hears next turn, or null. */
	default String act(Talk talk, NpcBrain.Action action) {
		return null;
	}

	/** Keeps it still and facing the player while the conversation lasts (every tick). */
	default void hold(ServerPlayer player) {
		entity().getNavigation().stop();
		entity().getLookControl().setLookAt(player);
	}

	/** Shows an emote or that it is speaking (particles are already sent). */
	default void express(ServerLevel level, NpcEmote emote) {
	}

	/** The conversation ended. */
	default void closed(ServerPlayer player) {
	}

	// ---- providers ----

	List<Function<Entity, NpcCharacter>> PROVIDERS = new ArrayList<>();

	/** Adds a provider: it returns a character for entities it makes talk, else null. */
	static void register(Function<Entity, NpcCharacter> provider) {
		PROVIDERS.add(provider);
	}

	/** The character an entity is, or null when no provider makes it talk. */
	static NpcCharacter of(Entity entity) {
		for (Function<Entity, NpcCharacter> provider : PROVIDERS) {
			NpcCharacter character = provider.apply(entity);
			if (character != null) return character;
		}
		return null;
	}
}
