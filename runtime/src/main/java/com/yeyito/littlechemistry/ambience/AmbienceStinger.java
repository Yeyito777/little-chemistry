package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.List;

/**
 * A rule for one-shot sounds that happen now and then: a distant howl, a creak behind the player, a drip near water.
 * A timer waits a random {@code minInterval..maxInterval} seconds; when it runs out and the condition holds, the stinger
 * fires with probability {@code chance} (otherwise the timer starts again), else it checks again within a few seconds.
 *
 * @param id          short id unique in the atmosphere
 * @param sounds      1-8 sound references (as for bed layers); each firing picks one at random
 * @param minVolume   volume range 0-1 of a firing
 * @param maxVolume
 * @param minPitch    pitch range 0.5-2 of a firing
 * @param maxPitch
 * @param minInterval seconds between firings, 1-3600
 * @param maxInterval
 * @param chance      0-1 probability a due firing really happens
 * @param placement   where it sounds from
 * @param minDistance blocks from the listener (0-128) for AROUND/BEHIND/ABOVE/BELOW; the sound gets quieter with
 *                    distance (half as loud at 16 blocks, a quarter at 48) and pans with direction
 * @param maxDistance
 * @param blocks      for AT_BLOCK: block ids, {@code #tags} or {@code content:<name>}; a random one within
 *                    {@code blockRadius} is the source (no matching block: the firing waits)
 * @param blockRadius 1-16
 * @param when        condition for firing
 * @param cooldown    seconds after this one fires during which no stinger of the atmosphere fires (0-600)
 * @param noRepeat    never pick one of the last N sounds again (0-7; ignored when there are not more sounds than N)
 * @param duck        0-1 how far bed layers and music dip while it plays
 * @param duckSeconds how long the dip lasts (0-30)
 * @param echoes      0-4 quieter delayed copies from other directions, a cheap sense of a large space
 * @param echoDelay   seconds between echoes (0.05-2)
 * @param echoDecay   volume kept by each echo (0.1-0.9)
 */
public record AmbienceStinger(String id, List<String> sounds, float minVolume, float maxVolume, float minPitch,
		float maxPitch, float minInterval, float maxInterval, float chance, Placement placement, float minDistance,
		float maxDistance, List<String> blocks, int blockRadius, AmbienceCondition when, float cooldown, int noRepeat,
		float duck, float duckSeconds, int echoes, float echoDelay, float echoDecay) {
	public static final int MAX_SOUNDS = 8;

	public enum Placement {
		/** Inside the head: no direction. */
		HEAD,
		/** A random direction around the listener, slightly above or below ear height. */
		AROUND,
		/** Behind where the player is looking. */
		BEHIND,
		ABOVE,
		BELOW,
		/** At a matching block near the listener. */
		AT_BLOCK
	}

	public AmbienceStinger {
		id = AmbienceText.id(id, "stinger");
		List<String> list = new ArrayList<>();
		for (String sound : sounds == null ? List.<String>of() : sounds) list.add(AmbienceText.sound(sound, "stinger " + id));
		sounds = List.copyOf(list);
		if (sounds.isEmpty() || sounds.size() > MAX_SOUNDS) ValidationProblems.report("stinger " + id + " needs 1-8 sounds");
		minVolume = AmbienceText.range(minVolume, 0, 1, "stinger " + id + " minVolume");
		maxVolume = AmbienceText.range(maxVolume, minVolume, 1, "stinger " + id + " maxVolume");
		minPitch = AmbienceText.range(minPitch, 0.5F, 2, "stinger " + id + " minPitch");
		maxPitch = AmbienceText.range(maxPitch, minPitch, 2, "stinger " + id + " maxPitch");
		minInterval = AmbienceText.range(minInterval, 1, 3600, "stinger " + id + " minInterval");
		maxInterval = AmbienceText.range(maxInterval, minInterval, 3600, "stinger " + id + " maxInterval");
		chance = AmbienceText.range(chance, 0.01F, 1, "stinger " + id + " chance");
		if (placement == null) placement = Placement.AROUND;
		minDistance = AmbienceText.range(minDistance, 0, 128, "stinger " + id + " minDistance");
		maxDistance = AmbienceText.range(maxDistance, minDistance, 128, "stinger " + id + " maxDistance");
		List<String> blockList = new ArrayList<>();
		for (String block : blocks == null ? List.<String>of() : blocks) blockList.add(AmbienceText.block(block, "stinger " + id));
		blocks = List.copyOf(blockList);
		if (placement == Placement.AT_BLOCK) {
			if (blocks.isEmpty() || blocks.size() > 8) ValidationProblems.report("stinger " + id + " AT_BLOCK needs 1-8 blocks");
			if (blockRadius < 1 || blockRadius > AmbienceCondition.MAX_NEAR_RADIUS) {
				ValidationProblems.report("stinger " + id + " blockRadius must be 1-" + AmbienceCondition.MAX_NEAR_RADIUS);
			}
		}
		if (when == null) when = AmbienceCondition.ALWAYS;
		cooldown = AmbienceText.range(cooldown, 0, 600, "stinger " + id + " cooldown");
		if (noRepeat < 0 || noRepeat > 7) ValidationProblems.report("stinger " + id + " noRepeat must be 0-7");
		noRepeat = Math.max(0, Math.min(7, noRepeat));
		duck = AmbienceText.range(duck, 0, 1, "stinger " + id + " duck");
		duckSeconds = AmbienceText.range(duckSeconds, 0, 30, "stinger " + id + " duckSeconds");
		if (echoes < 0 || echoes > 4) ValidationProblems.report("stinger " + id + " echoes must be 0-4");
		echoes = Math.max(0, Math.min(4, echoes));
		echoDelay = AmbienceText.range(echoDelay, 0.05F, 2, "stinger " + id + " echoDelay");
		echoDecay = AmbienceText.range(echoDecay, 0.1F, 0.9F, "stinger " + id + " echoDecay");
	}

	/** Fires every {@code minSeconds..maxSeconds} from a random direction 16-48 blocks away. */
	public static AmbienceStinger of(String id, float minSeconds, float maxSeconds, String... sounds) {
		return new AmbienceStinger(id, List.of(sounds), 0.7F, 1, 0.9F, 1.1F, minSeconds, maxSeconds, 1,
				Placement.AROUND, 16, 48, List.of(), 8, AmbienceCondition.ALWAYS, 0, sounds.length > 1 ? 1 : 0, 0, 0, 0,
				0.3F, 0.5F);
	}

	public AmbienceStinger volume(float min, float max) {
		return new AmbienceStinger(id, sounds, min, max, minPitch, maxPitch, minInterval, maxInterval, chance, placement,
				minDistance, maxDistance, blocks, blockRadius, when, cooldown, noRepeat, duck, duckSeconds, echoes,
				echoDelay, echoDecay);
	}

	public AmbienceStinger pitch(float min, float max) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, min, max, minInterval, maxInterval, chance, placement,
				minDistance, maxDistance, blocks, blockRadius, when, cooldown, noRepeat, duck, duckSeconds, echoes,
				echoDelay, echoDecay);
	}

	public AmbienceStinger chance(float value) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, value,
				placement, minDistance, maxDistance, blocks, blockRadius, when, cooldown, noRepeat, duck, duckSeconds,
				echoes, echoDelay, echoDecay);
	}

	/** Where it sounds from and how far (blocks). */
	public AmbienceStinger at(Placement where, float minBlocks, float maxBlocks) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				where, minBlocks, maxBlocks, blocks, blockRadius, when, cooldown, noRepeat, duck, duckSeconds, echoes,
				echoDelay, echoDecay);
	}

	/** Sounds from a random one of these blocks within {@code radius} (1-16). */
	public AmbienceStinger atBlock(int radius, String... blockRefs) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				Placement.AT_BLOCK, 0, 0, List.of(blockRefs), radius, when, cooldown, noRepeat, duck, duckSeconds, echoes,
				echoDelay, echoDecay);
	}

	public AmbienceStinger when(AmbienceCondition condition) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				placement, minDistance, maxDistance, blocks, blockRadius, condition, cooldown, noRepeat, duck, duckSeconds,
				echoes, echoDelay, echoDecay);
	}

	public AmbienceStinger cooldown(float seconds) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				placement, minDistance, maxDistance, blocks, blockRadius, when, seconds, noRepeat, duck, duckSeconds,
				echoes, echoDelay, echoDecay);
	}

	public AmbienceStinger noRepeat(int lastN) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				placement, minDistance, maxDistance, blocks, blockRadius, when, cooldown, lastN, duck, duckSeconds, echoes,
				echoDelay, echoDecay);
	}

	/** Dips the beds and music by {@code amount} (0-1) for {@code seconds}. */
	public AmbienceStinger duck(float amount, float seconds) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				placement, minDistance, maxDistance, blocks, blockRadius, when, cooldown, noRepeat, amount, seconds, echoes,
				echoDelay, echoDecay);
	}

	/** {@code count} (0-4) echoes {@code delay} s apart, each keeping {@code decay} of the volume. */
	public AmbienceStinger echoes(int count, float delay, float decay) {
		return new AmbienceStinger(id, sounds, minVolume, maxVolume, minPitch, maxPitch, minInterval, maxInterval, chance,
				placement, minDistance, maxDistance, blocks, blockRadius, when, cooldown, noRepeat, duck, duckSeconds, count,
				delay, decay);
	}

	/** Firings per minute while the condition holds (on average). */
	public double perMinute() {
		return 60.0 * chance / ((minInterval + maxInterval) / 2.0);
	}
}
