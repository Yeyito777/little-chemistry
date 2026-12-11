package com.yeyito.littlechemistry.modifier;

import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Named modifiers on entities and item stacks: the API hosts, generated behavior, and spells use.
 *
 * <pre>{@code
 * Modifiers.apply(zombie, "vampiric");                 // permanent (or the modifier's own lifetime)
 * Modifiers.apply(player, "featherfall", 1, 20 * 30);   // 30 seconds, then its 'expired' rules run
 * Modifiers.apply(sword, "sharp");                      // an item stack
 * Modifiers.remove(target, "vampiric"); Modifiers.clear(target, ModifierPolarity.BUFF);
 * }</pre>
 *
 * Entities keep theirs in the synced, saved attachment {@code little_chemistry:modifiers}; stacks in the data component
 * of the same id. Applying a modifier that shares an exclusive group with one already carried replaces it; applying one
 * already carried adds stacks up to its {@code maxStacks} and refreshes its duration. Changes run on the server; on a
 * client these only read.
 */
public final class Modifiers {
	public static AttachmentType<ModifierData> ENTITY;
	public static DataComponentType<ModifierData> COMPONENT;
	private static volatile ModifierDisplay display = ModifierDisplay.DEFAULT;

	private Modifiers() {
	}

	/** Bootstrap: the attachment, the stack component, and the server engine. */
	public static void register() {
		ENTITY = AttachmentRegistry.create(Engine.id("modifiers"), builder -> builder.persistent(ModifierData.CODEC)
				.syncWith(ModifierData.STREAM_CODEC.cast(), AttachmentSyncPredicate.all()));
		COMPONENT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Engine.id("modifiers"),
				DataComponentType.<ModifierData>builder().persistent(ModifierData.CODEC)
						.networkSynchronized(ModifierData.STREAM_CODEC.cast()).build());
		// A Sharp sword is still a sword to every recipe.
		com.yeyito.littlechemistry.crafting.RecipeIngredient.addIdentityStripper(stack -> stack.remove(COMPONENT));
		ModifierEngine.register();
		ModifierCommands.register();
	}

	// ---- registry ---------------------------------------------------------------------------------------------------

	/** Registers a host's hand-made modifier (common init; the same on server and clients). */
	public static void register(String host, DynamicModifierSpec spec) {
		ModifierRegistry.register(host, spec);
	}

	/** A Java handler for {@code behavior} rule actions with this key. */
	public static void handler(String key, ModifierHandler handler) {
		ModifierRegistry.handler(key, handler);
	}

	public static @Nullable DynamicModifierSpec spec(String id) {
		return ModifierRegistry.spec(id);
	}

	public static List<DynamicModifierSpec> all() {
		List<DynamicModifierSpec> result = new ArrayList<>();
		for (ModifierRegistry.Known known : ModifierRegistry.all()) result.add(known.spec());
		return result;
	}

	public static void display(ModifierDisplay value) {
		display = value == null ? ModifierDisplay.DEFAULT : value;
	}

	public static ModifierDisplay display() {
		return display;
	}

	// ---- entities ---------------------------------------------------------------------------------------------------

	public static ModifierData data(Entity entity) {
		if (ENTITY == null || entity == null) return ModifierData.EMPTY;
		ModifierData data = entity.getAttached(ENTITY);
		return data == null ? ModifierData.EMPTY : data;
	}

	public static List<ModifierData.Entry> list(Entity entity) {
		return data(entity).list();
	}

	public static boolean has(Entity entity, String id) {
		return data(entity).get(id) != null;
	}

	public static int stacks(Entity entity, String id) {
		return data(entity).stacks(id);
	}

	public static boolean fits(DynamicModifierSpec spec, LivingEntity entity) {
		return spec.allows(entity instanceof Player ? ModifierTarget.PLAYER : ModifierTarget.MOB);
	}

	/** One stack, for the modifier's own lifetime (permanent when it has none). */
	public static boolean apply(LivingEntity entity, String id) {
		return apply(entity, id, 1, 0);
	}

	/**
	 * Adds {@code stacks} of a modifier for {@code ticks} (0: the modifier's lifetime, permanent if none; -1:
	 * permanent). Returns false on a client, for an unknown id, or a modifier that does not go on this entity.
	 */
	public static boolean apply(LivingEntity entity, String id, int stacks, int ticks) {
		if (!(entity.level() instanceof ServerLevel level) || ENTITY == null) return false;
		DynamicModifierSpec spec = spec(id);
		if (spec == null || !fits(spec, entity) || stacks < 1) return false;
		return ModifierEngine.applyEntity(level, entity, spec, stacks, ticks);
	}

	/** Takes a modifier off (its {@code removed} rules run). */
	public static boolean remove(LivingEntity entity, String id) {
		if (!(entity.level() instanceof ServerLevel level) || !has(entity, id)) return false;
		ModifierEngine.removeEntity(level, entity, id, false);
		return true;
	}

	/** Takes off every modifier of {@code polarity} (null: all); returns how many. */
	public static int clear(LivingEntity entity, @Nullable ModifierPolarity polarity) {
		if (!(entity.level() instanceof ServerLevel level)) return 0;
		int removed = 0;
		for (ModifierData.Entry entry : list(entity)) {
			DynamicModifierSpec spec = spec(entry.id());
			if (polarity != null && (spec == null || spec.polarity() != polarity)) continue;
			ModifierEngine.removeEntity(level, entity, entry.id(), false);
			removed++;
		}
		return removed;
	}

	/** A weighted random modifier that fits {@code entity}, not already maxed on it, matching {@code filter}. */
	public static @Nullable DynamicModifierSpec roll(RandomSource random, LivingEntity entity,
			Predicate<DynamicModifierSpec> filter) {
		ModifierData data = data(entity);
		return ModifierRegistry.pick(random, spec -> fits(spec, entity) && data.stacks(spec.id()) < spec.maxStacks()
				&& filter.test(spec));
	}

	// ---- item stacks ------------------------------------------------------------------------------------------------

	public static ModifierData data(ItemStack stack) {
		if (COMPONENT == null || stack == null || stack.isEmpty()) return ModifierData.EMPTY;
		ModifierData data = stack.get(COMPONENT);
		return data == null ? ModifierData.EMPTY : data;
	}

	public static List<ModifierData.Entry> list(ItemStack stack) {
		return data(stack).list();
	}

	public static boolean has(ItemStack stack, String id) {
		return data(stack).get(id) != null;
	}

	public static int stacks(ItemStack stack, String id) {
		return data(stack).stacks(id);
	}

	public static boolean fits(DynamicModifierSpec spec, ItemStack stack) {
		return ItemKinds.fits(spec, stack);
	}

	public static boolean apply(ItemStack stack, String id) {
		return apply(stack, id, 1, 0);
	}

	/**
	 * Puts a modifier on a stack ({@code ticks} as for entities; timed ones need the server running). An item
	 * stack's modifiers act through its holder; its {@code applied} rules run when it enters the holder's scope.
	 */
	public static boolean apply(ItemStack stack, String id, int stacks, int ticks) {
		DynamicModifierSpec spec = spec(id);
		if (spec == null || COMPONENT == null || stack.isEmpty() || !fits(spec, stack) || stacks < 1) return false;
		ModifierData data = withoutGroup(data(stack), spec);
		int next = Math.min(spec.maxStacks(), data.stacks(id) + stacks);
		long until = until(spec, ticks);
		stack.set(COMPONENT, data.with(id, next, until));
		return true;
	}

	public static boolean remove(ItemStack stack, String id) {
		if (!has(stack, id)) return false;
		set(stack, data(stack).with(id, 0, -1));
		return true;
	}

	public static int clear(ItemStack stack, @Nullable ModifierPolarity polarity) {
		ModifierData data = data(stack);
		ModifierData next = data.without(entry -> {
			if (polarity == null) return true;
			DynamicModifierSpec spec = spec(entry.id());
			return spec != null && spec.polarity() == polarity;
		});
		set(stack, next);
		return data.list().size() - next.list().size();
	}

	public static @Nullable DynamicModifierSpec roll(RandomSource random, ItemStack stack,
			Predicate<DynamicModifierSpec> filter) {
		ModifierData data = data(stack);
		return ModifierRegistry.pick(random, spec -> fits(spec, stack) && data.stacks(spec.id()) < spec.maxStacks()
				&& filter.test(spec));
	}

	private static void set(ItemStack stack, ModifierData data) {
		if (data.isEmpty()) stack.remove(COMPONENT);
		else stack.set(COMPONENT, data);
	}

	static ModifierData withoutGroup(ModifierData data, DynamicModifierSpec spec) {
		if (spec.group().isEmpty()) return data;
		return data.without(entry -> {
			if (entry.id().equals(spec.id())) return false;
			DynamicModifierSpec other = spec(entry.id());
			return other != null && other.group().equals(spec.group());
		});
	}

	static long until(DynamicModifierSpec spec, int ticks) {
		if (ticks < 0) return -1;
		long duration = ticks > 0 ? ticks : spec.lifetime() * 20L;
		return duration <= 0 ? -1 : ModifierEngine.now() + duration;
	}

	// ---- names ------------------------------------------------------------------------------------------------------

	/** "Vampiric Glassy " with each name in its colour, or null when nothing known is carried. */
	public static @Nullable MutableComponent prefix(ModifierData data) {
		if (data.isEmpty()) return null;
		MutableComponent prefix = null;
		for (ModifierData.Entry entry : data.list()) {
			DynamicModifierSpec spec = spec(entry.id());
			if (spec == null) continue;
			if (prefix == null) prefix = Component.empty();
			prefix.append(name(spec, entry.stacks())).append(" ");
		}
		return prefix;
	}

	/** One modifier's coloured name, with "x2" for stacks. */
	public static MutableComponent name(DynamicModifierSpec spec, int stacks) {
		String text = stacks > 1 ? spec.name() + " x" + stacks : spec.name();
		return Component.literal(text).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(spec.color()))
				.withItalic(false));
	}

	/** {@code name} with the carried modifiers before it, or {@code name} unchanged. */
	public static Component prefixed(ModifierData data, Component name) {
		MutableComponent prefix = prefix(data);
		if (prefix == null) return name;
		return Component.empty().append(prefix).append(name);
	}

	/** Colour for a polarity line in tooltips: buffs green, curses red, quirks gold. */
	public static ChatFormatting polarityColor(ModifierPolarity polarity) {
		return switch (polarity) {
			case BUFF -> ChatFormatting.GREEN;
			case CURSE -> ChatFormatting.RED;
			case QUIRK -> ChatFormatting.GOLD;
		};
	}

	/** The colour of the first known modifier carried (outline), or -1. */
	public static int color(ModifierData data) {
		for (ModifierData.Entry entry : data.list()) {
			DynamicModifierSpec spec = spec(entry.id());
			if (spec != null) return spec.color();
		}
		return -1;
	}

	/** Highest rarity shift minus... the sum of carried modifiers' rarity shifts (hosts map it onto their tiers). */
	public static int rarityShift(ItemStack stack) {
		int shift = 0;
		for (ModifierData.Entry entry : list(stack)) {
			DynamicModifierSpec spec = spec(entry.id());
			if (spec != null) shift += spec.rarity();
		}
		return shift;
	}
}
