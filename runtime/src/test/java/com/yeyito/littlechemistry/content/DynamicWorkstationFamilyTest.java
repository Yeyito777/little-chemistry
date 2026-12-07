package com.yeyito.littlechemistry.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import com.yeyito.littlechemistry.crafting.WorkstationFamilies;
import com.yeyito.littlechemistry.crafting.WorkstationRecipeSignature;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicWorkstationFamilyTest {
	private static final String WORKSTATION_BEHAVIOR = """
			public final class GeneratedBehaviorImpl implements
					com.yeyito.littlechemistry.behavior.DynamicBehavior,
					com.yeyito.littlechemistry.behavior.WorkstationBehavior,
					com.yeyito.littlechemistry.behavior.WorkstationTickBehavior {
				public GeneratedBehaviorImpl() {}
				public com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest createWorkstationRecipe(
						com.yeyito.littlechemistry.behavior.DynamicWorkstationContext context) {
					return com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest.builder()
							.consume("input", 1).build();
				}
				public void workstationTick(com.yeyito.littlechemistry.behavior.DynamicWorkstationContext context) {
					if (context.recipeStatus() == com.yeyito.littlechemistry.behavior.WorkstationRecipeStatus.READY)
						context.tryCompleteRecipe();
				}
			}
			""";

	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		if (!Items.BONE.builtInRegistryHolder().areComponentsBound()) {
			Items.BONE.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
					.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64).build());
		}
	}

	/** A workstation with the given input slots (id:role pairs) and one output. */
	static DynamicWorkstationSpec station(String... inputs) {
		DynamicWorkstationSpec template = DynamicWorkstationSpecTest.workstation();
		List<DynamicWorkstationSlot> slots = new ArrayList<>();
		int x = 8;
		for (String input : inputs) {
			String[] parts = input.split(":");
			slots.add(new DynamicWorkstationSlot(parts[0], parts.length > 1
					? DynamicWorkstationSlotRole.parse(parts[1]) : DynamicWorkstationSlotRole.INPUT,
					x, 24, 64, true, true, null, null));
			x += 20;
		}
		slots.add(new DynamicWorkstationSlot("result", DynamicWorkstationSlotRole.OUTPUT, 142, 24, 64, false, true,
				null, null));
		return new DynamicWorkstationSpec(slots, template.ui(), template.processDescription(), template.recipePolicy(),
				template.recipeDataSchema(), template.particles());
	}

	static DynamicContentDefinition definition(String name, DynamicWorkstationSpec workstation) {
		return new DynamicContentDefinition(
				DynamicContentType.BLOCK, name, name, "A station.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), null, null, null,
				DynamicBlockProperties.DEFAULT, null, null, WORKSTATION_BEHAVIOR,
				null, List.of(), workstation);
	}

	@Test
	void aMembersOwnWorkingRecipeWinsOverAnAncestorsForTheSameInputs() {
		// Linking an electric grinder to the stone mortar must not turn its cobblestone -> rock_flour into stone_grit.
		int[] asked = {0};
		assertEquals("rock_flour", WorkstationFamilies.runs("rock_flour", true, () -> {
			asked[0]++;
			return "stone_grit";
		}));
		assertEquals(0, asked[0]);
		// Inputs it makes nothing from use the ancestor's recipe: none cached, a rejection, or a deleted output.
		assertEquals("stone_grit", WorkstationFamilies.runs(null, false, () -> "stone_grit"));
		assertEquals("stone_grit", WorkstationFamilies.runs("rejected", false, () -> "stone_grit"));
		// Nothing shared: its own (rejection) stands, or nothing.
		assertEquals("rejected", WorkstationFamilies.runs("rejected", false, () -> null));
		assertNull(WorkstationFamilies.runs(null, false, () -> null));
	}

	@Test
	void recipesFromRoundTripsAndIsOmittedWhenEmpty() {
		DynamicWorkstationSpec plain = station("material", "additive");
		assertFalse(DynamicWorkstationJson.encode(plain).has("recipesFrom"));
		DynamicWorkstationSpec linked = plain.withRecipesFrom(DynamicWorkstationParent.of("stone_mortar",
				Map.of("additive", "material")), DynamicWorkstationParent.of("little_chemistry:rock_crusher"));
		JsonObject encoded = DynamicWorkstationJson.encode(linked);
		assertTrue(encoded.has("recipesFrom"));
		DynamicWorkstationSpec decoded = DynamicWorkstationJson.decode(encoded);
		assertEquals(linked, decoded);
		assertEquals("rock_crusher", decoded.recipesFrom().get(1).workstation());

		DynamicContentDefinition definition = definition("electric_grinder", linked);
		byte[] catalog = DynamicContentJson.encode(UUID.randomUUID(), 3, List.of(definition));
		assertEquals(linked, DynamicContentJson.decode(catalog).definitions().getFirst().workstation());
	}

	@Test
	void recipesFromRejectsBadShapes() {
		DynamicWorkstationSpec plain = station("material");
		assertThrows(IllegalArgumentException.class, () -> plain.withRecipesFrom("a", "a"));
		assertThrows(IllegalArgumentException.class, () -> plain.withRecipesFrom("a", "b", "c", "d", "e"));
		assertThrows(IllegalArgumentException.class, () -> plain.withRecipesFrom(
				DynamicWorkstationParent.of("a", Map.of("result", "material"))));
		assertThrows(IllegalArgumentException.class, () -> DynamicWorkstationParent.of("Stone Mortar"));
		assertThrows(IllegalArgumentException.class, () -> DynamicWorkstationParent.of("a",
				Map.of("x", "material", "y", "material")));
	}

	@Test
	void validateNeedsExistingWorkstationsAndNoLoops() {
		DynamicContentDefinition mortar = definition("stone_mortar", station("material", "additive"));
		Map<String, DynamicContentDefinition> catalog = new HashMap<>(Map.of("stone_mortar", mortar));
		WorkstationFamilies.validate("electric_grinder", station("material").withRecipesFrom("stone_mortar"),
				catalog::get);
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.validate("electric_grinder",
				station("material").withRecipesFrom("missing"), catalog::get));
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.validate("stone_mortar",
				station("material").withRecipesFrom("stone_mortar"), catalog::get));
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.validate("electric_grinder",
				station("material").withRecipesFrom(DynamicWorkstationParent.of("stone_mortar",
						Map.of("material", "result"))), catalog::get));
		catalog.put("electric_grinder", definition("electric_grinder",
				station("material").withRecipesFrom("stone_mortar")));
		// The mortar may not now share the grinder's recipes: that would be a loop.
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.validate("stone_mortar",
				station("material", "additive").withRecipesFrom("electric_grinder"), catalog::get));
	}

	@Test
	void slotsMapExplicitlyThenByIdThenByRoleOrder() {
		DynamicWorkstationSpec parent = station("material", "additive", "fuel:fuel");
		Map<String, String> byId = WorkstationFamilies.slotMap(station("additive", "material"), parent, Map.of());
		assertEquals(Map.of("additive", "additive", "material", "material"), byId);
		Map<String, String> byRole = WorkstationFamilies.slotMap(station("rock", "coal:fuel"), parent, Map.of());
		assertEquals(Map.of("rock", "material", "coal", "fuel"), byRole);
		Map<String, String> explicit = WorkstationFamilies.slotMap(station("rock", "material"), parent,
				Map.of("rock", "material"));
		assertEquals("material", explicit.get("rock"));
		assertEquals("additive", explicit.get("material"));
	}

	@Test
	void ancestorsComposeSlotMapsAndSurviveLoops() {
		DynamicContentDefinition mortar = definition("stone_mortar", station("material"));
		DynamicContentDefinition grinder = definition("electric_grinder",
				station("hopper").withRecipesFrom("stone_mortar"));
		DynamicContentDefinition mill = definition("plasma_mill",
				station("feed").withRecipesFrom(DynamicWorkstationParent.of("electric_grinder", Map.of("feed", "hopper"))));
		Map<String, DynamicContentDefinition> catalog = Map.of("stone_mortar", mortar, "electric_grinder", grinder,
				"plasma_mill", mill);
		List<WorkstationFamilies.Link> links = WorkstationFamilies.ancestors(mill, catalog::get);
		assertEquals(List.of("electric_grinder", "stone_mortar"),
				links.stream().map(link -> link.ancestor().name()).toList());
		assertEquals(Map.of("feed", "hopper"), links.get(0).childToAncestor());
		assertEquals(Map.of("feed", "material"), links.get(1).childToAncestor());
		assertEquals(List.of("electric_grinder", "plasma_mill"), WorkstationFamilies.descendants("stone_mortar",
				catalog.values(), catalog::get).stream().map(DynamicContentDefinition::name).sorted().toList());

		// A loop written by hand into a catalog never hangs lookups.
		DynamicContentDefinition a = definition("a", station("material").withRecipesFrom("b"));
		DynamicContentDefinition b = definition("b", station("material").withRecipesFrom("a"));
		Map<String, DynamicContentDefinition> looped = Map.of("a", a, "b", b);
		assertEquals(List.of("b"), WorkstationFamilies.ancestors(a, looped::get).stream()
				.map(link -> link.ancestor().name()).toList());
	}

	@Test
	void familyKeysMatchItemsAndCountsAcrossSlotNamesButNotProcesses() {
		var parentRecipe = List.of(new WorkstationRecipeSignature.Ingredient("material", new ItemStack(Items.BONE), 1,
				WorkstationRecipeRequest.IngredientUse.CONSUME));
		var childCapture = List.of(new WorkstationRecipeSignature.Ingredient("hopper", new ItemStack(Items.BONE), 1,
				WorkstationRecipeRequest.IngredientUse.KEEP));
		var childTwoBones = List.of(new WorkstationRecipeSignature.Ingredient("hopper", new ItemStack(Items.BONE), 2,
				WorkstationRecipeRequest.IngredientUse.CONSUME));
		Map<String, String> map = Map.of("hopper", "material");
		assertEquals(WorkstationFamilies.key(parentRecipe, null), WorkstationFamilies.key(childCapture, map));
		assertNotEquals(WorkstationFamilies.key(parentRecipe, null), WorkstationFamilies.key(childTwoBones, map));
		assertNull(WorkstationFamilies.key(childCapture, Map.of()));
		Map<String, String> inverse = WorkstationFamilies.invert(map);
		assertEquals("hopper", inverse.get("material"));
	}

	@Test
	void parentRecipeDataIsAdaptedToTheChildSchema() {
		DynamicWorkstationRecipeDataSchema child = new DynamicWorkstationRecipeDataSchema(JsonParser.parseString("""
				{"type":"object","properties":{
				  "turns":{"type":"integer","minimum":2,"maximum":20},
				  "powderColor":{"type":"string","minLength":6,"maxLength":6},
				  "mode":{"type":"string","enum":["fine","coarse"]},
				  "hot":{"type":"boolean"}},
				 "required":["turns","powderColor","mode"]}""").getAsJsonObject());
		JsonObject mortar = JsonParser.parseString("{\"strokes\":12,\"powderColor\":\"C9733F\"}").getAsJsonObject();
		JsonObject adapted = WorkstationFamilies.adaptRecipeData(child, mortar);
		child.validateValue(adapted);
		assertEquals("C9733F", adapted.get("powderColor").getAsString());
		assertEquals(11, adapted.get("turns").getAsInt());
		assertEquals("fine", adapted.get("mode").getAsString());
		assertFalse(adapted.has("strokes"));
		JsonObject fitting = JsonParser.parseString("{\"turns\":5,\"powderColor\":\"FFFFFF\",\"mode\":\"coarse\"}")
				.getAsJsonObject();
		assertEquals(fitting, WorkstationFamilies.adaptRecipeData(child, fitting));
	}

	@Test
	void definitionEditsReplaceOnlyTheWorkstationAndDropDeletedLinks() {
		DynamicContentDefinition grinder = definition("electric_grinder", station("material"));
		DynamicWorkstationSpec linked = grinder.workstation().withRecipesFrom("stone_mortar");
		DynamicContentDefinition relinked = DynamicWorkstationFamilyEdits.withWorkstation(grinder, linked);
		assertEquals(linked, relinked.workstation());
		assertEquals(grinder.name(), relinked.name());
		assertEquals(grinder.behaviorSource(), relinked.behaviorSource());
		assertEquals(grinder.block(), relinked.block());

		DynamicContentDefinition mortar = definition("stone_mortar", station("material"));
		DynamicWorkstationFamilyEdits.Changed changed = DynamicWorkstationFamilyEdits.dropLinksTo(
				List.of(relinked, mortar), Set.of("stone_mortar"));
		assertEquals(1, changed.changed().size());
		assertTrue(changed.changed().getFirst().workstation().recipesFrom().isEmpty());
		assertNull(DynamicWorkstationFamilyEdits.dropLinksTo(List.of(relinked, mortar), Set.of("other")));
	}
}
