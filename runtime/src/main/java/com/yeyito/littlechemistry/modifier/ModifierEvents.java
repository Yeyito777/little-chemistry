package com.yeyito.littlechemistry.modifier;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Moments a host may roll modifiers in. Loot (chests, fishing, mob drops) is Fabric's
 * {@code LootTableEvents.MODIFY_DROPS}.
 */
public final class ModifierEvents {
	private ModifierEvents() {
	}

	/** A mob finished spawning ({@code Mob.finalizeSpawn}): natural, structure, spawner, egg, command, breeding... */
	@FunctionalInterface
	public interface MobSpawned {
		void spawned(Mob mob, ServerLevel level, DifficultyInstance difficulty, EntitySpawnReason reason);
	}

	/** A player took a crafted or smelted result (also shift-click crafting). Server thread. */
	@FunctionalInterface
	public interface ItemCrafted {
		void crafted(ItemStack stack, Player player);
	}

	public static final Event<MobSpawned> MOB_SPAWNED = EventFactory.createArrayBacked(MobSpawned.class,
			listeners -> (mob, level, difficulty, reason) -> {
				for (MobSpawned listener : listeners) listener.spawned(mob, level, difficulty, reason);
			});

	public static final Event<ItemCrafted> ITEM_CRAFTED = EventFactory.createArrayBacked(ItemCrafted.class,
			listeners -> (stack, player) -> {
				for (ItemCrafted listener : listeners) listener.crafted(stack, player);
			});
}
