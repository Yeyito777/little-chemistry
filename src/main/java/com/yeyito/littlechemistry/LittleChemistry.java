package com.yeyito.littlechemistry;

import com.yeyito.littlechemistry.command.LittleChemistryCommands;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.PortableCraftingComponents;
import com.yeyito.littlechemistry.item.CraftingTableOnAStickItem;
import com.yeyito.littlechemistry.item.WandOfCreationItem;
import com.yeyito.littlechemistry.item.WandOfDeletionItem;
import com.yeyito.littlechemistry.network.CreateContentRequestPayload;
import com.yeyito.littlechemistry.network.DeleteContentRequestPayload;
import com.yeyito.littlechemistry.network.OpenCreationScreenPayload;
import com.yeyito.littlechemistry.network.OpenDeletionScreenPayload;
import com.yeyito.littlechemistry.host.RuntimeEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LittleChemistry implements ModInitializer {
	public static final String MOD_ID = "little_chemistry";
	public static final Logger LOGGER = com.yeyito.littlechemistry.runtime.Engine.LOGGER;

	private static final ResourceKey<Item> WAND_OF_CREATION_KEY = ResourceKey.create(
			Registries.ITEM,
			id("wand_of_creation")
	);

	public static final Item WAND_OF_CREATION = Registry.register(
			BuiltInRegistries.ITEM,
			WAND_OF_CREATION_KEY,
			new WandOfCreationItem(new Item.Properties().setId(WAND_OF_CREATION_KEY).stacksTo(1))
	);

	private static final ResourceKey<Item> WAND_OF_DELETION_KEY = ResourceKey.create(
			Registries.ITEM,
			id("wand_of_deletion")
	);

	public static final Item WAND_OF_DELETION = Registry.register(
			BuiltInRegistries.ITEM,
			WAND_OF_DELETION_KEY,
			new WandOfDeletionItem(new Item.Properties().setId(WAND_OF_DELETION_KEY).stacksTo(1))
	);

	private static final ResourceKey<Item> CRAFTING_TABLE_ON_A_STICK_KEY = ResourceKey.create(
			Registries.ITEM,
			id("crafting_table_on_a_stick")
	);

	/** Retired: kept registered so old worlds load; held stacks turn into crafting tables. */
	public static final Item CRAFTING_TABLE_ON_A_STICK = Registry.register(
			BuiltInRegistries.ITEM,
			CRAFTING_TABLE_ON_A_STICK_KEY,
			new CraftingTableOnAStickItem(
					new Item.Properties().setId(CRAFTING_TABLE_ON_A_STICK_KEY).stacksTo(1))
	);

	private static final ResourceKey<CreativeModeTab> CREATIVE_TAB_KEY = ResourceKey.create(
			Registries.CREATIVE_MODE_TAB,
			id("main")
	);

	@Override
	public void onInitialize() {
		LittleChemistryHost.register();
		LootTintPalette.install();
		LcScreenLook.install();
		// Crafting tables, the inventory's 2x2 grid and generated workstations show the verdict on screen (no chat echo).
		com.yeyito.littlechemistry.crafting.CraftJudgeFlow.verdictUi(menu ->
				menu instanceof net.minecraft.world.inventory.CraftingMenu
						|| menu instanceof net.minecraft.world.inventory.InventoryMenu
						|| menu instanceof com.yeyito.littlechemistry.crafting.DynamicWorkstationMenu);
		com.yeyito.littlechemistry.ladder.LcStations.register();
		try {
			new LittleChemistrySettings().initialize();
		} catch (java.io.IOException error) {
			LOGGER.warn("Could not initialize Little Chemistry settings; safe defaults will be used", error);
		}
		PortableCraftingComponents.register();
		com.yeyito.littlechemistry.gameplay.modifiers.LcModifiers.register();
		com.yeyito.littlechemistry.realism.Realism.register();
		com.yeyito.littlechemistry.crafting.WorkstationFamilyCommands.register();
		com.yeyito.littlechemistry.crafting.display.TableDisplaySync.register();
		LittleChemistryCommands.register();
		com.yeyito.littlechemistry.inventory.InventorySorting.initialize();
		connectRuntime();
		PayloadTypeRegistry.clientboundPlay().register(OpenCreationScreenPayload.TYPE, OpenCreationScreenPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenDeletionScreenPayload.TYPE, OpenDeletionScreenPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CreateContentRequestPayload.TYPE, CreateContentRequestPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().registerLarge(
				DeleteContentRequestPayload.TYPE,
				DeleteContentRequestPayload.CODEC,
				DeleteContentRequestPayload.MAX_ENCODED_BYTES
		);
		ServerPlayNetworking.registerGlobalReceiver(CreateContentRequestPayload.TYPE, (payload, context) -> {
			ItemStack mainHand = context.player().getMainHandItem();
			ItemStack offHand = context.player().getOffhandItem();
			if (mainHand.getItem() != WAND_OF_CREATION && offHand.getItem() != WAND_OF_CREATION) {
				context.player().sendSystemMessage(Component.literal(
						"[Little Chemistry] Hold the Wand of Creation to create content."
				).withStyle(ChatFormatting.RED));
				return;
			}
			LittleChemistryCommands.createFromWand(
					context.player(), payload.contentType(), payload.generationModel(), payload.name());
		});
		ServerPlayNetworking.registerGlobalReceiver(DeleteContentRequestPayload.TYPE, (payload, context) -> {
			ItemStack mainHand = context.player().getMainHandItem();
			ItemStack offHand = context.player().getOffhandItem();
			if (mainHand.getItem() != WAND_OF_DELETION && offHand.getItem() != WAND_OF_DELETION) {
				context.player().sendSystemMessage(Component.literal(
						"[Little Chemistry] Hold the Wand of Deletion to delete content."
				).withStyle(ChatFormatting.RED));
				return;
			}
			LittleChemistryCommands.deleteFromWand(context.player(), payload.names());
		});
		ServerLifecycleEvents.SERVER_STARTED.register(AiCraftingManager::start);
		com.yeyito.littlechemistry.crafting.CraftJudgeFlow.initialize();
		ServerLifecycleEvents.SERVER_STOPPING.register(AiCraftingManager::stop);
		ServerTickEvents.END_SERVER_TICK.register(AiCraftingManager::tick);
		com.yeyito.littlechemistry.viewer.RecipeViewerServer.register();
		com.yeyito.littlechemistry.space.SpaceServer.register();
		com.yeyito.littlechemistry.food.FoodStatsSync.register();
		ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
			for (var recipe : player.level().getServer().getRecipeManager().getRecipes()) {
				player.getRecipeBook().add(recipe.id());
			}
		});

		Registry.register(
				BuiltInRegistries.CREATIVE_MODE_TAB,
				CREATIVE_TAB_KEY,
				FabricCreativeModeTab.builder()
						.title(Component.translatable("itemGroup.little_chemistry.main"))
						.icon(() -> new ItemStack(WAND_OF_CREATION))
						.displayItems((context, entries) -> {
							entries.accept(WAND_OF_CREATION);
							entries.accept(WAND_OF_DELETION);
							entries.accept(com.yeyito.littlechemistry.realism.HandTools.LOOSE_STONE);
							for (Item tool : com.yeyito.littlechemistry.realism.HandTools.all()) entries.accept(tool);
							entries.accept(com.yeyito.littlechemistry.gameplay.modifiers.LcModifiers.BENCH_ITEM);
							for (var modifier : com.yeyito.littlechemistry.modifier.Modifiers.all()) {
								if (modifier.itemTarget()) entries.accept(com.yeyito.littlechemistry.gameplay.modifiers
										.ModifierEssenceItem.of(com.yeyito.littlechemistry.gameplay.modifiers.LcModifiers.ESSENCE, modifier));
							}
							for (var definition : DynamicContentCatalog.definitions()) {
								// Other hosts' content belongs in their own tabs.
								if (!definition.host().equals(MOD_ID)) continue;
								entries.accept(DynamicContentObjects.createStack(definition));
							}
						})
						.build()
		);

		LOGGER.info("Little Chemistry initialized");
	}

	/** Little Chemistry's answers to the runtime's host seams (recipes, events, sky, ingredient identity). */
	private static void connectRuntime() {
		com.yeyito.littlechemistry.crafting.WorkstationRecipeService.provide(AiCraftingManager::active);
		com.yeyito.littlechemistry.ai.generation.GenerationJobs.registerResumer((server, journaled) -> {
			AiCraftingManager crafting = AiCraftingManager.active();
			return crafting == null ? journaled : crafting.resumeJournaledJobs(journaled);
		});
		RuntimeEvents.CONTENT_DELETED.register((server, names) -> {
			AiCraftingManager crafting = AiCraftingManager.active();
			if (crafting != null) crafting.removeRecipesFor(names);
		});
		RuntimeEvents.CONTENT_COMMITTED.register((server, host, definition, requesters) ->
				com.yeyito.littlechemistry.space.InventionCredits.record(server, definition, requesters));
		RuntimeEvents.WORKSTATION_CHANGED.register(
				com.yeyito.littlechemistry.crafting.display.TableDisplaySync::workstationChanged);
		RuntimeEvents.WORKSTATION_REMOVED.register(
				com.yeyito.littlechemistry.crafting.display.TableDisplaySync::workstationRemoved);
		com.yeyito.littlechemistry.runtime.SkyAltitude.provide(new com.yeyito.littlechemistry.space.SpaceSkyAltitude());
		com.yeyito.littlechemistry.crafting.RecipeIngredient.addIdentityStripper(stack -> {
			if (!stack.is(CRAFTING_TABLE_ON_A_STICK)) return;
			stack.remove(PortableCraftingComponents.TABLE_ID);
			stack.remove(PortableCraftingComponents.STATE);
			stack.remove(net.minecraft.core.component.DataComponents.CONTAINER);
		});
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
