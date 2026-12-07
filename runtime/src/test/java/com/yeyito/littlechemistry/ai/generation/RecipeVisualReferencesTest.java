package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RecipeVisualReferencesTest {
	@TempDir
	Path workspace;

	private String section(RecipeVisualReferences.Bundle bundle) {
		try {
			return bundle.promptSection(workspace);
		} catch (IOException failure) {
			throw new AssertionError(failure);
		}
	}

	private String entitySection(RecipeVisualReferences.Bundle bundle) {
		try {
			return bundle.entityReferenceSection(workspace);
		} catch (IOException failure) {
			throw new AssertionError(failure);
		}
	}

	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		if (!Items.OAK_BOAT.builtInRegistryHolder().areComponentsBound()) {
			Items.OAK_BOAT.builtInRegistryHolder().bindComponents(
					DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 1).build());
		}
	}

	@Test
	void exactReferenceBytesProduceAStableValidatedRequestDigest() {
		var leather = JsonParser.parseString("""
				{"grid":[{"itemId":"minecraft:leather"}]}
				""").getAsJsonObject();
		var string = JsonParser.parseString("""
				{"grid":[{"itemId":"minecraft:string"}]}
				""").getAsJsonObject();

		RecipeVisualReferences.Bundle leatherReferences = RecipeVisualReferences.forRequest(leather);
		String leatherDigest = leatherReferences.digest();
		String stringDigest = RecipeVisualReferences.forRequest(string).digest();
		assertFalse(section(leatherReferences).contains("minecraft:item/leather_boots"));
		assertTrue(entitySection(leatherReferences).isEmpty());
		assertNotEquals(leatherDigest, stringDigest);

		leather.addProperty("visualReferenceDigest", leatherDigest);
		assertDoesNotThrow(() -> RecipeVisualReferences.forRequest(leather));
		leather.addProperty("visualReferenceDigest", stringDigest);
		assertThrows(IllegalArgumentException.class, () -> RecipeVisualReferences.forRequest(leather));
	}

	@Test
	void aWorkstationFamilysRecipesDoNotCountAsThisRecipesArtwork() {
		var own = JsonParser.parseString("""
				{"slots":{"material":{"itemId":"minecraft:cobblestone"}}}
				""").getAsJsonObject();
		String digest = RecipeVisualReferences.forRequest(own).digest();
		var withFamily = JsonParser.parseString("""
				{"slots":{"material":{"itemId":"minecraft:cobblestone"}},
				 "familyRecipes":[{"inputs":{"material":{"itemId":"minecraft:bone"}},
				                   "result":{"itemId":"minecraft:bone_meal"}}]}
				""").getAsJsonObject();
		withFamily.addProperty("visualReferenceDigest", digest);

		assertEquals(digest, assertDoesNotThrow(() -> RecipeVisualReferences.forRequest(withFamily)).digest());
		assertTrue(withFamily.has("familyRecipes"));
	}

	@Test
	void anExplicitEquippableAssetSuppliesEveryAssociatedTextualLayer() {
		var recipe = JsonParser.parseString("""
				{"grid":[{"itemId":"minecraft:golden_nautilus_armor",
				          "equipmentAssetId":"minecraft:gold"}]}
				""").getAsJsonObject();

		String section = section(RecipeVisualReferences.forRequest(recipe));

		assertTrue(section.contains("item/golden_nautilus_armor"));
		assertTrue(section.contains("entity/equipment/humanoid/gold"));
		assertTrue(section.contains("entity/equipment/nautilus_body/gold"));
	}

	@Test
	void nativeBoatIngredientsSupplyTheirWorldRenderSheetTextually() {
		var recipe = JsonParser.parseString("""
				{"grid":[{"itemId":"minecraft:oak_boat"}]}
				""").getAsJsonObject();

		String section = section(RecipeVisualReferences.forRequest(recipe));
		RecipeVisualReferences.Bundle bundle = RecipeVisualReferences.forRequest(recipe);

		assertTrue(section.contains("item/oak_boat"));
		assertTrue(section.contains("entity/boat/oak"));
		assertFalse(section.contains("nativeModel"), "entity geometry belongs only in focused post-selection context");
		assertTrue(entitySection(bundle).contains("net.minecraft.client.model.object.boat.BoatModel"));
		assertTrue(entitySection(bundle).contains("createBoatModel"));
		assertTrue(entitySection(bundle).contains("texOffs"));
		assertTrue(entitySection(bundle).contains("\"texturePng\""));
		assertTrue(Files.isRegularFile(workspace.resolve("reference/vanilla/entity/boat/oak.png")));
		assertTrue(entitySection(bundle).contains("rotationDegrees"));
	}

	@Test
	void chestBoatAndChestRaftIngredientsUseTheirActualWorldRenderSheets() {
		var recipe = JsonParser.parseString("""
				{"grid":[
				  {"itemId":"minecraft:oak_chest_boat"},
				  {"itemId":"minecraft:bamboo_chest_raft"}
				]}
				""").getAsJsonObject();

		String section = section(RecipeVisualReferences.forRequest(recipe));

		assertTrue(section.contains("entity/chest_boat/oak"));
		assertTrue(section.contains("entity/chest_boat/bamboo"));
		assertFalse(section.contains("entity/boat/oak"));
	}

	@Test
	void nativeCarrierProfilesPreserveInstalledModNamespaces() {
		var profile = MinecraftReferenceExporter.nativeEntityProfiles(
				Identifier.fromNamespaceAndPath("example_mod", "cedar_chest_boat")).getFirst();

		assertTrue(profile.texturePath().equals("example_mod/entity/chest_boat/cedar.json"));
		assertTrue(profile.modelClass().endsWith("BoatModel"));
		assertTrue(profile.factoryMethod().equals("createChestBoatModel"));
	}

	@Test
	void savedRecipesKeepTheirKeyWhenIngredientArtworkChanged() {
		List<ItemStack> ingredients = List.of(new ItemStack(Items.OAK_BOAT));
		String current = RecipeVisualReferences.digestForStacks(ingredients);
		String stale = "0".repeat(64);

		assertEquals(current, RecipeVisualReferences.migrateCompatibleDigestForStacks(ingredients, stale));
		assertEquals(current, RecipeVisualReferences.migrateCompatibleDigestForStacks(ingredients, current));
	}

	@Test
	void minecraftItemDefinitionGraphSuppliesBlockAndAnimatedStateTextures() {
		var recipe = JsonParser.parseString("""
				{"grid":[
				  {"itemId":"minecraft:furnace"},
				  {"itemId":"minecraft:fishing_rod"},
				  {"itemId":"minecraft:bundle"},
				  {"itemId":"minecraft:stick","itemModelId":"minecraft:brush"}
				]}
				""").getAsJsonObject();

		String section = section(RecipeVisualReferences.forRequest(recipe));

		assertTrue(section.contains("block/furnace_front"));
		assertTrue(section.contains("item/fishing_rod_cast"));
		assertTrue(section.contains("item/bundle_open_front"));
		assertTrue(section.contains("item/bundle_open_back"));
		assertTrue(section.contains("item/brush"));
	}
}
