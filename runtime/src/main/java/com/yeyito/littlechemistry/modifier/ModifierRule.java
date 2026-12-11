package com.yeyito.littlechemistry.modifier;

import java.util.ArrayList;
import java.util.List;

/**
 * One rule: on {@code trigger} (every {@code interval} ticks for {@code tick}), if every condition in {@code when}
 * holds, run {@code then} in order.
 */
public record ModifierRule(ModifierTrigger trigger, int interval, List<RuleCondition> when, List<RuleAction> then) {
	public static final int MAX_CONDITIONS = 6;
	private static final java.util.Set<String> COSMETIC = java.util.Set.of("particles", "sound");
	public static final int MAX_ACTIONS = 6;
	public static final int MIN_INTERVAL = 1;
	public static final int MAX_INTERVAL = 72000;

	public ModifierRule {
		if (trigger == null) throw new IllegalArgumentException("A rule needs a trigger");
		when = when == null ? List.of() : List.copyOf(when);
		then = then == null ? List.of() : List.copyOf(then);
		if (trigger == ModifierTrigger.TICK) {
			if (interval < MIN_INTERVAL || interval > MAX_INTERVAL) {
				throw new IllegalArgumentException("A tick rule's interval must be " + MIN_INTERVAL + "-" + MAX_INTERVAL
						+ " ticks (20 = one second)");
			}
		} else interval = 0;
		if (when.size() > MAX_CONDITIONS) throw new IllegalArgumentException("A rule has at most " + MAX_CONDITIONS + " conditions");
		if (then.isEmpty()) throw new IllegalArgumentException("A rule needs at least one action");
		if (then.size() > MAX_ACTIONS) throw new IllegalArgumentException("A rule has at most " + MAX_ACTIONS + " actions");
	}

	public static Builder on(ModifierTrigger trigger) {
		return new Builder(trigger, 0);
	}

	/** A tick rule every {@code ticks} ticks (20 = one second). */
	public static Builder every(int ticks) {
		return new Builder(ModifierTrigger.TICK, ticks);
	}

	/** Fluent rule builder: {@code ModifierRule.on(HIT).when("time", "is", "night").then("heal", "amount", "2")}. */
	public static final class Builder {
		private final ModifierTrigger trigger;
		private final int interval;
		private final List<RuleCondition> when = new ArrayList<>();

		private Builder(ModifierTrigger trigger, int interval) {
			this.trigger = trigger;
			this.interval = interval;
		}

		public Builder when(String type, String... pairs) {
			when.add(RuleCondition.of(type, pairs));
			return this;
		}

		public Builder when(RuleCondition condition) {
			when.add(condition);
			return this;
		}

		public ModifierRule then(RuleAction... actions) {
			return new ModifierRule(trigger, interval, when, List.of(actions));
		}

		public ModifierRule then(String type, String... pairs) {
			return then(RuleAction.of(type, pairs));
		}
	}

	public String summary() {
		StringBuilder text = new StringBuilder(switch (trigger) {
			case APPLIED -> "On arrival";
			case TICK -> "Every " + RuleVocabulary.seconds(interval / 20.0);
			case HIT -> "On hit";
			case HURT -> "When hurt";
			case KILL -> "On kill";
			case DEATH -> "On death";
			case USE -> "On use";
			case EXPIRED -> "When it runs out";
			case REMOVED -> "When removed";
		});
		for (RuleCondition condition : when) text.append(", ").append(condition.summary());
		text.append(": ");
		// Particles and sounds go unsaid next to what the rule really does.
		List<RuleAction> said = then.stream().filter(action -> !COSMETIC.contains(action.type())).toList();
		if (said.isEmpty()) said = then;
		for (int index = 0; index < said.size(); index++) {
			if (index > 0) text.append(index == said.size() - 1 ? " and " : ", ");
			text.append(said.get(index).summary());
		}
		return text.toString();
	}
}
