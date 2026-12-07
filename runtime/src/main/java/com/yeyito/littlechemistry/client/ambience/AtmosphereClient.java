package com.yeyito.littlechemistry.client.ambience;

import com.yeyito.littlechemistry.ambience.AmbienceCondition;
import com.yeyito.littlechemistry.ambience.AmbienceEngine;
import com.yeyito.littlechemistry.ambience.AmbienceLayer;
import com.yeyito.littlechemistry.ambience.AmbienceStinger;
import com.yeyito.littlechemistry.ambience.AtmosphereLook;
import com.yeyito.littlechemistry.ambience.AtmosphereMusic;
import com.yeyito.littlechemistry.ambience.AtmospherePayload;
import com.yeyito.littlechemistry.ambience.AtmosphereTransition;
import com.yeyito.littlechemistry.ambience.Atmospheres;
import com.yeyito.littlechemistry.ambience.DynamicAtmosphere;
import com.yeyito.littlechemistry.client.screenfx.ScreenFxClient;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.dimension.DynamicDimensionSpec;
import com.yeyito.littlechemistry.dimension.RealmBuilder;
import com.yeyito.littlechemistry.screenfx.DynamicFxTrigger;
import com.yeyito.littlechemistry.screenfx.DynamicScreenEffect;
import com.yeyito.littlechemistry.screenfx.DynamicScreenFx;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import com.yeyito.littlechemistry.sound.DynamicSoundEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Client half of dimension atmospheres: finds the atmosphere of the level the player is in, runs its
 * {@link AmbienceEngine} every tick (bed layers as panned looping emitters, stingers as one-shots), fades its look in,
 * plays arrival/leaving transitions, and answers the environment, lightmap, sky, music, and biome-ambience hooks. All
 * state is this one player's; nothing runs on the server.
 */
public final class AtmosphereClient {
	static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/ambience");
	private static final boolean STATS = Boolean.getBoolean("littlechemistry.ambienceStats");
	private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath(Atmospheres.NAMESPACE, "atmosphere");
	private static final DynamicFxTrigger LOOK_TRIGGER = DynamicFxTrigger.of(DynamicFxTrigger.Kind.HELD);

	private static @Nullable ClientLevel level;
	private static @Nullable ResourceKey<Level> dimension;
	private static Atmospheres.@Nullable Resolved resolved;
	private static @Nullable AmbienceEngine engine;
	private static LayerVoices[] voices = new LayerVoices[0];
	private static final ClientProbe probe = new ClientProbe();
	private static final Map<String, Float> values = new HashMap<>();
	private static final SplittableRandom random = new SplittableRandom();
	private static final Map<String, Pending> pendingTransitions = new HashMap<>();
	private static List<DynamicContentDefinition> catalogSeen;

	/** The look being shown and how strongly (0-1); a changed look fades the old one out before the new one in. */
	private static AtmosphereLook look = AtmosphereLook.VANILLA;
	private static AtmosphereLook targetLook = AtmosphereLook.VANILLA;
	private static float lookWeight;
	private static @Nullable AtmosphereMusic music;
	private static @Nullable Music musicCache;
	private static @Nullable String musicCacheKey;
	private static boolean vanillaAmbience = true;
	private static ScreenFxMixer.@Nullable Layer lookLayer;
	private static @Nullable AtmosphereLook lookLayerFor;

	/** The running transition (screen colour fade), started at {@link #transitionStart} on the real-time clock. */
	private static @Nullable AtmosphereTransition transition;
	private static double transitionStart;
	private static double arrivedAt;
	private static double lastTickTime = -1;

	// Cost accounting (nanoseconds), reported with -Dlittlechemistry.ambienceStats=true.
	private static long tickNanos, ticks, frameNanos, frames, firings;
	/** Per-tick costs of the current stats window (stats only), for a median that preemption on a busy machine can't skew. */
	private static final long[] tickSamples = new long[512];
	private static double statsSince = -1;

	private record Pending(String transition, double at) {
	}

	private AtmosphereClient() {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(AtmospherePayload.TYPE,
				(payload, context) -> context.client().execute(() -> receive(payload)));
		ClientTickEvents.END_CLIENT_TICK.register(AtmosphereClient::tick);
		com.yeyito.littlechemistry.client.ClientDisconnect.register(AtmosphereClient::clear);
		HudElementRegistry.addFirst(HUD_ID, AtmosphereHud::draw);
		ScreenFxClient.addLayerSource(AtmosphereClient::screenLayer);
	}

	static double now() {
		return net.minecraft.util.Util.getMillis() / 1000.0;
	}

	// ---- server messages ----

	private static void receive(AtmospherePayload payload) {
		switch (payload.op()) {
			case AtmospherePayload.VALUE -> values.put(payload.first(), payload.value());
			case AtmospherePayload.CLEAR_VALUES -> values.clear();
			case AtmospherePayload.STINGER -> {
				if (engine != null) engine.fireNow(payload.first(), AtmosphereClient::play);
			}
			case AtmospherePayload.TRANSITION -> {
				String target = payload.first();
				String id = payload.second().isEmpty() ? null : payload.second();
				if (dimension != null && dimension.identifier().toString().equals(target)) {
					startTransition(resolved, id == null && resolved != null ? resolved.atmosphere().entry() : id);
				} else {
					pendingTransitions.put(target, new Pending(id == null ? "" : id, now()));
				}
			}
			default -> {
			}
		}
	}

	// ---- per tick ----

	private static void tick(Minecraft client) {
		long started = System.nanoTime();
		ClientLevel current = client.level;
		LocalPlayer player = client.player;
		if (current == null || player == null) {
			if (level != null) clear();
			return;
		}
		double now = now();
		float dt = lastTickTime < 0 ? 0.05F : (float) Math.min(0.25, Math.max(0, now - lastTickTime));
		lastTickTime = now;
		if (current != level) arrive(client, current);
		else if (DynamicContentCatalog.definitions() != catalogSeen) refresh();
		AmbienceEngine running = engine;
		if (running == null && look.isVanilla() && targetLook.isVanilla()) {
			// Vanilla dimension: nothing to mix or draw.
			countTick(System.nanoTime() - started);
			if (STATS) stats(now);
			return;
		}
		probe.update(client, current, player, now);
		if (targetLook != look) {
			lookWeight = Math.max(0, lookWeight - dt);
			if (lookWeight <= 0) look = targetLook;
		} else if (!look.isVanilla()) {
			lookWeight = look.fade() <= 0 ? 1 : Math.min(1, lookWeight + dt / look.fade());
		}
		if (running != null && !client.isPaused()) {
			running.tick(dt, probe, AtmosphereClient::play);
			updateVoices(running, player, dt);
			if (running.silent()) {
				stopVoices();
				engine = null;
			}
		}
		countTick(System.nanoTime() - started);
		if (STATS) stats(now);
	}

	private static void arrive(Minecraft client, ClientLevel current) {
		Atmospheres.Resolved previous = resolved;
		stopVoices();
		level = current;
		dimension = current.dimension();
		catalogSeen = DynamicContentCatalog.definitions();
		resolved = Atmospheres.forDimension(dimension);
		arrivedAt = now();
		probe.arrived(arrivedAt);
		DynamicAtmosphere atmosphere = resolved == null ? DynamicAtmosphere.NONE : resolved.atmosphere();
		// Transition: one the server named for this arrival, else the destination's entry, else the origin's exit.
		Atmospheres.Resolved owner = resolved;
		String transitionId = atmosphere.entry();
		Pending pending = pendingTransitions.remove(dimension.identifier().toString());
		if (pending != null && arrivedAt - pending.at() < 10 && !pending.transition().isEmpty()
				&& atmosphere.transition(pending.transition()) != null) {
			transitionId = pending.transition();
		}
		if (transitionId == null && previous != null && previous.atmosphere().exit() != null) {
			owner = previous;
			transitionId = previous.atmosphere().exit();
		}
		AtmosphereTransition chosen = owner == null ? null : owner.atmosphere().transition(transitionId);
		transition = null;
		if (chosen != null) startTransition(owner, chosen.id());
		float bedDelay = chosen == null || owner != resolved ? 0 : chosen.bedDelay();
		engine = atmosphere.isNone() ? null : new AmbienceEngine(atmosphere, random.nextLong(), bedDelay);
		voices = new LayerVoices[atmosphere.beds().size()];
		// Arrival: the look starts from vanilla and fades in (the world was just loading).
		look = atmosphere.look();
		targetLook = look;
		lookWeight = look.fade() <= 0 ? 1 : 0;
		music = atmosphere.music();
		vanillaAmbience = atmosphere.vanillaAmbience();
		if (STATS || resolved != null) {
			LOGGER.info("Atmosphere {}: {}", dimension.identifier(), resolved == null ? "vanilla"
					: atmosphere.beds().size() + " bed layers, " + atmosphere.stingers().size() + " stingers, look "
							+ atmosphere.look().describe() + (chosen == null ? "" : ", transition " + chosen.id()));
		}
	}

	/** The catalog changed: the dimension's atmosphere may have been edited or deleted. */
	private static void refresh() {
		catalogSeen = DynamicContentCatalog.definitions();
		if (dimension == null) return;
		Atmospheres.Resolved next = Atmospheres.forDimension(dimension);
		DynamicAtmosphere before = resolved == null ? null : resolved.atmosphere();
		DynamicAtmosphere after = next == null ? null : next.atmosphere();
		if (java.util.Objects.equals(before, after)) {
			resolved = next;
			return;
		}
		resolved = next;
		if (engine != null) engine.leave();
		stopVoicesSoon();
		DynamicAtmosphere atmosphere = after == null ? DynamicAtmosphere.NONE : after;
		engine = atmosphere.isNone() ? null : new AmbienceEngine(atmosphere, random.nextLong(), 1);
		voices = new LayerVoices[atmosphere.beds().size()];
		targetLook = atmosphere.look();
		music = atmosphere.music();
		vanillaAmbience = atmosphere.vanillaAmbience();
		LOGGER.info("Atmosphere {} changed: {}", dimension.identifier(), after == null ? "now vanilla"
				: atmosphere.beds().size() + " bed layers, " + atmosphere.stingers().size() + " stingers");
	}

	private static void startTransition(Atmospheres.@Nullable Resolved owner, @Nullable String id) {
		if (owner == null || id == null) return;
		AtmosphereTransition chosen = owner.atmosphere().transition(id);
		if (chosen == null) return;
		transition = chosen;
		transitionStart = now();
		if (chosen.sound() != null) {
			SoundEvent event = event(owner, chosen.sound());
			if (event != null) {
				Minecraft.getInstance().getSoundManager().play(new AtmosphereSound(event, SoundSource.AMBIENT, false, true,
						0, 0, 0, chosen.volume(), chosen.pitch()));
			}
		}
		if (chosen.fx() != null) {
			int slash = chosen.fx().indexOf('/');
			DynamicScreenFx.playLocal(chosen.fx().substring(0, slash), chosen.fx().substring(slash + 1), 1);
		}
	}

	// ---- bed voices ----

	/** The sound instances of one bed layer: one centred voice or 1-4 panned emitters. */
	private static final class LayerVoices {
		final AtmosphereSound[] sounds;
		final double phase;
		double anchorX, anchorY, anchorZ;
		double silentSince = -1;

		LayerVoices(int count, double phase, Vec3 eye) {
			sounds = new AtmosphereSound[count];
			this.phase = phase;
			anchorX = eye.x;
			anchorY = eye.y;
			anchorZ = eye.z;
		}
	}

	private static void updateVoices(AmbienceEngine running, LocalPlayer player, float dt) {
		List<AmbienceLayer> beds = running.atmosphere().beds();
		Vec3 eye = player.getEyePosition();
		double now = now();
		for (int index = 0; index < beds.size(); index++) {
			AmbienceLayer layer = beds.get(index);
			float volume = running.layerVolume(index, probe);
			LayerVoices layerVoices = voices[index];
			if (layerVoices == null) {
				if (volume < 0.002F) continue;
				SoundEvent event = event(resolved, layer.sound());
				if (event == null) continue;
				layerVoices = new LayerVoices(Math.max(1, layer.emitters()), random.nextDouble() * 360, eye);
				voices[index] = layerVoices;
				for (int voice = 0; voice < layerVoices.sounds.length; voice++) {
					double[] at = emitter(layer, layerVoices, voice, now);
					AtmosphereSound sound = new AtmosphereSound(event, SoundSource.AMBIENT, true, layer.emitters() == 0,
							at[0], at[1], at[2], 0, layer.pitch());
					layerVoices.sounds[voice] = sound;
					Minecraft.getInstance().getSoundManager().play(sound);
				}
			}
			// The emitters' centre trails the listener so turning pans them and walking slowly shifts them.
			double follow = Math.min(1, dt * 0.8);
			layerVoices.anchorX += (eye.x - layerVoices.anchorX) * follow;
			layerVoices.anchorY += (eye.y - layerVoices.anchorY) * follow;
			layerVoices.anchorZ += (eye.z - layerVoices.anchorZ) * follow;
			float each = layer.emitters() <= 1 ? volume : volume / (float) Math.sqrt(layer.emitters());
			for (int voice = 0; voice < layerVoices.sounds.length; voice++) {
				double[] at = emitter(layer, layerVoices, voice, now);
				layerVoices.sounds[voice].set(at[0], at[1], at[2], each);
			}
			if (volume < 0.002F) {
				if (layerVoices.silentSince < 0) layerVoices.silentSince = now;
				else if (now - layerVoices.silentSince > 3) {
					for (AtmosphereSound sound : layerVoices.sounds) sound.release();
					voices[index] = null;
				}
			} else {
				layerVoices.silentSince = -1;
			}
		}
	}

	private static double[] emitter(AmbienceLayer layer, LayerVoices voices1, int voice, double now) {
		int count = Math.max(1, layer.emitters());
		double degrees = voices1.phase + voice * 360.0 / count + layer.drift() * now;
		double radians = Math.toRadians(degrees);
		double bob = Math.sin(now * 0.13 + voice * 1.7) * layer.distance() * 0.15;
		return new double[] {voices1.anchorX + Math.cos(radians) * layer.distance(), voices1.anchorY + bob,
				voices1.anchorZ + Math.sin(radians) * layer.distance()};
	}

	private static void stopVoices() {
		for (LayerVoices layerVoices : voices) {
			if (layerVoices == null) continue;
			for (AtmosphereSound sound : layerVoices.sounds) Minecraft.getInstance().getSoundManager().stop(sound);
		}
		voices = new LayerVoices[0];
	}

	private static void stopVoicesSoon() {
		for (LayerVoices layerVoices : voices) {
			if (layerVoices == null) continue;
			for (AtmosphereSound sound : layerVoices.sounds) sound.release();
		}
		voices = new LayerVoices[0];
	}

	// ---- stingers ----

	private static boolean play(AmbienceEngine.Firing firing) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		ClientLevel current = client.level;
		if (player == null || current == null) return false;
		SoundEvent event = event(resolved, firing.sound());
		if (event == null) return false;
		AmbienceStinger stinger = firing.stinger();
		Vec3 eye = player.getEyePosition();
		boolean head = stinger.placement() == AmbienceStinger.Placement.HEAD;
		double x = eye.x, y = eye.y, z = eye.z;
		float distance = firing.distance();
		if (stinger.placement() == AmbienceStinger.Placement.AT_BLOCK && firing.echo() == 0) {
			BlockPos found = AtmosphereBlocks.find(current, BlockPos.containing(eye), stinger.blockRadius(),
					probe.matcher(stinger.blocks()), random);
			if (found == null) return false;
			x = found.getX() + 0.5;
			y = found.getY() + 0.5;
			z = found.getZ() + 0.5;
			distance = (float) eye.distanceTo(new Vec3(x, y, z));
		} else if (!head) {
			float yaw = firing.relativeToView() ? player.getYRot() + firing.angle() : firing.angle();
			double radians = Math.toRadians(yaw);
			x += -Math.sin(radians) * distance;
			z += Math.cos(radians) * distance;
			y += firing.elevation();
			distance = (float) Math.sqrt(distance * distance + firing.elevation() * firing.elevation());
		}
		float volume = firing.volume() * AmbienceEngine.distanceGain(head ? 0 : distance)
				* (engine == null ? 1 : engine.atmosphere().volume());
		client.getSoundManager().play(new AtmosphereSound(event, SoundSource.AMBIENT, false, head, x, y, z,
				Math.min(1, volume), firing.pitch()));
		firings++;
		if (STATS) {
			LOGGER.info("Atmosphere stinger {} {} echo {} at {} blocks ({}), volume {}", stinger.id(), firing.sound(),
					firing.echo(), String.format(Locale.ROOT, "%.1f", distance),
					stinger.placement().name().toLowerCase(Locale.ROOT), String.format(Locale.ROOT, "%.2f", volume));
		}
		return true;
	}

	/** Resolves a sound reference against the atmosphere's owner content, other content, or the registry. */
	static @Nullable SoundEvent event(Atmospheres.@Nullable Resolved owner, String reference) {
		if (reference.contains(":")) {
			Identifier id = Identifier.tryParse(reference);
			if (id == null) return null;
			return BuiltInRegistries.SOUND_EVENT.getOptional(id).orElseGet(() -> SoundEvent.createVariableRangeEvent(id));
		}
		DynamicContentDefinition definition = owner == null || owner.owner() == null ? null
				: DynamicContentCatalog.find(owner.owner());
		DynamicSoundEvents.Resolved sound = DynamicSoundEvents.reference(definition, reference);
		return sound == null ? null : sound.event();
	}

	// ---- hooks read by the mixins and the HUD ----

	/** The look in effect and its weight; weight 0 means vanilla. */
	static AtmosphereLook look() {
		return look;
	}

	static float lookWeight() {
		return look.isVanilla() ? 0 : lookWeight;
	}

	/** Duck depth of the beds (music follows it). */
	static float duck() {
		return engine == null ? 0 : engine.duck();
	}

	static @Nullable AtmosphereMusic music() {
		return music;
	}

	static boolean vanillaAmbience() {
		return vanillaAmbience;
	}

	/** The Music to play here, built once per music spec; null keeps the game's. */
	static @Nullable Music musicOverride() {
		AtmosphereMusic spec = music;
		if (spec == null || spec.sound() == null || spec.silent()) return null;
		String key = (resolved == null ? "" : resolved.owner()) + "|" + spec;
		if (!key.equals(musicCacheKey)) {
			SoundEvent event = event(resolved, spec.sound());
			musicCache = event == null ? null : new Music(Holder.direct(event), Math.round(spec.minDelay() * 20),
					Math.round(spec.maxDelay() * 20), true);
			musicCacheKey = key;
		}
		return musicCache;
	}

	/** The running transition's screen colour now (ARGB), or 0. */
	static int transitionColor() {
		AtmosphereTransition running = transition;
		if (running == null || (running.color() >>> 24) == 0) return 0;
		float t = (float) (now() - transitionStart);
		float alpha;
		if (t < running.hold()) alpha = 1;
		else if (running.fadeIn() > 0 && t < running.hold() + running.fadeIn()) {
			alpha = ScreenFxMixer.smooth(1 - (t - running.hold()) / running.fadeIn());
		} else {
			transition = null;
			return 0;
		}
		int a = Math.round((running.color() >>> 24) * alpha);
		return a << 24 | running.color() & 0xFFFFFF;
	}

	/** The look's tint/vignette/grade as a screen-effect layer, or null. */
	private static ScreenFxMixer.@Nullable Layer screenLayer() {
		long started = System.nanoTime();
		float weight = lookWeight();
		AtmosphereLook current = look;
		if (weight <= 0 || !current.changesScreen()) return null;
		if (lookLayerFor != current || lookLayer == null) {
			int tint = current.tint();
			DynamicScreenEffect effect = new DynamicScreenEffect("atmosphere", LOOK_TRIGGER, 0, 0, 0, 0, 12, 1, 0, tint,
					current.vignetteColor(), current.vignette(), null, 0, 0, 0, 1, current.saturation(),
					current.contrast(), current.brightness(), 0, 0, 0, 0, 0, 0);
			lookLayer = new ScreenFxMixer.Layer("", effect, 1, 7);
			lookLayerFor = current;
		}
		ScreenFxMixer.Layer layer = new ScreenFxMixer.Layer("", lookLayer.effect(), weight, 7);
		frameNanos += System.nanoTime() - started;
		frames++;
		return layer;
	}

	static void countFrame(long nanos) {
		frameNanos += nanos;
	}

	// ---- probe ----

	static ClientProbe probe() {
		return probe;
	}

	/** What conditions read: refreshed once per tick, block scans cached for 2 s. */
	static final class ClientProbe implements AmbienceCondition.Probe {
		private static final int SCAN_EVERY = 40;
		private ClientLevel level1;
		private int light;
		private double eyeY;
		private double nearest = Double.POSITIVE_INFINITY;
		private boolean moving;
		private double stillSince;
		private double enteredAt;
		private double now;
		private Holder<Biome> biome;
		private boolean sky;
		private long dayTime;
		private Vec3 lastPosition = Vec3.ZERO;
		private BlockPos eyeBlock = BlockPos.ZERO;
		private int tick;
		private final Map<List<String>, AtmosphereBlocks.Matcher> matchers = new HashMap<>();
		private final Map<String, Scan> scans = new HashMap<>();

		private record Scan(boolean found, int tick) {
		}

		void arrived(double at) {
			enteredAt = at;
			stillSince = at;
			scans.clear();
		}

		void update(Minecraft client, ClientLevel current, LocalPlayer player, double time) {
			level1 = current;
			now = time;
			tick++;
			Vec3 eye = player.getEyePosition();
			eyeY = eye.y;
			eyeBlock = BlockPos.containing(eye);
			light = current.getMaxLocalRawBrightness(eyeBlock);
			Vec3 position = player.position();
			moving = position.distanceToSqr(lastPosition) > 0.0025;
			lastPosition = position;
			if (moving) stillSince = time;
			nearest = Double.POSITIVE_INFINITY;
			for (Player other : current.players()) {
				if (other == player || other.isSpectator()) continue;
				nearest = Math.min(nearest, other.distanceTo(player));
			}
			biome = null;
			sky = current.canSeeSky(eyeBlock.above());
			dayTime = current.getDefaultClockTime();
		}

		AtmosphereBlocks.Matcher matcher(List<String> blocks) {
			return matchers.computeIfAbsent(blocks, AtmosphereBlocks.Matcher::new);
		}

		@Override
		public int light() {
			return light;
		}

		@Override
		public double eyeY() {
			return eyeY;
		}

		@Override
		public double nearestPlayer() {
			return nearest;
		}

		@Override
		public boolean moving() {
			return moving;
		}

		@Override
		public float stillSeconds() {
			return (float) (now - stillSince);
		}

		@Override
		public float secondsInDimension() {
			return (float) (now - enteredAt);
		}

		@Override
		public boolean inBiome(List<String> biomes) {
			if (biome == null) biome = level1.getBiome(eyeBlock);
			var key = biome.unwrapKey().orElse(null);
			if (key == null) return false;
			String full = key.identifier().toString();
			if (biomes.contains(full)) return true;
			// A realm biome's own id: find its index in the realm spec and compare the carrier biome key.
			DynamicDimensionSpec realm = resolved == null ? null : resolved.realm();
			if (realm == null || realm.slot() < 0) return false;
			for (int index = 0; index < realm.biomes().size(); index++) {
				if (biomes.contains(realm.biomes().get(index).id())
						&& RealmBuilder.biomeKey(realm.slot(), index).equals(key)) {
					return true;
				}
			}
			return false;
		}

		@Override
		public boolean near(List<String> blocks, int radius) {
			String key = radius + "|" + blocks;
			Scan cached = scans.get(key);
			if (cached != null && tick - cached.tick() < SCAN_EVERY) return cached.found();
			boolean found = AtmosphereBlocks.find(level1, eyeBlock, radius, matcher(blocks), null) != null;
			scans.put(key, new Scan(found, tick));
			return found;
		}

		@Override
		public boolean skyVisible() {
			return sky;
		}

		@Override
		public long dayTime() {
			return dayTime;
		}

		@Override
		public float value(String key) {
			return values.getOrDefault(key, 0F);
		}
	}

	// ---- housekeeping ----

	private static double tickPercentile(double fraction) {
		int count = (int) Math.min(ticks, tickSamples.length);
		if (count == 0) return 0;
		long[] sorted = java.util.Arrays.copyOf(tickSamples, count);
		java.util.Arrays.sort(sorted);
		return sorted[Math.min(count - 1, (int) (fraction * count))] / 1000.0;
	}

	private static void countTick(long nanos) {
		if (ticks < tickSamples.length) tickSamples[(int) ticks] = nanos;
		tickNanos += nanos;
		ticks++;
	}

	private static void stats(double now) {
		if (statsSince < 0) statsSince = now;
		if (now - statsSince < 10) return;
		AmbienceEngine running = engine;
		StringBuilder layers = new StringBuilder();
		if (running != null) {
			for (int index = 0; index < running.atmosphere().beds().size(); index++) {
				AmbienceLayer layer = running.atmosphere().beds().get(index);
				if (index > 0) layers.append(", ");
				layers.append(layer.id()).append('=').append(String.format(Locale.ROOT, "%.2f",
						running.layerVolume(index, probe))).append(voices.length > index && voices[index] != null
						? "(" + voices[index].sounds.length + " voices)" : "(off)");
			}
		}
		LOGGER.info(String.format(Locale.ROOT, "Atmosphere stats %s: tick %.1f us avg (median %.1f, p95 %.1f) over %d, frame %.2f us avg over %d,"
						+ " %d stingers; master %.2f duck %.2f look %.2f light %d; layers [%s]; scans %d (%d sections, %d blocks,"
						+ " %.1f us avg)", dimension == null ? "-" : dimension.identifier(),
				ticks == 0 ? 0 : tickNanos / 1000.0 / ticks, tickPercentile(0.5), tickPercentile(0.95), ticks,
				frames == 0 ? 0 : frameNanos / 1000.0 / frames, frames,
				firings, running == null ? 0 : running.master(), running == null ? 0 : running.duck(), lookWeight(),
				probe.light, layers, AtmosphereBlocks.scans, AtmosphereBlocks.sectionsRead, AtmosphereBlocks.blocksRead,
				AtmosphereBlocks.scans == 0 ? 0 : AtmosphereBlocks.scanNanos / 1000.0 / AtmosphereBlocks.scans));
		statsSince = now;
		tickNanos = ticks = frameNanos = frames = firings = 0;
		AtmosphereBlocks.scans = AtmosphereBlocks.sectionsRead = AtmosphereBlocks.blocksRead = AtmosphereBlocks.scanNanos = 0;
	}

	static void clear() {
		stopVoices();
		level = null;
		dimension = null;
		resolved = null;
		engine = null;
		values.clear();
		pendingTransitions.clear();
		look = targetLook = AtmosphereLook.VANILLA;
		lookWeight = 0;
		music = null;
		musicCache = null;
		musicCacheKey = null;
		vanillaAmbience = true;
		transition = null;
		catalogSeen = null;
		lastTickTime = -1;
	}
}
