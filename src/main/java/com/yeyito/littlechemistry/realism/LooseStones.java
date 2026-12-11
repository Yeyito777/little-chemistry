package com.yeyito.littlechemistry.realism;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.Set;

/**
 * The bare-hands start that works on any surface: digging grass, dirt or sand sometimes turns up a loose stone, and
 * two knapped together make a stone blade (a knife and a saw), so no player is stuck waiting to find gravel for
 * flint. Only blocks a player breaks drop them, never explosions.
 */
public final class LooseStones {
	/** Chance per block broken: about 10 blocks dug for the two stones of a first blade. */
	static final float CHANCE = 0.2F;

	/** Block loot tables that can turn up a stone: the surface of every overworld biome a player spawns on. */
	static final Set<String> SOURCES = Set.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol",
			"mycelium", "dirt_path", "farmland", "mud", "sand", "red_sand");

	private LooseStones() {
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			Identifier id = table.unwrapKey().map(key -> key.identifier()).orElse(null);
			if (id == null || !drops(id, context)) return;
			drops.add(new ItemStack(HandTools.LOOSE_STONE));
		});
	}

	private static boolean drops(Identifier table, LootContext context) {
		if (!table.getNamespace().equals("minecraft") || !table.getPath().startsWith("blocks/")
				|| !SOURCES.contains(table.getPath().substring("blocks/".length()))) {
			return false;
		}
		if (!context.hasParameter(LootContextParams.BLOCK_STATE)
				|| context.hasParameter(LootContextParams.EXPLOSION_RADIUS)) {
			return false;
		}
		Entity breaker = context.getOptional(LootContextParams.THIS_ENTITY);
		return breaker instanceof Player && context.getRandom().nextFloat() < CHANCE;
	}
}
