package com.yeyito.littlechemistry.host;

import java.util.ArrayList;
import java.util.List;

/**
 * How a host's generation jobs talk to the model: the system prompt, the nudge sent after a turn that ended without a
 * successful {@code verify}, the host's own contracts, and a note added to every request it makes (its setting, its
 * rules in one paragraph). Engine contracts and the API reference come from the runtime and are filtered by the
 * host's {@link Capability capabilities}.
 */
public record GenerationProfile(String systemPrompt, String followUp, List<HostContract> contracts, String requestNote) {
	/** A neutral system prompt for hosts that do not write their own. */
	public static final String ENGINE_SYSTEM_PROMPT = """
			You are an autonomous world-mod coding agent running inside a live Minecraft 26.3 game. The game asks you for
			content and you implement it as real Java that the game compiles and loads immediately, with no restart. Your
			working directory is this job's workspace:

			- `request.json`: the request; `existing/`: read-only source of everything already made in this world;
			- `reference/`: `reference/API.md` (start here), `contracts/` (focused authoring contracts), `classes/INDEX.txt` (every
			  runtime class; decompile one with the `class_source` tool), `vanilla/` (texture and GUI-sprite indexes);
			- writable `<category>/<id>/` (`items/`, `blocks/` also for workstations, `armors/`, `entities/`; `contract` writes
			  the skeleton) plus `textures/`, `particles/`, `helpers/`.

			Work like a capable engineer: understand the request, choose the result (write `.littlechemistry/result.json`,
			then call `contract`), read exact source instead of guessing APIs, author ordinary Java, then call `verify` and
			repair every diagnostic until it succeeds. Edit only inside this workspace. Your Read tool shows PNG files as
			images: paint textures as PNGs under `textures/<id>/` (e.g. with a python script) and load them with
			`DynamicTextureSpec.fromPng`, then call `preview` and Read its renders before `verify`; fix what looks wrong.

			Implement what the request truly implies rather than a weaker approximation, using every capability the
			contracts in `reference/` offer. When `verify` succeeds the result is staged: end your turn immediately with one
			short sentence, without further edits.
			""";
	public static final String DEFAULT_FOLLOW_UP = """
			The job is not finished: `verify` has not succeeded yet (or you stopped before calling it). Continue the same \
			job in this workspace, repair whatever remains, and call `verify` until it succeeds.""";

	public GenerationProfile {
		if (systemPrompt == null || systemPrompt.isBlank()) throw new IllegalArgumentException("System prompt is empty");
		followUp = followUp == null || followUp.isBlank() ? DEFAULT_FOLLOW_UP : followUp;
		contracts = contracts == null ? List.of() : List.copyOf(contracts);
		requestNote = requestNote == null ? "" : requestNote.strip();
		java.util.Set<String> files = new java.util.HashSet<>();
		for (HostContract contract : contracts) {
			if (!files.add(contract.file())) throw new IllegalArgumentException("Duplicate host contract " + contract.file());
		}
	}

	/** The engine's neutral prompts and no host contracts. */
	public static GenerationProfile engineDefault() {
		return new GenerationProfile(ENGINE_SYSTEM_PROMPT, DEFAULT_FOLLOW_UP, List.of(), "");
	}

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private String systemPrompt = ENGINE_SYSTEM_PROMPT;
		private String followUp = DEFAULT_FOLLOW_UP;
		private final List<HostContract> contracts = new ArrayList<>();
		private String requestNote = "";

		private Builder() {
		}

		public Builder systemPrompt(String prompt) {
			this.systemPrompt = prompt;
			return this;
		}

		public Builder followUp(String followUp) {
			this.followUp = followUp;
			return this;
		}

		public Builder contract(String file, String summary, String content) {
			contracts.add(new HostContract(file, summary, content));
			return this;
		}

		/** One paragraph added to every request of this host (after the request itself). */
		public Builder requestNote(String note) {
			this.requestNote = note;
			return this;
		}

		public GenerationProfile build() {
			return new GenerationProfile(systemPrompt, followUp, contracts, requestNote);
		}
	}
}
