package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.viewer.ViewerKeys;
import com.yeyito.littlechemistry.viewer.ViewerSearch;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Every ingredient the overlay can show: all creative-tab stacks, including every generated content stack. */
public final class IngredientList {
	private static List<Entry> entries = List.of();
	private static List<DynamicContentDefinition> builtForCatalog;
	private static boolean built;
	private static String filteredQuery;
	private static List<Entry> filtered = List.of();
	private static final Map<String, String> MOD_NAMES = new HashMap<>();

	private IngredientList() {
	}

	public record Entry(ItemStack stack, ViewerSearch.Entry search) {
	}

	static void invalidate() {
		built = false;
		entries = List.of();
		filteredQuery = null;
	}

	public static List<Entry> entries() {
		Minecraft minecraft = Minecraft.getInstance();
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (!built || catalog != builtForCatalog) {
			if (minecraft.level == null || minecraft.player == null) return List.of();
			builtForCatalog = catalog;
			built = true;
			entries = build(minecraft);
			filteredQuery = null;
		}
		return entries;
	}

	public static List<Entry> filtered(String query) {
		List<Entry> all = entries();
		if (query.equals(filteredQuery) && filtered != null) return filtered;
		Predicate<ViewerSearch.Entry> predicate = ViewerSearch.compile(query);
		filtered = all.stream().filter(entry -> predicate.test(entry.search())).toList();
		filteredQuery = query;
		return filtered;
	}

	private static List<Entry> build(Minecraft minecraft) {
		var registries = minecraft.level.registryAccess();
		if (CreativeModeTabs.tryRebuildTabContents(minecraft.level.enabledFeatures(),
				minecraft.player.canUseGameMasterBlocks(), registries) && minecraft.getConnection() != null) {
			// Rebuilding here consumes the creative screen's own rebuild, so refresh its search index the same way.
			List<ItemStack> searchItems = List.copyOf(CreativeModeTabs.searchTab().getDisplayItems());
			minecraft.getConnection().searchTrees().updateCreativeTooltips(registries, searchItems);
			minecraft.getConnection().searchTrees().updateCreativeTags(searchItems);
		}
		List<Entry> result = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
			if (tab.getType() != CreativeModeTab.Type.CATEGORY) continue;
			for (ItemStack stack : tab.getDisplayItems()) add(minecraft, result, seen, stack);
		}
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			add(minecraft, result, seen, DynamicContentObjects.createStack(definition));
		}
		return List.copyOf(result);
	}

	private static void add(Minecraft minecraft, List<Entry> result, Set<String> seen, ItemStack stack) {
		if (stack.isEmpty()) return;
		ItemStack copy = stack.copyWithCount(1);
		String identity = ViewerKeys.key(copy) + "|" + copy.getComponentsPatch().hashCode();
		if (!seen.add(identity)) return;
		String contentName = ViewerKeys.contentName(copy);
		String namespace = contentName != null ? LittleChemistry.MOD_ID
				: BuiltInRegistries.ITEM.getKey(copy.getItem()).getNamespace();
		DynamicContentDefinition definition = contentName == null ? null : DynamicContentCatalog.find(contentName);
		Tooltip tooltip = new Tooltip(minecraft, copy, definition);
		result.add(new Entry(copy, new ViewerSearch.Entry(copy.getHoverName().getString(), namespace,
				modName(namespace), tooltip::text)));
	}

	public static String modName(String namespace) {
		return MOD_NAMES.computeIfAbsent(namespace, id -> FabricLoader.getInstance().getModContainer(id)
				.map(container -> container.getMetadata().getName())
				.orElse(id.equals("minecraft") ? "Minecraft" : id));
	}

	public static String modNameOf(ItemStack stack) {
		if (ViewerKeys.contentName(stack) != null) return modName(LittleChemistry.MOD_ID);
		return modName(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
	}

	private static final class Tooltip {
		private final Minecraft minecraft;
		private final ItemStack stack;
		private final DynamicContentDefinition definition;
		private String text;

		Tooltip(Minecraft minecraft, ItemStack stack, DynamicContentDefinition definition) {
			this.minecraft = minecraft;
			this.stack = stack;
			this.definition = definition;
		}

		String text() {
			if (text == null) {
				String lines;
				try {
					lines = Screen.getTooltipFromItem(minecraft, stack).stream().map(Component::getString)
							.collect(Collectors.joining("\n"));
				} catch (RuntimeException error) {
					lines = "";
				}
				text = definition == null ? lines : lines + "\n" + definition.description();
			}
			return text;
		}
	}
}
