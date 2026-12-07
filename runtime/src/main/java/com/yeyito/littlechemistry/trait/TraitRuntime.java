package com.yeyito.littlechemistry.trait;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Server-scoped state of the trait system: vanilla fuel burn times resolved like a real furnace does. */
public final class TraitRuntime {
	private static volatile MinecraftServer server;
	private static volatile LootContext furnaceContext;
	private static final Map<Item, Integer> FUEL = new ConcurrentHashMap<>();

	private TraitRuntime() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			furnaceContext = null;
			FUEL.clear();
			VanillaTraits.clearItems();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			furnaceContext = null;
			FUEL.clear();
		});
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((reloaded, resources, success) -> {
			FUEL.clear();
			VanillaTraits.clearItems();
		});
	}

	/** Burn ticks of a vanilla fuel stack, 0 when unknown (on clients, or not a fuel). */
	static int vanillaFuelTicks(ItemStack stack) {
		if (!stack.has(DataComponents.COOKING_FUEL)) return 0;
		MinecraftServer current = server;
		if (current == null || !current.isSameThread()) return FUEL.getOrDefault(stack.getItem(), 0);
		return FUEL.computeIfAbsent(stack.getItem(), item -> {
			try {
				return ResolvableInt.getFromItem(new ItemStack(item), DataComponents.COOKING_FUEL, CookingFuel::burnTime,
						context(current), 0);
			} catch (RuntimeException failure) {
				return 0;
			}
		});
	}

	private static LootContext context(MinecraftServer current) {
		LootContext context = furnaceContext;
		if (context != null) return context;
		ServerLevel level = current.overworld();
		FurnaceBlockEntity furnace = new FurnaceBlockEntity(BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
		furnace.setLevel(level);
		context = new LootContext.Builder(new LootParams.Builder(level)
				.withParameter(LootContextParams.BLOCK_STATE, furnace.getBlockState())
				.withParameter(LootContextParams.BLOCK_ENTITY, furnace)
				.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(furnace.getBlockPos()))
				.withParameter(LootContextParams.CONTAINER, furnace)
				.create(LootContextParamSets.CONTAINER_PROCESS)).create(Optional.empty());
		furnaceContext = context;
		return context;
	}
}
