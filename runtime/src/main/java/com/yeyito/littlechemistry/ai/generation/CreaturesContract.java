package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/creatures.md}: optional creature mechanics of an entity result. */
final class CreaturesContract {
	static final String PATH = "reference/contracts/creatures.md";

	private static final String TEXT = """
			# Optional creature contract

			A mob's creature mechanics are data on its `DynamicEntityProperties`; the engine runs them natively (AI goals,
			saving, sync, sounds), so write behavior only for what the data cannot say. Chain any of:

			```java
			props = new DynamicEntityProperties(DynamicEntityMovement.SWIMMING, ...)      // or GROUND / FLYING
			    .withStyle(DynamicMovementStyle.SWIMMER)            // see below
			    .withImmunities("#minecraft:is_projectile", "minecraft:lightning_bolt")
			    .withTaming(DynamicTamingSpec.of(0.33, "minecraft:cod", "#minecraft:fishes").withCommands(true, true))
			    .withBreeding(DynamicBreedingSpec.of("minecraft:sweet_berries").withBabies(0.45, 600, 2).withCooldown(300))
			    .withMount(DynamicMountSpec.of(1.4, 9, 1.5).withSaddle(true).withFlight(true).withStamina(20, 1.6)
			        .withSeats(new DynamicVehicleSeat(0, 1.4, 0.3), new DynamicVehicleSeat(0, 1.4, -0.6)))
			    .withBoss(DynamicBossSpec.of("purple", "notched_10").withArena(24).withMusic("theme").withSky(true, false)
			        .withPhases(DynamicBossPhase.of("Awakened", 1.0),
			                    DynamicBossPhase.of("Enraged", 0.5).withColor("red").withStats(1.4, 1.5).withShield(3)
			                        .withMinions(DynamicMinions.of("minecraft:vex", 3, 20, 5))));
			```

			Movement: `SWIMMING` movement uses water navigation (`swimming` is also `DynamicWorldgenSpec` spawn placement
			WATER); styles pick the move control, wander goal, and pose. Ground: `WALK`. Flying: `HOVER` (default; bee),
			`BIRD` (perches, lands, walks), `BAT` (erratic), `GLIDE` (phantom: always moving, circles, swoops). Swimming:
			`SWIMMER` (default; dolphin, squid, shark: pitches along its path, dries out on land), `FISH` (flops on land),
			`AMPHIBIOUS` (walks ashore, never drowns). Swimmers and gliders tilt with their path and bank in turns by
			themselves; draw the rig level, facing -Z.

			Bosses: a boss bar in the display name (shown within the arena + 16 blocks, else 48), health-driven phases that
			only advance (stats, bar colour, shield seconds, minions, music), an arena it never leaves (targets outside it are
			dropped), immunity to suffocation, cramming, drowning, leashes, and portals, and up to 16x16-block hitboxes. Music
			is a `"loop": true` sound of this entity (`sounds.md`) or `"boss"` for Minecraft's boss music. Minions are vanilla
			mob ids or `little_chemistry:<name>`; they are allies and start on the boss's target. Attacks themselves stay
			yours: goals (`EntityGoalsBehavior`) or `entityTick`, reading the phase from the rig source `boss_phase` /
			`CreatureEventBehavior`.

			Pets: the taming items (ids, `#tags`, `little_chemistry:<name>`) tame by chance and tempt. A pet follows and
			teleports to its owner, defends them (unless passive), never hurts the owner or their pets, ignores the owner's
			hits unless sneaking, heals from its taming items, and never despawns. The owner's right-click cycles follow ->
			sit -> guard (sneak-right-click on a mount). Breeding: two adults fed a breeding item breed babies at `babyScale`
			that follow parents and grow up; feeding a baby speeds it up. Tamed parents' babies are tamed.

			Mounts are creatures, not vehicles (vehicles: `entity.md`): right-click to ride (after a saddle when required),
			W/S/A/D move, the view steers, Jump jumps (flyers climb, swimmers rise), Sprint gallops on stamina, looking down
			dives, sneak dismounts; extra seats carry passengers. Its AI pauses while ridden.

			Default goals these add are `DynamicEntityGoals.Default` entries (PANIC, SIT, FOLLOW_OWNER, DEFEND_OWNER,
			ASSIST_OWNER, GUARD, TEMPT, BREED, FOLLOW_PARENT, RETURN_TO_ARENA) you may remove. Rig sources: `swimming`,
			`flying`, `sitting`, `baby`, `saddled`, `boss_phase`. `CreatureEventBehavior.creatureEvent(entity, event)` fires
			on TAMED, TAME_FAILED, COMMAND, BRED (on each baby), GREW_UP, BOSS_PHASE (also phase 0 when a fight starts),
			MINION_SUMMONED, MOUNTED, SADDLED. The carrier is a `TamableAnimal`: `isTame()`, `getOwner()`, `isBaby()`,
			`isSaddled()`, `getControllingPassenger()`.
			`preview` draws creature.png (bar, phases, baby, pose, seats); `verify` checks items, minions, music, damage
			types.
			""";

	private CreaturesContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.creatures() + "\n");
	}
}
