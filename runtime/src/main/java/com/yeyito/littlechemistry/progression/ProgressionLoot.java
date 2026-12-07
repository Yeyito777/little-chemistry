package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.progression.mixin.UniformContainerBaseAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Invented loot, applied at roll time to whatever loot table is being rolled, so it is live: no data pack reload, and
 * deleting the invention removes it from the next roll. Costs one map lookup per roll when nothing matches.
 */
public final class ProgressionLoot {
	private static final Map<List<LootPool>, Integer> TOTAL_WEIGHTS = new WeakHashMap<>();

	private ProgressionLoot() {
	}

	/** Before the table's pools: single-pick tables may give the invented item instead. True cancels the roll. */
	public static boolean replace(String tableId, List<LootPool> pools, LootContext context, Consumer<ItemStack> output) {
		ProgressionIndex index = ProgressionIndex.current();
		if (!index.hasLoot() || !DynamicLoot.singlePick(tableId)) return false;
		for (ProgressionIndex.LootEntry entry : index.loot(tableId)) {
			DynamicLoot loot = entry.loot();
			if (!applies(loot, context)) continue;
			float chance = loot.weight() > 0 ? loot.weight() / (float) (loot.weight() + totalWeight(pools)) : loot.chance();
			if (context.getRandom().nextFloat() >= chance) continue;
			ItemStack stack = roll(entry, context);
			if (stack.isEmpty()) continue;
			output.accept(stack);
			return true;
		}
		return false;
	}

	/** After the table's pools: multi-item tables get each matching entry with its chance. */
	public static void add(String tableId, LootContext context, Consumer<ItemStack> output) {
		ProgressionIndex index = ProgressionIndex.current();
		if (!index.hasLoot() || DynamicLoot.singlePick(tableId)) return;
		for (ProgressionIndex.LootEntry entry : index.loot(tableId)) {
			DynamicLoot loot = entry.loot();
			if (!applies(loot, context) || context.getRandom().nextFloat() >= loot.chance()) continue;
			ItemStack stack = roll(entry, context);
			if (!stack.isEmpty()) output.accept(stack);
		}
	}

	private static ItemStack roll(ProgressionIndex.LootEntry entry, LootContext context) {
		DynamicLoot loot = entry.loot();
		int count = Mth.nextInt(context.getRandom(), loot.min(), loot.max());
		if (loot.lootingBonus() > 0) {
			LivingEntity attacker = context.getOptional(LootContextParams.ATTACKING_ENTITY) instanceof LivingEntity living ? living : null;
			if (attacker != null) {
				Holder<net.minecraft.world.item.enchantment.Enchantment> looting = context.getLevel().registryAccess()
						.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
				int level = EnchantmentHelper.getEnchantmentLevel(looting, attacker);
				if (level > 0) count += context.getRandom().nextInt(level * loot.lootingBonus() + 1);
			}
		}
		ItemStack stack = ProgressionRefs.stack(loot.item(), entry.owner(), 1);
		if (stack.isEmpty()) return stack;
		stack.setCount(count);
		return stack;
	}

	static boolean applies(DynamicLoot loot, LootContext context) {
		if (loot.playerOnly() && !byPlayer(context)) return false;
		if (!loot.biomes().isEmpty()) {
			Vec3 origin = context.getOptional(LootContextParams.ORIGIN);
			if (origin == null) {
				Entity self = context.getOptional(LootContextParams.THIS_ENTITY);
				if (self == null) return false;
				origin = self.position();
			}
			Holder<Biome> biome = context.getLevel().getBiome(BlockPos.containing(origin));
			boolean any = false;
			for (String id : loot.biomes()) {
				if (biomeMatches(biome, id)) {
					any = true;
					break;
				}
			}
			if (!any) return false;
		}
		return true;
	}

	static boolean biomeMatches(Holder<Biome> biome, String id) {
		if (id.startsWith("#")) {
			Identifier tag = Identifier.tryParse(id.substring(1));
			return tag != null && biome.is(TagKey.create(Registries.BIOME, tag));
		}
		Identifier key = Identifier.tryParse(id);
		return key != null && biome.is(ResourceKey.create(Registries.BIOME, key));
	}

	private static boolean byPlayer(LootContext context) {
		return context.hasParameter(LootContextParams.LAST_DAMAGE_PLAYER)
				|| context.getOptional(LootContextParams.THIS_ENTITY) instanceof Player
				|| context.getOptional(LootContextParams.ATTACKING_ENTITY) instanceof Player;
	}

	/** The summed weights of the first pool's entries (single-pick tables roll one entry from it). */
	static synchronized int totalWeight(List<LootPool> pools) {
		return TOTAL_WEIGHTS.computeIfAbsent(pools, ignored -> {
			if (pools.isEmpty()) return 100;
			int total = 0;
			for (LootPoolEntryContainer container : pools.get(0).entries) {
				if (container instanceof UniformContainerBaseAccessor weighted) total += Math.max(0, weighted.littlechemistry$weight());
			}
			return total <= 0 ? 100 : total;
		});
	}
}
