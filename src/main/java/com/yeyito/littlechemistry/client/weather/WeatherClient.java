package com.yeyito.littlechemistry.client.weather;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicParticleType;
import com.yeyito.littlechemistry.particle.DynamicParticleOptions;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import com.yeyito.littlechemistry.weather.ActiveWeather;
import com.yeyito.littlechemistry.weather.DynamicPrecipitation;
import com.yeyito.littlechemistry.weather.DynamicSkyObject;
import com.yeyito.littlechemistry.weather.DynamicSkyTint;
import com.yeyito.littlechemistry.weather.DynamicWeather;
import com.yeyito.littlechemistry.weather.DynamicWeatherAccess;
import com.yeyito.littlechemistry.weather.DynamicWeatherEvent;
import com.yeyito.littlechemistry.weather.DynamicWeatherSpec;
import com.yeyito.littlechemistry.weather.WeatherSounds;
import com.yeyito.littlechemistry.weather.WeatherStatePayload;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The client half of invented weather: which events run (from {@link WeatherStatePayload}), how strongly each reaches
 * the camera (fade envelope x zone distance x biome, smoothed), and the per-tick work: flashes, ambience, and falling
 * particles. Renderers and attribute hooks read {@link #frame()}, rebuilt once per client tick.
 */
public final class WeatherClient {
	/** Blocks over which a zone fades out past its radius. */
	static final double ZONE_EDGE = 24;
	private static final int FLASH_TICKS = 7;
	private static volatile List<ActiveWeather> active = List.of();
	private static volatile Frame frame = Frame.EMPTY;
	private static final Map<Long, Float> EXPOSURE = new HashMap<>();
	private static final Map<String, WeatherLoopSound> LOOPS = new HashMap<>();
	private static int flashTicks;
	private static int flashColor = 0xFFFFFF;
	private static float flashPeak;
	private static List<DynamicContentDefinition> skyCatalog;
	private static List<PermanentSky> permanentSky = List.of();
	/** Client cost in nanoseconds (ticks, sky draws, precipitation) for {@code -Dlittlechemistry.weatherStats}. */
	static final WeatherStats STATS = new WeatherStats();

	/** One running event as this client sees it this tick. */
	public record Layer(DynamicContentDefinition definition, DynamicWeatherEvent event, ActiveWeather weather,
			ActiveWeather.@Nullable Zone zone, float intensity, float weight, WorldgenRefs.BiomeMatcher matcher) {
	}

	/** One sky object to draw, with its strength (fades with its event and the camera's exposure). */
	public record SkyItem(DynamicSkyObject object, float weight) {
	}

	private record PermanentSky(DynamicSkyObject object, List<String> dimensions) {
	}

	/** Everything renderers need this tick. */
	public record Frame(List<Layer> layers, List<SkyItem> sky, float flash, int flashColor, String dimension) {
		static final Frame EMPTY = new Frame(List.of(), List.of(), 0, 0xFFFFFF, "");

		public boolean idle() {
			return layers.isEmpty() && sky.isEmpty() && flash <= 0;
		}
	}

	private WeatherClient() {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(WeatherStatePayload.TYPE,
				(payload, context) -> active = payload.active());
		ClientTickEvents.END_CLIENT_TICK.register(WeatherClient::tick);
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			active = List.of();
			frame = Frame.EMPTY;
			EXPOSURE.clear();
			RESOLVED.clear();
			stopLoops(client);
		});
		STATS.install();
	}

	public static Frame frame() {
		return frame;
	}

	private static void tick(Minecraft minecraft) {
		long started = System.nanoTime();
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.gameRenderer == null) {
			frame = Frame.EMPTY;
			return;
		}
		if (active.isEmpty() && LOOPS.isEmpty() && EXPOSURE.isEmpty() && flashTicks <= 0 && permanentSky().isEmpty()) {
			frame = Frame.EMPTY;
			STATS.tick(System.nanoTime() - started);
			return;
		}
		String dimension = level.dimension().identifier().toString();
		Vec3 camera = minecraft.gameRenderer.mainCamera().position();
		double spaceFade = 1 - smoothstep(0, 0.08, SpaceAltitude.progress(camera.y));
		long time = level.getGameTime();
		List<Layer> layers = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		BlockPos cameraBlock = BlockPos.containing(camera);
		for (ActiveWeather weather : active) {
			if (!weather.dimension().equals(dimension)) continue;
			DynamicContentDefinition definition = DynamicContentCatalog.find(weather.content());
			DynamicWeatherSpec spec = DynamicWeatherAccess.spec(definition);
			DynamicWeatherEvent event = spec == null ? null : spec.event(weather.event());
			if (event == null) continue;
			float intensity = weather.intensity(time);
			ActiveWeather.Zone zone = zone(level, weather);
			WorldgenRefs.BiomeMatcher matcher = DynamicWeather.matcher(event);
			double target = zone == null ? 1 : zone.weight(camera.x, camera.z, ZONE_EDGE);
			if (target > 0 && !matcher.biome(level.getBiome(cameraBlock))) target = 0;
			seen.add(weather.uid());
			Float previous = EXPOSURE.get(weather.uid());
			float exposure = previous == null ? (float) target
					: previous + (float) Math.clamp(target - previous, -0.04, 0.04);
			EXPOSURE.put(weather.uid(), exposure);
			if (intensity <= 0 && weather.end() >= 0 && time >= weather.end()) continue;
			layers.add(new Layer(definition, event, weather, zone, intensity, (float) (intensity * exposure * spaceFade), matcher));
		}
		EXPOSURE.keySet().retainAll(seen);

		RandomSource random = level.getRandom();
		for (Layer layer : layers) {
			DynamicSkyTint sky = layer.event().sky();
			if (sky == null || sky.flashesPerMinute() <= 0 || layer.weight() < 0.05F) continue;
			if (flashTicks <= 0 && random.nextFloat() < sky.flashesPerMinute() / 1200F * layer.weight()) {
				flashTicks = FLASH_TICKS;
				flashColor = sky.flashColor();
				flashPeak = Math.min(1, layer.weight());
			}
		}
		float flash = 0;
		if (flashTicks > 0) {
			flash = flashPeak * (flashTicks / (float) FLASH_TICKS) * (flashTicks % 3 == 0 ? 0.6F : 1F);
			flashTicks--;
		}

		List<SkyItem> sky = new ArrayList<>();
		for (PermanentSky permanent : permanentSky()) {
			if (permanent.dimensions().contains(dimension)) sky.add(new SkyItem(permanent.object(), (float) spaceFade));
		}
		for (Layer layer : layers) {
			for (DynamicSkyObject object : layer.event().skyObjects()) {
				if (layer.weight() > 0.002F) sky.add(new SkyItem(object, layer.weight()));
			}
		}
		frame = new Frame(List.copyOf(layers), List.copyOf(sky), flash, flashColor, dimension);
		sounds(minecraft, level, camera, layers);
		if (!minecraft.isPaused()) particles(minecraft, level, camera, layers);
		STATS.tick(System.nanoTime() - started);
	}

	/** The zone as this client sees it: one that follows an entity is centred on the entity while it is loaded. */
	static ActiveWeather.@Nullable Zone zone(ClientLevel level, ActiveWeather weather) {
		ActiveWeather.Zone zone = weather.zone();
		if (zone == null || zone.entityId() < 0) return zone;
		Entity entity = level.getEntity(zone.entityId());
		return entity == null ? zone : zone.at(entity.getX(), entity.getY(), entity.getZ(), zone.entityId());
	}

	private static List<PermanentSky> permanentSky() {
		List<DynamicContentDefinition> definitions = DynamicContentCatalog.definitions();
		if (definitions != skyCatalog) {
			skyCatalog = definitions;
			List<PermanentSky> found = new ArrayList<>();
			for (DynamicContentDefinition definition : definitions) {
				DynamicWeatherSpec spec = DynamicWeatherAccess.spec(definition);
				if (spec == null) continue;
				for (DynamicSkyObject object : spec.sky()) found.add(new PermanentSky(object, spec.skyDimensions()));
			}
			permanentSky = List.copyOf(found);
		}
		return permanentSky;
	}

	// ---- Sounds ---------------------------------------------------------------------------------------------------

	private static void sounds(Minecraft minecraft, ClientLevel level, Vec3 camera, List<Layer> layers) {
		boolean open = level.canSeeSky(BlockPos.containing(camera));
		Set<String> playing = new HashSet<>();
		RandomSource random = level.getRandom();
		for (Layer layer : layers) {
			DynamicWeatherEvent event = layer.event();
			float weight = layer.weight() * (open ? 1 : 0.45F);
			if (event.loopSound() != null && weight > 0.01F) {
				String key = layer.weather().uid() + ":" + event.loopSound();
				WeatherSounds.Resolved sound = sound(layer.definition(), event.loopSound());
				if (sound != null) {
					playing.add(key);
					WeatherLoopSound loop = LOOPS.get(key);
					float volume = event.loopVolume() * weight;
					if (loop == null || loop.isStopped()) {
						loop = new WeatherLoopSound(sound.event(), sound.source(), volume);
						LOOPS.put(key, loop);
						minecraft.getSoundManager().play(loop);
					} else {
						loop.target(volume);
					}
				}
			}
			if (event.randomSound() != null && weight > 0.05F && !minecraft.isPaused()
					&& random.nextFloat() < weight / (event.randomSoundSeconds() * 20F)) {
				WeatherSounds.Resolved sound = sound(layer.definition(), event.randomSound());
				if (sound != null) {
					double angle = random.nextDouble() * Math.PI * 2;
					double distance = 8 + random.nextDouble() * 32;
					level.playLocalSound(camera.x + Math.cos(angle) * distance, camera.y + 4 + random.nextDouble() * 12,
							camera.z + Math.sin(angle) * distance, sound.event(), sound.source(),
							event.randomSoundVolume() * Math.max(0.3F, weight) * 2.5F,
							0.85F + random.nextFloat() * 0.3F, false);
				}
			}
		}
		for (Map.Entry<String, WeatherLoopSound> entry : LOOPS.entrySet()) {
			if (!playing.contains(entry.getKey())) entry.getValue().fadeOut();
		}
		LOOPS.values().removeIf(WeatherLoopSound::isStopped);
	}

	private static void stopLoops(Minecraft minecraft) {
		for (WeatherLoopSound loop : LOOPS.values()) minecraft.getSoundManager().stop(loop);
		LOOPS.clear();
	}

	// ---- Particles ------------------------------------------------------------------------------------------------

	private static void particles(Minecraft minecraft, ClientLevel level, Vec3 camera, List<Layer> layers) {
		ParticleStatus status = minecraft.options.particles().get();
		float scale = switch (status) {
			case ALL -> 1F;
			case DECREASED -> 0.5F;
			case MINIMAL -> 0.15F;
		};
		RandomSource random = level.getRandom();
		for (Layer layer : layers) {
			DynamicPrecipitation precipitation = layer.event().precipitation();
			if (precipitation == null || layer.intensity() <= 0.01F) continue;
			if (precipitation.particlesPerTick() > 0) {
				ParticleOptions particle = particle(layer.definition(), precipitation.particle());
				int count = round(random, precipitation.particlesPerTick() * layer.intensity() * scale);
				for (int i = 0; i < count && particle != null; i++) {
					double x = camera.x + (random.nextDouble() * 2 - 1) * 22;
					double z = camera.z + (random.nextDouble() * 2 - 1) * 22;
					int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
					double y = Math.max(top, camera.y) + 3 + random.nextDouble() * 14;
					if (!reaches(level, layer, x, top, z)) continue;
					level.addParticle(particle, x, y, z, precipitation.wind() * precipitation.particleFall(),
							-precipitation.particleFall(), 0);
				}
			}
			if (precipitation.groundPerTick() > 0) {
				ParticleOptions particle = particle(layer.definition(), precipitation.ground());
				int count = round(random, precipitation.groundPerTick() * layer.intensity() * scale);
				for (int i = 0; i < count && particle != null; i++) {
					double x = camera.x + (random.nextDouble() * 2 - 1) * 14;
					double z = camera.z + (random.nextDouble() * 2 - 1) * 14;
					int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
					if (Math.abs(top - camera.y) > 24 || !reaches(level, layer, x, top, z)) continue;
					level.addParticle(particle, x, top + 0.05, z, 0, 0.02, 0);
				}
			}
		}
	}

	private static boolean reaches(ClientLevel level, Layer layer, double x, int y, double z) {
		if (layer.zone() != null && !layer.zone().contains(x, z)) return false;
		return layer.matcher().biome(level.getBiome(BlockPos.containing(x, y, z)));
	}

	private static int round(RandomSource random, float value) {
		int whole = (int) value;
		return whole + (random.nextFloat() < value - whole ? 1 : 0);
	}

	private static final Map<String, ParticleOptions> PARTICLES = new HashMap<>();

	/** Resolved sounds and particles per definition (a replaced definition is a new key); cleared on catalog change. */
	private static final Map<DynamicContentDefinition, Map<String, Object>> RESOLVED = new java.util.IdentityHashMap<>();

	private static WeatherSounds.@Nullable Resolved sound(DynamicContentDefinition definition, String reference) {
		// Misses are not cached: a content sound may still be arriving.
		Object value = resolved(definition).computeIfAbsent("sound:" + reference,
				ignored -> WeatherSounds.resolve(definition, reference));
		return value instanceof WeatherSounds.Resolved sound ? sound : null;
	}

	private static Map<String, Object> resolved(DynamicContentDefinition definition) {
		if (RESOLVED.size() > 64) RESOLVED.clear();
		return RESOLVED.computeIfAbsent(definition, ignored -> new HashMap<>());
	}

	private static @Nullable ParticleOptions particle(DynamicContentDefinition definition, @Nullable String reference) {
		if (reference == null) return null;
		try {
			if (reference.startsWith("custom:")) {
				Object value = resolved(definition).computeIfAbsent(reference,
						ignored -> DynamicParticleOptions.of(definition, reference.substring(7)));
				return value instanceof ParticleOptions options ? options : null;
			}
			return PARTICLES.computeIfAbsent(reference, DynamicParticleType::vanilla);
		} catch (RuntimeException missing) {
			if (PARTICLES.putIfAbsent("!" + definition.name() + reference, ParticleTypesHolder.NONE) == null) {
				LittleChemistry.LOGGER.warn("Weather of {} uses unknown particle {}", definition.name(), reference);
			}
			return null;
		}
	}

	private static final class ParticleTypesHolder {
		static final ParticleOptions NONE = net.minecraft.core.particles.ParticleTypes.CLOUD;
	}

	static double smoothstep(double edge0, double edge1, double x) {
		double t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
		return t * t * (3 - 2 * t);
	}
}
