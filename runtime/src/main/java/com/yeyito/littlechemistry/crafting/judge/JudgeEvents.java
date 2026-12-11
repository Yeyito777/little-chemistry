package com.yeyito.littlechemistry.crafting.judge;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;

/** What the judge announces (server thread). */
public final class JudgeEvents {
	private JudgeEvents() {
	}

	/** A request was judged; {@code cached} when the answer came from the store (no model call). */
	public static final Event<Judged> JUDGED = EventFactory.createArrayBacked(Judged.class,
			listeners -> (server, request, judgement, cached, millis) -> {
				for (Judged listener : listeners) listener.judged(server, request, judgement, cached, millis);
			});

	/** The world's goals changed (opened, seeded, made, reopened). */
	public static final Event<GoalsChanged> GOALS_CHANGED = EventFactory.createArrayBacked(GoalsChanged.class,
			listeners -> server -> {
				for (GoalsChanged listener : listeners) listener.changed(server);
			});

	@FunctionalInterface
	public interface Judged {
		void judged(MinecraftServer server, JudgeRequest request, Judgement judgement, boolean cached, long millis);
	}

	@FunctionalInterface
	public interface GoalsChanged {
		void changed(MinecraftServer server);
	}
}
