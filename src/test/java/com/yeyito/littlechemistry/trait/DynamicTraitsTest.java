package com.yeyito.littlechemistry.trait;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicTraitsTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static net.minecraft.world.entity.EntityType<?> entity(String id) {
		return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(
				net.minecraft.resources.Identifier.withDefaultNamespace(id));
	}

	private static Map<String, DynamicTraitDefinition> builtIns() {
		Map<String, DynamicTraitDefinition> known = new LinkedHashMap<>();
		for (DynamicTraitDefinition definition : DynamicTraitRegistry.BUILT_IN) known.put(definition.name(), definition);
		return known;
	}

	@Test
	void setValuesReadAsNumbersAndText() {
		DynamicTraitSet set = DynamicTraitSet.of("magnetic").with("metal", "pyrite").with("heat_source", 3)
				.with("magical", 2.5);
		assertTrue(set.has("magnetic"));
		assertEquals(1.0, set.value("magnetic"));
		assertEquals(3.0, set.value("heat_source"));
		assertEquals("3", set.raw("heat_source"));
		assertEquals(2.5, set.value("magical"));
		assertEquals("pyrite", set.raw("metal"));
		assertEquals(0.0, set.value("cold"));
		assertFalse(set.without("magnetic").has("magnetic"));
		assertEquals("heat_source(3), magical(2.5), magnetic, metal(pyrite)", set.toString());
	}

	@Test
	void codecsRoundTrip() {
		DynamicTraitSet set = DynamicTraitSet.of("magnetic").with("metal", "pyrite")
				.coin(DynamicTraitDefinition.of("resonant", DynamicTraitType.NUMBER, "Rings when struck; pitch in Hz")
						.distinctFrom("electric"))
				.with("resonant", 440);
		JsonElement json = DynamicTraitSet.CODEC.encodeStart(JsonOps.INSTANCE, set).getOrThrow();
		assertEquals(set, DynamicTraitSet.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
		ByteBuf buffer = Unpooled.buffer();
		DynamicTraitSet.STREAM_CODEC.encode(buffer, set);
		assertEquals(set, DynamicTraitSet.STREAM_CODEC.decode(buffer));
		buffer.release();
	}

	@Test
	void rejectsBadNamesAndLimits() {
		assertThrows(IllegalArgumentException.class, () -> DynamicTraitSet.of("Magnetic"));
		assertThrows(IllegalArgumentException.class, () -> DynamicTraitSet.of("x"));
		assertThrows(IllegalArgumentException.class, () -> DynamicTraitDefinition.of("glowy", DynamicTraitType.FLAG, ""));
		DynamicTraitSet set = DynamicTraitSet.EMPTY;
		for (int index = 0; index < DynamicTraitSet.MAX_COINED; index++) {
			set = set.coin("coined_" + (char) ('a' + index), DynamicTraitType.FLAG, "test trait");
		}
		DynamicTraitSet full = set;
		assertThrows(IllegalArgumentException.class, () -> full.coin("coined_z", DynamicTraitType.FLAG, "test"));
	}

	@Test
	void builtInsAreNotNearDuplicatesOfEachOther() {
		List<String> names = DynamicTraitRegistry.BUILT_IN.stream().map(DynamicTraitDefinition::name).toList();
		for (String name : names) {
			assertNull(TraitNames.nearDuplicate(name, names.stream().filter(other -> !other.equals(name)).toList()),
					name);
		}
	}

	@Test
	void nearDuplicatesAreCaught() {
		var names = builtIns().keySet();
		assertEquals("magnetic", TraitNames.nearDuplicate("magnetized", names));
		assertEquals("heat_source", TraitNames.nearDuplicate("hot", names));
		assertEquals("toxic", TraitNames.nearDuplicate("poisonous", names));
		assertEquals("radioactive", TraitNames.nearDuplicate("radioactiv", names));
		assertEquals("metal", TraitNames.nearDuplicate("metallic", names));
		assertNull(TraitNames.nearDuplicate("resonant", names));
		assertNull(TraitNames.nearDuplicate("bouncy", names));
	}

	@Test
	void verificationNamesEveryProblem() {
		DynamicTraitSet set = DynamicTraitSet.of("magnetized").with("heat_source", "very").with("conductive", "5")
				.with("fuel").coin("hot", DynamicTraitType.NUMBER, "Hot stuff");
		List<String> problems = TraitVerification.problems(set, null, builtIns());
		String all = String.join("\n", problems);
		assertTrue(all.contains("Unknown trait 'magnetized'") && all.contains("did you mean 'magnetic'"), all);
		assertTrue(all.contains("'heat_source' takes a number"), all);
		assertTrue(all.contains("'conductive' is a flag"), all);
		assertTrue(all.contains("'fuel' needs its burn time"), all);
		assertTrue(all.contains("Coined trait 'hot' looks like the existing trait 'heat_source'"), all);
	}

	@Test
	void distinctFromSilencesNearDuplicateAndCoinsAreUsable() {
		DynamicTraitSet set = DynamicTraitSet.EMPTY
				.coin(DynamicTraitDefinition.of("magnetized", DynamicTraitType.NUMBER,
						"Was magnetized by a lodestone and now attracts magnetic things itself; strength")
						.distinctFrom("magnetic"))
				.with("magnetized", 3).with("magnetic");
		assertEquals(List.of(), TraitVerification.problems(set, null, builtIns()));
		assertEquals(1, TraitVerification.problems(DynamicTraitSet.EMPTY.coin("magnetic", DynamicTraitType.FLAG, "dup"),
				null, builtIns()).size());
	}

	@Test
	void behaviorTraitNamesAreChecked() {
		String source = """
				public final class GeneratedBehaviorImpl {
				    void tick(Object stack, Object level) {
				        if (DynamicTraits.has(stack, "magnetic") && !DynamicTraits.has(stack, "magnetised")) {
				            DynamicTraits.set(stack, "charged_up", 2);
				            say(Component.literal("burning"));
				        }
				        int n = Sensors.traitItems(level, null, 4, "fuel");
				        int m = Sensors.entities(level, null, 4, "trait:hott");
				    }
				}
				""";
		List<String> problems = TraitVerification.problems(DynamicTraitSet.EMPTY, source, builtIns());
		String all = String.join("\n", problems);
		assertEquals(3, problems.size(), all);
		assertTrue(all.contains("\"trait:hott\""), all);
		assertTrue(all.contains("asks about trait 'magnetised'") && all.contains("'magnetic'"), all);
		assertTrue(all.contains("gives trait 'charged_up'"), all);
		assertEquals(java.util.Set.of("charged_up", "fuel", "hott", "magnetic", "magnetised"),
				TraitVerification.mentionedTraits(source));
		// A block-connection trait ("trait:hott" in DynamicBlockConnections.traits) is not a sensor typo.
		assertEquals(2, TraitVerification.problems(DynamicTraitSet.EMPTY, source, builtIns(), java.util.Set.of("hott")).size());
	}

	@Test
	void vanillaDefaults() {
		DynamicTraitSet iron = VanillaTraits.item(Items.IRON_INGOT);
		assertEquals("iron", iron.raw("metal"));
		assertTrue(iron.has("magnetic") && iron.has("conductive"));
		assertEquals("gold", VanillaTraits.item(Items.GOLD_INGOT).raw("metal"));
		assertFalse(VanillaTraits.item(Items.GOLD_INGOT).has("magnetic"));
		assertEquals(15.0, VanillaTraits.item(Items.LAVA_BUCKET).value("heat_source"));
		assertTrue(VanillaTraits.item(Items.OAK_PLANKS).has("organic"));
		assertTrue(VanillaTraits.item(Items.DIAMOND_SWORD).has("sharp"));
		assertEquals("diamond", VanillaTraits.item(Items.DIAMOND_SWORD).raw("gem"));
		assertEquals(10.0, VanillaTraits.item(Items.LODESTONE).value("magnetic"));
		assertFalse(VanillaTraits.item(Items.STONE).has("metal"));
		assertFalse(VanillaTraits.item(Items.IRON_GOLEM_SPAWN_EGG).has("metal"));
		assertEquals(15.0, VanillaTraits.fluid(Fluids.LAVA.defaultFluidState()).value("heat_source"));
		assertTrue(VanillaTraits.block(Blocks.ICE.defaultBlockState()).has("cold"));
		assertTrue(VanillaTraits.block(Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true))
				.has("heat_source"));
		assertFalse(VanillaTraits.block(Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false))
				.has("heat_source"));
		assertEquals(15.0, VanillaTraits.block(Blocks.GLOWSTONE.defaultBlockState()).value("luminous"));
		assertTrue(VanillaTraits.entity(entity("blaze")).has("heat_source"));
		assertTrue(VanillaTraits.entity(entity("zombie")).has("cursed"));
		assertTrue(VanillaTraits.entity(entity("cow")).has("organic"));
		assertTrue(VanillaTraits.entity(entity("iron_golem")).has("magnetic"));
		assertNotNull(DynamicTraitRegistry.find("magnetic"));
	}
}
