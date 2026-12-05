package com.yeyito.littlechemistry.trait;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicFluidTemperature;
import com.yeyito.littlechemistry.content.DynamicTool;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared traits: the world-wide vocabulary of properties (heat_source, magnetic, fuel, metal...) that lets inventions
 * from different generations work together without knowing each other. Anything can be asked: stacks, placed blocks,
 * fluids, entities, effects, and definitions. Answers combine what the content declares
 * ({@code little_chemistry:traits}), what its native properties imply (fuel burn time, food, light, a hot fluid), what
 * behavior gave one stack, block, or entity at runtime, and vanilla defaults (lava is a heat source, iron is metal and
 * magnetic). Numbers read 0 when absent and 1 when present without a value.
 */
public final class DynamicTraits {
	/** The {@code little_chemistry:traits} item component; put it on a definition with {@code builder.component}. */
	public static DataComponentType<DynamicTraitSet> COMPONENT;
	private static final String ENTITY_TAG = "trait:";
	private static final String BLOCK_KEY = "trait_";
	private static final Map<String, Effective> EFFECTIVE = new ConcurrentHashMap<>();

	private record Effective(DynamicContentDefinition definition, DynamicTraitSet traits) {
	}

	private DynamicTraits() {
	}

	public static void register() {
		COMPONENT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LittleChemistry.id("traits"),
				DataComponentType.<DynamicTraitSet>builder().persistent(DynamicTraitSet.CODEC)
						.networkSynchronized(DynamicTraitSet.STREAM_CODEC).build());
	}

	// ---- Vocabulary ----

	/** Every trait the world knows: built-in ones and those inventions have coined. */
	public static Collection<DynamicTraitDefinition> registry() {
		return DynamicTraitRegistry.all();
	}

	public static @Nullable DynamicTraitDefinition describe(String trait) {
		return DynamicTraitRegistry.find(trait);
	}

	// ---- Definitions ----

	/** What a generated definition is: its declared traits over those its native properties imply. */
	public static DynamicTraitSet of(@Nullable DynamicContentDefinition definition) {
		if (definition == null) return DynamicTraitSet.EMPTY;
		Effective cached = EFFECTIVE.get(definition.name());
		if (cached != null && cached.definition == definition) return cached.traits;
		DynamicTraitSet declared = DynamicTraitRegistry.declared(definition);
		DynamicTraitSet traits = implied(definition).merge(declared.coined().isEmpty() ? declared
				: new DynamicTraitSet(declared.values(), List.of()));
		if (EFFECTIVE.size() > 4096) EFFECTIVE.clear();
		EFFECTIVE.put(definition.name(), new Effective(definition, traits));
		return traits;
	}

	/** Traits of the generated content named {@code content} (e.g. {@code "pyrite_crystal"}). */
	public static DynamicTraitSet ofContent(String content) {
		return of(DynamicContentCatalog.find(content));
	}

	static DynamicTraitSet implied(DynamicContentDefinition definition) {
		DynamicTraitSet traits = implied(definition.item(), definition.block(), definition.fluid(),
				definition.enchantment() != null);
		return withConnectionTraits(traits, definition.connections());
	}

	/**
	 * Older blocks named their join traits on the connections ({@code DynamicBlockConnections.traits}); they are
	 * plain flags of the shared vocabulary now, so a {@code trait:<id>} connection rule, a sensor, or a behavior sees
	 * them like any declared trait.
	 */
	static DynamicTraitSet withConnectionTraits(DynamicTraitSet traits,
			com.yeyito.littlechemistry.transport.@Nullable DynamicBlockConnections connections) {
		if (connections == null || connections.traits().isEmpty()) return traits;
		TreeMap<String, String> values = new TreeMap<>(traits.values());
		for (String trait : connections.traits()) {
			if (values.size() >= DynamicTraitSet.MAX_TRAITS) break;
			if (DynamicTraitDefinition.NAME.matcher(trait).matches()) values.putIfAbsent(trait, "");
		}
		return new DynamicTraitSet(values, traits.coined());
	}

	/** Traits a result's native properties imply (fuel, food, blades, light, fluid temperature, enchantment tomes). */
	public static DynamicTraitSet implied(com.yeyito.littlechemistry.content.@Nullable DynamicItemProperties item,
			com.yeyito.littlechemistry.content.@Nullable DynamicBlockProperties block,
			com.yeyito.littlechemistry.content.@Nullable DynamicFluidSpec fluid, boolean enchantment) {
		TreeMap<String, String> traits = new TreeMap<>();
		if (item != null) {
			if (item.fuelBurnTicks() > 0) traits.put("fuel", Integer.toString(item.fuelBurnTicks()));
			if (item.food() != null) traits.put("edible", "");
			if (item.tool() == DynamicTool.SWORD || item.tool() == DynamicTool.AXE
					|| item.heldType() == com.yeyito.littlechemistry.content.DynamicHeldType.SPEAR) {
				traits.put("sharp", "");
			}
		}
		if (block != null && block.lightLevel() > 0) traits.put("luminous", Integer.toString(block.lightLevel()));
		if (fluid != null) {
			traits.put("liquid", "");
			if (fluid.temperature() == DynamicFluidTemperature.HOT) traits.put("heat_source", "12");
			if (fluid.temperature() == DynamicFluidTemperature.COLD) traits.put("cold", "6");
			if (fluid.lightLevel() > 0) traits.put("luminous", Integer.toString(fluid.lightLevel()));
		}
		if (enchantment) traits.put("magical", "10");
		return traits.isEmpty() ? DynamicTraitSet.EMPTY : new DynamicTraitSet(traits, List.of());
	}

	// ---- Stacks ----

	/** Everything this stack is: the definition's (or vanilla item's) traits, plus traits given to this stack. */
	public static DynamicTraitSet of(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return DynamicTraitSet.EMPTY;
		DynamicTraitSet base = base(stack);
		DynamicTraitSet own = COMPONENT == null ? null : stack.get(COMPONENT);
		if (own != null) base = base.merge(own.coined().isEmpty() ? own : new DynamicTraitSet(own.values(), List.of()));
		if (DynamicContentObjects.definition(stack) == null) base = base.merge(VanillaTraits.stackExtras(stack));
		if (base.has("fuel") && base.raw("fuel").isEmpty()) {
			int ticks = TraitRuntime.vanillaFuelTicks(stack);
			if (ticks > 0) base = base.with("fuel", ticks);
		}
		return base;
	}

	public static boolean has(ItemStack stack, String trait) {
		if (stack == null || stack.isEmpty()) return false;
		DynamicTraitSet own = COMPONENT == null ? null : stack.get(COMPONENT);
		if (own != null && own.has(trait)) return true;
		if (base(stack).has(trait)) return true;
		return trait.equals("magical") && VanillaTraits.stackExtras(stack).has(trait);
	}

	/** The trait's number on this stack: 0 when absent, 1 when present without a number. */
	public static double value(ItemStack stack, String trait) {
		return has(stack, trait) ? of(stack).value(trait) : 0.0;
	}

	/** The trait's word on this stack ("" when absent or without one). */
	public static String text(ItemStack stack, String trait) {
		String raw = has(stack, trait) ? of(stack).raw(trait) : null;
		return raw == null ? "" : raw;
	}

	/** Gives this one stack a trait (any stack, vanilla too); it travels, saves, and syncs with the stack. */
	public static void set(ItemStack stack, String trait) {
		set(stack, trait, "");
	}

	public static void set(ItemStack stack, String trait, double value) {
		set(stack, trait, DynamicTraitSet.number(value));
	}

	public static void set(ItemStack stack, String trait, String value) {
		DynamicTraitSet own = stack.get(COMPONENT);
		stack.set(COMPONENT, (own == null ? DynamicTraitSet.EMPTY : own).with(trait, value));
	}

	/** Removes a trait this stack was given (it cannot remove what the item itself is). */
	public static void remove(ItemStack stack, String trait) {
		DynamicTraitSet own = stack.get(COMPONENT);
		if (own == null || !own.has(trait)) return;
		DynamicTraitSet next = own.without(trait);
		if (next.isEmpty()) stack.remove(COMPONENT);
		else stack.set(COMPONENT, next);
	}

	private static DynamicTraitSet base(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.CONTENT_ID == null ? null
				: DynamicContentObjects.definition(stack);
		if (definition != null) return of(definition);
		if (DynamicContentObjects.isCarrierItem(stack.getItem())) return DynamicTraitSet.EMPTY;
		return VanillaTraits.item(stack.getItem());
	}

	// ---- Blocks and fluids ----

	/** The placed block and any fluid in it at {@code position} (generated or vanilla). */
	public static DynamicTraitSet of(BlockGetter level, BlockPos position) {
		BlockState state = level.getBlockState(position);
		DynamicTraitSet traits = ofBlock(level, position, state);
		FluidState fluid = state.getFluidState();
		if (!fluid.isEmpty()) traits = traits.merge(of(fluid));
		return traits;
	}

	public static boolean has(BlockGetter level, BlockPos position, String trait) {
		BlockState state = level.getBlockState(position);
		if (state.isAir()) return false;
		DynamicContentDefinition definition = blockDefinition(level, position, state);
		if (definition != null) {
			if (of(definition).has(trait)) return true;
			if (level.getBlockEntity(position) instanceof DynamicBlockEntity entity
					&& entity.generatedState(BLOCK_KEY + trait) != null) return true;
		} else if (VanillaTraits.block(state).has(trait)) {
			return true;
		}
		FluidState fluid = state.getFluidState();
		return !fluid.isEmpty() && of(fluid).has(trait);
	}

	public static double value(BlockGetter level, BlockPos position, String trait) {
		return has(level, position, trait) ? of(level, position).value(trait) : 0.0;
	}

	/** A vanilla block state's default traits (generated blocks need their position: use {@code of(level, pos)}). */
	public static DynamicTraitSet of(BlockState state) {
		return VanillaTraits.block(state);
	}

	public static DynamicTraitSet of(FluidState fluid) {
		if (fluid == null || fluid.isEmpty()) return DynamicTraitSet.EMPTY;
		DynamicContentDefinition definition = com.yeyito.littlechemistry.fluid.DynamicFluids.definition(fluid);
		return definition != null ? of(definition) : VanillaTraits.fluid(fluid);
	}

	/** Gives one placed generated block a trait at runtime (saved with the block); vanilla blocks cannot be changed. */
	public static void set(Level level, BlockPos position, String trait, String value) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity entity)) {
			throw new IllegalArgumentException("Only generated blocks can be given traits at runtime");
		}
		entity.setGeneratedState(BLOCK_KEY + trait, value == null ? "" : value);
	}

	public static void set(Level level, BlockPos position, String trait, double value) {
		set(level, position, trait, DynamicTraitSet.number(value));
	}

	public static void remove(Level level, BlockPos position, String trait) {
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity entity) {
			entity.setGeneratedState(BLOCK_KEY + trait, null);
		}
	}

	private static DynamicTraitSet ofBlock(BlockGetter level, BlockPos position, BlockState state) {
		if (state.isAir()) return DynamicTraitSet.EMPTY;
		DynamicContentDefinition definition = blockDefinition(level, position, state);
		if (definition == null) return VanillaTraits.block(state);
		DynamicTraitSet traits = of(definition);
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity entity) {
			Map<String, String> runtime = null;
			for (Map.Entry<String, String> entry : entity.generatedStateSnapshot().entrySet()) {
				if (!entry.getKey().startsWith(BLOCK_KEY)) continue;
				if (runtime == null) runtime = new TreeMap<>();
				runtime.put(entry.getKey().substring(BLOCK_KEY.length()), entry.getValue());
			}
			if (runtime != null) traits = traits.merge(new DynamicTraitSet(runtime, List.of()));
		}
		return traits;
	}

	private static @Nullable DynamicContentDefinition blockDefinition(BlockGetter level, BlockPos position, BlockState state) {
		if (DynamicContentObjects.BLOCK != null && state.is(DynamicContentObjects.BLOCK)) {
			return level.getBlockEntity(position) instanceof DynamicBlockEntity entity && entity.contentId() != null
					? DynamicContentCatalog.find(entity.contentId()) : null;
		}
		if (state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalCubeBlock cube) return cube.definition();
		if (state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalPlantBlock plant) return plant.definition();
		return null;
	}

	// ---- Entities and effects ----

	/** A generated entity's traits, a dropped item's stack traits, or a vanilla mob's defaults, plus runtime ones. */
	public static DynamicTraitSet of(Entity entity) {
		if (entity == null) return DynamicTraitSet.EMPTY;
		DynamicTraitSet traits;
		if (entity instanceof ItemEntity item) traits = of(item.getItem());
		else if (entity instanceof DynamicCarrierEntity carrier) traits = of(carrier.definition());
		else if (entity instanceof Player) traits = DynamicTraitSet.of("organic");
		else traits = VanillaTraits.entity(entity.getType());
		Map<String, String> runtime = null;
		for (String tag : entity.entityTags()) {
			if (!tag.startsWith(ENTITY_TAG)) continue;
			if (runtime == null) runtime = new TreeMap<>();
			String body = tag.substring(ENTITY_TAG.length());
			int equals = body.indexOf('=');
			runtime.put(equals < 0 ? body : body.substring(0, equals), equals < 0 ? "" : body.substring(equals + 1));
		}
		return runtime == null ? traits : traits.merge(new DynamicTraitSet(runtime, List.of()));
	}

	public static boolean has(Entity entity, String trait) {
		if (entity instanceof ItemEntity item) {
			return has(item.getItem(), trait) || !entity.entityTags().isEmpty() && of(entity).has(trait);
		}
		return of(entity).has(trait);
	}

	public static double value(Entity entity, String trait) {
		return of(entity).value(trait);
	}

	/** Gives one entity a trait at runtime (saved with it, server side). */
	public static void set(Entity entity, String trait, String value) {
		remove(entity, trait);
		entity.addTag(ENTITY_TAG + trait + (value == null || value.isEmpty() ? "" : "=" + value));
	}

	public static void set(Entity entity, String trait, double value) {
		set(entity, trait, DynamicTraitSet.number(value));
	}

	public static void remove(Entity entity, String trait) {
		for (String tag : List.copyOf(entity.entityTags())) {
			if (tag.equals(ENTITY_TAG + trait) || tag.startsWith(ENTITY_TAG + trait + "=")) entity.removeTag(tag);
		}
	}

	/** A status effect's traits: an invented effect has its inventing content's traits; vanilla ones have defaults. */
	public static DynamicTraitSet of(Holder<MobEffect> effect) {
		var binding = com.yeyito.littlechemistry.effect.DynamicEffects.effectBinding(effect);
		return binding != null ? of(binding.definition()) : VanillaTraits.effect(effect);
	}

	// ---- Core interactions ----

	/**
	 * How hot it is at {@code position}: the strongest {@code heat_source} among blocks, fluids, and entities within
	 * {@code radius} blocks, minus one level per block of distance (like light). 0 = no heat nearby.
	 */
	public static int heatAt(Level level, BlockPos position, int radius) {
		return fieldAt(level, position, radius, "heat_source");
	}

	/** The same as {@link #heatAt} for the {@code cold} trait. */
	public static int coldAt(Level level, BlockPos position, int radius) {
		return fieldAt(level, position, radius, "cold");
	}

	/** Strongest {@code trait} value felt at {@code position} within {@code radius} (falls off by one per block). */
	public static int fieldAt(Level level, BlockPos position, int radius, String trait) {
		radius = Math.max(0, Math.min(radius, 8));
		int best = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dy = -radius; dy <= radius; dy++) {
				for (int dz = -radius; dz <= radius; dz++) {
					int distance = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
					if (distance > radius) continue;
					cursor.set(position.getX() + dx, position.getY() + dy, position.getZ() + dz);
					if (!level.isLoaded(cursor) || !has(level, cursor, trait)) continue;
					best = Math.max(best, (int) Math.round(value(level, cursor, trait)) - distance);
				}
			}
		}
		AABB box = new AABB(position).inflate(radius);
		for (Entity entity : level.getEntities((Entity) null, box, entity -> has(entity, trait))) {
			int distance = (int) Math.round(entity.position().distanceTo(Vec3.atCenterOf(position)));
			best = Math.max(best, (int) Math.round(value(entity, trait)) - distance);
		}
		return Math.max(0, Math.min(15, best));
	}

	/**
	 * A magnet: pulls every magnetic dropped item and magnetic entity (players excluded) within {@code radius} toward
	 * {@code center}, harder for stronger magnetic values. Call it every tick while the magnet is on. Returns how many
	 * things moved.
	 */
	public static int pullMagnetic(Level level, Vec3 center, double radius, double strength) {
		return pull(level, center, radius, strength, "magnetic", null);
	}

	/** Like {@link #pullMagnetic} for any trait, skipping {@code except} (e.g. the magnet's holder). */
	public static int pull(Level level, Vec3 center, double radius, double strength, String trait, @Nullable Entity except) {
		radius = Math.max(0.5, Math.min(radius, 32));
		AABB box = new AABB(center, center).inflate(radius);
		double reach = radius;
		List<Entity> moved = new ArrayList<>();
		for (Entity entity : level.getEntities(except, box, entity -> !(entity instanceof Player)
				&& entity.position().distanceTo(center) <= reach && has(entity, trait))) {
			Vec3 toward = center.subtract(entity.position());
			double distance = Math.max(0.5, toward.length());
			double pull = Math.min(1.5, strength * Math.max(1.0, value(entity, trait)) * 0.08 / Math.sqrt(distance));
			Vec3 velocity = entity.getDeltaMovement().scale(0.6).add(toward.normalize().scale(pull));
			entity.setDeltaMovement(velocity);
			entity.needsSync = true;
			if (entity instanceof ItemEntity item && distance < 1.5) item.setNoPickUpDelay();
			moved.add(entity);
		}
		return moved.size();
	}

	/** Entities within {@code radius} of {@code center} that have {@code trait}. */
	public static List<Entity> entitiesWith(Level level, Vec3 center, double radius, String trait) {
		AABB box = new AABB(center, center).inflate(Math.min(radius, 64));
		return level.getEntities((Entity) null, box, entity -> entity.position().distanceTo(center) <= radius
				&& has(entity, trait));
	}

	/** Block positions within {@code radius} (at most 8) of {@code center} that have {@code trait}, nearest first. */
	public static List<BlockPos> blocksWith(Level level, BlockPos center, int radius, String trait) {
		radius = Math.max(0, Math.min(radius, 8));
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos position : BlockPos.withinBoxByManhattanDistance(center, radius, radius, radius)) {
			if (level.isLoaded(position) && has(level, position, trait)) found.add(position.immutable());
		}
		return found;
	}
}
