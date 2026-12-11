package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntityDisposition;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityMovement;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DynamicNpcSpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	public static DynamicNpcSpec blacksmith() {
		return DynamicNpcSpec.of("Borin Ashbeard", "grumpy dwarf blacksmith", "Hmph. What d'ye want?")
				.withReturningGreeting("Back again? The forge is hot.").withPersonality("Gruff and proud.").withSpeakingStyle("Short, dwarvish.")
				.withKnowledge("Knows ores.").withGoals("Wants coal.").withWorldKnowledge(true).withFollow(true)
				.withTrade(DynamicNpcTrade.of("sword", "minecraft:iron_ingot", 3, "minecraft:iron_sword", 1).withLimit(2))
				.withTrade(DynamicNpcTrade.of("coal", "coal", 8, "minecraft:bread", 2).alsoGives("minecraft:apple", 1))
				.withGift(DynamicNpcGift.of("minecraft:bread", 1, 2));
	}

	@Test
	void builderKeepsEveryFieldAndNormalizesIds() {
		DynamicNpcSpec spec = blacksmith();
		assertEquals("minecraft:coal", spec.trade("coal").wants().getFirst().item());
		assertEquals(2, spec.trade("coal").gives().size());
		assertEquals(2, spec.trade("sword").perPlayer());
		assertEquals(spec.gift("bread"), spec.gift("minecraft:bread"));
		assertTrue(spec.follow());
		assertTrue(spec.itemIds().contains("minecraft:iron_sword"));
	}

	@Test
	void rejectsBrokenPersonas() {
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcSpec.of("", "role", "hi"));
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcSpec.of("x".repeat(33), "role", "hi"));
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcSpec.of("A", "role", "hi")
				.withKnowledge("k".repeat(DynamicNpcSpec.MAX_KNOWLEDGE + 1)));
		assertThrows(IllegalArgumentException.class, () -> blacksmith()
				.withTrade(DynamicNpcTrade.of("sword", "minecraft:dirt", 1, "minecraft:stone", 1)));
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcTrade.of("Bad Id", "dirt", 1, "stone", 1));
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcStack.of("minecraft:dirt", 65));
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcStack.of("not an id!", 1));
		assertThrows(IllegalArgumentException.class, () -> DynamicNpcGift.of("minecraft:bread", 4, 2));
		assertThrows(IllegalArgumentException.class, () -> blacksmith().withGift(DynamicNpcGift.of("bread", 1, 1)));
	}

	@Test
	void returningPlayersGetTheWelcomeBackLine() {
		assertEquals("Back again? The forge is hot.", blacksmith().greetingFor(true));
		assertEquals("Hmph. What d'ye want?", blacksmith().greetingFor(false));
		DynamicNpcSpec plain = DynamicNpcSpec.of("A", "b", "Hello.");
		assertEquals("Hello.", plain.greetingFor(true));
		assertTrue(DynamicNpcJson.encode(plain).get("returningGreeting") == null);
		assertThrows(IllegalArgumentException.class, () -> plain
				.withReturningGreeting("x".repeat(DynamicNpcSpec.MAX_GREETING + 1)));
	}

	@Test
	void formattingCodesAreStripped() {
		DynamicNpcSpec spec = DynamicNpcSpec.of("\u00A7cRed", "role", "hi\u0007");
		assertEquals("Red", spec.name());
		assertEquals("hi", spec.greeting());
	}

	@Test
	void jsonRoundTrip() {
		DynamicNpcSpec spec = blacksmith();
		assertEquals(spec, DynamicNpcJson.decode(DynamicNpcJson.encode(spec)));
		DynamicNpcSpec minimal = DynamicNpcSpec.of("A", "b", "c");
		assertEquals(minimal, DynamicNpcJson.decode(DynamicNpcJson.encode(minimal)));
	}

	@Test
	void catalogRoundTripKeepsThePersona() throws Exception {
		DynamicContentDefinition definition = withNpc(entity(null), blacksmith());
		DynamicContentDefinition decoded = DynamicContentJson.decode(DynamicContentJson.encode(UUID.randomUUID(), 1,
				List.of(definition))).definitions().getFirst();
		assertEquals(blacksmith(), decoded.npc());
		assertNull(DynamicContentJson.decode(DynamicContentJson.encode(UUID.randomUUID(), 1,
				List.of(entity(null)))).definitions().getFirst().npc());
		assertEquals(blacksmith(), definition.withBehaviorSource(definition.behaviorSource()).npc());
	}

	@Test
	void onlyNonVehicleEntitiesTalk() {
		assertThrows(IllegalArgumentException.class,
				() -> NpcVerification.validateFor(blacksmith(), DynamicContentType.ITEM, null));
		NpcVerification.validateFor(blacksmith(), DynamicContentType.ENTITY, entity(null).entity());
		NpcVerification.validateFor(null, DynamicContentType.ITEM, null);
	}

	@Test
	void verifyNamesUnknownItemsAndThinPersonas() {
		List<String> problems = NpcVerification.problems(DynamicNpcSpec.of("A", "b", "c")
						.withTrade(DynamicNpcTrade.of("t", "minecraft:nope", 1, "little_chemistry:self_thing", 1)),
				null, "self_thing", id -> id.equals("minecraft:dirt"));
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("minecraft:nope")));
		assertTrue(problems.stream().noneMatch(problem -> problem.contains("self_thing")));
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("personality")));
		assertTrue(NpcVerification.problems(blacksmith(), null, "x", id -> true).isEmpty());
	}

	static DynamicContentDefinition withNpc(DynamicContentDefinition base, DynamicNpcSpec npc) {
		return new DynamicContentDefinition(base.type(), base.name(), base.displayName(), base.description(),
				base.rarityTier(), base.textureSeed(), base.textureHash(), base.texture(), base.armorDisplayTextureHash(),
				base.armorDisplayTexture(), base.block(), base.item(), base.armor(), base.behaviorSource(),
				base.blockModel(), base.customParticles(), base.workstation(), base.entity(), base.entityModel(),
				base.itemVisuals(), base.storage(), base.armorGeometry(), base.fluid(), base.components(), base.alchemy(),
				base.sounds(), base.playerForm(), base.abilities(), base.enchantment(), base.worldgen(), base.renderFx(),
				base.connections(), base.transport(), base.fx(), base.weather(), base.screens(), base.progression(), base.dimension(), base.art(), npc);
	}

	public static DynamicContentDefinition entity(DynamicNpcSpec npc) {
		DynamicTextureSpec icon = texture(16, 16);
		DynamicEntityProperties entity = new DynamicEntityProperties(
				DynamicEntityMovement.GROUND, DynamicEntityDisposition.PASSIVE,
				0.6F, 1.4F, 1.2F, 20.0, 0.25, 1.0, 0.0, 0.0, 16.0, 0, false,
				Identifier.parse("minecraft:entity.villager.ambient"), Identifier.parse("minecraft:entity.villager.hurt"),
				Identifier.parse("minecraft:entity.villager.death"), List.of());
		java.util.EnumMap<Direction, DynamicBlockModelFace> faces = new java.util.EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("skin", null));
		DynamicBlockModel geometry = new DynamicBlockModel(
				List.of(new DynamicBlockTexture("skin", "2".repeat(64), texture(16, 16))), "skin", faces,
				List.of(new DynamicBlockModelElement(4, 0, 4, 12, 16, 12, false, faces)));
		return new DynamicContentDefinition(DynamicContentType.ENTITY, "dwarf_smith", "Dwarf Smith", "A smith.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), icon, null, null, null, null, null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, entity,
				new DynamicEntityModel(geometry));
	}

	private static DynamicTextureSpec texture(int width, int height) {
		List<String> rows = new java.util.ArrayList<>();
		for (int y = 0; y < height; y++) {
			StringBuilder row = new StringBuilder(width);
			for (int x = 0; x < width; x++) row.append((x + y) % 2);
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("203010FF", "C09060FF"), rows);
	}
}
