package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicParticleDefinition;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.sound.DynamicSound;
import com.yeyito.littlechemistry.worldgen.DynamicBiomeFilter;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * {@code verify}'s checks of a weather spec against the content and the running game: sounds exist (and loop where
 * they must), particles exist, biomes/tags/dimensions are real, every event does something, and weather callbacks have
 * events to run for. Problems are reported all at once.
 */
public final class WeatherValidation {
	private static final Set<DynamicBehaviorCapability> CALLBACKS = Set.of(DynamicBehaviorCapability.WEATHER_TICK,
			DynamicBehaviorCapability.WEATHER_STARTED, DynamicBehaviorCapability.WEATHER_ENDED,
			DynamicBehaviorCapability.WEATHER_EXPOSED);

	private WeatherValidation() {
	}

	public static void validate(GeneratedContentSpec generated, String behaviorSource, @Nullable MinecraftServer server) {
		validate(generated, behaviorSource, server, null);
	}

	/** {@code ownRealm}: the dimension id of the realm this same content opens (not live yet), or null. */
	public static void validate(GeneratedContentSpec generated, String behaviorSource, @Nullable MinecraftServer server,
			@Nullable String ownRealm) {
		DynamicWeatherSpec spec = generated.weather();
		boolean callbacks = false;
		for (DynamicBehaviorCapability capability : CALLBACKS) {
			callbacks |= DynamicBehaviorSource.supports(behaviorSource, capability);
		}
		if (spec == null || spec.events().isEmpty()) {
			if (callbacks) {
				ValidationProblems.report("Weather callbacks (WeatherTickBehavior, WeatherExposureBehavior, ...) run only "
						+ "for this content's own weather events: add builder.weather(DynamicWeatherSpec.of(...))");
			}
			if (spec == null) return;
		}
		for (DynamicWeatherEvent event : spec.events()) {
			String what = "Weather event " + event.id();
			if (event.loopSound() != null) sound(generated, event.loopSound(), true, what + " loopSound");
			if (event.randomSound() != null) sound(generated, event.randomSound(), false, what + " randomSound");
			DynamicPrecipitation precipitation = event.precipitation();
			if (precipitation != null) {
				particle(generated, precipitation.particle(), what + " particle");
				particle(generated, precipitation.ground(), what + " ground particle");
			}
			where(event.where(), what, server, ownRealm);
			boolean visible = precipitation != null || event.sky() != null || !event.skyObjects().isEmpty()
					|| event.loopSound() != null || event.randomSound() != null
					|| event.vanilla() != DynamicWeatherEvent.Vanilla.KEEP;
			if (!visible && !callbacks) {
				ValidationProblems.report(what + " does nothing: give it precipitation, a sky tint, sky objects, sounds, "
						+ "or weather callbacks");
			}
			if (event.time() != DynamicWeatherEvent.Time.ANY && event.chancePerDay() == 0) {
				ValidationProblems.report(what + ": a time window only applies to natural starts; set natural(chance) "
						+ "or leave the time ANY");
			}
		}
		for (String dimension : spec.skyDimensions()) dimension(dimension, "Permanent sky", server, ownRealm);
	}

	private static void sound(GeneratedContentSpec generated, String reference, boolean loop, String what) {
		if (reference.indexOf('/') < 0 && reference.indexOf(':') < 0 && reference.indexOf('.') < 0) {
			DynamicSound own = null;
			for (DynamicSound sound : generated.sounds()) if (sound.id().equals(reference)) own = sound;
			if (own == null) {
				ValidationProblems.report(what + ": no sound \"" + reference + "\" in this content's sounds/");
			} else if (loop && !own.recipe().loop()) {
				ValidationProblems.report(what + ": sound \"" + reference + "\" must be a \"loop\": true recipe");
			}
			return;
		}
		if (reference.indexOf('/') >= 0 && reference.indexOf(':') < 0) {
			int slash = reference.indexOf('/');
			DynamicContentDefinition other = DynamicContentCatalog.find(reference.substring(0, slash));
			DynamicSound sound = other == null ? null : other.sound(reference.substring(slash + 1));
			if (sound == null) ValidationProblems.report(what + ": unknown sound " + reference);
			else if (loop && !sound.recipe().loop()) {
				ValidationProblems.report(what + ": sound \"" + reference + "\" must be a \"loop\": true recipe");
			}
			return;
		}
		Identifier id = Identifier.tryParse(reference);
		if (id == null || BuiltInRegistries.SOUND_EVENT.getOptional(id).isEmpty()) {
			ValidationProblems.report(what + ": unknown vanilla sound " + reference);
		}
	}

	private static void particle(GeneratedContentSpec generated, @Nullable String reference, String what) {
		if (reference == null || !reference.startsWith("custom:")) return;
		String id = reference.substring(7);
		for (DynamicParticleDefinition particle : generated.customParticles()) if (particle.id().equals(id)) return;
		ValidationProblems.report(what + ": no custom particle \"" + id + "\" in this content");
	}

	private static void where(DynamicBiomeFilter filter, String what, @Nullable MinecraftServer server,
			@Nullable String ownRealm) {
		if (server == null) return;
		if (!filter.anyDimension()) for (String dimension : filter.dimensions()) dimension(dimension, what, server, ownRealm);
		Registry<Biome> registry = server.registryAccess().lookupOrThrow(Registries.BIOME);
		for (List<String> list : List.of(filter.biomes(), filter.excluded())) {
			for (String reference : list) {
				if (reference.startsWith("#")) {
					TagKey<Biome> tag = TagKey.create(Registries.BIOME, Identifier.parse(reference.substring(1)));
					if (registry.get(tag).isEmpty()) ValidationProblems.report(what + ": unknown biome tag " + reference);
				} else if (!registry.containsKey(Identifier.parse(reference))) {
					ValidationProblems.report(what + ": unknown biome " + reference);
				}
			}
		}
	}

	private static void dimension(String dimension, String what, @Nullable MinecraftServer server, @Nullable String ownRealm) {
		if (server == null) return;
		boolean exists = dimension.equals(ownRealm) || com.yeyito.littlechemistry.dimension.RealmDefinitions.knownRealm(dimension);
		for (var level : server.getAllLevels()) exists |= level.dimension().identifier().toString().equals(dimension);
		if (!exists) ValidationProblems.report(what + ": unknown dimension " + dimension);
	}
}
