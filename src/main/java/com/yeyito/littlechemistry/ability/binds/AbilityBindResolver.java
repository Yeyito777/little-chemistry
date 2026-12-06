package com.yeyito.littlechemistry.ability.binds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which ability a key press fires, and which bindings clash.
 *
 * <p>The rule when several abilities available right now match one press: exactly one fires. Candidates are ordered
 * by (1) the most specific binding (Shift+Z beats Z while Shift is held), (2) where the ability comes from: the main
 * hand, then the offhand, then worn armor, riding, carried in the inventory, always-on, and granted last, (3) catalog
 * order (the older invention first). The first candidate that is ready (off cooldown and affordable) fires; when none
 * is ready, the first one is sent so the server can say why it cannot fire.</p>
 */
public final class AbilityBindResolver {
	/**
	 * One ability that could answer a press: its {@code content:id} key, effective binding, source priority (lower =
	 * first), catalog order, and whether it is ready.
	 */
	public record Candidate(String ability, AbilityBind bind, int priority, int order, boolean ready) {
	}

	public static final Comparator<Candidate> ORDER = Comparator
			.comparingInt((Candidate candidate) -> -candidate.bind().specificity())
			.thenComparingInt(Candidate::priority)
			.thenComparingInt(Candidate::order);

	private AbilityBindResolver() {
	}

	/** The ability a press of {@code pressed} with {@code held} modifiers fires, or null when none matches. */
	public static Candidate pick(List<Candidate> available, String pressed, int held) {
		List<Candidate> matching = new ArrayList<>();
		for (Candidate candidate : available) {
			if (candidate.bind().matches(pressed, held)) matching.add(candidate);
		}
		if (matching.isEmpty()) return null;
		matching.sort(ORDER);
		for (Candidate candidate : matching) {
			if (candidate.ready()) return candidate;
		}
		return matching.getFirst();
	}

	/**
	 * For each ability, the other abilities bound to exactly the same input and modifiers (abilities without a binding
	 * never clash). Keys keep the order of {@code binds}.
	 */
	public static Map<String, List<String>> clashes(Map<String, AbilityBind> binds) {
		Map<AbilityBind, List<String>> byBind = new LinkedHashMap<>();
		binds.forEach((ability, bind) -> {
			if (bind != null && !bind.unbound()) byBind.computeIfAbsent(bind, unused -> new ArrayList<>()).add(ability);
		});
		Map<String, List<String>> clashes = new LinkedHashMap<>();
		binds.forEach((ability, bind) -> {
			if (bind == null || bind.unbound()) return;
			List<String> same = byBind.get(bind);
			if (same.size() < 2) return;
			List<String> others = new ArrayList<>(same);
			others.remove(ability);
			clashes.put(ability, others);
		});
		return clashes;
	}
}
