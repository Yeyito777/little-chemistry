package com.yeyito.littlechemistry.modifier;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * {@code verify}'s checks for a result's modifiers and effect rules: ids free, every referenced id real, escape-hatch
 * actions backed by a {@code ModifierBehavior}. All problems are reported together.
 */
public final class ModifierVerification {
	private ModifierVerification() {
	}

	public static List<String> validate(String identifier, DynamicAlchemy alchemy, String behaviorSource,
			Collection<DynamicContentDefinition> catalog) {
		List<String> problems = new ArrayList<>();
		boolean callback = behaviorSource != null
				&& DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.MODIFIER_ACTION);
		boolean behaviorActions = false;
		Set<String> ownEffects = new HashSet<>();
		Set<String> ownModifiers = new HashSet<>();
		if (alchemy != null) {
			alchemy.effects().forEach(effect -> ownEffects.add(effect.id()));
			alchemy.modifiers().forEach(modifier -> ownModifiers.add(modifier.id()));
		}
		Set<String> catalogEffects = new HashSet<>();
		Set<String> catalogModifiers = new HashSet<>();
		for (DynamicContentDefinition definition : catalog) {
			if (definition.name().equals(identifier) || definition.alchemy() == null) continue;
			definition.alchemy().effects().forEach(effect -> catalogEffects.add(effect.id()));
			for (DynamicModifierSpec modifier : definition.alchemy().modifiers()) {
				catalogModifiers.add(modifier.id());
				if (ownModifiers.contains(modifier.id())) {
					problems.add("Modifier id '" + modifier.id() + "' is already defined by " + definition.name()
							+ "; use it (existing/MODIFIERS.md) or pick another id");
				}
			}
		}
		References references = new References(ownEffects, catalogEffects, ownModifiers, catalogModifiers);
		if (alchemy != null) {
			for (DynamicModifierSpec modifier : alchemy.modifiers()) {
				ModifierRegistry.Known hosted = ModifierRegistry.find(modifier.id());
				if (hosted != null && !hosted.invented()) {
					problems.add("Modifier id '" + modifier.id() + "' belongs to " + hosted.host()
							+ "'s hand-made modifiers; apply it by id instead of redefining it");
				}
				try {
					modifier.requireUseful();
				} catch (IllegalArgumentException useless) {
					problems.add(useless.getMessage());
				}
				behaviorActions |= check("Modifier '" + modifier.id() + "'", modifier.rules(), references, problems);
			}
			for (DynamicEffectSpec effect : alchemy.effects()) {
				for (ModifierRule rule : effect.rules().rules()) {
					for (RuleAction action : rule.then()) {
						if (action.type().equals("break_item") || action.type().equals("use_item")) {
							problems.add("Effect '" + effect.id() + "' uses '" + action.type()
									+ "', which only item modifiers can (an effect has no item)");
						}
						if (rule.trigger() == ModifierTrigger.USE) {
							problems.add("Effect '" + effect.id() + "' has a 'use' rule; only item modifiers are used");
						}
					}
				}
				behaviorActions |= check("Effect '" + effect.id() + "'", effect.rules(), references, problems);
			}
		}
		if (behaviorActions && !callback) {
			problems.add("A rule uses the 'behavior' action: GeneratedBehaviorImpl must implement ModifierBehavior "
					+ "(void modifierAction(ModifierContext context, String key))");
		}
		if (callback && !behaviorActions) {
			problems.add("GeneratedBehaviorImpl implements ModifierBehavior but no modifier or effect rule of this "
					+ "content has a 'behavior' action to call it; add one or drop the callback");
		}
		return problems;
	}

	private record References(Set<String> ownEffects, Set<String> catalogEffects, Set<String> ownModifiers,
			Set<String> catalogModifiers) {
		boolean effect(String id) {
			if (!id.contains(":") || id.startsWith("little_chemistry:")) {
				String bare = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
				if (ownEffects.contains(bare) || catalogEffects.contains(bare)) return true;
				if (!id.contains(":")) return BuiltInRegistries.MOB_EFFECT.containsKey(Identifier.withDefaultNamespace(id));
			}
			Identifier parsed = Identifier.tryParse(id);
			return parsed != null && BuiltInRegistries.MOB_EFFECT.containsKey(parsed);
		}

		boolean modifier(String id) {
			return ownModifiers.contains(id) || catalogModifiers.contains(id) || ModifierRegistry.find(id) != null;
		}
	}

	/** Checks references in one rule set; returns whether it uses the behavior action. */
	private static boolean check(String subject, ModifierRules rules, References references, List<String> problems) {
		boolean behavior = false;
		for (ModifierStat stat : rules.stats()) {
			if (stat.stat().equals("attribute")) {
				Identifier id = Identifier.tryParse(stat.key());
				if (id == null || !BuiltInRegistries.ATTRIBUTE.containsKey(id)) {
					problems.add(subject + " changes unknown attribute '" + stat.key() + "' (e.g. movement_speed, "
							+ "max_health, scale, gravity, attack_damage, armor, follow_range)");
				}
			}
			for (RuleCondition condition : stat.when()) checkCondition(subject, condition, references, problems);
		}
		for (ModifierRule rule : rules.rules()) {
			for (RuleCondition condition : rule.when()) checkCondition(subject, condition, references, problems);
			for (RuleAction action : rule.then()) {
				RuleArgs args = action.read();
				switch (action.type()) {
					case "effect" -> requireEffect(subject, args.text("id"), references, problems);
					case "trail_cloud" -> requireEffect(subject, args.text("effect"), references, problems);
					case "add_modifier" -> requireModifier(subject, args.text("id"), references, problems);
					case "remove_modifiers" -> {
						if (!args.text("id").isEmpty()) requireModifier(subject, args.text("id"), references, problems);
					}
					case "spawn" -> requireRegistered(subject, "entity", args.text("entity"),
							BuiltInRegistries.ENTITY_TYPE.containsKey(id(args.text("entity"))), problems);
					case "drop" -> requireRegistered(subject, "item", args.text("item"),
							BuiltInRegistries.ITEM.containsKey(id(args.text("item"))), problems);
					case "trail_block" -> requireRegistered(subject, "block", args.text("block"),
							BuiltInRegistries.BLOCK.containsKey(id(args.text("block"))), problems);
					case "sound" -> requireRegistered(subject, "sound", args.text("sound"),
							BuiltInRegistries.SOUND_EVENT.containsKey(id(args.text("sound"))), problems);
					case "particles" -> {
						try {
							DynamicParticleType.requireVanilla(args.text("particle").replace("minecraft:", ""));
						} catch (IllegalArgumentException unknown) {
							problems.add(subject + ": " + unknown.getMessage());
						}
					}
					case "behavior" -> behavior = true;
					default -> {
					}
				}
			}
		}
		return behavior;
	}

	private static void checkCondition(String subject, RuleCondition condition, References references, List<String> problems) {
		RuleArgs args = condition.read();
		switch (condition.type()) {
			case "has_effect" -> requireEffect(subject, args.text("id"), references, problems);
			case "has_modifier" -> requireModifier(subject, args.text("id"), references, problems);
			case "target" -> {
				String is = args.text("is");
				if (!is.startsWith("#")) {
					requireRegistered(subject, "entity", is, BuiltInRegistries.ENTITY_TYPE.containsKey(id(is)), problems);
				}
			}
			default -> {
			}
		}
	}

	private static Identifier id(String value) {
		Identifier parsed = Identifier.tryParse(value.contains(":") ? value : "minecraft:" + value);
		return parsed == null ? Identifier.withDefaultNamespace("missing") : parsed;
	}

	private static void requireEffect(String subject, String id, References references, List<String> problems) {
		if (!references.effect(id)) {
			problems.add(subject + " names unknown effect '" + id + "' (a vanilla id like minecraft:slowness, or an "
					+ "invented effect's id from existing/ or this content)");
		}
	}

	private static void requireModifier(String subject, String id, References references, List<String> problems) {
		if (!references.modifier(id)) {
			problems.add(subject + " names unknown modifier '" + id + "' (existing/MODIFIERS.md or this content's own)");
		}
	}

	private static void requireRegistered(String subject, String kind, String id, boolean present, List<String> problems) {
		if (!present) problems.add(subject + " names unknown " + kind + " '" + id + "'");
	}
}
