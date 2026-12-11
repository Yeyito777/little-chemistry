package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.realism.GatedRecipe;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.Filterable;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.crafting.BannerDuplicateRecipe;
import net.minecraft.world.item.crafting.BookCloningRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.DecoratedPotRecipe;
import net.minecraft.world.item.crafting.DyeRecipe;
import net.minecraft.world.item.crafting.FireworkRocketRecipe;
import net.minecraft.world.item.crafting.FireworkStarFadeRecipe;
import net.minecraft.world.item.crafting.FireworkStarRecipe;
import net.minecraft.world.item.crafting.ImbueRecipe;
import net.minecraft.world.item.crafting.MapExtendingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.item.crafting.ShieldDecorationRecipe;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.saveddata.maps.MapId;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns crafting recipes that have no usable recipe display (dyeing, fireworks, banners, shields, pots, book and
 * map copies, repairs, tipped arrows) into viewer recipes by building sample grids and running the recipe's own
 * {@code matches}/{@code assemble}/{@code getRemainingItems} on them. Each recipe's variants become aligned slot
 * alternatives, so a dye and the colour it produces cycle together.
 */
public final class SpecialRecipeExport {
	private static final int GRID = 9;

	private SpecialRecipeExport() {
	}

	/** True for recipes this class renders; their vanilla displays are skipped. */
	public static boolean handles(Object recipe) {
		return recipe instanceof DyeRecipe || recipe instanceof ImbueRecipe || recipe instanceof DecoratedPotRecipe
				|| recipe instanceof BookCloningRecipe || recipe instanceof MapExtendingRecipe
				|| recipe instanceof FireworkRocketRecipe || recipe instanceof FireworkStarRecipe
				|| recipe instanceof FireworkStarFadeRecipe || recipe instanceof BannerDuplicateRecipe
				|| recipe instanceof ShieldDecorationRecipe || recipe instanceof RepairItemRecipe;
	}

	/** Exports every handled recipe and returns the IDs of crafting recipes that could not be represented. */
	public static List<String> export(MinecraftServer server, ViewerSnapshotBuilder builder) {
		Context context = new Context(server, builder);
		List<String> unrepresented = new ArrayList<>();
		int start = builder.recipeCount();
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			if (!(holder.value() instanceof CraftingRecipe recipe) || recipe instanceof GatedRecipe) continue;
			String id = holder.id().identifier().toString();
			int before = builder.recipeCount();
			try {
				if (handles(recipe)) {
					context.export(id, recipe);
				} else if (recipe.display().isEmpty()) {
					unrepresented.add(id);
					continue;
				} else {
					continue;
				}
			} catch (RuntimeException error) {
				LittleChemistry.LOGGER.warn("Recipe viewer could not sample {}: {}", id, error.toString());
			}
			if (builder.recipeCount() == before) unrepresented.add(id);
		}
		LittleChemistry.LOGGER.info("Recipe viewer sampled {} special crafting recipes", builder.recipeCount() - start);
		if (!unrepresented.isEmpty()) {
			LittleChemistry.LOGGER.info("Recipe viewer cannot show these special recipes: {}", unrepresented);
		}
		return unrepresented;
	}

	private static final class Context {
		private final ServerLevel level;
		private final HolderLookup.Provider registries;
		private final ViewerSnapshotBuilder builder;
		private final List<ItemStack> dyes = new ArrayList<>();
		private final List<Item> items = new ArrayList<>();

		Context(MinecraftServer server, ViewerSnapshotBuilder builder) {
			this.level = server.overworld();
			this.registries = server.registryAccess();
			this.builder = builder;
			for (DyeColor color : DyeColor.values()) {
				for (Item item : BuiltInRegistries.ITEM) {
					if (new ItemStack(item).get(DataComponents.DYE) == color && new ItemStack(item).is(ItemTags.DYES)) {
						dyes.add(new ItemStack(item));
						break;
					}
				}
			}
			for (Item item : BuiltInRegistries.ITEM) {
				if (item != Items.AIR && !DynamicContentObjects.isCarrierItem(item)) items.add(item);
			}
		}

		void export(String id, CraftingRecipe recipe) {
			switch (recipe) {
				case DyeRecipe dye -> {
					ItemStack white = dye(DyeColor.WHITE);
					for (Item item : items) {
						ItemStack target = new ItemStack(item);
						if (!matches(recipe, shapeless(target, white))) continue;
						variants(id + "/" + key(item), recipe, true, true,
								dyes.stream().map(color -> shapeless(target, color)).toList());
					}
				}
				case ImbueRecipe imbue -> {
					for (Item source : List.of(Items.LINGERING_POTION, Items.SPLASH_POTION, Items.POTION)) {
						List<List<ItemStack>> variants = new ArrayList<>();
						for (Holder<Potion> potion : registries.lookupOrThrow(Registries.POTION).listElements().toList()) {
							variants.add(surrounded(new ItemStack(Items.ARROW), PotionContents.createItemStack(source, potion)));
						}
						if (variants.stream().anyMatch(grid -> matches(recipe, grid))) {
							variants(id, recipe, false, true, variants);
							break;
						}
					}
				}
				case DecoratedPotRecipe pot -> {
					ItemStack brick = new ItemStack(Items.BRICK);
					List<List<ItemStack>> variants = new ArrayList<>();
					variants.add(pot(brick, brick));
					for (Item sherd : tagItems(ItemTags.DECORATED_POT_SHERDS)) variants.add(pot(brick, new ItemStack(sherd)));
					variants(id, recipe, false, true, variants);
				}
				case BookCloningRecipe cloning -> {
					ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
					book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Book"),
							"Author", 0, List.of(Filterable.passThrough(Component.literal("Page"))), true));
					List<List<ItemStack>> variants = new ArrayList<>();
					for (int copies : new int[]{1, 8}) {
						List<ItemStack> grid = grid();
						grid.set(0, book);
						for (int copy = 1; copy <= copies; copy++) grid.set(copy, new ItemStack(Items.WRITABLE_BOOK));
						variants.add(grid);
					}
					for (List<ItemStack> grid : variants) variants(id + "/" + count(grid), recipe, true, true, List.of(grid));
				}
				case MapExtendingRecipe extending -> {
					// matches() reads the map's saved data from the level, so only assemble() can run on a sample map.
					ItemStack map = new ItemStack(Items.FILLED_MAP);
					map.set(DataComponents.MAP_ID, new MapId(0));
					variants(id, recipe, false, false, List.of(surrounded(new ItemStack(Items.PAPER), map)));
				}
				case FireworkRocketRecipe rocket -> {
					for (int gunpowder = 1; gunpowder <= 3; gunpowder++) {
						List<ItemStack> grid = grid();
						grid.set(0, new ItemStack(Items.PAPER));
						for (int index = 1; index <= gunpowder; index++) grid.set(index, new ItemStack(Items.GUNPOWDER));
						variants(id + "/flight_" + gunpowder, recipe, true, true, List.of(grid));
					}
					variants(id + "/star", recipe, true, true, dyes.stream()
							.map(dye -> shapeless(new ItemStack(Items.PAPER), new ItemStack(Items.GUNPOWDER),
									star(dye.get(DataComponents.DYE))))
							.toList());
				}
				case FireworkStarRecipe star -> {
					ItemStack gunpowder = new ItemStack(Items.GUNPOWDER);
					variants(id + "/color", recipe, true, true, dyes.stream().map(color -> shapeless(gunpowder, color)).toList());
					ItemStack red = dye(DyeColor.RED);
					for (Item shape : List.of(Items.FIRE_CHARGE, Items.GOLD_NUGGET, Items.CREEPER_HEAD, Items.FEATHER,
							Items.DIAMOND, Items.GLOWSTONE_DUST)) {
						variants(id + "/" + key(shape), recipe, true, true, List.of(shapeless(gunpowder, red, new ItemStack(shape))));
					}
				}
				case FireworkStarFadeRecipe fade -> {
					ItemStack star = star(DyeColor.RED);
					variants(id, recipe, true, true, dyes.stream().map(color -> shapeless(star, color)).toList());
				}
				case BannerDuplicateRecipe duplicate -> {
					List<List<ItemStack>> variants = new ArrayList<>();
					for (DyeColor color : DyeColor.values()) {
						Item banner = banner(color);
						if (banner == null) continue;
						variants.add(shapeless(patterned(banner, color), new ItemStack(banner)));
					}
					variants(id, recipe, true, true, variants);
				}
				case ShieldDecorationRecipe shield -> {
					List<List<ItemStack>> variants = new ArrayList<>();
					for (DyeColor color : DyeColor.values()) {
						Item banner = banner(color);
						if (banner != null) variants.add(shapeless(patterned(banner, color), new ItemStack(Items.SHIELD)));
					}
					variants(id, recipe, true, true, variants);
				}
				case RepairItemRecipe repair -> {
					for (Item item : items) {
						ItemStack stack = new ItemStack(item);
						if (!stack.isDamageableItem() || stack.getMaxStackSize() != 1) continue;
						stack.setDamageValue(stack.getMaxDamage() * 3 / 4);
						variants(id + "/" + key(item), recipe, true, true, List.of(shapeless(stack, stack.copy())));
					}
				}
				default -> {
				}
			}
		}

		private boolean matches(CraftingRecipe recipe, List<ItemStack> grid) {
			try {
				return recipe.matches(CraftingInput.of(3, 3, grid), level);
			} catch (RuntimeException error) {
				return false;
			}
		}

		/**
		 * Builds one viewer recipe from aligned sample grids. Every grid must place its items in the same cells;
		 * grids that the recipe rejects are dropped.
		 */
		private void variants(String id, CraftingRecipe recipe, boolean shapeless, boolean checkMatches,
				List<List<ItemStack>> grids) {
			List<List<ItemStack>> inputs = new ArrayList<>();
			List<ItemStack> outputs = new ArrayList<>();
			ViewerSnapshot.Use[] uses = new ViewerSnapshot.Use[GRID];
			java.util.Arrays.fill(uses, ViewerSnapshot.Use.DEFAULT);
			for (List<ItemStack> grid : grids) {
				CraftingInput.Positioned positioned = CraftingInput.ofPositioned(3, 3, grid);
				CraftingInput input = positioned.input();
				if (checkMatches && !recipe.matches(input, level)) continue;
				ItemStack output = recipe.assemble(input);
				if (output.isEmpty()) continue;
				if (!inputs.isEmpty() && !sameShape(inputs.getFirst(), grid)) continue;
				NonNullList<ItemStack> remainders = recipe.getRemainingItems(input);
				for (int cell = 0; cell < GRID; cell++) {
					ItemStack ingredient = grid.get(cell);
					int column = cell % 3 - positioned.left();
					int row = cell / 3 - positioned.top();
					int index = row * input.width() + column;
					if (ingredient.isEmpty() || column < 0 || row < 0 || index >= remainders.size()) continue;
					if (remainders.get(index).is(ingredient.getItem())) uses[cell] = ViewerSnapshot.Use.KEEP;
				}
				inputs.add(grid);
				outputs.add(output);
			}
			if (inputs.isEmpty()) return;
			List<ItemStack> first = inputs.getFirst();
			int minX = 3, minY = 3, maxX = -1, maxY = -1;
			for (int cell = 0; cell < GRID; cell++) {
				if (first.get(cell).isEmpty()) continue;
				minX = Math.min(minX, cell % 3);
				minY = Math.min(minY, cell / 3);
				maxX = Math.max(maxX, cell % 3);
				maxY = Math.max(maxY, cell / 3);
			}
			List<ViewerSnapshot.Slot> slots = new ArrayList<>();
			for (int y = minY; y <= maxY; y++) {
				for (int x = minX; x <= maxX; x++) {
					int cell = y * 3 + x;
					if (first.get(cell).isEmpty()) {
						if (!shapeless) slots.add(ViewerSnapshot.Slot.EMPTY);
						continue;
					}
					int finalCell = cell;
					slots.add(slot(inputs.stream().map(grid -> grid.get(finalCell)).toList(), uses[cell]));
				}
			}
			builder.recipe(new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.CRAFTING,
					shapeless ? 0 : maxX - minX + 1, shapeless ? 0 : maxY - minY + 1, slots,
					List.of(slot(outputs, ViewerSnapshot.Use.DEFAULT)), 0, 0.0F, ""));
		}

		private ItemStack dye(DyeColor color) {
			for (ItemStack dye : dyes) if (dye.get(DataComponents.DYE) == color) return dye;
			return ItemStack.EMPTY;
		}

		private Item banner(DyeColor color) {
			for (Item item : items) {
				if (item instanceof BannerItem banner && banner.getColor() == color) return item;
			}
			return null;
		}

		private ItemStack patterned(Item banner, DyeColor color) {
			ItemStack stack = new ItemStack(banner);
			var patterns = registries.lookupOrThrow(Registries.BANNER_PATTERN).listElements().toList();
			if (patterns.isEmpty()) return stack;
			Holder<BannerPattern> pattern = patterns.stream()
					.filter(holder -> holder.getRegisteredName().endsWith("stripe_bottom")).findFirst()
					.map(holder -> (Holder<BannerPattern>) holder).orElse(patterns.getFirst());
			DyeColor layer = color == DyeColor.BLACK ? DyeColor.WHITE : DyeColor.BLACK;
			stack.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers.Builder().add(pattern, layer).build());
			return stack;
		}

		ItemStack star(DyeColor color) {
			ItemStack star = new ItemStack(Items.FIREWORK_STAR);
			star.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL,
					IntList.of(color.getFireworkColor()), IntList.of(), false, false));
			return star;
		}

		private List<Item> tagItems(net.minecraft.tags.TagKey<Item> tag) {
			List<Item> tagged = new ArrayList<>();
			for (Item item : items) if (new ItemStack(item).is(tag)) tagged.add(item);
			return tagged;
		}
	}

	private static ViewerSnapshot.Slot slot(List<ItemStack> stacks, ViewerSnapshot.Use use) {
		boolean same = stacks.stream().allMatch(stack -> ItemStack.matches(stack, stacks.getFirst()));
		List<ItemStack> shown = same ? List.of(stacks.getFirst()) : stacks;
		return new ViewerSnapshot.Slot("", shown, Math.max(1, stacks.getFirst().getCount()), use);
	}

	private static boolean sameShape(List<ItemStack> left, List<ItemStack> right) {
		for (int cell = 0; cell < GRID; cell++) {
			if (left.get(cell).isEmpty() != right.get(cell).isEmpty()) return false;
		}
		return true;
	}

	private static List<ItemStack> grid() {
		List<ItemStack> grid = new ArrayList<>(GRID);
		for (int cell = 0; cell < GRID; cell++) grid.add(ItemStack.EMPTY);
		return grid;
	}

	private static List<ItemStack> shapeless(ItemStack... stacks) {
		List<ItemStack> grid = grid();
		for (int index = 0; index < stacks.length; index++) grid.set(index, stacks[index].copyWithCount(1));
		return grid;
	}

	private static List<ItemStack> surrounded(ItemStack outer, ItemStack center) {
		List<ItemStack> grid = grid();
		for (int cell = 0; cell < GRID; cell++) grid.set(cell, cell == 4 ? center.copyWithCount(1) : outer.copyWithCount(1));
		return grid;
	}

	private static List<ItemStack> pot(ItemStack side, ItemStack front) {
		List<ItemStack> grid = grid();
		grid.set(1, side.copy());
		grid.set(3, side.copy());
		grid.set(5, side.copy());
		grid.set(7, front.copy());
		return grid;
	}

	private static int count(List<ItemStack> grid) {
		int count = 0;
		for (ItemStack stack : grid) if (!stack.isEmpty()) count++;
		return count;
	}

	private static String key(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).getPath();
	}
}
