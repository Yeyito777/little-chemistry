package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A whole dimension's atmosphere (see {@code reference/contracts/atmosphere.md}): a layered looping sound bed, rule-driven
 * stingers, a look (fog, sky, light, screen grade), music or silence, and arrival/leaving transitions. Everything is
 * optional; {@link #NONE} is vanilla. Realms carry one ({@code DynamicDimensionSpec.withAtmosphere}); a host mod can give
 * any dimension one with {@link Atmospheres#register}. It all runs on each client: no server cost.
 *
 * @param beds            up to 8 looping layers
 * @param stingers        up to 16 one-shot rules
 * @param look            fog, sky, light, and screen
 * @param music           the dimension's music or silence; null keeps the game's
 * @param vanillaAmbience whether the biome's own ambient loop, cave "mood" sounds, and additions still play
 * @param volume          0-1 master volume of beds and stingers
 * @param transitions     up to 8 named transitions
 * @param entry           transition played on arrival (a transition id), or null
 * @param exit            transition played on leaving for a dimension without its own entry, or null
 */
public record DynamicAtmosphere(List<AmbienceLayer> beds, List<AmbienceStinger> stingers, AtmosphereLook look,
		@Nullable AtmosphereMusic music, boolean vanillaAmbience, float volume, List<AtmosphereTransition> transitions,
		@Nullable String entry, @Nullable String exit) {
	public static final int MAX_BEDS = 8;
	public static final int MAX_EMITTERS = 16;
	public static final int MAX_STINGERS = 16;
	public static final int MAX_TRANSITIONS = 8;
	public static final DynamicAtmosphere NONE = new DynamicAtmosphere(List.of(), List.of(), AtmosphereLook.VANILLA,
			null, true, 1, List.of(), null, null);

	public DynamicAtmosphere {
		beds = List.copyOf(beds == null ? List.of() : beds);
		stingers = List.copyOf(stingers == null ? List.of() : stingers);
		transitions = List.copyOf(transitions == null ? List.of() : transitions);
		if (look == null) look = AtmosphereLook.VANILLA;
		volume = AmbienceText.range(volume, 0, 1, "atmosphere volume");
		if (beds.size() > MAX_BEDS) ValidationProblems.report("An atmosphere has at most " + MAX_BEDS + " bed layers");
		if (stingers.size() > MAX_STINGERS) ValidationProblems.report("An atmosphere has at most " + MAX_STINGERS + " stingers");
		if (transitions.size() > MAX_TRANSITIONS) {
			ValidationProblems.report("An atmosphere has at most " + MAX_TRANSITIONS + " transitions");
		}
		int emitters = 0;
		Set<String> ids = new HashSet<>();
		for (AmbienceLayer layer : beds) {
			emitters += Math.max(1, layer.emitters());
			if (!ids.add(layer.id())) ValidationProblems.report("Two bed layers share the id " + layer.id());
		}
		if (emitters > MAX_EMITTERS) {
			ValidationProblems.report("Bed layers use " + emitters + " emitters; at most " + MAX_EMITTERS + " in all");
		}
		ids.clear();
		for (AmbienceStinger stinger : stingers) {
			if (!ids.add(stinger.id())) ValidationProblems.report("Two stingers share the id " + stinger.id());
		}
		ids.clear();
		for (AtmosphereTransition transition : transitions) {
			if (!ids.add(transition.id())) ValidationProblems.report("Two transitions share the id " + transition.id());
		}
		if (entry != null && entry.isBlank()) entry = null;
		if (exit != null && exit.isBlank()) exit = null;
		if (entry != null && !ids.contains(entry)) ValidationProblems.report("entry transition " + entry + " is not declared");
		if (exit != null && !ids.contains(exit)) ValidationProblems.report("exit transition " + exit + " is not declared");
	}

	/** An empty atmosphere to build on: {@code DynamicAtmosphere.of().withBed(...).withStinger(...).withLook(...)}. */
	public static DynamicAtmosphere of() {
		return NONE;
	}

	public boolean isNone() {
		return beds.isEmpty() && stingers.isEmpty() && look.isVanilla() && music == null && vanillaAmbience
				&& entry == null && exit == null;
	}

	public DynamicAtmosphere withBed(AmbienceLayer... layers) {
		return new DynamicAtmosphere(append(beds, layers), stingers, look, music, vanillaAmbience, volume, transitions,
				entry, exit);
	}

	public DynamicAtmosphere withStinger(AmbienceStinger... rules) {
		return new DynamicAtmosphere(beds, append(stingers, rules), look, music, vanillaAmbience, volume, transitions,
				entry, exit);
	}

	public DynamicAtmosphere withLook(AtmosphereLook value) {
		return new DynamicAtmosphere(beds, stingers, value, music, vanillaAmbience, volume, transitions, entry, exit);
	}

	public DynamicAtmosphere withMusic(@Nullable AtmosphereMusic value) {
		return new DynamicAtmosphere(beds, stingers, look, value, vanillaAmbience, volume, transitions, entry, exit);
	}

	/** Silences the biome's own ambient loop, cave mood sounds, and additions so only this bed is heard. */
	public DynamicAtmosphere withoutVanillaAmbience() {
		return new DynamicAtmosphere(beds, stingers, look, music, false, volume, transitions, entry, exit);
	}

	public DynamicAtmosphere withVolume(float value) {
		return new DynamicAtmosphere(beds, stingers, look, music, vanillaAmbience, value, transitions, entry, exit);
	}

	/** Declares a transition; {@code entry}/{@code exit} make it the arrival/leaving default. */
	public DynamicAtmosphere withTransition(AtmosphereTransition value, boolean onEntry, boolean onExit) {
		List<AtmosphereTransition> list = append(transitions, new AtmosphereTransition[] {value});
		return new DynamicAtmosphere(beds, stingers, look, music, vanillaAmbience, volume, list,
				onEntry ? value.id() : entry, onExit ? value.id() : exit);
	}

	public @Nullable AtmosphereTransition transition(@Nullable String id) {
		if (id == null) return null;
		for (AtmosphereTransition transition : transitions) if (transition.id().equals(id)) return transition;
		return null;
	}

	public @Nullable AmbienceStinger stinger(String id) {
		for (AmbienceStinger stinger : stingers) if (stinger.id().equals(id)) return stinger;
		return null;
	}

	/** Every sound reference (beds, stingers, music, transitions), for verify. */
	public List<String> soundReferences() {
		List<String> result = new ArrayList<>();
		for (AmbienceLayer layer : beds) result.add(layer.sound());
		for (AmbienceStinger stinger : stingers) result.addAll(stinger.sounds());
		if (music != null && music.sound() != null) result.add(music.sound());
		for (AtmosphereTransition transition : transitions) if (transition.sound() != null) result.add(transition.sound());
		return result;
	}

	/** A listing of everything, for previews, verify, and the admin command. */
	public String describe() {
		if (isNone()) return "vanilla (no atmosphere)\n";
		StringBuilder text = new StringBuilder();
		text.append("volume ").append(AmbienceText.fmt(volume))
				.append(vanillaAmbience ? ", biome ambience kept" : ", biome ambience silenced").append('\n');
		for (AmbienceLayer layer : beds) {
			text.append("bed ").append(layer.id()).append(": ").append(layer.sound()).append(" gain ")
					.append(AmbienceText.fmt(layer.gain())).append(" pitch ").append(AmbienceText.fmt(layer.pitch()))
					.append(layer.emitters() == 0 ? ", centred" : ", " + layer.emitters() + " emitters at "
							+ AmbienceText.fmt(layer.distance()) + " blocks drifting " + AmbienceText.fmt(layer.drift())
							+ " deg/s")
					.append(", fade ").append(AmbienceText.fmt(layer.fade())).append(" s, when ")
					.append(layer.when().describe())
					.append(layer.gainValue() == null ? "" : ", scaled by value " + layer.gainValue()).append('\n');
		}
		for (AmbienceStinger stinger : stingers) {
			text.append("stinger ").append(stinger.id()).append(": ").append(String.join("|", stinger.sounds()))
					.append(" every ").append(AmbienceText.fmt(stinger.minInterval())).append('-')
					.append(AmbienceText.fmt(stinger.maxInterval())).append(" s");
			if (stinger.chance() < 1) text.append(" at chance ").append(AmbienceText.fmt(stinger.chance()));
			text.append(String.format(java.util.Locale.ROOT, " (~%.2f/min while its condition holds)", stinger.perMinute()));
			text.append(", ").append(stinger.placement().name().toLowerCase(java.util.Locale.ROOT));
			if (stinger.placement() == AmbienceStinger.Placement.AT_BLOCK) {
				text.append(' ').append(String.join("|", stinger.blocks())).append(" within ").append(stinger.blockRadius());
			} else if (stinger.placement() != AmbienceStinger.Placement.HEAD) {
				text.append(' ').append(AmbienceText.fmt(stinger.minDistance())).append('-')
						.append(AmbienceText.fmt(stinger.maxDistance())).append(" blocks");
			}
			text.append(", volume ").append(AmbienceText.fmt(stinger.minVolume())).append('-')
					.append(AmbienceText.fmt(stinger.maxVolume()));
			if (stinger.cooldown() > 0) text.append(", quiet ").append(AmbienceText.fmt(stinger.cooldown())).append(" s after");
			if (stinger.noRepeat() > 0) text.append(", no repeat of last ").append(stinger.noRepeat());
			if (stinger.duck() > 0) {
				text.append(", ducks bed ").append(AmbienceText.fmt(stinger.duck())).append(" for ")
						.append(AmbienceText.fmt(stinger.duckSeconds())).append(" s");
			}
			if (stinger.echoes() > 0) text.append(", ").append(stinger.echoes()).append(" echoes");
			text.append(", when ").append(stinger.when().describe()).append('\n');
		}
		text.append("look: ").append(look.describe()).append('\n');
		text.append("music: ").append(music == null ? "game default" : music.describe()).append('\n');
		for (AtmosphereTransition transition : transitions) {
			text.append("transition ").append(transition.describe());
			if (transition.id().equals(entry)) text.append(" [entry]");
			if (transition.id().equals(exit)) text.append(" [exit]");
			text.append('\n');
		}
		return text.toString();
	}

	private static <T> List<T> append(List<T> base, T[] more) {
		List<T> result = new ArrayList<>(base);
		result.addAll(List.of(more));
		return result;
	}
}
