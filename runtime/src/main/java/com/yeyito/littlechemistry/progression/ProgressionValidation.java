package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code verify}'s checks of a progression spec against the running game: every item, entity, profession, loot
 * table, advancement parent, structure, biome, dimension, and other invention it names exists and is the right kind.
 * Problems are reported together through {@link ValidationProblems}.
 */
public final class ProgressionValidation {
	private static final Set<String> NOT_TRADING = Set.of("minecraft:none", "minecraft:nitwit", "little_chemistry:invented");

	private ProgressionValidation() {
	}

	public static void validate(@Nullable DynamicProgressionSpec spec, String owner, DynamicContentType type,
			Collection<DynamicContentDefinition> catalog) {
		if (spec == null) return;
		DynamicContentManager manager = DynamicContentManager.active();
		validate(spec, owner, type, catalog, manager == null ? null : manager.server());
	}

	static void validate(DynamicProgressionSpec spec, String owner, DynamicContentType type,
			Collection<DynamicContentDefinition> catalog, @Nullable MinecraftServer server) {
		Map<String, DynamicContentDefinition> byName = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) byName.put(definition.name(), definition);
		Checker check = new Checker(owner, type, byName, server);
		if (spec.profession() != null) {
			String workstation = spec.profession().workstation();
			if (!workstation.equals("self")) {
				DynamicContentDefinition block = check.content(workstation, "Profession workstation");
				if (block != null && block.type() != DynamicContentType.BLOCK) {
					ValidationProblems.report("Profession workstation " + workstation + " is not a generated block");
				}
			}
		}
		for (DynamicTrade trade : spec.trades()) {
			String profession = trade.profession();
			if (profession.startsWith("content:")) {
				DynamicContentDefinition other = check.content(profession, "Trade profession");
				if (other != null && (other.progression() == null || other.progression().profession() == null)) {
					ValidationProblems.report("Trade profession " + profession + " has no invented profession");
				}
			} else if (!profession.equals("self") && !trade.wandering()) {
				Identifier id = Identifier.tryParse(profession);
				if (id == null || !BuiltInRegistries.VILLAGER_PROFESSION.containsKey(id) || NOT_TRADING.contains(profession)) {
					ValidationProblems.report("Trade profession '" + profession + "' is not a trading vanilla profession "
							+ "(armorer, butcher, cartographer, cleric, farmer, fisherman, fletcher, leatherworker, librarian, "
							+ "mason, shepherd, toolsmith, weaponsmith), minecraft:wandering_trader, self, or content:<name>");
				}
			}
			check.item(trade.cost(), "Trade cost");
			if (!trade.costB().isEmpty()) check.item(trade.costB(), "Trade second cost");
			check.item(trade.result(), "Trade result");
		}
		for (DynamicLoot loot : spec.loot()) {
			check.item(loot.item(), "Loot item");
			check.lootTable(loot);
			for (String biome : loot.biomes()) check.biome(biome, "Loot biome");
		}
		for (DynamicAdvancement advancement : spec.advancements()) {
			check.item(advancement.icon(), "Advancement '" + advancement.id() + "' icon");
			for (DynamicReward reward : advancement.rewards()) check.item(reward.item(), "Advancement reward");
			check.advancementParent(advancement);
			if (advancement.trigger() != null) check.objective(advancement.trigger());
		}
		for (DynamicQuest quest : spec.quests()) {
			check.item(quest.icon(), "Quest '" + quest.id() + "' icon");
			for (DynamicReward reward : quest.rewards()) check.item(reward.item(), "Quest reward");
			for (String required : quest.requires()) {
				if (!required.startsWith("content:")) continue;
				String rest = required.substring("content:".length());
				int slash = rest.indexOf('/');
				DynamicContentDefinition other = check.content("content:" + rest.substring(0, slash), "Quest requirement");
				if (other != null && (other.progression() == null || other.progression().quests().stream()
						.noneMatch(candidate -> candidate.id().equals(rest.substring(slash + 1))))) {
					ValidationProblems.report("Quest '" + quest.id() + "' requires " + required + ", which does not exist");
				}
			}
			for (DynamicObjective objective : quest.objectives()) check.objective(objective);
		}
	}

	private record Checker(String owner, DynamicContentType type, Map<String, DynamicContentDefinition> byName,
			@Nullable MinecraftServer server) {
		@Nullable DynamicContentDefinition content(String reference, String what) {
			String name = ProgressionRefs.contentName(reference, owner);
			if (name == null || name.equals(owner)) return null;
			DynamicContentDefinition definition = byName.get(name);
			if (definition == null) ValidationProblems.report(what + " " + reference + " is not an existing invention");
			return definition;
		}

		void item(String reference, String what) {
			if (reference.equals("self") || reference.equals("content:" + owner)) return;
			if (reference.startsWith("content:")) {
				content(reference, what);
				return;
			}
			if (reference.startsWith("#")) {
				Identifier tag = Identifier.tryParse(reference.substring(1));
				if (tag == null || BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, tag)).isEmpty()) {
					ValidationProblems.report(what + ": unknown item tag " + reference);
				}
				return;
			}
			Identifier id = Identifier.tryParse(reference);
			if (id == null || !BuiltInRegistries.ITEM.containsKey(id) || id.getPath().equals("air")) {
				ValidationProblems.report(what + ": unknown item " + reference);
			}
		}

		void entity(String reference, String what) {
			if (reference.equals("self")) return;
			if (reference.startsWith("content:")) {
				DynamicContentDefinition definition = content(reference, what);
				if (definition != null && definition.type() != DynamicContentType.ENTITY) {
					ValidationProblems.report(what + " " + reference + " is not a creature");
				}
				return;
			}
			if (reference.startsWith("#")) {
				Identifier tag = Identifier.tryParse(reference.substring(1));
				if (tag == null || BuiltInRegistries.ENTITY_TYPE.get(TagKey.create(Registries.ENTITY_TYPE, tag)).isEmpty()) {
					ValidationProblems.report(what + ": unknown entity tag " + reference);
				}
				return;
			}
			Identifier id = Identifier.tryParse(reference);
			if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) ValidationProblems.report(what + ": unknown entity " + reference);
		}

		void objective(DynamicObjective objective) {
			String what = "Objective " + objective.kind().name().toLowerCase(java.util.Locale.ROOT);
			switch (objective.kind()) {
				case KILL -> entity(objective.target(), what);
				case VISIT -> visit(objective);
				case CUSTOM -> { }
				case TRADE -> {
					if (!objective.target().equals("any")) item(objective.target(), what);
				}
				case PLACE -> {
					item(objective.target(), what);
					DynamicContentDefinition block = objective.target().startsWith("content:")
							? byName.get(ProgressionRefs.contentName(objective.target(), owner)) : null;
					if (block != null && block.type() != DynamicContentType.BLOCK) {
						ValidationProblems.report(what + " " + objective.target() + " is not a block");
					}
				}
				default -> item(objective.target(), what);
			}
		}

		void visit(DynamicObjective objective) {
			String target = objective.visitTarget();
			switch (objective.visitScope()) {
				case "biome" -> biome(target, "Visit biome");
				case "structure" -> {
					if (server == null) return;
					Identifier id = Identifier.tryParse(target);
					if (id == null || !server.registryAccess().lookupOrThrow(Registries.STRUCTURE).containsKey(id)) {
						ValidationProblems.report("Visit structure " + target + " does not exist (e.g. minecraft:village_plains, "
								+ "minecraft:ancient_city, minecraft:trial_chambers)");
					}
				}
				case "dimension" -> {
					if (server == null) return;
					boolean exists = false;
					for (var level : server.getAllLevels()) exists |= level.dimension().identifier().toString().equals(target);
					if (!exists) ValidationProblems.report("Visit dimension " + target + " does not exist");
				}
				default -> { }
			}
		}

		void biome(String reference, String what) {
			if (server == null) return;
			var registry = server.registryAccess().lookupOrThrow(Registries.BIOME);
			if (reference.startsWith("#")) {
				Identifier tag = Identifier.tryParse(reference.substring(1));
				if (tag == null || registry.get(TagKey.create(Registries.BIOME, tag)).isEmpty()) {
					ValidationProblems.report(what + ": unknown biome tag " + reference);
				}
			} else {
				Identifier id = Identifier.tryParse(reference);
				if (id == null || !registry.containsKey(id)) ValidationProblems.report(what + ": unknown biome " + reference);
			}
		}

		void lootTable(DynamicLoot loot) {
			if (loot.weight() > 0 && !DynamicLoot.singlePick(loot.table().replace("*", ""))) {
				ValidationProblems.report("Loot weight applies only to single-pick tables (fishing, archaeology, bartering, "
						+ "gifts); use chance for " + loot.table());
			}
			if (server == null) return;
			List<String> tables = server.reloadableRegistries().lookup().lookupOrThrow(Registries.LOOT_TABLE).listElementIds()
					.map(key -> key.identifier().toString()).toList();
			boolean exists = tables.stream().anyMatch(loot::matches);
			if (!exists) {
				String bare = loot.table().replace("*", "");
				String folder = bare.contains("/") ? bare.substring(0, bare.lastIndexOf('/') + 1) : bare;
				List<String> near = tables.stream().filter(id -> id.startsWith(folder)).limit(12).toList();
				ValidationProblems.report("Loot table " + loot.table() + " matches no loot table"
						+ (near.isEmpty() ? "" : "; tables there: " + String.join(", ", near)));
			}
		}

		void advancementParent(DynamicAdvancement advancement) {
			String parent = advancement.parent();
			if (parent.isEmpty() || ProgressionText.ID.matcher(parent).matches()) return;
			if (parent.startsWith("content:")) {
				String rest = parent.substring("content:".length());
				int slash = rest.indexOf('/');
				DynamicContentDefinition other = content("content:" + rest.substring(0, slash), "Advancement parent");
				if (other != null && (other.progression() == null || other.progression().advancements().stream()
						.noneMatch(candidate -> candidate.id().equals(rest.substring(slash + 1))))) {
					ValidationProblems.report("Advancement parent " + parent + " does not exist");
				}
				return;
			}
			if (server == null) return;
			Identifier id = Identifier.tryParse(parent);
			if (id == null || server.getAdvancements().get(id) == null) {
				ValidationProblems.report("Advancement parent " + parent + " does not exist (e.g. minecraft:story/root, "
						+ "minecraft:story/mine_diamond, minecraft:adventure/root, minecraft:husbandry/root, minecraft:nether/root)");
			}
		}
	}

}
