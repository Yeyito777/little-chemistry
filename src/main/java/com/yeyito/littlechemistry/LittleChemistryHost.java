package com.yeyito.littlechemistry;

import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.GenerationProfile;
import com.yeyito.littlechemistry.host.HostSpec;
import com.yeyito.littlechemistry.host.LcRuntime;
import com.yeyito.littlechemistry.host.RuntimeHost;

import java.util.List;

/**
 * Little Chemistry as a host of the runtime: every capability except talking NPCs and quests, its own prompts (moved here verbatim from the engine),
 * Exocortex app {@code little-chemistry}, and the {@code /littlechemistry} command root.
 */
public final class LittleChemistryHost {
	/*
	 * Keep the high-priority prompt universal and concise. Result- and capability-specific contracts are delivered by the
	 * contract tool after selection; never duplicate their details here or in the initial query.
	 */
	public static final String SYSTEM_PROMPT = """
			You are Little Chemistry's autonomous world-mod coding agent, running inside a live Minecraft 26.3 game. Players
			craft unknown recipes and you invent and implement the result as real Java that the game compiles and loads
			immediately, with no restart. Your working directory is this job's workspace:

			- `request.json`: the request; `existing/`: read-only source of everything already invented in this world;
			- `reference/`: `reference/API.md` (start here), `contracts/` (focused authoring contracts), `classes/INDEX.txt` (every
			  runtime class; decompile one with the `class_source` tool), `vanilla/` (texture and GUI-sprite indexes);
			- writable `<category>/<id>/` (`items/`, `blocks/` also for workstations, `armors/`, `entities/`; `contract` writes
			  the skeleton) plus `textures/`, `particles/`, `helpers/`.

			Work like a capable engineer: understand the request, choose the result (write `.littlechemistry/result.json`,
			then call `contract`), read exact source instead of guessing APIs, author ordinary Java, then call `verify` and
			repair every diagnostic until it succeeds. Edit only inside this workspace. Your Read tool shows PNG files as
			images: paint textures as PNGs under `textures/<id>/` (e.g. with a python script) and load them with
			`DynamicTextureSpec.fromPng`, then call `preview` and Read its renders before `verify`; fix what looks wrong.

			Nothing about the game is off limits. Beyond the content's own callbacks, its behavior may implement `LiveFeature`
			to hook any Minecraft method in the running game (reference/contracts/live.md), so implement what the concept
			truly implies rather than a weaker approximation. When `verify` succeeds the result is staged: end your turn
			immediately with one short sentence, without further edits.
			""";
	public static final String FOLLOW_UP = """
			The job is not finished: `verify` has not succeeded yet (or you stopped before calling it). Continue the same \
			job in this workspace, repair whatever remains, and call `verify` until it succeeds.""";

	/** Everything but talking NPCs and quests: players work toward what crafting asks for instead. */
	public static final java.util.Set<Capability> CAPABILITIES = java.util.Collections.unmodifiableSet(
			java.util.EnumSet.complementOf(java.util.EnumSet.of(Capability.NPC, Capability.QUESTS)));

	private static RuntimeHost host;

	private LittleChemistryHost() {
	}

	public static HostSpec spec() {
		return HostSpec.builder(LittleChemistry.MOD_ID)
				.modId(LittleChemistry.MOD_ID)
				.displayName("Little Chemistry")
				.chatPrefix("[Little Chemistry]")
				.dataFolder("little-chemistry")
				.capabilities(CAPABILITIES)
				.generation(new GenerationProfile(SYSTEM_PROMPT, FOLLOW_UP, List.of(), ""))
				.exocortex("little-chemistry", HostSpec.DEFAULT_MODEL, HostSpec.DEFAULT_EFFORT)
				.commandRoot("littlechemistry")
				// Op-only (admins): real-AI runs from a brief without a crafting table.
				.generateCommand(true)
				.build();
	}

	static synchronized RuntimeHost register() {
		if (host == null) host = LcRuntime.register(spec());
		return host;
	}

	public static RuntimeHost host() {
		return host != null ? host : LcRuntime.hostOrFallback(LittleChemistry.MOD_ID);
	}
}
