package com.yeyito.littlechemistry.host;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

/** What the runtime announces to host code (UI, gameplay, bookkeeping). Listeners run on the server thread. */
public final class RuntimeEvents {
	private RuntimeEvents() {
	}

	/** A generation job of {@code host} added {@code definition} to the catalog for these requesting players. */
	public static final Event<ContentCommitted> CONTENT_COMMITTED = EventFactory.createArrayBacked(ContentCommitted.class,
			listeners -> (server, host, definition, requesters) -> {
				for (ContentCommitted listener : listeners) listener.committed(server, host, definition, requesters);
			});

	/** Definitions were deleted from the catalog (any host's). Recipes or other host data naming them should go. */
	public static final Event<ContentDeleted> CONTENT_DELETED = EventFactory.createArrayBacked(ContentDeleted.class,
			listeners -> (server, names) -> {
				for (ContentDeleted listener : listeners) listener.deleted(server, names);
			});

	/** A generated workstation's contents or state changed (server thread, possibly many times per tick). */
	public static final Event<WorkstationChanged> WORKSTATION_CHANGED = EventFactory.createArrayBacked(
			WorkstationChanged.class, listeners -> workstation -> {
				for (WorkstationChanged listener : listeners) listener.changed(workstation);
			});

	/** A generated workstation's block entity was removed. */
	public static final Event<WorkstationChanged> WORKSTATION_REMOVED = EventFactory.createArrayBacked(
			WorkstationChanged.class, listeners -> workstation -> {
				for (WorkstationChanged listener : listeners) listener.changed(workstation);
			});

	@FunctionalInterface
	public interface ContentCommitted {
		void committed(MinecraftServer server, String host, DynamicContentDefinition definition, Set<UUID> requesters);
	}

	@FunctionalInterface
	public interface ContentDeleted {
		void deleted(MinecraftServer server, Set<String> names) throws IOException;
	}

	@FunctionalInterface
	public interface WorkstationChanged {
		void changed(DynamicBlockEntity workstation);
	}
}
