package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.PotionIngredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Brewing (the data-driven {@code minecraft:brewing} recipes), anvil and grindstone recipes, plus resolved fuel
 * burn times. Anvil and grindstone results come from running the vanilla menus on sample stacks.
 */
public final class StationRecipeExport {
	/** Slot ID of the brewing-fuel slot; it is shown but not indexed as a use of the fuel item. */
	public static final String BREWING_FUEL_SLOT = "fuel";
	/** Fuel-category {@code process} marking a brewing-stand fuel, whose {@code duration} is its number of brews. */
	public static final String BREWING_FUEL_PROCESS = "brewing";

	private StationRecipeExport() {
	}

	public static void declareCategories(ViewerSnapshotBuilder builder) {
		builder.category(ViewerSnapshotBuilder.BREWING, "Brewing", ViewerSnapshot.Layout.BREWING,
				new ItemStack(Items.BREWING_STAND)).catalyst(new ItemStack(Items.BREWING_STAND));
		builder.category(ViewerSnapshotBuilder.ANVIL, "Anvil", ViewerSnapshot.Layout.ANVIL, new ItemStack(Items.ANVIL))
				.catalyst(new ItemStack(Items.ANVIL)).catalyst(new ItemStack(Items.CHIPPED_ANVIL))
				.catalyst(new ItemStack(Items.DAMAGED_ANVIL));
		builder.category(ViewerSnapshotBuilder.GRINDSTONE, "Grindstone", ViewerSnapshot.Layout.GRINDSTONE,
				new ItemStack(Items.GRINDSTONE)).catalyst(new ItemStack(Items.GRINDSTONE));
	}

	public static void export(MinecraftServer server, ViewerSnapshotBuilder builder) {
		ServerLevel level = server.overworld();
		List<Item> items = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item != Items.AIR && !DynamicContentObjects.isCarrierItem(item)) items.add(item);
		}
		try {
			exportBrewing(server, builder, items);
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.warn("Recipe viewer could not export brewing", error);
		}
		FakePlayer player = FakePlayer.get(level);
		try {
			exportAnvil(server, builder, items, new AnvilMenu(0, player.getInventory(), ContainerLevelAccess.NULL));
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.warn("Recipe viewer could not export anvil recipes", error);
		}
		try {
			exportGrindstone(server, builder, items, new GrindstoneMenu(0, player.getInventory(), ContainerLevelAccess.NULL));
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.warn("Recipe viewer could not export grindstone recipes", error);
		}
	}

	private static void exportBrewing(MinecraftServer server, ViewerSnapshotBuilder builder, List<Item> items) {
		List<Holder.Reference<Potion>> potions = server.registryAccess().lookupOrThrow(Registries.POTION).listElements().toList();
		List<ItemStack> fuels = new ArrayList<>();
		for (Item item : items) {
			if (new ItemStack(item).has(DataComponents.BREWING_FUEL)) fuels.add(new ItemStack(item));
		}
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			if (!(holder.value() instanceof BrewingRecipe recipe)) continue;
			List<ItemStack> reagents = stacks(recipe.getReagent(), potions);
			List<ItemStack> bases = stacks(recipe.getInput(), potions);
			if (reagents.isEmpty() || bases.isEmpty()) continue;
			ItemStack output = recipe.assemble(new BrewingInput(bases.getFirst(), reagents.getFirst()));
			if (output.isEmpty()) continue;
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>(List.of(ViewerSnapshot.Slot.of(reagents),
					ViewerSnapshot.Slot.of(bases)));
			if (!fuels.isEmpty()) {
				inputs.add(new ViewerSnapshot.Slot(BREWING_FUEL_SLOT, fuels, 1, ViewerSnapshot.Use.DEFAULT));
			}
			builder.recipe(new ViewerSnapshot.Recipe(holder.id().identifier().toString(), ViewerSnapshotBuilder.BREWING,
					0, 0, inputs, List.of(ViewerSnapshot.Slot.of(List.of(output))), 0, 0.0F, ""));
		}
	}

	/** Every stack a potion ingredient accepts: each listed item with each potion its predicate allows. */
	static List<ItemStack> stacks(PotionIngredient ingredient, List<Holder.Reference<Potion>> potions) {
		List<ItemStack> stacks = new ArrayList<>();
		ingredient.ingredient().items().forEach(item -> {
			if (ingredient.potions().isEmpty()) {
				stacks.add(new ItemStack(item));
				return;
			}
			for (Holder<Potion> potion : potions) {
				ItemStack stack = PotionContents.createItemStack(item.value(), potion);
				if (ingredient.test(stack)) stacks.add(stack);
			}
		});
		return ViewerSnapshotBuilder.capped(stacks);
	}

	private static void exportAnvil(MinecraftServer server, ViewerSnapshotBuilder builder, List<Item> items, AnvilMenu menu) {
		for (Item item : items) {
			ItemStack damaged = damaged(item);
			if (damaged.isEmpty()) continue;
			var repairable = damaged.get(DataComponents.REPAIRABLE);
			if (repairable != null) {
				List<ItemStack> materials = new ArrayList<>();
				repairable.items().forEach(material -> materials.add(new ItemStack(material)));
				if (!materials.isEmpty()) {
					Result result = run(menu, damaged, materials.getFirst());
					if (result != null) {
						builder.recipe(anvil("minecraft:anvil/repair/" + key(item), List.of(damaged),
								ViewerSnapshotBuilder.capped(materials), List.of(result.stack()), result.cost()));
					}
				}
			}
			Result combined = run(menu, damaged, damaged.copy());
			if (combined != null) {
				builder.recipe(anvil("minecraft:anvil/combine/" + key(item), List.of(damaged), List.of(damaged.copy()),
						List.of(combined.stack()), combined.cost()));
			}
		}
		for (Holder.Reference<Enchantment> enchantment : enchantments(server)) {
			for (int level = enchantment.value().getMinLevel(); level <= enchantment.value().getMaxLevel(); level++) {
				ItemStack book = book(enchantment, level);
				List<ItemStack> targets = new ArrayList<>();
				List<ItemStack> results = new ArrayList<>();
				int cost = 0;
				for (Item item : items) {
					if (item == Items.ENCHANTED_BOOK || item == Items.BOOK) continue;
					ItemStack target = new ItemStack(item);
					if (!enchantment.value().canEnchant(target)) continue;
					Result result = run(menu, target, book);
					if (result == null) continue;
					if (targets.isEmpty()) cost = result.cost();
					targets.add(target);
					results.add(result.stack());
				}
				String name = enchantment.key().identifier().getPath() + "_" + level;
				if (!targets.isEmpty()) {
					builder.recipe(anvil("minecraft:anvil/book/" + name, targets, List.of(book), results, cost));
				}
				if (level < enchantment.value().getMaxLevel()) {
					Result merged = run(menu, book, book.copy());
					if (merged != null) {
						builder.recipe(anvil("minecraft:anvil/merge/" + name, List.of(book), List.of(book.copy()),
								List.of(merged.stack()), merged.cost()));
					}
				}
			}
		}
	}

	private static void exportGrindstone(MinecraftServer server, ViewerSnapshotBuilder builder, List<Item> items,
			GrindstoneMenu menu) {
		List<ItemStack> books = new ArrayList<>();
		List<ItemStack> plainBooks = new ArrayList<>();
		for (Holder.Reference<Enchantment> enchantment : enchantments(server)) {
			if (enchantment.is(EnchantmentTags.CURSE)) continue;
			List<ItemStack> enchanted = new ArrayList<>();
			List<ItemStack> cleaned = new ArrayList<>();
			for (int level = enchantment.value().getMinLevel(); level <= enchantment.value().getMaxLevel(); level++) {
				ItemStack book = book(enchantment, level);
				Result result = run(menu, book, ItemStack.EMPTY);
				if (result != null) {
					books.add(book);
					plainBooks.add(result.stack());
				}
			}
			int level = enchantment.value().getMaxLevel();
			for (Item item : items) {
				if (item == Items.ENCHANTED_BOOK || item == Items.BOOK) continue;
				ItemStack target = new ItemStack(item);
				if (!enchantment.value().canEnchant(target)) continue;
				ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
				mutable.set(enchantment, level);
				target.set(DataComponents.ENCHANTMENTS, mutable.toImmutable());
				Result result = run(menu, target, ItemStack.EMPTY);
				if (result == null) continue;
				enchanted.add(target);
				cleaned.add(result.stack());
			}
			if (!enchanted.isEmpty()) {
				builder.recipe(grindstone("minecraft:grindstone/disenchant/" + enchantment.key().identifier().getPath(),
						enchanted, cleaned));
			}
		}
		if (!books.isEmpty()) builder.recipe(grindstone("minecraft:grindstone/disenchant_book", books, plainBooks));
		for (Item item : items) {
			ItemStack damaged = damaged(item);
			if (damaged.isEmpty()) continue;
			Result result = run(menu, damaged, damaged.copy());
			if (result == null) continue;
			builder.recipe(new ViewerSnapshot.Recipe("minecraft:grindstone/repair/" + key(item), ViewerSnapshotBuilder.GRINDSTONE,
					0, 0, List.of(ViewerSnapshot.Slot.of(List.of(damaged)), ViewerSnapshot.Slot.of(List.of(damaged.copy()))),
					List.of(ViewerSnapshot.Slot.of(List.of(result.stack()))), 0, 0.0F, ""));
		}
	}

	private static ViewerSnapshot.Recipe anvil(String id, List<ItemStack> inputs, List<ItemStack> additions,
			List<ItemStack> results, int cost) {
		return new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.ANVIL, 0, 0,
				List.of(ViewerSnapshot.Slot.of(ViewerSnapshotBuilder.capped(inputs)),
						ViewerSnapshot.Slot.of(ViewerSnapshotBuilder.capped(additions))),
				List.of(ViewerSnapshot.Slot.of(ViewerSnapshotBuilder.capped(results))), cost, 0.0F, "");
	}

	private static ViewerSnapshot.Recipe grindstone(String id, List<ItemStack> inputs, List<ItemStack> results) {
		return new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.GRINDSTONE, 0, 0,
				List.of(ViewerSnapshot.Slot.of(ViewerSnapshotBuilder.capped(inputs)), ViewerSnapshot.Slot.EMPTY),
				List.of(ViewerSnapshot.Slot.of(ViewerSnapshotBuilder.capped(results))), 0, 0.0F, "");
	}

	private record Result(ItemStack stack, int cost) {
	}

	/** Puts two stacks into a vanilla anvil or grindstone menu and reads back its result. */
	private static Result run(AbstractContainerMenu menu, ItemStack first, ItemStack second) {
		try {
			menu.getSlot(0).set(first.copy());
			menu.getSlot(1).set(second.copy());
			ItemStack result = menu.getSlot(2).getItem().copy();
			int cost = menu instanceof AnvilMenu anvil ? anvil.getCost() : 0;
			return result.isEmpty() ? null : new Result(result, cost);
		} catch (RuntimeException error) {
			return null;
		} finally {
			menu.getSlot(0).set(ItemStack.EMPTY);
			menu.getSlot(1).set(ItemStack.EMPTY);
		}
	}

	private static List<Holder.Reference<Enchantment>> enchantments(MinecraftServer server) {
		return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().toList();
	}

	private static ItemStack book(Holder<Enchantment> enchantment, int level) {
		ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
		ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		stored.set(enchantment, level);
		book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
		return book;
	}

	/** A single damageable item at a quarter of its durability, or empty. */
	private static ItemStack damaged(Item item) {
		ItemStack stack = new ItemStack(item);
		if (!stack.isDamageableItem() || stack.getMaxStackSize() != 1) return ItemStack.EMPTY;
		stack.setDamageValue(stack.getMaxDamage() * 3 / 4);
		return stack;
	}

	/** Furnace and brewing-stand fuel, resolved through a real furnace loot context like the block entity does. */
	public static void exportFuels(MinecraftServer server, ViewerSnapshotBuilder builder, List<Item> items) {
		ServerLevel level = server.overworld();
		FurnaceBlockEntity furnace = new FurnaceBlockEntity(BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
		furnace.setLevel(level);
		LootContext context = new LootContext.Builder(new LootParams.Builder(level)
				.withParameter(LootContextParams.BLOCK_STATE, furnace.getBlockState())
				.withParameter(LootContextParams.BLOCK_ENTITY, furnace)
				.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(furnace.getBlockPos()))
				.withParameter(LootContextParams.CONTAINER, furnace)
				.create(LootContextParamSets.CONTAINER_PROCESS)).create(Optional.empty());
		net.minecraft.world.level.block.entity.BrewingStandBlockEntity stand =
				new net.minecraft.world.level.block.entity.BrewingStandBlockEntity(BlockPos.ZERO,
						Blocks.BREWING_STAND.defaultBlockState());
		stand.setLevel(level);
		LootContext brewingContext = new LootContext.Builder(new LootParams.Builder(level)
				.withParameter(LootContextParams.BLOCK_STATE, stand.getBlockState())
				.withParameter(LootContextParams.BLOCK_ENTITY, stand)
				.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(stand.getBlockPos()))
				.withParameter(LootContextParams.CONTAINER, stand)
				.create(LootContextParamSets.CONTAINER_PROCESS)).create(Optional.empty());
		for (Item item : items) {
			ItemStack stack = new ItemStack(item);
			if (!stack.has(DataComponents.BREWING_FUEL)) continue;
			int uses;
			try {
				uses = ResolvableInt.getFromItem(stack, DataComponents.BREWING_FUEL,
						net.minecraft.world.item.component.BrewingFuel::uses, brewingContext, 0);
			} catch (RuntimeException error) {
				uses = 0;
			}
			builder.recipe(new ViewerSnapshot.Recipe("fuel/brewing/" + BuiltInRegistries.ITEM.getKey(item),
					ViewerSnapshotBuilder.FUEL, 0, 0, List.of(ViewerSnapshot.Slot.of(List.of(stack))), List.of(), uses,
					0.0F, BREWING_FUEL_PROCESS));
		}
		for (Item item : items) {
			ItemStack stack = new ItemStack(item);
			if (!stack.has(DataComponents.COOKING_FUEL)) continue;
			int ticks;
			try {
				ticks = ResolvableInt.getFromItem(stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, 0);
			} catch (RuntimeException error) {
				ticks = 0;
			}
			builder.recipe(new ViewerSnapshot.Recipe("fuel/" + BuiltInRegistries.ITEM.getKey(item), ViewerSnapshotBuilder.FUEL,
					0, 0, List.of(ViewerSnapshot.Slot.of(List.of(stack))), List.of(), ticks, 0.0F, ""));
		}
	}

	private static String key(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).getPath();
	}
}
