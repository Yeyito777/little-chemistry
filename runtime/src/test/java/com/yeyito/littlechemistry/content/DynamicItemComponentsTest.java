package com.yeyito.littlechemistry.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.UseRemainder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicItemComponentsTest {
	private static RegistryAccess registries;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		if (!Items.GLASS_BOTTLE.builtInRegistryHolder().areComponentsBound()) {
			Items.GLASS_BOTTLE.builtInRegistryHolder().bindComponents(
					DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
		}
		registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
	}

	private static DataComponentPatch drink() {
		return DataComponentPatch.builder()
				.set(DataComponents.CONSUMABLE, Consumables.defaultDrink().consumeSeconds(2F)
						.sound(SoundEvents.HONEY_DRINK).build())
				.set(DataComponents.USE_REMAINDER, new UseRemainder(new ItemStackTemplate(Items.GLASS_BOTTLE)))
				.set(DataComponents.GLIDER, Unit.INSTANCE)
				.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
						.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(Identifier.fromNamespaceAndPath(
								"little_chemistry", "test_speed"), 0.2, AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
								EquipmentSlotGroup.FEET).build())
				.build();
	}

	@Test
	void patchSurvivesPersistenceAndDecodesPerRegistrySet() {
		DynamicItemComponents encoded = DynamicItemComponents.encode(drink(), registries);
		JsonObject json = encoded.json();
		assertTrue(json.has("minecraft:consumable"), json.toString());
		assertTrue(json.has("minecraft:glider"));
		DynamicItemComponents restored = DynamicItemComponents.fromJson(
				JsonParser.parseString(json.toString()).getAsJsonObject());
		assertEquals(encoded, restored);
		assertEquals(drink(), restored.patch(registries));
		assertTrue(restored.sets(DataComponents.GLIDER));
		assertFalse(restored.sets(DataComponents.DAMAGE_RESISTANT));
		assertEquals(List.of("minecraft:attribute_modifiers", "minecraft:consumable", "minecraft:glider",
				"minecraft:use_remainder"), restored.componentIds());
	}

	@Test
	void engineOwnedComponentsAreRejectedWithTheirTypedHome() {
		DataComponentPatch patch = DataComponentPatch.builder()
				.set(DataComponents.MAX_STACK_SIZE, 99)
				.set(DataComponents.RARITY, Rarity.EPIC)
				.set(DataComponents.GLIDER, Unit.INSTANCE)
				.build();
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> DynamicItemComponents.encode(patch, registries));
		assertTrue(error.getMessage().contains("minecraft:max_stack_size (set it through maxStack"), error.getMessage());
		assertTrue(error.getMessage().contains("minecraft:rarity"), error.getMessage());
		assertFalse(error.getMessage().contains("glider"), error.getMessage());
	}

	@Test
	void undecodableJsonYieldsAnEmptyPatchInsteadOfFailing() {
		DynamicItemComponents broken = DynamicItemComponents.fromJson(
				JsonParser.parseString("{\"minecraft:not_a_component\":{}}").getAsJsonObject());
		assertTrue(broken.patch(registries).isEmpty());
		assertTrue(DynamicItemComponents.NONE.patch(registries).isEmpty());
		assertTrue(DynamicItemComponents.NONE.patch(null).isEmpty());
	}

	@Test
	void littleChemistryComponentsValidateAndRoundTrip() {
		assertEquals(DynamicItemUse.HOLD_TICKS, DynamicItemUse.hold(ItemUseAnimation.BOW).ticks());
		assertEquals(30, DynamicItemUse.timed(ItemUseAnimation.TOOT_HORN, 1.5F).ticks());
		assertThrows(IllegalArgumentException.class, () -> new DynamicItemUse(ItemUseAnimation.BOW, -1F));
		DynamicItemUse use = DynamicItemUse.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
				JsonParser.parseString("{\"animation\":\"spyglass\"}")).getOrThrow();
		assertEquals(DynamicItemUse.hold(ItemUseAnimation.SPYGLASS), use);

		DynamicItemBar bar = new DynamicItemBar("heat", 100F, 0xFFFF7F2A);
		assertEquals(0xFF7F2A, bar.rgb());
		assertThrows(IllegalArgumentException.class, () -> new DynamicItemBar("Heat", 1F, 0));
		assertThrows(IllegalArgumentException.class, () -> new DynamicItemBar("heat", 0F, 0));

		DynamicItemTags tags = DynamicItemTags.of(ItemTags.PIGLIN_LOVED, ItemTags.FREEZE_IMMUNE_WEARABLES);
		var encoded = DynamicItemTags.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, tags).getOrThrow();
		assertEquals("[\"minecraft:piglin_loved\",\"minecraft:freeze_immune_wearables\"]", encoded.toString());
		assertEquals(tags, DynamicItemTags.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, encoded).getOrThrow());
	}

	@Test
	void generatedToolsImplyTheirVanillaKindsTags() {
		DynamicItemProperties pickaxe = new DynamicItemProperties(DynamicItemType.TOOL, DynamicHeldType.TOOL, 1,
				Rarity.COMMON, false, 10, 0.0, DynamicTool.PICKAXE, DynamicBreakingPower.IRON, 6F, 4.0, 1.2, 250, 1, 2,
				null, null);
		Set<?> pick = DynamicItemTags.implied(pickaxe);
		assertTrue(pick.contains(ItemTags.MINING_ENCHANTABLE));
		assertTrue(pick.contains(ItemTags.PICKAXES));
		assertFalse(pick.contains(ItemTags.SHARP_WEAPON_ENCHANTABLE));
		DynamicItemProperties sword = new DynamicItemProperties(DynamicItemType.TOOL, DynamicHeldType.TOOL, 1,
				Rarity.COMMON, false, 10, 0.0, DynamicTool.SWORD, DynamicBreakingPower.IRON, 1.5F, 6.0, 1.6, 250, 2, 1,
				null, null);
		assertTrue(DynamicItemTags.implied(sword).containsAll(Set.of(ItemTags.SWORDS, ItemTags.SHARP_WEAPON_ENCHANTABLE,
				ItemTags.SWEEPING_ENCHANTABLE, ItemTags.DURABILITY_ENCHANTABLE)));
		assertTrue(DynamicItemTags.implied(DynamicItemProperties.DEFAULT).isEmpty());
	}

	@Test
	void weaponsNeedNoMiningCategoryAndStacksReachNinetyNine() {
		DynamicItemProperties scythe = new DynamicItemProperties(DynamicItemType.ITEM, DynamicHeldType.TOOL, 1,
				Rarity.RARE, false, 10, 0.5, DynamicTool.NONE, DynamicBreakingPower.NONE, 1F, 7.0, 1.1, 900, 0, 1,
				null, null);
		assertTrue(scythe.hasAttack());
		IllegalArgumentException wearWithoutDurability = assertThrows(IllegalArgumentException.class, () ->
				new DynamicItemProperties(DynamicItemType.ITEM, DynamicHeldType.TOOL, 1, Rarity.RARE, false, 10, 0.0,
						DynamicTool.NONE, DynamicBreakingPower.NONE, 1F, 7.0, 1.1, 0, 0, 1, null, null));
		assertTrue(wearWithoutDurability.getMessage().contains("durability"));
		assertThrows(IllegalArgumentException.class, () -> new DynamicItemProperties(DynamicItemType.ITEM,
				DynamicHeldType.REGULAR, 16, Rarity.COMMON, false, 0, 0.0, DynamicTool.NONE, DynamicBreakingPower.NONE,
				1F, 5.0, 4.0, 0, 0, 0, null, null));
		assertThrows(IllegalArgumentException.class, () -> new DynamicItemProperties(DynamicItemType.ITEM,
				DynamicHeldType.REGULAR, 1, Rarity.COMMON, false, 0, 0.0, DynamicTool.NONE, DynamicBreakingPower.NONE,
				1F, 0.0, 4.0, 0, 1, 0, null, null));
		assertEquals(99, DynamicItemProperties.ordinary(99, Rarity.COMMON, false, 0, 0.0).maxStack());
		assertThrows(IllegalArgumentException.class, () -> DynamicItemProperties.ordinary(100, Rarity.COMMON, false, 0, 0.0));
	}

	@Test
	void iconStatesFollowHeldStatesForOrdinaryItems() throws Exception {
		DynamicTextureSpec lit = DynamicTextureSpec.fromArgb(16, 16, new int[256]);
		int[] fullPixels = new int[256];
		fullPixels[0] = 0xFF00FF00;
		DynamicTextureSpec full = DynamicTextureSpec.fromArgb(16, 16, fullPixels);
		DynamicItemVisuals visuals = new DynamicItemVisuals(List.of(
				new DynamicItemTexture("lit", DynamicTextureAsset.sha256(lit.renderPng()), lit),
				new DynamicItemTexture("full", DynamicTextureAsset.sha256(full.renderPng()), full)));
		visuals.validateFor(DynamicHeldType.REGULAR);
		assertNull(visuals.heldStateTextureHash(null));
		assertNull(visuals.heldStateTextureHash(new DynamicHeldState(Map.of("lit", 0F))));
		assertEquals(visuals.state("full").hash(), visuals.heldStateTextureHash(new DynamicHeldState(Map.of("full", 0.5F))));
		assertEquals(visuals.state("lit").hash(),
				visuals.heldStateTextureHash(new DynamicHeldState(Map.of("full", 1F, "lit", 1F))));
		assertThrows(IllegalArgumentException.class, () -> visuals.validateFor(DynamicHeldType.BOW));
		DynamicItemVisuals reserved = new DynamicItemVisuals(List.of(
				new DynamicItemTexture("pulling_0", DynamicTextureAsset.sha256(lit.renderPng()), lit)));
		assertThrows(IllegalArgumentException.class, () -> reserved.validateFor(DynamicHeldType.REGULAR));
	}

	@Test
	void engineModifiersMergeWithGeneratedOnes() {
		Identifier armorId = Identifier.fromNamespaceAndPath("little_chemistry", "armor.chest");
		ItemAttributeModifiers engine = ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(armorId, 6.0, AttributeModifier.Operation.ADD_VALUE),
						EquipmentSlotGroup.CHEST).build();
		Identifier speedId = Identifier.fromNamespaceAndPath("little_chemistry", "speed");
		ItemAttributeModifiers generated = ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(armorId, 1.0, AttributeModifier.Operation.ADD_VALUE),
						EquipmentSlotGroup.CHEST)
				.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(speedId, 0.1, AttributeModifier.Operation.ADD_VALUE),
						EquipmentSlotGroup.CHEST).build();
		ItemAttributeModifiers merged = DynamicContentObjects.withEngineModifiers(generated, engine);
		assertEquals(2, merged.modifiers().size());
		assertTrue(merged.modifiers().containsAll(engine.modifiers()));
		assertTrue(merged.modifiers().stream().anyMatch(entry -> entry.modifier().id().equals(speedId)));
	}
}
