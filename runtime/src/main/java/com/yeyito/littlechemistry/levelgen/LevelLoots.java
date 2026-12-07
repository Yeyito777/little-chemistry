package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/** Loot of level containers: vanilla loot tables by id, or {@link LevelLoot} rolled from the seed and position. */
final class LevelLoots {
	private LevelLoots() {
	}

	static ResourceKey<LootTable> table(String id) {
		Identifier parsed = id == null ? null : Identifier.tryParse(id.strip());
		if (parsed == null) throw new IllegalArgumentException("Invalid loot table id " + id);
		return ResourceKey.create(Registries.LOOT_TABLE, parsed);
	}

	/** Throws for a malformed id or (with a running server) a loot table that does not exist. */
	static void checkTable(String id) {
		ResourceKey<LootTable> key = table(id);
		var server = LevelHost.server();
		if (server != null && server.reloadableRegistries().lookup().lookup(Registries.LOOT_TABLE)
				.flatMap(lookup -> lookup.get(key)).isEmpty()) {
			throw new IllegalArgumentException("No loot table " + id + " (e.g. minecraft:chests/simple_dungeon)");
		}
	}

	static void checkItems(LevelLoot loot) {
		for (LevelLoot.Entry entry : loot.entries) item(entry.item(), null);
	}

	static ItemStack item(String reference, @Nullable DynamicContentDefinition owner) {
		if (reference.equals("self")) {
			if (owner == null) return ItemStack.EMPTY; // verifying: the result is not committed yet
			return DynamicContentObjects.createStack(owner);
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = DynamicContentCatalog.find(reference.substring("content:".length()));
			if (target == null) throw new IllegalArgumentException("Loot item " + reference + ": no such generated content");
			return DynamicContentObjects.createStack(target);
		}
		return new ItemStack(WorldgenRefs.item(reference));
	}

	/** Rolls {@code loot} into {@code container}; {@code hash} seeds the rolls (seed and position). */
	static void fill(Container container, LevelLoot loot, long hash, @Nullable DynamicContentDefinition owner) {
		int size = container.getContainerSize();
		if (size <= 0) return;
		boolean[] used = new boolean[size];
		int index = 0;
		for (LevelLoot.Entry entry : loot.entries) {
			long roll = LevelNoise.mix(hash + index++ * 0x9E3779B97F4A7C15L);
			if (LevelNoise.unit(roll) >= entry.chance()) continue;
			int count = entry.min() + (int) Long.remainderUnsigned(LevelNoise.mix(roll), entry.max() - entry.min() + 1L);
			ItemStack stack = item(entry.item(), owner);
			if (stack.isEmpty()) continue;
			stack.setCount(Math.min(count, stack.getMaxStackSize()));
			int slot = (int) Long.remainderUnsigned(LevelNoise.mix(roll ^ 0x51L), size);
			for (int probe = 0; probe < size && used[slot]; probe++) slot = (slot + 1) % size;
			if (used[slot]) return;
			used[slot] = true;
			container.setItem(slot, stack);
		}
	}
}
