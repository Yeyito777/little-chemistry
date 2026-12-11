package com.yeyito.littlechemistry.host;

import com.yeyito.littlechemistry.ai.generation.ContentGenerationService;
import com.yeyito.littlechemistry.ai.generation.GenerationModel;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Starts AI generation for a host from its own triggers (a command, a hook, a tool). The job runs with the host's
 * prompts, contracts, capabilities and Exocortex app, is journaled (a restart carries it on), and commits under the
 * host's namespace. {@link RuntimeEvents#CONTENT_COMMITTED} fires for every commit, including resumed jobs.
 *
 * <pre>{@code
 * RuntimeGeneration.create(host, DynamicContentType.BLOCK, "Humming Fluorescent Panel")
 *         .brief("a ceiling light that buzzes and sometimes flickers out")
 *         .requester(player.getUUID())
 *         .onCommitted(definition -> ...)
 *         .start(server);
 * }</pre>
 */
public final class RuntimeGeneration {
	private final RuntimeHost host;
	private final DynamicContentType type;
	private final String name;
	private DynamicArmorSlot armorSlot;
	private String brief = "";
	private com.google.gson.JsonObject craftRequest;
	private UUID requester;
	private Consumer<Component> feedback;
	private Consumer<DynamicContentDefinition> committed;
	private Consumer<String> failed;

	private RuntimeGeneration(RuntimeHost host, DynamicContentType type, String name) {
		this.host = host;
		this.type = type;
		this.name = name;
	}

	/** Content of {@code type} named {@code name} (its display name; the id derives from it) for {@code host}. */
	public static RuntimeGeneration create(RuntimeHost host, DynamicContentType type, String name) {
		return new RuntimeGeneration(host, type, name);
	}

	/** For armor: the slot. */
	public RuntimeGeneration armorSlot(DynamicArmorSlot slot) {
		this.armorSlot = slot;
		return this;
	}

	/** What it should be, in the host's words (up to 4000 characters). Shown to the model with the request. */
	public RuntimeGeneration brief(String brief) {
		this.brief = brief == null ? "" : brief;
		return this;
	}

	/**
	 * A crafting-judge decision the job carries and verify enforces
	 * ({@link com.yeyito.littlechemistry.ai.generation.CraftRequestSection}, e.g. {@code inventingModifier}). Optional.
	 */
	public RuntimeGeneration craftRequest(com.google.gson.JsonObject section) {
		this.craftRequest = section == null ? null : section.deepCopy();
		return this;
	}

	/** The player who asked: hears progress and the result in chat when online. Optional. */
	public RuntimeGeneration requester(UUID requester) {
		this.requester = requester;
		return this;
	}

	/** Hears the immediate answer: the refusal, or "... is creating ...". Optional. */
	public RuntimeGeneration feedback(Consumer<Component> feedback) {
		this.feedback = feedback;
		return this;
	}

	/** Runs on the server thread when this job's content is committed (not after a restart; use the event). */
	public RuntimeGeneration onCommitted(Consumer<DynamicContentDefinition> committed) {
		this.committed = committed;
		return this;
	}

	/** Runs on the server thread when this job fails or is refused, with a player-readable reason. */
	public RuntimeGeneration onFailed(Consumer<String> failed) {
		this.failed = failed;
		return this;
	}

	/** Starts the job; false when it was refused (the reason went to feedback and onFailed). */
	public boolean start(MinecraftServer server) {
		ContentGenerationService.Outcome outcome = committed == null && failed == null ? null
				: new ContentGenerationService.Outcome() {
					@Override public void committed(DynamicContentDefinition definition) {
						if (committed != null) committed.accept(definition);
					}

					@Override public void failed(String message) {
						if (failed != null) failed.accept(message);
					}
				};
		return ContentGenerationService.request(server, host.namespace(), type, armorSlot, name, brief, craftRequest,
				requester, GenerationModel.OPUS, feedback, outcome);
	}
}
