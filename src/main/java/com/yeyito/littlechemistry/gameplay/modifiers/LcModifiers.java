package com.yeyito.littlechemistry.gameplay.modifiers;

import com.mojang.serialization.Codec;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierData;
import com.yeyito.littlechemistry.modifier.ModifierEvents;
import com.yeyito.littlechemistry.modifier.ModifierJson;
import com.yeyito.littlechemistry.modifier.ModifierPolarity;
import com.yeyito.littlechemistry.modifier.ModifierRegistry;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Little Chemistry's use of the runtime's modifiers: the starter set and roll rates (data in
 * {@code data/little_chemistry/modifiers/}, overridable from {@code config/little_chemistry/modifiers/}), natural
 * rolls on spawning mobs and on crafted, looted, fished and dropped gear, Essences from modified mobs, the Tinker's
 * Bench, and the outline.
 */
public final class LcModifiers {
	public static final String HOST = LittleChemistry.MOD_ID;
	private static final ResourceKey<Item> ESSENCE_KEY = ResourceKey.create(Registries.ITEM, LittleChemistry.id("modifier_essence"));
	private static final ResourceKey<Block> BENCH_KEY = ResourceKey.create(Registries.BLOCK, LittleChemistry.id("tinkers_bench"));
	private static final ResourceKey<Item> BENCH_ITEM_KEY = ResourceKey.create(Registries.ITEM, LittleChemistry.id("tinkers_bench"));
	public static Item ESSENCE;
	public static Block BENCH;
	public static Item BENCH_ITEM;
	private static volatile ModifierRolls rolls;
	private static volatile List<TagKey<EntityType<?>>> neverTags = List.of();
	private static final Set<ItemStack> CRAFTED = Collections.newSetFromMap(new WeakHashMap<>());

	private LcModifiers() {
	}

	public static ModifierRolls rolls() {
		return rolls;
	}

	public static void register() {
		ModifierEssenceItem.ESSENCE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LittleChemistry.id("essence"),
				DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8)
						.build());
		ESSENCE = Registry.register(BuiltInRegistries.ITEM, ESSENCE_KEY, new ModifierEssenceItem(new Item.Properties()
				.setId(ESSENCE_KEY).stacksTo(16).rarity(Rarity.UNCOMMON)));
		BENCH = Registry.register(BuiltInRegistries.BLOCK, BENCH_KEY, new TinkersBenchBlock(BlockBehaviour.Properties.of()
				.setId(BENCH_KEY).mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS).strength(2.5F)
				.sound(SoundType.WOOD).ignitedByLava()));
		BENCH_ITEM = Registry.register(BuiltInRegistries.ITEM, BENCH_ITEM_KEY, new BlockItem(BENCH,
				new Item.Properties().setId(BENCH_ITEM_KEY).useBlockDescriptionPrefix()));
		load();
		Modifiers.display(Modifiers.display().withOutline(true, 24, 24));
		ModifierEvents.MOB_SPAWNED.register(LcModifiers::spawned);
		ModifierEvents.ITEM_CRAFTED.register(LcModifiers::crafted);
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			String path = table.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
			looted(path, context, drops);
		});
	}

	/** Reads the starter set and roll rates; a server's config files win over the jar's. */
	public static void load() {
		try {
			List<DynamicModifierSpec> starter = ModifierJson.decodeAll(read("starter.json"));
			ModifierRegistry.replaceHosted(HOST, starter);
			ModifierRolls loaded = ModifierRolls.parse(read("rolls.json"));
			List<TagKey<EntityType<?>>> tags = new ArrayList<>();
			for (String tag : loaded.mobs().neverRollTags()) {
				tags.add(TagKey.create(Registries.ENTITY_TYPE, Identifier.parse(tag.startsWith("#") ? tag.substring(1) : tag)));
			}
			neverTags = List.copyOf(tags);
			rolls = loaded;
			LittleChemistry.LOGGER.info("Modifiers: {} starter modifiers loaded", starter.size());
		} catch (IOException | RuntimeException failure) {
			throw new IllegalStateException("Little Chemistry modifiers data is broken: " + failure.getMessage(), failure);
		}
	}

	static String read(String name) throws IOException {
		Path override = FabricLoader.getInstance().getConfigDir().resolve("little_chemistry/modifiers").resolve(name);
		if (Files.isRegularFile(override)) return Files.readString(override, StandardCharsets.UTF_8);
		try (InputStream in = LcModifiers.class.getResourceAsStream("/data/little_chemistry/modifiers/" + name)) {
			if (in == null) throw new IOException("missing " + name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	// ---- mobs -------------------------------------------------------------------------------------------------------

	private static void spawned(Mob mob, ServerLevel level, DifficultyInstance difficulty, EntitySpawnReason reason) {
		ModifierRolls current = rolls;
		if (current == null || !Modifiers.data(mob).isEmpty() || excluded(mob, current)) return;
		boolean passive = !(mob instanceof Enemy);
		if (passive && !current.mobs().passiveRolls()) return;
		boolean fullMoonNight = false;
		try {
			fullMoonNight = !level.isBrightOutside() && level.environmentAttributes()
					.getValue(EnvironmentAttributes.MOON_PHASE, mob.position()) == MoonPhase.FULL_MOON;
		} catch (RuntimeException ignored) {
			// Worldgen threads may not see the clock; no moon bonus then.
		}
		double chance = current.mobs().chance(level.getDifficulty(), difficulty.getSpecialMultiplier(), fullMoonNight,
				level.dimension().identifier().toString(), mob.getBlockY(), reason);
		RandomSource random = mob.getRandom();
		int count = current.mobs().count(random, chance);
		Predicate<DynamicModifierSpec> allowed = spec -> Modifiers.fits(spec, mob)
				&& (!passive || (spec.polarity() == ModifierPolarity.QUIRK && !spec.multipliesLoot()));
		for (int index = 0; index < count; index++) {
			ModifierData data = Modifiers.data(mob);
			DynamicModifierSpec spec = ModifierRolls.pick(random, Modifiers.all(),
					allowed.and(candidate -> data.get(candidate.id()) == null), 1);
			if (spec == null) break;
			Modifiers.apply(mob, spec.id());
		}
	}

	/** Bosses and anything a host or config marks never roll naturally. */
	static boolean excluded(LivingEntity entity, ModifierRolls current) {
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
		if (current.mobs().neverRoll().contains(id)) return true;
		for (TagKey<EntityType<?>> tag : neverTags) if (entity.is(tag)) return true;
		return false;
	}

	// ---- items ------------------------------------------------------------------------------------------------------

	private static void crafted(ItemStack stack, Player player) {
		ModifierRolls current = rolls;
		if (current == null || !rollable(stack)) return;
		synchronized (CRAFTED) {
			if (!CRAFTED.add(stack)) return;
		}
		if (player.getRandom().nextDouble() >= current.items().crafted()) return;
		// Crafting only ever improves or decorates: buffs and quirks.
		roll(player.getRandom(), stack, spec -> spec.polarity() != ModifierPolarity.CURSE, 1);
	}

	private static void looted(String table, LootContext context, List<ItemStack> drops) {
		ModifierRolls current = rolls;
		if (current == null) return;
		RandomSource random = context.getRandom();
		double chance;
		if (table.startsWith("chests/")) chance = current.items().chests();
		else if (table.equals("gameplay/fishing/treasure")) chance = current.items().fishing();
		else {
			Entity entity = context.getOptional(LootContextParams.THIS_ENTITY);
			if (!(entity instanceof LivingEntity living) || Modifiers.data(living).isEmpty()
					|| context.getOptional(LootContextParams.LAST_DAMAGE_PLAYER) == null) {
				return;
			}
			chance = current.items().mobDrops();
			if (random.nextDouble() < current.essence().dropChance()) {
				List<DynamicModifierSpec> essences = new ArrayList<>();
				for (ModifierData.Entry entry : Modifiers.list(living)) {
					DynamicModifierSpec spec = Modifiers.spec(entry.id());
					if (spec != null && spec.itemTarget()) essences.add(spec);
				}
				if (!essences.isEmpty()) drops.add(ModifierEssenceItem.of(ESSENCE, essences.get(random.nextInt(essences.size()))));
			}
		}
		if (chance <= 0) return;
		for (ItemStack stack : drops) {
			if (!rollable(stack) || random.nextDouble() >= chance) continue;
			roll(random, stack, spec -> true, current.items().curseWeight());
		}
	}

	/** Gear only: single items without modifiers (stackables would stop stacking), never essences. */
	static boolean rollable(ItemStack stack) {
		return !stack.isEmpty() && stack.getMaxStackSize() == 1 && Modifiers.data(stack).isEmpty() && !stack.is(ESSENCE);
	}

	private static void roll(RandomSource random, ItemStack stack, Predicate<DynamicModifierSpec> filter, double curseWeight) {
		DynamicModifierSpec spec = ModifierRolls.pick(random, Modifiers.all(),
				filter.and(candidate -> Modifiers.fits(candidate, stack)), curseWeight);
		if (spec != null) Modifiers.apply(stack, spec.id());
	}
}
