package com.yeyito.littlechemistry.host;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What a mod that hosts the runtime supplies when it registers ({@link LcRuntime#register}). Only {@code namespace}
 * is required; everything else has a neutral default.
 *
 * @param namespace      owner of this host's definitions ({@code <namespace>:<name>} stacks and lookups), [a-z0-9_.-]
 * @param modId          the Fabric mod id of the host (its jar joins the generated-code class path), default namespace
 * @param displayName    player-facing name ("Backrooms"), used in prompts ("for Backrooms") and messages
 * @param chatPrefix     prefix of player messages about this host's content, default {@code [displayName]}
 * @param dataFolder     host-only folder under the world ({@link RuntimeHost#dataRoot}); engine files never go here
 * @param capabilities   what the AI may make for this host (result kinds and optional contracts)
 * @param generation     prompts and host contracts for this host's generation jobs
 * @param exocortexApp   the Exocortex app name its jobs run under (own sessions, folder and job records)
 * @param model          Exocortex model of its generation jobs
 * @param effort         reasoning effort of its generation jobs
 * @param commandRoots   command literals the runtime's admin commands attach to (none by default)
 * @param generateCommand whether each command root gets {@code generate <kind> <name> [brief]}
 */
public record HostSpec(String namespace, String modId, String displayName, String chatPrefix, String dataFolder,
		Set<Capability> capabilities, GenerationProfile generation, String exocortexApp, String model, String effort,
		List<String> commandRoots, boolean generateCommand) {
	public static final String DEFAULT_MODEL = "claude-opus-5-5";
	public static final String DEFAULT_EFFORT = "high";

	public HostSpec {
		if (namespace == null || !namespace.matches("[a-z0-9_.-]{1,64}")) {
			throw new IllegalArgumentException("Host namespace must match [a-z0-9_.-]{1,64}: " + namespace);
		}
		modId = blank(modId) ? namespace : modId;
		displayName = blank(displayName) ? namespace : displayName.strip();
		chatPrefix = blank(chatPrefix) ? "[" + displayName + "]" : chatPrefix.strip();
		dataFolder = blank(dataFolder) ? namespace.replace('_', '-') : dataFolder;
		if (!dataFolder.matches("[A-Za-z0-9_.-]{1,64}") || dataFolder.startsWith(".")) {
			throw new IllegalArgumentException("Host data folder must be one plain folder name: " + dataFolder);
		}
		capabilities = capabilities == null || capabilities.isEmpty() ? Capability.all()
				: java.util.Collections.unmodifiableSet(EnumSet.copyOf(capabilities));
		generation = generation == null ? GenerationProfile.engineDefault() : generation;
		exocortexApp = blank(exocortexApp) ? namespace.replace('_', '-').replace('.', '-') : exocortexApp;
		if (!exocortexApp.matches("[a-z0-9][a-z0-9_-]{0,63}")) {
			throw new IllegalArgumentException("Exocortex app name must match [a-z0-9][a-z0-9_-]{0,63}: " + exocortexApp);
		}
		model = blank(model) ? DEFAULT_MODEL : model;
		effort = blank(effort) ? DEFAULT_EFFORT : effort;
		commandRoots = commandRoots == null ? List.of() : List.copyOf(new LinkedHashSet<>(commandRoots));
		for (String root : commandRoots) {
			if (!root.matches("[a-z0-9_-]{1,32}")) throw new IllegalArgumentException("Bad command root " + root);
		}
		Set<String> engineFiles = new java.util.HashSet<>(Set.of("rejection.md"));
		for (Capability capability : Capability.values()) engineFiles.addAll(capability.contracts());
		for (HostContract contract : generation.contracts()) {
			if (engineFiles.contains(contract.file())) {
				throw new IllegalArgumentException("Host contract " + contract.file() + " would replace an engine contract");
			}
		}
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}

	public static Builder builder(String namespace) {
		return new Builder(namespace);
	}

	public static final class Builder {
		private final String namespace;
		private String modId;
		private String displayName;
		private String chatPrefix;
		private String dataFolder;
		private Set<Capability> capabilities;
		private GenerationProfile generation;
		private String exocortexApp;
		private String model;
		private String effort;
		private final List<String> commandRoots = new ArrayList<>();
		private boolean generateCommand = true;

		private Builder(String namespace) {
			this.namespace = namespace == null ? null : namespace.toLowerCase(Locale.ROOT);
		}

		public Builder modId(String modId) {
			this.modId = modId;
			return this;
		}

		public Builder displayName(String displayName) {
			this.displayName = displayName;
			return this;
		}

		public Builder chatPrefix(String chatPrefix) {
			this.chatPrefix = chatPrefix;
			return this;
		}

		public Builder dataFolder(String dataFolder) {
			this.dataFolder = dataFolder;
			return this;
		}

		/** Exactly these capabilities (default: all). */
		public Builder capabilities(Set<Capability> capabilities) {
			this.capabilities = capabilities;
			return this;
		}

		public Builder capabilities(Capability first, Capability... rest) {
			this.capabilities = EnumSet.of(first, rest);
			return this;
		}

		public Builder generation(GenerationProfile generation) {
			this.generation = generation;
			return this;
		}

		public Builder exocortex(String app, String model, String effort) {
			this.exocortexApp = app;
			this.model = model;
			this.effort = effort;
			return this;
		}

		public Builder exocortexApp(String app) {
			this.exocortexApp = app;
			return this;
		}

		public Builder commandRoot(String root) {
			commandRoots.add(root);
			return this;
		}

		public Builder generateCommand(boolean generateCommand) {
			this.generateCommand = generateCommand;
			return this;
		}

		public HostSpec build() {
			return new HostSpec(namespace, modId, displayName, chatPrefix, dataFolder, capabilities, generation,
					exocortexApp, model, effort, commandRoots, generateCommand);
		}
	}
}
