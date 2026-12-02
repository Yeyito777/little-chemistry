package com.yeyito.littlechemistry.viewer;

import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ViewerSnapshotCodecTest {
	private static RegistryAccess registries;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS, Items.STICK, Items.CRAFTING_TABLE,
				Items.IRON_INGOT, Items.RAW_IRON, Items.FURNACE, Items.SHEARS, Items.STRING, Items.BLAZE_POWDER,
				Items.DIAMOND)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, item == Items.SHEARS ? 1 : 64).build());
			}
		}
		registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
	}

	private static ViewerSnapshot sample() {
		ViewerSnapshotBuilder builder = new ViewerSnapshotBuilder();
		builder.category(ViewerSnapshotBuilder.CRAFTING, "Crafting", ViewerSnapshot.Layout.CRAFTING,
				new ItemStack(Items.CRAFTING_TABLE)).catalyst(new ItemStack(Items.CRAFTING_TABLE));
		builder.category(ViewerSnapshotBuilder.SMELTING, "Smelting", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.FURNACE)).catalyst(new ItemStack(Items.FURNACE));
		ItemStack named = new ItemStack(Items.DIAMOND);
		named.set(DataComponents.CUSTOM_NAME, Component.literal("Catalyst Gem"));
		builder.workstationCategory("arc_press", "Arc Press", named);
		ViewerSnapshot.Slot planks = ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.BIRCH_PLANKS)));
		builder.recipe(new ViewerSnapshot.Recipe("minecraft:stick", ViewerSnapshotBuilder.CRAFTING, 1, 2,
				List.of(planks, planks), List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.STICK, 4)))),
				0, 0, ""));
		builder.recipe(new ViewerSnapshot.Recipe("minecraft:shapeless", ViewerSnapshotBuilder.CRAFTING, 0, 0,
				List.of(ViewerSnapshot.Slot.EMPTY, planks), List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.CRAFTING_TABLE)))),
				0, 0, ""));
		builder.recipe(new ViewerSnapshot.Recipe("minecraft:iron_ingot", ViewerSnapshotBuilder.SMELTING, 0, 0,
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.RAW_IRON)))),
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.IRON_INGOT)))), 200, 0.7F, ""));
		builder.recipe(new ViewerSnapshot.Recipe("little_chemistry:workstation/arc_press/1",
				ViewerSnapshotBuilder.WORKSTATION_PREFIX + "arc_press", 0, 0,
				List.of(new ViewerSnapshot.Slot("anvil", List.of(new ItemStack(Items.SHEARS)), 1, ViewerSnapshot.Use.DAMAGE),
						new ViewerSnapshot.Slot("feed", List.of(new ItemStack(Items.STRING)), 3, ViewerSnapshot.Use.CONSUME),
						new ViewerSnapshot.Slot("spark", List.of(new ItemStack(Items.BLAZE_POWDER)), 1, ViewerSnapshot.Use.KEEP)),
				List.of(new ViewerSnapshot.Slot("output", List.of(named), 2, ViewerSnapshot.Use.DEFAULT)), 0, 0, "press"));
		return builder.build(42);
	}

	@Test
	void roundTripPreservesCategoriesRecipesSlotsAndComponents() throws IOException {
		ViewerSnapshot original = sample();
		byte[] encoded = ViewerSnapshotCodec.encode(original, registries);
		ViewerSnapshot decoded = ViewerSnapshotCodec.decode(encoded, registries);

		assertEquals(42, decoded.revision());
		assertEquals(List.of(ViewerSnapshotBuilder.CRAFTING, ViewerSnapshotBuilder.SMELTING,
				ViewerSnapshotBuilder.WORKSTATION_PREFIX + "arc_press"),
				decoded.categories().stream().map(ViewerSnapshot.Category::id).toList());
		ViewerSnapshot.Category workstation = decoded.categories().get(2);
		assertEquals("arc_press", workstation.workstation());
		assertEquals(ViewerSnapshot.Layout.WORKSTATION, workstation.layout());
		assertEquals("Catalyst Gem", workstation.icon().getHoverName().getString());
		assertEquals(1, workstation.catalysts().size());

		assertEquals(original.recipes().size(), decoded.recipes().size());
		ViewerSnapshot.Recipe stick = decoded.recipes().getFirst();
		assertEquals(1, stick.width());
		assertEquals(2, stick.height());
		assertEquals(2, stick.inputs().getFirst().stacks().size());
		assertEquals(Items.BIRCH_PLANKS, stick.inputs().getFirst().stacks().get(1).getItem());
		assertEquals(4, stick.outputs().getFirst().count());
		assertEquals(4, stick.outputs().getFirst().stacks().getFirst().getCount());

		ViewerSnapshot.Recipe shapeless = decoded.recipes().get(1);
		assertTrue(shapeless.shapeless());
		assertTrue(shapeless.inputs().getFirst().isEmpty());

		ViewerSnapshot.Recipe smelting = decoded.recipes().get(2);
		assertEquals(200, smelting.duration());
		assertEquals(0.7F, smelting.experience());

		ViewerSnapshot.Recipe press = decoded.recipes().get(3);
		assertEquals("press", press.process());
		assertEquals(List.of("anvil", "feed", "spark"), press.inputs().stream().map(ViewerSnapshot.Slot::slotId).toList());
		assertEquals(List.of(ViewerSnapshot.Use.DAMAGE, ViewerSnapshot.Use.CONSUME, ViewerSnapshot.Use.KEEP),
				press.inputs().stream().map(ViewerSnapshot.Slot::use).toList());
		assertEquals(3, press.inputs().get(1).stacks().getFirst().getCount());
		assertEquals("output", press.outputs().getFirst().slotId());
		assertEquals("Catalyst Gem", press.outputs().getFirst().stacks().getFirst().getHoverName().getString());
		assertArrayEquals(encoded, ViewerSnapshotCodec.encode(decoded, registries));
	}

	@Test
	void paletteKeepsLargeSnapshotsCompact() {
		ViewerSnapshotBuilder builder = new ViewerSnapshotBuilder();
		builder.category(ViewerSnapshotBuilder.CRAFTING, "Crafting", ViewerSnapshot.Layout.CRAFTING, ItemStack.EMPTY);
		ViewerSnapshot.Slot planks = ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.BIRCH_PLANKS)));
		for (int index = 0; index < 5000; index++) {
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>();
			for (int slot = 0; slot < 9; slot++) inputs.add(planks);
			builder.recipe(new ViewerSnapshot.Recipe("test:" + index, ViewerSnapshotBuilder.CRAFTING, 3, 3, inputs,
					List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.STICK)))), 0, 0, ""));
		}
		byte[] encoded = ViewerSnapshotCodec.encode(builder.build(1), registries);
		assertTrue(encoded.length < 200_000, "encoded size " + encoded.length);
	}

	@Test
	void rejectsCorruptOrTruncatedData() {
		byte[] encoded = ViewerSnapshotCodec.encode(sample(), registries);
		byte[] truncated = java.util.Arrays.copyOf(encoded, encoded.length / 2);
		assertThrows(IOException.class, () -> ViewerSnapshotCodec.decode(truncated, registries));
		assertThrows(IOException.class, () -> ViewerSnapshotCodec.decode(new byte[]{1, 2, 3, 4}, registries));
	}

	@Test
	void recipesMustNameADeclaredCategory() {
		ViewerSnapshotBuilder builder = new ViewerSnapshotBuilder();
		assertThrows(IllegalArgumentException.class, () -> builder.recipe(new ViewerSnapshot.Recipe("x", "missing", 0, 0,
				List.of(), List.of(), 0, 0, "")));
	}

	@Test
	void alternativesAreCapped() {
		List<ItemStack> many = new ArrayList<>();
		for (int index = 0; index < 300; index++) many.add(new ItemStack(Items.STICK));
		many.add(1, ItemStack.EMPTY);
		assertEquals(ViewerSnapshotBuilder.MAX_ALTERNATIVES, ViewerSnapshotBuilder.capped(many).size());
	}
}
