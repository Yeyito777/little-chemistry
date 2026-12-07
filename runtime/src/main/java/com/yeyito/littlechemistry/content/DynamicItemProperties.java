package com.yeyito.littlechemistry.content;

import net.minecraft.world.item.Rarity;

public record DynamicItemProperties(
		DynamicItemType itemType,
		DynamicHeldType heldType,
		int maxStack,
		Rarity rarity,
		boolean foil,
		int enchantability,
		double reach,
		DynamicTool tool,
		DynamicBreakingPower breakingPower,
		float breakingSpeed,
		double attackDamage,
		double attackSpeed,
		int durability,
		int damagePerBlock,
		int damagePerAttack,
		DynamicFoodProperties food,
		DynamicPlacementProperties placement,
		DynamicCraftingUse craftingUse,
		int fuelBurnTicks,
		DynamicProjectileWeaponSpec projectileWeapon
) {
	/** Furnace fields store their remaining burn duration as a signed short in world data. */
	public static final int MAX_FUEL_BURN_TICKS = Short.MAX_VALUE;
	public static final DynamicItemProperties DEFAULT = ordinary(64, Rarity.COMMON, false, 0, 0.0);
	/** Vanilla's own ceiling for a stack. */
	public static final int MAX_STACK = 99;

	/** Compatibility constructor for definitions predating selectable native/custom projectile mechanics. */
	public DynamicItemProperties(DynamicItemType itemType, DynamicHeldType heldType, int maxStack, Rarity rarity,
			boolean foil, int enchantability, double reach, DynamicTool tool, DynamicBreakingPower breakingPower,
			float breakingSpeed, double attackDamage, double attackSpeed, int durability, int damagePerBlock,
			int damagePerAttack, DynamicFoodProperties food, DynamicPlacementProperties placement,
			DynamicCraftingUse craftingUse, int fuelBurnTicks) {
		this(itemType, heldType, maxStack, rarity, foil, enchantability, reach, tool, breakingPower,
				breakingSpeed, attackDamage, attackSpeed, durability, damagePerBlock, damagePerAttack,
				food, placement, craftingUse, fuelBurnTicks, null);
	}

	/** Compatibility constructor for definitions predating reusable crafting ingredients. */
	public DynamicItemProperties(DynamicItemType itemType, DynamicHeldType heldType, int maxStack, Rarity rarity,
			boolean foil, int enchantability, double reach, DynamicTool tool, DynamicBreakingPower breakingPower,
			float breakingSpeed, double attackDamage, double attackSpeed, int durability, int damagePerBlock,
			int damagePerAttack, DynamicFoodProperties food, DynamicPlacementProperties placement) {
		this(itemType, heldType, maxStack, rarity, foil, enchantability, reach, tool, breakingPower,
				breakingSpeed, attackDamage, attackSpeed, durability, damagePerBlock, damagePerAttack,
				food, placement, DynamicCraftingUse.CONSUME, 0);
	}

	/** Compatibility constructor for definitions predating per-stack furnace fuel durations. */
	public DynamicItemProperties(DynamicItemType itemType, DynamicHeldType heldType, int maxStack, Rarity rarity,
			boolean foil, int enchantability, double reach, DynamicTool tool, DynamicBreakingPower breakingPower,
			float breakingSpeed, double attackDamage, double attackSpeed, int durability, int damagePerBlock,
			int damagePerAttack, DynamicFoodProperties food, DynamicPlacementProperties placement,
			DynamicCraftingUse craftingUse) {
		this(itemType, heldType, maxStack, rarity, foil, enchantability, reach, tool, breakingPower,
				breakingSpeed, attackDamage, attackSpeed, durability, damagePerBlock, damagePerAttack,
				food, placement, craftingUse, 0);
	}

	public DynamicItemProperties {
		if (itemType == null || heldType == null || rarity == null || tool == null || breakingPower == null
				|| craftingUse == null) {
			throw new IllegalArgumentException("Item type, held type, rarity, tool, breaking power, and crafting use are required");
		}
		if (maxStack < 1 || maxStack > MAX_STACK) throw new IllegalArgumentException("Item stack size must be between 1 and " + MAX_STACK);
		if (enchantability < 0 || enchantability > 255) throw new IllegalArgumentException("Enchantability must be between 0 and 255");
		if (!Double.isFinite(reach) || reach < 0.0 || reach > 16.0) throw new IllegalArgumentException("Item reach bonus must be between 0 and 16 blocks");
		if (!Float.isFinite(breakingSpeed) || breakingSpeed < 0.1F || breakingSpeed > 64.0F) throw new IllegalArgumentException("Item breaking speed must be between 0.1 and 64");
		if (!Double.isFinite(attackDamage) || attackDamage < 0.0 || attackDamage > 100.0) throw new IllegalArgumentException("Attack damage must be between 0 and 100");
		if (!Double.isFinite(attackSpeed) || attackSpeed < 0.1 || attackSpeed > 20.0) throw new IllegalArgumentException("Attack speed must be between 0.1 and 20");
		if (durability < 0 || durability > 100_000) throw new IllegalArgumentException("Durability must be between 0 and 100000");
		if (damagePerBlock < 0 || damagePerBlock > 64 || damagePerAttack < 0 || damagePerAttack > 64) {
			throw new IllegalArgumentException("Durability costs must be between 0 and 64");
		}
		if (fuelBurnTicks < 0 || fuelBurnTicks > MAX_FUEL_BURN_TICKS) {
			throw new IllegalArgumentException("Fuel burn duration must be between 0 and "
					+ MAX_FUEL_BURN_TICKS + " ticks");
		}
		if (itemType != DynamicItemType.TOOL) {
			if (tool != DynamicTool.NONE || breakingPower != DynamicBreakingPower.NONE || damagePerBlock != 0) {
				throw new IllegalArgumentException("Only tools mine: items and food cannot carry a tool category, "
						+ "breaking power, or per-block wear (a weapon that does not mine is an ordinary item with attack "
						+ "damage/speed)");
			}
			// Weapons that do not mine (daggers, clubs, whips, scythes) are ordinary maxStack-1 items with attack stats.
			boolean attack = attackDamage != 0.0 || attackSpeed != 4.0 || damagePerAttack != 0;
			if (attack && (itemType != DynamicItemType.ITEM || maxStack != 1 || heldType.isNativeProjectileWeapon())) {
				throw new IllegalArgumentException("Attack damage, attack speed, and per-attack wear need an ordinary "
						+ "(non-bow) item with maxStack 1");
			}
			if (damagePerAttack != 0 && durability == 0) {
				throw new IllegalArgumentException("Per-attack wear needs durability");
			}
			// Worn implements (fans, burnishers, cutters) wear out without being mining tools.
			if (durability != 0 && (itemType != DynamicItemType.ITEM || maxStack != 1
					|| heldType.isNativeProjectileWeapon())) {
				throw new IllegalArgumentException("Item durability requires an ordinary (non-bow) item with maxStack 1");
			}
			if (itemType == DynamicItemType.ITEM && food != null) throw new IllegalArgumentException("Ordinary items cannot carry food properties");
			if (itemType == DynamicItemType.FOOD && food == null) throw new IllegalArgumentException("Food items require food properties");
			if (itemType == DynamicItemType.FOOD && placement != null) throw new IllegalArgumentException("Food items cannot be placeable");
			if (craftingUse == DynamicCraftingUse.DAMAGE && durability == 0) {
				throw new IllegalArgumentException("Only items with durability can lose it when used in crafting");
			}
		} else {
			if (food != null || placement != null) throw new IllegalArgumentException("Tools cannot be food or placeable");
			if (tool == DynamicTool.NONE || breakingPower == DynamicBreakingPower.NONE) {
				throw new IllegalArgumentException("Tools require a tool category and breaking power");
			}
			if (maxStack != 1 || durability < 1) {
				throw new IllegalArgumentException("Tools must have maxStack 1 and positive durability");
			}
		}
		if (projectileWeapon != null) {
			if (!heldType.isNativeProjectileWeapon() || itemType != DynamicItemType.ITEM) {
				throw new IllegalArgumentException("Only bow/crossbow items may define projectile mechanics");
			}
			if (projectileWeapon.durability() > 0 && maxStack != 1) {
				throw new IllegalArgumentException("Damageable projectile weapons must have maxStack 1");
			}
		}
	}

	/** True when the item sets its own attack damage or speed (tools always do). */
	public boolean hasAttack() {
		return attackDamage != 0.0 || attackSpeed != 4.0;
	}

	public static DynamicItemProperties ordinary(int maxStack, Rarity rarity, boolean foil, int enchantability, double reach) {
		return new DynamicItemProperties(DynamicItemType.ITEM, DynamicHeldType.REGULAR,
				maxStack, rarity, foil, enchantability, reach,
				DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0, 0, 0, 0, null, null);
	}
}
