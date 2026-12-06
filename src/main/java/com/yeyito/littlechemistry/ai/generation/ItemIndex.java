package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.crafting.RecipeOutputs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code reference/ITEMS.txt}: every item a recipe may give as an existing result, one per line as
 * {@code id<TAB>name<TAB>source}. Registered items (vanilla and other mods) come first, then this world's generated
 * content at the moment the job starts.
 */
final class ItemIndex {
	static final String PATH = "reference/ITEMS.txt";
	private static volatile String registered;

	private ItemIndex() {
	}

	static void write(Path jobRoot) throws IOException {
		StringBuilder text = new StringBuilder("# id\tname\tsource (give one with {\"kind\":\"existing\",\"id\":\"<id>\",...})\n");
		text.append(registered());
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			String kind = definition.workstation() != null ? "workstation" : definition.type().serializedName();
			text.append(LittleChemistry.MOD_ID).append(':').append(definition.name()).append('\t')
					.append(definition.displayName()).append("\tgenerated ").append(kind)
					.append(" (existing/)\n");
		}
		Path file = jobRoot.resolve(PATH);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}

	private static String registered() {
		String cached = registered;
		if (cached != null) return cached;
		List<String> lines = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (id == null || !RecipeOutputs.isGivable(id)) continue;
			String name;
			try {
				name = new ItemStack(item).getHoverName().getString();
			} catch (RuntimeException unnamed) {
				name = id.getPath();
			}
			lines.add(id + "\t" + name + "\t" + (id.getNamespace().equals("minecraft") ? "vanilla" : id.getNamespace()));
		}
		lines.sort(null);
		cached = String.join("\n", lines) + "\n";
		registered = cached;
		return cached;
	}
}
