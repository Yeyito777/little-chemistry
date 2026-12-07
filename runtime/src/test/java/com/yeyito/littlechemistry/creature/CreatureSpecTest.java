package com.yeyito.littlechemistry.creature;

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
import com.yeyito.littlechemistry.content.DynamicVehicleFuel;
import com.yeyito.littlechemistry.content.DynamicVehicleSeat;
import com.yeyito.littlechemistry.content.DynamicVehicleSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.BossEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CreatureSpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static DynamicEntityProperties props(DynamicEntityMovement movement, DynamicEntityDisposition disposition,
			float width, float height) {
		return new DynamicEntityProperties(movement, disposition, width, height, Math.min(height, 1.0F), 40.0, 0.3, 4.0,
				2.0, 0.2, 32.0, 5, false, Identifier.parse("minecraft:entity.cod.ambient"),
				Identifier.parse("minecraft:entity.cod.hurt"), Identifier.parse("minecraft:entity.cod.death"), List.of());
	}

	@Test
	void everyCreatureMechanicSurvivesTheCatalog() {
		DynamicEntityProperties serpent = props(DynamicEntityMovement.SWIMMING, DynamicEntityDisposition.NEUTRAL, 2.0F, 1.2F)
				.withStyle(DynamicMovementStyle.SWIMMER)
				.withImmunities("#minecraft:is_projectile", "minecraft:lightning_bolt")
				.withTaming(DynamicTamingSpec.of(0.25, "minecraft:cod", "#minecraft:fishes").withCommands(true, true))
				.withBreeding(DynamicBreedingSpec.of("little_chemistry:sea_kelp_cake").withBabies(0.4, 300, 2)
						.withCooldown(120))
				.withMount(DynamicMountSpec.of(1.1, 12, 1.0).withSaddle(true).withSwimming(true).withStamina(30, 1.8)
						.withSeats(new DynamicVehicleSeat(0, 1.1, 0.3), new DynamicVehicleSeat(0, 1.1, -0.7)));
		DynamicEntityProperties boss = props(DynamicEntityMovement.FLYING, DynamicEntityDisposition.HOSTILE, 12.0F, 6.0F)
				.withStyle(DynamicMovementStyle.GLIDE)
				.withBoss(DynamicBossSpec.of("purple", "notched_10").withArena(30).withMusic("theme").withSky(true, true)
						.withPhases(DynamicBossPhase.of("Soaring", 1.0),
								DynamicBossPhase.of("Storm", 0.5).withColor("red").withStats(1.5, 2.0).withShield(3)
										.withMinions(DynamicMinions.of("minecraft:vex", 3, 15, 6)).withMusic("storm")));
		for (DynamicEntityProperties original : List.of(serpent, boss)) {
			DynamicEntityProperties decoded = roundTrip(original);
			assertEquals(original, decoded);
			assertEquals(original.creature(), decoded.creature());
		}
		assertEquals(DynamicMovementStyle.SWIMMER, roundTrip(serpent).style());
		assertEquals(2, roundTrip(serpent).creature().mount().seats().size());
		assertEquals(DynamicMovementStyle.HOVER, props(DynamicEntityMovement.FLYING, DynamicEntityDisposition.PASSIVE,
				1, 1).style());
		assertNull(props(DynamicEntityMovement.GROUND, DynamicEntityDisposition.PASSIVE, 1, 1).creature());
	}

	@Test
	void vehicleFuelAcceptsItemTags() {
		DynamicVehicleSpec boat = DynamicVehicleSpec.boat(10, 4, 60).withFuel(100, 1,
				Map.of("#minecraft:logs", 20.0, "minecraft:coal", 40.0));
		assertEquals(20.0, boat.fuel().tags().get(Identifier.parse("minecraft:logs")));
		assertEquals(40.0, boat.fuel().items().get(Identifier.parse("minecraft:coal")));
		DynamicEntityProperties vehicle = DynamicEntityProperties.vehicle(2, 1, 20, 0, false,
				Identifier.parse("minecraft:entity.boat.paddle_water"), Identifier.parse("minecraft:block.wood.hit"),
				Identifier.parse("minecraft:block.wood.break"), boat);
		DynamicVehicleFuel decoded = roundTrip(vehicle).vehicle().fuel();
		assertEquals(boat.fuel(), decoded);
	}

	@Test
	void itemKeysMatchIdsTagsAndRejectGarbage() {
		DynamicItemMatcher fish = DynamicItemMatcher.parse("#minecraft:fishes");
		assertTrue(fish.tag());
		assertEquals("#minecraft:fishes", fish.toString());
		assertFalse(DynamicItemMatcher.parse("minecraft:bone").tag());
		assertTrue(DynamicItemMatcher.parse("little_chemistry:kelp_cake").generated());
		assertThrows(IllegalArgumentException.class, () -> DynamicItemMatcher.parse("Not An Id"));
	}

	@Test
	void validationReportsEveryProblemAtOnce() {
		var outcome = ValidationProblems.collect(() -> props(DynamicEntityMovement.GROUND,
				DynamicEntityDisposition.PASSIVE, 1, 1)
				.withStyle(DynamicMovementStyle.FISH)
				.withTaming(new DynamicTamingSpec(List.of(), 2.0, true, true))
				.withBoss(DynamicBossSpec.of("magenta", "progress").withPhases(DynamicBossPhase.of("A", 0.8),
						DynamicBossPhase.of("B", 0.9))));
		List<String> problems = outcome.problems();
		assertTrue(problems.stream().anyMatch(p -> p.contains("fish belongs to swimming")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("Taming needs 1-8")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("Taming chance")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("boss bar color 'magenta'")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("strictly decreasing")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("first boss phase")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("guarding pet must be neutral")), problems.toString());
	}

	@Test
	void bossesMayBeBigUpToSixteenBlocks() {
		assertThrows(IllegalArgumentException.class, () -> props(DynamicEntityMovement.GROUND,
				DynamicEntityDisposition.HOSTILE, 17, 6));
		DynamicEntityProperties titan = props(DynamicEntityMovement.GROUND, DynamicEntityDisposition.HOSTILE, 12, 9)
				.withBoss(DynamicBossSpec.of("red", "progress"));
		assertEquals(12.0F, titan.width());
		assertEquals(BossEvent.BossBarColor.RED, DynamicBossSpec.color("RED"));
	}

	@Test
	void bossPhasesAdvanceByHealth() {
		DynamicBossSpec boss = DynamicBossSpec.of("blue", "progress").withPhases(DynamicBossPhase.of("one", 1.0),
				DynamicBossPhase.of("two", 0.66), DynamicBossPhase.of("three", 0.33));
		assertEquals(0, boss.phaseFor(1.0));
		assertEquals(0, boss.phaseFor(0.7));
		assertEquals(1, boss.phaseFor(0.66));
		assertEquals(2, boss.phaseFor(0.1));
		assertEquals(48.0, boss.barRange());
		assertEquals(36.0, boss.withArena(20).barRange());
	}

	@Test
	void petCommandsCycleOnlyThroughAllowedModes() {
		DynamicTamingSpec both = DynamicTamingSpec.of(1, "minecraft:bone").withCommands(true, true);
		assertEquals(CreatureRuntime.PetMode.SIT, CreatureInteractions.nextMode(CreatureRuntime.PetMode.FOLLOW, both));
		assertEquals(CreatureRuntime.PetMode.GUARD, CreatureInteractions.nextMode(CreatureRuntime.PetMode.SIT, both));
		assertEquals(CreatureRuntime.PetMode.FOLLOW, CreatureInteractions.nextMode(CreatureRuntime.PetMode.GUARD, both));
		DynamicTamingSpec guardOnly = DynamicTamingSpec.of(1, "minecraft:bone").withCommands(false, true);
		assertEquals(CreatureRuntime.PetMode.GUARD, CreatureInteractions.nextMode(CreatureRuntime.PetMode.FOLLOW, guardOnly));
		assertEquals(CreatureRuntime.PetMode.FOLLOW, CreatureInteractions.nextMode(CreatureRuntime.PetMode.GUARD, guardOnly));
	}

	@Test
	void mountJumpsReachTheirHeightAndSteerAlongTheView() {
		for (double blocks : new double[] {1.0, 1.25, 3.0, 6.0}) {
			assertEquals(blocks, MountPhysics.apex(MountPhysics.jumpVelocity(blocks)), 0.05);
		}
		assertEquals(0.42, MountPhysics.jumpVelocity(1.25), 0.03);
		DynamicMountSpec flyer = DynamicMountSpec.of(1, 20, 1).withFlight(true);
		MountPhysics.Motion motion = new MountPhysics.Motion(0, 0, 0);
		for (int tick = 0; tick < 60; tick++) {
			MountPhysics.steer(flyer, MountPhysics.Mode.FLY, 1, 0, false, false, true, 0.0F, 30.0F, motion);
		}
		assertTrue(motion.vz > 0.8, "yaw 0 faces +Z: " + motion.vz);
		assertTrue(motion.vy < -0.4, "looking down dives: " + motion.vy);
		assertEquals(Math.cos(Math.toRadians(30)) * 1.0, motion.vz, 0.02);
		MountPhysics.Motion right = new MountPhysics.Motion(0, 0, 0);
		for (int tick = 0; tick < 60; tick++) {
			MountPhysics.steer(flyer, MountPhysics.Mode.FLY, 0, 1, false, false, true, 0.0F, 0.0F, right);
		}
		assertTrue(right.vx < -0.5, "strafing right at yaw 0 goes -X: " + right.vx);
		assertEquals(MountPhysics.Mode.WALK, MountPhysics.mode(flyer, true, false, false));
		assertEquals(MountPhysics.Mode.FLY, MountPhysics.mode(flyer, true, false, true));
		assertEquals(10.0 / 43.17, MountPhysics.walkAttribute(DynamicMountSpec.of(1, 10, 1), false), 1.0E-6);
	}

	private static DynamicEntityProperties roundTrip(DynamicEntityProperties entity) {
		DynamicTextureSpec skin = new DynamicTextureSpec(List.of("204060FF", "A0E0FFFF"),
				java.util.Collections.nCopies(16, "0101010101010101"));
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("skin", null));
		DynamicBlockModel geometry = new DynamicBlockModel(List.of(new DynamicBlockTexture("skin", "2".repeat(64), skin)),
				"skin", faces, List.of(new DynamicBlockModelElement(2, 0, 2, 14, 16, 14, false, faces)));
		DynamicContentDefinition definition = new DynamicContentDefinition(DynamicContentType.ENTITY, "creature_test",
				"Creature Test", "A test.", DynamicRarity.RARE, 0L, "0".repeat(64), skin, null, null, null, null, null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, entity,
				new DynamicEntityModel(geometry));
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 3, List.of(definition));
		return DynamicContentJson.decode(encoded).definitions().getFirst().entity();
	}
}
