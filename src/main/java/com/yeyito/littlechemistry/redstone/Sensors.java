package com.yeyito.littlechemistry.redstone;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.trait.DynamicTraits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;

/**
 * Detection helpers for sensor blocks: what is in an area (entities, dropped items, fluids, anything with a trait),
 * light, weather, time, and incoming redstone. Pair with {@link #signal} to turn a count into redstone power and with
 * {@link RedstoneParts#every} to scan every few ticks instead of every tick. Radii are capped at 16 blocks (8 for block
 * scans).
 *
 * <p>Filters name what to look for: {@code "any"}, {@code "player"}, {@code "hostile"}, {@code "passive"},
 * {@code "item"} (dropped items), {@code "living"}, an id ({@code "minecraft:zombie"}, {@code "minecraft:diamond"},
 * {@code "minecraft:water"}), an invention ({@code "little_chemistry:pyrite_crystal"}), or a trait
 * ({@code "trait:magnetic"}).</p>
 */
public final class Sensors {
	public static final double MAX_RADIUS = 16;
	public static final int MAX_BLOCK_RADIUS = 8;

	private Sensors() {
	}

	/** Entities (mobs, players, dropped items, vehicles) within {@code radius} of the block centre matching {@code filter}. */
	public static List<Entity> entityList(ServerLevel level, BlockPos position, double radius, String filter) {
		Vec3 center = Vec3.atCenterOf(position);
		double reach = Math.min(Math.max(0, radius), MAX_RADIUS);
		Predicate<Entity> matches = entityFilter(filter);
		return level.getEntities((Entity) null, new AABB(center, center).inflate(reach),
				entity -> entity.isAlive() && entity.position().distanceTo(center) <= reach && matches.test(entity));
	}

	public static int entities(ServerLevel level, BlockPos position, double radius, String filter) {
		return entityList(level, position, radius, filter).size();
	}

	/** Total count of dropped items (stack sizes added) within {@code radius} matching an item filter. */
	public static int items(ServerLevel level, BlockPos position, double radius, String filter) {
		Predicate<ItemStack> matches = itemFilter(filter);
		int count = 0;
		for (Entity entity : entityList(level, position, radius, "item")) {
			ItemStack stack = ((ItemEntity) entity).getItem();
			if (matches.test(stack)) count += stack.getCount();
		}
		return count;
	}

	/** Fluid blocks (sources and flowing) within {@code radius} (at most 8) matching a fluid filter. */
	public static int fluids(ServerLevel level, BlockPos position, int radius, String filter) {
		int reach = Math.min(Math.max(0, radius), MAX_BLOCK_RADIUS);
		int count = 0;
		for (BlockPos cursor : BlockPos.betweenClosed(position.offset(-reach, -reach, -reach),
				position.offset(reach, reach, reach))) {
			if (!level.isLoaded(cursor)) continue;
			FluidState fluid = level.getFluidState(cursor);
			if (!fluid.isEmpty() && fluidMatches(fluid, filter)) count++;
		}
		return count;
	}

	/** Blocks, fluids, and entities (dropped items included) with {@code trait} within {@code radius} (at most 8). */
	public static int traitCount(ServerLevel level, BlockPos position, int radius, String trait) {
		int reach = Math.min(Math.max(0, radius), MAX_BLOCK_RADIUS);
		return traitBlocks(level, position, reach, trait).size() + entities(level, position, reach, "trait:" + trait);
	}

	/** Positions of blocks (or fluids) with {@code trait} within {@code radius} (at most 8), nearest first. */
	public static List<BlockPos> traitBlocks(ServerLevel level, BlockPos position, int radius, String trait) {
		return DynamicTraits.blocksWith(level, position, radius, trait);
	}

	/** Entities with {@code trait} within {@code radius}. */
	public static List<Entity> traitEntities(ServerLevel level, BlockPos position, double radius, String trait) {
		return entityList(level, position, radius, "trait:" + trait);
	}

	/** Dropped items with {@code trait} within {@code radius}, counted by stack size. */
	public static int traitItems(ServerLevel level, BlockPos position, double radius, String trait) {
		return items(level, position, radius, "trait:" + trait);
	}

	/** Light at the block (0-15): the brighter of block light and sky light (sky light dims at night). */
	public static int light(ServerLevel level, BlockPos position) {
		return level.getMaxLocalRawBrightness(position);
	}

	public static int blockLight(ServerLevel level, BlockPos position) {
		return level.getBrightness(LightLayer.BLOCK, position);
	}

	public static int skyLight(ServerLevel level, BlockPos position) {
		return level.getBrightness(LightLayer.SKY, position);
	}

	/** 0 clear, 1 raining (or snowing), 2 thunderstorm, for the world. */
	public static int weather(ServerLevel level) {
		return level.isThundering() ? 2 : level.isRaining() ? 1 : 0;
	}

	/** Rain is falling on this exact spot (open sky, a biome where it rains). */
	public static boolean rainingAt(ServerLevel level, BlockPos position) {
		return level.isRainingAt(position);
	}

	/** Snow is falling on this spot. */
	public static boolean snowingAt(ServerLevel level, BlockPos position) {
		return level.isRaining() && level.canSeeSky(position)
				&& level.getBiome(position).value().coldEnoughToSnow(position, level.getSeaLevel());
	}

	public static boolean day(ServerLevel level) {
		return level.isBrightOutside();
	}

	/** Strongest redstone power reaching this block from any neighbour. */
	public static int redstoneIn(ServerLevel level, BlockPos position) {
		return level.getBestNeighborSignal(position);
	}

	/** Redstone power reaching this block from the neighbour on side {@code from}. */
	public static int redstoneIn(ServerLevel level, BlockPos position, Direction from) {
		return level.getSignal(position.relative(from), from);
	}

	/** Scales an amount to redstone power: 0 for nothing, 15 at {@code full} or more, at least 1 for any amount. */
	public static int signal(double amount, double full) {
		if (!(amount > 0) || !(full > 0)) return 0;
		return (int) Math.max(1, Math.min(15, Math.round(15 * amount / full)));
	}

	static Predicate<Entity> entityFilter(String filter) {
		String value = filter == null ? "any" : filter;
		if (value.startsWith("trait:")) {
			String trait = value.substring("trait:".length());
			return entity -> DynamicTraits.has(entity, trait);
		}
		return switch (value) {
			case "any" -> entity -> true;
			case "player" -> entity -> entity instanceof Player player && !player.isSpectator();
			case "hostile" -> entity -> entity instanceof Enemy;
			case "passive" -> entity -> entity instanceof LivingEntity && !(entity instanceof Enemy)
					&& !(entity instanceof Player) && entity.getType().getCategory() != MobCategory.MISC;
			case "living" -> entity -> entity instanceof LivingEntity;
			case "item" -> entity -> entity instanceof ItemEntity;
			default -> entity -> entityId(entity).equals(value)
					|| entity instanceof ItemEntity item && itemFilter(value).test(item.getItem());
		};
	}

	static Predicate<ItemStack> itemFilter(String filter) {
		String value = filter == null ? "any" : filter;
		if (value.equals("any") || value.equals("item")) return stack -> true;
		if (value.startsWith("trait:")) {
			String trait = value.substring("trait:".length());
			return stack -> DynamicTraits.has(stack, trait);
		}
		return stack -> itemId(stack).equals(value);
	}

	private static String entityId(Entity entity) {
		if (entity instanceof DynamicCarrierEntity carrier && carrier.contentId() != null) {
			return carrier.contentId().toString();
		}
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
	}

	private static String itemId(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) return "little_chemistry:" + definition.name();
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static boolean fluidMatches(FluidState fluid, String filter) {
		if (filter == null || filter.equals("any")) return true;
		if (filter.startsWith("trait:")) return DynamicTraits.of(fluid).has(filter.substring("trait:".length()));
		DynamicContentDefinition definition = com.yeyito.littlechemistry.fluid.DynamicFluids.definition(fluid);
		if (definition != null) return filter.equals("little_chemistry:" + definition.name());
		String id = BuiltInRegistries.FLUID.getKey(fluid.getType()).toString();
		return id.equals(filter) || id.equals(filter.replace(":", ":flowing_"));
	}
}
