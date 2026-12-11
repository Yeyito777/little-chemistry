package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.HostContract;
import com.yeyito.littlechemistry.host.RuntimeHost;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies a host's {@link Capability capabilities} to its generation jobs: which result kinds and contracts its jobs
 * see, which selections the {@code contract} tool and {@code verify} accept, and which optional engine features
 * authored source may use. A host that allows everything (Little Chemistry) sees exactly the engine's reference.
 */
final class HostCapabilities {
	/** Every result capability of a kind, in the order the prompts list them. */
	private static final List<String> ITEM = List.of("ordinary", "storage", "projectile_weapon", "fluid", "enchantment");
	private static final List<String> BLOCK = List.of("ordinary", "storage");

	private HostCapabilities() {
	}

	/** The capabilities of result kind {@code kind} ({@code item}, {@code block}) the host allows, in prompt order. */
	static List<String> capabilities(RuntimeHost host, String kind) {
		List<String> all = kind.equals("item") ? ITEM : kind.equals("block") ? BLOCK : List.of();
		List<String> allowed = new ArrayList<>();
		for (String capability : all) if (host.allowsResult(kind + ":" + capability)) allowed.add(capability);
		return allowed;
	}

	/** Whether the host may make content of this fixed type at all. */
	static boolean allowsType(RuntimeHost host, DynamicContentType type) {
		return switch (type) {
			case ITEM -> !capabilities(host, "item").isEmpty();
			case BLOCK -> !capabilities(host, "block").isEmpty() || host.allowsResult("workstation:workstation");
			case ARMOR -> host.allows(Capability.ARMOR);
			case ENTITY -> host.allows(Capability.ENTITY);
		};
	}

	/** Refuses a result selection the host does not offer, naming what it does. */
	static void checkResult(GenerationRequest request, String kind, String capability) {
		RuntimeHost host = request.runtimeHost();
		String selection = capability == null ? kind : kind + ":" + capability;
		if (host.allowsResult(selection)) return;
		List<String> offered = new ArrayList<>();
		for (Capability allowed : host.spec().capabilities()) offered.addAll(allowed.results());
		throw new IllegalArgumentException(host.displayName() + " does not offer " + (capability == null ? kind
				: kind + "/" + capability) + " results; choose one of: " + String.join(", ", offered));
	}

	/** The optional engine features the source uses that the host does not offer, as one verify problem, or null. */
	static String sourceProblem(GenerationRequest request, String sources) {
		RuntimeHost host = request.runtimeHost();
		if (host.allowsEverything()) return null;
		List<String> used = new ArrayList<>();
		for (CapabilityMap.Capability capability : CapabilityMap.capabilities()) {
			if (!host.allowsContract(capability.contract()) && capability.used().matcher(sources).find()) {
				used.add(capability.contract().replace(".md", "") + " (" + capability.when() + ")");
			}
		}
		if (used.isEmpty()) return null;
		return host.displayName() + " does not offer " + String.join("; ", used)
				+ ". Remove " + (used.size() == 1 ? "it" : "them") + " from the source.";
	}

	/**
	 * What the built spec carries that the host does not offer (a talking-NPC persona, quests), as one verify
	 * problem, or null. Catches what the source markers in {@link #sourceProblem} could miss (a helper building it).
	 */
	static String specProblem(GenerationRequest request, com.yeyito.littlechemistry.content.GeneratedContentSpec spec) {
		RuntimeHost host = request.runtimeHost();
		List<String> used = new ArrayList<>();
		if (spec.npc() != null && !host.allows(Capability.NPC)) used.add("talking NPCs (npc)");
		if (spec.progression() != null && !spec.progression().quests().isEmpty() && !host.allows(Capability.QUESTS)) {
			used.add("quests (progression quests)");
		}
		if (used.isEmpty()) return null;
		return host.displayName() + " does not offer " + String.join(" or ", used) + ". Remove "
				+ (used.size() == 1 ? "it" : "them") + " from the result.";
	}

	/** Whether the job reference offers this engine contract ({@code reference/contracts/x.md}) to the host. */
	static boolean offers(RuntimeHost host, String contractPath) {
		String file = contractPath.substring(contractPath.lastIndexOf('/') + 1);
		return host.allowsContract(file);
	}

	/**
	 * The job's {@code reference/API.md} for this host: the engine's own when it allows everything and adds nothing;
	 * otherwise the engine's head, the engine's kinds paragraph when every result kind is offered (else a list of the
	 * offered ones), the index lines of the optional contracts it offers, and its own contracts.
	 */
	static String apiIndex(RuntimeHost host) {
		List<HostContract> own = host.generation().contracts();
		if (host.allowsEverything() && own.isEmpty()) return GenerationContracts.API_INDEX;
		StringBuilder index = new StringBuilder(GenerationContracts.API_HEAD);
		boolean everyKind = true;
		List<String> kinds = new ArrayList<>();
		for (Capability capability : Capability.values()) {
			if (!capability.resultKind()) continue;
			if (!host.allows(capability)) {
				everyKind = false;
				continue;
			}
			for (String contract : capability.contracts()) {
				if (!contract.equals("alternates.md") && !kinds.contains("`" + contract + "`")) kinds.add("`" + contract + "`");
			}
		}
		if (everyKind) {
			index.append(GenerationContracts.API_KINDS);
		} else {
			index.append("Kinds (`contract` returns yours): ").append(kinds.isEmpty() ? "none" : String.join(", ", kinds))
					.append(". Optional ones add a capability to ANY result, often several to one: read each whose use fits "
							+ "before coding.\n");
		}
		for (CapabilityMap.Capability capability : CapabilityMap.capabilities()) {
			if (CapabilityMap.unindexed(capability.contract()) || !host.allowsContract(capability.contract())) continue;
			index.append("- `").append(capability.contract()).append("`: ").append(capability.when()).append('\n');
		}
		if (!own.isEmpty()) {
			index.append("\n## ").append(host.displayName()).append(" contracts (`reference/contracts/`)\n");
			for (HostContract contract : own) {
				index.append("- `").append(contract.file()).append("`: ").append(contract.summary()).append('\n');
			}
		}
		return index.toString();
	}
}
