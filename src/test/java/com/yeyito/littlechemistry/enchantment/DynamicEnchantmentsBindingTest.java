package com.yeyito.littlechemistry.enchantment;

import com.mojang.serialization.Lifecycle;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;
import com.yeyito.littlechemistry.content.DynamicEnchantmentSpecTest;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicEnchantmentsBindingTest {
	private static final ResourceKey<Enchantment> SHARPNESS = ResourceKey.create(Registries.ENCHANTMENT,
			Identifier.withDefaultNamespace("sharpness"));
	private static final List<TagKey<Enchantment>> TAGS = List.of(EnchantmentTags.NON_TREASURE,
			EnchantmentTags.IN_ENCHANTING_TABLE, EnchantmentTags.TREASURE, EnchantmentTags.CURSE, EnchantmentTags.TRADEABLE,
			EnchantmentTags.ON_RANDOM_LOOT, EnchantmentTags.DOUBLE_TRADE_PRICE, EnchantmentTags.ON_MOB_SPAWN_EQUIPMENT,
			EnchantmentTags.ON_TRADED_EQUIPMENT, EnchantmentTags.SMELTS_LOOT);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.SPYGLASS, Items.NAUTILUS_SHELL, Items.TRIDENT)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1)
						.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,
								net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).build());
			}
		}
	}

	private RegistryAccess access;
	private MappedRegistry<Enchantment> registry;

	private void createRegistry() {
		registry = new MappedRegistry<>(Registries.ENCHANTMENT, Lifecycle.stable());
		Registry.register(registry, SHARPNESS, value("Sharpness", 10));
		for (int slot = 0; slot < DynamicEnchantmentSpec.SLOTS; slot++) {
			Registry.register(registry, DynamicEnchantments.key(slot), value("Unbound " + slot, 1));
		}
		Map<TagKey<Enchantment>, List<Holder<Enchantment>>> tags = new HashMap<>();
		for (TagKey<Enchantment> tag : TAGS) tags.put(tag, new ArrayList<>());
		Holder<Enchantment> sharpness = registry.getOrThrow(SHARPNESS);
		tags.get(EnchantmentTags.NON_TREASURE).add(sharpness);
		tags.get(EnchantmentTags.IN_ENCHANTING_TABLE).add(sharpness);
		tags.get(EnchantmentTags.TRADEABLE).add(sharpness);
		registry.bindTags(tags);
		registry.freeze();
		access = new RegistryAccess.ImmutableRegistryAccess(List.of(registry, BuiltInRegistries.ITEM));
	}

	private static Enchantment value(String name, int weight) {
		return new Enchantment(Component.literal(name), Enchantment.definition(HolderSet.direct(), weight, 1,
				Enchantment.constantCost(1), Enchantment.constantCost(30), 1, EquipmentSlotGroup.MAINHAND),
				HolderSet.empty(), net.minecraft.core.component.DataComponentMap.EMPTY);
	}

	@AfterEach
	void unbind() {
		if (access != null) DynamicEnchantments.bindServerSide(access, List.of());
	}

	@Test
	void anUnrelatedCatalogChangeKeepsBoundCarriersButAnExclusiveRebindRebuilds() {
		createRegistry();
		DynamicContentDefinition first = DynamicEnchantmentSpecTest.tome("tome_of_magnetism",
				DynamicEnchantmentSpecTest.magnetism().withExclusive("little_chemistry:tome_of_frost").withSlot(1));
		DynamicContentDefinition second = DynamicEnchantmentSpecTest.tome("tome_of_frost",
				DynamicEnchantmentSpec.of("Frost", 1, List.of("minecraft:spyglass"), List.of("mainhand")).withSlot(2));
		DynamicContentDefinition third = DynamicEnchantmentSpecTest.tome("tome_of_echo",
				DynamicEnchantmentSpec.of("Echo", 1, List.of("minecraft:spyglass"), List.of("mainhand")).withSlot(3));
		Holder.Reference<Enchantment> carrier = registry.getOrThrow(DynamicEnchantments.key(1));

		DynamicEnchantments.bindServerSide(access, List.of(first));
		Enchantment alone = carrier.value();
		assertTrue(alone.exclusiveSet().size() == 0);
		DynamicEnchantments.bindServerSide(access, List.of(first, third));
		assertSame(alone, carrier.value());

		DynamicEnchantments.bindServerSide(access, List.of(first, second, third));
		Enchantment withExclusive = carrier.value();
		assertTrue(withExclusive != alone);
		assertTrue(withExclusive.exclusiveSet().contains(registry.getOrThrow(DynamicEnchantments.key(2))));
		DynamicEnchantments.bindServerSide(access, List.of(first, second));
		assertSame(withExclusive, carrier.value());
	}

	@Test
	void bindingSwapsTheCarrierValueAndJoinsTags() {
		createRegistry();
		Holder.Reference<Enchantment> carrier = registry.getOrThrow(DynamicEnchantments.key(5));
		Enchantment original = carrier.value();
		int id = registry.getId(original);
		DynamicEnchantmentSpec spec = DynamicEnchantmentSpecTest.magnetism().withSlot(5)
				.withPrimaryItems("minecraft:spyglass").withExclusive("minecraft:sharpness")
				.withTags("minecraft:smelts_loot");
		DynamicContentDefinition tome = DynamicEnchantmentSpecTest.tome("tome_of_magnetism",
				DynamicEnchantmentSpec.of("Magnetism", 3, List.of("minecraft:spyglass", "#minecraft:foot_armor"),
						List.of("feet")).withExclusive("minecraft:sharpness").withTags("minecraft:smelts_loot")
						.withEffects(spec.effects()).withSlot(5));

		DynamicEnchantments.bindServerSide(access, List.of(tome));

		Enchantment bound = carrier.value();
		assertEquals("Magnetism", bound.description().getString());
		assertEquals(3, bound.getMaxLevel());
		assertTrue(bound.effects().has(EnchantmentEffectComponents.DAMAGE));
		assertTrue(bound.exclusiveSet().contains(registry.getOrThrow(SHARPNESS)));
		assertEquals(DynamicEnchantments.key(5), registry.getResourceKey(bound).orElseThrow());
		assertEquals(id, registry.getId(bound));
		assertTrue(carrier.is(EnchantmentTags.IN_ENCHANTING_TABLE));
		assertTrue(carrier.is(EnchantmentTags.TRADEABLE));
		assertTrue(carrier.is(EnchantmentTags.SMELTS_LOOT));
		assertFalse(carrier.is(EnchantmentTags.CURSE));
		assertTrue(registry.getOrThrow(EnchantmentTags.IN_ENCHANTING_TABLE).contains(carrier));
		assertTrue(registry.getOrThrow(EnchantmentTags.IN_ENCHANTING_TABLE).contains(registry.getOrThrow(SHARPNESS)));
		DynamicEnchantments.Binding binding = DynamicEnchantments.binding(bound);
		assertNotNull(binding);
		assertTrue(binding.supported().matches(new ItemStack(Items.SPYGLASS)));
		assertFalse(binding.supported().matches(new ItemStack(Items.NAUTILUS_SHELL)));
		assertFalse(DynamicEnchantments.isUnboundCarrier(carrier));

		DynamicEnchantments.bindServerSide(access, List.of());

		assertSame(original, carrier.value());
		assertEquals(id, registry.getId(original));
		assertFalse(carrier.is(EnchantmentTags.IN_ENCHANTING_TABLE));
		assertFalse(registry.getOrThrow(EnchantmentTags.IN_ENCHANTING_TABLE).contains(carrier));
		assertTrue(registry.getOrThrow(EnchantmentTags.IN_ENCHANTING_TABLE).contains(registry.getOrThrow(SHARPNESS)));
		assertNull(DynamicEnchantments.binding(bound));
		assertTrue(DynamicEnchantments.isUnboundCarrier(carrier));
	}

	@Test
	void treasureCursesJoinCurseAndTreasureButNotTheTable() {
		createRegistry();
		DynamicContentDefinition tome = DynamicEnchantmentSpecTest.tome("tome_of_rust",
				DynamicEnchantmentSpec.of("Curse of Rust", 1, List.of("minecraft:spyglass"), List.of("any"))
						.asCurse().asTreasure().withWeight(1).withSlot(0));
		DynamicEnchantments.bindServerSide(access, List.of(tome));
		Holder.Reference<Enchantment> carrier = registry.getOrThrow(DynamicEnchantments.key(0));
		assertTrue(carrier.is(EnchantmentTags.CURSE));
		assertTrue(carrier.is(EnchantmentTags.TREASURE));
		assertTrue(carrier.is(EnchantmentTags.ON_RANDOM_LOOT));
		assertFalse(carrier.is(EnchantmentTags.IN_ENCHANTING_TABLE));
		assertFalse(carrier.is(EnchantmentTags.NON_TREASURE));
	}

	@Test
	void buildReportsBadEffectsTagsAndTargets() {
		createRegistry();
		List<String> problems = new ArrayList<>();
		DynamicEnchantmentSpec spec = DynamicEnchantmentSpec.of("Broken", 1, List.of("minecraft:not_an_item"), List.of("any"))
				.withExclusive("minecraft:nope", "little_chemistry:missing_tome").withTags("minecraft:not_a_tag")
				.withEffects("{\"minecraft:damage\":[{\"effect\":{\"type\":\"minecraft:add\"}}]}");
		DynamicEnchantments.build(access, spec, Map.of(), problems::add);
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("Unknown item minecraft:not_an_item")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("minecraft:nope")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("missing_tome")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("#minecraft:not_a_tag")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("do not decode")), problems.toString());
	}

	@Test
	void strippingRemovesOnlyFreedCarriers() {
		createRegistry();
		ItemStack stack = new ItemStack(Items.TRIDENT);
		stack.enchant(registry.getOrThrow(DynamicEnchantments.key(2)), 1);
		stack.enchant(registry.getOrThrow(SHARPNESS), 3);
		assertTrue(DynamicEnchantments.strip(stack, java.util.Set.of(2)));
		var left = stack.get(net.minecraft.core.component.DataComponents.ENCHANTMENTS);
		assertEquals(1, left.size());
		assertEquals(3, left.getLevel(registry.getOrThrow(SHARPNESS)));
		assertFalse(DynamicEnchantments.strip(stack, java.util.Set.of(2)));
	}
}
