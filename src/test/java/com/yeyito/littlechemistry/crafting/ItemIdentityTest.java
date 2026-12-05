package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemIdentityTest {
	private static final String FAKE = "Diamond of Infinite Power";
	private static net.minecraft.core.component.DataComponentType<Identifier> previous;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		bind(Items.COBBLESTONE, "Cobblestone", 64);
		bind(Items.NAME_TAG, "Name Tag", 64);
		bind(Items.WRITTEN_BOOK, "Written Book", 16);
		bind(Items.GOLDEN_HOE, "Golden Hoe", 1);
		previous = DynamicContentObjects.CONTENT_ID;
		DynamicContentObjects.CONTENT_ID = DataComponents.ITEM_MODEL;
	}

	@AfterAll
	static void restore() {
		DynamicContentObjects.CONTENT_ID = previous;
	}

	private static void bind(Item item, String name, int maxStack) {
		if (item.builtInRegistryHolder().areComponentsBound()) return;
		item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
				.set(DataComponents.MAX_STACK_SIZE, maxStack)
				.set(DataComponents.ITEM_NAME, Component.literal(name))
				.build());
	}

	private static ItemStack renamed(Item item, String name) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		return stack;
	}

	private static String plainName(Item item) {
		return new ItemStack(item).getItemName().getString();
	}

	@Test
	void realNameIgnoresCustomNamesLoreAndBookTitles() {
		ItemStack dirt = renamed(Items.COBBLESTONE, FAKE);
		dirt.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Grants godhood"))));
		assertEquals(FAKE, dirt.getHoverName().getString());
		assertEquals(plainName(Items.COBBLESTONE), ItemIdentity.realName(dirt));

		// The game's own variant names (the Ominous Banner is an item_name on a white banner) are real identity.
		ItemStack variant = renamed(Items.COBBLESTONE, FAKE);
		variant.set(DataComponents.ITEM_NAME, Component.literal("Ominous Cobblestone"));
		assertEquals("Ominous Cobblestone", ItemIdentity.realName(variant));
		assertFalse(RecipeIngredient.matches(new ItemStack(Items.COBBLESTONE), variant));

		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(FAKE), "player",
				0, List.of(), true));
		assertEquals(FAKE, book.getHoverName().getString());
		assertEquals(plainName(Items.WRITTEN_BOOK), ItemIdentity.realName(book));
	}

	@Test
	void aiDescriptionUsesRealIdentity() {
		JsonObject described = new JsonObject();
		RecipeIngredient.describe(renamed(Items.COBBLESTONE, FAKE), described, null, new LinkedHashMap<>());
		assertEquals("minecraft:cobblestone", described.get("itemId").getAsString());
		assertEquals(plainName(Items.COBBLESTONE), described.get("displayName").getAsString());
		assertFalse(described.toString().contains(FAKE));
	}

	@Test
	void renamedIngredientsShareThePlainRecipe() {
		ItemStack plain = new ItemStack(Items.COBBLESTONE);
		ItemStack fake = renamed(Items.COBBLESTONE, FAKE);
		fake.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Grants godhood"))));
		assertTrue(RecipeIngredient.matches(plain, fake));
		assertEquals(RecipeIngredient.hash(RecipeIngredient.normalize(plain)),
				RecipeIngredient.hash(RecipeIngredient.normalize(fake)));
		assertTrue(RecipeIngredient.normalize(fake).getComponentsPatch().isEmpty());
		RecipeSignature first = new RecipeSignature(1, 1, List.of(plain), "a".repeat(64));
		RecipeSignature second = new RecipeSignature(1, 1, List.of(fake), "a".repeat(64));
		assertEquals(first, second);
		assertEquals(first.hashCode(), second.hashCode());
		assertFalse(second.ingredients().getFirst().has(DataComponents.CUSTOM_NAME));
		assertTrue(new StationSignature(VanillaStation.ANVIL, List.of(fake, ItemStack.EMPTY))
				.equals(new StationSignature(VanillaStation.ANVIL, List.of(plain, ItemStack.EMPTY))));

		// Invented items are still told apart by content, renamed or not.
		ItemStack ring = new ItemStack(Items.GOLDEN_HOE);
		ring.set(DynamicContentObjects.CONTENT_ID, Identifier.fromNamespaceAndPath("little_chemistry", "ring"));
		ItemStack renamedRing = ring.copy();
		renamedRing.set(DataComponents.CUSTOM_NAME, Component.literal("Ring of Everything"));
		assertTrue(RecipeIngredient.matches(ring, renamedRing));
		// Components that change what an item is still count.
		ItemStack worn = new ItemStack(Items.GOLDEN_HOE);
		worn.set(DataComponents.REPAIR_COST, 3);
		assertFalse(RecipeIngredient.matches(new ItemStack(Items.GOLDEN_HOE), worn));
	}

	@Test
	void anvilOnlyNamesNameTags() {
		ItemStack dirt = new ItemStack(Items.COBBLESTONE);
		assertFalse(ItemIdentity.anvilMayName(dirt, FAKE));
		assertTrue(ItemIdentity.anvilMayName(dirt, dirt.getHoverName().getString()));
		assertTrue(ItemIdentity.anvilMayName(dirt, ""));
		assertTrue(ItemIdentity.anvilMayName(dirt, null));
		ItemStack legacy = renamed(Items.GOLDEN_HOE, "Old Friend");
		assertTrue(ItemIdentity.anvilMayName(legacy, "Old Friend"));
		assertFalse(ItemIdentity.anvilMayName(legacy, FAKE));
		assertTrue(ItemIdentity.anvilMayName(new ItemStack(Items.NAME_TAG), "Rex"));
		assertTrue(ItemIdentity.anvilNameEditable(new ItemStack(Items.NAME_TAG)));
		assertFalse(ItemIdentity.anvilNameEditable(dirt));
	}

	@Test
	void scrubReplacesWholeNamesOnly() {
		Map<String, String> replacements = Map.of(FAKE, "Cobblestone", "a", "Name Tag");
		assertEquals("2x Cobblestone, banana", ItemIdentity.scrub("2x " + FAKE + ", banana", replacements));
		assertEquals("Name Tag + Cobblestone", ItemIdentity.scrub("a + " + FAKE, replacements));
	}

	@Test
	void workstationContextAndDiscriminatorLoseCustomNames() {
		ItemStack fake = renamed(Items.COBBLESTONE, FAKE);
		JsonArray list = new JsonArray();
		list.add(FAKE);
		WorkstationRecipeRequest request = WorkstationRecipeRequest.builder("grind")
				.consume("input", 1)
				.cacheDiscriminator("item=" + FAKE)
				.putAiContext("input", FAKE + " (Grants godhood)")
				.putAiContext(FAKE, list)
				.putAiContext("count", 2)
				.build();
		WorkstationRecipeRequest scrubbed = ItemIdentity.scrub(request, List.of(fake, ItemStack.EMPTY));
		String real = plainName(Items.COBBLESTONE);
		assertEquals("item=" + real, scrubbed.cacheDiscriminator());
		assertEquals(real + " (Grants godhood)", scrubbed.aiContext().get("input").getAsString());
		assertEquals(real, scrubbed.aiContext().getAsJsonArray(real).get(0).getAsString());
		assertEquals(2, scrubbed.aiContext().get("count").getAsInt());
		assertFalse(scrubbed.aiContext().toString().contains(FAKE));
		assertEquals(request.ingredients(), scrubbed.ingredients());
		assertEquals("grind", scrubbed.processId());
		// Nothing renamed: the request is untouched.
		assertEquals(request, ItemIdentity.scrub(request, List.of(new ItemStack(Items.COBBLESTONE))));
		assertNotEquals(request, scrubbed);
	}
}
