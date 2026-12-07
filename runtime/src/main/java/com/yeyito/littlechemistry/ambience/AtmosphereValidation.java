package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.screenfx.DynamicFxSpec;
import com.yeyito.littlechemistry.sound.DynamicSound;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code verify}'s checks of an atmosphere against the result's own sounds and the running game: every sound reference
 * resolves (bed layers to loops), blocks and biome ids exist, transition screen effects exist. Problems are reported
 * together through {@link ValidationProblems}.
 */
public final class AtmosphereValidation {
	private AtmosphereValidation() {
	}

	/**
	 * @param ownSounds   the result's own sounds (short sound ids name these)
	 * @param ownFx       the result's own screen effects, or null
	 * @param realmBiomes the realm's biome ids (short biome ids in conditions name these)
	 * @param catalog     existing content by name
	 */
	public static void validate(DynamicAtmosphere atmosphere, List<DynamicSound> ownSounds, @Nullable DynamicFxSpec ownFx,
			Set<String> realmBiomes, Map<String, DynamicContentDefinition> catalog) {
		if (atmosphere.isNone()) return;
		for (AmbienceLayer layer : atmosphere.beds()) {
			DynamicSound sound = sound(layer.sound(), "Bed layer " + layer.id(), ownSounds, catalog);
			if (sound != null && !sound.recipe().loop()) {
				ValidationProblems.report("Bed layer " + layer.id() + " plays sound " + layer.sound()
						+ ", which is not a loop: give its recipe \"loop\": true so it repeats without a seam");
			}
			condition(layer.when(), "Bed layer " + layer.id(), realmBiomes, catalog);
		}
		for (AmbienceStinger stinger : atmosphere.stingers()) {
			for (String reference : stinger.sounds()) sound(reference, "Stinger " + stinger.id(), ownSounds, catalog);
			condition(stinger.when(), "Stinger " + stinger.id(), realmBiomes, catalog);
			for (String block : stinger.blocks()) block(block, "Stinger " + stinger.id(), catalog);
		}
		AtmosphereMusic music = atmosphere.music();
		if (music != null && music.sound() != null) sound(music.sound(), "Music", ownSounds, catalog);
		for (AtmosphereTransition transition : atmosphere.transitions()) {
			if (transition.sound() != null) sound(transition.sound(), "Transition " + transition.id(), ownSounds, catalog);
			if (transition.fx() != null) {
				int slash = transition.fx().indexOf('/');
				String content = transition.fx().substring(0, slash);
				String effect = transition.fx().substring(slash + 1);
				DynamicContentDefinition definition = catalog.get(content);
				boolean found = definition != null ? definition.fx().effect(effect) != null
						: ownFx != null && ownFx.effect(effect) != null;
				if (!found) {
					ValidationProblems.report("Transition " + transition.id() + " fx " + transition.fx()
							+ ": no such screen effect (this result's own effects or an existing content's)");
				}
			}
		}
	}

	private static @Nullable DynamicSound sound(String reference, String what, List<DynamicSound> ownSounds,
			Map<String, DynamicContentDefinition> catalog) {
		if (reference.contains(":")) {
			Identifier id = Identifier.tryParse(reference);
			if (id == null || !BuiltInRegistries.SOUND_EVENT.containsKey(id)) {
				ValidationProblems.report(what + ": no sound event " + reference + " (check the id, or synthesize one in "
						+ "sounds/ and use its short id)");
			}
			return null;
		}
		int slash = reference.indexOf('/');
		if (slash < 0) {
			for (DynamicSound sound : ownSounds) if (sound.id().equals(reference)) return sound;
			ValidationProblems.report(what + ": this result has no sound \"" + reference + "\" (sounds/" + reference
					+ ".json), and a vanilla sound needs its namespace (minecraft:...)");
			return null;
		}
		DynamicContentDefinition definition = catalog.get(reference.substring(0, slash));
		DynamicSound sound = definition == null ? null : definition.sound(reference.substring(slash + 1));
		if (sound == null) ValidationProblems.report(what + ": no content sound " + reference);
		return sound;
	}

	private static void condition(AmbienceCondition condition, String what, Set<String> realmBiomes,
			Map<String, DynamicContentDefinition> catalog) {
		for (String biome : condition.biomes()) {
			if (biome.contains(":")) continue;
			if (!realmBiomes.contains(biome)) {
				ValidationProblems.report(what + ": biome " + biome + " is not one of this realm's biomes " + realmBiomes);
			}
		}
		for (String block : condition.near()) block(block, what, catalog);
	}

	private static void block(String reference, String what, Map<String, DynamicContentDefinition> catalog) {
		if (reference.startsWith("#")) return;
		if (reference.startsWith("content:")) {
			if (!catalog.containsKey(reference.substring(8))) {
				ValidationProblems.report(what + ": no generated content " + reference);
			}
			return;
		}
		Identifier id = Identifier.tryParse(reference);
		if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) ValidationProblems.report(what + ": no block " + reference);
	}
}
