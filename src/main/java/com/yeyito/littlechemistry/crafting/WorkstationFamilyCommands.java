package com.yeyito.littlechemistry.crafting;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicWorkstationParent;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry workstation family <child> [<parent> [slots]]} and {@code ... unlink <child> [<parent>]}:
 * administrators link workstations into recipe families after the fact (an electric grinder made before families
 * existed shares the stone mortar's recipes). The link is saved in the child's definition and synced like any edit.
 */
public final class WorkstationFamilyCommands {
	private static final PermissionNode<Boolean> PERMISSION =
			PermissionNode.of(LittleChemistry.id("command.workstation_family"));
	private static final SuggestionProvider<CommandSourceStack> WORKSTATIONS = (context, builder) ->
			SharedSuggestionProvider.suggest(DynamicContentCatalog.definitions().stream()
					.filter(definition -> definition.workstation() != null).map(DynamicContentDefinition::name), builder);

	private WorkstationFamilyCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				literal("littlechemistry").then(literal("workstation")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("family")
								.then(argument("child", StringArgumentType.word()).suggests(WORKSTATIONS)
										.executes(WorkstationFamilyCommands::show)
										.then(argument("parent", StringArgumentType.word()).suggests(WORKSTATIONS)
												.executes(context -> link(context, ""))
												.then(argument("slots", StringArgumentType.greedyString())
														.executes(context -> link(context,
																StringArgumentType.getString(context, "slots")))))))
						.then(literal("unlink")
								.then(argument("child", StringArgumentType.word()).suggests(WORKSTATIONS)
										.executes(context -> unlink(context, null))
										.then(argument("parent", StringArgumentType.word()).suggests(WORKSTATIONS)
												.executes(context -> unlink(context,
														StringArgumentType.getString(context, "parent")))))))));
	}

	private static int show(CommandContext<CommandSourceStack> context) {
		DynamicContentDefinition child = workstation(context, StringArgumentType.getString(context, "child"));
		if (child == null) return 0;
		List<WorkstationFamilies.Link> ancestors = WorkstationFamilies.ancestors(child, DynamicContentCatalog::find);
		List<DynamicContentDefinition> descendants = WorkstationFamilies.descendants(child.name(),
				DynamicContentCatalog.definitions(), DynamicContentCatalog::find);
		StringBuilder text = new StringBuilder(child.displayName());
		if (ancestors.isEmpty()) text.append(" shares no other workstation's recipes");
		else {
			text.append(" shares the recipes of ");
			List<String> names = new ArrayList<>();
			for (WorkstationFamilies.Link link : ancestors) {
				names.add(link.ancestor().displayName() + " " + link.childToAncestor());
			}
			text.append(String.join(", ", names));
		}
		if (!descendants.isEmpty()) {
			text.append("; shared by ").append(String.join(", ",
					descendants.stream().map(DynamicContentDefinition::displayName).toList()));
		}
		String message = text.append('.').toString();
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static int link(CommandContext<CommandSourceStack> context, String slotText) {
		DynamicContentDefinition child = workstation(context, StringArgumentType.getString(context, "child"));
		DynamicContentDefinition parent = child == null ? null
				: workstation(context, StringArgumentType.getString(context, "parent"));
		if (parent == null) return 0;
		Map<String, String> slots;
		try {
			slots = WorkstationFamilies.parseSlots(slotText);
		} catch (IllegalArgumentException invalid) {
			context.getSource().sendFailure(Component.literal(invalid.getMessage()));
			return 0;
		}
		List<DynamicWorkstationParent> parents = new ArrayList<>(child.workstation().recipesFrom().stream()
				.filter(existing -> !existing.workstation().equals(parent.name())).toList());
		parents.add(new DynamicWorkstationParent(parent.name(), slots));
		if (!apply(context, child, parents)) return 0;
		AiCraftingManager crafting = AiCraftingManager.active();
		int shared = crafting == null ? 0 : (int) crafting.familyRecipes(parent.name()).values().stream()
				.filter(recipe -> !recipe.isRejected()).count();
		Map<String, String> map = WorkstationFamilies.slotMap(child.workstation(), parent.workstation(), slots);
		context.getSource().sendSuccess(() -> Component.literal(child.displayName() + " now shares the "
				+ shared + " recipe(s) of " + parent.displayName() + " (slots " + map + "); where both have a recipe "
				+ "for the same inputs, " + child.displayName() + " keeps its own.").withStyle(ChatFormatting.GREEN), true);
		return 1;
	}

	private static int unlink(CommandContext<CommandSourceStack> context, String parentName) {
		DynamicContentDefinition child = workstation(context, StringArgumentType.getString(context, "child"));
		if (child == null) return 0;
		List<DynamicWorkstationParent> parents = parentName == null ? List.of()
				: child.workstation().recipesFrom().stream()
				.filter(existing -> !existing.workstation().equals(parentName)).toList();
		if (parents.size() == child.workstation().recipesFrom().size()) {
			context.getSource().sendFailure(Component.literal(child.displayName() + " does not share "
					+ (parentName == null ? "any workstation's" : parentName + "'s") + " recipes"));
			return 0;
		}
		if (!apply(context, child, parents)) return 0;
		context.getSource().sendSuccess(() -> Component.literal(child.displayName() + " no longer shares "
				+ (parentName == null ? "other workstations'" : parentName + "'s") + " recipes.")
				.withStyle(ChatFormatting.GREEN), true);
		return 1;
	}

	private static boolean apply(CommandContext<CommandSourceStack> context, DynamicContentDefinition child,
			List<DynamicWorkstationParent> parents) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			context.getSource().sendFailure(Component.literal("Little Chemistry content is not loaded"));
			return false;
		}
		try {
			manager.replaceWorkstationFamily(child.name(), parents);
		} catch (IllegalArgumentException invalid) {
			context.getSource().sendFailure(Component.literal(invalid.getMessage()));
			return false;
		} catch (java.io.IOException | RuntimeException failure) {
			LittleChemistry.LOGGER.error("Could not relink workstation {}", child.name(), failure);
			context.getSource().sendFailure(Component.literal("Could not save the change: " + failure.getMessage()));
			return false;
		}
		AiCraftingManager crafting = AiCraftingManager.active();
		if (crafting != null) crafting.workstationFamiliesChanged();
		return true;
	}

	private static DynamicContentDefinition workstation(CommandContext<CommandSourceStack> context, String name) {
		String normalized = name.startsWith(LittleChemistry.MOD_ID + ":")
				? name.substring(LittleChemistry.MOD_ID.length() + 1) : name;
		DynamicContentDefinition definition = DynamicContentCatalog.find(normalized);
		if (definition == null || definition.workstation() == null) {
			context.getSource().sendFailure(Component.literal("No generated workstation is named " + name));
			return null;
		}
		return definition;
	}
}
